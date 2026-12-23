package com.nabil.ponslauncher.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED Black")
}

enum class AccentPreset(
    val label: String,
    val primaryLight: Color,
    val containerLight: Color,
    val onContainerLight: Color,
    val primaryDark: Color,
    val containerDark: Color,
    val onContainerDark: Color
) {
    EMERALD(
        label = "Emerald",
        primaryLight = EmeraldPrimaryLight,
        containerLight = EmeraldContainerLight,
        onContainerLight = EmeraldOnContainerLight,
        primaryDark = EmeraldPrimaryDark,
        containerDark = EmeraldContainerDark,
        onContainerDark = EmeraldOnContainerDark
    ),
    CYAN(
        label = "Cyan",
        primaryLight = CyanLight,
        containerLight = CyanContainerLight,
        onContainerLight = Color(0xFF001F29),
        primaryDark = CyanDark,
        containerDark = CyanContainerDark,
        onContainerDark = Color(0xFFB5EBFF)
    ),
    INDIGO(
        label = "Indigo",
        primaryLight = IndigoLight,
        containerLight = IndigoContainerLight,
        onContainerLight = Color(0xFF0C154D),
        primaryDark = IndigoDark,
        containerDark = IndigoContainerDark,
        onContainerDark = Color(0xFFCFD8FF)
    ),
    AMBER(
        label = "Amber",
        primaryLight = AmberAccentLight,
        containerLight = AmberContainerLight,
        onContainerLight = Color(0xFF331B00),
        primaryDark = AmberAccentDark,
        containerDark = AmberContainerDark,
        onContainerDark = Color(0xFFFFD8A3)
    ),
    ROSE(
        label = "Rose",
        primaryLight = RoseLight,
        containerLight = RoseContainerLight,
        onContainerLight = Color(0xFF3D001C),
        primaryDark = RoseDark,
        containerDark = RoseContainerDark,
        onContainerDark = Color(0xFFFFC2DC)
    )
}

enum class ListDensity(val label: String) {
    COMFORTABLE("Comfortable"),
    COMPACT("Compact")
}

val LocalListDensity = staticCompositionLocalOf { ListDensity.COMFORTABLE }

val PonsShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private fun buildLightScheme(accent: AccentPreset): ColorScheme = lightColorScheme(
    primary = accent.primaryLight,
    onPrimary = Color.White,
    primaryContainer = accent.containerLight,
    onPrimaryContainer = accent.onContainerLight,
    secondary = Color(0xFF3D5245),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE8E1),
    onSecondaryContainer = Color(0xFF15251B),
    tertiary = Color(0xFF006874),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD0F0F5),
    onTertiaryContainer = Color(0xFF002024),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private fun buildDarkScheme(accent: AccentPreset, amoled: Boolean): ColorScheme = darkColorScheme(
    primary = accent.primaryDark,
    onPrimary = Color(0xFF00290C),
    primaryContainer = accent.containerDark,
    onPrimaryContainer = accent.onContainerDark,
    secondary = Color(0xFFA8C2B1),
    onSecondary = Color(0xFF14281D),
    secondaryContainer = Color(0xFF213128),
    onSecondaryContainer = Color(0xFFD3E8DA),
    tertiary = Color(0xFF67D4E4),
    onTertiary = Color(0xFF00363D),
    tertiaryContainer = Color(0xFF004F58),
    onTertiaryContainer = Color(0xFFA5EEFA),
    background = if (amoled) AmoledBackground else DarkBackground,
    onBackground = DarkOnSurface,
    surface = if (amoled) AmoledSurface else DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = if (amoled) AmoledSurfaceContainer else DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = if (amoled) Color.Black else DarkSurfaceContainerLowest,
    surfaceContainerLow = if (amoled) AmoledSurfaceContainerLow else DarkSurfaceContainerLow,
    surfaceContainer = if (amoled) AmoledSurfaceContainer else DarkSurfaceContainer,
    surfaceContainerHigh = if (amoled) AmoledSurfaceContainerHigh else DarkSurfaceContainerHigh,
    surfaceContainerHighest = if (amoled) AmoledSurfaceContainerHighest else DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = if (amoled) AmoledOutlineVariant else DarkOutlineVariant,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF5A1616),
    onErrorContainer = Color(0xFFFECACA)
)

@Composable
fun PonsLauncherTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    accentPreset: AccentPreset = AccentPreset.EMERALD,
    listDensity: ListDensity = ListDensity.COMFORTABLE,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val useAmoled = themeMode == ThemeMode.AMOLED
    val context = LocalContext.current

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (useAmoled) {
                base.copy(
                    background = AmoledBackground,
                    surface = AmoledSurface,
                    surfaceContainerLowest = Color.Black,
                    surfaceContainerLow = AmoledSurfaceContainerLow,
                    surfaceContainer = AmoledSurfaceContainer,
                    surfaceContainerHigh = AmoledSurfaceContainerHigh,
                    surfaceContainerHighest = AmoledSurfaceContainerHighest
                )
            } else base
        }
        useDark -> buildDarkScheme(accentPreset, useAmoled)
        else -> buildLightScheme(accentPreset)
    }

    val statusColors = if (useDark) DarkStatusColors else LightStatusColors

    CompositionLocalProvider(
        LocalStatusColors provides statusColors,
        LocalListDensity provides listDensity
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = PonsShapes,
            content = content
        )
    }
}
