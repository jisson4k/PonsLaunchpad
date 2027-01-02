package app.flash.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.flash.R
import app.flash.crypto.ApiKeyCatalog
import app.flash.crypto.ChainRegistry
import app.flash.data.AppThemeMode
import app.flash.ui.components.middleEllipsis
import app.flash.ui.state.FlashUiState
import app.flash.ui.state.FlashViewModel
import app.flash.ui.state.SettingsPage
import app.flash.util.AppIconManager
import app.flash.util.CrashReporter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SettingsScreen(state: FlashUiState, viewModel: FlashViewModel) {
    when (state.settingsPage) {
        SettingsPage.HOME -> SettingsHome(viewModel)
        SettingsPage.WALLETS -> SettingsWallets(state, viewModel)
        SettingsPage.WALLET_DETAIL -> SettingsWalletDetail(state, viewModel)
        SettingsPage.CONTRACTS -> SettingsContracts(state, viewModel)
        SettingsPage.AUTO_FLASH -> SettingsAutoFlash(state, viewModel)
        SettingsPage.NETWORK -> SettingsNetwork(state)
        SettingsPage.API_KEYS -> SettingsApiKeys(state, viewModel)
        SettingsPage.APP_ICON -> SettingsAppIcon(state, viewModel)
        SettingsPage.APPEARANCE -> SettingsAppearance(state, viewModel)
        SettingsPage.DIAGNOSTICS -> SettingsDiagnostics(state, viewModel)
        SettingsPage.ABOUT -> SettingsAbout(state)
    }
}

@Composable
private fun PageColumn(tag: String, content: @Composable () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(tag),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) { item { content() } }
}

