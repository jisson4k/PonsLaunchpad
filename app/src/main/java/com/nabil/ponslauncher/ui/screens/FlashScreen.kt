package com.nabil.ponslauncher.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.nabil.ponslauncher.crypto.FlashStrategyBuilder
import com.nabil.ponslauncher.crypto.LoanSizing
import com.nabil.ponslauncher.data.AppTab
import com.nabil.ponslauncher.data.CustomFlashStep
import com.nabil.ponslauncher.data.CustomStepKind
import com.nabil.ponslauncher.data.FlashStrategy
import com.nabil.ponslauncher.ui.components.SafeDropdown
import com.nabil.ponslauncher.ui.components.formatAsset
import com.nabil.ponslauncher.ui.components.formatSignedUsd
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.state.FlashBackend
import com.nabil.ponslauncher.ui.state.FlashUiState
import com.nabil.ponslauncher.ui.state.FlashViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import java.util.UUID

/**
 * TAB 2 — FLASH (owner of flash loan building, eth_call simulation and signing).
 * Execute is enabled strictly when the on-chain eth_call against FlashExecutor succeeds.
 */
@Composable
fun FlashScreen(state: FlashUiState, viewModel: FlashViewModel) {
    val enabledChains = remember(state.settings.enabledChainIds) {
        ChainRegistry.CHAINS.filter { it.id in state.settings.enabledChainIds }.ifEmpty { ChainRegistry.CHAINS }
    }
    var selectedChainId by remember { mutableStateOf(enabledChains.firstOrNull()?.id ?: "eth") }
    var selectedStrategy by remember { mutableStateOf(FlashStrategy.ARBITRAGE) }
    val lenders = remember(selectedChainId) { ChainRegistry.lendersForChain(selectedChainId) }
    var selectedLenderId by remember(selectedChainId) {
        mutableStateOf(lenders.firstOrNull { it.verified }?.id ?: lenders.firstOrNull()?.id.orEmpty())
    }
    val tokens = remember(selectedChainId) { ChainRegistry.tokensForChain(selectedChainId) }
    var tokenInSym by remember(selectedChainId) { mutableStateOf(tokens.firstOrNull()?.symbol.orEmpty()) }
    var tokenOutSym by remember(selectedChainId) { mutableStateOf(tokens.getOrNull(1)?.symbol ?: tokens.firstOrNull()?.symbol.orEmpty()) }
    var amountText by remember { mutableStateOf("") }
    var amountTouched by remember { mutableStateOf(false) }
    var borrowerText by remember { mutableStateOf("") }
    val customSteps = remember { mutableStateListOf<CustomFlashStep>() }

    // Keep the selected lender valid when the chain changes (without removing the row).
    LaunchedEffect(selectedChainId) {
        val current = ChainRegistry.lendersForChain(selectedChainId)
        if (current.none { it.id == selectedLenderId }) {
            selectedLenderId = current.firstOrNull { it.verified }?.id ?: current.firstOrNull()?.id.orEmpty()
        }
    }

    LaunchedEffect(state.flashPrefill?.nonce) {
        state.flashPrefill?.let { pf ->
            selectedChainId = pf.chainId
            selectedStrategy = pf.strategy
            if (pf.tokenInSymbol.isNotBlank()) tokenInSym = pf.tokenInSymbol
            if (pf.tokenOutSymbol.isNotBlank()) tokenOutSym = pf.tokenOutSymbol
            if (pf.amountHuman.isNotBlank()) {
                amountText = pf.amountHuman
                amountTouched = true
            }
            if (pf.borrowerAddress.isNotBlank()) borrowerText = pf.borrowerAddress
        }
    }

    // Default borrow size: Settings loan size in USD converted with a live price.
    val priceUsd = viewModel.priceUsdFor(selectedChainId, tokenInSym)
    val inDecimals = tokens.firstOrNull { it.symbol.equals(tokenInSym, true) }?.decimals ?: 18
    LaunchedEffect(selectedChainId, tokenInSym, state.settings.loanSizeUsd, priceUsd) {
        if (!amountTouched) {
            val conv = priceUsd?.let { LoanSizing.usdToToken(state.settings.loanSizeUsd, it, inDecimals) }
            if (conv != null) amountText = String.format(Locale.US, "%.8f", conv.tokenAmount).trimEnd('0').trimEnd('.')
        }
    }

    val chain = ChainRegistry.chainById(selectedChainId)
    val executorAddress = state.executorFor(chain.id)
    val sim = state.flashSimulation
    val canExecute = state.activeWallet != null &&
        !executorAddress.isNullOrBlank() &&
        sim != null && sim.simulatedOnChain && sim.isSuccess &&
        sim.calldataHex.isNotBlank() && !state.flashExecuting

    val chainItems = remember(enabledChains) { enabledChains.map { it.name } }
    val strategyItems = remember(selectedChainId) {
        FlashStrategy.entries.map { st ->
            val note = FlashStrategyBuilder.chainSupportNote(st, selectedChainId)
            if (note == null) st.label else "${st.label} (Unavailable)"
        }
    }
    val lenderItems = remember(lenders) {
        lenders.map { l ->
            val fee = l.feeBps?.let { "$it bps" } ?: "var"
            val tag = if (l.verified) fee else "Not verified yet"
            "${l.name} ($tag)"
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("flash_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.flash_subtitle),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        if (state.activeWallet == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.label_no_wallet), style = MiuixTheme.textStyles.headline2)
                        Text(
                            "Create or import a wallet first to deploy FlashExecutor and sign flash loans.",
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

        item { SmallTitle(text = "Configuration") }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    SafeDropdown(
                        title = stringResource(R.string.flash_pick_chain),
                        items = chainItems,
                        selectedIndex = enabledChains.indexOfFirst { it.id == selectedChainId }.coerceAtLeast(0),
                        onSelect = { idx -> enabledChains.getOrNull(idx)?.let { selectedChainId = it.id } },
                        modifier = Modifier.testTag("flash_chain_dropdown")
                    )
                    SafeDropdown(
                        title = stringResource(R.string.flash_pick_strategy),
                        items = strategyItems,
                        selectedIndex = FlashStrategy.entries.indexOf(selectedStrategy).coerceAtLeast(0),
                        onSelect = { idx -> FlashStrategy.entries.getOrNull(idx)?.let { selectedStrategy = it } },
                        modifier = Modifier.testTag("flash_strategy_dropdown")
                    )
                    // Always in composition; disabled (not removed) when a chain has no lenders.
                    SafeDropdown(
                        title = stringResource(R.string.flash_pick_lender),
                        items = lenderItems,
                        selectedIndex = lenders.indexOfFirst { it.id == selectedLenderId }.coerceAtLeast(0),
                        enabled = lenders.isNotEmpty(),
                        summary = if (lenders.isEmpty()) "No verified lender on this chain" else null,
                        onSelect = { idx -> lenders.getOrNull(idx)?.let { selectedLenderId = it.id } },
                        modifier = Modifier.testTag("flash_lender_dropdown")
                    )
                }
            }
        }

        item {
            val stratNote = FlashStrategyBuilder.chainSupportNote(selectedStrategy, selectedChainId)
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(selectedStrategy.summary, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    stratNote?.let {
                        Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(value = tokenInSym, onValueChange = { tokenInSym = it.uppercase() }, label = "Borrow / debt token", modifier = Modifier.weight(1f))
                        TextField(value = tokenOutSym, onValueChange = { tokenOutSym = it.uppercase() }, label = "Target / collateral", modifier = Modifier.weight(1f))
                    }
                    TextField(
                        value = amountText,
                        onValueChange = { amountText = it; amountTouched = true },
                        label = "Borrow amount",
                        modifier = Modifier.fillMaxWidth().testTag("flash_amount_input")
                    )
                    val loanLine = if (priceUsd != null && priceUsd > 0) {
                        val conv = LoanSizing.usdToToken(state.settings.loanSizeUsd, priceUsd, inDecimals)
                        "Settings loan size ${LoanSizing.formatPreset(state.settings.loanSizeUsd)} ≈ " +
                            (conv?.let { formatAsset(it.tokenAmount, tokenInSym) } ?: "unavailable") +
                            " (live price ${formatUsd(priceUsd)}/${tokenInSym})"
                    } else {
                        "Settings loan size ${LoanSizing.formatPreset(state.settings.loanSizeUsd)} · no live price for $tokenInSym"
                    }
                    Text(loanLine, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.testTag("flash_loan_size_line"))
                    TextButton(
                        text = "Use Settings loan size",
                        onClick = { amountTouched = false }
                    )
                    if (selectedStrategy == FlashStrategy.LIQUIDATION) {
                        TextField(value = borrowerText, onValueChange = { borrowerText = it }, label = "Borrower 0x address", modifier = Modifier.fillMaxWidth().testTag("flash_borrower_input"))
                    }
                }
            }
        }

        if (selectedStrategy == FlashStrategy.CUSTOM) {
            item { SmallTitle(text = "Custom Steps (${customSteps.size})") }
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        customSteps.forEachIndexed { idx, s ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${idx + 1}. ${s.kind.label}: ${s.tokenIn} → ${s.tokenOut} (${s.amount})", style = MiuixTheme.textStyles.body2)
                                TextButton(text = "Remove", onClick = { if (idx in customSteps.indices) customSteps.removeAt(idx) })
                            }
                        }
                        TextButton(
                            text = "+ Add Swap Step",
                            onClick = {
                                customSteps.add(
                                    CustomFlashStep(UUID.randomUUID().toString(), CustomStepKind.SWAP, "ParaSwap", tokenInSym, tokenOutSym, amountText)
                                )
                            }
                        )
                    }
                }
            }
        }

        item {
            Button(
                onClick = {
                    viewModel.simulateFlashLoan(
                        chain = chain,
                        lenderId = selectedLenderId,
                        strategy = selectedStrategy,
                        tokenInSymbol = tokenInSym,
                        tokenOutSymbol = tokenOutSym,
                        amountHuman = amountText,
                        borrowerAddress = borrowerText,
                        customSteps = customSteps.toList()
                    )
                },
                enabled = !state.flashSimulating,
                modifier = Modifier.fillMaxWidth().testTag("flash_simulate_button")
            ) {
                Text(
                    text = if (state.flashSimulating) "Running eth_call simulation…" else "Simulate on Chain (eth_call)",
                    color = MiuixTheme.colorScheme.onPrimary
                )
            }
        }

        if (sim != null) {
            item { SmallTitle(text = if (sim.simulatedOnChain) "On-Chain eth_call Result (Block #${sim.simulatedBlock})" else "Simulation Status") }
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = when {
                                sim.unallowlistedTarget != null -> "Router not allowlisted"
                                sim.simulatedOnChain && sim.isSuccess -> "eth_call passed"
                                else -> stringResource(R.string.label_not_profitable)
                            },
                            style = MiuixTheme.textStyles.headline2,
                            color = if (sim.simulatedOnChain && sim.isSuccess) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error
                        )
                        if (sim.routeSummary.isNotBlank()) {
                            Text(sim.routeSummary, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        sim.liquidityNote?.let {
                            Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        sim.stepDescriptions.forEach { stepLine ->
                            Text("• $stepLine", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        if (sim.simulatedOnChain && sim.isSuccess && sim.assetSymbol.isNotBlank()) {
                            Text("Gross: ${formatAsset(sim.grossProfitToken, sim.assetSymbol)} (${formatSignedUsd(sim.grossProfitUsd)})", style = MiuixTheme.textStyles.body2)
                            Text("Loan fee: ${formatUsd(sim.loanFeeUsd)} · Est. gas: ${formatUsd(sim.gasFeeUsd)}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Text("Net: ${formatSignedUsd(sim.netProfitUsd)}", style = MiuixTheme.textStyles.headline2)
                        }
                        if (sim.profitRecipient.isNotBlank()) {
                            Text(
                                FlashBackend.beneficiaryLine(sim.profitRecipient),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.testTag("flash_profit_recipient")
                            )
                        }
                        sim.approvals.forEach { ap ->
                            Text("Same tap sends approval first: ${ap.label}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        sim.revertReason?.let {
                            Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, modifier = Modifier.testTag("flash_revert_reason"))
                        }
                        if (sim.unallowlistedTarget != null || sim.revertReason?.contains("TargetNotAllowed") == true) {
                            Button(
                                onClick = { viewModel.openWalletToAllowTarget(chain.id) },
                                modifier = Modifier.fillMaxWidth().testTag("flash_open_wallet_allow_button")
                            ) {
                                Text("Open Wallet to Allow Router", color = MiuixTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val reasonText = when {
                        state.activeWallet == null -> "Create or import a wallet first."
                        executorAddress.isNullOrBlank() && !state.hasExecutorBytecode -> "Executor bytecode missing from this build (built on GitHub CI with Foundry)."
                        executorAddress.isNullOrBlank() -> "Deploy FlashExecutor in Wallet tab first for ${chain.name}."
                        sim == null -> "Run on-chain eth_call simulation before executing."
                        !sim.simulatedOnChain || !sim.isSuccess -> "Execute unlocks only when eth_call succeeds above minProfit."
                        else -> "Ready to sign exact calldata simulated at block #${sim.simulatedBlock}. Profit goes to ${state.activeWallet?.evmAddress.orEmpty()}."
                    }
                    Text(reasonText, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Button(
                        onClick = { viewModel.executeSimulatedFlash(chain.id) },
                        enabled = canExecute,
                        modifier = Modifier.fillMaxWidth().testTag("flash_execute_button")
                    ) {
                        Text(
                            text = if (state.flashExecuting) "Signing & sending…" else "Execute (One-Tap)",
                            color = MiuixTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}
