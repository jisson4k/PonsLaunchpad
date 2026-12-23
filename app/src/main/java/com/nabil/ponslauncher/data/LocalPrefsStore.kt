package com.nabil.ponslauncher.data

import android.content.Context
import android.content.SharedPreferences
import com.nabil.ponslauncher.crypto.PonsContractsConfig
import com.nabil.ponslauncher.ui.theme.AccentPreset
import com.nabil.ponslauncher.ui.theme.ListDensity
import com.nabil.ponslauncher.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class LocalPrefsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("pons_launcher_prefs_v2", Context.MODE_PRIVATE)

    fun saveSettings(settings: AppSettings) {
        val obj = JSONObject().apply {
            put("autoSwitchWalletOnExhausted", settings.autoSwitchWalletOnExhausted)
            put("autoRelaunchOnExpired", settings.autoRelaunchOnExpired)
            put("activeRpcId", settings.activeRpcId)
            put("autoFallbackRpc", settings.autoFallbackRpc)
            put("explorerUrl", settings.explorerUrl)
            put("pollIntervalSeconds", settings.pollIntervalSeconds)
            put("geckoTerminalEnabled", settings.geckoTerminalEnabled)
            put("coinGeckoEnabled", settings.coinGeckoEnabled)
            put("coinGeckoApiKey", settings.coinGeckoApiKey)
            put("dexScreenerEnabled", settings.dexScreenerEnabled)
            put("priceRefreshInterval", settings.priceRefreshInterval.name)
            put("displayCurrency", settings.displayCurrency.name)
            val rpcArr = JSONArray()
            settings.rpcEndpoints.forEach { r ->
                rpcArr.put(JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("url", r.url)
                    put("providerType", r.providerType.name)
                    if (r.isHealthy != null) put("isHealthy", r.isHealthy)
                    if (r.latencyMs != null) put("latencyMs", r.latencyMs)
                    if (r.latestBlock != null) put("latestBlock", r.latestBlock)
                    if (r.errorMessage != null) put("errorMessage", r.errorMessage)
                    put("alchemyKeyMasked", r.alchemyKeyMasked)
                })
            }
            put("rpcEndpoints", rpcArr)
            val otherArr = JSONArray()
            settings.otherApiKeys.forEach { k ->
                otherArr.put(JSONObject().apply {
                    put("id", k.id)
                    put("name", k.name)
                    put("keyValue", k.keyValue)
                })
            }
            put("otherApiKeys", otherArr)
            put("themeMode", settings.themeMode.name)
            put("dynamicColor", settings.dynamicColor)
            put("accentPreset", settings.accentPreset.name)
            put("listDensity", settings.listDensity.name)
            put("notifyLaunchOutcome", settings.notifyLaunchOutcome)
            put("notifyFeeThreshold", settings.notifyFeeThreshold)
            put("feeThresholdUsd", settings.feeThresholdUsd)
            put("notifyBudgetReset", settings.notifyBudgetReset)
        }
        prefs.edit().putString(KEY_SETTINGS, obj.toString()).apply()
    }

    fun loadSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return try {
            val o = JSONObject(raw)
            AppSettings(
                autoSwitchWalletOnExhausted = o.optBoolean("autoSwitchWalletOnExhausted", true),
                autoRelaunchOnExpired = o.optBoolean("autoRelaunchOnExpired", false),
                rpcEndpoints = o.optJSONArray("rpcEndpoints")?.let { arr ->
                    buildList {
                        for (i in 0 until arr.length()) {
                            val r = arr.getJSONObject(i)
                            add(
                                RpcEndpoint(
                                    id = r.optString("id", "rpc_$i"),
                                    name = r.optString("name", "RPC"),
                                    url = r.optString("url", AppSettings.DEFAULT_RPC_URL),
                                    providerType = runCatching { RpcProviderType.valueOf(r.optString("providerType")) }
                                        .getOrDefault(RpcProviderType.CUSTOM),
                                    isHealthy = if (r.has("isHealthy") && !r.isNull("isHealthy")) r.optBoolean("isHealthy") else null,
                                    latencyMs = if (r.has("latencyMs") && !r.isNull("latencyMs")) r.optInt("latencyMs") else null,
                                    latestBlock = if (r.has("latestBlock") && !r.isNull("latestBlock")) r.optLong("latestBlock") else null,
                                    errorMessage = r.optString("errorMessage").takeIf { it.isNotBlank() },
                                    alchemyKeyMasked = r.optString("alchemyKeyMasked", "")
                                )
                            )
                        }
                    }
                }?.takeIf { it.isNotEmpty() } ?: AppSettings.defaultRpcList(),
                activeRpcId = o.optString("activeRpcId", AppSettings.OFFICIAL_RPC_ID),
                autoFallbackRpc = o.optBoolean("autoFallbackRpc", true),
                explorerUrl = o.optString("explorerUrl", AppSettings.DEFAULT_EXPLORER_URL),
                pollIntervalSeconds = o.optInt("pollIntervalSeconds", 3),
                geckoTerminalEnabled = o.optBoolean("geckoTerminalEnabled", true),
                coinGeckoEnabled = o.optBoolean("coinGeckoEnabled", true),
                coinGeckoApiKey = o.optString("coinGeckoApiKey", ""),
                dexScreenerEnabled = o.optBoolean("dexScreenerEnabled", true),
                priceRefreshInterval = runCatching { PriceRefreshInterval.valueOf(o.optString("priceRefreshInterval")) }
                    .getOrDefault(PriceRefreshInterval.M1),
                displayCurrency = runCatching { DisplayCurrency.valueOf(o.optString("displayCurrency")) }
                    .getOrDefault(DisplayCurrency.USD),
                otherApiKeys = o.optJSONArray("otherApiKeys")?.let { arr ->
                    buildList {
                        for (i in 0 until arr.length()) {
                            val k = arr.getJSONObject(i)
                            add(OtherApiKey(k.optString("id", "k_$i"), k.optString("name"), k.optString("keyValue")))
                        }
                    }
                } ?: emptyList(),
                themeMode = runCatching { ThemeMode.valueOf(o.optString("themeMode")) }.getOrDefault(ThemeMode.SYSTEM),
                dynamicColor = o.optBoolean("dynamicColor", false),
                accentPreset = runCatching { AccentPreset.valueOf(o.optString("accentPreset")) }.getOrDefault(AccentPreset.EMERALD),
                listDensity = runCatching { ListDensity.valueOf(o.optString("listDensity")) }.getOrDefault(ListDensity.COMFORTABLE),
                notifyLaunchOutcome = o.optBoolean("notifyLaunchOutcome", true),
                notifyFeeThreshold = o.optBoolean("notifyFeeThreshold", true),
                feeThresholdUsd = o.optDouble("feeThresholdUsd", 50.0),
                notifyBudgetReset = o.optBoolean("notifyBudgetReset", true)
            )
        } catch (_: Exception) {
            AppSettings()
        }
    }

    fun saveWallets(wallets: List<WalletAccount>, activeId: String?) {
        val arr = JSONArray()
        wallets.forEach { w ->
            arr.put(JSONObject().apply {
                put("id", w.id)
                put("nickname", w.nickname)
                put("address", w.address)
                put("importType", w.importType.name)
                put("derivationPath", w.derivationPath)
                put("wordCount", w.wordCount)
                put("avatarEmoji", w.avatarEmoji)
                put("avatarColorHex", w.avatarColorHex)
                put("maskedSecretPreview", w.maskedSecretPreview)
                put("apiKeyStatus", w.apiKeyStatus.name)
                put("apiKeyHint", w.apiKeyHint)
            })
        }
        prefs.edit()
            .putString(KEY_WALLETS, arr.toString())
            .putString(KEY_ACTIVE_WALLET, activeId ?: "")
            .apply()
    }

    fun loadWallets(): Pair<List<WalletAccount>, String?> {
        val raw = prefs.getString(KEY_WALLETS, null) ?: return emptyList<WalletAccount>() to null
        return try {
            val arr = JSONArray(raw)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        WalletAccount(
                            id = o.optString("id"),
                            nickname = o.optString("nickname", "Wallet ${i + 1}"),
                            address = o.optString("address"),
                            importType = runCatching { WalletImportType.valueOf(o.optString("importType")) }
                                .getOrDefault(WalletImportType.PRIVATE_KEY),
                            derivationPath = o.optString("derivationPath", WalletAccount.STANDARD_ETH_PATH),
                            wordCount = o.optInt("wordCount", 12),
                            avatarEmoji = o.optString("avatarEmoji", "🚀"),
                            avatarColorHex = o.optLong("avatarColorHex", 0xFF008A20),
                            maskedSecretPreview = o.optString("maskedSecretPreview", ""),
                            apiKeyStatus = runCatching { ApiKeyStatus.valueOf(o.optString("apiKeyStatus")) }
                                .getOrDefault(ApiKeyStatus.NONE),
                            apiKeyHint = o.optString("apiKeyHint", "")
                        )
                    )
                }
            }
            val savedActive = prefs.getString(KEY_ACTIVE_WALLET, null)?.takeIf { it.isNotBlank() }
            val resolvedActive = if (list.any { it.id == savedActive }) savedActive else list.firstOrNull()?.id
            list to resolvedActive
        } catch (_: Exception) {
            emptyList<WalletAccount>() to null
        }
    }

    fun saveDraft(draft: LaunchDraft) {
        val obj = JSONObject().apply {
            put("name", draft.name)
            put("ticker", draft.ticker)
            put("logoUri", draft.logoUri ?: "")
            put("logoFileName", draft.logoFileName ?: "")
            put("pairSymbol", draft.pairSymbol)
            put("pairTokenAddress", draft.pairTokenAddress)
            put("creatorTaxPercent", draft.creatorTaxPercent)
            put("buybackEnabled", draft.buybackEnabled)
            put("idempotencyKey", draft.idempotencyKey)
            put("x", draft.socials.x)
            put("tg", draft.socials.telegram)
            put("discord", draft.socials.discord)
            put("website", draft.socials.website)
            put("farcaster", draft.socials.farcaster)
        }
        prefs.edit().putString(KEY_DRAFT, obj.toString()).apply()
    }

    fun loadDraft(): LaunchDraft {
        val raw = prefs.getString(KEY_DRAFT, null) ?: return LaunchDraft()
        return try {
            val o = JSONObject(raw)
            LaunchDraft(
                name = o.optString("name", ""),
                ticker = o.optString("ticker", ""),
                logoUri = o.optString("logoUri").takeIf { it.isNotBlank() },
                logoFileName = o.optString("logoFileName").takeIf { it.isNotBlank() },
                pairSymbol = o.optString("pairSymbol", "ETH"),
                pairTokenAddress = o.optString("pairTokenAddress", PairAssetsCatalog.ZERO_ADDRESS),
                creatorTaxPercent = o.optDouble("creatorTaxPercent", 0.0),
                buybackEnabled = o.optBoolean("buybackEnabled", false),
                idempotencyKey = o.optString("idempotencyKey").ifBlank { UUID.randomUUID().toString() },
                socials = SocialLinks(
                    x = o.optString("x", ""),
                    telegram = o.optString("tg", ""),
                    discord = o.optString("discord", ""),
                    website = o.optString("website", ""),
                    farcaster = o.optString("farcaster", "")
                )
            )
        } catch (_: Exception) {
            LaunchDraft()
        }
    }

    fun saveClaimHistory(items: List<ClaimRecord>) {
        val arr = JSONArray()
        items.take(500).forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id)
                put("tokenId", c.tokenId)
                put("walletId", c.walletId)
                put("timestampMillis", c.timestampMillis)
                put("dateLabel", c.dateLabel)
                put("amountAsset", c.amountAsset)
                put("assetSymbol", c.assetSymbol)
                if (c.amountUsd != null) put("amountUsd", c.amountUsd)
                put("txHash", c.txHash)
            })
        }
        prefs.edit().putString(KEY_CLAIM_HISTORY, arr.toString()).apply()
    }

    fun loadClaimHistory(): List<ClaimRecord> {
        val raw = prefs.getString(KEY_CLAIM_HISTORY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ClaimRecord(
                            id = o.optString("id"),
                            tokenId = o.optString("tokenId"),
                            walletId = o.optString("walletId"),
                            timestampMillis = o.optLong("timestampMillis", 0L),
                            dateLabel = o.optString("dateLabel"),
                            amountAsset = o.optDouble("amountAsset", 0.0),
                            assetSymbol = o.optString("assetSymbol"),
                            amountUsd = if (o.has("amountUsd") && !o.isNull("amountUsd")) o.optDouble("amountUsd") else null,
                            txHash = o.optString("txHash")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveWalletActivity(items: List<WalletActivityRecord>) {
        val arr = JSONArray()
        items.take(200).forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("walletId", r.walletId)
                put("action", r.action)
                put("tokenTicker", r.tokenTicker)
                put("amountLabel", r.amountLabel)
                put("status", r.status.name)
                put("timeLabel", r.timeLabel)
                put("txHash", r.txHash)
                put("errorMessage", r.errorMessage ?: "")
            })
        }
        prefs.edit().putString(KEY_WALLET_ACTIVITY, arr.toString()).apply()
    }

    fun loadWalletActivity(): List<WalletActivityRecord> {
        val raw = prefs.getString(KEY_WALLET_ACTIVITY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        WalletActivityRecord(
                            id = o.optString("id"),
                            walletId = o.optString("walletId"),
                            action = o.optString("action"),
                            tokenTicker = o.optString("tokenTicker"),
                            amountLabel = o.optString("amountLabel"),
                            status = runCatching { WalletTxStatus.valueOf(o.optString("status")) }
                                .getOrDefault(WalletTxStatus.PENDING),
                            timeLabel = o.optString("timeLabel"),
                            txHash = o.optString("txHash"),
                            errorMessage = o.optString("errorMessage").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveQuoteAssetsCache(assets: List<PairAsset>) {
        val arr = JSONArray()
        assets.forEach { a ->
            arr.put(JSONObject().apply {
                put("symbol", a.symbol)
                put("name", a.name)
                put("address", a.address)
                put("decimals", a.decimals)
                put("category", a.category.name)
                put("badgeColorHex", a.badgeColorHex)
                if (!a.iconUrl.isNullOrBlank()) put("iconUrl", a.iconUrl)
            })
        }
        val root = JSONObject().apply {
            put("fetchedAt", System.currentTimeMillis())
            put("assets", arr)
        }
        prefs.edit().putString(KEY_QUOTE_ASSETS_CACHE, root.toString()).apply()
    }

    fun loadQuoteAssetsCache(): Pair<List<PairAsset>, Boolean> {
        val raw = prefs.getString(KEY_QUOTE_ASSETS_CACHE, null) ?: return emptyList<PairAsset>() to false
        return try {
            val root = JSONObject(raw)
            val fetchedAt = root.optLong("fetchedAt", 0L)
            val isFresh = (System.currentTimeMillis() - fetchedAt) < CACHE_24H_MS
            val arr = root.optJSONArray("assets") ?: return emptyList<PairAsset>() to false
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        PairAsset(
                            symbol = o.optString("symbol"),
                            name = o.optString("name"),
                            address = o.optString("address", PairAssetsCatalog.ZERO_ADDRESS),
                            decimals = o.optInt("decimals", 18),
                            category = runCatching { PairCategory.valueOf(o.optString("category")) }
                                .getOrDefault(PairCategory.CRYPTO),
                            badgeColorHex = o.optLong("badgeColorHex", 0xFF546E7A),
                            usdPrice = null,
                            iconUrl = o.optString("iconUrl").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
            list to isFresh
        } catch (_: Exception) {
            emptyList<PairAsset>() to false
        }
    }

    fun saveResolvedContracts(contracts: PonsContractsConfig.ResolvedContracts) {
        val obj = JSONObject().apply {
            put("memeHook", contracts.memeHook)
            put("feeEscrow", contracts.feeEscrow)
            put("buybackVault", contracts.buybackVault)
            put("locker", contracts.locker)
            put("resolvedAtMillis", contracts.resolvedAtMillis)
        }
        prefs.edit().putString(KEY_RESOLVED_CONTRACTS, obj.toString()).apply()
    }

    fun loadResolvedContracts(): PonsContractsConfig.ResolvedContracts? {
        val raw = prefs.getString(KEY_RESOLVED_CONTRACTS, null) ?: return null
        return try {
            val o = JSONObject(raw)
            PonsContractsConfig.ResolvedContracts(
                memeHook = o.optString("memeHook"),
                feeEscrow = o.optString("feeEscrow"),
                buybackVault = o.optString("buybackVault"),
                locker = o.optString("locker"),
                resolvedAtMillis = o.optLong("resolvedAtMillis", 0L)
            ).takeIf { it.isReady }
        } catch (_: Exception) {
            null
        }
    }

    fun saveFavorites(symbols: Set<String>) {
        prefs.edit().putStringSet(KEY_FAVORITES, symbols).apply()
    }

    fun loadFavorites(): Set<String> =
        prefs.getStringSet(KEY_FAVORITES, null)?.toSet() ?: emptySet()

    fun saveLastPair(symbol: String) {
        prefs.edit().putString(KEY_LAST_PAIR, symbol).apply()
    }

    fun loadLastPair(fallback: String): String =
        prefs.getString(KEY_LAST_PAIR, fallback) ?: fallback

    fun saveTemplates(templates: List<LaunchTemplate>) {
        val arr = JSONArray()
        templates.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("pairSymbol", t.pairSymbol)
                put("pairTokenAddress", t.pairTokenAddress)
                put("creatorTaxPercent", t.creatorTaxPercent)
                put("buybackEnabled", t.buybackEnabled)
                put("x", t.socials.x)
                put("tg", t.socials.telegram)
                put("discord", t.socials.discord)
                put("website", t.socials.website)
                put("farcaster", t.socials.farcaster)
            })
        }
        prefs.edit().putString(KEY_TEMPLATES, arr.toString()).apply()
    }

    fun loadTemplates(): List<LaunchTemplate> {
        val raw = prefs.getString(KEY_TEMPLATES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        LaunchTemplate(
                            id = o.optString("id", "tpl_$i"),
                            title = o.optString("title", "Template ${i + 1}"),
                            pairSymbol = o.optString("pairSymbol", "ETH"),
                            pairTokenAddress = o.optString("pairTokenAddress", PairAssetsCatalog.ZERO_ADDRESS),
                            creatorTaxPercent = o.optDouble("creatorTaxPercent", 0.0),
                            buybackEnabled = o.optBoolean("buybackEnabled", false),
                            socials = SocialLinks(
                                x = o.optString("x", ""),
                                telegram = o.optString("tg", ""),
                                discord = o.optString("discord", ""),
                                website = o.optString("website", ""),
                                farcaster = o.optString("farcaster", "")
                            )
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun exportConfigJson(settings: AppSettings, templates: List<LaunchTemplate>, wallets: List<WalletAccount>): String {
        val root = JSONObject()
        root.put("version", AppSettings.APP_VERSION)
        root.put("autoSwitchWalletOnExhausted", settings.autoSwitchWalletOnExhausted)
        root.put("rpcUrl", settings.activeRpc.url)
        root.put("explorerUrl", settings.explorerUrl)
        root.put("pollIntervalSeconds", settings.pollIntervalSeconds)
        root.put("priceRefreshInterval", settings.priceRefreshInterval.name)
        root.put("displayCurrency", settings.displayCurrency.name)
        root.put("themeMode", settings.themeMode.name)
        root.put("accentPreset", settings.accentPreset.name)
        val wArr = JSONArray()
        wallets.forEach { w ->
            wArr.put(JSONObject().apply {
                put("nickname", w.nickname)
                put("address", w.address)
                put("importType", w.importType.name)
                put("hasApiKey", w.apiKeyStatus == ApiKeyStatus.LINKED)
            })
        }
        root.put("wallets", wArr)
        val arr = JSONArray()
        templates.forEach { t ->
            arr.put(JSONObject().apply {
                put("title", t.title)
                put("pairSymbol", t.pairSymbol)
                put("creatorTaxPercent", t.creatorTaxPercent)
                put("buybackEnabled", t.buybackEnabled)
            })
        }
        root.put("templates", arr)
        return root.toString(2)
    }

    fun exportHistoryCsv(tokens: List<LaunchedToken>, wallets: List<WalletAccount>): String {
        val sb = StringBuilder()
        sb.appendLine("wallet,name,ticker,pair,status,launched_at,creator_tax_pct,buyback,token_address,pool_id,gas_usd,pending_sweep_asset,claimed_asset")
        tokens.forEach { t ->
            val wName = wallets.firstOrNull { it.id == t.walletId }?.nickname ?: "Unknown"
            sb.appendLine(
                listOf(
                    "\"${wName.replace("\"", "\"\"")}\"",
                    "\"${t.name.replace("\"", "\"\"")}\"",
                    t.ticker,
                    t.pairSymbol,
                    t.status.label,
                    "\"${t.launchedDateLabel}\"",
                    String.format("%.2f", t.creatorTaxPercent),
                    t.buybackEnabled,
                    t.tokenAddress,
                    t.poolId,
                    t.gasCostUsd?.let { String.format("%.4f", it) } ?: "",
                    t.pendingSweepTotalAsset?.let { String.format("%.6f", it) } ?: "",
                    String.format("%.6f", t.claimedAsset)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun clearDraftAndCache() {
        prefs.edit()
            .remove(KEY_DRAFT)
            .remove(KEY_QUOTE_ASSETS_CACHE)
            .remove(KEY_RESOLVED_CONTRACTS)
            .apply()
    }

    companion object {
        private const val CACHE_24H_MS = 24L * 60L * 60L * 1000L
        private const val KEY_SETTINGS = "settings_json"
        private const val KEY_WALLETS = "wallets_json_v2"
        private const val KEY_ACTIVE_WALLET = "active_wallet_id"
        private const val KEY_DRAFT = "draft_json"
        private const val KEY_FAVORITES = "favorite_pairs"
        private const val KEY_LAST_PAIR = "last_pair_symbol"
        private const val KEY_TEMPLATES = "templates_json"
        private const val KEY_WALLET_ACTIVITY = "wallet_activity_json"
        private const val KEY_CLAIM_HISTORY = "claim_history_json"
        private const val KEY_QUOTE_ASSETS_CACHE = "quote_assets_cache_json_v2" // v1 cache held blank addresses
        private const val KEY_RESOLVED_CONTRACTS = "resolved_contracts_json"
    }
}
