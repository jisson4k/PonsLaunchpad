package app.flash.engine

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Round 10 section 3.1: WebSocket state stream per chain. It subscribes to `newHeads` and to the
 * Sync / Swap logs of the pools the local index tracks, then updates the in-memory state
 * (UniswapV3PoolIndex / UniswapV2PoolIndex) from those logs. When no WebSocket endpoint exists or
 * the socket drops, the indexes keep refreshing with their per-block eth_call path (HTTP fallback).
 */
class PoolStateStream(
    private val wsUrl: String,
    private val rpcUrl: String,
    private val v3Index: UniswapV3PoolIndex,
    private val v2Index: UniswapV2PoolIndex,
    private val trackedAddresses: () -> List<String>
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val idCounter = AtomicLong(1)
    private val stopped = AtomicBoolean(false)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var headId: Long = -1L
    @Volatile private var logId: Long = -1L
    @Volatile private var subscribedAddresses: Set<String> = emptySet()

    @Volatile var connected: Boolean = false
        private set
    @Volatile var lastHead: Long = 0L
        private set
    @Volatile var appliedLogs: Long = 0L
        private set
    @Volatile var lastError: String? = null
        private set

    fun start() {
        if (stopped.get()) return
        val req = Request.Builder().url(wsUrl).build()
        socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected = true
                lastError = null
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
                connected = false
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connected = false
                lastError = t.message?.take(120) ?: t::class.java.simpleName
            }
        })
    }

    fun stop() {
        stopped.set(true)
        connected = false
        runCatching { socket?.close(1000, "stop") }
        runCatching { client.dispatcher.executorService.shutdown() }
    }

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
                if (block > lastHead) {
                    lastHead = block
                    v3Index.noteHead(rpcUrl, block)
                    v2Index.noteHead(rpcUrl, block)
                }
            }
            subId == logId.toString() && result is JSONObject -> {
                val address = result.optString("address", "").lowercase()
                val topics = result.optJSONArray("topics") ?: return
                val topic0 = topics.optString(0, "").lowercase()
                val data = result.optString("data", "")
                val blockHex = result.optString("blockNumber", "").removePrefix("0x")
                val block = blockHex.toLongOrNull(16) ?: lastHead
                when (topic0) {
                    PoolLogs.TOPIC_V3_SWAP -> {
                        val ev = PoolLogs.decodeV3Swap(data) ?: return
                        if (v3Index.applySwap(address, ev.sqrtPriceX96, ev.liquidity, ev.tick, block)) appliedLogs++
                    }
                    PoolLogs.TOPIC_V2_SYNC -> {
                        val ev = PoolLogs.decodeV2Sync(data) ?: return
                        if (v2Index.applySync(address, ev.reserve0, ev.reserve1, block)) appliedLogs++
                    }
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
