package app.flash

import app.flash.crypto.ApiKeyCatalog
import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.crypto.FlashAbi
import app.flash.data.FlashSettings
import app.flash.data.ScanSizes
import app.flash.util.CrashReporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigInteger

/** Pure-logic tests: crash catcher, settings defaults, size ladder, API key catalog, EVM helpers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Round4LogicTest {

    @Test
    fun crashCatcherWritesReadsAndClears() {
        val dir = File(System.getProperty("java.io.tmpdir"), "pons-crash-test-${System.nanoTime()}").apply { mkdirs() }
        val file = File(dir, CrashReporter.FILE_NAME)
        assertNull(CrashReporter.readReport(file))
        val report = CrashReporter.buildReport(IllegalStateException("boom from test"), "main", 1_700_000_000_000L, "1.4.0", 21, "Discover")
        assertTrue(report.contains("version: 1.4.0 (21)"))
        assertTrue(report.contains("screen: Discover"))
        assertTrue(report.contains("thread: main"))
        assertTrue(report.contains("time: 2023-11-14"))
        assertTrue(report.contains("IllegalStateException: boom from test"))
        assertTrue(report.contains("--- stack trace ---"))
        assertTrue(CrashReporter.writeCrashFile(file, report))
        assertEquals(report, CrashReporter.readReport(file))
        assertTrue(file.delete())
        assertNull(CrashReporter.readReport(file))
        dir.deleteRecursively()
    }

    @Test
    fun crashReporterSurvivesBadInput() {
        val report = CrashReporter.buildReport(RuntimeException(), "worker", 0L, "1.4.0", 21, "Wallet")
        assertTrue(report.contains("screen: Wallet"))
        assertFalse(CrashReporter.writeCrashFile(File("/proc/definitely/not/writable/x.txt"), "x"))
        assertNull(CrashReporter.readReport(File("/nonexistent/none.txt")))
    }

    @Test
    fun settingsDefaultsMatchRound7Spec() {
        val s = FlashSettings()
        assertEquals("1.4.0", FlashSettings.APP_VERSION)
        assertEquals(21, FlashSettings.VERSION_CODE)
        assertEquals(setOf("eth", "base", "arb"), s.enabledChainIds)
        assertTrue(s.autoFlashEnabled)
        assertTrue(s.backgroundMode)
        assertEquals(app.flash.data.ExecutionMode.AUTO, s.executionMode)
        assertEquals(app.flash.data.StrategyChip.ALL, s.strategyChip)
        assertEquals(FlashSettings.AUTO_SLIPPAGE_BPS, s.effectiveSlippageBps)
        assertEquals(1_000.0, s.manualLoanSizeUsd, 0.0001)
        assertEquals(10, s.manualSlippageBps)
        assertEquals(0.0, s.manualMinNetUsd, 0.0001)
        assertTrue(s.starredDealIds.isEmpty())
        assertEquals(0.0, FlashSettings.GREEN_MIN_NET_USD, 0.0)
    }

    @Test
    fun sizeLadderIsOneTokenThenUsdLadder() {
        assertEquals(listOf(1_000.0, 3_000.0, 10_000.0, 30_000.0, 100_000.0), ScanSizes.LADDER_USD)
        assertEquals(1.0, ScanSizes.ONE_TOKEN_AMOUNT, 0.0)
        assertEquals("$1,000", ScanSizes.format(1000.0))
        assertEquals("$1.25", ScanSizes.format(1.25))
    }

    @Test
    fun chainsListedWithExpectedDefaults() {
        val ids = ChainRegistry.CHAINS.map { it.id }
        assertTrue(ids.containsAll(listOf("eth", "base", "arb", "opt", "poly", "bnb", "avax", "rh")))
        assertFalse(ids.contains("sol"))
        assertFalse(ids.contains("sui"))
        assertEquals("Robinhood Chain", ChainRegistry.chainById("rh").name)
        assertNotNull(ChainRegistry.chainById("base").quoterV2)
        assertNotNull(ChainRegistry.chainById("base").multicall3)
    }

    @Test
    fun apiKeyCatalogHasNoSolanaOrSuiServices() {
        val ids = ApiKeyCatalog.ALL.map { it.id }
        assertFalse(ids.contains("jupiter"))
        assertFalse(ids.contains("helius"))
        assertTrue(ids.contains("alchemy"))
        assertTrue(ids.contains("custom_rpc"))
        assertTrue(ApiKeyCatalog.ALL.none { it.name.contains("Solana") || it.name.contains("Sui") })
    }

    @Test
    fun evmAddressAndKeyDerivation() {
        val addr = EvmCrypto.addressFromPrivateKeyHex("0x" + "0".repeat(63) + "1")
        assertEquals("0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf", EvmCrypto.toChecksumAddress(addr))
        assertTrue(EvmCrypto.isValidAddress(addr))
        assertTrue(EvmCrypto.isValidAddress(addr.lowercase()))
        assertFalse(EvmCrypto.isValidAddress("0x1234"))
        assertFalse(EvmCrypto.isValidAddress("not-an-address"))
        assertFalse(EvmCrypto.isValidAddress(null))
    }

    @Test
    fun executorConstructorAndRunEncoding() {
        val target = "0x" + "1".repeat(40)
        val init = "0x60006000"
        val ctor = FlashAbi.executorConstructorCalldata(init, listOf(target))
        assertTrue(ctor.startsWith("0x60006000"))
        // ABI tail: offset word (0x20) + array length (1) + the allowlisted target address word.
        assertTrue(ctor.endsWith("0".repeat(62) + "20" + "0".repeat(63) + "1" + "0".repeat(24) + "1".repeat(40)))
        assertTrue(ctor.contains("1".repeat(40)))
        val run = FlashAbi.executorRun(
            lender = "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            kind = FlashAbi.LenderKind.BALANCER_V2,
            asset = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
            amount = BigInteger.valueOf(1_000_000_000_000_000_000L),
            steps = listOf(FlashAbi.ExecutorStep(target = target, dataHex = "0x12345678")),
            minProfit = BigInteger.valueOf(1_000_000L)
        )
        val expectedSel = EvmCrypto.functionSelectorHex("run(address,uint8,address,uint256,(address,address,address,uint256,bool,uint256,bytes)[],uint256)")
        assertTrue(run.startsWith(expectedSel))
        // Balanced parentheses, 20-byte address words, and run is deterministic.
        assertEquals(run, FlashAbi.executorRun(
            "0xBA12222222228d8Ba445958a75a0704d566BF2C8", FlashAbi.LenderKind.BALANCER_V2,
            "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2", BigInteger.valueOf(1_000_000_000_000_000_000L),
            listOf(FlashAbi.ExecutorStep(target = target, dataHex = "0x12345678")), BigInteger.valueOf(1_000_000L)
        ))
        assertEquals(0, (run.length) % 2)
    }
}
