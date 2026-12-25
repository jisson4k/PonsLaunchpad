package com.nabil.ponslauncher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nabil.ponslauncher.crypto.TradeEngine
import com.nabil.ponslauncher.data.SendUiState
import com.nabil.ponslauncher.data.TradeSide
import com.nabil.ponslauncher.data.TradeStepStatus
import com.nabil.ponslauncher.data.TradeUiState
import com.nabil.ponslauncher.ui.components.TokenLogo
import com.nabil.ponslauncher.ui.components.formatTokenPrice
import com.nabil.ponslauncher.ui.components.formatUsd
import java.util.Locale

/** Paste a token contract address to open the trade screen. */
@Composable
fun TokenAddressDialog(onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val valid = text.trim().matches(Regex("^0x[0-9a-fA-F]{40}$"))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open token") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.trim() },
                label = { Text("Token contract address (0x…)") },
                singleLine = true,
                isError = text.isNotEmpty() && !valid,
                modifier = Modifier.fillMaxWidth().testTag("token_address_input")
            )
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onOpen(text.trim()) }) { Text("Open") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun TxLink(hash: String, explorerBaseUrl: String) {
    val uri = LocalUriHandler.current
    TextButton(onClick = { runCatching { uri.openUri("${explorerBaseUrl.trimEnd('/')}/tx/$hash") } }) {
        Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("${hash.take(10)}…${hash.takeLast(6)} on Blockscout", fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

private fun fmt(v: Double): String = when {
    v == 0.0 -> "0"
    v >= 1000 -> String.format(Locale.US, "%,.2f", v)
    v >= 1 -> String.format(Locale.US, "%.4f", v)
    else -> String.format(Locale.US, "%.10f", v).trimEnd('0').trimEnd('.')
}

@Composable
fun TradeDialog(
    state: TradeUiState,
    explorerBaseUrl: String,
    onClose: () -> Unit,
    onSide: (TradeSide) -> Unit,
    onAmount: (String) -> Unit,
    onSlippage: (String) -> Unit,
    onMax: () -> Unit,
    onSubmit: () -> Unit,
    onSwapInstead: (String) -> Unit = {}
) {
    if (!state.open) return
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                    Text("Trade", style = MaterialTheme.typography.titleLarge)
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.loading) {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    val info = state.info ?: return@Column

                    // Header
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TokenLogo(ticker = info.symbol, logoUrl = info.logoUrl, size = 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(info.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(
                                if (info.supported) "${info.symbol}/${info.pairSymbol}" else info.symbol,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            info.priceInPair?.let { p ->
                                val usd = info.pairUsdPrice?.let { p * it }
                                InfoRow("Price", "${fmt(p)} ${info.pairSymbol}" + (usd?.let { " · ${formatTokenPrice(it)}" } ?: ""))
                            }
                            if (info.supported) InfoRow("Pair asset", info.pairSymbol)
                            InfoRow("My ${info.symbol}", TradeEngine.formatUnits(info.tokenBalanceWei, info.decimals))
                            if (info.supported && !info.isEthPair) InfoRow("My ${info.pairSymbol}", TradeEngine.formatUnits(info.pairBalanceWei, info.pairDecimals))
                            InfoRow("ETH for gas", TradeEngine.formatUnits(info.ethBalanceWei, 18))
                            if (info.hookFeeBps != null && info.creatorTaxBps != null) {
                                InfoRow("Fees per swap", "hook ${info.hookFeeBps / 100.0}% + creator tax ${info.creatorTaxBps / 100.0}%")
                            }
                        }
                    }

                    if (!info.supported) {
                        Text(
                            info.unsupportedReason ?: "Trading not supported for this token yet",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("trade_unsupported")
                        )
                        Button(
                            onClick = { onSwapInstead(info.tokenAddress) },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("trade_swap_instead")
                        ) { Text("Swap ${info.symbol} on Uniswap v4 instead") }
                        return@Column
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = state.side == TradeSide.BUY, onClick = { onSide(TradeSide.BUY) }, label = { Text("Buy") }, enabled = !state.submitting)
                        FilterChip(selected = state.side == TradeSide.SELL, onClick = { onSide(TradeSide.SELL) }, label = { Text("Sell") }, enabled = !state.submitting)
                    }
                    val inSymbol = if (state.side == TradeSide.BUY) info.pairSymbol else info.symbol
                    OutlinedTextField(
                        value = state.amountText,
                        onValueChange = onAmount,
                        label = { Text("Amount in $inSymbol") },
                        singleLine = true,
                        enabled = !state.submitting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        trailingIcon = { TextButton(onClick = onMax, enabled = !state.submitting) { Text("Max") } },
                        modifier = Modifier.fillMaxWidth().testTag("trade_amount_input")
                    )
                    OutlinedTextField(
                        value = state.slippageText,
                        onValueChange = onSlippage,
                        label = { Text("Slippage %") },
                        singleLine = true,
                        enabled = !state.submitting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val q = state.quote
                    val outSymbol = if (state.side == TradeSide.BUY) info.symbol else info.pairSymbol
                    val outDec = if (state.side == TradeSide.BUY) info.decimals else info.pairDecimals
                    when {
                        state.quoting -> Text("Getting quote…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.quoteError != null -> Text(state.quoteError, color = MaterialTheme.colorScheme.error)
                        q != null -> Column {
                            Text(
                                "You get ~${TradeEngine.formatUnits(q.amountOutWei, outDec)} $outSymbol, min ${TradeEngine.formatUnits(q.minOutWei, outDec)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("trade_quote")
                            )
                            if (state.side == TradeSide.SELL && info.pairUsdPrice != null) {
                                val usd = TradeEngine.formatUnits(q.amountOutWei, outDec).toDoubleOrNull()?.let { it * info.pairUsdPrice }
                                usd?.let { Text("≈ ${formatUsd(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                    if (q != null && q.side == TradeSide.BUY && q.snipeTaxBps > 0) {
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Snipe tax ${q.snipeTaxBps / 100.0}% is active right after launch. Buy is blocked until it is 0.",
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                    val blocked = q == null || state.submitting || (q.side == TradeSide.BUY && q.snipeTaxBps > 0)
                    Button(
                        onClick = onSubmit,
                        enabled = !blocked,
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("trade_submit")
                    ) {
                        if (state.submitting) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text(if (state.side == TradeSide.BUY) "Buy ${info.symbol}" else "Sell ${info.symbol}")
                    }
                    Text(
                        "Signed on this phone with the active wallet. Gas is paid in ETH. If a swap reverts, try a smaller amount.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (state.steps.isNotEmpty()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.steps.forEach { st ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        when (st.status) {
                                            TradeStepStatus.RUNNING -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                            TradeStepStatus.DONE -> Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            TradeStepStatus.FAILED -> Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            TradeStepStatus.SKIPPED -> Icon(Icons.Rounded.RemoveCircleOutline, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            TradeStepStatus.WAITING -> Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(st.title, style = MaterialTheme.typography.bodyMedium)
                                            if (st.detail.isNotBlank()) Text(st.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    state.resultMessage?.let { Text(it, fontWeight = FontWeight.SemiBold) }
                    state.txHash?.let { TxLink(it, explorerBaseUrl) }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendSheet(
    state: SendUiState,
    explorerBaseUrl: String,
    onDismiss: () -> Unit,
    onSelectAsset: (String) -> Unit,
    onCustomToken: (String) -> Unit,
    onRecipient: (String) -> Unit,
    onAmount: (String) -> Unit,
    onMax: () -> Unit,
    onSend: () -> Unit
) {
    if (!state.open) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Send", style = MaterialTheme.typography.titleLarge)
            if (state.loadingAssets) CircularProgressIndicator(Modifier.size(24.dp))
            Text("Asset", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.assets.forEach { a ->
                    FilterChip(
                        selected = a.address.equals(state.selectedAddress, ignoreCase = true),
                        onClick = { onSelectAsset(a.address) },
                        enabled = !state.submitting,
                        label = { Text("${a.symbol} · ${TradeEngine.formatUnits(a.balanceWei, a.decimals)}") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            OutlinedTextField(
                value = state.customTokenText,
                onValueChange = onCustomToken,
                label = { Text("Other token address (optional)") },
                singleLine = true,
                enabled = !state.submitting,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = state.recipientText,
                onValueChange = onRecipient,
                label = { Text("Recipient 0x address") },
                singleLine = true,
                enabled = !state.submitting,
                isError = state.recipientText.isNotEmpty() && !TradeEngine.isValidRecipient(state.recipientText),
                modifier = Modifier.fillMaxWidth().testTag("send_recipient_input")
            )
            OutlinedTextField(
                value = state.amountText,
                onValueChange = onAmount,
                label = { Text("Amount${state.selected?.let { " in ${it.symbol}" } ?: ""}") },
                singleLine = true,
                enabled = !state.submitting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                trailingIcon = { TextButton(onClick = onMax, enabled = !state.submitting) { Text("Max") } },
                modifier = Modifier.fillMaxWidth()
            )
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = onSend,
                enabled = !state.submitting && state.selected != null,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("send_submit")
            ) {
                if (state.submitting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text("Send${state.selected?.let { " ${it.symbol}" } ?: ""}")
            }
            state.resultMessage?.let { Text(it, fontWeight = FontWeight.SemiBold) }
            state.txHash?.let { TxLink(it, explorerBaseUrl) }
            Spacer(Modifier.height(24.dp))
        }
    }
}
