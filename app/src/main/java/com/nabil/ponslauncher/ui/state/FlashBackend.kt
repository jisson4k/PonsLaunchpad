package com.nabil.ponslauncher.ui.state

import com.nabil.ponslauncher.crypto.FlashAbi
import com.nabil.ponslauncher.crypto.TradeAbi
import com.nabil.ponslauncher.data.FlashApproval
import java.math.BigInteger

/**
 * Shared flash execution engine helpers used by both the Flash tab and Discover deal cards.
 * Pure logic lives here so unit tests can prove the approval-then-send sequence and the
 * staleness rule without any network.
 */
object FlashBackend {
    const val STALE_BLOCK_LIMIT = 2L

    const val APPROVAL_ERC20 = "erc20"
    const val APPROVAL_DELEGATION = "approveDelegation"
    const val APPROVAL_PERMIT2 = "permit2"

    data class SequenceOutcome<T>(
        val approvalsSent: List<FlashApproval>,
        val mainResult: T?,
        val failedApproval: FlashApproval? = null
    )

    /** A simulation is stale when the chain moved more than [limit] blocks since it ran. */
    fun isStale(simulatedBlock: Long, currentBlock: Long, limit: Long = STALE_BLOCK_LIMIT): Boolean =
        simulatedBlock > 0L && currentBlock > 0L && (currentBlock - simulatedBlock) > limit

    fun needsApproval(currentAllowance: BigInteger, required: BigInteger): Boolean =
        required.signum() > 0 && currentAllowance < required

    /** Builds the transaction data for an approval, in the exact format each protocol expects. */
    fun approvalData(approval: FlashApproval, permit2ExpirySec: Long = 0L): String = when (approval.kind) {
        APPROVAL_DELEGATION -> FlashAbi.aaveApproveDelegation(approval.spender, approval.amountRaw)
        APPROVAL_PERMIT2 -> {
            // Permit2.approve(token, spender, uint160 amount, uint48 expiration)
            "0x" + TradeAbi.sel("approve(address,address,uint160,uint48)") +
                TradeAbi.wordAddr(approval.token) +
                TradeAbi.wordAddr(approval.spender) +
                TradeAbi.word(approval.amountRaw) +
                TradeAbi.word(permit2ExpirySec)
        }
        else -> TradeAbi.erc20Approve(approval.spender, approval.amountRaw)
    }

    /**
     * Returns the approvals that must be sent before the main transaction, in order:
     * de-duplicated per (kind, token, spender) keeping the largest amount, and only when the
     * current allowance is lower than the required amount.
     */
    fun planApprovals(
        required: List<FlashApproval>,
        currentAllowance: (FlashApproval) -> BigInteger
    ): List<FlashApproval> {
        val merged = LinkedHashMap<String, FlashApproval>()
        for (a in required) {
            if (a.amountRaw.signum() <= 0) continue
            val key = "${a.kind}|${a.target.lowercase()}|${a.token.lowercase()}|${a.spender.lowercase()}"
            val prev = merged[key]
            merged[key] = if (prev == null || a.amountRaw > prev.amountRaw) a else prev
        }
        return merged.values.filter { needsApproval(currentAllowance(it), it.amountRaw) }
    }

    /**
     * Sends each approval, waits for it to succeed, then calls [sendMain].
     * If any approval fails, the main transaction is NOT sent and that error is returned.
     * [sendApproval] returns null on success (after the receipt confirmed) or an error message.
     */
    suspend fun <T> runApprovalThenMain(
        approvals: List<FlashApproval>,
        sendApproval: suspend (FlashApproval) -> String?,
        sendMain: suspend () -> T
    ): SequenceOutcome<T> {
        val done = mutableListOf<FlashApproval>()
        for (a in approvals) {
            val err = sendApproval(a)
            if (err != null) return SequenceOutcome(done, null, a)
            done += a
        }
        return SequenceOutcome(done, sendMain())
    }

    fun beneficiaryLine(signer: String): String = "Profit goes to $signer"
}
