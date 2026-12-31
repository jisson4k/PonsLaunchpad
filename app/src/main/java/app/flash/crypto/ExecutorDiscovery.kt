package app.flash.crypto

import java.math.BigInteger
import java.util.Locale

/**
 * A1: find the owner's deployed FlashExecutor again after Clear data or reinstall.
 *
 * The executor is deployed by the wallet with CREATE, so its address is
 * keccak256(rlp([wallet, nonce]))[12:]. We scan every nonce from 0 to the wallet's
 * transaction count - 1, batch eth_getCode (JSON-RPC batch, max 50 per request), and accept
 * an address only when:
 *  1. it has code,
 *  2. owner() returns the wallet address, and
 *  3. keccak256(runtime code) equals the runtime code hash of the FlashExecutor this build
 *     ships (computed at build time from the compiled artifact) or an earlier released hash.
 * If several qualify, the highest nonce wins.
 *
 * CREATE address rule: Ethereum Yellow Paper, section 7 (contract creation).
 */
object ExecutorDiscovery {
    /** Runtime bytecode keccak256 hashes of earlier released FlashExecutor builds (lowercase 0x-hex). */
    val PRIOR_RUNTIME_CODE_HASHES: List<String> = emptyList()

    private const val CODE_BATCH = 50

    data class DiscoveryResult(
        val chainId: String,
        val foundAddress: String?,
        val noncesChecked: Int,
        val candidatesWithCode: Int,
        val allowedTargets: List<String> = emptyList(),
        val missingTargets: List<String> = emptyList(),
        val note: String = ""
    )

    // ---------- RLP + CREATE address (pure) ----------

    private fun rlpLengthPrefix(len: Int, shortBase: Int, longBase: Int): ByteArray = when {
        len <= 55 -> byteArrayOf((shortBase + len).toByte())
        else -> {
            var n = len
            val lenBytes = mutableListOf<Byte>()
            while (n > 0) {
                lenBytes.add(0, (n and 0xff).toByte())
                n = n ushr 8
            }
            byteArrayOf((longBase + lenBytes.size).toByte()) + lenBytes.toByteArray()
        }
    }

    /** RLP encodes a byte string (address bytes or byte array). */
    fun rlpEncodeBytes(bytes: ByteArray): ByteArray {
        if (bytes.size == 1 && (bytes[0].toInt() and 0xff) < 0x80) return bytes
        return rlpLengthPrefix(bytes.size, 0x80, 0xb7) + bytes
    }

    /** RLP encodes a non-negative integer as a minimal big-endian byte string. */
    fun rlpEncodeInt(value: BigInteger): ByteArray {
        if (value.signum() < 0) error("nonce must be non-negative")
        if (value.signum() == 0) return byteArrayOf(0x80.toByte())
        val raw = value.toByteArray()
        val minimal = if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
        return rlpEncodeBytes(minimal)
    }

    /** CREATE address = last 20 bytes of keccak256(rlp([sender, nonce])). */
    fun createAddress(sender: String, nonce: BigInteger): String {
        val clean = sender.trim().removePrefix("0x").removePrefix("0X")
        require(clean.length == 40 && clean.all { it in "0123456789abcdefABCDEF" }) { "Invalid sender address" }
        val senderBytes = EvmCrypto.hexToBytes(clean)
        val payload = rlpEncodeBytes(senderBytes) + rlpEncodeInt(nonce)
        val rlp = rlpLengthPrefix(payload.size, 0xc0, 0xf7) + payload
        val hash = EvmCrypto.keccak256(rlp)
        return "0x" + hash.takeLast(20).joinToString("") { "%02x".format(it) }
    }

    /**
     * keccak256 of the runtime code. FlashExecutor.owner is an immutable address embedded in the
     * runtime bytecode as one 32-byte word, so the raw hash changes with the owner. With
     * [ownerHint] the padded owner word is zeroed first; the build-time asset hash is computed the
     * same way from the compiled artifact (where immutable slots are zero), so every deployment by
     * any owner matches the same build hash.
     */
    fun runtimeCodeKeccak(codeHex: String, ownerHint: String? = null): String {
        var clean = codeHex.trim().removePrefix("0x").removePrefix("0X").lowercase(Locale.US)
        if (!ownerHint.isNullOrBlank()) {
            val addr = ownerHint.trim().removePrefix("0x").removePrefix("0X").lowercase(Locale.US)
            if (addr.length == 40) {
                val word = "0".repeat(24) + addr
                clean = clean.replace(word, "0".repeat(64))
            }
        }
        return EvmCrypto.keccak256Hex(EvmCrypto.hexToBytes(clean)).lowercase(Locale.US)
    }

