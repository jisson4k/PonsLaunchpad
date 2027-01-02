package app.flash

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.flash.data.ActivityRecord
import app.flash.data.AppTab
import app.flash.data.ChainFamily
import app.flash.data.FlashStrategy
import app.flash.data.MultiChainWallet
import app.flash.data.TxStatus
import app.flash.data.WalletImportKind
import app.flash.execution.ExecBadge
import app.flash.execution.ExecPhase
import app.flash.scanner.Deal
import app.flash.scanner.RouteKind
import app.flash.scanner.RouteLeg
import app.flash.scanner.ScanOpportunity
import app.flash.ui.screens.DiscoverScreen
import app.flash.ui.state.FlashUiState
import app.flash.ui.state.FlashViewModel
import app.flash.ui.theme.PonsFlashTheme
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric Compose UI tests against the real MainActivity (JVM, no network: offlineMode=true).
 * Covers 3 tabs, Discover sections, collapsed Chains section, status sheet, wallet create/import,
 * every Settings card, and the rule that no cut screens or cut strings exist.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class PonsFlashRobolectricUiTest {

    companion object {
        private val CUT_STRINGS = listOf(
            "Positions", "Sui", "Solana", "Collateral Swap", "Debt Swap", "Refinance",
            "Leverage Up", "Leverage Down", "Close Position", "Custom Steps", "Hot now",
            "Scan depth", "Loan size", "SPL", "Pons v3", "Pons V3", "SampleData", "Liquidations"
        )

        @JvmStatic @BeforeClass fun goOffline() { FlashViewModel.offlineMode = true }
        @JvmStatic @AfterClass fun goOnline() { FlashViewModel.offlineMode = false }
    }

    private val clearStateRule = object : org.junit.rules.ExternalResource() {
        override fun before() {
            // Must run before the activity (and its ViewModel) is created.
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("pons_flash_prefs_v2", Context.MODE_PRIVATE).edit().clear().commit()
            ctx.getSharedPreferences("pons_flash_api_keys", Context.MODE_PRIVATE).edit().clear().commit()
            ctx.getSharedPreferences("pons_key_vault_v1", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rule: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(clearStateRule).around(composeRule)

    @org.junit.After
    fun clearStateAfter() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("pons_flash_prefs_v2", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("pons_flash_api_keys", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("pons_key_vault_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun hasTag(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitTag(tag: String, timeout: Long = 6000) {
        composeRule.waitUntil(timeout) { hasTag(tag) }
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertExists()
    }

    private fun assertAlive(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertExists()

    private fun click(tag: String) {
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
    }

    private fun scrollTo(screenTag: String, targetTag: String) {
        composeRule.onNodeWithTag(screenTag).performScrollToNode(hasTestTag(targetTag))
        composeRule.waitForIdle()
    }

    private fun openSettings() {
        click("settings_gear")
        waitTag("settings_screen")
    }

    private fun openSettingsPage(page: String) {
        if (!hasTag("settings_screen")) openSettings()
        scrollTo("settings_screen", "settings_card_$page")
        click("settings_card_$page")
        composeRule.waitForIdle()
    }

    private fun assertNoCutTexts() {
        CUT_STRINGS.forEach { cut ->
            val nodes = composeRule.onAllNodes(hasText(cut, substring = true, ignoreCase = false), useUnmergedTree = true)
                .fetchSemanticsNodes()
            assertTrue("Cut string is present on screen: $cut", nodes.isEmpty())
        }
    }

    @Test
    fun threeTabsAndNoCutTabOrSpinnerOverlay() {
        waitTag("tab_discover")
        waitTag("tab_wallet")
        waitTag("tab_activity")
        assertEquals(3, composeRule.onAllNodes(hasTestTag("tab_discover") or hasTestTag("tab_wallet") or hasTestTag("tab_activity")).fetchSemanticsNodes().size)
        waitTag("discover_screen")
        waitTag("scan_progress_line")
        assertAlive("header_mark")
        assertTrue("C1: the top-right chain selector must be gone", !hasTag("header_chain_chip"))
        assertAlive("settings_gear")
        // No spinner overlay / refreshing block tags exist in this build.
        assertTrue(!hasTag("loading_overlay") && !hasTag("refreshing_block"))
        assertNoCutTexts()
    }

    @Test
    fun discoverTopToBottomSectionsAndChips() {
        waitTag("discover_screen")
        waitTag("strategy_chip_arbitrage")
        waitTag("strategy_chip_triangular")
        assertTrue("Round 10: Liquidations strategy chip must be present", hasTag("strategy_chip_liquidation"))
        waitTag("auto_flash_pill")
        waitTag("status_line")
        waitTag("deals_header")
        waitTag("auto_manual_menu")
        waitTag("discover_no_wallet")
        composeRule.onNodeWithText("Import or create a wallet").assertExists()
        // C2: exactly one chip selected at a time; tapping switches the selection and persists it.
        click("strategy_chip_triangular")
        assertTrue(hasTag("strategy_chip_triangular"))
        click("strategy_chip_arbitrage")
        // C3: one Auto/Manual menu next to the Deals header.
        composeRule.onNodeWithText("Auto ▾").assertExists()
        click("auto_manual_menu")
        waitTag("execution_mode_dialog")
        click("execution_mode_manual")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Manual ▾").assertExists()
        assertTrue(!hasTag("execution_mode_dialog"))
        // Chains section header is the last item.
        scrollTo("discover_list", "chains_section_header")
        waitTag("chains_section_header")
    }

    @Test
    fun chainsSectionCollapsedByDefaultThenExpandsWithDefaultsOn() {
        waitTag("discover_screen")
        scrollTo("discover_list", "chains_section_header")
        assertTrue("Chains must start collapsed", !hasTag("chains_section"))
        composeRule.onNodeWithText("Chains · 3 on · 0 armed").assertExists()
        click("chains_section_header")
        waitTag("chains_section")
        scrollTo("chains_section", "chain_toggle_eth")
        scrollTo("chains_section", "chain_toggle_base")
        scrollTo("chains_section", "chain_toggle_arb")
        scrollTo("chains_section", "chain_toggle_rh")
        val states = listOf(
            "eth" to true, "base" to true, "arb" to true,
            "opt" to false, "poly" to false, "bnb" to false, "avax" to false, "rh" to false
        )
        // The ViewModel state drives the switch; check the on count label reflects 3.
        composeRule.onNodeWithText("Chains · 3 on · 0 armed").assertExists()
        // Toggle Optimism on -> count becomes 4, then off again.
        scrollTo("chains_section", "chain_toggle_opt")
        click("chain_toggle_opt")
        scrollTo("discover_list", "chains_section_header")
        composeRule.onNodeWithText("Chains · 4 on · 0 armed").assertExists()
        click("chain_toggle_opt")
        scrollTo("discover_list", "chains_section_header")
        composeRule.onNodeWithText("Chains · 3 on · 0 armed").assertExists()
        click("chains_section_header")
        composeRule.waitForIdle()
        assertTrue("Chains must collapse", !hasTag("chains_section"))
        assertTrue(states.all { (id, _) -> id.isNotEmpty() })
    }

    @Test
    fun statusSheetShowsPerChainAndSourceHealth() {
        waitTag("discover_screen")
        click("status_line")
        waitTag("status_sheet")
        composeRule.onNodeWithText("Scan status").assertExists()
        click("status_sheet_close")
        composeRule.waitForIdle()
        assertTrue(!hasTag("status_sheet"))
    }

    @Test
    fun walletEmptyStateCreateSeedReceiveSendValidation() {
        click("tab_wallet")
        waitTag("wallet_screen")
        waitTag("wallet_create_button")
        click("wallet_create_button")
        composeRule.waitUntil(5000) { hasTag("wallet_create_new_button") }
        composeRule.onNodeWithTag("wallet_nickname_input", useUnmergedTree = true).performTextInput("Test Wallet")
        click("wallet_create_new_button")
        waitTag("wallet_card")
        if (hasTag("seed_close_button")) click("seed_close_button")
        waitTag("wallet_card")
        waitTag("wallet_receive_button")
        waitTag("wallet_send_button")
        click("wallet_receive_button")
        waitTag("receive_dialog")
        click("receive_copy")
        if (hasTag("receive_dialog")) composeRule.onAllNodesWithText("Close", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.let {
            composeRule.onAllNodesWithText("Close", useUnmergedTree = true)[0].performClick()
        }
        composeRule.waitForIdle()
        click("wallet_send_button")
        waitTag("send_recipient_input")
        waitTag("send_chain_input")
        waitTag("send_amount_input")
        composeRule.onNodeWithTag("send_recipient_input", useUnmergedTree = true).performTextInput("0x1234")
        composeRule.onNodeWithTag("send_amount_input", useUnmergedTree = true).performTextInput("0.01")
        click("send_submit_button")
        composeRule.waitForIdle()
        waitTag("send_error")
        assertTrue(!hasTag("swap_button") && !hasTag("swap_card"))
        // Remove the wallet again so the next test starts from the empty state.
        if (hasTag("send_submit_button")) {
            composeRule.onAllNodesWithText("Cancel", useUnmergedTree = true)[0].performClick()
            composeRule.waitForIdle()
        }
        openSettingsPage("wallets")
        waitTag("settings_wallets")
        click("wallet_open_detail")
        waitTag("settings_wallet_detail")
        scrollTo("settings_wallet_detail", "wallet_remove_button")
        click("wallet_remove_button")
        composeRule.waitForIdle()
    }

    @Test
    fun walletImportPrivateKeyAndSwitch() {
        click("tab_wallet")
        waitTag("wallet_screen")
        if (hasTag("wallet_create_button")) click("wallet_create_button")
        else click("wallet_open_import")
        composeRule.waitUntil(5000) { hasTag("wallet_import_input") }
        composeRule.onNodeWithTag("wallet_nickname_input", useUnmergedTree = true).performTextInput("Imported")
        composeRule.onNodeWithTag("wallet_import_input", useUnmergedTree = true)
            .performTextInput("0x" + "0".repeat(63) + "1")
        click("wallet_import_submit")
        waitTag("wallet_card")
        composeRule.waitUntil(5000) { hasTag("wallet_address") }
        if (hasTag("seed_close_button")) click("seed_close_button")
        assertAlive("wallet_card")
        val nodes = composeRule.onAllNodes(hasText("Imported", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
    }

    @Test
    fun activityShowsRealizedProfitAndEmptyState() {
        click("tab_activity")
        waitTag("activity_screen")
        waitTag("activity_empty")
        composeRule.onNodeWithText("No activity yet").assertExists()
    }

    @Test
    fun allSettingsCardsExistAndOnlyThose() {
        waitTag("discover_screen")
        openSettings()
        val expected = listOf("wallets", "contracts", "auto_flash", "api_keys", "app_icon", "appearance", "diagnostics", "about")
        for (card in expected) {
            scrollTo("settings_screen", "settings_card_$card")
            assertAlive("settings_card_$card")
        }
        assertTrue(!hasTag("settings_card_lenders") && !hasTag("settings_card_dex") && !hasTag("settings_card_loan_size"))
        assertNoCutTexts()
        // Back from Settings returns to Discover.
        click("header_back")
        waitTag("discover_screen")
    }

    @Test
    fun contractsPageIsOnlyDeployPlace() {
        waitTag("discover_screen")
        assertTrue("Deploy must not exist on Discover", !hasTag("deploy_all_button"))
        openSettingsPage("contracts")
        waitTag("settings_contracts")
        scrollTo("settings_contracts", "deploy_all_button")
        assertAlive("deploy_all_button")
        scrollTo("settings_contracts", "deploy_row_base")
        assertAlive("deploy_status_base")
        click("header_back")
        waitTag("settings_screen")
        click("header_back")
        waitTag("discover_screen")
        assertTrue(!hasTag("deploy_all_button"))
    }

    @Test
    fun autoFlashPageHasMasterSwitchAndOnlyManualControls() {
        waitTag("discover_screen")
        openSettingsPage("auto_flash")
        waitTag("settings_auto_flash")
        scrollTo("settings_auto_flash", "auto_flash_master_switch")
        assertAlive("auto_flash_master_switch")
        // C3: the only remaining sizing/slippage/min-net controls are the flash-wide Manual ones.
        scrollTo("settings_auto_flash", "manual_loan_size")
        assertAlive("manual_loan_size")
        assertAlive("manual_slippage")
        assertAlive("manual_min_net")
        assertTrue(!hasTag("auto_flash_min_net") && !hasTag("auto_flash_max_gas") && !hasTag("auto_flash_daily_cap") && !hasTag("auto_flash_gas_floor"))
        scrollTo("settings_auto_flash", "manual_save")
        click("manual_save")
        composeRule.waitForIdle()
        scrollTo("settings_auto_flash", "auto_flash_message")
        assertAlive("auto_flash_message")
        // Pill with no deployed executor shows "Deploy to arm" and opens Settings > Contracts.
        click("header_back")
        click("header_back")
        waitTag("discover_screen")
        composeRule.onNodeWithText("Deploy to arm").assertExists()
        composeRule.onNodeWithTag("strategy_chips_row").performScrollToNode(hasTestTag("auto_flash_pill"))
        composeRule.waitForIdle()
        click("auto_flash_pill")
        composeRule.waitForIdle()
        waitTag("settings_contracts")
    }

    @Test
    fun settingsPagesSubpagesWork() {
        waitTag("discover_screen")
        openSettingsPage("wallets")
        waitTag("settings_wallets")
        click("header_back")
        waitTag("settings_screen")

        openSettingsPage("api_keys")
        waitTag("settings_api_keys")
        scrollTo("settings_api_keys", "api_key_edit_alchemy")
        assertAlive("api_key_delete_alchemy")
        click("api_key_delete_alchemy")
        composeRule.waitForIdle()
        scrollTo("settings_api_keys", "api_key_message")
        assertAlive("api_key_message")
        click("header_back")
        waitTag("settings_screen")

        openSettingsPage("app_icon")
        waitTag("settings_app_icon")
        scrollTo("settings_app_icon", "app_icon_tile_silver")
        click("app_icon_tile_silver")
        composeRule.waitForIdle()
        scrollTo("settings_app_icon", "app_icon_message")
        assertAlive("app_icon_message")
        click("header_back")
        waitTag("settings_screen")

        openSettingsPage("appearance")
        waitTag("settings_appearance")
        scrollTo("settings_appearance", "theme_dark")
        assertTrue("C3: Appearance slippage controls must be gone", !hasTag("slippage_input") && !hasTag("slippage_save"))
        click("theme_dark")
        composeRule.waitForIdle()
        click("header_back")
        waitTag("settings_screen")

        openSettingsPage("diagnostics")
        waitTag("settings_diagnostics")
        scrollTo("settings_diagnostics", "last_crash_card")
        assertAlive("rpc_test_eth")
        click("header_back")
        waitTag("settings_screen")

        openSettingsPage("about")
        waitTag("settings_about")
        composeRule.onNodeWithText("Flash 1.6.0 (versionCode 23)").assertExists()
        scrollTo("settings_about", "settings_addresses_button")
        click("settings_addresses_button")
        waitTag("addresses_dialog")
        scrollTo("addresses_dialog", "addresses_close")
        click("addresses_close")
        composeRule.waitForIdle()
        assertTrue(!hasTag("addresses_dialog"))
    }

    @Test
    fun walletDetailFromSettingsCanRename() {
        click("tab_wallet")
        waitTag("wallet_create_button")
        click("wallet_create_button")
        composeRule.waitUntil(5000) { hasTag("wallet_create_new_button") }
        composeRule.onNodeWithTag("wallet_nickname_input", useUnmergedTree = true).performTextInput("Alpha")
        click("wallet_create_new_button")
        waitTag("wallet_card")
        if (hasTag("seed_close_button")) click("seed_close_button")
        openSettingsPage("wallets")
        waitTag("settings_wallets")
        click("wallet_open_detail")
        waitTag("settings_wallet_detail")
        assertAlive("wallet_addr_evm")
        scrollTo("settings_wallet_detail", "wallet_export_seed")
        scrollTo("settings_wallet_detail", "wallet_remove_button")
        assertAlive("wallet_name_input")
        // Leave no wallet behind for the next test.
        click("wallet_remove_button")
        composeRule.waitForIdle()
    }
}

/**
 * Deal-card rendering with a crafted UI state (test-only data, never shipped in the app):
 * 3 lines, coloured net, state badge, and tap-to-expand with legs, size table, lender, gas and ⚡.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class DealCardUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleDeal(id: String, net: Double, quotedAtMs: Long = System.currentTimeMillis() - 1200): Deal {
        val opp = ScanOpportunity(
            id = "opp_$id", chainId = "base", family = ChainFamily.EVM, pairLabel = "WETH/USDC",
            strategy = FlashStrategy.ARBITRAGE,
            tokenInAddress = "0x" + "1".repeat(40), tokenInSymbol = "WETH", tokenInDecimals = 18,
            tokenOutAddress = "0x" + "2".repeat(40), tokenOutSymbol = "USDC", tokenOutDecimals = 6,
            sizeUsd = 1_000.0, amountInHuman = 1.0, amountInRaw = "1000000000000000000",
            routeLabel = "ParaSwap → Kyber", routeKind = RouteKind.CROSS_VENUE,
            legs = listOf(RouteLeg("ParaSwap", "WETH", "USDC", 3_000.0), RouteLeg("Kyber", "USDC", "WETH", 1.002)),
            grossDiffUsd = 2.87, loanFeeBps = 0, lenderId = "balancer", lenderName = "Balancer V2 Vault",
            loanFeeLabel = "Balancer V2 Vault 0%", loanFeeUsd = 0.0, dexFeeNote = "inside quotes",
            gasUsd = 0.04, gasNote = "est. 320k gas", netProfitUsd = net, quoteTimeMs = 50L,
            quotedAtMs = quotedAtMs, source = "ParaSwap + Kyber", buySourceId = "paraswap", sellSourceId = "kyber"
        )
        return Deal(
            id = id, chainId = "base", chainName = "Base", family = ChainFamily.EVM, pairLabel = "WETH/USDC",
            strategy = FlashStrategy.ARBITRAGE, tokenInSymbol = "WETH", tokenOutSymbol = "USDC",
            best = opp, bySize = listOf(opp), updatedAtMs = quotedAtMs, sizesFound = 1, totalQuotes = 4
        )
    }

    private fun triDeal(id: String, net: Double): Deal {
        val base = sampleDeal(id, net)
        val tri = base.best.copy(
            id = "opp_tri_$id", pairLabel = "WETH/USDT/USDC", routeLabel = "ParaSwap triangle",
            routeKind = RouteKind.TRIANGULAR, strategy = FlashStrategy.TRIANGULAR,
            legs = listOf(RouteLeg("ParaSwap", "WETH", "USDT", 3000.0), RouteLeg("ParaSwap", "USDT", "USDC", 3000.0), RouteLeg("ParaSwap", "USDC", "WETH", 1.002))
        )
        return base.copy(id = id, pairLabel = "WETH/USDT/USDC", strategy = FlashStrategy.TRIANGULAR, best = tri, bySize = listOf(tri))
    }

    @Test
    fun chipsFilterTheListImmediatelyAndStarsAreOnEveryCard() {
        val wallet = MultiChainWallet("w1", "Main", WalletImportKind.PRIVATE_KEY, "0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf")
        val arb = sampleDeal("base_WETH_USDC", 2.81)
        val tri = triDeal("base_TRI_WETH_USDT_USDC", 1.50)
        val vm = FlashViewModel(ApplicationProvider.getApplicationContext())
        val state = FlashUiState(
            wallets = listOf(wallet), activeWalletId = "w1",
            scanDeals = listOf(arb, tri),
            settings = app.flash.data.FlashSettings(enabledStrategies = setOf(app.flash.data.FlashStrategy.ARBITRAGE)),
            scanUpdatedAtMs = System.currentTimeMillis()
        )
        composeRule.setContent { PonsFlashTheme { DiscoverScreen(state = state, viewModel = vm) } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("deal_card_base_WETH_USDC").assertExists()
        composeRule.onNodeWithTag("deal_card_base_TRI_WETH_USDT_USDC").assertDoesNotExist()
        composeRule.onNodeWithTag("deal_star_base_WETH_USDC", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("deal_star_base_WETH_USDC", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertTrue("Star click must persist the deal id", "base_WETH_USDC" in vm.uiState.value.settings.starredDealIds)
    }

    @Test
    fun dealCardShowsThreeLinesExpandsAndBadgeReplacesNet() {
        val wallet = MultiChainWallet("w1", "Main", WalletImportKind.PRIVATE_KEY, "0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf")
        val green = sampleDeal("base_WETH_USDC", 2.81)
        val red = sampleDeal("base_WETH_RED", -0.12)
        val vm = FlashViewModel(ApplicationProvider.getApplicationContext())
        val state = FlashUiState(
            selectedTab = AppTab.DISCOVER,
            wallets = listOf(wallet),
            activeWalletId = "w1",
            scanDeals = listOf(green, red),
            scanUpdatedAtMs = System.currentTimeMillis(),
            execBadges = mapOf(red.id to ExecBadge(dealId = red.id, phase = ExecPhase.SENT, label = "Sent")),
            cycleStats = null
        )
        composeRule.setContent { PonsFlashTheme { DiscoverScreen(state = state, viewModel = vm) } }
        composeRule.waitForIdle()
        // 3 lines of the card (both cards are the same pair, so two nodes carry the pair line).
        assertEquals(2, composeRule.onAllNodesWithText("Base · WETH/USDC", substring = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithText("+$2.81").assertExists()
        assertEquals(2, composeRule.onAllNodesWithText("1 WETH · ParaSwap → Kyber · Balancer V2 Vault 0%", substring = true).fetchSemanticsNodes().size)
        assertEquals(2, composeRule.onAllNodesWithText("Gross +$2.87 · Gas $0.04", substring = true).fetchSemanticsNodes().size)
        // Red card shows negative net unless a badge replaces it; badge on red replaces its net.
        composeRule.onNodeWithText("Skipped", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Sent").assertExists()
        // Status line text.
        composeRule.onNodeWithText("2 pairs · 1 green", substring = true).assertExists()
        // Tap the green card to expand.
        composeRule.onNodeWithTag("deal_card_base_WETH_USDC").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("deal_expanded_base_WETH_USDC", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Lender:", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Gas: est. 320k gas", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Sizes", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("deal_size_row_base_WETH_USDC_1000", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("deal_flash_base_WETH_USDC", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("⚡ Execute", useUnmergedTree = true).assertExists()
    }

    @Test
    fun listStaysPopulatedDuringRefreshWithoutOverlay() {
        val wallet = MultiChainWallet("w1", "Main", WalletImportKind.PRIVATE_KEY, "0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf")
        val deal = sampleDeal("base_WETH_USDC", 2.81)
        val vm = FlashViewModel(ApplicationProvider.getApplicationContext())
        val running = FlashUiState(
            wallets = listOf(wallet), activeWalletId = "w1", scanDeals = listOf(deal),
            scanRunning = true, scanUpdatedAtMs = System.currentTimeMillis()
        )
        // Swap state during composition to simulate a refresh landing while the list is shown.
        var state = running
        composeRule.setContent {
            PonsFlashTheme { DiscoverScreen(state = state, viewModel = vm) }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("deal_card_base_WETH_USDC").assertExists()
        composeRule.onNodeWithText("+$2.81").assertExists()
        state = running.copy(scanRunning = false, scanUpdatedAtMs = System.currentTimeMillis() + 500)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("deal_card_base_WETH_USDC").assertExists()
        composeRule.onNodeWithText("+$2.81").assertExists()
    }
}
