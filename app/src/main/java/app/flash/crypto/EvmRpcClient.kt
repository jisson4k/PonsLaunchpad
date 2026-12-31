package app.flash.crypto

import app.flash.data.ChainSpec
import app.flash.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

sealed class EvmTxResult {
    data class Sent(val txHash: String) : EvmTxResult()
    data class Error(val message: String) : EvmTxResult()
}

data class EvmReceipt(
    val statusOk: Boolean,
    val gasUsed: BigInteger,
    val effectiveGasPrice: BigInteger,
    val blockNumber: Long,
    val contractAddress: String? = null,
    val logs: List<EvmLog> = emptyList()
)

data class Eip1559Fees(
    val maxFeePerGas: BigInteger,
    val maxPriorityFeePerGas: BigInteger,
    val nextBaseFee: BigInteger
)

/**
 * Multi-chain EVM JSON-RPC client supporting ethCallBatch, EIP-1559 signing, contract deployment, and receipt polling.
 */
class EvmRpcClient(
    private val http: OkHttpClient = Http.shared
) {
    private val idCounter = AtomicInteger(1)
    private val jsonMedia = "application/json".toMediaType()

    private suspend fun rpcCall(rpcUrl: String, method: String, params: JSONArray): Result<Any?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", idCounter.getAndIncrement())
                    put("method", method)
                    put("params", params)
                }
                val req = Request.Builder()
                    .url(rpcUrl)
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .header("User-Agent", "PonsFlash/3.0 (Android)")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val retry = resp.header("Retry-After")?.let { " retry-after=$it" } ?: ""
                        error("HTTP ${resp.code}$retry: ${body.take(180)}")
                    }
                    val obj = JSONObject(body)
                    if (obj.has("error") && !obj.isNull("error")) {
                        val err = obj.getJSONObject("error")
                        val data = err.optString("data").takeIf { it.isNotBlank() }
                        val msg = err.optString("message", "RPC error")
                        error(if (data != null) FlashAbi.decodeExecutorRevert(data, msg) else msg)
                    }
                    obj.opt("result")
                }
            }
        }

    suspend fun getBlockNumber(rpcUrl: String): Result<Long> =
        rpcCall(rpcUrl, "eth_blockNumber", JSONArray()).mapCatching {
            val hex = (it as? String)?.removePrefix("0x") ?: error("Missing blockNumber")
            hex.toLong(16)
        }

    suspend fun getCode(rpcUrl: String, address: String): Result<String> =
        rpcCall(rpcUrl, "eth_getCode", JSONArray().put(address).put("latest")).map {
            (it as? String).orEmpty()
        }

    suspend fun getBalance(rpcUrl: String, address: String): Result<BigInteger> =
        rpcCall(rpcUrl, "eth_getBalance", JSONArray().put(address).put("latest")).mapCatching {
            parseHexBigInt(it as? String)
        }

    suspend fun getNonce(rpcUrl: String, address: String): Result<BigInteger> =
        rpcCall(rpcUrl, "eth_getTransactionCount", JSONArray().put(address).put("pending")).mapCatching {
            parseHexBigInt(it as? String)
        }

    /** A1: eth_getTransactionCount(wallet) at latest (number of CREATE nonces used). */
    suspend fun getTransactionCount(rpcUrl: String, address: String): Result<BigInteger> =
        rpcCall(rpcUrl, "eth_getTransactionCount", JSONArray().put(address).put("latest")).mapCatching {
            parseHexBigInt(it as? String)
        }

    /** A1: JSON-RPC batch eth_getCode, at most 50 addresses per request. */
    suspend fun getCodeBatch(rpcUrl: String, addresses: List<String>): Result<List<String>> =
        withContext(Dispatchers.IO) {
            if (addresses.isEmpty()) return@withContext Result.success(emptyList())
            runCatching {
                val out = ArrayList<String>(addresses.size)
                addresses.chunked(50).forEach { chunk ->
                    val batch = JSONArray()
                    chunk.forEachIndexed { idx, addr ->
                        batch.put(JSONObject().apply {
                            put("jsonrpc", "2.0")
                            put("id", idx)
                            put("method", "eth_getCode")
                            put("params", JSONArray().put(addr).put("latest"))
                        })
                    }
                    val req = Request.Builder()
                        .url(rpcUrl)
                        .post(batch.toString().toRequestBody(jsonMedia))
                        .header("User-Agent", "PonsFlash/3.0 (Android)")
                        .build()
                    http.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val retry = resp.header("Retry-After")?.let { " retry-after=$it" } ?: ""
                            error("HTTP ${resp.code}$retry: ${body.take(160)}")
                        }
                        val arr = JSONArray(body)
                        val byId = HashMap<Int, String>(arr.length())
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            byId[o.optInt("id")] = if (o.has("result") && !o.isNull("result")) o.optString("result") else ""
                        }
                        chunk.indices.forEach { out += byId[it].orEmpty() }
                    }
                }
                out
            }
        }

    suspend fun getGasPrice(rpcUrl: String): Result<BigInteger> =
        rpcCall(rpcUrl, "eth_gasPrice", JSONArray()).mapCatching {
            parseHexBigInt(it as? String)
        }

    /** EIP-1559 fees from eth_feeHistory: next base fee + median 50th-percentile tip. */
    suspend fun getEip1559Fees(rpcUrl: String): Result<Eip1559Fees> =
        rpcCall(rpcUrl, "eth_feeHistory", JSONArray().put("0x5").put("latest").put(JSONArray().put(50))).mapCatching {
            val o = it as? JSONObject ?: error("Missing feeHistory")
            val baseArr = o.optJSONArray("baseFeePerGas") ?: error("Missing baseFeePerGas")
            val baseNext = parseHexBigInt(baseArr.optString(baseArr.length() - 1))
            val rewardArr = o.optJSONArray("reward")
            val tips = mutableListOf<BigInteger>()
            if (rewardArr != null) {
                for (i in 0 until rewardArr.length()) {
                    val row = rewardArr.optJSONArray(i) ?: continue
                    if (row.length() > 0) tips += parseHexBigInt(row.optString(0))
                }
            }
            val tip = if (tips.isEmpty()) BigInteger.valueOf(1_000_000_000L) else {
                val sorted = tips.sorted()
                sorted[sorted.size / 2]
            }
            val maxPriority = tip.coerceAtLeast(BigInteger.valueOf(100_000_000L))
            Eip1559Fees(
                maxFeePerGas = baseNext.multiply(BigInteger.valueOf(2)).add(maxPriority),
                maxPriorityFeePerGas = maxPriority,
                nextBaseFee = baseNext
            )
        }

    suspend fun sendRawTransaction(rpcUrl: String, signedHex: String): Result<String> =
        rpcCall(rpcUrl, "eth_sendRawTransaction", JSONArray().put(signedHex)).mapCatching {
            (it as? String)?.takeIf { s -> s.startsWith("0x") } ?: error("Empty tx hash")
        }

    suspend fun estimateGas(
        rpcUrl: String,
        from: String,
        to: String,
        dataHex: String,
        valueWei: BigInteger = BigInteger.ZERO
    ): Result<BigInteger> {
        val tx = JSONObject().apply {
            put("from", from)
            if (to.isNotBlank()) put("to", to)
            put("data", dataHex)
            if (valueWei.signum() > 0) put("value", "0x" + valueWei.toString(16))
        }
        return rpcCall(rpcUrl, "eth_estimateGas", JSONArray().put(tx)).mapCatching {
            parseHexBigInt(it as? String)
        }
    }

    suspend fun ethCall(
        rpcUrl: String,
        to: String,
        dataHex: String,
        from: String? = null,
        valueWei: BigInteger = BigInteger.ZERO,
        gasLimit: Long? = null,
        stateOverride: JSONObject? = null
    ): Result<String> {
        val tx = JSONObject().apply {
            put("to", to)
            put("data", dataHex)
            if (!from.isNullOrBlank()) put("from", from)
            if (valueWei.signum() > 0) put("value", "0x" + valueWei.toString(16))
            if (gasLimit != null) put("gas", "0x" + gasLimit.toString(16))
        }
        val params = JSONArray().put(tx).put("latest")
        if (stateOverride != null) params.put(stateOverride)
        return rpcCall(rpcUrl, "eth_call", params).map {
            (it as? String).orEmpty()
        }
    }

    suspend fun ethCallBatch(
        rpcUrl: String,
        calls: List<Pair<String, String>>
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (calls.isEmpty()) return@withContext Result.success(emptyList())
        runCatching {
            val batch = JSONArray()
            calls.forEachIndexed { idx, (to, data) ->
                batch.put(JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", idx)
                    put("method", "eth_call")
                    put("params", JSONArray().put(JSONObject().put("to", to).put("data", data)).put("latest"))
                })
            }
            val req = Request.Builder()
                .url(rpcUrl)
                .post(batch.toString().toRequestBody(jsonMedia))
                .header("User-Agent", "PonsFlash/3.0 (Android)")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val retry = resp.header("Retry-After")?.let { " retry-after=$it" } ?: ""
                    error("HTTP ${resp.code}$retry: ${body.take(160)}")
                }
                val arr = JSONArray(body)
                val byId = HashMap<Int, String>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    byId[o.optInt("id")] = if (o.has("result") && !o.isNull("result")) o.optString("result") else ""
                }
                calls.indices.map { byId[it].orEmpty() }
            }
        }
    }

    suspend fun sendSignedTransaction(
        chain: ChainSpec,
        rpcUrl: String,
        privateKeyHex: String,
        fromAddress: String,
        toAddress: String,
        dataHex: String = "0x",
        valueWei: BigInteger = BigInteger.ZERO,
        explicitGasLimit: BigInteger? = null
    ): EvmTxResult {
        return try {
            val nonce = getNonce(rpcUrl, fromAddress).getOrThrow()
            val gasPrice = getGasPrice(rpcUrl).getOrThrow()
            val maxPriorityFee = gasPrice.divide(BigInteger.TEN).coerceAtLeast(BigInteger.valueOf(100_000_000L))
            val maxFee = gasPrice.multiply(BigInteger.valueOf(2)).coerceAtLeast(maxPriorityFee)
            val estGas = explicitGasLimit ?: estimateGas(rpcUrl, fromAddress, toAddress, dataHex, valueWei)
                .getOrElse { if (dataHex == "0x") BigInteger.valueOf(21_000L) else BigInteger.valueOf(450_000L) }
            val gasLimit = estGas.multiply(BigInteger.valueOf(125)).divide(BigInteger.valueOf(100))

            val (signedHex, _) = EvmCrypto.signEip1559Transaction(
                privateKeyHex = privateKeyHex,
                chainId = chain.chainId,
                nonce = nonce,
                maxPriorityFeePerGas = maxPriorityFee,
                maxFeePerGas = maxFee,
                gasLimit = gasLimit,
                toAddress = toAddress,
                valueWei = valueWei,
                dataHex = dataHex
            )
            val hash = rpcCall(rpcUrl, "eth_sendRawTransaction", JSONArray().put(signedHex))
                .getOrThrow() as? String ?: error("Empty tx hash")
            EvmTxResult.Sent(hash)
        } catch (t: Throwable) {
            EvmTxResult.Error(t.message ?: "Failed to broadcast transaction")
        }
    }

    suspend fun sendSignedDeployment(
        chain: ChainSpec,
        rpcUrl: String,
        privateKeyHex: String,
        fromAddress: String,
        initCodeHex: String
    ): EvmTxResult {
        return try {
            val nonce = getNonce(rpcUrl, fromAddress).getOrThrow()
            val gasPrice = getGasPrice(rpcUrl).getOrThrow()
            val maxPriorityFee = gasPrice.divide(BigInteger.TEN).coerceAtLeast(BigInteger.valueOf(100_000_000L))
            val maxFee = gasPrice.multiply(BigInteger.valueOf(2)).coerceAtLeast(maxPriorityFee)
            val estGas = estimateGas(rpcUrl, fromAddress, "", initCodeHex, BigInteger.ZERO)
                .getOrElse { BigInteger.valueOf(1_800_000L) }
            val gasLimit = estGas.multiply(BigInteger.valueOf(125)).divide(BigInteger.valueOf(100))

            val (signedHex, _) = EvmCrypto.signEip1559Deployment(
                privateKeyHex = privateKeyHex,
                chainId = chain.chainId,
                nonce = nonce,
                maxPriorityFeePerGas = maxPriorityFee,
                maxFeePerGas = maxFee,
                gasLimit = gasLimit,
                initCodeHex = initCodeHex
            )
            val hash = rpcCall(rpcUrl, "eth_sendRawTransaction", JSONArray().put(signedHex))
                .getOrThrow() as? String ?: error("Empty tx hash")
            EvmTxResult.Sent(hash)
        } catch (t: Throwable) {
            EvmTxResult.Error(t.message ?: "Deployment failed")
        }
    }

    suspend fun getTransactionReceipt(rpcUrl: String, txHash: String): Result<EvmReceipt?> =
        rpcCall(rpcUrl, "eth_getTransactionReceipt", JSONArray().put(txHash)).map { res ->
            val o = res as? JSONObject ?: return@map null
            val status = o.optString("status") == "0x1"
            val gasUsed = parseHexBigInt(o.optString("gasUsed"))
            val effPrice = parseHexBigInt(o.optString("effectiveGasPrice"))
            val block = o.optString("blockNumber").removePrefix("0x").toLongOrNull(16) ?: 0L
            val contractAddr = o.optString("contractAddress").takeIf { it.startsWith("0x") && it.length == 42 }
            val logs = mutableListOf<EvmLog>()
            val logArr = o.optJSONArray("logs")
            if (logArr != null) {
                for (i in 0 until logArr.length()) {
                    val lo = logArr.optJSONObject(i) ?: continue
                    val tpArr = lo.optJSONArray("topics")
                    val tpList = if (tpArr != null) List(tpArr.length()) { tpArr.optString(it) } else emptyList()
                    logs += EvmLog(
                        address = lo.optString("address"),
                        topics = tpList,
                        data = lo.optString("data"),
                        blockNumber = lo.optString("blockNumber").removePrefix("0x").toLongOrNull(16) ?: 0L
                    )
                }
            }
            EvmReceipt(status, gasUsed, effPrice, block, contractAddr, logs)
        }

    suspend fun getLogs(
        rpcUrl: String,
        address: String,
        fromBlock: Long,
        toBlock: Long,
        topics: List<String>
    ): Result<List<EvmLog>> {
        val filter = JSONObject().apply {
            put("address", address)
            put("fromBlock", "0x" + fromBlock.coerceAtLeast(0L).toString(16))
            put("toBlock", "0x" + toBlock.coerceAtLeast(0L).toString(16))
            put("topics", JSONArray(topics))
        }
        return rpcCall(rpcUrl, "eth_getLogs", JSONArray().put(filter)).map { res ->
            val arr = res as? JSONArray ?: return@map emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val tpArr = o.optJSONArray("topics")
                    val tpList = if (tpArr != null) List(tpArr.length()) { tpArr.optString(it) } else emptyList()
                    add(
                        EvmLog(
                            address = o.optString("address"),
                            topics = tpList,
                            data = o.optString("data"),
                            blockNumber = o.optString("blockNumber").removePrefix("0x").toLongOrNull(16) ?: 0L
                        )
                    )
                }
            }
        }
    }

    private fun parseHexBigInt(raw: String?): BigInteger {
        val clean = raw?.removePrefix("0x")?.removePrefix("0X").orEmpty()
        if (clean.isEmpty()) return BigInteger.ZERO
        return BigInteger(clean, 16)
    }
}

data class EvmLog(
    val address: String,
    val topics: List<String>,
    val data: String,
    val blockNumber: Long
)
