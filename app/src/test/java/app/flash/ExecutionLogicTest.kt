package app.flash

import app.flash.data.ChainFamily
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.execution.AutoDecision
import app.flash.execution.AutoFlashController
import app.flash.execution.AutoFlashState
import app.flash.execution.NonceManager
import app.flash.scanner.Deal
import app.flash.scanner.RouteKind
import app.flash.scanner.RouteLeg
import app.flash.scanner.ScanOpportunity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.util.concurrent.atomic.AtomicInteger

/** Execution-layer pure logic: nonce manager under concurrency and Auto Flash rules. */
class ExecutionLogicTest {

    private fun deal(
        id: String = "base_WETH_USDC",
        chainId: String = "base",
        netUsd: Double = 2.5,
        gasUsd: Double = 0.05,
        quotedAtMs: Long = 1_000L,
        strategy: FlashStrategy = FlashStrategy.ARBITRAGE
    ): Deal {
        val opp = ScanOpportunity(
            id = "opp_$id",
            chainId = chainId,
            family = ChainFamily.EVM,
            pairLabel = "WETH/USDC",
            strategy = strategy,
            tokenInAddress = "0x" + "1".repeat(40),
            tokenInSymbol = "WETH",
            tokenInDecimals = 18,
            tokenOutAddress = "0x" + "2".repeat(40),
            tokenOutSymbol = "USDC",
            tokenOutDecimals = 6,
            sizeUsd = 1_000.0,
            amountInHuman = 1.0,
            amountInRaw = "1000000000000000000",
            routeLabel = "ParaSwap → Kyber",
            routeKind = RouteKind.CROSS_VENUE,
            legs = listOf(RouteLeg("ParaSwap", "WETH", "USDC", 3_000.0), RouteLeg("Kyber", "USDC", "WETH", 1.002)),
            grossDiffUsd = 4.0,
            loanFeeBps = 0,
            lenderId = "balancer",
            lenderName = "Balancer V2 Vault",
            loanFeeLabel = "Balancer V2 Vault 0%",
            loanFeeUsd = 0.0,
            dexFeeNote = "inside quotes",
            gasUsd = gasUsd,
            gasNote = "est.",
            netProfitUsd = netUsd,
            quoteTimeMs = 50L,
            quotedAtMs = quotedAtMs,
            source = "ParaSwap + Kyber",
            buySourceId = "paraswap",
            sellSourceId = "kyber"
        )
        return Deal(
            id = id, chainId = chainId, chainName = "Base", family = ChainFamily.EVM,
            pairLabel = "WETH/USDC", strategy = strategy, tokenInSymbol = "WETH", tokenOutSymbol = "USDC",
            best = opp, bySize = listOf(opp), updatedAtMs = quotedAtMs, sizesFound = 1, totalQuotes = 4
        )
    }

    @Test
    fun nonceManagerAllocatesUniqueNoncesUnderConcurrency() = runBlocking {
        val fetched = AtomicInteger(0)
        val nm = NonceManager { _, _, _ ->
            fetched.incrementAndGet()
            BigInteger.valueOf(41)
        }
        val nonces = (1..50).map { async(Dispatchers.Default) { nm.next(8453L, "https://rpc.test", "0xabc") } }.awaitAll()
        assertEquals((41..90).map { BigInteger.valueOf(it.toLong()) }, nonces.sortedBy { it.toInt() })
        assertEquals(1, fetched.get())
        assertEquals(BigInteger.valueOf(91), nm.peek(8453L, "0xABC"))
        nm.resync(8453L, "0xabc")
        assertEquals(null, nm.peek(8453L, "0xabc"))
    }

    @Test
    fun nonceManagerKeepsChainsSeparate() = runBlocking {
        val nm = NonceManager { _, _, _ -> BigInteger.valueOf(7) }
        assertEquals(BigInteger.valueOf(7), nm.next(1L, "rpc", "0xabc"))
        assertEquals(BigInteger.valueOf(8), nm.next(1L, "rpc", "0xabc"))
        assertEquals(BigInteger.valueOf(7), nm.next(8453L, "rpc", "0xabc"))
    }

