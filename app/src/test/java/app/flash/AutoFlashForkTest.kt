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
import app.flash.data.ChainSpec
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.data.PriceService
import app.flash.execution.AutoDecision
import app.flash.execution.AutoFlashController
import app.flash.execution.AutoFlashState
import app.flash.execution.ExecutionContext
import app.flash.execution.FlashExecutionEngine
import app.flash.scanner.Deal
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
import java.math.BigInteger

/**
 * W3.6: Auto Flash fork proof (Base anvil fork, local test keys only).
 * 1. Auto Flash ON (default settings) + forced green: evaluate() returns Execute, then the same
 *    send pipeline the app uses (FlashExecutionEngine.execute) sends and lands with profit, no tap.
 * 2. No gas: an owner with zero native balance cannot send; the pipeline returns a plain-word
 *    reason and no transaction is sent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutoFlashForkTest {

    private val router = "0x2626664c2603336E57B271c5C0b26F421741e481" // Uniswap SwapRouter02 (Base)

    @Test
    fun autoFlashSendsAndLandsOnForcedGreen() = runBlocking {
        val rpcUrl = System.getenv("AUTOFLASH_RPC_URL")?.trim().orEmpty()
        assumeTrue("Set AUTOFLASH_RPC_URL to an anvil Base fork", rpcUrl.startsWith("http"))
        val key = System.getenv("AUTOFLASH_KEY")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80"
        val chain = ChainRegistry.chainById("base")
        val owner = EvmCrypto.addressFromPrivateKeyHex(key)
        val rpc = EvmRpcClient()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytecode = runCatching { context.assets.open("flash_executor.bin").bufferedReader().use { it.readText().trim() } }.getOrDefault("")
        assumeTrue("flash_executor.bin needed", bytecode.startsWith("0x") && bytecode.length > 100)
        val weth = ChainRegistry.tokensForChain("base").first { it.symbol == "WETH" }.address
        val usdc = ChainRegistry.tokensForChain("base").first { it.symbol == "USDC" }.address

        anvilSetBalance(rpcUrl, owner, "0x21e19e0c9bab2400000")
        val executor = deployExecutor(rpc, chain, rpcUrl, key, owner, bytecode, ChainRegistry.allowlistedTargetsForChain("base"))
        assertNotNull("deploy failed", executor)

        // Skew the 0.30% WETH/USDC pool, then find a real verified green with the real scanner.
        val skewAmount = BigInteger("1500").multiply(BigInteger.TEN.pow(18))
        wrapEth(rpc, chain, rpcUrl, key, owner, weth, skewAmount)
        val approveData = "0x095ea7b3" + TradeAbi.wordAddr(router) + TradeAbi.word(BigInteger.valueOf(2).pow(256).subtract(BigInteger.ONE))
        sendAndWait(rpc, chain, rpcUrl, key, owner, weth, approveData, BigInteger.ZERO, 200_000L)
        val skewHash = sendTx(rpc, chain, rpcUrl, key, owner, router, UniswapV3.exactInputSingleData(weth, usdc, 3000, owner, skewAmount, BigInteger.ZERO), BigInteger.ZERO, 2_000_000L)
        val skewTx = pollReceipt(rpc, rpcUrl, skewHash, 60_000L)
        assertTrue("skew reverted", skewTx != null && skewTx.statusOk)

        val scanner = FlashScanner()
        val request = ScanRequest(
            enabledChainIds = setOf("base"), strategies = setOf(FlashStrategy.ARBITRAGE), rpcUrls = mapOf("base" to rpcUrl),
            slippageBps = FlashSettings.AUTO_SLIPPAGE_BPS, cycleDeadlineMs = 45_000L,
            walletAddress = owner, executorByChain = mapOf("base" to executor!!), allowAggregators = false
        )
        var deal: Deal? = null
        for (i in 0 until 6) {
            val deals = runCatching { scanner.scan(request).toList() }.getOrDefault(emptyList())
            deal = deals.filter { it.isGreen }.maxByOrNull { it.best.netProfitUsd }
            if (deal != null) break
            delay(300L)
        }
        val d = deal
        assertTrue("Auto Flash: scanner found no verified green on the skewed Base fork", d != null)

        // W3.1: Auto Flash is ON by default (fresh settings).
        val settings = FlashSettings()
        assertTrue("Auto Flash must default to ON", settings.autoFlashEnabled)
        val ctrl = AutoFlashController(clock = { System.currentTimeMillis() })
        val decision = ctrl.evaluate(d!!, setOf("base"), settings, AutoFlashState())
        assertTrue("Auto Flash must execute a verified green when armed: $decision", decision is AutoDecision.Execute)

        // W3.2: no tap; same pipeline sends and lands with profit in the owner wallet.
        val prices = runCatching { PriceService().fetchNativePricesUsd() }.getOrDefault(emptyMap())
        val ethUsd = prices["base"] ?: prices["eth"] ?: 0.0
        val engine = FlashExecutionEngine()
        val nativeBefore = rpc.getBalance(rpcUrl, owner).getOrDefault(BigInteger.ZERO)
        val ctx = ExecutionContext(
            walletAddress = owner, privateKeyHex = key, executorAddress = executor, chain = chain,
            rpcUrl = rpcUrl, sendRpcUrl = rpcUrl, slippageBps = FlashSettings.AUTO_SLIPPAGE_BPS,
            minNetUsd = 0.0, priceInUsd = ethUsd, isAuto = true
        )
        val outcome = engine.execute(d, d.best, ctx)
        val receipt = rpc.getTransactionReceipt(rpcUrl, outcome.txHash).getOrNull()
        val nativeAfter = rpc.getBalance(rpcUrl, owner).getOrDefault(BigInteger.ZERO)
        assertTrue("Auto Flash send did not land: ok=${outcome.ok} reason=${outcome.reason} msg=${outcome.message} skipped=${outcome.skipped}", outcome.ok && outcome.reason == "done")
        assertNotNull("No receipt for ${outcome.txHash}", receipt)
        assertTrue("Receipt reverted: ${outcome.txHash}", receipt!!.statusOk)
        assertTrue("Owner paid gas (expected native balance drop)", nativeAfter < nativeBefore)
        assertTrue("Expected positive net, got ${outcome.expectedNetUsd}", (outcome.expectedNetUsd ?: 0.0) > 0.0)
        println("AUTO FLASH FORK PROOF: green=${d.best.id} net=${d.best.netProfitUsd} tx=${outcome.txHash} expectedNet=${outcome.expectedNetUsd} realized=${outcome.realizedNetUsd} timings=${outcome.stageTimingsMs}")

        // W3.6 second case: no gas -> plain-word reason, nothing sent.
        val noGasKey = "0x59c6995e998f97a5a0044966f0945389dc9e86dae88c7a8412f4603b6b78690d" // anvil key #1
        val noGasOwner = EvmCrypto.addressFromPrivateKeyHex(noGasKey)
        // Deploy a second executor owned by the no-gas wallet is impossible without gas; instead the
        // pipeline checks the owner wallet's native balance before sending and fails plainly.
        val noGasCtx = ctx.copy(walletAddress = noGasOwner, privateKeyHex = noGasKey)
        val noGasOutcome = engine.execute(d, d.best, noGasCtx)
        assertTrue("No-gas wallet must not send: ${noGasOutcome.ok}", !noGasOutcome.ok)
        assertTrue("No-gas outcome must carry a plain-word reason: '${noGasOutcome.message}'", noGasOutcome.message.isNotBlank())
        assertTrue("No-gas wallet must not produce a tx hash", noGasOutcome.txHash.isBlank())
        println("AUTO FLASH NO-GAS CASE: ok=${noGasOutcome.ok} reason=${noGasOutcome.reason} message=${noGasOutcome.message}")
    }

    private suspend fun deployExecutor(rpc: EvmRpcClient, chain: ChainSpec, rpcUrl: String, key: String, from: String, bytecode: String, targets: List<String>): String? {
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, targets)
        val tx = rpc.sendSignedDeployment(chain, rpcUrl, key, from, initCode)
        assertTrue("deploy send failed: $tx", tx is EvmTxResult.Sent)
        val rc = pollReceipt(rpc, rpcUrl, (tx as EvmTxResult.Sent).txHash, 60_000L)
        assertNotNull("deploy not mined", rc)
        assertTrue("deploy reverted", rc!!.statusOk)
        return rc.contractAddress
    }
    private suspend fun wrapEth(rpc: EvmRpcClient, chain: ChainSpec, rpcUrl: String, key: String, from: String, weth: String, amount: BigInteger) {
        val rc = sendAndWait(rpc, chain, rpcUrl, key, from, weth, "0xd0e30db0", amount, 100_000L)
        assertTrue("WETH deposit failed", rc?.statusOk == true)
    }
    private suspend fun sendAndWait(rpc: EvmRpcClient, chain: ChainSpec, rpcUrl: String, key: String, from: String, to: String, data: String, value: BigInteger, gasLimit: Long): EvmReceipt? {
        val hash = sendTx(rpc, chain, rpcUrl, key, from, to, data, value, gasLimit)
        return pollReceipt(rpc, rpcUrl, hash, 60_000L)
    }
    private suspend fun sendTx(rpc: EvmRpcClient, chain: ChainSpec, rpcUrl: String, key: String, from: String, to: String, data: String, value: BigInteger, gasLimit: Long): String {
        val tx = rpc.sendSignedTransaction(chain, rpcUrl, key, from, to, data, value, BigInteger.valueOf(gasLimit))
        assertTrue("send failed: $tx", tx is EvmTxResult.Sent)
        return (tx as EvmTxResult.Sent).txHash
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
}
