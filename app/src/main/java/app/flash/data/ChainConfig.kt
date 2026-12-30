package app.flash.data

import androidx.compose.runtime.Immutable
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor

/** Scan sizes in USD. Every pair is quoted at each of these sizes plus the configured loan size. */
object ScanSizes {
    // $10/$50 dropped: gas eats them and they doubled the quote load (429s, slow cycles).
    val DEFAULT_USD: List<Double> = listOf(100.0, 500.0, 1_000.0, 3_000.0, 10_000.0, 100_000.0)

    /** Round-4 baseline: one whole wrapped token (1 WETH on EVM, 1 SOL on Solana). */
    const val ONE_TOKEN_AMOUNT = 1.0

    fun forLoanSize(loanSizeUsd: Double): List<Double> =
        (DEFAULT_USD + loanSizeUsd)
            .filter { it.isFinite() && it > 0.0 }
            .map { Math.round(it * 100.0) / 100.0 }
            .distinct()
            .sorted()

    fun format(usd: Double): String {
        if (!usd.isFinite()) return "$0"
        val whole = NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 0 }
        if (floor(usd) == usd) return "$" + whole.format(usd.toLong())
        val nf = NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 4 }
        return "$" + nf.format(usd)
    }
}

/**
 * Per-chain overrides of the global scan defaults. A null field means "use global default".
 * The effective value is resolved by [ChainConfigResolver].
 */
@Immutable
data class ChainOverride(
    val enabled: Boolean? = null,
    val loanSizeUsd: Double? = null,
    val minNetUsd: Double? = null,
    val slippagePct: Double? = null,
    val maxGasGwei: Double? = null,
    val autoRefreshSec: Int? = null,
    val scanDepth: Int? = null,
    val lendersAllowed: Set<String>? = null,
    val dexSourcesAllowed: Set<String>? = null
)

@Immutable
data class EffectiveChainConfig(
    val chainId: String,
    val enabled: Boolean,
    val loanSizeUsd: Double,
    val minNetUsd: Double,
    val slippagePct: Double,
    val maxGasGwei: Double?,
    val autoRefreshSec: Int,
    val scanDepth: Int,
    val lendersAllowed: Set<String>?,
    val dexSourcesAllowed: Set<String>?,
    val sizesUsd: List<Double>
)

object ChainConfigResolver {
    fun effective(settings: FlashSettings, chainId: String): EffectiveChainConfig {
        val o = settings.chainOverrides[chainId] ?: ChainOverride()
        val loan = (o.loanSizeUsd ?: settings.loanSizeUsd).takeIf { it.isFinite() && it > 0.0 } ?: 100.0
        return EffectiveChainConfig(
            chainId = chainId,
            enabled = o.enabled ?: (chainId in settings.enabledChainIds),
            loanSizeUsd = loan,
            minNetUsd = (o.minNetUsd ?: settings.minProfitUsd).coerceAtLeast(0.0),
            slippagePct = (o.slippagePct ?: settings.defaultSlippagePct).coerceIn(0.05, 25.0),
            maxGasGwei = o.maxGasGwei,
            autoRefreshSec = (o.autoRefreshSec ?: settings.autoRefreshSec).coerceIn(5, 600),
            scanDepth = (o.scanDepth ?: settings.scanDepth).coerceIn(1, 12),
            lendersAllowed = o.lendersAllowed,
            dexSourcesAllowed = o.dexSourcesAllowed,
            sizesUsd = ScanSizes.forLoanSize(loan)
        )
    }

    fun withOverride(settings: FlashSettings, chainId: String, override: ChainOverride): FlashSettings =
        settings.copy(chainOverrides = settings.chainOverrides + (chainId to override))

    /** True when every field of [override] is null (equivalent to "use global default" everywhere). */
    fun isAllGlobal(override: ChainOverride): Boolean =
        override.enabled == null && override.loanSizeUsd == null && override.minNetUsd == null &&
            override.slippagePct == null && override.maxGasGwei == null && override.autoRefreshSec == null &&
            override.scanDepth == null && override.lendersAllowed == null && override.dexSourcesAllowed == null
}
