package app.flash.engine

import app.flash.crypto.EvmRpcClient
import app.flash.crypto.TradeAbi
import app.flash.scanner.RouteValidator
import java.math.BigInteger
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Round 10 section 3: in-memory Uniswap v3 pool state + local exact-in math per block.
 *
 * Discovery of Uniswap v3 routes no longer needs an off-chain quote. Per chain the verified
 * Uniswap v3 factory returns the pool for a token pair and fee tier; slot0(), liquidity() and
 * the initialized ticks are read with eth_call at the latest block and kept in memory until the
 * block changes. Route outputs are computed locally with UniswapV3Math (tick crossing included).
 * Every candidate is still verified with the exact executor calldata and eth_call before it
 * can turn green (FlashScanner.verifyBest -> FlashExecutionEngine.verifyGreen).
 *
 * Verified factories (live `getPool(WETH, USDC, fee)` on 2027-01-02 returned the pool below and
 * `eth_getCode` showed code; sources: Uniswap docs deployment pages + live RPC):
 *  - Ethereum  UniswapV3Factory 0x1F98431c8aD98523631AE4a59f267346ea31F984 -> 0x8ad599c3A0ff1De082011EFDDc58f1908eb6e6D8 (3000)
 *  - Base      UniswapV3Factory 0x33128a8fC17869897dcE68Ed026d694621f6FDfD -> 0x6c561B446416E1A00E8E93E221854d6eA4171372 (3000)
 *  - Arbitrum  UniswapV3Factory 0x1F98431c8aD98523631AE4a59f267346ea31F984 -> 0xC6962004f452bE9203591991D15f6b388e09E8D0 (500)
 *  - Optimism  UniswapV3Factory 0x1F98431c8aD98523631AE4a59f267346ea31F984 -> 0x1fb3cf6e48F1E7B10213E7b6d87D4c073C7Fdb7b (500)
 *  - Polygon   UniswapV3Factory 0x1F98431c8aD98523631AE4a59f267346ea31F984 -> 0xA4D8c89f0c20efbe54cBa9e7e7a7E509056228D9 (500)
 *  - BNB       UniswapV3Factory 0xdB1d10011AD0Ff90774D0C6Bb92e5C5c8b4461F7 -> 0x5289A8Dbf7029eE0b0498a84777ed3941D9acfEc (500)
 */
class UniswapV3PoolIndex(private val rpc: EvmRpcClient) {

    companion object {
        /** Verified Uniswap v3 factories per chain. Chains not listed use no local v3 discovery. */
        val FACTORY: Map<String, String> = mapOf(
            "eth" to "0x1F98431c8aD98523631AE4a59f267346ea31F984",
            "base" to "0x33128a8fC17869897dcE68Ed026d694621f6FDfD",
            "arb" to "0x1F98431c8aD98523631AE4a59f267346ea31F984",
            "opt" to "0x1F98431c8aD98523631AE4a59f267346ea31F984",
            "poly" to "0x1F98431c8aD98523631AE4a59f267346ea31F984",
            "bnb" to "0xdB1d10011AD0Ff90774D0C6Bb92e5C5c8b4461F7"
        )
        /** Fee tier -> tick spacing (Uniswap v3 factory enabled fee amounts). */
        val SPACING: Map<Int, Int> = mapOf(100 to 1, 500 to 10, 2500 to 50, 3000 to 60, 10000 to 200)
        /** Local discovery fee tiers (spacing >= 10 so the tick bitmap window is small). */
        val LOCAL_FEES: List<Int> = listOf(500, 3000, 10000)
        private const val SEL_SLOT0 = "0x3850c7bd" // slot0()
        private const val SEL_LIQUIDITY = "0x1a686502" // liquidity()
        private const val SEL_TOKEN0 = "0x0dfe1681" // token0()
        private const val SEL_TICK_BITMAP = "0x5339c296" // tickBitmap(int16)
        private const val SEL_TICKS = "0xf30dba93" // ticks(int24)
        // Hark quick fix 2027-01-02: 16 words each side read thousands of initialized ticks on a
        // lazily loading fork (one public-RPC storage fetch each), so the first cycle never
        // finished inside the deadline. 4 words each side still covers a very wide price range;
        // a swap that walks past the loaded window returns null and falls back to QuoterV2.
        private const val WORD_WINDOW = 4
        // Shared across FlashScanner instances (one pool state per rpc/pool, keyed by block), so a
        // new scanner does not reload every pool from scratch.
        private val sharedFactoryPoolCache = ConcurrentHashMap<String, String>()
        private val sharedMetaCache = ConcurrentHashMap<String, PoolMeta>()
        private val sharedStateCache = ConcurrentHashMap<String, PoolState>()
        private val sharedHeadCache = ConcurrentHashMap<String, Pair<Long, Long>>()
    }

    internal data class PoolMeta(val pool: String, val fee: Int, val spacing: Int, val token0: String, val token1: String)

    internal data class PoolState(
        val snapshot: V3PoolSnapshot,
        val windowCenter: Int,
        val loadedAtMs: Long
    )

