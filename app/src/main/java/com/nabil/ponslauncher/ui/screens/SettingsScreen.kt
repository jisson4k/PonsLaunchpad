package com.nabil.ponslauncher.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nabil.ponslauncher.data.AppSettings
import com.nabil.ponslauncher.ui.components.TopAppBarWalletChip
import com.nabil.ponslauncher.ui.components.WalletAvatar
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.components.quotaAccentColor
import com.nabil.ponslauncher.ui.state.PonsUiState
import com.nabil.ponslauncher.ui.theme.AccentPreset
import com.nabil.ponslauncher.ui.theme.ListDensity
import com.nabil.ponslauncher.ui.theme.ThemeMode
import com.nabil.ponslauncher.ui.theme.tabular
import java.io.OutputStreamWriter

@Composable
fun SettingsScreen(
    state: PonsUiState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenWalletsScreen: () -> Unit,
    onOpenNetworkKeysScreen: () -> Unit,
    onOpenWalletSwitcher: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetAccentPreset: (AccentPreset) -> Unit,
    onSetDensity: (ListDensity) -> Unit,
    onClearCache: () -> Unit,
    onBuildConfigJson: () -> String,
    onImportConfigJson: (String) -> Result<String>,
    onBuildHistoryCsv: () -> String,
    onEmitMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = state.settings
    val context = LocalContext.current

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    OutputStreamWriter(out).use { it.write(onBuildConfigJson()) }
                }
            }.onSuccess { onEmitMessage("Settings & templates exported") }
                .onFailure { onEmitMessage("Export failed") }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not read file")
            }.fold(
                onSuccess = { json ->
                    onImportConfigJson(json).fold(
                        onSuccess = { msg -> onEmitMessage(msg) },
                        onFailure = { err -> onEmitMessage("Invalid JSON: ${err.message ?: "parse error"}") }
                    )
                },
                onFailure = { err -> onEmitMessage("Import failed: ${err.message ?: "unreadable file"}") }
            )
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    OutputStreamWriter(out).use { it.write(onBuildHistoryCsv()) }
                }
            }.onSuccess { onEmitMessage("Launch history exported as CSV") }
                .onFailure { onEmitMessage("CSV export failed") }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header with Quick Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Settings", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            TopAppBarWalletChip(
                activeWallet = state.activeWallet,
                onClick = onOpenWalletSwitcher
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Single "Wallets" row opening Settings > Wallets screen
            item(key = "wallets_entry_row") {
                val active = state.activeWallet
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenWalletsScreen)
                        .testTag("settings_wallets_row")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            if (active != null) {
                                WalletAvatar(emoji = active.avatarEmoji, colorHex = active.avatarColorHex, size = 42.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Wallets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (active != null) {
                                        "${active.nickname} · ${state.wallets.size} wallet${if (state.wallets.size == 1) "" else "s"}"
                                    } else {
                                        "No wallets added yet"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (active != null) {
                                Text(
                                    text = active.shortCounter,
                                    style = MaterialTheme.typography.titleSmall.tabular(),
                                    fontWeight = FontWeight.Bold,
                                    color = quotaAccentColor(active.health),
                                    maxLines = 1,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Open Wallets")
                        }
                    }
                }
            }

            // 2. Network & API keys (single compact row)
            item(key = "network_keys_entry_row") {
                val activeRpc = s.activeRpc
                val sc = com.nabil.ponslauncher.ui.theme.LocalStatusColors.current
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenNetworkKeysScreen)
                        .testTag("settings_network_keys_row")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Network & API keys", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Robinhood Chain · ${AppSettings.CHAIN_ID} · ${activeRpc.name}",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (activeRpc.isHealthy) {
                                            true -> sc.confirmed
                                            false -> sc.failed
                                            null -> sc.expired
                                        }
                                    )
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Open Network & API keys")
                        }
                    }
                }
            }

            // Appearance
            item(key = "group_appearance") {
                SettingsGroupCard(title = "Appearance") {
                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ThemeMode.entries) { mode ->
                            FilterChip(selected = s.themeMode == mode, onClick = { onSetThemeMode(mode) }, label = { Text(mode.label) })
                        }
                    }
                    SettingsSwitchRow("Dynamic color", "Match system wallpaper palette (Android 12+)", s.dynamicColor, onSetDynamicColor)
                    if (!s.dynamicColor) {
                        Text("Accent color", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AccentPreset.entries.forEach { preset ->
                                val selected = s.accentPreset == preset
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(preset.primaryDark)
                                        .clickable { onSetAccentPreset(preset) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onPrimary))
                                    }
                                }
                            }
                        }
                    }
                    Text("List density", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ListDensity.entries.forEach { density ->
                            FilterChip(selected = s.listDensity == density, onClick = { onSetDensity(density) }, label = { Text(density.label) })
                        }
                    }
                }
            }

            // Notifications
            item(key = "group_notifications") {
                SettingsGroupCard(title = "Notifications") {
                    SettingsSwitchRow("Launch outcomes", "Notify when a launch is confirmed or failed", s.notifyLaunchOutcome) { v ->
                        onUpdateSettings { it.copy(notifyLaunchOutcome = v) }
                    }
                    SettingsSwitchRow("Fee threshold (${formatUsd(s.feeThresholdUsd)})", "Alert when unclaimed fees cross threshold", s.notifyFeeThreshold) { v ->
                        onUpdateSettings { it.copy(notifyFeeThreshold = v) }
                    }
                    SettingsSwitchRow("Daily budget reset", "Remind at 01:00 local (00:00 UTC)", s.notifyBudgetReset) { v ->
                        onUpdateSettings { it.copy(notifyBudgetReset = v) }
                    }
                }
            }

            // Data
            item(key = "group_data") {
                SettingsGroupCard(title = "Data") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { exportJsonLauncher.launch("pons_settings_templates.json") }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export JSON")
                        }
                        OutlinedButton(onClick = { importJsonLauncher.launch(arrayOf("application/json")) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Import JSON")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { exportCsvLauncher.launch("pons_launch_history.csv") }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                        OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clear cache")
                        }
                    }
                }
            }

            // About
            item(key = "group_about") {
                SettingsGroupCard(title = "About") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Version", style = MaterialTheme.typography.bodyLarge)
                        Text(AppSettings.APP_VERSION, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ponsfamily.com"))) } },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text("ponsfamily.com")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://docs.ponsfamily.com"))) } },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text("Pons docs")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
