package app.flash.ui.state

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.flash.crypto.ApiKeyCatalog
import app.flash.crypto.ApiKeyStore
import app.flash.crypto.ChainRegistry
import app.flash.crypto.DexAggregatorClient
import app.flash.crypto.EvmCrypto
import app.flash.crypto.EvmRpcClient
import app.flash.crypto.EvmTxResult
import app.flash.crypto.ExecutorCapabilities
import app.flash.crypto.ExecutorDiscovery
import app.flash.crypto.FlashAbi
import app.flash.crypto.KeyVault
import app.flash.crypto.MultiChainKeys
import app.flash.crypto.TradeAbi
import app.flash.data.ActivityRecord
import app.flash.data.ApiKeySummary
import app.flash.data.AppTab
import app.flash.data.AppThemeMode
import app.flash.data.ChainSpec
import app.flash.data.DealCodec
import app.flash.data.ExecutionMode
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.data.LocalPrefsStore
import app.flash.data.MultiChainWallet
import app.flash.data.PriceService
import app.flash.data.RpcTestStatus
import app.flash.data.ScanCacheStore
import app.flash.data.StrategyChip
import app.flash.data.TokenHolding
import app.flash.data.TxStatus
import app.flash.execution.AutoDecision
import app.flash.execution.AutoFlashController
import app.flash.execution.AutoFlashService
import app.flash.execution.AutoFlashState
import app.flash.execution.ExecBadge
import app.flash.execution.ExecOutcome
import app.flash.execution.ExecPhase
import app.flash.execution.ExecutionContext
import app.flash.execution.FlashExecutionEngine
import app.flash.scanner.CycleStats
import app.flash.scanner.Deal
import app.flash.scanner.FlashScanner
import app.flash.scanner.ScanRequest
import app.flash.scanner.ScannerDeps
import app.flash.util.AppIconManager
import app.flash.util.CrashReporter
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.UUID

enum class SettingsPage {
    HOME, WALLETS, WALLET_DETAIL, CONTRACTS, AUTO_FLASH, NETWORK, API_KEYS, APP_ICON, APPEARANCE, DIAGNOSTICS, ABOUT
}

private fun utcDayString(nowMs: Long = System.currentTimeMillis()): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        .format(java.util.Date(nowMs))

private fun utcStartOfTodayMs(): Long = runCatching {
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
    fmt.parse(utcDayString())?.time ?: 0L
}.getOrDefault(0L)

data class FlashUiState(
    val selectedTab: AppTab = AppTab.DISCOVER,
    val settingsPage: SettingsPage = SettingsPage.HOME,
    val walletSettingsId: String? = null,
    val settingsOpen: Boolean = false,
    val settings: FlashSettings = FlashSettings(),
    val wallets: List<MultiChainWallet> = emptyList(),
    val activeWalletId: String? = null,
    val nativePricesUsd: Map<String, Double> = emptyMap(),
    val balances: List<TokenHolding> = emptyList(),
    val balancesLoading: Boolean = false,
    val balanceErrors: Map<String, String> = emptyMap(),
    val scanDeals: List<Deal> = emptyList(),
    val scanRunning: Boolean = false,
    val scanUpdatedAtMs: Long = 0L,
    val cycleStats: CycleStats? = null,
    val scanCycleMs: Long = 0L,
    val execBadges: Map<String, ExecBadge> = emptyMap(),
    val chainsExpanded: Boolean = false,
    val walletActionMessage: String? = null,
    val walletEditMessage: String? = null,
    val walletBusy: Boolean = false,
    val walletFocusDeployChainId: String? = null,
    val executorsByChain: Map<String, String> = emptyMap(),
    val hasExecutorBytecode: Boolean = false,
    val executorBytecodeHashOk: Boolean = false,
    val deployGasByChain: Map<String, String> = emptyMap(),
    val deployInProgressChainId: String? = null,
    val activity: List<ActivityRecord> = emptyList(),
    val apiKeys: List<ApiKeySummary> = emptyList(),
    val rpcTestResults: Map<String, RpcTestStatus> = emptyMap(),
    val rpcTestingChainId: String? = null,
    val addressesMarkdown: String = "",
    val revealedSeedWords: String? = null,
    val autoFlashArmedChains: Set<String> = emptySet(),
    val dailyGasSpentUsd: Double = 0.0,
    /** A1: per-chain rediscovery status, e.g. "Executor found on-chain". */
    val executorDiscovery: Map<String, String> = emptyMap(),
    /** B4: on-chain executor version per chain (2 = full-balance build, 1 = older/legacy). */
    val executorVersionByChain: Map<String, Int> = emptyMap(),
    /** Round 10 section 6.5: on-chain runtime carries the v4 callback selectors. */
    val executorSupportsV4ByChain: Map<String, Boolean> = emptyMap(),
    /** A1: routers not yet allowlisted on the owner's executor, per chain. */
    val missingRoutersByChain: Map<String, List<String>> = emptyMap(),
    val networkOffline: Boolean = false,
    val slowNetwork: Boolean = false,
    /** W4.4: real measured reason for the Slow network line (RPC latency / timeout / deadline). */
    val slowReason: String = "",
    /** W3.4: chains paused after a reverting trade, and sent-but-not-landed counts per chain. */
    val autoPausedChains: Set<String> = emptySet(),
    val autoSentNotLandedByChain: Map<String, Int> = emptyMap()
) {
    /** Round 10 section 6.5: strategies the deployed executor can really run on a chain. */
    fun supportedStrategiesOn(chainId: String): Set<FlashStrategy>? {
        if (chainId !in executorVersionByChain) return null
        return ExecutorCapabilities.strategiesFor(
            executorVersionByChain[chainId] ?: 1,
            executorSupportsV4ByChain[chainId] == true
        )
    }

    /** Reason when the card Flash button is gated on this chain's executor, null when supported/not deployed. */
    fun strategyBlockReason(strategy: FlashStrategy, chainId: String): String? {
        val ver = executorVersionByChain[chainId] ?: return null
        val chainName = ChainRegistry.chainById(chainId).name
        return ExecutorCapabilities.blockReason(strategy, ver, chainName, executorSupportsV4ByChain[chainId] == true)
    }

    /** Round 11: short pill on the card ("needs executor v4 to flash"), null when supported. */
    fun strategyFlashGate(strategy: FlashStrategy, chainId: String): String? {
        val ver = executorVersionByChain[chainId] ?: return null
        return ExecutorCapabilities.flashGateReason(strategy, ver, executorSupportsV4ByChain[chainId] == true)
    }

    /** W4.4: one source for the status wording everywhere (status line and chains header). */
    val chainsSummary: String
        get() = "Chains · ${settings.enabledChainIds.size} on · ${autoFlashArmedChains.size} armed"
    /** C2: deal list filtered by the single selected strategy chip. C4: starred deals pinned first. */
    val visibleDeals: List<Deal>
        get() = scanDeals
            .filter { it.best.strategy in settings.enabledStrategies }
            // Round 11: a card with no block number is never shown.
            .filter { it.best.verifiedBlock > 0L }
            .sortedWith(
                compareByDescending<Deal> { it.id in settings.starredDealIds }
                    .thenByDescending { it.isGreen }
                    .thenByDescending { it.best.netProfitUsd }
            )

    val activeWallet: MultiChainWallet?
        get() = wallets.firstOrNull { it.id == activeWalletId } ?: wallets.firstOrNull()

    fun executorFor(chainId: String): String? {
        val wid = activeWallet?.id ?: return null
        return executorsByChain["${wid}_$chainId"] ?: executorsByChain[chainId]
    }

    val enabledChains: List<ChainSpec>
        get() = ChainRegistry.CHAINS.filter { it.id in settings.enabledChainIds }

    val realizedTodayUsd: Double
        get() {
            val start = utcStartOfTodayMs()
            return activity.filter { it.timestampMillis >= start }.mapNotNull { it.realizedNetUsd }.sum()
        }

    val realizedTotalUsd: Double
        get() = activity.mapNotNull { it.realizedNetUsd }.sum()

    /** True when the native gas balance on [chainId] is below the Auto Flash gas floor. */
    fun isLowGas(chainId: String): Boolean {
        val bal = balances.firstOrNull { it.chainId == chainId && it.isNative } ?: return true
        val usd = bal.usdValue ?: 0.0
        return usd < MIN_GAS_USD
    }

    companion object {
        const val MIN_GAS_USD = 0.5
    }
}

class FlashViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application
    private val prefs = LocalPrefsStore(application)
    private val vault = KeyVault(application)
    private val evmRpc = EvmRpcClient()
    private val prices = PriceService()
    private val apiKeyStore = ApiKeyStore(application)
    private val aggregators = DexAggregatorClient(apiKeys = { id -> runCatching { apiKeyStore.get(id) }.getOrNull() })
    private val scanCache = ScanCacheStore(application)
    private val scanner = FlashScanner(
        ScannerDeps(
            aggregators = aggregators,
            evmRpc = evmRpc,
            prices = prices,
            cache = scanCache
        )
    )
    private val engine = FlashExecutionEngine(evmRpc, aggregators)
    private val autoController = AutoFlashController()
    private val forceScan = Channel<Unit>(Channel.CONFLATED)
    private var scanJob: Job? = null
    private val autoLock = Any()
    private var autoState = AutoFlashState()
    private val inFlightChains = mutableSetOf<String>()
    private var gasDay: String = utcDayString()
    private var pendingPollJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val lastGreenByDeal = ConcurrentHashMap<String, Boolean>()
    private val lastPendingPollMs = ConcurrentHashMap<String, Long>()
    private var lastToastAtMs = 0L
    private var lastToastMessage = ""

    private val crashHandler = CoroutineExceptionHandler { _, error ->
        runCatching { CrashReporter.noteHandled(getApplication(), error) }
    }

    private fun launchSafe(block: suspend CoroutineScope.() -> Unit) {
        viewModelScope.launch(crashHandler + Dispatchers.IO, block = block)
    }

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
        launchSafe {
            val loadedSettings = prefs.loadSettings()
            val (loadedWallets, activeId) = prefs.loadWallets()
            val executors = prefs.loadExecutors()
            val history = prefs.loadActivity()
            val addressesDoc = runCatching {
                appContext.assets.open("ADDRESSES.md").bufferedReader().use { it.readText() }
            }.getOrDefault("ADDRESSES.md asset missing.")
            val (hasBin, hashOk) = checkExecutorAssets()
            val (savedDay, savedGas) = prefs.loadGasSpend()
            gasDay = utcDayString()
            val gasToday = if (savedDay == gasDay) savedGas else 0.0
            val p = if (offlineMode) emptyMap() else runCatching { prices.fetchNativePricesUsd() }.getOrDefault(emptyMap())
            val cachedDeals = runCatching { scanCache.loadDeals() }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    settings = loadedSettings,
                    wallets = loadedWallets,
                    activeWalletId = activeId,
                    executorsByChain = executors,
                    hasExecutorBytecode = hasBin,
                    executorBytecodeHashOk = hashOk,
                    activity = history,
                    addressesMarkdown = addressesDoc,
                    nativePricesUsd = p,
                    apiKeys = apiKeySummaries(),
                    dailyGasSpentUsd = gasToday,
                    scanDeals = cachedDeals,
                    scanUpdatedAtMs = cachedDeals.maxOfOrNull { it.updatedAtMs } ?: 0L
                )
            }
            cachedDeals.forEach { lastGreenByDeal[it.id] = it.isGreen }
            updateArmedChains()
            registerNetworkCallback()
            if (loadedWallets.isNotEmpty()) {
                refreshBalances()
                rediscoverExecutors()
            }
            startScanLoop()
            startPendingPolling()
            updateForegroundService()
        }
    }

    companion object {
        /** Test hook: when true, no network call is made and screens show real-shaped empty states. */
        @Volatile
        var offlineMode: Boolean = false

        const val FLASHBOTS_PROTECT_RPC = "https://rpc.flashbots.net"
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

    /** A1: keccak256 of the runtime bytecode this build ships (embedded from the compiled artifact). */
    private fun loadRuntimeCodeHashHex(): String? {
        return runCatching {
            val runtimeBin = appContext.assets.open("flash_executor_runtime.bin").bufferedReader().use { it.readText() }.trim()
            if (runtimeBin.removePrefix("0x").length > 4) return@runCatching ExecutorDiscovery.runtimeCodeKeccak(runtimeBin)
            val keccakFile = appContext.assets.open("flash_executor_runtime.keccak").bufferedReader().use { it.readText() }.trim()
            keccakFile.takeIf { it.isNotEmpty() }?.let { "0x" + it.removePrefix("0x") }
        }.getOrNull()
    }

    // ---------- Navigation ----------
    fun selectTab(tab: AppTab) = _uiState.update { it.copy(selectedTab = tab, settingsOpen = false, settingsPage = SettingsPage.HOME) }
    fun setSettingsOpen(open: Boolean) = _uiState.update { it.copy(settingsOpen = open, settingsPage = SettingsPage.HOME) }

    fun openSettings(page: SettingsPage = SettingsPage.HOME, walletId: String? = null) {
        _uiState.update { it.copy(settingsOpen = true, settingsPage = page, walletSettingsId = walletId ?: it.walletSettingsId) }
    }

    fun setSettingsPage(page: SettingsPage, walletId: String? = null) {
        _uiState.update {
            it.copy(settingsPage = page, walletSettingsId = walletId ?: if (page == SettingsPage.WALLET_DETAIL) it.walletSettingsId else null)
        }
    }

    fun toggleChainsExpanded() = _uiState.update { it.copy(chainsExpanded = !it.chainsExpanded) }

    /** System back: pop settings sub-page, then close settings, else go to Discover. */
    fun navigateSettingsBack() {
        val s = _uiState.value
        if (!s.settingsOpen) {
            _uiState.update { it.copy(selectedTab = AppTab.DISCOVER) }
            return
        }
        if (s.settingsPage != SettingsPage.HOME) {
            _uiState.update { it.copy(settingsPage = SettingsPage.HOME, walletSettingsId = null) }
        } else {
            _uiState.update { it.copy(settingsOpen = false, settingsPage = SettingsPage.HOME) }
        }
    }

    // ---------- Settings ----------
    fun setThemeMode(mode: AppThemeMode) {
        val updated = _uiState.value.settings.copy(themeMode = mode)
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

    fun setAutoFlashEnabled(enabled: Boolean) {
        // W3.1: only an explicit owner Stop persists as OFF across updates.
        val updated = _uiState.value.settings.copy(autoFlashEnabled = enabled, autoFlashUserStopped = !enabled)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        updateForegroundService()
    }

    /** C3: Auto (Flash picks size/slippage/sizing) vs Manual (owner loan size, slippage, optional min net). */
    fun setExecutionMode(mode: ExecutionMode) {
        val updated = _uiState.value.settings.copy(executionMode = mode)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        forceScan.trySend(Unit)
    }

    fun setManualExecution(loanSizeUsd: Double, slippageBps: Int, minNetUsd: Double) {
        val updated = _uiState.value.settings.copy(
            manualLoanSizeUsd = loanSizeUsd.coerceAtLeast(1.0),
            manualSlippageBps = slippageBps.coerceIn(1, 2500),
            manualMinNetUsd = minNetUsd.coerceAtLeast(0.0)
        )
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        forceScan.trySend(Unit)
    }

    /** C2: single-select strategy chip; persisted across restarts; filters the list immediately. */
    fun setStrategyChip(chip: StrategyChip) {
        val updated = _uiState.value.settings.copy(strategyChip = chip, enabledStrategies = chip.strategies)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        forceScan.trySend(Unit)
    }

    /** Round 10: per-strategy toggle. Persists across restarts. */
    fun toggleStrategy(strategy: app.flash.data.FlashStrategy) {
        val cur = _uiState.value.settings.enabledStrategies
        val next = if (strategy in cur) cur - strategy else cur + strategy
        val updated = _uiState.value.settings.copy(enabledStrategies = next)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        forceScan.trySend(Unit)
    }

    /** C4: star a deal; pinned on top, persisted, rescanned every cycle, notified when green. */
    fun toggleStar(dealId: String) {
        val cur = _uiState.value.settings
        val next = if (dealId in cur.starredDealIds) cur.starredDealIds - dealId else cur.starredDealIds + dealId
        val updated = cur.copy(starredDealIds = next)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun setBackgroundMode(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(backgroundMode = enabled)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        updateForegroundService()
    }

    fun toggleChainEnabled(chainId: String, enabled: Boolean) {
        if (chainId == "rh" && enabled) return
        val current = _uiState.value.settings.enabledChainIds.toMutableSet()
        if (enabled) current.add(chainId) else current.remove(chainId)
        val updated = _uiState.value.settings.copy(enabledChainIds = current)
        prefs.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        updateArmedChains()
        refreshBalances()
        rediscoverExecutors()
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
            val status = evmRpc.getBlockNumber(url).fold(
                onSuccess = { RpcTestStatus(true, (System.currentTimeMillis() - start).toInt(), "Block #$it") },
                onFailure = { RpcTestStatus(false, error = it.message ?: "Failed") }
            )
            _uiState.update { it.copy(rpcTestingChainId = null, rpcTestResults = it.rpcTestResults + (chain.id to status)) }
        }
    }

    fun refreshApiKeys() = _uiState.update { it.copy(apiKeys = apiKeySummaries()) }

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
                        walletActionMessage = "Created ${wallet.nickname}"
                    )
                }
                refreshBalances()
                updateArmedChains()
                rediscoverExecutors()
                updateForegroundService()
            }.onFailure { err -> _uiState.update { it.copy(walletActionMessage = err.message ?: "Wallet creation failed") } }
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
                _uiState.update { it.copy(wallets = next, activeWalletId = wallet.id, walletActionMessage = "Imported ${wallet.nickname} (EVM)") }
                refreshBalances()
                updateArmedChains()
                rediscoverExecutors()
                updateForegroundService()
            }.onFailure { err -> _uiState.update { it.copy(walletActionMessage = err.message ?: "Invalid seed phrase") } }
        }
    }

    fun importPrivateKeyWallet(pkHex: String, nickname: String) {
        launchSafe {
            runCatching {
                val (wallet, cleanPk) = MultiChainKeys.deriveWalletFromPrivateKey(pkHex, nickname.ifBlank { "Imported Wallet" })
                vault.storePrivateKey(wallet.id, cleanPk)
                val next = _uiState.value.wallets + wallet
                prefs.saveWallets(next, wallet.id)
                _uiState.update { it.copy(wallets = next, activeWalletId = wallet.id, walletActionMessage = "Imported ${wallet.nickname} (EVM)") }
                refreshBalances()
                updateArmedChains()
                rediscoverExecutors()
                updateForegroundService()
            }.onFailure { err -> _uiState.update { it.copy(walletActionMessage = err.message ?: "Invalid private key") } }
        }
    }

    fun switchWallet(walletId: String) {
        if (_uiState.value.wallets.none { it.id == walletId }) return
        launchSafe {
            prefs.saveWallets(_uiState.value.wallets, walletId)
            val name = _uiState.value.wallets.firstOrNull { it.id == walletId }?.nickname.orEmpty()
            _uiState.update { it.copy(activeWalletId = walletId, revealedSeedWords = null, walletEditMessage = "Active wallet is now $name") }
            refreshBalances()
            updateArmedChains()
            rediscoverExecutors()
            updateForegroundService()
        }
    }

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
                walletEditMessage = "Wallet removed from this device",
                activity = it.activity.filter { a -> a.walletId != walletId }
            )
        }
        prefs.saveActivity(_uiState.value.activity)
        updateArmedChains()
        if (remaining.isNotEmpty()) refreshBalances() else _uiState.update { it.copy(balances = emptyList()) }
        updateForegroundService()
    }

    fun clearRevealedSeed() = _uiState.update { it.copy(revealedSeedWords = null) }
    fun clearWalletMessage() = _uiState.update { it.copy(walletActionMessage = null) }

    /** Round 10 section 6.5: greyed strategy chip tapped -> show why this chain's executor cannot run it. */
    fun notifyStrategyBlocked(reason: String) {
        _uiState.update { it.copy(walletActionMessage = reason) }
        toastRateLimited(reason)
    }
    fun clearWalletEditMessage() = _uiState.update { it.copy(walletEditMessage = null) }

    // ---------- Balances (native gas coin per enabled chain) ----------
    fun refreshBalances() {
        val snapshot = _uiState.value
        val wallet = snapshot.activeWallet ?: return
        val enabledIds = snapshot.settings.enabledChainIds
        _uiState.update { it.copy(balancesLoading = true, balanceErrors = emptyMap()) }
        launchSafe {
            val chains = ChainRegistry.CHAINS.filter { it.id in enabledIds }
            if (offlineMode) {
                val errs = chains.associate { ch -> ch.id to "Offline test mode: network is disabled" }
                _uiState.update { it.copy(balances = emptyList(), balanceErrors = errs, balancesLoading = false) }
                return@launchSafe
            }
            val spot = runCatching { prices.fetchNativePricesUsd() }.getOrDefault(_uiState.value.nativePricesUsd)
            val errors = java.util.concurrent.ConcurrentHashMap<String, String>()
            val results = supervisorScope {
                chains.map { ch ->
                    async(crashHandler) {
                        runCatching {
                            val url = rpcUrlFor(ch)
                            val wei = evmRpc.getBalance(url, wallet.evmAddress).getOrThrow()
                            val bal = wei.toBigDecimal().divide(BigDecimal.TEN.pow(ch.nativeDecimals), MathContext.DECIMAL64).toDouble()
                            listOf(
                                TokenHolding(ch.id, ch.nativeSymbol, ch.name, TradeAbi.ZERO, ch.nativeDecimals, wei.toString(), bal, spot[ch.id], true)
                            )
                        }.getOrElse { err ->
                            errors[ch.id] = err.message?.takeIf { it.isNotBlank() } ?: err::class.simpleName ?: "Failed to load gas balance"
                            emptyList()
                        }
                    }
                }.awaitAll().flatten()
            }
            _uiState.update { it.copy(nativePricesUsd = spot, balances = results, balanceErrors = errors.toMap(), balancesLoading = false) }
        }
    }

    private fun updateArmedChains() {
        val s = _uiState.value
        val armed = if (s.activeWallet == null) emptySet() else s.settings.enabledChainIds
            .filter { it in ChainRegistry.CHAINS.map { c -> c.id } && s.executorFor(it) != null }
            .toSet()
        _uiState.update { it.copy(autoFlashArmedChains = armed) }
    }

    // ---------- A1: executor rediscovery + routers allow-list ----------
    fun rediscoverExecutors() {
        val s = _uiState.value
        val wallet = s.activeWallet ?: return
        if (offlineMode) return
        val runtimeHash = loadRuntimeCodeHashHex() ?: return
        // B3: discover on ALL supported chains, in parallel, not only the enabled ones.
        val chains = ChainRegistry.CHAINS.filter { it.family == app.flash.data.ChainFamily.EVM && it.id != "rh" }
        if (chains.isEmpty()) return
        launchSafe {
            val results = supervisorScope {
                chains.map { ch ->
                    async(crashHandler) {
                        runCatching {
                            ExecutorDiscovery.discover(
                                rpc = evmRpc,
                                chainId = ch.id,
                                rpcUrl = rpcUrlFor(ch),
                                wallet = wallet.evmAddress,
                                runtimeCodeKeccakHex = runtimeHash,
                                routers = ChainRegistry.routersForChain(ch.id)
                            )
                        }.getOrNull()
                    }
                }.awaitAll().filterNotNull()
            }
            if (_uiState.value.activeWallet?.id != wallet.id) return@launchSafe
            val discovery = _uiState.value.executorDiscovery.toMutableMap()
            val missing = _uiState.value.missingRoutersByChain.toMutableMap()
            val executors = _uiState.value.executorsByChain.toMutableMap()
            val versions = _uiState.value.executorVersionByChain.toMutableMap()
            val supportsV4 = _uiState.value.executorSupportsV4ByChain.toMutableMap()
            results.forEach { r ->
                discovery[r.chainId] = r.note
                if (r.foundAddress != null) {
                    executors["${wallet.id}_${r.chainId}"] = r.foundAddress
                    versions[r.chainId] = r.version
                    supportsV4[r.chainId] = r.supportsV4
                } else {
                    versions.remove(r.chainId)
                    supportsV4.remove(r.chainId)
                }
                if (r.missingTargets.isNotEmpty()) missing[r.chainId] = r.missingTargets else missing.remove(r.chainId)
            }
            prefs.saveExecutors(executors)
            _uiState.update { it.copy(executorDiscovery = discovery, missingRoutersByChain = missing, executorsByChain = executors, executorVersionByChain = versions, executorSupportsV4ByChain = supportsV4) }
            updateArmedChains()
            updateForegroundService()
        }
    }

    /** A1: allow every missing router in ONE setAllowedTargets transaction. Never deploys a new executor. */
    fun allowRouters(chainId: String) {
        val s = _uiState.value
        val wallet = s.activeWallet ?: return
        val executor = s.executorFor(chainId) ?: run {
            _uiState.update { it.copy(walletActionMessage = "No executor found on ${ChainRegistry.chainById(chainId).name}") }
            return
        }
        val targets = s.missingRoutersByChain[chainId]?.takeIf { it.isNotEmpty() } ?: ChainRegistry.routersForChain(chainId)
        if (targets.isEmpty()) return
        if (offlineMode) {
            _uiState.update { it.copy(walletActionMessage = "Offline test mode: network is disabled") }
            return
        }
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Allow routers on ${chain.name} (1 tx)…") }
        launchSafe {
            runCatching {
                val pk = runCatching { vault.getPrivateKey(wallet.id) }.getOrNull() ?: error("No EVM private key found for this wallet.")
                val data = FlashAbi.executorSetAllowedTargets(targets, true)
                when (val res = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, executor, data, BigInteger.ZERO)) {
                    is EvmTxResult.Sent -> {
                        appendActivity(wallet.id, chainId, "Allow routers", "Allow ${targets.size} routers (1 tx)", TxStatus.PENDING, res.txHash, "${chain.explorerBaseUrl}/tx/${res.txHash}", isAuto = false)
                        var receipt: app.flash.crypto.EvmReceipt? = null
                        for (attempt in 0 until 30) {
                            receipt = evmRpc.getTransactionReceipt(url, res.txHash).getOrNull()
                            if (receipt != null) break
                            delay(2_000L)
                        }
                        if (receipt?.statusOk == true) {
                            _uiState.update {
                                it.copy(
                                    walletBusy = false,
                                    missingRoutersByChain = it.missingRoutersByChain - chainId,
                                    walletActionMessage = "Routers allowed on ${chain.name} (${targets.size} targets, 1 tx)"
                                )
                            }
                            rediscoverExecutors()
                        } else {
                            _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Allow routers tx sent: ${res.txHash.take(14)}…") }
                        }
                    }
                    is EvmTxResult.Error -> _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Allow routers failed: ${res.message}") }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Allow routers failed: ${err.message ?: "unknown error"}") }
            }
        }
    }

    // ---------- D4: network reconnect triggers an immediate rescan ----------
    private fun registerNetworkCallback() {
        if (offlineMode) return
        runCatching {
            val cm = appContext.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val req = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    _uiState.update { it.copy(networkOffline = false) }
                    forceScan.trySend(Unit)
                    refreshBalances()
                }
                override fun onLost(network: android.net.Network) {
                    _uiState.update { it.copy(networkOffline = true) }
                }
            }
            cm.registerNetworkCallback(req, cb)
            networkCallback = cb
        }
    }

    private fun updateForegroundService() {
        val s = _uiState.value
        if (offlineMode) return
        val shouldRun = s.settings.backgroundMode && s.settings.autoFlashEnabled && s.activeWallet != null && s.autoFlashArmedChains.isNotEmpty()
        runCatching {
            if (shouldRun) AutoFlashService.start(appContext) else AutoFlashService.stop(appContext)
        }
    }

    // ---------- Scanner loop (nonstop, min 2 s gap, pull-to-refresh wakes it) ----------
    /** D1: the scanner has a 12 s deadline; this watchdog cancels and restarts a stuck cycle. */
    private fun startScanLoop() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch(crashHandler + Dispatchers.IO) {
            while (isActive) {
                val started = System.currentTimeMillis()
                val finished = withTimeoutOrNull(20_000L) {
                    runOneCycle()
                    true
                } ?: false
                if (!finished) {
                    _uiState.update { st ->
                        st.copy(
                            scanRunning = false,
                            scanCycleMs = System.currentTimeMillis() - started,
                            cycleStats = (st.cycleStats ?: CycleStats((st.cycleStats?.cycleNumber ?: 0) + 1, started, System.currentTimeMillis(), 1L, 0, 0, 0, 0, emptyMap(), emptyMap(), emptyList(), emptyList()))
                                .copy(errors = listOf("Scan watchdog cancelled a stuck cycle and restarted"), finishedAtMs = System.currentTimeMillis())
                        )
                    }
                }
                val elapsed = System.currentTimeMillis() - started
                val waitMs = (2000L - elapsed).coerceAtLeast(1L)
                withTimeoutOrNull(if (offlineMode) 5000L else waitMs) { forceScan.receive() }
            }
        }
    }

    private fun scanRequest(): ScanRequest {
        val s = _uiState.value
        val rpcs = s.settings.enabledChainIds.associateWith { id -> rpcUrlFor(ChainRegistry.chainById(id)) }
        val execs = s.settings.enabledChainIds.mapNotNull { id -> s.executorFor(id)?.let { id to it } }.toMap()
        // C2: scan the shown chip strategies plus any starred deal's strategy (C4 rescans stars every cycle).
        val strategies = s.settings.enabledStrategies.toMutableSet()
        s.scanDeals.filter { it.id in s.settings.starredDealIds }.forEach { strategies.add(it.best.strategy) }
        return ScanRequest(
            enabledChainIds = s.settings.enabledChainIds,
            strategies = strategies,
            rpcUrls = rpcs,
            walletAddress = s.activeWallet?.evmAddress.orEmpty(),
            executorByChain = execs,
            manualLoanSizeUsd = s.settings.manualSizedLoanUsd,
            slippageBps = s.settings.effectiveSlippageBps,
            cycleDeadlineMs = FlashSettings.SCAN_CYCLE_DEADLINE_MS
        )
    }

    private suspend fun runOneCycle() {
        if (offlineMode) {
            val now = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    scanRunning = false,
                    scanUpdatedAtMs = now,
                    scanCycleMs = 1L,
                    cycleStats = CycleStats(
                        cycleNumber = (it.cycleStats?.cycleNumber ?: 0) + 1,
                        startedAtMs = now, finishedAtMs = now, durationMs = 1L,
                        pairsScanned = 0, greens = 0, quotesRequested = 0, quotesFailed = 0,
                        sourceHealth = emptyMap(), chainLastRefreshMs = emptyMap(),
                        errors = listOf("Offline test mode: network is disabled"), notes = emptyList()
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(scanRunning = true) }
        try {
            // W4.1: UI updates are throttled to about 4 per second so cards update in place
            // without jumping, flickering or going blank while the scanner keeps working.
            val pending = ConcurrentHashMap<String, Deal>()
            suspend fun flushPending() {
                if (pending.isEmpty()) return
                val batch = pending.keys.toList().mapNotNull { pending.remove(it) }
                if (batch.isEmpty()) return
                _uiState.update { st ->
                    var list = st.scanDeals
                    for (deal in batch) {
                        val oldIdx = list.indexOfFirst { it.id == deal.id }
                        val wasGreen = list.getOrNull(oldIdx)?.isGreen == true
                        val updated = when {
                            oldIdx >= 0 -> list.toMutableList().also { it[oldIdx] = deal }
                            else -> (list + deal).toMutableList()
                        }
                        // Greens go to the top once (only when a deal turns green), otherwise cards keep order.
                        val nowGreen = deal.isGreen && !wasGreen
                        if (nowGreen) {
                            val idx = updated.indexOfFirst { it.id == deal.id }
                            if (idx > 0) {
                                updated.removeAt(idx)
                                val insertAt = updated.indexOfFirst { !it.isGreen && it.id !in st.settings.starredDealIds }.let { if (it < 0) updated.size else it }
                                updated.add(insertAt.coerceIn(0, updated.size), deal)
                            }
                        }
                        list = updated
                    }
                    val nowMs = System.currentTimeMillis()
                    // Round 11 card flow: one final state (Landed/Reverted/Skipped) shows for a few
                    // seconds, then clears so the card returns to its live net. Never stuck.
                    val clearedBadges = st.execBadges.filterValues { b ->
                        val age = if (b.createdAtMs > 0L) nowMs - b.createdAtMs else 0L
                        when (b.phase) {
                            ExecPhase.DONE, ExecPhase.SKIPPED -> b.createdAtMs == 0L || age < 5_000L
                            ExecPhase.FAILED -> b.createdAtMs == 0L || age < 15_000L
                            ExecPhase.SIGNING, ExecPhase.SENT -> b.createdAtMs == 0L || age < 60_000L
                        }
                    }
                    st.copy(scanDeals = list, scanUpdatedAtMs = nowMs, execBadges = clearedBadges)
                }
                runCatching { scanCache.saveDeals(_uiState.value.scanDeals) }
            }
            val flushJob = viewModelScope.launch(crashHandler + Dispatchers.Default) {
                while (isActive) {
                    delay(250L)
                    flushPending()
                }
            }
            try {
                scanner.scan(scanRequest()).collect { deal ->
                    val starred = deal.id in _uiState.value.settings.starredDealIds
                    val wasGreen = lastGreenByDeal.put(deal.id, deal.isGreen)
                    if (deal.isGreen && starred && wasGreen == false) {
                        runCatching {
                            AutoFlashService.notifyStarred(
                                appContext,
                                "${deal.chainName} ${deal.pairLabel} green ${(if (deal.best.netProfitUsd >= 0) "+" else "") + app.flash.data.ScanSizes.format(deal.best.netProfitUsd)}"
                            )
                        }
                    }
                    pending[deal.id] = deal
                    // Auto Flash decision runs immediately on the verified green (fast lane, W1.3).
                    considerAuto(deal)
                }
            } finally {
                flushJob.cancel()
                flushPending()
            }
            val stats = scanner.lastCycle.value
            val stateNow = _uiState.value
            val mergedNow = stateNow.scanDeals
            // Keep cached cards fresh at cycle end: drop deals not seen in this cycle only if older than 60 s.
            val cutoff = System.currentTimeMillis() - 60_000L
            val pruned = mergedNow.filter { it.updatedAtMs == 0L || it.updatedAtMs >= cutoff || it.id in stateNow.settings.starredDealIds }
            // W4.4: Slow network only for a real measured reason (RPC latency / timeout / deadline).
            val slowReason = stats?.slowReason.orEmpty()
            _uiState.update { st ->
                st.copy(
                    scanRunning = false,
                    scanDeals = pruned,
                    cycleStats = stats,
                    scanCycleMs = stats?.durationMs ?: st.scanCycleMs,
                    scanUpdatedAtMs = stats?.finishedAtMs ?: System.currentTimeMillis(),
                    slowNetwork = slowReason.isNotBlank(),
                    slowReason = slowReason
                )
            }
            // W1.2: a green older than 2 blocks (Base/Arbitrum) or 1 block (Ethereum) is downgraded
            // to a candidate automatically until it is re-verified at the latest block.
            downgradeOldGreens()
            runCatching { scanCache.saveDeals(_uiState.value.scanDeals) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { st ->
                st.copy(
                    scanRunning = false,
                    cycleStats = (st.cycleStats ?: CycleStats(0, 0, 0, 1, 0, 0, 0, 0, emptyMap(), emptyMap(), emptyList(), emptyList()))
                        .copy(errors = listOf("Scan failed: ${e.message ?: e::class.simpleName}"), finishedAtMs = System.currentTimeMillis())
                )
            }
        }
    }

    /** Pull-to-refresh forces an immediate cycle and re-verifies executors on every enabled chain (A1). */
    fun runScanner() {
        rediscoverExecutors()
        forceScan.trySend(Unit)
    }

    // ---------- Auto Flash & manual execution ----------
    private fun considerAuto(deal: Deal) {
        val s = _uiState.value
        val wallet = s.activeWallet ?: return
        val pk = runCatching { vault.getPrivateKey(wallet.id) }.getOrNull() ?: return
        val executor = s.executorFor(deal.chainId) ?: return
        val priceIn = s.nativePricesUsd[deal.chainId] ?: return
        val armed = s.autoFlashArmedChains
        var launch: Pair<Deal, ExecutionContext>? = null
        // W3.3: plain-word reasons before/instead of a send, shown on the card and as a rate-limited toast.
        val chainName = ChainRegistry.chainById(deal.chainId).name
        val executorVersion = s.executorVersionByChain[deal.chainId]
        val missingRouters = s.missingRoutersByChain[deal.chainId].orEmpty()
        val preSkip: Pair<String, String>? = when {
            deal.chainId !in s.settings.enabledChainIds -> "Chain disabled" to "$chainName is disabled in Chains"
            !s.settings.autoFlashEnabled -> "Auto Flash off" to "Auto Flash is off (master Stop switch)"
            deal.chainId !in armed -> "No executor" to "No executor on $chainName (deploy to arm)"
            executorVersion != null && executorVersion < FlashSettings.CURRENT_EXECUTOR_VERSION ->
                "Older executor on $chainName" to "Older executor on $chainName (v$executorVersion, need v${FlashSettings.CURRENT_EXECUTOR_VERSION}). Open Settings › Contracts to upgrade."
            s.strategyBlockReason(deal.best.strategy, deal.chainId) != null ->
                "Strategy not supported on $chainName" to (s.strategyBlockReason(deal.best.strategy, deal.chainId) ?: "Strategy not supported on $chainName")
            missingRouters.isNotEmpty() -> "${missingRouters.size} router(s) not allowed" to
                "${missingRouters.size} router(s) not allowed on $chainName. Open Settings › Contracts and tap Allow routers."
            autoState.pausedChains.contains(deal.chainId) -> "Paused on $chainName" to
                "Auto Flash paused on $chainName after reverting trades. Fix the cause, then resume."
            s.balances.firstOrNull { it.chainId == deal.chainId && it.isNative }?.let { it.usdValue ?: 0.0 < FlashUiState.MIN_GAS_USD } == true ->
                "Not enough gas" to "Not enough native gas on $chainName: need about \$${"%.2f".format(java.util.Locale.US, FlashUiState.MIN_GAS_USD)} for gas."
            deal.best.candidate -> deal.best.skipReason.ifBlank { "Candidate not verified" } to
                "Green gone on $chainName (${deal.best.skipReason.ifBlank { "not verified" }})"
            else -> null
        }
        if (preSkip != null) {
            if (deal.best.netProfitUsd > 0.0) setSkipBadge(deal, preSkip.first, preSkip.second)
            if (preSkip.first != "Auto Flash off") toastRateLimited(preSkip.second)
            return
        }
        synchronized(autoLock) {
            autoState = autoController.onQuote(autoState, deal)
            val decision = autoController.evaluate(deal, armed, s.settings, autoState, s.settings.enabledStrategies)
            if (decision is AutoDecision.Skip) {
                val plainReason = when (decision.reason) {
                    "no executor" -> "No executor on $chainName"
                    "off" -> "Auto Flash is off"
                    "strategy hidden" -> "Strategy not shown"
                    "not green" -> "Not profitable"
                    "in flight" -> "Trade in flight"
                    "cooldown" -> "Cooldown (15 s)"
                    "failed" -> "Last quote failed"
                    "newer quote" -> "Newer quote available"
                    "paused" -> "Auto Flash paused on $chainName"
                    else -> decision.reason
                }
                if (decision.reason != "not green" && decision.reason != "strategy hidden") toastRateLimited(plainReason)
                return
            }
            if (deal.chainId in inFlightChains) return
            inFlightChains.add(deal.chainId)
            autoState = autoController.markSent(autoState, deal.chainId)
            launch = deal to ExecutionContext(
                walletAddress = wallet.evmAddress,
                privateKeyHex = pk,
                executorAddress = executor,
                chain = ChainRegistry.chainById(deal.chainId),
                rpcUrl = rpcUrlFor(ChainRegistry.chainById(deal.chainId)),
                sendRpcUrl = if (deal.chainId == "eth") FLASHBOTS_PROTECT_RPC else rpcUrlFor(ChainRegistry.chainById(deal.chainId)),
                slippageBps = s.settings.effectiveSlippageBps,
                minNetUsd = s.settings.effectiveMinNetUsd,
                priceInUsd = priceIn,
                isAuto = true
            )
        }
        val (d, ctx) = launch ?: return
        launchSafe { runTrade(d, d.best, ctx) }
    }

    /** Manual ⚡ button: same engine, no Auto Flash limits. */
    fun executeDealManually(dealId: String) {
        val s = _uiState.value
        val deal = s.scanDeals.firstOrNull { it.id == dealId } ?: return
        val wallet = s.activeWallet ?: run {
            _uiState.update { it.copy(walletActionMessage = "Import or create a wallet first.") }
            return
        }
        val pk = runCatching { vault.getPrivateKey(wallet.id) }.getOrNull() ?: return
        val executor = s.executorFor(deal.chainId) ?: run {
            _uiState.update { it.copy(walletActionMessage = "Deploy FlashExecutor on ${ChainRegistry.chainById(deal.chainId).name} first.") }
            return
        }
        val priceUsd = s.nativePricesUsd[deal.chainId] ?: 0.0
        if (priceUsd <= 0.0) {
            _uiState.update { it.copy(walletActionMessage = "No live native price for ${ChainRegistry.chainById(deal.chainId).name}") }
            return
        }
        // Round 11: the Flash button is gated (not the strategy toggle). A blocked tap opens
        // Settings > Contracts (Deployment) where the executor can be upgraded; no blocking toast.
        val gate = s.strategyFlashGate(deal.best.strategy, deal.chainId)
        if (gate != null) {
            openSettings(SettingsPage.CONTRACTS)
            return
        }
        if (s.execBadges[deal.id]?.phase == ExecPhase.SIGNING || s.execBadges[deal.id]?.phase == ExecPhase.SENT) return
        synchronized(autoLock) {
            if (deal.chainId in inFlightChains) return
            inFlightChains.add(deal.chainId)
        }
        val chain = ChainRegistry.chainById(deal.chainId)
        val rpc = rpcUrlFor(chain)
        val ctx = ExecutionContext(
            walletAddress = wallet.evmAddress,
            privateKeyHex = pk,
            executorAddress = executor,
            chain = chain,
            rpcUrl = rpc,
            sendRpcUrl = if (deal.chainId == "eth") FLASHBOTS_PROTECT_RPC else rpc,
            slippageBps = s.settings.effectiveSlippageBps,
            minNetUsd = s.settings.effectiveMinNetUsd,
            priceInUsd = priceUsd,
            isAuto = false
        )
        launchSafe { runTrade(deal, deal.best, ctx) }
    }

    /** W3.3: rate-limited toast so a stream of skips cannot spam the screen. */
    private fun toastRateLimited(message: String) {
        val now = System.currentTimeMillis()
        synchronized(autoLock) {
            if (message == lastToastMessage && now - lastToastAtMs < 4_000L) return
            if (now - lastToastAtMs < 1_500L) return
            lastToastMessage = message
            lastToastAtMs = now
        }
        runCatching {
            android.widget.Toast.makeText(appContext, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** W3.3/W1.6: short reason in the card header, full reason only in the expanded card. */
    private fun setSkipBadge(deal: Deal, short: String, detail: String) {
        _uiState.update {
            it.copy(execBadges = it.execBadges + (deal.id to ExecBadge(deal.id, ExecPhase.SKIPPED, "Skipped · $short", detail = detail, createdAtMs = System.currentTimeMillis())))
        }
    }

    /** W1.2: downgrade greens older than 1 block (Ethereum) or 2 blocks (Base/Arbitrum). */
    private suspend fun downgradeOldGreens() {
        val s = _uiState.value
        val greens = s.scanDeals.filter { it.isGreen && it.best.verifiedBlock > 0L }
        if (greens.isEmpty()) return
        val heads = java.util.concurrent.ConcurrentHashMap<String, Long>()
        supervisorScope {
            greens.map { it.chainId }.distinct().forEach { cid ->
                launch(crashHandler) {
                    val ch = ChainRegistry.chainById(cid)
                    evmRpc.getBlockNumber(rpcUrlFor(ch)).getOrNull()?.let { heads[cid] = it }
                }
            }
        }
        if (heads.isEmpty()) return
        _uiState.update { st ->
            val next = st.scanDeals.map { d ->
                if (!d.isGreen || d.best.verifiedBlock <= 0L) return@map d
                val head = heads[d.chainId] ?: return@map d
                val maxAge = FlashSettings.maxGreenAgeBlocks(d.chainId)
                if (d.best.verifiedBlock + maxAge < head) {
                    val downgraded = d.best.copy(
                        verified = false, candidate = true,
                        skipReason = "Stale: block ${d.best.verifiedBlock}, head $head"
                    )
                    d.copy(best = downgraded, bySize = d.bySize.map { if (it.id == downgraded.id) downgraded else it })
                } else d
            }
            st.copy(scanDeals = next)
        }
    }

    private suspend fun runTrade(deal: Deal, opp: app.flash.scanner.ScanOpportunity, baseCtx: ExecutionContext) {
        val ctx = baseCtx.copy(
            onPhase = { badge ->
                _uiState.update { it.copy(execBadges = it.execBadges + (deal.id to badge.copy(createdAtMs = System.currentTimeMillis()))) }
            }
        )
        val outcome: ExecOutcome = try {
            engine.execute(deal, opp, ctx)
        } catch (e: Exception) {
            ExecOutcome(false, true, "failed", message = e.message ?: "Execution failed")
        }
        try {
            val chain = baseCtx.chain
            val finalBadge: ExecBadge = when {
                outcome.ok && outcome.txHash.isNotBlank() && outcome.reason == "pending" ->
                    ExecBadge(deal.id, ExecPhase.SENT, "Sent (tx ${outcome.txHash.take(8)}…)", outcome.txHash, outcome.explorerUrl, outcome.realizedNetUsd, outcome.message, createdAtMs = System.currentTimeMillis())
                outcome.ok -> ExecBadge(
                    deal.id, ExecPhase.DONE,
                    outcome.realizedNetUsd?.let { "Landed " + (if (it >= 0) "+" else "") + app.flash.data.ScanSizes.format(kotlin.math.round(it * 100) / 100) + " ✓" } ?: "Landed ✓",
                    outcome.txHash, outcome.explorerUrl, outcome.realizedNetUsd, outcome.message, createdAtMs = System.currentTimeMillis()
                )
                outcome.reason == "reverted" || outcome.reason == "failed" || outcome.reason == "done" ->
                    ExecBadge(deal.id, ExecPhase.FAILED, "Reverted · gas ${app.flash.data.ScanSizes.format(kotlin.math.round(outcome.gasPaidUsd * 100) / 100)}", outcome.txHash, outcome.explorerUrl, detail = outcome.message, createdAtMs = System.currentTimeMillis())
                else -> ExecBadge(
                    deal.id, ExecPhase.SKIPPED,
                    outcome.shortMessage.ifBlank { "Skipped · " + (outcome.message.takeIf { it.isNotBlank() }?.take(40) ?: outcome.reason) },
                    outcome.txHash, outcome.explorerUrl, outcome.expectedNetUsd, outcome.message, createdAtMs = System.currentTimeMillis()
                )
            }
            _uiState.update { it.copy(execBadges = it.execBadges + (deal.id to finalBadge)) }
            if (baseCtx.isAuto && !outcome.ok) {
                val reason = outcome.message.ifBlank { outcome.shortMessage.ifBlank { outcome.reason } }
                toastRateLimited("Auto Flash: $reason")
            }
            synchronized(autoLock) {
                if (outcome.ok) {
                    autoState = autoState.copy(lastSentAtMsByDeal = autoState.lastSentAtMsByDeal + (deal.id to System.currentTimeMillis()))
                    if (outcome.txHash.isNotBlank()) {
                        autoState = autoState.copy(lastFailedQuoteAtMsByDeal = autoState.lastFailedQuoteAtMsByDeal - deal.id)
                        autoState = autoController.markLanded(autoState, deal.chainId)
                    }
                } else {
                    autoState = autoState.copy(lastFailedQuoteAtMsByDeal = autoState.lastFailedQuoteAtMsByDeal + (deal.id to opp.quotedAtMs))
                    // Pause Auto Flash on this chain after a reverting trade.
                    if (outcome.txHash.isNotBlank() && !outcome.ok) {
                        autoState = autoController.pauseChain(autoState, deal.chainId)
                        toastRateLimited("Auto Flash paused on ${chain.name} after a revert")
                    }
                }
                _uiState.update {
                    it.copy(
                        autoPausedChains = autoState.pausedChains,
                        autoSentNotLandedByChain = autoState.sentNotLandedByChain
                    )
                }
                if (outcome.txHash.isNotBlank() && outcome.gasPaidUsd > 0.0) {
                    val today = utcDayString()
                    val spent = if (gasDay == today) _uiState.value.dailyGasSpentUsd else 0.0
                    gasDay = today
                    val next = spent + outcome.gasPaidUsd
                    autoState = autoState.copy(dailyGasSpentUsd = next)
                    prefs.saveGasSpend(today, next)
                    _uiState.update { it.copy(dailyGasSpentUsd = next) }
                }
            }
            if (outcome.txHash.isNotBlank()) {
                val status = when {
                    outcome.reason == "pending" -> TxStatus.PENDING
                    outcome.ok -> TxStatus.CONFIRMED
                    else -> TxStatus.FAILED
                }
                val expected = outcome.expectedNetUsd?.let { " · exp ${(if (it >= 0) "+" else "") + app.flash.data.ScanSizes.format(kotlin.math.round(it * 100) / 100)}" } ?: ""
                val rec = ActivityRecord(
                    id = UUID.randomUUID().toString(),
                    walletId = baseCtx.walletAddress,
                    chainId = deal.chainId,
                    strategyOrAction = deal.pairLabel,
                    summary = "${if (baseCtx.isAuto) "Auto" else "Manual"} · ${deal.best.routeLabel}$expected",
                    status = status,
                    txHash = outcome.txHash,
                    explorerUrl = outcome.explorerUrl,
                    realizedNetUsd = outcome.realizedNetUsd,
                    gasPaidLabel = String.format(Locale.US, "%.6f %s", outcome.gasPaidUsd / (ctx.priceInUsd.takeIf { it > 0 } ?: 1.0), chain.nativeSymbol),
                    isAuto = baseCtx.isAuto,
                    errorReason = outcome.message.takeIf { !outcome.ok && it.isNotBlank() },
                    timestampMillis = System.currentTimeMillis()
                )
                val next = listOf(rec) + _uiState.value.activity
                prefs.saveActivity(next)
                _uiState.update { it.copy(activity = next) }
                if (baseCtx.isAuto && outcome.ok) {
                    val label = outcome.realizedNetUsd?.let { (if (it >= 0) "+" else "") + app.flash.data.ScanSizes.format(kotlin.math.round(it * 100) / 100) + " on ${chain.name}" } ?: "Trade confirmed on ${chain.name}"
                    runCatching { AutoFlashService.notifyTrade(appContext, label) }
                }
            }
        } finally {
            synchronized(autoLock) { inFlightChains.remove(deal.chainId) }
        }
    }

    // ---------- Deploy (Settings > Contracts & Deploy is the only deploy place) ----------
    fun estimateExecutorDeployGas(chainId: String) {
        val wallet = _uiState.value.activeWallet ?: return
        if (offlineMode) return
        val bytecode = loadVerifiedExecutorBytecodeHex() ?: return
        val ch = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(ch)
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, ChainRegistry.allowlistedTargetsForChain(chainId))
        launchSafe {
            val gas = evmRpc.estimateGas(url, wallet.evmAddress, "", initCode).getOrNull() ?: return@launchSafe
            val price = evmRpc.getGasPrice(url).getOrNull() ?: return@launchSafe
            val costEth = gas.multiply(price).toBigDecimal().divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
            val label = String.format(Locale.US, "%.6f %s", costEth, ch.nativeSymbol)
            _uiState.update { it.copy(deployGasByChain = it.deployGasByChain + (chainId to label)) }
        }
    }

    fun deployFlashExecutor(chainId: String, skipDiscoveryCheck: Boolean = false) {
        val wallet = _uiState.value.activeWallet ?: return
        val chain = ChainRegistry.chainById(chainId)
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
        _uiState.update {
            it.copy(
                walletBusy = true,
                deployInProgressChainId = chainId,
                walletEditMessage = "Deploying FlashExecutor on ${chain.name}…",
                walletActionMessage = "Deploying FlashExecutor on ${chain.name}…"
            )
        }
        launchSafe {
            runCatching {
                // B5: before any deploy, run discovery; block the deploy if a valid executor already exists.
                if (!skipDiscoveryCheck) {
                    val runtimeHash = loadRuntimeCodeHashHex()
                    if (runtimeHash != null) {
                        val existing = runCatching {
                            ExecutorDiscovery.discover(
                                rpc = evmRpc, chainId = chainId, rpcUrl = url, wallet = wallet.evmAddress,
                                runtimeCodeKeccakHex = runtimeHash, routers = ChainRegistry.routersForChain(chainId)
                            )
                        }.getOrNull()
                        if (existing?.foundAddress != null) {
                            _uiState.update {
                                it.copy(
                                    walletBusy = false,
                                    deployInProgressChainId = null,
                                    executorDiscovery = it.executorDiscovery + (chainId to existing.note),
                                    executorVersionByChain = it.executorVersionByChain + (chainId to existing.version),
                                    executorSupportsV4ByChain = it.executorSupportsV4ByChain + (chainId to existing.supportsV4),
                                    walletEditMessage = "Executor already exists on ${chain.name} (${existing.versionLabel}); deploy blocked.",
                                    walletActionMessage = "Executor already exists on ${chain.name}"
                                )
                            }
                            return@runCatching
                        }
                    }
                }
                val pk = runCatching { vault.getPrivateKey(wallet.id) }.getOrNull() ?: error("No EVM private key found for this wallet.")
                when (val res = evmRpc.sendSignedDeployment(chain, url, pk, wallet.evmAddress, initCode)) {
                    is EvmTxResult.Sent -> {
                        appendActivity(wallet.id, chainId, "Deploy FlashExecutor", "Constructor allowlist (${targets.size} targets)", TxStatus.PENDING, res.txHash, "${chain.explorerBaseUrl}/tx/${res.txHash}", isAuto = false)
                        var deployed: String? = null
                        for (attempt in 0 until 15) {
                            val receipt = evmRpc.getTransactionReceipt(url, res.txHash).getOrNull()
                            if (receipt?.contractAddress != null) {
                                deployed = receipt.contractAddress
                                break
                            }
                            delay(1500L)
                        }
                        if (deployed != null) {
                            val updated = _uiState.value.executorsByChain + ("${wallet.id}_$chainId" to deployed)
                            prefs.saveExecutors(updated)
                            _uiState.update {
                                it.copy(
                                    executorsByChain = updated,
                                    walletBusy = false,
                                    deployInProgressChainId = null,
                                    executorDiscovery = it.executorDiscovery + (chainId to "Executor found on-chain"),
                                    executorVersionByChain = it.executorVersionByChain + (chainId to FlashSettings.CURRENT_EXECUTOR_VERSION),
                                    executorSupportsV4ByChain = it.executorSupportsV4ByChain + (chainId to true),
                                    missingRoutersByChain = it.missingRoutersByChain - chainId,
                                    walletEditMessage = "Deployed $deployed on ${chain.name} (${targets.size} targets allowlisted)",
                                    walletActionMessage = "Deployed $deployed on ${chain.name}"
                                )
                            }
                            updateArmedChains()
                            updateForegroundService()
                        } else {
                            _uiState.update {
                                it.copy(
                                    walletBusy = false,
                                    deployInProgressChainId = null,
                                    walletEditMessage = "Deploy tx sent (${res.txHash.take(12)}…). Check the explorer.",
                                    walletActionMessage = "Deploy tx sent: ${res.txHash.take(12)}…"
                                )
                            }
                        }
                    }
                    is EvmTxResult.Error -> _uiState.update {
                        it.copy(walletBusy = false, deployInProgressChainId = null, walletEditMessage = "Deploy failed on ${chain.name}: ${res.message}", walletActionMessage = "Deploy failed: ${res.message}")
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(walletBusy = false, deployInProgressChainId = null, walletEditMessage = "Deploy failed on ${chain.name}: ${err.message ?: "unknown error"}", walletActionMessage = "Deploy failed: ${err.message ?: "unknown error"}")
                }
            }
        }
    }

    /**
     * B4: one-tap upgrade for an older executor on a chain. Sweeps every token the old executor still
     * holds to the owner (one tx per non-zero balance), then deploys the current build once and keeps
     * the old executor listed in discovery. Old executors still work for Option 1 routes.
     */
    fun upgradeExecutor(chainId: String) {
        val s = _uiState.value
        val wallet = s.activeWallet ?: return
        val old = s.executorFor(chainId)
        if (old == null) {
            deployFlashExecutor(chainId)
            return
        }
        if (offlineMode) {
            _uiState.update { it.copy(walletActionMessage = "Offline test mode: network is disabled") }
            return
        }
        val chain = ChainRegistry.chainById(chainId)
        val url = rpcUrlFor(chain)
        _uiState.update {
            it.copy(
                walletBusy = true,
                deployInProgressChainId = chainId,
                walletEditMessage = "Sweeping old executor on ${chain.name}…",
                walletActionMessage = "Upgrade executor on ${chain.name}: sweeping old one first…"
            )
        }
        launchSafe {
            runCatching {
                val pk = runCatching { vault.getPrivateKey(wallet.id) }.getOrNull() ?: error("No EVM private key found for this wallet.")
                var swept = 0
                for (tok in ChainRegistry.tokensForChain(chainId)) {
                    val bal = runCatching {
                        TradeAbi.words(evmRpc.ethCall(url, tok.address, TradeAbi.erc20BalanceOf(old)).getOrNull()).firstOrNull() ?: BigInteger.ZERO
                    }.getOrDefault(BigInteger.ZERO)
                    if (bal.signum() > 0) {
                        val data = FlashAbi.executorSweep(tok.address, wallet.evmAddress)
                        when (val res = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, old, data, BigInteger.ZERO)) {
                            is EvmTxResult.Sent -> {
                                swept++
                                for (attempt in 0 until 20) {
                                    val r = evmRpc.getTransactionReceipt(url, res.txHash).getOrNull()
                                    if (r != null) break
                                    delay(1500L)
                                }
                            }
                            is EvmTxResult.Error -> { /* keep going: sweep is best effort, deploy is still valid */ }
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        walletBusy = false,
                        deployInProgressChainId = null,
                        executorVersionByChain = it.executorVersionByChain - chainId,
                        executorSupportsV4ByChain = it.executorSupportsV4ByChain - chainId,
                        walletEditMessage = "Old executor swept ($swept tx) on ${chain.name}; deploying new executor…"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(walletEditMessage = "Sweep warning on ${chain.name}: ${err.message ?: "unknown"}") }
            }
            deployFlashExecutor(chainId, skipDiscoveryCheck = true)
        }
    }

    fun deployAllSupportedChains() {
        val wallet = _uiState.value.activeWallet ?: return
        val pending = ChainRegistry.CHAINS.filter {
            it.id in _uiState.value.settings.enabledChainIds && _uiState.value.executorFor(it.id).isNullOrBlank()
        }
        if (pending.isEmpty()) {
            _uiState.update { it.copy(walletEditMessage = "This wallet already has FlashExecutor on every enabled chain.") }
            return
        }
        launchSafe {
            for (ch in pending) {
                if (offlineMode) {
                    _uiState.update { it.copy(walletEditMessage = "Offline test mode: network is disabled") }
                    return@launchSafe
                }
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

    // ---------- Simple native send (the only address input in the app) ----------
    fun sendNative(chainId: String, toAddress: String, amountHuman: String) {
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
            val wei = amtBd.multiply(BigDecimal.TEN.pow(chain.nativeDecimals)).toBigInteger()
            when (val result = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, toAddress, "0x", wei)) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, "Send ${chain.nativeSymbol}", "Sent $amountHuman ${chain.nativeSymbol}", TxStatus.PENDING, result.txHash, "${chain.explorerBaseUrl}/tx/${result.txHash}", isAuto = false)
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Sent: ${result.txHash.take(14)}…") }
                    refreshBalances()
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Send failed: ${result.message}") }
            }
        }
    }

    // ---------- A5: automatic pending receipt polling ----------
    /** Polls every pending tx: every 2 s on Base/Arbitrum, every 6 s on Ethereum. Resumes on app start. */
    private fun startPendingPolling() {
        if (pendingPollJob?.isActive == true) return
        pendingPollJob = viewModelScope.launch(crashHandler + Dispatchers.IO) {
            while (isActive) {
                runCatching { pollPendingOnce() }
                delay(1_000L)
            }
        }
    }

    private suspend fun pollPendingOnce() {
        if (offlineMode) return
        val snapshot = _uiState.value
        val pending = snapshot.activity.filter { it.status == TxStatus.PENDING }
        if (pending.isEmpty()) return
        val now = System.currentTimeMillis()
        val results = supervisorScope {
            pending.map { rec ->
                async(crashHandler) {
                    val ch = ChainRegistry.chainById(rec.chainId)
                    val interval = if (rec.chainId == "eth") 6_000L else 2_000L
                    val last = lastPendingPollMs[rec.txHash] ?: 0L
                    if (now - last < interval) return@async rec
                    lastPendingPollMs[rec.txHash] = now
                    val ageMs = now - rec.timestampMillis
                    if (ageMs > 10 * 60_000L) {
                        val reason = "Dropped: not mined in 10 min (check gas balance on ${ch.name})"
                        return@async rec.copy(
                            status = TxStatus.DROPPED,
                            errorReason = reason,
                            summary = rec.summary + " · $reason"
                        )
                    }
                    val url = rpcUrlFor(ch)
                    val r = evmRpc.getTransactionReceipt(url, rec.txHash).getOrNull() ?: return@async rec
                    val gasEth = r.gasUsed.multiply(r.effectiveGasPrice).toBigDecimal()
                        .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
                    if (rec.strategyOrAction == "Deploy FlashExecutor" && r.contractAddress != null) {
                        val map = _uiState.value.executorsByChain + ("${rec.walletId}_${rec.chainId}" to r.contractAddress)
                        prefs.saveExecutors(map)
                        _uiState.update {
                            it.copy(
                                executorsByChain = map,
                                executorDiscovery = it.executorDiscovery + (rec.chainId to "Executor found on-chain")
                            )
                        }
                        updateArmedChains()
                    }
                    rec.copy(
                        status = if (r.statusOk) TxStatus.CONFIRMED else TxStatus.FAILED,
                        gasPaidLabel = String.format(Locale.US, "%.6f %s", gasEth, ch.nativeSymbol),
                        errorReason = if (r.statusOk) null else (rec.errorReason ?: "Reverted on-chain")
                    )
                }
            }.awaitAll()
        }
        if (results.any { it.status != TxStatus.PENDING }) {
            val byId = results.associateBy { it.id }
            val updated = _uiState.value.activity.map { a -> byId[a.id] ?: a }
            prefs.saveActivity(updated)
            _uiState.update { it.copy(activity = updated) }
        }
    }

    /** Manual refresh from Activity: poll all pending receipts now. */
    fun refreshPendingReceipts() {
        lastPendingPollMs.clear()
        launchSafe { pollPendingOnce() }
    }

    /**
     * W6.4: on-phone trade log export, one JSON line per Activity record. Written to a file by
     * ActivityScreen's Share button. No secrets: only chain, action, status, tx hash, net, gas, reason.
     */
    fun buildTradeLogJsonl(): String {
        val sb = StringBuilder()
        for (rec in _uiState.value.activity) {
            val o = org.json.JSONObject()
            o.put("app", "Flash")
            o.put("version", app.flash.BuildConfig.VERSION_NAME)
            o.put("time_utc", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(rec.timestampMillis)))
            o.put("id", rec.id)
            o.put("wallet_id", rec.walletId)
            o.put("chain", rec.chainId)
            o.put("route", rec.strategyOrAction)
            o.put("summary", rec.summary)
            o.put("status", rec.status.label)
            o.put("tx_hash", rec.txHash)
            o.put("explorer_url", rec.explorerUrl)
            o.put("realized_net_usd", rec.realizedNetUsd ?: org.json.JSONObject.NULL)
            o.put("gas_paid", rec.gasPaidLabel ?: org.json.JSONObject.NULL)
            o.put("auto_flash", rec.isAuto)
            o.put("reason", rec.errorReason ?: org.json.JSONObject.NULL)
            sb.append(o.toString()).append('\n')
        }
        return sb.toString()
    }

    private fun appendActivity(
        walletId: String,
        chainId: String,
        action: String,
        summary: String,
        status: TxStatus,
        txHash: String,
        explorerUrl: String,
        isAuto: Boolean
    ) {
        val rec = ActivityRecord(
            id = UUID.randomUUID().toString(),
            walletId = walletId,
            chainId = chainId,
            strategyOrAction = action,
            summary = summary,
            status = status,
            txHash = txHash,
            explorerUrl = explorerUrl,
            isAuto = isAuto
        )
        val next = listOf(rec) + _uiState.value.activity
        prefs.saveActivity(next)
        _uiState.update { it.copy(activity = next) }
    }
}
