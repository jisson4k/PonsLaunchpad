package com.nabil.ponslauncher.crypto

import java.math.BigInteger
import java.util.Locale

/**
 * Hand-rolled ABI encoding for Uniswap v4 swaps on Pons v3 pools (Robinhood Chain 4663).
 *
 * Verified on 2026-12-24 against chain 4663:
 * - UniversalRouter source (Blockscout, verified): execute(bytes,bytes[],uint256), V4_SWAP = 0x10,
 *   SWAP_EXACT_IN_SINGLE = 0x06, SETTLE_ALL = 0x0c, TAKE_ALL = 0x0f.
 *   This router's ExactInputSingleParams has an extra field:
 *   (PoolKey poolKey, bool zeroForOne, uint128 amountIn, uint128 amountOutMinimum, uint256 minHopPriceX36, bytes hookData).
 *   minHopPriceX36 = 0 disables the per-hop price check.
 * - V4 Quoter bytecode carries quoteExactInputSingle(((address,address,uint24,int24,address),bool,uint128,bytes)).
 * - Factory impl carries getLaunchedToken(address) (15 static words: [4] pairToken, [6] poolFee, [7] tickSpacing,
 *   [14] exists), hookOf(address), poolManager().
 * - Hook carries launches(bytes32) (13 words: [6] creatorTaxBps, [9] hookFeeBps) and currentSnipeTaxBps(bytes32,bool).
 * - A real ETH-pair buy built with this exact encoding simulated successfully against the router.
 */
object TradeAbi {
    const val UNIVERSAL_ROUTER = "0x8876789976dEcBfCbBbe364623C63652db8C0904"
    const val QUOTER = "0xe202BB8dd524eE9C5E679e5B5809f7A373a982Ef"
    const val STATE_VIEW = "0xF3334192D15450CdD385c8B70e03f9A6bD9E673b"
    const val PERMIT2 = "0x000000000022D473030F116dDEE9F6B43aC78BA3"
    const val EXPECTED_POOL_MANAGER = "0x8366a39CC670B4001A1121B8F6A443A643e40951"
    const val ZERO = "0x0000000000000000000000000000000000000000"

    const val CMD_V4_SWAP = "10"
    const val ACTIONS_EXACT_IN_SINGLE = "060c0f" // SWAP_EXACT_IN_SINGLE, SETTLE_ALL, TAKE_ALL