    fun normalizeHash(hash: String): String = "0x" + hash.trim().removePrefix("0x").removePrefix("0X").lowercase(Locale.US)

    // ---------- On-chain discovery ----------

    suspend fun discover(
        rpc: EvmRpcClient,
        chainId: String,
        rpcUrl: String,
        wallet: String,
        runtimeCodeKeccakHex: String,
        acceptedRuntimeHashes: List<String> = PRIOR_RUNTIME_CODE_HASHES,
        routers: List<String>
    ): DiscoveryResult {
        val accepted = (listOf(runtimeCodeKeccakHex) + acceptedRuntimeHashes)
            .filter { it.isNotBlank() }
            .map { normalizeHash(it) }
            .toSet()
        val txCount = rpc.getTransactionCount(rpcUrl, wallet).getOrElse { err ->
            return DiscoveryResult(chainId, null, 0, 0, note = "Nonce read failed: ${err.message?.take(80) ?: "error"}")
        }
        val count = txCount.coerceAtMost(BigInteger.valueOf(2000)).toInt()
        if (count <= 0) {
            return DiscoveryResult(chainId, null, 0, 0, allowedTargets = emptyList(), missingTargets = routers, note = "Not deployed")
        }
        val nonceAddr = (0 until count).map { n -> n to createAddress(wallet, BigInteger.valueOf(n.toLong())) }
        val codes = HashMap<String, String>()
        nonceAddr.map { it.second }.distinct().chunked(CODE_BATCH).forEach { chunk ->
            val res = rpc.getCodeBatch(rpcUrl, chunk).getOrNull() ?: return@forEach
            chunk.forEachIndexed { idx, addr -> codes[addr.lowercase(Locale.US)] = res.getOrElse(idx) { "" } }
        }
        val withCode = nonceAddr.filter { (_, addr) ->
            val c = codes[addr.lowercase(Locale.US)].orEmpty()
            c.length > 2 && c != "0x" && c != "0x0"
        }
        if (withCode.isEmpty()) {
            return DiscoveryResult(chainId, null, count, 0, missingTargets = routers, note = "Not deployed")
        }
        // owner() on every candidate with code, batched (max 50 per request).
        val ownerCalls = withCode.map { (_, addr) -> addr to FlashAbi.executorOwner() }
        val owners = HashMap<String, String>()
        ownerCalls.chunked(CODE_BATCH).forEach { chunk ->
            val res = rpc.ethCallBatch(rpcUrl, chunk).getOrNull() ?: return@forEach
            chunk.forEachIndexed { idx, (addr, _) ->
                val hex = res.getOrElse(idx) { "" }
                val owner = TradeAbi.words(hex).firstOrNull()?.let { TradeAbi.wordToAddress(it) } ?: ""
                owners[addr.lowercase(Locale.US)] = owner
            }
        }
        var best: Pair<Int, String>? = null
        for ((nonce, addr) in withCode) {
            val owner = owners[addr.lowercase(Locale.US)].orEmpty()
            if (!owner.equals(wallet, ignoreCase = true)) continue
            val code = codes[addr.lowercase(Locale.US)].orEmpty()
            val hashOk = runCatching { runtimeCodeKeccak(code, owner) in accepted }.getOrDefault(false)
            if (!hashOk) continue
            if (best == null || nonce > best!!.first) best = nonce to addr
        }
        val found = best?.second
        if (found == null) {
            return DiscoveryResult(chainId, null, count, withCode.size, missingTargets = routers, note = "Not deployed")
        }
        // Read allowedTargets(router) for every router this build uses.
        val targetCalls = routers.map { r -> found to FlashAbi.executorAllowedTargets(r) }
        val allowed = mutableListOf<String>()
        val missing = mutableListOf<String>()
        targetCalls.chunked(CODE_BATCH).forEach { chunk ->
            val res = rpc.ethCallBatch(rpcUrl, chunk).getOrNull()
            chunk.forEachIndexed { idx, (_, target) ->
                val word = res?.getOrNull(idx)?.let { TradeAbi.words(it).firstOrNull() }
                if (word != null && word.signum() > 0) allowed += target else missing += target
            }
        }
        return DiscoveryResult(
            chainId = chainId,
            foundAddress = found,
            noncesChecked = count,
            candidatesWithCode = withCode.size,
            allowedTargets = allowed,
            missingTargets = missing,
            note = "Executor found on-chain"
        )
    }
}
