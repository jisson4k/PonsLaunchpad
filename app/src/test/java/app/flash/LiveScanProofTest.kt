package app.flash

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.crypto.TradeAbi
import app.flash.data.FlashSettings
import app.flash.data.PriceService
import app.flash.execution.FlashExecutionEngine
import app.flash.data.FlashStrategy
import app.flash.data.ScanSizes
import app.flash.scanner.FlashScanner
import app.flash.scanner.ScanRequest
import kotlinx.coroutines.flow.toList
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
 * CI "Live scan proof" job: runs the real streaming scanner against live endpoints for
 * LIVE_SCAN_SECONDS (default 600 s) on the 3 default chains and writes scan-proof.csv,
 * summary.json and summary.md. Skipped unless LIVE_SCAN=1. Never fails on a quiet market
 * and never fakes a green. Round-5 baseline for comparison: 48 cycles in 10 min, 24.7% quote failures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveScanProofTest {

    private data class CycleRow(
        val number: Int,
        val durationMs: Long,
        val startedAtMs: Long,
        val deals: List<app.flash.scanner.Deal>,
        val pairs: Int,
        val greens: Int,
        val quotesRequested: Int,
        val quotesFailed: Int,
        val sourceHealth: Map<String, String>,
        val errors: List<String>,
        val notes: List<String>
    )

    @Test
    fun liveScanProof() = runBlocking {
        assumeTrue("Set LIVE_SCAN=1 to run the live scan proof", System.getenv("LIVE_SCAN") == "1")
        val seconds = System.getenv("LIVE_SCAN_SECONDS")?.toLongOrNull()?.coerceIn(10L, 3600L) ?: 600L
        val rawOut = System.getenv("LIVE_SCAN_OUT") ?: "build/scan-proof"
        val outDir = (if (File(rawOut).isAbsolute) File(rawOut) else File(repoRoot(), rawOut)).apply { mkdirs() }
        val windowMs = seconds * 1000L
        val start = System.currentTimeMillis()
        val end = start + windowMs

        val scanner = FlashScanner()
        val settings = FlashSettings()
        val request = ScanRequest(
            enabledChainIds = settings.enabledChainIds,
            strategies = FlashStrategy.entries.toSet(),
            rpcUrls = settings.enabledChainIds.associateWith { id -> settings.rpcUrlFor(ChainRegistry.chainById(id)) }
        )
        val cycles = mutableListOf<CycleRow>()
        val csv = StringBuilder()
        csv.appendLine("cycle,time_iso,chain,pair,strategy,size_usd,amount_in,route,route_kind,source,buy_source,sell_source,quote_ms,gross_usd,loan_fee_label,loan_fee_usd,gas_usd,net_usd,green,liquidity_capped")
        val greensEver = linkedMapOf<String, app.flash.scanner.ScanOpportunity>()
        val cycleDurations = mutableListOf<Long>()

        var number = 0
        while (System.currentTimeMillis() < end) {
            number++
            val t0 = System.currentTimeMillis()
            val deals = runCatching { scanner.scan(request).toList() }.getOrElse { err ->
                println("SCAN cycle=$number crashed: ${err.message}")
                emptyList()
            }
            val dur = System.currentTimeMillis() - t0
            val stats = scanner.lastCycle.value
            val actualStats = if (stats != null && stats.cycleNumber == number) stats else null
            val row = CycleRow(
                number = number,
                durationMs = dur,
                startedAtMs = t0,
                deals = deals,
                pairs = actualStats?.pairsScanned ?: deals.size,
                greens = deals.count { it.isGreen },
                quotesRequested = actualStats?.quotesRequested ?: 0,
                quotesFailed = actualStats?.quotesFailed ?: 0,
                sourceHealth = actualStats?.sourceHealth ?: emptyMap(),
                errors = actualStats?.errors ?: listOf("cycle returned no stats"),
                notes = actualStats?.notes ?: emptyList()
            )
            cycles += row
            cycleDurations += dur
            deals.filter { it.isGreen }.forEach { greensEver[it.id] = it.best }
            val ts = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(java.util.Date(t0))
            deals.forEach { d ->
                d.bySize.forEach { o ->
                    csv.appendLine(
                        listOf(
                            number, ts, o.chainId, o.pairLabel, o.strategy.name, o.sizeUsd, o.amountInHuman,
                            "\"${o.routeLabel}\"", o.routeKind.name, "\"${o.source}\"", o.buySourceId, o.sellSourceId,
                            o.quoteTimeMs, fmt(o.grossDiffUsd), "\"${o.loanFeeLabel}\"", fmt(o.loanFeeUsd),
                            fmt(o.gasUsd), fmt(o.netProfitUsd), o.isGreen, o.liquidityCapped
                        ).joinToString(",")
                    )
                }
            }
            val best = deals.maxByOrNull { it.best.netProfitUsd }?.let { "${it.chainName} ${it.pairLabel} ${ScanSizes.format(it.best.sizeUsd)} net ${fmt(it.best.netProfitUsd)} via ${it.best.routeLabel}" } ?: "none"
            println("SCAN cycle=$number durationMs=$dur pairs=${row.pairs} greens=${row.greens} quotes=${row.quotesRequested} failed=${row.quotesFailed} best=$best")
            // Nonstop app loop: at least 2 s between cycles.
            val gap = 2_000L - dur
            if (gap > 0 && System.currentTimeMillis() + gap < end) kotlinx.coroutines.delay(gap)
        }
        val actualSeconds = (System.currentTimeMillis() - start) / 1000.0

        // E: simulate every green deal we saw with an eth_call of the exact executor call
        // (fresh quote -> A2 sizing -> minProfit -> eth_call). The executor runtime deployed with the
        // CI test key is placed at a fixed address through eth_call state override, with the
        // allowedTargets slots set, so no live deployment or key is needed on mainnet.
        val simKey = System.getenv("SIM_KEY")?.trim().orEmpty()
        val runtimeBin = runCatching {
            ApplicationProvider.getApplicationContext<Context>().assets.open("flash_executor_runtime.bin")
                .bufferedReader().use { it.readText().trim() }
        }.getOrDefault("")
        val simExec = "0x000000000000000000000000000000000000c0de"
        val simRows = JSONArray()
        var simOkCount = 0
        if (simKey.isNotEmpty() && runtimeBin.length > 10 && greensEver.isNotEmpty()) {
            val simOwner = EvmCrypto.addressFromPrivateKeyHex(simKey)
            val prices = runCatching { PriceService().fetchNativePricesUsd() }.getOrDefault(emptyMap())
            val engine = FlashExecutionEngine()
            for (g in greensEver.values.sortedByDescending { it.netProfitUsd }.take(30)) {
                val chain = ChainRegistry.chainById(g.chainId)
                val stateDiff = JSONObject()
                ChainRegistry.routersForChain(g.chainId).forEach { r ->
                    val slotHex = EvmCrypto.toHex(EvmCrypto.keccak256(EvmCrypto.hexToBytes(TradeAbi.wordAddr(r) + TradeAbi.word(0L)))).removePrefix("0x")
                    stateDiff.put("0x$slotHex", "0x" + "0".repeat(63) + "1")
                }
                val override = JSONObject().put(simExec, JSONObject().put("code", runtimeBin).put("stateDiff", stateDiff))
                val res = runCatching {
                    engine.simulateOnly(g, chain, settings.rpcUrlFor(chain), prices[g.chainId] ?: 0.0, simExec, simOwner, FlashSettings.AUTO_SLIPPAGE_BPS, override)
                }.getOrElse { err -> FlashExecutionEngine.SimResult(false, err.message?.take(160) ?: "error") }
                if (res.ok) simOkCount++
                simRows.put(JSONObject().apply {
                    put("chain", g.chainId); put("pair", g.pairLabel); put("sizeUsd", g.sizeUsd); put("route", g.routeLabel)
                    put("source", g.source); put("scannerNetUsd", g.netProfitUsd)
                    put("simOk", res.ok); put("simReason", res.reason); put("simNetUsd", res.netUsd ?: JSONObject.NULL)
                })
                println("SIM GREEN chain=${g.chainId} pair=${g.pairLabel} size=${g.sizeUsd} ok=${res.ok} reason=${res.reason.take(120)}")
            }
        }

        val sorted = cycleDurations.sorted()
        fun pct(p: Double): Long = if (sorted.isEmpty()) 0L else sorted[((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)]
        val medianMs = pct(0.5)
        val p95Ms = pct(0.95)
        val avgMs = if (cycleDurations.isEmpty()) 0.0 else cycleDurations.sum().toDouble() / cycleDurations.size
        val totalRequested = cycles.sumOf { it.quotesRequested }
        val totalFailed = cycles.sumOf { it.quotesFailed }
        val failurePct = if (totalRequested == 0) 0.0 else 100.0 * totalFailed / totalRequested
        val sourceIssues = linkedMapOf<String, Int>()
        cycles.forEach { c -> c.sourceHealth.forEach { (src, st) -> if (st != "ok") sourceIssues[src] = (sourceIssues[src] ?: 0) + 1 } }
        val bestEver = cycles.flatMap { it.deals }.maxByOrNull { it.best.netProfitUsd }?.best
        val lastDeals = cycles.lastOrNull()?.deals.orEmpty().sortedByDescending { it.best.netProfitUsd }
        val notesLast = cycles.lastOrNull()?.notes.orEmpty()
        val errorsLast = cycles.lastOrNull()?.errors.orEmpty()

        val summary = JSONObject().apply {
            put("windowSecondsRequested", seconds)
            put("windowSecondsActual", actualSeconds)
            put("chains", JSONArray(settings.enabledChainIds.toList()))
            put("cycles", cycles.size)
            put("avgCycleSeconds", avgMs / 1000.0)
            put("medianCycleSeconds", medianMs / 1000.0)
            put("p95CycleSeconds", p95Ms / 1000.0)
            put("quotesRequested", totalRequested)
            put("quotesFailed", totalFailed)
            put("quoteFailurePct", failurePct)
            put("sourceIssuesCycles", JSONObject(sourceIssues.toMap()))
            put("greenPairsEverFound", greensEver.size)
            put("greenOpportunityRows", cycles.sumOf { c -> c.deals.sumOf { it.bySize.count { o -> o.isGreen } } })
            put("bestDealEver", bestEver?.let { JSONObject().apply {
                put("chain", it.chainId); put("pair", it.pairLabel); put("sizeUsd", it.sizeUsd); put("route", it.routeLabel)
                put("source", it.source); put("grossUsd", it.grossDiffUsd); put("loanFeeLabel", it.loanFeeLabel)
                put("gasUsd", it.gasUsd); put("netUsd", it.netProfitUsd); put("quotedAt", it.quotedAtMs)
            } } ?: JSONObject.NULL)
            put("greensFound", JSONArray().apply { greensEver.values.sortedByDescending { it.netProfitUsd }.forEach { g -> put(JSONObject().apply {
                put("chain", g.chainId); put("pair", g.pairLabel); put("sizeUsd", g.sizeUsd); put("route", g.routeLabel); put("source", g.source)
                put("grossUsd", g.grossDiffUsd); put("loanFeeLabel", g.loanFeeLabel); put("gasUsd", g.gasUsd); put("netUsd", g.netProfitUsd)
            }) } })
            put("closestScanDeals", JSONArray().apply { lastDeals.take(8).forEach { d -> put(JSONObject().apply {
                put("chain", d.chainId); put("pair", d.pairLabel); put("sizeUsd", d.best.sizeUsd); put("route", d.best.routeLabel); put("netUsd", d.best.netProfitUsd)
            }) } })
            put("greenSimulationsTotal", simRows.length())
            put("greenSimulationsOk", simOkCount)
            put("greenSimulations", simRows)
            put("lastErrors", JSONArray().apply { errorsLast.forEach { put(it) } })
            put("lastNotes", JSONArray().apply { notesLast.forEach { put(it) } })
            put("round5Baseline", JSONObject().apply { put("cyclesIn10Min", 48); put("quoteFailurePct", 24.7) })
        }
        File(outDir, "scan-proof.csv").writeText(csv.toString())
        File(outDir, "summary.json").writeText(summary.toString(2))
        File(outDir, "summary.md").writeText(buildMarkdown(seconds, actualSeconds, cycles.size, avgMs, medianMs, p95Ms, totalRequested, totalFailed, failurePct, sourceIssues, greensEver, bestEver, lastDeals, errorsLast, notesLast, simRows, simOkCount))
        println("LIVE SCAN PROOF SUMMARY: ${summary.toString(2)}")
        println("Wrote ${File(outDir, "summary.md").absolutePath}")
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.6f", v)

    private fun buildMarkdown(
        seconds: Long, actualSeconds: Double, cycleCount: Int, avgMs: Double, medianMs: Long, p95Ms: Long,
        requested: Int, failed: Int, failurePct: Double, sourceIssues: Map<String, Int>,
        greens: Map<String, app.flash.scanner.ScanOpportunity>, bestEver: app.flash.scanner.ScanOpportunity?,
        lastDeals: List<app.flash.scanner.Deal>, errors: List<String>, notes: List<String>,
        simRows: JSONArray = JSONArray(), simOk: Int = 0
    ): String = buildString {
        appendLine("# Live scan proof (Flash v1.3.0 scanner, live endpoints)")
        appendLine()
        appendLine("- Window requested: $seconds s; actual: ${String.format(Locale.US, "%.1f", actualSeconds)} s")
        appendLine("- Cycles: $cycleCount · avg ${String.format(Locale.US, "%.2f", avgMs / 1000.0)} s · median ${String.format(Locale.US, "%.2f", medianMs / 1000.0)} s · p95 ${String.format(Locale.US, "%.2f", p95Ms / 1000.0)} s")
        appendLine("- Quotes requested: $requested · failed: $failed (${String.format(Locale.US, "%.1f", failurePct)}%)")
        appendLine("- Round-5 baseline (10 min): 48 cycles, 24.7% quote failures")
        appendLine("- Source health issues by cycle: ${if (sourceIssues.isEmpty()) "none" else sourceIssues.entries.joinToString(", ") { "${it.key}: ${it.value} cycles" }}")
        appendLine("- Green pairs found (net >= \$1.00): ${greens.size} · green opportunity rows: ${greens.size}")
        if (bestEver != null) {
            appendLine("- Best deal ever: ${bestEver.chainId} ${bestEver.pairLabel} ${ScanSizes.format(bestEver.sizeUsd)} net ${ScanSizes.format(bestEver.netProfitUsd)} via ${bestEver.routeLabel} (${bestEver.source})")
        }
        appendLine()
        appendLine("## Green deals found (net >= \$1.00), scanner")
        if (greens.isEmpty()) {
            appendLine()
            appendLine("No green deal at or above \$1.00 net was found in this window. The table below lists the closest-to-green live deals; nothing is fabricated.")
        } else {
            appendLine()
            appendLine("| Chain | Pair | Size | Route | Source | Gross | Loan fee | Gas | Net |")
            appendLine("|---|---|---|---|---|---|---|---|---|")
            greens.values.sortedByDescending { it.netProfitUsd }.forEach { g ->
                appendLine("| ${g.chainId} | ${g.pairLabel} | ${ScanSizes.format(g.sizeUsd)} | ${g.routeLabel} | ${g.source} | ${ScanSizes.format(g.grossDiffUsd)} | ${ScanSizes.format(g.loanFeeUsd)} (${g.loanFeeLabel}) | ${ScanSizes.format(g.gasUsd)} | ${ScanSizes.format(g.netProfitUsd)} |")
            }
        }
        appendLine()
        appendLine("## Green deal eth_call simulations (exact B1 executor call)")
        appendLine()
        if (simRows.length() == 0) {
            appendLine("No green deal to simulate in this window (or simulation runtime asset was not supplied).")
        } else {
            appendLine("Simulated: ${simRows.length()} · eth_call success: $simOk (${String.format(Locale.US, "%.1f", 100.0 * simOk / simRows.length())}%)")
            appendLine()
            appendLine("| Chain | Pair | Size | Route | Scanner net | eth_call | Result |")
            appendLine("|---|---|---|---|---|---|---|")
            for (i in 0 until simRows.length()) {
                val r = simRows.getJSONObject(i)
                appendLine("| ${r.optString("chain")} | ${r.optString("pair")} | ${ScanSizes.format(r.optDouble("sizeUsd"))} | ${r.optString("route")} | ${ScanSizes.format(r.optDouble("scannerNetUsd"))} | ${if (r.optBoolean("simOk")) "ok" else "reverted"} | ${r.optString("simReason").replace("|", "/").take(140)} |")
            }
        }
        appendLine()
        appendLine("## Closest-to-green live deals at the end of the window")
        appendLine()
        appendLine("| Chain | Pair | Size | Route | Net |")
        appendLine("|---|---|---|---|---|")
        lastDeals.take(8).forEach { d ->
            appendLine("| ${d.chainId} | ${d.pairLabel} | ${ScanSizes.format(d.best.sizeUsd)} | ${d.best.routeLabel} | ${ScanSizes.format(d.best.netProfitUsd)} |")
        }
        appendLine()
        appendLine("## Notes and errors (last cycle)")
        errors.forEach { appendLine("- ERROR: $it") }
        notes.forEach { appendLine("- NOTE: $it") }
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
