package com.nabil.ponslauncher.crypto

/**
 * Solana Ed25519 key derivation (m/44'/501'/0'/0') and transaction message signing.
 */
object SolanaSigner {
    private val SOLANA_PATH = intArrayOf(44, 501, 0, 0)

    data class SolanaAccount(
        val address: String,
        val privateKeySeed: ByteArray,
        val publicKey: ByteArray
    )

    fun deriveFromMnemonic(words: List<String>, passphrase: String = ""): SolanaAccount {
        val seed = EvmCrypto.mnemonicToSeed(words, passphrase)
        return deriveFromSeed(seed)
    }

    fun deriveFromSeed(seed: ByteArray): SolanaAccount {
        val kp = Slip10Ed25519.derivePath(seed, SOLANA_PATH)
        return SolanaAccount(
            address = Base58.encode(kp.publicKey),
            privateKeySeed = kp.privateKeySeed,
            publicKey = kp.publicKey
        )
    }

    fun isValidAddress(address: String?): Boolean {
        if (address.isNullOrBlank()) return false
        return runCatching { Base58.decode(address.trim()).size == 32 }.getOrDefault(false)
    }

    fun signMessage(privateKeySeed: ByteArray, message: ByteArray): ByteArray =
        Slip10Ed25519.sign(privateKeySeed, message)
}
