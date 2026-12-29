package com.nabil.ponslauncher.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference

/**
 * Window-based MIUIX dropdown that is safe against list changes.
 * - The composable always stays in composition (never conditionally removed). Disable it instead.
 * - The item list is remembered per input so the popup never reads a changed list mid-close.
 * - selectedIndex is clamped and the callback ignores out-of-range indices.
 */
@Composable
fun SafeDropdown(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true
) {
    val stableItems = remember(items) { if (items.isEmpty()) listOf("Unavailable") else items.toList() }
    val safeIndex = selectedIndex.coerceIn(0, stableItems.lastIndex)
    WindowDropdownPreference(
        title = title,
        summary = summary,
        items = stableItems,
        selectedIndex = safeIndex,
        enabled = enabled && items.isNotEmpty(),
        onSelectedIndexChange = { idx ->
            if (idx in items.indices) onSelect(idx)
        },
        modifier = modifier
    )
}
