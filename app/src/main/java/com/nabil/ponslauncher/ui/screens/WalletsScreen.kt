package com.nabil.ponslauncher.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nabil.ponslauncher.data.ApiKeyStatus
import com.nabil.ponslauncher.data.WalletAccount
import com.nabil.ponslauncher.ui.components.AllExhaustedBanner
import com.nabil.ponslauncher.ui.components.WalletAvatar
import com.nabil.ponslauncher.ui.components.formatAsset
import com.nabil.ponslauncher.ui.components.formatResetDuration
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.components.middleEllipsis
import com.nabil.ponslauncher.ui.components.quotaAccentColor
import com.nabil.ponslauncher.ui.state.PonsUiState
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.MonoSmallStyle
import com.nabil.ponslauncher.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletsScreen(
    state: PonsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSetActive: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenLinkKey: (String) -> Unit,
    onOpenAddWallet: () -> Unit,
    onMoveWallet: (Int, Int) -> Unit,
    onToggleAutoSwitch: (Boolean) -> Unit,
    onCopy: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var draggedIdx by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("wallets_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Settings")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wallets", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${state.wallets.size} wallet${if (state.wallets.size == 1) "" else "s"} · Drag or use arrows to reorder",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = state.isRefreshingWallets,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize()
            ) {
                if (state.wallets.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccountBalanceWallet,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text("No wallets yet", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Add a seed phrase or private key and optionally link a Pons API key to unlock daily sponsored launches.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = onOpenAddWallet,
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("empty_add_first_wallet_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Add your first wallet")
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Summary header
                        item(key = "wallets_summary") {
                            val keyCount = state.linkedKeyWallets.size
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(20.dp),
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = if (state.totalLaunchesLeftToday != null && state.totalDailyLaunchCapacity != null) {
                                                "Total left today: ${state.totalLaunchesLeftToday}/${state.totalDailyLaunchCapacity} across $keyCount key${if (keyCount == 1) "" else "s"}"
                                            } else {
                                                "Quota unavailable · $keyCount key${if (keyCount == 1) "" else "s"} linked"
                                            },
                                            style = MaterialTheme.typography.titleSmall.tabular(),
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "Resets daily at 01:00 local (00:00 UTC)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "${state.wallets.size} wallets",
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (state.allKeysExhausted) {
                            item(key = "all_exhausted_banner") {
                                AllExhaustedBanner(resetsInSecs = state.soonestResetSecs)
                            }
                        }

                        itemsIndexed(state.wallets, key = { _, w -> w.id }) { index, wallet ->
                            val isDragging = draggedIdx == index
                            WalletListCard(
                                wallet = wallet,
                                ethUsdPrice = state.ethUsdPrice,
                                isActive = wallet.id == state.activeWallet?.id,
                                canMoveUp = index > 0,
                                canMoveDown = index < state.wallets.lastIndex,
                                onSelectActive = { onSetActive(wallet.id) },
                                onOpenDetail = { onOpenDetail(wallet.id) },
                                onLinkKey = { onOpenLinkKey(wallet.id) },
                                onCopyAddress = { onCopy(wallet.address, "${wallet.nickname} address copied") },
                                onMoveUp = { onMoveWallet(index, index - 1) },
                                onMoveDown = { onMoveWallet(index, index + 1) },
                                modifier = Modifier
                                    .zIndex(if (isDragging) 1f else 0f)
                                    .graphicsLayer {
                                        if (isDragging) {
                                            translationY = dragOffsetY
                                            scaleX = 1.02f
                                            scaleY = 1.02f
                                        }
                                    }
                                    .pointerInput(index, state.wallets.size) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                draggedIdx = index
                                                dragOffsetY = 0f
                                            },
                                            onDragEnd = {
                                                val moveSteps = (dragOffsetY / 210f).toInt()
                                                if (moveSteps != 0) {
                                                    val dest = (index + moveSteps).coerceIn(0, state.wallets.lastIndex)
                                                    onMoveWallet(index, dest)
                                                }
                                                draggedIdx = -1
                                                dragOffsetY = 0f
                                            },
                                            onDragCancel = {
                                                draggedIdx = -1
                                                dragOffsetY = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragOffsetY += amount.y
                                            }
                                        )
                                    }
                            )
                        }

                        // Auto-switch toggle
                        item(key = "auto_switch_card") {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Auto-switch on 0 quota",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "Auto-switch to the next wallet with quota left when the active one hits 0",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Switch(
                                        checked = state.settings.autoSwitchWalletOnExhausted,
                                        onCheckedChange = onToggleAutoSwitch,
                                        modifier = Modifier.testTag("wallets_autoswitch_toggle")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Add wallet CTA
        if (state.wallets.isNotEmpty()) {
            ExtendedFloatingActionButton(
                onClick = onOpenAddWallet,
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("Add wallet") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("wallets_fab_add")
            )
        }
    }
}

