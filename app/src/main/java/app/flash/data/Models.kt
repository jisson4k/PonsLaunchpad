package app.flash.data

import androidx.compose.runtime.Immutable
import java.math.BigInteger

enum class AppTab(val label: String) {
    DISCOVER("Discover"),
    WALLET("Wallet"),
    ACTIVITY("Activity")
}

enum class ChainFamily { EVM, SOLANA, SUI }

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
    val uniV4PoolManager: String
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

enum class FlashStrategy(val label: String, val summary: String) {
    ARBITRAGE("Arbitrage", "Borrow, buy on route A, sell on route B, repay."),
    TRIANGULAR_ARB("Triangular Arbitrage", "Borrow A, swap A → B → C → A, repay."),
    LIQUIDATION("Liquidation", "Borrow debt asset, liquidate, swap seized collateral, repay."),
    COLLATERAL_SWAP("Collateral Swap", "Swap a position's collateral asset atomically."),
    DEBT_SWAP("Debt Swap", "Swap a position's debt asset atomically."),
    REFINANCE("Refinance", "Move a position between lending protocols in one tx."),
    LEVERAGE("Leverage Up / Down", "Loop or unwind collateral and debt in one tx."),
    CLOSE_POSITION("Close Position", "Flash-repay all debt, withdraw collateral, swap, repay."),
    CUSTOM("Custom Steps", "Arrange ordered swap, supply, borrow, repay, withdraw, liquidate steps.")
}

enum class CustomStepKind(val label: String) {
    SWAP("Swap"),
    SUPPLY("Supply"),
    BORROW("Borrow"),
    REPAY("Repay"),
    WITHDRAW("Withdraw"),
    LIQUIDATE("Liquidate")
}

@Immutable
data class CustomFlashStep(
    val id: String,
    val kind: CustomStepKind,
    val protocol: String,
    val tokenIn: String,
    val tokenOut: String,
    val amount: String
)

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
    val solanaAddress: String = "",
    val suiAddress: String = "",
    val evmPath: String = "m/44'/60'/0'/0/0",
    val solanaPath: String = "m/44'/501'/0'/0'",
    val suiPath: String = "m/44'/784'/0'/0'/0'"
) {
    val hasSeedDerivedChains: Boolean
        get() = solanaAddress.isNotBlank() && suiAddress.isNotBlank()
}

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
data class ArbitrageOpportunity(
    val id: String,
    val chainId: String,
    val pairLabel: String,
    val tokenInAddress: String,
    val tokenInSymbol: String,
    val tokenInDecimals: Int,
    val tokenOutAddress: String,
    val tokenOutSymbol: String,
    val tokenOutDecimals: Int,
    val amountInHuman: String,
    val routeABuy: String,
    val routeBSell: String,
    val routeAOutHuman: Double,
    val routeBOutHuman: Double,
    val grossDiffUsd: Double,
    val estLoanFeeUsd: Double,
    val estGasUsd: Double,
    val netProfitUsd: Double,
    val fetchedAtMs: Long = System.currentTimeMillis()
)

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
data class LendingPosition(
    val id: String,
    val chainId: String,
    val protocol: String,
    val poolAddress: String,
    val totalCollateralUsd: Double,
    val totalDebtUsd: Double,
    val availableBorrowsUsd: Double,
    val currentLiquidationThresholdPct: Double,
    val ltvPct: Double,
    val healthFactor: Double,
    val collateralSymbol: String = "Multi-asset",
    val debtSymbol: String = "Multi-asset",
    val collateralAssetAddress: String = "",
    val debtAssetAddress: String = "",
    val isAaveFork: Boolean = true,
    val marketId: String = ""
)

@Immutable
data class FlashSimulationResult(
    val isSuccess: Boolean,
    val grossProfitToken: Double = 0.0,
    val grossProfitUsd: Double = 0.0,
    val loanFeeToken: Double = 0.0,
    val loanFeeUsd: Double = 0.0,
    val swapFeeUsd: Double = 0.0,
    val priceImpactPct: Double = 0.0,
    val gasFeeToken: Double = 0.0,
    val gasFeeUsd: Double = 0.0,
    val netProfitToken: Double = 0.0,
    val netProfitUsd: Double = 0.0,
    val assetSymbol: String = "",
    val revertReason: String? = null,
    val routeSummary: String = "",
    val simulatedOnChain: Boolean = false,
    val simulatedBlock: Long = 0L,
    val executorAddress: String = "",
    val calldataHex: String = "",
    val gasLimit: BigInteger = BigInteger.ZERO,
    val quotePreviewText: String = "",
    val unallowlistedTarget: String? = null,
    val stepDescriptions: List<String> = emptyList(),
    val profitRecipient: String = "",
    val liquidityNote: String? = null,
    val approvals: List<FlashApproval> = emptyList()
)

/** An approval (ERC-20 approve, Aave aToken approve, approveDelegation, Permit2) needed before a main tx. */
@Immutable
data class FlashApproval(
    val kind: String,
    val target: String,
    val token: String,
    val spender: String,
    val amountRaw: BigInteger,
    val label: String
)

enum class DealStatus { RUNNING, SENT, FAILED }

@Immutable
data class DealExecResult(
    val status: DealStatus,
    val message: String,
    val txHash: String = "",
    val explorerUrl: String = ""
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
    val minProfitUsd: Double = 0.0,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val loanSizeUsd: Double = 100.0,
    val autoRefreshSec: Int = 12,
    val scanDepth: Int = 3,
    val chainOverrides: Map<String, ChainOverride> = emptyMap(),
    val appIconVariant: String = "navy",
    val headerChainId: String = "eth",
    /** Trade mode: false = Auto (loan ladder, auto slippage, auto profit floor); true = Manual (loanSizeUsd, defaultSlippagePct, minProfitUsd applied flash-wide). */
    val tradeManual: Boolean = false,
    /** Deals the owner starred: pinned at the top and alerted when they turn green. */
    val starredDealIds: Set<String> = emptySet()
) {
    fun rpcUrlFor(chain: ChainSpec): String =
        customRpcByChain[chain.id]?.trim()?.takeIf { it.startsWith("http") } ?: chain.defaultRpcUrl

    companion object {
        const val APP_VERSION = "1.1.4"
        const val VERSION_CODE = 10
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
    val priceImpactPct: Double = 0.0
)

/** Deep-link payload sent from Discover or Positions into Tab 2 (Flash). */
@Immutable
data class FlashPrefill(
    val chainId: String,
    val strategy: FlashStrategy,
    val tokenInAddress: String = "",
    val tokenInSymbol: String = "",
    val tokenOutAddress: String = "",
    val tokenOutSymbol: String = "",
    val amountHuman: String = "",
    val borrowerAddress: String = "",
    val protocolAddress: String = "",
    val note: String = "",
    val nonce: Long = System.currentTimeMillis()
)
