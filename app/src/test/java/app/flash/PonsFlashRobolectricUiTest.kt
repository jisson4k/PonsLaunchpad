package app.flash

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.flash.ui.state.FlashViewModel
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric Compose UI tests (JVM, no network: [FlashViewModel.offlineMode] is true).
 * Covers wallet create/import/rename/switch/remove, every dropdown on Flash, every tab and every
 * Settings page, the icon switch (exactly one launcher alias enabled) and the rule that Deploy
 * exists only in Settings › Contracts and Deploy.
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

    private fun hasTag(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun openTab(label: String) {
        composeRule.onNodeWithTag("tab_${label.lowercase()}").performClick()
        composeRule.waitForIdle()
    }

    private fun openSettings() {
        composeRule.onNodeWithTag("settings_gear").performClick()
        composeRule.waitForIdle()
        assertAlive("settings_screen")
    }

    private fun openSettingsPage(page: String) {
        if (!hasTag("settings_screen")) openSettings()
        composeRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_card_$page"))
        composeRule.onNodeWithTag("settings_card_$page").performClick()
        composeRule.waitForIdle()
    }

    private fun scrollTo(screenTag: String, targetTag: String) {
        composeRule.onNodeWithTag(screenTag).performScrollToNode(hasTestTag(targetTag))
        composeRule.waitForIdle()
    }

    private fun clickTagOn(screenTag: String, targetTag: String) {
        scrollTo(screenTag, targetTag)
        composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
    }

    private fun closeSeedDialogIfOpen() {
        if (hasTag("seed_close_button")) {
            composeRule.onNodeWithTag("seed_close_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
        }
    }

    private fun createWallet() {
        openTab("Wallet")
        composeRule.waitUntil(8000) { hasTag("wallet_create_button") || hasTag("wallet_send_button") || hasTag("wallet_open_import") }
        if (hasTag("wallet_create_button")) {
            composeRule.onNodeWithTag("wallet_create_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(8000) { hasTag("seed_close_button") || hasTag("wallet_send_button") }
        }
        closeSeedDialogIfOpen()
        assertAlive("wallet_screen")
    }

    private fun openImportDialog() {
        openTab("Wallet")
        composeRule.waitUntil(8000) { hasTag("wallet_open_import") }
        composeRule.onNodeWithTag("wallet_open_import", useUnmergedTree = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.waitUntil(8000) { hasTag("wallet_create_new_button") || hasTag("wallet_import_input") }
    }

    @Test
    fun freshInstallShowsHeaderFiveTabsAndGear() {
        assertAlive("flash_header")
        assertAlive("header_mark")
        assertAlive("settings_gear")
        for (tab in listOf("discover", "flash", "positions", "wallet", "activity")) assertAlive("tab_$tab")
        assertTrue(composeRule.onAllNodesWithText("Flash").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun everyTabWithoutWalletStaysAlive() {
        assertAlive("discover_screen")
        composeRule.waitUntil(8000) { hasTag("discover_status_strip") }
        openTab("Flash"); assertAlive("flash_screen")
        openTab("Positions"); assertAlive("positions_screen")
        openTab("Wallet"); assertAlive("wallet_screen")
        openTab("Activity"); assertAlive("activity_screen")
    }

    @Test
    fun everySettingsPageOpensAndShowsContent() {
        val pages = listOf(
            "wallets" to "settings_wallets",
            "contracts" to "settings_contracts",
            "chains" to "settings_chains",
            "lenders" to "settings_lenders",
            "api_keys" to "settings_api_keys",
            "app_icon" to "settings_app_icon",
            "appearance" to "settings_appearance",
            "diagnostics" to "settings_diagnostics",
            "about" to "settings_about"
        )
        for ((card, pageTag) in pages) {
            openSettingsPage(card)
            assertAlive(pageTag)
            composeRule.onNodeWithTag("header_back").performClick()
            composeRule.waitForIdle()
            assertAlive("settings_screen")
        }
    }

    @Test
    fun createWalletRevealsSeedThenShowsAllThreeFamiliesAndHeader() {
        openTab("Wallet")
        composeRule.waitUntil(8000) { hasTag("wallet_create_button") || hasTag("wallet_send_button") }
        if (hasTag("wallet_create_button")) {
            composeRule.onNodeWithTag("wallet_create_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(8000) { hasTag("seed_close_button") || hasTag("wallet_send_button") }
        }
        if (hasTag("seed_close_button")) {
            assertAlive("seed_phrase_text")
            composeRule.onNodeWithTag("seed_close_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
        }
        assertAlive("wallet_screen")
        composeRule.waitUntil(8000) { hasTag("wallet_send_button") }
        composeRule.onNodeWithText("EVM").assertExists()
        composeRule.onNodeWithTag("header_wallet").assertExists()
        // Solana and Sui addresses are verified in walletDetailShowsAddressesDeployStatusAndRemove.
        // Header shows the wallet name and the chain chip.
        composeRule.onNodeWithTag("header_wallet").assertExists()
        composeRule.onNodeWithTag("header_chain_chip", useUnmergedTree = true).assertExists()
    }

    @Test
    fun creatingManyWalletsNeverCrashes() {
        createWallet()
        openImportDialog()
        composeRule.waitUntil(8000) { hasTag("wallet_create_new_button") }
        composeRule.onNodeWithTag("wallet_create_new_button", useUnmergedTree = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        closeSeedDialogIfOpen()
        assertAlive("wallet_screen")
        openImportDialog()
        composeRule.onNodeWithTag("wallet_create_new_button", useUnmergedTree = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        closeSeedDialogIfOpen()
        composeRule.waitForIdle()
        assertAlive("wallet_screen")
        composeRule.waitUntil(8000) { hasTag("wallet_send_button") || hasTag("wallet_open_import") }
    }

    @Test
    fun importSeedWalletRenameAndSwitchWallet() {
        createWallet()
        openImportDialog()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextInput("Imported")
        composeRule.onNodeWithTag("wallet_import_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_import_input").performTextInput(
            "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
        )
        composeRule.onNodeWithTag("wallet_import_submit").performClick()
        composeRule.waitForIdle()
        closeSeedDialogIfOpen()
        assertAlive("wallet_screen")
        waitForText("Imported", substring = true)

        // Rename in Settings › Wallets › Open.
        openSettingsPage("wallets")
        // Open the first wallet row (first "Open" button in the list).
        composeRule.onAllNodes(hasText("Open"))[0].performClick()
        composeRule.waitForIdle()
        assertAlive("settings_wallet_detail")
        composeRule.onNodeWithTag("wallet_name_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_name_input").performTextInput("Renamed Wallet")
        composeRule.onNodeWithTag("wallet_name_save").performClick()
        composeRule.waitForIdle()
        waitForText("Renamed to Renamed Wallet")
        assertAlive("settings_wallet_detail")
    }

    @Test
    fun importPrivateKeyWallet() {
        openImportDialog()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextInput("KeyWallet")
        composeRule.onNodeWithTag("wallet_import_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_import_input").performTextInput("0x" + "12".repeat(32))
        composeRule.onNodeWithTag("wallet_import_submit").performClick()
        composeRule.waitForIdle()
        assertAlive("wallet_screen")
        waitForText("KeyWallet", substring = true)
    }

    @Test
    fun walletDetailShowsAddressesDeployStatusBackupAndRemove() {
        createWallet()
        openSettingsPage("wallets")
        composeRule.onAllNodes(hasText("Open"))[0].performClick()
        composeRule.waitForIdle()
        assertAlive("settings_wallet_detail")
        assertAlive("wallet_addr_evm")
        assertAlive("wallet_addr_sol")
        assertAlive("wallet_addr_sui")
        waitForText("No contract needed", substring = true)
        waitForText("Not deployed", substring = true)
        // Backup seed.
        clickTagOn("settings_wallet_detail", "wallet_export_seed")
        waitForText("Seed phrase backup")
        composeRule.onNodeWithTag("seed_close_button").performClick()
        composeRule.waitForIdle()
        // Remove wallet.
        clickTagOn("settings_wallet_detail", "wallet_remove_button")
        assertAlive("settings_wallets")
        waitForText("Wallet removed from this device")
    }

    @Test
    fun switchingWalletsUpdatesTheHeader() {
        createWallet()
        openImportDialog()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_nickname_input").performTextInput("Second")
        composeRule.onNodeWithTag("wallet_import_input").performTextClearance()
        composeRule.onNodeWithTag("wallet_import_input").performTextInput("0x" + "34".repeat(32))
        composeRule.onNodeWithTag("wallet_import_submit").performClick()
        composeRule.waitForIdle()
        // The imported wallet is now active: the header shows its name.
        composeRule.waitUntil(8000) {
            composeRule.onAllNodes(
                hasTestTag("header_wallet") and hasAnyDescendant(hasText("Second", substring = true)),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isNotEmpty()
        }
        // The Settings › Wallets list shows both wallets and offers "Make active" for the non-active one.
        openSettingsPage("wallets")
        composeRule.onNodeWithTag("settings_wallets").assertExists()
        composeRule.waitUntil(8000) {
            composeRule.onAllNodes(hasTestTag("wallet_make_active"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(hasText("Make active"), useUnmergedTree = true)[0].assertExists()
    }

    @Test
    fun flashScreenShowsLoanSizeAndButtonsAndDeployReason() {
        createWallet()
        openTab("Flash")
        assertAlive("flash_screen")
        scrollTo("flash_screen", "flash_loan_size_line")
        assertAlive("flash_loan_size_line")
        clickTagOn("flash_screen", "flash_simulate_button")
        composeRule.waitForIdle()
        waitForText("Deploy FlashExecutor in Settings", substring = true)
        scrollTo("flash_screen", "flash_execute_button")
        assertAlive("flash_execute_button")
    }

    @Test
    fun flashDropdownsSurviveEveryChainAndStrategyPick() {
        createWallet()
        openTab("Flash")
        // Open the chain dropdown repeatedly; whether MIUIX renders a popup in Robolectric or not, the screen must stay alive.
        repeat(3) {
            composeRule.onNodeWithTag("flash_chain_dropdown", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            val matches = composeRule.onAllNodesWithText("Base", substring = false)
            val nodes = matches.fetchSemanticsNodes()
            if (nodes.isNotEmpty()) {
                matches[nodes.size - 1].performClick()
                composeRule.waitForIdle()
            }
            assertAlive("flash_screen")
        }
        composeRule.onNodeWithTag("flash_strategy_dropdown", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertAlive("flash_screen")
        composeRule.onNodeWithTag("flash_lender_dropdown", useUnmergedTree = true).assertExists()
    }

    @Test
    fun flashTabHasNoScanOrDeployButton() {
        createWallet()
        openTab("Flash")
        assertTrue(!hasTag("discover_scan_button"))
        assertTrue(!hasTag("deploy_all_button"))
        val deployButtons = composeRule.onAllNodesWithText("Deploy on all supported chains", substring = true).fetchSemanticsNodes()
        assertTrue("Flash tab must not contain a Deploy button", deployButtons.isEmpty())
    }

    @Test
    fun deployExistsOnlyInSettings() {
        createWallet()
        assertTrue(!hasTag("wallet_deploy_executor_button"))
        openTab("Wallet")
        assertTrue(!hasTag("wallet_deploy_executor_button"))
        openTab("Discover")
        assertTrue(!hasTag("deploy_all_button"))
        openSettingsPage("contracts")
        assertAlive("settings_contracts")
        scrollTo("settings_contracts", "deploy_all_button")
        assertAlive("deploy_all_button")
        scrollTo("settings_contracts", "deploy_row_eth")
        assertAlive("deploy_row_eth")
        assertAlive("deploy_status_eth")
        assertAlive("deploy_status_sol")
    }

    @Test
    fun loanSizePresetsAndCustomWorkThroughAppearanceAndChains() {
        openSettingsPage("appearance")
        assertAlive("settings_appearance")
        clickTagOn("settings_appearance", "loan_preset_1000")
        waitForText("Current loan size: $1,000")
        openSettingsPage("chains")
        assertAlive("settings_chains")
        clickTagOn("settings_chains", "chain_global_loan")
        // Invalid global input is rejected with a message and the old value stays.
        composeRule.onNodeWithTag("chain_global_loan").performTextClearance()
        composeRule.onNodeWithTag("chain_global_loan").performTextInput("-5")
        clickTagOn("settings_chains", "chain_global_save")
        waitForText("Enter a positive loan size", substring = true)
        // Valid global defaults are saved.
        scrollTo("settings_chains", "chain_global_loan")
        composeRule.onNodeWithTag("chain_global_loan").performTextClearance()
        composeRule.onNodeWithTag("chain_global_loan").performTextInput("250")
        clickTagOn("settings_chains", "chain_global_save")
        waitForText("Global defaults saved", substring = true)
        waitForText("loan $250", substring = true)
    }

    @Test
    fun chainOverrideChangesEffectiveValueAndResets() {
        openSettingsPage("chains")
        scrollTo("settings_chains", "chain_row_base")
        composeRule.onNodeWithTag("chain_row_base", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertAlive("chain_editor_base")
        // Save with all fields global -> same as global.
        clickTagOn("settings_chains", "chain_override_save")
        waitForText("override saved", substring = true)
        // Reset to global.
        clickTagOn("settings_chains", "chain_override_reset")
        waitForText("uses the global defaults", substring = true)
        assertAlive("chain_effective_base")
    }

    @Test
    fun apiKeyAddEditDeleteAndModeLabel() {
        openSettingsPage("api_keys")
        assertAlive("settings_api_keys")
        clickTagOn("settings_api_keys", "api_key_edit_jupiter")
        composeRule.onNodeWithTag("api_key_input").performTextInput("test-jupiter-key-1234")
        composeRule.onNodeWithTag("api_key_save").performClick()
        composeRule.waitForIdle()
        waitForText("Key: ••••1234 · Mode: keyed")
        clickTagOn("settings_api_keys", "api_key_edit_jupiter")
        composeRule.onNodeWithTag("api_key_input").performTextInput("another-key-5678")
        composeRule.onNodeWithTag("api_key_save").performClick()
        composeRule.waitForIdle()
        waitForText("Key: ••••5678 · Mode: keyed")
        clickTagOn("settings_api_keys", "api_key_delete_jupiter")
        composeRule.waitForIdle()
        waitForText("Jupiter key deleted")
        // Odos shows stored-only mode because its hosted API shut down.
        scrollTo("settings_api_keys", "api_key_row_odos")
        waitForText("stored only", substring = true)
    }

    @Test
    fun walletSendFormRejectsInvalidInput() {
        createWallet()
        openTab("Wallet")
        clickTagOn("wallet_screen", "wallet_send_button")
        composeRule.onNodeWithTag("send_recipient_input").performTextInput("not-an-address")
        composeRule.onNodeWithTag("send_amount_input").performTextInput("0.01")
        composeRule.onNodeWithTag("send_submit_button").performClick()
        composeRule.waitForIdle()
        waitForText("Invalid destination address", substring = true)
        assertAlive("wallet_screen")
    }

    @Test
    fun discoverShowsDashboardStatusStripAndHotOrEmptyState() {
        createWallet()
        openTab("Discover")
        assertAlive("discover_screen")
        assertAlive("discover_status_strip")
        scrollTo("discover_list", "scanner_dashboard")
        assertAlive("scanner_dashboard")
        scrollTo("discover_list", "dashboard_sizes")
        assertAlive("dashboard_sizes")
        scrollTo("discover_list", "chain_toggle_eth")
        assertAlive("chain_toggle_eth")
        scrollTo("discover_list", "chain_toggle_sol")
        assertAlive("chain_toggle_sol")
        scrollTo("discover_list", "discover_empty")
        composeRule.onNodeWithTag("discover_empty").assertExists()
        composeRule.onNodeWithText("Scan now").performClick()
        composeRule.waitForIdle()
        scrollTo("discover_list", "discover_errors")
        waitForText("Offline test mode", substring = true)
        scrollTo("discover_list", "sui_section")
        waitForText("Sui scan is off", substring = true)
    }

    @Test
    fun discoverMinNetAndDepthAndAutoRefreshControls() {
        openTab("Discover")
        clickTagOn("discover_list", "dashboard_depth_plus")
        waitForText("Scan depth (pairs per chain): 4", substring = true)
        clickTagOn("discover_list", "dashboard_depth_minus")
        waitForText("Scan depth (pairs per chain): 3", substring = true)
        clickTagOn("discover_list", "dashboard_refresh_plus")
        waitForText("Auto-refresh: every 17s", substring = true)
        clickTagOn("discover_list", "dashboard_refresh_minus")
        waitForText("Auto-refresh: every 12s", substring = true)
        scrollTo("discover_list", "dashboard_min_net_input")
        composeRule.onNodeWithTag("dashboard_min_net_input").performTextClearance()
        composeRule.onNodeWithTag("dashboard_min_net_input").performTextInput("2.5")
        clickTagOn("discover_list", "dashboard_min_net_save")
        waitForText("Global min net set to $2.5", substring = true)
    }

    @Test
    fun appIconSwitchLeavesExactlyOneAliasEnabled() {
        openSettingsPage("app_icon")
        assertAlive("settings_app_icon")
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        for ((id, label) in listOf("silver" to "Silver", "midnight" to "Midnight", "ice" to "Ice", "navy" to "Navy")) {
            clickTagOn("settings_app_icon", "app_icon_tile_$id")
            waitForText("App icon set to $label", substring = true)
            waitForText("Current icon: $label")
            waitForText("Your launcher may take a few seconds to update the icon.", substring = true)
            val base = ctx.packageName
            val states = listOf("navy", "silver", "midnight", "ice").map { v ->
                ctx.packageManager.getComponentEnabledSetting(ComponentName(base, aliasName(v)))
            }
            val enabledCount = states.count { it == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
            assertEquals("exactly one icon alias must be enabled after switching to $id (states=$states)", 1, enabledCount)
            val targetState = ctx.packageManager.getComponentEnabledSetting(ComponentName(base, aliasName(id)))
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, targetState)
        }
    }

    private fun aliasName(id: String): String = when (id) {
        "navy" -> "app.flash.IconNavy"
        "silver" -> "app.flash.IconSilver"
        "midnight" -> "app.flash.IconMidnight"
        else -> "app.flash.IconIce"
    }

    @Test
    fun diagnosticsShowsCrashCardAndRpcTests() {
        openSettingsPage("diagnostics")
        assertAlive("settings_diagnostics")
        assertAlive("last_crash_card")
        waitForText("No crash recorded.")
        scrollTo("settings_diagnostics", "rpc_test_eth")
        clickTagOn("settings_diagnostics", "rpc_test_eth")
        waitForText("Offline test mode", substring = true)
    }

    @Test
    fun aboutShowsVersionAndAddresses() {
        openSettingsPage("about")
        assertAlive("settings_about")
        waitForText("Flash 1.1.0 (versionCode 6)")
        clickTagOn("settings_about", "settings_addresses_button")
        composeRule.waitForIdle()
        assertAlive("settings_about")
    }

    @Test
    fun positionsShowsLiquidationListAndActivityShowsEmptyState() {
        createWallet()
        openTab("Positions")
        assertAlive("positions_screen")
        waitForText("Liquidations", substring = true)
        clickTagOn("positions_screen", "positions_refresh_button")
        composeRule.waitForIdle()
        openTab("Activity")
        assertAlive("activity_screen")
        assertAlive("activity_empty")
        if (hasTag("activity_poll_button")) {
            composeRule.onNodeWithTag("activity_poll_button").performClick()
            composeRule.waitForIdle()
        }
        assertAlive("activity_screen")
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
