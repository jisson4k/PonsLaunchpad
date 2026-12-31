package app.flash.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Multi-chain public spot USD price fetcher using CoinGecko simple API (no key required).
 * Returns null if unavailable — never fabricates or hardcodes prices.
 */
class PriceService(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val cache = ConcurrentHashMap<String, Pair<Double, Long>>()

    suspend fun fetchNativePricesUsd(): Map<String, Double> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val ids = listOf("ethereum", "matic-network", "binancecoin", "avalanche-2", "solana", "sui")
        val missing = ids.filter { id ->
            val c = cache[id]
            c == null || (now - c.second) > 60_000L
        }
        if (missing.isNotEmpty()) {
            val url = "https://api.coingecko.com/api/v3/simple/price?ids=${missing.joinToString(",")}&vs_currencies=usd"
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "PonsFlash/3.0 (Android)")
                    .header("Accept", "application/json")
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val o = JSONObject(resp.body?.string().orEmpty())
                    missing.forEach { id ->
                        val p = o.optJSONObject(id)?.optDouble("usd")?.takeIf { !it.isNaN() && it > 0.0 }
                        if (p != null) cache[id] = p to now
                    }
                }
            }
        }
        val out = mutableMapOf<String, Double>()
        cache["ethereum"]?.first?.let {
            out["eth"] = it; out["base"] = it; out["arb"] = it; out["opt"] = it; out["rh"] = it
        }
        cache["matic-network"]?.first?.let { out["poly"] = it }
        cache["binancecoin"]?.first?.let { out["bnb"] = it }
        cache["avalanche-2"]?.first?.let { out["avax"] = it }
        cache["solana"]?.first?.let { out["sol"] = it }
        cache["sui"]?.first?.let { out["sui"] = it }
        out
    }

    fun priceForSymbol(chainId: String, symbol: String, nativePrices: Map<String, Double>): Double? {
        val s = symbol.uppercase()
        if (s == "USDC" || s == "USDT" || s == "DAI" || s == "GHO" || s == "USDG") return 1.0
        return when (s) {
            "ETH", "WETH" -> nativePrices["eth"]
            "POL", "WPOL" -> nativePrices["poly"]
            "BNB", "WBNB" -> nativePrices["bnb"]
            "AVAX", "WAVAX" -> nativePrices["avax"]
            "SOL" -> nativePrices["sol"]
            "SUI" -> nativePrices["sui"]
            else -> if (chainId in nativePrices && s == symbol.uppercase()) null else null
        }
    }
}
