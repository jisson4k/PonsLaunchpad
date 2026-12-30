package app.flash.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class LocalPrefsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("pons_flash_prefs_v2", Context.MODE_PRIVATE)

    fun saveSettings(settings: FlashSettings) {
        val obj = JSONObject().apply {
            put("enabledChains", JSONArray(settings.enabledChainIds.toList()))
            val rpcObj = JSONObject()
            settings.customRpcByChain.forEach { (k, v) -> rpcObj.put(k, v) }
            put("customRpcByChain", rpcObj)
            put("defaultSlippagePct", settings.defaultSlippagePct)
            put("minProfitUsd", settings.minProfitUsd)
            put("themeMode", settings.themeMode.name)
            put("loanSizeUsd", settings.loanSizeUsd)
            put("autoRefreshSec", settings.autoRefreshSec)
            put("scanDepth", settings.scanDepth)
            put("appIconVariant", settings.appIconVariant)
            put("headerChainId", settings.headerChainId)
            put("tradeManual", settings.tradeManual)
            put("starredDealIds", JSONArray(settings.starredDealIds.toList()))
            val ovObj = JSONObject()
            settings.chainOverrides.forEach { (cid, o) ->
                ovObj.put(cid, JSONObject().apply {
                    o.enabled?.let { put("enabled", it) }
                    o.loanSizeUsd?.let { put("loanSizeUsd", it) }
                    o.minNetUsd?.let { put("minNetUsd", it) }
                    o.slippagePct?.let { put("slippagePct", it) }
                    o.maxGasGwei?.let { put("maxGasGwei", it) }
                    o.autoRefreshSec?.let { put("autoRefreshSec", it) }
                    o.scanDepth?.let { put("scanDepth", it) }
                    o.lendersAllowed?.let { put("lendersAllowed", JSONArray(it.toList())) }
                    o.dexSourcesAllowed?.let { put("dexSourcesAllowed", JSONArray(it.toList())) }
                })
            }
            put("chainOverrides", ovObj)
        }
        prefs.edit().putString(KEY_SETTINGS, obj.toString()).apply()
    }

    fun loadSettings(): FlashSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return FlashSettings()
        return runCatching {
            val o = JSONObject(raw)
            val enabled = buildSet {
                val arr = o.optJSONArray("enabledChains")
                if (arr != null) {
                    for (i in 0 until arr.length()) add(arr.optString(i))
                }
            }.ifEmpty { FlashSettings().enabledChainIds }
            val rpcs = buildMap {
                val ro = o.optJSONObject("customRpcByChain")
                ro?.keys()?.forEach { k ->
                    val v = ro.optString(k).trim()
                    if (v.isNotEmpty()) put(k, v)
                }
            }
            FlashSettings(
                enabledChainIds = enabled,
                customRpcByChain = rpcs,
                defaultSlippagePct = o.optDouble("defaultSlippagePct", 0.5),
                minProfitUsd = o.optDouble("minProfitUsd", 0.0),
                themeMode = runCatching { AppThemeMode.valueOf(o.optString("themeMode")) }
                    .getOrDefault(AppThemeMode.SYSTEM),
                loanSizeUsd = o.optDouble("loanSizeUsd", 100.0).takeIf { it.isFinite() && it > 0.0 } ?: 100.0,
                autoRefreshSec = o.optInt("autoRefreshSec", 12).coerceIn(5, 600),
                scanDepth = o.optInt("scanDepth", 3).coerceIn(1, 12),
                chainOverrides = parseOverrides(o.optJSONObject("chainOverrides")),
                appIconVariant = o.optString("appIconVariant", "navy").takeIf { it.isNotBlank() } ?: "navy",
                headerChainId = o.optString("headerChainId", "eth").takeIf { it.isNotBlank() } ?: "eth",
                tradeManual = o.optBoolean("tradeManual", false),
                starredDealIds = o.optJSONArray("starredDealIds")?.let { arr -> (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.toSet() } ?: emptySet()
            )
        }.getOrDefault(FlashSettings())
    }

    private fun parseOverrides(obj: JSONObject?): Map<String, ChainOverride> {
        if (obj == null) return emptyMap()
        return buildMap {
            obj.keys().forEach { cid ->
                val o = obj.optJSONObject(cid) ?: return@forEach
                fun set(name: String): Set<String>? {
                    val arr = o.optJSONArray(name) ?: return null
                    return buildSet { for (i in 0 until arr.length()) add(arr.optString(i)) }
                }
                put(
                    cid,
                    ChainOverride(
                        enabled = if (o.has("enabled")) o.optBoolean("enabled") else null,
                        loanSizeUsd = if (o.has("loanSizeUsd")) o.optDouble("loanSizeUsd").takeIf { it.isFinite() && it > 0.0 } else null,
                        minNetUsd = if (o.has("minNetUsd")) o.optDouble("minNetUsd").takeIf { it.isFinite() && it >= 0.0 } else null,
                        slippagePct = if (o.has("slippagePct")) o.optDouble("slippagePct").takeIf { it.isFinite() && it > 0.0 } else null,
                        maxGasGwei = if (o.has("maxGasGwei")) o.optDouble("maxGasGwei").takeIf { it.isFinite() && it > 0.0 } else null,
                        autoRefreshSec = if (o.has("autoRefreshSec")) o.optInt("autoRefreshSec") else null,
                        scanDepth = if (o.has("scanDepth")) o.optInt("scanDepth") else null,
                        lendersAllowed = set("lendersAllowed"),
                        dexSourcesAllowed = set("dexSourcesAllowed")
                    )
                )
            }
        }
    }

    fun saveWallets(wallets: List<MultiChainWallet>, activeWalletId: String?) {
        val arr = JSONArray()
        wallets.forEach { w ->
            arr.put(JSONObject().apply {
                put("id", w.id)
                put("nickname", w.nickname)
                put("importKind", w.importKind.name)
                put("evmAddress", w.evmAddress)
                put("solanaAddress", w.solanaAddress)
                put("suiAddress", w.suiAddress)
                put("evmPath", w.evmPath)
                put("solanaPath", w.solanaPath)
                put("suiPath", w.suiPath)
            })
        }
        prefs.edit()
            .putString(KEY_WALLETS, arr.toString())
            .putString(KEY_ACTIVE_WALLET, activeWalletId.orEmpty())
            .apply()
    }

    fun loadWallets(): Pair<List<MultiChainWallet>, String?> {
        val raw = prefs.getString(KEY_WALLETS, null) ?: return emptyList<MultiChainWallet>() to null
        return runCatching {
            val arr = JSONArray(raw)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        MultiChainWallet(
                            id = o.optString("id"),
                            nickname = o.optString("nickname", "Wallet ${i + 1}"),
                            importKind = runCatching { WalletImportKind.valueOf(o.optString("importKind")) }
                                .getOrDefault(WalletImportKind.SEED_12),
                            evmAddress = o.optString("evmAddress"),
                            solanaAddress = o.optString("solanaAddress"),
                            suiAddress = o.optString("suiAddress"),
                            evmPath = o.optString("evmPath", "m/44'/60'/0'/0/0"),
                            solanaPath = o.optString("solanaPath", "m/44'/501'/0'/0'"),
                            suiPath = o.optString("suiPath", "m/44'/784'/0'/0'/0'")
                        )
                    )
                }
            }
            val savedActive = prefs.getString(KEY_ACTIVE_WALLET, null)?.takeIf { it.isNotBlank() }
            val resolved = if (list.any { it.id == savedActive }) savedActive else list.firstOrNull()?.id
            list to resolved
        }.getOrDefault(emptyList<MultiChainWallet>() to null)
    }

    fun saveExecutors(executors: Map<String, String>) {
        val obj = JSONObject()
        executors.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_EXECUTORS, obj.toString()).apply()
    }

    fun loadExecutors(): Map<String, String> {
        val raw = prefs.getString(KEY_EXECUTORS, null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            buildMap {
                o.keys().forEach { k ->
                    val v = o.optString(k).trim()
                    if (v.isNotEmpty()) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveActivity(items: List<ActivityRecord>) {
        val arr = JSONArray()
        items.take(500).forEach { a ->
            arr.put(JSONObject().apply {
                put("id", a.id)
                put("walletId", a.walletId)
                put("chainId", a.chainId)
                put("strategyOrAction", a.strategyOrAction)
                put("summary", a.summary)
                put("status", a.status.name)
                put("txHash", a.txHash)
                put("explorerUrl", a.explorerUrl)
                if (a.realizedNetUsd != null) put("realizedNetUsd", a.realizedNetUsd)
                if (a.gasPaidLabel != null) put("gasPaidLabel", a.gasPaidLabel)
                if (a.errorReason != null) put("errorReason", a.errorReason)
                put("timestampMillis", a.timestampMillis)
            })
        }
        prefs.edit().putString(KEY_ACTIVITY, arr.toString()).apply()
    }

    fun loadActivity(): List<ActivityRecord> {
        val raw = prefs.getString(KEY_ACTIVITY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ActivityRecord(
                            id = o.optString("id"),
                            walletId = o.optString("walletId"),
                            chainId = o.optString("chainId"),
                            strategyOrAction = o.optString("strategyOrAction"),
                            summary = o.optString("summary"),
                            status = runCatching { TxStatus.valueOf(o.optString("status")) }
                                .getOrDefault(TxStatus.PENDING),
                            txHash = o.optString("txHash"),
                            explorerUrl = o.optString("explorerUrl"),
                            realizedNetUsd = if (o.has("realizedNetUsd") && !o.isNull("realizedNetUsd")) o.optDouble("realizedNetUsd") else null,
                            gasPaidLabel = o.optString("gasPaidLabel").takeIf { it.isNotBlank() },
                            errorReason = o.optString("errorReason").takeIf { it.isNotBlank() },
                            timestampMillis = o.optLong("timestampMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomTokens(tokens: List<TokenSpec>) {
        val arr = JSONArray()
        tokens.forEach { t ->
            arr.put(JSONObject().apply {
                put("chainId", t.chainId)
                put("symbol", t.symbol)
                put("name", t.name)
                put("address", t.address)
                put("decimals", t.decimals)
                put("isStable", t.isStable)
            })
        }
        prefs.edit().putString(KEY_CUSTOM_TOKENS, arr.toString()).apply()
    }

    fun loadCustomTokens(): List<TokenSpec> {
        val raw = prefs.getString(KEY_CUSTOM_TOKENS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        TokenSpec(
                            chainId = o.optString("chainId"),
                            symbol = o.optString("symbol"),
                            name = o.optString("name"),
                            address = o.optString("address"),
                            decimals = o.optInt("decimals", 18),
                            isStable = o.optBoolean("isStable", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val KEY_SETTINGS = "flash_settings_json"
        private const val KEY_WALLETS = "flash_wallets_json"
        private const val KEY_ACTIVE_WALLET = "flash_active_wallet_id"
        private const val KEY_EXECUTORS = "flash_executors_json"
        private const val KEY_ACTIVITY = "flash_activity_json"
        private const val KEY_CUSTOM_TOKENS = "flash_custom_tokens_json"
    }
}
