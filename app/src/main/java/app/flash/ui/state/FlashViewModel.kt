package app.flash.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.flash.crypto.ApiKeyCatalog
import app.flash.crypto.ApiKeyStore
import app.flash.crypto.ChainRegistry
import app.flash.crypto.DexAggregatorClient
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.EvmTxResult
import app.flash.crypto.FlashAbi
import app.flash.crypto.FlashStrategyBuilder
import app.flash.crypto.KeyVault
import app.flash.crypto.LendingApiClient
import app.flash.crypto.LoanSizing
import app.flash.crypto.MultiChainKeys
import app.flash.crypto.SolanaRpcClient
import app.flash.crypto.SolanaSigner
import app.flash.crypto.SolanaTxBuilder
import app.flash.crypto.StrategyBuildResult
import app.flash.crypto.SuiGraphQlClient
import app.flash.crypto.SwapEngine
import app.flash.crypto.TradeAbi
import app.flash.data.ActivityRecord
import app.flash.data.ApiKeySummary
import app.flash.data.AppTab
import app.flash.data.DealAlerts
import app.flash.data.AppThemeMode
import app.flash.data.ArbitrageOpportunity
import app.flash.data.ChainConfigResolver
import app.flash.data.ChainFamily
import app.flash.data.ChainOverride
import app.flash.data.ChainSpec
import app.flash.data.EffectiveChainConfig
import app.flash.scanner.FlashScanner
import app.flash.scanner.PairDeal
import app.flash.scanner.ScanOpportunity
import app.flash.scanner.ScannerDeps
import app.flash.util.AppIconManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import app.flash.data.DealExecResult
import app.flash.data.DealStatus
import app.flash.data.FlashApproval
import app.flash.data.FlashLenderSpec
import app.flash.data.FlashPrefill
import app.flash.data.FlashSettings
import app.flash.data.FlashSimulationResult
import app.flash.data.FlashStrategy
import app.flash.data.LendingPosition
import app.flash.data.LiquidationOpportunity
import app.flash.data.LocalPrefsStore
import app.flash.data.MultiChainWallet
import app.flash.data.PriceService
import app.flash.data.RpcTestStatus
import app.flash.data.SwapQuoteResult
import app.flash.data.TokenHolding
import app.flash.data.TokenSpec
import app.flash.data.TxStatus
import app.flash.util.CrashReporter
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

enum class SettingsPage { HOME, WALLETS, WALLET_DETAIL, CONTRACTS, CHAINS, LENDERS, API_KEYS, APP_ICON, APPEARANCE, DIAGNOSTICS, ABOUT }

/** The strategy chip in the header: filters Discover's deal list, or opens Liquidations. */
enum class StrategyFilter(val label: String) {
    ALL("All arbs"),
    ROUND_TRIP("Round trip"),
    CROSS_VENUE("Cross-venue")
}

data class FlashUiState(
    val strategyFilter: StrategyFilter = StrategyFilter.ALL,
    val selectedTab: AppTab = AppTab.DISCOVER,
    val settingsPage: SettingsPage = SettingsPage.HOME,
    val walletSettingsId: String? = null,
    val settingsOpen: Boolean = false,
    val settings: FlashSettings = FlashSettings(),
    val wallets: List<MultiChainWallet> = emptyList(),
    val activeWalletId: String? = null,
    val nativePricesUsd: Map<String, Double> = emptyMap(),
    val balances: List<TokenHolding> = emptyList(),
    val customTokens: List<TokenSpec> = emptyList(),
    val balancesLoading: Boolean = false,
    val balanceErrors: Map<String, String> = emptyMap(),
    val arbitrageOpps: List<ArbitrageOpportunity> = emptyList(),
    val liquidationOpps: List<LiquidationOpportunity> = emptyList(),
    val discoverScanning: Boolean = false,
    val liquidationsScanning: Boolean = false,
    val discoverError: String? = null,
    val liquidationsError: String? = null,
    val discoverLastRefreshMs: Long = 0L,
    val liquidationsLastRefreshMs: Long = 0L,
    val dealResults: Map<String, DealExecResult> = emptyMap(),
    val apiKeys: List<ApiKeySummary> = emptyList(),
    val flashPrefill: FlashPrefill? = null,
    val flashSimulation: FlashSimulationResult? = null,
    val flashSimulating: Boolean = false,
    val flashExecuting: Boolean = false,
    val positions: List<LendingPosition> = emptyList(),
    val positionsLoading: Boolean = false,
    val positionsStatus: String? = null,
    val walletSwapQuote: SwapQuoteResult? = null,
    val walletActionMessage: String? = null,
    val walletBusy: Boolean = false,
    val walletFocusDeployChainId: String? = null,
    val executorsByChain: Map<String, String> = emptyMap(),
    val allowlistStatusByChain: Map<String, Map<String, Boolean>> = emptyMap(),
    val allowlistCheckingChainId: String? = null,
    val hasExecutorBytecode: Boolean = false,
    val executorBytecodeHashOk: Boolean = false,
    val deployGasEstimateEth: String? = null,
    val activity: List<ActivityRecord> = emptyList(),
    val rpcTestResults: Map<String, RpcTestStatus> = emptyMap(),
    val rpcTestingChainId: String? = null,
    val addressesMarkdown: String = "",
    val revealedSeedWords: String? = null,
    val scanDeals: List<PairDeal> = emptyList(),
    val scanRunning: Boolean = false,
    val scanErrors: List<String> = emptyList(),
    val scanNotes: List<String> = emptyList(),
    val chainLastRefreshMs: Map<String, Long> = emptyMap(),
    val scansPerMinute: Int = 0,
    val scanLastDurationMs: Long = 0L,
    val scanQuotesRequested: Int = 0,
    val scanQuotesFailed: Int = 0,
    val scanCompletedAtMs: Long = 0L,
    val deployInProgressChainId: String? = null,
    val deployGasByChain: Map<String, String> = emptyMap(),
    val walletEditMessage: String? = null
) {
    val activeWallet: MultiChainWallet?
        get() = wallets.firstOrNull { it.id == activeWalletId } ?: wallets.firstOrNull()

    fun executorFor(chainId: String): String? {
        val wid = activeWallet?.id ?: return null
        return executorsByChain["${wid}_$chainId"] ?: executorsByChain[chainId]
    }
}

class FlashViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application
    private val prefs = LocalPrefsStore(application)
    private val vault = KeyVault(application)
    private val evmRpc = EvmRpcClient()
    private val swapEngine = SwapEngine(evmRpc)
    private val solRpc = SolanaRpcClient()
    private val suiGql = SuiGraphQlClient()
    private val lendingApi = LendingApiClient(evmRpc)
    private val prices = PriceService()
    private val apiKeyStore = ApiKeyStore(application)
    private val aggregators = DexAggregatorClient(apiKeys = { id -> runCatching { apiKeyStore.get(id) }.getOrNull() })
    private val scanner = FlashScanner(
        ScannerDeps(
            aggregators = aggregators,
            evmRpc = evmRpc,
            solRpc = solRpc,
            prices = prices,
            rpcUrlFor = { ch -> rpcUrlFor(ch) },
            apiKeys = { id -> runCatching { apiKeyStore.get(id) }.getOrNull() }
        )
    )
    private var scanJob: Job? = null
    private val scanActive = java.util.concurrent.atomic.AtomicBoolean(false)
    private val scanRerunRequested = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Cycle generation: a watchdog-abandoned cycle can never clear the flag of the cycle that replaced it. */
    private val scanGen = java.util.concurrent.atomic.AtomicLong(0L)
    private val greenStarred = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val scanCompletedTimes = java.util.ArrayDeque<Long>()

    private val crashHandler = CoroutineExceptionHandler { _, error ->
        runCatching { CrashReporter.noteHandled(getApplication(), error) }
    }

    private fun launchSafe(block: suspend CoroutineScope.() -> Unit) {
        viewModelScope.launch(crashHandler + Dispatchers.IO, block = block)
    }

    /** Resolves the RPC URL for a chain: custom RPC, then saved API key, then public default. */
    private fun rpcUrlFor(chain: ChainSpec): String {
        val settings = _uiState.value.settings
        val configured = settings.rpcUrlFor(chain)
        return runCatching {
            ApiKeyCatalog.resolveRpcUrl(chain.id, chain.family.name, configured, chain.defaultRpcUrl) { id -> apiKeyStore.get(id) }
        }.getOrDefault(configured)
    }

    private fun apiKeySummaries(): List<ApiKeySummary> = ApiKeyCatalog.ALL.map { svc ->
        val value = runCatching { apiKeyStore.get(svc.id) }.getOrNull()
        ApiKeySummary(svc.id, svc.name, svc.features, ApiKeyCatalog.mask(value.orEmpty()), !value.isNullOrBlank(), svc.wired, svc.hint)
    }

    private val _uiState = MutableStateFlow(FlashUiState())
    val uiState: StateFlow<FlashUiState> = _uiState.asStateFlow()

    init {
        val loadedSettings = prefs.loadSettings()
        val (loadedWallets, activeId) = prefs.loadWallets()
        val executors = prefs.loadExecutors()
        val history = prefs.loadActivity()
        val customTokens = prefs.loadCustomTokens()
        val addressesDoc = runCatching {
            application.assets.open("ADDRESSES.md").bufferedReader().use { it.readText() }
        }.getOrDefault("ADDRESSES.md asset missing.")
        val (hasBin, hashOk) = checkExecutorAssets()
        _uiState.value = FlashUiState(
            settings = loadedSettings,
            wallets = loadedWallets,
            activeWalletId = activeId,
            executorsByChain = executors,
            hasExecutorBytecode = hasBin,
            executorBytecodeHashOk = hashOk,
            customTokens = customTokens,
            activity = history,
            addressesMarkdown = addressesDoc
        )
        if (loadedWallets.isNotEmpty()) {
            refreshBalances()
            refreshPositions()
        }
        launchSafe {
            val p = if (offlineMode) emptyMap() else runCatching { prices.fetchNativePricesUsd() }.getOrDefault(emptyMap())
            _uiState.update { it.copy(nativePricesUsd = p, apiKeys = apiKeySummaries()) }
        }
    }

    companion object {
        /** Watchdog deadline for one scan cycle. */
        const val CYCLE_DEADLINE_MS = 15_000L

        /** Test hook: when true, no network call is made and screens show real-shaped error states. */
        @Volatile
        var offlineMode: Boolean = false
    }

    private fun checkExecutorAssets(): Pair<Boolean, Boolean> {
        return runCatching {
            val bin = appContext.assets.open("flash_executor.bin").bufferedReader().use { it.readText() }.trim()
            val expectedHash = appContext.assets.open("flash_executor.sha256").bufferedReader().use { it.readText() }.trim().lowercase(Locale.US)
            val clean = bin.removePrefix("0x").removePrefix("0X")
            if (clean.isEmpty()) return@runCatching false to false
            val bytes = EvmCrypto.hexToBytes(clean)
            val actualHash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            true to (expectedHash.isNotEmpty() && actualHash == expectedHash)
        }.getOrDefault(false to false)
    }

    private fun loadVerifiedExecutorBytecodeHex(): String? {
        val (has, ok) = checkExecutorAssets()
        if (!has || !ok) return null
        return runCatching {
            appContext.assets.open("flash_executor.bin").bufferedReader().use { it.readText() }.trim()
        }.getOrNull()
    }

    /** Header strategy chip: cycles All arbs → Round trip → Cross-venue → Liquidations. */
    fun cycleStrategy() {
        val all = StrategyFilter.values()
        val next = all[(_uiState.value.strategyFilter.ordinal + 1) % all.size]
        _uiState.update {
            it.copy(
                strategyFilter = next,
                selectedTab = AppTab.DISCOVER,
                settingsOpen = false,
                settingsPage = SettingsPage.HOME
            )
        }
    }

    fun selectTab(tab: AppTab) = _uiState.update { it.copy(selectedTab = tab, settingsOpen = false, settingsPage = SettingsPage.HOME) }
    fun setSettingsOpen(open: Boolean) = _uiState.update { it.copy(settingsOpen = open, settingsPage = SettingsPage.HOME) }

    fun openSettings(page: SettingsPage = SettingsPage.HOME, walletId: String? = null) {
        _uiState.update {
            it.copy(
                settingsOpen = true,
                settingsPage = page,
                walletSettingsId = walletId ?: it.walletSettingsId
            )
        }
    }

    fun setSettingsPage(page: SettingsPage, walletId: String? = null) {
        _uiState.update {
            it.copy(settingsPage = page, walletSettingsId = walletId ?: if (page == SettingsPage.WALLET_DETAIL) it.walletSettingsId else null)
        }
    }

    fun setHeaderChain(chainId: String) {
        val current = _uiState.value.settings
        if (current.headerChainId == chainId) return
        val updated = current.copy(headerChainId = chainId)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun setAppIcon(variantId: String) {
        val v = AppIconManager.variantFor(variantId)
        AppIconManager.apply(appContext, v.id)
        val updated = _uiState.value.settings.copy(appIconVariant = v.id)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated, walletEditMessage = "App icon set to ${v.label}. Your launcher may take a few seconds to update the icon.") }
    }

    fun setAutoRefreshSec(sec: Int) {
        val updated = _uiState.value.settings.copy(autoRefreshSec = sec.coerceIn(5, 600))
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun setGlobalMinNet(usd: Double) {
        updateDefaults(_uiState.value.settings.defaultSlippagePct, usd)
    }

    fun setScanDepth(depth: Int) {
        val updated = _uiState.value.settings.copy(scanDepth = depth.coerceIn(1, 12))
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun setChainOverride(chainId: String, override: ChainOverride) {
        val updated = ChainConfigResolver.withOverride(_uiState.value.settings, chainId, override)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun resetChainOverride(chainId: String) {
        val map = _uiState.value.settings.chainOverrides.toMutableMap()
        map.remove(chainId)
        val updated = _uiState.value.settings.copy(chainOverrides = map)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun flashMessage(message: String?) = _uiState.update { it.copy(walletEditMessage = message, walletActionMessage = message) }

    fun openWalletToAllowTarget(chainId: String) {
        _uiState.update {
            it.copy(selectedTab = AppTab.WALLET, settingsOpen = true, settingsPage = SettingsPage.CONTRACTS, walletFocusDeployChainId = chainId)
        }
        refreshAllowlistStatus(chainId)
    }

    fun clearWalletFocusDeployChain() = _uiState.update { it.copy(walletFocusDeployChainId = null) }

    fun reportUnsupportedTokenTrade(symbol: String) {
        _uiState.update {
            it.copy(walletActionMessage = "Trading not supported for $symbol yet (Pons v3 buy/sell is not enabled in this build).")
        }
    }

    // ---------- Settings ----------
    fun setThemeMode(mode: AppThemeMode) {
        val updated = _uiState.value.settings.copy(themeMode = mode)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateDefaults(slippagePct: Double, minProfitUsd: Double) {
        val updated = _uiState.value.settings.copy(
            defaultSlippagePct = slippagePct.coerceIn(0.05, 25.0),
            minProfitUsd = minProfitUsd.coerceAtLeast(0.0)
        )
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    /** Live USD price for a token symbol on a chain, from the fetched spot map. */
    fun priceUsdFor(chainId: String, symbol: String): Double? =
        runCatching { prices.priceForSymbol(chainId, symbol, _uiState.value.nativePricesUsd) }.getOrNull()

    fun setWalletMessageForSettings(message: String) {
        _uiState.update { it.copy(walletActionMessage = message) }
    }

    /** One flash-wide trade menu: Auto (ladder, auto slippage, auto floor) or Manual (owner's loan, slippage, min net). */
    fun setTradeMode(manual: Boolean, loanUsd: Double? = null, slippagePct: Double? = null, minNetUsd: Double? = null) {
        val cur = _uiState.value.settings
        if (manual && loanUsd != null && (!loanUsd.isFinite() || loanUsd <= 0.0 || loanUsd > 1_000_000_000.0)) {
            _uiState.update { it.copy(walletActionMessage = "Enter a positive loan size in USD.") }
            return
        }
        val updated = cur.copy(
            tradeManual = manual,
            loanSizeUsd = loanUsd ?: cur.loanSizeUsd,
            defaultSlippagePct = (slippagePct ?: cur.defaultSlippagePct).coerceIn(0.01, 25.0),
            minProfitUsd = (minNetUsd ?: cur.minProfitUsd).coerceAtLeast(0.0)
        )
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated, scanDeals = emptyList()) }
        runScanner(force = true)
    }

    fun toggleStar(dealId: String) {
        val cur = _uiState.value.settings
        val stars = if (dealId in cur.starredDealIds) cur.starredDealIds - dealId else cur.starredDealIds + dealId
        val updated = cur.copy(starredDealIds = stars)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun setLoanSize(usd: Double) {
        if (!usd.isFinite() || usd <= 0.0 || usd > 1_000_000_000.0) {
            _uiState.update { it.copy(walletActionMessage = "Enter a positive loan size in USD.") }
            return
        }
        val updated = _uiState.value.settings.copy(loanSizeUsd = usd)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun refreshApiKeys() {
        _uiState.update { it.copy(apiKeys = apiKeySummaries()) }
    }

    fun saveApiKey(serviceId: String, value: String) {
        if (ApiKeyCatalog.byId(serviceId) == null) return
        runCatching { apiKeyStore.set(serviceId, value) }.onFailure { err ->
            _uiState.update { it.copy(walletActionMessage = "Could not save API key: ${err.message}") }
        }
        refreshApiKeys()
    }

    fun deleteApiKey(serviceId: String) {
        runCatching { apiKeyStore.delete(serviceId) }
        refreshApiKeys()
    }

    fun toggleChainEnabled(chainId: String, enabled: Boolean) {
        val current = _uiState.value.settings.enabledChainIds.toMutableSet()
        if (enabled) current.add(chainId) else if (current.size > 1) current.remove(chainId)
        val updated = _uiState.value.settings.copy(enabledChainIds = current)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun setCustomRpc(chainId: String, rpcUrl: String) {
        val map = _uiState.value.settings.customRpcByChain.toMutableMap()
        val trimmed = rpcUrl.trim()
        if (trimmed.isEmpty()) map.remove(chainId) else map[chainId] = trimmed
        val updated = _uiState.value.settings.copy(customRpcByChain = map)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun testChainRpc(chain: ChainSpec) {
        val url = rpcUrlFor(chain)
        _uiState.update { it.copy(rpcTestingChainId = chain.id) }
        if (offlineMode) {
            _uiState.update {
                it.copy(
                    rpcTestingChainId = null,
                    rpcTestResults = it.rpcTestResults + (chain.id to RpcTestStatus(false, error = "Offline test mode: network is disabled"))
                )
            }
            return
        }
        launchSafe {
            val start = System.currentTimeMillis()
            val status = when (chain.family) {
                ChainFamily.EVM -> evmRpc.getBlockNumber(url).fold(
                    onSuccess = { RpcTestStatus(true, (System.currentTimeMillis() - start).toInt(), "Block #$it") },
                    onFailure = { RpcTestStatus(false, error = it.message ?: "Failed") }
                )
                ChainFamily.SOLANA -> solRpc.getSlot(url).fold(
                    onSuccess = { RpcTestStatus(true, (System.currentTimeMillis() - start).toInt(), "Slot $it") },
                    onFailure = { RpcTestStatus(false, error = it.message ?: "Failed") }
                )
                ChainFamily.SUI -> suiGql.getLatestCheckpoint(url).fold(
                    onSuccess = { RpcTestStatus(true, (System.currentTimeMillis() - start).toInt(), "Checkpoint $it") },
                    onFailure = { RpcTestStatus(false, error = it.message ?: "Failed") }
                )
            }
            _uiState.update {
                it.copy(
                    rpcTestingChainId = null,
                    rpcTestResults = it.rpcTestResults + (chain.id to status)
                )
            }
        }
    }

    // ---------- Wallets ----------
    fun createNewWallet(nickname: String) {
        launchSafe {
            runCatching {
                val words = MultiChainKeys.generateMnemonic12()
                val defaultName = "Wallet ${_uiState.value.wallets.size + 1}"
                val (wallet, evmPk, phrase) = MultiChainKeys.deriveWalletFromMnemonic(words, nickname.ifBlank { defaultName })
                vault.storePrivateKey(wallet.id, evmPk)
                vault.storeSeedPhrase(wallet.id, phrase)
                val next = _uiState.value.wallets + wallet
                prefs.saveWallets(next, wallet.id)
                _uiState.update {
                    it.copy(
                        wallets = next,
                        activeWalletId = wallet.id,
                        revealedSeedWords = phrase,
                        walletActionMessage = "Created ${wallet.nickname} (EVM, Solana, Sui)"
                    )
                }
                refreshBalances()
                refreshPositions()
            }.onFailure { err ->
                _uiState.update { it.copy(walletActionMessage = err.message ?: "Wallet creation failed") }
            }
        }
    }

    fun importSeedWallet(seedInput: String, nickname: String) {
        launchSafe {
            runCatching {
                val words = seedInput.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                if (words.size != 12 && words.size != 24) error("Enter a 12-word or 24-word seed phrase (got ${words.size} words).")
                val (wallet, evmPk, phrase) = MultiChainKeys.deriveWalletFromMnemonic(words, nickname.ifBlank { "Imported Wallet" })
                vault.storePrivateKey(wallet.id, evmPk)
                vault.storeSeedPhrase(wallet.id, phrase)
                val next = _uiState.value.wallets + wallet
                prefs.saveWallets(next, wallet.id)
                _uiState.update {
                    it.copy(
                        wallets = next,
                        activeWalletId = wallet.id,
                        walletActionMessage = "Imported ${wallet.nickname} (EVM, Solana, Sui)"
                    )
                }
                refreshBalances()
                refreshPositions()
            }.onFailure { err ->
                _uiState.update { it.copy(walletActionMessage = err.message ?: "Invalid seed phrase") }
            }
        }
    }

    fun importPrivateKeyWallet(pkHex: String, nickname: String) {
        launchSafe {
            runCatching {
                val clean = pkHex.trim().removePrefix("0x").removePrefix("0X")
                if (clean.length != 64 || !clean.all { it in "0123456789abcdefABCDEF" }) {
                    error("Enter a 64-character hex private key.")
                }
                val (wallet, cleanPk) = MultiChainKeys.deriveWalletFromEvmPrivateKey(pkHex, nickname.ifBlank { "Imported Wallet" })
                vault.storePrivateKey(wallet.id, cleanPk)
                val next = _uiState.value.wallets + wallet
                prefs.saveWallets(next, wallet.id)
                _uiState.update {
                    it.copy(
                        wallets = next,
                        activeWalletId = wallet.id,
                        walletActionMessage = "Imported ${wallet.nickname} (EVM only — Solana/Sui require a seed phrase)"
                    )
                }
                refreshBalances()
                refreshPositions()
            }.onFailure { err ->
                _uiState.update { it.copy(walletActionMessage = err.message ?: "Invalid private key") }
            }
        }
    }

    fun switchWallet(walletId: String) {
        if (_uiState.value.wallets.none { it.id == walletId }) return
        launchSafe {
            prefs.saveWallets(_uiState.value.wallets, walletId)
            val name = _uiState.value.wallets.firstOrNull { it.id == walletId }?.nickname.orEmpty()
            _uiState.update { it.copy(activeWalletId = walletId, revealedSeedWords = null, walletEditMessage = "Active wallet is now $name") }
            refreshBalances()
            refreshPositions()
        }
    }

    fun clearRevealedSeed() = _uiState.update { it.copy(revealedSeedWords = null) }
    fun clearWalletMessage() = _uiState.update { it.copy(walletActionMessage = null) }

    fun renameWallet(walletId: String, newName: String) {
        val clean = newName.trim().take(40)
        if (clean.isEmpty()) {
            _uiState.update { it.copy(walletEditMessage = "Enter a wallet name.") }
            return
        }
        val next = _uiState.value.wallets.map { if (it.id == walletId) it.copy(nickname = clean) else it }
        prefs.saveWallets(next, _uiState.value.activeWalletId)
        _uiState.update { it.copy(wallets = next, walletEditMessage = "Renamed to $clean") }
    }

    fun revealSeedFor(walletId: String, requireSeed: Boolean = true) {
        val seed = runCatching { vault.getSeedPhrase(walletId) }.getOrNull()
        if (seed.isNullOrBlank()) {
            if (requireSeed) _uiState.update { it.copy(walletEditMessage = "This wallet was imported from a private key, so it has no seed phrase to export.") }
            return
        }
        _uiState.update { it.copy(revealedSeedWords = seed, walletEditMessage = null) }
    }

    fun removeWallet(walletId: String) {
        val remaining = _uiState.value.wallets.filterNot { it.id == walletId }
        runCatching { vault.deleteWalletKeys(walletId) }
        val executors = _uiState.value.executorsByChain.filterKeys { !it.startsWith("${walletId}_") && it != walletId }
        prefs.saveExecutors(executors)
        val nextActive = remaining.firstOrNull()?.id
        prefs.saveWallets(remaining, nextActive)
        _uiState.update {
            it.copy(
                wallets = remaining,
                activeWalletId = nextActive,
                executorsByChain = executors,
                settingsPage = SettingsPage.WALLETS,
                walletEditMessage = "Wallet removed from this device"
            )
        }
        if (remaining.isNotEmpty()) {
            refreshBalances()
            refreshPositions()
        } else {
            _uiState.update { it.copy(balances = emptyList(), positions = emptyList(), activity = it.activity.filter { a -> a.walletId != walletId }) }
        }
    }

    fun addCustomToken(chainId: String, tokenAddress: String) {
        val clean = tokenAddress.trim()
        if (!EvmCrypto.isValidAddress(clean)) {
            _uiState.update { it.copy(walletActionMessage = "Invalid ERC-20 contract address.") }
            return
        }
        val ch = ChainRegistry.chainById(chainId)
        if (ch.family != ChainFamily.EVM) {
            _uiState.update { it.copy(walletActionMessage = "Custom token lookup currently supports EVM chains.") }
            return
        }
        val url = rpcUrlFor(ch)
        _uiState.update { it.copy(walletBusy = true) }
        if (offlineMode) {
            _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Offline test mode: network is disabled") }
            return
        }
        launchSafe {
            val res = evmRpc.ethCallBatch(
                url,
                listOf(
                    clean to TradeAbi.erc20Symbol(),
                    clean to TradeAbi.erc20Name(),
                    clean to TradeAbi.erc20Decimals()
                )
            ).getOrNull()
            val symbol = TradeAbi.decodeString(res?.getOrNull(0)) ?: clean.take(6)
            val name = TradeAbi.decodeString(res?.getOrNull(1)) ?: symbol
            val decimals = TradeAbi.words(res?.getOrNull(2)).firstOrNull()?.toInt()?.coerceIn(0, 36) ?: 18
            val spec = TokenSpec(chainId, symbol, name, EvmCrypto.toChecksumAddress(clean), decimals)
            val updated = (_uiState.value.customTokens.filterNot {
                it.chainId == chainId && it.address.equals(spec.address, ignoreCase = true)
            }) + spec
            prefs.saveCustomTokens(updated)
            _uiState.update { it.copy(walletBusy = false, customTokens = updated, walletActionMessage = "Added $symbol on ${ch.name}") }
            refreshBalances()
        }
    }

    fun refreshBalances() {
        val snapshot = _uiState.value
        val wallet = snapshot.activeWallet ?: return
        val enabledIds = snapshot.settings.enabledChainIds
        val customs = snapshot.customTokens
        _uiState.update { it.copy(balancesLoading = true, balanceErrors = emptyMap()) }
        launchSafe {
            val chains = ChainRegistry.CHAINS.filter { it.id in enabledIds }
            if (offlineMode) {
                val errs = chains.associate { ch -> ch.id to "Offline test mode: network is disabled" }
                _uiState.update { it.copy(balances = emptyList(), balanceErrors = errs, balancesLoading = false) }
                return@launchSafe
            }
            val spot = runCatching { prices.fetchNativePricesUsd() }.getOrDefault(emptyMap())
            val errors = java.util.concurrent.ConcurrentHashMap<String, String>()
            val results = supervisorScope {
                chains.map { ch ->
                    async(crashHandler) {
                        runCatching {
                            val url = rpcUrlFor(ch)
                            val out = mutableListOf<TokenHolding>()
                            when (ch.family) {
                                ChainFamily.EVM -> {
                                    val wei = evmRpc.getBalance(url, wallet.evmAddress).getOrThrow()
                                    val bal = wei.toBigDecimal().divide(BigDecimal.TEN.pow(ch.nativeDecimals), MathContext.DECIMAL64).toDouble()
                                    out += TokenHolding(ch.id, ch.nativeSymbol, ch.name, TradeAbi.ZERO, ch.nativeDecimals, wei.toString(), bal, spot[ch.id], true)
                                    val tokens = (ChainRegistry.tokensForChain(ch.id) + customs.filter { it.chainId == ch.id })
                                        .distinctBy { it.address.lowercase(Locale.US) }
                                    if (tokens.isNotEmpty()) {
                                        val calls = tokens.map { it.address to TradeAbi.erc20BalanceOf(wallet.evmAddress) }
                                        val res = evmRpc.ethCallBatch(url, calls).getOrNull().orEmpty()
                                        tokens.forEachIndexed { idx, tk ->
                                            val raw = TradeAbi.words(res.getOrNull(idx)).firstOrNull() ?: BigInteger.ZERO
                                            if (raw.signum() > 0 || customs.any { it.address.equals(tk.address, true) && it.chainId == ch.id }) {
                                                val bal = raw.toBigDecimal().divide(BigDecimal.TEN.pow(tk.decimals), MathContext.DECIMAL64).toDouble()
                                                out += TokenHolding(ch.id, tk.symbol, tk.name, tk.address, tk.decimals, raw.toString(), bal, prices.priceForSymbol(ch.id, tk.symbol, spot), false)
                                            }
                                        }
                                    }
                                }
                                ChainFamily.SOLANA -> if (wallet.solanaAddress.isNotBlank()) {
                                    val lam = solRpc.getBalanceLamports(url, wallet.solanaAddress).getOrThrow()
                                    val bal = lam.toDouble() / 1e9
                                    out += TokenHolding(ch.id, "SOL", "Solana", ch.wrappedNative, 9, lam.toString(), bal, spot["sol"], true)
                                }
                                ChainFamily.SUI -> if (wallet.suiAddress.isNotBlank()) {
                                    val mist = suiGql.getSuiBalanceMist(url, wallet.suiAddress).getOrThrow()
                                    val bal = mist.toBigDecimal().divide(BigDecimal.TEN.pow(9), MathContext.DECIMAL64).toDouble()
                                    out += TokenHolding(ch.id, "SUI", "Sui", ch.wrappedNative, 9, mist.toString(), bal, spot["sui"], true)
                                }
                            }
                            out
                        }.getOrElse { err ->
                            errors[ch.id] = err.message?.takeIf { it.isNotBlank() } ?: err::class.simpleName ?: "Failed to load balances"
                            emptyList()
                        }
                    }
                }.awaitAll().flatten()
            }
            _uiState.update {
                it.copy(nativePricesUsd = spot, balances = results, balanceErrors = errors.toMap(), balancesLoading = false)
            }
        }
    }

    // ---------- Discover live scanner (Lane D) ----------
    private fun scannerConfigs(): List<EffectiveChainConfig> {
        val settings = _uiState.value.settings
        return ChainRegistry.CHAINS.map { ch -> ChainConfigResolver.effective(settings, ch.id) }
    }

    /**
     * Runs one full live scan cycle. A plain call while a cycle is running is ignored (the live loop calls it);
     * a forced call (pull-to-refresh, Scan now) queues a fresh cycle that starts the moment the current one ends.
     */
    fun runScanner(force: Boolean = false) {
        if (offlineMode) {
            _uiState.update {
                it.copy(scanRunning = false, scanErrors = listOf("Offline test mode: network is disabled"), scanCompletedAtMs = System.currentTimeMillis())
            }
            return
        }
        if (!scanActive.compareAndSet(false, true)) {
            if (force) scanRerunRequested.set(true)
            return
        }
        scanRerunRequested.set(false)
        val gen = scanGen.incrementAndGet()
        val wallet = _uiState.value.activeWallet
        val configs = scannerConfigs()
        _uiState.update { it.copy(scanRunning = true) }
        val job = viewModelScope.launch(crashHandler + Dispatchers.IO) {
          try {
            val partial = java.util.concurrent.ConcurrentHashMap<String, MutableList<ScanOpportunity>>()
            val lastEmit = java.util.concurrent.atomic.AtomicLong(0L)
            val result = runCatching {
                scanner.scan(configs, wallet) { opp ->
                    val list = partial.getOrPut("${opp.chainId}_${opp.tokenInSymbol}_${opp.tokenOutSymbol}") {
                        java.util.Collections.synchronizedList(mutableListOf())
                    }
                    list += opp
                    val now = System.currentTimeMillis()
                    if (now - lastEmit.get() > 400L && lastEmit.compareAndSet(lastEmit.get(), now)) {
                        // Keep last cycle's cards until their fresh quotes land, so the list never empties or jumps.
                        val fresh = partial.map { (id, list) -> buildDeal(id, list.toList()) }
                        val freshIds = fresh.map { it.id }.toSet()
                        val snapshot = (fresh + _uiState.value.scanDeals.filter { it.id !in freshIds })
                            .sortedWith(compareByDescending<PairDeal> { it.isGreen }.thenByDescending { it.best.netProfitUsd })
                        _uiState.update { it.copy(scanDeals = snapshot) }
                    }
                }
            }
            val done = System.currentTimeMillis()
            result.fold(
                onSuccess = { res ->
                    if (scanGen.get() != gen) return@fold
                    scanCompletedTimes.addLast(done)
                    while (scanCompletedTimes.isNotEmpty() && done - scanCompletedTimes.first > 60_000L) scanCompletedTimes.removeFirst()
                    _uiState.update {
                        it.copy(
                            scanDeals = res.deals,
                            scanRunning = false,
                            scanErrors = res.errors,
                            scanNotes = res.notes,
                            chainLastRefreshMs = res.chainLastRefreshMs,
                            scansPerMinute = scanCompletedTimes.size,
                            scanLastDurationMs = res.durationMs,
                            scanQuotesRequested = res.quotesRequested,
                            scanQuotesFailed = res.quotesFailed,
                            scanCompletedAtMs = done
                        )
                    }
                },
                onFailure = { err ->
                    if (err is kotlinx.coroutines.CancellationException || scanGen.get() != gen) return@fold
                    _uiState.update {
                        it.copy(
                            scanRunning = false,
                            scanErrors = listOf("Scan failed: ${err.message ?: err::class.simpleName}"),
                            scanCompletedAtMs = done
                        )
                    }
                }
            )
          } finally {
            if (scanGen.get() == gen) scanActive.set(false)
          }
            if (scanGen.get() == gen) alertStarredGreens()
            if (scanGen.get() == gen && scanRerunRequested.getAndSet(false)) runScanner()
        }
        scanJob = job
        // Watchdog: a cycle that has not finished in CYCLE_DEADLINE_MS is abandoned (cards already streamed stay),
        // so one stuck request can never freeze the live loop.
        viewModelScope.launch {
            delay(CYCLE_DEADLINE_MS)
            if (job.isActive && scanGen.get() == gen) {
                job.cancel()
                scanGen.incrementAndGet()
                scanActive.set(false)
                _uiState.update {
                    it.copy(
                        scanRunning = false,
                        scanCompletedAtMs = System.currentTimeMillis(),
                        scanLastDurationMs = CYCLE_DEADLINE_MS,
                        scanNotes = listOf("Cycle hit the ${CYCLE_DEADLINE_MS / 1000}s limit (slow network or a rate-limited quote API); kept every quote that landed.")
                    )
                }
                alertStarredGreens()
            }
        }
    }

    private fun alertStarredGreens() {
        val st = _uiState.value
        val stars = st.settings.starredDealIds
        st.scanDeals.forEach { d ->
            if (d.id !in stars) return@forEach
            if (d.isGreen) {
                if (greenStarred.add(d.id)) {
                    DealAlerts.notifyGreen(
                        appContext, d.id,
                        "⭐ ${d.chainName} · ${d.pairLabel} is green",
                        "Net ${app.flash.data.ScanSizes.format(d.best.netProfitUsd)} at ${app.flash.data.ScanSizes.format(d.best.sizeUsd)} · ${d.best.routeLabel}"
                    )
                }
            } else greenStarred.remove(d.id)
        }
    }

    private fun buildDeal(id: String, list: List<ScanOpportunity>): PairDeal {
        val best = list.maxByOrNull { it.netProfitUsd }!!
        val bySize = list.groupBy { it.sizeUsd }.map { (_, l) -> l.maxByOrNull { it.netProfitUsd }!! }.sortedBy { it.sizeUsd }
        val lenders = ChainRegistry.lendersForChain(best.chainId).filter { it.verified && it.feeBps != null }
        val draft = PairDeal(
            id = id,
            chainId = best.chainId,
            chainName = ChainRegistry.chainById(best.chainId).name,
            family = best.family,
            pairLabel = best.pairLabel,
            tokenInSymbol = best.tokenInSymbol,
            tokenOutSymbol = best.tokenOutSymbol,
            best = best,
            bySize = bySize,
            suggestions = emptyList(),
            updatedAtMs = best.quotedAtMs,
            sizesFound = bySize.size,
            totalQuotes = list.size
        )
        return draft
    }

    fun stopScanner() {
        scanGen.incrementAndGet()
        scanJob?.cancel()
        scanJob = null
        scanActive.set(false)
        scanRerunRequested.set(false)
    }

    // ---------- FlashExecutor Deploy ----------
    fun estimateExecutorDeployGas(chainId: String) {
        val wallet = _uiState.value.activeWallet ?: return
        if (offlineMode) return
        val bytecode = loadVerifiedExecutorBytecodeHex() ?: return
        val ch = ChainRegistry.chainById(chainId)
        if (ch.family != ChainFamily.EVM) return
        val url = rpcUrlFor(ch)
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, ChainRegistry.allowlistedTargetsForChain(chainId))
        launchSafe {
            val gas = evmRpc.estimateGas(url, wallet.evmAddress, "", initCode).getOrNull() ?: return@launchSafe
            val price = evmRpc.getGasPrice(url).getOrNull() ?: return@launchSafe
            val costEth = gas.multiply(price).toBigDecimal().divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
            val label = String.format(Locale.US, "%.6f %s", costEth, ch.nativeSymbol)
            _uiState.update { it.copy(deployGasEstimateEth = label, deployGasByChain = it.deployGasByChain + (chainId to label)) }
        }
    }

    fun refreshAllowlistStatus(chainId: String) {
        val exec = _uiState.value.executorFor(chainId) ?: return
        val chain = ChainRegistry.chainById(chainId)
        if (chain.family != ChainFamily.EVM) return
        val url = rpcUrlFor(chain)
        val targets = ChainRegistry.allowlistedTargetsForChain(chainId)
        _uiState.update { it.copy(allowlistCheckingChainId = chainId) }
        launchSafe {
            val calls = targets.map { exec to FlashAbi.executorAllowedTargets(it) }
            val res = evmRpc.ethCallBatch(url, calls).getOrNull().orEmpty()
            val statusMap = LinkedHashMap<String, Boolean>(targets.size)
            targets.forEachIndexed { idx, target ->
                val allowed = TradeAbi.words(res.getOrNull(idx)).firstOrNull()?.signum() != 0
                statusMap[target.lowercase(Locale.US)] = allowed
            }
            _uiState.update {
                it.copy(
                    allowlistCheckingChainId = null,
                    allowlistStatusByChain = it.allowlistStatusByChain + (chainId to statusMap)
                )
            }
        }
    }

    fun allowTargetOnExecutor(chainId: String, target: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val pk = vault.getPrivateKey(wallet.id) ?: return
        val exec = _uiState.value.executorFor(chainId) ?: return
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Allowlisting ${target.take(10)}…") }
        launchSafe {
            val data = FlashAbi.executorSetAllowedTarget(target, true)
            when (val res = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, exec, data)) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, "Allow Target", "setAllowedTarget(${target.take(10)}…, true)", TxStatus.PENDING, res.txHash, "${chain.explorerBaseUrl}/tx/${res.txHash}")
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Allowlist tx sent: ${res.txHash.take(12)}…") }
                    refreshAllowlistStatus(chainId)
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Allowlist failed: ${res.message}") }
            }
        }
    }

    fun allowAllTargetsOnExecutor(chainId: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val pk = vault.getPrivateKey(wallet.id) ?: return
        val exec = _uiState.value.executorFor(chainId) ?: return
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        val targets = ChainRegistry.allowlistedTargetsForChain(chainId)
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Allowlisting ${targets.size} targets on ${chain.name}…") }
        launchSafe {
            val data = FlashAbi.executorSetAllowedTargets(targets, true)
            when (val res = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, exec, data)) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, "Allow Targets", "setAllowedTargets(${targets.size} targets, true)", TxStatus.PENDING, res.txHash, "${chain.explorerBaseUrl}/tx/${res.txHash}")
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Batch allowlist sent: ${res.txHash.take(12)}…") }
                    refreshAllowlistStatus(chainId)
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Batch allowlist failed: ${res.message}") }
            }
        }
    }

    fun deployFlashExecutor(chainId: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val chain = ChainRegistry.chainById(chainId)
        if (chain.family != ChainFamily.EVM) {
            _uiState.update { it.copy(walletActionMessage = "${chain.name} needs no contract.") }
            return
        }
        val bytecode = loadVerifiedExecutorBytecodeHex()
        if (bytecode == null) {
            _uiState.update { it.copy(walletActionMessage = "Executor bytecode missing from this build") }
            return
        }
        val url = rpcUrlFor(chain)
        val targets = ChainRegistry.allowlistedTargetsForChain(chainId)
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, targets)
        if (offlineMode) {
            _uiState.update { it.copy(walletActionMessage = "Offline test mode: network is disabled") }
            return
        }
        _uiState.update { it.copy(walletBusy = true, deployInProgressChainId = chainId, walletEditMessage = "Deploying FlashExecutor on ${chain.name}…", walletActionMessage = "Deploying FlashExecutor on ${chain.name}…") }
        launchSafe {
            runCatching {
                val pk = runCatching { vault.getPrivateKey(wallet.id) }.getOrNull() ?: error("No EVM private key found for this wallet.")
                when (val res = evmRpc.sendSignedDeployment(chain, url, pk, wallet.evmAddress, initCode)) {
                    is EvmTxResult.Sent -> {
                        appendActivity(wallet.id, chainId, "Deploy FlashExecutor", "Deploy with constructor allowlist (${targets.size} targets)", TxStatus.PENDING, res.txHash, "${chain.explorerBaseUrl}/tx/${res.txHash}")
                        var deployed: String? = null
                        for (attempt in 0 until 12) {
                            val receipt = evmRpc.getTransactionReceipt(url, res.txHash).getOrNull()
                            if (receipt?.contractAddress != null) {
                                deployed = receipt.contractAddress
                                break
                            }
                            if (attempt < 11) Thread.sleep(1500L)
                        }
                        if (deployed != null) {
                            val updated = _uiState.value.executorsByChain + ("${wallet.id}_$chainId" to deployed)
                            prefs.saveExecutors(updated)
                            _uiState.update { it.copy(executorsByChain = updated, walletBusy = false, deployInProgressChainId = null, walletEditMessage = "Deployed $deployed on ${chain.name} with ${targets.size} targets allowlisted in the constructor (one transaction).", walletActionMessage = "Deployed $deployed on ${chain.name}") }
                            refreshAllowlistStatus(chainId)
                        } else {
                            _uiState.update { it.copy(walletBusy = false, deployInProgressChainId = null, walletEditMessage = "Deploy tx sent (${res.txHash.take(12)}…). Allowlist is set in the constructor; check Allowlist once mined.", walletActionMessage = "Deploy tx sent: ${res.txHash.take(12)}…") }
                        }
                    }
                    is EvmTxResult.Error -> _uiState.update { it.copy(walletBusy = false, deployInProgressChainId = null, walletEditMessage = "Deploy failed on ${chain.name}: ${res.message}", walletActionMessage = "Deploy failed: ${res.message}") }
                }
            }.onFailure { err -> _uiState.update { it.copy(walletBusy = false, deployInProgressChainId = null, walletEditMessage = "Deploy failed on ${chain.name}: ${err.message ?: "unknown error"}", walletActionMessage = "Deploy failed: ${err.message ?: "unknown error"}") } }
        }
    }

    /** One tap: deploys FlashExecutor on every supported EVM chain where this wallet has none yet, one after another. */
    fun deployAllSupportedChains() {
        val wallet = _uiState.value.activeWallet ?: return
        val pending = ChainRegistry.CHAINS.filter {
            it.family == ChainFamily.EVM && it.id in _uiState.value.settings.enabledChainIds &&
                _uiState.value.executorFor(it.id).isNullOrBlank()
        }
        if (pending.isEmpty()) {
            _uiState.update { it.copy(walletEditMessage = "This wallet already has FlashExecutor on every enabled EVM chain.") }
            return
        }
        launchSafe {
            for (ch in pending) {
                if (offlineMode) {
                    _uiState.update { it.copy(walletEditMessage = "Offline test mode: network is disabled") }
                    return@launchSafe
                }
                // deployFlashExecutor launches its own coroutine; wait for it to finish before the next chain.
                deployFlashExecutor(ch.id)
                var waited = 0
                while (_uiState.value.deployInProgressChainId != null && waited < 120) {
                    delay(1000L)
                    waited++
                }
            }
            _uiState.update { it.copy(walletEditMessage = "Deploy run finished for ${wallet.nickname}.") }
        }
    }

    // ---------- Discover (read-only) ----------
    fun scanArbitrageOpportunities() {
        val snapshot = _uiState.value
        val enabledIds = snapshot.settings.enabledChainIds
        val loanUsd = snapshot.settings.loanSizeUsd
        _uiState.update { it.copy(discoverScanning = true, discoverError = null) }
        if (offlineMode) {
            _uiState.update { it.copy(discoverScanning = false, discoverError = "Offline test mode: network is disabled", discoverLastRefreshMs = System.currentTimeMillis()) }
            return
        }
        launchSafe {
            runCatching {
                val spot = runCatching { prices.fetchNativePricesUsd() }.getOrDefault(emptyMap())
                val opps = mutableListOf<ArbitrageOpportunity>()
                val errs = mutableListOf<String>()
                ChainRegistry.CHAINS.filter { it.id in enabledIds && (it.family == ChainFamily.EVM || it.family == ChainFamily.SOLANA) }.forEach { ch ->
                    runCatching {
                        if (ch.family == ChainFamily.EVM && ch.kyberChainSlug.isNotBlank()) {
                            val tokens = ChainRegistry.tokensForChain(ch.id)
                            val wrapped = tokens.firstOrNull { !it.isStable } ?: return@runCatching
                            val stable = tokens.firstOrNull { it.isStable } ?: return@runCatching
                            val tokenPrice = prices.priceForSymbol(ch.id, wrapped.symbol, spot) ?: 0.0
                            val conv = LoanSizing.usdToToken(loanUsd, tokenPrice, wrapped.decimals)
                            val amountIn = conv?.rawAmount ?: BigInteger.TEN.pow(wrapped.decimals)
                            val inHuman = conv?.tokenAmount ?: 1.0
                            val mid = aggregators.fetchParaSwapQuote(ch, wrapped.address, wrapped.decimals, stable.address, stable.decimals, amountIn).getOrThrow()
                            val back = aggregators.fetchParaSwapQuote(ch, stable.address, stable.decimals, wrapped.address, wrapped.decimals, mid.amountOutRaw).getOrThrow()
                            val grossDiffUsd = (back.amountOutHuman - inHuman) * tokenPrice
                            val loanFeeBps = ChainRegistry.lendersForChain(ch.id).firstOrNull { it.verified }?.feeBps ?: 5
                            val estLoanFeeUsd = inHuman * tokenPrice * (loanFeeBps / 10_000.0)
                            val gasPrice = evmRpc.getGasPrice(rpcUrlFor(ch)).getOrDefault(BigInteger.ZERO)
                            val estGasEth = gasPrice.toBigDecimal().multiply(BigDecimal.valueOf(350_000L))
                                .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
                            val estGasUsd = estGasEth * (spot[ch.id] ?: 0.0)
                            opps += ArbitrageOpportunity(
                                id = "${ch.id}_${wrapped.symbol}_${stable.symbol}",
                                chainId = ch.id,
                                pairLabel = "${wrapped.symbol}/${stable.symbol}",
                                tokenInAddress = wrapped.address,
                                tokenInSymbol = wrapped.symbol,
                                tokenInDecimals = wrapped.decimals,
                                tokenOutAddress = stable.address,
                                tokenOutSymbol = stable.symbol,
                                tokenOutDecimals = stable.decimals,
                                amountInHuman = String.format(Locale.US, "%.8f", inHuman).trimEnd('0').trimEnd('.'),
                                routeABuy = "ParaSwap",
                                routeBSell = "ParaSwap",
                                routeAOutHuman = mid.amountOutHuman,
                                routeBOutHuman = back.amountOutHuman,
                                grossDiffUsd = grossDiffUsd,
                                estLoanFeeUsd = estLoanFeeUsd,
                                estGasUsd = estGasUsd,
                                netProfitUsd = grossDiffUsd - estLoanFeeUsd - estGasUsd
                            )
                        } else if (ch.family == ChainFamily.SOLANA) {
                            val solMint = "So11111111111111111111111111111111111111112"
                            val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
                            val solPrice = spot["sol"] ?: 0.0
                            val conv = LoanSizing.usdToToken(loanUsd, solPrice, 9)
                            val amountIn = conv?.rawAmount ?: BigInteger.TEN.pow(9)
                            val inHuman = conv?.tokenAmount ?: 1.0
                            val legA = aggregators.fetchJupiterQuote(solMint, usdcMint, amountIn, 6).getOrThrow()
                            val legB = aggregators.fetchJupiterQuote(usdcMint, solMint, legA.amountOutRaw, 9).getOrThrow()
                            val grossUsd = (legB.amountOutHuman - inHuman) * solPrice
                            val estGasUsd = 0.00001 * solPrice
                            opps += ArbitrageOpportunity(
                                id = "sol_SOL_USDC",
                                chainId = "sol",
                                pairLabel = "SOL/USDC",
                                tokenInAddress = solMint,
                                tokenInSymbol = "SOL",
                                tokenInDecimals = 9,
                                tokenOutAddress = usdcMint,
                                tokenOutSymbol = "USDC",
                                tokenOutDecimals = 6,
                                amountInHuman = String.format(Locale.US, "%.8f", inHuman).trimEnd('0').trimEnd('.'),
                                routeABuy = "Jupiter v1",
                                routeBSell = "Jupiter v1",
                                routeAOutHuman = legA.amountOutHuman,
                                routeBOutHuman = legB.amountOutHuman,
                                grossDiffUsd = grossUsd,
                                estLoanFeeUsd = 0.0,
                                estGasUsd = estGasUsd,
                                netProfitUsd = grossUsd - estGasUsd
                            )
                        }
                    }.onFailure { err -> errs += "${ch.name}: ${err.message}" }
                }
                _uiState.update {
                    it.copy(
                        nativePricesUsd = spot,
                        arbitrageOpps = opps.sortedByDescending { o -> o.netProfitUsd },
                        discoverScanning = false,
                        discoverError = errs.firstOrNull()?.takeIf { opps.isEmpty() },
                        discoverLastRefreshMs = System.currentTimeMillis()
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(discoverScanning = false, discoverError = err.message ?: "Scan failed", discoverLastRefreshMs = System.currentTimeMillis()) }
            }
        }
    }

    fun scanLiquidations() {
        val enabledIds = _uiState.value.settings.enabledChainIds
        _uiState.update { it.copy(liquidationsScanning = true, liquidationsError = null) }
        if (offlineMode) {
            _uiState.update { it.copy(liquidationsScanning = false, liquidationsError = "Offline test mode: network is disabled", liquidationsLastRefreshMs = System.currentTimeMillis()) }
            return
        }
        launchSafe {
            runCatching {
                val found = mutableListOf<LiquidationOpportunity>()
                val errs = mutableListOf<String>()
                // 1. Live Morpho Blue GraphQL API (Ethereum + Base)
                lendingApi.scanMorphoLiquidations(limit = 12).fold(
                    onSuccess = { list -> found += list.filter { it.chainId in enabledIds } },
                    onFailure = { errs += "Morpho: ${it.message}" }
                )
                // 2. Indexer-free Aave V3 / Spark Borrow event log scan (last 50,000 blocks)
                ChainRegistry.CHAINS.filter { it.id in enabledIds && it.id in setOf("eth", "base", "arb") }.forEach { ch ->
                    lendingApi.scanAaveBorrowersForLiquidations(ch, rpcUrlFor(ch)).fold(
                        onSuccess = { found += it },
                        onFailure = { errs += "${ch.name} Aave logs: ${it.message}" }
                    )
                }
                _uiState.update {
                    it.copy(
                        liquidationOpps = found.sortedByDescending { o -> o.estNetUsd },
                        liquidationsScanning = false,
                        liquidationsError = errs.firstOrNull()?.takeIf { found.isEmpty() },
                        liquidationsLastRefreshMs = System.currentTimeMillis()
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(liquidationsScanning = false, liquidationsError = err.message ?: "Scan failed", liquidationsLastRefreshMs = System.currentTimeMillis()) }
            }
        }
    }

    /** Discover deal card: one tap builds the deal at the Settings loan size, simulates, then sends if it passes. */
    fun flashDeal(dealId: String, sizeUsdOverride: Double? = null) {
        val state = _uiState.value
        // New scanner deal: execute the best (or chosen-size) live route directly at that size.
        // The flash engine re-simulates on chain before anything is signed.
        val scanDeal = state.scanDeals.firstOrNull { it.id == dealId }
        if (scanDeal != null) {
            val pick = sizeUsdOverride?.let { usd -> scanDeal.bySize.firstOrNull { kotlin.math.abs(it.sizeUsd - usd) < 0.01 } } ?: scanDeal.best
            val cfg = ChainConfigResolver.effective(state.settings, pick.chainId)
            markDeal(dealId, DealExecResult(DealStatus.RUNNING, "Re-quoting ${scanDeal.pairLabel} at ${app.flash.data.ScanSizes.format(pick.sizeUsd)}…"))
            if (offlineMode) {
                markDeal(dealId, DealExecResult(DealStatus.FAILED, "Offline test mode: network is disabled"))
                return
            }
            launchSafe {
                val fresh = runCatching { scanner.requote(pick, cfg, state.activeWallet) }.getOrNull()
                if (fresh == null) {
                    markDeal(dealId, DealExecResult(DealStatus.FAILED, "Re-quote failed: no fresh quote. Nothing was sent."))
                    return@launchSafe
                }
                val floor = cfg.minNetUsd
                if (fresh.netProfitUsd <= 0.0 || fresh.netProfitUsd < floor) {
                    val msg = "Blocked: fresh re-quote net is ${app.flash.data.ScanSizes.format(fresh.netProfitUsd)} (gross ${app.flash.data.ScanSizes.format(fresh.grossDiffUsd)}, loan fee ${app.flash.data.ScanSizes.format(fresh.loanFeeUsd)}, gas ${app.flash.data.ScanSizes.format(fresh.gasUsd)}), below the ${app.flash.data.ScanSizes.format(floor)} floor. The spread moved; nothing was sent."
                    markDeal(dealId, DealExecResult(DealStatus.FAILED, msg))
                    return@launchSafe
                }
                val chain = ChainRegistry.chainById(pick.chainId)
                val lenders = ChainRegistry.lendersForChain(pick.chainId).filter { it.verified && it.feeBps != null }
                val lenderId = lenders.firstOrNull { it.name == fresh.lenderName || it.name == pick.lenderName }?.id
                    ?: lenders.minByOrNull { it.feeBps ?: Int.MAX_VALUE }?.id.orEmpty()
                val amountHuman = String.format(Locale.US, "%.8f", fresh.amountInHuman).trimEnd('0').trimEnd('.')
                markDeal(dealId, DealExecResult(DealStatus.RUNNING, "Re-quote net ${app.flash.data.ScanSizes.format(fresh.netProfitUsd)} · simulating on chain…"))
                simulateFlashLoan(
                    chain = chain,
                    lenderId = lenderId,
                    strategy = FlashStrategy.ARBITRAGE,
                    tokenInSymbol = fresh.tokenInSymbol,
                    tokenOutSymbol = fresh.tokenOutSymbol,
                    amountHuman = amountHuman,
                    autoExecute = true,
                    dealId = dealId,
                    buyVenue = fresh.buySourceId.ifBlank { pick.buySourceId },
                    sellVenue = fresh.sellSourceId.ifBlank { pick.sellSourceId }
                )
            }
            return
        }
        val opp = state.arbitrageOpps.firstOrNull { it.id == dealId }
        if (opp != null) {
            markDeal(dealId, DealExecResult(DealStatus.RUNNING, "Building at Settings loan size…"))
            val chain = ChainRegistry.chainById(opp.chainId)
            val lenderId = ChainRegistry.lendersForChain(opp.chainId).firstOrNull { it.verified }?.id.orEmpty()
            val tokens = ChainRegistry.tokensForChain(opp.chainId)
            val wrapped = tokens.firstOrNull { it.address.equals(opp.tokenInAddress, true) } ?: tokens.firstOrNull { !it.isStable }
            val loanUsd = state.settings.loanSizeUsd
            val price = wrapped?.let { prices.priceForSymbol(opp.chainId, it.symbol, state.nativePricesUsd) } ?: 0.0
            val amountHuman = wrapped?.let { LoanSizing.usdToToken(loanUsd, price, it.decimals)?.tokenAmount }?.let { String.format(Locale.US, "%.8f", it).trimEnd('0').trimEnd('.') } ?: opp.amountInHuman
            simulateFlashLoan(chain, lenderId, FlashStrategy.ARBITRAGE, opp.tokenInSymbol, opp.tokenOutSymbol, amountHuman, autoExecute = true, dealId = dealId)
            return
        }
        val liq = state.liquidationOpps.firstOrNull { it.id == dealId } ?: return
        markDeal(dealId, DealExecResult(DealStatus.RUNNING, "Building liquidation at Settings loan size…"))
        val chain = ChainRegistry.chainById(liq.chainId)
        val lenderId = ChainRegistry.lendersForChain(liq.chainId).firstOrNull { it.verified }?.id.orEmpty()
        val debtHuman = runCatching {
            val raw = if (liq.debtRaw.isNotBlank()) BigInteger(liq.debtRaw) else BigInteger.ZERO
            if (raw.signum() > 0) {
                raw.toBigDecimal().divide(BigDecimal.TEN.pow(liq.debtDecimals), MathContext.DECIMAL64).toDouble()
            } else 0.0
        }.getOrDefault(0.0)
        val amountHuman = if (debtHuman > 0.0) {
            String.format(Locale.US, "%.8f", debtHuman).trimEnd('0').trimEnd('.')
        } else {
            val price = prices.priceForSymbol(liq.chainId, liq.debtSymbol, state.nativePricesUsd) ?: 0.0
            LoanSizing.usdToToken(state.settings.loanSizeUsd, price, liq.debtDecimals)?.tokenAmount?.let { String.format(Locale.US, "%.8f", it).trimEnd('0').trimEnd('.') } ?: ""
        }
        if (amountHuman.isBlank()) {
            markDeal(dealId, DealExecResult(DealStatus.FAILED, "No live price for ${liq.debtSymbol}; cannot size the loan."))
            return
        }
        simulateFlashLoan(
            chain = chain,
            lenderId = lenderId,
            strategy = FlashStrategy.LIQUIDATION,
            tokenInSymbol = liq.debtSymbol,
            tokenOutSymbol = liq.collateralSymbol,
            amountHuman = amountHuman,
            borrowerAddress = liq.borrower,
            poolOverride = liq.poolAddress,
            autoExecute = true,
            dealId = dealId
        )
    }

    // ---------- Flash Real eth_call Simulation (All 9 Distinct Strategy Builders) & Execution ----------
    fun simulateFlashLoan(
        chain: ChainSpec,
        lenderId: String,
        strategy: FlashStrategy,
        tokenInSymbol: String,
        tokenOutSymbol: String,
        amountHuman: String,
        borrowerAddress: String = "",
        customSteps: List<app.flash.data.CustomFlashStep> = emptyList(),
        poolOverride: String? = null,
        autoExecute: Boolean = false,
        dealId: String? = null,
        buyVenue: String = "",
        sellVenue: String = ""
    ) {
        val amount = amountHuman.toDoubleOrNull()?.takeIf { it > 0.0 }
        if (amount == null) {
            _uiState.update { it.copy(flashSimulation = FlashSimulationResult(false, revertReason = "Enter a valid positive borrow amount.")) }
            return
        }
        val lender = ChainRegistry.lendersForChain(chain.id).firstOrNull { it.id == lenderId }
        if (lender == null || !lender.verified) {
            _uiState.update { it.copy(flashSimulation = FlashSimulationResult(false, revertReason = "Selected lender is not verified yet.")) }
            return
        }
        FlashStrategyBuilder.chainSupportNote(strategy, chain.id)?.let { note ->
            _uiState.update { it.copy(flashSimulation = FlashSimulationResult(false, revertReason = note)) }
            if (dealId != null) markDeal(dealId, DealExecResult(DealStatus.FAILED, note))
            return
        }
        if (offlineMode) {
            val msg = "Offline test mode: network is disabled"
            _uiState.update { it.copy(flashSimulating = false, flashSimulation = FlashSimulationResult(false, assetSymbol = tokenInSymbol, revertReason = msg)) }
            if (dealId != null) markDeal(dealId, DealExecResult(DealStatus.FAILED, msg))
            return
        }
        val tokens = ChainRegistry.tokensForChain(chain.id)
        val tIn = tokens.firstOrNull { it.symbol.equals(tokenInSymbol, true) } ?: tokens.firstOrNull()
        val tOut = tokens.firstOrNull { it.symbol.equals(tokenOutSymbol, true) } ?: tokens.lastOrNull()
        if (chain.id != "rh" && (tIn == null || tOut == null || tIn.address == tOut.address)) {
            _uiState.update { it.copy(flashSimulation = FlashSimulationResult(false, revertReason = "Select two different verified tokens on ${chain.name}.")) }
            return
        }
        val activeIn = tIn ?: TokenSpec(chain.id, tokenInSymbol, tokenInSymbol, TradeAbi.ZERO, 18)
        val activeOut = tOut ?: TokenSpec(chain.id, tokenOutSymbol, tokenOutSymbol, TradeAbi.ZERO, 18)

        _uiState.update { it.copy(flashSimulating = true, flashSimulation = null) }
        launchSafe {
            val spot = runCatching { prices.fetchNativePricesUsd() }.getOrDefault(emptyMap())
            val executorAddr = _uiState.value.executorFor(chain.id)
            val wallet = _uiState.value.activeWallet
            val url = rpcUrlFor(chain)
            val requestedRaw = BigDecimal.valueOf(amount).multiply(BigDecimal.TEN.pow(activeIn.decimals)).toBigInteger()
            // Cap the loan by the lender's real available liquidity on chain.
            val availableRaw = runCatching { readAvailableLiquidityRaw(url, lender, activeIn) }.getOrNull()
            val cap = availableRaw?.let { LoanSizing.capByLiquidity(requestedRaw, amount, it, activeIn.decimals) }
            val amountRaw = if (cap != null && cap.capped) cap.amountRaw else requestedRaw
            val effectiveHuman = if (cap != null && cap.capped) cap.amountHuman else amount
            val liquidityNote = if (cap != null && cap.capped) {
                if (cap.amountRaw.signum() <= 0) "No available liquidity from ${lender.name} for ${activeIn.symbol}."
                else "Loan capped from $amount to ${String.format(Locale.US, "%.6f", cap.amountHuman)} ${activeIn.symbol} (lender has ${String.format(Locale.US, "%.6f", cap.availableHuman)} available)."
            } else null
            if (cap != null && cap.capped && cap.amountRaw.signum() <= 0) {
                val res = FlashSimulationResult(
                    isSuccess = false,
                    assetSymbol = activeIn.symbol,
                    routeSummary = "${strategy.label}: ${lender.name}",
                    revertReason = liquidityNote,
                    profitRecipient = wallet?.evmAddress.orEmpty()
                )
                _uiState.update { it.copy(flashSimulating = false, flashSimulation = res) }
                if (dealId != null) markDeal(dealId, DealExecResult(DealStatus.FAILED, liquidityNote ?: "No liquidity"))
                return@launchSafe
            }
            val feeBps = lender.feeBps ?: 0
            val loanFeeToken = effectiveHuman * (feeBps / 10_000.0)
            val priceIn = prices.priceForSymbol(chain.id, activeIn.symbol, spot) ?: 0.0
            val loanFeeUsd = loanFeeToken * priceIn

            if (executorAddr.isNullOrBlank() || wallet == null) {
                _uiState.update {
                    it.copy(
                        flashSimulating = false,
                        flashSimulation = FlashSimulationResult(
                            isSuccess = false,
                            assetSymbol = activeIn.symbol,
                            loanFeeToken = loanFeeToken,
                            loanFeeUsd = loanFeeUsd,
                            routeSummary = "${strategy.label}: ${lender.name}",
                            revertReason = "Deploy FlashExecutor in Wallet first to run on-chain eth_call simulation.",
                            profitRecipient = wallet?.evmAddress.orEmpty()
                        )
                    )
                }
                if (dealId != null) markDeal(dealId, DealExecResult(DealStatus.FAILED, "Deploy FlashExecutor in Wallet first."))
                return@launchSafe
            }

            // Robinhood Chain (4663) Uniswap v4 PoolManager unlock callback simulation path
            if (chain.id == "rh") {
                val runData = FlashAbi.executorRun(
                    lender = TradeAbi.EXPECTED_POOL_MANAGER,
                    kind = FlashAbi.LenderKind.UNIV4_POOL_MANAGER,
                    asset = activeIn.address,
                    amount = amountRaw,
                    steps = emptyList(),
                    minProfit = BigInteger.ZERO
                )
                val bn = evmRpc.getBlockNumber(url).getOrDefault(0L)
                val callRes = evmRpc.ethCall(url, executorAddr, runData, from = wallet.evmAddress)
                val rhResult = FlashSimulationResult(
                    isSuccess = callRes.isSuccess,
                    assetSymbol = activeIn.symbol,
                    routeSummary = "Robinhood v4 PoolManager unlock · block #$bn",
                    simulatedOnChain = true,
                    simulatedBlock = bn,
                    executorAddress = executorAddr,
                    calldataHex = if (callRes.isSuccess) runData else "",
                    revertReason = callRes.exceptionOrNull()?.message,
                    profitRecipient = wallet.evmAddress,
                    liquidityNote = liquidityNote
                )
                _uiState.update { it.copy(flashSimulating = false, flashSimulation = rhResult) }
                if (dealId != null) {
                    if (!rhResult.isSuccess) {
                        markDeal(dealId, DealExecResult(DealStatus.FAILED, rhResult.revertReason ?: "Simulation failed"))
                    } else if (autoExecute) {
                        markDeal(dealId, performExecution(chain, url, wallet, rhResult, switchToActivity = false))
                    }
                }
                return@launchSafe
            }

            val effCfg = ChainConfigResolver.effective(_uiState.value.settings, chain.id)
            val slippageBps = (effCfg.slippagePct * 100.0).toInt().coerceIn(1, 2500)
            val aavePool = poolOverride?.takeIf { EvmCrypto.isValidAddress(it) }
                ?: ChainRegistry.aavePoolsForChain(chain.id).firstOrNull()?.address.orEmpty()

            val build: StrategyBuildResult = when (strategy) {
                FlashStrategy.ARBITRAGE -> {
                    // Build exactly the route the scanner priced: same buy venue, same sell venue.
                    // A same-venue round trip is valid (the aggregator routes each direction through different pools).
                    suspend fun quoteOn(venue: String, fromAddr: String, fromDec: Int, toAddr: String, toDec: Int, raw: BigInteger) = when (venue) {
                        "kyber" -> aggregators.fetchKyberQuote(chain, fromAddr, toAddr, raw, toDec).getOrNull()
                        else -> aggregators.fetchParaSwapQuote(chain, fromAddr, fromDec, toAddr, toDec, raw).getOrNull()
                    }
                    suspend fun buildOn(venue: String, rawJson: String) = when (venue) {
                        "kyber" -> aggregators.buildKyberTx(chain, rawJson, executorAddr, executorAddr, slippageBps).getOrNull()
                        else -> aggregators.buildParaSwapTx(chain, rawJson, slippageBps, executorAddr, true).getOrNull()
                    }
                    val buyV = buyVenue.ifBlank { "paraswap" }
                    val sellV = sellVenue.ifBlank { buyV }
                    val qA = quoteOn(buyV, activeIn.address, activeIn.decimals, activeOut.address, activeOut.decimals, amountRaw)
                    val qB = qA?.let { quoteOn(sellV, activeOut.address, activeOut.decimals, activeIn.address, activeIn.decimals, it.amountOutRaw) }
                    if (qA == null || qB == null) {
                        StrategyBuildResult.Unavailable("Fresh quote unavailable on ${if (qA == null) buyV else sellV} (rate-limited or no route). Nothing was sent.")
                    } else if (qB.amountOutRaw <= amountRaw) {
                        StrategyBuildResult.Unavailable("Spread closed: fresh round trip returns less than the loan. Nothing was sent.")
                    } else {
                        val txA = buildOn(buyV, qA.rawJson)
                        val txB = buildOn(sellV, qB.rawJson)
                        if (txA != null && txB != null) {
                            FlashStrategyBuilder.buildArbitrage(txA, txB, activeIn.address, activeOut.address, amountRaw, qA.amountOutRaw, activeIn.symbol, activeOut.symbol)
                        } else {
                            StrategyBuildResult.Unavailable("Could not build swap calldata on ${if (txA == null) buyV else sellV}. Nothing was sent.")
                        }
                    }
                }
                FlashStrategy.TRIANGULAR_ARB -> {
                    val midToken = tokens.firstOrNull { it.address != activeIn.address && it.address != activeOut.address }
                    if (midToken == null) {
                        StrategyBuildResult.Unavailable("Need at least 3 verified tokens on ${chain.name} for triangular arbitrage.")
                    } else {
                        val q1 = aggregators.fetchParaSwapQuote(chain, activeIn.address, activeIn.decimals, activeOut.address, activeOut.decimals, amountRaw).getOrNull()
                        val q2 = q1?.let { aggregators.fetchParaSwapQuote(chain, activeOut.address, activeOut.decimals, midToken.address, midToken.decimals, it.amountOutRaw).getOrNull() }
                        val q3 = q2?.let { aggregators.fetchParaSwapQuote(chain, midToken.address, midToken.decimals, activeIn.address, activeIn.decimals, it.amountOutRaw).getOrNull() }
                        if (q1 != null && q2 != null && q3 != null) {
                            val tx1 = aggregators.buildParaSwapTx(chain, q1.rawJson, slippageBps, executorAddr, true).getOrNull()
                            val tx2 = aggregators.buildParaSwapTx(chain, q2.rawJson, slippageBps, executorAddr, true).getOrNull()
                            val tx3 = aggregators.buildParaSwapTx(chain, q3.rawJson, slippageBps, executorAddr, true).getOrNull()
                            if (tx1 != null && tx2 != null && tx3 != null) {
                                FlashStrategyBuilder.buildTriangularArbitrage(tx1, tx2, tx3, activeIn.address, activeOut.address, midToken.address, amountRaw, q1.amountOutRaw, q2.amountOutRaw, activeIn.symbol, activeOut.symbol, midToken.symbol)
                            } else StrategyBuildResult.Unavailable("Failed to assemble 3-leg ParaSwap calldata.")
                        } else StrategyBuildResult.Unavailable("One or more triangular swap quotes unavailable (${activeIn.symbol}→${activeOut.symbol}→${midToken.symbol}→${activeIn.symbol}).")
                    }
                }
                FlashStrategy.LIQUIDATION -> {
                    if (!EvmCrypto.isValidAddress(borrowerAddress)) {
                        StrategyBuildResult.Unavailable("Enter a target borrower 0x address (or tap a row in Discover → Liquidations).")
                    } else {
                        val qSwap = aggregators.fetchParaSwapQuote(chain, activeOut.address, activeOut.decimals, activeIn.address, activeIn.decimals, amountRaw).getOrNull()
                        val txSwap = qSwap?.let { aggregators.buildParaSwapTx(chain, it.rawJson, slippageBps, executorAddr, true).getOrNull() }
                        if (txSwap != null && qSwap != null) {
                            FlashStrategyBuilder.buildAaveLiquidation(aavePool, activeOut.address, activeIn.address, borrowerAddress, amountRaw, txSwap, qSwap.amountOutRaw, activeOut.symbol, activeIn.symbol)
                        } else StrategyBuildResult.Unavailable("Collateral→debt swap quote unavailable for liquidation.")
                    }
                }
                FlashStrategy.COLLATERAL_SWAP -> {
                    val resData = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, aavePool, FlashAbi.aaveGetReserveData(activeIn.address)).getOrNull())
                    val aToken = resData?.aTokenAddress.orEmpty()
                    val qSwap = aggregators.fetchParaSwapQuote(chain, activeIn.address, activeIn.decimals, activeOut.address, activeOut.decimals, amountRaw).getOrNull()
                    val txSwap = qSwap?.let { aggregators.buildParaSwapTx(chain, it.rawJson, slippageBps, executorAddr, true).getOrNull() }
                    if (aToken.isBlank()) {
                        StrategyBuildResult.Unavailable("Could not read aToken address from Aave V3 getReserveData.")
                    } else if (txSwap == null || qSwap == null) {
                        StrategyBuildResult.Unavailable("Collateral swap route quote unavailable.")
                    } else {
                        FlashStrategyBuilder.buildCollateralSwapForExecutor(aavePool, aToken, executorAddr, activeIn.address, activeOut.address, amountRaw, txSwap, qSwap.amountOutRaw, wallet.evmAddress, activeIn.symbol, activeOut.symbol)
                    }
                }
                FlashStrategy.DEBT_SWAP -> {
                    val resData = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, aavePool, FlashAbi.aaveGetReserveData(activeOut.address)).getOrNull())
                    val vDebt = resData?.variableDebtTokenAddress.orEmpty()
                    val qSwap = aggregators.fetchParaSwapQuote(chain, activeOut.address, activeOut.decimals, activeIn.address, activeIn.decimals, amountRaw).getOrNull()
                    val txSwap = qSwap?.let { aggregators.buildParaSwapTx(chain, it.rawJson, slippageBps, executorAddr, true).getOrNull() }
                    if (vDebt.isBlank()) {
                        StrategyBuildResult.Unavailable("Could not read variableDebtToken address from Aave V3.")
                    } else if (txSwap == null || qSwap == null) {
                        StrategyBuildResult.Unavailable("Debt swap route quote unavailable.")
                    } else {
                        FlashStrategyBuilder.buildDebtSwap(aavePool, activeIn.address, activeOut.address, qSwap.amountOutRaw, amountRaw, txSwap, wallet.evmAddress, activeIn.symbol, activeOut.symbol)
                    }
                }
                FlashStrategy.REFINANCE -> {
                    val pools = ChainRegistry.aavePoolsForChain(chain.id)
                    if (pools.size < 2) {
                        StrategyBuildResult.Unavailable("Refinance requires two verified pools on ${chain.name} (Aave V3 ↔ Spark on Ethereum).")
                    } else {
                        val src = pools.firstOrNull { it.id == "eth_aave_v3" } ?: pools[0]
                        val dst = pools.firstOrNull { it.id == "eth_spark" } ?: pools[1]
                        val srcRes = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, src.address, FlashAbi.aaveGetReserveData(activeOut.address)).getOrNull())
                        val dstRes = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, dst.address, FlashAbi.aaveGetReserveData(activeIn.address)).getOrNull())
                        if (srcRes == null || dstRes == null) {
                            StrategyBuildResult.Unavailable("Could not read Aave/Spark reserve token addresses.")
                        } else {
                            FlashStrategyBuilder.buildRefinanceAavePair(src.address, dst.address, srcRes.aTokenAddress, executorAddr, activeOut.address, activeIn.address, amountRaw, amountRaw, wallet.evmAddress, src.name, dst.name)
                        }
                    }
                }
                FlashStrategy.LEVERAGE -> {
                    val qSwap = aggregators.fetchParaSwapQuote(chain, activeIn.address, activeIn.decimals, activeOut.address, activeOut.decimals, amountRaw).getOrNull()
                    val txSwap = qSwap?.let { aggregators.buildParaSwapTx(chain, it.rawJson, slippageBps, executorAddr, true).getOrNull() }
                    if (txSwap == null || qSwap == null) {
                        StrategyBuildResult.Unavailable("Leverage swap quote unavailable.")
                    } else {
                        FlashStrategyBuilder.buildLeverageUp(aavePool, activeOut.address, activeIn.address, amountRaw, txSwap, qSwap.amountOutRaw, wallet.evmAddress, activeOut.symbol, activeIn.symbol)
                    }
                }
                FlashStrategy.CLOSE_POSITION -> {
                    val resData = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, aavePool, FlashAbi.aaveGetReserveData(activeOut.address)).getOrNull())
                    val aToken = resData?.aTokenAddress.orEmpty()
                    val qSwap = aggregators.fetchParaSwapQuote(chain, activeOut.address, activeOut.decimals, activeIn.address, activeIn.decimals, amountRaw).getOrNull()
                    val txSwap = qSwap?.let { aggregators.buildParaSwapTx(chain, it.rawJson, slippageBps, executorAddr, true).getOrNull() }
                    if (aToken.isBlank()) {
                        StrategyBuildResult.Unavailable("Could not read aToken address for ${activeOut.symbol}.")
                    } else if (txSwap == null || qSwap == null) {
                        StrategyBuildResult.Unavailable("Collateral→debt swap quote unavailable.")
                    } else {
                        FlashStrategyBuilder.buildClosePosition(aavePool, aToken, executorAddr, activeOut.address, activeIn.address, qSwap.amountOutRaw, amountRaw, txSwap, wallet.evmAddress, activeOut.symbol, activeIn.symbol)
                    }
                }
                FlashStrategy.CUSTOM -> {
                    if (customSteps.isEmpty()) {
                        StrategyBuildResult.Unavailable("Add at least one custom step before simulating.")
                    } else {
                        val built = mutableListOf<FlashAbi.ExecutorStep>()
                        val descs = mutableListOf<String>()
                        var failMsg: String? = null
                        for ((idx, cs) in customSteps.withIndex()) {
                            val tkA = tokens.firstOrNull { it.symbol.equals(cs.tokenIn, true) } ?: activeIn
                            val tkB = tokens.firstOrNull { it.symbol.equals(cs.tokenOut, true) } ?: activeOut
                            val raw = cs.amount.toBigDecimalOrNull()?.multiply(BigDecimal.TEN.pow(tkA.decimals))?.toBigInteger() ?: amountRaw
                            val swapTx = if (cs.kind == app.flash.data.CustomStepKind.SWAP) {
                                val q = aggregators.fetchParaSwapQuote(chain, tkA.address, tkA.decimals, tkB.address, tkB.decimals, raw).getOrNull()
                                q?.let { aggregators.buildParaSwapTx(chain, it.rawJson, slippageBps, executorAddr, true).getOrNull() }
                            } else null
                            val res = FlashStrategyBuilder.buildCustomStep(cs, aavePool, executorAddr, tkA.address, tkB.address, raw, wallet.evmAddress, swapTx)
                            if (res.isSuccess) {
                                built += res.getOrThrow()
                                descs += "${idx + 1}. ${cs.kind.label}: ${tkA.symbol} → ${tkB.symbol}"
                            } else {
                                failMsg = "Step ${idx + 1}: ${res.exceptionOrNull()?.message}"
                                break
                            }
                        }
                        if (failMsg != null) StrategyBuildResult.Unavailable(failMsg)
                        else StrategyBuildResult.Ready(built, "Custom (${built.size} steps)", descs)
                    }
                }
            }

            if (build is StrategyBuildResult.Unavailable) {
                _uiState.update {
                    it.copy(
                        flashSimulating = false,
                        flashSimulation = FlashSimulationResult(
                            isSuccess = false,
                            assetSymbol = activeIn.symbol,
                            loanFeeToken = loanFeeToken,
                            loanFeeUsd = loanFeeUsd,
                            routeSummary = "${strategy.label}: ${lender.name}",
                            revertReason = build.reason,
                            profitRecipient = wallet.evmAddress,
                            liquidityNote = liquidityNote
                        )
                    )
                }
                if (dealId != null) markDeal(dealId, DealExecResult(DealStatus.FAILED, build.reason))
                return@launchSafe
            }

            val ready = build as StrategyBuildResult.Ready

            // Approvals the signer must grant to FlashExecutor; the same Execute tap sends them first.
            val requiredApprovals: List<FlashApproval> = runCatching {
                when (strategy) {
                    FlashStrategy.COLLATERAL_SWAP -> {
                        val aToken = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, aavePool, FlashAbi.aaveGetReserveData(activeIn.address)).getOrNull())?.aTokenAddress.orEmpty()
                        if (EvmCrypto.isValidAddress(aToken)) listOf(FlashApproval(FlashBackend.APPROVAL_ERC20, aToken, activeIn.address, executorAddr, amountRaw, "a${activeIn.symbol} for FlashExecutor")) else emptyList()
                    }
                    FlashStrategy.DEBT_SWAP -> {
                        val vDebt = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, aavePool, FlashAbi.aaveGetReserveData(activeOut.address)).getOrNull())?.variableDebtTokenAddress.orEmpty()
                        if (EvmCrypto.isValidAddress(vDebt)) listOf(FlashApproval(FlashBackend.APPROVAL_DELEGATION, vDebt, activeOut.address, executorAddr, amountRaw, "${activeOut.symbol} credit delegation")) else emptyList()
                    }
                    else -> emptyList()
                }
            }.getOrDefault(emptyList())

            // Pre-flight on-chain allowedTargets check for every step target!
            val targetCalls = ready.steps.map { it.target }.distinct()
            val allowRes = evmRpc.ethCallBatch(url, targetCalls.map { executorAddr to FlashAbi.executorAllowedTargets(it) }).getOrNull().orEmpty()
            val blockedTarget = targetCalls.indices.firstOrNull { idx ->
                TradeAbi.words(allowRes.getOrNull(idx)).firstOrNull()?.signum() == 0
            }?.let { targetCalls[it] }
            if (blockedTarget != null) {
                _uiState.update {
                    it.copy(
                        flashSimulating = false,
                        flashSimulation = FlashSimulationResult(
                            isSuccess = false,
                            assetSymbol = activeIn.symbol,
                            routeSummary = "${strategy.label}: ${ready.routeLabel}",
                            unallowlistedTarget = blockedTarget,
                            stepDescriptions = ready.stepDescriptions,
                            revertReason = "Router not allowlisted: $blockedTarget. Open Wallet to allowlist it with one tap.",
                            profitRecipient = wallet.evmAddress,
                            liquidityNote = liquidityNote
                        )
                    )
                }
                if (dealId != null) markDeal(dealId, DealExecResult(DealStatus.FAILED, "Router not allowlisted: $blockedTarget"))
                return@launchSafe
            }

            val lenderKind = when {
                lender.id.contains("balancer") -> FlashAbi.LenderKind.BALANCER_V2
                lender.id.contains("morpho") -> FlashAbi.LenderKind.MORPHO_BLUE
                else -> FlashAbi.LenderKind.AAVE_V3
            }
            val minProfitRaw = if (priceIn > 0) {
                BigDecimal.valueOf(effCfg.minNetUsd / priceIn)
                    .multiply(BigDecimal.TEN.pow(activeIn.decimals)).toBigInteger()
            } else BigInteger.ZERO
            val runCalldata = FlashAbi.executorRun(lender.address, lenderKind, activeIn.address, amountRaw, ready.steps, minProfitRaw)
            val blockNum = evmRpc.getBlockNumber(url).getOrDefault(0L)
            val callRes = evmRpc.ethCall(url, executorAddr, runCalldata, from = wallet.evmAddress)
            if (callRes.isSuccess) {
                val profitRaw = TradeAbi.words(callRes.getOrNull()).firstOrNull() ?: BigInteger.ZERO
                val profitTok = profitRaw.toBigDecimal().divide(BigDecimal.TEN.pow(activeIn.decimals), MathContext.DECIMAL64).toDouble()
                val profitUsd = profitTok * priceIn
                val gasEst = evmRpc.estimateGas(url, wallet.evmAddress, executorAddr, runCalldata).getOrDefault(BigInteger.valueOf(550_000L))
                val gasPrice = evmRpc.getGasPrice(url).getOrDefault(BigInteger.ZERO)
                val gasEth = gasEst.multiply(gasPrice).toBigDecimal().divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
                val gasUsd = gasEth * (spot[chain.id] ?: 0.0)
                _uiState.update {
                    it.copy(
                        flashSimulating = false,
                        flashSimulation = FlashSimulationResult(
                            isSuccess = true,
                            grossProfitToken = profitTok + loanFeeToken,
                            grossProfitUsd = profitUsd + loanFeeUsd,
                            loanFeeToken = loanFeeToken,
                            loanFeeUsd = loanFeeUsd,
                            gasFeeToken = gasEth,
                            gasFeeUsd = gasUsd,
                            netProfitToken = profitTok,
                            netProfitUsd = profitUsd - gasUsd,
                            assetSymbol = activeIn.symbol,
                            routeSummary = "${strategy.label}: ${ready.routeLabel} · block #$blockNum",
                            simulatedOnChain = true,
                            simulatedBlock = blockNum,
                            executorAddress = executorAddr,
                            calldataHex = runCalldata,
                            gasLimit = gasEst,
                            stepDescriptions = ready.stepDescriptions,
                            profitRecipient = wallet.evmAddress,
                            liquidityNote = liquidityNote,
                            approvals = requiredApprovals
                        )
                    )
                }
                if (autoExecute && dealId != null) {
                    val simNow = _uiState.value.flashSimulation
                    if (simNow != null) {
                        markDeal(dealId, performExecution(chain, url, wallet, simNow, switchToActivity = false))
                    }
                }
            } else {
                val reason = callRes.exceptionOrNull()?.message ?: "eth_call reverted"
                _uiState.update {
                    it.copy(
                        flashSimulating = false,
                        flashSimulation = FlashSimulationResult(
                            isSuccess = false,
                            assetSymbol = activeIn.symbol,
                            loanFeeToken = loanFeeToken,
                            loanFeeUsd = loanFeeUsd,
                            routeSummary = "${strategy.label}: ${ready.routeLabel} · block #$blockNum",
                            simulatedOnChain = true,
                            simulatedBlock = blockNum,
                            executorAddress = executorAddr,
                            stepDescriptions = ready.stepDescriptions,
                            revertReason = reason,
                            profitRecipient = wallet.evmAddress,
                            liquidityNote = liquidityNote,
                            approvals = requiredApprovals
                        )
                    )
                }
                if (dealId != null) markDeal(dealId, DealExecResult(DealStatus.FAILED, reason))
            }
        }
    }

    private fun markDeal(dealId: String, result: DealExecResult) {
        _uiState.update { it.copy(dealResults = it.dealResults + (dealId to result)) }
    }

    /** Reads the lender's real available liquidity of [asset] on chain. */
    private suspend fun readAvailableLiquidityRaw(url: String, lender: FlashLenderSpec, asset: TokenSpec): BigInteger? {
        val holder = if (lender.isAaveFork) {
            val aToken = FlashAbi.decodeAaveReserveData(
                evmRpc.ethCall(url, lender.address, FlashAbi.aaveGetReserveData(asset.address)).getOrNull()
            )?.aTokenAddress.orEmpty()
            if (EvmCrypto.isValidAddress(aToken) && !aToken.equals(TradeAbi.ZERO, true)) aToken else lender.address
        } else {
            lender.address
        }
        return TradeAbi.words(evmRpc.ethCall(url, asset.address, TradeAbi.erc20BalanceOf(holder)).getOrNull()).firstOrNull()
    }

    /** Polls a real receipt until it is mined or the attempts run out. Runs on the IO dispatcher. */
    private suspend fun awaitReceiptOk(url: String, txHash: String, attempts: Int = 24): Boolean? {
        for (attempt in 0 until attempts) {
            val receipt = evmRpc.getTransactionReceipt(url, txHash).getOrNull()
            if (receipt != null) return receipt.statusOk
            if (attempt < attempts - 1) Thread.sleep(1500L)
        }
        return null
    }

    /** Sends one approval transaction and waits for its receipt. Returns null on success, else the real error. */
    private suspend fun sendApprovalAndAwait(
        chain: ChainSpec,
        url: String,
        pk: String,
        from: String,
        walletId: String,
        approval: FlashApproval
    ): String? {
        val expiry = (System.currentTimeMillis() / 1000L) + 1800L
        val data = FlashBackend.approvalData(approval, expiry)
        return when (val tx = evmRpc.sendSignedTransaction(chain, url, pk, from, approval.target, data)) {
            is EvmTxResult.Sent -> {
                appendActivity(walletId, chain.id, "Approve ${approval.label}", "Approval tx sent before the main transaction", TxStatus.PENDING, tx.txHash, "${chain.explorerBaseUrl}/tx/${tx.txHash}")
                when (awaitReceiptOk(url, tx.txHash)) {
                    true -> null
                    false -> "Approval ${approval.label} reverted (tx ${tx.txHash.take(10)}…). Main transaction was not sent."
                    null -> "Approval ${approval.label} is not confirmed yet (tx ${tx.txHash.take(10)}…). Main transaction was not sent."
                }
            }
            is EvmTxResult.Error -> "Approval ${approval.label} failed: ${tx.message}"
        }
    }

    /**
     * One-tap execution shared by Flash and Discover: re-simulates if the block moved, sends any
     * required approvals and waits for each receipt, then sends the main transaction.
     */
    private suspend fun performExecution(
        chain: ChainSpec,
        url: String,
        wallet: MultiChainWallet,
        sim: FlashSimulationResult,
        switchToActivity: Boolean
    ): DealExecResult {
        if (!sim.simulatedOnChain || !sim.isSuccess || sim.executorAddress.isBlank() || sim.calldataHex.isBlank()) {
            return DealExecResult(DealStatus.FAILED, sim.revertReason ?: "Nothing to execute yet.")
        }
        return try {
            val pk = vault.getPrivateKey(wallet.id)
                ?: return DealExecResult(DealStatus.FAILED, "No EVM private key found for this wallet.")
            var activeSim = sim
            val currentBlock = evmRpc.getBlockNumber(url).getOrDefault(0L)
            if (FlashBackend.isStale(sim.simulatedBlock, currentBlock)) {
                val fresh = evmRpc.ethCall(url, sim.executorAddress, sim.calldataHex, from = wallet.evmAddress)
                val freshBlock = evmRpc.getBlockNumber(url).getOrDefault(currentBlock)
                if (!fresh.isSuccess) {
                    val reason = FlashAbi.decodeExecutorRevert(fresh.exceptionOrNull()?.message, "Re-simulation failed")
                    val failed = sim.copy(isSuccess = false, simulatedBlock = freshBlock, revertReason = "Block moved (#${sim.simulatedBlock} → #$freshBlock). Re-simulation failed: $reason. Nothing was sent.")
                    _uiState.update { it.copy(flashSimulation = failed) }
                    return DealExecResult(DealStatus.FAILED, failed.revertReason ?: "Re-simulation failed")
                }
                activeSim = sim.copy(simulatedBlock = freshBlock)
                _uiState.update { it.copy(flashSimulation = activeSim) }
            }
            val approvals = FlashBackend.planApprovals(activeSim.approvals) { BigInteger.ZERO }
            val seq = FlashBackend.runApprovalThenMain(
                approvals = approvals,
                sendApproval = { ap -> sendApprovalAndAwait(chain, url, pk, wallet.evmAddress, wallet.id, ap) },
                sendMain = {
                    evmRpc.sendSignedTransaction(
                        chain, url, pk, wallet.evmAddress, activeSim.executorAddress, activeSim.calldataHex,
                        BigInteger.ZERO, activeSim.gasLimit.takeIf { it.signum() > 0 }
                    )
                }
            )
            seq.failedApproval?.let { failed ->
                val errMsg = "Approval ${failed.label} did not confirm. Main transaction was not sent."
                return DealExecResult(DealStatus.FAILED, errMsg)
            }
            when (val tx = seq.mainResult) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chain.id, "Flash Loan", activeSim.routeSummary, TxStatus.PENDING, tx.txHash, "${chain.explorerBaseUrl}/tx/${tx.txHash}")
                    if (switchToActivity) {
                        _uiState.update { it.copy(walletActionMessage = "Flash tx sent: ${tx.txHash.take(14)}…", selectedTab = AppTab.ACTIVITY) }
                    }
                    DealExecResult(DealStatus.SENT, "Sent: ${tx.txHash.take(14)}…", tx.txHash, "${chain.explorerBaseUrl}/tx/${tx.txHash}")
                }
                is EvmTxResult.Error -> {
                    val msg = FlashAbi.decodeExecutorRevert(tx.message, tx.message)
                    _uiState.update { it.copy(flashSimulation = activeSim.copy(isSuccess = false, revertReason = msg)) }
                    DealExecResult(DealStatus.FAILED, msg)
                }
                null -> DealExecResult(DealStatus.FAILED, "Nothing was sent.")
            }
        } catch (t: Throwable) {
            DealExecResult(DealStatus.FAILED, t.message ?: "Execution failed")
        }
    }

    fun executeSimulatedFlash(chainId: String) {
        val sim = _uiState.value.flashSimulation ?: return
        val wallet = _uiState.value.activeWallet ?: return
        if (_uiState.value.flashExecuting) return
        if (!sim.simulatedOnChain || !sim.isSuccess || sim.executorAddress.isBlank() || sim.calldataHex.isBlank()) return
        if (offlineMode) {
            _uiState.update { it.copy(flashSimulation = sim.copy(isSuccess = false, revertReason = "Offline test mode: network is disabled")) }
            return
        }
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        _uiState.update { it.copy(flashExecuting = true) }
        launchSafe {
            val outcome = performExecution(chain, url, wallet, sim, switchToActivity = true)
            if (outcome.status == DealStatus.FAILED) {
                _uiState.update { it.copy(flashExecuting = false, flashSimulation = sim.copy(isSuccess = false, revertReason = outcome.message)) }
            } else {
                _uiState.update { it.copy(flashExecuting = false) }
            }
        }
    }

    // ---------- Positions (Aave V3 / Spark / Morpho Blue reads + plain actions + approvals) ----------
    fun refreshPositions() {
        val wallet = _uiState.value.activeWallet ?: return
        val settings = _uiState.value.settings
        _uiState.update { it.copy(positionsLoading = true, positionsStatus = null) }
        if (offlineMode) {
            _uiState.update { it.copy(positions = emptyList(), positionsLoading = false, positionsStatus = "Offline test mode: network is disabled") }
            return
        }
        launchSafe {
            val found = mutableListOf<LendingPosition>()
            // 1. Aave V3 / Spark on-chain reads
            ChainRegistry.CHAINS.filter { it.id in settings.enabledChainIds && it.family == ChainFamily.EVM }.forEach { ch ->
                val url = rpcUrlFor(ch)
                val pools = ChainRegistry.aavePoolsForChain(ch.id)
                if (pools.isEmpty()) return@forEach
                val calls = pools.map { it.address to FlashAbi.aaveGetUserAccountData(wallet.evmAddress) }
                val res = evmRpc.ethCallBatch(url, calls).getOrNull().orEmpty()
                pools.forEachIndexed { idx, pool ->
                    val data = FlashAbi.decodeAaveUserAccountData(res.getOrNull(idx)) ?: return@forEachIndexed
                    if (data.totalCollateralUsd > 0.01 || data.totalDebtUsd > 0.01) {
                        found += LendingPosition(
                            id = "${ch.id}_${pool.id}",
                            chainId = ch.id,
                            protocol = pool.name,
                            poolAddress = pool.address,
                            totalCollateralUsd = data.totalCollateralUsd,
                            totalDebtUsd = data.totalDebtUsd,
                            availableBorrowsUsd = data.availableBorrowsUsd,
                            currentLiquidationThresholdPct = data.currentLiquidationThresholdPct,
                            ltvPct = data.ltvPct,
                            healthFactor = data.healthFactor,
                            isAaveFork = true
                        )
                    }
                }
            }
            // 2. Morpho Blue live GraphQL positions (Ethereum & Base)
            lendingApi.fetchMorphoUserPositions(wallet.evmAddress).getOrNull()?.let { morphoPos ->
                found += morphoPos.filter { it.chainId in settings.enabledChainIds }
            }
            _uiState.update {
                it.copy(
                    positions = found,
                    positionsLoading = false,
                    positionsStatus = if (found.isEmpty()) "No active Aave v3, Spark, or Morpho Blue positions found for this wallet." else null
                )
            }
        }
    }

    fun approveATokenForExecutor(chainId: String, poolAddress: String, assetAddress: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val pk = vault.getPrivateKey(wallet.id) ?: return
        val exec = _uiState.value.executorFor(chainId) ?: run {
            _uiState.update { it.copy(positionsStatus = "Deploy FlashExecutor in Wallet first.") }
            return
        }
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        _uiState.update { it.copy(positionsStatus = "Sending aToken approve…") }
        if (offlineMode) {
            _uiState.update { it.copy(positionsStatus = "Offline test mode: network is disabled") }
            return
        }
        launchSafe {
            val resData = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, poolAddress, FlashAbi.aaveGetReserveData(assetAddress)).getOrNull())
            val aToken = resData?.aTokenAddress ?: run {
                _uiState.update { it.copy(positionsStatus = "Could not resolve aToken address.") }
                return@launchSafe
            }
            val max = BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)
            when (val tx = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, aToken, TradeAbi.erc20Approve(exec, max))) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, "Approve aToken", "Approved aToken for FlashExecutor", TxStatus.PENDING, tx.txHash, "${chain.explorerBaseUrl}/tx/${tx.txHash}")
                    _uiState.update { it.copy(positionsStatus = "aToken approve sent: ${tx.txHash.take(12)}…") }
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(positionsStatus = "Approve failed: ${tx.message}") }
            }
        }
    }

    fun approveDebtDelegationForExecutor(chainId: String, poolAddress: String, assetAddress: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val pk = vault.getPrivateKey(wallet.id) ?: return
        val exec = _uiState.value.executorFor(chainId) ?: run {
            _uiState.update { it.copy(positionsStatus = "Deploy FlashExecutor in Wallet first.") }
            return
        }
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        _uiState.update { it.copy(positionsStatus = "Sending approveDelegation…") }
        if (offlineMode) {
            _uiState.update { it.copy(positionsStatus = "Offline test mode: network is disabled") }
            return
        }
        launchSafe {
            val resData = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, poolAddress, FlashAbi.aaveGetReserveData(assetAddress)).getOrNull())
            val vDebt = resData?.variableDebtTokenAddress ?: run {
                _uiState.update { it.copy(positionsStatus = "Could not resolve variableDebtToken address.") }
                return@launchSafe
            }
            val max = BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)
            when (val tx = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, vDebt, FlashAbi.aaveApproveDelegation(exec, max))) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, "Approve Delegation", "approveDelegation for FlashExecutor", TxStatus.PENDING, tx.txHash, "${chain.explorerBaseUrl}/tx/${tx.txHash}")
                    _uiState.update { it.copy(positionsStatus = "Delegation approve sent: ${tx.txHash.take(12)}…") }
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(positionsStatus = "Delegation failed: ${tx.message}") }
            }
        }
    }

    fun sendPlainLendingAction(chainId: String, poolAddress: String, action: String, assetAddress: String, amountHuman: String, decimals: Int) {
        val wallet = _uiState.value.activeWallet ?: return
        val pk = vault.getPrivateKey(wallet.id) ?: return
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        val amountRaw = amountHuman.toBigDecimalOrNull()?.multiply(BigDecimal.TEN.pow(decimals))?.toBigInteger() ?: return
        _uiState.update { it.copy(positionsStatus = "Sending $action…") }
        if (offlineMode) {
            _uiState.update { it.copy(positionsStatus = "Offline test mode: network is disabled") }
            return
        }
        launchSafe {
            if (action == "Supply" || action == "Repay") {
                when (val ap = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, assetAddress, TradeAbi.erc20Approve(poolAddress, amountRaw))) {
                    is EvmTxResult.Sent -> {
                        appendActivity(wallet.id, chainId, "Approve token", "approve($poolAddress) before $action", TxStatus.PENDING, ap.txHash, "${chain.explorerBaseUrl}/tx/${ap.txHash}")
                        if (awaitReceiptOk(url, ap.txHash) != true) {
                            _uiState.update { it.copy(positionsStatus = "Approve did not confirm; $action was not sent.") }
                            return@launchSafe
                        }
                    }
                    is EvmTxResult.Error -> {
                        _uiState.update { it.copy(positionsStatus = "Approve failed: ${ap.message}") }
                        return@launchSafe
                    }
                }
            }
            val data = when (action) {
                "Supply" -> FlashAbi.aaveSupply(assetAddress, amountRaw, wallet.evmAddress)
                "Withdraw" -> FlashAbi.aaveWithdraw(assetAddress, amountRaw, wallet.evmAddress)
                "Borrow" -> FlashAbi.aaveBorrow(assetAddress, amountRaw, 2, 0, wallet.evmAddress)
                else -> FlashAbi.aaveRepay(assetAddress, amountRaw, 2, wallet.evmAddress)
            }
            when (val tx = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, poolAddress, data)) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, action, "$action $amountHuman", TxStatus.PENDING, tx.txHash, "${chain.explorerBaseUrl}/tx/${tx.txHash}")
                    _uiState.update { it.copy(positionsStatus = "$action sent: ${tx.txHash.take(14)}…") }
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(positionsStatus = "Failed: ${tx.message}") }
            }
        }
    }

    // ---------- Wallet plain send (Native + ERC-20) & Swap (Robinhood v4 + ParaSwap/KyberSwap) ----------
    fun sendEvmAsset(chainId: String, tokenAddressOrBlank: String, toAddress: String, amountHuman: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val pk = vault.getPrivateKey(wallet.id) ?: return
        if (!EvmCrypto.isValidAddress(toAddress)) {
            _uiState.update { it.copy(walletActionMessage = "Invalid destination address.") }
            return
        }
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        val amtBd = amountHuman.toBigDecimalOrNull()
        if (amtBd == null || amtBd.signum() <= 0) {
            _uiState.update { it.copy(walletActionMessage = "Enter a valid positive amount.") }
            return
        }
        if (offlineMode) {
            _uiState.update { it.copy(walletActionMessage = "Offline test mode: network is disabled") }
            return
        }
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = null) }
        launchSafe {
            val isNative = tokenAddressOrBlank.isBlank() || tokenAddressOrBlank.equals(TradeAbi.ZERO, true)
            val result = if (isNative) {
                val wei = amtBd.multiply(BigDecimal.TEN.pow(chain.nativeDecimals)).toBigInteger()
                evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, toAddress, "0x", wei)
            } else {
                val dec = TradeAbi.words(evmRpc.ethCall(url, tokenAddressOrBlank, TradeAbi.erc20Decimals()).getOrNull())
                    .firstOrNull()?.toInt()?.coerceIn(0, 36) ?: 18
                val raw = amtBd.multiply(BigDecimal.TEN.pow(dec)).toBigInteger()
                evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, tokenAddressOrBlank, TradeAbi.erc20Transfer(toAddress, raw))
            }
            when (result) {
                is EvmTxResult.Sent -> {
                    val label = if (isNative) chain.nativeSymbol else "ERC-20"
                    appendActivity(wallet.id, chainId, "Send $label", "Sent $amountHuman $label", TxStatus.PENDING, result.txHash, "${chain.explorerBaseUrl}/tx/${result.txHash}")
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Sent: ${result.txHash.take(14)}…") }
                    refreshBalances()
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Send failed: ${result.message}") }
            }
        }
    }

    fun quoteWalletSwap(chainId: String, tokenInInput: String, tokenOutInput: String, amountHuman: String) {
        val chain = ChainRegistry.chainById(chainId)
        val tokens = ChainRegistry.tokensForChain(chainId) + _uiState.value.customTokens.filter { it.chainId == chainId }
        val tIn = tokens.firstOrNull { it.symbol.equals(tokenInInput, true) || it.address.equals(tokenInInput, true) }
        val tOut = tokens.firstOrNull { it.symbol.equals(tokenOutInput, true) || it.address.equals(tokenOutInput, true) }
        val amt = amountHuman.toBigDecimalOrNull()
        if (tIn == null || tOut == null || amt == null || amt.signum() <= 0) {
            _uiState.update { it.copy(walletActionMessage = "Pick two valid tokens and enter a positive amount.") }
            return
        }
        val raw = amt.multiply(BigDecimal.TEN.pow(tIn.decimals)).toBigInteger()
        _uiState.update { it.copy(walletBusy = true, walletSwapQuote = null, walletActionMessage = null) }
        launchSafe {
            val res = when {
                chain.family == ChainFamily.SOLANA -> aggregators.fetchJupiterQuote(tIn.address, tOut.address, raw, tOut.decimals)
                chain.id == "rh" -> runCatching {
                    val url = rpcUrlFor(chain)
                    val route = swapEngine.findHooklessV4Route(url, tIn.address, tOut.address, raw, 100) { it.take(6) }
                    SwapQuoteResult(
                        provider = "Uniswap v4 (${route.routeLabel})",
                        amountOutRaw = route.quotedOutWei,
                        amountOutHuman = route.quotedOutWei.toBigDecimal().divide(BigDecimal.TEN.pow(tOut.decimals), MathContext.DECIMAL64).toDouble(),
                        routerTarget = TradeAbi.UNIVERSAL_ROUTER
                    )
                }
                else -> aggregators.fetchParaSwapQuote(chain, tIn.address, tIn.decimals, tOut.address, tOut.decimals, raw)
            }
            res.fold(
                onSuccess = { q -> _uiState.update { it.copy(walletBusy = false, walletSwapQuote = q) } },
                onFailure = { e -> _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Quote failed: ${e.message}") } }
            )
        }
    }

    fun sendSolanaNative(toAddress: String, amountSol: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val seedPhrase = vault.getSeedPhrase(wallet.id) ?: run {
            _uiState.update { it.copy(walletActionMessage = "Solana signing requires a seed-phrase wallet.") }
            return
        }
        if (!SolanaSigner.isValidAddress(toAddress)) {
            _uiState.update { it.copy(walletActionMessage = "Invalid Solana recipient address.") }
            return
        }
        val amtBd = amountSol.toBigDecimalOrNull()
        if (amtBd == null || amtBd.signum() <= 0) {
            _uiState.update { it.copy(walletActionMessage = "Enter a valid positive SOL amount.") }
            return
        }
        val lamports = amtBd.multiply(BigDecimal.TEN.pow(9)).toLong()
        val chain = ChainRegistry.chainById("sol")
        val url = rpcUrlFor(chain)
        if (offlineMode) {
            _uiState.update { it.copy(walletActionMessage = "Offline test mode: network is disabled") }
            return
        }
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Simulating Solana transfer…") }
        launchSafe {
            runCatching {
                val acc = SolanaSigner.deriveFromMnemonic(seedPhrase.split(Regex("\\s+")).filter { it.isNotBlank() })
                val blockhash = solRpc.getLatestBlockhash(url).getOrThrow()
                val prio = solRpc.getMedianPrioritizationFee(url).getOrDefault(0L)
                val txB64 = SolanaTxBuilder.buildSignedSolTransferBase64(acc.privateKeySeed, acc.publicKey, toAddress, lamports, blockhash, prio)
                val sim = solRpc.simulateTransaction(url, txB64).getOrThrow()
                if (!sim.ok) error("simulateTransaction failed: ${sim.err}")
                val sig = solRpc.sendTransaction(url, txB64).getOrThrow()
                sig
            }.fold(
                onSuccess = { sig ->
                    appendActivity(wallet.id, "sol", "Send SOL", "Sent $amountSol SOL", TxStatus.PENDING, sig, "${chain.explorerBaseUrl}/tx/$sig")
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "SOL sent: ${sig.take(12)}…") }
                    refreshBalances()
                },
                onFailure = { e ->
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "SOL send blocked: ${e.message}") }
                }
            )
        }
    }

    fun executeWalletSwap(chainId: String, tokenInInput: String, tokenOutInput: String, amountHuman: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val chain = ChainRegistry.chainById(chainId)
        val tokens = ChainRegistry.tokensForChain(chainId) + _uiState.value.customTokens.filter { it.chainId == chainId }
        val tIn = tokens.firstOrNull { it.symbol.equals(tokenInInput, true) || it.address.equals(tokenInInput, true) }
        val tOut = tokens.firstOrNull { it.symbol.equals(tokenOutInput, true) || it.address.equals(tokenOutInput, true) }
        val amt = amountHuman.toBigDecimalOrNull()
        if (tIn == null || tOut == null || amt == null || amt.signum() <= 0) return
        val raw = amt.multiply(BigDecimal.TEN.pow(tIn.decimals)).toBigInteger()
        val url = rpcUrlFor(chain)
        if (offlineMode) {
            _uiState.update { it.copy(walletActionMessage = "Offline test mode: network is disabled") }
            return
        }
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Building & simulating swap…") }
        launchSafe {
            if (chain.family == ChainFamily.SOLANA) {
                val seedPhrase = vault.getSeedPhrase(wallet.id)
                if (seedPhrase.isNullOrBlank()) {
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Solana swaps require a seed-phrase wallet.") }
                    return@launchSafe
                }
                runCatching {
                    val acc = SolanaSigner.deriveFromMnemonic(seedPhrase.split(Regex("\\s+")).filter { it.isNotBlank() })
                    val q = _uiState.value.walletSwapQuote ?: aggregators.fetchJupiterQuote(tIn.address, tOut.address, raw, tOut.decimals).getOrThrow()
                    val prio = solRpc.getMedianPrioritizationFee(url).getOrDefault(0L)
                    val unsignedB64 = aggregators.buildJupiterSwapTransaction(q.rawJson, acc.address, prio).getOrThrow()
                    val signedB64 = SolanaTxBuilder.signJupiterSwapBase64(unsignedB64, acc.privateKeySeed)
                    val sim = solRpc.simulateTransaction(url, signedB64).getOrThrow()
                    if (!sim.ok) error("simulateTransaction failed: ${sim.err}")
                    solRpc.sendTransaction(url, signedB64).getOrThrow()
                }.fold(
                    onSuccess = { sig ->
                        appendActivity(wallet.id, "sol", "Jupiter ${tIn.symbol}→${tOut.symbol}", "Swapped $amountHuman ${tIn.symbol} via Jupiter v1", TxStatus.PENDING, sig, "${chain.explorerBaseUrl}/tx/$sig")
                        _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Jupiter swap sent: ${sig.take(12)}…") }
                        refreshBalances()
                    },
                    onFailure = { e ->
                        _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Jupiter swap failed: ${e.message}") }
                    }
                )
                return@launchSafe
            }
            val pk = vault.getPrivateKey(wallet.id) ?: run {
                _uiState.update { it.copy(walletBusy = false, walletActionMessage = "No EVM private key found.") }
                return@launchSafe
            }
            val result: EvmTxResult = when {
                chain.id == "rh" -> runCatching {
                    val route = swapEngine.findHooklessV4Route(url, tIn.address, tOut.address, raw, 100) { it.take(6) }
                    swapEngine.executeV4Swap(chain, url, pk, wallet.evmAddress, route)
                }.getOrElse { EvmTxResult.Error(it.message ?: "Uniswap v4 swap failed") }
                chain.family == ChainFamily.EVM -> runCatching {
                    val q = _uiState.value.walletSwapQuote ?: aggregators.fetchParaSwapQuote(chain, tIn.address, tIn.decimals, tOut.address, tOut.decimals, raw).getOrThrow()
                    val tx = aggregators.buildParaSwapTx(chain, q.rawJson, 100, wallet.evmAddress, ignoreChecks = false).getOrThrow()
                    if (!tIn.address.equals(TradeAbi.ZERO, true)) {
                        val allowance = TradeAbi.words(evmRpc.ethCall(url, tIn.address, TradeAbi.erc20Allowance(wallet.evmAddress, tx.approvalSpender)).getOrNull()).firstOrNull() ?: BigInteger.ZERO
                        if (allowance < raw) {
                            when (val ap = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, tIn.address, TradeAbi.erc20Approve(tx.approvalSpender, raw))) {
                                is EvmTxResult.Sent -> {
                                    appendActivity(wallet.id, chainId, "Approve ${tIn.symbol}", "approve(${tx.approvalSpender}) before swap", TxStatus.PENDING, ap.txHash, "${chain.explorerBaseUrl}/tx/${ap.txHash}")
                                    if (awaitReceiptOk(url, ap.txHash) != true) error("Approve did not confirm; swap was not sent.")
                                }
                                is EvmTxResult.Error -> error("Approve failed: ${ap.message}")
                            }
                        }
                    }
                    evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, tx.toRouter, tx.dataHex, tx.valueWei)
                }.getOrElse { EvmTxResult.Error(it.message ?: "Aggregator swap failed") }
                else -> EvmTxResult.Error("Sui swap PTB execution is not enabled yet (Move package verified in ADDRESSES.md).")
            }
            when (result) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, "Swap ${tIn.symbol}→${tOut.symbol}", "Swapped $amountHuman ${tIn.symbol} for ${tOut.symbol}", TxStatus.PENDING, result.txHash, "${chain.explorerBaseUrl}/tx/${result.txHash}")
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Swap sent: ${result.txHash.take(14)}…") }
                    refreshBalances()
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Swap failed: ${result.message}") }
            }
        }
    }

    // ---------- Activity & Receipt Polling ----------
    fun refreshPendingReceipts() {
        val pending = _uiState.value.activity.filter { it.status == TxStatus.PENDING }
        if (pending.isEmpty() || offlineMode) return
        launchSafe {
            val updated = _uiState.value.activity.map { rec ->
                if (rec.status != TxStatus.PENDING) return@map rec
                val ch = ChainRegistry.chainById(rec.chainId)
                val url = rpcUrlFor(ch)
                when (ch.family) {
                    ChainFamily.EVM -> {
                        val r = evmRpc.getTransactionReceipt(url, rec.txHash).getOrNull() ?: return@map rec
                        val gasEth = r.gasUsed.multiply(r.effectiveGasPrice).toBigDecimal()
                            .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
                        if (rec.strategyOrAction == "Deploy FlashExecutor" && r.contractAddress != null) {
                            val map = _uiState.value.executorsByChain + ("${rec.walletId}_${rec.chainId}" to r.contractAddress)
                            prefs.saveExecutors(map)
                            _uiState.update { it.copy(executorsByChain = map) }
                            refreshAllowlistStatus(rec.chainId)
                        }
                        rec.copy(
                            status = if (r.statusOk) TxStatus.CONFIRMED else TxStatus.FAILED,
                            gasPaidLabel = String.format(Locale.US, "%.6f %s", gasEth, ch.nativeSymbol)
                        )
                    }
                    ChainFamily.SOLANA -> {
                        val st = solRpc.getSignatureStatus(url, rec.txHash).getOrNull() ?: return@map rec
                        if (st.err != null) rec.copy(status = TxStatus.FAILED, errorReason = st.err)
                        else if (st.confirmed) rec.copy(status = TxStatus.CONFIRMED)
                        else rec
                    }
                    else -> rec
                }
            }
            prefs.saveActivity(updated)
            _uiState.update { it.copy(activity = updated) }
        }
    }

    private fun appendActivity(
        walletId: String,
        chainId: String,
        action: String,
        summary: String,
        status: TxStatus,
        txHash: String,
        explorerUrl: String
    ) {
        val rec = ActivityRecord(
            id = UUID.randomUUID().toString(),
            walletId = walletId,
            chainId = chainId,
            strategyOrAction = action,
            summary = summary,
            status = status,
            txHash = txHash,
            explorerUrl = explorerUrl
        )
        val next = listOf(rec) + _uiState.value.activity
        prefs.saveActivity(next)
        _uiState.update { it.copy(activity = next) }
    }
}
