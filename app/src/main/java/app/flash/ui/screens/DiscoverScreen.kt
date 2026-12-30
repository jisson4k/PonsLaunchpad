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

private fun quoteAge(atMs: Long): String {
    if (atMs <= 0L) return "no quote"
    val s = ((System.currentTimeMillis() - atMs) / 1000L).coerceAtLeast(0L)
    return if (s < 60) "${s}s ago" else "${s / 60}m ago"
}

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
    var appliedSize by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var appliedNote by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var expandedDeal by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (state.scanDeals.isEmpty() && !state.scanRunning) viewModel.runScanner()
    }
    // Live loop: a new cycle starts about 2 s after the previous one ends, nonstop while Discover is open.
    // runScanner ignores the call while a cycle is still running, so cycles never overlap.
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(2_000L)
            if (!FlashViewModel.offlineMode) viewModel.runScanner()
        }
    }

    val effectiveById = configs.associate { (ch, cfg) -> ch.id to cfg }
    val stars = settings.starredDealIds
    val shownDeals = remember(state.scanDeals, state.strategyFilter, stars) {
        when (state.strategyFilter) {
            app.flash.ui.state.StrategyFilter.ROUND_TRIP -> state.scanDeals.filter { it.best.routeKind == app.flash.scanner.RouteKind.ROUND_TRIP }
            app.flash.ui.state.StrategyFilter.CROSS_VENUE -> state.scanDeals.filter { it.best.routeKind == app.flash.scanner.RouteKind.CROSS_VENUE }
            else -> state.scanDeals
        }.sortedWith(compareByDescending<PairDeal> { it.id in stars }.thenByDescending { it.isGreen }.thenByDescending { it.best.netProfitUsd })
    }
    var tradeMenuOpen by remember { mutableStateOf(false) }
    val notifLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val onStar: (String) -> Unit = { id ->
        val adding = id !in stars
        viewModel.toggleStar(id)
        if (adding && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
    val greens = shownDeals.count { it.isGreen }
    // Pull-to-refresh only flashes the indicator; the scan itself never blocks the list.
    var pullRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(pullRefreshing) {
        if (pullRefreshing) {
            viewModel.runScanner(force = true)
            delay(600L)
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
                        text = (if (state.scanRunning) "Live ⚡ · " else "") +
                            "${shownDeals.size} pairs · $greens green · updated ${formatRefreshTime(state.scanCompletedAtMs)}" +
                            (if (state.scanLastDurationMs > 0) " · ${state.scanLastDurationMs / 1000}s cycle" else ""),
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (greens > 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.testTag("discover_last_refresh")
                    )
                }
            }

            // ---------- Results ----------
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallTitle(text = "Deals")
                    TextButton(
                        text = if (settings.tradeManual) "Manual · ${ScanSizes.format(settings.loanSizeUsd)} ▾" else "Auto ▾",
                        onClick = { tradeMenuOpen = !tradeMenuOpen },
                        modifier = Modifier.testTag("trade_mode_menu")
                    )
                }
            }
            if (tradeMenuOpen) {
                item { TradeModeCard(state = state, viewModel = viewModel, onDone = { tradeMenuOpen = false }) }
            }
            if (shownDeals.isEmpty()) {
                item {
                    EmptyState(
                        title = if (state.scanRunning) "Scanning live routes…" else "No live quotes yet",
                        body = if (state.scanRunning) "Live quotes appear here as they land."
                        else "No deals yet. Turn on a chain below.",
                        actionLabel = "Scan now",
                        onAction = { viewModel.runScanner(force = true) },
                        tag = "discover_empty"
                    )
                }
            } else {
                items(shownDeals, key = { it.id }) { deal ->
                    DealCard(
                        deal = deal,
                        starred = deal.id in stars,
                        onStar = { onStar(deal.id) },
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
    starred: Boolean,
    onStar: () -> Unit,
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
                text = "${ScanSizes.format(best.sizeUsd)} · ${best.routeLabel} · ${quoteAge(best.quotedAtMs)}",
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
                    text = if (starred) "★ Starred" else "☆ Star",
                    onClick = onStar,
                    modifier = Modifier.testTag("deal_star_${deal.id}")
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

/** One flash-wide trade menu: Auto (ladder sizes, 0.5% slippage, any profit above zero) or Manual (the owner's values everywhere). */
@Composable
private fun TradeModeCard(state: FlashUiState, viewModel: FlashViewModel, onDone: () -> Unit) {
    val st = state.settings
    var manual by remember(st.tradeManual) { mutableStateOf(st.tradeManual) }
    var loanText by remember(st.loanSizeUsd) { mutableStateOf(String.format(Locale.US, "%.0f", st.loanSizeUsd)) }
    var slipText by remember(st.defaultSlippagePct) { mutableStateOf(st.defaultSlippagePct.toString()) }
    var minText by remember(st.minProfitUsd) { mutableStateOf(st.minProfitUsd.toString()) }
    var err by remember { mutableStateOf<String?>(null) }
    Card(modifier = Modifier.fillMaxWidth().testTag("trade_mode_card"), insideMargin = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (manual) {
                    TextButton(text = "Auto", onClick = { manual = false }, modifier = Modifier.weight(1f).testTag("trade_mode_auto"))
                    Button(onClick = { manual = true }, modifier = Modifier.weight(1f).testTag("trade_mode_manual")) { Text("● Manual", color = MiuixTheme.colorScheme.onPrimary) }
                } else {
                    Button(onClick = { manual = false }, modifier = Modifier.weight(1f).testTag("trade_mode_auto")) { Text("● Auto", color = MiuixTheme.colorScheme.onPrimary) }
                    TextButton(text = "Manual", onClick = { manual = true }, modifier = Modifier.weight(1f).testTag("trade_mode_manual"))
                }
            }
            if (!manual) {
                Text(
                    "Auto: Flash tries \$10k, \$100k and \$1M (then \$3k to \$3M where a spread shows), capped by live lender liquidity, with 0.5% slippage, and sends any deal whose fresh re-quote still nets above \$0 after loan fee and gas.",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else {
                TextField(value = loanText, onValueChange = { loanText = it }, label = "Loan size USD (every scan and flash)", modifier = Modifier.fillMaxWidth().testTag("trade_loan_input"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextField(value = slipText, onValueChange = { slipText = it }, label = "Slippage %", modifier = Modifier.weight(1f).testTag("trade_slip_input"))
                    TextField(value = minText, onValueChange = { minText = it }, label = "Min net USD", modifier = Modifier.weight(1f).testTag("trade_min_input"))
                }
            }
            err?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error) }
            Button(
                onClick = {
                    if (!manual) {
                        viewModel.setTradeMode(false); err = null; onDone()
                    } else {
                        val loan = loanText.replace(",", "").trim().toDoubleOrNull()
                        val slip = slipText.trim().toDoubleOrNull()
                        val min = minText.trim().toDoubleOrNull()
                        err = when {
                            loan == null || loan <= 0.0 -> "Enter a loan size above \$0."
                            slip == null || slip <= 0.0 || slip > 25.0 -> "Slippage must be between 0 and 25%."
                            min == null || min < 0.0 -> "Min net must be \$0 or more."
                            else -> null
                        }
                        if (err == null) { viewModel.setTradeMode(true, loan, slip, min); onDone() }
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("trade_mode_save")
            ) { Text("Apply to all of Flash", color = MiuixTheme.colorScheme.onPrimary) }
        }
    }
}
