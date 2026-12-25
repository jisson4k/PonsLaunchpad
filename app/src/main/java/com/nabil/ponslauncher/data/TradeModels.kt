package com.nabil.ponslauncher.data

import androidx.compose.runtime.Immutable
import java.math.BigInteger

enum class TradeSide { BUY, SELL }

enum class TradeStepStatus { WAITING, RUNNING, DONE, FAILED, SKIPPED }

@Immutable
data class TradeStep(val id: String, val title: String, val status: TradeStepStatus, val detail: String = "")

/** Everything read from chain for one token. Nothing here is guessed. */
@Immutable
data class TradeTokenInfo(
    val tokenAddress: String,
    val name: String,
    val symbol: String,
    val decimals: Int,
    val logoUrl: String? = null,
    val supported: Boolean,
    val unsupportedReason: String? = null,
    val pairToken: String = PairAssetsCatalog.ZERO_ADDRESS,
    val pairSymbol: String = "ETH",
    val pairDecimals: Int = 18,
    val hook: String? = null,
    val fee: Int = 0,
    val tickSpacing: Int = 0,
    val poolIdHex: String? = null,
    val creatorTaxBps: Int? = null,
    val hookFeeBps: Int? = null,
    /** Token price in pair units, from StateView slot0. */
    val priceInPair: Double? = null,
    val pairUsdPrice: Double? = null,
    val tokenBalanceWei: BigInteger = BigInteger.ZERO,
    val pairBalanceWei: BigInteger = BigInteger.ZERO,
    val ethBalanceWei: BigInteger = BigInteger.ZERO
) {
    val isEthPair: Boolean get() = pairToken.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true)
}

@Immutable
data class TradeQuote(
    val side: TradeSide,
    val amountInWei: BigInteger,
    val amountOutWei: BigInteger,
    val minOutWei: BigInteger,
    val snipeTaxBps: Int
)

@Immutable
data class TradeUiState(
    val open: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val info: TradeTokenInfo? = null,
    val side: TradeSide = TradeSide.BUY,
    val amountText: String = "",
    val slippageText: String = "5",
    val quoting: Boolean = false,
    val quote: TradeQuote? = null,
    val quoteError: String? = null,
    val submitting: Boolean = false,
    val steps: List<TradeStep> = emptyList(),
    val txHash: String? = null,
    val resultMessage: String? = null
)

@Immutable
data class SendAsset(
    val symbol: String,
    val address: String, // zero address = native ETH
    val decimals: Int,
    val balanceWei: BigInteger
) {
    val isNative: Boolean get() = address.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true)
}

@Immutable
data class SendUiState(
    val open: Boolean = false,
    val loadingAssets: Boolean = false,
    val assets: List<SendAsset> = emptyList(),
    val selectedAddress: String = PairAssetsCatalog.ZERO_ADDRESS,
    val customTokenText: String = "",
    val recipientText: String = "",
    val amountText: String = "",
    val error: String? = null,
    val submitting: Boolean = false,
    val txHash: String? = null,
    val resultMessage: String? = null
) {
    val selected: SendAsset? get() = assets.firstOrNull { it.address.equals(selectedAddress, ignoreCase = true) }
}

/** A priced route through Uniswap v4 pools (hookless pools and Pons pools), read from chain. */
@Immutable
data class SwapRoute(
    val currencyIn: String,
    val hops: List<com.nabil.ponslauncher.crypto.TradeAbi.PathHop>,
    val amountInWei: BigInteger,
    val amountOutWei: BigInteger,
    val minOutWei: BigInteger,
    val label: String,
    val snipeTaxBps: Int
)

@Immutable
data class SwapUiState(
    val open: Boolean = false,
    val assets: List<SendAsset> = emptyList(),
    val loadingAssets: Boolean = false,
    val fromAddress: String = PairAssetsCatalog.ZERO_ADDRESS,
    val toAddress: String? = null,
    val pickerFor: String? = null, // "from" | "to" | null
    val pickerQuery: String = "",
    val amountText: String = "",
    val slippageText: String = "1",
    val quoting: Boolean = false,
    val route: SwapRoute? = null,
    val quoteError: String? = null,
    val submitting: Boolean = false,
    val steps: List<TradeStep> = emptyList(),
    val txHash: String? = null,
    val resultMessage: String? = null,
    val error: String? = null
) {
    val from: SendAsset? get() = assets.firstOrNull { it.address.equals(fromAddress, ignoreCase = true) }
    val to: SendAsset? get() = toAddress?.let { a -> assets.firstOrNull { it.address.equals(a, ignoreCase = true) } }
}

@Immutable
data class HoldingsState(
    val loading: Boolean = false,
    val items: List<SendAsset> = emptyList(),
    val usdByAddress: Map<String, Double> = emptyMap(),
    val error: String? = null
)
