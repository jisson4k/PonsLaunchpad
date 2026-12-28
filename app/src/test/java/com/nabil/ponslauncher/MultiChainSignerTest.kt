package com.nabil.ponslauncher

import com.nabil.ponslauncher.crypto.Base58
import com.nabil.ponslauncher.crypto.EvmCrypto
import com.nabil.ponslauncher.crypto.MultiChainKeys
import com.nabil.ponslauncher.crypto.SolanaSigner
import com.nabil.ponslauncher.crypto.SuiSigner
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiChainSignerTest {
    private val testMnemonic = listOf(
        "abandon", "abandon", "abandon", "abandon", "abandon", "abandon",
        "abandon", "abandon", "abandon", "abandon", "abandon", "about"
    )

    @Test
    fun base58RoundTrip() {
        val raw = byteArrayOf(0, 0, 1, 2, 3, 42, -1, 127)
        val encoded = Base58.encode(raw)
        assertTrue(encoded.startsWith("11"))
        assertArrayEquals(raw, Base58.decode(encoded))
    }

    @Test
    fun evmDerivesKnownBip44Address() {
        val pk = EvmCrypto.deriveEthPrivateKeyHexFromMnemonic(testMnemonic)
        val addr = EvmCrypto.addressFromPrivateKeyHex(pk)
        assertEquals("0x9858EfFD232B4033E47d90003D41EC34EcaEda94", addr)
    }

    @Test
    fun solanaDerivesValidBase58Pubkey() {
        val sol = SolanaSigner.deriveFromMnemonic(testMnemonic)
        assertEquals(32, sol.publicKey.size)
        assertTrue(SolanaSigner.isValidAddress(sol.address))
        val sig = SolanaSigner.signMessage(sol.privateKeySeed, "pons-flash".toByteArray())
        assertEquals(64, sig.size)
    }

    @Test
    fun suiDerivesValidBlake2bAddress() {
        val sui = SuiSigner.deriveFromMnemonic(testMnemonic)
        assertEquals(32, sui.publicKey.size)
        assertTrue(SuiSigner.isValidAddress(sui.address))
        val sig = SuiSigner.signTransactionBytes(sui.privateKeySeed, byteArrayOf(1, 2, 3))
        assertEquals(64, sig.size)
    }

    @Test
    fun multiChainWalletFromSingleSeedPopulatesAllThreeChains() {
        val (wallet, pk, phrase) = MultiChainKeys.deriveWalletFromMnemonic(testMnemonic, "Test")
        assertEquals(64, pk.length)
        assertEquals(12, phrase.split(" ").size)
        assertTrue(EvmCrypto.isValidAddress(wallet.evmAddress))
        assertTrue(SolanaSigner.isValidAddress(wallet.solanaAddress))
        assertTrue(SuiSigner.isValidAddress(wallet.suiAddress))
        assertTrue(wallet.hasSeedDerivedChains)
    }

    @Test
    fun generatedMnemonicIsValid() {
        val words = MultiChainKeys.generateMnemonic12()
        assertEquals(12, words.size)
        assertTrue(EvmCrypto.isValidMnemonic(words))
    }

    @Test
    fun validatorsRejectMalformedAddresses() {
        assertFalse(EvmCrypto.isValidAddress("0x0000000000000000000000000000000000000000"))
        assertFalse(SolanaSigner.isValidAddress("not-a-sol-address-0OIl"))
        assertFalse(SuiSigner.isValidAddress("0x1234"))
    }
}
