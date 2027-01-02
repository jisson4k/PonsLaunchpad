package app.flash.engine

import app.flash.crypto.EvmRpcClient
import app.flash.crypto.TradeAbi
import java.math.BigInteger
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Verified Uniswap v2-style venues (constant-product pairs with getReserves()).
 *
 * Every venue below was verified live on 2027-01-02 with `eth_getCode` on the factory AND the
 * router, `factory.getPair(WETH/stable)` returned a non-zero pair, and `router.factory()` returned
 * the same factory address:
 *  - eth  Uniswap v2   factory 0x5C69bEe701ef814a2B6a3EDD4B1652CB9cc5aA6f, router 0x7a250d5630B4cF539739dF2C5dAcb4c659F2488D, pair 0xB4e16d0168e52d35CaCD2c6185b44281Ec28C9Dc (WETH/USDC), fee 30 bps
 *  - eth  SushiSwap v2 factory 0xC0AEe478e3658e2610c5F7A4A2E1777cE9e4f2Ac, router 0xd9e1cE17f2641f24aE83637ab66a2cca9C378B9F, pair 0x397FF1542f962076d0BFE58eA045FfA2d347ACa0 (WETH/USDC), fee 30 bps
 *  - base BaseSwap     factory 0xFDa619b6d20975be80A10332cD39b9a4b0FAa8BB, router 0x327Df1E6de05895d2ab08513aaDD9313Fe505d86, pair 0xab067c01C7F5734da168C699Ae9d23a4512c9FdB (WETH/USDC), fee 30 bps
 *  - arb  SushiSwap v2 factory 0xc35DADB65012eC5796536bD9864eD8773aBc74C4, router 0x1b02dA8Cb0d097eB8D57A175b88c7D8b47997506, pair 0x57b85FEf094e10b5eeCDF350Af688299E9553378 (WETH/USDC), fee 30 bps
 *  - bnb  PancakeSwap v2 factory 0xcA143Ce32Fe78f1f7019d7d551a6402fC5350c73, router 0x10ED43C718714eb63d5aA57B78B54704E256024E, pair 0x16b9a82891338f9bA80E2D6970FddA79D1eb0daE (WBNB/USDT), fee 25 bps
 */
object UniswapV2Venues {
    data class Venue(val id: String, val name: String, val router: String, val factory: String, val feeBps: Int)

    val BY_CHAIN: Map<String, List<Venue>> = mapOf(
        "eth" to listOf(
            Venue("uni2", "Uniswap v2", "0x7a250d5630B4cF539739dF2C5dAcb4c659F2488D", "0x5C69bEe701ef814a2B6a3EDD4B1652CB9cc5aA6f", 30),
            Venue("sushi2", "SushiSwap v2", "0xd9e1cE17f2641f24aE83637ab66a2cca9C378B9F", "0xC0AEe478e3658e2610c5F7A4A2E1777cE9e4f2Ac", 30)
        ),
        "base" to listOf(
            Venue("baseswap", "BaseSwap", "0x327Df1E6de05895d2ab08513aaDD9313Fe505d86", "0xFDa619b6d20975be80A10332cD39b9a4b0FAa8BB", 30)
        ),
        "arb" to listOf(
            Venue("sushi2", "SushiSwap v2", "0x1b02dA8Cb0d097eB8D57A175b88c7D8b47997506", "0xc35DADB65012eC5796536bD9864eD8773aBc74C4", 30)
        ),
        "bnb" to listOf(
            Venue("cake2", "PancakeSwap v2", "0x10ED43C718714eb63d5aA57B78B54704E256024E", "0xcA143Ce32Fe78f1f7019d7d551a6402fC5350c73", 25)
        )
    )

    fun venuesFor(chainId: String): List<Venue> = BY_CHAIN[chainId].orEmpty()

    fun venueById(chainId: String, id: String): Venue? = venuesFor(chainId).firstOrNull { it.id == id }

    fun allVenues(): List<Venue> = BY_CHAIN.values.flatten()

    val IDS: Set<String> = allVenues().map { it.id }.toSet()
}

/**
 * Round 10 section 3.2: in-memory Uniswap v2-style pair reserves per block with local constant-product
 * quotes. Pair lookup uses factory.getPair (cached), token0() confirms the pair, and getReserves()
 * is read with eth_call at the latest block (cached per block). Nothing is quoted off-chain.
 */
class UniswapV2PoolIndex(private val rpc: EvmRpcClient) {

    data class LocalQuote(val amountOut: BigInteger, val venue: UniswapV2Venues.Venue)

    private data class PoolMeta(val pair: String, val token0: String, val token1: String)
    private data class Reserves(val reserve0: BigInteger, val reserve1: BigInteger, val block: Long)

    private val pairCache = ConcurrentHashMap<String, String>()
    private val metaCache = ConcurrentHashMap<String, PoolMeta>()
    private val reservesCache = ConcurrentHashMap<String, Reserves>()
    private val headCache = ConcurrentHashMap<String, Pair<Long, Long>>()

    private suspend fun headBlock(rpcUrl: String): Long {
        val now = System.currentTimeMillis()
        headCache[rpcUrl]?.let { (h, at) -> if (now - at < 250L) return h }
        val h = rpc.getBlockNumber(rpcUrl).getOrNull() ?: 0L
        if (h > 0) headCache[rpcUrl] = h to now
        return h
    }

