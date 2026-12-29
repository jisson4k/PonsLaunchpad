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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import com.nabil.ponslauncher.R
import com.nabil.ponslauncher.crypto.ChainRegistry
import com.nabil.ponslauncher.crypto.EvmCrypto
import com.nabil.ponslauncher.crypto.SolanaSigner
import com.nabil.ponslauncher.ui.components.LocalQrCode
import com.nabil.ponslauncher.ui.components.formatAsset
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.components.middleEllipsis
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
 * TAB 4 — WALLET (keys, multi-chain addresses, balances, custom tokens, QR receive,
 * plain native/ERC-20 send, plain v4/ParaSwap swap execution, and SHA-256 verified FlashExecutor deploy).
 */
@Composable
fun WalletScreen(state: FlashUiState, viewModel: FlashViewModel) {
    val clipboard = LocalClipboardManager.current
    var showCreateImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var nicknameText by remember { mutableStateOf("Main Wallet") }
    var showReceiveQr by remember { mutableStateOf<Pair<String, String>?>(null) }

    var showSendDialog by remember { mutableStateOf(false) }
    var sendChainId by remember { mutableStateOf("base") }
    var sendTokenAddr by remember { mutableStateOf("") }
    var sendTo by remember { mutableStateOf("") }
    var sendAmount by remember { mutableStateOf("") }
    var sendValidationError by remember { mutableStateOf<String?>(null) }

    var showSwapDialog by remember { mutableStateOf(false) }
    var swapChainId by remember { mutableStateOf("eth") }
    var swapIn by remember { mutableStateOf("WETH") }
    var swapOut by remember { mutableStateOf("USDC") }
    var swapAmount by remember { mutableStateOf("0.1") }

    var showAddTokenDialog by remember { mutableStateOf(false) }
    var customTokenChainId by remember { mutableStateOf("base") }
    var customTokenAddress by remember { mutableStateOf("") }

    var deployChainId by remember { mutableStateOf("base") }

    LaunchedEffect(state.walletFocusDeployChainId) {
        state.walletFocusDeployChainId?.let { focus ->
            deployChainId = focus
            viewModel.refreshAllowlistStatus(focus)
            viewModel.clearWalletFocusDeployChain()
        }
    }

    val wallet = state.activeWallet

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("wallet_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.wallet_subtitle),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        state.walletActionMessage?.let { msg ->
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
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

        if (wallet == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.wallet_empty_title), style = MiuixTheme.textStyles.headline2)
                        Text(
                            stringResource(R.string.wallet_empty_body),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Button(
                            onClick = { viewModel.createNewWallet("Main Wallet") },
                            modifier = Modifier.fillMaxWidth().testTag("wallet_create_button")
                        ) {
                            Text(stringResource(R.string.label_create_wallet), color = MiuixTheme.colorScheme.onPrimary)
                        }
                        TextButton(
                            text = "Import Seed Phrase or EVM Private Key",
                            onClick = { nicknameText = ""; importText = ""; showCreateImport = true }
                        )
                    }
                }
            }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(wallet.nickname, style = MiuixTheme.textStyles.headline2)
                            TextButton(text = "+ Wallet", onClick = { nicknameText = ""; importText = ""; showCreateImport = true })
                        }
                        AddressRow("EVM", wallet.evmAddress,
                            onCopy = { clipboard.setText(AnnotatedString(wallet.evmAddress)) },
                            onQr = { showReceiveQr = "EVM Address" to wallet.evmAddress }
                        )
                        if (wallet.solanaAddress.isNotBlank()) {
                            AddressRow("Solana", wallet.solanaAddress,
                                onCopy = { clipboard.setText(AnnotatedString(wallet.solanaAddress)) },
                                onQr = { showReceiveQr = "Solana Address" to wallet.solanaAddress }
                            )
                        }
                        if (wallet.suiAddress.isNotBlank()) {
                            AddressRow("Sui", wallet.suiAddress,
                                onCopy = { clipboard.setText(AnnotatedString(wallet.suiAddress)) },
                                onQr = { showReceiveQr = "Sui Address" to wallet.suiAddress }
                            )
                        }
                        if (wallet.solanaAddress.isBlank()) {
                            Text(
                                "Private-key import is EVM-only. Import a seed phrase for Solana & Sui.",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        if (state.wallets.size > 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.wallets.forEach { w ->
                                    TextButton(
                                        text = if (w.id == wallet.id) "● ${w.nickname}" else w.nickname,
                                        onClick = { viewModel.switchWallet(w.id) }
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
                        onClick = {
                            sendValidationError = null
                            showSendDialog = true
                        },
                        modifier = Modifier.weight(1f).testTag("wallet_send_button")
                    ) {
                        Text(stringResource(R.string.label_send), color = MiuixTheme.colorScheme.onPrimary)
                    }
                    Button(
                        onClick = { showSwapDialog = true },
                        modifier = Modifier.weight(1f).testTag("wallet_swap_button")
                    ) {
                        Text(stringResource(R.string.label_swap), color = MiuixTheme.colorScheme.onPrimary)
                    }
                    TextButton(text = "+ Token", onClick = { showAddTokenDialog = true })
                    TextButton(
                        text = if (state.balancesLoading) "…" else stringResource(R.string.action_refresh),
                        onClick = { viewModel.refreshBalances() }
                    )
                }
            }

            item { SmallTitle(text = "Holdings (${state.balances.size})") }
            if (state.balances.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                        Text(
                            text = if (state.balancesLoading) "Loading live balances…" else "No balances loaded yet. Tap Refresh.",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            } else {
                items(state.balances, key = { "${it.chainId}_${it.address}" }) { h ->
                    val chain = ChainRegistry.chainById(h.chainId)
                    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("${h.symbol} · ${chain.name}", style = MiuixTheme.textStyles.headline2)
                                Text(h.name, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(formatAsset(h.balance, h.symbol), style = MiuixTheme.textStyles.body2)
                                h.usdValue?.let {
                                    Text(formatUsd(it), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                if (h.chainId == "rh" && !h.isNative) {
                                    TextButton(
                                        text = "Trade",
                                        onClick = { viewModel.reportUnsupportedTokenTrade(h.symbol) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.balanceErrors.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.testTag("wallet_balance_errors")) {
                            Text("Balance errors (other chains keep loading):", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                            state.balanceErrors.forEach { (cid, err) ->
                                Text("${ChainRegistry.chainById(cid).name}: $err", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            item { SmallTitle(text = "FlashExecutor Deployment") }
            item {
                val existing = state.executorFor(deployChainId)
                val allTargets = ChainRegistry.allowlistedTargetsForChain(deployChainId)
                val allowMap = state.allowlistStatusByChain[deployChainId].orEmpty()
                val allowedCount = allTargets.count { allowMap[it.lowercase()] == true }
                val unallowed = allTargets.filter { allowMap[it.lowercase()] == false }

                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("eth", "base", "arb", "rh").forEach { cid ->
                                TextButton(
                                    text = if (deployChainId == cid) "● ${cid.uppercase()}" else cid.uppercase(),
                                    onClick = {
                                        deployChainId = cid
                                        viewModel.estimateExecutorDeployGas(cid)
                                        viewModel.refreshAllowlistStatus(cid)
                                    }
                                )
                            }
                        }
                        if (!existing.isNullOrBlank()) {
                            Text(
                                text = "Deployed: ${middleEllipsis(existing, 10, 8)}",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.primary
                            )
                            Text(
                                text = when {
                                    state.allowlistCheckingChainId == deployChainId -> "Checking allowedTargets() on chain…"
                                    allowMap.isEmpty() -> "Executor deployed — tap Check Allowlist to verify targets."
                                    else -> "Executor deployed, $allowedCount targets allowed (${allTargets.size} expected)"
                                },
                                style = MiuixTheme.textStyles.footnote1,
                                color = if (unallowed.isNotEmpty()) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.testTag("wallet_allowlist_status")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    text = "Check Allowlist",
                                    onClick = { viewModel.refreshAllowlistStatus(deployChainId) }
                                )
                                TextButton(
                                    text = "Allow All (${allTargets.size})",
                                    onClick = { viewModel.allowAllTargetsOnExecutor(deployChainId) }
                                )
                            }
                            unallowed.forEach { tgt ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Blocked: ${middleEllipsis(tgt, 8, 6)}",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.error
                                    )
                                    TextButton(
                                        text = "Allow",
                                        onClick = { viewModel.allowTargetOnExecutor(deployChainId, tgt) }
                                    )
                                }
                            }
                        }
                        Text(
                            text = when {
                                !state.hasExecutorBytecode -> "Executor bytecode missing from this build"
                                !state.executorBytecodeHashOk -> "Executor bytecode SHA-256 mismatch — deployment blocked"
                                state.deployGasEstimateEth != null -> "Est. deploy gas: ${state.deployGasEstimateEth}"
                                else -> "SHA-256 verified bytecode ready to deploy."
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Button(
                            onClick = { viewModel.deployFlashExecutor(deployChainId) },
                            enabled = state.hasExecutorBytecode && state.executorBytecodeHashOk && !state.walletBusy,
                            modifier = Modifier.fillMaxWidth().testTag("wallet_deploy_executor_button")
                        ) {
                            Text(
                                text = if (!state.hasExecutorBytecode) "Executor bytecode missing from this build"
                                else "Deploy on ${deployChainId.uppercase()}",
                                color = MiuixTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateImport) {
        OverlayDialog(show = true, title = "Create or Import Wallet", onDismissRequest = { showCreateImport = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(value = nicknameText, onValueChange = { nicknameText = it }, label = "Nickname", modifier = Modifier.fillMaxWidth().testTag("wallet_nickname_input"))
                TextField(value = importText, onValueChange = { importText = it }, label = "12/24-word seed OR 64-hex EVM key", modifier = Modifier.fillMaxWidth().testTag("wallet_import_input"))
                Text("Private-key import derives EVM only. Seed phrase derives EVM, Solana, and Sui.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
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
        OverlayDialog(show = true, title = "Back Up Seed Phrase", onDismissRequest = { viewModel.clearRevealedSeed() }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text(seed, style = MiuixTheme.textStyles.body1)
                Text("Save this offline. Keys stay only on this device.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Button(onClick = { viewModel.clearRevealedSeed() }) { Text(stringResource(R.string.action_close), color = MiuixTheme.colorScheme.onPrimary) }
            }
        }
    }

    showReceiveQr?.let { (label, addr) ->
        OverlayDialog(show = true, title = label, onDismissRequest = { showReceiveQr = null }) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                LocalQrCode(content = addr, contentDescription = "$label QR code")
                Text(addr, style = MiuixTheme.textStyles.footnote1)
                Button(onClick = {
                    clipboard.setText(AnnotatedString(addr))
                    showReceiveQr = null
                }) { Text("Copy & Close", color = MiuixTheme.colorScheme.onPrimary) }
            }
        }
    }

    if (showSendDialog) {
        OverlayDialog(show = true, title = "Send (EVM / SOL)", onDismissRequest = { showSendDialog = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(value = sendChainId, onValueChange = { sendChainId = it.lowercase() }, label = "Chain id (eth/base/arb/opt/poly/bnb/avax/rh/sol)", modifier = Modifier.fillMaxWidth())
                Text(
                    "SPL token send (with recipient token-account creation) and Sui send (SUI or any coin) are not enabled yet: end-to-end mainnet verification is still pending. This build sends native SOL and EVM assets only.",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                if (sendChainId != "sol") {
                    TextField(value = sendTokenAddr, onValueChange = { sendTokenAddr = it }, label = "ERC-20 address (blank = native)", modifier = Modifier.fillMaxWidth())
                }
                TextField(value = sendTo, onValueChange = { sendTo = it; sendValidationError = null }, label = if (sendChainId == "sol") "Recipient Base58 address" else "Recipient 0x address", modifier = Modifier.fillMaxWidth().testTag("send_recipient_input"))
                TextField(value = sendAmount, onValueChange = { sendAmount = it; sendValidationError = null }, label = "Amount", modifier = Modifier.fillMaxWidth().testTag("send_amount_input"))
                sendValidationError?.let {
                    Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { showSendDialog = false })
                    Button(
                        onClick = {
                            if (sendChainId == "sol") {
                                if (!SolanaSigner.isValidAddress(sendTo)) {
                                    sendValidationError = "Invalid Solana Base58 recipient address."
                                } else if ((sendAmount.toDoubleOrNull() ?: 0.0) <= 0.0) {
                                    sendValidationError = "Enter a valid positive SOL amount."
                                } else {
                                    viewModel.sendSolanaNative(sendTo, sendAmount)
                                    showSendDialog = false
                                }
                            } else if (!EvmCrypto.isValidAddress(sendTo)) {
                                sendValidationError = "Invalid destination address (expected checksummed or hex 0x address)."
                            } else if ((sendAmount.toDoubleOrNull() ?: 0.0) <= 0.0) {
                                sendValidationError = "Enter a valid positive amount."
                            } else {
                                viewModel.sendEvmAsset(sendChainId, sendTokenAddr, sendTo, sendAmount)
                                showSendDialog = false
                            }
                        },
                        modifier = Modifier.testTag("send_submit_button")
                    ) { Text(stringResource(R.string.label_send), color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
        }
    }

    if (showSwapDialog) {
        OverlayDialog(show = true, title = "Swap (v4 / ParaSwap / Jupiter)", onDismissRequest = { showSwapDialog = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(value = swapChainId, onValueChange = { swapChainId = it.lowercase() }, label = "Chain id (eth/base/arb/opt/poly/bnb/avax/rh/sol)", modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(value = swapIn, onValueChange = { swapIn = it.uppercase() }, label = "From (symbol/0x)", modifier = Modifier.weight(1f))
                    TextField(value = swapOut, onValueChange = { swapOut = it.uppercase() }, label = "To (symbol/0x)", modifier = Modifier.weight(1f))
                }
                TextField(value = swapAmount, onValueChange = { swapAmount = it }, label = "Amount", modifier = Modifier.fillMaxWidth())
                state.walletSwapQuote?.let { q ->
                    Text("${q.provider}: ${formatAsset(q.amountOutHuman, swapOut)}", style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = "Quote", onClick = { viewModel.quoteWalletSwap(swapChainId, swapIn, swapOut, swapAmount) })
                    Button(
                        onClick = {
                            viewModel.executeWalletSwap(swapChainId, swapIn, swapOut, swapAmount)
                            showSwapDialog = false
                        },
                        enabled = !state.walletBusy
                    ) { Text("Swap Now", color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
        }
    }

    if (showAddTokenDialog) {
        OverlayDialog(show = true, title = "Add ERC-20 Token", onDismissRequest = { showAddTokenDialog = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextField(value = customTokenChainId, onValueChange = { customTokenChainId = it.lowercase() }, label = "Chain id (eth/base/arb/opt/poly/bnb/avax/rh)", modifier = Modifier.fillMaxWidth())
                TextField(value = customTokenAddress, onValueChange = { customTokenAddress = it }, label = "Token contract 0x address", modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { showAddTokenDialog = false })
                    Button(onClick = {
                        viewModel.addCustomToken(customTokenChainId, customTokenAddress)
                        customTokenAddress = ""
                        showAddTokenDialog = false
                    }) { Text("Add Token", color = MiuixTheme.colorScheme.onPrimary) }
                }
            }
        }
    }
}

@Composable
private fun AddressRow(label: String, address: String, onCopy: () -> Unit, onQr: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(middleEllipsis(address, 8, 6), style = MiuixTheme.textStyles.body2)
        }
        TextButton(text = "QR", onClick = onQr)
        TextButton(text = stringResource(R.string.action_copy), onClick = onCopy)
    }
}
