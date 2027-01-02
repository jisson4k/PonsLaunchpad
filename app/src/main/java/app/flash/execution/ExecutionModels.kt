package app.flash.execution

import androidx.compose.runtime.Immutable
import app.flash.data.ChainSpec

enum class ExecPhase { SIGNING, SENT, DONE, SKIPPED, FAILED }

@Immutable
data class ExecBadge(
    val dealId: String,
    val phase: ExecPhase,
    val label: String,
    val txHash: String = "",
    val explorerUrl: String = "",
    val netUsd: Double? = null,
    /** W1.6: full skip / failure reason shown only in the expanded card. */
    val detail: String = "",
    /** Round 11: when this badge was set (ms). Resolved badges clear after a few seconds. */
    val createdAtMs: Long = 0L
)

data class ExecutionContext(
    val walletAddress: String,
    val privateKeyHex: String,
    val executorAddress: String,
    val chain: ChainSpec,
    val rpcUrl: String,
    val sendRpcUrl: String,
    val slippageBps: Int,
    val minNetUsd: Double,
    val priceInUsd: Double,
    val isAuto: Boolean,
    val onPhase: suspend (ExecBadge) -> Unit = {}
)

data class ExecOutcome(
    val ok: Boolean,
    val skipped: Boolean,
    val reason: String,
    val txHash: String = "",
    val explorerUrl: String = "",
    val realizedNetUsd: Double? = null,
    val gasPaidUsd: Double = 0.0,
    val message: String = "",
    val expectedNetUsd: Double? = null,
    /** A5: measured milliseconds per pipeline stage (quote_build, simulate, sign, send, receipt, quote_to_sent). */
    val stageTimingsMs: Map<String, Long> = emptyMap(),
    /** W1.6: short one-line card label for a skip (e.g. "Gone: now -$42.97 at $30k"). */
    val shortMessage: String = "",
    /** W1.4: size that was actually chosen from the fresh ladder before sending. */
    val chosenSizeUsd: Double = 0.0
)
