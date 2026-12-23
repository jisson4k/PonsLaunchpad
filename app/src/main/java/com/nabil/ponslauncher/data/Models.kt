package com.nabil.ponslauncher.data

import androidx.compose.runtime.Immutable
import com.nabil.ponslauncher.ui.theme.AccentPreset
import com.nabil.ponslauncher.ui.theme.ListDensity
import com.nabil.ponslauncher.ui.theme.ThemeMode
import java.util.UUID

enum class AppTab(val label: String) {
    HOME("Home"),
    LAUNCHPAD("Launchpad"),
    CREATOR("Creator"),
    SETTINGS("Settings")
}

enum class LaunchStatus(val label: String) {
    QUEUED("Queued"),
    HELD_FOR_GAS("Held for gas"),
    SUBMITTED("Submitted"),
    CONFIRMED("Confirmed"),
    FAILED("Failed"),
    EXPIRED("Expired");

    val isPending: Boolean
        get() = this == QUEUED || this == HELD_FOR_GAS || this == SUBMITTED

    val isFailedOrExpired: Boolean
        get() = this == FAILED || this == EXPIRED
}

enum class HomeFilter(val label: String) {
    ALL("All"),
    CONFIRMED("Confirmed"),
    PENDING("Pending"),
    FAILED("Failed")
}

enum class EarningsPeriod(val label: String, val windowMillis: Long) {
    DAY("24h", 24L * 60 * 60 * 1000),
    WEEK("7d", 7L * 24 * 60 * 60 * 1000),
    MONTH("30d", 30L * 24 * 60 * 60 * 1000),
    ALL("All", Long.MAX_VALUE)
}

enum class PairCategory(val label: String) {
    CRYPTO("Crypto"),
    STOCKS_ETFS("Stocks & ETFs"),
    COMMUNITY("Community")
}

enum class WalletImportType(val label: String) {
    SEED("Seed"),
    PRIVATE_KEY("Private key")
}

enum class ApiKeyStatus(val label: String) {
    LINKED("Linked"),
    NONE("No API key"),
    REFUSED("Key refused")
}

enum class QuotaHealth { GOOD, LOW, EXHAUSTED, UNAVAILABLE }

/**
 * Mirrors live response from GET /v1/account/limits.
 * All values start unloaded (isLoaded = false) until fetched from Pons.
 */
@Immutable
data class WalletQuota(
    val isLoaded: Boolean = false,
    val errorReason: String? = null,
    val dailyLimit: Int = 20,
    val walletLaunchesToday: Int = 0,
    val nextLaunchInSecs: Int = 0,
    val budgetRemainingUsd: Double? = null,
    val walletSpentTodayUsd: Double? = null,
    val budgetResetsInSecs: Int? = null
) {
    val launchesLeft: Int
        get() = (dailyLimit - walletLaunchesToday).coerceAtLeast(0)

    val dailyBudgetTotalUsd: Double?
        get() {
            val rem = budgetRemainingUsd ?: return null
            val spent = walletSpentTodayUsd ?: 0.0
            return (rem + spent).takeIf { it > 0.0 }
        }

    val isExhausted: Boolean
        get() = isLoaded && (launchesLeft <= 0 || (budgetRemainingUsd != null && budgetRemainingUsd <= 0.0))

    val fractionLeft: Float
        get() = if (!isLoaded || dailyLimit <= 0) 0f
        else (launchesLeft.toFloat() / dailyLimit.toFloat()).coerceIn(0f, 1f)

    val health: QuotaHealth
        get() = when {
            !isLoaded -> QuotaHealth.UNAVAILABLE
            isExhausted -> QuotaHealth.EXHAUSTED
            fractionLeft <= 0.25f -> QuotaHealth.LOW
            else -> QuotaHealth.GOOD
        }
}

