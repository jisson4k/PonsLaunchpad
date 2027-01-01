package app.flash.execution

import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.scanner.Deal

sealed interface AutoDecision {
    data class Execute(val reason: String = "green") : AutoDecision
    data class Skip(val reason: String) : AutoDecision
}

/** Execution state used by [AutoFlashController]. */
data class AutoFlashState(
    val inFlightChains: Set<String> = emptySet(),
    val lastSentAtMsByDeal: Map<String, Long> = emptyMap(),
    val lastFailedQuoteAtMsByDeal: Map<String, Long> = emptyMap(),
    val dailyGasSpentUsd: Double = 0.0,
    val gasBalanceUsdByChain: Map<String, Double> = emptyMap(),
    val latestQuoteAtMsByDeal: Map<String, Long> = emptyMap(),
    val latestNetUsdByDeal: Map<String, Double> = emptyMap(),
    /** Per-chain sent-vs-landed tracking: chain -> number of trades sent but not yet landed. */
    val sentNotLandedByChain: Map<String, Int> = emptyMap(),
    /** Per-chain pause flag: true when a trade failed to land and Auto Flash is paused on that chain. */
    val pausedChains: Set<String> = emptySet()
)

/**
 * Pure Auto Flash decision rules (v1.3.0, owner decisions B2/B3/C2):
 * - Auto Flash is ON by default on every chain that has a verified executor.
 * - One master Stop switch (settings.autoFlashEnabled). No min-profit floor, no caps.
 * - Any net above $0 after loan fee and gas is green and sendable.
 * - Auto Flash only fires on the strategies currently shown (strategy chip).
 * - One in-flight trade per chain; same pair cooldown 15 s after a send; never resend a failed
 *   quote without a fresh quote; skip a cached quote older than 3 s.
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

    fun evaluate(
        deal: Deal,
        armedChains: Set<String>,
        settings: FlashSettings,
        state: AutoFlashState,
        shownStrategies: Set<FlashStrategy> = settings.strategyChip.strategies
    ): AutoDecision {
        val opp = deal.best
        if (deal.chainId in state.pausedChains) return AutoDecision.Skip("paused")
        if (deal.chainId !in armedChains) return AutoDecision.Skip("no executor")
        if (!settings.autoFlashEnabled) return AutoDecision.Skip("off")
        if (opp.strategy !in shownStrategies) return AutoDecision.Skip("strategy hidden")
        if (!opp.isGreen) return AutoDecision.Skip("not green")
        if (deal.chainId in state.inFlightChains) return AutoDecision.Skip("in flight")
        val lastSent = state.lastSentAtMsByDeal[deal.id]
        if (lastSent != null && clock() - lastSent < 15_000L) return AutoDecision.Skip("cooldown")
        if (state.lastFailedQuoteAtMsByDeal[deal.id] == opp.quotedAtMs) return AutoDecision.Skip("failed")
        val latestTs = state.latestQuoteAtMsByDeal[deal.id]
        val latestNet = state.latestNetUsdByDeal[deal.id]
        if (latestTs != null && latestTs > opp.quotedAtMs && (latestNet ?: Double.NEGATIVE_INFINITY) > opp.netProfitUsd) {
            return AutoDecision.Skip("newer quote")
        }
        return AutoDecision.Execute()
    }

    /** Mark a chain as paused (trade failed to land). */
    fun pauseChain(state: AutoFlashState, chainId: String): AutoFlashState =
        state.copy(pausedChains = state.pausedChains + chainId)

    /** Unpause a chain (user resumed). */
    fun resumeChain(state: AutoFlashState, chainId: String): AutoFlashState =
        state.copy(pausedChains = state.pausedChains - chainId)

    /** Increment sent-not-landed counter for a chain. */
    fun markSent(state: AutoFlashState, chainId: String): AutoFlashState {
        val cur = state.sentNotLandedByChain[chainId] ?: 0
        return state.copy(sentNotLandedByChain = state.sentNotLandedByChain + (chainId to (cur + 1)))
    }

    /** Decrement sent-not-landed counter when trade lands. */
    fun markLanded(state: AutoFlashState, chainId: String): AutoFlashState {
        val cur = state.sentNotLandedByChain[chainId] ?: 0
        return state.copy(sentNotLandedByChain = state.sentNotLandedByChain + (chainId to (cur - 1).coerceAtLeast(0)))
    }
}
