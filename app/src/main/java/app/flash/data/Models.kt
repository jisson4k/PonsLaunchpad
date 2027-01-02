package app.flash.data

import androidx.compose.runtime.Immutable
import java.math.BigInteger

enum class AppTab(val label: String) {
    DISCOVER("Discover"),
    WALLET("Wallet"),
    ACTIVITY("Activity")
}

enum class ChainFamily { EVM }

@Immutable
data class ChainSpec(
    val id: String,
    val name: String,
    val family: ChainFamily,
    val chainId: Long,
    val nativeSymbol: String,
    val nativeDecimals: Int,
    val defaultRpcUrl: String,
    val fallbackRpcUrls: List<String> = emptyList(),
    val explorerBaseUrl: String,
    val dexScreenerId: String,
    val kyberChainSlug: String,
    val wrappedNative: String,
    val uniV4PoolManager: String,
    val quoterV2: String = "",
    val multicall3: String = ""
)

@Immutable
data class TokenSpec(
    val chainId: String,
    val symbol: String,
    val name: String,
    val address: String,
    val decimals: Int,
    val isStable: Boolean = false
)

@Immutable
data class FlashLenderSpec(
    val id: String,
    val chainId: String,
    val name: String,
    val address: String,
    val providerAddress: String = "",
    val feeBps: Int? = null,
    val callbackName: String,
    val verified: Boolean,
    val verificationNote: String = "Verified live on-chain",
    val isAaveFork: Boolean = false,
    val supportsMultiAsset: Boolean = false
)

enum class FlashStrategy(val label: String, val pill: String) {
    ARBITRAGE("Arbitrage", "Arbitrage"),
    TRIANGULAR("Triangle", "Triangle"),
    LEGACY("Legacy", "Legacy"),
    PEG("Peg", "Peg"),
    VAULT_RATE("Vault rate", "Vault rate"),
    KEEPER("Keeper", "Keeper"),
    LIQUIDATION("Liquidation", "Liquidation");

    companion object {
        /**
         * Round 11 owner rule: every strategy chip is ON out of the box. The scanner runs every
         * strategy and shows real cards even when the deployed executor is older than v4. Only the
         * card Flash button and Auto Flash are gated (pill "needs executor v4 to flash").
         */
        val DEFAULT_ENABLED: Set<FlashStrategy> = entries.toSet()
        /** Round 10 default, used once to migrate stored prefs to the Round 11 default (all ON). */
        val ROUND10_DEFAULT_ENABLED: Set<FlashStrategy> = setOf(ARBITRAGE, TRIANGULAR)

        /** Round 11 migration: stored old default (Arbitrage + Triangle) -> all ON; anything else kept. */
        fun migrateEnabledStrategies(stored: Set<FlashStrategy>): Set<FlashStrategy> =
            if (stored == ROUND10_DEFAULT_ENABLED) DEFAULT_ENABLED else stored
    }
}

/** Legacy single-select chip kept for compatibility with old prefs; UI uses per-strategy toggles. */
enum class StrategyChip(val label: String, val strategies: Set<FlashStrategy>) {
    ALL("All", FlashStrategy.entries.toSet()),
    ARBITRAGE("Arbitrage", setOf(FlashStrategy.ARBITRAGE)),
    TRIANGULAR("Triangular", setOf(FlashStrategy.TRIANGULAR))
}

/** C3: one Auto/Manual menu next to the Deals header; applies flash-wide. */
enum class ExecutionMode(val label: String) {
    AUTO("Auto"),
    MANUAL("Manual")
}

enum class WalletImportKind(val label: String) {
    SEED_12("12-word Seed"),
    SEED_24("24-word Seed"),
    PRIVATE_KEY("EVM Private Key")
}

@Immutable
data class MultiChainWallet(
    val id: String,
    val nickname: String,
    val importKind: WalletImportKind,
    val evmAddress: String,
    val evmPath: String = "m/44'/60'/0'/0/0"
)

@Immutable
data class TokenHolding(
    val chainId: String,
    val symbol: String,
    val name: String,
    val address: String,
    val decimals: Int,
    val rawAmount: String,
    val balance: Double,
    val usdPrice: Double? = null,
    val isNative: Boolean = false
) {
    val usdValue: Double? get() = usdPrice?.let { balance * it }
}

@Immutable
data class ApiKeySummary(
    val serviceId: String,
    val name: String,
    val features: String,
    val masked: String,
    val present: Boolean,
    val wired: Boolean,
    val hint: String = ""
)

enum class TxStatus(val label: String) {
    PENDING("Pending"),
    CONFIRMED("Confirmed"),
    FAILED("Failed"),
    DROPPED("Dropped")
}

