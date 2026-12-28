package com.nabil.ponslauncher.crypto

import org.web3j.abi.FunctionEncoder
import org.web3j.abi.FunctionReturnDecoder
import org.web3j.abi.TypeReference
import org.web3j.abi.datatypes.Address
import org.web3j.abi.datatypes.Function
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
 * Multi-chain EVM wallet cryptography, ABI helpers, and EIP-1559 transaction signing
 * backed by web3j (BouncyCastle under the hood).
 */
object EvmCrypto {
    private val ETH_PATH = intArrayOf(
        44 or Bip32ECKeyPair.HARDENED_BIT,
        60 or Bip32ECKeyPair.HARDENED_BIT,
        0 or Bip32ECKeyPair.HARDENED_BIT,
        0,
        0
    )

    const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"

    fun isValidMnemonic(words: List<String>): Boolean {
        if (words.size != 12 && words.size != 24) return false
        val normalized = words.joinToString(" ") { it.trim().lowercase(Locale.US) }
        return runCatching { MnemonicUtils.validateMnemonic(normalized) }.getOrDefault(false)
    }

    fun mnemonicToSeed(words: List<String>, passphrase: String = ""): ByteArray {
        val normalized = words.joinToString(" ") { it.trim().lowercase(Locale.US) }
        return MnemonicUtils.generateSeed(normalized, passphrase)
    }

    fun deriveEthPrivateKeyHexFromMnemonic(words: List<String>, passphrase: String = ""): String {
        val seed = mnemonicToSeed(words, passphrase)
        val master = Bip32ECKeyPair.generateKeyPair(seed)
        val derived = Bip32ECKeyPair.deriveKeyPair(master, ETH_PATH)
        return derived.privateKey.toString(16).padStart(64, '0').lowercase(Locale.US)
    }

    fun addressFromPrivateKeyHex(privateKeyHex: String): String {
        val clean = privateKeyHex.trim().removePrefix("0x").removePrefix("0X")
        require(clean.length == 64 && clean.all { it in "0123456789abcdefABCDEF" }) {
            "Expected 64 hex chars"
        }
        val credentials = Credentials.create(clean)
        return Keys.toChecksumAddress(credentials.address)
    }

    fun isValidAddress(address: String?): Boolean {
        if (address.isNullOrBlank()) return false
        val clean = address.trim()
        return clean.matches(Regex("^0x[0-9a-fA-F]{40}$")) &&
            !clean.equals(ZERO_ADDRESS, ignoreCase = true)
    }

    fun toChecksumAddress(address: String): String = Keys.toChecksumAddress(address.trim())

    fun keccak256(bytes: ByteArray): ByteArray = Hash.sha3(bytes)

    fun keccak256Hex(bytes: ByteArray): String = Numeric.toHexString(Hash.sha3(bytes))

    fun functionSelector(signature: String): ByteArray =
        Hash.sha3(signature.toByteArray(Charsets.US_ASCII)).copyOfRange(0, 4)

    fun functionSelectorHex(signature: String): String =
        Numeric.toHexString(functionSelector(signature))

    fun encodeFunctionCall(name: String, inputs: List<org.web3j.abi.datatypes.Type<*>> = emptyList()): String =
        FunctionEncoder.encode(Function(name, inputs, emptyList()))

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

    /** Signs an EIP-1559 (type 0x02) transaction for any EVM chainId. */
    fun signEip1559Transaction(
        privateKeyHex: String,
        chainId: Long,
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
        return Numeric.toHexString(signedBytes) to Numeric.toHexString(Hash.sha3(signedBytes))
    }

    /** Signs a contract deployment EIP-1559 transaction (toAddress = ""). */
    fun signEip1559Deployment(
        privateKeyHex: String,
        chainId: Long,
        nonce: BigInteger,
        maxPriorityFeePerGas: BigInteger,
        maxFeePerGas: BigInteger,
        gasLimit: BigInteger,
        initCodeHex: String
    ): Pair<String, String> = signEip1559Transaction(
        privateKeyHex = privateKeyHex,
        chainId = chainId,
        nonce = nonce,
        maxPriorityFeePerGas = maxPriorityFeePerGas,
        maxFeePerGas = maxFeePerGas,
        gasLimit = gasLimit,
        toAddress = "",
        valueWei = BigInteger.ZERO,
        dataHex = initCodeHex
    )

    fun toHex(bytes: ByteArray): String = Numeric.toHexStringNoPrefix(bytes)

    fun hexToBytes(hex: String): ByteArray = Numeric.hexStringToByteArray(hex)
}
