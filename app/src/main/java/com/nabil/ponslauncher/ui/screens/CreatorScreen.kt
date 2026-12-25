package com.nabil.ponslauncher.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import com.nabil.ponslauncher.data.ClaimableAssetRow
import com.nabil.ponslauncher.data.EarningsPeriod
import com.nabil.ponslauncher.data.FeeRecipientSupport
import com.nabil.ponslauncher.data.LaunchStatus
import com.nabil.ponslauncher.data.LaunchedToken
import com.nabil.ponslauncher.ui.components.CopyableMonoChip
import com.nabil.ponslauncher.ui.components.TokenLogo
import com.nabil.ponslauncher.ui.components.TopAppBarWalletChip
import com.nabil.ponslauncher.ui.components.formatAsset
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.state.PonsUiState
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorScreen(
    state: PonsUiState,
    onRefresh: () -> Unit,
    onSelectPeriod: (EarningsPeriod) -> Unit,
    onClaimAll: () -> Unit,
    onClaimAsset: (ClaimableAssetRow) -> Unit,
    onReleaseBuyback: (String) -> Unit,
    onOpenTokenEarnings: (String) -> Unit,
    onChangeRecipient: (String, String) -> Unit,
    onCopy: (String, String) -> Unit,
    onOpenWalletSwitcher: () -> Unit,
    onOpenAddWallet: () -> Unit,
    onSend: () -> Unit = {},
    onSwap: (String?) -> Unit = {},
    onRefreshHoldings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sc = LocalStatusColors.current
    var recipientEditToken by remember { mutableStateOf<LaunchedToken?>(null) }

    val activeWallet = state.activeWallet
    val activeWalletId = activeWallet?.id

    val scopedTokens = remember(state.tokens, activeWalletId) {
        if (activeWalletId == null) emptyList()
        else state.tokens.filter {
            it.walletId == activeWalletId && (it.status == LaunchStatus.CONFIRMED || it.claimedAsset > 0.0)
        }
    }

    // Deduplicated FeeEscrow claimable rows for the active wallet only (one row per distinct non-zero asset)
    val claimableRows = remember(state.claimableAssetsByWallet, activeWalletId) {
        if (activeWalletId == null) emptyList()
        else state.claimableAssetsByWallet[activeWalletId].orEmpty()
            .filter { it.walletId == activeWalletId && it.amount > 0.0 }
    }
    val claimableError: String? = activeWalletId?.let { state.claimableErrorsByWallet[it] }
    val totalClaimableUsd: Double? = remember(claimableRows, claimableError) {
        val priced = claimableRows.mapNotNull { it.usdValue }
        when {
            claimableRows.isEmpty() -> if (claimableError == null) 0.0 else null
            priced.isNotEmpty() -> priced.sum()
            else -> null
        }
    }

    val nowMs = System.currentTimeMillis()
    val allScopedClaims = remember(state.claimHistory, activeWalletId) {
        if (activeWalletId == null) emptyList()
        else state.claimHistory.filter { it.walletId == activeWalletId }
    }
    val periodClaims = remember(allScopedClaims, state.earningsPeriod) {
        allScopedClaims.filter { c ->
            state.earningsPeriod == EarningsPeriod.ALL || (nowMs - c.timestampMillis) <= state.earningsPeriod.windowMillis
        }
    }
    val totalClaimedAllTimeUsd: Double? = remember(allScopedClaims) {
        val priced = allScopedClaims.mapNotNull { it.amountUsd }
        when {
            allScopedClaims.isEmpty() -> 0.0
            priced.isNotEmpty() -> priced.sum()
            else -> null
        }
    }
    val periodEarnedUsd: Double? = remember(periodClaims) {
        val priced = periodClaims.mapNotNull { it.amountUsd }
        when {
            periodClaims.isEmpty() -> 0.0
            priced.isNotEmpty() -> priced.sum()
            else -> null
        }
    }
    val ethBalance: Double? = activeWallet?.ethBalance
    val assetSplit = remember(periodClaims) {
        periodClaims
            .groupBy { it.assetSymbol }
            .map { (symbol, list) ->
                val totalAsset = list.sumOf { it.amountAsset }
                val usdList = list.mapNotNull { it.amountUsd }
                val totalUsd = usdList.takeIf { it.isNotEmpty() }?.sum()
                Triple(symbol, totalAsset, totalUsd)
            }
            .sortedByDescending { it.third ?: 0.0 }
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
            Text("Creator", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            TopAppBarWalletChip(
                activeWallet = state.activeWallet,
                onClick = onOpenWalletSwitcher
            )
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshingCreator,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Active Wallet Card
                item(key = "wallet_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(22.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (activeWallet == null) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                                Text("No wallets added", style = MaterialTheme.typography.titleMedium)
                                Button(onClick = onOpenAddWallet, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                    Text("Add your first wallet")
                                }
                            }
                        } else {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = "${activeWallet.nickname} ETH balance",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = ethBalance?.let { formatAsset(it, "ETH") } ?: "Unavailable",
                                            style = MaterialTheme.typography.headlineMedium.tabular(),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = if (ethBalance != null && state.ethUsdPrice != null) {
                                                formatUsd(ethBalance * state.ethUsdPrice)
                                            } else {
                                                "No price yet"
                                            },
                                            style = MaterialTheme.typography.bodySmall.tabular(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    CopyableMonoChip(
                                        value = activeWallet.address,
                                        onCopy = { onCopy(activeWallet.address, "${activeWallet.nickname} address copied") }
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { onSwap(null) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .testTag("creator_swap_button")
                                    ) {
                                        Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Swap")
                                    }
                                    OutlinedButton(
                                        onClick = onSend,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .testTag("creator_send_button")
                                    ) {
                                        Icon(Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Send")
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                HoldingsList(
                                    holdings = state.holdings,
                                    onTap = { addr -> onSwap(addr) },
                                    onRefresh = onRefreshHoldings
                                )
                            }
                        }
                    }
                }

                // Claimable now (FeeEscrow: ONE row per wallet per distinct non-zero asset)
                item(key = "claimable_now") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(22.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Claimable now", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "Escrow keeps one balance per wallet per asset",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = totalClaimableUsd?.let { formatUsd(it) } ?: "Unavailable",
                                    style = MaterialTheme.typography.titleMedium.tabular(),
                                    fontWeight = FontWeight.Bold,
                                    color = if ((totalClaimableUsd ?: 0.0) > 0.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (claimableRows.isEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = if (claimableError != null) {
                                                "Unavailable — $claimableError"
                                            } else {
                                                "Nothing claimable right now"
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                claimableRows.forEach { row ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = formatAsset(row.amount, row.assetSymbol),
                                                    style = MaterialTheme.typography.titleSmall.tabular(),
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = "${row.kind.label} • ${row.usdValue?.let { formatUsd(it) } ?: "No price yet"}",
                                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            FilledTonalButton(
                                                onClick = { onClaimAsset(row) },
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("claim_asset_${row.id}")
                                            ) {
                                                Text("Claim")
                                            }
                                        }
                                    }
                                }
                            }

                            if (claimableError != null && claimableRows.isNotEmpty()) {
                                Text(
                                    text = "Partial read error: $claimableError",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sc.failed
                                )
                            }

                            Button(
                                onClick = onClaimAll,
                                enabled = activeWallet != null && claimableRows.isNotEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("creator_claim_all_button")
                            ) {
                                Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (claimableRows.isNotEmpty()) {
                                        val amountLabel = totalClaimableUsd?.let { " (${formatUsd(it)})" }.orEmpty()
                                        "Claim all (${claimableRows.size} tx)$amountLabel"
                                    } else {
                                        "Nothing claimable"
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Earnings history overview (strictly from recorded on-chain claims)
                item(key = "earnings_overview") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(22.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Claimed history", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${state.earningsPeriod.label}: ${periodEarnedUsd?.let { formatUsd(it) } ?: "No price yet"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EarningsPeriod.entries.forEach { p ->
                                    FilterChip(
                                        selected = state.earningsPeriod == p,
                                        onClick = { onSelectPeriod(p) },
                                        label = { Text(p.label) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(12.dp)
                                ) {
                                    Text("Claimable now", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = totalClaimableUsd?.let { formatUsd(it) } ?: "Unavailable",
                                        style = MaterialTheme.typography.headlineSmall.tabular(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(12.dp)
                                ) {
                                    Text("Claimed all-time", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = totalClaimedAllTimeUsd?.let { formatUsd(it) } ?: "No price yet",
                                        style = MaterialTheme.typography.headlineSmall.tabular(),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }

                            if (assetSplit.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Text("Claimed by asset (${state.earningsPeriod.label})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    assetSplit.forEach { (symbol, assetAmt, usdAmt) ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(formatAsset(assetAmt, symbol), style = MaterialTheme.typography.bodyMedium.tabular(), fontWeight = FontWeight.Medium)
                                            Text(usdAmt?.let { formatUsd(it) } ?: "No price yet", style = MaterialTheme.typography.bodySmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Per-token pending sweep & buyback vault rows (active wallet only)
                item(key = "earnings_list_header") {
                    Column(modifier = Modifier.padding(top = 4.dp)) {
                        Text("Pending sweep by token (${scopedTokens.size})", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Pons sweeps on its own schedule, then it moves to Claimable now.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                items(scopedTokens, key = { "earn_${it.id}" }) { tok ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onOpenTokenEarnings(tok.id) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            val releasableVal = tok.vestReleasable
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                TokenLogo(
                                    ticker = tok.ticker,
                                    logoUri = tok.logoUri,
                                    logoUrl = tok.logoUrl,
                                    fallbackColorHex = tok.logoColorHex,
                                    size = 42.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${tok.ticker} / ${tok.pairSymbol}", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (tok.buybackEnabled) "Buyback vault active" else "Buyback off",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (tok.buybackEnabled && releasableVal != null && releasableVal > 0.0) {
                                    FilledTonalButton(
                                        onClick = { onReleaseBuyback(tok.id) },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("release_vest_${tok.id}")
                                    ) {
                                        Text("Release")
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Spacer(Modifier.height(8.dp))

                            val pendingTotal = tok.pendingSweepTotalAsset
                            if (pendingTotal != null) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    EarningsStatCol(
                                        "Pending fees",
                                        tok.pendingFeesAsset?.let { formatAsset(it, tok.pairSymbol) } ?: "Unavailable"
                                    )
                                    EarningsStatCol(
                                        "Pending tax",
                                        tok.pendingCreatorTaxAsset?.let { formatAsset(it, tok.pairSymbol) } ?: "Unavailable"
                                    )
                                    EarningsStatCol(
                                        "Pending sweep",
                                        tok.pendingSweepUsd?.let { formatUsd(it) } ?: formatAsset(pendingTotal, tok.pairSymbol),
                                        highlight = pendingTotal > 0.0
                                    )
                                }
                            } else {
                                Text(
                                    text = "Pending sweep: Unavailable${tok.pendingSweepError?.let { " ($it)" }.orEmpty()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (tok.buybackEnabled) {
                                Spacer(Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    EarningsStatCol(
                                        "Locked",
                                        tok.vestLocked?.let { formatAsset(it, tok.ticker) } ?: "Unavailable"
                                    )
                                    EarningsStatCol(
                                        "Vested",
                                        tok.vestVested?.let { formatAsset(it, tok.ticker) } ?: "Unavailable"
                                    )
                                    EarningsStatCol(
                                        "Released",
                                        tok.vestReleased?.let { formatAsset(it, tok.ticker) } ?: "Unavailable"
                                    )
                                    EarningsStatCol(
                                        "Releasable",
                                        releasableVal?.let { formatAsset(it, tok.ticker) } ?: "Unavailable",
                                        highlight = (releasableVal ?: 0.0) > 0.0
                                    )
                                }
                            }
                        }
                    }
                }

                // Fee recipients (enabled only when runtime eth_call confirms support)
                if (scopedTokens.isNotEmpty()) {
                    item(key = "fee_recipients_card") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Fee recipients", style = MaterialTheme.typography.titleMedium)
                                Surface(color = sc.pendingContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = sc.pending, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "Claim pending fees before switching. Credited fees stay with the old address.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = sc.onPendingContainer
                                        )
                                    }
                                }
                                scopedTokens.forEach { tok ->
                                    val support = state.feeRecipientSupportByToken[tok.id] ?: FeeRecipientSupport.UNKNOWN
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tok.ticker, style = MaterialTheme.typography.titleSmall)
                                            CopyableMonoChip(
                                                value = tok.feeRecipient,
                                                onCopy = { onCopy(tok.feeRecipient, "${tok.ticker} recipient copied") }
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = { recipientEditToken = tok },
                                            enabled = support == FeeRecipientSupport.SUPPORTED,
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            if (support == FeeRecipientSupport.SUPPORTED) {
                                                Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                            }
                                            Text(
                                                when (support) {
                                                    FeeRecipientSupport.SUPPORTED -> "Change"
                                                    FeeRecipientSupport.CHECKING -> "Checking…"
                                                    FeeRecipientSupport.UNAVAILABLE -> "Not available yet"
                                                    FeeRecipientSupport.ERROR,
                                                    FeeRecipientSupport.UNKNOWN -> "Unavailable"
                                                }
                                            )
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

    recipientEditToken?.let { tok ->
        ChangeFeeRecipientSheet(
            ticker = tokenTickerFor(tok),
            currentAddress = tok.feeRecipient,
            onDismiss = { recipientEditToken = null },
            onSave = { newAddr ->
                onChangeRecipient(tok.id, newAddr)
                recipientEditToken = null
            }
        )
    }
}

private fun tokenTickerFor(tok: LaunchedToken): String = tok.ticker

@Composable
private fun EarningsStatCol(label: String, value: String, highlight: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.tabular(),
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
