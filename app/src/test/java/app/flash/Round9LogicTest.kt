package app.flash

import app.flash.crypto.ChainRegistry
import app.flash.crypto.ExecutorDiscovery
import app.flash.data.ChainFamily
import app.flash.data.FlashSettings
import app.flash.execution.AutoDecision
import app.flash.execution.AutoFlashController
import app.flash.execution.AutoFlashState
import app.flash.execution.ExecutionMath
import app.flash.scanner.Deal
import app.flash.scanner.RouteKind
import app.flash.scanner.RouteLeg
import app.flash.scanner.ScanOpportunity
import app.flash.ui.state.FlashUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 9 (v1.5.0) pure logic tests:
 * W1.1 green only after verification, W1.2 block age limits, W1.6 short skip reason,
 * W2.4 all released executor hashes recognised + current version 3,
 * W3.1 Auto Flash ON by default and persisted user stop, W4.4 one status summary source.
 */
class Round9LogicTest {

    private fun opp(
        net: Double = 2.5,
        verified: Boolean = true,
        candidate: Boolean = false,
        verifiedBlock: Long = 0L,
        skipReason: String = ""
    ) = ScanOpportunity(
        id = "opp", chainId = "base", family = ChainFamily.EVM, pairLabel = "WETH/USDC",
        strategy = app.flash.data.FlashStrategy.ARBITRAGE,
        tokenInAddress = "0x" + "1".repeat(40), tokenInSymbol = "WETH", tokenInDecimals = 18,
        tokenOutAddress = "0x" + "2".repeat(40), tokenOutSymbol = "USDC", tokenOutDecimals = 6,
        sizeUsd = 1000.0, amountInHuman = 0.33, amountInRaw = "330000000000000000", routeLabel = "Uniswap v3 round trip",
        routeKind = RouteKind.ROUND_TRIP, legs = listOf(RouteLeg("Uniswap v3", "WETH", "USDC", 1000.0)),
        grossDiffUsd = 3.0, loanFeeBps = 0, lenderId = "base_balancer_v2", lenderName = "Balancer V2 Vault",
        loanFeeLabel = "Balancer V2 Vault 0%", loanFeeUsd = 0.0, dexFeeNote = "", gasUsd = 0.05, gasNote = "",
        netProfitUsd = net, quoteTimeMs = 10, quotedAtMs = 1000, source = "Uniswap v3",
        verified = verified, verifiedBlock = verifiedBlock, candidate = candidate, skipReason = skipReason
    )

    @Test
    fun greenRequiresVerificationNotOnlyPositiveNet() {
        assertTrue(opp(net = 0.5, verified = true).isGreen)
        // Positive net but not verified -> candidate, never green.
        assertFalse(opp(net = 5.0, verified = false, candidate = true, skipReason = "Gone: now -\$1.20 at \$1k").isGreen)
        // Negative net is never green even if verified flag is set.
        assertFalse(opp(net = -0.01, verified = true).isGreen)
        // A candidate keeps its one-line skip reason.
        assertEquals("Gone: now -\$1.20 at \$1k", opp(verified = false, candidate = true, skipReason = "Gone: now -\$1.20 at \$1k").skipReason)
    }

    @Test
    fun blockAgeLimitsPerChain() {
        assertEquals(1L, FlashSettings.maxGreenAgeBlocks("eth"))
        assertEquals(2L, FlashSettings.maxGreenAgeBlocks("base"))
        assertEquals(2L, FlashSettings.maxGreenAgeBlocks("arb"))
        // Downgrade rule: verifiedBlock + maxAge < head -> stale.
        val ethHead = 100L
        assertFalse(100L + FlashSettings.maxGreenAgeBlocks("eth") < ethHead) // same block -> fresh
        assertTrue(98L + FlashSettings.maxGreenAgeBlocks("eth") < 100L) // 2 blocks behind head -> stale on Ethereum
        assertFalse(98L + FlashSettings.maxGreenAgeBlocks("base") < 100L) // 2 blocks behind head -> still fresh on Base
        assertTrue(97L + FlashSettings.maxGreenAgeBlocks("base") < 100L) // 3 blocks behind head -> stale on Base
    }

