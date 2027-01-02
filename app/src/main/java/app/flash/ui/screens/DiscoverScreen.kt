package app.flash.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.flash.crypto.ChainRegistry
import app.flash.data.AppTab
import app.flash.data.ExecutionMode
import app.flash.data.FlashSettings
import app.flash.data.ScanSizes
import app.flash.data.FlashStrategy
import app.flash.data.StrategyChip
import app.flash.execution.ExecBadge
import app.flash.execution.ExecPhase
import app.flash.scanner.Deal
import app.flash.scanner.ScanOpportunity
import app.flash.ui.components.EmptyState
import app.flash.ui.state.FlashUiState
import app.flash.ui.state.FlashViewModel
import app.flash.ui.state.SettingsPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun netText(v: Double): String = (if (v >= 0) "+" else "") + ScanSizes.format(kotlin.math.round(v * 100.0) / 100.0)

private fun ago(ms: Long, now: Long): String {
    val s = ((now - ms).coerceAtLeast(0L)) / 1000.0
    return if (s < 60) String.format(Locale.US, "%.1fs old", s) else "${(s / 60).toInt()}m old"
}

private fun updatedAgo(ms: Long, now: Long): String {
    if (ms <= 0L) return "never"
    val s = ((now - ms).coerceAtLeast(0L)) / 1000L
    return if (s < 60) "${s}s ago" else "${s / 60}m ago"
}

