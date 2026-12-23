package com.nabil.ponslauncher.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nabil.ponslauncher.data.LaunchProgressState
import com.nabil.ponslauncher.data.LaunchStepStatus
import com.nabil.ponslauncher.data.LaunchTemplate
import com.nabil.ponslauncher.data.PairAsset
import com.nabil.ponslauncher.data.PairAssetsCatalog
import com.nabil.ponslauncher.data.PairCategory
import com.nabil.ponslauncher.ui.components.CopyableMonoChip
import com.nabil.ponslauncher.ui.components.PairMiniBadge
import com.nabil.ponslauncher.ui.components.formatTax
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.theme.LocalStatusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairPickerSheet(
    pairAssets: List<PairAsset>,
    isLoading: Boolean,
    errorMessage: String?,
    selectedSymbol: String,
    favoriteSymbols: Set<String>,
    onRetry: () -> Unit,
    onSelect: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()

    val filtered = remember(q, favoriteSymbols, pairAssets) {
        pairAssets.filter {
            q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q)
        }
    }
    val pinned = remember(filtered, favoriteSymbols) {
        filtered.filter { it.symbol in favoriteSymbols }
    }
    val grouped = remember(filtered) {
        PairCategory.entries.mapNotNull { cat ->
            val list = filtered.filter { it.category == cat }
            if (list.isEmpty()) null else cat to list
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Choose pair asset", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = when {
                            isLoading -> "Loading from Pons…"
                            errorMessage != null -> "Unavailable"
                            else -> "${pairAssets.size} assets on Robinhood Chain"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close picker")
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search ETH, USDG, TSLA, NVDA…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pair_search_input")
            )

            Spacer(Modifier.height(10.dp))

            if (isLoading && pairAssets.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (pairAssets.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = errorMessage ?: "No pair assets loaded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onRetry) { Text("Reload from Pons") }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (pinned.isNotEmpty()) {
                    item(key = "header_pinned") {
                        Text(
                            text = "Pinned favorites",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                        )
                    }
                    items(pinned, key = { "fav_${it.symbol}" }) { asset ->
                        PairAssetRow(
                            asset = asset,
                            selected = asset.symbol == selectedSymbol,
                            favorite = true,
                            onSelect = {
                                onSelect(asset.symbol)
                                onDismiss()
                            },
                            onToggleFavorite = { onToggleFavorite(asset.symbol) }
                        )
                    }
                    item(key = "divider_pinned") {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    }
                }

                grouped.forEach { (category, assets) ->
                    item(key = "header_${category.name}") {
                        Text(
                            text = "${category.label} (${assets.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp, bottom = 6.dp, start = 4.dp)
                        )
                    }
                    items(assets, key = { "${category.name}_${it.symbol}" }) { asset ->
                        PairAssetRow(
                            asset = asset,
                            selected = asset.symbol == selectedSymbol,
                            favorite = asset.symbol in favoriteSymbols,
                            onSelect = {
                                onSelect(asset.symbol)
                                onDismiss()
                            },
                            onToggleFavorite = { onToggleFavorite(asset.symbol) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PairAssetRow(
    asset: PairAsset,
    selected: Boolean,
    favorite: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PairMiniBadge(
                symbol = asset.symbol,
                colorHex = asset.badgeColorHex,
                iconUrl = asset.iconUrl,
                size = 34.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = asset.symbol,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = asset.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = asset.usdPrice?.let { formatUsd(it) } ?: "—",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 2.dp)
            )
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (favorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (favorite) "Unpin ${asset.symbol}" else "Pin ${asset.symbol}",
                    tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesSheet(
    templates: List<LaunchTemplate>,
    onApply: (LaunchTemplate) -> Unit,
    onSaveNew: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Launch templates", style = MaterialTheme.typography.titleLarge)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Save current form as…") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        onSaveNew(title)
                        title = ""
                    },
                    modifier = Modifier.height(52.dp)
                ) {
                    Text("Save")
                }
            }
            HorizontalDivider()
            templates.forEach { tpl ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onApply(tpl)
                            onDismiss()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tpl.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${tpl.pairSymbol} • Tax ${formatTax(tpl.creatorTaxPercent)} • Buyback ${if (tpl.buybackEnabled) "On" else "Off"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = {
                            onApply(tpl)
                            onDismiss()
                        }) { Text("Use") }
                    }
                }
            }
        }
    }
}

