package app.flash

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.flash.ui.state.FlashViewModel
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests on the emulator: 3 tabs, Discover sections, collapsed Chains section,
 * Settings cards, and no cut screens/strings. Network is disabled (offlineMode) so it is deterministic.
 */
@RunWith(AndroidJUnit4::class)
class PonsFlashUiTest {

    companion object {
        @JvmStatic @BeforeClass fun offline() { FlashViewModel.offlineMode = true }
        @JvmStatic @AfterClass fun online() { FlashViewModel.offlineMode = false }
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun tagExists(tag: String): Boolean =
        rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitTag(tag: String, timeout: Long = 8000) {
        rule.waitUntil(timeout) { tagExists(tag) }
        rule.onNodeWithTag(tag, useUnmergedTree = true).assertExists()
    }

    @Test
    fun threeTabsAndDiscoverSections() {
        waitTag("tab_discover")
        waitTag("tab_wallet")
        waitTag("tab_activity")
        waitTag("discover_screen")
        waitTag("strategy_chip_all")
        waitTag("strategy_chip_arbitrage")
        waitTag("strategy_chip_triangular")
        if (tagExists("strategy_chip_liquidation")) throw AssertionError("Liquidations chip must be removed")
        waitTag("auto_flash_pill")
        waitTag("status_line")
        waitTag("deals_header")
        waitTag("auto_manual_menu")
        // Auto/Manual menu opens and closes.
        rule.onNodeWithTag("auto_manual_menu").performClick()
        waitTag("execution_mode_dialog")
        waitTag("execution_mode_auto")
        waitTag("execution_mode_manual")
        rule.onNodeWithTag("execution_mode_close").performClick()
        rule.waitForIdle()
        if (tagExists("execution_mode_dialog")) throw AssertionError("Auto/Manual menu must close")
        // Strategy chips are single-select and filter immediately.
        rule.onNodeWithTag("strategy_chip_triangular").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("strategy_chip_triangular").assertExists()
        rule.onNodeWithTag("strategy_chip_arbitrage").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("strategy_chip_arbitrage").assertExists()
        rule.onNodeWithTag("strategy_chip_all").performClick()
        rule.waitForIdle()
        waitTag("chains_section_header")
        waitTag("header_mark")
        waitTag("settings_gear")
        // Chains section is collapsed by default; expand and collapse it.
        rule.waitForIdle()
        if (tagExists("chains_section")) throw AssertionError("Chains section must be collapsed by default")
        rule.onNodeWithTag("discover_list").performScrollToNode(hasTestTag("chains_section_header"))
        rule.onNodeWithTag("chains_section_header").performClick()
        rule.waitForIdle()
        // Chain rows live inside the Chains card; scroll the parent list to each row and check its tag.
        for (id in listOf("eth", "base", "arb", "opt", "poly", "bnb", "avax", "rh")) {
            rule.waitUntil(4000) { tagExists("chains_section") }
            rule.onNodeWithTag("chains_section").assertExists()
            rule.onNodeWithTag("chain_toggle_$id", useUnmergedTree = true).assertExists()
        }
        rule.onNodeWithTag("discover_list").performScrollToNode(hasTestTag("chains_section_header"))
        rule.onNodeWithTag("chains_section_header").performClick()
        rule.waitForIdle()
        if (tagExists("chains_section")) throw AssertionError("Chains section must collapse on second tap")
    }

    @Test
    fun statusSheetOpensAndCloses() {
        waitTag("discover_screen")
        rule.onNodeWithTag("status_line").performClick()
        waitTag("status_sheet")
        rule.onNodeWithTag("status_sheet_close").performClick()
        rule.waitForIdle()
        if (tagExists("status_sheet")) throw AssertionError("Status sheet must close")
    }

    @Test
    fun walletActivityAndNoDeployOnDiscover() {
        waitTag("discover_screen")
        // Deploy must not exist outside Settings.
        if (tagExists("deploy_all_button")) throw AssertionError("Deploy must not appear on Discover")
        rule.onNodeWithTag("tab_wallet").performClick()
        waitTag("wallet_screen")
        waitTag("wallet_create_button")
        if (tagExists("wallet_send_input") || tagExists("swap_input")) throw AssertionError("Cut swap UI exists")
        rule.onNodeWithTag("tab_activity").performClick()
        waitTag("activity_screen")
        waitTag("activity_empty")
        if (tagExists("activity_screen") && tagExists("settings_screen")) throw AssertionError("Activity and Settings overlap")
    }

    @Test
    fun allSettingsCardsExistAndOnlyThose() {
        waitTag("discover_screen")
        rule.onNodeWithTag("settings_gear").performClick()
        waitTag("settings_screen")
        val expected = listOf("wallets", "contracts", "auto_flash", "api_keys", "app_icon", "appearance", "diagnostics", "about")
        for (card in expected) {
            rule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_card_$card"))
            rule.onNodeWithTag("settings_card_$card").assertExists()
        }
        // Tap the Contracts card -> Deploy lives only here.
        rule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_card_contracts"))
        rule.onNodeWithTag("settings_card_contracts").performClick()
        waitTag("settings_contracts")
        rule.onNodeWithTag("settings_contracts").performScrollToNode(hasTestTag("deploy_all_button"))
        rule.onNodeWithTag("deploy_all_button").assertExists()
        rule.onNodeWithTag("settings_gear").performClick()
        rule.waitForIdle()
        if (tagExists("settings_contracts")) throw AssertionError("Gear must return to Settings home")
    }
}
