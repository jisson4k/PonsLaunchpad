package com.nabil.ponslauncher.crypto

import org.bouncycastle.crypto.digests.Blake2bDigest

/**
 * Sui Ed25519 key derivation (m/44'/784'/0'/0'/0') and BLAKE2b-256 address & intent signing.
 */
object SuiSigner {
    private val SUI_PATH = intArrayOf(44, 784, 0, 0, 0)
    private const val ED25519_SCHEME_FLAG: Byte = 0x00

    data class SuiAccount(
        val address: String,
        val privateKeySeed: ByteArray,
        val publicKey: ByteArray
    )

    fun deriveFromMnemonic(words: List<String>, passphrase: String = ""): SuiAccount {
        val seed = EvmCrypto.mnemonicToSeed(words, passphrase)
        return deriveFromSeed(seed)
    }

    fun deriveFromSeed(seed: ByteArray): SuiAccount {
        val kp = Slip10Ed25519.derivePath(seed, SUI_PATH)
        return SuiAccount(
            address = publicKeyToAddress(kp.publicKey),
            privateKeySeed = kp.privateKeySeed,
            publicKey = kp.publicKey
        )
    }

    fun publicKeyToAddress(publicKey: ByteArray): String {
        require(publicKey.size == 32) { "Expected 32-byte Ed25519 public key" }
        val prefixed = ByteArray(1 + publicKey.size)
        prefixed[0] = ED25519_SCHEME_FLAG
        System.arraycopy(publicKey, 0, prefixed, 1, publicKey.size)
        val digest = blake2b256(prefixed)
        return "0x" + digest.joinToString("") { "%02x".format(it) }
    }

    fun isValidAddress(address: String?): Boolean {
        if (address.isNullOrBlank()) return false
        return address.trim().matches(Regex("^0x[0-9a-fA-F]{64}$"))
    }

    /** Signs a Sui transaction intent message: BLAKE2b-256([0,0,0] || txBytes). */
    fun signTransactionBytes(privateKeySeed: ByteArray, txBytes: ByteArray): ByteArray {
        val intentMsg = ByteArray(3 + txBytes.size)
        System.arraycopy(txBytes, 0, intentMsg, 3, txBytes.size)
        val hash = blake2b256(intentMsg)
        return Slip10Ed25519.sign(privateKeySeed, hash)
    }

    fun blake2b256(data: ByteArray): ByteArray {
        val digest = Blake2bDigest(256)
        digest.update(data, 0, data.size)
        val out = ByteArray(32)
        digest.doFinal(out, 0)
        return out
    }
}