    @Test
    fun autoFlashExecutesGreenDealWhenArmedAndFunded() {
        val ctrl = AutoFlashController(clock = { 100_000L })
        val d = deal()
        val st = AutoFlashState(gasBalanceUsdByChain = mapOf("base" to 5.0))
        val res = ctrl.evaluate(d, setOf("base"), FlashSettings(), st)
        assertTrue(res is AutoDecision.Execute)
    }

    @Test
    fun autoFlashSkipsUnarmedBelowMinGasCapDailyCapNoGas() {
        val ctrl = AutoFlashController(clock = { 100_000L })
        val d = deal()
        val s = FlashSettings()
        assertTrue(ctrl.evaluate(d, emptySet(), s, AutoFlashState(gasBalanceUsdByChain = mapOf("base" to 5.0))) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(deal(netUsd = 0.5), setOf("base"), s, AutoFlashState(gasBalanceUsdByChain = mapOf("base" to 5.0))) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(deal(gasUsd = 3.0), setOf("base"), s, AutoFlashState(gasBalanceUsdByChain = mapOf("base" to 5.0))) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, AutoFlashState(dailyGasSpentUsd = 9.99, gasBalanceUsdByChain = mapOf("base" to 5.0))) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, AutoFlashState(gasBalanceUsdByChain = mapOf("base" to 0.1))) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(d, setOf("base"), FlashSettings(autoFlashEnabled = false), AutoFlashState(gasBalanceUsdByChain = mapOf("base" to 5.0))) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(deal(strategy = FlashStrategy.LIQUIDATION), setOf("base"), s, AutoFlashState(gasBalanceUsdByChain = mapOf("base" to 5.0))) is AutoDecision.Skip)
    }

    @Test
    fun autoFlashRespectsInFlightCooldownFailedAndNewerQuoteRules() {
        val ctrl = AutoFlashController(clock = { 100_000L })
        val d = deal(quotedAtMs = 1_000L)
        val s = FlashSettings()
        val funded = mapOf("base" to 5.0)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, AutoFlashState(inFlightChains = setOf("base"), gasBalanceUsdByChain = funded)) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, AutoFlashState(lastSentAtMsByDeal = mapOf(d.id to 90_000L), gasBalanceUsdByChain = funded)) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, AutoFlashState(lastSentAtMsByDeal = mapOf(d.id to 60_000L), gasBalanceUsdByChain = funded)) is AutoDecision.Execute)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, AutoFlashState(lastFailedQuoteAtMsByDeal = mapOf(d.id to 1_000L), gasBalanceUsdByChain = funded)) is AutoDecision.Skip)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, AutoFlashState(lastFailedQuoteAtMsByDeal = mapOf(d.id to 900L), gasBalanceUsdByChain = funded)) is AutoDecision.Execute)
        val newerBetter = AutoFlashState(latestQuoteAtMsByDeal = mapOf(d.id to 2_000L), latestNetUsdByDeal = mapOf(d.id to 9.0), gasBalanceUsdByChain = funded)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, newerBetter) is AutoDecision.Skip)
        val newerWorse = AutoFlashState(latestQuoteAtMsByDeal = mapOf(d.id to 2_000L), latestNetUsdByDeal = mapOf(d.id to 1.1), gasBalanceUsdByChain = funded)
        assertTrue(ctrl.evaluate(d, setOf("base"), s, newerWorse) is AutoDecision.Execute)
    }

    @Test
    fun onQuoteTracksOnlyNewerQuotes() {
        val ctrl = AutoFlashController(clock = { 0L })
        val st = ctrl.onQuote(AutoFlashState(), deal(quotedAtMs = 2_000L))
        assertEquals(2_000L, st.latestQuoteAtMsByDeal["base_WETH_USDC"])
        val older = ctrl.onQuote(st, deal(quotedAtMs = 1_000L, netUsd = 99.0))
        assertEquals(2.5, older.latestNetUsdByDeal["base_WETH_USDC"]!!, 0.0001)
    }
}
