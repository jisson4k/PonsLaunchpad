package app.flash.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.flash.R
import app.flash.data.AppTab
import app.flash.ui.state.FlashUiState
import app.flash.ui.state.FlashViewModel
import android.content.ClipData
import android.widget.Toast
import app.flash.ui.state.SettingsPage
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Header on every tab: mark + "Flash", active wallet name + short address, chain chip, gear. */
@Composable
fun FlashHeader(state: FlashUiState, viewModel: FlashViewModel) {
    val wallet = state.activeWallet
    val pageTitle = when (state.settingsPage) {
        SettingsPage.NETWORK -> "Network"
        SettingsPage.HOME -> "Settings"
        SettingsPage.WALLETS -> "Wallets"
        SettingsPage.WALLET_DETAIL -> "Wallet"
        SettingsPage.CONTRACTS -> "Contracts & Deploy"
        SettingsPage.AUTO_FLASH -> "Auto Flash"
        SettingsPage.API_KEYS -> "API keys"
        SettingsPage.APP_ICON -> "App icon"
        SettingsPage.APPEARANCE -> "Appearance"
        SettingsPage.DIAGNOSTICS -> "Diagnostics"
        SettingsPage.ABOUT -> "About"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MiuixTheme.colorScheme.surface)
            .statusBarsPadding()
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .height(48.dp)
            .testTag("flash_header"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.settingsOpen) {
            IconButton(
                onClick = {
                    if (state.settingsPage == SettingsPage.HOME) viewModel.setSettingsOpen(false)
                    else viewModel.setSettingsPage(SettingsPage.HOME)
                },
                modifier = Modifier.testTag("header_back")
            ) {
                Icon(imageVector = MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "Back")
            }
            Text(
                text = pageTitle,
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("settings_title")
            )
        } else {
            Spacer(Modifier.width(6.dp))
            Image(
                painter = painterResource(R.drawable.ic_flash_mark),
                contentDescription = "Flash",
                colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.primary),
                modifier = Modifier.size(24.dp).testTag("header_mark")
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Flash",
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Spacer(Modifier.width(8.dp).weight(1f))
        }
        val context = LocalContext.current
        val clipboard = LocalClipboardManager.current
        if (wallet != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                    .clickable {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(wallet.evmAddress))
                        runCatching { context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("address", wallet.evmAddress)) }
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("wallet_pill")
            ) {
                Text(
                    text = "${wallet.nickname} · ${middleEllipsis(wallet.evmAddress, 6, 4)}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        IconButton(
            onClick = {
                if (state.settingsOpen) viewModel.setSettingsPage(SettingsPage.HOME) else viewModel.setSettingsOpen(true)
            },
            modifier = Modifier.testTag("settings_gear")
        ) {
            Icon(imageVector = MiuixIcons.Symbol.Settings.toImageVector(), contentDescription = "Settings")
        }
    }
}
