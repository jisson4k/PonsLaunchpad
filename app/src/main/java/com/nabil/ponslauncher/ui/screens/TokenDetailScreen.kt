package com.nabil.ponslauncher.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nabil.ponslauncher.data.FeeRecipientSupport
import com.nabil.ponslauncher.data.LaunchedToken
import com.nabil.ponslauncher.data.PriceRange
import com.nabil.ponslauncher.ui.components.CopyableMonoChip
import com.nabil.ponslauncher.ui.components.EarningsAreaChart
import com.nabil.ponslauncher.ui.components.MoneyValue
import com.nabil.ponslauncher.ui.components.StatusBadge
import com.nabil.ponslauncher.ui.components.TokenLogo
import com.nabil.ponslauncher.ui.components.formatAsset
import com.nabil.ponslauncher.ui.components.formatCompactUsd
import com.nabil.ponslauncher.ui.components.formatPercentChange
import com.nabil.ponslauncher.ui.components.formatTax
import com.nabil.ponslauncher.ui.components.formatTokenPrice
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.components.middleEllipsis
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.MonoSmallStyle
import com.nabil.ponslauncher.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TokenDetailScreen(
    token: LaunchedToken,
    explorerBaseUrl: String,
    focusEarnings: Boolean,
    feeRecipientSupport: FeeRecipientSupport,
    onBack: () -> Unit,
    onCopy: (String, String) -> Unit,
    onToggleBuyback: () -> Unit,
    onReleaseBuyback: () -> Unit,
    onSelectPriceRange: (PriceRange) -> Unit,
    onChangeRecipient: (String) -> Unit,
    onRelaunch: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val sc = LocalStatusColors.current
    var showRecipientSheet by remember { mutableStateOf(false) }
    var selectedPriceRange by remember { mutableStateOf(PriceRange.H24) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("detail_back_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = token.ticker,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            IconButton(
                onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "${token.name} (${token.ticker}/${token.pairSymbol}) on Pons\nAddress: ${token.tokenAddress}"
                        )
                    }
                    runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share ${token.ticker}")) }
                },
                modifier = Modifier.testTag("detail_share_button")
            ) {
                Icon(Icons.Outlined.Share, contentDescription = "Share token")
            }
            IconButton(
                onClick = { onCopy(token.tokenAddress, "Token address copied") },
                modifier = Modifier.testTag("detail_copy_button")
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy token address")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Header card
            item(key = "header") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TokenLogo(
                                ticker = token.ticker,
                                logoUri = token.logoUri,
                                logoUrl = token.logoUrl,
                                fallbackColorHex = token.logoColorHex,
                                size = 56.dp
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = token.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${token.ticker} / ${token.pairSymbol}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(status = token.status)
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // Copyable address & pool ID
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CopyableMonoChip(
                                value = token.tokenAddress,
                                label = "Token",
                                onCopy = { onCopy(token.tokenAddress, "Token address copied") },
                                modifier = Modifier.weight(1f)
                            )
                            CopyableMonoChip(
                                value = token.poolId,
                                label = "Pool",
                                onCopy = { onCopy(token.poolId, "Pool ID copied") },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        // Tx hash with explorer link
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onCopy(token.txHash, "Transaction hash copied")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Launch transaction",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = middleEllipsis(token.txHash, 10, 8),
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        val url = "$explorerBaseUrl/tx/${token.txHash}"
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                    }
                                ) {
                                    Text("Explorer")
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Market price, chart & liquidity stats
            item(key = "price_chart") {
                val md = token.marketData
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (md == null) {
                            Text(
                                text = "Price",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "No price yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val changePct = md.change24hPercent
                            val isUp = (changePct ?: 0.0) >= 0.0
                            val trendColor = if (changePct == null) MaterialTheme.colorScheme.primary else if (isUp) sc.confirmed else sc.failed
                            val trendBg = if (isUp) sc.confirmedContainer else sc.failedContainer
                            val trendFg = if (isUp) sc.onConfirmedContainer else sc.onFailedContainer
                            val chartPoints = when (selectedPriceRange) {
                                PriceRange.H24 -> md.series24h
                                PriceRange.D7 -> md.series7d
                                PriceRange.D30 -> md.series30d
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Price (USD)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = formatTokenPrice(md.priceUsd),
                                            style = MaterialTheme.typography.headlineSmall.tabular(),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                        if (changePct != null) {
                                            Surface(
                                                color = trendBg,
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = formatPercentChange(changePct),
                                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = trendFg,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                    md.lastUpdatedLabel?.let { stale ->
                                        Text(
                                            text = stale,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PriceRange.entries.forEach { range ->
                                    FilterChip(
                                        selected = selectedPriceRange == range,
                                        onClick = {
                                            selectedPriceRange = range
                                            onSelectPriceRange(range)
                                        },
                                        label = { Text(range.label) },
                                        modifier = Modifier.testTag("price_range_${range.label.lowercase()}")
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            EarningsAreaChart(
                                points = chartPoints,
                                allowSubDollar = true,
                                lineColorOverride = trendColor,
                                emptyMessage = "No chart data yet"
                            )

                            Spacer(Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DetailMiniStat("Market cap", md.marketCapUsd?.let { formatCompactUsd(it) } ?: "Unavailable", Modifier.weight(1f))
                                DetailMiniStat("Liquidity", md.liquidityUsd?.let { formatCompactUsd(it) } ?: "Unavailable", Modifier.weight(1f))
                                DetailMiniStat("24h vol", md.volume24hUsd?.let { formatCompactUsd(it) } ?: "Unavailable", Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Failed / Expired reason & one-tap Relaunch
            if (token.status.isFailedOrExpired) {
                item(key = "failure_card") {
                    Surface(
                        color = if (token.status == com.nabil.ponslauncher.data.LaunchStatus.FAILED) sc.failedContainer else sc.expiredContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = if (token.status == com.nabil.ponslauncher.data.LaunchStatus.FAILED) sc.failed else sc.expired
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (token.status == com.nabil.ponslauncher.data.LaunchStatus.FAILED) "Launch failed" else "Launch expired",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (token.status == com.nabil.ponslauncher.data.LaunchStatus.FAILED) sc.onFailedContainer else sc.onExpiredContainer
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = token.failureReason ?: "This launch did not complete on Robinhood Chain.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = (if (token.status == com.nabil.ponslauncher.data.LaunchStatus.FAILED) sc.onFailedContainer else sc.onExpiredContainer).copy(alpha = 0.9f)
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = onRelaunch,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("detail_relaunch_button")
                            ) {
                                Icon(Icons.Outlined.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Relaunch with same fields")
                            }
                        }
                    }
                }
            }

            // Pending sweep (hook) & buyback vault card
            val pendingTotal = token.pendingSweepTotalAsset
            val releasableVal = token.vestReleasable
            if (focusEarnings || token.claimHistory.isNotEmpty() || pendingTotal != null || token.pendingSweepError != null || token.buybackEnabled) {
                item(key = "earnings_chart") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Pending sweep",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (pendingTotal != null) {
                                        MoneyValue(
                                            assetAmount = pendingTotal,
                                            assetSymbol = token.pairSymbol,
                                            usdValue = token.pendingSweepUsd,
                                            large = true,
                                            alignment = Alignment.Start
                                        )
                                    } else {
                                        Text(
                                            text = token.pendingSweepError ?: "Unavailable",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Pons sweeps on its own schedule, then it moves to Claimable now.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                DetailMiniStat(
                                    "Pending fees",
                                    token.pendingFeesAsset?.let { formatAsset(it, token.pairSymbol) } ?: "Unavailable",
                                    Modifier.weight(1f)
                                )
                                DetailMiniStat(
                                    "Pending tax",
                                    token.pendingCreatorTaxAsset?.let { formatAsset(it, token.pairSymbol) } ?: "Unavailable",
                                    Modifier.weight(1f)
                                )
                            }
                            if (token.buybackEnabled) {
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DetailMiniStat(
                                        "Vest locked",
                                        token.vestLocked?.let { formatAsset(it, token.ticker) } ?: "Unavailable",
                                        Modifier.weight(1f)
                                    )
                                    DetailMiniStat(
                                        "Releasable",
                                        releasableVal?.let { formatAsset(it, token.ticker) } ?: "Unavailable",
                                        Modifier.weight(1f)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DetailMiniStat(
                                        "Vested",
                                        token.vestVested?.let { formatAsset(it, token.ticker) } ?: "Unavailable",
                                        Modifier.weight(1f)
                                    )
                                    DetailMiniStat(
                                        "Released",
                                        token.vestReleased?.let { formatAsset(it, token.ticker) } ?: "Unavailable",
                                        Modifier.weight(1f)
                                    )
                                }
                                if (releasableVal != null && releasableVal > 0.0) {
                                    Spacer(Modifier.height(10.dp))
                                    FilledTonalButton(
                                        onClick = onReleaseBuyback,
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("detail_release_vest_button")
                                    ) {
                                        Text("Release (${formatAsset(releasableVal, token.ticker)})")
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DetailMiniStat("Claimed", formatAsset(token.claimedAsset, token.pairSymbol), Modifier.weight(1f))
                                    DetailMiniStat("Claimed USD", token.claimedUsd?.let { formatUsd(it) } ?: "No price yet", Modifier.weight(1f))
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Earnings over time (USD)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            EarningsAreaChart(
                                points = token.earningsSeries,
                                emptyMessage = "No earnings claims recorded yet"
                            )
                        }
                    }
                }
            }

            // Stats grid
            item(key = "stats") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Launch specs",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            DetailMiniStat("Pair asset", token.pairSymbol, Modifier.weight(1f))
                            DetailMiniStat("Creator tax", formatTax(token.creatorTaxPercent), Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            DetailMiniStat("Buyback", if (token.buybackEnabled) "Enabled" else "Off", Modifier.weight(1f))
                            DetailMiniStat(
                                "Launch gas (Pons paid)",
                                token.gasCostUsd?.let { formatUsd(it) } ?: "Unavailable",
                                Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            DetailMiniStat(
                                "Launch block",
                                token.launchBlock?.takeIf { it > 0 }?.let { "#$it" } ?: "Pending",
                                Modifier.weight(1f)
                            )
                            DetailMiniStat("Launched", token.launchedDateLabel, Modifier.weight(1f))
                        }
                    }
                }
            }

            // Quick actions
            item(key = "quick_actions") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Quick actions",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("Auto-buyback", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Not available yet — no published setter in Pons V3 ABI",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = token.buybackEnabled,
                                onCheckedChange = { onToggleBuyback() },
                                enabled = false,
                                modifier = Modifier.testTag("detail_buyback_switch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showRecipientSheet = true },
                                enabled = feeRecipientSupport == FeeRecipientSupport.SUPPORTED,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_change_recipient_button")
                            ) {
                                if (feeRecipientSupport == FeeRecipientSupport.SUPPORTED) {
                                    Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    when (feeRecipientSupport) {
                                        FeeRecipientSupport.SUPPORTED -> "Fee recipient"
                                        FeeRecipientSupport.CHECKING -> "Checking…"
                                        FeeRecipientSupport.UNAVAILABLE -> "Not available yet"
                                        FeeRecipientSupport.ERROR,
                                        FeeRecipientSupport.UNKNOWN -> "Unavailable"
                                    }
                                )
                            }
                            OutlinedButton(
                                onClick = { onCopy(token.tokenAddress, "Token address copied") },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy address")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Current recipient",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            CopyableMonoChip(
                                value = token.feeRecipient,
                                onCopy = { onCopy(token.feeRecipient, "Fee recipient copied") }
                            )
                        }
                    }
                }
            }

            // Socials row (only those set)
            if (token.socials.hasAny()) {
                item(key = "socials") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Socials", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (token.socials.x.isNotBlank()) {
                                    item {
                                        SocialPill("X", Icons.Outlined.AlternateEmail) {
                                            onCopy(token.socials.x, "X link copied")
                                        }
                                    }
                                }
                                if (token.socials.telegram.isNotBlank()) {
                                    item {
                                        SocialPill("Telegram", Icons.Outlined.Send) {
                                            onCopy(token.socials.telegram, "Telegram link copied")
                                        }
                                    }
                                }
                                if (token.socials.discord.isNotBlank()) {
                                    item {
                                        SocialPill("Discord", Icons.Outlined.Forum) {
                                            onCopy(token.socials.discord, "Discord invite copied")
                                        }
                                    }
                                }
                                if (token.socials.website.isNotBlank()) {
                                    item {
                                        SocialPill("Website", Icons.Outlined.Language) {
                                            onCopy(token.socials.website, "Website URL copied")
                                        }
                                    }
                                }
                                if (token.socials.farcaster.isNotBlank()) {
                                    item {
                                        SocialPill("Farcaster", Icons.Outlined.AlternateEmail) {
                                            onCopy(token.socials.farcaster, "Farcaster handle copied")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Claim history list
            if (token.claimHistory.isNotEmpty()) {
                item(key = "claim_history_header") {
                    Text(
                        text = "Claim history",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(token.claimHistory, key = { it.id }) { claim ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = formatAsset(claim.amountAsset, claim.assetSymbol),
                                    style = MaterialTheme.typography.titleSmall.tabular(),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = "${claim.dateLabel} • ${claim.amountUsd?.let { formatUsd(it) } ?: "No price yet"}",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            CopyableMonoChip(
                                value = claim.txHash,
                                prefixLen = 6,
                                suffixLen = 4,
                                onCopy = { onCopy(claim.txHash, "Claim tx hash copied") }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRecipientSheet) {
        ChangeFeeRecipientSheet(
            ticker = token.ticker,
            currentAddress = token.feeRecipient,
            onDismiss = { showRecipientSheet = false },
            onSave = { newAddr ->
                onChangeRecipient(newAddr)
                showRecipientSheet = false
            }
        )
    }
}

@Composable
private fun DetailMiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SocialPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangeFeeRecipientSheet(
    ticker: String,
    currentAddress: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val sc = LocalStatusColors.current
    var address by remember(currentAddress) { mutableStateOf(currentAddress) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Change fee recipient ($ticker)",
                style = MaterialTheme.typography.titleLarge
            )
            Surface(
                color = sc.pendingContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = sc.pending)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Claim pending fees before switching. Credited fees stay with the old address.",
                        style = MaterialTheme.typography.bodySmall,
                        color = sc.onPendingContainer
                    )
                }
            }
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("New recipient address") },
                placeholder = { Text("0x…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onSave(address) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_recipient_button")
                ) {
                    Text("Update")
                }
            }
        }
    }
}
