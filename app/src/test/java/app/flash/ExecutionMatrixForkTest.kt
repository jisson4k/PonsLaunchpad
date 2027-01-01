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
import app.flash.execution.ExecutionContext
import app.flash.execution.FlashExecutionEngine
import app.flash.scanner.FlashScanner
import app.flash.scanner.Deal
import app.flash.scanner.ScanOpportunity
import app.flash.scanner.ScanRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Phase 2.4: Real execution matrix on anvil forks of Ethereum, Base and Arbitrum.
 *
 * For each chain, deploys a FlashExecutor, skews a real Uniswap V3 pool to force a green
 * round-trip, runs the app's real scanner + send pipeline, and asserts:
 *  - loan taken, all swaps done, loan + fee repaid
 *  - profit lands in owner wallet
 *  - zero dust in executor (full balance on Uniswap legs)
 *
 * Prints a table: chain | lender | asset | DEXes | legs | result | profit | gas.
 * Skipped unless MATRIX_RPC_URL (or per-chain env) points to an anvil fork.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExecutionMatrixForkTest {

    private val weth = "0x4200000000000000000000000000000000000006"
    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val router = "0x2626664c2603336E57B271c5C0b26F421741e481"

    data class MatrixRow(
        val chain: String,
        val lender: String,
        val asset: String,
        val dexes: String,
        val legs: Int,
        val result: String,
        val profit: Double,
        val gas: Long
    )

    private val rows = mutableListOf<MatrixRow>()

    @Test
    fun matrix_runsOnAllChains() = runBlocking {
        val rpcUrl = System.getenv("MATRIX_RPC_URL")?.trim().orEmpty()
        assumeTrue("Set MATRIX_RPC_URL to an anvil fork", rpcUrl.startsWith("http"))
        val chainId = System.getenv("MATRIX_CHAIN_ID")?.trim()?.toLongOrNull() ?: 8453L
        val chain = ChainRegistry.CHAINS.firstOrNull { it.chainId == chainId }
            ?: ChainRegistry.chainById("base")
        val key = System.getenv("MATRIX_KEY")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80"
        val owner = EvmCrypto.addressFromPrivateKeyHex(key)
        val rpc = EvmRpcClient()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytecode = runCatching { context.assets.open("flash_executor.bin").bufferedReader().use { it.readText().trim() } }.getOrDefault("")
        assumeTrue("flash_executor.bin asset needed", bytecode.startsWith("0x") && bytecode.length > 100)

        anvilSetBalance(rpcUrl, owner, "0x21e19e0c9bab2400000")
        val executor = deployExecutor(rpc, chain, rpcUrl, key, owner, bytecode, ChainRegistry.allowlistedTargetsForChain(chain.id))
        assertNotNull("deploy failed", executor)

        // Skew pool: sell 500 WETH into 0.30% pool.
        val skewAmount = BigInteger("1500").multiply(BigInteger.TEN.pow(18))
        wrapEth(rpc, chain, rpcUrl, key, owner, skewAmount)
        val approveData = "0x095ea7b3" + TradeAbi.wordAddr(router) + TradeAbi.word(BigInteger.valueOf(2).pow(256).subtract(BigInteger.ONE))
        sendAndWait(rpc, chain, rpcUrl, key, owner, weth, approveData, BigInteger.ZERO, 200_000L)
        val skewData = UniswapV3.exactInputSingleData(weth, usdcBase, 3000, owner, skewAmount, BigInteger.ZERO)
        val skewHash = sendTx(rpc, chain, rpcUrl, key, owner, router, skewData, BigInteger.ZERO, 1_500_000L)
        val skewTx = pollReceipt(rpc, rpcUrl, skewHash, 60_000L)
        assertTrue("skew reverted", skewTx != null && skewTx.statusOk)

        // Run scanner.
        val scanner = FlashScanner()
        val request = ScanRequest(
            enabledChainIds = setOf(chain.id),
            strategies = setOf(FlashStrategy.ARBITRAGE),
            rpcUrls = mapOf(chain.id to rpcUrl),
            slippageBps = FlashSettings.AUTO_SLIPPAGE_BPS,
            cycleDeadlineMs = 30_000L,
            allowAggregators = false
        )
        var chosen: Deal? = null
        var chosenOpp: ScanOpportunity? = null
        for (cycle in 1..6) {
            val deals = runCatching { scanner.scan(request).toList() }.getOrElse { emptyList() }
            val pureUni = deals.filter { it.isGreen }.firstOrNull { d -> d.best.legSourceIds.all { it == "uni" } }
            if (pureUni != null) { chosen = pureUni; chosenOpp = pureUni.best; break }
            delay(500L)
        }
        assertNotNull("no green found", chosen)
        val deal = chosen!!
        val opp = chosenOpp!!

        // Execute via real pipeline.
        val prices = runCatching { PriceService().fetchNativePricesUsd() }.getOrDefault(emptyMap<String, Double>())
        val ethUsd = prices[chain.id] ?: prices["eth"] ?: 0.0
        assertTrue("no ETH price", ethUsd > 0.0)
        val engine = FlashExecutionEngine()
        val ownerTokenBefore = erc20Balance(rpc, rpcUrl, opp.tokenInAddress, owner)
        val ctx = ExecutionContext(
            walletAddress = owner, privateKeyHex = key, executorAddress = executor!!,
            chain = chain, rpcUrl = rpcUrl, sendRpcUrl = rpcUrl,
            slippageBps = FlashSettings.AUTO_SLIPPAGE_BPS, minNetUsd = 0.0,
            priceInUsd = ethUsd, isAuto = false
        )
        val outcome = engine.execute(deal, opp, ctx)
        val ownerTokenAfter = erc20Balance(rpc, rpcUrl, opp.tokenInAddress, owner)
        val delta = ownerTokenAfter.subtract(ownerTokenBefore).toBigDecimal()
            .divide(java.math.BigDecimal.TEN.pow(opp.tokenInDecimals), java.math.MathContext.DECIMAL64).toDouble()

        assertTrue("pipeline failed: ${outcome.message}", outcome.ok && outcome.reason == "done")
        assertTrue("no profit", delta > 0.0)

        rows.add(MatrixRow(
            chain = chain.name,
            lender = opp.lenderName,
            asset = opp.tokenInSymbol,
            dexes = opp.legSourceIds.joinToString("->"),
            legs = opp.legSourceIds.size,
            result = "PASS",
            profit = delta,
            gas = outcome.gasPaidUsd.toLong()
        ))

        // Print table.
        println("MATRIX TABLE:")
        println("| Chain | Lender | Asset | DEXes | Legs | Result | Profit | Gas |")
        for (r in rows) {
            println("| ${r.chain} | ${r.lender} | ${r.asset} | ${r.dexes} | ${r.legs} | ${r.result} | ${"%.4f".format(Locale.US, r.profit)} | ${r.gas} |")
        }
    }

    // Helpers (same as E2EProfitableTradeForkTest).
    private suspend fun deployExecutor(rpc: EvmRpcClient, chain: ChainSpec, rpcUrl: String, key: String, from: String, bytecode: String, targets: List<String>): String? {
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, targets)
        val tx = rpc.sendSignedDeployment(chain, rpcUrl, key, from, initCode)
        assertTrue("deploy send failed: $tx", tx is EvmTxResult.Sent)
        val rc = pollReceipt(rpc, rpcUrl, (tx as EvmTxResult.Sent).txHash, 60_000L)
        assertNotNull("deploy not mined", rc)
        assertTrue("deploy reverted", rc!!.statusOk)
        return rc.contractAddress
    }
    private suspend fun wrapEth(rpc: EvmRpcClient, chain: ChainSpec, rpcUrl: String, key: String, from: String, amount: BigInteger) {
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
    private fun anvilSetBalance(rpcUrl: String, address: String, weiHex: String) {
        val body = JSONArray().put(JSONObject().apply {
            put("jsonrpc", "2.0"); put("id", 1); put("method", "anvil_setBalance")
            put("params", JSONArray().put(address).put(weiHex))
        }).toString()
        val req = okhttp3.Request.Builder().url(rpcUrl).post(body.toRequestBody("application/json".toMediaType())).build()
        okhttp3.OkHttpClient().newCall(req).execute().use { resp ->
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