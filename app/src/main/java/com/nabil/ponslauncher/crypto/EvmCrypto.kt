package com.nabil.ponslauncher.crypto

import org.web3j.abi.FunctionEncoder
import org.web3j.abi.FunctionReturnDecoder
import org.web3j.abi.TypeReference
import org.web3j.abi.datatypes.Address
import org.web3j.abi.datatypes.Function
import org.web3j.abi.datatypes.generated.Bytes32
import org.web3j.abi.datatypes.generated.Uint256
import org.web3j.crypto.Bip32ECKeyPair
import org.web3j.crypto.Credentials
import org.web3j.crypto.Hash
import org.web3j.crypto.Keys
import org.web3j.crypto.MnemonicUtils
import org.web3j.crypto.RawTransaction
import org.web3j.crypto.TransactionEncoder
import org.web3j.utils.Numeric
import java.math.BigInteger
import java.util.Locale

/**
 * Wallet cryptography, ABI encoding/decoding, and EIP-1559 signing backed by web3j
 * (Bouncy Castle under the hood). No hand-rolled elliptic curve, Keccak, or RLP code.
 */
object EvmCrypto {

    /** Standard MetaMask BIP-44 derivation path for Ethereum account 1: m/44'/60'/0'/0/0. */
    private val ETH_PATH = intArrayOf(
        44 or Bip32ECKeyPair.HARDENED_BIT,
        60 or Bip32ECKeyPair.HARDENED_BIT,
        0 or Bip32ECKeyPair.HARDENED_BIT,
        0,
        0
    )

    fun isValidMnemonic(words: List<String>): Boolean {
        if (words.size != 12 && words.size != 24) return false
        val normalized = words.joinToString(" ") { it.trim().lowercase(Locale.US) }
        return runCatching { MnemonicUtils.validateMnemonic(normalized) }.getOrDefault(false)
    }

    fun mnemonicToSeed(words: List<String>, passphrase: String = ""): ByteArray {
        val normalized = words.joinToString(" ") { it.trim().lowercase(Locale.US) }
        return MnemonicUtils.generateSeed(normalized, passphrase)
    }

    /** Derives the 32-byte private key hex at m/44'/60'/0'/0/0 using web3j BIP-32. */
    fun deriveEthPrivateKeyHexFromMnemonic(words: List<String>, passphrase: String = ""): String {
        val seed = mnemonicToSeed(words, passphrase)
        val master = Bip32ECKeyPair.generateKeyPair(seed)
        val derived = Bip32ECKeyPair.deriveKeyPair(master, ETH_PATH)
        val hex = derived.privateKey.toString(16).padStart(64, '0')
        return hex.lowercase(Locale.US)
    }

    fun addressFromPrivateKeyHex(privateKeyHex: String): String {
        val clean = privateKeyHex.trim().removePrefix("0x").removePrefix("0X")
        require(clean.length == 64 && clean.all { it in "0123456789abcdefABCDEF" }) {
            "Expected 64 hex chars"
        }
        val credentials = Credentials.create(clean)
        return Keys.toChecksumAddress(credentials.address)
    }

    fun toChecksumAddress(address: String): String =
        Keys.toChecksumAddress(address.trim())

    fun keccak256Hex(bytes: ByteArray): String =
        Numeric.toHexString(Hash.sha3(bytes))

    fun keccak256(bytes: ByteArray): ByteArray = Hash.sha3(bytes)

    /** ABI 4-byte selector for any Solidity function signature, e.g. "claim()". */
    fun functionSelector(signature: String): ByteArray =
        Hash.sha3(signature.toByteArray(Charsets.US_ASCII)).copyOfRange(0, 4)

    fun functionSelectorHex(signature: String): String =
        Numeric.toHexString(functionSelector(signature))

    fun encodeFunctionCall(name: String, inputs: List<org.web3j.abi.datatypes.Type<*>> = emptyList()): String =
        FunctionEncoder.encode(Function(name, inputs, emptyList()))

    fun encodeNoArgAddressCall(name: String): String {
        val fn = Function(name, emptyList(), listOf(object : TypeReference<Address>() {}))
        return FunctionEncoder.encode(fn)
    }

    fun encodeAddressToAddressCall(name: String, arg: String): String {
        val fn = Function(name, listOf(Address(arg)), listOf(object : TypeReference<Address>() {}))
        return FunctionEncoder.encode(fn)
    }

    fun encodeBalanceOfCall(walletAddress: String): String {
        val fn = Function(
            PonsContractsConfig.FeeEscrowAbi.BALANCE_OF,
            listOf(Address(walletAddress)),
            listOf(object : TypeReference<Uint256>() {})
        )
        return FunctionEncoder.encode(fn)
    }

    fun encodeBalanceOfTokenCall(walletAddress: String, tokenAddress: String): String {
        val fn = Function(
            PonsContractsConfig.FeeEscrowAbi.BALANCE_OF_TOKEN,
            listOf(Address(walletAddress), Address(tokenAddress)),
            listOf(object : TypeReference<Uint256>() {})
        )
        return FunctionEncoder.encode(fn)
    }

