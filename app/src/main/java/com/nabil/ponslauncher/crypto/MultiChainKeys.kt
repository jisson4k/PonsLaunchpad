package com.nabil.ponslauncher.crypto

import com.nabil.ponslauncher.data.MultiChainWallet
import com.nabil.ponslauncher.data.WalletImportKind
import java.security.SecureRandom
import java.util.UUID

/**
 * Derives EVM, Solana, and Sui accounts from a single BIP-39 mnemonic seed.
 * Uses SecureRandom (never kotlin.random or java.util.Random).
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
        val seed = EvmCrypto.mnemonicToSeed(normalized)
        val evmPk = EvmCrypto.deriveEthPrivateKeyHexFromMnemonic(normalized)
        val evmAddr = EvmCrypto.addressFromPrivateKeyHex(evmPk)
        val sol = SolanaSigner.deriveFromSeed(seed)
        val sui = SuiSigner.deriveFromSeed(seed)
        val kind = if (normalized.size == 24) WalletImportKind.SEED_24 else WalletImportKind.SEED_12
        val wallet = MultiChainWallet(
            id = UUID.randomUUID().toString(),
            nickname = nickname.trim().ifBlank { "Main Wallet" },
            importKind = kind,
            evmAddress = evmAddr,
            solanaAddress = sol.address,
            suiAddress = sui.address
        )
        return Triple(wallet, evmPk, normalized.joinToString(" "))
    }

    fun deriveWalletFromEvmPrivateKey(
        privateKeyHex: String,
        nickname: String = "Imported EVM"
    ): Pair<MultiChainWallet, String> {
        val clean = privateKeyHex.trim().removePrefix("0x").removePrefix("0X").lowercase()
        val evmAddr = EvmCrypto.addressFromPrivateKeyHex(clean)
        val wallet = MultiChainWallet(
            id = UUID.randomUUID().toString(),
            nickname = nickname.trim().ifBlank { "Imported EVM" },
            importKind = WalletImportKind.PRIVATE_KEY,
            evmAddress = evmAddr,
            solanaAddress = "",
            suiAddress = ""
        )
        return wallet to clean
    }
}
