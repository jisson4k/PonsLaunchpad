package app.flash.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.flash.R
import app.flash.crypto.ChainRegistry
import app.flash.data.AppTab
import app.flash.data.TxStatus
import app.flash.ui.components.formatSignedUsd
import app.flash.ui.components.formatTimestamp
import app.flash.ui.components.middleEllipsis
import app.flash.ui.state.FlashUiState
import app.flash.ui.state.FlashViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.PullToRefresh
import app.flash.ui.components.EmptyState
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * TAB 5 — ACTIVITY (read-only history, receipt polling, totals, explorer links).
 */
@Composable
fun ActivityScreen(state: FlashUiState, viewModel: FlashViewModel) {
    val context = LocalContext.current
    val totalRealized = state.activity.mapNotNull { it.realizedNetUsd }.sum()
    val pendingCount = state.activity.count { it.status == TxStatus.PENDING }

    PullToRefresh(
        isRefreshing = false,
        onRefresh = { viewModel.refreshPendingReceipts() },
        modifier = Modifier.fillMaxSize().testTag("activity_screen")
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("activity_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.activity_subtitle),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        if (state.activeWallet == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.label_no_wallet), style = MiuixTheme.textStyles.headline2)
                        Text(
                            "Create or import a wallet to start tracking sent transactions and receipts.",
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
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Transactions", style = MiuixTheme.textStyles.body2)
                        Text("${state.activity.size} ($pendingCount pending)", style = MiuixTheme.textStyles.headline2)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Realized net", style = MiuixTheme.textStyles.body2)
                        Text(formatSignedUsd(totalRealized), style = MiuixTheme.textStyles.headline2)
                    }
                    if (pendingCount > 0) {
                        Button(
                            onClick = { viewModel.refreshPendingReceipts() },
                            modifier = Modifier.fillMaxWidth().testTag("activity_poll_button")
                        ) {
                            Text("Poll Pending Receipts", color = MiuixTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }

        item { SmallTitle(text = "History") }
        if (state.activity.isEmpty()) {
            item {
                EmptyState(
                    title = "No activity yet",
                    body = stringResource(R.string.activity_empty),
                    actionLabel = "Refresh status",
                    onAction = { viewModel.refreshPendingReceipts() },
                    tag = "activity_empty"
                )
            }
        } else {
            items(state.activity, key = { it.id }) { rec ->
                val ch = ChainRegistry.chainById(rec.chainId)
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${ch.name} · ${rec.strategyOrAction}", style = MiuixTheme.textStyles.headline2)
                            Text(
                                text = rec.status.label,
                                style = MiuixTheme.textStyles.footnote1,
                                color = when (rec.status) {
                                    TxStatus.CONFIRMED -> MiuixTheme.colorScheme.primary
                                    TxStatus.FAILED -> MiuixTheme.colorScheme.error
                                    TxStatus.PENDING -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                }
                            )
                        }
                        Text(rec.summary, style = MiuixTheme.textStyles.body2)
                        Text(
                            text = "${middleEllipsis(rec.txHash, 8, 6)} · ${formatTimestamp(rec.timestampMillis)}" +
                                (rec.gasPaidLabel?.let { " · Gas $it" } ?: ""),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (rec.explorerUrl.startsWith("https://")) {
                            TextButton(
                                text = stringResource(R.string.action_open_explorer),
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rec.explorerUrl)))
                                    }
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
