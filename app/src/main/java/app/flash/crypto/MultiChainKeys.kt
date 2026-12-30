package app.flash.crypto

import app.flash.data.MultiChainWallet
import app.flash.data.WalletImportKind
import java.security.SecureRandom
import java.util.UUID

/**
 * EVM wallet derivation from a BIP-39 mnemonic (m/44'/60'/0'/0/0) or a raw private key.
 * Uses SecureRandom only (never a non-secure PRNG). Solana and Sui are off this release.
 */
object MultiChainKeys {
    fun generateMnemonic12(): List<String> {
        val entropy = ByteArray(16)
        SecureRandom().nextBytes(entropy)
        val phrase = org.web3j.crypto.MnemonicUtils.generateMnemonic(entropy)
        return phrase.trim().split(Regex("\\s+"))
    }

    fun deriveWalletFromMnemonic(
        words: List<String>,
        nickname: String = "Main Wallet"
    ): Triple<MultiChainWallet, String, String> {
        val normalized = words.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        require(EvmCrypto.isValidMnemonic(normalized)) { "Invalid BIP-39 seed phrase" }
        val evmPk = EvmCrypto.deriveEthPrivateKeyHexFromMnemonic(normalized)
        val evmAddr = EvmCrypto.addressFromPrivateKeyHex(evmPk)
        val kind = if (normalized.size == 24) WalletImportKind.SEED_24 else WalletImportKind.SEED_12
        val wallet = MultiChainWallet(
            id = UUID.randomUUID().toString(),
            nickname = nickname.trim().ifBlank { "Main Wallet" },
            importKind = kind,
            evmAddress = evmAddr
        )
        return Triple(wallet, evmPk, normalized.joinToString(" "))
    }

    fun deriveWalletFromPrivateKey(
        pkHex: String,
        nickname: String = "Imported Wallet"
    ): Pair<MultiChainWallet, String> {
        val clean = pkHex.trim().removePrefix("0x").removePrefix("0X").lowercase()
        require(clean.length == 64 && clean.all { it in "0123456789abcdef" }) { "Enter a 64-character hex private key." }
        val evmAddr = EvmCrypto.addressFromPrivateKeyHex(clean)
        val wallet = MultiChainWallet(
            id = UUID.randomUUID().toString(),
            nickname = nickname.trim().ifBlank { "Imported Wallet" },
            importKind = WalletImportKind.PRIVATE_KEY,
            evmAddress = evmAddr
        )
        return wallet to clean
    }
}
