package com.nabil.ponslauncher.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nabil.ponslauncher.data.AppThemeMode
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * Pure MIUIX theme wrapper using ThemeController (System, Light, Dark, Monet).
 * Zero Material 3 theming or components.
 */
@Composable
fun PonsFlashTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isSystemDark = isSystemInDarkTheme()
    val controller = remember(themeMode, isSystemDark) {
        when (themeMode) {
            AppThemeMode.SYSTEM -> ThemeController(ColorSchemeMode.System, isDark = isSystemDark)
            AppThemeMode.LIGHT -> ThemeController(ColorSchemeMode.Light)
            AppThemeMode.DARK -> ThemeController(ColorSchemeMode.Dark)
            AppThemeMode.MONET -> ThemeController(ColorSchemeMode.MonetSystem, isDark = isSystemDark)
        }
    }
    MiuixTheme(
        controller = controller,
        content = content
    )
}
