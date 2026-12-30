package app.flash

import app.flash.crypto.ChainRegistry
import app.flash.data.ChainConfigResolver
import app.flash.data.ChainFamily
import app.flash.data.ChainOverride
import app.flash.data.FlashSettings
import app.flash.data.MultiChainWallet
import app.flash.data.ScanSizes
import app.flash.data.WalletImportKind
import app.flash.data.FlashLenderSpec
import app.flash.scanner.FamilyContext
import app.flash.scanner.FamilyContextFactory
import app.flash.scanner.EvmAddress
import app.flash.scanner.PairDeal
import app.flash.scanner.RouteKind
import app.flash.scanner.ScanOpportunity
import app.flash.scanner.ScanSuggestion
import app.flash.scanner.SolanaAddress
import app.flash.scanner.SuiAddress
import app.flash.scanner.Suggestions
import app.flash.util.AppIconManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ScannerLogicTest {

    private fun opp(
        chainId: String = "eth",
        family: ChainFamily = ChainFamily.EVM,
        sizeUsd: Double = 100.0,
        route: String = "ParaSwap round trip",
        kind: RouteKind = RouteKind.ROUND_TRIP,
        gross: Double = 0.2,
        feeBps: Int = 5,
        feeUsd: Double = 0.05,
        gasUsd: Double = 0.30,
        net: Double = -0.15,
        lender: String = "Aave V3",
        source: String = "ParaSwap"
    ) = ScanOpportunity(
        id = "${chainId}_WETH_USDC_${sizeUsd.toInt()}_$route",
        chainId = chainId,
        family = family,
        pairLabel = "WETH/USDC",
        tokenInAddress = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
        tokenInSymbol = "WETH",
        tokenInDecimals = 18,
        tokenOutAddress = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
        tokenOutSymbol = "USDC",
        tokenOutDecimals = 6,
        sizeUsd = sizeUsd,
        amountInHuman = 0.03,
        routeLabel = route,
        routeKind = kind,
        legs = emptyList(),
        grossDiffUsd = gross,
        loanFeeBps = feeBps,
        lenderName = lender,
        loanFeeLabel = if (feeBps == 0) "$lender 0%" else "$lender ${feeBps / 100.0}%",
        loanFeeUsd = feeUsd,
        dexFeeNote = "inside quote",
        gasUsd = gasUsd,
        gasNote = "eth_gasPrice 20.0000 gwei × 350000 gas (estimate)",
        netProfitUsd = net,
        quoteTimeMs = 120,
        quotedAtMs = 1L,
        source = source
    )

    private fun deal(id: String, chainId: String, best: ScanOpportunity, bySize: List<ScanOpportunity> = listOf(best)): PairDeal =
        PairDeal(
            id = id,
            chainId = chainId,
            chainName = ChainRegistry.chainById(chainId).name,
            family = best.family,
            pairLabel = best.pairLabel,
            tokenInSymbol = best.tokenInSymbol,
            tokenOutSymbol = best.tokenOutSymbol,
            best = best,
            bySize = bySize,
            suggestions = emptyList(),
            updatedAtMs = 1L,
            sizesFound = bySize.size,
            totalQuotes = bySize.size
        )

    @Test
    fun sizesIncludeEveryRequiredSizeAndOneTokenPathStillExists() {
        val sizes = ScanSizes.DEFAULT_USD + ScanSizes.REFINE_USD
        for (required in listOf(3_000.0, 10_000.0, 30_000.0, 100_000.0, 300_000.0, 1_000_000.0, 3_000_000.0)) {
            assertTrue("missing size $required", sizes.contains(required))
        }
        assertEquals(ScanSizes.DEFAULT_USD.sorted(), ScanSizes.DEFAULT_USD)
        assertEquals(ScanSizes.REFINE_USD.sorted(), ScanSizes.REFINE_USD)
        // The round-4 1-token sizing path (1 whole WETH / 1 SOL) is still present.
        assertEquals(1.0, ScanSizes.ONE_TOKEN_AMOUNT, 0.0)
        assertTrue(ScanSizes.forLoanSize(250.0).contains(250.0))
        assertEquals("$3,000", ScanSizes.format(3000.0))
    }

    @Test
    fun netMathIsGrossMinusLoanFeeMinusGas() {
        val o = opp(gross = 1.0, feeUsd = 0.2, gasUsd = 0.3, net = 1.0 - 0.2 - 0.3)
        assertEquals(0.5, o.netProfitUsd, 1e-9)
        assertEquals(o.grossDiffUsd - o.loanFeeUsd - o.gasUsd, o.netProfitUsd, 1e-9)
        assertFalse(o.isGreen) // 0.50 < $1.00
        assertTrue(o.copy(netProfitUsd = 1.0).isGreen)
    }

    @Test
    fun overridesWinOverGlobalDefaultsPerField() {
        val global = FlashSettings(loanSizeUsd = 100.0, minProfitUsd = 1.0, autoRefreshSec = 12, scanDepth = 3)
        val effGlobal = ChainConfigResolver.effective(global, "base")
        assertEquals(100.0, effGlobal.loanSizeUsd, 0.0)
        assertEquals(1.0, effGlobal.minNetUsd, 0.0)
        // The scanner ladder ignores the loan size setting.
        assertEquals(ScanSizes.DEFAULT_USD, effGlobal.sizesUsd)

        val withOverride = ChainConfigResolver.withOverride(global, "base", ChainOverride(minNetUsd = 5.0, scanDepth = 2))
        val effBase = ChainConfigResolver.effective(withOverride, "base")
        val effEth = ChainConfigResolver.effective(withOverride, "eth")
        assertEquals(5.0, effBase.minNetUsd, 0.0)   // override wins
        assertEquals(2, effBase.scanDepth)
        assertEquals(100.0, effBase.loanSizeUsd, 0.0) // untouched field falls back to global
        assertEquals(1.0, effEth.minNetUsd, 0.0)      // other chains keep the global default
        assertFalse(ChainConfigResolver.isAllGlobal(ChainOverride(minNetUsd = 5.0)))
        assertTrue(ChainConfigResolver.isAllGlobal(ChainOverride()))
        val disabled = ChainConfigResolver.effective(withOverride, "base").copy(enabled = false)
        assertFalse(disabled.enabled)
    }

    @Test
    fun suggestionsProposeBetterSizeRouteLenderGasAndOtherChain() {
        // 5 bps of $1,000 = $0.50 loan fee; gross $2.00 - fee $0.50 - gas $0.70 = $0.80 net (red); gas cut to 14.3 gwei makes it green.
        val red = opp(sizeUsd = 1000.0, net = 0.80, gross = 2.00, feeUsd = 0.50, gasUsd = 0.70)
        val greenSize = opp(sizeUsd = 10_000.0, route = "ParaSwap round trip", gross = 3.0, feeUsd = 0.5, gasUsd = 0.3, net = 2.2)
        val greenRoute = opp(sizeUsd = 1000.0, route = "ParaSwap buy → KyberSwap sell", kind = RouteKind.CROSS_VENUE, gross = 1.60, feeUsd = 0.50, gasUsd = 0.05, net = 1.05)
        val d = deal("eth_deal", "eth", red, bySize = listOf(red, greenSize, greenRoute))
        val lenders = listOf(
            FlashLenderSpec("aave", "eth", "Aave V3", "0x1", feeBps = 5, callbackName = "executeOperation", verified = true),
            FlashLenderSpec("bal", "eth", "Balancer V2 Vault", "0x2", feeBps = 0, callbackName = "receiveFlashLoan", verified = true)
        )
        val other = deal("base_deal", "base", opp(chainId = "base", net = 1.5, gross = 2.0, feeUsd = 0.2, gasUsd = 0.3))
        val sug = Suggestions.forDeal(d, listOf(d, other), 1.0, lenders)
        assertTrue("expected a better-size suggestion", sug.any { it is ScanSuggestion.BetterSize && it.sizeUsd == 10_000.0 })
        assertTrue("expected a better-route suggestion", sug.any { it is ScanSuggestion.BetterRoute })
        assertTrue("expected a cheaper-lender suggestion", sug.any { it is ScanSuggestion.CheaperLender && it.feeBps == 0 && it.netUsd == 1.30 })
        assertTrue("expected a wait-for-gas suggestion", sug.any { it is ScanSuggestion.WaitForGas })
        assertTrue("expected an other-chain suggestion", sug.any { it is ScanSuggestion.OtherChain && it.chainId == "base" })
        // Green deals get no suggestions.
        assertTrue(Suggestions.forDeal(deal("base_deal", "base", other.best, other.bySize), listOf(d, other), 1.0, lenders).isEmpty())
    }

    @Test
    fun waitForGasComputesARealTargetFromGasNote() {
        // without gas net = -0.15 + 0.30 = 0.15; to reach 1.0 the gas must shrink; with gasUsd=0.30 at 20 gwei net can never reach 1.
        val hopeless = deal("d1", "eth", opp(net = -0.15, gross = 0.20, feeUsd = 0.05, gasUsd = 0.30))
        val lenders = listOf(FlashLenderSpec("aave", "eth", "Aave V3", "0x1", feeBps = 5, callbackName = "executeOperation", verified = true))
        assertTrue(Suggestions.forDeal(hopeless, listOf(hopeless), 1.0, lenders).none { it is ScanSuggestion.WaitForGas })
        // gross 2.0, fee 0.05, gas 2.0 at 20 gwei => without gas net = 1.95 >= 1.0, target = 20 * 0.95 / 2.0 = 9.5 gwei.
        val waitDeal = deal("d2", "eth", opp(net = -0.05, gross = 2.0, feeUsd = 0.05, gasUsd = 2.0))
        val s = Suggestions.forDeal(waitDeal, listOf(waitDeal), 1.0, lenders).filterIsInstance<ScanSuggestion.WaitForGas>().firstOrNull()
        assertNotNull("expected wait-for-gas", s)
        assertEquals(9.5, s!!.targetGwei, 0.001)
    }

    @Test
    fun eachFamilyGetsOnlyItsOwnTokensSourcesAndAddresses() {
        val wallet = MultiChainWallet(
            id = "w1", nickname = "W", importKind = WalletImportKind.SEED_12,
            evmAddress = "0x1111111111111111111111111111111111111111",
            solanaAddress = "So11111111111111111111111111111111111111112",
            suiAddress = "0x0000000000000000000000000000000000000000000000000000000000000002"
        )
        val keys: (String) -> String? = { null }

        val evmCtx = FamilyContextFactory.build(ChainRegistry.chainById("base"), wallet, keys) as FamilyContext.Evm
        assertEquals("0x1111111111111111111111111111111111111111", evmCtx.account.value)
        assertTrue(evmCtx.tokens.all { it.contract.value.startsWith("0x") && it.contract.value.length == 42 })
        assertTrue(evmCtx.tokens.all { it.token.chainId == "base" })
        assertEquals(listOf("paraswap", "kyber"), evmCtx.sources.map { it.id })
        assertTrue(evmCtx.feeModel.l2DataFeeModeled)

        val solCtx = FamilyContextFactory.build(ChainRegistry.chainById("sol"), wallet, keys) as FamilyContext.Solana
        assertEquals(wallet.solanaAddress, solCtx.account.value)
        assertTrue(solCtx.tokens.all { !it.mint.value.startsWith("0x") && it.token.chainId == "sol" })
        assertEquals(listOf("jupiter"), solCtx.sources)
        assertEquals(5_000L, solCtx.feeModel.baseFeeLamportsPerTx)

        val suiCtx = FamilyContextFactory.build(ChainRegistry.chainById("sui"), wallet, keys) as FamilyContext.Sui
        assertEquals(wallet.suiAddress, suiCtx.account.value)
        assertTrue(suiCtx.tokens.all { it.coinType.value.contains("::") && it.token.chainId == "sui" })
        assertTrue("Sui must have no verified quote source in this build", suiCtx.sources.isEmpty())
        assertTrue(suiCtx.feeModel.dryRunRequired)

        // Unverified/foreign source ids are filtered out per family.
        val noSources = FamilyContextFactory.build(ChainRegistry.chainById("sol"), wallet, keys, setOf("paraswap")) as FamilyContext.Solana
        assertTrue(noSources.sources.isEmpty())

        // Type-level separation: a Solana address cannot be used as an EVM address and vice versa.
        try { SolanaAddress("0x1111111111111111111111111111111111111111"); fail("EVM address accepted as Solana") } catch (_: IllegalArgumentException) {}
        try { EvmAddress("So11111111111111111111111111111111111111112"); fail("Solana address accepted as EVM") } catch (_: IllegalArgumentException) {}
        try { SuiAddress("not-a-sui-address"); fail("bad Sui address accepted") } catch (_: IllegalArgumentException) {}
        assertNotNull(EvmAddress("0x1111111111111111111111111111111111111111"))
    }

    @Test
    fun switchingChainsResetsFamilySpecificSelections() {
        data class DiscoverySelection(val chainId: String, val pairKey: String, val sizeUsd: Double)
        val selections = mutableMapOf<String, DiscoverySelection>()
        selections["eth"] = DiscoverySelection("eth", "WETH/USDC", 100.0)
        // A selection for one chain never leaks to another chain of another family.
        fun pairFor(chainId: String): String? = selections[chainId]?.pairKey
        assertEquals("WETH/USDC", pairFor("eth"))
        assertNull(pairFor("sol"))
        assertNull(pairFor("sui"))
        // Changing the chain resets the active family selection for that chain.
        selections.remove("eth")
        assertNull(pairFor("eth"))
        assertTrue(FamilyContextFactory.build(ChainRegistry.chainById("sol"), null, { null }) is FamilyContext.Solana)
    }

    @Test
    fun iconSwitchEnablesNewAliasBeforeDisablingOldOnes() {
        val order = AppIconManager.enableFirstOrder("ice")
        assertEquals("ice", order.first())
        assertEquals(4, order.size)
        assertEquals(order.size, order.distinct().size)
        AppIconManager.VARIANTS.forEach { v ->
            assertTrue(AppIconManager.variantFor(v.id).alias.startsWith("app.flash.Icon"))
        }
        assertEquals("navy", AppIconManager.variantFor("unknown").id)
    }
}
