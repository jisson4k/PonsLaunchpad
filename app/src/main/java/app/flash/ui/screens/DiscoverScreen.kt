package app.flash.ui.screens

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.flash.crypto.ChainRegistry
import app.flash.crypto.LoanSizing
import app.flash.data.AppTab
import app.flash.data.ChainConfigResolver
import app.flash.data.ChainFamily
import app.flash.data.ChainOverride
import app.flash.data.ChainSpec
import app.flash.data.DealStatus
import app.flash.data.EffectiveChainConfig
import app.flash.data.ScanSizes
import app.flash.scanner.FamilyContextFactory
import app.flash.scanner.PairDeal
import app.flash.scanner.ScanOpportunity
import app.flash.scanner.ScanSuggestion
import app.flash.scanner.ScanSourceRegistry
import app.flash.ui.components.EmptyState
import app.flash.ui.components.middleEllipsis
import app.flash.ui.state.FlashUiState
import app.flash.ui.state.FlashViewModel
import app.flash.ui.state.SettingsPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatRefreshTime(ms: Long): String =
    if (ms <= 0L) "never" else SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ms))

private fun usdSigned(v: Double): String = (if (v >= 0) "+" else "") + ScanSizes.format(v)

/**
 * TAB 1 — DISCOVER: the scanner's single home. Dashboard (settings per family), status strip,
 * Hot now, live results with size tables and suggestions, and one-tap deal actions.
 * Nothing about scanning lives on any other tab.
 */
