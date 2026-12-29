package com.nabil.ponslauncher.ui.screens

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.nabil.ponslauncher.R
import com.nabil.ponslauncher.crypto.ChainRegistry
import com.nabil.ponslauncher.crypto.LoanSizing
import com.nabil.ponslauncher.data.ApiKeySummary
import com.nabil.ponslauncher.data.AppThemeMode
import com.nabil.ponslauncher.data.ChainSpec
import com.nabil.ponslauncher.ui.components.SafeDropdown
import com.nabil.ponslauncher.ui.state.FlashUiState
import com.nabil.ponslauncher.ui.state.FlashViewModel
import com.nabil.ponslauncher.util.CrashReporter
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

/**
 * SETTINGS (opened via the top bar gear, not a bottom tab).
 * Appearance, flash defaults + USD loan size, enabled chains, API keys (encrypted), RPCs,
 * verification docs and the last crash report.
 */
@Composable
fun SettingsScreen(state: FlashUiState, viewModel: FlashViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var editingRpcChain by remember { mutableStateOf<ChainSpec?>(null) }
    var customRpcInput by remember { mutableStateOf("") }
    var showAddressesViewer by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var slippageText by remember(state.settings.defaultSlippagePct) {
        mutableStateOf(state.settings.defaultSlippagePct.toString())
    }
    var minProfitText by remember(state.settings.minProfitUsd) {
        mutableStateOf(state.settings.minProfitUsd.toString())
    }
    var loanSizeText by remember(state.settings.loanSizeUsd) {
        mutableStateOf(state.settings.loanSizeUsd.toString())
    }
    var loanError by remember { mutableStateOf<String?>(null) }
    var editingKey by remember { mutableStateOf<ApiKeySummary?>(null) }
    var keyInput by remember { mutableStateOf("") }
    var keyMessage by remember { mutableStateOf<String?>(null) }
    var lastCrash by remember { mutableStateOf(runCatching { CrashReporter.read(context) }.getOrNull()) }
    var crashMessage by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Appearance
        item { SmallTitle(text = stringResource(R.string.settings_section_appearance)) }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                SafeDropdown(
                    title = "Theme",
                    items = AppThemeMode.entries.map { it.label },
                    selectedIndex = AppThemeMode.entries.indexOf(state.settings.themeMode).coerceAtLeast(0),
                    onSelect = { idx -> AppThemeMode.entries.getOrNull(idx)?.let { viewModel.setThemeMode(it) } },
                    modifier = Modifier.testTag("settings_theme_dropdown")
                )
            }
        }

        // Defaults
        item { SmallTitle(text = stringResource(R.string.settings_section_defaults)) }
        item {
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = slippageText,
                            onValueChange = { slippageText = it },
                            label = stringResource(R.string.flash_slippage),
                            modifier = Modifier.weight(1f).testTag("settings_slippage_input")
                        )
                        TextField(
                            value = minProfitText,
                            onValueChange = { minProfitText = it },
                            label = stringResource(R.string.flash_min_profit),
                            modifier = Modifier.weight(1f).testTag("settings_min_profit_input")
                        )
                    }
                    Button(
                        onClick = {
                            val slip = slippageText.toDoubleOrNull()
                            val minP = minProfitText.toDoubleOrNull()
                            if (slip == null || minP == null || slip <= 0.0 || minP < 0.0) {
                                viewModel.setWalletMessageForSettings("Enter a positive slippage and a non-negative min profit.")
                            } else {
                                viewModel.updateDefaults(slip, minP)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("settings_defaults_save")
                    ) {
                        Text(stringResource(R.string.action_save), color = MiuixTheme.colorScheme.onPrimary)
                    }
                }
            }
        }

        // Loan size in USD
        item { SmallTitle(text = "Loan Size (USD)") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Default borrow size in Discover and Flash. Converted to a token amount with a live price; capped when the lender has less liquidity on chain.",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LoanSizing.PRESETS_USD.take(4).forEach { p ->
                            TextButton(
                                text = if (state.settings.loanSizeUsd == p) "● ${LoanSizing.formatPreset(p)}" else LoanSizing.formatPreset(p),
                                onClick = { loanSizeText = p.toString(); loanError = null; viewModel.setLoanSize(p) },
                                modifier = Modifier.testTag("loan_preset_${p.toInt()}")
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LoanSizing.PRESETS_USD.drop(4).forEach { p ->
                            TextButton(
                                text = if (state.settings.loanSizeUsd == p) "● ${LoanSizing.formatPreset(p)}" else LoanSizing.formatPreset(p),
                                onClick = { loanSizeText = p.toString(); loanError = null; viewModel.setLoanSize(p) },
                                modifier = Modifier.testTag("loan_preset_${p.toInt()}")
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = loanSizeText,
                            onValueChange = { loanSizeText = it; loanError = null },
                            label = "Custom loan size (USD)",
                            modifier = Modifier.weight(1f).testTag("loan_custom_input")
                        )
                        Button(
                            onClick = {
                                val usd = loanSizeText.trim().toDoubleOrNull()
                                if (usd == null || !usd.isFinite() || usd <= 0.0) {
                                    loanError = "Enter a positive USD amount."
                                } else {
                                    loanError = null
                                    viewModel.setLoanSize(usd)
                                }
                            },
                            modifier = Modifier.testTag("loan_custom_save")
                        ) {
                            Text("Save", color = MiuixTheme.colorScheme.onPrimary)
                        }
                    }
                    loanError?.let {
                        Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                    }
                    Text(
                        "Current loan size: ${LoanSizing.formatPreset(state.settings.loanSizeUsd)}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.testTag("loan_size_current")
                    )
                }
            }
        }

        // Enabled chains
        item { SmallTitle(text = stringResource(R.string.settings_section_chains)) }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ChainRegistry.CHAINS.forEach { ch ->
                        SwitchPreference(
                            title = ch.name,
                            summary = ch.family.name,
                            checked = ch.id in state.settings.enabledChainIds,
                            onCheckedChange = { checked -> viewModel.toggleChainEnabled(ch.id, checked) }
                        )
                    }
                }
            }
        }

        // API keys
        item { SmallTitle(text = "API Keys (encrypted)") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Stored encrypted with the Android Keystore, shown masked, excluded from backups, never logged, and sent only to that service. The public endpoint is used when no key is saved.",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    keyMessage?.let {
                        Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                    }
                    state.apiKeys.forEach { svc ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.testTag("api_key_row_${svc.serviceId}")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(svc.name, style = MiuixTheme.textStyles.body2)
                                    Text(svc.features, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    Text(
                                        text = if (svc.present) "Key: ${svc.masked}" else "Not set (public endpoint)",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = if (svc.present) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                TextButton(
                                    text = if (svc.present) "Edit" else "Add",
                                    onClick = { editingKey = svc; keyInput = ""; keyMessage = null },
                                    modifier = Modifier.testTag("api_key_edit_${svc.serviceId}")
                                )
                                if (svc.present) {
                                    TextButton(
                                        text = "Delete",
                                        onClick = {
                                            viewModel.deleteApiKey(svc.serviceId)
                                            keyMessage = "${svc.name} key deleted"
                                        },
                                        modifier = Modifier.testTag("api_key_delete_${svc.serviceId}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // RPCs with latency test
        item { SmallTitle(text = stringResource(R.string.settings_section_rpcs)) }
        item {
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChainRegistry.CHAINS.forEach { ch ->
                        val test = state.rpcTestResults[ch.id]
                        val statusText = when {
                            state.rpcTestingChainId == ch.id -> "Testing…"
                            test == null -> state.settings.rpcUrlFor(ch)
                            test.ok -> "${test.latencyMs}ms · ${test.blockOrSlot.orEmpty()}"
                            else -> "ERR: ${test.error}"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ch.name, style = MiuixTheme.textStyles.body2)
                                Text(
                                    text = statusText,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = when {
                                        test?.ok == true -> MiuixTheme.colorScheme.primary
                                        test?.ok == false -> MiuixTheme.colorScheme.error
                                        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    }
                                )
                            }
                            TextButton(
                                text = "Edit",
                                onClick = {
                                    customRpcInput = state.settings.customRpcByChain[ch.id].orEmpty()
                                    editingRpcChain = ch
                                }
                            )
                            TextButton(
                                text = "Test",
                                onClick = { viewModel.testChainRpc(ch) },
                                modifier = Modifier.testTag("rpc_test_${ch.id}")
                            )
                        }
                    }
                }
            }
        }

        // Verification & About
        item { SmallTitle(text = stringResource(R.string.settings_section_about)) }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(
                        title = stringResource(R.string.settings_addresses_viewer),
                        summary = "Live on-chain verification log",
                        onClick = { showAddressesViewer = true },
                        modifier = Modifier.testTag("settings_addresses_button")
                    )
                    ArrowPreference(
                        title = "Pons Flash",
                        summary = stringResource(R.string.settings_about_version),
                        onClick = { showAboutDialog = true },
                        modifier = Modifier.testTag("settings_about_button")
                    )
                }
            }
        }

        // Last crash
        item {
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("last_crash_card")) {
                    Text("Last crash", style = MiuixTheme.textStyles.headline2)
                    val crash = lastCrash
                    if (crash == null) {
                        Text(
                            "No crash recorded.",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    } else {
                        Text(
                            crash.lineSequence().take(8).joinToString("\n"),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        crashMessage?.let {
                            Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "Copy",
                                onClick = {
                                    runCatching { clipboard.setText(AnnotatedString(crash)) }
                                    crashMessage = "Crash report copied"
                                },
                                modifier = Modifier.testTag("last_crash_copy")
                            )
                            TextButton(
                                text = "Clear",
                                onClick = {
                                    runCatching { CrashReporter.clear(context) }
                                    lastCrash = null
                                    crashMessage = null
                                },
                                modifier = Modifier.testTag("last_crash_clear")
                            )
                        }
                    }
                }
            }
        }
    }

    editingKey?.let { svc ->
        OverlayDialog(
            show = true,
            title = "${svc.name} API key",
            onDismissRequest = { editingKey = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text(svc.features, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                TextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = svc.hint,
                    modifier = Modifier.fillMaxWidth().testTag("api_key_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { editingKey = null })
                    TextButton(text = "Delete", onClick = {
                        viewModel.deleteApiKey(svc.serviceId)
                        editingKey = null
                        keyMessage = "${svc.name} key deleted"
                    })
                    Button(
                        onClick = {
                            val clean = keyInput.trim()
                            if (clean.isEmpty()) {
                                keyMessage = "Enter a key before saving."
                            } else {
                                viewModel.saveApiKey(svc.serviceId, clean)
                                keyMessage = "${svc.name} key saved (${'$'}${clean.takeLast(4).padStart(clean.length.coerceAtMost(4), '•')})"
                                editingKey = null
                            }
                        },
                        modifier = Modifier.testTag("api_key_save")
                    ) {
                        Text(stringResource(R.string.action_save), color = MiuixTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }

    editingRpcChain?.let { ch ->
        OverlayDialog(
            show = true,
            title = "${ch.name} Custom RPC",
            onDismissRequest = { editingRpcChain = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text("Default: ${ch.defaultRpcUrl}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                TextField(value = customRpcInput, onValueChange = { customRpcInput = it }, label = "Custom RPC URL (blank = default)", modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { editingRpcChain = null })
                    Button(
                        onClick = {
                            viewModel.setCustomRpc(ch.id, customRpcInput)
                            editingRpcChain = null
                        }
                    ) {
                        Text(stringResource(R.string.action_save), color = MiuixTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }

    if (showAddressesViewer) {
        OverlayDialog(
            show = true,
            title = "ADDRESSES.md",
            onDismissRequest = { showAddressesViewer = false }
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 8.dp)
            ) {
                Text(state.addressesMarkdown, style = MiuixTheme.textStyles.footnote1)
            }
        }
    }

    if (showAboutDialog) {
        OverlayDialog(
            show = true,
            title = "About Pons Flash",
            onDismissRequest = { showAboutDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.settings_about_version), style = MiuixTheme.textStyles.headline2)
                Text(
                    "Non-custodial multi-chain flash loan & swap engine (EVM, Solana, Sui). Keys stay device-local in Android Keystore with one-tap signing. Zero mock data.",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Button(
                    onClick = {
                        showAboutDialog = false
                        showAddressesViewer = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("View ADDRESSES.md", color = MiuixTheme.colorScheme.onPrimary)
                }
                TextButton(
                    text = stringResource(R.string.action_close),
                    onClick = { showAboutDialog = false }
                )
            }
        }
    }
}
