package app.flash

import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmReceipt
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.EvmTxResult
import app.flash.crypto.FlashAbi
import app.flash.crypto.LoanSizing
import app.flash.crypto.TradeAbi
import app.flash.data.ChainSpec
import app.flash.data.TokenSpec
import app.flash.execution.FlashExecutionEngine
import app.flash.scanner.ScanOpportunity
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigInteger
import java.net.ServerSocket
import java.util.Locale

/**
 * E (Round 8): execute a green deal for real on an anvil fork pinned at the block where the scanner
 * saw it. Read-only against the live chain (anvil only reads state), local test key only.
 *
 * Steps: start anvil forked from the live chain at [blockNumber] -> deploy FlashExecutor (anvil key
 * #0, allowlisted targets) -> build the exact executor calldata with the app's own engine (fresh
 * quotes, A1 full-balance steps, minProfit) -> sign and send -> wait for the receipt -> measure the
 * owner wallet's loan-token profit and gas. Returns the record; never fakes a result.
 */
object ForkGreenExecutor {
    data class Result(
        val chainId: String,
        val route: String,
        val dexes: String,
        val sizeUsd: Double,
        val scannerNetUsd: Double,
        val ethCallOk: Boolean,
        val ethCallReason: String,
        val forkBlock: Long,
        val forkStarted: Boolean = false,
        val receiptStatusOk: Boolean? = null,
        val txHash: String = "",
        val forkNetUsd: Double? = null,
        val actualProfitHuman: Double? = null,
        val actualProfitUsd: Double? = null,
        val gasUsed: String = "",
        val gasPaidUsd: Double = 0.0,
        val error: String = "",
        val quoteMs: Long = 0L,
        val buildMs: Long = 0L,
        val simMs: Long = 0L,
        val sendMs: Long = 0L,
        val receiptMs: Long = 0L
    )

    private const val ANVIL_KEY = "0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80"

