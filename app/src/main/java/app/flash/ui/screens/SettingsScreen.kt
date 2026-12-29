package app.flash.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.flash.crypto.ChainRegistry
import app.flash.crypto.LoanSizing
import app.flash.data.ApiKeySummary
import app.flash.data.AppThemeMode
import app.flash.data.ChainConfigResolver
import app.flash.data.ChainFamily
import app.flash.data.ChainOverride
import app.flash.data.ChainSpec
import app.flash.data.FlashSettings
import app.flash.data.MultiChainWallet
import app.flash.data.ScanSizes
import app.flash.scanner.ScanSourceRegistry
import app.flash.ui.components.SafeDropdown
import app.flash.ui.components.formatUsd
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
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

@Composable
fun SettingsScreen(state: FlashUiState, viewModel: FlashViewModel) {
    when (state.settingsPage) {
        SettingsPage.HOME -> SettingsHome(state, viewModel)
        SettingsPage.WALLETS -> WalletsPage(state, viewModel)
        SettingsPage.WALLET_DETAIL -> WalletDetailPage(state, viewModel)
        SettingsPage.CONTRACTS -> ContractsPage(state, viewModel)
        SettingsPage.CHAINS -> ChainsPage(state, viewModel)
        SettingsPage.LENDERS -> LendersPage(state, viewModel)
        SettingsPage.API_KEYS -> ApiKeysPage(state, viewModel)
        SettingsPage.APP_ICON -> AppIconPage(state, viewModel)
        SettingsPage.APPEARANCE -> AppearancePage(state, viewModel)
        SettingsPage.DIAGNOSTICS -> DiagnosticsPage(state, viewModel)
        SettingsPage.ABOUT -> AboutPage(state, viewModel)
    }
}

@Composable
private fun PageColumn(tag: String, content: @Composable () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(tag),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) { item { content() } }
}

@Composable
private fun MessageLine(state: FlashUiState) {
    state.walletEditMessage?.let {
        Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.testTag("settings_message"))
    }
}

// ---------------------------------------------------------------- HOME