    val MAX_UINT160: BigInteger = BigInteger.ONE.shiftLeft(160).subtract(BigInteger.ONE)
    val MAX_UINT128: BigInteger = BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE)
    private val TWO_256: BigInteger = BigInteger.ONE.shiftLeft(256)

    fun sel(signature: String): String = EvmCrypto.functionSelectorHex(signature).removePrefix("0x")

    // ---------- word helpers ----------
    fun word(v: BigInteger): String {
        val x = if (v.signum() < 0) v.add(TWO_256) else v
        return x.toString(16).padStart(64, '0')
    }

    fun word(v: Long): String = word(BigInteger.valueOf(v))

    fun wordAddr(address: String): String =
        address.trim().removePrefix("0x").removePrefix("0X").lowercase(Locale.US).padStart(64, '0')

    fun wordBool(b: Boolean): String = word(if (b) 1L else 0L)

    /** Dynamic `bytes` tail: length word + data right-padded to 32 bytes. */
    fun bytesTail(hexData: String): String {
        val d = hexData.removePrefix("0x").lowercase(Locale.US)
        val n = d.length / 2
        val pad = (64 - d.length % 64) % 64
        return word(n.toLong()) + d + "0".repeat(pad)
    }

    /** Encodes a `bytes[]` tail (length, offsets, items). */
    private fun bytesArrayTail(items: List<String>): String {
        val tails = items.map { bytesTail(it) }
        val sb = StringBuilder(word(items.size.toLong()))
        var offset = items.size * 32L
        tails.forEach { t ->
            sb.append(word(offset))
            offset += t.length / 2
        }
        tails.forEach { sb.append(it) }
        return sb.toString()
    }

    // ---------- pool key ----------
    data class PoolKey(
        val currency0: String,
        val currency1: String,
        val fee: Int,
        val tickSpacing: Int,
        val hooks: String
    ) {
        fun encode(): String =
            wordAddr(currency0) + wordAddr(currency1) + word(fee.toLong()) + word(tickSpacing.toLong()) + wordAddr(hooks)

        /** poolId = keccak256(abi.encode(currency0, currency1, fee, tickSpacing, hooks)). */
        fun poolIdHex(): String = EvmCrypto.toHex(EvmCrypto.keccak256(EvmCrypto.hexToBytes(encode())))
    }

    /** Sorts token and pair by address; native ETH (zero address) always sorts first. */
    fun sortedPoolKey(token: String, pairToken: String, fee: Int, tickSpacing: Int, hook: String): PoolKey {
        val a = BigInteger(token.removePrefix("0x"), 16)
        val b = BigInteger(pairToken.removePrefix("0x"), 16)
        return if (a < b) PoolKey(token, pairToken, fee, tickSpacing, hook)
        else PoolKey(pairToken, token, fee, tickSpacing, hook)
    }

    // ---------- swap / quote ----------
    fun quoteExactInputSingle(pk: PoolKey, zeroForOne: Boolean, amountIn: BigInteger): String {
        // struct QuoteExactSingleParams { PoolKey; bool; uint128; bytes } is dynamic -> leading offset 0x20
        val head = pk.encode() + wordBool(zeroForOne) + word(amountIn) + word(8L * 32)
        return "0x" + sel("quoteExactInputSingle(((address,address,uint24,int24,address),bool,uint128,bytes))") +
            word(0x20) + head + word(0)
    }

    fun swapExactInSingleParams(pk: PoolKey, zeroForOne: Boolean, amountIn: BigInteger, minOut: BigInteger): String =
        word(0x20) + pk.encode() + wordBool(zeroForOne) + word(amountIn) + word(minOut) +
            word(0) /* minHopPriceX36 */ + word(10L * 32) + word(0)

    fun currencyAmount(currency: String, amount: BigInteger): String = wordAddr(currency) + word(amount)

    /** abi.encode(bytes actions, bytes[] params) for the V4_SWAP command input. */
    fun v4SwapInput(actionsHex: String, params: List<String>): String {
        val a = bytesTail(actionsHex)
        return word(0x40) + word(0x40L + a.length / 2) + a + bytesArrayTail(params)
    }

    fun executeCall(commandsHex: String, inputs: List<String>, deadline: Long): String {
        val c = bytesTail(commandsHex)
        return "0x" + sel("execute(bytes,bytes[],uint256)") + word(0x60) + word(0x60L + c.length / 2) +
            word(deadline) + c + bytesArrayTail(inputs)
    }

    fun buildSwapCalldata(
        pk: PoolKey,
        zeroForOne: Boolean,
        amountIn: BigInteger,
        minOut: BigInteger,
        deadline: Long
    ): String {
        val inCur = if (zeroForOne) pk.currency0 else pk.currency1
        val outCur = if (zeroForOne) pk.currency1 else pk.currency0
        val input = v4SwapInput(
            ACTIONS_EXACT_IN_SINGLE,
            listOf(
                swapExactInSingleParams(pk, zeroForOne, amountIn, minOut),
                currencyAmount(inCur, amountIn),
                currencyAmount(outCur, minOut)
            )
        )
        return executeCall(CMD_V4_SWAP, listOf(input), deadline)
    }

    // ---------- multi-hop (any token) ----------
    const val ACTIONS_EXACT_IN_PATH = "070c0f" // SWAP_EXACT_IN, SETTLE_ALL, TAKE_ALL

    /** One hop of a v4 path: the currency you end this hop holding, and the pool to get there. */
    data class PathHop(val intermediateCurrency: String, val fee: Int, val tickSpacing: Int, val hooks: String)

    /** PathKey[] tail: (address intermediateCurrency, uint24 fee, int24 tickSpacing, address hooks, bytes hookData). */
    private fun pathKeysTail(hops: List<PathHop>): String {
        val items = hops.map { h ->
            wordAddr(h.intermediateCurrency) + word(h.fee.toLong()) + word(h.tickSpacing.toLong()) +
                wordAddr(h.hooks) + word(0xa0) + word(0)
        }
        val sb = StringBuilder(word(items.size.toLong()))
        var offset = items.size * 32L
        items.forEach { sb.append(word(offset)); offset += it.length / 2 }
        items.forEach { sb.append(it) }
        return sb.toString()
    }

    /** Quoter.quoteExactInput((address exactCurrency, PathKey[] path, uint128 exactAmount)). */
    fun quoteExactInput(currencyIn: String, hops: List<PathHop>, amountIn: BigInteger): String =
        "0x" + sel("quoteExactInput((address,(address,uint24,int24,address,bytes)[],uint128))") +
            word(0x20) + wordAddr(currencyIn) + word(0x60) + word(amountIn) + pathKeysTail(hops)

    /** abi.encode(ExactInputParams(currencyIn, path, minHopPriceX36 = [], amountIn, amountOutMinimum)). */
    fun swapExactInParams(currencyIn: String, hops: List<PathHop>, amountIn: BigInteger, minOut: BigInteger): String {
        val p = pathKeysTail(hops)
        return word(0x20) + wordAddr(currencyIn) + word(0xa0) + word(0xa0L + p.length / 2) +
            word(amountIn) + word(minOut) + p + word(0)
    }

    fun buildPathSwapCalldata(
        currencyIn: String,
        hops: List<PathHop>,
        amountIn: BigInteger,
        minOut: BigInteger,
        deadline: Long
    ): String {
        val currencyOut = hops.last().intermediateCurrency
        val input = v4SwapInput(
            ACTIONS_EXACT_IN_PATH,
            listOf(
                swapExactInParams(currencyIn, hops, amountIn, minOut),
                currencyAmount(currencyIn, amountIn),
                currencyAmount(currencyOut, minOut)
            )
        )
        return executeCall(CMD_V4_SWAP, listOf(input), deadline)
    }

    fun stateViewLiquidity(poolIdHex: String) = "0x" + sel("getLiquidity(bytes32)") + poolIdHex.removePrefix("0x").padStart(64, '0')

    // ---------- simple calls ----------
    fun erc20Transfer(to: String, amount: BigInteger) = "0x" + sel("transfer(address,uint256)") + wordAddr(to) + word(amount)
    fun erc20Approve(spender: String, amount: BigInteger) = "0x" + sel("approve(address,uint256)") + wordAddr(spender) + word(amount)
    fun erc20Allowance(owner: String, spender: String) = "0x" + sel("allowance(address,address)") + wordAddr(owner) + wordAddr(spender)
    fun erc20BalanceOf(owner: String) = "0x" + sel("balanceOf(address)") + wordAddr(owner)
    fun erc20Decimals() = "0x" + sel("decimals()")
    fun erc20Symbol() = "0x" + sel("symbol()")
    fun erc20Name() = "0x" + sel("name()")

    fun permit2Approve(token: String, spender: String, amount: BigInteger, expiration: Long) =
        "0x" + sel("approve(address,address,uint160,uint48)") + wordAddr(token) + wordAddr(spender) + word(amount) + word(expiration)

    fun permit2Allowance(owner: String, token: String, spender: String) =
        "0x" + sel("allowance(address,address,address)") + wordAddr(owner) + wordAddr(token) + wordAddr(spender)

    fun factoryGetLaunchedToken(token: String) = "0x" + sel("getLaunchedToken(address)") + wordAddr(token)
    fun factoryHookOf(token: String) = "0x" + sel("hookOf(address)") + wordAddr(token)
    fun factoryPoolManager() = "0x" + sel("poolManager()")
    fun hookLaunches(poolIdHex: String) = "0x" + sel("launches(bytes32)") + poolIdHex.removePrefix("0x").padStart(64, '0')
    fun hookSnipeTax(poolIdHex: String, zeroForOne: Boolean) =
        "0x" + sel("currentSnipeTaxBps(bytes32,bool)") + poolIdHex.removePrefix("0x").padStart(64, '0') + wordBool(zeroForOne)
    fun stateViewSlot0(poolIdHex: String) = "0x" + sel("getSlot0(bytes32)") + poolIdHex.removePrefix("0x").padStart(64, '0')

    // ---------- decoding ----------
    fun words(hex: String?): List<BigInteger> {
        val d = hex?.removePrefix("0x").orEmpty()
        if (d.length < 64) return emptyList()
        return (0 until d.length / 64).map { BigInteger(d.substring(it * 64, it * 64 + 64), 16) }
    }

    fun wordToAddress(w: BigInteger): String = "0x" + w.toString(16).padStart(40, '0').takeLast(40)

    /** Decodes an ABI string return value; falls back to a bytes32 string. */
    fun decodeString(hex: String?): String? {
        val d = hex?.removePrefix("0x").orEmpty()
        if (d.length < 64) return null
        return runCatching {
            if (d.length >= 128) {
                val off = BigInteger(d.substring(0, 64), 16).toInt() * 2
                val len = BigInteger(d.substring(off, off + 64), 16).toInt()
                if (len in 0..512 && off + 64 + len * 2 <= d.length) {
                    return@runCatching String(EvmCrypto.hexToBytes(d.substring(off + 64, off + 64 + len * 2)), Charsets.UTF_8)
                }
            }
            String(EvmCrypto.hexToBytes(d.substring(0, 64)), Charsets.UTF_8).trimEnd('\u0000')
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private val KNOWN_ERRORS: Map<String, String> by lazy {
        listOf(
            "V4TooLittleReceived(uint256,uint256)" to "Price moved past your slippage. Raise slippage or try a smaller amount.",
            "V4TooMuchRequested(uint256,uint256)" to "Swap needed more input than allowed.",
            "V4TooLittleReceivedPerHopSingle(uint256,uint256)" to "Price moved past your slippage.",
            "V4TooLittleReceivedPerHop(uint256,uint256,uint256)" to "Price moved past your slippage.",
            "DeadlinePassed(uint256)" to "Transaction deadline passed. Try again.",
            "TransactionDeadlinePassed()" to "Transaction deadline passed. Try again.",
            "AllowanceExpired(uint256)" to "Permit2 allowance expired. Try again to re-approve.",
            "InsufficientAllowance(uint256)" to "Permit2 allowance too low. Try again to re-approve.",
            "ExecutionFailed(uint256,bytes)" to "Swap failed inside the router. Try a smaller amount.",
            "WrappedError(address,bytes4,bytes,bytes)" to "The pool or hook rejected this swap. Try a smaller amount.",
            "TransferFailed()" to "Token transfer failed.",
            "InsufficientBalance()" to "Insufficient balance."
        ).associate { (sig, msg) -> sel(sig) to msg }
    }

    /** Human-readable revert reason from eth_call error data. */
    fun decodeRevert(data: String?, fallback: String = "Simulation reverted"): String {
        val d = data?.removePrefix("0x").orEmpty().lowercase(Locale.US)
        if (d.length < 8) return "$fallback. Try a smaller amount."
        val selector = d.substring(0, 8)
        if (selector == "08c379a0") {
            decodeString("0x" + d.substring(8))?.let { return it }
        }
        if (selector == "4e487b71") return "Arithmetic error in contract (panic). Try a smaller amount."
        KNOWN_ERRORS[selector]?.let { return it }
        return "$fallback (error 0x$selector). Try a smaller amount."
    }
}