    suspend fun executeOnFork(
        rpc: EvmRpcClient,
        engine: FlashExecutionEngine,
        green: ScanOpportunity,
        chain: ChainSpec,
        chainRpcUrl: String,
        blockNumber: Long,
        nativePriceUsd: Double,
        executorBytecode: String,
        slippageBps: Int,
        index: Int
    ): Result {
        val dexes = green.legSourceIds.joinToString(" → ")
        val base = Result(
            chainId = chain.id, route = green.routeLabel, dexes = dexes, sizeUsd = green.sizeUsd,
            scannerNetUsd = green.netProfitUsd, ethCallOk = false, ethCallReason = "", forkBlock = blockNumber
        )
        if (executorBytecode.length < 100) return base.copy(error = "executor creation bytecode asset missing")
        val port = freePort(18600 + index)
        val logFile = File.createTempFile("anvil-green-", ".log")
        var proc: Process? = null
        try {
            val cmd = mutableListOf(
                "anvil", "--fork-url", chainRpcUrl,
                "--chain-id", chain.chainId.toString(),
                "--port", port.toString(),
                "--compute-units-per-second", "0",
                "--silent"
            )
            if (blockNumber > 0) {
                cmd += listOf("--fork-block-number", blockNumber.toString())
            }
            proc = ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(logFile).start()
            val forkUrl = "http://127.0.0.1:$port"
            if (!waitReady(forkUrl, 60_000L)) {
                return base.copy(error = "anvil fork did not start: ${logFile.readText().take(200)}")
            }
            val started = base.copy(forkStarted = true)
            val owner = EvmCrypto.addressFromPrivateKeyHex(ANVIL_KEY)
            val initCode = FlashAbi.executorConstructorCalldata(executorBytecode, ChainRegistry.allowlistedTargetsForChain(chain.id))
            val dep = rpc.sendSignedDeployment(chain, forkUrl, ANVIL_KEY, owner, initCode)
            if (dep !is EvmTxResult.Sent) return started.copy(error = "deploy failed: $dep")
            val depRc = pollReceipt(rpc, forkUrl, dep.txHash, 60_000L) ?: return started.copy(error = "deploy not mined")
            if (!depRc.statusOk || depRc.contractAddress == null) return started.copy(error = "deploy reverted")
            val executor = depRc.contractAddress

            val token = ChainRegistry.tokensForChain(chain.id).firstOrNull {
                it.address.equals(green.tokenInAddress, ignoreCase = true)
            } ?: TokenSpec(chain.id, green.tokenInSymbol, green.tokenInSymbol, green.tokenInAddress, green.tokenInDecimals)
            val tokenUsd = if (token.isStable || green.tokenInSymbol.uppercase(Locale.US) in setOf("USDC", "USDT", "DAI", "GHO")) 1.0 else nativePriceUsd
            val ownerBefore = erc20Balance(rpc, forkUrl, green.tokenInAddress, owner)

            val t0 = System.currentTimeMillis()
            // Fresh build against the pinned fork. Aggregator APIs can answer 429 after a long live
            // scan; back off and retry a few times before recording a failure.
            var builtRes: kotlin.Result<Pair<FlashAbi.LenderKind, String>>? = null
            var buildErr = ""
            for (attempt in 0 until 4) {
                builtRes = engine.buildExecutorCall(green, chain, forkUrl, nativePriceUsd, executor, owner, slippageBps)
                if (builtRes.isSuccess) break
                buildErr = builtRes.exceptionOrNull()?.message?.take(200) ?: "error"
                if (buildErr.contains("429") || buildErr.contains("rate", ignoreCase = true)) {
                    delay(4_000L * (attempt + 1))
                } else break
            }
            val built = builtRes?.getOrNull() ?: return started.copy(error = "build failed: $buildErr")
            val calldata = built.second
            val tBuild = System.currentTimeMillis()
            // eth_call on the fork (exact tx, before send).
            val call = rpc.ethCall(forkUrl, executor, calldata, from = owner, gasLimit = 8_000_000L)
            val tSim = System.currentTimeMillis()
            if (call.isFailure) {
                return started.copy(
                    ethCallOk = false,
                    ethCallReason = call.exceptionOrNull()?.message?.take(200) ?: "reverted",
                    error = "eth_call reverted on fork: " + (call.exceptionOrNull()?.message?.take(300) ?: "reverted") + " executor=$executor owner=$owner steps=${built.first} calldataBytes=${(calldata.length - 2) / 2}",
                    quoteMs = tBuild - t0, simMs = tSim - tBuild
                )
            }
            val nonceBefore = rpc.getNonce(forkUrl, owner).getOrNull()
            val tx = rpc.sendSignedTransaction(chain, forkUrl, ANVIL_KEY, owner, executor, calldata, BigInteger.ZERO, BigInteger.valueOf(4_000_000L))
            val hash = when (tx) {
                is EvmTxResult.Sent -> tx.txHash
                is EvmTxResult.Error -> {
                    val msg = tx.message
                    if (msg.contains("timeout", ignoreCase = true) && nonceBefore != null) {
                        val end = System.currentTimeMillis() + 90_000L
                        var recovered = ""
                        while (System.currentTimeMillis() < end && recovered.isEmpty()) {
                            val nonceNow = rpc.getNonce(forkUrl, owner).getOrNull()
                            if (nonceNow != null && nonceBefore != null && nonceNow > nonceBefore) {
                                recovered = receiptHashByNonce(rpc, forkUrl, owner, nonceBefore) ?: ""
                            }
                            if (recovered.isEmpty()) delay(500L)
                        }
                        if (recovered.isEmpty()) {
                            val tail = runCatching { logFile.takeIf { it.exists() }?.readText()?.takeLast(600).orEmpty() }.getOrDefault("")
                            return started.copy(ethCallOk = true, ethCallReason = "ok", error = "send failed: $tx anvilAlive=${proc?.isAlive} anvilTail=$tail")
                        }
                        recovered
                    } else {
                        val tail = runCatching { logFile.takeIf { it.exists() }?.readText()?.takeLast(600).orEmpty() }.getOrDefault("")
                        return started.copy(ethCallOk = true, ethCallReason = "ok", error = "send failed: $tx anvilAlive=${proc?.isAlive} anvilTail=$tail")
                    }
                }
            }
            val tSend = System.currentTimeMillis()
            var resolvedHash = hash
            var rc = pollReceipt(rpc, forkUrl, resolvedHash, 90_000L)
            if (rc == null && nonceBefore != null) {
                // Arbitrum anvil can mine the tx but the hash/receipt lookup can lag or mismatch; recover by nonce.
                val recoverEnd = System.currentTimeMillis() + 90_000L
                while (System.currentTimeMillis() < recoverEnd && rc == null) {
                    val h = receiptHashByNonce(rpc, forkUrl, owner, nonceBefore)
                    if (h != null) {
                        resolvedHash = h
                        rc = pollReceipt(rpc, forkUrl, resolvedHash, 30_000L)
                    }
                    if (rc == null) delay(500L)
                }
            }
            val tReceipt = System.currentTimeMillis()
            if (rc == null) {
                val tail = runCatching { logFile.takeIf { it.exists() }?.readText()?.takeLast(800).orEmpty() }.getOrDefault("")
                return started.copy(ethCallOk = true, ethCallReason = "ok", txHash = resolvedHash, error = "receipt not mined anvilAlive=${proc?.isAlive} anvilTail=$tail")
            }
            val ownerAfter = erc20Balance(rpc, forkUrl, green.tokenInAddress, owner)
            val profitHuman = LoanSizing.rawToHuman(ownerAfter.subtract(ownerBefore), green.tokenInDecimals)
            val gasUsd = app.flash.execution.ExecutionMath.gasUsd(
                rc.gasUsed.toLong(), rc.effectiveGasPrice, nativePriceUsd
            )
            return started.copy(
                ethCallOk = true,
                ethCallReason = "ok",
                receiptStatusOk = rc.statusOk,
                txHash = resolvedHash,
                forkNetUsd = profitHuman * tokenUsd,
                actualProfitHuman = profitHuman,
                actualProfitUsd = profitHuman * tokenUsd,
                gasUsed = rc.gasUsed.toString(),
                gasPaidUsd = gasUsd,
                quoteMs = tBuild - t0, buildMs = 0L, simMs = tSim - tBuild,
                sendMs = tSend - tSim, receiptMs = tReceipt - tSend
            )
        } catch (e: Exception) {
            return base.copy(error = e.message?.take(200) ?: e::class.simpleName ?: "error")
        } finally {
            runCatching { proc?.destroyForcibly() }
            runCatching { logFile.delete() }
        }
    }


