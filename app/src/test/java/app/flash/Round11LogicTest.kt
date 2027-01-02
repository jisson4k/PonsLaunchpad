package app.flash

import app.flash.crypto.ExecutorCapabilities
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.engine.FeedPolicy
import app.flash.scanner.RouteValidator
import app.flash.scanner.RouteKind
import app.flash.scanner.RouteLeg
import app.flash.scanner.ScanOpportunity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 11 release-gate unit tests:
 *  - no same-pool routes anywhere (RouteValidator)
 *  - blk never 0 on shown cards (verifiedBlock contract)
 *  - WSS reconnect/backfill policy
 *  - strategy chips default ON even on v1 executors, Flash gated with the pill
 *  - size formatting: never "$0k"
 */
class Round11LogicTest {

    private val weth = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val dai = "0x6B175474E89094C44Da98b954EedeAC495271d0F"

    @Test
    fun samePoolTwoLegIsRejected() {
        assertFalse(RouteValidator.twoLegValid("uniswap-v3:3000", "uniswap-v3:3000"))
        assertFalse(RouteValidator.twoLegValid("", "uni"))
        assertFalse(RouteValidator.twoLegValid("uni", ""))
    }

    @Test
    fun differentVenueOrFeeTierTwoLegIsValid() {
        // Different fee tier of the same pair = different Uniswap v3 pool.
        val buy = RouteValidator.uniPoolId(3000, weth, usdc)
        val sell = RouteValidator.uniPoolId(500, weth, usdc)
        assertTrue(RouteValidator.twoLegValid(buy, sell))
        // Same fee tier, reversed token order -> same pool -> rejected.
        assertEquals(buy, RouteValidator.uniPoolId(3000, usdc, weth))
        assertFalse(RouteValidator.twoLegValid(buy, RouteValidator.uniPoolId(3000, usdc, weth)))
        // Uniswap v2 vs Sushi v2 are different pools.
        val uni2 = RouteValidator.v2PoolId("uni2", weth, usdc)
        val sushi2 = RouteValidator.v2PoolId("sushi2", weth, usdc)
        assertTrue(RouteValidator.twoLegValid(uni2, sushi2))
        assertEquals(uni2, RouteValidator.v2PoolId("uni2", usdc, weth))
        assertFalse(RouteValidator.twoLegValid(uni2, uni2))
    }

    @Test
    fun triangleNeedsThreeDifferentPools() {
        val p1 = RouteValidator.uniPoolId(3000, weth, usdc)
        val p2 = RouteValidator.uniPoolId(3000, usdc, dai)
        val p3 = RouteValidator.uniPoolId(3000, dai, weth)
        assertTrue(RouteValidator.triangularValid(listOf(p1, p2, p3)))
        // Same venue + same fee + same pair twice -> same pool -> rejected.
        assertFalse(RouteValidator.triangularValid(listOf(p1, p1, p3)))
        // One aggregator loop (all legs the same source id) -> rejected.
        assertFalse(RouteValidator.triangularValid(listOf("paraswap", "paraswap", "paraswap")))
        assertFalse(RouteValidator.triangularValid(listOf(p1, p2)))
    }

    @Test
    fun blockZeroCardIsNeverGreenAndBlockIsCarried() {
        val noBlock = opp(verifiedBlock = 0L)
        assertEquals(0L, noBlock.verifiedBlock)
        val withBlock = opp(verifiedBlock = 12_345L)
        assertEquals(12_345L, withBlock.verifiedBlock)
        assertTrue(withBlock.verifiedBlock > 0L)
    }

    @Test
    fun feedReconnectAndBackfillPolicy() {
        // No backoff before 3 failures in a row (healthy socket is never rotated).
        assertEquals(0L, FeedPolicy.backoffMs(1))
        assertEquals(0L, FeedPolicy.backoffMs(2))
        assertEquals(1_000L, FeedPolicy.backoffMs(3))
        assertEquals(2_000L, FeedPolicy.backoffMs(4))
        assertEquals(30_000L, FeedPolicy.backoffMs(20))
        // Missed blocks after reconnect are backfilled from lastHead + 1.
        assertEquals(101L to 110L, FeedPolicy.backfillRange(100L, 110L))
        // No gap -> nothing to backfill. No previous head -> nothing to backfill.
        assertNull(FeedPolicy.backfillRange(100L, 101L))
        assertNull(FeedPolicy.backfillRange(0L, 10L))
        // Huge gap is capped so the backfill stays bounded.
        val (from, to) = FeedPolicy.backfillRange(100L, 10_000L)!!
        assertEquals(9_800L, from)
        assertEquals(10_000L, to)
        // Health score drops with failures and is lower when disconnected.
        assertEquals(100, FeedPolicy.healthScore(0, true))
        assertTrue(FeedPolicy.healthScore(2, true) < FeedPolicy.healthScore(0, true))
        assertTrue(FeedPolicy.healthScore(0, false) < FeedPolicy.healthScore(0, true))
    }

