package com.nabil.ponslauncher

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Offline Compose UI tests (no network-dependent assertions).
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
    }

    @Test
    fun freshInstallShowsFiveTabsAndSettingsGear() {
        composeRule.onNodeWithText("Discover").assertIsDisplayed()
        composeRule.onNodeWithText("Flash").assertIsDisplayed()
        composeRule.onNodeWithText("Positions").assertIsDisplayed()
        composeRule.onNodeWithText("Wallet").assertIsDisplayed()
        composeRule.onNodeWithText("Activity").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsDisplayed()
    }

    @Test
    fun createWalletDisplaysEvmSolanaAndSuiAddresses() {
        composeRule.onNodeWithText("Wallet").performClick()
        composeRule.onNodeWithTag("wallet_create_button").performClick()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.onNodeWithText("EVM").assertIsDisplayed()
        composeRule.onNodeWithText("Solana").assertIsDisplayed()
        composeRule.onNodeWithText("Sui").assertIsDisplayed()
    }

    @Test
    fun flashExecuteButtonDisabledWithoutExecutor() {
        composeRule.onNodeWithText("Wallet").performClick()
        composeRule.onNodeWithTag("wallet_create_button").performClick()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.onNodeWithText("Flash").performClick()
        composeRule.onNodeWithTag("flash_execute_button").assertIsNotEnabled()
    }

    @Test
    fun walletSendFormRejectsInvalidAddress() {
        composeRule.onNodeWithText("Wallet").performClick()
        composeRule.onNodeWithTag("wallet_create_button").performClick()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.onNodeWithTag("wallet_send_button").performClick()
        composeRule.onNodeWithTag("send_recipient_input").performTextInput("not-an-address")
        composeRule.onNodeWithTag("send_amount_input").performTextInput("0.01")
        composeRule.onNodeWithTag("send_submit_button").performClick()
        composeRule.onNodeWithText("Invalid destination address", substring = true).assertIsDisplayed()
    }

    @Test
    fun noWalletShowsEmptyStatesWithWalletCta() {
        composeRule.onNodeWithText("Flash").performClick()
        composeRule.onNodeWithText("Go to Wallet").assertIsDisplayed()
        composeRule.onNodeWithText("Positions").performClick()
        composeRule.onNodeWithText("Go to Wallet").assertIsDisplayed()
        composeRule.onNodeWithText("Activity").performClick()
        composeRule.onNodeWithText("Go to Wallet").assertIsDisplayed()
    }

    @Test
    fun settingsAboutDialogOpensAndShowsVersion() {
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithTag("settings_about_button").performClick()
        composeRule.onNodeWithText("About Pons Flash").assertIsDisplayed()
        composeRule.onNodeWithText("View ADDRESSES.md").assertIsDisplayed()
    }
}