    /** Best local v2-pair output over all verified venues on the chain for one pair. */
    suspend fun bestQuote(
        chainId: String,
        rpcUrl: String,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger
    ): LocalQuote? {
        var best: LocalQuote? = null
        for (venue in UniswapV2Venues.venuesFor(chainId)) {
            val out = runCatching { quoteVenue(chainId, rpcUrl, venue.id, tokenIn, tokenOut, amountIn) }.getOrNull() ?: continue
            if (out.signum() > 0 && (best == null || out > best.amountOut)) best = LocalQuote(out, venue)
        }
        return best
    }

    /** Local exact-in output for one verified venue; null when the pair does not exist. */
    suspend fun quoteVenue(
        chainId: String,
        rpcUrl: String,
        venueId: String,
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger
    ): BigInteger? {
        if (amountIn.signum() <= 0) return null
        val venue = UniswapV2Venues.venueById(chainId, venueId) ?: return null
        val meta = poolMeta(rpcUrl, venue, tokenIn, tokenOut) ?: return null
        val head = headBlock(rpcUrl)
        if (head <= 0L) return null
        val reserves = reserves(rpcUrl, meta, head) ?: return null
        val tokenInIs0 = meta.token0.equals(tokenIn, ignoreCase = true)
        if (!tokenInIs0 && !meta.token1.equals(tokenIn, ignoreCase = true)) return null
        val reserveIn = if (tokenInIs0) reserves.reserve0 else reserves.reserve1
        val reserveOut = if (tokenInIs0) reserves.reserve1 else reserves.reserve0
        val out = UniswapV2Math.amountOut(amountIn, reserveIn, reserveOut, venue.feeBps)
        return out.takeIf { it.signum() > 0 }
    }

    private suspend fun poolMeta(rpcUrl: String, venue: UniswapV2Venues.Venue, tokenIn: String, tokenOut: String): PoolMeta? {
        val tokA = tokenIn.lowercase(Locale.US)
        val tokB = tokenOut.lowercase(Locale.US)
        val pairKey = "${venue.factory.lowercase(Locale.US)}|$tokA|$tokB"
        val pair = pairCache.getOrPut(pairKey) {
            val data = "0x" + TradeAbi.sel("getPair(address,address)") + TradeAbi.wordAddr(tokenIn) + TradeAbi.wordAddr(tokenOut)
            val res = rpc.ethCall(rpcUrl, venue.factory, data).getOrNull()
            val addr = TradeAbi.words(res).firstOrNull()?.let { wordToAddress(it) } ?: ""
            if (addr.isBlank() || addr == "0x0000000000000000000000000000000000000000") "" else addr
        }
        if (pair.isBlank()) return null
        val metaKey = "$rpcUrl|$pair"
        metaCache[metaKey]?.let { return it }
        val token0 = TradeAbi.words(rpc.ethCall(rpcUrl, pair, "0x0dfe1681").getOrNull()).firstOrNull()?.let { wordToAddress(it) }
        // token0() = 0x0dfe1681, token1() = 0xd21220a7 (verified with `cast sig`).
        val token1 = TradeAbi.words(rpc.ethCall(rpcUrl, pair, "0xd21220a7").getOrNull()).firstOrNull()?.let { wordToAddress(it) }
        if (token0 == null || token1 == null) return null
        val meta = PoolMeta(pair, token0, token1)
        metaCache[metaKey] = meta
        return meta
    }

    private suspend fun reserves(rpcUrl: String, meta: PoolMeta, head: Long): Reserves? {
        val key = "$rpcUrl|${meta.pair.lowercase(Locale.US)}"
        reservesCache[key]?.let { if (it.block == head) return it }
        val res = rpc.ethCall(rpcUrl, meta.pair, UniswapV2Math.SEL_GET_RESERVES).getOrNull() ?: return reservesCache[key]
        val w = TradeAbi.words(res)
        val r0 = w.getOrNull(0) ?: return reservesCache[key]
        val r1 = w.getOrNull(1) ?: return reservesCache[key]
        val fresh = Reserves(r0, r1, head)
        reservesCache[key] = fresh
        return fresh
    }

    /** Addresses of the pairs this index has looked up (for the WebSocket log filter). */
    fun trackedAddresses(): List<String> = pairCache.values.filter { it.isNotBlank() }.map { it.lowercase(Locale.US) }.distinct()

    /** Round 10 section 3.1: newHeads over WebSocket moves the cached head forward without a poll. */
    fun noteHead(rpcUrl: String, block: Long) {
        if (block <= 0) return
        val cur = headCache[rpcUrl]?.first ?: 0L
        if (block >= cur) headCache[rpcUrl] = block to System.currentTimeMillis()
    }

    /** Round 10 section 3.1: apply a pair Sync log (reserve0, reserve1) to the cached reserves. */
    fun applySync(pair: String, reserve0: BigInteger, reserve1: BigInteger, block: Long): Boolean {
        val suffix = "|${pair.lowercase(Locale.US)}"
        var applied = false
        reservesCache.entries.forEach { (key, r) ->
            if (key.endsWith(suffix) && block >= r.block) {
                reservesCache[key] = Reserves(reserve0, reserve1, block)
                applied = true
            }
        }
        return applied
    }

    private fun wordToAddress(w: BigInteger): String {
        val hex = w.toString(16).padStart(64, '0')
        return "0x" + hex.substring(24)
    }
}
