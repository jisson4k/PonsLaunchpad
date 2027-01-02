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
    val fullBalanceLegs: List<Boolean> = emptyList(),
    /** W1.1: true only after the exact executor calldata was built and eth_call succeeded at the latest block. */
    val verified: Boolean = true,
    /** W1.2: chain block at which the green was verified (0 = unknown / not verified). */
    val verifiedBlock: Long = 0L,
    /** W1.2: wall-clock time of the latest-block verification. */
    val verifiedAtMs: Long = 0L,
    /** W1.1: true when net > 0 but the eth_call verification failed or is missing (grey/amber, never green). */
    val candidate: Boolean = false,
    /** W1.6: one-line reason when a candidate is not green (e.g. "Gone: now -$42.97 at $30k"). */
    val skipReason: String = "",
    /** W1.3/W5.3: milliseconds spent in latest-block verification (build + eth_call). */
    val verifyMs: Long = 0L,
    /** Round 11: exact pool identity per leg (RouteValidator). Empty only for old cached rows. */
    val legPoolIds: List<String> = emptyList()
) {
    /** W1.1: green only when net after loan fee, gas and dust is above $0 AND the exact executor
     *  transaction returned success from eth_call at the latest block. */
    val isGreen: Boolean get() = verified && !candidate && app.flash.execution.ExecutionMath.isGreen(netProfitUsd)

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
    val allowAggregators: Boolean = true,
    /** W1.1: optional eth_call state override per chain (live-scan proof places the executor runtime). */
    val verifyStateOverrideByChain: Map<String, org.json.JSONObject> = emptyMap()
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
    val droppedRows: List<String> = emptyList(),
    /** W4.4: measured RPC latency (ms) per chain for this cycle. */
    val rpcLatencyMsByChain: Map<String, Long> = emptyMap(),
    /** W4.4: real measured slow-network reason (RPC latency / timeout / deadline); blank = not slow. */
    val slowReason: String = "",
    /** W1.5: candidate -> verified green latency p50 in ms for this cycle (0 = no green verified). */
    val verifyMsByChain: Map<String, Long> = emptyMap(),
    /** Round 11: per-chain feed status for Settings > Network (mode, last block, endpoint, health). */
    val feedStatusByChain: Map<String, String> = emptyMap()
)
