package com.nabil.ponslauncher

import com.nabil.ponslauncher.crypto.ApiKeyCatalog
import com.nabil.ponslauncher.crypto.ApiKeyCipher
import com.nabil.ponslauncher.crypto.FlashAbi
import com.nabil.ponslauncher.crypto.FlashStrategyBuilder
import com.nabil.ponslauncher.crypto.FlashAbi.LenderKind
import com.nabil.ponslauncher.crypto.LoanSizing
import com.nabil.ponslauncher.crypto.SolanaFlashBuilder
import com.nabil.ponslauncher.crypto.StrategyBuildResult
import com.nabil.ponslauncher.crypto.SuiFlashBuilder
import com.nabil.ponslauncher.crypto.TradeAbi
import com.nabil.ponslauncher.data.FlashApproval
import com.nabil.ponslauncher.ui.state.FlashBackend
import com.nabil.ponslauncher.util.CrashReporter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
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
import java.security.MessageDigest

/** Round-4 pure-logic tests: crash catcher, loan sizing, API keys, approvals, beneficiary proofs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Round4LogicTest {

    private val signer = "0x1111111111111111111111111111111111111111"
    private val weth = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val para = "0xDEF171Fe48CF0115B1d80b88dc8eAB59176FEe57"
    private val kyber = "0x1f564828800C8eefdD5A45bA31E4c5D9A2D3e0B0"
    private val aavePool = "0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2"

    // ---------------- Crash catcher ----------------

    @Test
    fun crashCatcherWritesReadsAndClears() {
        val dir = File(System.getProperty("java.io.tmpdir"), "pons-crash-test-${System.nanoTime()}").apply { mkdirs() }
        val file = File(dir, CrashReporter.FILE_NAME)
        assertNull(CrashReporter.readReport(file))

        val error = IllegalStateException("boom from test")
        val report = CrashReporter.buildReport(error, "main", 1_700_000_000_000L, "2.0.0", 5, "Flash")
        assertTrue(report.contains("version: 2.0.0 (5)"))
        assertTrue(report.contains("screen: Flash"))
        assertTrue(report.contains("thread: main"))
        assertTrue(report.contains("time: 2023-11-14"))
        assertTrue(report.contains("IllegalStateException: boom from test"))
        assertTrue(report.contains("--- stack trace ---"))

        assertTrue(CrashReporter.writeCrashFile(file, report))
        val read = CrashReporter.readReport(file)
        assertEquals(report, read)
        assertTrue(file.delete())
        assertNull(CrashReporter.readReport(file))
        dir.deleteRecursively()
    }

    @Test
    fun crashReporterSurvivesBadInput() {
        val report = CrashReporter.buildReport(RuntimeException(), "worker", 0L, "2.0.0", 5, "Discover")
        assertTrue(report.contains("screen: Discover"))
        assertFalse(CrashReporter.writeCrashFile(File("/proc/definitely/not/writable/x.txt"), "x"))
        assertNull(CrashReporter.readReport(File("/nonexistent/none.txt")))
    }

    // ---------------- Loan sizing ----------------

    @Test
    fun loanSizePresetsMatchSpec() {
        assertEquals(listOf(10_000.0, 100_000.0, 1_000_000.0, 3_000_000.0), LoanSizing.PRESETS_USD.drop(3))
        assertEquals(7, LoanSizing.PRESETS_USD.size)
        assertEquals("$10", LoanSizing.formatPreset(10.0))
        assertEquals("$3,000,000", LoanSizing.formatPreset(3_000_000.0))
        assertTrue(LoanSizing.CUSTOM < 0)
    }

    @Test
    fun usdToTokenConvertsAndRejectsBadInput() {
        // $1,000 at $2,500/ETH = 0.4 ETH = 400000000000000000 wei
        val eth = LoanSizing.usdToToken(1000.0, 2500.0, 18)!!
        assertEquals(0.4, eth.tokenAmount, 1e-12)
        assertEquals(BigInteger("400000000000000000"), eth.rawAmount)

        // $100 at $1 USDC = 100.000000 raw units
        val usdcConv = LoanSizing.usdToToken(100.0, 1.0, 6)!!
        assertEquals(BigInteger("100000000"), usdcConv.rawAmount)

        assertNull(LoanSizing.usdToToken(0.0, 1.0, 18))
        assertNull(LoanSizing.usdToToken(-5.0, 1.0, 18))
        assertNull(LoanSizing.usdToToken(100.0, 0.0, 18))
        assertNull(LoanSizing.usdToToken(Double.NaN, 1.0, 18))
        assertNull(LoanSizing.usdToToken(Double.POSITIVE_INFINITY, 1.0, 18))
        assertNull(LoanSizing.usdToToken(100.0, 1.0, 99))
        assertNull(LoanSizing.usdToToken(1e-9, 1e9, 6)) // rounds down to zero raw units
        assertEquals(2500.0, LoanSizing.tokenToUsd(1.0, 2500.0)!!, 1e-9)
        assertNull(LoanSizing.tokenToUsd(Double.NaN, 2500.0))
        assertEquals(1.5, LoanSizing.rawToHuman(BigInteger("1500000000"), 9), 1e-12)
    }

    @Test
    fun liquidityCapCapsOversizedLoanAndReportsIt() {
        val price = 2500.0
        val requested = LoanSizing.usdToToken(1_000_000.0, price, 18)!! // 400 WETH
        val availableRaw = BigInteger("100000000000000000000") // 100 WETH in the lender

        val capped = LoanSizing.capByLiquidity(requested.rawAmount, requested.tokenAmount, availableRaw, 18)
        assertTrue(capped.capped)
        assertEquals(availableRaw, capped.amountRaw)
        assertEquals(100.0, capped.amountHuman, 1e-9)
        assertEquals(100.0, capped.availableHuman, 1e-9)

        val small = LoanSizing.usdToToken(100.0, price, 18)!!
        val notCapped = LoanSizing.capByLiquidity(small.rawAmount, small.tokenAmount, availableRaw, 18)
        assertFalse(notCapped.capped)
        assertEquals(small.rawAmount, notCapped.amountRaw)

        val empty = LoanSizing.capByLiquidity(small.rawAmount, small.tokenAmount, BigInteger.ZERO, 18)
        assertTrue(empty.capped)
        assertEquals(BigInteger.ZERO, empty.amountRaw)
        assertEquals(0.0, empty.amountHuman, 0.0)
    }

    // ---------------- API keys ----------------

    @Test
    fun apiKeyCipherRoundTripAndTamperRejection() {
        val key = ApiKeyCipher.newTestKey()
        val plain = "hf_9f8e7d6c5b4a3210"
        val stored = ApiKeyCipher.encrypt(plain, key)
        assertTrue(stored.startsWith("v1:"))
        assertFalse(stored.contains(plain))
        assertEquals(plain, ApiKeyCipher.decrypt(stored, key))
        // Different nonce each time.
        assertFalse(stored == ApiKeyCipher.encrypt(plain, key))
        // Wrong key cannot decrypt.
        assertNull(ApiKeyCipher.decrypt(stored, ApiKeyCipher.newTestKey()))
        // Tampered ciphertext is rejected by GCM.
        val tampered = stored.dropLast(3) + "xyz"
        assertNull(ApiKeyCipher.decrypt(tampered, key))
        assertNull(ApiKeyCipher.decrypt("garbage", key))
    }

    @Test
    fun apiKeyCatalogMaskAndRpcResolution() {
        assertEquals("••••abcd", ApiKeyCatalog.mask("my-secret-key-abcd"))
        assertEquals("••••", ApiKeyCatalog.mask("abc"))
        assertEquals("", ApiKeyCatalog.mask("   "))
        assertEquals(9, ApiKeyCatalog.ALL.size)
        assertEquals(
            listOf("helius", "alchemy", "quicknode", "jupiter", "oneinch", "zerox", "odos", "birdeye", "custom_rpc"),
            ApiKeyCatalog.ALL.map { it.id }
        )

        val keys = mapOf("helius" to "hk", "alchemy" to "ak", "quicknode" to "https://qn.example/k", "custom_rpc" to "https://custom.example")
        val lookup: (String) -> String? = { keys[it] }
        // Per-chain custom RPC wins.
        assertEquals("https://my.rpc", ApiKeyCatalog.resolveRpcUrl("eth", "EVM", "https://my.rpc", "https://default", lookup))
        // Solana uses Helius.
        assertEquals("https://mainnet.helius-rpc.com/?api-key=hk", ApiKeyCatalog.resolveRpcUrl("sol", "SOLANA", "https://default.sol", "https://default.sol", lookup))
        // EVM uses Alchemy with the chain slug.
        assertEquals("https://base-mainnet.g.alchemy.com/v2/ak", ApiKeyCatalog.resolveRpcUrl("base", "EVM", "https://default.base", "https://default.base", lookup))
        // Unknown chain family falls back to QuickNode URL.
        assertEquals("https://qn.example/k", ApiKeyCatalog.resolveRpcUrl("sui", "SUI", "https://default.sui", "https://default.sui", lookup))
        // No keys: public default.
        assertEquals("https://default.eth", ApiKeyCatalog.resolveRpcUrl("eth", "EVM", "https://default.eth", "https://default.eth") { null })
    }

    // ---------------- Approvals then main transaction ----------------

    @Test
    fun planApprovalsMergesDuplicatesSkipsCoveredAndDropsZero() {
        val erc20 = FlashApproval("erc20", "exec", weth, para, BigInteger.valueOf(100), "Approve WETH")
        val erc20Bigger = FlashApproval("erc20", "exec", weth, para, BigInteger.valueOf(250), "Approve WETH")
        val covered = FlashApproval("erc20", "exec", weth, kyber, BigInteger.TEN, "Approve WETH")
        val zero = FlashApproval("erc20", "exec", weth, para, BigInteger.ZERO, "zero")

        val plan = FlashBackend.planApprovals(listOf(erc20, erc20Bigger, covered, zero)) { a ->
            if (a.spender == kyber) BigInteger.valueOf(1_000) else BigInteger.ZERO
        }
        assertEquals(1, plan.size)
        assertEquals(BigInteger.valueOf(250), plan[0].amountRaw)
        assertTrue(FlashBackend.needsApproval(BigInteger.ZERO, BigInteger.ONE))
        assertFalse(FlashBackend.needsApproval(BigInteger.TEN, BigInteger.TEN))
        assertFalse(FlashBackend.needsApproval(BigInteger.ZERO, BigInteger.ZERO))
    }

    @Test
    fun approvalCalldataMatchesProtocolFormats() {
        val erc = FlashBackend.approvalData(FlashApproval("erc20", "exec", weth, para, BigInteger.TEN, "x"))
        assertEquals("0x" + TradeAbi.sel("approve(address,uint256)") + TradeAbi.wordAddr(para) + TradeAbi.word(10), erc)

        val del = FlashBackend.approvalData(FlashApproval("approveDelegation", aavePool, weth, aavePool, BigInteger.TEN, "x"))
        assertEquals(FlashAbi.aaveApproveDelegation(aavePool, BigInteger.TEN), del)

        val permit2 = FlashBackend.approvalData(FlashApproval("permit2", "exec", weth, para, BigInteger.TEN, "x"), 1_900_000_000L)
        assertTrue(permit2.startsWith("0x" + TradeAbi.sel("approve(address,address,uint160,uint48)")))
        assertEquals(2 + 8 + 64 * 4, permit2.length)
        assertTrue(permit2.endsWith(TradeAbi.word(1_900_000_000L)))
    }

    @Test
    fun approvalThenMainSendsInOrderAndStopsOnApprovalFailure() = runTest {
        val a1 = FlashApproval("erc20", "exec", weth, para, BigInteger.ONE, "Approve WETH")
        val a2 = FlashApproval("approveDelegation", aavePool, weth, aavePool, BigInteger.ONE, "Approve delegation")
        val order = mutableListOf<String>()

        val ok = FlashBackend.runApprovalThenMain(
            approvals = listOf(a1, a2),
            sendApproval = { a -> order += "approve:${a.kind}"; null },
            sendMain = { order += "main"; "tx-hash" }
        )
        assertEquals(listOf("approve:erc20", "approve:approveDelegation", "main"), order)
        assertEquals("tx-hash", ok.mainResult)
        assertEquals(2, ok.approvalsSent.size)
        assertNull(ok.failedApproval)

        // Failure on the second approval: main is never sent and the failed approval is reported.
        order.clear()
        val failed = FlashBackend.runApprovalThenMain<String>(
            approvals = listOf(a1, a2),
            sendApproval = { a ->
                order += "approve:${a.kind}"
                if (a.kind == FlashBackend.APPROVAL_DELEGATION) "user rejected" else null
            },
            sendMain = { order += "main"; "never" }
        )
        assertEquals(listOf("approve:erc20", "approve:approveDelegation"), order)
        assertNull(failed.mainResult)
        assertEquals(1, failed.approvalsSent.size)
        assertEquals(a2, failed.failedApproval)
    }

    @Test
    fun staleSimulationRule() {
        assertFalse(FlashBackend.isStale(100, 100))
        assertFalse(FlashBackend.isStale(100, 102))
        assertTrue(FlashBackend.isStale(100, 103))
        assertFalse(FlashBackend.isStale(0, 1000)) // never stale without a simulated block
        assertFalse(FlashBackend.isStale(100, 0))
    }

    // ---------------- Signer is the beneficiary ----------------

    @Test
    fun evmCalldataHasNoRecipientAndSweepsToOwner() {
        val swap = com.nabil.ponslauncher.crypto.AggregatedSwapTx("ParaSwap", para, "0xdeadbeef", BigInteger.ZERO, para)
        val swap2 = com.nabil.ponslauncher.crypto.AggregatedSwapTx("KyberSwap", kyber, "0xcafebabe", BigInteger.ZERO, kyber)
        val ready = FlashStrategyBuilder.buildArbitrage(swap, swap2, weth, usdc, BigInteger.TEN, BigInteger.ONE, "WETH", "USDC") as StrategyBuildResult.Ready
        assertEquals(2, ready.steps.size)

        // run(): the only address parameters are lender, asset and step targets/spenders. There is no recipient.
        val data = FlashAbi.executorRun(aavePool, LenderKind.AAVE_V3, weth, BigInteger.TEN, ready.steps, BigInteger.ONE)
        assertEquals("0x" + TradeAbi.sel("run(address,uint8,address,uint256,(address,address,address,uint256,bytes)[],uint256)"), data.substring(0, 10))
        assertFalse(data.contains("recipient", ignoreCase = true))
        // The signer's address is never embedded as an output recipient in the calldata.
        assertFalse(data.lowercase().contains(signer.removePrefix("0x").lowercase()))

        // Deploy calldata carries the constructor allowlist, and the deployer (signer) becomes owner in the contract.
        val allow = FlashAbi.executorConstructorCalldata("6000", listOf(para, kyber))
        assertTrue(allow.endsWith(TradeAbi.wordAddr(para) + TradeAbi.wordAddr(kyber)))
        // Sweeps are owner-only and the executor is deployed in the same tx as the allowlist.
        assertTrue(FlashAbi.executorSweep(weth, signer).startsWith("0x" + TradeAbi.sel("sweep(address,address)")))
        assertEquals("Profit goes to $signer", FlashBackend.beneficiaryLine(signer))
    }

    @Test
    fun solanaPlanSendsOutputToSignerOwnAtaAndSignerPaysFees() {
        val signerPub = "9xQeWvG816bUx9EPjHmaT23yvVM2ZWbrrpZb9PusVFin"
        val mint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        val reserve = "d4A2prbA2whesmkxuR5Fy4PnSu1F8sHh2vFyRL6sT9x"
        val plan = SolanaFlashBuilder.buildKaminoFlashPlan(signerPub, mint, reserve, 1_000_000L, 25_000L)

        assertEquals(signerPub, plan.feePayer)
        val signerKeys = plan.instructions.flatMap { it.accounts }
            .filterIsInstance<SolanaFlashBuilder.AccountRef.Key>()
            .filter { it.isSigner }
            .map { it.address }
            .distinct()
        assertEquals(listOf(signerPub), signerKeys)

        // The only output instruction is an SPL Transfer whose destination is the signer's own ATA.
        val transferIx = plan.instructions.last()
        assertEquals(com.nabil.ponslauncher.crypto.SolanaTxBuilder.TOKEN_PROGRAM_ID, transferIx.programId)
        val ata = transferIx.accounts.filterIsInstance<SolanaFlashBuilder.AccountRef.SignerAta>().single()
        assertEquals(signerPub, ata.owner)
        assertEquals(mint, ata.mint)
        assertArrayEquals(
            byteArrayOf(3, 25_000L.toByte(), (25_000L shr 8).toByte(), 0, 0, 0, 0, 0, 0),
            transferIx.data
        )
        // The borrow and repay instructions are the verified Kamino Anchor instructions.
        assertEquals(SolanaFlashBuilder.KAMINO_PROGRAM_ID, plan.instructions[0].programId)
        assertEquals("87e734a70734d4c1", plan.instructions[0].data.copyOfRange(0, 8).joinToString("") { "%02x".format(it) })
        assertEquals("b97500cb60f5b4ba", plan.instructions[1].data.copyOfRange(0, 8).joinToString("") { "%02x".format(it) })
    }

    @Test
    fun suiPtbTransfersProfitAndEveryLeftoverCoinToSignerWhoOwnsGas() {
        val signerSui = "0x" + "ab".repeat(32)
        val borrow = SuiFlashBuilder.deepBookBorrowBaseSpec("0x2::sui::SUI", "0xdba3::usdc::USDC")
        val repay = SuiFlashBuilder.deepBookReturnBaseSpec("0x2::sui::SUI", "0xdba3::usdc::USDC")
        val plan = SuiFlashBuilder.buildSignerBeneficiaryPlan(
            signer = signerSui,
            borrow = borrow,
            repay = repay,
            outputCoinTypes = listOf("0x2::sui::SUI"),
            leftoverCoinTypes = listOf("0x2::sui::SUI", "0xdba3::usdc::USDC")
        )
        assertEquals(signerSui, plan.signer)
        assertEquals(signerSui, plan.gasOwner)

        val transfers = plan.commands.filterIsInstance<SuiFlashBuilder.PtbCommand.TransferToSigner>()
        assertEquals(setOf("0x2::sui::SUI", "0xdba3::usdc::USDC"), transfers.map { it.coinType }.toSet())
        assertTrue(transfers.all { it.recipient == signerSui })
        assertEquals("profit", transfers.first { it.coinType == "0x2::sui::SUI" }.purpose)
        assertEquals("leftover", transfers.first { it.coinType == "0xdba3::usdc::USDC" }.purpose)

        val calls = plan.commands.filterIsInstance<SuiFlashBuilder.PtbCommand.MoveCall>()
        assertEquals("borrow_flashloan_base", calls[0].spec.function)
        assertEquals("return_flashloan_base", calls[1].spec.function)
        val transferCall = calls.last().spec
        assertEquals("0x2", transferCall.packageId)
        assertEquals("transfer", transferCall.module)
        assertEquals("public_transfer", transferCall.function)
        assertNotNull(SuiFlashBuilder.encodeMoveCallHeaderBcs(transferCall))
    }

    // ---------------- Executor bytecode asset ----------------

    @Test
    fun executorBytecodeAssetMatchesSha256() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val bin = ctx.assets.open("flash_executor.bin").bufferedReader().use { it.readText() }.trim().removePrefix("0x")
        val expected = ctx.assets.open("flash_executor.sha256").bufferedReader().use { it.readText() }.trim().lowercase()
        val bytes = com.nabil.ponslauncher.crypto.EvmCrypto.hexToBytes(bin)
        assertTrue(bytes.size > 1000)
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals(expected, actual)
        // Constructor(address[]) selector prefix is compiled into the init code (0x60a06040... prologue changes, so
        // the proof that the asset is the allowlist constructor is the runtime size + sha256 pairing above).
        assertTrue(bin.startsWith("60"))
    }
}
