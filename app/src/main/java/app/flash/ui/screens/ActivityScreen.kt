package app.flash.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.flash.R
import app.flash.crypto.ChainRegistry
import app.flash.data.TxStatus
import app.flash.ui.components.EmptyState
import app.flash.ui.components.formatSignedUsd
import app.flash.ui.components.formatTimestamp
import app.flash.ui.components.middleEllipsis
import app.flash.ui.state.FlashUiState
import app.flash.ui.state.FlashViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ActivityScreen(state: FlashUiState, viewModel: FlashViewModel) {
    val context = LocalContext.current
    val pending = state.activity.count { it.status == TxStatus.PENDING }
    PullToRefresh(
        isRefreshing = false,
        onRefresh = { viewModel.refreshPendingReceipts() },
        modifier = Modifier.fillMaxSize().testTag("activity_screen")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("activity_list"),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Profit today ${formatSignedUsd(state.realizedTodayUsd)}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurface)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Total ${formatSignedUsd(state.realizedTotalUsd)} · $pending pending", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        // W6.4: export the on-phone trade log as a JSONL file the owner can share.
                        TextButton(
                            text = "Share",
                            onClick = {
                                runCatching {
                                    val dir = File(context.cacheDir, "trade_logs").apply { mkdirs() }
                                    val file = File(dir, "flash-trades-" + System.currentTimeMillis() + ".jsonl")
                                    file.writeText(viewModel.buildTradeLogJsonl())
                                    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/x-ndjson"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, "Flash trade log")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(send, "Share trade log"))
                                }
                            },
                            modifier = Modifier.testTag("activity_share")
                        )
                    }
                }
            }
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
                    val chipColor = when (rec.status) {
                        TxStatus.CONFIRMED -> Color(0xFF2E9E5B)
                        TxStatus.FAILED -> MiuixTheme.colorScheme.error
                        TxStatus.DROPPED -> MiuixTheme.colorScheme.error
                        TxStatus.PENDING -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    }
                    Card(modifier = Modifier.fillMaxWidth().testTag("activity_row"), insideMargin = PaddingValues(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${ch.name} · ${rec.strategyOrAction}",
                                    style = MiuixTheme.textStyles.headline2,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    rec.realizedNetUsd?.let { formatSignedUsd(it) } ?: rec.status.label,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = if (rec.realizedNetUsd != null && rec.realizedNetUsd >= 0) Color(0xFF2E9E5B) else chipColor,
                                    maxLines = 1
                                )
                            }
                            Text(
                                "${rec.status.label} · ${formatTimestamp(rec.timestampMillis)}" + (rec.gasPaidLabel?.let { " · Gas $it" } ?: ""),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1
                            )
                            rec.errorReason?.takeIf { rec.status == TxStatus.DROPPED || rec.status == TxStatus.FAILED }?.let { reason ->
                                Text(reason, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, maxLines = 2)
                            }
                            if (rec.txHash.isNotBlank()) {
                                TextButton(
                                    text = if (rec.explorerUrl.startsWith("https://")) "${middleEllipsis(rec.txHash, 8, 6)} ↗" else middleEllipsis(rec.txHash, 8, 6),
                                    onClick = {
                                        if (rec.explorerUrl.startsWith("https://")) {
                                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rec.explorerUrl))) }
                                        }
                                    },
                                    modifier = Modifier.testTag("activity_tx_link")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