    fun encodeVaultReadCall(name: String, tokenAddress: String): String {
        val fn = Function(
            name,
            listOf(Address(tokenAddress)),
            listOf(object : TypeReference<Uint256>() {})
        )
        return FunctionEncoder.encode(fn)
    }

    fun encodePendingHookReadCall(name: String, poolIdHex: String, currencyAddress: String): String {
        val cleanPool = poolIdHex.trim().removePrefix("0x").removePrefix("0X")
        require(cleanPool.length == 64 && cleanPool.all { it in "0123456789abcdefABCDEF" }) {
            "Pool ID must be 32-byte hex (bytes32)"
        }
        val poolBytes = Numeric.hexStringToByteArray(cleanPool)
        val currency = currencyAddress.trim().ifBlank { "0x0000000000000000000000000000000000000000" }
        val fn = Function(
            name,
            listOf(Bytes32(poolBytes), Address(currency)),
            listOf(object : TypeReference<Uint256>() {})
        )
        return FunctionEncoder.encode(fn)
    }

    fun encodePendingFeesCall(poolIdHex: String, currencyAddress: String): String =
        encodePendingHookReadCall(PonsContractsConfig.HookAbi.PENDING_FEES, poolIdHex, currencyAddress)

    fun encodePendingCreatorTaxCall(poolIdHex: String, currencyAddress: String): String =
        encodePendingHookReadCall(PonsContractsConfig.HookAbi.PENDING_CREATOR_TAX, poolIdHex, currencyAddress)

    fun encodeClaimEthCall(): String =
        FunctionEncoder.encode(Function(PonsContractsConfig.FeeEscrowAbi.CLAIM, emptyList(), emptyList()))

    fun encodeClaimTokenCall(tokenAddress: String): String =
        FunctionEncoder.encode(
            Function(
                PonsContractsConfig.FeeEscrowAbi.CLAIM_TOKEN,
                listOf(Address(tokenAddress)),
                emptyList()
            )
        )

    fun encodeBuybackReleaseCall(tokenAddress: String): String =
        FunctionEncoder.encode(
            Function(
                PonsContractsConfig.BuybackVaultAbi.RELEASE,
                listOf(Address(tokenAddress)),
                emptyList()
            )
        )

    fun encodeTransferFeeRecipientCall(tokenAddress: String, newRecipient: String): String =
        FunctionEncoder.encode(
            Function(
                PonsContractsConfig.FactoryAbi.TRANSFER_CREATOR_FEE_RECIPIENT,
                listOf(Address(tokenAddress), Address(newRecipient)),
                emptyList()
            )
        )

    fun decodeSingleAddress(rawHex: String): String? {
        if (rawHex.isBlank() || rawHex == "0x") return null
        return runCatching {
            val out = FunctionReturnDecoder.decode(
                rawHex,
                listOf(object : TypeReference<Address>() {}) as List<TypeReference<org.web3j.abi.datatypes.Type<*>>>
            )
            val addr = (out.firstOrNull() as? Address)?.value ?: return null
            Keys.toChecksumAddress(addr)
        }.getOrNull()
    }

    fun decodeSingleUint256(rawHex: String): BigInteger? {
        if (rawHex.isBlank() || rawHex == "0x") return null
        return runCatching {
            val out = FunctionReturnDecoder.decode(
                rawHex,
                listOf(object : TypeReference<Uint256>() {}) as List<TypeReference<org.web3j.abi.datatypes.Type<*>>>
            )
            (out.firstOrNull() as? Uint256)?.value
        }.getOrNull()
    }

    /** Signs an EIP-1559 (type 0x02) transaction using web3j and returns (rawTxHex, txHashHex). */
    fun signEip1559Transaction(
        privateKeyHex: String,
        chainId: Long = PonsContractsConfig.CHAIN_ID,
        nonce: BigInteger,
        maxPriorityFeePerGas: BigInteger,
        maxFeePerGas: BigInteger,
        gasLimit: BigInteger,
        toAddress: String,
        valueWei: BigInteger = BigInteger.ZERO,
        dataHex: String = "0x"
    ): Pair<String, String> {
        val cleanKey = privateKeyHex.trim().removePrefix("0x").removePrefix("0X")
        val credentials = Credentials.create(cleanKey)
        val cleanData = dataHex.removePrefix("0x").removePrefix("0X")
        val rawTx = RawTransaction.createTransaction(
            chainId,
            nonce,
            gasLimit,
            toAddress,
            valueWei,
            cleanData,
            maxPriorityFeePerGas,
            maxFeePerGas
        )
        val signedBytes = TransactionEncoder.signMessage(rawTx, credentials)
        val rawTxHex = Numeric.toHexString(signedBytes)
        val txHash = Numeric.toHexString(Hash.sha3(signedBytes))
        return rawTxHex to txHash
    }

    fun toHex(bytes: ByteArray): String = Numeric.toHexStringNoPrefix(bytes)

    fun hexToBytes(hex: String): ByteArray = Numeric.hexStringToByteArray(hex)
}
