package app.flash

import androidx.test.core.app.ApplicationProvider
import app.flash.crypto.ChainRegistry
import app.flash.crypto.DexAggregatorClient
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.SolanaRpcClient
import app.flash.data.ChainConfigResolver
import app.flash.data.ChainSpec
import app.flash.data.FlashSettings
import app.flash.data.MultiChainWallet
import app.flash.data.PriceService
import app.flash.data.ScanSizes
import app.flash.scanner.BaselineScanner
import app.flash.scanner.FlashScanner
import app.flash.scanner.PairDeal
import app.flash.scanner.ScanOpportunity
import app.flash.scanner.ScanResult
import app.flash.scanner.ScannerDeps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * CI "Live scan proof" job: runs the real scanner and the round-4 baseline scanner against live
 * endpoints for LIVE_SCAN_SECONDS (default 600 s) and writes scan-proof.csv + summary.md + summary.json.
 * Skipped (assumption) unless LIVE_SCAN=1. Never fails because the market is quiet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveScanProofTest {

    @Test
    fun liveScanProof() = runBlocking {
        assumeTrue("Set LIVE_SCAN=1 to run the live scan proof", System.getenv("LIVE_SCAN") == "1")
        val seconds = System.getenv("LIVE_SCAN_SECONDS")?.toLongOrNull()?.coerceIn(10L, 3600L) ?: 600L
        val rawOut = System.getenv("LIVE_SCAN_OUT") ?: "build/scan-proof"
        val outDir = (if (File(rawOut).isAbsolute) File(rawOut) else File(repoRoot(), rawOut)).apply { mkdirs() }
        val windowMs = seconds * 1000L
        val start = System.currentTimeMillis()
        val end = start + windowMs

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val apiKeys: (String) -> String? = { id ->
            runCatching {
                val prefs = context.getSharedPreferences("pons_flash_api_keys", android.content.Context.MODE_PRIVATE)
                // Only plain b64 fallback keys can be read without the Keystore here; CI has no keys set.
                prefs.getString(id, null)?.takeIf { it.startsWith("b64:") }
                    ?.let { String(android.util.Base64.decode(it.removePrefix("b64:"), android.util.Base64.NO_WRAP), Charsets.UTF_8) }
            }.getOrNull()
        }
        val aggregators = DexAggregatorClient(apiKeys = apiKeys)
        val evmRpc = EvmRpcClient()
        val solRpc = SolanaRpcClient()
        val prices = PriceService()
        val rpcUrlFor: (ChainSpec) -> String = { it.defaultRpcUrl }
        val scanner = FlashScanner(
            ScannerDeps(
                aggregators = aggregators,
                evmRpc = evmRpc,
                solRpc = solRpc,
                prices = prices,
                rpcUrlFor = rpcUrlFor,
                apiKeys = apiKeys,
                concurrency = 10
            )
        )
        val baseline = BaselineScanner(aggregators, evmRpc, solRpc, prices, rpcUrlFor)
        val settings = FlashSettings()
        val configs = ChainRegistry.CHAINS.map { ChainConfigResolver.effective(settings, it.id) }
        val wallet = MultiChainWallet(id = "proof", nickname = "proof", importKind = app.flash.data.WalletImportKind.SEED_12, evmAddress = "")

        val csv = StringBuilder()
        csv.appendLine("cycle,time_iso,chain,pair,size_usd,amount_in,route,route_kind,source,buy_source,sell_source,quote_ms,gross_usd,loan_fee_label,loan_fee_usd,gas_usd,net_usd,green,liquidity_capped")
        val scanCycles = mutableListOf<ScanResult>()
        val baselineCycles = mutableListOf<BaselineScanner.BaselineCycle>()
        val scanGreens = linkedMapOf<String, ScanOpportunity>()
        val baselineGreens = linkedMapOf<String, BaselineScanner.BaselineOpp>()

        val scanStats = JSONObject()
        val baselineStats = JSONObject()

        coroutineScope {
            val scanJob = async(Dispatchers.IO) {
                var cycle = 0
                while (System.currentTimeMillis() < end) {
                    cycle++
                    val res = runCatching { scanner.scan(configs, wallet) }.getOrElse { err ->
                        ScanResult(emptyList(), emptyList(), listOf("scan crashed: ${err.message}"), emptyList(), System.currentTimeMillis(), System.currentTimeMillis(), emptyMap(), 0, 0)
                    }
                    scanCycles += res
                    res.greens.forEach { scanGreens[it.id] = it.best }
                    val ts = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(java.util.Date(res.startedAtMs))
                    res.opportunities.forEach { o ->
                        csv.appendLine(
                            listOf(
                                cycle, ts, o.chainId, o.pairLabel, o.sizeUsd, o.amountInHuman, "\"${o.routeLabel}\"", o.routeKind.name, "\"${o.source}\"",
                                o.buySourceId, o.sellSourceId, o.quoteTimeMs, fmt(o.grossDiffUsd), "\"${o.loanFeeLabel}\"", fmt(o.loanFeeUsd), fmt(o.gasUsd), fmt(o.netProfitUsd), o.isGreen, o.liquidityCapped
                            ).joinToString(",")
                        )
                    }
                    println(
                        "SCAN cycle=$cycle durationMs=${res.durationMs} opps=${res.opportunities.size} pairs=${res.deals.size} greens=${res.greens.size} " +
                            "quotes=${res.quotesRequested} failed=${res.quotesFailed} best=" +
                            (res.deals.maxByOrNull { it.best.netProfitUsd }?.let { "${it.chainName} ${it.pairLabel} ${ScanSizes.format(it.best.sizeUsd)} net ${fmt(it.best.netProfitUsd)} via ${it.best.routeLabel}" } ?: "none") +
                            if (res.errors.isNotEmpty()) " errors=${res.errors.joinToString(" | ")}" else ""
                    )
                    // Keep the proof loop at most one cycle every 12 s (the app's default refresh period),
                    // so the public quote hosts are not hammered when a cycle finishes in under a second.
                    val pause = (12_000L - res.durationMs).coerceAtLeast(0L)
                    if (System.currentTimeMillis() + pause < end) kotlinx.coroutines.delay(pause)
                }
            }
            val baselineJob = async(Dispatchers.IO) {
                var cycle = 0
                var spot = emptyMap<String, Double>()
                while (System.currentTimeMillis() < end) {
                    cycle++
                    if (cycle == 1 || cycle % 4 == 0) {
                        spot = runCatching { prices.fetchNativePricesUsd() }.getOrDefault(spot)
                    }
                    val cyc = runCatching { baseline.runCycle(spot) }.getOrElse { err ->
                        BaselineScanner.BaselineCycle(System.currentTimeMillis(), System.currentTimeMillis(), emptyList(), listOf("baseline crashed: ${err.message}"))
                    }
                    baselineCycles += cyc
                    cyc.opps.filter { it.isGreen }.forEach { baselineGreens["${it.chainId}_${it.pair}"] = it }
                    println("BASELINE cycle=$cycle durationMs=${cyc.durationMs} opps=${cyc.opps.size} greens=${cyc.opps.count { it.isGreen }} errors=${cyc.errors.size}")
                    // Pace the baseline (one full cycle about every 8 s) so its public-API traffic does not
                    // rate-limit the shared hosts for the scanner; back off much longer after quote errors.
                    val pause = if (cyc.errors.size >= 3) 45_000L else 12_000L
                    if (System.currentTimeMillis() + pause < end) kotlinx.coroutines.delay(pause)
                }
            }
            scanJob.await()
            baselineJob.await()
        }
        val actualSeconds = (System.currentTimeMillis() - start) / 1000.0

        // Re-quote accuracy: immediately re-quote every green deal and the closest-to-green deals once.
        val reQuotes = JSONArray()
        val scanRe = mutableListOf<Double>()
        for (d in scanCycles.lastOrNull()?.deals.orEmpty().sortedByDescending { it.best.netProfitUsd }.take(6)) {
            val cfg = ChainConfigResolver.effective(settings, d.chainId)
            val fresh = runCatching { scanner.requote(d.best, cfg, wallet) }.getOrNull()
            val delta = fresh?.let { it.netProfitUsd - d.best.netProfitUsd }
            if (delta != null) scanRe += kotlin.math.abs(delta)
            reQuotes.put(JSONObject().apply {
                put("scanner", true); put("chain", d.chainId); put("pair", d.pairLabel); put("sizeUsd", d.best.sizeUsd)
                put("route", d.best.routeLabel); put("netBeforeUsd", d.best.netProfitUsd); put("netAfterUsd", fresh?.netProfitUsd ?: JSONObject.NULL)
                put("deltaUsd", delta ?: JSONObject.NULL); put("green", d.isGreen)
            })
        }
        val baselineRe = mutableListOf<Double>()
        val lastBaseline = baselineCycles.lastOrNull()
        val spotForRe = runCatching { prices.fetchNativePricesUsd() }.getOrDefault(emptyMap())
        for (o in lastBaseline?.opps.orEmpty().sortedByDescending { it.netUsd }.take(6)) {
            val after = runCatching { baseline.requote(o, spotForRe) }.getOrNull()
            val delta = after?.let { it - o.netUsd }
            if (delta != null) baselineRe += kotlin.math.abs(delta)
            reQuotes.put(JSONObject().apply {
                put("scanner", false); put("chain", o.chainId); put("pair", o.pair); put("sizeUsd", JSONObject.NULL)
                put("route", o.route); put("netBeforeUsd", o.netUsd); put("netAfterUsd", after ?: JSONObject.NULL)
                put("deltaUsd", delta ?: JSONObject.NULL); put("green", o.isGreen)
            })
        }

        // ---------- summary ----------
        val allScanOpps = scanCycles.flatMap { it.opportunities }
        val allScanGreenOpps = allScanOpps.filter { it.isGreen }
        val scanBestEver = scanCycles.flatMap { it.deals }.maxByOrNull { it.best.netProfitUsd }?.best
        val baselineAllOpps = baselineCycles.flatMap { it.opps }
        val baselineBestEver = baselineAllOpps.maxByOrNull { it.netUsd }
        val scanAvgMs = if (scanCycles.isEmpty()) 0.0 else scanCycles.sumOf { it.durationMs }.toDouble() / scanCycles.size
        val baseAvgMs = if (baselineCycles.isEmpty()) 0.0 else baselineCycles.sumOf { it.durationMs }.toDouble() / baselineCycles.size

        scanStats.put("cycles", scanCycles.size)
        scanStats.put("avgCycleSeconds", scanAvgMs / 1000.0)
        scanStats.put("totalQuotes", allScanOpps.size)
        scanStats.put("greenDealsEverFound", scanGreens.size)
        scanStats.put("greenOpportunityRows", allScanGreenOpps.size)
        scanStats.put("bestNetUsd", scanBestEver?.netProfitUsd ?: JSONObject.NULL)
        scanStats.put("avgAbsRequoteDeltaUsd", if (scanRe.isEmpty()) JSONObject.NULL else scanRe.average())
        scanStats.put("quotesRequested", scanCycles.sumOf { it.quotesRequested })
        scanStats.put("quotesFailed", scanCycles.sumOf { it.quotesFailed })
        baselineStats.put("cycles", baselineCycles.size)
        baselineStats.put("avgCycleSeconds", baseAvgMs / 1000.0)
        baselineStats.put("totalQuotes", baselineAllOpps.size)
        baselineStats.put("greenDealsEverFound", baselineGreens.size)
        baselineStats.put("bestNetUsd", baselineBestEver?.netUsd ?: JSONObject.NULL)
        baselineStats.put("avgAbsRequoteDeltaUsd", if (baselineRe.isEmpty()) JSONObject.NULL else baselineRe.average())

        val summary = JSONObject().apply {
            put("windowSecondsRequested", seconds)
            put("windowSecondsActual", actualSeconds)
            put("startedAtUtc", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(java.util.Date(start)))
            put("finishedAtUtc", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(java.util.Date(System.currentTimeMillis())))
            put("scanner", scanStats)
            put("baselineRound4", baselineStats)
            put("greensFound", JSONArray().apply { scanGreens.values.forEach { put(JSONObject().apply {
                put("chain", it.chainId); put("pair", it.pairLabel); put("sizeUsd", it.sizeUsd); put("route", it.routeLabel); put("source", it.source)
                put("grossUsd", it.grossDiffUsd); put("loanFeeLabel", it.loanFeeLabel); put("loanFeeUsd", it.loanFeeUsd); put("gasUsd", it.gasUsd); put("netUsd", it.netProfitUsd); put("quotedAt", it.quotedAtMs)
            }) } })
            put("closestScanDeals", JSONArray().apply {
                scanCycles.lastOrNull()?.closest?.forEach { d -> put(JSONObject().apply {
                    put("chain", d.chainId); put("pair", d.pairLabel); put("sizeUsd", d.best.sizeUsd); put("route", d.best.routeLabel); put("netUsd", d.best.netProfitUsd)
                }) }
            })
            put("requotes", reQuotes)
            put("lastErrors", JSONArray().apply { (scanCycles.lastOrNull()?.errors.orEmpty() + scanCycles.lastOrNull()?.notes.orEmpty()).forEach { put(it) } })
        }
        File(outDir, "scan-proof.csv").writeText(csv.toString())
        File(outDir, "summary.json").writeText(summary.toString(2))
        File(outDir, "summary.md").writeText(buildMarkdown(seconds, actualSeconds, scanStats, baselineStats, scanCycles, scanGreens, baselineBestEver, reQuotes))
        println("LIVE SCAN PROOF SUMMARY: ${summary.toString(2)}")
        println("Wrote ${File(outDir, "scan-proof.csv").absolutePath}, summary.md, summary.json")
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.6f", v)

    private fun buildMarkdown(
        seconds: Long,
        actualSeconds: Double,
        scanStats: JSONObject,
        baselineStats: JSONObject,
        scanCycles: List<ScanResult>,
        scanGreens: Map<String, ScanOpportunity>,
        baselineBest: BaselineScanner.BaselineOpp?,
        reQuotes: JSONArray
    ): String = buildString {
        appendLine("# Live scan proof (Flash scanner vs round-4 baseline)")
        appendLine()
        appendLine("- Window requested: $seconds s; actual: ${String.format(Locale.US, "%.1f", actualSeconds)} s")
        appendLine("- Scanner: cycles=${scanStats.optInt("cycles")} avgCycle=${String.format(Locale.US, "%.2f", scanStats.optDouble("avgCycleSeconds", 0.0))} s quotes=${scanStats.optInt("quotesRequested")} failed=${scanStats.optInt("quotesFailed")} greenPairs=${scanStats.optInt("greenDealsEverFound")} bestNet=${scanStats.optString("bestNetUsd")} avgAbsRequoteDelta=${scanStats.optString("avgAbsRequoteDeltaUsd")}")
        appendLine("- Round-4 baseline: cycles=${baselineStats.optInt("cycles")} avgCycle=${String.format(Locale.US, "%.2f", baselineStats.optDouble("avgCycleSeconds", 0.0))} quotes=${baselineStats.optInt("totalQuotes")} greenPairs=${baselineStats.optInt("greenDealsEverFound")} bestNet=${baselineStats.optString("bestNetUsd")} avgAbsRequoteDelta=${baselineStats.optString("avgAbsRequoteDeltaUsd")}")
        appendLine()
        appendLine("## Green deals found (net >= \$1.00), scanner")
        val greens = scanGreens.values.sortedByDescending { it.netProfitUsd }
        if (greens.isEmpty()) {
            appendLine()
            appendLine("No green deal at or above \$1.00 net was found in this window. The table below lists the closest-to-green live deals; nothing is fabricated.")
        } else {
            appendLine()
            appendLine("| Chain | Pair | Size | Route | Source | Gross | Loan fee | Gas | Net |")
            appendLine("|---|---|---|---|---|---|---|---|---|")
            greens.forEach { g ->
                appendLine("| ${g.chainId} | ${g.pairLabel} | ${ScanSizes.format(g.sizeUsd)} | ${g.routeLabel} | ${g.source} | ${ScanSizes.format(g.grossDiffUsd)} | ${ScanSizes.format(g.loanFeeUsd)} (${g.loanFeeLabel}) | ${ScanSizes.format(g.gasUsd)} | ${ScanSizes.format(g.netProfitUsd)} |")
            }
        }
        appendLine()
        appendLine("## Closest-to-green live deals at the end of the window")
        appendLine()
        appendLine("| Chain | Pair | Size | Route | Net |")
        appendLine("|---|---|---|---|---|")
        scanCycles.lastOrNull()?.deals?.sortedByDescending { it.best.netProfitUsd }?.take(8)?.forEach { d ->
            appendLine("| ${d.chainId} | ${d.pairLabel} | ${ScanSizes.format(d.best.sizeUsd)} | ${d.best.routeLabel} | ${ScanSizes.format(d.best.netProfitUsd)} |")
        }
        appendLine()
        appendLine("## Re-quote accuracy (immediate re-quote of the top deals)")
        appendLine()
        appendLine("```json")
        appendLine(reQuotes.toString(2))
        appendLine("```")
        appendLine()
        appendLine("## Notes and errors (last cycle)")
        scanCycles.lastOrNull()?.errors?.forEach { appendLine("- ERROR: $it") }
        scanCycles.lastOrNull()?.notes?.forEach { appendLine("- NOTE: $it") }
    }

    /** Repo root (the folder with settings.gradle.kts); Gradle runs tests with the module dir as user.dir. */
    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        return File("").absoluteFile
    }
}
