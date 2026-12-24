package com.nabil.ponslauncher.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nabil.ponslauncher.R
import com.nabil.ponslauncher.data.HomeFilter
import com.nabil.ponslauncher.data.LaunchStatus
import com.nabil.ponslauncher.data.LaunchedToken
import com.nabil.ponslauncher.data.WalletAccount
import com.nabil.ponslauncher.ui.components.AllExhaustedBanner
import com.nabil.ponslauncher.ui.components.LoadingTokenListSkeleton
import com.nabil.ponslauncher.ui.components.MoneyValue
import com.nabil.ponslauncher.ui.components.PlainErrorCard
import com.nabil.ponslauncher.ui.components.StatusBadge
import com.nabil.ponslauncher.ui.components.TokenLogo
import com.nabil.ponslauncher.ui.components.TopAppBarWalletChip
import com.nabil.ponslauncher.ui.components.WalletMiniTag
import com.nabil.ponslauncher.ui.components.formatPercentChange
import com.nabil.ponslauncher.ui.components.formatTax
import com.nabil.ponslauncher.ui.components.formatTokenPrice
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.state.PonsUiState
import com.nabil.ponslauncher.ui.theme.ListDensity
import com.nabil.ponslauncher.ui.theme.LocalListDensity
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: PonsUiState,
    onSelectFilter: (HomeFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onRetryError: () -> Unit,
    onOpenToken: (String) -> Unit,
    onOpenWalletSwitcher: () -> Unit,
    onGoToLaunchpad: () -> Unit,
    onOpenTrade: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showAddressDialog by remember { mutableStateOf(false) }
    if (showAddressDialog) {
        TokenAddressDialog(
            onOpen = { addr -> showAddressDialog = false; onOpenTrade(addr) },
            onDismiss = { showAddressDialog = false }
        )
    }
    val sc = LocalStatusColors.current
    val density = LocalListDensity.current
    val cardPad = if (density == ListDensity.COMPACT) 11.dp else 14.dp
    val listSpacing = if (density == ListDensity.COMPACT) 8.dp else 12.dp
    val activeWallet = state.activeWallet
    val activeQuota = activeWallet?.quota?.takeIf { it.isLoaded }
    val activeTokens = activeWallet?.let { aw -> state.tokens.filter { it.walletId == aw.id } }.orEmpty()
    val budgetLeft = activeQuota?.budgetRemainingUsd
    val budgetCap = activeQuota?.dailyBudgetTotalUsd
    val launchesLeft = activeQuota?.launchesLeft
    val launchesCap = activeQuota?.dailyLimit
    val activeExhausted = activeQuota?.isExhausted == true

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Header Bar with quick switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pons Launcher",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when (state.ponsLaunchesOpen) {
                                true -> sc.confirmed
                                false -> sc.failed
                                null -> sc.expired
                            }
                        )
                )
            }
            IconButton(onClick = { showAddressDialog = true }, modifier = Modifier.testTag("home_open_token_address")) {
                Icon(Icons.Outlined.Search, contentDescription = "Open token by address")
            }
            TopAppBarWalletChip(
                activeWallet = state.activeWallet,
                onClick = onOpenWalletSwitcher
            )
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshingHome,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(listSpacing),
                modifier = Modifier.fillMaxSize()
            ) {
                if (activeExhausted) {
                    item(key = "home_exhausted_banner") {
                        AllExhaustedBanner(resetsInSecs = activeQuota?.budgetResetsInSecs)
                    }
                }

                // Summary strip (active wallet only)
                item(key = "summary_strip") {
                    HomeSummaryStrip(
                        totalLaunched = activeTokens.size,
                        launchesLeft = launchesLeft,
                        launchesCap = launchesCap,
                        budgetRemainingUsd = budgetLeft,
                        budgetTotalUsd = budgetCap
                    )
                }

                // Search bar
                item(key = "search_bar") {
                    OutlinedTextField(
                        value = state.homeSearchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Search name, ticker, or pair") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search tokens") },
                        trailingIcon = {
                            if (state.homeSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_search_input")
                    )
                }

                // Status filter chips (active wallet only)
                item(key = "filter_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(HomeFilter.entries) { filter ->
                            val count = when (filter) {
                                HomeFilter.ALL -> activeTokens.size
                                HomeFilter.CONFIRMED -> activeTokens.count { it.status == LaunchStatus.CONFIRMED }
                                HomeFilter.PENDING -> activeTokens.count { it.status.isPending }
                                HomeFilter.FAILED -> activeTokens.count { it.status.isFailedOrExpired }
                            }
                            FilterChip(
                                selected = state.homeFilter == filter,
                                onClick = { onSelectFilter(filter) },
                                label = { Text("${filter.label} ($count)") },
                                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                            )
                        }
                    }
                }

                if (state.homeErrorMessage != null) {
                    item(key = "error_state") {
                        PlainErrorCard(
                            title = "Could not load launches",
                            message = state.homeErrorMessage,
                            actionLabel = "Try again",
                            onAction = onRetryError
                        )
                    }
                } else if (state.isHomeLoading) {
                    item(key = "loading_skeleton") {
                        LoadingTokenListSkeleton(count = 4)
                    }
                } else if (state.filteredHomeTokens.isEmpty()) {
                    item(key = "empty_state") {
                        HomeEmptyState(
                            hasFilterOrSearch = state.homeSearchQuery.isNotBlank() ||
                                state.homeFilter != HomeFilter.ALL,
                            onClearFilters = {
                                onSearchChange("")
                                onSelectFilter(HomeFilter.ALL)
                            },
                            onLaunchFirst = onGoToLaunchpad
                        )
                    }
                } else {
                    items(state.filteredHomeTokens, key = { it.id }) { token ->
                        TokenSummaryCard(
                            token = token,
                            wallet = state.walletById(token.walletId),
                            innerPadding = cardPad,
                            onClick = { onOpenToken(token.id) },
                            onTrade = if (token.status == LaunchStatus.CONFIRMED &&
                                com.nabil.ponslauncher.crypto.PonsContractsConfig.isValidAddress(token.tokenAddress)
                            ) ({ onOpenTrade(token.tokenAddress) }) else null,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSummaryStrip(
    totalLaunched: Int,
    launchesLeft: Int?,
    launchesCap: Int?,
    budgetRemainingUsd: Double?,
    budgetTotalUsd: Double?
) {
    val budgetProgress = if (budgetRemainingUsd != null && budgetTotalUsd != null && budgetTotalUsd > 0.0) {
        (budgetRemainingUsd / budgetTotalUsd).toFloat().coerceIn(0f, 1f)
    } else 0f
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SummaryMetricTile("Tokens", totalLaunched.toString(), Modifier.weight(0.8f))
                SummaryMetricTile(
                    "Left today",
                    if (launchesLeft != null && launchesCap != null && launchesCap > 0) "$launchesLeft/$launchesCap" else "Unavailable",
                    Modifier.weight(1.2f)
                )
                SummaryMetricTile(
                    "Gas left",
                    budgetRemainingUsd?.let { formatUsd(it) } ?: "Unavailable",
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { budgetProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Daily limits reset at 01:00 local (00:00 UTC)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SummaryMetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.tabular(),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun TokenSummaryCard(
    token: LaunchedToken,
    wallet: WalletAccount?,
    innerPadding: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    onTrade: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val sc = LocalStatusColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("token_card_${token.ticker.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(innerPadding)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TokenLogo(
                    ticker = token.ticker,
                    logoUri = token.logoUri,
                    logoUrl = token.logoUrl,
                    fallbackColorHex = token.logoColorHex,
                    size = 44.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = token.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${token.ticker}/${token.pairSymbol}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    val md = token.marketData
                    if (md != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = formatTokenPrice(md.priceUsd),
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            md.change24hPercent?.let { pct ->
                                Text(
                                    text = formatPercentChange(pct),
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (pct >= 0.0) sc.confirmed else sc.failed,
                                    maxLines = 1
                                )
                            }
                            md.lastUpdatedLabel?.let { stale ->
                                Text(
                                    text = stale,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "No price yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadge(status = token.status)
                        WalletMiniTag(wallet = wallet)
                        Text(
                            text = token.launchedDateLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column {
                        Text("Creator tax", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatTax(token.creatorTaxPercent), style = MaterialTheme.typography.titleSmall.tabular(), maxLines = 1)
                    }
                    Column {
                        Text("Pair", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(token.pairSymbol, style = MaterialTheme.typography.titleSmall)
                    }
                }
                val pendingSweep = token.pendingSweepTotalAsset
                if (pendingSweep != null && pendingSweep > 0.0) {
                    MoneyValue(pendingSweep, token.pairSymbol, token.pendingSweepUsd)
                } else {
                    Text(
                        text = when {
                            token.status.isFailedOrExpired -> "Tap to relaunch"
                            pendingSweep == null -> "Sweep unavailable"
                            else -> "No pending sweep"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (token.status.isFailedOrExpired) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onTrade != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onTrade,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("token_trade_${token.ticker.lowercase()}")
                ) {
                    Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trade")
                }
            }
        }
    }
}

@Composable
private fun HomeEmptyState(
    hasFilterOrSearch: Boolean,
    onClearFilters: () -> Unit,
    onLaunchFirst: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_tokens_1798057893972),
            contentDescription = "Launchpad ready for your first token",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(175.dp)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = if (hasFilterOrSearch) "No matching tokens" else "Ready for your first launch",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasFilterOrSearch) "Try clearing your search or switching filters."
            else "Pons covers gas and launch fees on Robinhood Chain. Launch in seconds.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        if (hasFilterOrSearch) {
            Button(onClick = onClearFilters) { Text("Show all tokens") }
        } else {
            Button(onClick = onLaunchFirst, modifier = Modifier.height(50.dp)) {
                Icon(Icons.Outlined.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Launch your first token")
            }
        }
    }
}
