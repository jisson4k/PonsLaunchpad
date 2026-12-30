package app.flash.execution

import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.scanner.Deal

sealed interface AutoDecision {
    data class Execute(val reason: String = "green") : AutoDecision
    data class Skip(val reason: String) : AutoDecision
}

/** Execution-only limits and state used by [AutoFlashController]. */
data class AutoFlashState(
    val inFlightChains: Set<String> = emptySet(),
    val lastSentAtMsByDeal: Map<String, Long> = emptyMap(),
    val lastFailedQuoteAtMsByDeal: Map<String, Long> = emptyMap(),
    val dailyGasSpentUsd: Double = 0.0,
    val gasBalanceUsdByChain: Map<String, Double> = emptyMap(),
    val latestQuoteAtMsByDeal: Map<String, Long> = emptyMap(),
    val latestNetUsdByDeal: Map<String, Double> = emptyMap()
)

/**
 * Pure Auto Flash decision rules:
 * - one in-flight trade per chain
 * - same pair cooldown 30 s after a send
 * - skip an old quote when a newer quote for the same pair is better
 * - never resend a failed deal without a fresh quote
 * - limits: min net, max gas per trade, daily gas cap, gas floor per chain
 * These limits apply only to execution; the scanner never reads them.
 */
class AutoFlashController(private val clock: () -> Long = System::currentTimeMillis) {
    fun onQuote(state: AutoFlashState, deal: Deal): AutoFlashState {
        val existingTs = state.latestQuoteAtMsByDeal[deal.id] ?: 0L
        if (deal.best.quotedAtMs <= existingTs) return state
        return state.copy(
            latestQuoteAtMsByDeal = state.latestQuoteAtMsByDeal + (deal.id to deal.best.quotedAtMs),
            latestNetUsdByDeal = state.latestNetUsdByDeal + (deal.id to deal.best.netProfitUsd)
        )
    }

    fun evaluate(deal: Deal, armedChains: Set<String>, settings: FlashSettings, state: AutoFlashState): AutoDecision {
        val opp = deal.best
        if (deal.chainId !in armedChains) return AutoDecision.Skip("no executor")
        if (opp.strategy == FlashStrategy.LIQUIDATION) return AutoDecision.Skip("off")
        if (!settings.autoFlashEnabled) return AutoDecision.Skip("off")
        if (opp.netProfitUsd < settings.autoFlashMinNetUsd) return AutoDecision.Skip("below min")
        if (opp.gasUsd > settings.autoFlashMaxGasUsd) return AutoDecision.Skip("gas cap")
        if (state.dailyGasSpentUsd + opp.gasUsd > settings.autoFlashDailyGasCapUsd) return AutoDecision.Skip("daily cap")
        val gasBal = state.gasBalanceUsdByChain[deal.chainId] ?: 0.0
        if (gasBal < settings.gasFloorUsd) return AutoDecision.Skip("no gas")
        if (deal.chainId in state.inFlightChains) return AutoDecision.Skip("in flight")
        val lastSent = state.lastSentAtMsByDeal[deal.id]
        if (lastSent != null && clock() - lastSent < 30_000L) return AutoDecision.Skip("cooldown")
        if (state.lastFailedQuoteAtMsByDeal[deal.id] == opp.quotedAtMs) return AutoDecision.Skip("failed")
        val latestTs = state.latestQuoteAtMsByDeal[deal.id]
        val latestNet = state.latestNetUsdByDeal[deal.id]
        if (latestTs != null && latestTs > opp.quotedAtMs && (latestNet ?: Double.NEGATIVE_INFINITY) > opp.netProfitUsd) {
            return AutoDecision.Skip("newer quote")
        }
        return AutoDecision.Execute()
    }
}
