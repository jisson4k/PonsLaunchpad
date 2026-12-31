package app.flash.data

import android.content.Context
import android.content.SharedPreferences
import app.flash.scanner.Deal
import app.flash.scanner.RouteKind
import app.flash.scanner.RouteLeg
import app.flash.scanner.ScanOpportunity
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger

/**
 * D3: persist the last deals and the scanner's price/liquidity/lender caches to disk so cards
 * appear instantly on relaunch (with their age) and refresh in the background.
 */
class ScanCacheStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("pons_flash_scan_cache_v1", Context.MODE_PRIVATE)

    fun saveSpot(prices: Map<String, Double>, fetchedAtMs: Long) {
        val o = JSONObject()
        prices.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString(KEY_SPOT, o.toString()).putLong(KEY_SPOT_AT, fetchedAtMs).apply()
    }

    fun loadSpot(): Pair<Map<String, Double>, Long> {
        val raw = prefs.getString(KEY_SPOT, null) ?: return emptyMap<String, Double>() to 0L
        return runCatching {
            val o = JSONObject(raw)
            val map = buildMap { o.keys().forEach { k -> mapPut(k, o.optDouble(k)) } }
            map to prefs.getLong(KEY_SPOT_AT, 0L)
        }.getOrDefault(emptyMap<String, Double>() to 0L)
    }

    private fun MutableMap<String, Double>.mapPut(k: String, v: Double) {
        if (v.isFinite() && v > 0.0) put(k, v)
    }

    fun saveLiquidity(entries: Map<String, BigInteger>, atMs: Map<String, Long>) {
        val o = JSONObject()
        entries.forEach { (k, v) -> o.put(k, JSONObject().put("raw", v.toString()).put("at", atMs[k] ?: 0L)) }
        prefs.edit().putString(KEY_LIQUIDITY, o.toString()).apply()
    }

    fun loadLiquidity(): Pair<Map<String, BigInteger>, Map<String, Long>> {
        val raw = prefs.getString(KEY_LIQUIDITY, null) ?: return emptyMap<String, BigInteger>() to emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            val amounts = HashMap<String, BigInteger>()
            val at = HashMap<String, Long>()
            o.keys().forEach { k ->
                val e = o.getJSONObject(k)
                amounts[k] = BigInteger(e.getString("raw"))
                at[k] = e.optLong("at", 0L)
            }
            amounts to at
        }.getOrDefault(emptyMap<String, BigInteger>() to emptyMap())
    }

    fun saveDeals(deals: List<Deal>) {
        prefs.edit().putString(KEY_DEALS, DealCodec.encode(deals)).apply()
    }

    fun loadDeals(): List<Deal> = DealCodec.decode(prefs.getString(KEY_DEALS, null))

    companion object {
        private const val KEY_SPOT = "spot_json"
        private const val KEY_DEALS = "deals_json"
        private const val KEY_SPOT_AT = "spot_at_ms"
        private const val KEY_LIQUIDITY = "liquidity_json"
    }
}

/** JSON codec for cached deals (D3) and pending quote persistence. */
object DealCodec {
    fun encode(deals: List<Deal>): String {
        val arr = JSONArray()
        deals.forEach { d -> arr.put(encodeDeal(d)) }
        return arr.toString()
    }

    fun decode(raw: String?): List<Deal> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    runCatching { decodeDeal(arr.getJSONObject(i)) }.getOrNull()?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeOpp(o: ScanOpportunity): JSONObject = JSONObject().apply {
        put("id", o.id); put("chainId", o.chainId); put("pairLabel", o.pairLabel)
        put("strategy", o.strategy.name)
        put("tokenInAddress", o.tokenInAddress); put("tokenInSymbol", o.tokenInSymbol); put("tokenInDecimals", o.tokenInDecimals)
        put("tokenOutAddress", o.tokenOutAddress); put("tokenOutSymbol", o.tokenOutSymbol); put("tokenOutDecimals", o.tokenOutDecimals)
        put("sizeUsd", o.sizeUsd); put("amountInHuman", o.amountInHuman); put("amountInRaw", o.amountInRaw)
        put("routeLabel", o.routeLabel); put("routeKind", o.routeKind.name)
        put("legs", JSONArray().apply {
            o.legs.forEach { l -> put(JSONObject().apply { put("source", l.source); put("fromSymbol", l.fromSymbol); put("toSymbol", l.toSymbol); put("amountOutHuman", l.amountOutHuman) }) }
        })
        put("grossDiffUsd", o.grossDiffUsd); put("loanFeeBps", o.loanFeeBps ?: -1); put("lenderId", o.lenderId)
        put("lenderName", o.lenderName); put("loanFeeLabel", o.loanFeeLabel); put("loanFeeUsd", o.loanFeeUsd)
        put("dexFeeNote", o.dexFeeNote); put("gasUsd", o.gasUsd); put("gasNote", o.gasNote)
        put("netProfitUsd", o.netProfitUsd); put("quoteTimeMs", o.quoteTimeMs); put("quotedAtMs", o.quotedAtMs)
        put("source", o.source); put("liquidityCapped", o.liquidityCapped)
        put("buySourceId", o.buySourceId); put("sellSourceId", o.sellSourceId)
        put("dustLossUsd", o.dustLossUsd); put("slippageBps", o.slippageBps)
    }

