package app.flash.scanner

import androidx.compose.runtime.Immutable
import app.flash.data.ChainFamily
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy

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
    val sellSourceId: String = "",
    val dustLossUsd: Double = 0.0,
    val slippageBps: Int = FlashSettings.AUTO_SLIPPAGE_BPS,
    /** A3: per-leg quote source ids in order (uni, paraswap, kyber). */
    val legSourceIds: List<String> = emptyList(),
    /** A1: per-leg full-balance flag (true = executor patches amountIn from balanceOf). */
    val fullBalanceLegs: List<Boolean> = emptyList()
) {
    /** B2: green when net after loan fee, gas and dust loss is above $0. */
    val isGreen: Boolean get() = app.flash.execution.ExecutionMath.isGreen(netProfitUsd)

    /** Net in basis points of the loan size (positive = profit, negative = cost). */
    val netBps: Double get() = if (sizeUsd > 0.0 && sizeUsd.isFinite()) netProfitUsd / sizeUsd * 10_000.0 else 0.0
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

/** What the scanner needs for one cycle. Sizing/slippage mirror the executor (A2/C3). */
data class ScanRequest(
    val enabledChainIds: Set<String>,
    val strategies: Set<FlashStrategy> = FlashStrategy.entries.toSet(),
    val rpcUrls: Map<String, String> = emptyMap(),
    val walletAddress: String = "",
    val executorByChain: Map<String, String> = emptyMap(),
    /** Manual mode: one loan size in USD capped by liquidity. Null = Auto ladder. */
    val manualLoanSizeUsd: Double? = null,
    /** Per-leg slippage in bps used for the minimum-guaranteed-output sizing (A2). */
    val slippageBps: Int = FlashSettings.AUTO_SLIPPAGE_BPS,
    /** Hard per-cycle deadline (D1). Partial results are kept. */
    val cycleDeadlineMs: Long = FlashSettings.SCAN_CYCLE_DEADLINE_MS,
    /** When false, only on-chain verified Uniswap v3 quotes are used (no off-chain aggregators). */
    val allowAggregators: Boolean = true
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
    val notes: List<String>,
    val droppedRows: List<String> = emptyList()
)