    private suspend fun receiptHashByNonce(rpc: EvmRpcClient, forkUrl: String, from: String, nonce: BigInteger): String? {
        val bn = rpc.getBlockNumber(forkUrl).getOrNull() ?: return null
        for (b in bn downTo (bn - 80).coerceAtLeast(0L)) {
            val body = org.json.JSONArray().put(org.json.JSONObject().apply {
                put("jsonrpc", "2.0"); put("id", 1); put("method", "eth_getBlockByNumber")
                put("params", org.json.JSONArray().put("0x" + java.lang.Long.toHexString(b)).put(true))
            }).toString()
            val block = runCatching {
                val req = okhttp3.Request.Builder().url(forkUrl)
                    .post(body.toRequestBody("application/json".toMediaType())).build()
                okhttp3.OkHttpClient().newCall(req).execute().use { it.body?.string().orEmpty() }
            }.getOrNull() ?: continue
            val obj = runCatching { org.json.JSONObject(block).optJSONObject("result") }.getOrNull() ?: continue
            val txs = obj.optJSONArray("transactions") ?: continue
            for (i in 0 until txs.length()) {
                val t = txs.optJSONObject(i) ?: continue
                if (!t.optString("from").equals(from, ignoreCase = true)) continue
                val n = t.optString("nonce").removePrefix("0x")
                val txNonce = if (n.isEmpty()) BigInteger.ZERO else BigInteger(n, 16)
                if (txNonce == nonce) {
                    val hash = t.optString("hash")
                    if (hash.startsWith("0x")) return hash
                }
            }
        }
        return null
    }

    private fun freePort(preferred: Int): Int {
        for (p in preferred until preferred + 200) {
            runCatching { ServerSocket(p).use { return p } }
        }
        ServerSocket(0).use { return it.localPort }
    }

    private fun waitReady(rpcUrl: String, timeoutMs: Long): Boolean {
        val body = JSONArray().put(JSONObject().apply {
            put("jsonrpc", "2.0"); put("id", 1); put("method", "eth_blockNumber"); put("params", JSONArray())
        }).toString()
        val client = OkHttpClient()
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val ok = runCatching {
                val req = okhttp3.Request.Builder().url(rpcUrl).post(body.toRequestBody("application/json".toMediaType())).build()
                client.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (ok) return true
            Thread.sleep(500L)
        }
        return false
    }

    private suspend fun erc20Balance(rpc: EvmRpcClient, rpcUrl: String, token: String, account: String): BigInteger =
        TradeAbi.words(rpc.ethCall(rpcUrl, token, TradeAbi.erc20BalanceOf(account)).getOrNull()).firstOrNull() ?: BigInteger.ZERO

    private suspend fun pollReceipt(rpc: EvmRpcClient, rpcUrl: String, hash: String, timeoutMs: Long): EvmReceipt? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val r = rpc.getTransactionReceipt(rpcUrl, hash).getOrNull()
            if (r != null) return r
            delay(300L)
        }
        return null
    }
}
