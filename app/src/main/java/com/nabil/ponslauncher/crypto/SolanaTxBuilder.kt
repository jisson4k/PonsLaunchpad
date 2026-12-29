package com.nabil.ponslauncher.crypto

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin Solana transaction serializer and Jupiter v0 versioned-transaction signer.
 * References:
 * - SystemProgram::Transfer instruction layout (index u32 LE = 2, lamports u64 LE)
 * - ComputeBudgetProgram::SetComputeUnitPrice layout (tag u8 = 3, microLamports u64 LE)
 * - Solana VersionedTransaction wire format: compact-u16(sigCount) || sigs[64*sigCount] || messageBytes
 */
object SolanaTxBuilder {
    const val SYSTEM_PROGRAM_ID = "11111111111111111111111111111111"
    const val COMPUTE_BUDGET_PROGRAM_ID = "ComputeBudget111111111111111111111111111111"
    const val TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val ASSOCIATED_TOKEN_PROGRAM_ID = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"

    fun encodeCompactU16(value: Int): ByteArray {
        require(value in 0..0xFFFF) { "compact-u16 out of range: $value" }
        val out = ByteArrayOutputStream()
        var rem = value
        while (true) {
            var b = rem and 0x7F
            rem = rem ushr 7
            if (rem == 0) {
                out.write(b)
                break
            } else {
                b = b or 0x80
                out.write(b)
            }
        }
        return out.toByteArray()
    }

    fun readCompactU16(bytes: ByteArray, offset: Int): Pair<Int, Int> {
        var value = 0
        var size = 0
        var shift = 0
        while (true) {
            require(offset + size < bytes.size) { "Truncated compact-u16" }
            val b = bytes[offset + size].toInt() and 0xFF
            value = value or ((b and 0x7F) shl shift)
            size++
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return value to size
    }

    fun systemTransferInstructionData(lamports: Long): ByteArray {
        require(lamports >= 0L) { "Negative lamports" }
        return ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(2) // SystemInstruction::Transfer discriminant
            .putLong(lamports)
            .array()
    }

    fun setComputeUnitPriceData(microLamports: Long): ByteArray {
        require(microLamports >= 0L) { "Negative compute unit price" }
        return ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
            .put(3.toByte()) // ComputeBudgetInstruction::SetComputeUnitPrice
            .putLong(microLamports)
            .array()
    }

    /**
     * Builds and signs a legacy Solana native SOL transfer transaction (with optional priority fee).
     * Returns Base64-encoded wire transaction ready for simulateTransaction / sendTransaction.
     */
    fun buildSignedSolTransferBase64(
        fromPrivSeed: ByteArray,
        fromPubkey: ByteArray,
        toAddress: String,
        lamports: Long,
        recentBlockhashBase58: String,
        priorityFeeMicroLamports: Long = 0L
    ): String {
        val rawTx = buildSignedSolTransferBytes(
            fromPrivSeed, fromPubkey, toAddress, lamports, recentBlockhashBase58, priorityFeeMicroLamports
        )
        return Base64.encodeToString(rawTx, Base64.NO_WRAP)
    }

    fun buildSignedSolTransferBytes(
        fromPrivSeed: ByteArray,
        fromPubkey: ByteArray,
        toAddress: String,
        lamports: Long,
        recentBlockhashBase58: String,
        priorityFeeMicroLamports: Long = 0L
    ): ByteArray {
        require(fromPubkey.size == 32) { "Expected 32-byte sender pubkey" }
        val toPubkey = Base58.decode(toAddress)
        require(toPubkey.size == 32) { "Expected 32-byte recipient pubkey" }
        val blockhash = Base58.decode(recentBlockhashBase58)
        require(blockhash.size == 32) { "Expected 32-byte blockhash" }
        val sysProg = Base58.decode(SYSTEM_PROGRAM_ID)
        val includePrio = priorityFeeMicroLamports > 0L

        val keys = ArrayList<ByteArray>(4).apply {
            add(fromPubkey)
            add(toPubkey)
            add(sysProg)
            if (includePrio) add(Base58.decode(COMPUTE_BUDGET_PROGRAM_ID))
        }
        val numReadonlyUnsigned = if (includePrio) 2 else 1

        val msg = ByteArrayOutputStream()
        // Header: numRequiredSignatures, numReadonlySignedAccounts, numReadonlyUnsignedAccounts
        msg.write(1)
        msg.write(0)
        msg.write(numReadonlyUnsigned)
        // Account keys
        msg.write(encodeCompactU16(keys.size))
        keys.forEach { msg.write(it) }
        // Recent blockhash
        msg.write(blockhash)
        // Instructions
        msg.write(encodeCompactU16(if (includePrio) 2 else 1))
        if (includePrio) {
            val prioData = setComputeUnitPriceData(priorityFeeMicroLamports)
            msg.write(3) // programIdIndex = ComputeBudget
            msg.write(encodeCompactU16(0)) // no accounts
            msg.write(encodeCompactU16(prioData.size))
            msg.write(prioData)
        }
        val transferData = systemTransferInstructionData(lamports)
        msg.write(2) // programIdIndex = SystemProgram
        msg.write(encodeCompactU16(2)) // 2 accounts: from (0), to (1)
        msg.write(0)
        msg.write(1)
        msg.write(encodeCompactU16(transferData.size))
        msg.write(transferData)

        val msgBytes = msg.toByteArray()
        val sig = SolanaSigner.signMessage(fromPrivSeed, msgBytes)
        val tx = ByteArrayOutputStream()
        tx.write(encodeCompactU16(1))
        tx.write(sig)
        tx.write(msgBytes)
        return tx.toByteArray()
    }

    /**
     * Signs an unsigned Jupiter v0 VersionedTransaction returned by POST /swap/v1/swap (zero-filled signature slots).
     * Places the Ed25519 signature over the serialized message bytes into signature slot 0.
     */
    fun signVersionedTransactionBytes(txBytes: ByteArray, privateKeySeed: ByteArray): ByteArray {
        val (sigCount, countLen) = readCompactU16(txBytes, 0)
        require(sigCount >= 1) { "Transaction must have at least 1 signature slot" }
        val msgStart = countLen + sigCount * 64
        require(txBytes.size > msgStart) { "Malformed Solana transaction (no message body)" }
        val messageBytes = txBytes.copyOfRange(msgStart, txBytes.size)
        val sig = SolanaSigner.signMessage(privateKeySeed, messageBytes)
        require(sig.size == 64) { "Invalid Ed25519 signature size" }
        val signed = txBytes.copyOf()
        System.arraycopy(sig, 0, signed, countLen, 64)
        return signed
    }

    fun signJupiterSwapBase64(unsignedTxBase64: String, privateKeySeed: ByteArray): String {
        val raw = Base64.decode(unsignedTxBase64, Base64.DEFAULT)
        val signed = signVersionedTransactionBytes(raw, privateKeySeed)
        return Base64.encodeToString(signed, Base64.NO_WRAP)
    }
}
