package com.nabil.ponslauncher.ui.navigation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nabil.ponslauncher.data.AppTab
import com.nabil.ponslauncher.data.FeeRecipientSupport
import com.nabil.ponslauncher.data.WalletImportType
import com.nabil.ponslauncher.ui.components.AddWalletSheet
import com.nabil.ponslauncher.ui.components.LinkApiKeySheet
import com.nabil.ponslauncher.ui.components.WalletQuickSwitcherSheet
import com.nabil.ponslauncher.ui.screens.CreatorScreen
import com.nabil.ponslauncher.ui.screens.HomeScreen
import com.nabil.ponslauncher.ui.screens.LaunchProgressFullScreenDialog
import com.nabil.ponslauncher.ui.screens.LaunchpadScreen
import com.nabil.ponslauncher.ui.screens.NetworkAndKeysScreen
import com.nabil.ponslauncher.ui.screens.SendSheet
import com.nabil.ponslauncher.ui.screens.SettingsScreen
import com.nabil.ponslauncher.ui.screens.SwapDialog
import com.nabil.ponslauncher.ui.screens.TradeDialog
import com.nabil.ponslauncher.ui.screens.TokenDetailScreen
import com.nabil.ponslauncher.ui.screens.WalletDetailScreen
import com.nabil.ponslauncher.ui.screens.WalletsScreen
import com.nabil.ponslauncher.ui.state.PonsViewModel
import com.nabil.ponslauncher.ui.theme.PonsLauncherTheme

private data class NavRouteKey(
    val tab: AppTab,
    val tokenId: String?,
    val showWallets: Boolean,
    val walletDetailId: String?,
    val showNetworkKeys: Boolean
)