@Composable
fun DiscoverScreen(state: FlashUiState, viewModel: FlashViewModel) {
    val settings = state.settings
    val configs: List<Pair<ChainSpec, EffectiveChainConfig>> = remember(settings) {
        ChainRegistry.CHAINS.map { it to ChainConfigResolver.effective(settings, it.id) }
    }
    val minRefreshSec = configs.filter { it.second.enabled }.minOfOrNull { it.second.autoRefreshSec } ?: settings.autoRefreshSec
    var appliedSize by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var appliedNote by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var expandedDeal by remember { mutableStateOf<String?>(null) }
    var minNetText by remember(settings.minProfitUsd) { mutableStateOf(settings.minProfitUsd.toString()) }

    LaunchedEffect(Unit) {
        if (state.scanDeals.isEmpty() && !state.scanRunning) viewModel.runScanner()
    }
    // Real auto-refresh timer (not a UI delay): runs a live cycle every minRefreshSec seconds while Discover is open.
    LaunchedEffect(minRefreshSec) {
        while (isActive) {
            delay(minRefreshSec * 1000L)
            if (!FlashViewModel.offlineMode && !state.scanRunning) viewModel.runScanner()
        }
    }

    val effectiveById = configs.associate { (ch, cfg) -> ch.id to cfg }
    val greens = state.scanDeals.count { it.isGreen }
    // Pull-to-refresh only flashes the indicator; the scan itself never blocks the list.
    var pullRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(pullRefreshing) {
        if (pullRefreshing) {
            viewModel.runScanner()
            pullRefreshing = false
        }
    }

    PullToRefresh(
        isRefreshing = pullRefreshing,
        onRefresh = { pullRefreshing = true },
        modifier = Modifier.fillMaxSize().testTag("discover_screen"),
        contentPadding = PaddingValues(top = 0.dp)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("discover_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.activeWallet == null) {
                item {
                    EmptyState(
                        title = "No wallet yet",
                        body = "The scanner is read-only. Create or import a wallet to run a deal in one tap.",
                        actionLabel = "Go to Wallet",
                        onAction = { viewModel.selectTab(AppTab.WALLET) },
                        tag = "discover_no_wallet"
                    )
                }
            }

            // ---------- Status line ----------
            item {
                Card(modifier = Modifier.fillMaxWidth().testTag("discover_status_strip"), insideMargin = PaddingValues(12.dp)) {
                    Text(
                        text = (if (state.scanRunning) "Scanning… · " else "") +
                            "${state.scanDeals.size} pairs · $greens green · updated ${formatRefreshTime(state.scanCompletedAtMs)}" +
                            (if (state.scanLastDurationMs > 0) " · ${state.scanLastDurationMs / 1000}s cycle" else ""),
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (greens > 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.testTag("discover_last_refresh")
                    )
                }
            }

            // ---------- Results ----------
            item {
                SmallTitle(text = "Deals")
            }
            if (state.scanDeals.isEmpty()) {
                item {
                    EmptyState(
                        title = if (state.scanRunning) "Scanning live routes…" else "No live quotes yet",
                        body = if (state.scanRunning) "Live quotes appear here as they land."
                        else "No deals yet. Enable a chain in Scan settings below.",
                        actionLabel = "Scan now",
                        onAction = { viewModel.runScanner() },
                        tag = "discover_empty"
                    )
                }
            } else {
                items(state.scanDeals, key = { it.id }) { deal ->
                    DealCard(
                        deal = deal,
                        state = state,
                        viewModel = viewModel,
                        appliedSize = appliedSize[deal.id],
                        appliedNote = appliedNote[deal.id],
                        expanded = expandedDeal == deal.id,
                        onToggleExpand = { expandedDeal = if (expandedDeal == deal.id) null else deal.id },
                        onUseSize = { size ->
                            appliedSize = appliedSize + (deal.id to size)
                            appliedNote = appliedNote + (deal.id to "Applied size ${ScanSizes.format(size)}. Flash re-quotes every leg before it sends.")
                        },
                        onApplySuggestion = { suggestion ->
                            when (suggestion) {
                                is ScanSuggestion.BetterSize -> {
                                    appliedSize = appliedSize + (deal.id to suggestion.sizeUsd)
                                    appliedNote = appliedNote + (deal.id to "Applied size ${ScanSizes.format(suggestion.sizeUsd)}.")
                                }
                                is ScanSuggestion.BetterRoute -> {
                                    appliedSize = appliedSize + (deal.id to suggestion.sizeUsd)
                                    appliedNote = appliedNote + (deal.id to "Applied ${suggestion.routeLabel} at ${ScanSizes.format(suggestion.sizeUsd)}. Flash re-quotes the best live route.")
                                }
                                is ScanSuggestion.CheaperLender -> {
                                    appliedNote = appliedNote + (deal.id to "The flash engine picks the lowest-fee verified lender on ${deal.chainName} (${suggestion.lenderName} at ${suggestion.feeBps} bps).")
                                }
                                is ScanSuggestion.WaitForGas -> {
                                    appliedNote = appliedNote + (deal.id to "Waiting for gas ≤ ${String.format(Locale.US, "%.4f", suggestion.targetGwei)} gwei. Auto-refresh keeps checking.")
                                    viewModel.setHeaderChain(deal.chainId)
                                }
                                is ScanSuggestion.OtherChain -> {
                                    viewModel.setHeaderChain(suggestion.chainId)
                                    appliedNote = appliedNote + (deal.id to "Green now on ${suggestion.chainName}. Its card is listed above.")
                                }
                            }
                        }
                    )
                }
            }

            // ---------- Scanner dashboard ----------
            item { SmallTitle(text = "Scan settings") }
            item {
                Card(modifier = Modifier.fillMaxWidth().testTag("scanner_dashboard"), insideMargin = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Sizes: " + ScanSizes.forLoanSize(settings.loanSizeUsd).joinToString(" · ") { ScanSizes.format(it) },
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.testTag("dashboard_sizes")
                        )
                        // Global defaults: min net, loan size, depth, auto-refresh.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextField(
                                value = minNetText,
                                onValueChange = { minNetText = it },
                                label = "Min net (USD)",
                                modifier = Modifier.weight(1f).testTag("dashboard_min_net_input")
                            )
                            TextButton(
                                text = "Save",
                                onClick = {
                                    val v = minNetText.trim().toDoubleOrNull()
                                    if (v != null && v >= 0.0) {
                                        viewModel.setGlobalMinNet(v)
                                        appliedNote = appliedNote + ("global" to "Global min net set to ${ScanSizes.format(v)}")
                                    } else {
                                        appliedNote = appliedNote + ("global" to "Enter a non-negative min net.")
                                    }
                                },
                                modifier = Modifier.testTag("dashboard_min_net_save")
                            )
                        }
                        Text(
                            text = "Loan size: ${LoanSizing.formatPreset(settings.loanSizeUsd)} (Settings)",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Pairs per chain: ${settings.scanDepth}", style = MiuixTheme.textStyles.footnote1, modifier = Modifier.weight(1f))
                            TextButton(text = "−", onClick = { viewModel.setScanDepth(settings.scanDepth - 1) }, modifier = Modifier.testTag("dashboard_depth_minus"))
                            TextButton(text = "+", onClick = { viewModel.setScanDepth(settings.scanDepth + 1) }, modifier = Modifier.testTag("dashboard_depth_plus"))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Auto-refresh: every ${minRefreshSec}s", style = MiuixTheme.textStyles.footnote1, modifier = Modifier.weight(1f))
                            TextButton(text = "−5s", onClick = { viewModel.setAutoRefreshSec(minRefreshSec - 5) }, modifier = Modifier.testTag("dashboard_refresh_minus"))
                            TextButton(text = "+5s", onClick = { viewModel.setAutoRefreshSec(minRefreshSec + 5) }, modifier = Modifier.testTag("dashboard_refresh_plus"))
                        }
                        appliedNote["global"]?.let {
                            Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                        }
                    }
                }
            }

            // EVM section
            item { SmallTitle(text = "Chains") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        ChainRegistry.CHAINS.filter { it.family == ChainFamily.EVM }.forEach { ch ->
                            val cfg = effectiveById[ch.id] ?: return@forEach
                            val sources = ScanSourceRegistry.evmSourcesFor(ch) { null }
                            val lenders = ChainRegistry.lendersForChain(ch.id).filter { it.verified && it.feeBps != null }
                            val allowedSources = cfg.dexSourcesAllowed
                            val dictSources = sources.filter { allowedSources == null || it.id in allowedSources }
                            val dictLenders = lenders.filter { cfg.lendersAllowed == null || it.id in cfg.lendersAllowed }
                            SwitchPreference(
                                title = ch.name,
                                summary = if (dictSources.isEmpty()) "No verified DEX quotes" else "${dictSources.size} DEX · ${dictLenders.size} lenders",
                                checked = cfg.enabled,
                                onCheckedChange = { checked ->
                                    val base = settings.chainOverrides[ch.id] ?: ChainOverride()
                                    viewModel.setChainOverride(ch.id, base.copy(enabled = checked))
                                    if (checked) viewModel.setHeaderChain(ch.id)
                                },
                                modifier = Modifier.testTag("chain_toggle_${ch.id}")
                            )
                        }
                    }
                }
            }

            // Solana section
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    val cfg = effectiveById["sol"]
                    if (cfg != null) {
                        SwitchPreference(
                            title = "Solana",
                            summary = "Jupiter · Kamino, MarginFi",
                            checked = cfg.enabled,
                            onCheckedChange = { checked ->
                                val base = settings.chainOverrides["sol"] ?: ChainOverride()
                                viewModel.setChainOverride("sol", base.copy(enabled = checked))
                                if (checked) viewModel.setHeaderChain("sol")
                            },
                            modifier = Modifier.testTag("chain_toggle_sol")
                        )
                    }
                }
            }

            // Sui section
            item {
                Card(modifier = Modifier.fillMaxWidth().testTag("sui_section"), insideMargin = PaddingValues(12.dp)) {
                    Text(
                        text = "Sui scan is off: no verified quote API yet.",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }

            // Liquidations (settings live here; list and actions live in Positions)
                        item {
                Card(modifier = Modifier.fillMaxWidth().testTag("dashboard_liquidations"), insideMargin = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Liquidations: ${state.liquidationOpps.size} found · ${formatRefreshTime(state.liquidationsLastRefreshMs)}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { viewModel.scanLiquidations() },
                                enabled = !state.liquidationsScanning,
                                modifier = Modifier.weight(1f).testTag("discover_liq_scan_button")
                            ) {
                                Text(if (state.liquidationsScanning) "Scanning…" else "Scan", color = MiuixTheme.colorScheme.onPrimary, maxLines = 1)
                            }
                            TextButton(text = "Positions", onClick = { viewModel.selectTab(AppTab.POSITIONS) }, modifier = Modifier.weight(1f))
                        }
                        state.liquidationsError?.let {
                            Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                        }
                    }
                }
            }

            // Notes and errors
            if (state.scanNotes.isNotEmpty() || state.scanErrors.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().testTag("discover_errors"), insideMargin = PaddingValues(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            state.scanNotes.filterNot { it.startsWith("Sui scan") }.distinct().forEach {
                                Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            state.scanErrors.distinct().take(3).forEach {
                                Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

        }
    }
}

@Composable
private fun DealCard(
    deal: PairDeal,
    state: FlashUiState,
    viewModel: FlashViewModel,
    appliedSize: Double?,
    appliedNote: String?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onUseSize: (Double) -> Unit,
    onApplySuggestion: (ScanSuggestion) -> Unit
) {
    val best: ScanOpportunity = deal.best
    val result = state.dealResults[deal.id]
    val netColor = if (deal.isGreen) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onToggleExpand() }.testTag("deal_card_${deal.id}"),
        insideMargin = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${deal.chainName} · ${deal.pairLabel}", style = MiuixTheme.textStyles.headline2)
                Text(usdSigned(best.netProfitUsd), style = MiuixTheme.textStyles.headline2, color = netColor)
            }
            Text(
                text = "${ScanSizes.format(best.sizeUsd)} · ${best.routeLabel}",
                style = MiuixTheme.textStyles.footnote1,
                color = if (deal.isGreen) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.testTag("deal_best_${deal.id}")
            )
            Text(
                text = "Gross ${usdSigned(best.grossDiffUsd)} · Loan fee ${ScanSizes.format(best.loanFeeUsd)} (${best.loanFeeLabel}) · Gas ${ScanSizes.format(best.gasUsd)}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )

            // Full size table (tap the card to open).
            if (expanded) {
            Text(
                    text = "In ${best.amountInHuman} ${best.tokenInSymbol} → " + best.legs.joinToString(" → ") { "${ScanSizes.format(it.amountOutHuman).let { _ -> "%.6f".format(Locale.US, it.amountOutHuman).trimEnd('0').trimEnd('.') }} ${it.toSymbol} (${it.source})" },
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            Text(
                    text = "Net ${usdSigned(best.netProfitUsd)} · quote ${best.quoteTimeMs} ms · source ${best.source}" + if (best.liquidityCapped) " · capped by lender liquidity" else "",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = "Gas: ${best.gasNote} · DEX fees: ${best.dexFeeNote}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )

                Text("Sizes", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                deal.bySize.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().testTag("deal_size_row_${deal.id}_${row.sizeUsd.toInt()}"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${ScanSizes.format(row.sizeUsd)} → ${row.routeLabel}",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                "net ${usdSigned(row.netProfitUsd)} · gross ${usdSigned(row.grossDiffUsd)} · gas ${ScanSizes.format(row.gasUsd)}",
                                style = MiuixTheme.textStyles.footnote1,
                                color = if (row.isGreen) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        if (appliedSize == null || kotlin.math.abs(appliedSize - row.sizeUsd) > 0.01) {
                            TextButton(text = "Use", onClick = { onUseSize(row.sizeUsd) }, modifier = Modifier.testTag("deal_use_size_${deal.id}_${row.sizeUsd.toInt()}"))
                        } else {
                            Text("● used", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                        }
                    }
                }
            }

            // Live suggestions for red deals.
            if (expanded && !deal.isGreen && deal.suggestions.isNotEmpty()) {
                Text("To turn green", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                deal.suggestions.forEachIndexed { idx, sug ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(sug.text, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        TextButton(text = "Apply", onClick = { onApplySuggestion(sug) }, modifier = Modifier.testTag("deal_apply_${deal.id}_$idx"))
                    }
                }
            }
            appliedNote?.let {
                Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.testTag("deal_applied_${deal.id}"))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { viewModel.flashDeal(deal.id, appliedSize ?: best.sizeUsd) },
                    enabled = state.activeWallet != null && result?.status != DealStatus.RUNNING,
                    modifier = Modifier.testTag("deal_flash_${deal.id}")
                ) {
                    Text(if (result?.status == DealStatus.RUNNING) "Running…" else "⚡ Flash", color = MiuixTheme.colorScheme.onPrimary)
                }
                TextButton(
                    text = "Edit",
                    onClick = { viewModel.editDealInFlash(deal.id, appliedSize ?: best.sizeUsd) },
                    modifier = Modifier.testTag("deal_edit_${deal.id}")
                )
            }
            result?.let { res ->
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
                    modifier = Modifier.testTag("deal_result_${deal.id}")
                )
            }
        }
    }
}
