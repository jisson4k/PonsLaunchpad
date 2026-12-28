package com.nabil.ponslauncher.crypto

import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * SLIP-0010 hardened Ed25519 key derivation and signing backed by BouncyCastle.
 */
object Slip10Ed25519 {
    private const val CURVE_SEED = "ed25519 seed"
    private const val HARDENED_OFFSET = 0x80000000.toInt()

    data class KeyPair(val privateKeySeed: ByteArray, val publicKey: ByteArray)

    fun deriveMaster(seed: ByteArray): Pair<ByteArray, ByteArray> {
        val digest = hmacSha512(CURVE_SEED.toByteArray(Charsets.US_ASCII), seed)
        return digest.copyOfRange(0, 32) to digest.copyOfRange(32, 64)
    }

    fun deriveChildHardened(parentKey: ByteArray, parentChainCode: ByteArray, index: Int): Pair<ByteArray, ByteArray> {
        val hardened = index or HARDENED_OFFSET
        val data = ByteArray(1 + 32 + 4)
        data[0] = 0x00
        System.arraycopy(parentKey, 0, data, 1, 32)
        data[33] = ((hardened ushr 24) and 0xFF).toByte()
        data[34] = ((hardened ushr 16) and 0xFF).toByte()
        data[35] = ((hardened ushr 8) and 0xFF).toByte()
        data[36] = (hardened and 0xFF).toByte()
        val digest = hmacSha512(parentChainCode, data)
        return digest.copyOfRange(0, 32) to digest.copyOfRange(32, 64)
    }

    fun derivePath(seed: ByteArray, hardenedIndices: IntArray): KeyPair {
        var (key, chainCode) = deriveMaster(seed)
        for (idx in hardenedIndices) {
            val next = deriveChildHardened(key, chainCode, idx)
            key = next.first
            chainCode = next.second
        }
        val priv = Ed25519PrivateKeyParameters(key, 0)
        val pub = priv.generatePublicKey().encoded
        return KeyPair(key, pub)
    }

    fun sign(privateKeySeed: ByteArray, message: ByteArray): ByteArray {
        val priv = Ed25519PrivateKeyParameters(privateKeySeed, 0)
        val signer = Ed25519Signer()
        signer.init(true, priv)
        signer.update(message, 0, message.size)
        return signer.generateSignature()
    }

    private fun hmacSha512(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA512")
        mac.init(SecretKeySpec(key, "HmacSHA512"))
        return mac.doFinal(data)
    }
}