private fun amount(v: Double): String = String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverScreen(state: FlashUiState, viewModel: FlashViewModel) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1000L)
            now = System.currentTimeMillis()
        }
    }
    var expandedDeal by remember { mutableStateOf<String?>(null) }
    var showStatus by remember { mutableStateOf(false) }
    var showModeMenu by remember { mutableStateOf(false) }
    val armed = state.autoFlashArmedChains
    val deals = state.visibleDeals
    val greens = deals.count { it.isGreen }
    val pairs = state.cycleStats?.pairsScanned ?: deals.size

    PullToRefresh(
        // The scanner runs nonstop, so the pull-to-refresh spinner must never sit on screen.
        isRefreshing = false,
        onRefresh = { viewModel.runScanner() },
        modifier = Modifier.fillMaxSize().testTag("discover_screen"),
        contentPadding = PaddingValues(top = 0.dp)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("discover_list"),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 2dp progress line; moves while a cycle runs. Never a spinner overlay.
            item(key = "progress") {
                Box(
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                        .background(MiuixTheme.colorScheme.surfaceVariant)
                        .testTag("scan_progress_line")
                ) {
                    if (state.scanRunning) {
                        val transition = rememberInfiniteTransition(label = "scan")
                        val frac by transition.animateFloat(
                            initialValue = 0.15f,
                            targetValue = 0.9f,
                            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
                            label = "scanFraction"
                        )
                        Box(modifier = Modifier.fillMaxWidth(frac).height(2.dp).background(MiuixTheme.colorScheme.primary))
                    }
                }
            }

            // 1. Strategy toggles (Round 10): each strategy is a chip; Auto Flash is on the same row.
            item(key = "chips") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().testTag("strategy_chips_row")) {
                    val enabledChains = state.settings.enabledChainIds
                    FlashStrategy.entries.forEach { strat ->
                        val on = strat in state.settings.enabledStrategies
                        // Round 10 section 6.5: greyed with a reason when no enabled chain's executor
                        // supports this strategy (executor version + on-chain v4 runtime selectors).
                        val blockedReasons = enabledChains.mapNotNull { cid -> state.strategyBlockReason(strat, cid) }
                        val blocked = enabledChains.isNotEmpty() && blockedReasons.size == enabledChains.size
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    when {
                                        blocked -> MiuixTheme.colorScheme.surfaceVariant
                                        on -> MiuixTheme.colorScheme.primary
                                        else -> MiuixTheme.colorScheme.surfaceVariant
                                    }
                                )
                                .clickable {
                                    if (blocked) viewModel.notifyStrategyBlocked(blockedReasons.firstOrNull() ?: "${strat.label} needs executor v4")
                                    else viewModel.toggleStrategy(strat)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag(if (blocked) "strategy_chip_blocked_${strat.name.lowercase()}" else "strategy_chip_${strat.name.lowercase()}")
                        ) {
                            Text(
                                text = strat.label,
                                style = MiuixTheme.textStyles.footnote1,
                                color = when {
                                    blocked -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f)
                                    on -> MiuixTheme.colorScheme.onPrimary
                                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                                maxLines = 1
                            )
                        }
                    }
                    // Auto Flash indicator on the same row, same height as chips.
                    val wallet = state.activeWallet
                    val armed = state.autoFlashArmedChains
                    val pillText = when {
                        wallet == null || armed.isEmpty() -> "Deploy to arm"
                        !state.settings.autoFlashEnabled -> "Auto Flash OFF"
                        else -> "Auto Flash ON"
                    }
                    val pillColor = when {
                        wallet == null || armed.isEmpty() -> MiuixTheme.colorScheme.primary
                        !state.settings.autoFlashEnabled -> MiuixTheme.colorScheme.error
                        else -> Color(0xFF2E9E5B)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(pillColor.copy(alpha = 0.14f))
                            .clickable {
                                when {
                                    wallet == null || armed.isEmpty() -> viewModel.openSettings(SettingsPage.CONTRACTS)
                                    !state.settings.autoFlashEnabled -> viewModel.setAutoFlashEnabled(true)
                                    else -> viewModel.openSettings(SettingsPage.AUTO_FLASH)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("auto_flash_pill")
                    ) {
                        Text(pillText, style = MiuixTheme.textStyles.footnote1, color = pillColor, maxLines = 1)
                    }
                }
            }

            // 3. One status line: Offline / Slow network instead of silent stalls. Tap opens details.
            item(key = "status") {
                val cycleS = String.format(Locale.US, "%.1f", (state.scanCycleMs.coerceAtLeast(0L)) / 1000.0)
                val netNote = when {
                    state.networkOffline -> "Offline · "
                    state.slowNetwork -> "Slow network · "
                    else -> ""
                }
                val text = "$netNote${state.chainsSummary} · $pairs pairs · $greens green · ${cycleS}s cycle · updated ${updatedAgo(state.scanUpdatedAtMs, now)}"
                Text(
                    text = text,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (state.networkOffline || state.slowNetwork) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().clickable { showStatus = true }.padding(vertical = 2.dp).testTag("status_line")
                )
            }

            // 4. C3: Deals header with ONE Auto/Manual menu.
            item(key = "deals_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().testTag("deals_header"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Deals", style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.onSurface)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
                            .clickable { showModeMenu = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("auto_manual_menu")
                    ) {
                        Text("${state.settings.executionMode.label} ▾", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                    }
                }
            }

            // 5. Deal list (streams in; cards update in place with stable keys).
            if (state.activeWallet == null) {
                item(key = "no_wallet") {
                    EmptyState(
                        title = "Import or create a wallet",
                        body = "The scanner runs on its own. Open Wallet to import or create one.",
                        actionLabel = "Open Wallet",
                        onAction = { viewModel.selectTab(AppTab.WALLET) },
                        tag = "discover_no_wallet"
                    )
                }
            } else if (deals.isEmpty()) {
                if (state.scanRunning && state.cycleStats == null) {
                    item(key = "scanning") {
                        Card(modifier = Modifier.fillMaxWidth().testTag("discover_scanning"), insideMargin = PaddingValues(12.dp)) {
                            Text("Scanning…", style = MiuixTheme.textStyles.body2)
                        }
                    }
                } else {
                    item(key = "empty") {
                        Card(modifier = Modifier.fillMaxWidth().testTag("discover_empty"), insideMargin = PaddingValues(12.dp)) {
                            Text("No green deals right now", style = MiuixTheme.textStyles.body2)
                        }
                    }
                }
            } else {
                items(deals, key = { it.id }) { deal ->
                    DealCard(
                        cardModifier = Modifier.animateItem(),
                        deal = deal,
                        state = state,
                        viewModel = viewModel,
                        badge = state.execBadges[deal.id],
                        now = now,
                        starred = deal.id in state.settings.starredDealIds,
                        expanded = expandedDeal == deal.id,
                        onToggle = { expandedDeal = if (expandedDeal == deal.id) null else deal.id }
                    )
                }
            }

            // 6. C5: Chains section LAST, collapsed by default (Ethereum, Base, Arbitrum on by default).
            item(key = "chains_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { viewModel.toggleChainsExpanded() }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .testTag("chains_section_header"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        state.chainsSummary,
                        style = MiuixTheme.textStyles.headline2,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(if (state.chainsExpanded) "▾" else "▸", style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
            if (state.chainsExpanded) {
                item(key = "chains_list") {
                    Card(modifier = Modifier.fillMaxWidth().testTag("chains_section"), insideMargin = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                        Column {
                            ChainRegistry.CHAINS.forEach { ch ->
                                val isRh = ch.id == "rh"
                                val checked = ch.id in state.settings.enabledChainIds && !isRh
                                SwitchPreference(
                                    title = ch.name,
                                    summary = if (isRh) "disabled · no verified quote source" else if (checked) "on" else "off",
                                    checked = checked,
                                    onCheckedChange = { on -> if (!isRh) viewModel.toggleChainEnabled(ch.id, on) },
                                    modifier = Modifier.testTag("chain_toggle_${ch.id}")
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showModeMenu) {
        OverlayDialog(show = true, title = "Execution mode", onDismissRequest = { showModeMenu = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp).testTag("execution_mode_dialog")) {
                Text(
                    "Auto: Flash picks loan size, slippage and sizing itself.",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    "Manual: your loan size, slippage and optional min net, applied flash-wide.",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                ExecutionMode.entries.forEach { mode ->
                    val on = state.settings.executionMode == mode
                    Card(
                        modifier = Modifier.fillMaxWidth()
                            .clickable { viewModel.setExecutionMode(mode); showModeMenu = false }
                            .testTag("execution_mode_${mode.name.lowercase()}"),
                        insideMargin = PaddingValues(12.dp)
                    ) {
                        Text(if (on) "● ${mode.label}" else mode.label, style = MiuixTheme.textStyles.headline2)
                    }
                }
                TextButton(text = "Close", onClick = { showModeMenu = false }, modifier = Modifier.testTag("execution_mode_close"))
            }
        }
    }

    if (showStatus) {
        OverlayDialog(show = true, title = "Scan status", onDismissRequest = { showStatus = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp).testTag("status_sheet")) {
                if (state.networkOffline) {
                    Text("Offline: no network. Scanning resumes on reconnect.", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                } else if (state.slowNetwork) {
                    Text("Slow network: ${state.slowReason.ifBlank { "RPC latency above 2 s" }}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                }
                if (state.autoPausedChains.isNotEmpty()) {
                    Text("Auto Flash paused after reverts: ${state.autoPausedChains.joinToString(", ") { ChainRegistry.chainById(it).name }}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                }
                val stats = state.cycleStats
                if (stats == null) {
                    Text("No cycle finished yet", style = MiuixTheme.textStyles.footnote1)
                } else {
                    stats.chainLastRefreshMs.forEach { (cid, ts) ->
                        val name = ChainRegistry.chainById(cid).name
                        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ts))
                        Text("$name · $fmt", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurface)
                    }
                    if (stats.sourceHealth.isEmpty()) {
                        Text("All sources ok", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                    } else {
                        stats.sourceHealth.forEach { (src, status) ->
                            Text("$src: $status", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                        }
                    }
                    stats.droppedRows.take(4).forEach { d ->
                        Text(d, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, modifier = Modifier.testTag("status_dropped_row"))
                    }
                    stats.errors.take(4).forEach { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error) }
                    stats.notes.take(4).forEach { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
                }
                TextButton(text = "Close", onClick = { showStatus = false }, modifier = Modifier.testTag("status_sheet_close"))
            }
        }
    }
}

@Composable
private fun DealCard(
    cardModifier: Modifier,
    deal: Deal,
    state: FlashUiState,
    viewModel: FlashViewModel,
    badge: ExecBadge?,
    now: Long,
    starred: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val context = LocalContext.current
    val best: ScanOpportunity = deal.best
    val stale = now - best.quotedAtMs > FlashSettings.QUOTE_STALE_MS
    val amber = Color(0xFFB8860B)
    val netColor = when {
        deal.isGreen -> Color(0xFF2E9E5B)
        best.candidate -> amber
        best.netProfitUsd >= 0.0 -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        else -> MiuixTheme.colorScheme.error
    }
    Card(
        modifier = cardModifier.fillMaxWidth().alpha(if (stale) 0.55f else 1f).clickable { onToggle() }.testTag("deal_card_${deal.id}"),
        insideMargin = PaddingValues(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    // C4: star button on every card.
                    Text(
                        text = if (starred) "★" else "☆",
                        style = MiuixTheme.textStyles.headline2,
                        color = if (starred) Color(0xFFE0A100) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { viewModel.toggleStar(deal.id) }.padding(horizontal = 4.dp).testTag("deal_star_${deal.id}")
                    )
                    Box(
                        modifier = Modifier.size(10.dp).clip(CircleShape)
                            .background(chainColor(deal.chainId))
                    )
                    Text(
                        text = " ${deal.chainName} · ${deal.pairLabel}",
                        style = MiuixTheme.textStyles.headline2,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                if (badge != null) {
                    val badgeColor = when (badge.phase) {
                        ExecPhase.DONE -> Color(0xFF2E9E5B)
                        ExecPhase.SKIPPED -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        ExecPhase.FAILED -> MiuixTheme.colorScheme.error
                        else -> MiuixTheme.colorScheme.primary
                    }
                    Text(
                        text = badge.label,
                        style = MiuixTheme.textStyles.footnote1,
                        color = badgeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 150.dp).clickable(enabled = badge.explorerUrl.startsWith("https://")) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(badge.explorerUrl))) }
                        }.testTag("deal_badge_${deal.id}")
                    )
                } else {
                    Text(if (best.candidate) "Candidate" else netText(best.netProfitUsd), style = MiuixTheme.textStyles.headline2, color = netColor, maxLines = 1)
                }
                if (!expanded) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
                            .clickable { viewModel.executeDealManually(deal.id) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag("deal_flash_${deal.id}")
                    ) {
                        Text("⚡", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .testTag("deal_strategy_pill_${deal.id}")
            ) {
                Text(
                    text = deal.best.strategy.pill,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1
                )
            }
            Text(
                text = "${amount(best.amountInHuman)} ${best.tokenInSymbol} · ${best.routeLabel} · ${best.loanFeeLabel}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.testTag("deal_line2_${deal.id}")
            )
            Text(
                text = "Gross ${netText(best.grossDiffUsd)} · Gas ${ScanSizes.format(kotlin.math.round(best.gasUsd * 100) / 100)} · Dust ${ScanSizes.format(kotlin.math.round(best.dustLossUsd * 100) / 100)} · blk ${best.verifiedBlock} · ${ago(if (best.verifiedAtMs > 0) best.verifiedAtMs else best.quotedAtMs, now)}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("deal_line3_${deal.id}")
            )
            // Round 10 section 6.5: greyed card reason when this chain's executor cannot run the strategy.
            val strategyBlock = state.strategyBlockReason(best.strategy, deal.chainId)
            if (strategyBlock != null) {
                Text(
                    text = strategyBlock,
                    style = MiuixTheme.textStyles.footnote1,
                    color = amber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("deal_strategy_blocked_${deal.id}")
                )
            }
            // W1.6: one short skip/gone reason on the card, never more than one line.
            if (best.skipReason.isNotBlank()) {
                Text(
                    text = best.skipReason,
                    style = MiuixTheme.textStyles.footnote1,
                    color = amber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("deal_skip_${deal.id}")
                )
            }

            if (expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(top = 6.dp).testTag("deal_expanded_${deal.id}")
                ) {
                    badge?.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                        Text("Reason: $detail", style = MiuixTheme.textStyles.footnote1, color = amber, modifier = Modifier.testTag("deal_detail_${deal.id}"))
                    }
                    best.legs.forEachIndexed { idx, leg ->
                        val full = best.fullBalanceLegs.getOrNull(idx) == true
                        Text(
                            "${leg.source}: ${amount(leg.amountOutHuman)} ${leg.toSymbol} (${leg.fromSymbol} → ${leg.toSymbol})" + if (full) " · full balance" else "",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    Text("Lender: ${best.lenderName} · fee ${if ((best.loanFeeBps ?: 0) == 0) "0%" else "${(best.loanFeeBps ?: 0) / 100.0}%"}",
                        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text("Gas: ${best.gasNote}", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text("Sizing: Uniswap v3 legs spend the full balance (no haircut, dust \$0). ParaSwap/Kyber legs are sized on minimum guaranteed output at ${best.slippageBps} bps and their real dust is counted in net.",
                        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text("Sizes", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                    deal.bySize.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().testTag("deal_size_row_${deal.id}_${row.sizeUsd.toInt()}"),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${ScanSizes.format(row.sizeUsd)} · ${row.routeLabel}", style = MiuixTheme.textStyles.footnote1, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(netText(row.netProfitUsd), style = MiuixTheme.textStyles.footnote1,
                                color = if (row.isGreen) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        val busy = badge?.phase == ExecPhase.SIGNING || badge?.phase == ExecPhase.SENT
                        Button(
                            onClick = { viewModel.executeDealManually(deal.id) },
                            enabled = state.activeWallet != null && !busy,
                            modifier = Modifier.testTag("deal_flash_${deal.id}")
                        ) {
                            Text("⚡ Execute", color = MiuixTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }
    }
}

private fun chainColor(chainId: String): Color = when (chainId) {
    "eth" -> Color(0xFF627EEA)
    "base" -> Color(0xFF0052FF)
    "arb" -> Color(0xFF28A0F0)
    "opt" -> Color(0xFFFF0420)
    "poly" -> Color(0xFF8247E5)
    "bnb" -> Color(0xFFF0B90B)
    "avax" -> Color(0xFFE84142)
    else -> Color(0xFF6B7280)
}
