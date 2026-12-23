package com.nabil.ponslauncher.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nabil.ponslauncher.data.AppSettings
import com.nabil.ponslauncher.data.DisplayCurrency
import com.nabil.ponslauncher.data.OtherApiKey
import com.nabil.ponslauncher.data.PriceRefreshInterval
import com.nabil.ponslauncher.data.RpcEndpoint
import com.nabil.ponslauncher.ui.components.middleEllipsis
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.MonoSmallStyle
import com.nabil.ponslauncher.ui.theme.tabular
import kotlinx.coroutines.launch

@Composable
fun NetworkAndKeysScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onAddAlchemyRpc: (String) -> Unit,
    onAddCustomRpc: (String, String) -> Unit,
    onSetActiveRpc: (String) -> Unit,
    onTestRpc: (String) -> Unit,
    onEditRpc: (String, String, String) -> Unit,
    onDeleteRpc: (String) -> Unit,
    onAddOtherKey: (String, String) -> Unit,
    onUpdateOtherKey: (String, String, String) -> Unit,
    onDeleteOtherKey: (String) -> Unit,
    onCopy: (String, String) -> Unit,
    onEmitMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var showAddRpcSheet by remember { mutableStateOf(false) }
    var editingRpc by remember { mutableStateOf<RpcEndpoint?>(null) }
    var showExplorerSheet by remember { mutableStateOf(false) }

    var showCoinGeckoKeySheet by remember { mutableStateOf(false) }
    var revealCoinGeckoKey by remember { mutableStateOf(false) }
    var coinGeckoMenuOpen by remember { mutableStateOf(false) }

    var showAddOtherKeySheet by remember { mutableStateOf(false) }
    var editingOtherKey by remember { mutableStateOf<OtherApiKey?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("network_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Settings")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Network & API keys", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text(
                    text = "Robinhood Chain · ${AppSettings.CHAIN_ID}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // RPC
            item(key = "group_rpc") {
                NetworkGroupCard(title = "RPC") {
                    settings.rpcEndpoints.forEachIndexed { idx, rpc ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                        RpcEndpointRow(
                            rpc = rpc,
                            isActive = rpc.id == settings.activeRpc.id,
                            onSelect = { onSetActiveRpc(rpc.id) },
                            onTest = { onTestRpc(rpc.id) },
                            onEdit = { editingRpc = rpc },
                            onDelete = { onDeleteRpc(rpc.id) },
                            onCopy = { onCopy(rpc.url, "${rpc.name} URL copied") }
                        )
                    }

                    FilledTonalButton(
                        onClick = { showAddRpcSheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("add_rpc_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add RPC")
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Auto-fallback if active RPC fails",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = settings.autoFallbackRpc,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoFallbackRpc = v) } }
                        )
                    }

                    // Block explorer display row with middle ellipsis (tap or edit to change)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showExplorerSheet = true }
                            .testTag("block_explorer_field")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Block explorer",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = middleEllipsis(settings.explorerUrl, 22, 16),
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                            }
                            IconButton(onClick = { showExplorerSheet = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit block explorer URL",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    onUpdateSettings { it.copy(explorerUrl = AppSettings.DEFAULT_EXPLORER_URL) }
                                    onEmitMessage("Explorer reset to Blockscout")
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Reset explorer URL",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Status poll interval", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(2, 3, 5, 10)) { sec ->
                                FilterChip(
                                    selected = settings.pollIntervalSeconds == sec,
                                    onClick = { onUpdateSettings { it.copy(pollIntervalSeconds = sec) } },
                                    label = {
                                        Text(
                                            text = "${sec}s",
                                            style = MaterialTheme.typography.labelLarge.tabular()
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Price data
            item(key = "group_price_data") {
                NetworkGroupCard(title = "Price data") {
                    PriceProviderRow(
                        name = "GeckoTerminal",
                        subtitle = "Built in · no key",
                        tooltipText = "Network \"robinhood\" · ~30 req/min free tier",
                        enabled = settings.geckoTerminalEnabled,
                        isHealthy = settings.geckoTerminalEnabled,
                        onToggle = { v -> onUpdateSettings { it.copy(geckoTerminalEnabled = v) } }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PriceProviderRow(
                            name = "CoinGecko",
                            subtitle = "Optional demo key",
                            tooltipText = "Platform \"robinhood\" · optional free Demo API key",
                            enabled = settings.coinGeckoEnabled,
                            isHealthy = settings.coinGeckoEnabled,
                            onToggle = { v -> onUpdateSettings { it.copy(coinGeckoEnabled = v) } }
                        )

                        // One aligned row: "Demo key" | value (normal text when not set) | "Add" TextButton
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Demo key",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Spacer(Modifier.width(12.dp))
                            val hasKey = settings.coinGeckoApiKey.isNotBlank()
                            Text(
                                text = when {
                                    !hasKey -> "Not set"
                                    revealCoinGeckoKey -> middleEllipsis(settings.coinGeckoApiKey, 8, 6)
                                    else -> "CG-••••${settings.coinGeckoApiKey.takeLast(4)}"
                                },
                                style = if (hasKey) MonoSmallStyle else MaterialTheme.typography.bodyMedium,
                                color = if (hasKey) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasKey) {
                                Box {
                                    IconButton(onClick = { coinGeckoMenuOpen = true }) {
                                        Icon(
                                            imageVector = Icons.Outlined.MoreVert,
                                            contentDescription = "CoinGecko key options",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = coinGeckoMenuOpen,
                                        onDismissRequest = { coinGeckoMenuOpen = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(if (revealCoinGeckoKey) "Hide" else "Reveal") },
                                            onClick = {
                                                coinGeckoMenuOpen = false
                                                revealCoinGeckoKey = !revealCoinGeckoKey
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Copy") },
                                            onClick = {
                                                coinGeckoMenuOpen = false
                                                onCopy(settings.coinGeckoApiKey, "CoinGecko key copied")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Clear", color = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                coinGeckoMenuOpen = false
                                                onUpdateSettings { it.copy(coinGeckoApiKey = "") }
                                                onEmitMessage("CoinGecko key cleared")
                                            }
                                        )
                                    }
                                }
                            }
                            TextButton(
                                onClick = { showCoinGeckoKeySheet = true },
                                modifier = Modifier.testTag("coingecko_key_action_button")
                            ) {
                                Text(if (hasKey) "Replace" else "Add")
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    PriceProviderRow(
                        name = "DexScreener",
                        subtitle = "Backup · no key",
                        tooltipText = "Chain \"robinhood\" · automatic backup price feed",
                        enabled = settings.dexScreenerEnabled,
                        isHealthy = settings.dexScreenerEnabled,
                        onToggle = { v -> onUpdateSettings { it.copy(dexScreenerEnabled = v) } }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Price refresh", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PriceRefreshInterval.entries) { interval ->
                                FilterChip(
                                    selected = settings.priceRefreshInterval == interval,
                                    onClick = { onUpdateSettings { it.copy(priceRefreshInterval = interval) } },
                                    label = {
                                        Text(
                                            text = interval.label,
                                            style = MaterialTheme.typography.labelLarge.tabular()
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Currency", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DisplayCurrency.entries.forEach { cur ->
                                FilterChip(
                                    selected = settings.displayCurrency == cur,
                                    onClick = { onUpdateSettings { it.copy(displayCurrency = cur) } },
                                    label = { Text(cur.label) }
                                )
                            }
                        }
                    }
                }
            }

            // Other API keys
            item(key = "group_other_keys") {
                NetworkGroupCard(title = "Other API keys") {
                    if (settings.otherApiKeys.isEmpty()) {
                        Text(
                            text = "No extra service keys saved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        settings.otherApiKeys.forEachIndexed { idx, entry ->
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                            OtherApiKeyRow(
                                entry = entry,
                                onCopy = { onCopy(entry.keyValue, "${entry.name} key copied") },
                                onEdit = { editingOtherKey = entry },
                                onDelete = { onDeleteOtherKey(entry.id) }
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showAddOtherKeySheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("add_other_key_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add key")
                    }
                }
            }
        }
    }

    if (showAddRpcSheet) {
        AddRpcSheet(
            onAddAlchemy = {
                onAddAlchemyRpc(it)
                showAddRpcSheet = false
            },
            onAddCustom = { name, url ->
                onAddCustomRpc(name, url)
                showAddRpcSheet = false
            },
            onDismiss = { showAddRpcSheet = false }
        )
    }

    editingRpc?.let { target ->
        EditRpcSheet(
            rpc = target,
            onSave = { name, url ->
                onEditRpc(target.id, name, url)
                editingRpc = null
            },
            onDismiss = { editingRpc = null }
        )
    }

    if (showExplorerSheet) {
        SingleKeySheet(
            title = "Block explorer URL",
            initialValue = settings.explorerUrl,
            placeholder = AppSettings.DEFAULT_EXPLORER_URL,
            onSave = { raw ->
                val clean = raw.trim().trimEnd('/').ifBlank { AppSettings.DEFAULT_EXPLORER_URL }
                onUpdateSettings { it.copy(explorerUrl = clean) }
                onEmitMessage("Block explorer updated")
                showExplorerSheet = false
            },
            onDismiss = { showExplorerSheet = false }
        )
    }

    if (showCoinGeckoKeySheet) {
        SingleKeySheet(
            title = "CoinGecko Demo API key",
            initialValue = settings.coinGeckoApiKey,
            placeholder = "CG-…",
            onSave = { key ->
                onUpdateSettings { it.copy(coinGeckoApiKey = key.trim()) }
                onEmitMessage(if (key.isBlank()) "CoinGecko key cleared" else "CoinGecko key saved")
                showCoinGeckoKeySheet = false
            },
            onDismiss = { showCoinGeckoKeySheet = false }
        )
    }

    if (showAddOtherKeySheet) {
        OtherKeySheet(
            title = "Add API key",
            initialName = "",
            initialKey = "",
            onSave = { name, key ->
                onAddOtherKey(name, key)
                showAddOtherKeySheet = false
            },
            onDismiss = { showAddOtherKeySheet = false }
        )
    }

    editingOtherKey?.let { entry ->
        OtherKeySheet(
            title = "Edit API key",
            initialName = entry.name,
            initialKey = entry.keyValue,
            onSave = { name, key ->
                onUpdateOtherKey(entry.id, name, key)
                editingOtherKey = null
            },
            onDismiss = { editingOtherKey = null }
        )
    }
}

@Composable
private fun NetworkGroupCard(title: String, content: @Composable () -> Unit) {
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
private fun RpcEndpointRow(
    rpc: RpcEndpoint,
    isActive: Boolean,
    onSelect: () -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit
) {
    val sc = LocalStatusColors.current
    var revealUrl by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val displayUrl = remember(rpc.url, revealUrl) {
        val raw = if (revealUrl) rpc.url else maskRpcUrl(rpc.url)
        middleEllipsis(raw, prefixLen = 22, suffixLen = 14)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = isActive, onClick = onSelect)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            when (rpc.isHealthy) {
                                true -> sc.confirmed
                                false -> sc.failed
                                null -> sc.expired
                            }
                        )
                )
                Text(
                    text = rpc.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = when {
                            rpc.latencyMs != null -> "${rpc.latencyMs} ms"
                            rpc.isHealthy == false -> "Failed"
                            else -> "Untested"
                        },
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = displayUrl,
                style = MonoSmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "RPC options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (revealUrl) "Hide" else "Reveal") },
                    onClick = {
                        menuOpen = false
                        revealUrl = !revealUrl
                    }
                )
                DropdownMenuItem(
                    text = { Text("Copy") },
                    onClick = {
                        menuOpen = false
                        onCopy()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Test") },
                    onClick = {
                        menuOpen = false
                        onTest()
                    }
                )
                if (!rpc.isOfficial) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriceProviderRow(
    name: String,
    subtitle: String,
    tooltipText: String,
    enabled: Boolean,
    isHealthy: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val sc = LocalStatusColors.current
    val tooltipState = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (enabled && isHealthy) sc.confirmed else sc.expired)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 13.dp)
            )
        }
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = {
                PlainTooltip {
                    Text(tooltipText, style = MaterialTheme.typography.bodySmall)
                }
            },
            state = tooltipState
        ) {
            IconButton(
                onClick = { scope.launch { tooltipState.show() } }
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "$name details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun OtherApiKeyRow(
    entry: OtherApiKey,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var reveal by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (reveal) middleEllipsis(entry.keyValue, 10, 8) else "••••••${entry.keyValue.takeLast(4)}",
                style = MonoSmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "${entry.name} options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (reveal) "Hide" else "Reveal") },
                    onClick = {
                        menuOpen = false
                        reveal = !reveal
                    }
                )
                DropdownMenuItem(
                    text = { Text("Copy") },
                    onClick = {
                        menuOpen = false
                        onCopy()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Edit") },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    }
                )
            }
        }
    }
}

private fun maskRpcUrl(url: String): String {
    val idx = url.indexOf("/v2/")
    return if (idx >= 0 && url.length > idx + 8) {
        url.take(idx + 4) + "••••" + url.takeLast(4)
    } else url
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddRpcSheet(
    onAddAlchemy: (String) -> Unit,
    onAddCustom: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableIntStateOf(0) } // 0 = Alchemy, 1 = Custom
    var alchemyKey by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Add RPC", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Alchemy") })
                FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Custom") })
            }
            if (mode == 0) {
                OutlinedTextField(
                    value = alchemyKey,
                    onValueChange = { alchemyKey = it },
                    label = { Text("Alchemy API key") },
                    placeholder = { Text("Paste key only") },
                    supportingText = { Text("${AppSettings.ALCHEMY_RPC_PREFIX}{API_KEY}") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customUrl,
                    onValueChange = { customUrl = it },
                    label = { Text("Full RPC URL") },
                    placeholder = { Text("https://…") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Button(
                onClick = { if (mode == 0) onAddAlchemy(alchemyKey) else onAddCustom(customName, customUrl) },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Save RPC")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditRpcSheet(
    rpc: RpcEndpoint,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(rpc.id) { mutableStateOf(rpc.name) }
    var url by remember(rpc.id) { mutableStateOf(rpc.url) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Edit RPC", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("RPC URL") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { onSave(name, url) },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("Update") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleKeySheet(
    title: String,
    initialValue: String,
    placeholder: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                placeholder = { Text(placeholder) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { onSave(value) },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("Save") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OtherKeySheet(
    title: String,
    initialName: String,
    initialKey: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var key by remember(initialKey) { mutableStateOf(initialKey) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Service name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("API key") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { onSave(name, key) },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("Save") }
        }
    }
}