@Composable
fun LaunchProgressFullScreenDialog(
    state: LaunchProgressState,
    onCopy: (String, String) -> Unit,
    onViewToken: () -> Unit,
    onLaunchAnother: () -> Unit,
    onClose: () -> Unit
) {
    if (!state.isVisible) return
    val sc = LocalStatusColors.current
    val completedCount = state.steps.count {
        it.status == LaunchStepStatus.COMPLETED || it.status == LaunchStepStatus.SKIPPED
    }
    val progress by animateFloatAsState(
        targetValue = if (state.steps.isEmpty()) 0f else completedCount.toFloat() / state.steps.size,
        label = "launch_progress"
    )

    Dialog(
        onDismissRequest = { if (state.isFinished || state.isError) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = state.isFinished)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = when {
                                    state.isError -> "Launch failed"
                                    state.isFinished -> "Launch confirmed"
                                    else -> "Launching ${state.ticker}"
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${state.tokenName} • ${state.ticker}/${state.pairSymbol}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (state.isFinished) {
                            IconButton(onClick = onClose) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close progress")
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = when {
                            state.isError -> sc.failed
                            state.isFinished -> sc.confirmed
                            else -> MaterialTheme.colorScheme.primary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )

                    Spacer(Modifier.height(22.dp))

                    // Live steps list
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            state.steps.forEach { step ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.size(28.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        when (step.status) {
                                            LaunchStepStatus.ACTIVE -> CircularProgressIndicator(
                                                strokeWidth = 2.5.dp,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            LaunchStepStatus.COMPLETED -> Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "Done",
                                                tint = sc.confirmed,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            LaunchStepStatus.SKIPPED -> Icon(
                                                imageVector = Icons.Rounded.RemoveCircleOutline,
                                                contentDescription = "Skipped",
                                                tint = sc.expired,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            LaunchStepStatus.FAILED -> Icon(
                                                imageVector = Icons.Rounded.ErrorOutline,
                                                contentDescription = "Failed",
                                                tint = sc.failed,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            LaunchStepStatus.PENDING -> Icon(
                                                imageVector = Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = "Pending",
                                                tint = MaterialTheme.colorScheme.outlineVariant,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = step.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (step.status == LaunchStepStatus.ACTIVE) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (step.status == LaunchStepStatus.PENDING) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                        Text(
                                            text = step.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Success details + snipe tax tip banner
                    AnimatedVisibility(
                        visible = state.isFinished,
                        enter = fadeIn() + slideInVertically { it / 3 }
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (state.isError) {
                                Surface(
                                    color = sc.failedContainer,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text("Could not complete launch", style = MaterialTheme.typography.titleSmall, color = sc.onFailedContainer)
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = state.errorMessage ?: "Launch failed or expired on Pons.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = sc.onFailedContainer
                                        )
                                    }
                                }
                            } else {
                            Surface(
                                color = sc.confirmedContainer,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Live on Robinhood Chain",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = sc.onConfirmedContainer
                                    )
                                    CopyableMonoChip(
                                        value = state.resultTokenAddress,
                                        label = "Token",
                                        prefixLen = 8,
                                        suffixLen = 6,
                                        onCopy = { onCopy(state.resultTokenAddress, "Token address copied") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    CopyableMonoChip(
                                        value = state.resultPoolId,
                                        label = "Pool",
                                        prefixLen = 8,
                                        suffixLen = 6,
                                        onCopy = { onCopy(state.resultPoolId, "Pool ID copied") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            Surface(
                                color = sc.pendingContainer,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = null,
                                        tint = sc.pending,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "First 3 seconds have a snipe tax up to 99%. Wait a few seconds before buying your own token.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = sc.onPendingContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }

                // Bottom CTAs
                if (state.isFinished) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!state.isError) {
                            Button(
                                onClick = onViewToken,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("progress_view_token_button")
                            ) {
                                Text("View token")
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onCopy(state.resultTokenAddress, "Token address copied") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy address")
                                }
                                OutlinedButton(
                                    onClick = onLaunchAnother,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("Launch another")
                                }
                            }
                        } else {
                            Button(
                                onClick = onClose,
                                modifier = Modifier.fillMaxWidth().height(52.dp)
                            ) {
                                Text("Back to Launchpad")
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Pons is sponsoring gas and launch fees. Keep this screen open for a moment…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
        }
    }
}
