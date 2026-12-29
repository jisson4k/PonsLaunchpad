package com.nabil.ponslauncher.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.nabil.ponslauncher.data.AppTab
import com.nabil.ponslauncher.data.DealStatus
import com.nabil.ponslauncher.data.FlashPrefill
import com.nabil.ponslauncher.data.FlashStrategy
import com.nabil.ponslauncher.ui.components.formatAsset
import com.nabil.ponslauncher.ui.components.formatHealthFactor
import com.nabil.ponslauncher.ui.components.formatPct
import com.nabil.ponslauncher.ui.components.formatSignedUsd
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.components.middleEllipsis
import com.nabil.ponslauncher.ui.state.FlashUiState
import com.nabil.ponslauncher.ui.state.FlashViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatRefreshTime(ms: Long): String =
    if (ms <= 0L) "never" else SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ms))

/**
 * TAB 1 — DISCOVER: read-only scanner with pull-to-refresh and one-tap deal cards.
 * The Flash button on a card uses the SAME engine as the Flash tab (FlashBackend + performExecution).
 */
@Composable
fun DiscoverScreen(state: FlashUiState, viewModel: FlashViewModel) {
    var modeTab by remember { mutableIntStateOf(0) }
    var chainFilter by remember { mutableStateOf("") }
    var minNetFilter by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (state.arbitrageOpps.isEmpty() && !state.discoverScanning) {
            viewModel.scanArbitrageOpportunities()
        }
    }
    LaunchedEffect(modeTab) {
        if (modeTab == 1 && state.liquidationOpps.isEmpty() && !state.liquidationsScanning) {
            viewModel.scanLiquidations()
        }
    }

    val minNetVal = minNetFilter.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY
    val filteredArb = remember(state.arbitrageOpps, chainFilter, minNetVal) {
        state.arbitrageOpps.filter {
            (chainFilter.isBlank() || it.chainId.equals(chainFilter.trim(), true) ||
                ChainRegistry.chainById(it.chainId).name.contains(chainFilter.trim(), true)) &&
                it.netProfitUsd >= minNetVal
        }
    }
    val refreshing = state.discoverScanning || state.liquidationsScanning

    PullToRefresh(
        isRefreshing = refreshing,
        onRefresh = {
            viewModel.scanArbitrageOpportunities()
            viewModel.scanLiquidations()
        },
        modifier = Modifier.fillMaxSize().testTag("discover_screen"),
        contentPadding = PaddingValues(top = 0.dp)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.discover_subtitle),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            item {
                Text(
                    text = "Loan size ${com.nabil.ponslauncher.crypto.LoanSizing.formatPreset(state.settings.loanSizeUsd)} · Arbitrage refreshed: ${formatRefreshTime(state.discoverLastRefreshMs)} · Liquidations refreshed: ${formatRefreshTime(state.liquidationsLastRefreshMs)}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.testTag("discover_last_refresh")
                )
            }
            if (state.activeWallet == null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.label_no_wallet), style = MiuixTheme.textStyles.headline2)
                            Text(
                                "Opportunities are read-only. Create or import a wallet to simulate and execute in Flash.",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Button(onClick = { viewModel.selectTab(AppTab.WALLET) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Go to Wallet", color = MiuixTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
            item {
                TabRow(
                    tabs = listOf("Arbitrage", "Liquidations"),
                    selectedTabIndex = modeTab,
                    onTabSelected = { modeTab = it }
                )
            }
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                value = chainFilter,
                                onValueChange = { chainFilter = it },
                                label = "Chain filter",
                                modifier = Modifier.weight(1f).testTag("discover_chain_filter")
                            )
                            TextField(
                                value = minNetFilter,
                                onValueChange = { minNetFilter = it },
                                label = "Min net USD",
                                modifier = Modifier.weight(1f).testTag("discover_min_net_filter")
                            )
                        }
                        Button(
                            onClick = {
                                if (modeTab == 0) viewModel.scanArbitrageOpportunities()
                                else viewModel.scanLiquidations()
                            },
                            enabled = if (modeTab == 0) !state.discoverScanning else !state.liquidationsScanning,
                            modifier = Modifier.fillMaxWidth().testTag("discover_scan_button")
                        ) {
                            Text(
                                text = when {
                                    modeTab == 0 && state.discoverScanning -> "Scanning live routes…"
                                    modeTab == 1 && state.liquidationsScanning -> "Scanning Morpho & Aave Borrow logs…"
                                    else -> stringResource(R.string.action_scan_now)
                                },
                                color = MiuixTheme.colorScheme.onPrimary
                            )
                        }
                        (if (modeTab == 0) state.discoverError else state.liquidationsError)?.let { err ->
                            Text(err, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (modeTab == 0) {
                item { SmallTitle(text = "Live Round-Trip Route Spreads (${filteredArb.size})") }
                if (filteredArb.isEmpty()) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                            Text(
                                text = if (state.discoverScanning) "Querying live ParaSwap & Jupiter routes…" else stringResource(R.string.discover_empty_arb),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                } else {
                    items(filteredArb, key = { it.id }) { opp ->
                        val chain = ChainRegistry.chainById(opp.chainId)
                        val deal = state.dealResults[opp.id]
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.openFlashWithPrefill(
                                        FlashPrefill(
                                            chainId = opp.chainId,
                                            strategy = FlashStrategy.ARBITRAGE,
                                            tokenInAddress = opp.tokenInAddress,
                                            tokenInSymbol = opp.tokenInSymbol,
                                            tokenOutAddress = opp.tokenOutAddress,
                                            tokenOutSymbol = opp.tokenOutSymbol,
                                            amountHuman = opp.amountInHuman,
                                            note = "${opp.routeABuy} → ${opp.routeBSell}"
                                        )
                                    )
                                }
                                .testTag("discover_opp_${opp.id}"),
                            insideMargin = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${chain.name} · ${opp.pairLabel}", style = MiuixTheme.textStyles.headline2)
                                    Text(
                                        text = formatSignedUsd(opp.netProfitUsd),
                                        style = MiuixTheme.textStyles.headline2,
                                        color = if (opp.netProfitUsd > 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error
                                    )
                                }
                                Text(
                                    text = "${opp.amountInHuman} ${opp.tokenInSymbol} → ${formatAsset(opp.routeAOutHuman, opp.tokenOutSymbol)} → ${formatAsset(opp.routeBOutHuman, opp.tokenInSymbol)}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = "Gross ${formatSignedUsd(opp.grossDiffUsd)} · Fee ${formatUsd(opp.estLoanFeeUsd)} · Gas ${formatUsd(opp.estGasUsd)}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = { viewModel.flashDeal(opp.id) },
                                        enabled = state.activeWallet != null && deal?.status != DealStatus.RUNNING,
                                        modifier = Modifier.testTag("deal_flash_${opp.id}")
                                    ) {
                                        Text(
                                            if (deal?.status == DealStatus.RUNNING) "Running…" else "Flash (One-Tap)",
                                            color = MiuixTheme.colorScheme.onPrimary
                                        )
                                    }
                                    TextButton(
                                        text = "Edit in Flash",
                                        onClick = {
                                            viewModel.openFlashWithPrefill(
                                                FlashPrefill(
                                                    chainId = opp.chainId,
                                                    strategy = FlashStrategy.ARBITRAGE,
                                                    tokenInAddress = opp.tokenInAddress,
                                                    tokenInSymbol = opp.tokenInSymbol,
                                                    tokenOutAddress = opp.tokenOutAddress,
                                                    tokenOutSymbol = opp.tokenOutSymbol,
                                                    amountHuman = opp.amountInHuman,
                                                    note = "${opp.routeABuy} → ${opp.routeBSell}"
                                                )
                                            )
                                        },
                                        modifier = Modifier.testTag("deal_edit_${opp.id}")
                                    )
                                }
                                deal?.let { res ->
                                    Text(
                                        text = when (res.status) {
                                            DealStatus.RUNNING -> res.message
                                            DealStatus.SENT -> "Sent · ${res.explorerUrl}"
                                            DealStatus.FAILED -> "Not sent · ${res.message}"
                                        },
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = when (res.status) {
                                            DealStatus.SENT -> MiuixTheme.colorScheme.primary
                                            DealStatus.FAILED -> MiuixTheme.colorScheme.error
                                            DealStatus.RUNNING -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        },
                                        modifier = Modifier.testTag("deal_result_${opp.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val filteredLiq = state.liquidationOpps.filter {
                    (chainFilter.isBlank() || it.chainId.equals(chainFilter.trim(), true) ||
                        ChainRegistry.chainById(it.chainId).name.contains(chainFilter.trim(), true)) &&
                        it.estNetUsd >= minNetVal
                }
                item { SmallTitle(text = "Live Liquidatable Positions (${filteredLiq.size})") }
                if (filteredLiq.isEmpty()) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                            Text(
                                text = if (state.liquidationsScanning) "Checking Morpho Blue API & Aave V3/Spark Borrow logs (last 50,000 blocks)…"
                                else "No HF < 1.0 positions found matching filters. Pull to refresh or tap Scan Now.",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                } else {
                    items(filteredLiq, key = { it.id }) { liq ->
                        val chain = ChainRegistry.chainById(liq.chainId)
                        val deal = state.dealResults[liq.id]
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.openFlashWithPrefill(
                                        FlashPrefill(
                                            chainId = liq.chainId,
                                            strategy = FlashStrategy.LIQUIDATION,
                                            tokenInAddress = liq.debtAssetAddress,
                                            tokenInSymbol = liq.debtSymbol,
                                            tokenOutAddress = liq.collateralAssetAddress,
                                            tokenOutSymbol = liq.collateralSymbol,
                                            borrowerAddress = liq.borrower,
                                            protocolAddress = liq.poolAddress,
                                            note = "${liq.protocol} HF ${formatHealthFactor(liq.healthFactor)}"
                                        )
                                    )
                                }
                                .testTag("discover_liq_${liq.id}"),
                            insideMargin = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${chain.name} · ${liq.protocol}", style = MiuixTheme.textStyles.headline2)
                                    Text(
                                        text = "HF ${formatHealthFactor(liq.healthFactor)}",
                                        style = MiuixTheme.textStyles.headline2,
                                        color = MiuixTheme.colorScheme.error
                                    )
                                }
                                Text(
                                    text = "Borrower ${middleEllipsis(liq.borrower, 8, 6)} · Bonus ${formatPct(liq.liquidationBonusPct)}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = "Debt ${formatUsd(liq.debtUsd)} · Collat ${formatUsd(liq.collateralUsd)} · Est. net ${formatSignedUsd(liq.estNetUsd)}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = if (liq.estNetUsd > 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = { viewModel.flashDeal(liq.id) },
                                        enabled = state.activeWallet != null && deal?.status != DealStatus.RUNNING,
                                        modifier = Modifier.testTag("deal_flash_${liq.id}")
                                    ) {
                                        Text(
                                            if (deal?.status == DealStatus.RUNNING) "Running…" else "Flash (One-Tap)",
                                            color = MiuixTheme.colorScheme.onPrimary
                                        )
                                    }
                                    TextButton(
                                        text = "Edit in Flash",
                                        onClick = {
                                            viewModel.openFlashWithPrefill(
                                                FlashPrefill(
                                                    chainId = liq.chainId,
                                                    strategy = FlashStrategy.LIQUIDATION,
                                                    tokenInAddress = liq.debtAssetAddress,
                                                    tokenInSymbol = liq.debtSymbol,
                                                    tokenOutAddress = liq.collateralAssetAddress,
                                                    tokenOutSymbol = liq.collateralSymbol,
                                                    borrowerAddress = liq.borrower,
                                                    protocolAddress = liq.poolAddress,
                                                    note = "${liq.protocol} HF ${formatHealthFactor(liq.healthFactor)}"
                                                )
                                            )
                                        },
                                        modifier = Modifier.testTag("deal_edit_${liq.id}")
                                    )
                                }
                                deal?.let { res ->
                                    Text(
                                        text = when (res.status) {
                                            DealStatus.RUNNING -> res.message
                                            DealStatus.SENT -> "Sent · ${res.explorerUrl}"
                                            DealStatus.FAILED -> "Not sent · ${res.message}"
                                        },
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = when (res.status) {
                                            DealStatus.SENT -> MiuixTheme.colorScheme.primary
                                            DealStatus.FAILED -> MiuixTheme.colorScheme.error
                                            DealStatus.RUNNING -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        },
                                        modifier = Modifier.testTag("deal_result_${liq.id}")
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
