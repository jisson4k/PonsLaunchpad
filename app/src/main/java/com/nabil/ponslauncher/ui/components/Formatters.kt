package com.nabil.ponslauncher.ui.components

import java.text.DecimalFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun middleEllipsis(value: String, prefixLen: Int = 6, suffixLen: Int = 4): String {
    if (value.length <= prefixLen + suffixLen + 3) return value
    return "${value.take(prefixLen)}…${value.takeLast(suffixLen)}"
}

fun formatUsd(amount: Double): String {
    val nf = NumberFormat.getCurrencyInstance(Locale.US)
    nf.minimumFractionDigits = 2
    nf.maximumFractionDigits = if (kotlin.math.abs(amount) in 0.0001..0.9999) 4 else 2
    return nf.format(amount)
}

fun formatSignedUsd(amount: Double): String {
    val prefix = if (amount >= 0.0) "+" else "-"
    return "$prefix${formatUsd(kotlin.math.abs(amount))}"
}

fun formatAsset(amount: Double, symbol: String): String {
    val df = when {
        amount == 0.0 -> DecimalFormat("0.00")
        kotlin.math.abs(amount) >= 100.0 -> DecimalFormat("#,##0.00")
        kotlin.math.abs(amount) >= 1.0 -> DecimalFormat("#,##0.000")
        else -> DecimalFormat("0.0000")
    }
    return "${df.format(amount)} $symbol"
}

fun formatHealthFactor(hf: Double): String = when {
    hf.isInfinite() || hf > 99.0 -> "∞"
    else -> String.format(Locale.US, "%.2f", hf)
}

fun formatTimestamp(ms: Long): String {
    val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
    return fmt.format(Date(ms))
}

fun formatPct(pct: Double): String = String.format(Locale.US, "%.2f%%", pct)
