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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nabil.ponslauncher.R
import com.nabil.ponslauncher.crypto.ChainRegistry
import com.nabil.ponslauncher.data.AppThemeMode
import com.nabil.ponslauncher.data.ChainSpec
import com.nabil.ponslauncher.ui.state.FlashUiState
import com.nabil.ponslauncher.ui.state.FlashViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * SETTINGS (opened via top bar gear icon, NOT a bottom tab).
 * Uses native MIUIX preference rows: SwitchPreference, OverlayDropdownPreference, ArrowPreference.
 */
@Composable
fun SettingsScreen(state: FlashUiState, viewModel: FlashViewModel) {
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

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Appearance
        item { SmallTitle(text = stringResource(R.string.settings_section_appearance)) }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                OverlayDropdownPreference(
                    title = "Theme",
                    items = AppThemeMode.entries.map { it.label },
                    selectedIndex = AppThemeMode.entries.indexOf(state.settings.themeMode),
                    onSelectedIndexChange = { idx -> viewModel.setThemeMode(AppThemeMode.entries[idx]) }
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
                            modifier = Modifier.weight(1f)
                        )
                        TextField(
                            value = minProfitText,
                            onValueChange = { minProfitText = it },
                            label = stringResource(R.string.flash_min_profit),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            viewModel.updateDefaults(
                                slippageText.toDoubleOrNull() ?: 0.5,
                                minProfitText.toDoubleOrNull() ?: 1.0
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.action_save), color = MiuixTheme.colorScheme.onPrimary)
                    }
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
                                onClick = { viewModel.testChainRpc(ch) }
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
