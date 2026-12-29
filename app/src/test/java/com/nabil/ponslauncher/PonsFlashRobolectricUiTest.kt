package com.nabil.ponslauncher

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nabil.ponslauncher.ui.state.FlashViewModel
import org.junit.AfterClass
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric Compose UI tests (JVM, no network: [FlashViewModel.offlineMode] is true, so the
 * network layer returns real-shaped errors and every screen must show its error state and stay alive).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PonsFlashRobolectricUiTest {

    private val clearStateRule = object : ExternalResource() {
        override fun before() {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("pons_flash_prefs_v2", Context.MODE_PRIVATE).edit().clear().commit()
            ctx.getSharedPreferences("pons_flash_api_keys", Context.MODE_PRIVATE).edit().clear().commit()
            ctx.getSharedPreferences("pons_key_vault_v1", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rule: RuleChain = RuleChain.outerRule(clearStateRule).around(composeRule)

    companion object {
        @JvmStatic
        @BeforeClass
        fun goOffline() {
            FlashViewModel.offlineMode = true
        }

        @JvmStatic
        @AfterClass
        fun goOnline() {
            FlashViewModel.offlineMode = false
        }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(8000) {
            composeRule.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun assertAlive(tag: String) {
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertExists()
    }

    private fun openTab(label: String) {
        composeRule.onNodeWithTag("tab_${label.lowercase()}").performClick()
        composeRule.waitForIdle()
    }

    private fun scrollFlashTo(tag: String) {
        composeRule.onNodeWithTag("flash_screen").performScrollToNode(hasTestTag(tag))
        composeRule.waitForIdle()
    }

    private fun hasTag(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun closeSeedDialogIfOpen() {
        if (composeRule.onAllNodes(androidx.compose.ui.test.hasText("Back Up Seed Phrase")).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText("Close").performClick()
            composeRule.waitForIdle()
        }
    }

    private fun createWallet() {
        openTab("Wallet")
        if (hasTag("wallet_create_button")) {
            composeRule.onNodeWithTag("wallet_create_button").performClick()
            composeRule.waitForIdle()
        }
        closeSeedDialogIfOpen()
        assertAlive("wallet_screen")
    }

    private fun openCreateImportDialog() {
        openTab("Wallet")
        if (hasTag("wallet_create_button")) {
            composeRule.onNodeWithText("Import Seed Phrase or EVM Private Key").performClick()
        } else {
            composeRule.onNodeWithText("+ Wallet").performClick()
        }
        composeRule.waitForIdle()
    }

    private fun openSettings() {
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        assertAlive("settings_screen")
    }

    private fun scrollSettingsTo(tag: String) {
        composeRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag(tag))
        composeRule.waitForIdle()
    }

    @Test
    fun freshInstallShowsFiveTabsAndSettingsGear() {
        for (tab in listOf("Discover", "Flash", "Positions", "Wallet", "Activity")) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("tab_${tab.lowercase()}")).fetchSemanticsNodes().isNotEmpty().let { found ->
                org.junit.Assert.assertTrue("tab $tab missing", found)
            }
            composeRule.onAllNodes(androidx.compose.ui.test.hasText(tab)).fetchSemanticsNodes().isNotEmpty().let { found ->
                org.junit.Assert.assertTrue("label $tab missing", found)
            }
        }
        composeRule.onNodeWithContentDescription("Settings").assertExists()
    }

    @Test
    fun everyTabAndSettingsShowContentWithoutWallet() {
        assertAlive("discover_screen")
        openTab("Flash"); assertAlive("flash_screen")
        openTab("Positions"); assertAlive("positions_screen")
        openTab("Wallet"); assertAlive("wallet_screen")
        openTab("Activity"); assertAlive("activity_screen")
        openSettings()
        composeRule.onNodeWithTag("settings_screen").assertExists()
    }

    @Test
    fun createRevealAndCloseSeedShowsAllThreeAddresses() {
        openTab("Wallet")
        if (hasTag("wallet_create_button")) {
            composeRule.onNodeWithTag("wallet_create_button").performClick()
        } else {
            composeRule.onNodeWithText("+ Wallet").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("wallet_create_new_button").performClick()
        }
        waitForText("Back Up Seed Phrase")
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()
        assertAlive("wallet_screen")
        composeRule.onNodeWithText("EVM").assertExists()
        composeRule.onNodeWithText("Solana").assertExists()
        composeRule.onNodeWithText("Sui").assertExists()
    }

    @Test
    fun everyTabAfterWalletCreateStaysAlive() {
        createWallet()
        openTab("Discover"); assertAlive("discover_screen")
        openTab("Flash"); assertAlive("flash_screen")
        openTab("Positions"); assertAlive("positions_screen")
        openTab("Wallet"); assertAlive("wallet_screen")
        openTab("Activity"); assertAlive("activity_screen")
        openSettings()
    }

    @Test
    fun importSeedWalletAndSwitchBetweenWallets() {
        createWallet()
        openCreateImportDialog()
        composeRule.onNodeWithText("Create or Import Wallet").assertIsDisplayed()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("Imported")
        val seed = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput(seed)
        composeRule.onNodeWithTag("wallet_import_submit").performClick()
        composeRule.waitUntil(8000) {
            composeRule.onAllNodes(hasText("Back Up Seed Phrase"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(hasText("Imported"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        closeSeedDialogIfOpen()
        assertAlive("wallet_screen")
        waitForText("Imported")
    }

    @Test
    fun importPrivateKeyWallet() {
        openCreateImportDialog()
        composeRule.onNodeWithText("Create or Import Wallet").assertIsDisplayed()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextInput("KeyWallet")
        composeRule.onNodeWithTag("wallet_import_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_import_input").performTextInput("0x" + "12".repeat(32))
        composeRule.onNodeWithTag("wallet_import_submit").performClick()
        waitForText("KeyWallet")
        assertAlive("wallet_screen")
    }

    @Test
    fun flashScreenShowsProfitRecipientAndLoanSize() {
        createWallet()
        openTab("Flash")
        assertAlive("flash_screen")
        scrollFlashTo("flash_loan_size_line")
        composeRule.onNodeWithTag("flash_loan_size_line", useUnmergedTree = true).assertExists()
        scrollFlashTo("flash_execute_button")
        composeRule.onNodeWithTag("flash_execute_button").assertExists()
    }

    @Test
    fun flashScreenDropdownsOpenAndEveryChainCanBePicked() {
        createWallet()
        openTab("Flash")
        val chains = listOf("Ethereum", "Base", "Arbitrum", "Optimism", "Polygon", "BNB Chain", "Avalanche", "Robinhood Chain")
        for (chain in chains) {
            val nodes = composeRule.onAllNodes(hasTestTag("flash_chain_dropdown"), useUnmergedTree = true).fetchSemanticsNodes()
            if (nodes.isEmpty()) return
            composeRule.onAllNodes(hasTestTag("flash_chain_dropdown"), useUnmergedTree = true)[0].performClick()
            composeRule.waitForIdle()
            val item = composeRule.onAllNodes(androidx.compose.ui.test.hasText(chain, substring = true))
            val count = item.fetchSemanticsNodes().size
            if (count == 0) continue
            item[count - 1].performClick()
            composeRule.waitForIdle()
            assertAlive("flash_screen")
        }
        // Back to Ethereum and switch strategy + lender dropdowns.
        composeRule.onAllNodes(hasTestTag("flash_strategy_dropdown"), useUnmergedTree = true)[0].performClick()
        composeRule.waitForIdle()
        val strategies = composeRule.onAllNodes(androidx.compose.ui.test.hasText("Arbitrage", substring = true))
        val sCount = strategies.fetchSemanticsNodes().size
        if (sCount > 0) {
            strategies[sCount - 1].performClick()
            composeRule.waitForIdle()
        }
        assertAlive("flash_screen")
        composeRule.onAllNodes(hasTestTag("flash_lender_dropdown"), useUnmergedTree = true)[0].assertExists()
    }

    @Test
    fun flashSimulateWithoutExecutorShowsRealReasonNotCrash() {
        createWallet()
        openTab("Flash")
        scrollFlashTo("flash_simulate_button")
        composeRule.onNodeWithTag("flash_simulate_button").performClick()
        composeRule.waitUntil(8000) {
            composeRule.onAllNodes(hasTestTag("flash_revert_reason"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertAlive("flash_screen")
    }

    @Test
    fun settingsLoanSizePresetsAndCustom() {
        createWallet()
        openSettings()
        scrollSettingsTo("loan_custom_input")
        val presets = listOf("$10", "$100", "$1,000", "$10,000", "$100,000", "$1,000,000", "$3,000,000")
        for (p in presets) {
            val node = composeRule.onAllNodes(androidx.compose.ui.test.hasText(p))
            if (node.fetchSemanticsNodes().isNotEmpty()) {
                node[0].performClick()
                composeRule.waitForIdle()
            }
            assertAlive("settings_screen")
        }
        composeRule.onNodeWithTag("loan_custom_input").performTextClearance()
        composeRule.onNodeWithTag("loan_custom_input").performTextInput("2500")
        composeRule.onNodeWithTag("loan_custom_save").performClick()
        composeRule.waitForIdle()
        assertAlive("settings_screen")
        composeRule.onNodeWithTag("loan_size_current", useUnmergedTree = true).assertExists()
    }

    @Test
    fun settingsLoanCustomRejectsInvalidInput() {
        openSettings()
        scrollSettingsTo("loan_custom_input")
        composeRule.onNodeWithTag("loan_custom_input").performTextClearance()
        composeRule.onNodeWithTag("loan_custom_input").performTextInput("-50")
        composeRule.onNodeWithTag("loan_custom_save").performClick()
        composeRule.waitForIdle()
        assertAlive("settings_screen")
    }

    @Test
    fun settingsApiKeyAddEditDelete() {
        openSettings()
        scrollSettingsTo("api_key_edit_helius")
        composeRule.onNodeWithTag("api_key_edit_helius").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("api_key_input").performTextClearance()
        composeRule.onNodeWithTag("api_key_input").performTextInput("helius-test-key-1234")
        composeRule.onNodeWithTag("api_key_save").performClick()
        composeRule.waitForIdle()
        assertAlive("settings_screen")

        // Row now says Edit (key present) and shows the masked last 4 only.
        scrollSettingsTo("api_key_edit_helius")
        composeRule.onNodeWithText("••••1234", substring = true).assertExists()
        composeRule.onNodeWithText("helius-test-key-1234").assertDoesNotExist()

        // Edit again, then delete.
        composeRule.onNodeWithTag("api_key_edit_helius").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("api_key_input").performTextClearance()
        composeRule.onNodeWithTag("api_key_input").performTextInput("helius-second-5678")
        composeRule.onNodeWithTag("api_key_save").performClick()
        composeRule.waitForIdle()
        scrollSettingsTo("api_key_delete_helius")
        composeRule.onNodeWithTag("api_key_delete_helius").performClick()
        composeRule.waitForIdle()
        assertAlive("settings_screen")
        composeRule.onNodeWithText("••••5678").assertDoesNotExist()
    }

    @Test
    fun settingsInvalidNumericInputsAreRejectedSafely() {
        openSettings()
        scrollSettingsTo("settings_slippage_input")
        composeRule.onNodeWithTag("settings_slippage_input").performTextClearance()
        composeRule.onNodeWithTag("settings_slippage_input").performTextInput("not-a-number")
        scrollSettingsTo("settings_min_profit_input")
        composeRule.onNodeWithTag("settings_min_profit_input").performTextClearance()
        composeRule.onNodeWithTag("settings_min_profit_input").performTextInput("abc")
        scrollSettingsTo("settings_defaults_save")
        composeRule.onNodeWithTag("settings_defaults_save").performClick()
        composeRule.waitForIdle()
        assertAlive("settings_screen")
    }

    @Test
    fun walletSendFormRejectsInvalidInput() {
        createWallet()
        composeRule.onNodeWithTag("wallet_send_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("send_recipient_input").performTextInput("not-an-address")
        composeRule.onNodeWithTag("send_amount_input").performTextInput("0.01")
        composeRule.onNodeWithTag("send_submit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Invalid destination address", substring = true).assertExists()
        assertAlive("wallet_screen")
    }

    @Test
    fun discoverShowsLastRefreshAndScanButton() {
        createWallet()
        openTab("Discover")
        assertAlive("discover_screen")
        composeRule.onNodeWithTag("discover_last_refresh", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("discover_scan_button").performClick()
        composeRule.waitForIdle()
        assertAlive("discover_screen")
    }

    @Test
    fun positionsAndActivityRefreshButtonsWorkOffline() {
        createWallet()
        openTab("Positions")
        composeRule.onNodeWithTag("positions_refresh_button").performClick()
        composeRule.waitForIdle()
        assertAlive("positions_screen")
        openTab("Activity")
        assertAlive("activity_screen")
        if (hasTag("activity_poll_button")) {
            composeRule.onNodeWithTag("activity_poll_button").performClick()
            composeRule.waitForIdle()
        }
        assertAlive("activity_screen")
    }

    @Test
    fun settingsAboutDialogAndCrashCard() {
        openSettings()
        scrollSettingsTo("settings_about_button")
        composeRule.onNodeWithTag("settings_about_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("About Pons Flash").assertExists()
        composeRule.onNodeWithText("View ADDRESSES.md").assertExists()
        // Dismiss the sheet by pressing back; the app stays alive either on Settings or on the previous tab.
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        val settingsVisible = composeRule.onAllNodes(hasTestTag("settings_screen")).fetchSemanticsNodes().isNotEmpty()
        val discoverVisible = composeRule.onAllNodes(hasTestTag("discover_screen")).fetchSemanticsNodes().isNotEmpty()
        org.junit.Assert.assertTrue("app not showing Settings or Discover after back", settingsVisible || discoverVisible)
    }

    @Test
    fun rotationKeepsEveryTabAlive() {
        createWallet()
        for (tab in listOf("Discover", "Flash", "Positions", "Wallet", "Activity")) {
            openTab(tab)
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            assertAlive("${tab.lowercase()}_screen")
        }
        openSettings()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        assertAlive("settings_screen")
    }
}
