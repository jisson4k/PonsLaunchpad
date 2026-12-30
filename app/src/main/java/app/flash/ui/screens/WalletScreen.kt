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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.flash.R
import app.flash.crypto.ChainRegistry
import app.flash.crypto.EvmCrypto
import app.flash.data.TokenHolding
import app.flash.ui.components.LocalQrCode
import app.flash.ui.components.formatAsset
import app.flash.ui.components.formatUsd
import app.flash.ui.components.middleEllipsis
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

@Composable
fun WalletScreen(state: FlashUiState, viewModel: FlashViewModel) {
    val clipboard = LocalClipboardManager.current
    var showCreateImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var nicknameText by remember { mutableStateOf("Main Wallet") }
    var showReceiveQr by remember { mutableStateOf(false) }

    var showSendDialog by remember { mutableStateOf(false) }
    var sendChainId by remember { mutableStateOf(state.enabledChains.firstOrNull { it.id != "rh" }?.id ?: "eth") }
    var sendTo by remember { mutableStateOf("") }
    var sendAmount by remember { mutableStateOf("") }
    var sendValidationError by remember { mutableStateOf<String?>(null) }

    val wallet = state.activeWallet

    PullToRefresh(
        isRefreshing = state.balancesLoading,
        onRefresh = { viewModel.refreshBalances() },
        modifier = Modifier.fillMaxSize().testTag("wallet_screen")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("wallet_list"),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (wallet == null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().testTag("wallet_empty"), insideMargin = PaddingValues(16.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.wallet_empty_title), style = MiuixTheme.textStyles.headline2)
                            Text(
                                stringResource(R.string.wallet_empty_body),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Button(
                                onClick = { nicknameText = "Main Wallet"; importText = ""; showCreateImport = true },
                                modifier = Modifier.fillMaxWidth().testTag("wallet_create_button")
                            ) {
                                Text("Import or create", color = MiuixTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }

            state.walletActionMessage?.let { msg ->
                item {
                    Card(modifier = Modifier.fillMaxWidth().testTag("wallet_message"), insideMargin = PaddingValues(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(msg, style = MiuixTheme.textStyles.footnote1, modifier = Modifier.weight(1f))
                            TextButton(text = "OK", onClick = { viewModel.clearWalletMessage() })
                        }
                    }
                }
            }

            if (wallet != null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().testTag("wallet_card"), insideMargin = PaddingValues(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(wallet.nickname, style = MiuixTheme.textStyles.headline2, maxLines = 1)
                                TextButton(
                                    text = "+ Wallet",
                                    onClick = { nicknameText = ""; importText = ""; showCreateImport = true },
                                    modifier = Modifier.testTag("wallet_open_import")
                                )
                            }
                            Text(
                                text = middleEllipsis(wallet.evmAddress, 10, 8),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.testTag("wallet_address")
                            )
                            if (state.wallets.size > 1) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    state.wallets.forEach { w ->
                                        TextButton(
                                            text = if (w.id == wallet.id) "● ${w.nickname}" else w.nickname,
                                            onClick = { viewModel.switchWallet(w.id) },
                                            modifier = Modifier.testTag("wallet_switch_${w.id}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { showReceiveQr = true },
                            modifier = Modifier.weight(1f).testTag("wallet_receive_button")
                        ) { Text("Receive", color = MiuixTheme.colorScheme.onPrimary) }
                        Button(
                            onClick = {
                                sendValidationError = null
                                sendChainId = state.enabledChains.firstOrNull { it.id != "rh" }?.id ?: "eth"
                                showSendDialog = true
                            },
                            modifier = Modifier.weight(1f).testTag("wallet_send_button")
                        ) { Text(stringResource(R.string.label_send), color = MiuixTheme.colorScheme.onPrimary) }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Profit today ${formatUsd(state.realizedTodayUsd)}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurface)
                        Text("Total ${formatUsd(state.realizedTotalUsd)}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }

                item { SmallTitle(text = "Gas balance") }
                items(state.balances, key = { "${it.chainId}_${it.symbol}" }) { h ->
                    val chain = ChainRegistry.chainById(h.chainId)
                    val low = state.isLowGas(h.chainId)
                    Card(modifier = Modifier.fillMaxWidth().testTag("balance_${h.chainId}"), insideMargin = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${h.symbol} · ${chain.name}", style = MiuixTheme.textStyles.headline2, maxLines = 1)
                                if (low) {
                                    Text("Low gas · Add gas on ${chain.name}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, maxLines = 1)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(formatAsset(h.balance, h.symbol), style = MiuixTheme.textStyles.body2, maxLines = 1)
                                h.usdValue?.let {
                                    Text(formatUsd(it), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                if (low) {
                                    Text("Low gas", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                if (state.balanceErrors.isNotEmpty()) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth().testTag("wallet_balance_errors"), insideMargin = PaddingValues(10.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                state.balanceErrors.forEach { (cid, err) ->
                                    Text("${ChainRegistry.chainById(cid).name}: $err", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateImport) {
        OverlayDialog(show = true, title = "Import or create wallet", onDismissRequest = { showCreateImport = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(value = nicknameText, onValueChange = { nicknameText = it }, label = "Nickname", modifier = Modifier.fillMaxWidth().testTag("wallet_nickname_input"))
                TextField(value = importText, onValueChange = { importText = it }, label = "12/24-word seed OR 64-hex EVM key", modifier = Modifier.fillMaxWidth().testTag("wallet_import_input"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            viewModel.createNewWallet(nicknameText)
                            showCreateImport = false
                        },
                        modifier = Modifier.testTag("wallet_create_new_button")
                    ) { Text("Create New", color = MiuixTheme.colorScheme.onPrimary) }
                    Button(
                        onClick = {
                            val trimmed = importText.trim()
                            if (trimmed.contains(" ")) viewModel.importSeedWallet(trimmed, nicknameText)
                            else viewModel.importPrivateKeyWallet(trimmed, nicknameText)
                            importText = ""
                            showCreateImport = false
                        },
                        modifier = Modifier.testTag("wallet_import_submit")
                    ) { Text("Import", color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
        }
    }

    state.revealedSeedWords?.let { seed ->
        OverlayDialog(show = true, title = "Back up seed phrase", onDismissRequest = { viewModel.clearRevealedSeed() }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text(seed, style = MiuixTheme.textStyles.body1, modifier = Modifier.testTag("seed_phrase_text"))
                Button(onClick = { viewModel.clearRevealedSeed() }, modifier = Modifier.testTag("seed_close_button")) {
                    Text(stringResource(R.string.action_close), color = MiuixTheme.colorScheme.onPrimary)
                }
            }
        }
    }

    if (showReceiveQr && wallet != null) {
        OverlayDialog(show = true, title = "Receive", onDismissRequest = { showReceiveQr = false }) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("receive_dialog")
            ) {
                LocalQrCode(content = wallet.evmAddress, contentDescription = "EVM address QR code")
                Text(wallet.evmAddress, style = MiuixTheme.textStyles.footnote1)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        clipboard.setText(AnnotatedString(wallet.evmAddress))
                    }, modifier = Modifier.testTag("receive_copy")) { Text("Copy", color = MiuixTheme.colorScheme.onPrimary) }
                    TextButton(text = "Close", onClick = { showReceiveQr = false })
                }
            }
        }
    }

    if (showSendDialog) {
        OverlayDialog(show = true, title = "Send native coin", onDismissRequest = { showSendDialog = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(
                    value = sendChainId,
                    onValueChange = { sendChainId = it.trim().lowercase() },
                    label = "Chain (eth/base/arb/opt/poly/bnb/avax)",
                    modifier = Modifier.fillMaxWidth().testTag("send_chain_input")
                )
                TextField(
                    value = sendTo,
                    onValueChange = { sendTo = it; sendValidationError = null },
                    label = "Recipient 0x address",
                    modifier = Modifier.fillMaxWidth().testTag("send_recipient_input")
                )
                TextField(
                    value = sendAmount,
                    onValueChange = { sendAmount = it; sendValidationError = null },
                    label = "Amount",
                    modifier = Modifier.fillMaxWidth().testTag("send_amount_input")
                )
                sendValidationError?.let {
                    Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, modifier = Modifier.testTag("send_error"))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { showSendDialog = false })
                    Button(
                        onClick = {
                            if (!EvmCrypto.isValidAddress(sendTo)) {
                                sendValidationError = "Invalid destination address."
                            } else if ((sendAmount.toDoubleOrNull() ?: 0.0) <= 0.0) {
                                sendValidationError = "Enter a valid positive amount."
                            } else {
                                viewModel.sendNative(sendChainId, sendTo, sendAmount)
                                showSendDialog = false
                            }
                        },
                        modifier = Modifier.testTag("send_submit_button")
                    ) { Text(stringResource(R.string.label_send), color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
        }
    }
}