@Immutable
data class WalletAccount(
    val id: String,
    val nickname: String,
    val address: String,
    val importType: WalletImportType,
    val derivationPath: String = STANDARD_ETH_PATH,
    val wordCount: Int = 12,
    val ethBalance: Double? = null,
    val ethBalanceError: String? = null,
    val avatarEmoji: String = "🚀",
    val avatarColorHex: Long = 0xFF008A20,
    val maskedSecretPreview: String = "",
    val apiKeyStatus: ApiKeyStatus = ApiKeyStatus.NONE,
    val apiKeyHint: String = "",
    val quota: WalletQuota = WalletQuota()
) {
    val canLaunch: Boolean
        get() = apiKeyStatus == ApiKeyStatus.LINKED && (!quota.isLoaded || !quota.isExhausted)

    val health: QuotaHealth
        get() = if (apiKeyStatus != ApiKeyStatus.LINKED) QuotaHealth.UNAVAILABLE else quota.health

    val shortCounter: String
        get() = when {
            apiKeyStatus == ApiKeyStatus.NONE -> "No key"
            apiKeyStatus == ApiKeyStatus.REFUSED -> "Refused"
            !quota.isLoaded -> "—"
            else -> "${quota.launchesLeft}/${quota.dailyLimit}"
        }

    companion object {
        const val STANDARD_ETH_PATH = "m/44'/60'/0'/0/0"
    }
}

@Immutable
data class PairAsset(
    val symbol: String,
    val name: String,
    val address: String,
    val decimals: Int = 18,
    val category: PairCategory,
    val badgeColorHex: Long,
    val usdPrice: Double? = null,
    val iconUrl: String? = null
)

@Immutable
data class SocialLinks(
    val x: String = "",
    val telegram: String = "",
    val discord: String = "",
    val website: String = "",
    val farcaster: String = ""
) {
    fun hasAny(): Boolean = x.isNotBlank() || telegram.isNotBlank() ||
        discord.isNotBlank() || website.isNotBlank() || farcaster.isNotBlank()
}

@Immutable
data class ClaimRecord(
    val id: String,
    val tokenId: String = "",
    val walletId: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
    val dateLabel: String,
    val amountAsset: Double,
    val assetSymbol: String,
    val amountUsd: Double?,
    val txHash: String
)

@Immutable
data class EarningsPoint(
    val label: String,
    val usdValue: Double
)

enum class PriceRange(val label: String) {
    H24("24H"),
    D7("7D"),
    D30("30D")
}

@Immutable
data class TokenMarketData(
    val priceUsd: Double,
    val change24hPercent: Double? = null,
    val marketCapUsd: Double? = null,
    val fdvUsd: Double? = null,
    val liquidityUsd: Double? = null,
    val volume24hUsd: Double? = null,
    val imageUrl: String? = null,
    val topPoolAddress: String? = null,
    val series24h: List<EarningsPoint> = emptyList(),
    val series7d: List<EarningsPoint> = emptyList(),
    val series30d: List<EarningsPoint> = emptyList(),
    val lastUpdatedLabel: String? = null,
    val isRateLimited: Boolean = false
)

enum class RpcProviderType { OFFICIAL, ALCHEMY, CUSTOM }

@Immutable
data class RpcEndpoint(
    val id: String,
    val name: String,
    val url: String,
    val providerType: RpcProviderType,
    val isHealthy: Boolean? = null,
    val latencyMs: Int? = null,
    val latestBlock: Long? = null,
    val errorMessage: String? = null,
    val alchemyKeyMasked: String = ""
) {
    val isOfficial: Boolean get() = providerType == RpcProviderType.OFFICIAL
}

enum class PriceRefreshInterval(val label: String, val seconds: Int) {
    S30("30s", 30),
    M1("1m", 60),
    M5("5m", 300),
    MANUAL("Manual", 0)
}

enum class DisplayCurrency(val label: String, val symbol: String) {
    USD("USD", "$"),
    EUR("EUR", "€"),
    ETH("ETH", "Ξ")
}

@Immutable
data class OtherApiKey(
    val id: String,
    val name: String,
    val keyValue: String
)

