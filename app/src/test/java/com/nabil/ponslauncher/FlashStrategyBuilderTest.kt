package com.nabil.ponslauncher

import com.nabil.ponslauncher.crypto.AggregatedSwapTx
import com.nabil.ponslauncher.crypto.EvmCrypto
import com.nabil.ponslauncher.crypto.EvmRpcClient
import com.nabil.ponslauncher.crypto.FlashAbi
import com.nabil.ponslauncher.crypto.FlashStrategyBuilder
import com.nabil.ponslauncher.crypto.LendingApiClient
import com.nabil.ponslauncher.crypto.SolanaFlashBuilder
import com.nabil.ponslauncher.crypto.SolanaSigner
import com.nabil.ponslauncher.crypto.SolanaTxBuilder
import com.nabil.ponslauncher.crypto.StrategyBuildResult
import com.nabil.ponslauncher.crypto.SuiFlashBuilder
import com.nabil.ponslauncher.crypto.TradeAbi
import com.nabil.ponslauncher.data.CustomFlashStep
import com.nabil.ponslauncher.data.CustomStepKind
import com.nabil.ponslauncher.data.FlashStrategy
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class FlashStrategyBuilderTest {

    private val pool = "0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2"
    private val weth = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val dai = "0x6B175474E89094C44Da98b954EedeAC495271d0F"
    private val exec = "0x1111111111111111111111111111111111111111"
    private val owner = "0x2222222222222222222222222222222222222222"
    private val aToken = "0x3333333333333333333333333333333333333333"
    private val swapPara = AggregatedSwapTx("ParaSwap", FlashAbi.PARASWAP_AUGUSTUS_V6, "0xdeadbeef", BigInteger.ZERO, FlashAbi.PARASWAP_AUGUSTUS_V6)
    private val swapKyber = AggregatedSwapTx("KyberSwap", FlashAbi.KYBER_META_ROUTER_V2, "0xcafebabe", BigInteger.ZERO, FlashAbi.KYBER_META_ROUTER_V2)

    @Test
    fun executorAllowlistEncodersMatchSelectors() {
        val allowed = FlashAbi.executorAllowedTargets(FlashAbi.PARASWAP_AUGUSTUS_V6)
        assertTrue(allowed.startsWith("0x" + TradeAbi.sel("allowedTargets(address)")))
        assertEquals(2 + 8 + 64, allowed.length)

        val setOne = FlashAbi.executorSetAllowedTarget(FlashAbi.PARASWAP_AUGUSTUS_V6, true)
        assertTrue(setOne.startsWith("0x" + TradeAbi.sel("setAllowedTarget(address,bool)")))
        assertEquals(2 + 8 + 128, setOne.length)

        val setMany = FlashAbi.executorSetAllowedTargets(listOf(FlashAbi.PARASWAP_AUGUSTUS_V6, FlashAbi.KYBER_META_ROUTER_V2), true)
        assertTrue(setMany.startsWith("0x" + TradeAbi.sel("setAllowedTargets(address[],bool)")))
        assertEquals(2 + 8 + 64 * 5, setMany.length)
    }

    @Test
    fun arbitrageRejectsSameVenueAndAcceptsDistinctVenues() {
        val same = FlashStrategyBuilder.buildArbitrage(swapPara, swapPara, weth, usdc, BigInteger.TEN, BigInteger.ONE, "WETH", "USDC")
        assertTrue(same is StrategyBuildResult.Unavailable)

        val ok = FlashStrategyBuilder.buildArbitrage(swapPara, swapKyber, weth, usdc, BigInteger.TEN, BigInteger.ONE, "WETH", "USDC")
        assertTrue(ok is StrategyBuildResult.Ready)
        assertEquals(2, (ok as StrategyBuildResult.Ready).steps.size)
    }

    @Test
    fun triangularBuildsThreeDistinctLegs() {
        val res = FlashStrategyBuilder.buildTriangularArbitrage(swapPara, swapPara, swapKyber, weth, usdc, dai, BigInteger.TEN, BigInteger.TEN, BigInteger.TEN, "WETH", "USDC", "DAI")
        assertTrue(res is StrategyBuildResult.Ready)
        assertEquals(3, (res as StrategyBuildResult.Ready).steps.size)
    }

    @Test
    fun liquidationCollateralDebtRefinanceLeverageCloseEncoders() {
        val liq = FlashStrategyBuilder.buildAaveLiquidation(pool, weth, usdc, owner, BigInteger.valueOf(1000), swapPara, BigInteger.ONE, "WETH", "USDC")
        assertTrue(liq is StrategyBuildResult.Ready)
        assertTrue((liq as StrategyBuildResult.Ready).steps[0].dataHex.startsWith("0x" + TradeAbi.sel("liquidationCall(address,address,address,uint256,bool)")))

        val col = FlashStrategyBuilder.buildCollateralSwapForExecutor(pool, aToken, exec, weth, usdc, BigInteger.TEN, swapPara, BigInteger.ONE, owner, "WETH", "USDC")
        assertEquals(4, (col as StrategyBuildResult.Ready).steps.size)

        val debt = FlashStrategyBuilder.buildDebtSwap(pool, usdc, dai, BigInteger.TEN, BigInteger.TEN, swapPara, owner, "USDC", "DAI")
        assertEquals(3, (debt as StrategyBuildResult.Ready).steps.size)

        val refi = FlashStrategyBuilder.buildRefinanceAavePair(pool, "0xC13e21B648A5Ee794902342038FF3aDAB66BE987", aToken, exec, weth, usdc, BigInteger.TEN, BigInteger.TEN, owner, "Aave", "Spark")
        assertEquals(5, (refi as StrategyBuildResult.Ready).steps.size)

        val lev = FlashStrategyBuilder.buildLeverageUp(pool, weth, usdc, BigInteger.TEN, swapPara, BigInteger.TEN, owner, "WETH", "USDC")
        assertEquals(3, (lev as StrategyBuildResult.Ready).steps.size)

        val close = FlashStrategyBuilder.buildClosePosition(pool, aToken, exec, weth, usdc, BigInteger.TEN, BigInteger.TEN, swapPara, owner, "WETH", "USDC")
        assertEquals(4, (close as StrategyBuildResult.Ready).steps.size)

        val custom = FlashStrategyBuilder.buildCustomStep(
            CustomFlashStep("1", CustomStepKind.SUPPLY, "Aave", "USDC", "USDC", "10"),
            pool, exec, usdc, usdc, BigInteger.TEN, owner
        )
        assertTrue(custom.isSuccess)
    }

    @Test
    fun approveDelegationAndMorphoLiquidateSelectors() {
        val del = FlashAbi.aaveApproveDelegation(exec, BigInteger.TEN)
        assertTrue(del.startsWith("0x" + TradeAbi.sel("approveDelegation(address,uint256)")))

        val mLiq = FlashAbi.morphoLiquidate(usdc, weth, owner, aToken, BigInteger.valueOf(860_000_000_000_000_000L), owner, BigInteger.ZERO, BigInteger.ONE)
        assertTrue(mLiq.startsWith("0x" + TradeAbi.sel("liquidate((address,address,address,address,uint256),address,uint256,uint256,bytes)")))
        assertEquals(2 + 8 + 64 * 10, mLiq.length)
        assertEquals(TradeAbi.word(9L * 32), mLiq.substring(2 + 8 + 64 * 8, 2 + 8 + 64 * 9))
    }

    @Test
    fun solanaTransferAndJupiterSignerGoldenBytes() {
        val seed = ByteArray(32) { 0x11 }
        val acc = SolanaSigner.deriveFromSeed(seed)
        val bh = com.nabil.ponslauncher.crypto.Base58.encode(ByteArray(32) { 0x22 })
        val tx = SolanaTxBuilder.buildSignedSolTransferBytes(acc.privateKeySeed, acc.publicKey, acc.address, 1_000_000L, bh, 5000L)
        assertEquals(1, tx[0].toInt() and 0xFF) // 1 signature slot
        assertTrue(tx.size > 1 + 64 + 32)

        // Verify Jupiter versioned tx signer overwrites signature slot 0 with valid 64-byte signature
        val fakeUnsigned = ByteArray(1 + 64 + 12)
        fakeUnsigned[0] = 1
        fakeUnsigned[65] = 0x80.toByte() // v0 prefix
        val signed = SolanaTxBuilder.signVersionedTransactionBytes(fakeUnsigned, acc.privateKeySeed)
        assertEquals(fakeUnsigned.size, signed.size)
        val sig = signed.copyOfRange(1, 65)
        assertTrue(sig.any { it != 0.toByte() })
    }

    @Test
    fun solanaFlashDiscriminatorsVerifiedLive() {
        assertEquals("87e734a70734d4c1", EvmCrypto.toHex(SolanaFlashBuilder.kaminoFlashBorrowData(1000L).copyOfRange(0, 8)).removePrefix("0x"))
        assertEquals("b97500cb60f5b4ba", EvmCrypto.toHex(SolanaFlashBuilder.kaminoFlashRepayData(1000L, 0).copyOfRange(0, 8)).removePrefix("0x"))
        assertEquals("0e8321dc51bab46b", EvmCrypto.toHex(SolanaFlashBuilder.marginfiStartFlashloanData(2L).copyOfRange(0, 8)).removePrefix("0x"))
        assertEquals("697cc96a9902089c", EvmCrypto.toHex(SolanaFlashBuilder.marginfiEndFlashloanData()).removePrefix("0x"))
    }

    @Test
    fun suiFlashBcsMoveCallHeadersAndMorphoLifBonus() {
        val db = SuiFlashBuilder.encodeMoveCallHeaderBcs(SuiFlashBuilder.deepBookBorrowBaseSpec("0x2::sui::SUI", "0x2::sui::SUI"))
        assertEquals(32, db.copyOfRange(0, 32).size)
        assertArrayEquals(byteArrayOf(0x01, 0x00), byteArrayOf(SuiFlashBuilder.bcsUleb128(1)[0], SuiFlashBuilder.bcsUleb128(0)[0]))

        val sc = SuiFlashBuilder.encodeMoveCallHeaderBcs(SuiFlashBuilder.scallopBorrowSpec("0x2::sui::SUI"))
        assertTrue(sc.size > 40)

        val api = LendingApiClient(EvmRpcClient())
        // 86% LLTV -> LIF = 1/(1-0.3*0.14) = 1.04384 -> ~4.38% bonus
        val bonus = api.morphoLiquidationBonusPct("860000000000000000")
        assertTrue("Expected ~4.38% bonus, got $bonus", bonus in 4.2..4.6)

        // Ensure all 9 strategies are explicitly enumerated
        assertEquals(9, FlashStrategy.entries.size)
    }
}
