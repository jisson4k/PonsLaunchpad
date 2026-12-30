package app.flash

import app.flash.crypto.AggregatedSwapTx
import app.flash.crypto.FlashAbi
import app.flash.crypto.FlashStrategyBuilder
import app.flash.crypto.StrategyBuildResult
import app.flash.data.FlashStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** Flash-loan-only strategy builder: arbitrage (round trip and cross-venue) and triangular. */
class FlashStrategyBuilderTest {

    private val weth = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val usdt = "0xdAC17F958D2ee523a2206206994597C13D831ec7"
    private val routerA = "0x" + "a".repeat(40)
    private val routerB = "0x" + "b".repeat(40)
    private val spender = "0x" + "c".repeat(40)

    private fun tx(provider: String, router: String, data: String = "0xdeadbeef") =
        AggregatedSwapTx(provider = provider, toRouter = router, dataHex = data, valueWei = BigInteger.ZERO, approvalSpender = spender)

    @Test
    fun roundTripLabelsSameProvider() {
        val res = FlashStrategyBuilder.buildArbitrage(
            legA = tx("ParaSwap", routerA), legB = tx("ParaSwap", routerA),
            tokenIn = weth, tokenOut = usdc,
            amountIn = BigInteger.valueOf(100), amountOutMid = BigInteger.valueOf(200),
            labelIn = "WETH", labelOut = "USDC"
        )
        assertTrue(res is StrategyBuildResult.Ready)
        res as StrategyBuildResult.Ready
        assertEquals("ParaSwap round trip", res.routeLabel)
        assertEquals(2, res.steps.size)
        assertEquals(routerA, res.steps[0].target)
        assertEquals(weth, res.steps[0].approveToken)
        assertEquals(spender, res.steps[0].approveSpender)
        assertEquals(BigInteger.valueOf(100), res.steps[0].approveAmount)
        assertEquals(usdc, res.steps[1].approveToken)
        assertEquals(BigInteger.valueOf(200), res.steps[1].approveAmount)
    }

    @Test
    fun crossVenueLabelsBothProviders() {
        val res = FlashStrategyBuilder.buildArbitrage(
            legA = tx("ParaSwap", routerA), legB = tx("KyberSwap", routerB),
            tokenIn = weth, tokenOut = usdc,
            amountIn = BigInteger.TEN, amountOutMid = BigInteger.valueOf(20),
            labelIn = "WETH", labelOut = "USDC"
        ) as StrategyBuildResult.Ready
        assertEquals("ParaSwap → KyberSwap", res.routeLabel)
        assertEquals(routerB, res.steps[1].target)
        assertEquals(2, res.stepDescriptions.size)
        assertTrue(res.stepDescriptions[0].contains("ParaSwap"))
        assertTrue(res.stepDescriptions[1].contains("KyberSwap"))
    }

    @Test
    fun triangularBuildsThreeSteps() {
        val res = FlashStrategyBuilder.buildTriangularArbitrage(
            legAB = tx("ParaSwap", routerA, "0x01"), legBC = tx("KyberSwap", routerB, "0x02"), legCA = tx("UniswapV3", routerA, "0x03"),
            tokenA = weth, tokenB = usdt, tokenC = usdc,
            amountA = BigInteger.ONE, amountB = BigInteger.TWO, amountC = BigInteger.valueOf(3),
            labelA = "WETH", labelB = "USDT", labelC = "USDC"
        ) as StrategyBuildResult.Ready
        assertEquals("WETH→USDT→USDC→WETH", res.routeLabel)
        assertEquals(3, res.steps.size)
        assertEquals("0x02", res.steps[1].dataHex)
        assertEquals(usdc, res.steps[2].approveToken)
        assertEquals(BigInteger.valueOf(3), res.steps[2].approveAmount)
    }

    @Test
    fun cutStrategiesAreGone() {
        val names = FlashStrategy.entries.map { it.name }
        assertEquals(listOf("ARBITRAGE", "TRIANGULAR", "LIQUIDATION"), names)
        assertTrue(FlashStrategy.entries.none { it.name.contains("COLLATERAL") || it.name.contains("DEBT") || it.name.contains("REFINANCE") || it.name.contains("LEVERAGE") || it.name.contains("CLOSE") || it.name.contains("CUSTOM") })
    }

    @Test
    fun liquidationAndRobinhoodAreDisabledWithOneLineReason() {
        val liq = FlashStrategyBuilder.chainSupportNote(FlashStrategy.LIQUIDATION, "base")
        assertTrue(liq != null && liq!!.contains("Liquidations are off"))
        val rh = FlashStrategyBuilder.chainSupportNote(FlashStrategy.ARBITRAGE, "rh")
        assertTrue(rh != null && rh!!.contains("no verified DEX quote source"))
        assertEquals(null, FlashStrategyBuilder.chainSupportNote(FlashStrategy.ARBITRAGE, "base"))
        // Default executor step has an empty data payload and zero approvals.
        val step = FlashAbi.ExecutorStep(target = routerA)
        assertEquals("0x", step.dataHex)
        assertEquals(BigInteger.ZERO, step.approveAmount)
    }
}
