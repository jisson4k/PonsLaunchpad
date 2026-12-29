package app.flash.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import app.flash.R
import app.flash.crypto.ChainRegistry
import app.flash.data.AppTab
import app.flash.data.FlashPrefill
import app.flash.data.FlashStrategy
import app.flash.data.LendingPosition
import app.flash.ui.components.EmptyState
import app.flash.ui.components.middleEllipsis
import app.flash.data.DealStatus
import app.flash.ui.components.formatHealthFactor
import app.flash.ui.components.formatPct
import app.flash.ui.components.formatUsd
import app.flash.ui.state.FlashUiState
import app.flash.ui.state.FlashViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * TAB 3 — POSITIONS (owner's live lending positions + plain Supply/Withdraw/Borrow/Repay).
 * Flash actions deep-link to Tab 2 (Flash).
 */
@Composable
fun PositionsScreen(state: FlashUiState, viewModel: FlashViewModel) {
    var actionTarget by remember { mutableStateOf<Pair<LendingPosition, String>?>(null) }
    var actionAmount by remember { mutableStateOf("") }
    var actionAssetSymbol by remember { mutableStateOf("USDC") }

    PullToRefresh(
        isRefreshing = state.positionsLoading || state.liquidationsScanning,
        onRefresh = {
            viewModel.refreshPositions()
            viewModel.scanLiquidations()
        },
        modifier = Modifier.fillMaxSize().testTag("positions_screen")
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("positions_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.positions_subtitle),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        if (state.activeWallet == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.label_no_wallet), style = MiuixTheme.textStyles.headline2)
                        Text(
                            text = stringResource(R.string.positions_no_wallet),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Button(onClick = { viewModel.selectTab(AppTab.WALLET) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Go to Wallet", color = MiuixTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        } else {
            item {
                Button(
                    onClick = { viewModel.refreshPositions() },
                    enabled = !state.positionsLoading,
                    modifier = Modifier.fillMaxWidth().testTag("positions_refresh_button")
                ) {
                    Text(
                        text = if (state.positionsLoading) "Refreshing Aave v3 & Spark…" else stringResource(R.string.action_refresh),
                        color = MiuixTheme.colorScheme.onPrimary
                    )
                }
            }
            state.positionsStatus?.let { msg ->
                item {
                    Text(msg, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
            item { SmallTitle(text = "Liquidations (${state.liquidationOpps.size})") }
            item {
                Text(
                    text = "Liquidation scan: ${app.flash.ui.components.formatTimestamp(state.liquidationsLastRefreshMs)} · scan settings live in Discover's dashboard",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.testTag("positions_liquidation_status")
                )
            }
            if (state.liquidationOpps.isEmpty()) {
                item {
                    EmptyState(
                        title = if (state.liquidationsScanning) "Scanning Morpho Blue & Aave/Spark Borrow logs…" else "No liquidatable positions yet",
                        body = state.liquidationsError ?: "The list refreshes from the live Morpho Blue API and Aave v3 / Spark Borrow logs when you scan.",
                        actionLabel = "Scan liquidations",
                        onAction = { viewModel.scanLiquidations() },
                        tag = "positions_liquidation_empty"
                    )
                }
            } else {
                items(state.liquidationOpps, key = { "liq_${it.id}" }) { liq ->
                    val chain = ChainRegistry.chainById(liq.chainId)
                    val deal = state.dealResults[liq.id]
                    Card(modifier = Modifier.fillMaxWidth().testTag("liq_card_${liq.id}"), insideMargin = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${chain.name} · ${liq.protocol}", style = MiuixTheme.textStyles.headline2)
                                Text("HF ${formatHealthFactor(liq.healthFactor)}", style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.error)
                            }
                            Text("Borrower ${middleEllipsis(liq.borrower, 8, 6)} · Bonus ${formatPct(liq.liquidationBonusPct)} · Debt ${formatUsd(liq.debtUsd)} · Net after gas/flash fee ${formatUsd(liq.estNetUsd)}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = { viewModel.flashDeal(liq.id) },
                                    enabled = state.activeWallet != null && deal?.status != DealStatus.RUNNING,
                                    modifier = Modifier.testTag("liq_flash_${liq.id}")
                                ) { Text(if (deal?.status == DealStatus.RUNNING) "Running…" else "Flash (One-Tap)", color = MiuixTheme.colorScheme.onPrimary) }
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
                                    }
                                )
                            }
                            deal?.let { res ->
                                Text(
                                    when (res.status) {
                                        DealStatus.RUNNING -> res.message
                                        DealStatus.SENT -> "Sent · ${res.explorerUrl}"
                                        DealStatus.FAILED -> "Not sent · ${res.message}"
                                    },
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = if (res.status == DealStatus.SENT) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                                    modifier = Modifier.testTag("liq_result_${liq.id}")
                                )
                            }
                        }
                    }
                }
            }
            item { SmallTitle(text = "Active Lending Positions (${state.positions.size})") }
            if (state.positions.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                        Text(
                            text = stringResource(R.string.positions_empty),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            } else {
                items(state.positions, key = { it.id }) { pos ->
                    val chain = ChainRegistry.chainById(pos.chainId)
                    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${chain.name} · ${pos.protocol}", style = MiuixTheme.textStyles.headline2)
                                Text(
                                    text = "HF ${formatHealthFactor(pos.healthFactor)}",
                                    style = MiuixTheme.textStyles.headline2,
                                    color = if (pos.healthFactor < 1.2) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = "${pos.collateralSymbol} / ${pos.debtSymbol} · Collateral ${formatUsd(pos.totalCollateralUsd)} · Debt ${formatUsd(pos.totalDebtUsd)}",
                                style = MiuixTheme.textStyles.body2
                            )
                            Text(
                                text = "Avail borrow ${formatUsd(pos.availableBorrowsUsd)} · LTV ${formatPct(pos.ltvPct)} · Liq threshold ${formatPct(pos.currentLiquidationThresholdPct)}",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            if (pos.isAaveFork) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("Supply", "Withdraw", "Borrow", "Repay").forEach { act ->
                                        TextButton(
                                            text = act,
                                            onClick = {
                                                actionAmount = ""
                                                actionAssetSymbol = ChainRegistry.tokensForChain(pos.chainId).firstOrNull()?.symbol ?: "USDC"
                                                actionTarget = pos to act
                                            }
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(
                                        text = "Approve aToken",
                                        onClick = {
                                            val tk = ChainRegistry.tokensForChain(pos.chainId).firstOrNull() ?: return@TextButton
                                            viewModel.approveATokenForExecutor(pos.chainId, pos.poolAddress, tk.address)
                                        }
                                    )
                                    TextButton(
                                        text = "Approve Delegation",
                                        onClick = {
                                            val tk = ChainRegistry.tokensForChain(pos.chainId).firstOrNull { it.isStable } ?: ChainRegistry.tokensForChain(pos.chainId).firstOrNull() ?: return@TextButton
                                            viewModel.approveDebtDelegationForExecutor(pos.chainId, pos.poolAddress, tk.address)
                                        }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        "Collat Swap" to FlashStrategy.COLLATERAL_SWAP,
                                        "Debt Swap" to FlashStrategy.DEBT_SWAP,
                                        "Close" to FlashStrategy.CLOSE_POSITION
                                    ).forEach { (label, strat) ->
                                        TextButton(
                                            text = label,
                                            onClick = {
                                                viewModel.openFlashWithPrefill(
                                                    FlashPrefill(chainId = pos.chainId, strategy = strat, protocolAddress = pos.poolAddress, note = pos.protocol)
                                                )
                                            }
                                        )
                                    }
                                }
                            } else {
                                TextButton(
                                    text = "Open in Flash → Refinance / Close",
                                    onClick = {
                                        viewModel.openFlashWithPrefill(
                                            FlashPrefill(
                                                chainId = pos.chainId,
                                                strategy = FlashStrategy.CLOSE_POSITION,
                                                tokenInAddress = pos.debtAssetAddress,
                                                tokenInSymbol = pos.debtSymbol,
                                                tokenOutAddress = pos.collateralAssetAddress,
                                                tokenOutSymbol = pos.collateralSymbol,
                                                protocolAddress = pos.poolAddress,
                                                note = pos.protocol
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { (pos, act) ->
        OverlayDialog(
            show = true,
            title = "$act · ${pos.protocol}",
            onDismissRequest = { actionTarget = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(value = actionAssetSymbol, onValueChange = { actionAssetSymbol = it.uppercase() }, label = "Token symbol", modifier = Modifier.fillMaxWidth())
                TextField(value = actionAmount, onValueChange = { actionAmount = it }, label = "Amount", modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { actionTarget = null })
                    Button(
                        onClick = {
                            val tk = ChainRegistry.tokensForChain(pos.chainId).firstOrNull { it.symbol.equals(actionAssetSymbol, true) }
                            if (tk != null) {
                                viewModel.sendPlainLendingAction(pos.chainId, pos.poolAddress, act, tk.address, actionAmount, tk.decimals)
                            }
                            actionTarget = null
                        }
                    ) {
                        Text(act, color = MiuixTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }
    }
}
