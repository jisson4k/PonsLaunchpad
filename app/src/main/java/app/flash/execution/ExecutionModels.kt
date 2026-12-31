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
    val netUsd: Double? = null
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
    val stageTimingsMs: Map<String, Long> = emptyMap()
)
