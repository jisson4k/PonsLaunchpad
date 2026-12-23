package com.nabil.ponslauncher

import com.nabil.ponslauncher.crypto.EvmCrypto
import com.nabil.ponslauncher.crypto.PonsContractsConfig
import com.nabil.ponslauncher.data.PonsApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class CryptoSignerTest {

    @Test
    fun keccak256_emptyAndClaimSelector() {
        val emptyHex = EvmCrypto.toHex(EvmCrypto.keccak256(ByteArray(0)))
        assertEquals(
            "c5d2460186f7233c927e7db2dcc703c0e500b653ca82273b7bfad8045d85a470",
            emptyHex
        )

        val claimSelector = "0x" + EvmCrypto.toHex(EvmCrypto.functionSelector("claim()"))
        assertEquals("0x4e71d92d", claimSelector)
    }

    @Test
    fun bip39_standardVector_derivesExpectedMetaMaskAddress() {
        val words = List(11) { "abandon" } + "about"
        assertTrue(EvmCrypto.isValidMnemonic(words))
        val pkHex = EvmCrypto.deriveEthPrivateKeyHexFromMnemonic(words)
        val address = EvmCrypto.addressFromPrivateKeyHex(pkHex)
        assertEquals("0x9858EfFD232B4033E47d90003D41EC34EcaEda94", address)
    }

    @Test
    fun bip39_invalidPhrase_rejected() {
        val badWords = List(12) { "abandon" }
        assertFalse(EvmCrypto.isValidMnemonic(badWords))
    }

    @Test
    fun privateKey_derivesExpectedChecksummedAddress() {
        // Hardhat / Foundry well-known test vector #0 (NOT a real wallet)
        val testPk = "ac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80"
        val addr = EvmCrypto.addressFromPrivateKeyHex(testPk)
        assertEquals("0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266", addr)
    }

    @Test
    fun signEip1559_producesType02EnvelopeAndValidHash() {
        val testPk = "ac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80"
        val callData = EvmCrypto.encodeClaimEthCall()
        val (rawTx, txHash) = EvmCrypto.signEip1559Transaction(
            privateKeyHex = testPk,
            chainId = PonsContractsConfig.CHAIN_ID,
            nonce = BigInteger.ZERO,
            maxPriorityFeePerGas = BigInteger.valueOf(1_000_000L),
            maxFeePerGas = BigInteger.valueOf(20_000_000_000L),
            gasLimit = BigInteger.valueOf(120_000L),
            toAddress = PonsContractsConfig.FACTORY_PROXY,
            valueWei = BigInteger.ZERO,
            dataHex = callData
        )
        assertTrue("Expected EIP-1559 type 0x02 prefix, got $rawTx", rawTx.startsWith("0x02"))
        assertEquals(66, txHash.length)
        assertTrue(txHash.startsWith("0x"))
    }

    @Test
    fun factoryProxyAddress_isValidAndMatchesVerifiedConfig() {
        assertEquals("0x134216dE473810945cD63d6c874e7a5c42E64ced", PonsContractsConfig.FACTORY_PROXY)
        assertTrue(PonsContractsConfig.isValidAddress(PonsContractsConfig.FACTORY_PROXY))
        assertFalse(PonsContractsConfig.isValidAddress("0x0000000000000000000000000000000000000000"))
    }

    @Test
    fun ponsApiClient_validationAndErrorMapping() {
        assertNull(PonsApiClient.validateName("Nova Pulse"))
        assertNotNull(PonsApiClient.validateName("Bad  Spaces"))
        assertNull(PonsApiClient.validateSymbol("NOVA"))
        assertNotNull(PonsApiClient.validateSymbol("NOVA!"))
        assertNull(PonsApiClient.validateTaxBps(250))
        assertNotNull(PonsApiClient.validateTaxBps(1500))
        assertTrue(
            PonsApiClient.mapErrorCode("rate_limited", "", 5).contains("5s")
        )
        assertTrue(
            PonsApiClient.mapErrorCode("unauthorized", "", null).contains("API key")
        )
    }

    @Test
    fun hookPendingSweepEncoding_encodesBytes32AndAddress() {
        val poolId = "0x" + "ab".repeat(32)
        val currency = "0x0000000000000000000000000000000000000000"
        val feesData = EvmCrypto.encodePendingFeesCall(poolId, currency)
        val taxData = EvmCrypto.encodePendingCreatorTaxCall(poolId, currency)
        val feesSel = EvmCrypto.functionSelectorHex("pendingFees(bytes32,address)")
        val taxSel = EvmCrypto.functionSelectorHex("pendingCreatorTax(bytes32,address)")
        assertTrue(feesData.startsWith(feesSel))
        assertTrue(taxData.startsWith(taxSel))
        assertEquals(2 + 8 + 64 + 64, feesData.length)
        assertEquals(2 + 8 + 64 + 64, taxData.length)
    }
}
