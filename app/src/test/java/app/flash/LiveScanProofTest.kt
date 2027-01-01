package app.flash

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.TradeAbi
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.data.PriceService
import app.flash.data.ScanSizes
import app.flash.execution.FlashExecutionEngine
import app.flash.scanner.FlashScanner
import app.flash.scanner.ScanOpportunity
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
 * CI "Live scan proof" job (Round 8, v1.4.0): runs the real streaming scanner against live
 * endpoints for LIVE_SCAN_SECONDS (default 3600 s; CI) on the 3 default chains and writes
 * scan-proof.csv, summary.json and summary.md. Skipped unless LIVE_SCAN=1. Never fails on a quiet
 * market and never fakes a green. Stops early after LIVE_SCAN_STOP_GREENS unique green deals (10).
 *
 * For EVERY green found:
 *  1. eth_call the exact FlashExecutor.run tx on live state (state override places the deployed
 *     runtime at 0x…c0de with allowedTargets set).
 *  2. Execute it for real on an anvil fork pinned at the block where the green was found
 *     (ForkGreenExecutor): deploy executor, build exact calldata, eth_call, send, receipt, measure
 *     the owner wallet's actual profit and gas.
 *
 * Also reports the top 10 near-miss deals by net (in $ and bps) and p50/p95 stage timings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveScanProofTest {

    private data class CycleRow(
        val number: Int,
        val durationMs: Long,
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
        val seconds = System.getenv("LIVE_SCAN_SECONDS")?.toLongOrNull()?.coerceIn(10L, 10800L) ?: 600L
        val stopGreens = System.getenv("LIVE_SCAN_STOP_GREENS")?.toIntOrNull()?.coerceAtLeast(1) ?: 10
        val rawOut = System.getenv("LIVE_SCAN_OUT") ?: "build/scan-proof"
        val outDir = (if (File(rawOut).isAbsolute) File(rawOut) else File(repoRoot(), rawOut)).apply { mkdirs() }
        val windowMs = seconds * 1000L
        val start = System.currentTimeMillis()
        val end = start + windowMs

        val scanner = FlashScanner()
        val rpc = EvmRpcClient()
        val settings = FlashSettings()
        // W1.1: the scanner verifies every candidate with eth_call of the exact executor tx at the
        // latest block from this owner wallet. The live-scan job places the compiled executor runtime
        // and allowlist at simExec through eth_call state override (no live deployment needed).
        val simKey = System.getenv("SIM_KEY")?.trim().orEmpty()
        val runtimeBin = runCatching {
            ApplicationProvider.getApplicationContext<Context>().assets.open("flash_executor_runtime.bin")
                .bufferedReader().use { it.readText().trim() }
        }.getOrDefault("")
        val creationBin = runCatching {
            ApplicationProvider.getApplicationContext<Context>().assets.open("flash_executor.bin")
                .bufferedReader().use { it.readText().trim() }
        }.getOrDefault("")
        val simExec = "0x000000000000000000000000000000000000c0de"
        val simOwner = if (simKey.isNotEmpty()) runCatching { EvmCrypto.addressFromPrivateKeyHex(simKey) }.getOrDefault("") else ""
        fun overrideFor(chainId: String): JSONObject {
            val stateDiff = JSONObject()
            ChainRegistry.routersForChain(chainId).forEach { r ->
                val slotHex = EvmCrypto.toHex(EvmCrypto.keccak256(EvmCrypto.hexToBytes(TradeAbi.wordAddr(r) + TradeAbi.word(0L)))).removePrefix("0x")
                stateDiff.put("0x$slotHex", "0x" + "0".repeat(63) + "1")
            }
            return JSONObject().put(simExec, JSONObject().put("code", runtimeBin).put("stateDiff", stateDiff))
        }
        val overrides = if (simKey.isNotEmpty() && runtimeBin.length > 10) {
            settings.enabledChainIds.associateWith { cid -> overrideFor(cid) }
        } else emptyMap()
        val request = ScanRequest(
            enabledChainIds = settings.enabledChainIds,
            strategies = FlashStrategy.entries.toSet(),
            rpcUrls = settings.enabledChainIds.associateWith { id -> settings.rpcUrlFor(ChainRegistry.chainById(id)) },
            walletAddress = simOwner,
            executorByChain = if (simKey.isNotEmpty() && runtimeBin.length > 10) settings.enabledChainIds.associateWith { simExec } else emptyMap(),
            verifyStateOverrideByChain = overrides
        )
        val cycles = mutableListOf<CycleRow>()
        val csv = StringBuilder()
        csv.appendLine("cycle,time_iso,chain,pair,strategy,size_usd,amount_in,route,route_kind,source,buy_source,sell_source,leg_sources,full_balance,quote_ms,gross_usd,loan_fee_label,loan_fee_usd,gas_usd,net_usd,net_bps,green,liquidity_capped")
        val greensEver = linkedMapOf<String, ScanOpportunity>()
        val greenBlockById = HashMap<String, Long>()
        val allOpps = HashMap<String, ScanOpportunity>()
        val cycleDurations = mutableListOf<Long>()
        val quoteDurations = mutableListOf<Long>()
        var stoppedEarly = false

        var number = 0
        while (System.currentTimeMillis() < end && !stoppedEarly) {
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
            deals.forEach { d ->
                d.bySize.forEach { o ->
                    allOpps[o.id] = o
                    quoteDurations += o.quoteTimeMs
                }
            }
            deals.filter { it.isGreen }.forEach { d ->
                val opp = d.best
                if (opp.id !in greensEver) {
                    greensEver[opp.id] = opp
                    val block = opp.verifiedBlock
                    greenBlockById[opp.id] = block
                    println("GREEN FOUND id=${opp.id} chain=${opp.chainId} pair=${opp.pairLabel} size=${opp.sizeUsd} route=${opp.routeLabel} legs=${opp.legSourceIds} full=${opp.fullBalanceLegs} gross=${opp.grossDiffUsd} gas=${opp.gasUsd} dust=${opp.dustLossUsd} net=${opp.netProfitUsd} netBps=${opp.netBps} block=$block verifyMs=${opp.verifyMs}")
                }
                if (greensEver.size >= stopGreens) stoppedEarly = true
            }
            val ts = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(java.util.Date(t0))
            deals.forEach { d ->
                d.bySize.forEach { o ->
                    csv.appendLine(
                        listOf(
                            number, ts, o.chainId, o.pairLabel, o.strategy.name, o.sizeUsd, o.amountInHuman,
                            "\"${o.routeLabel}\"", o.routeKind.name, "\"${o.source}\"", o.buySourceId, o.sellSourceId,
                            "\"${o.legSourceIds.joinToString("-")}\"", "\"${o.fullBalanceLegs.joinToString("-")}\"",
                            o.quoteTimeMs, fmt(o.grossDiffUsd), "\"${o.loanFeeLabel}\"", fmt(o.loanFeeUsd),
                            fmt(o.gasUsd), fmt(o.netProfitUsd), fmt(o.netBps), o.isGreen, o.liquidityCapped
                        ).joinToString(",")
                    )
                }
            }
            val best = deals.maxByOrNull { it.best.netProfitUsd }?.let { "${it.chainName} ${it.pairLabel} ${ScanSizes.format(it.best.sizeUsd)} net ${fmt(it.best.netProfitUsd)} via ${it.best.routeLabel}" } ?: "none"
            println("SCAN cycle=$number durationMs=$dur pairs=${row.pairs} greens=${row.greens} quotes=${row.quotesRequested} failed=${row.quotesFailed} best=$best")
            // Nonstop app loop: at least 2 s between cycles (unless we already have enough greens).
            if (stoppedEarly) break
            val gap = 2_000L - dur
            if (gap > 0 && System.currentTimeMillis() + gap < end) kotlinx.coroutines.delay(gap)
        }
        val actualSeconds = (System.currentTimeMillis() - start) / 1000.0

        // E: simulate and fork-execute every verified green deal.
        val simRows = JSONArray()
        val forkRows = JSONArray()
        var simOkCount = 0
        var forkOkCount = 0
        val prices = runCatching { PriceService().fetchNativePricesUsd() }.getOrDefault(emptyMap())
        if (greensEver.isNotEmpty()) {
            val engine = FlashExecutionEngine()
            val sortedGreens = greensEver.values.sortedByDescending { it.netProfitUsd }.take(stopGreens)
            var idx = 0
            for (g in sortedGreens) {
                // Space the executions so source rate limits recover between greens.
                if (idx > 0) kotlinx.coroutines.delay(1_500L)
                val chain = ChainRegistry.chainById(g.chainId)
                val liveUrl = settings.rpcUrlFor(chain)
                val nativeUsd = prices[g.chainId] ?: 0.0
                // 1. eth_call on live state with the deployed runtime placed at a fixed address.
                if (simKey.isNotEmpty() && runtimeBin.length > 10) {
                    val override = overrides[g.chainId]
                    var res = FlashExecutionEngine.SimResult(false, "not run")
                    for (attempt in 0 until 3) {
                        res = runCatching {
                            engine.simulateOnly(g, chain, liveUrl, nativeUsd, simExec, simOwner, FlashSettings.AUTO_SLIPPAGE_BPS, override)
                        }.getOrElse { err -> FlashExecutionEngine.SimResult(false, err.message?.take(160) ?: "error") }
                        if (res.ok || !res.reason.contains("429")) break
                        kotlinx.coroutines.delay(3_000L * (attempt + 1))
                    }
                    if (res.ok) simOkCount++
                    simRows.put(JSONObject().apply {
                        put("chain", g.chainId); put("pair", g.pairLabel); put("sizeUsd", g.sizeUsd); put("route", g.routeLabel)
                        put("source", g.source); put("dexes", g.legSourceIds.joinToString(" → ")); put("fullBalanceLegs", g.fullBalanceLegs.joinToString("-"))
                        put("scannerNetUsd", g.netProfitUsd); put("simOk", res.ok); put("simReason", res.reason)
                        put("simNetUsd", res.netUsd ?: JSONObject.NULL); put("quoteMs", res.quoteMs); put("buildMs", res.buildMs); put("simMs", res.simMs)
                    })
                    println("SIM GREEN chain=${g.chainId} pair=${g.pairLabel} size=${g.sizeUsd} ok=${res.ok} reason=${res.reason.take(120)}")
                }
                // 2. Execute for real on an anvil fork pinned at the green's block.
                val forkBlock = greenBlockById[g.id] ?: 0L
                val fres = ForkGreenExecutor.executeOnFork(
                    rpc = rpc, engine = engine, green = g, chain = chain, chainRpcUrl = liveUrl,
                    blockNumber = forkBlock, nativePriceUsd = nativeUsd, executorBytecode = creationBin,
                    slippageBps = FlashSettings.AUTO_SLIPPAGE_BPS, index = idx++
                )
                if (fres.receiptStatusOk == true && (fres.actualProfitUsd ?: 0.0) > 0.0) forkOkCount++
                forkRows.put(JSONObject().apply {
                    put("chain", g.chainId); put("pair", g.pairLabel); put("sizeUsd", g.sizeUsd); put("route", g.routeLabel)
                    put("dexes", fres.dexes); put("scannerNetUsd", g.netProfitUsd); put("ethCallOk", fres.ethCallOk)
                    put("ethCallReason", fres.ethCallReason); put("forkBlock", fres.forkBlock); put("forkStarted", fres.forkStarted)
                    put("receiptStatusOk", fres.receiptStatusOk ?: JSONObject.NULL); put("txHash", fres.txHash)
                    put("actualProfitHuman", fres.actualProfitHuman ?: JSONObject.NULL); put("actualProfitUsd", fres.actualProfitUsd ?: JSONObject.NULL)
                    put("gasUsed", fres.gasUsed); put("gasPaidUsd", fres.gasPaidUsd); put("error", fres.error)
                    put("quoteMs", fres.quoteMs); put("simMs", fres.simMs); put("sendMs", fres.sendMs); put("receiptMs", fres.receiptMs)
                })
                println("FORK GREEN chain=${g.chainId} pair=${g.pairLabel} size=${g.sizeUsd} block=$forkBlock status=${fres.receiptStatusOk} profit=${fres.actualProfitUsd} gas=${fres.gasUsed} err=${fres.error}")
            }
        }

        // D3: near-miss table: the 10 non-green rows closest to green (net bps), with $ and bps.
        val nearMisses = allOpps.values.filter { !it.isGreen && it.sizeUsd >= 1000.0 }
            .sortedByDescending { it.netBps }.take(10)

        // Speed: p50/p95 of cycle duration and per-opportunity quote time.
        val sorted = cycleDurations.sorted()
        val medianMs = pct(sorted, 0.5)
        val p95Ms = pct(sorted, 0.95)
        val avgMs = if (cycleDurations.isEmpty()) 0.0 else cycleDurations.sum().toDouble() / cycleDurations.size
        val sortedQuotes = quoteDurations.sorted()
        val quoteP50 = pct(sortedQuotes, 0.5)
        val quoteP95 = pct(sortedQuotes, 0.95)
        val totalRequested = cycles.sumOf { it.quotesRequested }
        val totalFailed = cycles.sumOf { it.quotesFailed }
        val failurePct = if (totalRequested == 0) 0.0 else 100.0 * totalFailed / totalRequested
        val sourceIssues = linkedMapOf<String, Int>()
        cycles.forEach { c -> c.sourceHealth.forEach { (src, st) -> if (st != "ok") sourceIssues[src] = (sourceIssues[src] ?: 0) + 1 } }
        val bestEver = (greensEver.values + allOpps.values).maxByOrNull { it.netProfitUsd }
        val lastDeals = cycles.lastOrNull()?.deals.orEmpty().sortedByDescending { it.best.netProfitUsd }
        val notesLast = cycles.lastOrNull()?.notes.orEmpty()
        val errorsLast = cycles.lastOrNull()?.errors.orEmpty()

        val summary = JSONObject().apply {
            put("scannerVersion", "1.5.0")
            put("windowSecondsRequested", seconds)
            put("windowSecondsActual", actualSeconds)
            put("stoppedEarlyAfterGreens", stoppedEarly)
            put("stopGreens", stopGreens)
            put("chains", JSONArray(settings.enabledChainIds.toList()))
            put("cycles", cycles.size)
            put("avgCycleSeconds", avgMs / 1000.0)
            put("medianCycleSeconds", medianMs / 1000.0)
            put("p95CycleSeconds", p95Ms / 1000.0)
            put("quoteTimeP50Ms", quoteP50)
            put("quoteTimeP95Ms", quoteP95)
            put("quotesRequested", totalRequested)
            put("quotesFailed", totalFailed)
            put("quoteFailurePct", failurePct)
            put("sourceIssuesCycles", JSONObject(sourceIssues.toMap()))
            put("greenPairsEverFound", greensEver.size)
            put("greenOpportunityRows", cycles.sumOf { c -> c.deals.sumOf { it.bySize.count { o -> o.isGreen } } })
            put("bestDealEver", bestEver?.let { it2 -> JSONObject().apply {
                put("chain", it2.chainId); put("pair", it2.pairLabel); put("sizeUsd", it2.sizeUsd); put("route", it2.routeLabel)
                put("source", it2.source); put("grossUsd", it2.grossDiffUsd); put("loanFeeLabel", it2.loanFeeLabel)
                put("gasUsd", it2.gasUsd); put("netUsd", it2.netProfitUsd); put("netBps", it2.netBps); put("quotedAt", it2.quotedAtMs)
            } } ?: JSONObject.NULL)
            put("greensFound", JSONArray().apply { greensEver.values.sortedByDescending { it.netProfitUsd }.forEach { g -> put(JSONObject().apply {
                put("chain", g.chainId); put("pair", g.pairLabel); put("sizeUsd", g.sizeUsd); put("route", g.routeLabel); put("source", g.source)
                put("dexes", g.legSourceIds.joinToString(" → ")); put("fullBalanceLegs", g.fullBalanceLegs.joinToString("-"))
                put("grossUsd", g.grossDiffUsd); put("loanFeeLabel", g.loanFeeLabel); put("gasUsd", g.gasUsd); put("netUsd", g.netProfitUsd)
            }) } })
            put("nearMissesTop10", JSONArray().apply { nearMisses.forEach { o -> put(JSONObject().apply {
                put("chain", o.chainId); put("pair", o.pairLabel); put("sizeUsd", o.sizeUsd); put("route", o.routeLabel)
                put("dexes", o.legSourceIds.joinToString(" → ")); put("netUsd", o.netProfitUsd); put("netBps", o.netBps)
                put("grossUsd", o.grossDiffUsd); put("gasUsd", o.gasUsd); put("dustUsd", o.dustLossUsd)
            }) } })
            put("closestScanDeals", JSONArray().apply { lastDeals.take(8).forEach { d -> put(JSONObject().apply {
                put("chain", d.chainId); put("pair", d.pairLabel); put("sizeUsd", d.best.sizeUsd); put("route", d.best.routeLabel); put("netUsd", d.best.netProfitUsd)
            }) } })
            put("greenSimulationsTotal", simRows.length())
            put("greenSimulationsOk", simOkCount)
            put("greenSimulations", simRows)
            put("greenForkExecutionsTotal", forkRows.length())
            put("greenForkExecutionsOk", forkOkCount)
            put("greenForkExecutions", forkRows)
            put("lastErrors", JSONArray().apply { errorsLast.forEach { put(it) } })
            put("lastNotes", JSONArray().apply { notesLast.forEach { put(it) } })
        }
        File(outDir, "scan-proof.csv").writeText(csv.toString())
        File(outDir, "summary.json").writeText(summary.toString(2))
        // W6.5/W6.6: full per-trade report (one JSON line per green + top-10 near-miss) and tables.
        val runId = System.getenv("GITHUB_RUN_ID") ?: "local"
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())
        val tradesJsonl = StringBuilder()
        val tradesMd = StringBuilder()
        tradesMd.appendLine("# Live verified greens and fork trades (Flash v1.5.0, run $runId)").appendLine()
        tradesMd.appendLine("Generated: $nowIso · window ${"%.1f".format(Locale.US, actualSeconds)} s · verified greens: ${greensEver.size} · fork landed: $forkOkCount").appendLine()
        tradesMd.appendLine("| Chain | Block | Pair | Size | Route | DEXes | Ladder nets (\$) | Expected net \$ (bps) | eth_call | Fork tx | Receipt | Real profit \$ | Gas used | Expected vs real |")
        tradesMd.appendLine("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|")
        val ladderByPair = allOpps.values.filter { it.sizeUsd >= 1000.0 }.groupBy { it.chainId + "|" + it.pairLabel + "|" + it.strategy.name }
        for (i in 0 until forkRows.length()) {
            val f = forkRows.getJSONObject(i)
            val g = greensEver.values.firstOrNull { it.chainId == f.optString("chain") && it.pairLabel == f.optString("pair") && it.sizeUsd == f.optDouble("sizeUsd") && it.routeLabel == f.optString("route") }
            val sim = simRows.let { rows -> (0 until rows.length()).map { rows.getJSONObject(it) }.firstOrNull { it.optString("chain") == f.optString("chain") && it.optString("pair") == f.optString("pair") && it.optDouble("sizeUsd") == f.optDouble("sizeUsd") && it.optString("route") == f.optString("route") } }
            val key = f.optString("chain") + "|" + f.optString("pair") + "|" + (g?.strategy?.name ?: "ARBITRAGE")
            val ladder = ladderByPair[key].orEmpty().sortedBy { it.sizeUsd }.joinToString(", ") { "${it.sizeUsd.toInt()}=" + fmt(it.netProfitUsd) }
            val expected = g?.netProfitUsd ?: f.optDouble("scannerNetUsd", 0.0)
            val real = if (f.isNull("actualProfitUsd")) null else f.optDouble("actualProfitUsd")
            val diff = if (real == null) "n/a" else fmt(real - expected)
            val row = JSONObject().apply {
                put("time_utc", nowIso); put("kind", "live_green"); put("run_id", runId)
                put("chain", f.optString("chain")); put("block", f.optLong("forkBlock"))
                put("age_at_send_ms", g?.verifyMs ?: 0L); put("age_at_send_blocks", 0); put("pair", f.optString("pair"))
                put("strategy", g?.strategy?.name ?: ""); put("route", f.optString("route")); put("dexes", f.optString("dexes"))
                put("lender_id", g?.lenderId ?: ""); put("lender_name", g?.lenderName ?: ""); put("loan_fee_bps", g?.loanFeeBps ?: 0)
                put("loan_token", g?.tokenInSymbol ?: ""); put("loan_size_usd", f.optDouble("sizeUsd")); put("size_ladder_nets_usd", ladder)
                put("quote_out_per_leg", JSONArray(g?.legs?.map { it.amountOutHuman } ?: emptyList<Double>())); put("leg_sources", g?.legSourceIds?.joinToString("->") ?: "")
                put("full_balance_per_leg", g?.fullBalanceLegs?.joinToString("-") ?: ""); put("dust_usd", g?.dustLossUsd ?: 0.0)
                put("gross_usd", g?.grossDiffUsd ?: 0.0); put("expected_net_usd", expected); put("expected_net_bps", g?.netBps ?: 0.0)
                put("eth_call_ok", sim?.optBoolean("simOk") ?: false); put("eth_call_reason", sim?.optString("simReason") ?: "not run")
                put("signed_tx_hash_fork", f.optString("txHash")); put("receipt_status_ok", f.opt("receiptStatusOk") ?: JSONObject.NULL)
                put("gas_used", f.optString("gasUsed")); put("gas_paid_usd", f.optDouble("gasPaidUsd", 0.0))
                put("real_profit_usd", real ?: JSONObject.NULL); put("expected_vs_real_usd", if (real == null) JSONObject.NULL else real - expected)
                put("revert_reason", f.optString("error"))
                put("stage_timings_ms", JSONObject().apply {
                    put("quote", f.optLong("quoteMs")); put("build", 0L); put("simulate", f.optLong("simMs")); put("send", f.optLong("sendMs")); put("receipt", f.optLong("receiptMs"))
                })
            }
            tradesJsonl.appendLine(row.toString())
            tradesMd.appendLine("| ${f.optString("chain")} | ${f.optLong("forkBlock")} | ${f.optString("pair")} | ${ScanSizes.format(f.optDouble("sizeUsd"))} | ${f.optString("route")} | ${f.optString("dexes")} | $ladder | ${fmt(expected)} (${fmtBps(g?.netBps ?: 0.0)}) | ${if (sim?.optBoolean("simOk") == true) "ok" else "reverted"} | ${f.optString("txHash").take(18)}… | ${if (f.optBoolean("receiptStatusOk", false)) "success" else "failed"} | ${if (real == null) "-" else fmt(real)} | ${f.optString("gasUsed")} | $diff |")
        }
        File(outDir, "trades.jsonl").writeText(tradesJsonl.toString())
        File(outDir, "TRADES.md").writeText(tradesMd.toString() + buildMarkdown(
            seconds, actualSeconds, cycles.size, stoppedEarly, avgMs, medianMs, p95Ms, quoteP50, quoteP95,
            totalRequested, totalFailed, failurePct, sourceIssues, greensEver, bestEver, lastDeals,
            nearMisses, errorsLast, notesLast, simRows, simOkCount, forkRows, forkOkCount
        ))
        val nmMd = StringBuilder()
        nmMd.appendLine("# Near-miss report (Flash v1.5.0, run $runId)").appendLine()
        nmMd.appendLine("Generated: $nowIso · window ${"%.1f".format(Locale.US, actualSeconds)} s · verified greens found: ${greensEver.size}").appendLine()
        nmMd.appendLine("| Chain | Pair | Size | Route | DEXes | Net (\$) | Net (bps) | Gross | Gas | Dust | Would need |")
        nmMd.appendLine("|---|---|---|---|---|---|---|---|---|---|---|")
        nearMisses.forEach { o ->
            val need = "$" + "%.2f".format(Locale.US, kotlin.math.abs(o.netProfitUsd) + 0.01) + " more or lower gas"
            nmMd.appendLine("| ${o.chainId} | ${o.pairLabel} | ${ScanSizes.format(o.sizeUsd)} | ${o.routeLabel} | ${o.legSourceIds.joinToString(" → ")} | ${fmt(o.netProfitUsd)} | ${fmtBps(o.netBps)} | ${fmt(o.grossDiffUsd)} | ${fmt(o.gasUsd)} | ${fmt(o.dustLossUsd)} | $need |")
            tradesJsonl.appendLine(JSONObject().apply {
                put("time_utc", nowIso); put("kind", "near_miss"); put("run_id", runId); put("chain", o.chainId); put("pair", o.pairLabel)
                put("loan_size_usd", o.sizeUsd); put("route", o.routeLabel); put("dexes", o.legSourceIds.joinToString("->"))
                put("gross_usd", o.grossDiffUsd); put("gas_usd", o.gasUsd); put("dust_usd", o.dustLossUsd); put("net_usd", o.netProfitUsd); put("net_bps", o.netBps)
                put("would_need", need)
            }.toString())
        }
        File(outDir, "near-miss.md").writeText(nmMd.toString())
        File(outDir, "trades.jsonl").writeText(tradesJsonl.toString())
        File(outDir, "summary.md").writeText(
            buildMarkdown(
                seconds, actualSeconds, cycles.size, stoppedEarly, avgMs, medianMs, p95Ms, quoteP50, quoteP95,
                totalRequested, totalFailed, failurePct, sourceIssues, greensEver, bestEver, lastDeals,
                nearMisses, errorsLast, notesLast, simRows, simOkCount, forkRows, forkOkCount
            )
        )
        println("LIVE SCAN PROOF SUMMARY written: ${File(outDir, "summary.md").absolutePath} greens=${greensEver.size} simOk=$simOkCount forkOk=$forkOkCount")
        // W5.2/W6.2: the job must fail when any verified green does not land with profit on its pinned fork.
        if (greensEver.isNotEmpty()) {
            val failed = (0 until forkRows.length()).map { forkRows.getJSONObject(it) }
                .filter { !(it.optBoolean("receiptStatusOk", false) && it.optDouble("actualProfitUsd", 0.0) > 0.0) }
            if (failed.isNotEmpty()) {
                error("${failed.size} of ${forkRows.length()} verified greens did not land with profit on their pinned fork: " +
                    failed.joinToString("; ") { "${it.optString("chain")} ${it.optString("pair")} status=${it.opt("receiptStatusOk")} profit=${it.opt("actualProfitUsd")} err=${it.optString("error").take(120)}" })
            }
        } else {
            println("LIVE SCAN: 0 verified greens in this window; near-miss top 10 written to near-miss.md (job passes per W5.2)")
        }
    }

    private fun pct(sorted: List<Long>, p: Double): Long =
        if (sorted.isEmpty()) 0L else sorted[((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)]

    private fun fmt(v: Double): String = String.format(Locale.US, "%.6f", v)
    private fun fmtBps(v: Double): String = String.format(Locale.US, "%.2f", v)

    private fun buildMarkdown(
        seconds: Long, actualSeconds: Double, cycleCount: Int, stoppedEarly: Boolean,
        avgMs: Double, medianMs: Long, p95Ms: Long, quoteP50: Long, quoteP95: Long,
        requested: Int, failed: Int, failurePct: Double, sourceIssues: Map<String, Int>,
        greens: Map<String, ScanOpportunity>, bestEver: ScanOpportunity?,
        lastDeals: List<app.flash.scanner.Deal>, nearMisses: List<ScanOpportunity>,
        errors: List<String>, notes: List<String>,
        simRows: JSONArray, simOk: Int, forkRows: JSONArray, forkOk: Int
    ): String = buildString {
        appendLine("# Live scan proof (Flash v1.5.0 scanner, live endpoints)")
        appendLine()
        appendLine("- Window requested: $seconds s; actual: ${String.format(Locale.US, "%.1f", actualSeconds)} s" + if (stoppedEarly) " (stopped early after ${greens.size} unique green deals)" else "")
        appendLine("- Cycles: $cycleCount · avg ${String.format(Locale.US, "%.2f", avgMs / 1000.0)} s · median ${String.format(Locale.US, "%.2f", medianMs / 1000.0)} s · p95 ${String.format(Locale.US, "%.2f", p95Ms / 1000.0)} s")
        appendLine("- Quote time per route row: p50 ${quoteP50} ms · p95 ${quoteP95} ms")
        appendLine("- Quotes requested: $requested · failed: $failed (${String.format(Locale.US, "%.1f", failurePct)}%)")
        appendLine("- Source health issues by cycle: ${if (sourceIssues.isEmpty()) "none" else sourceIssues.entries.joinToString(", ") { "${it.key}: ${it.value} cycles" }}")
        appendLine("- Green pairs found (net > \\$0.00): ${greens.size}")
        if (bestEver != null) {
            appendLine("- Best deal ever: ${bestEver.chainId} ${bestEver.pairLabel} ${ScanSizes.format(bestEver.sizeUsd)} net ${ScanSizes.format(bestEver.netProfitUsd)} (${fmtBps(bestEver.netBps)} bps) via ${bestEver.routeLabel} (${bestEver.source})")
        }
        appendLine()
        appendLine("## Green deals found (net > \\$0), scanner + simulations + fork execution")
        if (greens.isEmpty()) {
            appendLine()
            appendLine("No green deal (net > \\$0) was found in this window. Nothing is fabricated; the near-miss table below lists the closest live deals.")
        } else {
            appendLine()
            appendLine("| Chain | Route | DEXes | Size | Expected net | eth_call sim | Fork receipt | Actual profit | Gas |")
            appendLine("|---|---|---|---|---|---|---|---|---|")
            for (i in 0 until forkRows.length()) {
                val f = forkRows.getJSONObject(i)
                val sim = (0 until simRows.length()).map { simRows.getJSONObject(it) }.firstOrNull {
                    it.optString("chain") == f.optString("chain") && it.optString("pair") == f.optString("pair") && it.optDouble("sizeUsd") == f.optDouble("sizeUsd") && it.optString("route") == f.optString("route")
                }
                val simText = if (sim == null) "not run" else if (sim.optBoolean("simOk")) "ok" else "reverted"
                val receiptText = when {
                    f.optBoolean("receiptStatusOk", false) -> "success"
                    f.isNull("receiptStatusOk") -> "not mined/started"
                    else -> "reverted"
                }
                val profit = if (f.isNull("actualProfitUsd")) "-" else ScanSizes.format(f.optDouble("actualProfitUsd"))
                appendLine("| ${f.optString("chain")} | ${f.optString("route")} | ${f.optString("dexes")} | ${ScanSizes.format(f.optDouble("sizeUsd"))} | ${ScanSizes.format(f.optDouble("scannerNetUsd"))} | $simText | $receiptText (block ${f.optLong("forkBlock")}) | $profit | ${f.optString("gasUsed")} (${ScanSizes.format(f.optDouble("gasPaidUsd"))}) |")
            }
            appendLine()
            appendLine("Fork execution summary: ${forkRows.length()} green deals executed on anvil forks pinned at their block; receipt success + positive profit: $forkOk / ${forkRows.length()}. eth_call success: $simOk / ${simRows.length()}.")
            for (i in 0 until forkRows.length()) {
                val f = forkRows.getJSONObject(i)
                if (f.optString("error").isNotBlank()) appendLine("- fork error ${f.optString("chain")}: ${f.optString("error").take(160)}")
            }
        }
        appendLine()
        appendLine("## Near-miss deals (top 10 by net, not green)")
        appendLine()
        appendLine("| Chain | Pair | Size | Route | DEXes | Net (\\$) | Net (bps) | Gross | Gas | Dust |")
        appendLine("|---|---|---|---|---|---|---|---|---|---|")
        if (nearMisses.isEmpty()) appendLine("| - | - | - | - | - | - | - | - | - | - |")
        nearMisses.forEach { o ->
            appendLine("| ${o.chainId} | ${o.pairLabel} | ${ScanSizes.format(o.sizeUsd)} | ${o.routeLabel} | ${o.legSourceIds.joinToString(" → ")} | ${fmt(o.netProfitUsd)} | ${fmtBps(o.netBps)} | ${fmt(o.grossDiffUsd)} | ${fmt(o.gasUsd)} | ${fmt(o.dustLossUsd)} |")
        }
        appendLine()
        appendLine("## Closest-to-green deals at the end of the window")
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