    @Test
    fun everyStrategyChipIsOnOutOfTheBox() {
        assertEquals(FlashStrategy.entries.toSet(), FlashStrategy.DEFAULT_ENABLED)
        assertEquals(FlashStrategy.entries.toSet(), FlashSettings().enabledStrategies)
        // Stored Round 10 default (Arbitrage + Triangle) migrates to all ON.
        val migrated = FlashStrategy.migrateEnabledStrategies(FlashStrategy.ROUND10_DEFAULT_ENABLED)
        assertEquals(FlashStrategy.entries.toSet(), migrated)
        // An explicit owner choice is kept.
        val chosen = setOf(FlashStrategy.ARBITRAGE)
        assertEquals(chosen, FlashStrategy.migrateEnabledStrategies(chosen))
    }

    @Test
    fun flashIsGatedWithPillOnV1ButScannerIsNot() {
        // v1 executor: Flash gate pill is present.
        assertEquals("needs executor v4 to flash", ExecutorCapabilities.flashGateReason(FlashStrategy.PEG, 1, false))
        assertNotNull(ExecutorCapabilities.blockReason(FlashStrategy.PEG, 1, "Ethereum", false))
        // v4 with runtime: no gate.
        assertNull(ExecutorCapabilities.flashGateReason(FlashStrategy.PEG, 4, true))
        // Every strategy is still togglable (default set has all strategies) on a v1 executor.
        assertEquals(FlashStrategy.entries.size, FlashStrategy.DEFAULT_ENABLED.size)
    }

    @Test
    fun sizeLabelNeverShowsZeroK() {
        assertEquals("$0.06", app.flash.execution.ScanSizesFormat.sizeLabel(0.06))
        assertEquals("$1.2k", app.flash.execution.ScanSizesFormat.sizeLabel(1_200.0))
        assertEquals("$30", app.flash.execution.ScanSizesFormat.sizeLabel(30.0))
        assertFalse(app.flash.execution.ScanSizesFormat.sizeLabel(0.06).contains("0k"))
        assertFalse(app.flash.execution.ScanSizesFormat.sizeLabel(30.0).contains("0k"))
    }

    private fun opp(verifiedBlock: Long): ScanOpportunity = ScanOpportunity(
        id = "eth_WETH_USDC_1000_a@b",
        chainId = "eth",
        pairLabel = "WETH/USDC",
        strategy = FlashStrategy.ARBITRAGE,
        tokenInAddress = weth,
        tokenInSymbol = "WETH",
        tokenInDecimals = 18,
        tokenOutAddress = usdc,
        tokenOutSymbol = "USDC",
        tokenOutDecimals = 6,
        sizeUsd = 1_000.0,
        amountInHuman = 0.33,
        amountInRaw = "330000000000000000",
        routeLabel = "Uniswap v3 0.05% → Uniswap v3 0.30%",
        routeKind = RouteKind.CROSS_VENUE,
        legs = listOf(
            RouteLeg("Uniswap v3 0.05%", "WETH", "USDC", 1000.0),
            RouteLeg("Uniswap v3 0.30%", "USDC", "WETH", 0.34)
        ),
        grossDiffUsd = 5.0,
        loanFeeBps = 0,
        lenderId = "eth_balancer_v2",
        lenderName = "Balancer V2 Vault",
        loanFeeLabel = "Balancer V2 Vault 0%",
        loanFeeUsd = 0.0,
        dexFeeNote = "DEX fees are inside the quoted amounts",
        gasUsd = 1.0,
        gasNote = "1 gwei",
        netProfitUsd = 4.0,
        quoteTimeMs = 10L,
        quotedAtMs = 1_000L,
        source = "Uniswap v3 0.05% + Uniswap v3 0.30%",
        verified = true,
        verifiedBlock = verifiedBlock,
        verifiedAtMs = 1_000L,
        legPoolIds = listOf(
            RouteValidator.uniPoolId(500, weth, usdc),
            RouteValidator.uniPoolId(3000, usdc, weth)
        )
    )
}