    private val factoryPoolCache get() = sharedFactoryPoolCache
    private val metaCache get() = sharedMetaCache
    private val stateCache get() = sharedStateCache
    private val headCache get() = sharedHeadCache // rpc -> (head, atMs)

    /** Current block number, cached for 250 ms so one scan burst does not spam eth_blockNumber. */
    suspend fun headBlock(rpcUrl: String): Long {
        val now = System.currentTimeMillis()
        headCache[rpcUrl]?.let { (h, at) -> if (now - at < 250L) return h }
        val h = rpc.getBlockNumber(rpcUrl).getOrNull() ?: 0L
        if (h > 0) headCache[rpcUrl] = h to now
        return h
    }

    /** Number of pools currently tracked (diagnostics/tests). */
    fun trackedPools(): Int = stateCache.size

    /** Addresses of the pools this index has loaded (for the WebSocket log filter). */
    fun trackedAddresses(): List<String> = metaCache.values.map { it.pool.lowercase(Locale.US) }.distinct()

    /** Round 10 section 3.1: newHeads over WebSocket moves the cached head forward without a poll. */
    fun noteHead(rpcUrl: String, block: Long) {
        if (block <= 0) return
        val cur = headCache[rpcUrl]?.first ?: 0L
        if (block >= cur) headCache[rpcUrl] = block to System.currentTimeMillis()
    }

    /**
     * Round 10 section 3.1: apply a pool Swap log to the cached snapshot (sqrtPriceX96, tick,
     * liquidity are snapshotted after the swap in UniswapV3Pool.Swap). Returns true when applied.
     */
    fun applySwap(pool: String, sqrtPriceX96: BigInteger, liquidity: BigInteger, tick: Int, block: Long): Boolean {
        if (sqrtPriceX96.signum() <= 0) return false
        val suffix = "|${pool.lowercase(Locale.US)}"
        var applied = false
        stateCache.entries.forEach { (key, st) ->
            if (key.endsWith(suffix) && block >= st.snapshot.block) {
                stateCache[key] = st.copy(snapshot = st.snapshot.copy(
                    sqrtPriceX96 = sqrtPriceX96, tick = tick, liquidity = liquidity, block = block
                ), loadedAtMs = System.currentTimeMillis())
                applied = true
            }
        }
        return applied
    }

    data class LocalQuote(val amountOut: BigInteger, val fee: Int)

    /**
     * Best local Uniswap v3 exact-input output for one pair over the verified fee tiers.
     * Returns null when no pool is known or the local state is not usable (caller falls back).
     */
    suspend fun quoteExactIn(
        chainId: String,
        rpcUrl: String,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        excludePoolId: String = ""
    ): LocalQuote? {
        if (amountIn.signum() <= 0) return null
        val factory = FACTORY[chainId] ?: return null
        val head = headBlock(rpcUrl)
        if (head <= 0L) return null
        var best: LocalQuote? = null
        for (fee in LOCAL_FEES) {
            val pid = RouteValidator.uniPoolId(fee, tokenIn, tokenOut)
            if (pid == excludePoolId) continue
            val out = runCatching { quoteTier(factory, rpcUrl, tokenIn, tokenOut, amountIn, fee, head) }.getOrNull() ?: continue
            if (out.signum() > 0 && (best == null || out > best.amountOut)) best = LocalQuote(out, fee)
        }
        return best
    }

    private suspend fun quoteTier(
        factory: String,
        rpcUrl: String,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        fee: Int,
        head: Long
    ): BigInteger? {
        val spacing = SPACING[fee] ?: return null
        val meta = poolMeta(factory, rpcUrl, tokenIn, tokenOut, fee, spacing) ?: return null
        val state = loadState(rpcUrl, meta, head) ?: return null
        val snap = state.snapshot
        val zeroForOne = snap.token0.equals(tokenIn, ignoreCase = true)
        if (!zeroForOne && !snap.token1.equals(tokenIn, ignoreCase = true)) return null
        val res = UniswapV3Math.swapExactIn(snap, zeroForOne, amountIn, snap::bitmapWord, snap::liquidityNetAt) ?: return null
        return res.amountOut
    }

