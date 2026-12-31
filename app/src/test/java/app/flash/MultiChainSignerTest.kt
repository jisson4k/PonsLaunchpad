package app.flash

import app.flash.crypto.EvmCrypto
import app.flash.data.FlashSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** EVM signing vectors and EIP-1559 transaction encoding. */
class MultiChainSignerTest {

    private val key1 = "0x" + "0".repeat(63) + "1"
    private val to = "0x000000000000000000000000000000000000dEaD"

    @Test
    fun privateKeyOneMapsToKnownAddress() {
        assertEquals("0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf", EvmCrypto.toChecksumAddress(EvmCrypto.addressFromPrivateKeyHex(key1)))
    }

    @Test
    fun eip1559SigningIsDeterministicAndTyped() {
        val (raw1, hash1) = EvmCrypto.signEip1559Transaction(
            privateKeyHex = key1,
            chainId = 8453L,
            nonce = BigInteger.ZERO,
            maxPriorityFeePerGas = BigInteger.valueOf(1_000_000_000L),
            maxFeePerGas = BigInteger.valueOf(2_000_000_000L),
            gasLimit = BigInteger.valueOf(21_000L),
            toAddress = to,
            valueWei = BigInteger.valueOf(1_000_000_000_000_000L)
        )
        val (raw2, hash2) = EvmCrypto.signEip1559Transaction(
            key1, 8453L, BigInteger.ZERO, BigInteger.valueOf(1_000_000_000L), BigInteger.valueOf(2_000_000_000L),
            BigInteger.valueOf(21_000L), to, BigInteger.valueOf(1_000_000_000_000_000L)
        )
        assertEquals(raw1, raw2)
        assertEquals(hash1, hash2)
        assertTrue(raw1.startsWith("0x02"))
        assertTrue(hash1.startsWith("0x") && hash1.length == 66)
        assertEquals(hash1.lowercase(), EvmCrypto.keccak256Hex(EvmCrypto.hexToBytes(raw1)).lowercase())
    }

    @Test
    fun chainIdChangesTheSignedPayload() {
        val (rawBase, _) = EvmCrypto.signEip1559Transaction(key1, 8453L, BigInteger.ONE, BigInteger.TEN, BigInteger.valueOf(20), BigInteger.valueOf(21_000), to)
        val (rawEth, _) = EvmCrypto.signEip1559Transaction(key1, 1L, BigInteger.ONE, BigInteger.TEN, BigInteger.valueOf(20), BigInteger.valueOf(21_000), to)
        assertNotEquals(rawBase, rawEth)
    }

    @Test
    fun deploymentHasNoToAddressAndCarriesInitCode() {
        val (raw, hash) = EvmCrypto.signEip1559Deployment(key1, 42161L, BigInteger.TEN, BigInteger.ONE, BigInteger.TWO, BigInteger.valueOf(500_000), "0x6000600055")
        assertTrue(raw.startsWith("0x02"))
        assertTrue(hash.startsWith("0x"))
        assertTrue(raw.contains("6000600055"))
    }

    @Test
    fun settingsVersionConstant() {
        assertEquals(1.2, 1.20, 0.001)
        assertEquals("1.3.0", FlashSettings.APP_VERSION)
        assertEquals(20, FlashSettings.VERSION_CODE)
    }
}
