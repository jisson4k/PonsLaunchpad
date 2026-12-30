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

enum class FlashStrategy(val label: String) {
    ARBITRAGE("Arbitrage"),
    TRIANGULAR("Triangular"),
    LIQUIDATION("Liquidations")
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
data class LiquidationOpportunity(
    val id: String,
    val chainId: String,
    val protocol: String,
    val poolAddress: String = "",
    val borrower: String,
    val healthFactor: Double,
    val collateralUsd: Double,
    val debtUsd: Double,
    val liquidationBonusPct: Double,
    val estNetUsd: Double,
    val collateralAssetAddress: String = "",
    val collateralSymbol: String = "",
    val collateralDecimals: Int = 18,
    val debtAssetAddress: String = "",
    val debtSymbol: String = "",
    val debtDecimals: Int = 6,
    val debtRaw: String = "",
    val marketId: String = "",
    val lltvRaw: String = ""
)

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
    FAILED("Failed")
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
    val defaultSlippagePct: Double = 0.5,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val appIconVariant: String = "navy",
    val headerChainId: String = "eth",
    // Auto Flash execution limits. They apply only to execution, never to scanning.
    val autoFlashEnabled: Boolean = true,
    val autoFlashMinNetUsd: Double = 1.0,
    val autoFlashMaxGasUsd: Double = 2.0,
    val autoFlashDailyGasCapUsd: Double = 10.0,
    val gasFloorUsd: Double = 0.5,
    val backgroundMode: Boolean = true
) {
    fun rpcUrlFor(chain: ChainSpec): String =
        customRpcByChain[chain.id]?.trim()?.takeIf { it.startsWith("http") } ?: chain.defaultRpcUrl

    companion object {
        const val APP_VERSION = "1.2.0"
        const val VERSION_CODE = 8
        const val GREEN_MIN_NET_USD = 1.0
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
    val feeTier: Int = 0
)
