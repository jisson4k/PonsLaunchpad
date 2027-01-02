package app.flash

import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.UniswapV3
import app.flash.engine.UniswapV3PoolIndex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigInteger
import java.math.MathContext

/**
 * Round 10 section 3.2 live check: the local pool-state Uniswap v3 math (UniswapV3PoolIndex +
 * UniswapV3Math) must agree with the on-chain QuoterV2 on the same RPC at the same block.
 * Skipped unless V3_LOCAL_RPC_URL (and V3_LOCAL_CHAIN, default base) are set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V3LocalQuoteCheckTest {
    @Test
    fun localMathMatchesOnChainQuoter() = runBlocking {
        val rpcUrl = System.getenv("V3_LOCAL_RPC_URL")?.trim().orEmpty()
        assumeTrue("Set V3_LOCAL_RPC_URL to run the local math check", rpcUrl.startsWith("http"))
        val chainId = System.getenv("V3_LOCAL_CHAIN")?.trim()?.takeIf { it.isNotEmpty() } ?: "base"
        val chain = ChainRegistry.chainById(chainId)
        val tokens = ChainRegistry.tokensForChain(chainId)
        val weth = tokens.first { it.symbol == "WETH" }
        val usdc = tokens.first { it.symbol == "USDC" }
        val rpc = EvmRpcClient()
        val index = UniswapV3PoolIndex(rpc)
        for (amountHuman in listOf(1.0, 10.0, 100.0)) {
            val amountIn = BigInteger.valueOf((amountHuman * 1e18).toLong())
            val local = runCatching { index.quoteExactIn(chainId, rpcUrl, weth.address, usdc.address, amountIn) }
                .onFailure { println("V3 LOCAL CHECK error: ${it.stackTraceToString().take(1200)}") }.getOrNull()
            assertNotNull("local quote missing for $amountHuman WETH -> USDC", local)
            val q = rpc.ethCall(rpcUrl, chain.quoterV2, UniswapV3.quoterCallData(weth.address, usdc.address, amountIn, local!!.fee)).getOrNull()
            val onchain = UniswapV3.decodeQuote(q)
            assertNotNull("on-chain quote missing for fee ${local.fee}", onchain)
            val localHuman = local.amountOut.toBigDecimal().divide(BigInteger.TEN.pow(usdc.decimals).toBigDecimal(), MathContext.DECIMAL64).toDouble()
            val onchainHuman = onchain!!.toBigDecimal().divide(BigInteger.TEN.pow(usdc.decimals).toBigDecimal(), MathContext.DECIMAL64).toDouble()
            val diff = kotlin.math.abs(localHuman - onchainHuman) / onchainHuman
            println("V3 LOCAL CHECK $chainId fee=${local.fee} in=$amountHuman WETH local=$localHuman onchain=$onchainHuman diff=$diff")
            assertTrue("local $localHuman vs onchain $onchainHuman (diff $diff)", diff < 0.002)
        }
    }
}
