package com.nabil.ponslauncher.ui.state

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nabil.ponslauncher.crypto.EvmCrypto
import com.nabil.ponslauncher.crypto.FeeRecipientSimStatus
import com.nabil.ponslauncher.crypto.KeyVault
import com.nabil.ponslauncher.crypto.PonsContractsConfig
import com.nabil.ponslauncher.crypto.RobinhoodRpcClient
import com.nabil.ponslauncher.crypto.TxBroadcastResult
import com.nabil.ponslauncher.crypto.RpcCtx
import com.nabil.ponslauncher.crypto.TradeEngine
import com.nabil.ponslauncher.crypto.SwapEngine
import com.nabil.ponslauncher.crypto.TradeAbi
import com.nabil.ponslauncher.data.HoldingsState
import com.nabil.ponslauncher.data.SwapUiState
import com.nabil.ponslauncher.data.SendAsset
import com.nabil.ponslauncher.data.SendUiState
import com.nabil.ponslauncher.data.TradeSide
import com.nabil.ponslauncher.data.TradeStep
import com.nabil.ponslauncher.data.TradeStepStatus
import com.nabil.ponslauncher.data.TradeUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.nabil.ponslauncher.data.ApiKeyStatus
import com.nabil.ponslauncher.data.AppSettings
import com.nabil.ponslauncher.data.AppTab
import com.nabil.ponslauncher.data.Bip39Helper
import com.nabil.ponslauncher.data.ClaimRecord
import com.nabil.ponslauncher.data.ClaimableAssetKind
import com.nabil.ponslauncher.data.ClaimableAssetRow
import com.nabil.ponslauncher.data.EarningsPeriod
import com.nabil.ponslauncher.data.FeeRecipientSupport
import com.nabil.ponslauncher.data.HomeFilter
import com.nabil.ponslauncher.data.LaunchDraft
import com.nabil.ponslauncher.data.LaunchProgressState
import com.nabil.ponslauncher.data.LaunchStatus
import com.nabil.ponslauncher.data.LaunchStep
import com.nabil.ponslauncher.data.LaunchStepStatus
import com.nabil.ponslauncher.data.LaunchTemplate
import com.nabil.ponslauncher.data.LaunchedToken
import com.nabil.ponslauncher.data.LocalPrefsStore
import com.nabil.ponslauncher.data.OtherApiKey
import com.nabil.ponslauncher.data.PairAsset
import com.nabil.ponslauncher.data.PairAssetsCatalog
import com.nabil.ponslauncher.data.PonsApiClient
import com.nabil.ponslauncher.data.PonsApiResult
import com.nabil.ponslauncher.data.PonsLaunchDetailResponse
import com.nabil.ponslauncher.data.PonsLaunchSubmitRequest
import com.nabil.ponslauncher.data.PonsStatusResponse
import com.nabil.ponslauncher.data.PreviewCheckResult
import com.nabil.ponslauncher.data.PriceRange
import com.nabil.ponslauncher.data.PriceService
import com.nabil.ponslauncher.data.RpcEndpoint
import com.nabil.ponslauncher.data.RpcProviderType
import com.nabil.ponslauncher.data.SocialLinks
import com.nabil.ponslauncher.data.WalletAccount
import com.nabil.ponslauncher.data.WalletActivityRecord
import com.nabil.ponslauncher.data.WalletImportType
import com.nabil.ponslauncher.data.WalletQuota
import com.nabil.ponslauncher.data.WalletTxStatus
import com.nabil.ponslauncher.ui.components.formatAsset
import com.nabil.ponslauncher.ui.theme.AccentPreset
import com.nabil.ponslauncher.ui.theme.ListDensity
import com.nabil.ponslauncher.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class PonsUiState(
    val selectedTab: AppTab = AppTab.HOME,
    val selectedTokenId: String? = null,
    val detailFocusEarnings: Boolean = false,
    val showWalletsScreen: Boolean = false,
    val showNetworkKeysScreen: Boolean = false,
    val selectedWalletDetailId: String? = null,
    val showQuickWalletSwitcher: Boolean = false,
    val showAddWalletSheet: Boolean = false,
    val linkKeyForWalletId: String? = null,
    val wallets: List<WalletAccount> = emptyList(),
    val walletActivity: List<WalletActivityRecord> = emptyList(),
    val claimHistory: List<ClaimRecord> = emptyList(),
    val activeWalletId: String? = null,
    val tokens: List<LaunchedToken> = emptyList(),
    val pairAssets: List<PairAsset> = emptyList(),
    val isLoadingPairs: Boolean = false,
    val pairsError: String? = null,
    val homeFilter: HomeFilter = HomeFilter.ALL,
    val homeSearchQuery: String = "",
    val isRefreshingHome: Boolean = false,
    val isRefreshingCreator: Boolean = false,
    val isRefreshingWallets: Boolean = false,
    val isHomeLoading: Boolean = false,
    val homeErrorMessage: String? = null,
    val ponsStatus: PonsStatusResponse? = null,
    val ponsStatusError: String? = null,
    val resolvedContracts: PonsContractsConfig.ResolvedContracts? = null,
    val contractsError: String? = null,
    val claimableAssetsByWallet: Map<String, List<ClaimableAssetRow>> = emptyMap(),
    val claimableErrorsByWallet: Map<String, String> = emptyMap(),
    val feeRecipientSupportByToken: Map<String, FeeRecipientSupport> = emptyMap(),
    val ethUsdPrice: Double? = null,
    val earningsPeriod: EarningsPeriod = EarningsPeriod.ALL,
    val draft: LaunchDraft = LaunchDraft(),
    val favoritePairs: Set<String> = emptySet(),
    val templates: List<LaunchTemplate> = emptyList(),
    val previewResult: PreviewCheckResult? = null,
    val isPreviewLoading: Boolean = false,
    val launchProgress: LaunchProgressState = LaunchProgressState(),
    val settings: AppSettings = AppSettings(),
    val trade: TradeUiState = TradeUiState(),
    val send: SendUiState = SendUiState(),
    val swap: SwapUiState = SwapUiState(),
    val holdings: HoldingsState = HoldingsState()
) {
    /** null until GET /status responds. */
    val ponsLaunchesOpen: Boolean?
        get() = ponsStatus?.let { it.acceptingLaunches && !it.sponsorPaused }

    val activeWallet: WalletAccount?
        get() = wallets.firstOrNull { it.id == activeWalletId } ?: wallets.firstOrNull()

    val selectedToken: LaunchedToken?
        get() = tokens.firstOrNull { it.id == selectedTokenId }

    val selectedWalletDetail: WalletAccount?
        get() = wallets.firstOrNull { it.id == selectedWalletDetailId }

    val linkedKeyWallets: List<WalletAccount>
        get() = wallets.filter { it.apiKeyStatus == ApiKeyStatus.LINKED }

    val totalLaunchesLeftToday: Int?
        get() = linkedKeyWallets.filter { it.quota.isLoaded }.takeIf { it.isNotEmpty() }
            ?.sumOf { it.quota.launchesLeft }

    val totalDailyLaunchCapacity: Int?
        get() = linkedKeyWallets.filter { it.quota.isLoaded }.takeIf { it.isNotEmpty() }
            ?.sumOf { it.quota.dailyLimit }

    val allKeysExhausted: Boolean
        get() = linkedKeyWallets.isNotEmpty() &&
            linkedKeyWallets.all { it.quota.isLoaded && it.quota.isExhausted }

    val soonestResetSecs: Int?
        get() = linkedKeyWallets.mapNotNull { it.quota.budgetResetsInSecs }.minOrNull()

    fun walletById(id: String): WalletAccount? = wallets.firstOrNull { it.id == id }

    val filteredHomeTokens: List<LaunchedToken>
        get() {
            val activeId = activeWallet?.id ?: return emptyList()
            val q = homeSearchQuery.trim().lowercase(Locale.US)
            return tokens
                .sortedByDescending { it.launchedAtMillis }
                .filter { tok ->
                    val matchesWallet = tok.walletId == activeId
                    val matchesStatus = when (homeFilter) {
                        HomeFilter.ALL -> true
                        HomeFilter.CONFIRMED -> tok.status == LaunchStatus.CONFIRMED
                        HomeFilter.PENDING -> tok.status.isPending
                        HomeFilter.FAILED -> tok.status.isFailedOrExpired
                    }
                    val matchesQuery = q.isEmpty() ||
                        tok.name.lowercase(Locale.US).contains(q) ||
                        tok.ticker.lowercase(Locale.US).contains(q) ||
                        tok.pairSymbol.lowercase(Locale.US).contains(q)
                    matchesWallet && matchesStatus && matchesQuery
                }
        }
}

class PonsViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val store = LocalPrefsStore(appContext)
    private val keyVault = KeyVault(appContext)
    private val rpcClient = RobinhoodRpcClient()
    private val ponsApi = PonsApiClient()
    private val priceService = PriceService()

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<PonsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var cooldownTickerRunning = false

    init {
        startCountdownTicker()
        refreshBootstrap()
    }

    private fun loadInitialState(): PonsUiState {
        val settings = store.loadSettings()
        val (wallets, activeId) = store.loadWallets()
        val activity = store.loadWalletActivity()
        val claims = store.loadClaimHistory()
        val favorites = store.loadFavorites()
        val templates = store.loadTemplates()
        val draft = store.loadDraft()
        val (cachedPairs, _) = store.loadQuoteAssetsCache()
        if (cachedPairs.isNotEmpty()) PairAssetsCatalog.updateFromCacheOrApi(cachedPairs)
        val cachedContracts = store.loadResolvedContracts()
        return PonsUiState(
            wallets = wallets,
            walletActivity = activity,
            claimHistory = claims,
            activeWalletId = activeId,
            draft = draft,
            pairAssets = cachedPairs,
            resolvedContracts = cachedContracts,
            favoritePairs = favorites,
            templates = templates,
            settings = settings
        )
    }

    /** 1-second UI countdown clock for server-provided nextLaunchInSecs / budgetResetsInSecs. */
    private fun startCountdownTicker() {
        if (cooldownTickerRunning) return
        cooldownTickerRunning = true
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                val needsTick = _uiState.value.wallets.any {
                    it.quota.nextLaunchInSecs > 0 || (it.quota.budgetResetsInSecs ?: 0) > 0
                }
                if (needsTick) {
                    _uiState.update { state ->
                        state.copy(
                            wallets = state.wallets.map { w ->
                                val q = w.quota
                                if (q.nextLaunchInSecs > 0 || (q.budgetResetsInSecs ?: 0) > 0) {
                                    w.copy(
                                        quota = q.copy(
                                            nextLaunchInSecs = (q.nextLaunchInSecs - 1).coerceAtLeast(0),
                                            budgetResetsInSecs = q.budgetResetsInSecs?.let { (it - 1).coerceAtLeast(0) }
                                        )
                                    )
                                } else w
                            }
                        )
                    }
                }
            }
        }
    }

    private fun refreshBootstrap() {
        viewModelScope.launch { refreshPonsStatus() }
        viewModelScope.launch { refreshQuoteAssets(force = false) }
        viewModelScope.launch { ensureContractsResolved() }
        viewModelScope.launch { refreshEthUsdPrice() }
        viewModelScope.launch { refreshWalletsQuotaAndBalances() }
        viewModelScope.launch { refreshHome() }
        viewModelScope.launch { delay(1500); refreshHoldings() }
    }

    fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    // Navigation
    fun selectTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                selectedTokenId = null,
                detailFocusEarnings = false,
                selectedWalletDetailId = null,
                showWalletsScreen = false,
                showNetworkKeysScreen = false
            )
        }
        if (tab == AppTab.CREATOR && !_uiState.value.holdings.loading && _uiState.value.holdings.items.isEmpty()) {
            viewModelScope.launch { refreshHoldings() }
        }
    }

    fun openNetworkKeysScreen() {
        _uiState.update {
            it.copy(
                selectedTab = AppTab.SETTINGS,
                showNetworkKeysScreen = true,
                showWalletsScreen = false,
                selectedWalletDetailId = null,
                selectedTokenId = null
            )
        }
    }

    fun closeNetworkKeysScreen() {
        _uiState.update { it.copy(showNetworkKeysScreen = false) }
    }

    fun openTokenDetail(tokenId: String, focusEarnings: Boolean = false) {
        _uiState.update { it.copy(selectedTokenId = tokenId, detailFocusEarnings = focusEarnings) }
        val tok = _uiState.value.tokens.firstOrNull { it.id == tokenId }
        if (tok != null && tok.tokenAddress.isNotBlank()) {
            viewModelScope.launch {
                val poolAddr = tok.marketData?.topPoolAddress ?: tok.poolId
                if (poolAddr.matches(Regex("^0x[0-9a-fA-F]{40}$"))) {
                    loadTokenOhlcv(tokenId, PriceRange.H24)
                }
                refreshSingleTokenChainState(tokenId)
                checkFeeRecipientSupport(tokenId)
            }
        }
    }

    fun closeTokenDetail() {
        _uiState.update { it.copy(selectedTokenId = null, detailFocusEarnings = false) }
    }

    fun openWalletsScreen() {
        _uiState.update {
            it.copy(
                selectedTab = AppTab.SETTINGS,
                showWalletsScreen = true,
                selectedWalletDetailId = null,
                selectedTokenId = null
            )
        }
    }

    fun closeWalletsScreen() {
        _uiState.update { it.copy(showWalletsScreen = false, selectedWalletDetailId = null) }
    }

    fun openWalletDetail(walletId: String) {
        _uiState.update { it.copy(selectedWalletDetailId = walletId, showWalletsScreen = true) }
    }

    fun closeWalletDetail() {
        _uiState.update { it.copy(selectedWalletDetailId = null) }
    }

    fun setShowQuickWalletSwitcher(show: Boolean) {
        _uiState.update { it.copy(showQuickWalletSwitcher = show) }
    }

    fun setShowAddWalletSheet(show: Boolean) {
        _uiState.update { it.copy(showAddWalletSheet = show) }
    }

    fun openLinkKeySheet(walletId: String?) {
        _uiState.update { it.copy(linkKeyForWalletId = walletId) }
    }

    fun setActiveWallet(walletId: String, announce: Boolean = true) {
        val target = _uiState.value.wallets.firstOrNull { it.id == walletId } ?: return
        val changed = _uiState.value.activeWalletId != walletId
        _uiState.update {
            val next = it.copy(
                activeWalletId = walletId,
                selectedTokenId = if (changed) null else it.selectedTokenId,
                tokens = if (changed) emptyList() else it.tokens,
                homeErrorMessage = if (changed) null else it.homeErrorMessage,
                claimableAssetsByWallet = if (changed) emptyMap() else it.claimableAssetsByWallet,
                claimableErrorsByWallet = if (changed) emptyMap() else it.claimableErrorsByWallet,
                feeRecipientSupportByToken = if (changed) emptyMap() else it.feeRecipientSupportByToken,
                showQuickWalletSwitcher = false
            )
            store.saveWallets(next.wallets, next.activeWalletId)
            next
        }
        if (announce) emitMessage("Active wallet: ${target.nickname}")
        reloadActiveWalletData(walletId)
    }

    private fun reloadActiveWalletData(walletId: String) {
        viewModelScope.launch { refreshWalletBalance(walletId) }
        viewModelScope.launch { refreshWalletQuota(walletId) }
        refreshHome()
        refreshCreator()
    }

    // Real Pons status & quote assets
    suspend fun refreshPonsStatus() {
        when (val res = ponsApi.getStatus()) {
            is PonsApiResult.Ok -> {
                _uiState.update { it.copy(ponsStatus = res.data, ponsStatusError = null) }
            }
            is PonsApiResult.Err -> {
                _uiState.update { it.copy(ponsStatusError = res.error.userMessage) }
            }
        }
    }

    fun refreshQuoteAssets(force: Boolean = true) {
        viewModelScope.launch {
            val (cached, isFresh) = store.loadQuoteAssetsCache()
            if (!force && isFresh && cached.isNotEmpty()) {
                PairAssetsCatalog.updateFromCacheOrApi(cached)
                _uiState.update { it.copy(pairAssets = cached, pairsError = null) }
                return@launch
            }
            _uiState.update { it.copy(isLoadingPairs = true, pairsError = null) }
            when (val res = ponsApi.getQuoteAssets()) {
                is PonsApiResult.Ok -> {
                    val mapped = res.data.map { PairAssetsCatalog.fromDto(it) }
                    PairAssetsCatalog.updateFromCacheOrApi(mapped)
                    store.saveQuoteAssetsCache(mapped)
                    _uiState.update { it.copy(pairAssets = mapped, isLoadingPairs = false, pairsError = null) }
                }
                is PonsApiResult.Err -> {
                    _uiState.update {
                        it.copy(
                            isLoadingPairs = false,
                            pairsError = res.error.userMessage
                        )
                    }
                }
            }
        }
    }

    private suspend fun ensureContractsResolved(force: Boolean = false): PonsContractsConfig.ResolvedContracts? {
        val current = _uiState.value.resolvedContracts
        if (!force && current != null && current.isFresh) return current
        val s = _uiState.value.settings
        val result = rpcClient.resolveFactoryContracts(s.rpcEndpoints, s.activeRpcId, s.autoFallbackRpc)
        return result.fold(
            onSuccess = { resolved ->
                store.saveResolvedContracts(resolved)
                _uiState.update { it.copy(resolvedContracts = resolved, contractsError = null) }
                resolved
            },
            onFailure = { err ->
                _uiState.update { it.copy(contractsError = err.message ?: "Failed to read Pons factory contracts") }
                current
            }
        )
    }

    private suspend fun refreshEthUsdPrice() {
        val price = priceService.fetchEthUsdPrice(_uiState.value.settings)
        if (price != null) {
            _uiState.update { it.copy(ethUsdPrice = price) }
        }
    }

    // Real Wallets Quota & ETH Balances
    fun refreshWalletsQuota() {
        viewModelScope.launch { refreshWalletsQuotaAndBalances() }
    }

    private suspend fun refreshWalletsQuotaAndBalances() {
        _uiState.update { it.copy(isRefreshingWallets = true) }
        val activeId = _uiState.value.activeWallet?.id
        // Wallets screen list exception: refresh each wallet's own live quota from Pons API (4 at a time)
        val walletIds = _uiState.value.wallets.map { it.id }
        val gate = Semaphore(4)
        coroutineScope {
            if (activeId != null) launch { refreshWalletBalance(activeId) }
            launch { refreshEthUsdPrice() }
            walletIds.map { id -> async { gate.withPermit { refreshWalletQuota(id) } } }.awaitAll()
        }
        _uiState.update { it.copy(isRefreshingWallets = false) }
    }

    private suspend fun refreshWalletBalance(walletId: String) {
        val w = _uiState.value.wallets.firstOrNull { it.id == walletId } ?: return
        val s = _uiState.value.settings
        val res = rpcClient.getEthBalance(s.rpcEndpoints, s.activeRpcId, s.autoFallbackRpc, w.address)
        updateWallets { list ->
            list.map {
                if (it.id == walletId) {
                    res.fold(
                        onSuccess = { bal -> it.copy(ethBalance = bal, ethBalanceError = null) },
                        onFailure = { err -> it.copy(ethBalanceError = err.message ?: "RPC unavailable") }
                    )
                } else it
            }
        }
    }

    private suspend fun refreshWalletQuota(walletId: String) {
        val w = _uiState.value.wallets.firstOrNull { it.id == walletId } ?: return
        val apiKey = keyVault.getApiKey(walletId) ?: return
        when (val res = ponsApi.getAccountLimits(apiKey)) {
            is PonsApiResult.Ok -> {
                val lim = res.data
                updateWallets { list ->
                    list.map {
                        if (it.id == walletId) {
                            it.copy(
                                apiKeyStatus = ApiKeyStatus.LINKED,
                                quota = WalletQuota(
                                    isLoaded = true,
                                    errorReason = null,
                                    dailyLimit = lim.dailyLimit ?: it.quota.dailyLimit,
                                    walletLaunchesToday = lim.walletLaunchesToday,
                                    nextLaunchInSecs = lim.nextLaunchInSecs,
                                    budgetRemainingUsd = lim.budgetRemainingUsd,
                                    walletSpentTodayUsd = lim.walletSpentTodayUsd,
                                    budgetResetsInSecs = lim.budgetResetsInSecs
                                )
                            )
                        } else it
                    }
                }
            }
            is PonsApiResult.Err -> {
                val isAuthErr = res.error.code.equals("unauthorized", ignoreCase = true)
                updateWallets { list ->
                    list.map {
                        if (it.id == walletId) {
                            it.copy(
                                apiKeyStatus = if (isAuthErr) ApiKeyStatus.REFUSED else it.apiKeyStatus,
                                quota = it.quota.copy(
                                    isLoaded = false,
                                    errorReason = res.error.userMessage
                                )
                            )
                        } else it
                    }
                }
            }
        }
    }

    // Add / Manage wallets
    fun addImportedWallet(
        nickname: String,
        address: String,
        importType: WalletImportType,
        wordCount: Int,
        maskedPreview: String,
        rawSecret: String,
        avatarEmoji: String,
        avatarColorHex: Long,
        optionalApiKey: String
    ): Boolean {
        val checksumAddress = runCatching { EvmCrypto.toChecksumAddress(address) }.getOrElse {
            emitMessage("Invalid wallet address")
            return false
        }
        val existing = _uiState.value.wallets.firstOrNull {
            it.address.equals(checksumAddress, ignoreCase = true)
        }
        if (existing != null) {
            emitMessage("This wallet is already added as \"${existing.nickname}\".")
            return false
        }

        val cleanSecret = rawSecret.trim()
        val derivedPkHex = try {
            if (importType == WalletImportType.SEED) {
                val words = cleanSecret.split(Regex("\\s+")).filter { it.isNotBlank() }
                if (!Bip39Helper.isValidPhrase(words)) {
                    emitMessage("Invalid BIP-39 seed phrase")
                    return false
                }
                EvmCrypto.deriveEthPrivateKeyHexFromMnemonic(words)
            } else {
                val pk = cleanSecret.removePrefix("0x").removePrefix("0X")
                if (pk.length != 64 || !pk.all { it in "0123456789abcdefABCDEF" }) {
                    emitMessage("Private key must be 64 hex characters")
                    return false
                }
                pk.lowercase(Locale.US)
            }
        } catch (e: Exception) {
            emitMessage("Could not derive key: ${e.message}")
            return false
        }

        val walletId = "wal_${UUID.randomUUID().toString().take(8)}"
        keyVault.storePrivateKey(walletId, derivedPkHex)
        if (importType == WalletImportType.SEED) {
            keyVault.storeSeedPhrase(walletId, cleanSecret)
        }

        val trimmedKey = optionalApiKey.trim()
        val cleanNick = nickname.trim().ifBlank { "Wallet ${_uiState.value.wallets.size + 1}" }
        val newWallet = WalletAccount(
            id = walletId,
            nickname = cleanNick,
            address = checksumAddress,
            importType = importType,
            derivationPath = WalletAccount.STANDARD_ETH_PATH,
            wordCount = wordCount,
            avatarEmoji = avatarEmoji,
            avatarColorHex = avatarColorHex,
            maskedSecretPreview = maskedPreview,
            apiKeyStatus = ApiKeyStatus.NONE,
            apiKeyHint = if (trimmedKey.isNotEmpty()) "••••${trimmedKey.takeLast(4)}" else ""
        )

        _uiState.update { state ->
            val updated = state.wallets + newWallet
            val nextActive = state.activeWalletId ?: newWallet.id
            store.saveWallets(updated, nextActive)
            state.copy(
                wallets = updated,
                activeWalletId = nextActive,
                showAddWalletSheet = false
            )
        }

        if (trimmedKey.isNotEmpty()) {
            linkApiKeyToWallet(walletId, trimmedKey)
        }
        viewModelScope.launch { refreshWalletBalance(walletId) }
        emitMessage("Added $cleanNick")
        return true
    }

    fun renameWallet(walletId: String, newNickname: String) {
        val clean = newNickname.trim().ifBlank { return }
        updateWallets { list -> list.map { if (it.id == walletId) it.copy(nickname = clean) else it } }
        emitMessage("Renamed to $clean")
    }

    fun updateWalletAvatar(walletId: String, emoji: String, colorHex: Long) {
        updateWallets { list ->
            list.map { if (it.id == walletId) it.copy(avatarEmoji = emoji, avatarColorHex = colorHex) else it }
        }
    }

    /** Validates the Pons API key against GET /v1/account/limits and stores it encrypted in KeyVault. */
    fun linkApiKeyToWallet(walletId: String, rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.length < 6) {
            emitMessage("Enter a valid Pons API key")
            return
        }
        val hint = "••••${cleaned.takeLast(4)}"
        viewModelScope.launch {
            emitMessage("Checking API key with Pons…")
            when (val res = ponsApi.getAccountLimits(cleaned)) {
                is PonsApiResult.Ok -> {
                    keyVault.storeApiKey(walletId, cleaned)
                    val lim = res.data
                    updateWallets { list ->
                        list.map {
                            if (it.id == walletId) {
                                it.copy(
                                    apiKeyStatus = ApiKeyStatus.LINKED,
                                    apiKeyHint = hint,
                                    quota = WalletQuota(
                                        isLoaded = true,
                                        errorReason = null,
                                        dailyLimit = lim.dailyLimit ?: 20,
                                        walletLaunchesToday = lim.walletLaunchesToday,
                                        nextLaunchInSecs = lim.nextLaunchInSecs,
                                        budgetRemainingUsd = lim.budgetRemainingUsd,
                                        walletSpentTodayUsd = lim.walletSpentTodayUsd,
                                        budgetResetsInSecs = lim.budgetResetsInSecs
                                    )
                                )
                            } else it
                        }
                    }
                    _uiState.update { it.copy(linkKeyForWalletId = null) }
                    val wName = _uiState.value.walletById(walletId)?.nickname ?: "Wallet"
                    emitMessage("API key linked to $wName")
                    refreshHome()
                }
                is PonsApiResult.Err -> {
                    val isRefused = res.error.code.equals("unauthorized", ignoreCase = true)
                    if (isRefused) keyVault.deleteApiKey(walletId)
                    updateWallets { list ->
                        list.map {
                            if (it.id == walletId) {
                                it.copy(
                                    apiKeyStatus = if (isRefused) ApiKeyStatus.REFUSED else it.apiKeyStatus,
                                    apiKeyHint = hint,
                                    quota = WalletQuota(isLoaded = false, errorReason = res.error.userMessage)
                                )
                            } else it
                        }
                    }
                    _uiState.update { it.copy(linkKeyForWalletId = null) }
                    emitMessage(res.error.userMessage)
                }
            }
        }
    }

    fun unlinkApiKey(walletId: String) {
        keyVault.deleteApiKey(walletId)
        updateWallets { list ->
            list.map {
                if (it.id == walletId) {
                    it.copy(apiKeyStatus = ApiKeyStatus.NONE, apiKeyHint = "", quota = WalletQuota())
                } else it
            }
        }
        emitMessage("API key unlinked")
    }

    fun revealWalletPrivateKey(walletId: String): String? = keyVault.getPrivateKey(walletId)
    fun revealWalletSeedPhrase(walletId: String): String? = keyVault.getSeedPhrase(walletId)
    fun revealWalletApiKey(walletId: String): String? = keyVault.getApiKey(walletId)

    fun moveWallet(fromIndex: Int, toIndex: Int) {
        updateWallets { list ->
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return@updateWallets list
            val mutable = list.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            mutable
        }
    }

    fun moveWalletById(walletId: String, delta: Int) {
        val list = _uiState.value.wallets
        val idx = list.indexOfFirst { it.id == walletId }
        if (idx == -1) return
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        moveWallet(idx, target)
    }

    fun removeWallet(walletId: String) {
        val target = _uiState.value.wallets.firstOrNull { it.id == walletId } ?: return
        val wasActive = _uiState.value.activeWalletId == walletId
        var nextActiveId: String? = null
        keyVault.deleteWalletKeys(walletId)
        _uiState.update { state ->
            val remaining = state.wallets.filterNot { it.id == walletId }
            val nextActive = if (state.activeWalletId == walletId) remaining.firstOrNull()?.id else state.activeWalletId
            nextActiveId = nextActive
            val nextDetail = if (state.selectedWalletDetailId == walletId) null else state.selectedWalletDetailId
            val nextTokens = if (wasActive) emptyList() else state.tokens.filterNot { it.walletId == walletId }
            store.saveWallets(remaining, nextActive)
            state.copy(
                wallets = remaining,
                tokens = nextTokens,
                selectedTokenId = if (wasActive) null else state.selectedTokenId,
                claimableAssetsByWallet = if (wasActive) emptyMap() else state.claimableAssetsByWallet - walletId,
                claimableErrorsByWallet = if (wasActive) emptyMap() else state.claimableErrorsByWallet - walletId,
                feeRecipientSupportByToken = if (wasActive) emptyMap() else state.feeRecipientSupportByToken,
                activeWalletId = nextActive,
                selectedWalletDetailId = nextDetail
            )
        }
        if (wasActive && nextActiveId != null) {
            reloadActiveWalletData(nextActiveId!!)
        }
        emitMessage("Removed ${target.nickname} and wiped its keys from this device")
    }

    private fun updateWallets(transform: (List<WalletAccount>) -> List<WalletAccount>) {
        _uiState.update { state ->
            val next = transform(state.wallets)
            store.saveWallets(next, state.activeWalletId)
            state.copy(wallets = next)
        }
    }

    // Home filters & real data refresh
    fun setHomeFilter(filter: HomeFilter) {
        _uiState.update { it.copy(homeFilter = filter) }
    }

    fun setHomeSearch(query: String) {
        _uiState.update { it.copy(homeSearchQuery = query) }
    }

    private var homeJob: Job? = null
    private var homeJobWalletId: String? = null

    fun refreshHome() {
        val wantedWallet = _uiState.value.activeWallet?.id
        // Coalesce: a refresh for the same wallet already in flight covers this call.
        if (homeJob?.isActive == true && homeJobWalletId == wantedWallet) return
        homeJob?.cancel()
        homeJobWalletId = wantedWallet
        homeJob = viewModelScope.launch {
            val active = _uiState.value.activeWallet
            _uiState.update {
                it.copy(
                    isRefreshingHome = true,
                    isHomeLoading = it.tokens.isEmpty() && active != null,
                    homeErrorMessage = null
                )
            }
            viewModelScope.launch { refreshPonsStatus() }
            if (active == null) {
                _uiState.update { it.copy(tokens = emptyList(), isRefreshingHome = false, isHomeLoading = false) }
                return@launch
            }
            val apiKey = keyVault.getApiKey(active.id)
            if (apiKey.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        tokens = emptyList(),
                        homeErrorMessage = null,
                        isRefreshingHome = false,
                        isHomeLoading = false
                    )
                }
                refreshWalletBalance(active.id)
                return@launch
            }

            val walletTokens = mutableListOf<LaunchedToken>()
            var lastError: String? = null
            val claimsByToken = _uiState.value.claimHistory
                .filter { it.walletId == active.id }
                .groupBy { it.tokenId }

            var cursor: String? = null
            var safetyPages = 0
            do {
                when (val res = ponsApi.listLaunches(apiKey, limit = 100, cursor = cursor)) {
                    is PonsApiResult.Ok -> {
                        res.data.items.forEach { dto ->
                            walletTokens.add(mapLaunchDtoToToken(dto, active.id, claimsByToken))
                        }
                        cursor = res.data.nextCursor
                    }
                    is PonsApiResult.Err -> {
                        lastError = res.error.userMessage
                        cursor = null
                    }
                }
                safetyPages++
            } while (!cursor.isNullOrBlank() && safetyPages < 5)

            // Guard against stale response if active wallet changed mid-flight
            if (_uiState.value.activeWallet?.id != active.id) return@launch

            if (walletTokens.isNotEmpty() || lastError == null) {
                _uiState.update {
                    it.copy(
                        tokens = walletTokens.sortedByDescending { tok -> tok.launchedAtMillis },
                        homeErrorMessage = lastError
                    )
                }
                // Tokens are on screen now; stop the spinner and fill in the rest in parallel.
                _uiState.update { it.copy(isRefreshingHome = false, isHomeLoading = false) }
                coroutineScope {
                    launch { refreshPricesForTokens(force = false) }
                    launch { refreshEscrowAndBuybackForTokens() }
                    launch { refreshWalletBalance(active.id) }
                    launch { refreshWalletQuota(active.id) }
                }
            } else {
                _uiState.update { it.copy(homeErrorMessage = lastError) }
                coroutineScope {
                    launch { refreshWalletBalance(active.id) }
                    launch { refreshWalletQuota(active.id) }
                }
            }
            _uiState.update { it.copy(isRefreshingHome = false, isHomeLoading = false) }
        }
    }

    fun refreshCreator() {
        viewModelScope.launch {
            val active = _uiState.value.activeWallet
            if (active == null) {
                _uiState.update {
                    it.copy(
                        isRefreshingCreator = false,
                        claimableAssetsByWallet = emptyMap(),
                        claimableErrorsByWallet = emptyMap(),
                        feeRecipientSupportByToken = emptyMap()
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(isRefreshingCreator = true) }
            coroutineScope {
                launch { refreshEthUsdPrice() }
                launch { refreshWalletBalance(active.id) }
                launch { refreshPricesForTokens(force = false) }
                launch { refreshHoldings() }
                launch {
                    ensureContractsResolved(force = false)
                    refreshEscrowAndBuybackForTokens()
                }
            }
            if (_uiState.value.activeWallet?.id == active.id) {
                val confirmedIds = _uiState.value.tokens
                    .filter {
                        it.walletId == active.id &&
                            it.status == LaunchStatus.CONFIRMED &&
                            PonsContractsConfig.isValidAddress(it.tokenAddress)
                    }
                    .map { it.id }
                confirmedIds.forEach { checkFeeRecipientSupport(it) }
            }
            _uiState.update { it.copy(isRefreshingCreator = false) }
        }
    }

    fun retryHomeError() {
        refreshHome()
    }

    private suspend fun refreshPricesForTokens(force: Boolean) {
        val state = _uiState.value
        val activeId = state.activeWallet?.id ?: return
        val addrs = state.tokens
            .filter { it.walletId == activeId }
            .mapNotNull { it.tokenAddress.takeIf { a -> PonsContractsConfig.isValidAddress(a) } }
        if (addrs.isEmpty()) return
        val marketMap = priceService.fetchTokenPrices(addrs, state.settings, forceRefresh = force)
        val ethPrice = state.ethUsdPrice
        _uiState.update { cur ->
            cur.copy(
                tokens = cur.tokens.map { tok ->
                    val market = marketMap[tok.tokenAddress.lowercase(Locale.US)]
                    val pairPrice = when {
                        tok.isEthPair -> ethPrice
                        tok.pairSymbol.uppercase(Locale.US) in setOf("USDG", "USDC", "USDT") -> 1.0
                        else -> marketMap[tok.pairTokenAddress.lowercase(Locale.US)]?.priceUsd
                    }
                    tok.copy(
                        marketData = market ?: tok.marketData,
                        logoUrl = tok.logoUrl ?: market?.imageUrl,
                        pairUsdPrice = pairPrice ?: tok.pairUsdPrice
                    )
                }
            )
        }
    }

    fun loadTokenOhlcv(tokenId: String, range: PriceRange) {
        val tok = _uiState.value.tokens.firstOrNull { it.id == tokenId } ?: return
        val poolAddr = tok.marketData?.topPoolAddress ?: tok.poolId
        if (!PonsContractsConfig.isValidAddress(poolAddr)) return
        viewModelScope.launch {
            val series = priceService.fetchPoolOhlcv(poolAddr, range)
            if (series.isEmpty()) return@launch
            _uiState.update { cur ->
                cur.copy(
                    tokens = cur.tokens.map { t ->
                        if (t.id == tokenId && t.marketData != null) {
                            val updatedMarket = when (range) {
                                PriceRange.H24 -> t.marketData.copy(series24h = series)
                                PriceRange.D7 -> t.marketData.copy(series7d = series)
                                PriceRange.D30 -> t.marketData.copy(series30d = series)
                            }
                            t.copy(marketData = updatedMarket)
                        } else t
                    }
                )
            }
        }
    }

    /**
     * Escrow, hook pending sweep and buyback vault reads for the ACTIVE wallet.
     * All reads go out as JSON-RPC batches (one HTTP round trip per stage) instead of
     * one request per value, which was the main cause of slow refreshes.
     */
    private suspend fun refreshEscrowAndBuybackForTokens() {
        val state = _uiState.value
        val active = state.activeWallet ?: run {
            _uiState.update { it.copy(claimableAssetsByWallet = emptyMap(), claimableErrorsByWallet = emptyMap()) }
            return
        }
        val contracts = ensureContractsResolved() ?: return
        val s = state.settings
        val ethPrice = state.ethUsdPrice
        val activeConfirmed = state.tokens.filter {
            it.walletId == active.id &&
                it.status == LaunchStatus.CONFIRMED &&
                PonsContractsConfig.isValidAddress(it.tokenAddress)
        }

        // ---- Stage 1: FeeEscrow balances (once per distinct asset) + missing hooks, one batch ----
        data class EscrowSlot(val symbol: String, val address: String, val decimals: Int, val kind: ClaimableAssetKind, val usd: Double?)
        val slots = mutableListOf(EscrowSlot("ETH", PairAssetsCatalog.ZERO_ADDRESS, 18, ClaimableAssetKind.NATIVE_ETH, ethPrice))
        val seen = mutableSetOf(PairAssetsCatalog.ZERO_ADDRESS.lowercase(Locale.US))
        for (tok in activeConfirmed) {
            if (tok.isEthPair || !PonsContractsConfig.isValidAddress(tok.pairTokenAddress)) continue
            if (!seen.add(tok.pairTokenAddress.lowercase(Locale.US))) continue
            val dec = PairAssetsCatalog.byAddress(tok.pairTokenAddress)?.decimals ?: 18
            slots += EscrowSlot(tok.pairSymbol, tok.pairTokenAddress, dec, ClaimableAssetKind.PAIR_TOKEN, tok.pairUsdPrice)
        }
        for (tok in activeConfirmed) {
            if (!tok.buybackEnabled) continue
            if (!seen.add(tok.tokenAddress.lowercase(Locale.US))) continue
            slots += EscrowSlot(tok.ticker, tok.tokenAddress, 18, ClaimableAssetKind.BUYBACK_TOKEN, tok.marketData?.priceUsd)
        }
        val needHook = activeConfirmed.filter { t -> t.hookAddress?.let { PonsContractsConfig.isValidAddress(it) } != true }

        val stage1Calls = slots.map { slot ->
            contracts.feeEscrow to if (slot.kind == ClaimableAssetKind.NATIVE_ETH) EvmCrypto.encodeBalanceOfCall(active.address)
            else EvmCrypto.encodeBalanceOfTokenCall(active.address, slot.address)
        } + needHook.map { PonsContractsConfig.FACTORY_PROXY to EvmCrypto.encodeAddressToAddressCall(PonsContractsConfig.FactoryAbi.HOOK_OF, it.tokenAddress) }

        val stage1 = rpcClient.ethCallBatch(s.rpcEndpoints, s.activeRpcId, s.autoFallbackRpc, stage1Calls)
        val r1 = stage1.getOrNull()
        val rows = mutableListOf<ClaimableAssetRow>()
        var walletError: String? = stage1.exceptionOrNull()?.let { it.message ?: "Escrow read failed" }
        if (r1 != null) {
            slots.forEachIndexed { i, slot ->
                val raw = r1[i]
                val wei = raw?.let { EvmCrypto.decodeSingleUint256(it) }
                if (wei == null) {
                    if (walletError == null) walletError = "Escrow ${slot.symbol} read failed"
                } else if (wei > BigInteger.ZERO) {
                    rows += ClaimableAssetRow(
                        walletId = active.id,
                        assetSymbol = slot.symbol,
                        tokenAddress = slot.address,
                        decimals = slot.decimals,
                        kind = slot.kind,
                        amountWei = wei.toString(),
                        amount = RobinhoodRpcClient.weiToUnits(wei, slot.decimals),
                        usdPrice = slot.usd
                    )
                }
            }
        }
        val hookByToken = HashMap<String, String>()
        activeConfirmed.forEach { t -> t.hookAddress?.takeIf { PonsContractsConfig.isValidAddress(it) }?.let { hookByToken[t.id] = it } }
        if (r1 != null) {
            needHook.forEachIndexed { i, t ->
                r1[slots.size + i]?.let { EvmCrypto.decodeSingleAddress(it) }
                    ?.takeIf { PonsContractsConfig.isValidAddress(it) }
                    ?.let { hookByToken[t.id] = it }
            }
        }

        if (_uiState.value.activeWallet?.id != active.id) return
        _uiState.update { cur ->
            cur.copy(
                claimableAssetsByWallet = mapOf(active.id to rows),
                claimableErrorsByWallet = walletError?.let { mapOf(active.id to it) } ?: emptyMap()
            )
        }

        // ---- Stage 2: hook pending sweep + buyback vault for every token, one batch ----
        val poolRegex = Regex("^[0-9a-fA-F]{64}$")
        val vaultFns = listOf(
            PonsContractsConfig.BuybackVaultAbi.TOTAL_LOCKED,
            PonsContractsConfig.BuybackVaultAbi.TOTAL_RELEASED,
            PonsContractsConfig.BuybackVaultAbi.VESTED_AMOUNT,
            PonsContractsConfig.BuybackVaultAbi.RELEASABLE
        )
        data class Plan(val tokenId: String, val sweepAt: Int?, val sweepReason: String?, val vaultAt: Int?)
        val calls = mutableListOf<Pair<String, String>>()
        val plans = activeConfirmed.map { tok ->
            val hook = hookByToken[tok.id]
            val validPool = tok.poolId.trim().removePrefix("0x").removePrefix("0X").matches(poolRegex)
            val currency = if (tok.isEthPair) PairAssetsCatalog.ZERO_ADDRESS else tok.pairTokenAddress
            var sweepAt: Int? = null
            val reason = when {
                hook == null -> "Hook unavailable"
                !validPool -> "Pool ID unavailable"
                else -> {
                    sweepAt = calls.size
                    calls += hook to EvmCrypto.encodePendingFeesCall(tok.poolId, currency)
                    calls += hook to EvmCrypto.encodePendingCreatorTaxCall(tok.poolId, currency)
                    null
                }
            }
            var vaultAt: Int? = null
            if (tok.buybackEnabled) {
                vaultAt = calls.size
                vaultFns.forEach { fn -> calls += contracts.buybackVault to EvmCrypto.encodeVaultReadCall(fn, tok.tokenAddress) }
            }
            Plan(tok.id, sweepAt, reason, vaultAt)
        }
        val stage2 = rpcClient.ethCallBatch(s.rpcEndpoints, s.activeRpcId, s.autoFallbackRpc, calls)
        val r2 = stage2.getOrNull()
        val batchError = stage2.exceptionOrNull()?.message

        if (_uiState.value.activeWallet?.id != active.id) return
        val planById = plans.associateBy { it.tokenId }
        _uiState.update { cur ->
            cur.copy(
                tokens = cur.tokens.map { t ->
                    val plan = planById[t.id] ?: return@map t
                    val pairDecimals = PairAssetsCatalog.byAddress(t.pairTokenAddress)?.decimals ?: 18
                    var next = t.copy(hookAddress = hookByToken[t.id] ?: t.hookAddress)
                    next = if (plan.sweepAt == null) {
                        next.copy(pendingFeesAsset = null, pendingCreatorTaxAsset = null, pendingSweepError = plan.sweepReason)
                    } else {
                        val fees = r2?.get(plan.sweepAt)?.let { EvmCrypto.decodeSingleUint256(it) }
                        val tax = r2?.get(plan.sweepAt + 1)?.let { EvmCrypto.decodeSingleUint256(it) }
                        if (fees != null && tax != null) {
                            next.copy(
                                pendingFeesAsset = RobinhoodRpcClient.weiToUnits(fees, pairDecimals),
                                pendingCreatorTaxAsset = RobinhoodRpcClient.weiToUnits(tax, pairDecimals),
                                pendingSweepError = null
                            )
                        } else {
                            next.copy(pendingFeesAsset = null, pendingCreatorTaxAsset = null, pendingSweepError = batchError ?: "Unavailable")
                        }
                    }
                    if (plan.vaultAt != null && r2 != null) {
                        val v = (0 until 4).map { k -> r2[plan.vaultAt + k]?.let { EvmCrypto.decodeSingleUint256(it) } }
                        if (v.all { it != null }) {
                            next = next.copy(
                                vestLocked = RobinhoodRpcClient.weiToUnits(v[0]!!, 18),
                                vestReleased = RobinhoodRpcClient.weiToUnits(v[1]!!, 18),
                                vestVested = RobinhoodRpcClient.weiToUnits(v[2]!!, 18),
                                vestReleasable = RobinhoodRpcClient.weiToUnits(v[3]!!, 18)
                            )
                        }
                    }
                    next
                }
            )
        }
    }

    private suspend fun refreshSingleTokenChainState(tokenId: String) {
        val tok = _uiState.value.tokens.firstOrNull { it.id == tokenId } ?: return
        if (!PonsContractsConfig.isValidAddress(tok.tokenAddress)) return
        val s = _uiState.value.settings
        val hookRes = rpcClient.readHookOf(s.rpcEndpoints, s.activeRpcId, s.autoFallbackRpc, tok.tokenAddress)
        hookRes.getOrNull()?.let { hookAddr ->
            _uiState.update { cur ->
                cur.copy(tokens = cur.tokens.map { if (it.id == tokenId) it.copy(hookAddress = hookAddr) else it })
            }
        }
        refreshEscrowAndBuybackForTokens()
    }

    /** Runtime eth_call check verifying whether transferCreatorFeeRecipient exists on the factory proxy. */
    fun checkFeeRecipientSupport(tokenId: String) {
        val active = _uiState.value.activeWallet ?: return
        val tok = _uiState.value.tokens.firstOrNull { it.id == tokenId } ?: return
        if (tok.walletId != active.id) return
        if (!PonsContractsConfig.isValidAddress(tok.tokenAddress)) return
        val fromAddr = tok.feeRecipient.ifBlank { active.address }
        if (!PonsContractsConfig.isValidAddress(fromAddr)) return
        _uiState.update {
            it.copy(feeRecipientSupportByToken = it.feeRecipientSupportByToken + (tokenId to FeeRecipientSupport.CHECKING))
        }
        viewModelScope.launch {
            val s = _uiState.value.settings
            val res = rpcClient.simulateTransferFeeRecipient(
                endpoints = s.rpcEndpoints,
                activeRpcId = s.activeRpcId,
                autoFallback = s.autoFallbackRpc,
                fromAddress = fromAddr,
                tokenAddress = tok.tokenAddress
            )
            val support = when (res.status) {
                FeeRecipientSimStatus.SUPPORTED -> FeeRecipientSupport.SUPPORTED
                FeeRecipientSimStatus.UNAVAILABLE -> FeeRecipientSupport.UNAVAILABLE
                FeeRecipientSimStatus.ERROR -> FeeRecipientSupport.ERROR
            }
            _uiState.update {
                it.copy(feeRecipientSupportByToken = it.feeRecipientSupportByToken + (tokenId to support))
            }
        }
    }

    private fun recordActivity(entry: WalletActivityRecord) {
        _uiState.update { state ->
            val next = listOf(entry) + state.walletActivity
            store.saveWalletActivity(next)
            state.copy(walletActivity = next)
        }
    }

    private fun updateActivityStatus(id: String, status: WalletTxStatus, errorMessage: String? = null) {
        _uiState.update { state ->
            val next = state.walletActivity.map {
                if (it.id == id) it.copy(status = status, errorMessage = errorMessage) else it
            }
            store.saveWalletActivity(next)
            state.copy(walletActivity = next)
        }
    }

    private fun recordClaim(claim: ClaimRecord) {
        _uiState.update { state ->
            val nextClaims = listOf(claim) + state.claimHistory
            store.saveClaimHistory(nextClaims)
            val nextTokens = state.tokens.map { tok ->
                if (tok.id == claim.tokenId) {
                    tok.copy(
                        claimedAsset = tok.claimedAsset + claim.amountAsset,
                        claimHistory = listOf(claim) + tok.claimHistory
                    )
                } else tok
            }
            state.copy(claimHistory = nextClaims, tokens = nextTokens)
        }
    }

    private fun pollTxReceipt(
        activityId: String,
        txHash: String,
        label: String,
        onConfirmed: suspend () -> Unit = {}
    ) {
        viewModelScope.launch {
            val pollMs = (_uiState.value.settings.pollIntervalSeconds.coerceAtLeast(2) * 1000L)
            repeat(30) {
                delay(pollMs)
                val s = _uiState.value.settings
                val receipt = rpcClient.getTransactionReceipt(s.rpcEndpoints, s.activeRpcId, s.autoFallbackRpc, txHash)
                if (receipt != null) {
                    if (receipt.confirmed) {
                        updateActivityStatus(activityId, WalletTxStatus.CONFIRMED)
                        emitMessage("$label confirmed (block #${receipt.blockNumber ?: "?"})")
                        onConfirmed()
                    } else if (receipt.failed) {
                        updateActivityStatus(activityId, WalletTxStatus.FAILED, "Reverted on-chain")
                        emitMessage("$label reverted on-chain")
                    }
                    return@launch
                }
            }
        }
    }

    private fun nowTimeLabel(): String =
        SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date())

    // Creator Claims & Controls (Real On-Chain, strictly active wallet only, 1 tx per deduplicated escrow asset row)
    fun claimEscrowAsset(row: ClaimableAssetRow) {
        if (row.amount <= 0.0) {
            emitMessage("Nothing to claim for ${row.assetSymbol}")
            return
        }
        val active = _uiState.value.activeWallet ?: run {
            emitMessage("Add a wallet first")
            return
        }
        if (row.walletId != active.id) {
            emitMessage("Switch to that wallet to claim its fees.")
            return
        }
        val pkHex = keyVault.getPrivateKey(active.id) ?: run {
            emitMessage("Wallet private key unavailable on device.")
            return
        }
        viewModelScope.launch {
            val contracts = ensureContractsResolved() ?: run {
                emitMessage("Could not resolve Pons FeeEscrow from factory.")
                return@launch
            }
            sendSingleEscrowClaim(contracts.feeEscrow, active, pkHex, row)
        }
    }

    fun claimAllFees() {
        val state = _uiState.value
        val active = state.activeWallet ?: run {
            emitMessage("Add a wallet first")
            return
        }
        val rowsToClaim = state.claimableAssetsByWallet[active.id]
            .orEmpty()
            .filter { it.walletId == active.id && it.amount > 0.0 }
        if (rowsToClaim.isEmpty()) {
            emitMessage("Nothing claimable right now")
            return
        }
        val pkHex = keyVault.getPrivateKey(active.id) ?: run {
            emitMessage("Private key unavailable for ${active.nickname}")
            return
        }
        viewModelScope.launch {
            val contracts = ensureContractsResolved() ?: run {
                emitMessage("Could not resolve Pons FeeEscrow from factory.")
                return@launch
            }
            for (row in rowsToClaim) {
                if (_uiState.value.activeWallet?.id != active.id) break
                sendSingleEscrowClaim(contracts.feeEscrow, active, pkHex, row)
            }
        }
    }

    private suspend fun sendSingleEscrowClaim(
        feeEscrowAddress: String,
        wallet: WalletAccount,
        pkHex: String,
        row: ClaimableAssetRow
    ) {
        val s = _uiState.value.settings
        val callData = if (row.isNativeEth) {
            EvmCrypto.encodeClaimEthCall()
        } else {
            EvmCrypto.encodeClaimTokenCall(row.tokenAddress)
        }
        val amountLabel = formatAsset(row.amount, row.assetSymbol)
        when (val res = rpcClient.sendSignedTransaction(
            endpoints = s.rpcEndpoints,
            activeRpcId = s.activeRpcId,
            autoFallback = s.autoFallbackRpc,
            privateKeyHex = pkHex,
            fromAddress = wallet.address,
            toAddress = feeEscrowAddress,
            dataHex = callData
        )) {
            is TxBroadcastResult.Success -> {
                val activityId = "tx_${UUID.randomUUID().toString().take(8)}"
                recordActivity(
                    WalletActivityRecord(
                        id = activityId,
                        walletId = wallet.id,
                        action = "Claim ${row.assetSymbol}",
                        tokenTicker = row.assetSymbol,
                        amountLabel = amountLabel,
                        status = WalletTxStatus.PENDING,
                        timeLabel = nowTimeLabel(),
                        txHash = res.txHash
                    )
                )
                emitMessage("Claim sent for ${row.assetSymbol} (${res.txHash.take(10)}…)")
                val matchedTokenId = if (row.kind == ClaimableAssetKind.BUYBACK_TOKEN) {
                    _uiState.value.tokens.firstOrNull {
                        it.tokenAddress.equals(row.tokenAddress, ignoreCase = true)
                    }?.id.orEmpty()
                } else ""
                pollTxReceipt(activityId, res.txHash, "Claim ${row.assetSymbol}") {
                    recordClaim(
                        ClaimRecord(
                            id = "clm_${UUID.randomUUID().toString().take(8)}",
                            tokenId = matchedTokenId,
                            walletId = wallet.id,
                            timestampMillis = System.currentTimeMillis(),
                            dateLabel = nowTimeLabel(),
                            amountAsset = row.amount,
                            assetSymbol = row.assetSymbol,
                            amountUsd = row.usdValue,
                            txHash = res.txHash
                        )
                    )
                    refreshEscrowAndBuybackForTokens()
                    refreshWalletBalance(wallet.id)
                }
            }
            is TxBroadcastResult.Error -> {
                recordActivity(
                    WalletActivityRecord(
                        id = "tx_${UUID.randomUUID().toString().take(8)}",
                        walletId = wallet.id,
                        action = "Claim ${row.assetSymbol}",
                        tokenTicker = row.assetSymbol,
                        amountLabel = amountLabel,
                        status = WalletTxStatus.FAILED,
                        timeLabel = nowTimeLabel(),
                        txHash = "",
                        errorMessage = res.message
                    )
                )
                emitMessage(res.message)
            }
        }
    }

    /** Calls buybackVault.release(token) to move vested tokens into escrow for claiming. */
    fun releaseVestedBuyback(tokenId: String) {
        val active = _uiState.value.activeWallet ?: return
        val tok = _uiState.value.tokens.firstOrNull { it.id == tokenId } ?: return
        if (tok.walletId != active.id) {
            emitMessage("Switch to the token's wallet to release vest.")
            return
        }
        val wallet = active
        val pkHex = keyVault.getPrivateKey(active.id) ?: run {
            emitMessage("Wallet private key unavailable on device.")
            return
        }
        viewModelScope.launch {
            val contracts = ensureContractsResolved() ?: run {
                emitMessage("Could not resolve BuybackVault from factory.")
                return@launch
            }
            val s = _uiState.value.settings
            val callData = EvmCrypto.encodeBuybackReleaseCall(tok.tokenAddress)
            when (val res = rpcClient.sendSignedTransaction(
                s.rpcEndpoints, s.activeRpcId, s.autoFallbackRpc, pkHex, wallet.address, contracts.buybackVault, callData
            )) {
                is TxBroadcastResult.Success -> {
                    val activityId = "tx_${UUID.randomUUID().toString().take(8)}"
                    recordActivity(
                        WalletActivityRecord(
                            id = activityId,
                            walletId = wallet.id,
                            action = "Release vest",
                            tokenTicker = tok.ticker,
                            amountLabel = tok.vestReleasable?.let { formatAsset(it, tok.ticker) } ?: "Vest",
                            status = WalletTxStatus.PENDING,
                            timeLabel = nowTimeLabel(),
                            txHash = res.txHash
                        )
                    )
                    emitMessage("Buyback release sent (${res.txHash.take(10)}…)")
                    pollTxReceipt(activityId, res.txHash, "Release ${tok.ticker}") {
                        refreshEscrowAndBuybackForTokens()
                    }
                }
                is TxBroadcastResult.Error -> emitMessage(res.message)
            }
        }
    }

    /** Disabled per verified Pons V3 ABI — no buyback toggle setter published. */
    fun toggleBuyback(@Suppress("UNUSED_PARAMETER") tokenId: String) {
        emitMessage("Not available yet — Pons has not published a buyback toggle setter.")
    }

    /**
     * Only enabled when runtime eth_call simulation confirms transferCreatorFeeRecipient
     * on FACTORY_PROXY (0x134216dE473810945cD63d6c874e7a5c42E64ced).
     */
    fun updateFeeRecipient(tokenId: String, newAddress: String) {
        if (_uiState.value.feeRecipientSupportByToken[tokenId] != FeeRecipientSupport.SUPPORTED) {
            emitMessage("Not available yet — fee recipient transfer is not confirmed on-chain.")
            return
        }
        val cleaned = newAddress.trim()
        if (!PonsContractsConfig.isValidAddress(cleaned)) {
            emitMessage("Enter a valid 42-character 0x address")
            return
        }
        val active = _uiState.value.activeWallet ?: return
        val tok = _uiState.value.tokens.firstOrNull { it.id == tokenId } ?: return
        if (tok.walletId != active.id) {
            emitMessage("Switch to the token's wallet to change its recipient.")
            return
        }
        val wallet = active
        val pkHex = keyVault.getPrivateKey(active.id) ?: run {
            emitMessage("Wallet private key unavailable on device.")
            return
        }
        val callData = EvmCrypto.encodeTransferFeeRecipientCall(tok.tokenAddress, cleaned)
        viewModelScope.launch {
            val s = _uiState.value.settings
            when (val res = rpcClient.sendSignedTransaction(
                s.rpcEndpoints,
                s.activeRpcId,
                s.autoFallbackRpc,
                pkHex,
                wallet.address,
                PonsContractsConfig.FACTORY_PROXY,
                callData
            )) {
                is TxBroadcastResult.Success -> {
                    val activityId = "tx_${UUID.randomUUID().toString().take(8)}"
                    recordActivity(
                        WalletActivityRecord(
                            id = activityId,
                            walletId = wallet.id,
                            action = "Change recipient",
                            tokenTicker = tok.ticker,
                            amountLabel = "${cleaned.take(6)}…${cleaned.takeLast(4)}",
                            status = WalletTxStatus.PENDING,
                            timeLabel = nowTimeLabel(),
                            txHash = res.txHash
                        )
                    )
                    emitMessage("Fee recipient update sent (${res.txHash.take(10)}…)")
                    pollTxReceipt(activityId, res.txHash, "Recipient ${tok.ticker}") {
                        val checksum = runCatching { EvmCrypto.toChecksumAddress(cleaned) }.getOrDefault(cleaned)
                        _uiState.update { cur ->
                            cur.copy(tokens = cur.tokens.map { if (it.id == tokenId) it.copy(feeRecipient = checksum) else it })
                        }
                    }
                }
                is TxBroadcastResult.Error -> emitMessage(res.message)
            }
        }
    }

    fun setEarningsPeriod(period: EarningsPeriod) {
        _uiState.update { it.copy(earningsPeriod = period) }
    }

    fun relaunchFromToken(token: LaunchedToken) {
        val nextDraft = LaunchDraft(
            name = token.name,
            ticker = if (token.status == LaunchStatus.FAILED) "${token.ticker}2".take(10) else token.ticker,
            logoUri = token.logoUri,
            logoFileName = null,
            pairSymbol = token.pairSymbol,
            pairTokenAddress = token.pairTokenAddress,
            creatorTaxPercent = token.creatorTaxPercent,
            buybackEnabled = token.buybackEnabled,
            idempotencyKey = UUID.randomUUID().toString(),
            socials = token.socials
        )
        store.saveDraft(nextDraft)
        _uiState.update {
            it.copy(
                draft = nextDraft,
                selectedTab = AppTab.LAUNCHPAD,
                selectedTokenId = null,
                previewResult = null
            )
        }
        emitMessage("Loaded ${token.ticker} into Launchpad")
    }

    // Launchpad draft mutations
    fun updateDraftName(raw: String) {
        val normalized = raw
            .replace(Regex("[^A-Za-z0-9 ]"), "")
            .replace(Regex("\\s{2,}"), " ")
            .take(32)
        updateDraft { it.copy(name = normalized) }
    }

    fun updateDraftTicker(raw: String) {
        val normalized = raw
            .uppercase(Locale.US)
            .replace(Regex("[^A-Z0-9]"), "")
            .take(10)
        updateDraft { it.copy(ticker = normalized) }
    }

    fun updateDraftLogo(uri: String?, fileName: String?, error: String? = null) {
        updateDraft { it.copy(logoUri = uri, logoFileName = fileName, logoError = error) }
    }

    fun updateDraftPair(symbol: String) {
        val asset = PairAssetsCatalog.bySymbol(symbol)
        val addr = asset?.address ?: PairAssetsCatalog.ZERO_ADDRESS
        store.saveLastPair(symbol)
        updateDraft { it.copy(pairSymbol = symbol, pairTokenAddress = addr) }
    }

    fun toggleFavoritePair(symbol: String) {
        _uiState.update { state ->
            val updated = if (symbol in state.favoritePairs) state.favoritePairs - symbol else state.favoritePairs + symbol
            store.saveFavorites(updated)
            state.copy(favoritePairs = updated)
        }
    }

    fun updateDraftTax(taxPercent: Double) {
        val clamped = (taxPercent.coerceIn(0.0, 10.0) * 100.0).toInt() / 100.0
        updateDraft { it.copy(creatorTaxPercent = clamped) }
    }

    fun updateDraftBuyback(enabled: Boolean) {
        updateDraft { it.copy(buybackEnabled = enabled) }
    }

    fun updateDraftSocials(transform: (SocialLinks) -> SocialLinks) {
        updateDraft { it.copy(socials = transform(it.socials)) }
    }

    private fun updateDraft(transform: (LaunchDraft) -> LaunchDraft) {
        _uiState.update { state ->
            val next = transform(state.draft)
            store.saveDraft(next)
            state.copy(draft = next, previewResult = null)
        }
    }

    fun clearDraft() {
        val fresh = LaunchDraft(idempotencyKey = UUID.randomUUID().toString())
        store.saveDraft(fresh)
        _uiState.update { it.copy(draft = fresh, previewResult = null) }
        emitMessage("Draft cleared")
    }

    fun setAutoRelaunchOnExpired(enabled: Boolean) {
        updateSettings { it.copy(autoRelaunchOnExpired = enabled) }
    }

    fun saveCurrentAsTemplate(title: String) {
        val d = _uiState.value.draft
        val cleanTitle = title.trim().ifBlank { "${d.pairSymbol} ${String.format(Locale.US, "%.2f", d.creatorTaxPercent)}%" }
        val tpl = LaunchTemplate(
            id = "tpl_${UUID.randomUUID().toString().take(6)}",
            title = cleanTitle,
            pairSymbol = d.pairSymbol,
            pairTokenAddress = d.pairTokenAddress,
            creatorTaxPercent = d.creatorTaxPercent,
            buybackEnabled = d.buybackEnabled,
            socials = d.socials
        )
        _uiState.update { state ->
            val next = listOf(tpl) + state.templates
            store.saveTemplates(next)
            state.copy(templates = next)
        }
        emitMessage("Saved template \"$cleanTitle\"")
    }

    fun applyTemplate(template: LaunchTemplate) {
        updateDraft {
            it.copy(
                pairSymbol = template.pairSymbol,
                pairTokenAddress = template.pairTokenAddress,
                creatorTaxPercent = template.creatorTaxPercent,
                buybackEnabled = template.buybackEnabled,
                socials = template.socials
            )
        }
        emitMessage("Applied \"${template.title}\"")
    }

    // Real image validation & base64 encoding
    private suspend fun encodeDraftImage(uriString: String?): Pair<String?, String?> = withContext(Dispatchers.IO) {
        if (uriString.isNullOrBlank()) return@withContext "" to null
        try {
            val uri = Uri.parse(uriString)
            val mime = appContext.contentResolver.getType(uri)?.lowercase(Locale.US).orEmpty()
            val allowed = mime in setOf("image/png", "image/jpeg", "image/jpg", "image/webp")
            if (mime.isNotBlank() && !allowed) {
                return@withContext null to "Unsupported image format. Use PNG, JPEG, or WebP."
            }
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(chunk)
                    if (read == -1) break
                    total += read
                    if (total > PonsApiClient.MAX_IMAGE_BYTES) {
                        return@withContext null to "Image exceeds 5 MB maximum."
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            } ?: return@withContext null to "Could not read selected image."

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth > PonsApiClient.MAX_IMAGE_DIMENSION || bounds.outHeight > PonsApiClient.MAX_IMAGE_DIMENSION) {
                return@withContext null to "Image dimensions exceed 4096×4096 px."
            }
            Base64.encodeToString(bytes, Base64.NO_WRAP) to null
        } catch (e: Exception) {
            null to "Failed to load image: ${e.message?.take(60) ?: "error"}"
        }
    }

    // Real POST /v1/launches/preview
    fun runPreviewSimulation() {
        val state = _uiState.value
        val d = state.draft
        val launchWallet = state.activeWallet
        if (launchWallet == null) {
            emitMessage("Add a wallet first")
            return
        }
        val apiKey = keyVault.getApiKey(launchWallet.id)
        if (apiKey.isNullOrBlank()) {
            _uiState.update {
                it.copy(previewResult = PreviewCheckResult(false, "Link a Pons API key to ${launchWallet.nickname} first.", "wallet"))
            }
            return
        }
        val validationErr = validateDraftFields(d)
        if (validationErr != null) {
            _uiState.update { it.copy(previewResult = PreviewCheckResult(false, validationErr)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isPreviewLoading = true, previewResult = null) }
            val (imgB64, imgErr) = encodeDraftImage(d.logoUri)
            if (imgErr != null) {
                _uiState.update { it.copy(isPreviewLoading = false, previewResult = PreviewCheckResult(false, imgErr, "logo")) }
                return@launch
            }
            val req = PonsLaunchSubmitRequest(
                name = d.name.trim(),
                symbol = d.ticker.trim().uppercase(Locale.US),
                imageBase64 = imgB64.orEmpty(),
                pairToken = resolvePairTokenParam(d),
                creatorTaxBps = (d.creatorTaxPercent * 100).toInt(),
                buybackEnabled = d.buybackEnabled,
                socials = d.socials
            )
            when (val res = ponsApi.previewLaunch(apiKey, req)) {
                is PonsApiResult.Ok -> {
                    _uiState.update {
                        it.copy(isPreviewLoading = false, previewResult = PreviewCheckResult(true, res.data))
                    }
                }
                is PonsApiResult.Err -> {
                    _uiState.update {
                        it.copy(isPreviewLoading = false, previewResult = PreviewCheckResult(false, res.error.userMessage))
                    }
                }
            }
        }
    }

    // Real POST /v1/launches + GET /v1/launches/{id} polling
    fun launchTokenNow() {
        val state = _uiState.value
        val d = state.draft
        val launchWallet = state.activeWallet ?: run {
            emitMessage("Add a wallet first")
            return
        }
        val apiKey = keyVault.getApiKey(launchWallet.id)
        if (apiKey.isNullOrBlank()) {
            openLinkKeySheet(launchWallet.id)
            emitMessage("Link a Pons API key to ${launchWallet.nickname} first")
            return
        }
        val validationErr = validateDraftFields(d)
        if (validationErr != null) {
            emitMessage(validationErr)
            return
        }
        if (launchWallet.quota.nextLaunchInSecs > 0) {
            emitMessage("Cooldown: wait ${launchWallet.quota.nextLaunchInSecs}s")
            return
        }

        val initialSteps = listOf(
            LaunchStep("queued", "Queued", "Submitting to Pons Launch API…", LaunchStepStatus.ACTIVE),
            LaunchStep("submitted", "Submitted", "Waiting for Robinhood Chain broadcast", LaunchStepStatus.PENDING),
            LaunchStep("confirmed", "Confirmed", "Waiting for on-chain confirmation", LaunchStepStatus.PENDING)
        )
        _uiState.update {
            it.copy(
                launchProgress = LaunchProgressState(
                    isVisible = true,
                    isFinished = false,
                    isError = false,
                    walletId = launchWallet.id,
                    walletNickname = launchWallet.nickname,
                    tokenName = d.name.trim(),
                    ticker = d.ticker.trim().uppercase(Locale.US),
                    pairSymbol = d.pairSymbol,
                    steps = initialSteps
                )
            )
        }

        viewModelScope.launch {
            val (imgB64, imgErr) = encodeDraftImage(d.logoUri)
            if (imgErr != null) {
                failLaunchProgress("queued", imgErr)
                return@launch
            }
            val req = PonsLaunchSubmitRequest(
                name = d.name.trim(),
                symbol = d.ticker.trim().uppercase(Locale.US),
                imageBase64 = imgB64.orEmpty(),
                pairToken = resolvePairTokenParam(d),
                creatorTaxBps = (d.creatorTaxPercent * 100).toInt(),
                buybackEnabled = d.buybackEnabled,
                socials = d.socials
            )
            executeLaunchWithOptionalRelaunch(
                apiKey = apiKey,
                idempotencyKey = d.idempotencyKey,
                req = req,
                wallet = launchWallet,
                allowAutoRelaunch = state.settings.autoRelaunchOnExpired
            )
        }
    }

    private suspend fun executeLaunchWithOptionalRelaunch(
        apiKey: String,
        idempotencyKey: String,
        req: PonsLaunchSubmitRequest,
        wallet: WalletAccount,
        allowAutoRelaunch: Boolean
    ) {
        when (val acceptedRes = ponsApi.submitLaunch(apiKey, idempotencyKey, req)) {
            is PonsApiResult.Err -> {
                val code = acceptedRes.error.code.lowercase(Locale.US)
                if (allowAutoRelaunch && (code == "gas_too_high" || code == "expired")) {
                    updateStep("queued", LaunchStepStatus.ACTIVE, "Retrying once after $code…")
                    executeLaunchWithOptionalRelaunch(apiKey, idempotencyKey, req, wallet, allowAutoRelaunch = false)
                    return
                }
                failLaunchProgress("queued", acceptedRes.error.userMessage)
            }
            is PonsApiResult.Ok -> {
                val acc = acceptedRes.data
                updateStep("queued", LaunchStepStatus.ACTIVE, "Accepted · polling status…")
                var pollMs = acc.pollAfterMs
                repeat(120) {
                    delay(pollMs)
                    when (val poll = ponsApi.getLaunch(apiKey, acc.id)) {
                        is PonsApiResult.Err -> {
                            updateStep("queued", LaunchStepStatus.ACTIVE, poll.error.userMessage)
                        }
                        is PonsApiResult.Ok -> {
                            val detail = poll.data
                            pollMs = detail.pollAfterMs
                            when (detail.status.lowercase(Locale.US)) {
                                "queued" -> {
                                    val sub = if (detail.heldForGas) "Held for gas (above sponsor cap)" else "Queued on Pons"
                                    updateStep("queued", LaunchStepStatus.ACTIVE, sub)
                                }
                                "submitted" -> {
                                    updateStep("queued", LaunchStepStatus.COMPLETED, "Processed by sponsor queue")
                                    updateStep("submitted", LaunchStepStatus.ACTIVE, detail.txHash?.let { "Tx: ${it.take(12)}…" } ?: "Submitted")
                                }
                                "confirmed" -> {
                                    updateStep("queued", LaunchStepStatus.COMPLETED, "Processed by sponsor queue")
                                    updateStep("submitted", LaunchStepStatus.COMPLETED, detail.block?.let { "Included in block #$it" } ?: "Included on-chain")
                                    updateStep("confirmed", LaunchStepStatus.COMPLETED, "Token live on Pons")
                                    val newToken = mapLaunchDtoToToken(detail, wallet.id, _uiState.value.claimHistory.groupBy { it.tokenId })
                                    _uiState.update { cur ->
                                        cur.copy(
                                            tokens = listOf(newToken) + cur.tokens.filterNot { it.id == newToken.id },
                                            launchProgress = cur.launchProgress.copy(
                                                isFinished = true,
                                                resultTokenId = newToken.id,
                                                resultTokenAddress = newToken.tokenAddress,
                                                resultPoolId = newToken.poolId,
                                                resultTxHash = newToken.txHash
                                            )
                                        )
                                    }
                                    refreshWalletQuota(wallet.id)
                                    refreshPricesForTokens(force = false)
                                    return
                                }
                                "failed", "expired" -> {
                                    val code = detail.errorCode ?: detail.status
                                    val msg = PonsApiClient.mapErrorCode(code, detail.errorMessage.orEmpty(), null)
                                    if (allowAutoRelaunch && (code == "gas_too_high" || code == "expired" || detail.status == "expired")) {
                                        updateStep("queued", LaunchStepStatus.ACTIVE, "Auto-relaunching once with same idempotency key…")
                                        executeLaunchWithOptionalRelaunch(apiKey, idempotencyKey, req, wallet, allowAutoRelaunch = false)
                                        return
                                    }
                                    failLaunchProgress("confirmed", msg)
                                    refreshWalletQuota(wallet.id)
                                    return
                                }
                            }
                        }
                    }
                }
                failLaunchProgress("confirmed", "Timed out waiting for launch status. Check Home to refresh.")
            }
        }
    }

    private fun failLaunchProgress(stepId: String, message: String) {
        updateStep(stepId, LaunchStepStatus.FAILED, message)
        _uiState.update {
            it.copy(
                launchProgress = it.launchProgress.copy(
                    isFinished = true,
                    isError = true,
                    errorMessage = message
                )
            )
        }
    }

    private fun validateDraftFields(d: LaunchDraft): String? {
        PonsApiClient.validateName(d.name)?.let { return it }
        PonsApiClient.validateSymbol(d.ticker)?.let { return it }
        PonsApiClient.validateTaxBps((d.creatorTaxPercent * 100).toInt())?.let { return it }
        if (pairAddressOrNull(d) == null) {
            return "No contract address for pair ${d.pairSymbol}. Refresh the pair list and pick it again."
        }
        return null
    }

    /**
     * The API takes "ETH" or a quote-asset address, nothing else. Never send a symbol,
     * a blank or the zero address: a blank silently launches on ETH.
     */
    private fun pairAddressOrNull(d: LaunchDraft): String? {
        if (d.pairSymbol.isBlank() || d.pairSymbol.equals("ETH", ignoreCase = true)) return "ETH"
        fun ok(a: String?) = a != null && PonsContractsConfig.isValidAddress(a) &&
            !a.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true)
        return d.pairTokenAddress.takeIf { ok(it) }
            ?: PairAssetsCatalog.bySymbol(d.pairSymbol)?.address?.takeIf { ok(it) }
    }

    // Validated in validateDraftFields before any preview or launch, so never falls back here.
    private fun resolvePairTokenParam(d: LaunchDraft): String = pairAddressOrNull(d) ?: "ETH"

    private fun mapLaunchDtoToToken(
        dto: PonsLaunchDetailResponse,
        walletId: String,
        claimsByToken: Map<String, List<ClaimRecord>>
    ): LaunchedToken {
        val status = when (dto.status.lowercase(Locale.US)) {
            "confirmed" -> LaunchStatus.CONFIRMED
            "submitted" -> LaunchStatus.SUBMITTED
            "failed" -> LaunchStatus.FAILED
            "expired" -> LaunchStatus.EXPIRED
            "queued" -> if (dto.heldForGas) LaunchStatus.HELD_FOR_GAS else LaunchStatus.QUEUED
            else -> LaunchStatus.QUEUED
        }
        val pairAsset = dto.pairToken?.let { PairAssetsCatalog.byAddress(it) }
            ?: dto.pairSymbol?.let { PairAssetsCatalog.bySymbol(it) }
        val pairSym = dto.pairSymbol ?: pairAsset?.symbol ?: "ETH"
        val pairAddr = dto.pairToken ?: pairAsset?.address ?: PairAssetsCatalog.ZERO_ADDRESS
        val createdMillis = parseIsoMillis(dto.createdAt) ?: System.currentTimeMillis()
        val dateLabel = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(createdMillis))
        val id = dto.id.ifBlank { dto.token ?: UUID.randomUUID().toString() }
        val tokenClaims = claimsByToken[id].orEmpty()
        val errMsg = dto.errorCode?.let { PonsApiClient.mapErrorCode(it, dto.errorMessage.orEmpty(), null) }
            ?: dto.errorMessage
        return LaunchedToken(
            id = id,
            walletId = walletId,
            name = dto.name.ifBlank { dto.symbol },
            ticker = dto.symbol.uppercase(Locale.US),
            pairSymbol = pairSym,
            pairTokenAddress = pairAddr,
            pairUsdPrice = null,
            logoUrl = dto.logo,
            status = status,
            heldForGas = dto.heldForGas,
            launchedAtMillis = createdMillis,
            launchedDateLabel = dateLabel,
            creatorTaxPercent = (dto.creatorTaxBps ?: 0) / 100.0,
            buybackEnabled = dto.buybackEnabled ?: false,
            tokenAddress = dto.token.orEmpty(),
            poolId = dto.poolId.orEmpty(),
            txHash = dto.txHash.orEmpty(),
            gasCostUsd = dto.gasCostUsd,
            launchBlock = dto.block,
            feeRecipient = _uiState.value.walletById(walletId)?.address.orEmpty(),
            claimedAsset = tokenClaims.sumOf { it.amountAsset },
            failureReason = errMsg,
            claimHistory = tokenClaims
        )
    }

    private fun parseIsoMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (p in patterns) {
            val res = runCatching {
                SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso)?.time
            }.getOrNull()
            if (res != null) return res
        }
        return null
    }

    private fun updateStep(id: String, status: LaunchStepStatus, subtitle: String) {
        _uiState.update { state ->
            val updated = state.launchProgress.steps.map { step ->
                if (step.id == id) step.copy(status = status, subtitle = subtitle) else step
            }
            state.copy(launchProgress = state.launchProgress.copy(steps = updated))
        }
    }

    fun dismissLaunchProgress(clearDraftForAnother: Boolean = false) {
        _uiState.update { it.copy(launchProgress = LaunchProgressState()) }
        if (clearDraftForAnother) clearDraft()
    }

    fun viewLaunchedTokenFromProgress() {
        val tokenId = _uiState.value.launchProgress.resultTokenId
        _uiState.update {
            it.copy(
                launchProgress = LaunchProgressState(),
                selectedTab = AppTab.HOME,
                selectedTokenId = tokenId,
                detailFocusEarnings = false
            )
        }
    }

    // Settings
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _uiState.update { state ->
            val next = transform(state.settings)
            store.saveSettings(next)
            state.copy(settings = next)
        }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }
    fun setDynamicColor(enabled: Boolean) = updateSettings { it.copy(dynamicColor = enabled) }
    fun setAccentPreset(preset: AccentPreset) = updateSettings { it.copy(accentPreset = preset) }
    fun setListDensity(density: ListDensity) = updateSettings { it.copy(listDensity = density) }

    // Real RPC management (checks eth_chainId == 0x1237 and real timed eth_blockNumber)
    fun addAlchemyRpc(apiKey: String) {
        val cleaned = apiKey.trim()
        if (cleaned.length < 6) {
            emitMessage("Enter a valid Alchemy API key")
            return
        }
        val url = "${AppSettings.ALCHEMY_RPC_PREFIX}$cleaned"
        val masked = "••••${cleaned.takeLast(4)}"
        viewModelScope.launch {
            emitMessage("Testing Alchemy endpoint…")
            val test = rpcClient.testEndpoint(url)
            if (!test.ok) {
                emitMessage(test.error ?: "Alchemy RPC rejected")
                return@launch
            }
            val rpc = RpcEndpoint(
                id = "rpc_${UUID.randomUUID().toString().take(6)}",
                name = "Alchemy",
                url = url,
                providerType = RpcProviderType.ALCHEMY,
                isHealthy = true,
                latencyMs = test.latencyMs,
                latestBlock = test.latestBlock,
                alchemyKeyMasked = masked
            )
            updateSettings { it.copy(rpcEndpoints = it.rpcEndpoints + rpc) }
            emitMessage("Added Alchemy RPC · ${test.latencyMs} ms · block #${test.latestBlock}")
        }
    }

    fun addCustomRpc(name: String, url: String) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            emitMessage("URL must start with https:// or http://")
            return
        }
        viewModelScope.launch {
            emitMessage("Verifying Robinhood Chain (4663)…")
            val test = rpcClient.testEndpoint(cleanUrl)
            if (!test.ok) {
                emitMessage(test.error ?: "RPC rejected")
                return@launch
            }
            val rpcName = name.trim().ifBlank { "Custom RPC" }
            val rpc = RpcEndpoint(
                id = "rpc_${UUID.randomUUID().toString().take(6)}",
                name = rpcName,
                url = cleanUrl,
                providerType = RpcProviderType.CUSTOM,
                isHealthy = true,
                latencyMs = test.latencyMs,
                latestBlock = test.latestBlock
            )
            updateSettings { it.copy(rpcEndpoints = it.rpcEndpoints + rpc) }
            emitMessage("Added $rpcName · ${test.latencyMs} ms · block #${test.latestBlock}")
        }
    }

    fun setActiveRpc(rpcId: String) {
        updateSettings { it.copy(activeRpcId = rpcId) }
        val name = _uiState.value.settings.rpcEndpoints.firstOrNull { it.id == rpcId }?.name ?: "RPC"
        emitMessage("Switched RPC to $name")
        viewModelScope.launch {
            ensureContractsResolved(force = true)
            refreshWalletsQuotaAndBalances()
        }
    }

    fun testRpc(rpcId: String) {
        val target = _uiState.value.settings.rpcEndpoints.firstOrNull { it.id == rpcId } ?: return
        viewModelScope.launch {
            val test = rpcClient.testEndpoint(target.url)
            updateSettings { s ->
                s.copy(
                    rpcEndpoints = s.rpcEndpoints.map {
                        if (it.id == rpcId) it.copy(
                            isHealthy = test.ok,
                            latencyMs = test.latencyMs,
                            latestBlock = test.latestBlock,
                            errorMessage = test.error
                        ) else it
                    }
                )
            }
            if (test.ok) emitMessage("${target.name} healthy · ${test.latencyMs} ms · block #${test.latestBlock}")
            else emitMessage("${target.name}: ${test.error ?: "Unreachable"}")
        }
    }

    fun editRpc(rpcId: String, name: String, url: String) {
        val cleanUrl = url.trim()
        viewModelScope.launch {
            val test = rpcClient.testEndpoint(cleanUrl)
            if (!test.ok) {
                emitMessage(test.error ?: "Updated RPC failed chain ID 4663 check")
                return@launch
            }
            updateSettings { s ->
                s.copy(
                    rpcEndpoints = s.rpcEndpoints.map {
                        if (it.id == rpcId && !it.isOfficial) {
                            it.copy(
                                name = name.trim().ifBlank { it.name },
                                url = cleanUrl,
                                isHealthy = true,
                                latencyMs = test.latencyMs,
                                latestBlock = test.latestBlock,
                                errorMessage = null
                            )
                        } else it
                    }
                )
            }
            emitMessage("RPC updated · ${test.latencyMs} ms")
        }
    }

    fun deleteRpc(rpcId: String) {
        updateSettings { s ->
            val target = s.rpcEndpoints.firstOrNull { it.id == rpcId } ?: return@updateSettings s
            if (target.isOfficial) return@updateSettings s
            val remaining = s.rpcEndpoints.filterNot { it.id == rpcId }
            val nextActive = if (s.activeRpcId == rpcId) AppSettings.OFFICIAL_RPC_ID else s.activeRpcId
            s.copy(rpcEndpoints = remaining, activeRpcId = nextActive)
        }
        emitMessage("RPC removed")
    }

    // Other API keys
    fun addOtherApiKey(name: String, keyValue: String) {
        val cleanName = name.trim()
        val cleanKey = keyValue.trim()
        if (cleanName.isBlank() || cleanKey.isBlank()) {
            emitMessage("Enter both a name and key")
            return
        }
        val entry = OtherApiKey(
            id = "key_${UUID.randomUUID().toString().take(6)}",
            name = cleanName,
            keyValue = cleanKey
        )
        updateSettings { it.copy(otherApiKeys = it.otherApiKeys + entry) }
        emitMessage("Saved key \"$cleanName\"")
    }

    fun updateOtherApiKey(id: String, name: String, keyValue: String) {
        updateSettings { s ->
            s.copy(
                otherApiKeys = s.otherApiKeys.map {
                    if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }, keyValue = keyValue.trim().ifBlank { it.keyValue })
                    else it
                }
            )
        }
        emitMessage("API key updated")
    }

    fun deleteOtherApiKey(id: String) {
        updateSettings { s -> s.copy(otherApiKeys = s.otherApiKeys.filterNot { it.id == id }) }
        emitMessage("API key deleted")
    }

    fun clearCache() {
        store.clearDraftAndCache()
        PairAssetsCatalog.updateFromCacheOrApi(emptyList())
        _uiState.update { it.copy(pairAssets = emptyList(), resolvedContracts = null) }
        emitMessage("Cache cleared")
    }

    fun buildConfigExportJson(): String =
        store.exportConfigJson(_uiState.value.settings, _uiState.value.templates, _uiState.value.wallets)

    fun importConfigJson(rawJson: String): Result<String> = runCatching {
        val root = org.json.JSONObject(rawJson)
        updateSettings { s ->
            s.copy(
                autoSwitchWalletOnExhausted = root.optBoolean("autoSwitchWalletOnExhausted", s.autoSwitchWalletOnExhausted),
                explorerUrl = root.optString("explorerUrl", s.explorerUrl).ifBlank { s.explorerUrl },
                pollIntervalSeconds = root.optInt("pollIntervalSeconds", s.pollIntervalSeconds).coerceIn(1, 60),
                priceRefreshInterval = runCatching {
                    com.nabil.ponslauncher.data.PriceRefreshInterval.valueOf(root.optString("priceRefreshInterval"))
                }.getOrDefault(s.priceRefreshInterval),
                displayCurrency = runCatching {
                    com.nabil.ponslauncher.data.DisplayCurrency.valueOf(root.optString("displayCurrency"))
                }.getOrDefault(s.displayCurrency),
                themeMode = runCatching {
                    ThemeMode.valueOf(root.optString("themeMode"))
                }.getOrDefault(s.themeMode),
                accentPreset = runCatching {
                    AccentPreset.valueOf(root.optString("accentPreset"))
                }.getOrDefault(s.accentPreset)
            )
        }
        var importedTemplates = 0
        val tplArr = root.optJSONArray("templates")
        if (tplArr != null) {
            val loaded = buildList {
                for (i in 0 until tplArr.length()) {
                    val o = tplArr.getJSONObject(i)
                    add(
                        LaunchTemplate(
                            id = "tpl_${UUID.randomUUID().toString().take(6)}",
                            title = o.optString("title", "Imported template"),
                            pairSymbol = o.optString("pairSymbol", "ETH"),
                            creatorTaxPercent = o.optDouble("creatorTaxPercent", 0.0).coerceIn(0.0, 10.0),
                            buybackEnabled = o.optBoolean("buybackEnabled", false),
                            socials = SocialLinks()
                        )
                    )
                }
            }
            importedTemplates = loaded.size
            if (loaded.isNotEmpty()) {
                _uiState.update { state ->
                    val next = state.templates + loaded
                    store.saveTemplates(next)
                    state.copy(templates = next)
                }
            }
        }
        "Imported settings and $importedTemplates template(s)"
    }

    fun buildHistoryExportCsv(): String =
        store.exportHistoryCsv(_uiState.value.tokens, _uiState.value.wallets)

    // ===================== Buy / Sell / Send (signed locally, active wallet only) =====================
    private val tradeEngine = TradeEngine(rpcClient)
    private var quoteJob: Job? = null

    private fun rpcCtx(): RpcCtx = _uiState.value.settings.let { RpcCtx(it.rpcEndpoints, it.activeRpcId, it.autoFallbackRpc) }

    private fun pairUsdFor(pair: String): Double? {
        if (pair.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true)) return _uiState.value.ethUsdPrice
        val asset = PairAssetsCatalog.byAddress(pair) ?: return null
        if (asset.symbol.uppercase(Locale.US) in setOf("USDG", "USDC", "USDT")) return 1.0
        return asset.usdPrice
    }

    private fun updateTrade(transform: (TradeUiState) -> TradeUiState) {
        _uiState.update { it.copy(trade = transform(it.trade)) }
    }

    fun openTrade(tokenAddress: String) {
        val addr = tokenAddress.trim()
        if (!addr.matches(Regex("^0x[0-9a-fA-F]{40}$")) || !PonsContractsConfig.isValidAddress(addr)) {
            emitMessage("Paste a valid token contract address (0x…, 42 chars)")
            return
        }
        val active = _uiState.value.activeWallet ?: run { emitMessage("Add a wallet first"); return }
        quoteJob?.cancel()
        _uiState.update { it.copy(trade = TradeUiState(open = true, loading = true)) }
        viewModelScope.launch { loadTradeInfo(addr, active.address) }
    }

    private suspend fun loadTradeInfo(addr: String, walletAddress: String) {
        val known = _uiState.value.tokens.firstOrNull { it.tokenAddress.equals(addr, ignoreCase = true) }
        val res = runCatching {
            tradeEngine.loadTokenInfo(rpcCtx(), addr, walletAddress, known?.logoUrl ?: known?.marketData?.imageUrl) { pairUsdFor(it) }
        }
        updateTrade { t ->
            if (!t.open) t else t.copy(
                loading = false,
                info = res.getOrNull() ?: t.info,
                error = res.exceptionOrNull()?.let { it.message ?: "Could not read this token" }
            )
        }
        requestQuote(immediate = true)
    }

    fun closeTrade() {
        quoteJob?.cancel()
        if (_uiState.value.trade.submitting) {
            emitMessage("Transaction in progress; it keeps going in the background")
        }
        _uiState.update { it.copy(trade = TradeUiState()) }
    }

    fun setTradeSide(side: TradeSide) {
        updateTrade { it.copy(side = side, amountText = "", quote = null, quoteError = null, txHash = null, resultMessage = null) }
    }

    fun setTradeAmount(text: String) {
        updateTrade { it.copy(amountText = text.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(40), txHash = null, resultMessage = null) }
        requestQuote()
    }

    fun setTradeSlippage(text: String) {
        updateTrade { it.copy(slippageText = text.filter { c -> c.isDigit() || c == '.' }.take(5)) }
        requestQuote()
    }

    fun setTradeMax() {
        val t = _uiState.value.trade
        val info = t.info ?: return
        val text = if (t.side == TradeSide.SELL) {
            TradeEngine.formatUnits(info.tokenBalanceWei, info.decimals, info.decimals)
        } else {
            TradeEngine.formatUnits(info.pairBalanceWei, info.pairDecimals, info.pairDecimals)
        }
        setTradeAmount(text)
    }

    private fun slippageBps(text: String): Int? {
        val v = text.toDoubleOrNull() ?: return null
        if (v < 0.1 || v > 50.0) return null
        return Math.round(v * 100).toInt()
    }

    private fun requestQuote(immediate: Boolean = false) {
        quoteJob?.cancel()
        val t = _uiState.value.trade
        val info = t.info
        if (!t.open || info == null || !info.supported) return
        val decimals = if (t.side == TradeSide.BUY) info.pairDecimals else info.decimals
        val amount = TradeEngine.parseUnits(t.amountText, decimals)
        val slip = slippageBps(t.slippageText)
        if (amount == null) { updateTrade { it.copy(quote = null, quoteError = null, quoting = false) }; return }
        if (slip == null) { updateTrade { it.copy(quote = null, quoteError = "Slippage must be 0.1% to 50%", quoting = false) }; return }
        quoteJob = viewModelScope.launch {
            if (!immediate) delay(400)
            updateTrade { it.copy(quoting = true, quoteError = null) }
            val res = runCatching { tradeEngine.quote(rpcCtx(), info, t.side, amount, slip) }
            updateTrade { cur ->
                if (cur.amountText != t.amountText || cur.side != t.side) cur else cur.copy(
                    quoting = false,
                    quote = res.getOrNull(),
                    quoteError = res.exceptionOrNull()?.let { it.message ?: "No quote" }
                )
            }
        }
    }

    fun executeTrade() {
        val t = _uiState.value.trade
        val info = t.info ?: return
        val quote = t.quote ?: run { emitMessage("Wait for a quote first"); return }
        if (t.submitting) return
        val active = _uiState.value.activeWallet ?: return
        if (quote.side == TradeSide.BUY && quote.snipeTaxBps > 0) {
            emitMessage("Snipe tax is active. Wait a few seconds and requote.")
            return
        }
        val have = if (quote.side == TradeSide.BUY) info.pairBalanceWei else info.tokenBalanceWei
        if (quote.amountInWei > have) { emitMessage("Amount is more than your balance"); return }
        val pkHex = keyVault.getPrivateKey(active.id) ?: run { emitMessage("No private key stored for ${active.nickname}"); return }
        val verb = if (quote.side == TradeSide.BUY) "Buy" else "Sell"
        updateTrade {
            it.copy(
                submitting = true, txHash = null, resultMessage = null,
                steps = listOf(
                    TradeStep("erc20", "Approve token for Permit2", TradeStepStatus.WAITING),
                    TradeStep("permit2", "Allow router in Permit2", TradeStepStatus.WAITING),
                    TradeStep("swap", "$verb ${info.symbol}", TradeStepStatus.WAITING)
                )
            )
        }
        val inLabel = if (quote.side == TradeSide.BUY) "${TradeEngine.formatUnits(quote.amountInWei, info.pairDecimals)} ${info.pairSymbol}"
        else "${TradeEngine.formatUnits(quote.amountInWei, info.decimals)} ${info.symbol}"
        viewModelScope.launch {
            val res = runCatching {
                tradeEngine.executeSwap(rpcCtx(), pkHex, active.address, info, quote) { id, status, detail ->
                    updateTrade { cur -> cur.copy(steps = cur.steps.map { s -> if (s.id == id) s.copy(status = status, detail = detail) else s }) }
                }
            }
            res.onSuccess { hash ->
                val activityId = "tx_${UUID.randomUUID().toString().take(8)}"
                recordActivity(
                    WalletActivityRecord(
                        id = activityId, walletId = active.id, action = "$verb ${info.symbol}", tokenTicker = info.symbol,
                        amountLabel = inLabel, status = WalletTxStatus.PENDING, timeLabel = nowTimeLabel(), txHash = hash
                    )
                )
                updateTrade { cur ->
                    cur.copy(
                        txHash = hash, resultMessage = "Sent. Waiting for confirmation…",
                        steps = cur.steps.map { s -> if (s.id == "swap") s.copy(status = TradeStepStatus.DONE, detail = "Sent") else s }
                    )
                }
                val ok = runCatching { tradeEngine.waitForReceipt(rpcCtx(), hash) }
                if (ok.isSuccess) {
                    updateActivityStatus(activityId, WalletTxStatus.CONFIRMED)
                    updateTrade { it.copy(submitting = false, resultMessage = "$verb confirmed", amountText = "", quote = null) }
                    emitMessage("$verb ${info.symbol} confirmed")
                } else {
                    val msg = ok.exceptionOrNull()?.message ?: "Not confirmed"
                    updateActivityStatus(activityId, WalletTxStatus.FAILED, msg)
                    updateTrade { it.copy(submitting = false, resultMessage = msg) }
                }
                if (_uiState.value.trade.open) loadTradeInfo(info.tokenAddress, active.address)
                refreshWalletBalance(active.id)
                refreshHoldings()
                refreshPricesForTokens(force = true)
            }
            res.onFailure { e ->
                val msg = e.message ?: "Transaction failed"
                updateTrade { cur ->
                    cur.copy(
                        submitting = false, resultMessage = msg,
                        steps = cur.steps.map { s -> if (s.status == TradeStepStatus.RUNNING) s.copy(status = TradeStepStatus.FAILED, detail = msg.take(80)) else s }
                    )
                }
                recordActivity(
                    WalletActivityRecord(
                        id = "tx_${UUID.randomUUID().toString().take(8)}", walletId = active.id, action = "$verb ${info.symbol}",
                        tokenTicker = info.symbol, amountLabel = inLabel, status = WalletTxStatus.FAILED,
                        timeLabel = nowTimeLabel(), txHash = "", errorMessage = msg
                    )
                )
            }
        }
    }

    // ---------- Send ----------
    private fun updateSend(transform: (SendUiState) -> SendUiState) {
        _uiState.update { it.copy(send = transform(it.send)) }
    }

    fun openSend() {
        val active = _uiState.value.activeWallet ?: run { emitMessage("Add a wallet first"); return }
        _uiState.update { it.copy(send = SendUiState(open = true, loadingAssets = true)) }
        val state = _uiState.value
        val candidates = state.pairAssets
            .filter { !it.address.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true) }
            .map { it.symbol to it.address } +
            state.tokens.filter { it.walletId == active.id }.map { it.ticker to it.tokenAddress }
        viewModelScope.launch {
            val res = runCatching { tradeEngine.loadSendAssets(rpcCtx(), active.address, candidates) }
            updateSend { s ->
                if (!s.open) s else s.copy(
                    loadingAssets = false,
                    assets = res.getOrNull() ?: s.assets,
                    error = res.exceptionOrNull()?.let { it.message ?: "Could not read balances" }
                )
            }
        }
    }

    fun closeSend() {
        _uiState.update { it.copy(send = SendUiState()) }
    }

    fun setSendAsset(address: String) = updateSend { it.copy(selectedAddress = address, amountText = "", error = null, txHash = null, resultMessage = null) }
    fun setSendRecipient(text: String) = updateSend { it.copy(recipientText = text.trim(), error = null) }
    fun setSendAmount(text: String) = updateSend { it.copy(amountText = text.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(40), error = null) }

    fun setSendCustomToken(text: String) {
        val t = text.trim()
        updateSend { it.copy(customTokenText = t) }
        val active = _uiState.value.activeWallet ?: return
        if (!PonsContractsConfig.isValidAddress(t) || !t.matches(Regex("^0x[0-9a-fA-F]{40}$"))) return
        viewModelScope.launch {
            val res = runCatching { tradeEngine.loadCustomAsset(rpcCtx(), active.address, t) }
            res.onSuccess { asset ->
                updateSend { s ->
                    s.copy(
                        assets = s.assets.filterNot { it.address.equals(asset.address, ignoreCase = true) } + asset,
                        selectedAddress = asset.address, customTokenText = "", error = null
                    )
                }
            }.onFailure { e -> updateSend { it.copy(error = e.message ?: "Not an ERC-20 token") } }
        }
    }

    fun setSendMax() {
        val asset = _uiState.value.send.selected ?: return
        if (!asset.isNative) {
            setSendAmount(TradeEngine.formatUnits(asset.balanceWei, asset.decimals, asset.decimals))
            return
        }
        viewModelScope.launch {
            val res = runCatching { tradeEngine.maxEthSendable(rpcCtx(), asset.balanceWei) }
            res.onSuccess { setSendAmount(TradeEngine.formatUnits(it, 18, 18)) }
                .onFailure { updateSend { s -> s.copy(error = "Could not read gas price") } }
        }
    }

    fun executeSend() {
        val s = _uiState.value.send
        if (s.submitting) return
        val active = _uiState.value.activeWallet ?: return
        val asset: SendAsset = s.selected ?: run { updateSend { it.copy(error = "Pick an asset") }; return }
        if (!TradeEngine.isValidRecipient(s.recipientText)) {
            updateSend { it.copy(error = "Recipient is not a valid address (checksum mismatch or wrong length)") }
            return
        }
        val amount = TradeEngine.parseUnits(s.amountText, asset.decimals)
            ?: run { updateSend { it.copy(error = "Enter a valid amount") }; return }
        if (amount > asset.balanceWei) { updateSend { it.copy(error = "Amount is more than your balance") }; return }
        val pkHex = keyVault.getPrivateKey(active.id) ?: run { updateSend { it.copy(error = "No private key stored for ${active.nickname}") }; return }
        val to = s.recipientText.trim()
        val label = "${TradeEngine.formatUnits(amount, asset.decimals)} ${asset.symbol}"
        updateSend { it.copy(submitting = true, error = null, txHash = null, resultMessage = "Sending…") }
        viewModelScope.launch {
            val res = runCatching { tradeEngine.sendAsset(rpcCtx(), pkHex, active.address, asset, to, amount) }
            res.onSuccess { hash ->
                val activityId = "tx_${UUID.randomUUID().toString().take(8)}"
                recordActivity(
                    WalletActivityRecord(
                        id = activityId, walletId = active.id, action = "Send ${asset.symbol}", tokenTicker = asset.symbol,
                        amountLabel = label, status = WalletTxStatus.PENDING, timeLabel = nowTimeLabel(), txHash = hash
                    )
                )
                updateSend { it.copy(txHash = hash, resultMessage = "Sent. Waiting for confirmation…") }
                val ok = runCatching { tradeEngine.waitForReceipt(rpcCtx(), hash) }
                if (ok.isSuccess) {
                    updateActivityStatus(activityId, WalletTxStatus.CONFIRMED)
                    updateSend { it.copy(submitting = false, resultMessage = "Confirmed", amountText = "") }
                    emitMessage("Sent $label")
                } else {
                    val msg = ok.exceptionOrNull()?.message ?: "Not confirmed"
                    updateActivityStatus(activityId, WalletTxStatus.FAILED, msg)
                    updateSend { it.copy(submitting = false, resultMessage = msg) }
                }
                refreshHoldings()
                refreshWalletBalance(active.id)
                if (_uiState.value.send.open) {
                    val r = runCatching {
                        tradeEngine.loadSendAssets(rpcCtx(), active.address, _uiState.value.send.assets.filterNot { it.isNative }.map { it.symbol to it.address })
                    }
                    r.onSuccess { list -> updateSend { st -> st.copy(assets = list) } }
                }
            }
            res.onFailure { e ->
                val msg = e.message ?: "Send failed"
                updateSend { it.copy(submitting = false, resultMessage = null, error = msg) }
                recordActivity(
                    WalletActivityRecord(
                        id = "tx_${UUID.randomUUID().toString().take(8)}", walletId = active.id, action = "Send ${asset.symbol}",
                        tokenTicker = asset.symbol, amountLabel = label, status = WalletTxStatus.FAILED,
                        timeLabel = nowTimeLabel(), txHash = "", errorMessage = msg
                    )
                )
            }
        }
    }

    // ===================== Holdings + any-token Swap (v1.2.0) =====================
    private val swapEngine = SwapEngine(rpcClient)
    private var swapQuoteJob: Job? = null
    private val stableSymbols = setOf("USDG", "USDC", "USDT")

    private fun holdingCandidates(walletId: String): List<Pair<String, String>> {
        val st = _uiState.value
        return st.pairAssets
            .filter { !it.address.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true) && PonsContractsConfig.isValidAddress(it.address) }
            .map { it.symbol to it.address } +
            st.tokens.filter { it.walletId == walletId && PonsContractsConfig.isValidAddress(it.tokenAddress) }.map { it.ticker to it.tokenAddress }
    }

    /** ETH + every quote asset (from the Pons API list) + my launched tokens, non-zero balances only. */
    suspend fun refreshHoldings() {
        val active = _uiState.value.activeWallet ?: run { _uiState.update { it.copy(holdings = HoldingsState()) }; return }
        _uiState.update { it.copy(holdings = it.holdings.copy(loading = true, error = null)) }
        val res = runCatching { tradeEngine.loadSendAssets(rpcCtx(), active.address, holdingCandidates(active.id)) }
        if (_uiState.value.activeWallet?.id != active.id) return
        val items = res.getOrNull()
        if (items == null) {
            _uiState.update { it.copy(holdings = it.holdings.copy(loading = false, error = res.exceptionOrNull()?.message ?: "Could not read balances")) }
            return
        }
        val usd = HashMap<String, Double>()
        val ethPrice = _uiState.value.ethUsdPrice
        val needPrice = mutableListOf<String>()
        items.forEach { a ->
            val key = a.address.lowercase(Locale.US)
            when {
                a.isNative -> ethPrice?.let { usd[key] = it }
                a.symbol.uppercase(Locale.US) in stableSymbols -> usd[key] = 1.0
                else -> needPrice += key
            }
        }
        if (needPrice.isNotEmpty()) {
            val market = runCatching { priceService.fetchTokenPrices(needPrice, _uiState.value.settings, forceRefresh = false) }.getOrNull().orEmpty()
            needPrice.forEach { k -> market[k]?.priceUsd?.let { usd[k] = it } }
        }
        val sorted = items.sortedByDescending { a ->
            val units = TradeEngine.formatUnits(a.balanceWei, a.decimals, 8).toDoubleOrNull() ?: 0.0
            (usd[a.address.lowercase(Locale.US)] ?: 0.0) * units
        }
        _uiState.update { it.copy(holdings = HoldingsState(loading = false, items = sorted, usdByAddress = usd)) }
    }

    fun refreshHoldingsNow() { viewModelScope.launch { refreshHoldings() } }

    private fun updateSwap(transform: (SwapUiState) -> SwapUiState) {
        _uiState.update { it.copy(swap = transform(it.swap)) }
    }

    /** Swap list: held assets with real balances, then every quote asset from the Pons API (balance 0 if not held). */
    private fun buildSwapAssets(): List<SendAsset> {
        val st = _uiState.value
        val held = st.holdings.items
        val heldKeys = held.map { it.address.lowercase(Locale.US) }.toSet()
        val eth = held.firstOrNull { it.isNative } ?: SendAsset("ETH", PairAssetsCatalog.ZERO_ADDRESS, 18,
            st.activeWallet?.ethBalance?.let { java.math.BigDecimal(it).movePointRight(18).toBigInteger() } ?: BigInteger.ZERO)
        val catalog = st.pairAssets
            .filter { !it.address.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true) && PonsContractsConfig.isValidAddress(it.address) }
            .filter { it.address.lowercase(Locale.US) !in heldKeys }
            .map { SendAsset(it.symbol, it.address, it.decimals, BigInteger.ZERO) }
        return listOf(eth) + held.filterNot { it.isNative } + catalog
    }

    fun openSwap(from: String? = null, to: String? = null) {
        val active = _uiState.value.activeWallet ?: run { emitMessage("Add a wallet first"); return }
        swapQuoteJob?.cancel()
        val usdg = PairAssetsCatalog.bySymbol("USDG")?.address
        val fromAddr = from ?: PairAssetsCatalog.ZERO_ADDRESS
        val toAddr = to ?: usdg?.takeIf { !it.equals(fromAddr, ignoreCase = true) }
        _uiState.update {
            it.copy(swap = SwapUiState(open = true, loadingAssets = true, assets = buildSwapAssets(), fromAddress = fromAddr, toAddress = toAddr))
        }
        viewModelScope.launch {
            refreshHoldings()
            updateSwap { s -> s.copy(assets = mergeExtra(buildSwapAssets(), s.assets), loadingAssets = false) }
            listOfNotNull(from, to).forEach { addr -> ensureSwapAsset(active.address, addr) }
        }
    }

    /** Keeps pasted tokens that are not in the catalog after a balance refresh. */
    private fun mergeExtra(base: List<SendAsset>, old: List<SendAsset>): List<SendAsset> {
        val keys = base.map { it.address.lowercase(Locale.US) }.toSet()
        return base + old.filter { it.address.lowercase(Locale.US) !in keys }
    }

    private suspend fun ensureSwapAsset(wallet: String, addr: String) {
        if (addr.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true)) return
        if (_uiState.value.swap.assets.any { it.address.equals(addr, ignoreCase = true) }) return
        val res = runCatching { tradeEngine.loadCustomAsset(rpcCtx(), wallet, addr) }
        res.onSuccess { a -> updateSwap { s -> s.copy(assets = s.assets + a) } }
            .onFailure { e -> updateSwap { s -> s.copy(error = e.message ?: "Not an ERC-20 token") } }
    }

    fun closeSwap() {
        swapQuoteJob?.cancel()
        _uiState.update { it.copy(swap = SwapUiState()) }
    }

    fun setSwapPicker(which: String?) = updateSwap { it.copy(pickerFor = which, pickerQuery = "") }
    fun setSwapPickerQuery(q: String) = updateSwap { it.copy(pickerQuery = q.trim()) }

    fun pickSwapAsset(address: String) {
        val which = _uiState.value.swap.pickerFor ?: return
        val active = _uiState.value.activeWallet ?: return
        updateSwap { s ->
            val next = if (which == "from") {
                if (address.equals(s.toAddress, ignoreCase = true)) s.copy(fromAddress = address, toAddress = s.fromAddress)
                else s.copy(fromAddress = address)
            } else {
                if (address.equals(s.fromAddress, ignoreCase = true)) s.copy(toAddress = address, fromAddress = s.toAddress ?: PairAssetsCatalog.ZERO_ADDRESS)
                else s.copy(toAddress = address)
            }
            next.copy(pickerFor = null, pickerQuery = "", route = null, quoteError = null, txHash = null, resultMessage = null, amountText = if (which == "from") "" else s.amountText)
        }
        viewModelScope.launch {
            ensureSwapAsset(active.address, address)
            requestSwapQuote(immediate = true)
        }
    }

    fun flipSwap() {
        updateSwap { s ->
            val to = s.toAddress ?: return@updateSwap s
            s.copy(fromAddress = to, toAddress = s.fromAddress, amountText = "", route = null, quoteError = null, txHash = null, resultMessage = null)
        }
    }

    fun setSwapAmount(text: String) {
        updateSwap { it.copy(amountText = text.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(40), txHash = null, resultMessage = null) }
        requestSwapQuote()
    }

    fun setSwapSlippage(text: String) {
        updateSwap { it.copy(slippageText = text.filter { c -> c.isDigit() || c == '.' }.take(5)) }
        requestSwapQuote()
    }

    fun setSwapMax() {
        val from = _uiState.value.swap.from ?: return
        if (!from.isNative) {
            setSwapAmount(TradeEngine.formatUnits(from.balanceWei, from.decimals, from.decimals))
            return
        }
        viewModelScope.launch {
            val s = _uiState.value.settings
            val res = rpcClient.maxFeePerGasWei(s.rpcEndpoints, s.activeRpcId, s.autoFallbackRpc)
            res.onSuccess { maxFee ->
                // keep worst-case gas for a two-hop swap (~450k gas incl. the signer's +20% margin)
                val reserve = maxFee.multiply(BigInteger.valueOf(450_000L))
                val v = (from.balanceWei - reserve).max(BigInteger.ZERO)
                setSwapAmount(TradeEngine.formatUnits(v, 18, 18))
            }.onFailure { updateSwap { st -> st.copy(error = "Could not read gas price") } }
        }
    }

    private fun swapSymbolOf(addr: String): String =
        _uiState.value.swap.assets.firstOrNull { it.address.equals(addr, ignoreCase = true) }?.symbol
            ?: if (addr.equals(PairAssetsCatalog.ZERO_ADDRESS, ignoreCase = true)) "ETH" else addr.take(6) + "…"

    private fun requestSwapQuote(immediate: Boolean = false) {
        swapQuoteJob?.cancel()
        val s = _uiState.value.swap
        val from = s.from
        val to = s.to
        if (!s.open || from == null || to == null) return
        val amount = TradeEngine.parseUnits(s.amountText, from.decimals)
        val slip = slippageBps(s.slippageText)
        if (amount == null) { updateSwap { it.copy(route = null, quoteError = null, quoting = false) }; return }
        if (slip == null) { updateSwap { it.copy(route = null, quoteError = "Slippage must be 0.1% to 50%", quoting = false) }; return }
        val mids = listOfNotNull(PairAssetsCatalog.ZERO_ADDRESS, PairAssetsCatalog.bySymbol("USDG")?.address)
        swapQuoteJob = viewModelScope.launch {
            if (!immediate) delay(450)
            updateSwap { it.copy(quoting = true, quoteError = null) }
            val res = runCatching {
                swapEngine.findRoute(rpcCtx(), from.address, to.address, amount, slip, mids) { swapSymbolOf(it) }
            }
            updateSwap { cur ->
                if (cur.amountText != s.amountText || cur.fromAddress != s.fromAddress || cur.toAddress != s.toAddress) cur
                else cur.copy(quoting = false, route = res.getOrNull(), quoteError = res.exceptionOrNull()?.let { it.message ?: "No route" })
            }
        }
    }

    fun executeSwapRoute() {
        val s = _uiState.value.swap
        if (s.submitting) return
        val route = s.route ?: run { emitMessage("Wait for a quote first"); return }
        val from = s.from ?: return
        val to = s.to ?: return
        val active = _uiState.value.activeWallet ?: return
        if (route.snipeTaxBps > 0) { emitMessage("Snipe tax is active on a Pons pool. Wait a few seconds and requote."); return }
        if (route.amountInWei > from.balanceWei) { emitMessage("Amount is more than your balance"); return }
        val pkHex = keyVault.getPrivateKey(active.id) ?: run { emitMessage("No private key stored for ${active.nickname}"); return }
        val label = "${TradeEngine.formatUnits(route.amountInWei, from.decimals)} ${from.symbol} → ${to.symbol}"
        updateSwap {
            it.copy(
                submitting = true, txHash = null, resultMessage = null, error = null,
                steps = listOf(
                    TradeStep("erc20", "Approve ${from.symbol} for Permit2", TradeStepStatus.WAITING),
                    TradeStep("permit2", "Allow router in Permit2", TradeStepStatus.WAITING),
                    TradeStep("swap", "Swap ${from.symbol} → ${to.symbol}", TradeStepStatus.WAITING)
                )
            )
        }
        viewModelScope.launch {
            val res = runCatching {
                swapEngine.execute(rpcCtx(), pkHex, active.address, route) { id, status, detail ->
                    updateSwap { cur -> cur.copy(steps = cur.steps.map { st -> if (st.id == id) st.copy(status = status, detail = detail) else st }) }
                }
            }
            res.onSuccess { hash ->
                val activityId = "tx_${UUID.randomUUID().toString().take(8)}"
                recordActivity(
                    WalletActivityRecord(
                        id = activityId, walletId = active.id, action = "Swap ${from.symbol} → ${to.symbol}", tokenTicker = to.symbol,
                        amountLabel = label, status = WalletTxStatus.PENDING, timeLabel = nowTimeLabel(), txHash = hash
                    )
                )
                updateSwap { cur ->
                    cur.copy(txHash = hash, resultMessage = "Sent. Waiting for confirmation…",
                        steps = cur.steps.map { st -> if (st.id == "swap") st.copy(status = TradeStepStatus.DONE, detail = "Sent") else st })
                }
                val ok = runCatching { swapEngine.waitForReceipt(rpcCtx(), hash) }
                if (ok.isSuccess) {
                    updateActivityStatus(activityId, WalletTxStatus.CONFIRMED)
                    updateSwap { it.copy(submitting = false, resultMessage = "Swap confirmed", amountText = "", route = null) }
                    emitMessage("Swap ${from.symbol} → ${to.symbol} confirmed")
                } else {
                    val msg = ok.exceptionOrNull()?.message ?: "Not confirmed"
                    updateActivityStatus(activityId, WalletTxStatus.FAILED, msg)
                    updateSwap { it.copy(submitting = false, resultMessage = msg) }
                }
                refreshWalletBalance(active.id)
                refreshHoldings()
                updateSwap { cur -> if (!cur.open) cur else cur.copy(assets = mergeExtra(buildSwapAssets(), cur.assets)) }
                refreshCustomSwapBalances(active.address)
            }
            res.onFailure { e ->
                val msg = e.message ?: "Swap failed"
                updateSwap { cur ->
                    cur.copy(submitting = false, resultMessage = msg,
                        steps = cur.steps.map { st -> if (st.status == TradeStepStatus.RUNNING) st.copy(status = TradeStepStatus.FAILED, detail = msg.take(80)) else st })
                }
                recordActivity(
                    WalletActivityRecord(
                        id = "tx_${UUID.randomUUID().toString().take(8)}", walletId = active.id, action = "Swap ${from.symbol} → ${to.symbol}",
                        tokenTicker = to.symbol, amountLabel = label, status = WalletTxStatus.FAILED,
                        timeLabel = nowTimeLabel(), txHash = "", errorMessage = msg
                    )
                )
            }
        }
    }

    /** Re-reads balances of pasted (non-catalog) tokens in the swap list after a trade. */
    private suspend fun refreshCustomSwapBalances(wallet: String) {
        val heldKeys = _uiState.value.holdings.items.map { it.address.lowercase(Locale.US) }.toSet()
        val catalogKeys = _uiState.value.pairAssets.map { it.address.lowercase(Locale.US) }.toSet()
        val extras = _uiState.value.swap.assets.filter {
            !it.isNative && it.address.lowercase(Locale.US) !in heldKeys && it.address.lowercase(Locale.US) !in catalogKeys
        }
        extras.forEach { a ->
            runCatching { tradeEngine.loadCustomAsset(rpcCtx(), wallet, a.address) }.onSuccess { fresh ->
                updateSwap { s -> s.copy(assets = s.assets.map { if (it.address.equals(fresh.address, ignoreCase = true)) fresh else it }) }
            }
        }
    }

    fun swapInsteadOfTrade(tokenAddress: String) {
        closeTrade()
        openSwap(from = PairAssetsCatalog.ZERO_ADDRESS, to = tokenAddress)
    }
}
