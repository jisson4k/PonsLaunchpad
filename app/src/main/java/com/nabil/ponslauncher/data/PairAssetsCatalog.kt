package com.nabil.ponslauncher.data

import java.util.Locale

/**
 * Dynamic pair asset store populated strictly from GET /v1/quote-assets (cached 24h).
 * Zero hardcoded pair assets or prices.
 */
object PairAssetsCatalog {
    const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"

    @Volatile
    var assets: List<PairAsset> = emptyList()
        private set

    fun updateFromCacheOrApi(list: List<PairAsset>) {
        assets = list
    }

    fun bySymbol(symbol: String): PairAsset? =
        assets.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }

    fun byAddress(address: String?): PairAsset? {
        if (address.isNullOrBlank()) return null
        return assets.firstOrNull { it.address.equals(address, ignoreCase = true) }
    }

    fun fromDto(dto: PonsQuoteAssetDto): PairAsset {
        val cat = when (dto.category?.lowercase(Locale.US)) {
            "stock", "stocks", "etf", "etfs", "rwa", "equity", "equities" -> PairCategory.STOCKS_ETFS
            "community", "meme", "memes" -> PairCategory.COMMUNITY
            else -> PairCategory.CRYPTO
        }
        val color = when (dto.symbol.uppercase(Locale.US)) {
            "ETH", "WETH" -> 0xFF627EEA
            "USDG", "USDC", "USDT" -> 0xFF008A20
            "WBTC", "BTC", "CBBTC" -> 0xFFF7931A
            else -> when (cat) {
                PairCategory.STOCKS_ETFS -> 0xFF1565C0
                PairCategory.COMMUNITY -> 0xFFE65100
                PairCategory.CRYPTO -> 0xFF546E7A
            }
        }
        return PairAsset(
            symbol = dto.symbol.uppercase(Locale.US),
            name = dto.name,
            address = dto.address.ifBlank { ZERO_ADDRESS },
            decimals = dto.decimals,
            category = cat,
            badgeColorHex = color,
            usdPrice = null,
            iconUrl = dto.logoUrl
        )
    }
}
