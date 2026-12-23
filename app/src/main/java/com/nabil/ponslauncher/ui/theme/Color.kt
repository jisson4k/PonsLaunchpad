package com.nabil.ponslauncher.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Brand & Accent Presets
val EmeraldPrimaryLight = Color(0xFF008A20)
val EmeraldOnPrimaryLight = Color(0xFFFFFFFF)
val EmeraldContainerLight = Color(0xFFD6F7DC)
val EmeraldOnContainerLight = Color(0xFF002105)

val EmeraldPrimaryDark = Color(0xFF00E043)
val EmeraldOnPrimaryDark = Color(0xFF00390B)
val EmeraldContainerDark = Color(0xFF005315)
val EmeraldOnContainerDark = Color(0xFFB5F5C2)

// Neutral Light Surfaces
val LightBackground = Color(0xFFF6F8F7)
val LightSurface = Color(0xFFF6F8F7)
val LightSurfaceVariant = Color(0xFFE7ECE9)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF1F4F2)
val LightSurfaceContainer = Color(0xFFEBEEEC)
val LightSurfaceContainerHigh = Color(0xFFE5E9E6)
val LightSurfaceContainerHighest = Color(0xFFDFE3E0)
val LightOnSurface = Color(0xFF101813)
val LightOnSurfaceVariant = Color(0xFF4B5750)
val LightOutline = Color(0xFF727E76)
val LightOutlineVariant = Color(0xFFD4DDD7)

// Neutral Dark Surfaces
val DarkBackground = Color(0xFF0B0F0D)
val DarkSurface = Color(0xFF0B0F0D)
val DarkSurfaceVariant = Color(0xFF1C241F)
val DarkSurfaceContainerLowest = Color(0xFF070A08)
val DarkSurfaceContainerLow = Color(0xFF121714)
val DarkSurfaceContainer = Color(0xFF161C18)
val DarkSurfaceContainerHigh = Color(0xFF1E2621)
val DarkSurfaceContainerHighest = Color(0xFF27302A)
val DarkOnSurface = Color(0xFFE7EEE9)
val DarkOnSurfaceVariant = Color(0xFF9FB0A5)
val DarkOutline = Color(0xFF5D6D63)
val DarkOutlineVariant = Color(0xFF28332C)

// Pure Black AMOLED Surfaces
val AmoledBackground = Color(0xFF000000)
val AmoledSurface = Color(0xFF000000)
val AmoledSurfaceContainerLow = Color(0xFF0A0D0B)
val AmoledSurfaceContainer = Color(0xFF101412)
val AmoledSurfaceContainerHigh = Color(0xFF171C19)
val AmoledSurfaceContainerHighest = Color(0xFF202622)
val AmoledOutlineVariant = Color(0xFF232B26)

// Accent Color Options
val CyanLight = Color(0xFF006E8B)
val CyanDark = Color(0xFF3BD5FF)
val CyanContainerLight = Color(0xFFD1F1FC)
val CyanContainerDark = Color(0xFF004B60)

val IndigoLight = Color(0xFF3F51B5)
val IndigoDark = Color(0xFF9BB0FF)
val IndigoContainerLight = Color(0xFFDEE3FF)
val IndigoContainerDark = Color(0xFF283580)

val AmberAccentLight = Color(0xFFAD6200)
val AmberAccentDark = Color(0xFFFFB74D)
val AmberContainerLight = Color(0xFFFFE5BF)
val AmberContainerDark = Color(0xFF5C3400)

val RoseLight = Color(0xFFC2185B)
val RoseDark = Color(0xFFFF7EB3)
val RoseContainerLight = Color(0xFFFFD9E6)
val RoseContainerDark = Color(0xFF6B0B34)

// Semantic Status Colors
@Immutable
data class StatusColors(
    val confirmed: Color,
    val confirmedContainer: Color,
    val onConfirmedContainer: Color,
    val pending: Color,
    val pendingContainer: Color,
    val onPendingContainer: Color,
    val failed: Color,
    val failedContainer: Color,
    val onFailedContainer: Color,
    val expired: Color,
    val expiredContainer: Color,
    val onExpiredContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color
)

val LightStatusColors = StatusColors(
    confirmed = Color(0xFF0E9F6E),
    confirmedContainer = Color(0xFFDDF7EC),
    onConfirmedContainer = Color(0xFF05523A),
    pending = Color(0xFFD97706),
    pendingContainer = Color(0xFFFEF3C7),
    onPendingContainer = Color(0xFF78350F),
    failed = Color(0xFFDC2626),
    failedContainer = Color(0xFFFEE2E2),
    onFailedContainer = Color(0xFF7F1D1D),
    expired = Color(0xFF64748B),
    expiredContainer = Color(0xFFE2E8F0),
    onExpiredContainer = Color(0xFF334155),
    info = Color(0xFF0284C7),
    infoContainer = Color(0xFFE0F2FE),
    onInfoContainer = Color(0xFF0C4A6E)
)

val DarkStatusColors = StatusColors(
    confirmed = Color(0xFF34D399),
    confirmedContainer = Color(0xFF083A2A),
    onConfirmedContainer = Color(0xFF9FF0CC),
    pending = Color(0xFFFBBF24),
    pendingContainer = Color(0xFF422C04),
    onPendingContainer = Color(0xFFFDE68A),
    failed = Color(0xFFF87171),
    failedContainer = Color(0xFF451212),
    onFailedContainer = Color(0xFFFECACA),
    expired = Color(0xFF94A3B8),
    expiredContainer = Color(0xFF1E293B),
    onExpiredContainer = Color(0xFFCBD5E1),
    info = Color(0xFF38BDF8),
    infoContainer = Color(0xFF0A3248),
    onInfoContainer = Color(0xFFBAE6FD)
)

val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }
