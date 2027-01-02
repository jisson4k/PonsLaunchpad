package app.flash.engine

import app.flash.crypto.TradeAbi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Round 11 feed policy (pure, unit-tested):
 *  - One sticky WebSocket per chain. A healthy socket is never rotated.
 *  - Switch / reconnect only after [MAX_CONSECUTIVE_FAILURES] failures in a row, with backoff.
 *  - On reconnect resubscribe newHeads + Swap/Sync logs and backfill missed blocks with eth_getLogs.
 *  - HTTP fallback: when no head arrives for 2 blocks, poll eth_blockNumber every second until the
 *    socket is back. blk is never 0: a head of 0 is ignored.
 */
object FeedPolicy {
    const val MAX_CONSECUTIVE_FAILURES = 3
    const val HEAD_STALE_MS = 6_000L
    const val MAX_BACKFILL_BLOCKS = 200L

    /** Exponential backoff after the 3rd consecutive failure: 1s, 2s, 4s ... max 30s. */
    fun backoffMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures < MAX_CONSECUTIVE_FAILURES) return 0L
        val exp = (consecutiveFailures - MAX_CONSECUTIVE_FAILURES).coerceIn(0, 5)
        return (1_000L shl exp).coerceAtMost(30_000L)
    }

    /** Inclusive block range to backfill after a reconnect (null when nothing was missed). */
    fun backfillRange(lastHead: Long, newHead: Long): Pair<Long, Long>? {
        if (lastHead <= 0L || newHead <= lastHead + 1L) return null
        val from = maxOf(lastHead + 1L, newHead - MAX_BACKFILL_BLOCKS)
        return from to newHead
    }

    /** Health score 0..100 for an endpoint (100 = healthy, drops 10 per consecutive failure). */
    fun healthScore(consecutiveFailures: Int, connected: Boolean): Int {
        val base = 100 - consecutiveFailures.coerceAtLeast(0) * 10
        return (if (connected) base else base - 5).coerceIn(0, 100)
    }
}

/**
 * WebSocket state stream per chain. Subscribes to `newHeads` and to the Swap/Sync logs of the pools
 * the local indexes track, then updates the in-memory state from those logs. A single scheduler
 * thread keeps the socket sticky, backfills missed blocks, and polls eth_blockNumber over HTTP
 * when the socket has no fresh head for [FeedPolicy.HEAD_STALE_MS].
 */
class PoolStateStream(
    private val wsUrl: String,
    private val rpcUrl: String,
    private val v3Index: UniswapV3PoolIndex,
    private val v2Index: UniswapV2PoolIndex,
    private val trackedAddresses: () -> List<String>,
    /** Round 11: called on every fresh head (WebSocket or HTTP fallback) so cycles can be block-driven. */
    private val onHead: (Long) -> Unit = {}
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
    private val idCounter = AtomicLong(1)
    private val stopped = AtomicBoolean(false)
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "pool-feed").apply { isDaemon = true }
    }
    @Volatile private var socket: WebSocket? = null
    @Volatile private var headId: Long = -1L
    @Volatile private var logId: Long = -1L
    @Volatile private var subscribedAddresses: Set<String> = emptySet()

    @Volatile var connected: Boolean = false
        private set
    @Volatile var lastHead: Long = 0L
        private set
    @Volatile var lastHeadAtMs: Long = 0L
        private set
    @Volatile var appliedLogs: Long = 0L
        private set
    @Volatile var lastError: String? = null
        private set
    /** "wss" while the socket feeds fresh heads, "polling" while the HTTP fallback is active. */
    @Volatile var mode: String = "wss"
        private set
    @Volatile var consecutiveFailures: Int = 0
        private set
    @Volatile var endpoint: String = wsUrl
        private set
    private val healthByEndpoint = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Inclusive [from, to] block range waiting for an eth_getLogs backfill (-1 = none). */
    @Volatile private var backfillFrom: Long = -1L
    @Volatile private var backfillTo: Long = -1L
    @Volatile private var nextRetryAtMs: Long = 0L

    val healthScore: Int get() = FeedPolicy.healthScore(consecutiveFailures, connected)

    fun endpointHealth(): Map<String, Int> = healthByEndpoint.toMap()

    fun start() {
        if (stopped.get()) return
        openSocket()
        scheduler.scheduleWithFixedDelay({ runCatching { tick() } }, 1_000L, 1_000L, TimeUnit.MILLISECONDS)
    }

    fun stop() {
        stopped.set(true)
        connected = false
        runCatching { socket?.close(1000, "stop") }
        runCatching { scheduler.shutdownNow() }
        runCatching { client.dispatcher.executorService.shutdown() }
    }

    private fun openSocket() {
        if (stopped.get() || connected) return
        val req = Request.Builder().url(endpoint).build()
        socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (stopped.get()) return
                connected = true
                lastError = null
                consecutiveFailures = 0
                lastHeadAtMs = System.currentTimeMillis()
                // Reconnect: force resubscribe of newHeads and the current pool log filter.
                subscribedAddresses = emptySet()
                val hid = idCounter.getAndIncrement()
                headId = hid
                webSocket.send(subscribe("eth_subscribe", JSONArray().put("newHeads"), hid))
                resubscribeLogs(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { handle(text) }
                // New pools can appear after the first scan; extend the log filter when they do.
                if (connected) resubscribeLogs(webSocket)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onSocketLost("closed $code ${reason.take(40)}")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onSocketLost(t.message?.take(120) ?: t::class.java.simpleName)
            }
        })
    }

    private fun onSocketLost(reason: String) {
        connected = false
        consecutiveFailures += 1
        lastError = reason
        healthByEndpoint[endpoint] = healthScore
        // Keep the last head; the scheduler retries (3 failures in a row before the longer
        // backoff) and the HTTP fallback keeps the head moving in the meantime.
        val wait = if (consecutiveFailures >= FeedPolicy.MAX_CONSECUTIVE_FAILURES) {
            FeedPolicy.backoffMs(consecutiveFailures)
        } else 1_000L
        nextRetryAtMs = System.currentTimeMillis() + wait
    }

    /** One scheduler tick: keep or reopen the socket, backfill missed logs, HTTP-poll when stale. */
    private fun tick() {
        if (stopped.get()) return
        val now = System.currentTimeMillis()
        if (!connected) {
            mode = "polling"
            if (now >= nextRetryAtMs) openSocket()
        }
        // Backfill missed blocks first (eth_getLogs over the missed range).
        val from = backfillFrom
        if (from > 0L) {
            val to = backfillTo
            backfillFrom = -1L
            backfillTo = -1L
            runCatching { backfillLogs(from, to) }
        }
        // HTTP fallback: no fresh head for 2 blocks (or socket down) -> poll eth_blockNumber.
        val stale = !connected || lastHead <= 0L || now - lastHeadAtMs > FeedPolicy.HEAD_STALE_MS
        if (stale) {
            mode = "polling"
            val head = pollHead()
            if (head > lastHead) {
                val prev = lastHead
                lastHead = head
                lastHeadAtMs = System.currentTimeMillis()
                onHead(head)
                v3Index.noteHead(rpcUrl, head)
                v2Index.noteHead(rpcUrl, head)
                FeedPolicy.backfillRange(prev, head)?.let { (f, t) -> backfillFrom = f; backfillTo = t }
            }
        } else if (connected) {
            mode = "wss"
        }
    }

    /** HTTP eth_blockNumber fallback. Returns 0 on failure (head 0 is never accepted). */
    private fun pollHead(): Long {
        val result = rpcCall("eth_blockNumber", JSONArray())?.removePrefix("0x") ?: return 0L
        return result.toLongOrNull(16) ?: 0L
    }

    /** eth_getLogs over [from, to] for the tracked pools; applies the logs in block order. */
    internal fun backfillLogs(from: Long, to: Long) {
        if (from <= 0L || to < from) return
        val addrs = trackedAddresses().map { it.lowercase() }.filter { it.startsWith("0x") && it.length == 42 }.toSet()
        if (addrs.isEmpty()) return
        val filter = JSONObject().apply {
            put("address", JSONArray(addrs.toList()))
            put("topics", JSONArray().put(JSONArray().put(PoolLogs.TOPIC_V3_SWAP).put(PoolLogs.TOPIC_V2_SYNC)))
            put("fromBlock", "0x" + java.lang.Long.toHexString(from))
            put("toBlock", "0x" + java.lang.Long.toHexString(to))
        }
        val params = JSONArray().put(filter)
        val raw = rpcRaw("eth_getLogs", params) ?: return
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return
        for (i in 0 until arr.length()) {
            val log = arr.optJSONObject(i) ?: continue
            runCatching { applyLog(log, fromWs = false) }
        }
    }

    private fun rpcRaw(method: String, params: JSONArray): String? {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", method)
            put("params", params)
        }.toString()
        val req = Request.Builder().url(rpcUrl)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val obj = JSONObject(resp.body?.string().orEmpty())
                if (obj.has("result")) obj.get("result").toString() else null
            }
        }.getOrNull()
    }

    private fun rpcCall(method: String, params: JSONArray): String? = rpcRaw(method, params)

    private fun subscribe(method: String, params: JSONArray, id: Long): String =
        JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }.toString()

    @Synchronized
    private fun resubscribeLogs(webSocket: WebSocket) {
        if (!connected) return
        val addrs = trackedAddresses().map { it.lowercase() }.filter { it.startsWith("0x") && it.length == 42 }.toSet()
        if (addrs == subscribedAddresses) return
        subscribedAddresses = addrs
        val filter = JSONObject().apply {
            put("address", JSONArray(addrs.toList()))
            put("topics", JSONArray().put(JSONArray().put(PoolLogs.TOPIC_V3_SWAP).put(PoolLogs.TOPIC_V3_MINT).put(PoolLogs.TOPIC_V3_BURN).put(PoolLogs.TOPIC_V2_SYNC)))
        }
        val id = idCounter.getAndIncrement()
        logId = id
        webSocket.send(subscribe("eth_subscribe", JSONArray().put("logs").put(filter), id))
    }

    private fun handle(text: String) {
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
        val method = obj.optString("method", "")
        if (method != "eth_subscription") return
        val params = obj.optJSONObject("params") ?: return
        val subId = params.optString("subscription", "")
        val result = params.opt("result") ?: return
        when {
            subId == headId.toString() && result is JSONObject -> {
                val num = result.optString("number", "").removePrefix("0x")
                val block = num.toLongOrNull(16) ?: return
                if (block <= 0L) return
                if (block > lastHead) {
                    val prev = lastHead
                    lastHead = block
                    lastHeadAtMs = System.currentTimeMillis()
                    mode = "wss"
                    onHead(block)
                    v3Index.noteHead(rpcUrl, block)
                    v2Index.noteHead(rpcUrl, block)
                    // Reconnect with a gap: backfill the missed blocks (capped by FeedPolicy).
                    FeedPolicy.backfillRange(prev, block)?.let { (f, t) -> backfillFrom = f; backfillTo = t }
                }
            }
            subId == logId.toString() && result is JSONObject -> applyLog(result, fromWs = true)
        }
    }

    private fun applyLog(log: JSONObject, fromWs: Boolean) {
        val address = log.optString("address", "").lowercase()
        val topics = log.optJSONArray("topics") ?: return
        val topic0 = topics.optString(0, "").lowercase()
        val data = log.optString("data", "")
        val blockHex = log.optString("blockNumber", "").removePrefix("0x")
        val block = blockHex.toLongOrNull(16) ?: lastHead
        if (block <= 0L) return
        when (topic0) {
            PoolLogs.TOPIC_V3_SWAP -> {
                val ev = PoolLogs.decodeV3Swap(data) ?: return
                if (v3Index.applySwap(address, ev.sqrtPriceX96, ev.liquidity, ev.tick, block)) appliedLogs++
                // A Swap log proves a fresh block crossed this pool even when the WS head was missed.
                if (!fromWs && block > lastHead) {
                    lastHead = block
                    lastHeadAtMs = System.currentTimeMillis()
                    onHead(block)
                    v3Index.noteHead(rpcUrl, block)
                    v2Index.noteHead(rpcUrl, block)
                }
            }
            PoolLogs.TOPIC_V2_SYNC -> {
                val ev = PoolLogs.decodeV2Sync(data) ?: return
                if (v2Index.applySync(address, ev.reserve0, ev.reserve1, block)) appliedLogs++
                if (!fromWs && block > lastHead) {
                    lastHead = block
                    lastHeadAtMs = System.currentTimeMillis()
                    onHead(block)
                    v3Index.noteHead(rpcUrl, block)
                    v2Index.noteHead(rpcUrl, block)
                }
            }
        }
    }

    companion object {
        /** Public hosts where the same host serves both HTTPS JSON-RPC and WSS WebSocket. */
        private val WS_HOSTS = mapOf(
            "ethereum-rpc.publicnode.com" to "wss://ethereum-rpc.publicnode.com",
            "base-rpc.publicnode.com" to "wss://base-rpc.publicnode.com",
            "arbitrum-one-rpc.publicnode.com" to "wss://arbitrum-one-rpc.publicnode.com",
            "optimism-rpc.publicnode.com" to "wss://optimism-rpc.publicnode.com",
            "polygon-bor-rpc.publicnode.com" to "wss://polygon-bor-rpc.publicnode.com",
            "bsc-rpc.publicnode.com" to "wss://bsc-rpc.publicnode.com"
        )

        /**
         * WebSocket endpoint for an RPC URL, or null when the URL is custom/local (fork tests,
         * anvil, user-provided RPC). Only the verified public hosts are upgraded to wss.
         */
        fun endpointFor(rpcUrl: String): String? {
            val u = rpcUrl.trim().trimEnd('/')
            if (!u.startsWith("https://")) return null
            val host = u.removePrefix("https://").substringBefore("/").substringBefore(":").lowercase()
            return WS_HOSTS[host]
        }
    }
}
