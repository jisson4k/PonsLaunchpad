package com.nabil.ponslauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Real market price & chart fetcher with 30 req/min rate gating and caching:
 * 1. GeckoTerminal (built-in, keyless): https://api.geckoterminal.com/api/v2 (network "robinhood")
 * 2. CoinGecko (optional demo key): https://api.coingecko.com/api/v3
 * 3. DexScreener (backup, keyless): https://api.dexscreener.com (filtered to chainId "robinhood")
 *
 * Returns null when a token has no real market data ("No price yet"). Never estimates.
 */
class PriceService(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val tokenCache = ConcurrentHashMap<String, CachedMarket>()
    private val ethUsdCache = AtomicEthPrice()
    private val geckoTimestamps = ArrayDeque<Long>()

    private data class CachedMarket(val data: TokenMarketData, val fetchedAtMillis: Long)
    private class AtomicEthPrice {
        @Volatile var usd: Double? = null
        @Volatile var fetchedAtMillis: Long = 0L
    }

    suspend fun fetchEthUsdPrice(settings: AppSettings): Double? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        ethUsdCache.usd?.let { cached ->
            if (now - ethUsdCache.fetchedAtMillis < 60_000L) return@withContext cached
        }
        // Try CoinGecko simple ETH price (works keyless with moderate rate limits or demo key)
        if (settings.coinGeckoEnabled) {
            val reqBuilder = Request.Builder()
                .url("https://api.coingecko.com/api/v3/simple/price?ids=ethereum&vs_currencies=usd")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
            if (settings.coinGeckoApiKey.isNotBlank()) {
                reqBuilder.header("x-cg-demo-api-key", settings.coinGeckoApiKey.trim())
            }
            val price = runCatching {
                http.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    obj.optJSONObject("ethereum")?.optDouble("usd")?.takeIf { !it.isNaN() && it > 0 }
                }
            }.getOrNull()
            if (price != null) {
                ethUsdCache.usd = price
                ethUsdCache.fetchedAtMillis = now
                return@withContext price
            }
        }
        // Fallback: DexScreener WETH mainnet reference price
        if (settings.dexScreenerEnabled) {
            val price = runCatching {
                val req = Request.Builder()
                    .url("https://api.dexscreener.com/latest/dex/tokens/0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2")
                    .header("User-Agent", USER_AGENT)
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val pairs = JSONObject(resp.body?.string().orEmpty()).optJSONArray("pairs") ?: return@use null
                    if (pairs.length() == 0) return@use null
                    pairs.optJSONObject(0)?.optString("priceUsd")?.toDoubleOrNull()?.takeIf { it > 0 }
                }
            }.getOrNull()
            if (price != null) {
                ethUsdCache.usd = price
                ethUsdCache.fetchedAtMillis = now
                return@withContext price
            }
        }
        ethUsdCache.usd
    }

    /**
     * Batch fetches market data for token addresses on Robinhood Chain.
     * Respects GeckoTerminal's 30 tokens/call limit and ~30 req/min rate limit.
     */
    suspend fun fetchTokenPrices(
        addresses: List<String>,
        settings: AppSettings,
        forceRefresh: Boolean = false
    ): Map<String, TokenMarketData> = withContext(Dispatchers.IO) {
        val unique = addresses
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.matches(Regex("^0x[0-9a-f]{40}$")) && it != PairAssetsCatalog.ZERO_ADDRESS }
            .distinct()
        if (unique.isEmpty()) return@withContext emptyMap()

        val minCacheMs = max(30_000L, settings.priceRefreshInterval.seconds * 1000L)
        val now = System.currentTimeMillis()
        val result = mutableMapOf<String, TokenMarketData>()
        val missing = mutableListOf<String>()

        for (addr in unique) {
            val cached = tokenCache[addr]
            if (!forceRefresh && cached != null && (now - cached.fetchedAtMillis) < minCacheMs) {
                result[addr] = cached.data
            } else {
                missing.add(addr)
            }
        }
        if (missing.isEmpty()) return@withContext result

        // 1. Primary: GeckoTerminal (batched up to 30 addresses)
        if (settings.geckoTerminalEnabled) {
            missing.chunked(30).forEach { chunk ->
                if (canCallGeckoTerminal()) {
                    val fetched = fetchGeckoTerminalMulti(chunk)
                    fetched.forEach { (addr, data) ->
                        tokenCache[addr] = CachedMarket(data, now)
                        result[addr] = data
                    }
                } else {
                    chunk.forEach { addr ->
                        tokenCache[addr]?.let { old ->
                            val mins = ((now - old.fetchedAtMillis) / 60_000L).coerceAtLeast(1)
                            result[addr] = old.data.copy(
                                isRateLimited = true,
                                lastUpdatedLabel = "Updated ${mins}m ago"
                            )
                        }
                    }
                }
            }
        }

        val stillMissing = missing.filter { it !in result }

        // 2. Fallback: CoinGecko onchain (optional demo key)
        if (stillMissing.isNotEmpty() && settings.coinGeckoEnabled) {
            stillMissing.chunked(30).forEach { chunk ->
                val fetched = fetchCoinGeckoMulti(chunk, settings.coinGeckoApiKey)
                fetched.forEach { (addr, data) ->
                    tokenCache[addr] = CachedMarket(data, now)
                    result[addr] = data
                }
            }
        }

        val finalMissing = missing.filter { it !in result }

        // 3. Fallback: DexScreener (chain == "robinhood")
        if (finalMissing.isNotEmpty() && settings.dexScreenerEnabled) {
            finalMissing.chunked(30).forEach { chunk ->
                val fetched = fetchDexScreenerMulti(chunk)
                fetched.forEach { (addr, data) ->
                    tokenCache[addr] = CachedMarket(data, now)
                    result[addr] = data
                }
            }
        }

        result
    }

    /** Loads real OHLCV series for a pool from GeckoTerminal. */
    suspend fun fetchPoolOhlcv(
        poolAddress: String,
        range: PriceRange
    ): List<EarningsPoint> = withContext(Dispatchers.IO) {
        if (!poolAddress.matches(Regex("^0x[0-9a-fA-F]{40}$"))) return@withContext emptyList()
        if (!canCallGeckoTerminal()) return@withContext emptyList()

        val (timeframe, aggregate, limit) = when (range) {
            PriceRange.H24 -> Triple("hour", "1", "24")
            PriceRange.D7 -> Triple("hour", "4", "42")
            PriceRange.D30 -> Triple("day", "1", "30")
        }
        val url = "$GECKO_TERMINAL_BASE/networks/$NETWORK/pools/${poolAddress.lowercase(Locale.US)}/ohlcv/$timeframe" +
            "?aggregate=$aggregate&limit=$limit"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val root = JSONObject(resp.body?.string().orEmpty())
                val list = root.optJSONObject("data")
                    ?.optJSONObject("attributes")
                    ?.optJSONArray("ohlcv_list")
                    ?: return@use emptyList()
                val fmt = when (range) {
                    PriceRange.H24 -> SimpleDateFormat("HH:mm", Locale.US)
                    PriceRange.D7, PriceRange.D30 -> SimpleDateFormat("MMM d", Locale.US)
                }.apply { timeZone = TimeZone.getDefault() }
                val pts = mutableListOf<EarningsPoint>()
                for (i in 0 until list.length()) {
                    val candle = list.optJSONArray(i) ?: continue
                    if (candle.length() < 5) continue
                    val tsSec = candle.optLong(0)
                    val close = candle.optDouble(4)
                    if (!close.isNaN()) {
                        pts.add(EarningsPoint(fmt.format(Date(tsSec * 1000L)), close))
                    }
                }
                pts.reversed() // GeckoTerminal returns newest first
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchGeckoTerminalMulti(chunk: List<String>): Map<String, TokenMarketData> {
        val joined = chunk.joinToString(",")
        val url = "$GECKO_TERMINAL_BASE/networks/$NETWORK/tokens/multi/$joined"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyMap()
                val data = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: return@use emptyMap()
                parseGeckoTerminalArray(data)
            }
        }.getOrDefault(emptyMap())
    }

    private fun fetchCoinGeckoMulti(chunk: List<String>, apiKey: String): Map<String, TokenMarketData> {
        val joined = chunk.joinToString(",")
        val url = "https://api.coingecko.com/api/v3/onchain/networks/$NETWORK/tokens/multi/$joined"
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
        if (apiKey.isNotBlank()) {
            reqBuilder.header("x-cg-demo-api-key", apiKey.trim())
        }
        return runCatching {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyMap()
                val data = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: return@use emptyMap()
                parseGeckoTerminalArray(data)
            }
        }.getOrDefault(emptyMap())
    }

    private fun parseGeckoTerminalArray(data: JSONArray): Map<String, TokenMarketData> {
        val out = mutableMapOf<String, TokenMarketData>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val attrs = item.optJSONObject("attributes") ?: continue
            val addr = attrs.optString("address").lowercase(Locale.US)
            if (addr.isBlank()) continue
            val price = attrs.optString("price_usd").toDoubleOrNull() ?: continue
            val fdv = attrs.optString("fdv_usd").toDoubleOrNull()
            val mcap = attrs.optString("market_cap_usd").toDoubleOrNull() ?: fdv
            val liq = attrs.optString("total_reserve_in_usd").toDoubleOrNull()
            val vol24h = attrs.optJSONObject("volume_usd")?.optString("h24")?.toDoubleOrNull()
            val imageUrl = attrs.optString("image_url").takeIf { it.isNotBlank() && it != "missing.png" }
            val topPool = item.optJSONObject("relationships")
                ?.optJSONObject("top_pools")
                ?.optJSONArray("data")
                ?.optJSONObject(0)
                ?.optString("id")
                ?.substringAfter("_")
            out[addr] = TokenMarketData(
                priceUsd = price,
                change24hPercent = null,
                marketCapUsd = mcap,
                fdvUsd = fdv,
                liquidityUsd = liq,
                volume24hUsd = vol24h,
                imageUrl = imageUrl,
                topPoolAddress = topPool,
                series24h = emptyList(),
                series7d = emptyList(),
                series30d = emptyList(),
                lastUpdatedLabel = "Live",
                isRateLimited = false
            )
        }
        return out
    }

    private fun fetchDexScreenerMulti(chunk: List<String>): Map<String, TokenMarketData> {
        val joined = chunk.joinToString(",")
        val url = "https://api.dexscreener.com/latest/dex/tokens/$joined"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyMap()
                val pairs = JSONObject(resp.body?.string().orEmpty()).optJSONArray("pairs") ?: return@use emptyMap()
                val out = mutableMapOf<String, TokenMarketData>()
                for (i in 0 until pairs.length()) {
                    val pair = pairs.optJSONObject(i) ?: continue
                    if (!pair.optString("chainId").equals(NETWORK, ignoreCase = true)) continue
                    val baseAddr = pair.optJSONObject("baseToken")?.optString("address")?.lowercase(Locale.US) ?: continue
                    if (baseAddr in out) continue
                    val price = pair.optString("priceUsd").toDoubleOrNull() ?: continue
                    val change24h = pair.optJSONObject("priceChange")?.optDouble("h24")?.takeIf { !it.isNaN() }
                    val vol24h = pair.optJSONObject("volume")?.optDouble("h24")?.takeIf { !it.isNaN() }
                    val liq = pair.optJSONObject("liquidity")?.optDouble("usd")?.takeIf { !it.isNaN() }
                    val fdv = pair.optDouble("fdv").takeIf { !it.isNaN() }
                    val mcap = pair.optDouble("marketCap").takeIf { !it.isNaN() } ?: fdv
                    val imageUrl = pair.optJSONObject("info")?.optString("imageUrl")?.takeIf { it.isNotBlank() }
                    val poolAddr = pair.optString("pairAddress").takeIf { it.isNotBlank() }
                    out[baseAddr] = TokenMarketData(
                        priceUsd = price,
                        change24hPercent = change24h,
                        marketCapUsd = mcap,
                        fdvUsd = fdv,
                        liquidityUsd = liq,
                        volume24hUsd = vol24h,
                        imageUrl = imageUrl,
                        topPoolAddress = poolAddr,
                        series24h = emptyList(),
                        series7d = emptyList(),
                        series30d = emptyList(),
                        lastUpdatedLabel = "DexScreener",
                        isRateLimited = false
                    )
                }
                out
            }
        }.getOrDefault(emptyMap())
    }

    @Synchronized
    private fun canCallGeckoTerminal(): Boolean {
        val now = System.currentTimeMillis()
        while (geckoTimestamps.isNotEmpty() && now - geckoTimestamps.first() > 60_000L) {
            geckoTimestamps.removeFirst()
        }
        if (geckoTimestamps.size >= 28) return false
        geckoTimestamps.addLast(now)
        return true
    }

    companion object {
        const val GECKO_TERMINAL_BASE = "https://api.geckoterminal.com/api/v2"
        const val DEX_SCREENER_BASE = "https://api.dexscreener.com"
        const val COIN_GECKO_BASE = "https://api.coingecko.com/api/v3"
        const val NETWORK = "robinhood"
        const val USER_AGENT = "PonsLauncher/1.0 (Android)"
    }
}
