package com.nabil.ponslauncher.ui.screens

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
import com.nabil.ponslauncher.R
import com.nabil.ponslauncher.crypto.ChainRegistry
import com.nabil.ponslauncher.data.AppTab
import com.nabil.ponslauncher.data.FlashPrefill
import com.nabil.ponslauncher.data.FlashStrategy
import com.nabil.ponslauncher.data.LendingPosition
import com.nabil.ponslauncher.ui.components.formatHealthFactor
import com.nabil.ponslauncher.ui.components.formatPct
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.state.FlashUiState
import com.nabil.ponslauncher.ui.state.FlashViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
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

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("positions_screen"),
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
