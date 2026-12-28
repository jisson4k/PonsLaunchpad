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
}
