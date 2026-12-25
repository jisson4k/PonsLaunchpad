package com.nabil.ponslauncher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nabil.ponslauncher.crypto.TradeEngine
import com.nabil.ponslauncher.data.HoldingsState
import com.nabil.ponslauncher.data.SendAsset
import com.nabil.ponslauncher.data.SwapUiState
import com.nabil.ponslauncher.data.TradeStepStatus
import com.nabil.ponslauncher.ui.components.TokenLogo
import com.nabil.ponslauncher.ui.components.formatUsd
import java.util.Locale

/** Holdings list for the active wallet (ETH + major tokens + my tokens), tap to swap from it. */
@Composable
fun HoldingsList(holdings: HoldingsState, onTap: (String) -> Unit, onRefresh: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Holdings", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (holdings.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else TextButton(onClick = onRefresh) { Text("Refresh") }
        }
        holdings.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (!holdings.loading && holdings.items.isEmpty() && holdings.error == null) {
            Text("No balances yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        holdings.items.forEach { a ->
            val units = TradeEngine.formatUnits(a.balanceWei, a.decimals)
            val usd = holdings.usdByAddress[a.address.lowercase(Locale.US)]?.let { p -> (units.toDoubleOrNull() ?: 0.0) * p }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onTap(a.address) }
                    .padding(vertical = 6.dp)
                    .testTag("holding_${a.symbol.lowercase(Locale.US)}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TokenLogo(ticker = a.symbol, size = 28.dp)
                Spacer(Modifier.width(10.dp))
                Text(a.symbol, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(units, style = MaterialTheme.typography.bodyMedium)
                    usd?.let { Text(formatUsd(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun AssetButton(asset: SendAsset?, placeholder: String, onClick: () -> Unit, tag: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.clickable(onClick = onClick).testTag(tag)
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (asset != null) {
                TokenLogo(ticker = asset.symbol, size = 22.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(asset?.symbol ?: placeholder, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun SwapDialog(
    state: SwapUiState,
    explorerBaseUrl: String,
    onClose: () -> Unit,
    onPicker: (String?) -> Unit,
    onPickerQuery: (String) -> Unit,
    onPick: (String) -> Unit,
    onFlip: () -> Unit,
    onAmount: (String) -> Unit,
    onSlippage: (String) -> Unit,
    onMax: () -> Unit,
    onSubmit: () -> Unit
) {
    if (!state.open) return
    val uri = LocalUriHandler.current
    Dialog(
        onDismissRequest = { if (state.pickerFor != null) onPicker(null) else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (state.pickerFor != null) onPicker(null) else onClose() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text(if (state.pickerFor == null) "Swap" else "Select token", style = MaterialTheme.typography.titleLarge)
                }

                if (state.pickerFor != null) {
                    val q = state.pickerQuery.lowercase(Locale.US)
                    val isAddr = state.pickerQuery.matches(Regex("^0x[0-9a-fA-F]{40}$"))
                    val list = state.assets.filter {
                        q.isEmpty() || it.symbol.lowercase(Locale.US).contains(q) || it.address.lowercase(Locale.US) == q
                    }
                    OutlinedTextField(
                        value = state.pickerQuery,
                        onValueChange = onPickerQuery,
                        label = { Text("Search symbol or paste 0x address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("swap_picker_query")
                    )
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        if (isAddr && list.isEmpty()) {
                            item {
                                TextButton(onClick = { onPick(state.pickerQuery) }) { Text("Use token ${state.pickerQuery.take(10)}…") }
                            }
                        }
                        items(list) { a ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick(a.address) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TokenLogo(ticker = a.symbol, size = 30.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(a.symbol, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (a.isNative) "Native ETH" else "${a.address.take(6)}…${a.address.takeLast(4)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                if (a.balanceWei.signum() > 0) Text(TradeEngine.formatUnits(a.balanceWei, a.decimals))
                            }
                            HorizontalDivider()
                        }
                    }
                    return@Column
                }

                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val from = state.from
                    val to = state.to
                    if (state.loadingAssets) Text("Loading balances…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                    // From
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("From", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                AssetButton(from, "Select", { onPicker("from") }, "swap_from_button")
                            }
                            OutlinedTextField(
                                value = state.amountText,
                                onValueChange = onAmount,
                                label = { Text("Amount") },
                                singleLine = true,
                                enabled = !state.submitting,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                trailingIcon = { TextButton(onClick = onMax, enabled = !state.submitting) { Text("Max") } },
                                modifier = Modifier.fillMaxWidth().testTag("swap_amount_input")
                            )
                            from?.let {
                                Text("Balance ${TradeEngine.formatUnits(it.balanceWei, it.decimals)} ${it.symbol}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        IconButton(onClick = onFlip, enabled = !state.submitting) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Flip")
                        }
                    }
                    // To
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("To", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                AssetButton(to, "Select", { onPicker("to") }, "swap_to_button")
                            }
                            val r = state.route
                            when {
                                state.quoting -> Text("Finding best route…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                state.quoteError != null -> Text(state.quoteError, color = MaterialTheme.colorScheme.error)
                                r != null && to != null -> {
                                    Text("~${TradeEngine.formatUnits(r.amountOutWei, to.decimals)} ${to.symbol}",
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.testTag("swap_quote"))
                                    Text("Min ${TradeEngine.formatUnits(r.minOutWei, to.decimals)} ${to.symbol}",
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Route: ${r.label}", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                else -> Text("Enter an amount", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = state.slippageText,
                        onValueChange = onSlippage,
                        label = { Text("Slippage %") },
                        singleLine = true,
                        enabled = !state.submitting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val r = state.route
                    if (r != null && r.snipeTaxBps > 0) {
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text("Snipe tax ${r.snipeTaxBps / 100.0}% is active on a Pons pool in this route. Swap is blocked until it is 0.",
                                color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                    Button(
                        onClick = onSubmit,
                        enabled = r != null && !state.submitting && r.snipeTaxBps == 0,
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("swap_submit")
                    ) {
                        if (state.submitting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text(if (from != null && to != null) "Swap ${from.symbol} → ${to.symbol}" else "Swap")
                    }
                    Text(
                        "Uniswap v4 pools on Robinhood Chain, priced by the on-chain Quoter. Signed on this phone with the active wallet; gas is paid in ETH.",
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
                    state.txHash?.let { hash ->
                        TextButton(onClick = { runCatching { uri.openUri("${explorerBaseUrl.trimEnd('/')}/tx/$hash") } }) {
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${hash.take(10)}…${hash.takeLast(6)} on Blockscout", fontFamily = FontFamily.Monospace)
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
