package com.nabil.ponslauncher.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nabil.ponslauncher.data.ApiKeyStatus
import com.nabil.ponslauncher.data.Bip39Helper
import com.nabil.ponslauncher.data.WalletAccount
import com.nabil.ponslauncher.data.WalletActivityRecord
import com.nabil.ponslauncher.data.WalletImportType
import com.nabil.ponslauncher.data.WalletTxStatus
import com.nabil.ponslauncher.ui.components.CopyableMonoChip
import com.nabil.ponslauncher.ui.components.WalletAvatar
import com.nabil.ponslauncher.ui.components.formatAsset
import com.nabil.ponslauncher.ui.components.formatResetDuration
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.components.middleEllipsis
import com.nabil.ponslauncher.ui.components.quotaAccentColor
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.MonoSmallStyle
import com.nabil.ponslauncher.ui.theme.tabular

@Composable
fun WalletDetailScreen(
    wallet: WalletAccount,
    isActive: Boolean,
    ethUsdPrice: Double?,
    explorerBaseUrl: String,
    activity: List<WalletActivityRecord>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onBack: () -> Unit,
    onSetActive: () -> Unit,
    onRename: (String) -> Unit,
    onUpdateAvatar: (String, Long) -> Unit,
    onLinkOrReplaceKey: () -> Unit,
    onUnlinkKey: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onRevealSecret: () -> String?,
    onRevealApiKey: () -> String?,
    onCopy: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var revealSecret by remember { mutableStateOf(false) }
    var revealApiKey by remember { mutableStateOf(false) }
    var nicknameInput by remember(wallet.nickname) { mutableStateOf(wallet.nickname) }
    val accent = quotaAccentColor(wallet.health)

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
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Wallets")
            }
            Text(
                text = wallet.nickname,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            if (!isActive) {
                TextButton(onClick = onSetActive) {
                    Text("Set active")
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Identity card
            item(key = "wallet_identity") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WalletAvatar(emoji = wallet.avatarEmoji, colorHex = wallet.avatarColorHex, size = 54.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(wallet.nickname, style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    text = when {
                                        wallet.ethBalance == null -> wallet.ethBalanceError ?: "Balance unavailable"
                                        ethUsdPrice != null -> "${formatAsset(wallet.ethBalance, "ETH")} · ${formatUsd(wallet.ethBalance * ethUsdPrice)}"
                                        else -> formatAsset(wallet.ethBalance, "ETH")
                                    },
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isActive) {
                                Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(999.dp)) {
                                    Text(
                                        text = "Active",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        CopyableMonoChip(
                            value = wallet.address,
                            label = "Address",
                            prefixLen = 8,
                            suffixLen = 6,
                            onCopy = { onCopy(wallet.address, "Address copied") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            text = if (wallet.importType == WalletImportType.SEED) {
                                "Imported via ${wallet.wordCount}-word seed · Path ${wallet.derivationPath}"
                            } else {
                                "Imported via private key"
                            },
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Today's quota in detail
            item(key = "wallet_quota_detail") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Today's quota",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (wallet.apiKeyStatus == ApiKeyStatus.LINKED) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Column {
                                    Text("Launches left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = if (wallet.quota.isLoaded) "${wallet.quota.launchesLeft}/${wallet.quota.dailyLimit}" else "Unavailable",
                                        style = MaterialTheme.typography.headlineMedium.tabular(),
                                        fontWeight = FontWeight.Bold,
                                        color = accent
                                    )
                                }
                                Text(
                                    text = wallet.quota.budgetResetsInSecs?.let { "Resets in ${formatResetDuration(it)}" } ?: "Resets 00:00 UTC",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { wallet.quota.fractionLeft },
                                color = accent,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                QuotaMiniTile("Budget left", wallet.quota.budgetRemainingUsd?.let { formatUsd(it) } ?: "—", Modifier.weight(1f))
                                QuotaMiniTile("Spent today", wallet.quota.walletSpentTodayUsd?.let { formatUsd(it) } ?: "—", Modifier.weight(1f))
                                QuotaMiniTile("Used", if (wallet.quota.isLoaded) "${wallet.quota.walletLaunchesToday}" else "—", Modifier.weight(0.7f))
                            }
                        } else {
                            Text(
                                text = if (wallet.apiKeyStatus == ApiKeyStatus.REFUSED) {
                                    "Pons refused this wallet's API key. Replace it to resume launching."
                                } else {
                                    "No Pons API key linked yet. You can still claim fees with this wallet."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Pons API key card
            item(key = "wallet_api_key") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Pons API key", style = MaterialTheme.typography.titleMedium)
                            if (wallet.apiKeyStatus != ApiKeyStatus.NONE) {
                                Row {
                                    IconButton(onClick = { revealApiKey = !revealApiKey }) {
                                        Icon(
                                            imageVector = if (revealApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = "Toggle API key visibility"
                                        )
                                    }
                                    IconButton(onClick = {
                                        val realKey = onRevealApiKey()
                                        if (!realKey.isNullOrBlank()) onCopy(realKey, "API key copied")
                                    }) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy API key")
                                    }
                                }
                            }
                        }

                        if (wallet.apiKeyStatus != ApiKeyStatus.NONE) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val displayed = if (revealApiKey) {
                                    onRevealApiKey() ?: "Unavailable"
                                } else {
                                    wallet.apiKeyHint
                                }
                                Text(
                                    text = displayed,
                                    style = MonoSmallStyle,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Text(
                            text = "Create the key on ponsfamily.com by signing in with this wallet. It is shown only once there.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            FilledTonalButton(
                                onClick = onLinkOrReplaceKey,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text(if (wallet.apiKeyStatus == ApiKeyStatus.NONE) "Paste API key" else "Replace key")
                            }
                            if (wallet.apiKeyStatus != ApiKeyStatus.NONE) {
                                OutlinedButton(
                                    onClick = onUnlinkKey,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("Unlink")
                                }
                            }
                        }
                    }
                }
            }

            // Wallet secret card
            item(key = "wallet_secret") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (wallet.importType == WalletImportType.SEED) "Seed phrase" else "Private key",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Row {
                                IconButton(onClick = { revealSecret = !revealSecret }) {
                                    Icon(
                                        imageVector = if (revealSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (revealSecret) "Hide secret" else "Reveal secret"
                                    )
                                }
                                IconButton(onClick = {
                                    val secret = onRevealSecret()
                                    if (!secret.isNullOrBlank()) onCopy(secret, "Wallet secret copied")
                                }) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy secret")
                                }
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { revealSecret = !revealSecret }
                        ) {
                            val secretText = if (revealSecret) {
                                onRevealSecret() ?: "Unavailable in device vault"
                            } else {
                                wallet.maskedSecretPreview
                            }
                            Text(
                                text = secretText,
                                style = MonoSmallStyle,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            // Rename & avatar customization
            item(key = "wallet_customize") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Customize", style = MaterialTheme.typography.titleMedium)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = nicknameInput,
                                onValueChange = { nicknameInput = it.take(24) },
                                label = { Text("Nickname") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onRename(nicknameInput) },
                                modifier = Modifier.height(52.dp)
                            ) { Text("Save") }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(Bip39Helper.walletAvatarEmojis) { emoji ->
                                val picked = emoji == wallet.avatarEmoji
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(if (picked) Color(wallet.avatarColorHex).copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(if (picked) 2.dp else 0.dp, if (picked) Color(wallet.avatarColorHex) else Color.Transparent, CircleShape)
                                        .clickable { onUpdateAvatar(emoji, wallet.avatarColorHex) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(emoji, fontSize = 18.sp)
                                }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(Bip39Helper.walletAvatarColors) { hex ->
                                val picked = hex == wallet.avatarColorHex
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(if (picked) 2.5.dp else 0.dp, if (picked) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                        .clickable { onUpdateAvatar(wallet.avatarEmoji, hex) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onMoveUp,
                                enabled = canMoveUp,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Outlined.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Move up")
                            }
                            OutlinedButton(
                                onClick = onMoveDown,
                                enabled = canMoveDown,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Outlined.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Move down")
                            }
                        }
                    }
                }
            }

            // Activity (every signed tx for this wallet)
            item(key = "wallet_activity") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Activity",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${activity.size}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (activity.isEmpty()) {
                            Text(
                                text = "No signed transactions yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            activity.forEachIndexed { idx, record ->
                                if (idx > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                }
                                WalletActivityRow(
                                    record = record,
                                    onCopyHash = { onCopy(record.txHash, "Transaction hash copied") },
                                    onOpenExplorer = {
                                        val cleanBase = explorerBaseUrl.trimEnd('/')
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("$cleanBase/tx/${record.txHash}"))
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Remove wallet
            item(key = "wallet_remove") {
                Button(
                    onClick = onRemove,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Remove wallet", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun WalletActivityRow(
    record: WalletActivityRecord,
    onCopyHash: () -> Unit,
    onOpenExplorer: () -> Unit
) {
    val sc = LocalStatusColors.current
    val (bg, fg, dot) = when (record.status) {
        WalletTxStatus.CONFIRMED -> Triple(sc.confirmedContainer, sc.onConfirmedContainer, sc.confirmed)
        WalletTxStatus.PENDING -> Triple(sc.pendingContainer, sc.onPendingContainer, sc.pending)
        WalletTxStatus.FAILED -> Triple(sc.failedContainer, sc.onFailedContainer, sc.failed)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (record.tokenTicker.isNotBlank()) "${record.action} · ${record.tokenTicker}" else record.action,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dot)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = record.status.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = record.amountLabel,
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = record.timeLabel,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (record.txHash.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onCopyHash)
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = middleEllipsis(record.txHash, 10, 8),
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy transaction hash",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                }
                TextButton(onClick = onOpenExplorer) {
                    Text("Explorer", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(3.dp))
                    Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        }
        record.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = sc.failed
            )
        }
    }
}

@Composable
private fun QuotaMiniTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(10.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleSmall.tabular(), fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
