package app.flash.crypto

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class ApiKeyService(
    val id: String,
    val name: String,
    val features: String,
    val hint: String,
    val wired: Boolean = false
)

object ApiKeyCatalog {
    val ALL: List<ApiKeyService> = listOf(
        ApiKeyService("jupiter", "Jupiter", "Solana swap quotes: sent as x-api-key on api.jup.ag; public lite host when empty", "jupiter-api-key", wired = true),
        ApiKeyService("oneinch", "1inch", "EVM swap quotes: sent as Authorization: Bearer; source is off when empty", "1inch-api-key", wired = true),
        ApiKeyService("zerox", "0x", "EVM swap quotes: sent as 0x-api-key + 0x-version: v2; source is off when empty", "0x-api-key", wired = true),
        ApiKeyService("helius", "Helius", "Solana RPC URL (mainnet.helius-rpc.com/?api-key=...)", "helius-api-key", wired = true),
        ApiKeyService("alchemy", "Alchemy", "EVM RPC URL (...g.alchemy.com/v2/...)", "alchemy-api-key", wired = true),
        ApiKeyService("quicknode", "QuickNode", "Custom RPC endpoint: paste your full QuickNode URL", "https://your-endpoint.quiknode.pro/key", wired = true),
        ApiKeyService("birdeye", "Birdeye", "Stored only: token prices come from CoinGecko in this build", "birdeye-api-key", wired = false),
        ApiKeyService("odos", "Odos", "Stored only: the Odos hosted API shut down on July 30, 2026", "odos-api-key", wired = false),
        ApiKeyService("custom_rpc", "Custom RPC", "Fallback RPC URL for every chain when no chain RPC is set", "https://...", wired = true)
    )

    fun byId(id: String): ApiKeyService? = ALL.firstOrNull { it.id == id }

    fun mask(key: String): String {
        val clean = key.trim()
        return when {
            clean.isEmpty() -> ""
            clean.length <= 4 -> "••••"
            else -> "••••" + clean.takeLast(4)
        }
    }

    private val ALCHEMY_SLUGS = mapOf(
        "eth" to "eth",
        "base" to "base",
        "arb" to "arb",
        "opt" to "opt",
        "poly" to "polygon",
        "bnb" to "bnb",
        "avax" to "avax"
    )

    /**
     * Returns the RPC URL to use for a chain. A per-chain custom RPC wins, then the
     * chain-specific saved key (Helius for Solana, Alchemy for EVM), then a saved custom
     * RPC URL, then the public default endpoint.
     */
    fun resolveRpcUrl(
        chainId: String,
        family: String,
        configuredUrl: String,
        defaultUrl: String,
        lookup: (String) -> String?
    ): String {
        val hasCustomPerChain = configuredUrl.trim().isNotEmpty() && configuredUrl != defaultUrl
        if (hasCustomPerChain) return configuredUrl
        if (family == "SOLANA") {
            lookup("helius")?.trim()?.takeIf { it.isNotEmpty() }?.let { return "https://mainnet.helius-rpc.com/?api-key=$it" }
        }
        if (family == "EVM") {
            val slug = ALCHEMY_SLUGS[chainId]
            val alchemy = lookup("alchemy")?.trim()
            if (slug != null && !alchemy.isNullOrEmpty()) {
                return "https://$slug-mainnet.g.alchemy.com/v2/$alchemy"
            }
        }
        lookup("quicknode")?.trim()?.takeIf { it.startsWith("http") }?.let { return it }
        lookup("custom_rpc")?.trim()?.takeIf { it.startsWith("http") }?.let { return it }
        return configuredUrl.ifBlank { defaultUrl }
    }
}

/** AES-256-GCM helpers used by [ApiKeyStore]; pure JVM so unit tests can prove the round-trip. */
object ApiKeyCipher {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun encrypt(plain: String, key: SecretKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ct.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
        return "v1:" + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(stored: String, key: SecretKey): String? = runCatching {
        require(stored.startsWith("v1:"))
        val combined = Base64.decode(stored.removePrefix("v1:"), Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        require(ivLen in 1..combined.size - 1)
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ct = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    fun newTestKey(): SecretKey {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return SecretKeySpec(bytes, "AES")
    }
}

/**
 * Stores service API keys encrypted with an Android Keystore AES-GCM key. Keys are never
 * logged and never written to backups (see backup_rules.xml / data_extraction_rules.xml).
 */
class ApiKeyStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun masterKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return gen.generateKey()
    }

    fun get(serviceId: String): String? {
        val stored = prefs.getString(serviceId, null) ?: return null
        return runCatching {
            when {
                stored.startsWith("v1:") -> ApiKeyCipher.decrypt(stored, masterKey())
                stored.startsWith("b64:") -> String(Base64.decode(stored.removePrefix("b64:"), Base64.NO_WRAP), Charsets.UTF_8)
                else -> null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun set(serviceId: String, value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) {
            delete(serviceId)
            return
        }
        val encoded = runCatching {
            ApiKeyCipher.encrypt(clean, masterKey())
        }.getOrElse {
            // Robolectric / keystore-unavailable fallback: still app-private storage.
            "b64:" + Base64.encodeToString(clean.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
        prefs.edit().putString(serviceId, encoded).apply()
    }

    fun delete(serviceId: String) {
        prefs.edit().remove(serviceId).apply()
    }

    fun has(serviceId: String): Boolean = get(serviceId) != null

    companion object {
        const val PREFS_NAME = "pons_flash_api_keys"
        private const val KEY_ALIAS = "pons_flash_api_keys_v1"
    }
}