@Composable
fun PonsApp(vm: PonsViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        vm.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    val copyWithFeedback: (String, String) -> Unit = { value, message ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("pons_copy", value))
        vm.emitMessage(message)
    }

    PonsLauncherTheme(
        themeMode = state.settings.themeMode,
        dynamicColor = state.settings.dynamicColor,
        accentPreset = state.settings.accentPreset,
        listDensity = state.settings.listDensity
    ) {
        val showingSubScreen = state.selectedToken != null ||
            state.showWalletsScreen ||
            state.selectedWalletDetail != null ||
            state.showNetworkKeysScreen

        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!showingSubScreen) {
                    NavigationBar(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = state.selectedTab == tab
                            val icon = when (tab) {
                                AppTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
                                AppTab.LAUNCHPAD -> if (selected) Icons.Rounded.RocketLaunch else Icons.Outlined.RocketLaunch
                                AppTab.CREATOR -> if (selected) Icons.Rounded.AccountBalanceWallet else Icons.Outlined.AccountBalanceWallet
                                AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { vm.selectTab(tab) },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val routeKey = NavRouteKey(
                    tab = state.selectedTab,
                    tokenId = state.selectedToken?.id,
                    showWallets = state.showWalletsScreen,
                    walletDetailId = state.selectedWalletDetail?.id,
                    showNetworkKeys = state.showNetworkKeysScreen
                )

                AnimatedContent(
                    targetState = routeKey,
                    transitionSpec = {
                        val enteringSub = (targetState.tokenId != null && initialState.tokenId == null) ||
                            (targetState.walletDetailId != null && initialState.walletDetailId == null) ||
                            (targetState.showWallets && !initialState.showWallets) ||
                            (targetState.showNetworkKeys && !initialState.showNetworkKeys)
                        val leavingSub = (targetState.tokenId == null && initialState.tokenId != null) ||
                            (targetState.walletDetailId == null && initialState.walletDetailId != null) ||
                            (!targetState.showWallets && initialState.showWallets) ||
                            (!targetState.showNetworkKeys && initialState.showNetworkKeys)
                        when {
                            enteringSub -> (slideInHorizontally(tween(220)) { it / 4 } + fadeIn(tween(180))) togetherWith fadeOut(tween(140))
                            leavingSub -> fadeIn(tween(180)) togetherWith (slideOutHorizontally(tween(210)) { it / 4 } + fadeOut(tween(150)))
                            else -> fadeIn(tween(150)) togetherWith fadeOut(tween(110))
                        }
                    },
                    label = "screen_transition"
                ) { key ->
                    val token = key.tokenId?.let { id -> state.tokens.firstOrNull { it.id == id } }
                    val walletDetail = key.walletDetailId?.let { id -> state.walletById(id) }

                    when {
                        token != null -> TokenDetailScreen(
                            token = token,
                            explorerBaseUrl = state.settings.explorerUrl,
                            focusEarnings = state.detailFocusEarnings,
                            feeRecipientSupport = state.feeRecipientSupportByToken[token.id] ?: FeeRecipientSupport.UNKNOWN,
                            onBack = vm::closeTokenDetail,
                            onCopy = copyWithFeedback,
                            onToggleBuyback = { vm.toggleBuyback(token.id) },
                            onReleaseBuyback = { vm.releaseVestedBuyback(token.id) },
                            onSelectPriceRange = { range -> vm.loadTokenOhlcv(token.id, range) },
                            onChangeRecipient = { addr -> vm.updateFeeRecipient(token.id, addr) },
                            onRelaunch = { vm.relaunchFromToken(token) }
                        )
                        walletDetail != null -> {
                            val idx = state.wallets.indexOfFirst { it.id == walletDetail.id }
                            WalletDetailScreen(
                                wallet = walletDetail,
                                isActive = walletDetail.id == state.activeWallet?.id,
                                ethUsdPrice = state.ethUsdPrice,
                                explorerBaseUrl = state.settings.explorerUrl,
                                activity = state.walletActivity.filter { it.walletId == walletDetail.id },
                                canMoveUp = idx > 0,
                                canMoveDown = idx in 0 until state.wallets.lastIndex,
                                onBack = vm::closeWalletDetail,
                                onSetActive = { vm.setActiveWallet(walletDetail.id) },
                                onRename = { vm.renameWallet(walletDetail.id, it) },
                                onUpdateAvatar = { e, c -> vm.updateWalletAvatar(walletDetail.id, e, c) },
                                onLinkOrReplaceKey = { vm.openLinkKeySheet(walletDetail.id) },
                                onUnlinkKey = { vm.unlinkApiKey(walletDetail.id) },
                                onMoveUp = { vm.moveWalletById(walletDetail.id, -1) },
                                onMoveDown = { vm.moveWalletById(walletDetail.id, 1) },
                                onRemove = { vm.removeWallet(walletDetail.id) },
                                onRevealSecret = {
                                    if (walletDetail.importType == WalletImportType.SEED) {
                                        vm.revealWalletSeedPhrase(walletDetail.id)
                                    } else {
                                        vm.revealWalletPrivateKey(walletDetail.id)
                                    }
                                },
                                onRevealApiKey = { vm.revealWalletApiKey(walletDetail.id) },
                                onCopy = copyWithFeedback
                            )
                        }
                        key.showWallets -> WalletsScreen(
                            state = state,
                            onBack = vm::closeWalletsScreen,
                            onRefresh = vm::refreshWalletsQuota,
                            onSetActive = { vm.setActiveWallet(it) },
                            onOpenDetail = vm::openWalletDetail,
                            onOpenLinkKey = vm::openLinkKeySheet,
                            onOpenAddWallet = { vm.setShowAddWalletSheet(true) },
                            onMoveWallet = vm::moveWallet,
                            onToggleAutoSwitch = { enabled ->
                                vm.updateSettings { it.copy(autoSwitchWalletOnExhausted = enabled) }
                            },
                            onCopy = copyWithFeedback
                        )
                        key.showNetworkKeys -> NetworkAndKeysScreen(
                            settings = state.settings,
                            onBack = vm::closeNetworkKeysScreen,
                            onUpdateSettings = vm::updateSettings,
                            onAddAlchemyRpc = vm::addAlchemyRpc,
                            onAddCustomRpc = vm::addCustomRpc,
                            onSetActiveRpc = vm::setActiveRpc,
                            onTestRpc = vm::testRpc,
                            onEditRpc = vm::editRpc,
                            onDeleteRpc = vm::deleteRpc,
                            onAddOtherKey = vm::addOtherApiKey,
                            onUpdateOtherKey = vm::updateOtherApiKey,
                            onDeleteOtherKey = vm::deleteOtherApiKey,
                            onCopy = copyWithFeedback,
                            onEmitMessage = vm::emitMessage
                        )
                        else -> when (key.tab) {
                            AppTab.HOME -> HomeScreen(
                                state = state,
                                onSelectFilter = vm::setHomeFilter,
                                onSearchChange = vm::setHomeSearch,
                                onRefresh = vm::refreshHome,
                                onRetryError = vm::retryHomeError,
                                onOpenToken = { id -> vm.openTokenDetail(id, focusEarnings = false) },
                                onOpenWalletSwitcher = { vm.setShowQuickWalletSwitcher(true) },
                                onGoToLaunchpad = { vm.selectTab(AppTab.LAUNCHPAD) },
                                onOpenTrade = vm::openTrade
                            )
                            AppTab.LAUNCHPAD -> LaunchpadScreen(
                                state = state,
                                onNameChange = vm::updateDraftName,
                                onTickerChange = vm::updateDraftTicker,
                                onLogoPicked = vm::updateDraftLogo,
                                onPairSelect = vm::updateDraftPair,
                                onToggleFavoritePair = vm::toggleFavoritePair,
                                onTaxChange = vm::updateDraftTax,
                                onBuybackChange = vm::updateDraftBuyback,
                                onToggleAutoRelaunch = vm::setAutoRelaunchOnExpired,
                                onSocialsChange = vm::updateDraftSocials,
                                onClearDraft = vm::clearDraft,
                                onSaveTemplate = vm::saveCurrentAsTemplate,
                                onApplyTemplate = vm::applyTemplate,
                                onPreviewSimulation = vm::runPreviewSimulation,
                                onLaunchNow = vm::launchTokenNow,
                                onOpenGlobalWalletSwitcher = { vm.setShowQuickWalletSwitcher(true) },
                                onSelectActiveWallet = { vm.setActiveWallet(it) },
                                onOpenAddWallet = { vm.setShowAddWalletSheet(true) },
                                onRefreshPairs = { vm.refreshQuoteAssets(force = true) },
                                onEmitMessage = vm::emitMessage
                            )
                            AppTab.CREATOR -> CreatorScreen(
                                state = state,
                                onRefresh = vm::refreshCreator,
                                onSelectPeriod = vm::setEarningsPeriod,
                                onClaimAll = vm::claimAllFees,
                                onClaimAsset = vm::claimEscrowAsset,
                                onReleaseBuyback = vm::releaseVestedBuyback,
                                onOpenTokenEarnings = { id -> vm.openTokenDetail(id, focusEarnings = true) },
                                onChangeRecipient = vm::updateFeeRecipient,
                                onCopy = copyWithFeedback,
                                onOpenWalletSwitcher = { vm.setShowQuickWalletSwitcher(true) },
                                onOpenAddWallet = { vm.setShowAddWalletSheet(true) },
                                onSend = vm::openSend,
                                onSwap = { addr -> vm.openSwap(from = addr) },
                                onRefreshHoldings = vm::refreshHoldingsNow
                            )
                            AppTab.SETTINGS -> SettingsScreen(
                                state = state,
                                onUpdateSettings = vm::updateSettings,
                                onOpenWalletsScreen = vm::openWalletsScreen,
                                onOpenNetworkKeysScreen = vm::openNetworkKeysScreen,
                                onOpenWalletSwitcher = { vm.setShowQuickWalletSwitcher(true) },
                                onSetThemeMode = vm::setThemeMode,
                                onSetDynamicColor = vm::setDynamicColor,
                                onSetAccentPreset = vm::setAccentPreset,
                                onSetDensity = vm::setListDensity,
                                onClearCache = vm::clearCache,
                                onBuildConfigJson = vm::buildConfigExportJson,
                                onImportConfigJson = vm::importConfigJson,
                                onBuildHistoryCsv = vm::buildHistoryExportCsv,
                                onEmitMessage = vm::emitMessage
                            )
                        }
                    }
                }
            }
        }

        // Global quick wallet switcher sheet (from top bar on all 4 tabs)
        if (state.showQuickWalletSwitcher) {
            val active = state.activeWallet
            val switcherSubtitle = active?.let { w ->
                if (w.quota.isLoaded) "Active: ${w.nickname} · ${w.shortCounter} launches left"
                else "Active: ${w.nickname}"
            } ?: "Select a wallet"
            WalletQuickSwitcherSheet(
                title = "Switch active wallet",
                subtitle = switcherSubtitle,
                wallets = state.wallets,
                selectedWalletId = state.activeWallet?.id,
                onSelectWallet = { vm.setActiveWallet(it) },
                onAddWallet = { vm.setShowAddWalletSheet(true) },
                onDismiss = { vm.setShowQuickWalletSwitcher(false) }
            )
        }

        // Global Add wallet sheet (seed phrase with BIP-39 autocomplete + private key)
        if (state.showAddWalletSheet) {
            AddWalletSheet(
                defaultNickname = "Wallet ${state.wallets.size + 1}",
                existingAddresses = state.wallets.map { it.address }.toSet(),
                onAddWallet = { nickname, address, importType, wordCount, emoji, color, preview, rawSecret, _, apiKey ->
                    vm.addImportedWallet(
                        nickname = nickname,
                        address = address,
                        importType = importType,
                        wordCount = wordCount,
                        maskedPreview = preview,
                        rawSecret = rawSecret,
                        avatarEmoji = emoji,
                        avatarColorHex = color,
                        optionalApiKey = apiKey
                    )
                },
                onOpenExisting = { addr ->
                    val existing = state.wallets.firstOrNull { it.address.equals(addr, ignoreCase = true) }
                    vm.setShowAddWalletSheet(false)
                    if (existing != null) vm.openWalletDetail(existing.id)
                },
                onDismiss = { vm.setShowAddWalletSheet(false) }
            )
        }

        // Link / Replace API key sheet
        state.linkKeyForWalletId?.let { walletId ->
            state.walletById(walletId)?.let { targetWallet ->
                LinkApiKeySheet(
                    wallet = targetWallet,
                    onSave = { rawKey -> vm.linkApiKeyToWallet(walletId, rawKey) },
                    onDismiss = { vm.openLinkKeySheet(null) }
                )
            }
        }

        TradeDialog(
            state = state.trade,
            explorerBaseUrl = state.settings.explorerUrl,
            onClose = vm::closeTrade,
            onSide = vm::setTradeSide,
            onAmount = vm::setTradeAmount,
            onSlippage = vm::setTradeSlippage,
            onMax = vm::setTradeMax,
            onSubmit = vm::executeTrade,
            onSwapInstead = vm::swapInsteadOfTrade
        )

        SwapDialog(
            state = state.swap,
            explorerBaseUrl = state.settings.explorerUrl,
            onClose = vm::closeSwap,
            onPicker = vm::setSwapPicker,
            onPickerQuery = vm::setSwapPickerQuery,
            onPick = vm::pickSwapAsset,
            onFlip = vm::flipSwap,
            onAmount = vm::setSwapAmount,
            onSlippage = vm::setSwapSlippage,
            onMax = vm::setSwapMax,
            onSubmit = vm::executeSwapRoute
        )

        SendSheet(
            state = state.send,
            explorerBaseUrl = state.settings.explorerUrl,
            onDismiss = vm::closeSend,
            onSelectAsset = vm::setSendAsset,
            onCustomToken = vm::setSendCustomToken,
            onRecipient = vm::setSendRecipient,
            onAmount = vm::setSendAmount,
            onMax = vm::setSendMax,
            onSend = vm::executeSend
        )

        LaunchProgressFullScreenDialog(
            state = state.launchProgress,
            onCopy = copyWithFeedback,
            onViewToken = vm::viewLaunchedTokenFromProgress,
            onLaunchAnother = { vm.dismissLaunchProgress(clearDraftForAnother = true) },
            onClose = { vm.dismissLaunchProgress(clearDraftForAnother = false) }
        )
    }
}