    private suspend fun poolMeta(
        factory: String,
        rpcUrl: String,
        tokenIn: String,
        tokenOut: String,
        fee: Int,
        spacing: Int
    ): PoolMeta? {
        val key = "$rpcUrl|$factory|${tokenIn.lowercase(Locale.US)}|${tokenOut.lowercase(Locale.US)}|$fee"
        metaCache[key]?.let { return it }
        val pool = factoryPoolCache.getOrPut("$factory|${tokenIn.lowercase(Locale.US)}|${tokenOut.lowercase(Locale.US)}|$fee") {
            val data = "0x" + TradeAbi.sel("getPool(address,address,uint24)") +
                TradeAbi.wordAddr(tokenIn) + TradeAbi.wordAddr(tokenOut) + TradeAbi.word(fee.toLong())
            val res = rpc.ethCall(rpcUrl, factory, data).getOrNull()
            val addr = TradeAbi.words(res).firstOrNull()?.let { wordToAddress(it) } ?: ""
            if (addr.isBlank() || addr == "0x0000000000000000000000000000000000000000") "" else addr
        }
        if (pool.isBlank()) return null
        // token0() confirms the pool exists and gives the sort order; code check avoids EOAs/zero.
        val code = rpc.getCode(rpcUrl, pool).getOrNull().orEmpty()
        if (code == "0x" || code.length < 4) return null
        val token0Res = rpc.ethCall(rpcUrl, pool, SEL_TOKEN0).getOrNull()
        val token0 = TradeAbi.words(token0Res).firstOrNull()?.let { wordToAddress(it) } ?: return null
        val token1 = if (token0.equals(tokenIn, ignoreCase = true)) tokenOut else tokenIn
        val meta = PoolMeta(pool, fee, spacing, token0, token1)
        metaCache[key] = meta
        return meta
    }

    private suspend fun loadState(rpcUrl: String, meta: PoolMeta, head: Long): PoolState? {
        val key = "$rpcUrl|${meta.pool.lowercase(Locale.US)}"
        val cached = stateCache[key]
        if (cached != null && cached.snapshot.block == head) return cached
        val res = rpc.ethCallBatch(
            rpcUrl,
            listOf(
                meta.pool to SEL_SLOT0,
                meta.pool to SEL_LIQUIDITY
            )
        ).getOrNull() ?: return cached
        val slot0 = TradeAbi.words(res.getOrNull(0))
        val sqrt = slot0.getOrNull(0) ?: return cached
        val tickRaw = slot0.getOrNull(1) ?: return cached
        val tick = signed(tickRaw).toInt()
        val liquidity = TradeAbi.words(res.getOrNull(1)).firstOrNull() ?: BigInteger.ZERO
        if (sqrt.signum() == 0) return cached
        val center = UniswapV3Math.floorDiv(tick, meta.spacing) shr 8
        // Reload bitmap window when the tick left the loaded window or first load.
        if (cached != null && Math.abs(center - cached.windowCenter) <= WORD_WINDOW - 2) {
            val updated = cached.copy(snapshot = cached.snapshot.copy(
                sqrtPriceX96 = sqrt, tick = tick, liquidity = liquidity, block = head
            ))
            stateCache[key] = updated
            return updated
        }
        val window = (-WORD_WINDOW..WORD_WINDOW).map { center + it }
        val bitmapCalls = window.map { pos ->
            meta.pool to ("0x" + SEL_TICK_BITMAP.removePrefix("0x") + TradeAbi.word(pos.toLong()))
        }
        val bitmapRes = rpc.ethCallBatch(rpcUrl, bitmapCalls).getOrNull() ?: return cached
        val words = HashMap<Int, BigInteger>()
        val initTicks = ArrayList<Int>()
        window.forEachIndexed { idx, pos ->
            val w = TradeAbi.words(bitmapRes.getOrNull(idx)).firstOrNull() ?: BigInteger.ZERO
            words[pos] = w
            if (w.signum() != 0) {
                for (bit in 0 until 256) {
                    if (w.testBit(bit)) {
                        val tickPos = (pos * 256 + bit) * meta.spacing
                        if (tickPos in UniswapV3Math.MIN_TICK..UniswapV3Math.MAX_TICK) initTicks += tickPos
                    }
                }
            }
        }
        val netMap = HashMap<Int, BigInteger>()
        if (initTicks.isNotEmpty()) {
            val tickCalls = initTicks.map { t ->
                meta.pool to ("0x" + SEL_TICKS.removePrefix("0x") + TradeAbi.word(t.toLong()))
            }
            val tickRes = rpc.ethCallBatch(rpcUrl, tickCalls).getOrNull()
            if (tickRes != null) {
                initTicks.forEachIndexed { idx, t ->
                    val w = TradeAbi.words(tickRes.getOrNull(idx))
                    val net = w.getOrNull(1)?.let { signed(it) } ?: BigInteger.ZERO
                    netMap[t] = net
                }
            }
        }
        val snapshot = V3PoolSnapshot(
            address = meta.pool,
            token0 = meta.token0,
            token1 = meta.token1,
            feePips = meta.fee,
            tickSpacing = meta.spacing,
            sqrtPriceX96 = sqrt,
            tick = tick,
            liquidity = liquidity,
            block = head,
            bitmapWords = words,
            liquidityNet = netMap
        )
        val fresh = PoolState(snapshot, center, System.currentTimeMillis())
        stateCache[key] = fresh
        return fresh
    }

    private fun wordToAddress(w: BigInteger): String {
        val hex = w.toString(16).padStart(64, '0')
        return "0x" + hex.substring(24)
    }

    private fun signed(w: BigInteger): BigInteger {
        if (w.testBit(255)) return w.subtract(BigInteger.ONE.shiftLeft(256)) else return w
    }
}
