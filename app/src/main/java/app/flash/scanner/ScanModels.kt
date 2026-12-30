package app.flash.scanner

import androidx.compose.runtime.Immutable
import app.flash.data.ChainFamily
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy

enum class RouteKind { ROUND_TRIP, CROSS_VENUE, TRIANGULAR, LIQUIDATION }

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
    val family: ChainFamily = ChainFamily.EVM,
    val pairLabel: String,
    val strategy: FlashStrategy,
    val tokenInAddress: String,
    val tokenInSymbol: String,
    val tokenInDecimals: Int,
    val tokenOutAddress: String,
    val tokenOutSymbol: String,
    val tokenOutDecimals: Int,
    val sizeUsd: Double,
    val amountInHuman: Double,
    val amountInRaw: String,
    val routeLabel: String,
    val routeKind: RouteKind,
    val legs: List<RouteLeg>,
    val grossDiffUsd: Double,
    val loanFeeBps: Int?,
    val lenderId: String = "",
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
    val isGreen: Boolean get() = netProfitUsd >= FlashSettings.GREEN_MIN_NET_USD
}

/** One pair: its best live opportunity now plus the size table. Stable id across cycles. */
@Immutable
data class Deal(
    val id: String,
    val chainId: String,
    val chainName: String,
    val family: ChainFamily,
    val pairLabel: String,
    val strategy: FlashStrategy,
    val tokenInSymbol: String,
    val tokenOutSymbol: String,
    val best: ScanOpportunity,
    val bySize: List<ScanOpportunity>,
    val updatedAtMs: Long,
    val sizesFound: Int,
    val totalQuotes: Int
) {
    val isGreen: Boolean get() = best.isGreen
}

/** What the scanner needs for one cycle. It never carries owner sizing or min-net settings. */
data class ScanRequest(
    val enabledChainIds: Set<String>,
    val strategies: Set<FlashStrategy> = FlashStrategy.entries.toSet(),
    val rpcUrls: Map<String, String> = emptyMap(),
    val walletAddress: String = "",
    val executorByChain: Map<String, String> = emptyMap()
)

@Immutable
data class CycleStats(
    val cycleNumber: Int,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val durationMs: Long,
    val pairsScanned: Int,
    val greens: Int,
    val quotesRequested: Int,
    val quotesFailed: Int,
    val sourceHealth: Map<String, String>,
    val chainLastRefreshMs: Map<String, Long>,
    val errors: List<String>,
    val notes: List<String>
)