enum class ClaimableAssetKind(val label: String) {
    NATIVE_ETH("ETH fees"),
    PAIR_TOKEN("Pair fees"),
    BUYBACK_TOKEN("Released vest")
}

/**
 * One deduplicated FeeEscrow balance row per wallet per asset.
 * FeeEscrow holds a single balance per (wallet, asset), never per token.
 */
@Immutable
data class ClaimableAssetRow(
    val walletId: String,
    val assetSymbol: String,
    val tokenAddress: String,
    val decimals: Int = 18,
    val kind: ClaimableAssetKind,
    val amountWei: String,
    val amount: Double,
    val usdPrice: Double? = null
) {
    val id: String get() = "${walletId}_${tokenAddress.lowercase()}"
    val isNativeEth: Boolean get() = kind == ClaimableAssetKind.NATIVE_ETH
    val usdValue: Double? get() = usdPrice?.let { amount * it }
}

enum class FeeRecipientSupport {
    UNKNOWN,
    CHECKING,
    SUPPORTED,
    UNAVAILABLE,
    ERROR
}

@Immutable
data class LaunchedToken(
    val id: String,
    val walletId: String,
    val name: String,
    val ticker: String,
    val pairSymbol: String,
    val pairTokenAddress: String = PairAssetsCatalog.ZERO_ADDRESS,
    val pairUsdPrice: Double? = null,
    val logoUrl: String? = null,
    val logoUri: String? = null,
    val logoColorHex: Long = 0xFF008A20,
    val status: LaunchStatus,
    val heldForGas: Boolean = false,
    val launchedAtMillis: Long,
    val launchedDateLabel: String,
    val creatorTaxPercent: Double,
    val buybackEnabled: Boolean,
    val vestLocked: Double? = null,
    val vestReleased: Double? = null,
    val vestVested: Double? = null,
    val vestReleasable: Double? = null,
    val hookAddress: String? = null,
    val tokenAddress: String,
    val poolId: String,
    val txHash: String,
    val gasCostUsd: Double?,
    val launchBlock: Long?,
    val feeRecipient: String,
    val pendingFeesAsset: Double? = null,
    val pendingCreatorTaxAsset: Double? = null,
    val pendingSweepError: String? = null,
    val claimedAsset: Double = 0.0,
    val marketData: TokenMarketData? = null,
    val failureReason: String? = null,
    val failureFixLabel: String? = null,
    val socials: SocialLinks = SocialLinks(),
    val claimHistory: List<ClaimRecord> = emptyList(),
    val earningsSeries: List<EarningsPoint> = emptyList()
) {
    val isEthPair: Boolean
        get() = pairTokenAddress.isBlank() ||
            pairTokenAddress.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true) ||
            pairSymbol.equals("ETH", ignoreCase = true)

    val pendingSweepTotalAsset: Double?
        get() {
            val f = pendingFeesAsset
            val t = pendingCreatorTaxAsset
            return if (f == null && t == null) null else (f ?: 0.0) + (t ?: 0.0)
        }

    val pendingSweepUsd: Double?
        get() {
            val total = pendingSweepTotalAsset ?: return null
            val p = pairUsdPrice ?: return null
            return total * p
        }

    val claimedUsd: Double?
        get() = claimHistory.mapNotNull { it.amountUsd }.takeIf { it.isNotEmpty() }?.sum()
}

@Immutable
data class LaunchDraft(
    val name: String = "",
    val ticker: String = "",
    val logoUri: String? = null,
    val logoFileName: String? = null,
    val logoError: String? = null,
    val pairSymbol: String = "ETH",
    val pairTokenAddress: String = PairAssetsCatalog.ZERO_ADDRESS,
    val creatorTaxPercent: Double = 0.0,
    val buybackEnabled: Boolean = false,
    val idempotencyKey: String = UUID.randomUUID().toString(),
    val socials: SocialLinks = SocialLinks()
)

