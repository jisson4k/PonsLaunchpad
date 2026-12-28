package com.nabil.ponslauncher.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nabil.ponslauncher.crypto.ChainRegistry
import com.nabil.ponslauncher.crypto.DexAggregatorClient
import com.nabil.ponslauncher.crypto.EvmCrypto
import com.nabil.ponslauncher.crypto.EvmRpcClient
import com.nabil.ponslauncher.crypto.EvmTxResult
import com.nabil.ponslauncher.crypto.FlashAbi
import com.nabil.ponslauncher.crypto.FlashStrategyBuilder
import com.nabil.ponslauncher.crypto.KeyVault
import com.nabil.ponslauncher.crypto.LendingApiClient
import com.nabil.ponslauncher.crypto.MultiChainKeys
import com.nabil.ponslauncher.crypto.SolanaRpcClient
import com.nabil.ponslauncher.crypto.SolanaSigner
import com.nabil.ponslauncher.crypto.SolanaTxBuilder
import com.nabil.ponslauncher.crypto.StrategyBuildResult
import com.nabil.ponslauncher.crypto.SuiGraphQlClient
import com.nabil.ponslauncher.crypto.SwapEngine
import com.nabil.ponslauncher.crypto.TradeAbi
import com.nabil.ponslauncher.data.ActivityRecord
import com.nabil.ponslauncher.data.AppTab
import com.nabil.ponslauncher.data.AppThemeMode
import com.nabil.ponslauncher.data.ArbitrageOpportunity
import com.nabil.ponslauncher.data.ChainFamily
import com.nabil.ponslauncher.data.ChainSpec
import com.nabil.ponslauncher.data.FlashPrefill
import com.nabil.ponslauncher.data.FlashSettings
import com.nabil.ponslauncher.data.FlashSimulationResult
import com.nabil.ponslauncher.data.FlashStrategy
import com.nabil.ponslauncher.data.LendingPosition
import com.nabil.ponslauncher.data.LiquidationOpportunity
import com.nabil.ponslauncher.data.LocalPrefsStore
import com.nabil.ponslauncher.data.MultiChainWallet
import com.nabil.ponslauncher.data.PriceService
import com.nabil.ponslauncher.data.RpcTestStatus
import com.nabil.ponslauncher.data.SwapQuoteResult
import com.nabil.ponslauncher.data.TokenHolding
import com.nabil.ponslauncher.data.TokenSpec
import com.nabil.ponslauncher.data.TxStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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

