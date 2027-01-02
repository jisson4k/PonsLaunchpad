package app.flash

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmReceipt
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.EvmTxResult
import app.flash.crypto.FlashAbi
import app.flash.crypto.TradeAbi
import app.flash.crypto.UniswapV3
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.data.PriceService
import app.flash.execution.ExecutionContext
import app.flash.execution.FlashExecutionEngine
import app.flash.scanner.FlashScanner
import app.flash.scanner.ScanRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigInteger
import java.util.Locale

/**
 * W5.3: speed proof. On an anvil fork (Base or Arbitrum), forces a real green with a pool skew,
 * then runs the real send pipeline (quote -> build -> simulate -> sign -> send -> receipt)
 * SPEED_RUNS times and writes p50/p95 per stage to speed-proof/speed-<chain>.md.
 * Skipped unless SPEED_PROOF=1 and SPEED_RPC_URL is set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeedProofTest {

    @Test
    fun measurePipelineStageTimings() = runBlocking {
        assumeTrue("Set SPEED_PROOF=1", System.getenv("SPEED_PROOF") == "1")
        val rpcUrl = System.getenv("SPEED_RPC_URL")?.trim().orEmpty()
        assumeTrue("Set SPEED_RPC_URL to an anvil fork", rpcUrl.startsWith("http"))
        val chainId = System.getenv("SPEED_CHAIN")?.trim()?.takeIf { it.isNotEmpty() } ?: "base"
        val runs = System.getenv("SPEED_RUNS")?.toIntOrNull()?.coerceIn(1, 20) ?: 5
        val chain = ChainRegistry.chainById(chainId)
        val key = "0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80"
        val owner = EvmCrypto.addressFromPrivateKeyHex(key)
        val rpc = EvmRpcClient()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytecode = runCatching { context.assets.open("flash_executor.bin").bufferedReader().use { it.readText().trim() } }.getOrDefault("")
        assumeTrue("flash_executor.bin needed", bytecode.startsWith("0x") && bytecode.length > 100)
        val weth = ChainRegistry.tokensForChain(chainId).first { it.symbol == "WETH" }.address
        val usdc = ChainRegistry.tokensForChain(chainId).first { it.symbol == "USDC" }.address
        // Explicit SwapRouter02: routersForChain also lists v2 routers that lack exactInputSingle.
        val router = ChainRegistry.swapRouter02ForChain(chainId)
        assertTrue("No verified SwapRouter02 for $chainId", router.startsWith("0x") && router.length == 42)
        // Liquid WETH/USDC fee tier: Arbitrum 0.05% (500), Ethereum/Base 0.30% (3000).
        val skewFee = if (chainId == "arb") 500 else 3000

        anvilSetBalance(rpcUrl, owner, "0x21e19e0c9bab2400000")
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, ChainRegistry.allowlistedTargetsForChain(chainId))
        val dep = rpc.sendSignedDeployment(chain, rpcUrl, key, owner, initCode)
        assertTrue("deploy send failed: $dep", dep is EvmTxResult.Sent)
        val depRc = pollReceipt(rpc, rpcUrl, (dep as EvmTxResult.Sent).txHash, 60_000L)
        assertNotNull("deploy not mined", depRc)
        assertTrue("deploy reverted", depRc!!.statusOk)
        val executor = depRc.contractAddress!!
        val skewWeth = System.getenv("SPEED_SKEW_WETH")?.trim()?.takeIf { it.isNotEmpty() }
            ?: when (chainId) { "arb" -> "350"; "eth" -> "600"; else -> "1200" }
        val skewAmount = BigInteger(skewWeth).multiply(BigInteger.TEN.pow(18))
        wrapEth(rpc, chain, rpcUrl, key, owner, weth, skewAmount)
        val approve = "0x095ea7b3" + TradeAbi.wordAddr(router) + TradeAbi.word(BigInteger.valueOf(2).pow(256).subtract(BigInteger.ONE))
        sendAndWait(rpc, chain, rpcUrl, key, owner, weth, approve, BigInteger.ZERO, 200_000L)
        // Initial skew and a real scanner green (verified with eth_call on the fork).
        sendAndWait(rpc, chain, rpcUrl, key, owner, router, UniswapV3.exactInputSingleData(weth, usdc, skewFee, owner, skewAmount, BigInteger.ZERO), BigInteger.ZERO, 2_000_000L)
        val request = ScanRequest(
            enabledChainIds = setOf(chainId), strategies = setOf(FlashStrategy.ARBITRAGE), rpcUrls = mapOf(chainId to rpcUrl),
            slippageBps = FlashSettings.AUTO_SLIPPAGE_BPS, cycleDeadlineMs = if (chainId == "arb") 180_000L else 45_000L,
            walletAddress = owner, executorByChain = mapOf(chainId to executor), allowAggregators = false
        )
        var deal: app.flash.scanner.Deal? = null
        val speedDiag = StringBuilder()
        for (i in 0 until 6) {
            // Fresh scanner each attempt keeps the first job (wrapped native / USDC) under test.
            val scanner = FlashScanner()
            val deals = runCatching { scanner.scan(request).toList() }.getOrElse { err ->
                speedDiag.appendLine("cycle ${i + 1} crashed: ${err.message}")
                emptyList()
            }
            val greens = deals.filter { it.isGreen }
            speedDiag.appendLine("cycle ${i + 1}: deals=${deals.size} greens=${greens.size} " +
                deals.sortedByDescending { it.best.netProfitUsd }.take(6).joinToString("; ") {
                    val o = it.best
                    "${it.id} net=${"%.4f".format(Locale.US, o.netProfitUsd)} verified=${o.verified} cand=${o.candidate} via ${o.routeLabel} skip=${o.skipReason.take(140)} block=${o.verifiedBlock}"
                })
            deal = greens.maxByOrNull { it.best.netProfitUsd }
            if (deal != null) break
            delay(300L)
        }
        val green = deal?.best
        assertNotNull("scanner found no verified green on the skewed ${chain.name} fork\n$speedDiag", green)
        val prices = runCatching { PriceService().fetchNativePricesUsd() }.getOrDefault(emptyMap())
        val ethUsd = prices[chainId] ?: prices["eth"] ?: 0.0
        assertTrue("no live ETH price for gas USD", ethUsd > 0.0)
        val engine = FlashExecutionEngine()
        val timings = mutableListOf<Map<String, Long>>()
        val realNets = mutableListOf<Double>()
        for (i in 0 until runs) {
            // Re-skew a little before each run so the next pipeline run is green again.
            if (i > 0) {
                sendAndWait(rpc, chain, rpcUrl, key, owner, router, UniswapV3.exactInputSingleData(weth, usdc, skewFee, owner, BigInteger("100").multiply(BigInteger.TEN.pow(18)), BigInteger.ZERO), BigInteger.ZERO, 2_000_000L)
            }
            val ctx = ExecutionContext(
                walletAddress = owner, privateKeyHex = key, executorAddress = executor, chain = chain,
                rpcUrl = rpcUrl, sendRpcUrl = rpcUrl, slippageBps = FlashSettings.AUTO_SLIPPAGE_BPS,
                minNetUsd = 0.0, priceInUsd = ethUsd, isAuto = false
            )
            val outcome = engine.execute(deal!!, green!!, ctx)
            if (outcome.ok && outcome.stageTimingsMs.isNotEmpty()) {
                timings += outcome.stageTimingsMs
                outcome.expectedNetUsd?.let { realNets += it }
            }
            println("SPEED run=$i ok=${outcome.ok} reason=${outcome.reason} msg=${outcome.message.take(80)} timings=${outcome.stageTimingsMs}")
        }
        val rawOut = System.getenv("SPEED_OUT") ?: "speed-proof"
        val outDir = (if (File(rawOut).isAbsolute) File(rawOut) else File(repoRoot(), rawOut)).apply { mkdirs() }
        fun pct(values: List<Long>, p: Double): Long = if (values.isEmpty()) 0L else values.sorted()[((values.size - 1) * p).toInt().coerceIn(0, values.size - 1)]
        val stages = listOf("quote_build", "simulate", "sign", "send", "receipt", "quote_to_sent")
        val runId = System.getenv("GITHUB_RUN_ID") ?: "local"
        val md = buildString {
            appendLine("<!-- Flash v1.5.0 · CI run $runId · speed proof ${chain.name} -->")
            appendLine("# Speed proof — ${chain.name} anvil fork (run $runId)")
            appendLine()
            appendLine("- Runs requested: $runs · landed runs measured: ${timings.size}")
            appendLine("- Target (W5.3): fresh quote to send under 500 ms on Base and Arbitrum.")
            appendLine()
            appendLine("| Stage | p50 (ms) | p95 (ms) | min (ms) | max (ms) |")
            appendLine("|---|---|---|---|---|")
            for (s in stages) {
                val vals = timings.mapNotNull { it[s] }
                appendLine("| $s | ${pct(vals, 0.5)} | ${pct(vals, 0.95)} | ${vals.minOrNull() ?: 0} | ${vals.maxOrNull() ?: 0} |")
            }
            appendLine()
            appendLine("Pipeline: re-picks the fresh size ladder (W1.4), re-quotes, builds full-balance steps, eth_call + estimateGas, signs, sends, waits for receipt.")
            if (realNets.isNotEmpty()) appendLine("Expected net range: \\$${String.format(Locale.US, "%.2f", realNets.min())} – \\$${String.format(Locale.US, "%.2f", realNets.max())}")
        }
        val proof = JSONObject().apply {
            put("run_id", runId); put("chain", chainId); put("runs_requested", runs); put("runs_measured", timings.size)
            put("stages_p50_ms", JSONObject().apply { stages.forEach { s -> put(s, pct(timings.mapNotNull { it[s] }, 0.5)) } })
            put("stages_p95_ms", JSONObject().apply { stages.forEach { s -> put(s, pct(timings.mapNotNull { it[s] }, 0.95)) } })
            put("timings", JSONArray(timings.map { JSONObject(it.mapValues { v -> v.value }) }))
        }
        File(outDir, "speed-${chainId}.json").writeText(proof.toString(2))
        File(outDir, "speed-${chainId}.md").writeText(md)
        println("SPEED PROOF written: ${File(outDir, "speed-$chainId.md").absolutePath} measured=${timings.size}/$runs")
        assertTrue("No pipeline run measured on ${chain.name}", timings.isNotEmpty())
    }

    private suspend fun wrapEth(rpc: EvmRpcClient, chain: app.flash.data.ChainSpec, rpcUrl: String, key: String, from: String, weth: String, amount: BigInteger) {
        val rc = sendAndWait(rpc, chain, rpcUrl, key, from, weth, "0xd0e30db0", amount, 100_000L)
        assertTrue("WETH deposit failed", rc?.statusOk == true)
    }
    private suspend fun sendAndWait(rpc: EvmRpcClient, chain: app.flash.data.ChainSpec, rpcUrl: String, key: String, from: String, to: String, data: String, value: BigInteger, gasLimit: Long): EvmReceipt? {
        val nonceBefore = rpc.getNonce(rpcUrl, from).getOrNull()
        val tx = rpc.sendSignedTransaction(chain, rpcUrl, key, from, to, data, value, BigInteger.valueOf(gasLimit))
        if (tx is EvmTxResult.Sent) {
            val rc = pollReceipt(rpc, rpcUrl, tx.txHash, 90_000L)
            if (rc != null) return rc
            // Arbitrum anvil can mine the tx but hash/receipt lookup can lag or mismatch; recover by nonce.
            if (nonceBefore != null) {
                val recovered = waitReceiptByNonce(rpc, rpcUrl, from, nonceBefore, 90_000L)
                if (recovered != null) return recovered
            }
            assertTrue("receipt not mined for ${tx.txHash}", false)
            return null
        }
        val msg = (tx as EvmTxResult.Error).message
        // Anvil can mine the tx but the HTTP response can time out; recover by nonce check.
        if (msg.contains("timeout", ignoreCase = true) && nonceBefore != null) {
            val recovered = waitReceiptByNonce(rpc, rpcUrl, from, nonceBefore, 120_000L)
            if (recovered != null) return recovered
        }
        assertTrue("send failed: $tx", tx is EvmTxResult.Sent)
        return null
    }

    private suspend fun waitReceiptByNonce(rpc: EvmRpcClient, rpcUrl: String, from: String, nonce: BigInteger, timeoutMs: Long): EvmReceipt? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val rc = receiptByNonce(rpc, rpcUrl, from, nonce)
            if (rc != null) return rc
            delay(500L)
        }
        return null
    }

    private suspend fun receiptByNonce(rpc: EvmRpcClient, rpcUrl: String, from: String, nonce: BigInteger): EvmReceipt? {
        val bn = rpc.getBlockNumber(rpcUrl).getOrNull() ?: return null
        for (b in bn downTo (bn - 80).coerceAtLeast(0L)) {
            val block = runCatching {
                val body = org.json.JSONArray().put(org.json.JSONObject().apply {
                    put("jsonrpc", "2.0"); put("id", 1); put("method", "eth_getBlockByNumber")
                    put("params", org.json.JSONArray().put("0x" + java.lang.Long.toHexString(b)).put(true))
                }).toString()
                val req = okhttp3.Request.Builder().url(rpcUrl)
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
                    if (hash.startsWith("0x")) return pollReceipt(rpc, rpcUrl, hash, 30_000L)
                }
            }
        }
        return null
    }
    private suspend fun pollReceipt(rpc: EvmRpcClient, rpcUrl: String, hash: String, timeoutMs: Long): EvmReceipt? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val r = rpc.getTransactionReceipt(rpcUrl, hash).getOrNull()
            if (r != null) return r
            delay(300L)
        }
        return null
    }
    private fun anvilSetBalance(rpcUrl: String, address: String, weiHex: String) {
        val body = JSONArray().put(JSONObject().apply {
            put("jsonrpc", "2.0"); put("id", 1); put("method", "anvil_setBalance")
            put("params", JSONArray().put(address).put(weiHex))
        }).toString()
        val req = okhttp3.Request.Builder().url(rpcUrl).post(body.toRequestBody("application/json".toMediaType())).build()
        OkHttpClient().newCall(req).execute().use { resp ->
            assertTrue("anvil_setBalance failed", resp.body?.string().orEmpty().contains("\"result\""))
        }
    }
    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        return File("").absoluteFile
    }
}
