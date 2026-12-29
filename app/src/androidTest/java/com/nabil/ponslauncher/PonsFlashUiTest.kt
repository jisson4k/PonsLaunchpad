package com.nabil.ponslauncher

import android.content.Context
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compose instrumented UI tests on the emulator (same flows as PonsFlashRobolectricUiTest).
 * No assertion depends on live chain data; every step only requires the app to stay alive and show content.
 */
@RunWith(AndroidJUnit4::class)
class PonsFlashUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun clearState() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.getSharedPreferences("pons_flash_prefs_v2", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("pons_key_vault_v1", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("pons_flash_api_keys", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun openTab(label: String) {
        composeRule.onNodeWithTag("tab_${label.lowercase()}").performClick()
        composeRule.waitForIdle()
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

    private fun hasTag(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun seedDialogOpen(): Boolean =
        composeRule.onAllNodes(hasText("Back Up Seed Phrase")).fetchSemanticsNodes().isNotEmpty()

    private fun closeSeedDialogIfOpen() {
        if (seedDialogOpen()) {
            composeRule.onAllNodesWithText("Close")[0].performClick()
            composeRule.waitUntil(8000) { !seedDialogOpen() }
            composeRule.waitForIdle()
        }
    }

    private fun createWallet() {
        openTab("Wallet")
        if (hasTag("wallet_create_button")) {
            composeRule.onNodeWithTag("wallet_create_button").performClick()
            composeRule.waitForIdle()
            // Key generation + seed reveal run off the main thread: wait until the seed dialog or the wallet UI shows up.
            composeRule.waitUntil(10000) { seedDialogOpen() || hasTag("wallet_send_button") }
        }
        closeSeedDialogIfOpen()
        composeRule.waitUntil(10000) { hasTag("wallet_send_button") || hasTag("wallet_create_button") }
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

    private fun scrollFlashTo(tag: String) {
        composeRule.onNodeWithTag("flash_screen").performScrollToNode(hasTestTag(tag))
        composeRule.waitForIdle()
    }

    @Test
    fun freshInstallShowsFiveTabsAndSettingsGear() {
        for (tab in listOf("Discover", "Flash", "Positions", "Wallet", "Activity")) {
            composeRule.onAllNodes(hasTestTag("tab_${tab.lowercase()}")).fetchSemanticsNodes().isNotEmpty().let {
                org.junit.Assert.assertTrue("tab $tab missing", it)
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
    fun importSeedWallet() {
        createWallet()
        openCreateImportDialog()
        composeRule.onNodeWithText("Create or Import Wallet").assertExists()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextInput("Imported")
        composeRule.onNodeWithTag("wallet_import_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_import_input").performTextInput(
            "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
        )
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
        composeRule.onNodeWithTag("wallet_nickname_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextInput("KeyWallet")
        composeRule.onNodeWithTag("wallet_import_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_import_input").performTextInput("0x" + "12".repeat(32))
        composeRule.onNodeWithTag("wallet_import_submit").performClick()
        waitForText("KeyWallet")
        assertAlive("wallet_screen")
    }

    @Test
    fun flashScreenShowsLoanSizeAndButtons() {
        createWallet()
        openTab("Flash")
        assertAlive("flash_screen")
        scrollFlashTo("flash_loan_size_line")
        composeRule.onNodeWithTag("flash_loan_size_line", useUnmergedTree = true).assertExists()
        scrollFlashTo("flash_execute_button")
        composeRule.onNodeWithTag("flash_execute_button").assertExists()
    }

    @Test
    fun flashScreenDropdownsOpenAndPickItems() {
        createWallet()
        openTab("Flash")
        // Open the chain dropdown and pick every chain we can find listed.
        val chains = listOf("Ethereum", "Base", "Arbitrum", "Optimism", "Polygon", "BNB Chain", "Avalanche", "Robinhood Chain")
        for (chain in chains) {
            val dropdown = composeRule.onAllNodes(hasTestTag("flash_chain_dropdown"), useUnmergedTree = true)
            if (dropdown.fetchSemanticsNodes().isEmpty()) break
            dropdown[0].performClick()
            composeRule.waitForIdle()
            val matches = composeRule.onAllNodesWithText(chain, substring = true)
            val n = matches.fetchSemanticsNodes().size
            if (n > 0) matches[n - 1].performClick()
            composeRule.waitForIdle()
            assertAlive("flash_screen")
        }
        val strategy = composeRule.onAllNodes(hasTestTag("flash_strategy_dropdown"), useUnmergedTree = true)
        if (strategy.fetchSemanticsNodes().isNotEmpty()) {
            strategy[0].performClick()
            composeRule.waitForIdle()
            val matches = composeRule.onAllNodesWithText("Arbitrage", substring = true)
            val n = matches.fetchSemanticsNodes().size
            if (n > 0) matches[n - 1].performClick()
            composeRule.waitForIdle()
        }
        assertAlive("flash_screen")
        composeRule.onAllNodes(hasTestTag("flash_lender_dropdown"), useUnmergedTree = true)[0].assertExists()
    }

    @Test
    fun settingsLoanSizePresetsAndCustom() {
        createWallet()
        openSettings()
        scrollSettingsTo("loan_custom_input")
        for (p in listOf("$10", "$100", "$1,000", "$10,000", "$100,000", "$1,000,000", "$3,000,000")) {
            val node = composeRule.onAllNodesWithText(p)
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
        scrollSettingsTo("api_key_edit_helius")
        composeRule.onNodeWithText("••••1234", substring = true).assertExists()
        composeRule.onNodeWithTag("api_key_delete_helius").performClick()
        composeRule.waitForIdle()
        assertAlive("settings_screen")
    }

    @Test
    fun walletSendFormRejectsInvalidInput() {
        createWallet()
        // On a real device the Send row sits below the fold of the LazyColumn, so scroll the list to it first.
        composeRule.onNodeWithTag("wallet_screen").performScrollToNode(hasTestTag("wallet_send_button"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wallet_send_button").performClick()
        composeRule.waitUntil(8000) { hasTag("send_recipient_input") }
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
    fun settingsAboutDialogOpensAndShowsVersion() {
        openSettings()
        scrollSettingsTo("settings_about_button")
        composeRule.onNodeWithTag("settings_about_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("About Pons Flash").assertExists()
        composeRule.onNodeWithText("View ADDRESSES.md").assertExists()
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
    }
}
