package app.flash.scanner

import androidx.compose.runtime.Immutable
import app.flash.data.ChainFamily

enum class RouteKind { ROUND_TRIP, CROSS_VENUE, TRIANGULAR }

@Immutable
data class RouteLeg(
    val source: String,
    val fromSymbol: String,
    val toSymbol: String,
    val amountOutHuman: Double
)

/** One quoted route at one size on one pair. All money fields are USD. */
@Immutable
data class ScanOpportunity(
    val id: String,
    val chainId: String,
    val family: ChainFamily,
    val pairLabel: String,
    val tokenInAddress: String,
    val tokenInSymbol: String,
    val tokenInDecimals: Int,
    val tokenOutAddress: String,
    val tokenOutSymbol: String,
    val tokenOutDecimals: Int,
    val sizeUsd: Double,
    val amountInHuman: Double,
    val routeLabel: String,
    val routeKind: RouteKind,
    val legs: List<RouteLeg>,
    val grossDiffUsd: Double,
    val loanFeeBps: Int?,
    val lenderName: String,
    val loanFeeLabel: String,
    val loanFeeUsd: Double,
    val dexFeeNote: String,
    val gasUsd: Double,
    val gasNote: String,
    val netProfitUsd: Double,
    val quoteTimeMs: Long,
    val quotedAtMs: Long,
    val source: String,
    val liquidityCapped: Boolean = false,
    val buySourceId: String = "",
    val sellSourceId: String = ""
) {
    val isGreen: Boolean get() = netProfitUsd >= GREEN_MIN_NET_USD

    companion object {
        const val GREEN_MIN_NET_USD = 1.0
    }
}

sealed interface ScanSuggestion {
    val text: String

    data class BetterSize(val sizeUsd: Double, val netUsd: Double) : ScanSuggestion {
        override val text: String get() = "Try ${app.flash.data.ScanSizes.format(sizeUsd)} size → net ${usd(netUsd)}"
    }

    data class BetterRoute(val routeLabel: String, val sizeUsd: Double, val netUsd: Double) : ScanSuggestion {
        override val text: String get() = "Use route $routeLabel at ${app.flash.data.ScanSizes.format(sizeUsd)} → net ${usd(netUsd)}"
    }

    data class CheaperLender(val lenderName: String, val feeBps: Int, val netUsd: Double) : ScanSuggestion {
        override val text: String get() = "Borrow from $lenderName ($feeBps bps) → net ${usd(netUsd)}"
    }

    data class WaitForGas(val targetGwei: Double, val netUsd: Double) : ScanSuggestion {
        override val text: String get() = "Wait for gas ≤ ${"%.3f".format(java.util.Locale.US, targetGwei)} gwei → net ${usd(netUsd)}"
    }

    data class OtherChain(val chainId: String, val chainName: String, val netUsd: Double) : ScanSuggestion {
        override val text: String get() = "Same pair is green on $chainName → net ${usd(netUsd)}"
    }
}

private fun usd(v: Double): String = app.flash.data.ScanSizes.format(v).let { if (v > 0) "+$it" else it }

/** A pair on a chain: its best opportunity now, the full size/route table, and live suggestions. */
@Immutable
data class PairDeal(
    val id: String,
    val chainId: String,
    val chainName: String,
    val family: ChainFamily,
    val pairLabel: String,
    val tokenInSymbol: String,
    val tokenOutSymbol: String,
    val best: ScanOpportunity,
    val bySize: List<ScanOpportunity>,
    val suggestions: List<ScanSuggestion>,
    val updatedAtMs: Long,
    val sizesFound: Int,
    val totalQuotes: Int
) {
    val isGreen: Boolean get() = best.isGreen
}

@Immutable
data class ScanResult(
    val deals: List<PairDeal>,
    val opportunities: List<ScanOpportunity>,
    val errors: List<String>,
    val notes: List<String>,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val chainLastRefreshMs: Map<String, Long>,
    val quotesRequested: Int,
    val quotesFailed: Int
) {
    val greens: List<PairDeal> get() = deals.filter { it.isGreen }
    val closest: List<PairDeal> get() = deals.filterNot { it.isGreen }.sortedByDescending { it.best.netProfitUsd }.take(5)
    val durationMs: Long get() = (finishedAtMs - startedAtMs).coerceAtLeast(1L)
}