@Composable
private fun WalletListCard(
    wallet: WalletAccount,
    ethUsdPrice: Double?,
    isActive: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelectActive: () -> Unit,
    onOpenDetail: () -> Unit,
    onLinkKey: () -> Unit,
    onCopyAddress: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sc = LocalStatusColors.current
    val isExhausted = wallet.apiKeyStatus == ApiKeyStatus.LINKED && wallet.quota.isExhausted
    val accent = quotaAccentColor(wallet.health)

    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(20.dp),
        tonalElevation = if (isActive) 2.dp else 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isExhausted && !isActive) 0.7f else 1f)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onSelectActive)
            .testTag("wallet_card_${wallet.nickname.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(start = 4.dp, end = 6.dp, top = 12.dp, bottom = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                RadioButton(selected = isActive, onClick = onSelectActive)
                WalletAvatar(
                    emoji = wallet.avatarEmoji,
                    colorHex = wallet.avatarColorHex,
                    size = 40.dp
                )
                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = wallet.nickname,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isActive) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "Active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onCopyAddress)
                    ) {
                        Text(
                            text = middleEllipsis(wallet.address, 6, 4),
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy address",
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = wallet.importType.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = when {
                            wallet.ethBalance == null -> wallet.ethBalanceError ?: "Balance unavailable"
                            ethUsdPrice != null -> "${formatAsset(wallet.ethBalance, "ETH")} · ${formatUsd(wallet.ethBalance * ethUsdPrice)}"
                            else -> formatAsset(wallet.ethBalance, "ETH")
                        },
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Right quota counter or badge
                when (wallet.apiKeyStatus) {
                    ApiKeyStatus.LINKED -> {
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.padding(end = 2.dp)
                        ) {
                            Text(
                                text = if (wallet.quota.isLoaded) "${wallet.quota.launchesLeft}/${wallet.quota.dailyLimit}" else "—",
                                style = MaterialTheme.typography.titleLarge.tabular(),
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                maxLines = 1
                            )
                            Text(
                                text = if (isExhausted) "exhausted" else "left",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isExhausted) sc.failed else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    ApiKeyStatus.NONE -> {
                        Surface(
                            color = sc.expiredContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "No API key",
                                style = MaterialTheme.typography.labelSmall,
                                color = sc.onExpiredContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    ApiKeyStatus.REFUSED -> {
                        Surface(
                            color = sc.expiredContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "Key refused",
                                style = MaterialTheme.typography.labelSmall,
                                color = sc.onExpiredContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                IconButton(onClick = onOpenDetail) {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Wallet details")
                }
            }

            // Progress bar & quota details OR Link/Replace CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                when (wallet.apiKeyStatus) {
                    ApiKeyStatus.LINKED -> {
                        Column(modifier = Modifier.weight(1f)) {
                            LinearProgressIndicator(
                                progress = { wallet.quota.fractionLeft },
                                color = accent,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                            Spacer(Modifier.height(4.dp))
                            val budgetStr = wallet.quota.budgetRemainingUsd?.let { formatUsd(it) } ?: "Unavailable"
                            val resetStr = wallet.quota.budgetResetsInSecs?.let { "Resets in ${formatResetDuration(it)}" } ?: "Resets 00:00 UTC"
                            val statusText = when {
                                !wallet.quota.isLoaded -> wallet.quota.errorReason ?: "Quota unavailable"
                                wallet.quota.nextLaunchInSecs > 0 ->
                                    "Next launch in ${wallet.quota.nextLaunchInSecs}s · Budget left $budgetStr"
                                isExhausted -> "Exhausted, ${resetStr.lowercase()}"
                                else -> "Budget left $budgetStr · $resetStr"
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    ApiKeyStatus.NONE -> {
                        FilledTonalButton(
                            onClick = onLinkKey,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Link key")
                        }
                    }
                    ApiKeyStatus.REFUSED -> {
                        FilledTonalButton(
                            onClick = onLinkKey,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Replace key")
                        }
                    }
                }

                // Compact reorder affordance (48dp IconButtons via unsized Row)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.DragIndicator,
                        contentDescription = "Long press to drag",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp)
                    )
                    if (canMoveUp) {
                        IconButton(onClick = onMoveUp) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                        }
                    }
                    if (canMoveDown) {
                        IconButton(onClick = onMoveDown) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
