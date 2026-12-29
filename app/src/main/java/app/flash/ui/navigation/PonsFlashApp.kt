package app.flash.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import app.flash.data.AppTab
import app.flash.ui.components.FlashHeader
import app.flash.ui.screens.ActivityScreen
import app.flash.ui.screens.DiscoverScreen
import app.flash.ui.screens.FlashScreen
import app.flash.ui.screens.PositionsScreen
import app.flash.ui.screens.SettingsScreen
import app.flash.ui.screens.WalletScreen
import app.flash.ui.state.FlashViewModel
import app.flash.ui.state.SettingsPage
import app.flash.ui.theme.PonsFlashTheme
import app.flash.util.CrashReporter
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Activity
import top.yukonga.miuix.kmp.icon.symbol.Compass
import top.yukonga.miuix.kmp.icon.symbol.Flashlight
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.symbol.toImageVector

@Composable
fun PonsFlashApp(viewModel: FlashViewModel) {
    // Collect on the main thread: ViewModel updates state from IO, and collecting there raced Compose measure/layout in UI tests.
    val state by viewModel.uiState.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)

    LaunchedEffect(state.selectedTab, state.settingsOpen, state.settingsPage) {
        CrashReporter.currentScreen = if (state.settingsOpen) "Settings/${state.settingsPage.name}" else state.selectedTab.name
    }

    BackHandler(enabled = state.settingsOpen) {
        if (state.settingsPage == SettingsPage.HOME) viewModel.setSettingsOpen(false)
        else viewModel.setSettingsPage(SettingsPage.HOME)
    }

    PonsFlashTheme(themeMode = state.settings.themeMode) {
        Scaffold(
            topBar = { FlashHeader(state = state, viewModel = viewModel) },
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
