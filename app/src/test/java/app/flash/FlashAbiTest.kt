package app.flash

import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.crypto.FlashAbi
import app.flash.crypto.TradeAbi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class FlashAbiTest {
    @Test
    fun aaveSelectorsMatchCanonicalKeccak() {
        assertEquals("0x026b1d5f", FlashAbi.aaveGetPool())
        assertEquals("0x074b2e43", FlashAbi.aaveFlashLoanPremiumTotal())
        assertTrue(FlashAbi.aaveGetUserAccountData("0x9858EfFD232B4033E47d90003D41EC34EcaEda94").startsWith("0xbf92857c"))
    }

    @Test
    fun aaveFlashLoanSimpleEncodesValidCalldata() {
        val cd = FlashAbi.aaveFlashLoanSimple(
            receiver = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94",
            asset = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
            amount = BigInteger.valueOf(1_000_000L),
            paramsHex = "0xdeadbeef"
        )
        assertEquals(EvmCrypto.functionSelectorHex("flashLoanSimple(address,address,uint256,bytes,uint16)"), cd.take(10))
        assertTrue((cd.length - 10) % 64 == 0)
    }

    @Test
    fun balancerAndMorphoEncodersProduceWordAlignedCalldata() {
        val bal = FlashAbi.balancerFlashLoan(
            recipient = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94",
            tokens = listOf("0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"),
            amounts = listOf(BigInteger.valueOf(1_000_000L)),
            userDataHex = "0x"
        )
        assertTrue((bal.length - 10) % 64 == 0)

        val morpho = FlashAbi.morphoFlashLoan(
            token = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
            assets = BigInteger.valueOf(1_000_000L),
            dataHex = "0x1234"
        )
        assertTrue((morpho.length - 10) % 64 == 0)
    }

    @Test
    fun flashExecutorRunAndAllowlistEncodersAreWordAligned() {
        val steps = listOf(
            FlashAbi.ExecutorStep(
                target = FlashAbi.PARASWAP_AUGUSTUS_V6,
                approveToken = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
                approveSpender = FlashAbi.PARASWAP_AUGUSTUS_V6,
                approveAmount = BigInteger.TEN.pow(18),
                dataHex = "0xdeadbeef"
            )
        )
        val runCd = FlashAbi.executorRun(
            lender = "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            kind = FlashAbi.LenderKind.BALANCER_V2,
            asset = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
            amount = BigInteger.TEN.pow(18),
            steps = steps,
            minProfit = BigInteger.ONE
        )
        assertTrue((runCd.length - 10) % 64 == 0)

        val allowCd = FlashAbi.executorSetAllowedTargets(ChainRegistry.allowlistedTargetsForChain("eth"), true)
        assertTrue((allowCd.length - 10) % 64 == 0)

        val ctor = FlashAbi.executorConstructorCalldata("0x60806040", listOf(FlashAbi.PARASWAP_AUGUSTUS_V6))
        assertTrue(ctor.startsWith("0x60806040"))
    }

    @Test
    fun decodeExecutorRevertDecodesInsufficientProfitAndTargetNotAllowed() {
        val insSel = TradeAbi.sel("InsufficientProfit(uint256,uint256)")
        val rawIns = "0x" + insSel + TradeAbi.word(5L) + TradeAbi.word(10L)
        assertTrue(FlashAbi.decodeExecutorRevert(rawIns).contains("InsufficientProfit") && FlashAbi.decodeExecutorRevert(rawIns).contains("5 < 10"))

        val targetSel = TradeAbi.sel("TargetNotAllowed(address)")
        val rawTarget = "0x" + targetSel + TradeAbi.wordAddr("0x000000000000000000000000000000000000dead")
        assertTrue(FlashAbi.decodeExecutorRevert(rawTarget).contains("TargetNotAllowed"))
    }

    @Test
    fun decodeAaveUserAccountDataParsesHealthFactor() {
        val raw = "0x" +
            TradeAbi.word(BigInteger.valueOf(10_000_00000000L)) +
            TradeAbi.word(BigInteger.valueOf(5_000_00000000L)) +
            TradeAbi.word(BigInteger.valueOf(3_000_00000000L)) +
            TradeAbi.word(8500L) +
            TradeAbi.word(8000L) +
            TradeAbi.word(BigInteger.valueOf(1_700_000_000_000_000_000L))
        val decoded = FlashAbi.decodeAaveUserAccountData(raw)
        assertNotNull(decoded)
        assertEquals(10_000.0, decoded!!.totalCollateralUsd, 0.01)
        assertEquals(5_000.0, decoded.totalDebtUsd, 0.01)
        assertEquals(1.70, decoded.healthFactor, 0.001)
    }

    @Test
    fun chainRegistryOrdersVerifiedZeroFeeLendersFirst() {
        val ethLenders = ChainRegistry.lendersForChain("eth")
        assertTrue(ethLenders.first().verified)
        assertEquals(0, ethLenders.first().feeBps)
        assertTrue(ethLenders.any { !it.verified && it.name.contains("Euler") })
    }
}
