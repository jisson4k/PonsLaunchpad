package app.flash

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.flash.ui.state.FlashViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Compose instrumented UI tests on the emulator (same flows as PonsFlashRobolectricUiTest).
 * No assertion depends on live chain data; every step only requires the app to stay alive and show content.
 */
@RunWith(AndroidJUnit4::class)
class PonsFlashUiTest {

    val composeRule = createAndroidComposeRule<MainActivity>()

    // Clear stored wallets, keys and API keys BEFORE the activity starts. @Before runs after the
    // activity is launched, so clearing there left the previous test's wallets in memory
    // (e.g. an EVM-only imported key as the active wallet), which made later tests state-dependent.
    private val freshInstall = object : ExternalResource() {
        override fun before() {
            FlashViewModel.offlineMode = true
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            ctx.getSharedPreferences("pons_flash_prefs_v2", Context.MODE_PRIVATE).edit().clear().commit()
            ctx.getSharedPreferences("pons_key_vault_v1", Context.MODE_PRIVATE).edit().clear().commit()
            ctx.getSharedPreferences("pons_flash_api_keys", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(freshInstall).around(composeRule)

    @Before
    fun setUp() {
        FlashViewModel.offlineMode = true
    }

    @After
    fun tearDown() {
        FlashViewModel.offlineMode = false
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
        clickTag(targetTag)
    }

    // Invokes the node's OnClick action directly, so a soft keyboard or an off-screen row never swallows the tap.
    private fun clickTag(targetTag: String) {
        composeRule.waitUntil(8000) { hasTag(targetTag) }
        val merged = composeRule.onAllNodes(hasTestTag(targetTag)).fetchSemanticsNodes()
        val node = if (merged.isNotEmpty()) {
            composeRule.onAllNodes(hasTestTag(targetTag))[0]
        } else {
            composeRule.onAllNodes(hasTestTag(targetTag), useUnmergedTree = true)[0]
        }
        node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun closeSeedDialogIfOpen() {
        if (hasTag("seed_close_button")) {
            composeRule.onNodeWithTag("seed_close_button").performClick()
            composeRule.waitForIdle()
        }
    }

    private fun createWallet() {
        openTab("Wallet")
        composeRule.waitUntil(10000) { hasTag("wallet_create_button") || hasTag("wallet_send_button") || hasTag("wallet_open_import") }
        if (hasTag("wallet_create_button")) {
            composeRule.onNodeWithTag("wallet_create_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(10000) { hasTag("seed_close_button") || hasTag("wallet_send_button") }
        }
        closeSeedDialogIfOpen()
        composeRule.waitUntil(10000) { hasTag("wallet_send_button") || hasTag("wallet_create_button") }
        assertAlive("wallet_screen")
    }

    private fun openImportDialog() {
        openTab("Wallet")
        composeRule.waitUntil(10000) { hasTag("wallet_open_import") }
        composeRule.onNodeWithTag("wallet_open_import", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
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
        composeRule.waitUntil(10000) { hasTag("discover_status_strip") }
        openTab("Flash"); assertAlive("flash_screen")
        openTab("Positions"); assertAlive("positions_screen")
        openTab("Wallet"); assertAlive("wallet_screen")
        openTab("Activity"); assertAlive("activity_screen")
    }

    @Test
    fun everySettingsPageOpensAndStaysAlive() {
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
    fun createWalletShowsSeedThenAllFamiliesAndHeader() {
        openTab("Wallet")
        composeRule.waitUntil(10000) { hasTag("wallet_create_button") || hasTag("wallet_send_button") }
        if (hasTag("wallet_create_button")) {
            composeRule.onNodeWithTag("wallet_create_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(10000) { hasTag("seed_close_button") || hasTag("wallet_send_button") }
        }
        if (hasTag("seed_close_button")) {
            assertAlive("seed_phrase_text")
            composeRule.onNodeWithTag("seed_close_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
        }
        assertAlive("wallet_screen")
        composeRule.waitUntil(10000) { hasTag("wallet_send_button") }
        composeRule.onNodeWithText("EVM").assertExists()
        composeRule.onNodeWithText("Solana").assertExists()
        composeRule.onNodeWithText("Sui").assertExists()
        composeRule.onNodeWithTag("header_wallet").assertExists()
        assertAlive("header_chain_chip")
    }

    @Test
    fun creatingSeveralWalletsNeverCrashes() {
        createWallet()
        openImportDialog()
        composeRule.onNodeWithTag("wallet_create_new_button").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(10000) { hasTag("seed_close_button") || hasTag("wallet_send_button") }
        closeSeedDialogIfOpen()
        composeRule.waitForIdle()
        assertAlive("wallet_screen")
        composeRule.waitUntil(10000) { hasTag("wallet_send_button") || hasTag("wallet_open_import") }
    }

    @Test
    fun importSeedWalletRenameAndSwitch() {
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
        composeRule.waitUntil(10000) { hasTag("seed_close_button") || hasText("Imported", substring = true).let { n -> composeRule.onAllNodes(n, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() } }
        closeSeedDialogIfOpen()
        assertAlive("wallet_screen")
        // Rename in Settings › Wallets.
        openSettingsPage("wallets")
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
    fun walletDetailShowsAddressesDeployStatusAndRemove() {
        createWallet()
        openSettingsPage("wallets")
        composeRule.waitUntil(8000) { composeRule.onAllNodes(hasText("Open")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onAllNodes(hasText("Open"))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertAlive("settings_wallet_detail")
        composeRule.waitUntil(10000) { hasTag("wallet_addr_evm") }
        assertAlive("wallet_addr_evm")
        composeRule.waitUntil(10000) { hasTag("wallet_addr_sol") }
        assertAlive("wallet_addr_sol")
        composeRule.waitUntil(10000) { hasTag("wallet_addr_sui") }
        assertAlive("wallet_addr_sui")
        waitForText("No contract needed", substring = true)
        waitForText("Not deployed", substring = true)
        clickTagOn("settings_wallet_detail", "wallet_export_seed")
        waitForText("Seed phrase backup")
        composeRule.onNodeWithTag("seed_close_button").performClick()
        composeRule.waitForIdle()
        clickTagOn("settings_wallet_detail", "wallet_remove_button")
        assertAlive("settings_wallets")
        waitForText("Wallet removed from this device")
    }

    @Test
    fun flashScreenHasStableDropdownsAndNoDeployButton() {
        createWallet()
        openTab("Flash")
        scrollTo("flash_screen", "flash_loan_size_line")
        assertAlive("flash_loan_size_line")
        composeRule.onNodeWithTag("flash_chain_dropdown", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertAlive("flash_screen")
        composeRule.onNodeWithTag("flash_strategy_dropdown", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertAlive("flash_screen")
        composeRule.onNodeWithTag("flash_lender_dropdown", useUnmergedTree = true).assertExists()
        clickTagOn("flash_screen", "flash_simulate_button")
        waitForText("Deploy FlashExecutor in Settings", substring = true)
        assertTrue(!hasTag("deploy_all_button"))
        val deployButtons = composeRule.onAllNodesWithText("Deploy on all supported chains", substring = true).fetchSemanticsNodes()
        assertTrue("Flash tab must not contain a Deploy button", deployButtons.isEmpty())
    }

    @Test
    fun deployExistsOnlyInSettings() {
        createWallet()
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
    fun chainGlobalDefaultsAndOverrideEditorWork() {
        openSettingsPage("appearance")
        clickTagOn("settings_appearance", "loan_preset_1000")
        waitForText("Current loan size: $1,000")
        openSettingsPage("chains")
        assertAlive("settings_chains")
        clickTagOn("settings_chains", "chain_global_loan")
        composeRule.onNodeWithTag("chain_global_loan").performTextClearance()
        composeRule.onNodeWithTag("chain_global_loan").performTextInput("250")
        clickTagOn("settings_chains", "chain_global_save")
        waitForText("Global defaults saved", substring = true)
        scrollTo("settings_chains", "chain_row_base")
        composeRule.onNodeWithTag("chain_row_base", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertAlive("chain_editor_base")
        clickTagOn("settings_chains", "chain_override_save")
        waitForText("override saved", substring = true)
        clickTagOn("settings_chains", "chain_override_reset")
        waitForText("uses the global defaults", substring = true)
        assertAlive("chain_effective_base")
    }

    @Test
    fun apiKeyAddEditDeleteAndModes() {
        openSettingsPage("api_keys")
        assertAlive("settings_api_keys")
        clickTagOn("settings_api_keys", "api_key_edit_jupiter")
        composeRule.waitUntil(8000) { hasTag("api_key_input") }
        composeRule.onNodeWithTag("api_key_input").performTextInput("test-jupiter-key-1234")
        composeRule.waitForIdle()
        clickTag("api_key_save")
        waitForText("Key: ••••1234 · Mode: keyed")
        clickTagOn("settings_api_keys", "api_key_edit_jupiter")
        composeRule.waitUntil(8000) { hasTag("api_key_input") }
        composeRule.onNodeWithTag("api_key_input").performTextInput("another-key-5678")
        composeRule.waitForIdle()
        clickTag("api_key_save")
        waitForText("••••5678", substring = true)
        clickTagOn("settings_api_keys", "api_key_delete_jupiter")
        waitForText("Jupiter key deleted")
        scrollTo("settings_api_keys", "api_key_row_odos")
        waitForText("stored only", substring = true)
    }

    @Test
    fun walletSendRejectsInvalidDestination() {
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
    fun discoverDashboardShowsStatusChainTogglesAndScan() {
        createWallet()
        openTab("Discover")
        assertAlive("discover_screen")
        assertAlive("discover_status_strip")
        scrollTo("discover_list", "scanner_dashboard")
        assertAlive("scanner_dashboard")
        scrollTo("discover_list", "chain_toggle_eth")
        assertAlive("chain_toggle_eth")
        scrollTo("discover_list", "chain_toggle_sol")
        assertAlive("chain_toggle_sol")
        clickTagOn("discover_list", "dashboard_depth_plus")
        waitForText("Scan depth (pairs per chain): 4", substring = true)
        clickTagOn("discover_list", "dashboard_depth_minus")
        scrollTo("discover_list", "discover_empty")
        composeRule.onNodeWithText("Scan now").performClick()
        composeRule.waitForIdle()
        scrollTo("discover_list", "discover_errors")
        waitForText("Offline test mode", substring = true)
        scrollTo("discover_list", "sui_section")
        waitForText("Sui scan is off", substring = true)
    }

    @Test
    fun appIconSwitchLeavesExactlyOneAliasEnabled() {
        openSettingsPage("app_icon")
        assertAlive("settings_app_icon")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        for ((id, label) in listOf("silver" to "Silver", "midnight" to "Midnight", "ice" to "Ice", "navy" to "Navy")) {
            clickTagOn("settings_app_icon", "app_icon_tile_$id")
            waitForText("App icon set to $label", substring = true)
            waitForText("Current icon: $label")
            waitForText("Your launcher may take a few seconds to update the icon.", substring = true)
            val states = listOf("navy" to "app.flash.IconNavy", "silver" to "app.flash.IconSilver", "midnight" to "app.flash.IconMidnight", "ice" to "app.flash.IconIce").map { (_, alias) ->
                ctx.packageManager.getComponentEnabledSetting(ComponentName(ctx.packageName, alias))
            }
            val enabledCount = states.count { it == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
            assertEquals("exactly one icon alias must be enabled after switching to $id", 1, enabledCount)
        }
    }

    @Test
    fun diagnosticsAboutAndPositionsStayAlive() {
        createWallet()
        openTab("Positions")
        assertAlive("positions_screen")
        waitForText("Liquidations", substring = true)
        openTab("Activity")
        assertAlive("activity_screen")
        assertAlive("activity_empty")
        openSettingsPage("diagnostics")
        assertAlive("last_crash_card")
        waitForText("No crash recorded.")
        openSettingsPage("about")
        assertAlive("settings_about")
        waitForText("Flash 1.1.0 (versionCode 6)")
        clickTagOn("settings_about", "settings_addresses_button")
        composeRule.waitForIdle()
        assertAlive("settings_about")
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
