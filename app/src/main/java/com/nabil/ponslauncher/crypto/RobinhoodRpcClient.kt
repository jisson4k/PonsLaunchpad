package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.RpcEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

sealed class TxBroadcastResult {
    data class Success(val txHash: String, val gasCostEth: Double, val usedRpcUrl: String) : TxBroadcastResult()
    data class Error(val message: String, val isHttp429: Boolean = false) : TxBroadcastResult()
}

data class RpcTestResult(
    val ok: Boolean,
    val latencyMs: Int? = null,
    val latestBlock: Long? = null,
    val chainId: Long? = null,
    val error: String? = null
)

data class TxReceiptResult(
    val confirmed: Boolean,
    val failed: Boolean,
    val blockNumber: Long? = null,
    val gasUsed: BigInteger? = null,
    val effectiveGasPrice: BigInteger? = null
)

data class BuybackVaultSnapshot(
    val totalLockedWei: BigInteger,
    val totalReleasedWei: BigInteger,
    val vestedAmountWei: BigInteger,
    val releasableWei: BigInteger,
    val vestingStartEpoch: Long
)

data class PendingHookFeesSnapshot(
    val pendingFeesWei: BigInteger,
    val pendingCreatorTaxWei: BigInteger
)

enum class FeeRecipientSimStatus {
    SUPPORTED,
    UNAVAILABLE,
    ERROR
}

data class FeeRecipientSimResult(
    val status: FeeRecipientSimStatus,
    val reason: String? = null
)

private class Http429Exception(message: String) : IOException(message)

private class RpcErrorException(
    val code: Int,
    override val message: String,
    val data: String?
) : IllegalStateException(message)

/**
 * Real JSON-RPC client for Robinhood Chain (chain ID 4663 / 0x1237).
 * Supports timed eth_blockNumber + eth_chainId validation, auto-fallback on network errors
 * or HTTP 429, factory/escrow/buyback reads, and local EIP-1559 transaction signing.
 */
class RobinhoodRpcClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val reqId = AtomicInteger(1)
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    /** Verifies both eth_chainId == 0x1237 (4663) and timed eth_blockNumber. */
    suspend fun testEndpoint(rpcUrl: String): RpcTestResult = withContext(Dispatchers.IO) {
        try {
            val chainHex = rpcCallRaw(rpcUrl, "eth_chainId", JSONArray())
            val chainId = parseHexBigInt(chainHex)?.toLong()
            if (chainId != PonsContractsConfig.CHAIN_ID) {
                return@withContext RpcTestResult(
                    ok = false,
                    chainId = chainId,
                    error = "Wrong chain ID (${chainId ?: "unknown"}). Expected ${PonsContractsConfig.CHAIN_ID} (Robinhood Chain)."
                )
            }
            val startNs = System.nanoTime()
            val blockHex = rpcCallRaw(rpcUrl, "eth_blockNumber", JSONArray())
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
            val block = parseHexBigInt(blockHex)?.toLong()
                ?: return@withContext RpcTestResult(ok = false, error = "Invalid eth_blockNumber response")
            RpcTestResult(ok = true, latencyMs = elapsedMs, latestBlock = block, chainId = chainId)
        } catch (e: Http429Exception) {
            RpcTestResult(ok = false, error = "Rate limited (HTTP 429)")
        } catch (e: Exception) {
            RpcTestResult(ok = false, error = e.message?.take(120) ?: "Unreachable")
        }
    }

    suspend fun getEthBalanceWei(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        address: String
    ): Result<BigInteger> = withFallback(endpoints, activeRpcId, autoFallback) { url ->
        val params = JSONArray().put(address).put("latest")
        val hex = rpcCallRaw(url, "eth_getBalance", params)
        parseHexBigInt(hex) ?: throw IOException("Invalid eth_getBalance response")
    }

    suspend fun getEthBalance(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        address: String
    ): Result<Double> = getEthBalanceWei(endpoints, activeRpcId, autoFallback, address).map { wei ->
        weiToEth(wei)
    }

    suspend fun ethCall(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        to: String,
        dataHex: String,
        from: String? = null
    ): Result<String> = withFallback(endpoints, activeRpcId, autoFallback) { url ->
        val callObj = JSONObject().put("to", to).put("data", dataHex)
        if (!from.isNullOrBlank()) callObj.put("from", from)
        val params = JSONArray().put(callObj).put("latest")
        rpcCallRaw(url, "eth_call", params)
    }

    /**
     * Many eth_calls in ONE HTTP request (JSON-RPC batch). Each entry is (to, data).
     * A call that reverts yields null in its slot; transport errors fall back to the next RPC.
     * If a node rejects batching, the calls are made one by one on that node.
     */
    suspend fun ethCallBatch(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        calls: List<Pair<String, String>>,
        from: String? = null
    ): Result<List<String?>> {
        if (calls.isEmpty()) return Result.success(emptyList())
        return withFallback(endpoints, activeRpcId, autoFallback) { url ->
            val out = ArrayList<String?>(calls.size)
            calls.chunked(40).forEach { chunk -> out.addAll(batchChunk(url, chunk, from)) }
            out
        }
    }

    private fun batchChunk(url: String, chunk: List<Pair<String, String>>, from: String?): List<String?> {
        val baseId = reqId.getAndAdd(chunk.size)
        val arr = JSONArray()
        chunk.forEachIndexed { i, (to, data) ->
            val callObj = JSONObject().put("to", to).put("data", data)
            if (!from.isNullOrBlank()) callObj.put("from", from)
            arr.put(
                JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", baseId + i)
                    .put("method", "eth_call")
                    .put("params", JSONArray().put(callObj).put("latest"))
            )
        }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "PonsLauncher/1.0 (Android)")
            .post(arr.toString().toRequestBody(jsonMedia))
            .build()
        val text = http.newCall(request).execute().use { resp ->
            val t = resp.body?.string().orEmpty()
            if (resp.code == 429) throw Http429Exception("HTTP 429 rate limited")
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${t.take(120)}")
            t
        }
        val parsed = runCatching { JSONArray(text) }.getOrNull()
        if (parsed == null) {
            // Node does not support batching: one by one.
            return chunk.map { (to, data) ->
                val callObj = JSONObject().put("to", to).put("data", data)
                if (!from.isNullOrBlank()) callObj.put("from", from)
                try {
                    rpcCallRaw(url, "eth_call", JSONArray().put(callObj).put("latest"))
                } catch (e: RpcErrorException) {
                    null
                }
            }
        }
        val byId = HashMap<Int, String?>()
        for (i in 0 until parsed.length()) {
            val o = parsed.optJSONObject(i) ?: continue
            val id = o.optInt("id", -1)
            val ok = o.has("result") && !o.isNull("result") && !(o.has("error") && !o.isNull("error"))
            byId[id] = if (ok) o.optString("result", "") else null
        }
        return chunk.indices.map { byId[baseId + it] }
    }

    /** Worst-case max fee per gas the signer will use (2 x baseFee + tip), for "Max" amounts. */
    suspend fun maxFeePerGasWei(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean
    ): Result<BigInteger> = withFallback(endpoints, activeRpcId, autoFallback) { url ->
        val tip = parseHexBigInt(rpcCallRaw(url, "eth_maxPriorityFeePerGas", JSONArray())) ?: BigInteger.valueOf(1_000_000L)
        val block = rpcCallJsonObject(url, "eth_getBlockByNumber", JSONArray().put("latest").put(false))
        val baseFee = block?.optString("baseFeePerGas")?.let { parseHexBigInt(it) } ?: BigInteger.valueOf(10_000_000L)
        baseFee.multiply(BigInteger.valueOf(2)).add(tip)
    }

    /**
     * eth_call simulation of a transaction. Success returns the raw return data;
     * a revert fails with a readable reason (Error(string) or known custom error).
     */
    suspend fun simulateCall(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        from: String,
        to: String,
        dataHex: String,
        valueWei: BigInteger = BigInteger.ZERO
    ): Result<String> = withFallback(endpoints, activeRpcId, autoFallback) { url ->
        val callObj = JSONObject().put("from", from).put("to", to).put("data", dataHex)
        if (valueWei > BigInteger.ZERO) callObj.put("value", "0x${valueWei.toString(16)}")
        try {
            rpcCallRaw(url, "eth_call", JSONArray().put(callObj).put("latest"))
        } catch (e: RpcErrorException) {
            throw IllegalStateException(TradeAbi.decodeRevert(e.data, e.message))
        }
    }

    /**
     * Runtime static eth_call simulation of transferCreatorFeeRecipient(token, newRecipient)
     * from the current recipient address. Disables the UI if the node reverts with an
     * unknown-function/selector error or empty execution revert.
     */
    suspend fun simulateTransferFeeRecipient(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        fromAddress: String,
        tokenAddress: String,
        probeRecipient: String = "0x000000000000000000000000000000000000dEaD"
    ): FeeRecipientSimResult {
        val callData = runCatching {
            EvmCrypto.encodeTransferFeeRecipientCall(tokenAddress, probeRecipient)
        }.getOrElse {
            return FeeRecipientSimResult(FeeRecipientSimStatus.ERROR, it.message ?: "Invalid token address")
        }
        val res = ethCall(
            endpoints = endpoints,
            activeRpcId = activeRpcId,
            autoFallback = autoFallback,
            to = PonsContractsConfig.FACTORY_PROXY,
            dataHex = callData,
            from = fromAddress.takeIf { PonsContractsConfig.isValidAddress(it) }
        )
        return res.fold(
            onSuccess = { FeeRecipientSimResult(FeeRecipientSimStatus.SUPPORTED) },
            onFailure = { err ->
                if (err is RpcErrorException) {
                    val msg = err.message.lowercase()
                    val dataClean = err.data?.trim().orEmpty()
                    val hasRevertData = dataClean.startsWith("0x") && dataClean.length >= 10
                    val unknownFn = msg.contains("selector") ||
                        msg.contains("unrecognized") ||
                        msg.contains("unknown function") ||
                        msg.contains("method not found") ||
                        msg.contains("does not exist") ||
                        msg.contains("invalid opcode") ||
                        (msg.contains("revert") && !hasRevertData)
                    if (unknownFn) {
                        FeeRecipientSimResult(FeeRecipientSimStatus.UNAVAILABLE, "Not available yet")
                    } else if (hasRevertData) {
                        // Function selector matched and reverted with an encoded contract error
                        FeeRecipientSimResult(FeeRecipientSimStatus.SUPPORTED, err.message)
                    } else {
                        FeeRecipientSimResult(FeeRecipientSimStatus.UNAVAILABLE, "Not available yet")
                    }
                } else {
                    FeeRecipientSimResult(FeeRecipientSimStatus.ERROR, err.message ?: "RPC check failed")
                }
            }
        )
    }

    /** Reads memeHook(), feeEscrow(), buybackVault(), and locker() from the verified factory proxy. */
    suspend fun resolveFactoryContracts(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean
    ): Result<PonsContractsConfig.ResolvedContracts> = withFallback(endpoints, activeRpcId, autoFallback) { url ->
        fun readAddr(fn: String): String {
            val callObj = JSONObject()
                .put("to", PonsContractsConfig.FACTORY_PROXY)
                .put("data", EvmCrypto.encodeNoArgAddressCall(fn))
            val res = rpcCallRaw(url, "eth_call", JSONArray().put(callObj).put("latest"))
            return EvmCrypto.decodeSingleAddress(res)
                ?: throw IOException("Factory returned invalid address for $fn()")
        }
        val memeHook = readAddr(PonsContractsConfig.FactoryAbi.MEME_HOOK)
        val feeEscrow = readAddr(PonsContractsConfig.FactoryAbi.FEE_ESCROW)
        val buybackVault = readAddr(PonsContractsConfig.FactoryAbi.BUYBACK_VAULT)
        val locker = readAddr(PonsContractsConfig.FactoryAbi.LOCKER)
        PonsContractsConfig.ResolvedContracts(
            memeHook = memeHook,
            feeEscrow = feeEscrow,
            buybackVault = buybackVault,
            locker = locker,
            resolvedAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun readHookOf(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        tokenAddress: String
    ): Result<String?> = ethCall(
        endpoints,
        activeRpcId,
        autoFallback,
        PonsContractsConfig.FACTORY_PROXY,
        EvmCrypto.encodeAddressToAddressCall(PonsContractsConfig.FactoryAbi.HOOK_OF, tokenAddress)
    ).map { EvmCrypto.decodeSingleAddress(it) }

    suspend fun readEscrowEthBalanceWei(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        feeEscrow: String,
        walletAddress: String
    ): Result<BigInteger> = ethCall(
        endpoints,
        activeRpcId,
        autoFallback,
        feeEscrow,
        EvmCrypto.encodeBalanceOfCall(walletAddress)
    ).map { EvmCrypto.decodeSingleUint256(it) ?: BigInteger.ZERO }

    suspend fun readEscrowTokenBalanceWei(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        feeEscrow: String,
        walletAddress: String,
        tokenAddress: String
    ): Result<BigInteger> = ethCall(
        endpoints,
        activeRpcId,
        autoFallback,
        feeEscrow,
        EvmCrypto.encodeBalanceOfTokenCall(walletAddress, tokenAddress)
    ).map { EvmCrypto.decodeSingleUint256(it) ?: BigInteger.ZERO }

    suspend fun readBuybackVault(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        buybackVault: String,
        tokenAddress: String
    ): Result<BuybackVaultSnapshot> = withFallback(endpoints, activeRpcId, autoFallback) { url ->
        fun readUint(fn: String): BigInteger {
            val callObj = JSONObject()
                .put("to", buybackVault)
                .put("data", EvmCrypto.encodeVaultReadCall(fn, tokenAddress))
            val res = rpcCallRaw(url, "eth_call", JSONArray().put(callObj).put("latest"))
            return EvmCrypto.decodeSingleUint256(res) ?: BigInteger.ZERO
        }
        BuybackVaultSnapshot(
            totalLockedWei = readUint(PonsContractsConfig.BuybackVaultAbi.TOTAL_LOCKED),
            totalReleasedWei = readUint(PonsContractsConfig.BuybackVaultAbi.TOTAL_RELEASED),
            vestedAmountWei = readUint(PonsContractsConfig.BuybackVaultAbi.VESTED_AMOUNT),
            releasableWei = readUint(PonsContractsConfig.BuybackVaultAbi.RELEASABLE),
            vestingStartEpoch = readUint(PonsContractsConfig.BuybackVaultAbi.VESTING_START).toLong()
        )
    }

    /** Reads pendingFees(poolId, currency) and pendingCreatorTax(poolId, currency) from a token's hook. */
    suspend fun readPendingHookFees(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        hookAddress: String,
        poolIdHex: String,
        currencyAddress: String
    ): Result<PendingHookFeesSnapshot> = withFallback(endpoints, activeRpcId, autoFallback) { url ->
        fun readUint(dataHex: String): BigInteger {
            val callObj = JSONObject()
                .put("to", hookAddress)
                .put("data", dataHex)
            val res = rpcCallRaw(url, "eth_call", JSONArray().put(callObj).put("latest"))
            return EvmCrypto.decodeSingleUint256(res)
                ?: throw IOException("Hook returned invalid uint256")
        }
        val feesData = EvmCrypto.encodePendingFeesCall(poolIdHex, currencyAddress)
        val taxData = EvmCrypto.encodePendingCreatorTaxCall(poolIdHex, currencyAddress)
        PendingHookFeesSnapshot(
            pendingFeesWei = readUint(feesData),
            pendingCreatorTaxWei = readUint(taxData)
        )
    }

    /**
     * Full EIP-1559 transaction pipeline:
     * eth_getTransactionCount("pending") -> eth_estimateGas (+20%) ->
     * eth_maxPriorityFeePerGas + eth_getBlockByNumber("latest") baseFee ->
     * ETH balance check -> local web3j signing -> eth_sendRawTransaction.
     */
    suspend fun sendSignedTransaction(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        privateKeyHex: String,
        fromAddress: String,
        toAddress: String,
        dataHex: String,
        valueWei: BigInteger = BigInteger.ZERO
    ): TxBroadcastResult = withContext(Dispatchers.IO) {
        val ordered = orderedEndpoints(endpoints, activeRpcId, autoFallback)
        if (ordered.isEmpty()) {
            return@withContext TxBroadcastResult.Error("No RPC endpoint configured.")
        }

        var lastError = "Failed to send transaction."
        for (ep in ordered) {
            try {
                // 1. Chain ID guard
                val chainId = parseHexBigInt(rpcCallRaw(ep.url, "eth_chainId", JSONArray()))?.toLong()
                if (chainId != PonsContractsConfig.CHAIN_ID) {
                    return@withContext TxBroadcastResult.Error(
                        "RPC ${ep.name} returned wrong chain ID (${chainId ?: "unknown"}). Expected 4663."
                    )
                }

                // 2. Nonce (pending)
                val nonceHex = rpcCallRaw(ep.url, "eth_getTransactionCount", JSONArray().put(fromAddress).put("pending"))
                val nonce = parseHexBigInt(nonceHex) ?: throw IOException("Could not read wallet nonce.")

                // 3. Estimate gas + 20% margin
                val callObj = JSONObject()
                    .put("from", fromAddress)
                    .put("to", toAddress)
                    .put("data", dataHex)
                if (valueWei > BigInteger.ZERO) {
                    callObj.put("value", "0x${valueWei.toString(16)}")
                }
                val estHex = rpcCallRaw(ep.url, "eth_estimateGas", JSONArray().put(callObj))
                val estGas = parseHexBigInt(estHex) ?: throw IOException("Could not estimate gas.")
                val gasLimit = estGas.multiply(BigInteger.valueOf(120)).divide(BigInteger.valueOf(100))

                // 4. EIP-1559 fee parameters from node
                val tipHex = rpcCallRaw(ep.url, "eth_maxPriorityFeePerGas", JSONArray())
                val tip = parseHexBigInt(tipHex) ?: BigInteger.valueOf(1_000_000L)
                val blockJson = rpcCallJsonObject(ep.url, "eth_getBlockByNumber", JSONArray().put("latest").put(false))
                val baseFee = blockJson?.optString("baseFeePerGas")?.let { parseHexBigInt(it) }
                    ?: BigInteger.valueOf(10_000_000L)
                val maxFeePerGas = baseFee.multiply(BigInteger.valueOf(2)).add(tip)

                // 5. Verify wallet ETH covers max possible gas + value
                val balHex = rpcCallRaw(ep.url, "eth_getBalance", JSONArray().put(fromAddress).put("latest"))
                val balanceWei = parseHexBigInt(balHex) ?: BigInteger.ZERO
                val requiredWei = gasLimit.multiply(maxFeePerGas).add(valueWei)
                if (balanceWei < requiredWei) {
                    val have = String.format(java.util.Locale.US, "%.6f", weiToEth(balanceWei))
                    val need = String.format(java.util.Locale.US, "%.6f", weiToEth(requiredWei))
                    return@withContext TxBroadcastResult.Error(
                        "Insufficient ETH for gas on Robinhood Chain. Have $have ETH, need ~$need ETH."
                    )
                }

                // 6. Sign locally via web3j
                val (rawTxHex, localHash) = EvmCrypto.signEip1559Transaction(
                    privateKeyHex = privateKeyHex,
                    chainId = PonsContractsConfig.CHAIN_ID,
                    nonce = nonce,
                    maxPriorityFeePerGas = tip,
                    maxFeePerGas = maxFeePerGas,
                    gasLimit = gasLimit,
                    toAddress = toAddress,
                    valueWei = valueWei,
                    dataHex = dataHex
                )

                // 7. Broadcast
                val sentHash = rpcCallRaw(ep.url, "eth_sendRawTransaction", JSONArray().put(rawTxHex))
                val finalHash = if (sentHash.startsWith("0x")) sentHash else localHash
                val estCostEth = weiToEth(estGas.multiply(baseFee.add(tip)))
                return@withContext TxBroadcastResult.Success(finalHash, estCostEth, ep.url)
            } catch (e: Http429Exception) {
                lastError = "RPC ${ep.name} rate limited (HTTP 429)."
                continue
            } catch (e: IOException) {
                lastError = e.message ?: "Network error contacting ${ep.name}."
                continue
            } catch (e: Exception) {
                return@withContext TxBroadcastResult.Error(e.message ?: "Transaction failed.")
            }
        }
        TxBroadcastResult.Error(lastError)
    }

    suspend fun getTransactionReceipt(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        txHash: String
    ): TxReceiptResult? = withContext(Dispatchers.IO) {
        val ordered = orderedEndpoints(endpoints, activeRpcId, autoFallback)
        for (ep in ordered) {
            try {
                val receipt = rpcCallJsonObject(ep.url, "eth_getTransactionReceipt", JSONArray().put(txHash))
                    ?: return@withContext null
                val statusHex = receipt.optString("status", "")
                val blockNum = parseHexBigInt(receipt.optString("blockNumber", ""))?.toLong()
                val gasUsed = parseHexBigInt(receipt.optString("gasUsed", ""))
                val effPrice = parseHexBigInt(receipt.optString("effectiveGasPrice", ""))
                return@withContext when (statusHex.lowercase()) {
                    "0x1" -> TxReceiptResult(true, false, blockNum, gasUsed, effPrice)
                    "0x0" -> TxReceiptResult(false, true, blockNum, gasUsed, effPrice)
                    else -> null
                }
            } catch (_: IOException) {
                continue
            }
        }
        null
    }

    private suspend fun <T> withFallback(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean,
        block: (String) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        val ordered = orderedEndpoints(endpoints, activeRpcId, autoFallback)
        if (ordered.isEmpty()) return@withContext Result.failure(IOException("No RPC endpoint configured"))
        var lastEx: Exception = IOException("All RPC endpoints failed")
        for (ep in ordered) {
            try {
                return@withContext Result.success(block(ep.url))
            } catch (e: Http429Exception) {
                lastEx = e
            } catch (e: IOException) {
                lastEx = e
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
        }
        Result.failure(lastEx)
    }

    private fun orderedEndpoints(
        endpoints: List<RpcEndpoint>,
        activeRpcId: String,
        autoFallback: Boolean
    ): List<RpcEndpoint> {
        val active = endpoints.firstOrNull { it.id == activeRpcId } ?: endpoints.firstOrNull()
        if (active == null) return emptyList()
        return if (autoFallback) listOf(active) + endpoints.filter { it.id != active.id } else listOf(active)
    }

    private fun rpcCallRaw(rpcUrl: String, method: String, params: JSONArray): String {
        val json = executeRpc(rpcUrl, method, params)
        if (json.has("error") && !json.isNull("error")) {
            val errObj = json.optJSONObject("error")
            val code = errObj?.optInt("code", -1) ?: -1
            val msg = errObj?.optString("message")?.ifBlank { null } ?: "RPC error"
            val data = if (errObj != null && errObj.has("data") && !errObj.isNull("data")) {
                errObj.optString("data").takeIf { it.isNotBlank() }
            } else null
            throw RpcErrorException(code, msg, data)
        }
        return json.optString("result", "")
    }

    private fun rpcCallJsonObject(rpcUrl: String, method: String, params: JSONArray): JSONObject? {
        val json = executeRpc(rpcUrl, method, params)
        if (json.has("error") && !json.isNull("error")) {
            val errObj = json.optJSONObject("error")
            val code = errObj?.optInt("code", -1) ?: -1
            val msg = errObj?.optString("message") ?: "RPC error"
            val data = if (errObj != null && errObj.has("data") && !errObj.isNull("data")) {
                errObj.optString("data").takeIf { it.isNotBlank() }
            } else null
            throw RpcErrorException(code, msg, data)
        }
        return if (json.isNull("result")) null else json.optJSONObject("result")
    }

    private fun executeRpc(rpcUrl: String, method: String, params: JSONArray): JSONObject {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", reqId.getAndIncrement())
            put("method", method)
            put("params", params)
        }.toString()
        val request = Request.Builder()
            .url(rpcUrl)
            .header("User-Agent", "PonsLauncher/1.0 (Android)")
            .post(body.toRequestBody(jsonMedia))
            .build()
        http.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 429) throw Http429Exception("HTTP 429 rate limited")
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${text.take(120)}")
            return JSONObject(text)
        }
    }

    companion object {
        private val WEI_PER_ETH = BigDecimal("1000000000000000000")

        fun weiToEth(wei: BigInteger): Double =
            BigDecimal(wei).divide(WEI_PER_ETH).toDouble()

        fun weiToUnits(wei: BigInteger, decimals: Int = 18): Double =
            BigDecimal(wei).divide(BigDecimal.TEN.pow(decimals)).toDouble()

        fun parseHexBigInt(hex: String?): BigInteger? {
            if (hex.isNullOrBlank()) return null
            val clean = hex.trim().removePrefix("0x").removePrefix("0X")
            if (clean.isEmpty()) return BigInteger.ZERO
            return runCatching { BigInteger(clean, 16) }.getOrNull()
        }
    }
}
