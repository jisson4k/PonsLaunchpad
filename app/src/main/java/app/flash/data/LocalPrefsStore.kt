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
            put("themeMode", settings.themeMode.name)
            put("appIconVariant", settings.appIconVariant)
            put("autoFlashEnabled", settings.autoFlashEnabled)
            put("autoFlashUserStopped", settings.autoFlashUserStopped)
            put("backgroundMode", settings.backgroundMode)
            put("executionMode", settings.executionMode.name)
            put("manualLoanSizeUsd", settings.manualLoanSizeUsd)
            put("manualSlippageBps", settings.manualSlippageBps)
            put("manualMinNetUsd", settings.manualMinNetUsd)
            put("strategyChip", settings.strategyChip.name)
            put("enabledStrategies", org.json.JSONArray().apply { settings.enabledStrategies.forEach { put(it.name) } })
            put("starredDealIds", JSONArray(settings.starredDealIds.toList()))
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
            val stars = buildSet {
                val arr = o.optJSONArray("starredDealIds")
                if (arr != null) for (i in 0 until arr.length()) add(arr.optString(i))
            }
            FlashSettings(
                enabledChainIds = enabled,
                customRpcByChain = rpcs,
                themeMode = runCatching { AppThemeMode.valueOf(o.optString("themeMode")) }
                    .getOrDefault(AppThemeMode.SYSTEM),
                appIconVariant = o.optString("appIconVariant", "navy").takeIf { it.isNotBlank() } ?: "navy",
                // W3.1: Auto Flash is ON by default. A stored OFF is only trusted when the owner
                // explicitly stopped it (autoFlashUserStopped). Older builds wrote OFF without that
                // flag; such a value is reset to ON on load so updates never leave Auto Flash off.
                autoFlashUserStopped = o.optBoolean("autoFlashUserStopped", false),
                autoFlashEnabled = when {
                    o.has("autoFlashUserStopped") -> o.optBoolean("autoFlashEnabled", true)
                    else -> true
                },
                backgroundMode = o.optBoolean("backgroundMode", true),
                executionMode = runCatching { ExecutionMode.valueOf(o.optString("executionMode")) }
                    .getOrDefault(ExecutionMode.AUTO),
                manualLoanSizeUsd = o.optDouble("manualLoanSizeUsd", 1_000.0).takeIf { it.isFinite() && it > 0.0 } ?: 1_000.0,
                manualSlippageBps = o.optInt("manualSlippageBps", 10).coerceIn(1, 2500),
                manualMinNetUsd = o.optDouble("manualMinNetUsd", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                strategyChip = runCatching { StrategyChip.valueOf(o.optString("strategyChip")) }
                    .getOrDefault(StrategyChip.ALL),
                enabledStrategies = runCatching {
                    val arr = o.optJSONArray("enabledStrategies")
                    if (arr == null) {
                        // migrate old single-chip pref
                        val chip = runCatching { StrategyChip.valueOf(o.optString("strategyChip")) }.getOrDefault(StrategyChip.ALL)
                        chip.strategies
                    } else {
                        buildSet {
                            for (i in 0 until arr.length()) {
                                runCatching { FlashStrategy.valueOf(arr.optString(i)) }.getOrNull()?.let { add(it) }
                            }
                        }.ifEmpty { FlashStrategy.DEFAULT_ENABLED }
                    }
                }.getOrDefault(FlashStrategy.DEFAULT_ENABLED)
                    .let { stored -> FlashStrategy.migrateEnabledStrategies(stored) },
                starredDealIds = stars
            )
        }.getOrDefault(FlashSettings())
    }

    fun saveWallets(wallets: List<MultiChainWallet>, activeWalletId: String?) {
        val arr = JSONArray()
        wallets.forEach { w ->
            arr.put(JSONObject().apply {
                put("id", w.id)
                put("nickname", w.nickname)
                put("importKind", w.importKind.name)
                put("evmAddress", w.evmAddress)
                put("evmPath", w.evmPath)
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
                            evmPath = o.optString("evmPath", "m/44'/60'/0'/0/0")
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
                put("isAuto", a.isAuto)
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
                            isAuto = o.optBoolean("isAuto", false),
                            errorReason = o.optString("errorReason").takeIf { it.isNotBlank() },
                            timestampMillis = o.optLong("timestampMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveGasSpend(dayUtc: String, usd: Double) {
        prefs.edit().putString(KEY_GAS_DAY, dayUtc).putFloat(KEY_GAS_USD, usd.toFloat()).apply()
    }

    fun loadGasSpend(): Pair<String, Double> =
        (prefs.getString(KEY_GAS_DAY, "") ?: "") to prefs.getFloat(KEY_GAS_USD, 0f).toDouble()

    companion object {
        private const val KEY_SETTINGS = "flash_settings_json"
        private const val KEY_WALLETS = "flash_wallets_json"
        private const val KEY_ACTIVE_WALLET = "flash_active_wallet_id"
        private const val KEY_EXECUTORS = "flash_executors_json"
        private const val KEY_ACTIVITY = "flash_activity_json"
        private const val KEY_GAS_DAY = "flash_gas_day"
        private const val KEY_GAS_USD = "flash_gas_usd"
    }
}
