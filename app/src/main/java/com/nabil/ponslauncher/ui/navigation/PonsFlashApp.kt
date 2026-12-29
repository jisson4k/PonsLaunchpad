package com.nabil.ponslauncher.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nabil.ponslauncher.R
import com.nabil.ponslauncher.data.AppTab
import com.nabil.ponslauncher.ui.screens.ActivityScreen
import com.nabil.ponslauncher.ui.screens.DiscoverScreen
import com.nabil.ponslauncher.ui.screens.FlashScreen
import com.nabil.ponslauncher.ui.screens.PositionsScreen
import com.nabil.ponslauncher.ui.screens.SettingsScreen
import com.nabil.ponslauncher.ui.screens.WalletScreen
import com.nabil.ponslauncher.ui.state.FlashViewModel
import com.nabil.ponslauncher.ui.theme.PonsFlashTheme
import com.nabil.ponslauncher.util.CrashReporter
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Activity
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Compass
import top.yukonga.miuix.kmp.icon.symbol.Flashlight
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.symbol.toImageVector

@Composable
fun PonsFlashApp(viewModel: FlashViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.selectedTab, state.settingsOpen) {
        CrashReporter.currentScreen = if (state.settingsOpen) "Settings" else state.selectedTab.name
    }

    if (state.settingsOpen) {
        BackHandler { viewModel.setSettingsOpen(false) }
    }

    PonsFlashTheme(themeMode = state.settings.themeMode) {
        Scaffold(
            topBar = {
                SmallTopAppBar(
                    title = if (state.settingsOpen) stringResource(R.string.title_settings)
                    else when (state.selectedTab) {
                        AppTab.DISCOVER -> stringResource(R.string.tab_discover)
                        AppTab.FLASH -> stringResource(R.string.tab_flash)
                        AppTab.POSITIONS -> stringResource(R.string.tab_positions)
                        AppTab.WALLET -> stringResource(R.string.tab_wallet)
                        AppTab.ACTIVITY -> stringResource(R.string.tab_activity)
                    },
                    navigationIcon = {
                        if (state.settingsOpen) {
                            IconButton(onClick = { viewModel.setSettingsOpen(false) }) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                    contentDescription = "Back"
                                )
                            }
                        }
                    },
                    actions = {
                        if (!state.settingsOpen) {
                            IconButton(onClick = { viewModel.setSettingsOpen(true) }) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Settings.toImageVector(),
                                    contentDescription = stringResource(R.string.title_settings)
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!state.settingsOpen) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val icon = when (tab) {
                                AppTab.DISCOVER -> MiuixIcons.Symbol.Compass
                                AppTab.FLASH -> MiuixIcons.Symbol.Flashlight
                                AppTab.POSITIONS -> MiuixIcons.Symbol.Layers
                                AppTab.WALLET -> MiuixIcons.Symbol.Wallet
                                AppTab.ACTIVITY -> MiuixIcons.Symbol.Activity
                            }
                            NavigationBarItem(
                                selected = state.selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = icon.toImageVector(),
                                label = tab.label,
                                modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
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
                if (state.settingsOpen) {
                    SettingsScreen(state = state, viewModel = viewModel)
                } else {
                    when (state.selectedTab) {
                        AppTab.DISCOVER -> DiscoverScreen(state = state, viewModel = viewModel)
                        AppTab.FLASH -> FlashScreen(state = state, viewModel = viewModel)
                        AppTab.POSITIONS -> PositionsScreen(state = state, viewModel = viewModel)
                        AppTab.WALLET -> WalletScreen(state = state, viewModel = viewModel)
                        AppTab.ACTIVITY -> ActivityScreen(state = state, viewModel = viewModel)
                    }
                }
            }
        }
    }
}
