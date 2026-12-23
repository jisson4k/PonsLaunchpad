package com.nabil.ponslauncher.ui.components

import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Locale

fun middleEllipsis(value: String, prefixLen: Int = 6, suffixLen: Int = 4): String {
    if (value.length <= prefixLen + suffixLen + 3) return value
    return "${value.take(prefixLen)}…${value.takeLast(suffixLen)}"
}

fun formatUsd(amount: Double): String {
    val nf = NumberFormat.getCurrencyInstance(Locale.US)
    nf.minimumFractionDigits = if (amount in 0.0001..0.9999 && amount != 0.0) 3 else 2
    nf.maximumFractionDigits = if (amount in 0.0001..0.9999 && amount != 0.0) 3 else 2
    return nf.format(amount)
}

fun formatAsset(amount: Double, symbol: String): String {
    val df = when {
        amount == 0.0 -> DecimalFormat("0.00")
        amount >= 100.0 -> DecimalFormat("#,##0.00")
        amount >= 1.0 -> DecimalFormat("#,##0.000")
        else -> DecimalFormat("0.0000")
    }
    return "${df.format(amount)} $symbol"
}

fun formatTax(taxPercent: Double): String =
    String.format(Locale.US, "%.2f%%", taxPercent)

fun formatResetDuration(totalSecs: Int): String {
    val s = totalSecs.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        m > 0 -> "${m}m"
        else -> "${s}s"
    }
}

fun formatTokenPrice(priceUsd: Double): String = when {
    priceUsd >= 100.0 -> String.format(Locale.US, "$%,.2f", priceUsd)
    priceUsd >= 1.0 -> String.format(Locale.US, "$%.3f", priceUsd)
    priceUsd >= 0.01 -> String.format(Locale.US, "$%.4f", priceUsd)
    priceUsd >= 0.0001 -> String.format(Locale.US, "$%.5f", priceUsd)
    else -> String.format(Locale.US, "$%.7f", priceUsd)
}

fun formatPercentChange(pct: Double): String =
    if (pct >= 0.0) String.format(Locale.US, "+%.1f%%", pct)
    else String.format(Locale.US, "%.1f%%", pct)

fun formatCompactUsd(amount: Double): String = when {
    amount >= 1_000_000_000.0 -> String.format(Locale.US, "$%.2fB", amount / 1_000_000_000.0)
    amount >= 1_000_000.0 -> String.format(Locale.US, "$%.2fM", amount / 1_000_000.0)
    amount >= 1_000.0 -> String.format(Locale.US, "$%.1fK", amount / 1_000.0)
    else -> formatUsd(amount)
}