@Immutable
data class ActivityRecord(
    val id: String,
    val walletId: String,
    val chainId: String,
    val strategyOrAction: String,
    val summary: String,
    val status: TxStatus,
    val txHash: String,
    val explorerUrl: String,
    val realizedNetUsd: Double? = null,
    val gasPaidLabel: String? = null,
    val isAuto: Boolean = false,
    val errorReason: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    MONET("Monet")
}

@Immutable
data class RpcTestStatus(
    val ok: Boolean,
    val latencyMs: Int? = null,
    val blockOrSlot: String? = null,
    val error: String? = null
)

@Immutable
data class FlashSettings(
    val enabledChainIds: Set<String> = setOf("eth", "base", "arb"),
    val customRpcByChain: Map<String, String> = emptyMap(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val appIconVariant: String = "navy",
    // Auto Flash: ON by default on every chain with a verified executor. One master Stop switch.
    val autoFlashEnabled: Boolean = true,
    // W3.1: true only after the owner explicitly moved the master switch to OFF. A stored OFF
    // without this flag comes from an older build and is reset to ON on load (default is ON).
    val autoFlashUserStopped: Boolean = false,
    val backgroundMode: Boolean = true,
    // C3: Auto (Flash picks size/slippage/sizing) vs Manual (owner loan size, slippage, optional min net).
    val executionMode: ExecutionMode = ExecutionMode.AUTO,
    val manualLoanSizeUsd: Double = 1_000.0,
    val manualSlippageBps: Int = 10,
    val manualMinNetUsd: Double = 0.0,
    // C2: single-select strategy chip, persisted across restarts (legacy).
    val strategyChip: StrategyChip = StrategyChip.ALL,
    // Round 10: per-strategy toggles. Only enabled strategies are scanned and auto-sent.
    val enabledStrategies: Set<FlashStrategy> = FlashStrategy.DEFAULT_ENABLED,
    // C4: starred deals pin to the top and notify when they turn green.
    val starredDealIds: Set<String> = emptySet()
) {
    fun rpcUrlFor(chain: ChainSpec): String =
        customRpcByChain[chain.id]?.trim()?.takeIf { it.startsWith("http") } ?: chain.defaultRpcUrl

    /** Per-leg slippage used by scanner and executor for the current mode (Auto = 10 bps on majors). */
    val effectiveSlippageBps: Int
        get() = if (executionMode == ExecutionMode.AUTO) AUTO_SLIPPAGE_BPS else manualSlippageBps.coerceIn(1, 2500)

    /** Loan size cap in USD for Manual mode; null in Auto mode (scanner uses the full ladder). */
    val manualSizedLoanUsd: Double?
        get() = if (executionMode == ExecutionMode.MANUAL) manualLoanSizeUsd.takeIf { it.isFinite() && it > 0.0 } else null

    val effectiveMinNetUsd: Double
        get() = if (executionMode == ExecutionMode.MANUAL) manualMinNetUsd.coerceAtLeast(0.0) else 0.0

    companion object {
        const val APP_VERSION = "1.7.0"
        const val VERSION_CODE = 24
        /** B2 owner rule: any net above $0 after loan fee and gas is green and sendable. */
        const val GREEN_MIN_NET_USD = 0.0
        /** A2: tight per-leg slippage on liquid majors (5 to 10 bps). */
        const val AUTO_SLIPPAGE_BPS = 10
        /** A4: a net above 2% of size on majors is impossible in live conditions and is dropped. */
        const val MAX_NET_PCT_OF_SIZE = 2.0
        /** D4: quotes older than 15 s are greyed out on the card. */
        const val QUOTE_STALE_MS = 15_000L
        /** B1: reject fresh quotes older than 3 s at send time. */
        const val QUOTE_MAX_AGE_AT_SEND_MS = 3_000L
        /** D1: hard per-cycle scan deadline. */
        const val SCAN_CYCLE_DEADLINE_MS = 12_000L
        /** W1.2: a green is fresh for 1 block on Ethereum and 2 blocks on Base/Arbitrum. */
        fun maxGreenAgeBlocks(chainId: String): Long = if (chainId == "eth") 1L else 2L
        /** W2.4: executorVersion() of the FlashExecutor build this app ships. */
        const val CURRENT_EXECUTOR_VERSION = 4
    }
}

@Immutable
data class SwapQuoteResult(
    val provider: String,
    val amountOutRaw: BigInteger,
    val amountOutHuman: Double,
    val estimatedGas: Long = 0L,
    val routerTarget: String = "",
    val txDataHex: String = "",
    val rawJson: String = "",
    val priceImpactPct: Double = 0.0,
    val feeTier: Int = 0,
    /** Round 11: exact pool identity of this quote (see RouteValidator). */
    val poolId: String = ""
)
