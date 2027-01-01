package app.flash

import app.flash.crypto.ChainRegistry
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.scanner.FlashScanner
import app.flash.scanner.ScanRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * E (Round 8): 30-minute soak test. Runs the real scanner nonstop against live endpoints and
 * asserts no gap above 15 s between completed cycles, no crash, and flat memory. Skipped unless
 * LIVE_SOAK=1. Writes soak-proof.json / soak-proof.md.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SoakScanTest {

    @Test
    fun thirtyMinuteNonstopScanSoak() = runBlocking {
        assumeTrue("Set LIVE_SOAK=1 to run the soak test", System.getenv("LIVE_SOAK") == "1")
        val seconds = System.getenv("SOAK_SECONDS")?.toLongOrNull()?.coerceIn(30L, 3600L) ?: 1800L
        val settings = FlashSettings()
        val request = ScanRequest(
            enabledChainIds = settings.enabledChainIds,
            strategies = FlashStrategy.entries.toSet(),
            rpcUrls = settings.enabledChainIds.associateWith { id -> settings.rpcUrlFor(ChainRegistry.chainById(id)) }
        )
        val scanner = FlashScanner()
        val start = System.currentTimeMillis()
        val end = start + seconds * 1000L
        val completionTimes = mutableListOf<Long>()
        val durations = mutableListOf<Long>()
        val cycleGaps = mutableListOf<Long>()
        var crashes = 0
        var lastCompleted: Long? = null
        val memSamples = mutableListOf<Long>()
        val runtime = Runtime.getRuntime()
        fun usedMb(): Long = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        var cycles = 0
        var greens = 0
        while (System.currentTimeMillis() < end) {
            val t0 = System.currentTimeMillis()
            val deals = runCatching { scanner.scan(request).toList() }.getOrElse { err ->
                crashes++
                println("SOAK cycle=${cycles + 1} crashed: ${err.message}")
                emptyList()
            }
            cycles++
            greens += deals.count { it.isGreen }
            deals.filter { it.isGreen }.forEach { d -> println("SOAK GREEN id=${d.id} chain=${d.chainName} pair=${d.pairLabel} size=${d.best.sizeUsd} route=${d.best.routeLabel} legs=${d.best.legSourceIds} net=${d.best.netProfitUsd} netBps=${d.best.netBps}") }
            val done = System.currentTimeMillis()
            completionTimes += done
            durations += done - t0
            lastCompleted?.let { cycleGaps += done - it }
            lastCompleted = done
            if (cycles % 5 == 0) memSamples += usedMb()
            val duration = done - t0
            println("SOAK cycle=$cycles durationMs=$duration deals=${deals.size} greens=${deals.count { it.isGreen }} usedMb=${usedMb()} completed=${completionTimes.size}")
            val gap = 2_000L - duration
            if (gap > 0 && System.currentTimeMillis() + gap < end) delay(gap)
        }
        val actualSeconds = (System.currentTimeMillis() - start) / 1000.0
        val maxGap = cycleGaps.maxOrNull() ?: 0L
        val avgGap = if (cycleGaps.isEmpty()) 0.0 else cycleGaps.sum().toDouble() / cycleGaps.size
        val sortedDur = durations.sorted()
        fun pct(p: Double): Long = if (sortedDur.isEmpty()) 0L else sortedDur[((sortedDur.size - 1) * p).toInt().coerceIn(0, sortedDur.size - 1)]
        val cyclesPerMin = if (actualSeconds > 0) cycles / (actualSeconds / 60.0) else 0.0
        val memStart = memSamples.firstOrNull() ?: usedMb()
        val memEnd = memSamples.lastOrNull() ?: usedMb()
        val memGrowthMb = memEnd - memStart

        val proof = JSONObject().apply {
            put("secondsRequested", seconds)
            put("secondsActual", actualSeconds)
            put("cycles", cycles)
            put("cyclesPerMinute", cyclesPerMin)
            put("greensSeen", greens)
            put("crashes", crashes)
            put("maxGapBetweenCompletedCyclesMs", maxGap)
            put("avgGapBetweenCompletedCyclesMs", avgGap)
            put("avgCycleMs", if (durations.isEmpty()) 0.0 else durations.sum().toDouble() / durations.size)
            put("p50CycleMs", pct(0.5))
            put("p95CycleMs", pct(0.95))
            put("memoryUsedStartMb", memStart)
            put("memoryUsedEndMb", memEnd)
            put("memoryGrowthMb", memGrowthMb)
            put("gapViolationsAbove15s", cycleGaps.count { it > 15_000L })
            put("completionTimesMs", JSONArray(cycleGaps.map { it }))
        }
        val rawOut = System.getenv("SOAK_OUT") ?: "soak-proof"
        val outDir = (if (File(rawOut).isAbsolute) File(rawOut) else File(repoRoot(), rawOut)).apply { mkdirs() }
        File(outDir, "soak-proof.json").writeText(proof.toString(2))
        File(outDir, "soak-proof.md").writeText(
            buildString {
                appendLine("# Soak test (v1.5.0 scanner, live endpoints, nonstop)")
                appendLine()
                appendLine("- Window: ${String.format(Locale.US, "%.1f", actualSeconds)} s requested ${seconds} s")
                appendLine("- Cycles: $cycles · ${String.format(Locale.US, "%.2f", cyclesPerMin)} cycles/min · crashes: $crashes")
                appendLine("- Cycle duration: avg ${String.format(Locale.US, "%.0f", if (durations.isEmpty()) 0.0 else durations.sum().toDouble() / durations.size)} ms · p50 ${pct(0.5)} ms · p95 ${pct(0.95)} ms")
                appendLine("- Gap between completed cycles: avg ${String.format(Locale.US, "%.0f", avgGap)} ms · max $maxGap ms · violations > 15 s: ${cycleGaps.count { it > 15_000L }}")
                appendLine("- Memory used: start ${memStart} MB · end ${memEnd} MB · growth ${memGrowthMb} MB")
                appendLine("- Greens seen during soak: $greens")
                appendLine()
                appendLine("Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).")
            }
        )
        println("SOAK PROOF: cycles=$cycles maxGapMs=$maxGap crashes=$crashes memGrowthMb=$memGrowthMb cyclesPerMin=$cyclesPerMin")

        assertTrue("Scanner crashed $crashes time(s) during soak", crashes == 0)
        assertTrue("Gap between completed cycles was ${maxGap} ms (> 15000 ms)", maxGap <= 15_000L)
        assertTrue("Memory grew by ${memGrowthMb} MB (not flat)", memGrowthMb <= 64L)
        assertTrue("No cycles completed", cycles > 0)
    }

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        return File("").absoluteFile
    }
}
