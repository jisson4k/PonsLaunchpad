package com.nabil.ponslauncher.crypto

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Anchor instruction data encoders for Solana flash loan protocols.
 * Discriminators verified directly via SHA-256("global:<instruction_name>")[0..8]:
 * - Kamino Lending (KLend2g3cP87fffoy8q1mQqGKjrxjC8boSyAYavgmjD):
 *     flash_borrow_reserve_liquidity -> 87e734a70734d4c1
 *     flash_repay_reserve_liquidity  -> b97500cb60f5b4ba
 * - MarginFi v2 (MFv2hWf31Z9kbCa1snEPYctwafyhdvnV7FZnsebVacA):
 *     lending_account_start_flashloan -> 0e8321dc51bab46b
 *     lending_account_end_flashloan   -> 697cc96a9902089c
 * Source references recorded in ADDRESSES.md.
 */
object SolanaFlashBuilder {
    const val KAMINO_PROGRAM_ID = "KLend2g3cP87fffoy8q1mQqGKjrxjC8boSyAYavgmjD"
    const val MARGINFI_PROGRAM_ID = "MFv2hWf31Z9kbCa1snEPYctwafyhdvnV7FZnsebVacA"

    fun anchorDiscriminator(instructionName: String): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("global:$instructionName".toByteArray(Charsets.UTF_8))
        return digest.copyOfRange(0, 8)
    }

    /** Kamino flash_borrow_reserve_liquidity(liquidity_amount: u64) */
    fun kaminoFlashBorrowData(liquidityAmount: Long): ByteArray {
        require(liquidityAmount > 0L) { "Amount must be positive" }
        val disc = anchorDiscriminator("flash_borrow_reserve_liquidity")
        return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .put(disc)
            .putLong(liquidityAmount)
            .array()
    }

    /** Kamino flash_repay_reserve_liquidity(liquidity_amount: u64, borrow_instruction_index: u8) */
    fun kaminoFlashRepayData(liquidityAmount: Long, borrowInstructionIndex: Int): ByteArray {
        require(liquidityAmount > 0L) { "Amount must be positive" }
        require(borrowInstructionIndex in 0..255) { "Instruction index out of u8 range" }
        val disc = anchorDiscriminator("flash_repay_reserve_liquidity")
        return ByteBuffer.allocate(17).order(ByteOrder.LITTLE_ENDIAN)
            .put(disc)
            .putLong(liquidityAmount)
            .put(borrowInstructionIndex.toByte())
            .array()
    }

    /** MarginFi v2 lending_account_start_flashloan(end_index: u64) */
    fun marginfiStartFlashloanData(endInstructionIndex: Long): ByteArray {
        require(endInstructionIndex >= 1L) { "end_index must be >= 1" }
        val disc = anchorDiscriminator("lending_account_start_flashloan")
        return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .put(disc)
            .putLong(endInstructionIndex)
            .array()
    }

    /** MarginFi v2 lending_account_end_flashloan() */
    fun marginfiEndFlashloanData(): ByteArray =
        anchorDiscriminator("lending_account_end_flashloan")

    // ---- Signer-is-beneficiary plan ----
    // Output of a Solana flash loan is always sent to the signer's own associated token account (ATA).
    // The ATA is derived on chain by the Associated Token Account program from (owner = signer, mint),
    // so no instruction in the plan can pay any other account. The signer is the fee payer and the only signer.

    sealed interface AccountRef {
        data class Key(val address: String, val isSigner: Boolean, val isWritable: Boolean) : AccountRef
        /** The signer's associated token account for [mint]; owner is always the signer. */
        data class SignerAta(val owner: String, val mint: String, val tokenProgram: String = SolanaTxBuilder.TOKEN_PROGRAM_ID) : AccountRef
    }

    data class Instruction(val programId: String, val accounts: List<AccountRef>, val data: ByteArray)

    data class FlashTxPlan(
        val feePayer: String,
        val instructions: List<Instruction>
    )

    /** SPL Token Transfer instruction data: tag 3 (Transfer) + amount u64 little-endian. */
    fun splTransferData(amount: Long): ByteArray {
        require(amount >= 0L) { "Negative amount" }
        return ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
            .put(3.toByte())
            .putLong(amount)
            .array()
    }

    /**
     * Builds the Kamino flash plan: borrow -> (strategy instructions) -> repay -> transfer the output
     * SPL amount into the signer's own token account (ATA). Signer pays the fee and is the only signer.
     */
    fun buildKaminoFlashPlan(
        signerAddress: String,
        mintAddress: String,
        reserveAddress: String,
        liquidityAmount: Long,
        outputAmount: Long
    ): FlashTxPlan {
        require(signerAddress.isNotBlank()) { "Signer required" }
        require(mintAddress.isNotBlank()) { "Mint required" }
        val signer = AccountRef.Key(signerAddress, isSigner = true, isWritable = true)
        val reserve = AccountRef.Key(reserveAddress, isSigner = false, isWritable = true)
        val mint = AccountRef.Key(mintAddress, isSigner = false, isWritable = false)
        val signerAta = AccountRef.SignerAta(owner = signerAddress, mint = mintAddress)
        return FlashTxPlan(
            feePayer = signerAddress,
            instructions = listOf(
                Instruction(KAMINO_PROGRAM_ID, listOf(signer, reserve, mint), kaminoFlashBorrowData(liquidityAmount)),
                Instruction(KAMINO_PROGRAM_ID, listOf(signer, reserve, mint), kaminoFlashRepayData(liquidityAmount, 0)),
                Instruction(
                    SolanaTxBuilder.TOKEN_PROGRAM_ID,
                    listOf(
                        signerAta,
                        mint,
                        AccountRef.Key(signerAddress, isSigner = true, isWritable = false)
                    ),
                    splTransferData(outputAmount)
                )
            )
        )
    }
}