enum class WalletTxStatus(val label: String) {
    PENDING("Pending"),
    CONFIRMED("Confirmed"),
    FAILED("Failed")
}

@Immutable
data class WalletActivityRecord(
    val id: String,
    val walletId: String,
    val action: String,
    val tokenTicker: String,
    val amountLabel: String,
    val status: WalletTxStatus,
    val timeLabel: String,
    val txHash: String,
    val errorMessage: String? = null
)

@Immutable
data class LaunchTemplate(
    val id: String,
    val title: String,
    val pairSymbol: String,
    val pairTokenAddress: String = PairAssetsCatalog.ZERO_ADDRESS,
    val creatorTaxPercent: Double,
    val buybackEnabled: Boolean,
    val socials: SocialLinks
)

enum class LaunchStepStatus { PENDING, ACTIVE, COMPLETED, SKIPPED, FAILED }

@Immutable
data class LaunchStep(
    val id: String,
    val title: String,
    val subtitle: String,
    val status: LaunchStepStatus
)

@Immutable
data class LaunchProgressState(
    val isVisible: Boolean = false,
    val isFinished: Boolean = false,
    val isError: Boolean = false,
    val errorMessage: String? = null,
    val walletId: String = "",
    val walletNickname: String = "",
    val tokenName: String = "",
    val ticker: String = "",
    val pairSymbol: String = "ETH",
    val steps: List<LaunchStep> = emptyList(),
    val resultTokenId: String? = null,
    val resultTokenAddress: String = "",
    val resultPoolId: String = "",
    val resultTxHash: String = ""
)

@Immutable
data class PreviewCheckResult(
    val passed: Boolean,
    val message: String,
    val fieldHint: String? = null
)

@Immutable
data class AppSettings(
    val autoSwitchWalletOnExhausted: Boolean = true,
    val autoRelaunchOnExpired: Boolean = false,
    val rpcEndpoints: List<RpcEndpoint> = defaultRpcList(),
    val activeRpcId: String = OFFICIAL_RPC_ID,
    val autoFallbackRpc: Boolean = true,
    val explorerUrl: String = DEFAULT_EXPLORER_URL,
    val pollIntervalSeconds: Int = 3,
    val geckoTerminalEnabled: Boolean = true,
    val coinGeckoEnabled: Boolean = true,
    val coinGeckoApiKey: String = "",
    val dexScreenerEnabled: Boolean = true,
    val priceRefreshInterval: PriceRefreshInterval = PriceRefreshInterval.M1,
    val displayCurrency: DisplayCurrency = DisplayCurrency.USD,
    val otherApiKeys: List<OtherApiKey> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val accentPreset: AccentPreset = AccentPreset.EMERALD,
    val listDensity: ListDensity = ListDensity.COMFORTABLE,
    val notifyLaunchOutcome: Boolean = true,
    val notifyFeeThreshold: Boolean = true,
    val feeThresholdUsd: Double = 50.0,
    val notifyBudgetReset: Boolean = true
) {
    val activeRpc: RpcEndpoint
        get() = rpcEndpoints.firstOrNull { it.id == activeRpcId } ?: rpcEndpoints.first()

    companion object {
        const val OFFICIAL_RPC_ID = "rpc_official_rh"
        const val DEFAULT_RPC_URL = "https://rpc.mainnet.chain.robinhood.com"
        const val DEFAULT_EXPLORER_URL = "https://robinhoodchain.blockscout.com"
        const val ALCHEMY_RPC_PREFIX = "https://robinhood-mainnet.g.alchemy.com/v2/"
        const val CHAIN_ID = 4663
        const val APP_VERSION = "1.6.0 (4663)"

        fun defaultRpcList(): List<RpcEndpoint> = listOf(
            RpcEndpoint(
                id = OFFICIAL_RPC_ID,
                name = "Robinhood Official",
                url = DEFAULT_RPC_URL,
                providerType = RpcProviderType.OFFICIAL
            )
        )
    }
}