@Composable
private fun SettingsHome(viewModel: FlashViewModel) {
    val cards = listOf(
        Triple("wallets", "Wallets", SettingsPage.WALLETS),
        Triple("contracts", "Contracts & Deploy", SettingsPage.CONTRACTS),
        Triple("auto_flash", "Auto Flash", SettingsPage.AUTO_FLASH),
        Triple("network", "Network", SettingsPage.NETWORK),
        Triple("api_keys", "API keys", SettingsPage.API_KEYS),
        Triple("app_icon", "App icon", SettingsPage.APP_ICON),
        Triple("appearance", "Appearance", SettingsPage.APPEARANCE),
        Triple("diagnostics", "Diagnostics", SettingsPage.DIAGNOSTICS),
        Triple("about", "About", SettingsPage.ABOUT)
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("settings_screen"),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(cards, key = { it.first }) { (tag, title, page) ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { viewModel.setSettingsPage(page) }.testTag("settings_card_$tag"),
                insideMargin = PaddingValues(14.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.onSurface)
                    Text("›", style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
    }
}

@Composable
private fun SettingsWallets(state: FlashUiState, viewModel: FlashViewModel) {
    PageColumn("settings_wallets") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.walletEditMessage?.let {
                Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
            }
            if (state.wallets.isEmpty()) {
                Text("No wallet yet", style = MiuixTheme.textStyles.body2)
            }
            state.wallets.forEach { w ->
                Card(modifier = Modifier.fillMaxWidth().testTag("wallet_row_${w.id}"), insideMargin = PaddingValues(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (w.id == state.activeWallet?.id) "● ${w.nickname}" else w.nickname, style = MiuixTheme.textStyles.headline2, maxLines = 1)
                            Text(middleEllipsis(w.evmAddress, 8, 6), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        if (w.id != state.activeWallet?.id) {
                            TextButton(text = "Make active", onClick = { viewModel.switchWallet(w.id) }, modifier = Modifier.testTag("wallet_make_active"))
                        }
                        TextButton(text = "Open", onClick = { viewModel.setSettingsPage(SettingsPage.WALLET_DETAIL, w.id) }, modifier = Modifier.testTag("wallet_open_detail"))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsWalletDetail(state: FlashUiState, viewModel: FlashViewModel) {
    val wallet = state.wallets.firstOrNull { it.id == state.walletSettingsId } ?: state.activeWallet ?: return
    val context = LocalContext.current
    var name by remember(wallet.id) { mutableStateOf(wallet.nickname) }
    PageColumn("settings_wallet_detail") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.walletEditMessage?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary) }
            TextField(value = name, onValueChange = { name = it }, label = "Wallet name", modifier = Modifier.fillMaxWidth().testTag("wallet_name_input"))
            TextButton(text = "Save name", onClick = { viewModel.renameWallet(wallet.id, name) }, modifier = Modifier.testTag("wallet_name_save"))
            Text("EVM", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(wallet.evmAddress, style = MiuixTheme.textStyles.footnote1, modifier = Modifier.testTag("wallet_addr_evm"))
            SmallTitle(text = "Contracts")
            ChainRegistry.CHAINS.filter { it.id in state.settings.enabledChainIds }.forEach { ch ->
                val exec = state.executorFor(ch.id)
                Row(
                    modifier = Modifier.fillMaxWidth().testTag("deploy_status_${ch.id}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(ch.name, style = MiuixTheme.textStyles.footnote1, modifier = Modifier.weight(1f))
                    if (exec != null) {
                        Text(
                            text = middleEllipsis(exec, 8, 4) + " ↗",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${ch.explorerBaseUrl}/address/$exec"))) }
                            }
                        )
                    } else {
                        Text(state.executorDiscovery[ch.id] ?: "Not deployed", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
            TextButton(text = "Back up seed phrase", onClick = { viewModel.revealSeedFor(wallet.id) }, modifier = Modifier.testTag("wallet_export_seed"))
            TextButton(text = "Remove wallet", onClick = { viewModel.removeWallet(wallet.id) }, modifier = Modifier.testTag("wallet_remove_button"))
        }
    }
    state.revealedSeedWords?.let { seed ->
        OverlayDialog(show = true, title = "Seed phrase backup", onDismissRequest = { viewModel.clearRevealedSeed() }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text(seed, style = MiuixTheme.textStyles.body1, modifier = Modifier.testTag("seed_phrase_text"))
                Button(onClick = { viewModel.clearRevealedSeed() }, modifier = Modifier.testTag("seed_close_button")) {
                    Text("Close", color = MiuixTheme.colorScheme.onPrimary)
                }
            }
        }
    }
}

@Composable
private fun SettingsContracts(state: FlashUiState, viewModel: FlashViewModel) {
    val context = LocalContext.current
    LaunchedEffect(state.activeWallet?.id) {
        ChainRegistry.CHAINS.filter { it.id in state.settings.enabledChainIds }.forEach { viewModel.estimateExecutorDeployGas(it.id) }
    }
    PageColumn("settings_contracts") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.walletEditMessage?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary) }
            if (!state.hasExecutorBytecode || !state.executorBytecodeHashOk) {
                Text("Executor bytecode missing from this build", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
            }
            Button(
                onClick = { viewModel.deployAllSupportedChains() },
                enabled = state.activeWallet != null && !state.walletBusy,
                modifier = Modifier.fillMaxWidth().testTag("deploy_all_button")
            ) { Text("Deploy on all enabled chains", color = MiuixTheme.colorScheme.onPrimary) }
            ChainRegistry.CHAINS.filter { it.id in state.settings.enabledChainIds }.forEach { ch ->
                val exec = state.executorFor(ch.id)
                Card(modifier = Modifier.fillMaxWidth().testTag("deploy_row_${ch.id}"), insideMargin = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(ch.name, style = MiuixTheme.textStyles.headline2, maxLines = 1)
                            if (exec != null) {
                                Text(
                                    text = "Deployed ↗",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${ch.explorerBaseUrl}/address/$exec"))) }
                                    }.testTag("deploy_status_${ch.id}")
                                )
                            } else {
                                Text(
                                    text = if (state.deployInProgressChainId == ch.id) "Deploying…" else "Not deployed",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.testTag("deploy_status_${ch.id}")
                                )
                            }
                        }
                        state.executorDiscovery[ch.id]?.let { note ->
                            if (exec != null) {
                                val ver = state.executorVersionByChain[ch.id]
                                val versionSuffix = if (ver != null) " · " + (if (ver >= 2) "v$ver" else "v1 (older)") else ""
                                Text(note + versionSuffix, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.testTag("executor_found_${ch.id}"))
                            }
                        }
                        val ver = state.executorVersionByChain[ch.id]
                        if (exec != null && ver != null && ver < app.flash.data.FlashSettings.CURRENT_EXECUTOR_VERSION) {
                            // Round 10 section 6.5: capabilities read from the deployed executor
                            // (executorVersion() + v4 callback selectors in the runtime bytecode).
                            val missing = app.flash.crypto.ExecutorCapabilities.missingFeatures(
                                ver,
                                state.executorSupportsV4ByChain[ch.id] == true
                            ).ifEmpty { listOf("newer executor") }
                            Text("Outdated (v$ver, current v${app.flash.data.FlashSettings.CURRENT_EXECUTOR_VERSION}; missing: ${missing.joinToString(", ")}). One tap sweeps leftovers and deploys the new one.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, maxLines = 3, modifier = Modifier.testTag("executor_older_${ch.id}"))
                            Button(
                                onClick = { viewModel.upgradeExecutor(ch.id) },
                                enabled = !state.walletBusy,
                                modifier = Modifier.fillMaxWidth().testTag("upgrade_executor_${ch.id}")
                            ) { Text("Upgrade executor", color = MiuixTheme.colorScheme.onPrimary) }
                        } else if (exec != null && ver != null) {
                            Text("Up to date (v$ver).", style = MiuixTheme.textStyles.footnote1, color = Color(0xFF2E9E5B), maxLines = 1)
                        }
                        state.deployGasByChain[ch.id]?.let {
                            Text("Est. cost: $it", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1)
                        }
                        if (exec == null) {
                            TextButton(
                                text = "Deploy",
                                onClick = { viewModel.deployFlashExecutor(ch.id) },
                                modifier = Modifier.testTag("deploy_button_${ch.id}")
                            )
                        } else {
                            Text(middleEllipsis(exec, 8, 6), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            val missing = state.missingRoutersByChain[ch.id].orEmpty()
                            if (missing.isNotEmpty()) {
                                Text("${missing.size} router(s) not allowed on this executor", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, maxLines = 1)
                                Button(
                                    onClick = { viewModel.allowRouters(ch.id) },
                                    enabled = !state.walletBusy,
                                    modifier = Modifier.fillMaxWidth().testTag("allow_routers_${ch.id}")
                                ) { Text("Allow routers (1 tx)", color = MiuixTheme.colorScheme.onPrimary) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsAutoFlash(state: FlashUiState, viewModel: FlashViewModel) {
    val s = state.settings
    var loanSize by remember(s.manualLoanSizeUsd) { mutableStateOf(s.manualLoanSizeUsd.toString()) }
    var slippageBps by remember(s.manualSlippageBps) { mutableStateOf(s.manualSlippageBps.toString()) }
    var minNet by remember(s.manualMinNetUsd) { mutableStateOf(s.manualMinNetUsd.toString()) }
    var message by remember { mutableStateOf<String?>(null) }
    PageColumn("settings_auto_flash") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchPreference(
                title = "Auto Flash master switch",
                summary = if (s.autoFlashEnabled) "ON · ${state.autoFlashArmedChains.size} chains armed" else "OFF (Stop)",
                checked = s.autoFlashEnabled,
                onCheckedChange = { viewModel.setAutoFlashEnabled(it) },
                modifier = Modifier.testTag("auto_flash_master_switch")
            )
            Text(
                "Auto Flash is ON by default on every chain that has a verified executor. Any net above \$0 after loan fee and gas is green and sent. One trade per chain at a time.",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            SmallTitle(text = "Manual mode")
            Text(
                "Manual: your loan size, slippage and optional min net, applied flash-wide. Auto: Flash picks loan size, slippage and sizing itself.",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            TextField(value = loanSize, onValueChange = { loanSize = it }, label = "Loan size (USD)", modifier = Modifier.fillMaxWidth().testTag("manual_loan_size"))
            TextField(value = slippageBps, onValueChange = { slippageBps = it }, label = "Slippage per leg (bps)", modifier = Modifier.fillMaxWidth().testTag("manual_slippage"))
            TextField(value = minNet, onValueChange = { minNet = it }, label = "Min net (USD, optional)", modifier = Modifier.fillMaxWidth().testTag("manual_min_net"))
            Button(
                onClick = {
                    val a = loanSize.toDoubleOrNull()
                    val b = slippageBps.toIntOrNull()
                    val c = minNet.toDoubleOrNull()
                    if (a == null || b == null || c == null || a <= 0.0 || b <= 0 || c < 0.0) {
                        message = "Enter a positive loan size, positive slippage bps and a non-negative min net."
                    } else {
                        viewModel.setManualExecution(a, b, c)
                        message = "Saved"
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("manual_save")
            ) { Text("Save manual settings", color = MiuixTheme.colorScheme.onPrimary) }
            message?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.testTag("auto_flash_message")) }
            Text("Gas spent today: $${String.format(java.util.Locale.US, "%.2f", state.dailyGasSpentUsd)}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            SwitchPreference(
                title = "Background mode",
                summary = if (s.backgroundMode) "Foreground notification on" else "off",
                checked = s.backgroundMode,
                onCheckedChange = { viewModel.setBackgroundMode(it) },
                modifier = Modifier.testTag("background_mode_switch")
            )
        }
    }
}

@Composable
private fun SettingsNetwork(state: FlashUiState) {
    // Round 11 section 1: per-chain feed status (WSS / polling, last block, age, endpoint).
    PageColumn("settings_network") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Block feed per chain", style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.onSurface)
            Text(
                "One sticky WebSocket per chain feeds new blocks and pool logs. When no head arrives for 2 blocks, the app polls eth_blockNumber over HTTP until the socket is back. A healthy socket is never rotated.",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            val feeds = state.cycleStats?.feedStatusByChain.orEmpty()
            ChainRegistry.CHAINS.filter { it.id != "rh" }.forEach { ch ->
                val enabled = ch.id in state.settings.enabledChainIds
                val status = feeds[ch.id] ?: if (enabled) "waiting for first cycle" else "off"
                Card(modifier = Modifier.fillMaxWidth().testTag("network_feed_${ch.id}"), insideMargin = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(ch.name, style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.onSurface)
                        Text(status, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.testTag("network_feed_status_${ch.id}"))
                    }
                }
            }
            if (state.slowReason.isNotBlank()) {
                Text("Slow network: ${state.slowReason}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun SettingsApiKeys(state: FlashUiState, viewModel: FlashViewModel) {
    var editingId by remember { mutableStateOf<String?>(null) }
    var keyText by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    PageColumn("settings_api_keys") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            message?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.testTag("api_key_message")) }
            state.apiKeys.forEach { k ->
                Card(modifier = Modifier.fillMaxWidth().testTag("api_key_row_${k.serviceId}"), insideMargin = PaddingValues(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(k.name, style = MiuixTheme.textStyles.headline2)
                        val mode = when {
                            !k.present -> if (k.wired) "public endpoint" else "off"
                            k.wired -> "keyed"
                            else -> "stored only"
                        }
                        Text(
                            text = (if (k.present) "Key: ${k.masked} · Mode: $mode" else "Mode: $mode"),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(text = "Edit", onClick = { editingId = k.serviceId; keyText = "" }, modifier = Modifier.testTag("api_key_edit_${k.serviceId}"))
                            TextButton(text = "Delete", onClick = { viewModel.deleteApiKey(k.serviceId); message = "${k.name} key deleted" }, modifier = Modifier.testTag("api_key_delete_${k.serviceId}"))
                        }
                    }
                }
            }
        }
    }
    editingId?.let { id ->
        val svc = ApiKeyCatalog.byId(id)
        OverlayDialog(show = true, title = "API key: ${svc?.name ?: id}", onDismissRequest = { editingId = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(value = keyText, onValueChange = { keyText = it }, label = "API key", modifier = Modifier.fillMaxWidth().testTag("api_key_input"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = "Cancel", onClick = { editingId = null })
                    Button(onClick = {
                        viewModel.saveApiKey(id, keyText)
                        editingId = null
                    }, modifier = Modifier.testTag("api_key_save")) { Text("Save", color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
        }
    }
}

@Composable
private fun SettingsAppIcon(state: FlashUiState, viewModel: FlashViewModel) {
    val variants = listOf("navy", "silver", "midnight", "ice")
    val current = AppIconManager.variantFor(state.settings.appIconVariant)
    PageColumn("settings_app_icon") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Current icon: ${current.label}", style = MiuixTheme.textStyles.body2, modifier = Modifier.testTag("current_icon_label"))
            variants.forEach { id ->
                val v = AppIconManager.variantFor(id)
                Card(modifier = Modifier.fillMaxWidth().clickable { viewModel.setAppIcon(id) }.testTag("app_icon_tile_$id"), insideMargin = PaddingValues(12.dp)) {
                    Text(v.label, style = MiuixTheme.textStyles.headline2)
                }
            }
            state.walletEditMessage?.let {
                Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.testTag("app_icon_message"))
            }
        }
    }
}

@Composable
private fun SettingsAppearance(state: FlashUiState, viewModel: FlashViewModel) {
    PageColumn("settings_appearance") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Theme", style = MiuixTheme.textStyles.headline2)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppThemeMode.entries.forEach { mode ->
                    val on = state.settings.themeMode == mode
                    TextButton(
                        text = if (on) "● ${mode.label}" else mode.label,
                        onClick = { viewModel.setThemeMode(mode) },
                        modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDiagnostics(state: FlashUiState, viewModel: FlashViewModel) {
    val context = LocalContext.current
    val crash = remember { CrashReporter.read(context) }
    PageColumn("settings_diagnostics") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(modifier = Modifier.fillMaxWidth().testTag("last_crash_card"), insideMargin = PaddingValues(12.dp)) {
                Text(
                    text = crash?.take(300) ?: "No crash recorded.",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            SmallTitle(text = "RPC checks")
            ChainRegistry.CHAINS.forEach { ch ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ch.name, style = MiuixTheme.textStyles.footnote1)
                        state.rpcTestResults[ch.id]?.let { r ->
                            Text(
                                if (r.ok) "${r.latencyMs ?: 0} ms · ${r.blockOrSlot ?: "ok"}" else (r.error ?: "failed"),
                                style = MiuixTheme.textStyles.footnote1,
                                color = if (r.ok) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                                maxLines = 1
                            )
                        }
                    }
                    TextButton(
                        text = if (state.rpcTestingChainId == ch.id) "…" else "Test",
                        onClick = { viewModel.testChainRpc(ch) },
                        modifier = Modifier.testTag("rpc_test_${ch.id}")
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsAbout(state: FlashUiState) {
    var showAddresses by remember { mutableStateOf(false) }
    PageColumn("settings_about") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Flash ${app.flash.data.FlashSettings.APP_VERSION} (versionCode ${app.flash.data.FlashSettings.VERSION_CODE})", style = MiuixTheme.textStyles.headline2, modifier = Modifier.testTag("about_version"))
            TextButton(
                text = stringResource(R.string.settings_addresses_viewer),
                onClick = { showAddresses = true },
                modifier = Modifier.testTag("settings_addresses_button")
            )
        }
    }
    if (showAddresses) {
        OverlayDialog(show = true, title = "Verified addresses", onDismissRequest = { showAddresses = false }) {
            LazyColumn(modifier = Modifier.fillMaxWidth().testTag("addresses_dialog"), contentPadding = PaddingValues(top = 8.dp)) {
                item { Text(state.addressesMarkdown, style = MiuixTheme.textStyles.footnote1) }
                item { TextButton(text = "Close", onClick = { showAddresses = false }, modifier = Modifier.testTag("addresses_close")) }
            }
        }
    }
}