    @Test
    fun allReleasedExecutorRuntimeHashesAreRecognised() {
        val list = ExecutorDiscovery.PRIOR_RUNTIME_CODE_HASHES
        // v1.2.0 / v1.3.0
        assertTrue(list.contains("0x3c674924e35a1af987b9656fa969dec216db106a0be7386daa084db64289561b"))
        // v1.4.0 shipped (7924465)
        assertTrue(list.contains("0xd90c8cf80adf2721b55aab375235efecbb8da1086252b92be6a3378298619a34"))
        // v1.4.0 source rebuilds (b71ed77, d26da40)
        assertTrue(list.contains("0x76c5f3a026ba8921181a3c53c262fd70080c5b06c19d2a5dd45d405e898dc5be"))
        assertTrue(list.contains("0x3c21a2417b3a6af83f8b82363438c0821075afcd098abf69f0996fd779b52a91"))
        assertEquals(3, FlashSettings.CURRENT_EXECUTOR_VERSION)
        val old = ExecutorDiscovery.DiscoveryResult("base", "0xabc", 3, 1, version = 2)
        assertEquals("v2", old.versionLabel)
        assertTrue(old.version < FlashSettings.CURRENT_EXECUTOR_VERSION)
    }

    @Test
    fun autoFlashIsOnByDefaultAndUserStopIsSticky() {
        val defaults = FlashSettings()
        assertTrue("Auto Flash default must be ON", defaults.autoFlashEnabled)
        assertFalse("default is not a user stop", defaults.autoFlashUserStopped)
        // Owner explicitly stops -> persisted flag marks it as a real Stop.
        val stopped = defaults.copy(autoFlashEnabled = false, autoFlashUserStopped = true)
        assertFalse(stopped.autoFlashEnabled)
        assertTrue(stopped.autoFlashUserStopped)
        // The controller always blocks when the master switch is OFF.
        val ctrl = AutoFlashController()
        val deal = Deal(
            id = "base_WETH_USDC", chainId = "base", chainName = "Base", family = ChainFamily.EVM,
            pairLabel = "WETH/USDC", strategy = app.flash.data.FlashStrategy.ARBITRAGE,
            tokenInSymbol = "WETH", tokenOutSymbol = "USDC", best = opp(net = 3.0),
            bySize = listOf(opp(net = 3.0)), updatedAtMs = 1000, sizesFound = 1, totalQuotes = 1
        )
        assertTrue(ctrl.evaluate(deal, setOf("base"), defaults, AutoFlashState()) is AutoDecision.Execute)
        assertTrue(ctrl.evaluate(deal, setOf("base"), stopped, AutoFlashState()) is AutoDecision.Skip)
    }

    @Test
    fun statusSummaryComesFromOneSource() {
        val state = FlashUiState(
            settings = FlashSettings(enabledChainIds = setOf("eth", "base", "arb")),
            autoFlashArmedChains = setOf("base", "arb")
        )
        assertEquals("Chains · 3 on · 2 armed", state.chainsSummary)
    }

    @Test
    fun netCapGuardsBadQuotesButDoesNotDropDeals() {
        // Under the 2% cap: not a sanity failure (normal green path possible).
        org.junit.Assert.assertNull(ExecutionMath.sanityFailure(10.0, 12.0, 1000.0, 6, 18, 6, 18, true))
        // Over the 2% cap: still reported as a sanity reason (guard), but the scanner keeps the
        // row as a candidate that needs proof instead of dropping it (P1.a).
        val reason = ExecutionMath.sanityFailure(25.0, 30.0, 1000.0, 6, 18, 6, 18, true)
        org.junit.Assert.assertNotNull(reason)
        org.junit.Assert.assertTrue(reason!!.contains("exceeds"))
        // Hard gates (decimals mismatch, token mismatch, net>gross) are still real drops.
        org.junit.Assert.assertTrue(ExecutionMath.sanityFailure(0.4, 0.5, 1000.0, 18, 18, 6, 18, true)!!.contains("decimals mismatch for tokenIn"))
        org.junit.Assert.assertTrue(ExecutionMath.sanityFailure(0.4, 0.5, 1000.0, 6, 18, 6, 18, false)!!.contains("quote token mismatch"))
    }

    @Test
    fun fullBalanceStaysUniswapOnlyAndDustIsReal() {
        assertTrue(ExecutionMath.supportsFullBalance("uni"))
        assertFalse(ExecutionMath.supportsFullBalance("paraswap"))
        assertFalse(ExecutionMath.supportsFullBalance("kyber"))
        // Real dust is counted only where full balance is not verifiable.
        assertEquals(0.0, ExecutionMath.routeDustLossUsd(listOf(1000.0), 10, listOf(1.0), listOf(true)), 0.0)
        assertEquals(1.0, ExecutionMath.routeDustLossUsd(listOf(1000.0), 10, listOf(1.0), listOf(false)), 1e-9)
    }

    @Test
    fun baseAndArbHaveVerifiedLendersAndTokens() {
        for (cid in listOf("eth", "base", "arb")) {
            assertTrue(ChainRegistry.lendersForChain(cid).any { it.verified && it.feeBps != null })
            assertTrue(ChainRegistry.tokensForChain(cid).any { it.symbol == "WETH" })
            assertTrue(ChainRegistry.tokensForChain(cid).any { it.symbol == "USDC" })
        }
    }
}