data class FlashUiState(
    val selectedTab: AppTab = AppTab.DISCOVER,
    val settingsOpen: Boolean = false,
    val settings: FlashSettings = FlashSettings(),
    val wallets: List<MultiChainWallet> = emptyList(),
    val activeWalletId: String? = null,
    val nativePricesUsd: Map<String, Double> = emptyMap(),
    val balances: List<TokenHolding> = emptyList(),
    val customTokens: List<TokenSpec> = emptyList(),
    val balancesLoading: Boolean = false,
    val arbitrageOpps: List<ArbitrageOpportunity> = emptyList(),
    val liquidationOpps: List<LiquidationOpportunity> = emptyList(),
    val discoverScanning: Boolean = false,
    val liquidationsScanning: Boolean = false,
    val discoverError: String? = null,
    val liquidationsError: String? = null,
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
    val revealedSeedWords: String? = null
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
    private val aggregators = DexAggregatorClient()
    private val lendingApi = LendingApiClient(evmRpc)
    private val prices = PriceService()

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
        viewModelScope.launch {
            val p = prices.fetchNativePricesUsd()
            _uiState.update { it.copy(nativePricesUsd = p) }
        }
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

    fun selectTab(tab: AppTab) = _uiState.update { it.copy(selectedTab = tab, settingsOpen = false) }
    fun setSettingsOpen(open: Boolean) = _uiState.update { it.copy(settingsOpen = open) }

    fun openFlashWithPrefill(prefill: FlashPrefill) {
        _uiState.update {
            it.copy(
                selectedTab = AppTab.FLASH,
                settingsOpen = false,
                flashPrefill = prefill,
                flashSimulation = null
            )
        }
    }

    fun openWalletToAllowTarget(chainId: String) {
        _uiState.update {
            it.copy(selectedTab = AppTab.WALLET, settingsOpen = false, walletFocusDeployChainId = chainId)
        }
        refreshAllowlistStatus(chainId)
    }

    fun clearWalletFocusDeployChain() = _uiState.update { it.copy(walletFocusDeployChainId = null) }

    fun reportUnsupportedTokenTrade(symbol: String) {
        _uiState.update {
            it.copy(walletActionMessage = "Trading not supported for $symbol yet (awaiting verified Pons v3 factory & ABI).")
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        _uiState.update { it.copy(rpcTestingChainId = chain.id) }
        viewModelScope.launch {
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
        runCatching {
            val words = MultiChainKeys.generateMnemonic12()
            val (wallet, evmPk, phrase) = MultiChainKeys.deriveWalletFromMnemonic(words, nickname)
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

    fun importSeedWallet(seedInput: String, nickname: String) {
        runCatching {
            val words = seedInput.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            val (wallet, evmPk, phrase) = MultiChainKeys.deriveWalletFromMnemonic(words, nickname)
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

    fun importPrivateKeyWallet(pkHex: String, nickname: String) {
        runCatching {
            val (wallet, cleanPk) = MultiChainKeys.deriveWalletFromEvmPrivateKey(pkHex, nickname)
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

    fun switchWallet(walletId: String) {
        prefs.saveWallets(_uiState.value.wallets, walletId)
        _uiState.update { it.copy(activeWalletId = walletId, revealedSeedWords = null) }
        refreshBalances()
        refreshPositions()
    }

    fun clearRevealedSeed() = _uiState.update { it.copy(revealedSeedWords = null) }
    fun clearWalletMessage() = _uiState.update { it.copy(walletActionMessage = null) }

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
        val url = _uiState.value.settings.rpcUrlFor(ch)
        _uiState.update { it.copy(walletBusy = true) }
        viewModelScope.launch {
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
        val wallet = _uiState.value.activeWallet ?: return
        val enabledIds = _uiState.value.settings.enabledChainIds
        val settings = _uiState.value.settings
        val customs = _uiState.value.customTokens
        _uiState.update { it.copy(balancesLoading = true) }
        viewModelScope.launch {
            val spot = prices.fetchNativePricesUsd()
            val results = ChainRegistry.CHAINS.filter { it.id in enabledIds }.map { ch ->
                async {
                    val url = settings.rpcUrlFor(ch)
                    val out = mutableListOf<TokenHolding>()
                    when (ch.family) {
                        ChainFamily.EVM -> {
                            evmRpc.getBalance(url, wallet.evmAddress).getOrNull()?.let { wei ->
                                val bal = wei.toBigDecimal().divide(BigDecimal.TEN.pow(ch.nativeDecimals), MathContext.DECIMAL64).toDouble()
                                out += TokenHolding(ch.id, ch.nativeSymbol, ch.name, TradeAbi.ZERO, ch.nativeDecimals, wei.toString(), bal, spot[ch.id], true)
                            }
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
                            solRpc.getBalanceLamports(url, wallet.solanaAddress).getOrNull()?.let { lam ->
                                val bal = lam.toDouble() / 1e9
                                out += TokenHolding(ch.id, "SOL", "Solana", ch.wrappedNative, 9, lam.toString(), bal, spot["sol"], true)
                            }
                        }
                        ChainFamily.SUI -> if (wallet.suiAddress.isNotBlank()) {
                            suiGql.getSuiBalanceMist(url, wallet.suiAddress).getOrNull()?.let { mist ->
                                val bal = mist.toBigDecimal().divide(BigDecimal.TEN.pow(9), MathContext.DECIMAL64).toDouble()
                                out += TokenHolding(ch.id, "SUI", "Sui", ch.wrappedNative, 9, mist.toString(), bal, spot["sui"], true)
                            }
                        }
                    }
                    out
                }
            }.awaitAll().flatten()
            _uiState.update { it.copy(nativePricesUsd = spot, balances = results, balancesLoading = false) }
        }
    }

    // ---------- FlashExecutor Deploy ----------
    fun estimateExecutorDeployGas(chainId: String) {
        val wallet = _uiState.value.activeWallet ?: return
        val bytecode = loadVerifiedExecutorBytecodeHex() ?: return
        val ch = ChainRegistry.chainById(chainId)
        val url = _uiState.value.settings.rpcUrlFor(ch)
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, emptyList())
        viewModelScope.launch {
            val gas = evmRpc.estimateGas(url, wallet.evmAddress, "", initCode).getOrNull() ?: return@launch
            val price = evmRpc.getGasPrice(url).getOrNull() ?: return@launch
            val costEth = gas.multiply(price).toBigDecimal().divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64).toDouble()
            _uiState.update { it.copy(deployGasEstimateEth = String.format(Locale.US, "%.6f %s", costEth, ch.nativeSymbol)) }
        }
    }

    fun refreshAllowlistStatus(chainId: String) {
        val exec = _uiState.value.executorFor(chainId) ?: return
        val chain = ChainRegistry.chainById(chainId)
        if (chain.family != ChainFamily.EVM) return
        val url = _uiState.value.settings.rpcUrlFor(chain)
        val targets = ChainRegistry.allowlistedTargetsForChain(chainId)
        _uiState.update { it.copy(allowlistCheckingChainId = chainId) }
        viewModelScope.launch {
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Allowlisting ${target.take(10)}…") }
        viewModelScope.launch {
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        val targets = ChainRegistry.allowlistedTargetsForChain(chainId)
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Allowlisting ${targets.size} targets on ${chain.name}…") }
        viewModelScope.launch {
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
        val pk = vault.getPrivateKey(wallet.id) ?: return
        val bytecode = loadVerifiedExecutorBytecodeHex()
        if (bytecode == null) {
            _uiState.update { it.copy(walletActionMessage = "Executor bytecode missing from this build") }
            return
        }
        val chain = ChainRegistry.chainById(chainId)
        val url = _uiState.value.settings.rpcUrlFor(chain)
        val targets = ChainRegistry.allowlistedTargetsForChain(chainId)
        val initCode = FlashAbi.executorConstructorCalldata(bytecode, targets)
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Deploying FlashExecutor on ${chain.name}…") }
        viewModelScope.launch {
            when (val res = evmRpc.sendSignedDeployment(chain, url, pk, wallet.evmAddress, initCode)) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, "Deploy FlashExecutor", "Deploy + post-deploy allowlist (${targets.size} targets)", TxStatus.PENDING, res.txHash, "${chain.explorerBaseUrl}/tx/${res.txHash}")
                    // Poll real RPC receipt for contractAddress so we can immediately run setAllowedTargets follow-up tx.
                    var deployed: String? = null
                    for (attempt in 0 until 8) {
                        val receipt = evmRpc.getTransactionReceipt(url, res.txHash).getOrNull()
                        if (receipt?.contractAddress != null) {
                            deployed = receipt.contractAddress
                            break
                        }
                        if (attempt < 7) kotlinx.coroutines.delay(1500L)
                    }
                    if (deployed != null) {
                        val updated = _uiState.value.executorsByChain + ("${wallet.id}_$chainId" to deployed)
                        prefs.saveExecutors(updated)
                        _uiState.update { it.copy(executorsByChain = updated, walletActionMessage = "Deployed ${deployed.take(12)}… Sending setAllowedTargets…") }
                        // Mandatory Round 3 follow-up transaction to guarantee allowlist on-chain
                        val allowData = FlashAbi.executorSetAllowedTargets(targets, true)
                        when (val allowRes = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, deployed, allowData)) {
                            is EvmTxResult.Sent -> {
                                appendActivity(wallet.id, chainId, "Allow Targets", "Post-deploy setAllowedTargets(${targets.size})", TxStatus.PENDING, allowRes.txHash, "${chain.explorerBaseUrl}/tx/${allowRes.txHash}")
                                _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Deployed & allowlist tx sent (${targets.size} targets).") }
                            }
                            is EvmTxResult.Error -> {
                                _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Deployed ${deployed.take(12)}…, allowlist tx failed: ${allowRes.message}. Tap Allow All.") }
                            }
                        }
                        refreshAllowlistStatus(chainId)
                    } else {
                        _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Deploy sent (${res.txHash.take(12)}…). Poll Activity once mined, then tap Allow All.") }
                    }
                }
                is EvmTxResult.Error -> _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Deploy failed: ${res.message}") }
            }
        }
    }

    // ---------- Discover (read-only) ----------
    fun scanArbitrageOpportunities() {
        val enabledIds = _uiState.value.settings.enabledChainIds
        val settings = _uiState.value.settings
        _uiState.update { it.copy(discoverScanning = true, discoverError = null) }
        viewModelScope.launch {
            val spot = prices.fetchNativePricesUsd()
            val opps = mutableListOf<ArbitrageOpportunity>()
            val errs = mutableListOf<String>()
            ChainRegistry.CHAINS.filter { it.id in enabledIds && (it.family == ChainFamily.EVM || it.family == ChainFamily.SOLANA) }.forEach { ch ->
                if (ch.family == ChainFamily.EVM && ch.kyberChainSlug.isNotBlank()) {
                    val tokens = ChainRegistry.tokensForChain(ch.id)
                    val wrapped = tokens.firstOrNull { !it.isStable } ?: return@forEach
                    val stable = tokens.firstOrNull { it.isStable } ?: return@forEach
                    val amountIn = BigInteger.TEN.pow(wrapped.decimals)
                    val legA = aggregators.fetchParaSwapQuote(ch, wrapped.address, wrapped.decimals, stable.address, stable.decimals, amountIn)
                    val mid = legA.getOrNull()
                    if (mid != null) {
                        val legB = aggregators.fetchParaSwapQuote(ch, stable.address, stable.decimals, wrapped.address, wrapped.decimals, mid.amountOutRaw)
                        val back = legB.getOrNull()
                        if (back != null) {
                            val tokenPrice = prices.priceForSymbol(ch.id, wrapped.symbol, spot) ?: 0.0
                            val grossDiffUsd = (back.amountOutHuman - 1.0) * tokenPrice
                            val loanFeeBps = ChainRegistry.lendersForChain(ch.id).firstOrNull { it.verified }?.feeBps ?: 5
                            val estLoanFeeUsd = tokenPrice * (loanFeeBps / 10_000.0)
                            val gasPrice = evmRpc.getGasPrice(settings.rpcUrlFor(ch)).getOrNull() ?: BigInteger.ZERO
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
                                amountInHuman = "1.0",
                                routeABuy = "ParaSwap",
                                routeBSell = "ParaSwap",
                                routeAOutHuman = mid.amountOutHuman,
                                routeBOutHuman = back.amountOutHuman,
                                grossDiffUsd = grossDiffUsd,
                                estLoanFeeUsd = estLoanFeeUsd,
                                estGasUsd = estGasUsd,
                                netProfitUsd = grossDiffUsd - estLoanFeeUsd - estGasUsd
                            )
                        } else {
                            errs += "${ch.name}: ${legB.exceptionOrNull()?.message}"
                        }
                    } else {
                        errs += "${ch.name}: ${legA.exceptionOrNull()?.message}"
                    }
                } else if (ch.family == ChainFamily.SOLANA) {
                    val solMint = "So11111111111111111111111111111111111111112"
                    val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
                    val legA = aggregators.fetchJupiterQuote(solMint, usdcMint, BigInteger.TEN.pow(9), 6).getOrNull()
                    if (legA != null) {
                        val legB = aggregators.fetchJupiterQuote(usdcMint, solMint, legA.amountOutRaw, 9).getOrNull()
                        if (legB != null) {
                            val solPrice = spot["sol"] ?: 0.0
                            val grossUsd = (legB.amountOutHuman - 1.0) * solPrice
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
                                amountInHuman = "1.0",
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
                    }
                }
            }
            _uiState.update {
                it.copy(
                    nativePricesUsd = spot,
                    arbitrageOpps = opps.sortedByDescending { o -> o.netProfitUsd },
                    discoverScanning = false,
                    discoverError = errs.firstOrNull()?.takeIf { opps.isEmpty() }
                )
            }
        }
    }

    fun scanLiquidations() {
        val enabledIds = _uiState.value.settings.enabledChainIds
        val settings = _uiState.value.settings
        _uiState.update { it.copy(liquidationsScanning = true, liquidationsError = null) }
        viewModelScope.launch {
            val found = mutableListOf<LiquidationOpportunity>()
            val errs = mutableListOf<String>()
            // 1. Live Morpho Blue GraphQL API (Ethereum + Base)
            lendingApi.scanMorphoLiquidations(limit = 12).fold(
                onSuccess = { list -> found += list.filter { it.chainId in enabledIds } },
                onFailure = { errs += "Morpho: ${it.message}" }
            )
            // 2. Indexer-free Aave V3 / Spark Borrow event log scan (last 50,000 blocks)
            ChainRegistry.CHAINS.filter { it.id in enabledIds && it.id in setOf("eth", "base", "arb") }.forEach { ch ->
                val url = settings.rpcUrlFor(ch)
                lendingApi.scanAaveBorrowersForLiquidations(ch, url).fold(
                    onSuccess = { found += it },
                    onFailure = { errs += "${ch.name} Aave logs: ${it.message}" }
                )
            }
            _uiState.update {
                it.copy(
                    liquidationOpps = found.sortedByDescending { o -> o.estNetUsd },
                    liquidationsScanning = false,
                    liquidationsError = errs.firstOrNull()?.takeIf { found.isEmpty() }
                )
            }
        }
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
        customSteps: List<com.nabil.ponslauncher.data.CustomFlashStep> = emptyList()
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
        viewModelScope.launch {
            val spot = prices.fetchNativePricesUsd()
            val amountRaw = BigDecimal.valueOf(amount).multiply(BigDecimal.TEN.pow(activeIn.decimals)).toBigInteger()
            val feeBps = lender.feeBps ?: 0
            val loanFeeToken = amount * (feeBps / 10_000.0)
            val priceIn = prices.priceForSymbol(chain.id, activeIn.symbol, spot) ?: 0.0
            val loanFeeUsd = loanFeeToken * priceIn
            val executorAddr = _uiState.value.executorFor(chain.id)
            val wallet = _uiState.value.activeWallet
            val url = _uiState.value.settings.rpcUrlFor(chain)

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
                            revertReason = "Deploy FlashExecutor in Wallet first to run on-chain eth_call simulation."
                        )
                    )
                }
                return@launch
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
                _uiState.update {
                    it.copy(
                        flashSimulating = false,
                        flashSimulation = FlashSimulationResult(
                            isSuccess = callRes.isSuccess,
                            assetSymbol = activeIn.symbol,
                            routeSummary = "Robinhood v4 PoolManager unlock · block #$bn",
                            simulatedOnChain = true,
                            simulatedBlock = bn,
                            executorAddress = executorAddr,
                            calldataHex = if (callRes.isSuccess) runData else "",
                            revertReason = callRes.exceptionOrNull()?.message
                        )
                    )
                }
                return@launch
            }

            val slippageBps = (_uiState.value.settings.defaultSlippagePct * 100.0).toInt().coerceIn(5, 2500)
            val aavePool = ChainRegistry.aavePoolsForChain(chain.id).firstOrNull()?.address.orEmpty()

            val build: StrategyBuildResult = when (strategy) {
                FlashStrategy.ARBITRAGE -> {
                    val qPara = aggregators.fetchParaSwapQuote(chain, activeIn.address, activeIn.decimals, activeOut.address, activeOut.decimals, amountRaw).getOrNull()
                    if (qPara == null) {
                        StrategyBuildResult.Unavailable("ParaSwap leg A quote unavailable.")
                    } else {
                        val qKyber = aggregators.fetchKyberQuote(chain, activeOut.address, activeIn.address, qPara.amountOutRaw, activeIn.decimals).getOrNull()
                        if (qKyber == null) {
                            StrategyBuildResult.Unavailable("Second distinct venue (KyberSwap) quote unavailable (rate-limited or unsupported pair). Arbitrage requires two different venues.")
                        } else {
                            val txA = aggregators.buildParaSwapTx(chain, qPara.rawJson, slippageBps, executorAddr, true).getOrNull()
                            val txB = aggregators.buildKyberTx(chain, qKyber.rawJson, executorAddr, executorAddr, slippageBps).getOrNull()
                            if (txA != null && txB != null) {
                                FlashStrategyBuilder.buildArbitrage(txA, txB, activeIn.address, activeOut.address, amountRaw, qPara.amountOutRaw, activeIn.symbol, activeOut.symbol)
                            } else {
                                StrategyBuildResult.Unavailable("Could not assemble distinct-venue calldata (ParaSwap/KyberSwap).")
                            }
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
                        val allowance = TradeAbi.words(evmRpc.ethCall(url, aToken, TradeAbi.erc20Allowance(wallet.evmAddress, executorAddr)).getOrNull()).firstOrNull() ?: BigInteger.ZERO
                        if (allowance < amountRaw) {
                            StrategyBuildResult.Unavailable("Approve a${activeIn.symbol} to FlashExecutor in Positions tab first.")
                        } else {
                            FlashStrategyBuilder.buildCollateralSwapForExecutor(aavePool, aToken, executorAddr, activeIn.address, activeOut.address, amountRaw, txSwap, qSwap.amountOutRaw, wallet.evmAddress, activeIn.symbol, activeOut.symbol)
                        }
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
                        val delAllow = TradeAbi.words(evmRpc.ethCall(url, vDebt, FlashAbi.aaveBorrowAllowance(wallet.evmAddress, executorAddr)).getOrNull()).firstOrNull() ?: BigInteger.ZERO
                        if (delAllow < amountRaw) {
                            StrategyBuildResult.Unavailable("Approve ${activeOut.symbol} credit delegation to FlashExecutor in Positions tab first.")
                        } else {
                            FlashStrategyBuilder.buildDebtSwap(aavePool, activeIn.address, activeOut.address, qSwap.amountOutRaw, amountRaw, txSwap, wallet.evmAddress, activeIn.symbol, activeOut.symbol)
                        }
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
                            val swapTx = if (cs.kind == com.nabil.ponslauncher.data.CustomStepKind.SWAP) {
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
                            revertReason = build.reason
                        )
                    )
                }
                return@launch
            }

            val ready = build as StrategyBuildResult.Ready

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
                            revertReason = "Router not allowlisted: $blockedTarget. Open Wallet to allowlist it with one tap."
                        )
                    )
                }
                return@launch
            }

            val lenderKind = when {
                lender.id.contains("balancer") -> FlashAbi.LenderKind.BALANCER_V2
                lender.id.contains("morpho") -> FlashAbi.LenderKind.MORPHO_BLUE
                else -> FlashAbi.LenderKind.AAVE_V3
            }
            val minProfitRaw = if (priceIn > 0) {
                BigDecimal.valueOf(_uiState.value.settings.minProfitUsd / priceIn)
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
                            stepDescriptions = ready.stepDescriptions
                        )
                    )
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
                            revertReason = reason
                        )
                    )
                }
            }
        }
    }

    fun executeSimulatedFlash(chainId: String) {
        val sim = _uiState.value.flashSimulation ?: return
        val wallet = _uiState.value.activeWallet ?: return
        val pk = vault.getPrivateKey(wallet.id) ?: return
        if (!sim.simulatedOnChain || !sim.isSuccess || sim.executorAddress.isBlank() || sim.calldataHex.isBlank()) {
            return
        }
        val chain = ChainRegistry.chainById(chainId)
        val url = _uiState.value.settings.rpcUrlFor(chain)
        _uiState.update { it.copy(flashExecuting = true) }
        viewModelScope.launch {
            val currentBlock = evmRpc.getBlockNumber(url).getOrDefault(sim.simulatedBlock)
            if (sim.simulatedBlock > 0L && (currentBlock - sim.simulatedBlock) > 2L) {
                _uiState.update {
                    it.copy(
                        flashExecuting = false,
                        flashSimulation = sim.copy(isSuccess = false, revertReason = "State moved >2 blocks (#${sim.simulatedBlock} → #$currentBlock). Tap Simulate again.")
                    )
                }
                return@launch
            }
            when (val tx = evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, sim.executorAddress, sim.calldataHex, BigInteger.ZERO, sim.gasLimit.takeIf { it.signum() > 0 })) {
                is EvmTxResult.Sent -> {
                    appendActivity(wallet.id, chainId, "Flash Loan", sim.routeSummary, TxStatus.PENDING, tx.txHash, "${chain.explorerBaseUrl}/tx/${tx.txHash}")
                    _uiState.update { it.copy(flashExecuting = false, walletActionMessage = "Flash tx sent: ${tx.txHash.take(14)}…", selectedTab = AppTab.ACTIVITY) }
                }
                is EvmTxResult.Error -> {
                    _uiState.update { it.copy(flashExecuting = false, flashSimulation = sim.copy(isSuccess = false, revertReason = tx.message)) }
                }
            }
        }
    }

    // ---------- Positions (Aave V3 / Spark / Morpho Blue reads + plain actions + approvals) ----------
    fun refreshPositions() {
        val wallet = _uiState.value.activeWallet ?: return
        val settings = _uiState.value.settings
        _uiState.update { it.copy(positionsLoading = true, positionsStatus = null) }
        viewModelScope.launch {
            val found = mutableListOf<LendingPosition>()
            // 1. Aave V3 / Spark on-chain reads
            ChainRegistry.CHAINS.filter { it.id in settings.enabledChainIds && it.family == ChainFamily.EVM }.forEach { ch ->
                val url = settings.rpcUrlFor(ch)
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        _uiState.update { it.copy(positionsStatus = "Sending aToken approve…") }
        viewModelScope.launch {
            val resData = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, poolAddress, FlashAbi.aaveGetReserveData(assetAddress)).getOrNull())
            val aToken = resData?.aTokenAddress ?: run {
                _uiState.update { it.copy(positionsStatus = "Could not resolve aToken address.") }
                return@launch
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        _uiState.update { it.copy(positionsStatus = "Sending approveDelegation…") }
        viewModelScope.launch {
            val resData = FlashAbi.decodeAaveReserveData(evmRpc.ethCall(url, poolAddress, FlashAbi.aaveGetReserveData(assetAddress)).getOrNull())
            val vDebt = resData?.variableDebtTokenAddress ?: run {
                _uiState.update { it.copy(positionsStatus = "Could not resolve variableDebtToken address.") }
                return@launch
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        val amountRaw = amountHuman.toBigDecimalOrNull()?.multiply(BigDecimal.TEN.pow(decimals))?.toBigInteger() ?: return
        _uiState.update { it.copy(positionsStatus = "Sending $action…") }
        viewModelScope.launch {
            if (action == "Supply" || action == "Repay") {
                evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, assetAddress, TradeAbi.erc20Approve(poolAddress, amountRaw))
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        val amtBd = amountHuman.toBigDecimalOrNull()
        if (amtBd == null || amtBd.signum() <= 0) {
            _uiState.update { it.copy(walletActionMessage = "Enter a valid positive amount.") }
            return
        }
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = null) }
        viewModelScope.launch {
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
        viewModelScope.launch {
            val res = when {
                chain.family == ChainFamily.SOLANA -> aggregators.fetchJupiterQuote(tIn.address, tOut.address, raw, tOut.decimals)
                chain.id == "rh" -> runCatching {
                    val url = _uiState.value.settings.rpcUrlFor(chain)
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Simulating Solana transfer…") }
        viewModelScope.launch {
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
        val url = _uiState.value.settings.rpcUrlFor(chain)
        _uiState.update { it.copy(walletBusy = true, walletActionMessage = "Building & simulating swap…") }
        viewModelScope.launch {
            if (chain.family == ChainFamily.SOLANA) {
                val seedPhrase = vault.getSeedPhrase(wallet.id)
                if (seedPhrase.isNullOrBlank()) {
                    _uiState.update { it.copy(walletBusy = false, walletActionMessage = "Solana swaps require a seed-phrase wallet.") }
                    return@launch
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
                return@launch
            }
            val pk = vault.getPrivateKey(wallet.id) ?: run {
                _uiState.update { it.copy(walletBusy = false, walletActionMessage = "No EVM private key found.") }
                return@launch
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
                            evmRpc.sendSignedTransaction(chain, url, pk, wallet.evmAddress, tIn.address, TradeAbi.erc20Approve(tx.approvalSpender, raw))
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
        if (pending.isEmpty()) return
        viewModelScope.launch {
            val updated = _uiState.value.activity.map { rec ->
                if (rec.status != TxStatus.PENDING) return@map rec
                val ch = ChainRegistry.chainById(rec.chainId)
                val url = _uiState.value.settings.rpcUrlFor(ch)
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
