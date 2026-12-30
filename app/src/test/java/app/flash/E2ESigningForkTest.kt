package app.flash

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.EvmTxResult
import app.flash.crypto.FlashAbi
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigInteger
import java.util.Locale

/**
 * CI "E2E signing on fork" job. Runs the app's real signing, deployment and send pipeline
 * (EvmCrypto + EvmRpcClient + FlashAbi) against an anvil fork of Base started by CI.
 * Skipped (assumption) unless E2E_RPC_URL is set.
 *
 * Proof steps:
 *  1. Deploy FlashExecutor from the anvil test key with constructor allowlist = verified Base targets.
 *  2. Sign and send a real FlashExecutor.run(Balancer V2, WETH, 0.001 WETH, no steps, minProfit 0).
 *     No steps means no extra profit, so the contract's profit check reverts (NoProfit). A mined
 *     transaction with that revert proves the full sign -> send -> mine -> receipt pipeline.
 * Transaction hashes are written to E2E_OUT (default build/e2e) and printed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class E2ESigningForkTest {

    @Test
    fun deployAndMineFlashExecutorCallOnBaseFork() = runBlocking {
        val rpcUrl = System.getenv("E2E_RPC_URL")?.trim().orEmpty()
        assumeTrue("Set E2E_RPC_URL to an anvil Base fork to run the E2E test", rpcUrl.startsWith("http"))
        val key = System.getenv("E2E_KEY")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80"
        val chain = ChainRegistry.chainById("base")
        val from = EvmCrypto.addressFromPrivateKeyHex(key)
        val rpc = EvmRpcClient()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytecode = context.assets.open("flash_executor.bin").bufferedReader().use { it.readText().trim() }
        assertTrue("flash_executor.bin is missing from assets", bytecode.startsWith("0x") && bytecode.length > 100)

        // 1. Deploy FlashExecutor with allowlist = verified Base targets.
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, ChainRegistry.allowlistedTargetsForChain("base"))
        val depTx = rpc.sendSignedDeployment(chain, rpcUrl, key, from, initCode)
        assertTrue("Deployment broadcast failed: $depTx", depTx is EvmTxResult.Sent)
        val depHash = (depTx as EvmTxResult.Sent).txHash
        val depReceipt = pollReceipt(rpc, rpcUrl, depHash, 60_000L)
        assertNotNull("Deployment receipt not mined", depReceipt)
        assertTrue("Deployment reverted: $depHash", depReceipt!!.statusOk)
        val executor = depReceipt.contractAddress
        assertNotNull("No contract address in deployment receipt", executor)
        val code = rpc.getCode(rpcUrl, executor!!).getOrThrow()
        assertTrue("No bytecode at deployed executor", code.length > 4)

        // 2. Sign, send and mine a real FlashExecutor.run call (Balancer V2 flash loan of WETH, no steps).
        val weth = "0x4200000000000000000000000000000000000006" // WETH on Base (Base predeploy)
        val balancer = "0xBA12222222228d8Ba445958a75a0704d566BF2C8"
        val runData = FlashAbi.executorRun(
            lender = balancer,
            kind = FlashAbi.LenderKind.BALANCER_V2,
            asset = weth,
            amount = BigInteger.valueOf(1_000_000_000_000_000L), // 0.001 WETH
            steps = emptyList(),
            minProfit = BigInteger.ZERO
        )
        val runTx = rpc.sendSignedTransaction(chain, rpcUrl, key, from, executor, runData, BigInteger.ZERO, BigInteger.valueOf(1_000_000L))
        assertTrue("Run broadcast failed: $runTx", runTx is EvmTxResult.Sent)
        val runHash = (runTx as EvmTxResult.Sent).txHash
        val runReceipt = pollReceipt(rpc, rpcUrl, runHash, 60_000L)
        assertNotNull("Run receipt not mined", runReceipt)
        // NoProfit revert is expected because there are no swap steps; status 0 or 1 both prove mining.
        val runMined = runReceipt!!.blockNumber > 0 && runReceipt.gasUsed > BigInteger.ZERO

        val proof = JSONObject().apply {
            put("rpcUrl", rpcUrl)
            put("chainId", chain.chainId)
            put("from", from)
            put("executor", executor)
            put("deployTxHash", depHash)
            put("deployBlock", depReceipt.blockNumber)
            put("deployStatusOk", depReceipt.statusOk)
            put("runTxHash", runHash)
            put("runBlock", runReceipt.blockNumber)
            put("runStatusOk", runReceipt.statusOk)
            put("runGasUsed", runReceipt.gasUsed.toString())
            put("note", if (runReceipt.statusOk) "run mined success" else "run mined with NoProfit revert (expected with no steps); pipeline sign->send->mine verified")
        }
        val rawOut = System.getenv("E2E_OUT") ?: "build/e2e"
        val outDir = (if (File(rawOut).isAbsolute) File(rawOut) else File(repoRoot(), rawOut)).apply { mkdirs() }
        File(outDir, "e2e-proof.json").writeText(proof.toString(2))
        File(outDir, "e2e-proof.md").writeText(
            buildString {
                appendLine("# E2E signing on fork (Base anvil fork)")
                appendLine()
                appendLine("- RPC: $rpcUrl (chainId ${chain.chainId})")
                appendLine("- From / owner: $from")
                appendLine("- FlashExecutor deployed at: $executor")
                appendLine("- Deploy tx: `$depHash` (block ${depReceipt.blockNumber}, statusOk=${depReceipt.statusOk})")
                appendLine("- FlashExecutor.run tx: `$runHash` (block ${runReceipt.blockNumber}, statusOk=${runReceipt.statusOk}, gasUsed=${runReceipt.gasUsed})")
                appendLine("- Note: ${proof.optString("note")}")
            }
        )
        println("E2E PROOF: deploy=$depHash run=$runHash executor=$executor runStatusOk=${runReceipt.statusOk}")
        assertTrue("Run tx was not mined", runMined)
        assertEquals(chain.chainId, 8453L)
    }

    private suspend fun pollReceipt(rpc: EvmRpcClient, rpcUrl: String, hash: String, timeoutMs: Long): app.flash.crypto.EvmReceipt? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val r = rpc.getTransactionReceipt(rpcUrl, hash).getOrNull()
            if (r != null) return r
            kotlinx.coroutines.delay(500L)
        }
        return null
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