    private fun decodeOpp(o: JSONObject): ScanOpportunity {
        val legs = o.optJSONArray("legs") ?: JSONArray()
        val legList = buildList {
            for (i in 0 until legs.length()) {
                val l = legs.getJSONObject(i)
                add(RouteLeg(l.optString("source"), l.optString("fromSymbol"), l.optString("toSymbol"), l.optDouble("amountOutHuman", 0.0)))
            }
        }
        val fee = o.optInt("loanFeeBps", -1)
        return ScanOpportunity(
            id = o.optString("id"), chainId = o.optString("chainId"), pairLabel = o.optString("pairLabel"),
            strategy = runCatching { FlashStrategy.valueOf(o.optString("strategy")) }.getOrDefault(FlashStrategy.ARBITRAGE),
            tokenInAddress = o.optString("tokenInAddress"), tokenInSymbol = o.optString("tokenInSymbol"), tokenInDecimals = o.optInt("tokenInDecimals"),
            tokenOutAddress = o.optString("tokenOutAddress"), tokenOutSymbol = o.optString("tokenOutSymbol"), tokenOutDecimals = o.optInt("tokenOutDecimals"),
            sizeUsd = o.optDouble("sizeUsd", 0.0), amountInHuman = o.optDouble("amountInHuman", 0.0), amountInRaw = o.optString("amountInRaw"),
            routeLabel = o.optString("routeLabel"), routeKind = runCatching { RouteKind.valueOf(o.optString("routeKind")) }.getOrDefault(RouteKind.ROUND_TRIP),
            legs = legList, grossDiffUsd = o.optDouble("grossDiffUsd", 0.0), loanFeeBps = if (fee >= 0) fee else null,
            lenderId = o.optString("lenderId"), lenderName = o.optString("lenderName"), loanFeeLabel = o.optString("loanFeeLabel"),
            loanFeeUsd = o.optDouble("loanFeeUsd", 0.0), dexFeeNote = o.optString("dexFeeNote"), gasUsd = o.optDouble("gasUsd", 0.0),
            gasNote = o.optString("gasNote"), netProfitUsd = o.optDouble("netProfitUsd", 0.0), quoteTimeMs = o.optLong("quoteTimeMs", 0L),
            quotedAtMs = o.optLong("quotedAtMs", 0L), source = o.optString("source"), liquidityCapped = o.optBoolean("liquidityCapped", false),
            buySourceId = o.optString("buySourceId"), sellSourceId = o.optString("sellSourceId"),
            dustLossUsd = o.optDouble("dustLossUsd", 0.0), slippageBps = o.optInt("slippageBps", FlashSettings.AUTO_SLIPPAGE_BPS)
        )
    }

    private fun encodeDeal(d: Deal): JSONObject = JSONObject().apply {
        put("id", d.id); put("chainId", d.chainId); put("chainName", d.chainName); put("pairLabel", d.pairLabel)
        put("strategy", d.strategy.name); put("tokenInSymbol", d.tokenInSymbol); put("tokenOutSymbol", d.tokenOutSymbol)
        put("best", encodeOpp(d.best))
        put("bySize", JSONArray().apply { d.bySize.forEach { put(encodeOpp(it)) } })
        put("updatedAtMs", d.updatedAtMs); put("sizesFound", d.sizesFound); put("totalQuotes", d.totalQuotes)
    }

    private fun decodeDeal(o: JSONObject): Deal {
        val best = decodeOpp(o.getJSONObject("best"))
        val arr = o.optJSONArray("bySize") ?: JSONArray()
        val bySize = buildList { for (i in 0 until arr.length()) add(decodeOpp(arr.getJSONObject(i))) }
        return Deal(
            id = o.optString("id"), chainId = o.optString("chainId"), chainName = o.optString("chainName"),
            family = ChainFamily.EVM, pairLabel = o.optString("pairLabel"),
            strategy = runCatching { FlashStrategy.valueOf(o.optString("strategy")) }.getOrDefault(best.strategy),
            tokenInSymbol = o.optString("tokenInSymbol"), tokenOutSymbol = o.optString("tokenOutSymbol"),
            best = best, bySize = bySize.ifEmpty { listOf(best) }, updatedAtMs = o.optLong("updatedAtMs", 0L),
            sizesFound = o.optInt("sizesFound", 1), totalQuotes = o.optInt("totalQuotes", 1)
        )
    }
}