@Composable
private fun SettingsHome(state: FlashUiState, viewModel: FlashViewModel) {
    val cards = listOf(
        Triple(SettingsPage.WALLETS, "Wallets", "${state.wallets.size} wallet(s) · create, import, rename, switch, back up, remove"),
        Triple(SettingsPage.CONTRACTS, "Contracts and Deploy", "The only place to deploy FlashExecutor (one tap per wallet and chain)"),
        Triple(SettingsPage.CHAINS, "Chains", "Global scan defaults and per-chain overrides with effective values"),
        Triple(SettingsPage.LENDERS, "Lenders and DEX sources", "Verified flash lenders and DEX quote sources per chain"),
        Triple(SettingsPage.API_KEYS, "API keys", "Encrypted keys (masked) for Jupiter, 1inch, 0x, Birdeye, Helius, Alchemy"),
        Triple(SettingsPage.APP_ICON, "App icon", "Navy, Silver, Midnight, Ice"),
        Triple(SettingsPage.APPEARANCE, "Appearance", "Theme and loan size presets"),
        Triple(SettingsPage.DIAGNOSTICS, "Diagnostics", "Last crash with Copy and Clear, RPC latency tests"),
        Triple(SettingsPage.ABOUT, "About", "Version, verified addresses, disabled features")
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { MessageLine(state) }
        items(cards.size) { idx ->
            val (page, title, summary) = cards[idx]
            Card(
                modifier = Modifier.fillMaxWidth().clickable { viewModel.setSettingsPage(page) }.testTag("settings_card_${page.name.lowercase()}"),
                insideMargin = PaddingValues(14.dp)
            ) {
                Column {
                    Text(title, style = MiuixTheme.textStyles.headline2)
                    Text(summary, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- WALLETS

@Composable
private fun WalletsPage(state: FlashUiState, viewModel: FlashViewModel) {
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var nicknameText by remember { mutableStateOf("") }
    PageColumn("settings_wallets") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MessageLine(state)
            state.wallets.forEach { w ->
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                (if (w.id == state.activeWallet?.id) "● " else "") + w.nickname,
                                style = MiuixTheme.textStyles.headline2,
                                color = if (w.id == state.activeWallet?.id) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("wallet_row_${w.id}")
                            )
                            Text(
                                "EVM ${middleEllipsis(w.evmAddress, 6, 4)}" +
                                    (if (w.solanaAddress.isNotBlank()) " · SOL ${middleEllipsis(w.solanaAddress, 4, 4)}" else "") +
                                    (if (w.suiAddress.isNotBlank()) " · SUI ${middleEllipsis(w.suiAddress, 4, 4)}" else ""),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (w.id != state.activeWallet?.id) {
                                TextButton(text = "Make active", onClick = { viewModel.switchWallet(w.id) }, modifier = Modifier.testTag("wallet_make_active"))
                            }
                            TextButton(text = "Open", onClick = { viewModel.setSettingsPage(SettingsPage.WALLET_DETAIL, w.id) }, modifier = Modifier.testTag("wallet_open_${w.id}"))
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.createNewWallet("")
                    },
                    modifier = Modifier.testTag("settings_wallet_create")
                ) { Text("Create wallet", color = MiuixTheme.colorScheme.onPrimary) }
                Button(
                    onClick = { nicknameText = ""; importText = ""; showImport = true },
                    modifier = Modifier.testTag("settings_wallet_import")
                ) { Text("Import wallet", color = MiuixTheme.colorScheme.onPrimary) }
            }
            Text(
                "Each wallet has its own settings page: name, addresses per family, per-chain deploy status, backup and remove. Switching updates every tab and the header at once.",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }
    if (showImport) {
        OverlayDialog(show = true, title = "Import wallet", onDismissRequest = { showImport = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(value = nicknameText, onValueChange = { nicknameText = it }, label = "Wallet name (blank = Imported Wallet)", modifier = Modifier.fillMaxWidth().testTag("wallet_nickname_input"))
                TextField(value = importText, onValueChange = { importText = it }, label = "12/24-word seed OR 64-hex EVM key", modifier = Modifier.fillMaxWidth().testTag("wallet_import_input"))
                Text("Private-key import derives EVM only. A seed phrase derives EVM, Solana and Sui.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = "Cancel", onClick = { showImport = false })
                    Button(
                        onClick = {
                            val trimmed = importText.trim()
                            if (trimmed.contains(" ")) viewModel.importSeedWallet(trimmed, nicknameText) else viewModel.importPrivateKeyWallet(trimmed, nicknameText)
                            importText = ""
                            showImport = false
                        },
                        modifier = Modifier.testTag("wallet_import_submit")
                    ) { Text("Import", color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
        }
    }
}

@Composable
private fun WalletDetailPage(state: FlashUiState, viewModel: FlashViewModel) {
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    val wallet = state.wallets.firstOrNull { it.id == state.walletSettingsId } ?: state.activeWallet
    if (wallet == null) {
        PageColumn("settings_wallet_detail") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No wallet selected.", style = MiuixTheme.textStyles.body2)
                Button(onClick = { viewModel.setSettingsPage(SettingsPage.WALLETS) }) { Text("Back to wallets", color = MiuixTheme.colorScheme.onPrimary) }
            }
        }
        return
    }
    var nameText by remember(wallet.id, wallet.nickname) { mutableStateOf(wallet.nickname) }
    // A plain scrollable column (not a lazy list): every address row, deploy line and button is always composed,
    // so accessibility services and UI tests see all of them without scrolling first.
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("settings_wallet_detail").padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        run {
            MessageLine(state)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(value = nameText, onValueChange = { nameText = it }, label = "Wallet name", modifier = Modifier.weight(1f).testTag("wallet_name_input"))
                Button(onClick = { viewModel.renameWallet(wallet.id, nameText) }, modifier = Modifier.testTag("wallet_name_save")) {
                    Text("Rename", color = MiuixTheme.colorScheme.onPrimary)
                }
            }
            if (wallet.id != state.activeWallet?.id) {
                Button(onClick = { viewModel.switchWallet(wallet.id) }, modifier = Modifier.fillMaxWidth().testTag("wallet_switch_button")) {
                    Text("Make this the active wallet", color = MiuixTheme.colorScheme.onPrimary)
                }
            } else {
                Text("Active wallet — shown in the header and used by every tab.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
            }

            SmallTitle(text = "Addresses (never editable)")
            FamilyAddressRow("EVM", wallet.evmAddress, "${ChainRegistry.chainById("eth").explorerBaseUrl}/address/${wallet.evmAddress}", onCopy = {
                clipboard.setText(AnnotatedString(wallet.evmAddress))
            }, onOpen = { uri.openUri("${ChainRegistry.chainById("eth").explorerBaseUrl}/address/${wallet.evmAddress}") }, tag = "wallet_addr_evm")
            if (wallet.solanaAddress.isNotBlank()) {
                FamilyAddressRow("Solana", wallet.solanaAddress, "https://solscan.io/account/${wallet.solanaAddress}", onCopy = {
                    clipboard.setText(AnnotatedString(wallet.solanaAddress))
                }, onOpen = { uri.openUri("https://solscan.io/account/${wallet.solanaAddress}") }, tag = "wallet_addr_sol")
            } else {
                Text("Solana: not derived (private-key import is EVM only).", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            if (wallet.suiAddress.isNotBlank()) {
                FamilyAddressRow("Sui", wallet.suiAddress, "https://suiscan.xyz/mainnet/account/${wallet.suiAddress}", onCopy = {
                    clipboard.setText(AnnotatedString(wallet.suiAddress))
                }, onOpen = { uri.openUri("https://suiscan.xyz/mainnet/account/${wallet.suiAddress}") }, tag = "wallet_addr_sui")
            } else {
                Text("Sui: not derived (private-key import is EVM only).", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }

            SmallTitle(text = "Per-chain deploy status")
            ChainRegistry.CHAINS.forEach { ch ->
                val status = deployStatusLine(state, wallet, ch)
                Text("${ch.name}: $status", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }

            SmallTitle(text = "Backup and remove")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(text = "Export seed phrase", onClick = { viewModel.revealSeedFor(wallet.id) }, modifier = Modifier.testTag("wallet_export_seed"))
                TextButton(text = "Remove wallet", onClick = { viewModel.removeWallet(wallet.id) }, modifier = Modifier.testTag("wallet_remove_button"))
            }
            TextButton(text = "Back to wallets", onClick = { viewModel.setSettingsPage(SettingsPage.WALLETS) })
        }
    }
    state.revealedSeedWords?.let { seed ->
        OverlayDialog(show = true, title = "Seed phrase backup", onDismissRequest = { viewModel.clearRevealedSeed() }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text(seed, style = MiuixTheme.textStyles.body1, modifier = Modifier.testTag("seed_phrase_text"))
                Text("Save this offline. Keys stay only on this device.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = "Copy", onClick = { clipboard.setText(AnnotatedString(seed)) })
                    Button(onClick = { viewModel.clearRevealedSeed() }, modifier = Modifier.testTag("seed_close_button")) {
                        Text("Close", color = MiuixTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyAddressRow(label: String, address: String, explorerUrl: String, onCopy: () -> Unit, onOpen: () -> Unit, tag: String) {
    Row(modifier = Modifier.fillMaxWidth().testTag(tag), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(middleEllipsis(address, 10, 6), style = MiuixTheme.textStyles.body2)
        }
        TextButton(text = "Copy", onClick = onCopy)
        TextButton(text = "Explorer", onClick = onOpen)
    }
}

private fun deployStatusLine(state: FlashUiState, wallet: MultiChainWallet, chain: ChainSpec): String = when (chain.family) {
    ChainFamily.SOLANA, ChainFamily.SUI -> "No contract needed"
    ChainFamily.EVM -> {
        val exec = state.executorsByChain["${wallet.id}_${chain.id}"]
        when {
            !exec.isNullOrBlank() -> "Deployed $exec"
            state.deployInProgressChainId == chain.id -> "Deploying…"
            else -> "Not deployed"
        }
    }
}

// ---------------------------------------------------------------- CONTRACTS & DEPLOY

@Composable
private fun ContractsPage(state: FlashUiState, viewModel: FlashViewModel) {
    val uri = LocalUriHandler.current
    val wallet = state.activeWallet
    PageColumn("settings_contracts") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MessageLine(state)
            if (wallet == null) {
                Text("No wallet yet. Create or import one in Wallets first.", style = MiuixTheme.textStyles.body2)
                Button(onClick = { viewModel.setSettingsPage(SettingsPage.WALLETS) }) { Text("Go to Wallets", color = MiuixTheme.colorScheme.onPrimary) }
            } else {
                Text("Wallet: ${wallet.nickname} · ${middleEllipsis(wallet.evmAddress, 10, 6)} · owner and profit beneficiary of every FlashExecutor", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Button(
                    onClick = { viewModel.deployAllSupportedChains() },
                    enabled = !state.walletBusy,
                    modifier = Modifier.fillMaxWidth().testTag("deploy_all_button")
                ) { Text("Deploy on all supported chains", color = MiuixTheme.colorScheme.onPrimary) }

                ChainRegistry.CHAINS.forEach { ch ->
                    val exec = state.executorFor(ch.id)
                    val deploying = state.deployInProgressChainId == ch.id
                    val supported = state.hasExecutorBytecode && state.executorBytecodeHashOk
                    Card(modifier = Modifier.fillMaxWidth().testTag("deploy_row_${ch.id}"), insideMargin = PaddingValues(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(ch.name, style = MiuixTheme.textStyles.headline2)
                                Text(
                                    text = when {
                                        ch.family != ChainFamily.EVM -> "No contract needed"
                                        deploying -> "Deploying…"
                                        !exec.isNullOrBlank() -> "Deployed"
                                        !supported -> "Not supported"
                                        else -> "Not deployed"
                                    },
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = when {
                                        ch.family != ChainFamily.EVM -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        deploying -> MiuixTheme.colorScheme.primary
                                        !exec.isNullOrBlank() -> MiuixTheme.colorScheme.primary
                                        !supported -> MiuixTheme.colorScheme.error
                                        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    },
                                    modifier = Modifier.testTag("deploy_status_${ch.id}")
                                )
                            }
                            when (ch.family) {
                                ChainFamily.SOLANA -> Text("Solana flash loans use Kamino/MarginFi directly. No contract is deployed.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                ChainFamily.SUI -> Text("Sui flash loans use Move PTBs. No contract is deployed.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                ChainFamily.EVM -> {
                                    if (!supported) {
                                        Text(
                                            if (!state.hasExecutorBytecode) "Not supported: FlashExecutor bytecode is missing from this build." else "Not supported: bytecode SHA-256 check failed.",
                                            style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error
                                        )
                                    } else if (!exec.isNullOrBlank()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(middleEllipsis(exec, 10, 6), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.weight(1f).testTag("deploy_addr_${ch.id}"))
                                            TextButton(text = "Explorer", onClick = { uri.openUri("${ch.explorerBaseUrl}/address/$exec") })
                                            TextButton(text = "Allowlist", onClick = { viewModel.refreshAllowlistStatus(ch.id) })
                                            TextButton(text = "Allow all", onClick = { viewModel.allowAllTargetsOnExecutor(ch.id) })
                                        }
                                        val allow = state.allowlistStatusByChain[ch.id].orEmpty()
                                        if (allow.isNotEmpty()) {
                                            val blocked = allow.filterValues { !it }.keys
                                            Text(
                                                if (blocked.isEmpty()) "All ${allow.size} constructor targets are allowlisted."
                                                else "Blocked targets: ${blocked.joinToString { middleEllipsis(it, 6, 4) }}",
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = if (blocked.isEmpty()) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    if (exec.isNullOrBlank() && supported) {
                                        val gas = state.deployGasByChain[ch.id]
                                        Text(
                                            text = "Gas estimate: ${gas ?: "tap Estimate"}. Constructor allowlist: ${ChainRegistry.allowlistedTargetsForChain(ch.id).size} verified lenders/routers.",
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = { viewModel.deployFlashExecutor(ch.id) },
                                                enabled = !state.walletBusy,
                                                modifier = Modifier.testTag("deploy_button_${ch.id}")
                                            ) { Text("Deploy", color = MiuixTheme.colorScheme.onPrimary) }
                                            TextButton(text = "Estimate gas", onClick = { viewModel.estimateExecutorDeployGas(ch.id) }, modifier = Modifier.testTag("deploy_estimate_${ch.id}"))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- CHAINS (global + per-chain overrides)

@Composable
private fun ChainsPage(state: FlashUiState, viewModel: FlashViewModel) {
    val settings = state.settings
    var loanText by remember(settings.loanSizeUsd) { mutableStateOf(settings.loanSizeUsd.toString()) }
    var minNetText by remember(settings.minProfitUsd) { mutableStateOf(settings.minProfitUsd.toString()) }
    var slipText by remember(settings.defaultSlippagePct) { mutableStateOf(settings.defaultSlippagePct.toString()) }
    var selectedChainId by remember { mutableStateOf<String?>(null) }
    PageColumn("settings_chains") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MessageLine(state)
            SmallTitle(text = "Global defaults (apply to every chain)")
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(value = loanText, onValueChange = { loanText = it }, label = "Loan size USD", modifier = Modifier.weight(1f).testTag("chain_global_loan"))
                        TextField(value = minNetText, onValueChange = { minNetText = it }, label = "Min net USD", modifier = Modifier.weight(1f).testTag("chain_global_minnet"))
                    }
                    TextField(value = slipText, onValueChange = { slipText = it }, label = "Slippage %", modifier = Modifier.fillMaxWidth().testTag("chain_global_slip"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto-refresh ${settings.autoRefreshSec}s · depth ${settings.scanDepth}", style = MiuixTheme.textStyles.footnote1, modifier = Modifier.weight(1f))
                        TextButton(text = "−5s", onClick = { viewModel.setAutoRefreshSec(settings.autoRefreshSec - 5) })
                        TextButton(text = "+5s", onClick = { viewModel.setAutoRefreshSec(settings.autoRefreshSec + 5) })
                        TextButton(text = "−depth", onClick = { viewModel.setScanDepth(settings.scanDepth - 1) })
                        TextButton(text = "+depth", onClick = { viewModel.setScanDepth(settings.scanDepth + 1) })
                    }
                    Button(
                        onClick = {
                            val loan = loanText.trim().toDoubleOrNull()
                            val minNet = minNetText.trim().toDoubleOrNull()
                            val slip = slipText.trim().toDoubleOrNull()
                            if (loan == null || loan <= 0.0 || minNet == null || minNet < 0.0 || slip == null || slip <= 0.0) {
                                viewModel.flashMessage("Enter a positive loan size and slippage, and a non-negative min net.")
                            } else {
                                viewModel.setLoanSize(loan)
                                viewModel.updateDefaults(slip, minNet)
                                viewModel.flashMessage("Global defaults saved: loan ${ScanSizes.format(loan)} · min net ${ScanSizes.format(minNet)} · slip $slip%")
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("chain_global_save")
                    ) { Text("Save global defaults", color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
            SmallTitle(text = "Per-chain overrides (a set override wins over the global default)")
            ChainRegistry.CHAINS.forEach { ch ->
                val eff = ChainConfigResolver.effective(settings, ch.id)
                val ov = settings.chainOverrides[ch.id] ?: ChainOverride()
                Card(modifier = Modifier.fillMaxWidth().clickable { selectedChainId = if (selectedChainId == ch.id) null else ch.id }.testTag("chain_row_${ch.id}"), insideMargin = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${ch.name} (${ch.family.name})", style = MiuixTheme.textStyles.headline2)
                        Text(
                            "Effective: ${if (eff.enabled) "on" else "off"} · loan ${ScanSizes.format(eff.loanSizeUsd)} · min ${ScanSizes.format(eff.minNetUsd)} · slip ${eff.slippagePct}% · depth ${eff.scanDepth} · ${eff.autoRefreshSec}s · gas cap ${eff.maxGasGwei?.let { "$it gwei" } ?: "none"}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.testTag("chain_effective_${ch.id}")
                        )
                        if (!ChainConfigResolver.isAllGlobal(ov)) {
                            Text("Has overrides: ${overrideSummary(ov)}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                        }
                    }
                }
                if (selectedChainId == ch.id) {
                    ChainOverrideEditor(ch, settings, ov, viewModel)
                }
            }
        }
    }
}

private fun overrideSummary(o: ChainOverride): String = listOfNotNull(
    o.enabled?.let { "enabled=$it" },
    o.loanSizeUsd?.let { "loan=${ScanSizes.format(it)}" },
    o.minNetUsd?.let { "minNet=${ScanSizes.format(it)}" },
    o.slippagePct?.let { "slip=$it%" },
    o.maxGasGwei?.let { "gasCap=$it gwei" },
    o.autoRefreshSec?.let { "refresh=${it}s" },
    o.scanDepth?.let { "depth=$it" },
    o.lendersAllowed?.let { "lenders=${it.size}" },
    o.dexSourcesAllowed?.let { "sources=${it.size}" }
).joinToString(" · ").ifBlank { "none" }

@Composable
private fun ChainOverrideEditor(chain: ChainSpec, settings: FlashSettings, ov: ChainOverride, viewModel: FlashViewModel) {
    var useEnabled by remember(chain.id, ov) { mutableStateOf(ov.enabled == null) }
    var enabledVal by remember(chain.id, ov) { mutableStateOf(ov.enabled ?: (chain.id in settings.enabledChainIds)) }
    var useLoan by remember(chain.id, ov) { mutableStateOf(ov.loanSizeUsd == null) }
    var loanText by remember(chain.id, ov) { mutableStateOf((ov.loanSizeUsd ?: settings.loanSizeUsd).toString()) }
    var useMinNet by remember(chain.id, ov) { mutableStateOf(ov.minNetUsd == null) }
    var minNetText by remember(chain.id, ov) { mutableStateOf((ov.minNetUsd ?: settings.minProfitUsd).toString()) }
    var useSlip by remember(chain.id, ov) { mutableStateOf(ov.slippagePct == null) }
    var slipText by remember(chain.id, ov) { mutableStateOf((ov.slippagePct ?: settings.defaultSlippagePct).toString()) }
    var useGasCap by remember(chain.id, ov) { mutableStateOf(ov.maxGasGwei == null) }
    var gasCapText by remember(chain.id, ov) { mutableStateOf(ov.maxGasGwei?.toString().orEmpty()) }
    var useRefresh by remember(chain.id, ov) { mutableStateOf(ov.autoRefreshSec == null) }
    var refreshText by remember(chain.id, ov) { mutableStateOf((ov.autoRefreshSec ?: settings.autoRefreshSec).toString()) }
    var useDepth by remember(chain.id, ov) { mutableStateOf(ov.scanDepth == null) }
    var depthText by remember(chain.id, ov) { mutableStateOf((ov.scanDepth ?: settings.scanDepth).toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    Card(modifier = Modifier.fillMaxWidth().testTag("chain_editor_${chain.id}"), insideMargin = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Override for ${chain.name} (per-field 'Use global default')", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
            OverrideField("Enabled", useEnabled, { useEnabled = it }, valueSummary = if (enabledVal) "on" else "off", hasValue = true, onToggleValue = { enabledVal = !enabledVal })
            OverrideField("Loan size USD", useLoan, { useLoan = it }, valueText = loanText, onValueText = { loanText = it }, globalText = ScanSizes.format(settings.loanSizeUsd))
            OverrideField("Min net USD", useMinNet, { useMinNet = it }, valueText = minNetText, onValueText = { minNetText = it }, globalText = ScanSizes.format(settings.minProfitUsd))
            OverrideField("Slippage %", useSlip, { useSlip = it }, valueText = slipText, onValueText = { slipText = it }, globalText = settings.defaultSlippagePct.toString())
            OverrideField("Max gas gwei", useGasCap, { useGasCap = it }, valueText = gasCapText, onValueText = { gasCapText = it }, globalText = "no cap")
            OverrideField("Auto-refresh seconds", useRefresh, { useRefresh = it }, valueText = refreshText, onValueText = { refreshText = it }, globalText = "${settings.autoRefreshSec}s")
            OverrideField("Scan depth (pairs per chain)", useDepth, { useDepth = it }, valueText = depthText, onValueText = { depthText = it }, globalText = settings.scanDepth.toString())
            error?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error) }
            val eff = ChainConfigResolver.effective(settings, chain.id)
            Text(
                "Effective now: ${if (eff.enabled) "on" else "off"} · loan ${ScanSizes.format(eff.loanSizeUsd)} · min ${ScanSizes.format(eff.minNetUsd)} · slip ${eff.slippagePct}% · depth ${eff.scanDepth} · ${eff.autoRefreshSec}s",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.testTag("chain_editor_effective_${chain.id}")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val loan = if (useLoan) null else loanText.trim().toDoubleOrNull()
                        val minNet = if (useMinNet) null else minNetText.trim().toDoubleOrNull()
                        val slip = if (useSlip) null else slipText.trim().toDoubleOrNull()
                        val gasCap = if (useGasCap) null else gasCapText.trim().toDoubleOrNull()
                        val refresh = if (useRefresh) null else refreshText.trim().toIntOrNull()
                        val depth = if (useDepth) null else depthText.trim().toIntOrNull()
                        when {
                            !useLoan && (loan == null || loan <= 0.0) -> error = "Loan size must be positive."
                            !useMinNet && (minNet == null || minNet < 0.0) -> error = "Min net must be non-negative."
                            !useSlip && (slip == null || slip <= 0.0 || slip > 25.0) -> error = "Slippage must be between 0 and 25 %."
                            !useGasCap && (gasCap == null || gasCap <= 0.0) -> error = "Max gas must be positive."
                            !useRefresh && (refresh == null || refresh !in 5..600) -> error = "Auto-refresh must be 5 to 600 seconds."
                            !useDepth && (depth == null || depth !in 1..12) -> error = "Scan depth must be 1 to 12."
                            else -> {
                                error = null
                                viewModel.setChainOverride(
                                    chain.id,
                                    ChainOverride(
                                        enabled = if (useEnabled) null else enabledVal,
                                        loanSizeUsd = loan,
                                        minNetUsd = minNet,
                                        slippagePct = slip,
                                        maxGasGwei = gasCap,
                                        autoRefreshSec = refresh,
                                        scanDepth = depth,
                                        lendersAllowed = ov.lendersAllowed,
                                        dexSourcesAllowed = ov.dexSourcesAllowed
                                    )
                                )
                                viewModel.flashMessage("${chain.name} override saved.")
                            }
                        }
                    },
                    modifier = Modifier.testTag("chain_override_save")
                ) { Text("Save override", color = MiuixTheme.colorScheme.onPrimary) }
                TextButton(
                    text = "Use global for all",
                    onClick = {
                        viewModel.resetChainOverride(chain.id)
                        viewModel.flashMessage("${chain.name} now uses the global defaults.")
                    },
                    modifier = Modifier.testTag("chain_override_reset")
                )
            }
        }
    }
}

@Composable
private fun OverrideField(
    label: String,
    useGlobal: Boolean,
    onUseGlobal: (Boolean) -> Unit,
    globalText: String? = null,
    valueText: String? = null,
    onValueText: ((String) -> Unit)? = null,
    valueSummary: String? = null,
    hasValue: Boolean = false,
    onToggleValue: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SwitchPreference(
            title = label,
            summary = if (useGlobal) "Use global default (${globalText ?: valueSummary ?: "on"})" else "Override: use the value below",
            checked = useGlobal,
            onCheckedChange = onUseGlobal
        )
        if (!useGlobal) {
            if (valueText != null && onValueText != null) {
                TextField(value = valueText, onValueChange = onValueText, label = label, modifier = Modifier.fillMaxWidth())
            } else if (hasValue && onToggleValue != null) {
                TextButton(text = "Value: ${valueSummary ?: ""} (tap to switch)", onClick = onToggleValue)
            }
        }
    }
}

// ---------------------------------------------------------------- LENDERS & DEX SOURCES

@Composable
private fun LendersPage(state: FlashUiState, viewModel: FlashViewModel) {
    val settings = state.settings
    PageColumn("settings_lenders") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MessageLine(state)
            Text("Only live-verified lenders and quote sources are listed. Unverified ones stay visible and off with the reason.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            ChainRegistry.CHAINS.forEach { ch ->
                val eff = ChainConfigResolver.effective(settings, ch.id)
                val ov = settings.chainOverrides[ch.id] ?: ChainOverride()
                Card(modifier = Modifier.fillMaxWidth().testTag("lenders_card_${ch.id}"), insideMargin = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(ch.name, style = MiuixTheme.textStyles.headline2)
                        val lenders = ChainRegistry.lendersForChain(ch.id)
                        if (lenders.isEmpty()) {
                            Text("No verified flash lender on this chain yet.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        lenders.forEach { l ->
                            val allowed = l.verified && l.feeBps != null && (eff.lendersAllowed == null || l.id in eff.lendersAllowed)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${l.name} · ${if (l.verified) (l.feeBps?.let { "$it bps" } ?: "fee not published") else "not verified: ${l.verificationNote}"}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = if (l.verified) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (l.verified && l.feeBps != null) {
                                    TextButton(
                                        text = if (allowed) "Allowed ●" else "Blocked",
                                        onClick = {
                                            val verified = lenders.filter { it.verified && it.feeBps != null }.map { it.id }.toSet()
                                            val next = if (ov.lendersAllowed == null) verified - l.id else {
                                                val n = (ov.lendersAllowed.filter { it != l.id }).toSet()
                                                if (n.containsAll(verified - l.id)) null else n
                                            }
                                            viewModel.setChainOverride(ch.id, ov.copy(lendersAllowed = next?.takeIf { it.isNotEmpty() }))
                                        },
                                        modifier = Modifier.testTag("lender_toggle_${l.id}")
                                    )
                                }
                            }
                        }
                        if (ch.family == ChainFamily.EVM) {
                            val sources = ScanSourceRegistry.ALL_EVM
                            sources.forEach { s ->
                                val available = ch.chainId in setOf(1L, 10L, 56L, 137L, 8453L, 42161L, 43114L) || (s.id == "kyber" && ch.kyberChainSlug.isNotBlank())
                                val allowed = eff.dexSourcesAllowed == null || s.id in eff.dexSourcesAllowed
                                val note = when {
                                    s.id == "odos" -> ""
                                    s.id == "1inch" || s.id == "0x" -> if (!available) "not on this chain" else if (state.apiKeys.firstOrNull { it.serviceId == (if (s.id == "1inch") "oneinch" else "zerox") }?.present == true) "key set" else "needs API key"
                                    s.id == "kyber" && ch.kyberChainSlug.isBlank() -> "no KyberSwap route on this chain"
                                    else -> "public endpoint"
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("DEX: ${s.name} · $note", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.weight(1f))
                                    if (available) {
                                        TextButton(
                                            text = if (allowed) "Allowed ●" else "Blocked",
                                            onClick = {
                                                val all = ScanSourceRegistry.evmSourcesFor(ch) { id -> state.apiKeys.firstOrNull { it.serviceId == id }?.takeIf { it.present }?.serviceId }.map { it.id }.toSet()
                                                val current = eff.dexSourcesAllowed ?: all
                                                val next = if (allowed) current - s.id else current + s.id
                                                viewModel.setChainOverride(ch.id, ov.copy(dexSourcesAllowed = if (next == all) null else next.takeIf { it.isNotEmpty() }))
                                            },
                                            modifier = Modifier.testTag("source_toggle_${ch.id}_${s.id}")
                                        )
                                    }
                                }
                            }
                        }
                        if (ch.family == ChainFamily.SOLANA) {
                            Text("DEX: Jupiter v1 (keyed api.jup.ag with key, else public lite host). Direct Raydium/Orca/Meteora/Phoenix quote APIs are not verified, so they are off.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        if (ch.family == ChainFamily.SUI) {
                            Text("DEX: none verified. Cetus, DeepBook v3, Turbos and Aftermath are off for scanning.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Disabled quote sources and why", style = MiuixTheme.textStyles.headline2)
                    Text("Odos: the official hosted API shut down on July 30, 2026. The key is stored only and never sent.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text("Birdeye: token prices come from CoinGecko in this build. The key is stored only.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text("Direct Uniswap v2/v3/v4, Aerodrome/Velodrome, Curve, Raydium, Orca, Meteora, Phoenix, Cetus, DeepBook v3, Turbos, Aftermath quotes: no verified public quote endpoint was found for this build, so no route is claimed for them.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- API KEYS

@Composable
private fun ApiKeysPage(state: FlashUiState, viewModel: FlashViewModel) {
    var editingKey by remember { mutableStateOf<ApiKeySummary?>(null) }
    var keyInput by remember { mutableStateOf("") }
    PageColumn("settings_api_keys") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MessageLine(state)
            Text("Keys are encrypted with Android Keystore, shown masked, excluded from backups, and only sent to their own provider. Empty key = public endpoint (or provider off when it requires a key).", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            state.apiKeys.forEach { svc ->
                Card(modifier = Modifier.fillMaxWidth().testTag("api_key_row_${svc.serviceId}"), insideMargin = PaddingValues(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(svc.name, style = MiuixTheme.textStyles.body2)
                            Text(svc.features, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Text(
                                text = if (svc.present) "Key: ${svc.masked} · Mode: ${if (svc.wired) "keyed" else "stored only"}" else "Not set · Mode: ${if (svc.wired) "public endpoint" else "off (stored only)"}",
                                style = MiuixTheme.textStyles.footnote1,
                                color = if (svc.present) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        TextButton(text = if (svc.present) "Edit" else "Add", onClick = { editingKey = svc; keyInput = "" }, modifier = Modifier.testTag("api_key_edit_${svc.serviceId}"))
                        if (svc.present) {
                            TextButton(text = "Delete", onClick = { viewModel.deleteApiKey(svc.serviceId); viewModel.flashMessage("${svc.name} key deleted") }, modifier = Modifier.testTag("api_key_delete_${svc.serviceId}"))
                        }
                    }
                }
            }
        }
    }
    editingKey?.let { svc ->
        OverlayDialog(show = true, title = "${svc.name} API key", onDismissRequest = { editingKey = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text(svc.features, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                TextField(value = keyInput, onValueChange = { keyInput = it }, label = svc.hint, modifier = Modifier.fillMaxWidth().testTag("api_key_input"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = "Cancel", onClick = { editingKey = null })
                    TextButton(text = "Delete", onClick = { viewModel.deleteApiKey(svc.serviceId); editingKey = null; viewModel.flashMessage("${svc.name} key deleted") })
                    Button(
                        onClick = {
                            val clean = keyInput.trim()
                            if (clean.isEmpty()) viewModel.flashMessage("Enter a key before saving.")
                            else {
                                viewModel.saveApiKey(svc.serviceId, clean)
                                viewModel.flashMessage("${svc.name} key saved")
                                editingKey = null
                            }
                        },
                        modifier = Modifier.testTag("api_key_save")
                    ) { Text("Save", color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- APP ICON

@Composable
private fun AppIconPage(state: FlashUiState, viewModel: FlashViewModel) {
    val current = AppIconManager.variantFor(state.settings.appIconVariant)
    PageColumn("settings_app_icon") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MessageLine(state)
            Text("Current icon: ${current.label}", style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.primary, modifier = Modifier.testTag("app_icon_current"))
            AppIconManager.VARIANTS.forEach { v ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.setAppIcon(v.id) }.testTag("app_icon_tile_${v.id}"),
                    insideMargin = PaddingValues(14.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(v.label, style = MiuixTheme.textStyles.headline2)
                        Text(if (v.id == current.id) "● Current" else "Tap to use", style = MiuixTheme.textStyles.footnote1, color = if (v.id == current.id) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
            Text("Your launcher may take a few seconds to update the icon.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

// ---------------------------------------------------------------- APPEARANCE

@Composable
private fun AppearancePage(state: FlashUiState, viewModel: FlashViewModel) {
    PageColumn("settings_appearance") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(modifier = Modifier.fillMaxWidth()) {
                SafeDropdown(
                    title = "Theme",
                    items = AppThemeMode.entries.map { it.label },
                    selectedIndex = AppThemeMode.entries.indexOf(state.settings.themeMode).coerceAtLeast(0),
                    onSelect = { idx -> AppThemeMode.entries.getOrNull(idx)?.let { viewModel.setThemeMode(it) } },
                    modifier = Modifier.testTag("settings_theme_dropdown")
                )
            }
            SmallTitle(text = "Loan size presets")
            Text("Current loan size: ${LoanSizing.formatPreset(state.settings.loanSizeUsd)}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.testTag("loan_size_current"))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                LoanSizing.PRESETS_USD.take(4).forEach { p ->
                    TextButton(
                        text = if (state.settings.loanSizeUsd == p) "● ${LoanSizing.formatPreset(p)}" else LoanSizing.formatPreset(p),
                        onClick = { viewModel.setLoanSize(p) },
                        modifier = Modifier.testTag("loan_preset_${p.toInt()}")
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                LoanSizing.PRESETS_USD.drop(4).forEach { p ->
                    TextButton(
                        text = if (state.settings.loanSizeUsd == p) "● ${LoanSizing.formatPreset(p)}" else LoanSizing.formatPreset(p),
                        onClick = { viewModel.setLoanSize(p) },
                        modifier = Modifier.testTag("loan_preset_${p.toInt()}")
                    )
                }
            }
            Text("Exact scan settings (sizes, min net, depth, auto-refresh) live in Discover › Scanner dashboard. Appearance only changes the look and the manual builder's preset size.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

// ---------------------------------------------------------------- DIAGNOSTICS

@Composable
private fun DiagnosticsPage(state: FlashUiState, viewModel: FlashViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var lastCrash by remember { mutableStateOf(runCatching { CrashReporter.read(context) }.getOrNull()) }
    var crashMessage by remember { mutableStateOf<String?>(null) }
    PageColumn("settings_diagnostics") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("last_crash_card")) {
                    Text("Last crash", style = MiuixTheme.textStyles.headline2)
                    Text("Uncaught exceptions are saved to an app-private file. Nothing is uploaded.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    val crash = lastCrash
                    if (crash == null) {
                        Text("No crash recorded.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    } else {
                        Text(crash.lineSequence().take(8).joinToString("\n"), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        crashMessage?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(text = "Copy", onClick = {
                                runCatching { clipboard.setText(AnnotatedString(crash)) }
                                crashMessage = "Crash report copied"
                            }, modifier = Modifier.testTag("last_crash_copy"))
                            TextButton(text = "Clear", onClick = {
                                runCatching { CrashReporter.clear(context) }
                                lastCrash = null
                                crashMessage = null
                            }, modifier = Modifier.testTag("last_crash_clear"))
                        }
                    }
                }
            }
            SmallTitle(text = "RPC endpoints and latency")
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChainRegistry.CHAINS.forEach { ch ->
                        val test = state.rpcTestResults[ch.id]
                        val statusText = when {
                            state.rpcTestingChainId == ch.id -> "Testing…"
                            test == null -> state.settings.rpcUrlFor(ch)
                            test.ok -> "${test.latencyMs}ms · ${test.blockOrSlot.orEmpty()}"
                            else -> "ERR: ${test.error}"
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ch.name, style = MiuixTheme.textStyles.body2)
                                Text(
                                    statusText,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = when {
                                        test?.ok == true -> MiuixTheme.colorScheme.primary
                                        test?.ok == false -> MiuixTheme.colorScheme.error
                                        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    }
                                )
                            }
                            TextButton(text = "Test", onClick = { viewModel.testChainRpc(ch) }, modifier = Modifier.testTag("rpc_test_${ch.id}"))
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- ABOUT

@Composable
private fun AboutPage(state: FlashUiState, viewModel: FlashViewModel) {
    var showAddressesViewer by remember { mutableStateOf(false) }
    PageColumn("settings_about") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Flash ${FlashSettings.APP_VERSION} (versionCode ${FlashSettings.VERSION_CODE})", style = MiuixTheme.textStyles.headline2, modifier = Modifier.testTag("about_version"))
            Text(
                "Non-custodial multi-chain flash loan and swap engine (EVM, Solana, Sui). Keys stay device-local in Android Keystore with one-tap signing. Real data only: no mock data, fake delays or placeholder numbers.",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(title = "Verified addresses (ADDRESSES.md)", summary = "Live on-chain verification log", onClick = { showAddressesViewer = true }, modifier = Modifier.testTag("settings_addresses_button"))
                }
            }
            SmallTitle(text = "Still disabled, with the honest reason")
            Text("• Pons v3 buy/sell on Robinhood Chain: trading hook check and router flow are not enabled in this build.\n• SPL token send with ATA creation, Sui send and Sui swap PTBs: not enabled end-to-end.\n• Live Kamino/MarginFi and DeepBook/Scallop flash broadcasts: transaction assembly is not wired.\n• Sui scanner: no verified DEX quote endpoint.\n• Odos: hosted API shut down July 30, 2026.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
    if (showAddressesViewer) {
        OverlayDialog(show = true, title = "ADDRESSES.md", onDismissRequest = { showAddressesViewer = false }) {
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                Text(state.addressesMarkdown, style = MiuixTheme.textStyles.footnote1)
            }
        }
    }
}
