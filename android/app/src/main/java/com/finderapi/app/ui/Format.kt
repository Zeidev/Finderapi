package com.finderapi.app.ui

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TR = Locale("tr", "TR")

fun formatPrice(value: Double): String {
    val format = NumberFormat.getNumberInstance(TR)
    format.minimumFractionDigits = 2
    format.maximumFractionDigits = 2
    return "${format.format(value)} ₺"
}

fun formatPercent(value: Double): String {
    val format = NumberFormat.getNumberInstance(TR)
    format.minimumFractionDigits = 0
    format.maximumFractionDigits = if (value % 1.0 == 0.0) 0 else 1
    return format.format(value)
}

fun prettyDate(iso: String?): String {
    val date = iso?.take(10) ?: return "-"
    val parts = date.split("-")
    return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else date
}

fun prettyDateTime(iso: String?): String {
    if (iso == null) return "-"
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)
        val date = parser.parse(iso.take(19))
        SimpleDateFormat("d MMMM, HH:mm", TR).format(date ?: Date())
    } catch (_: Exception) {
        prettyDate(iso)
    }
}

fun prettyDateTime(epochMs: Long): String =
    SimpleDateFormat("d MMMM, HH:mm", TR).format(Date(epochMs))

fun sourceLabel(source: String): String = when (source) {
    "trendyol" -> "Trendyol"
    "hepsiburada" -> "Hepsiburada"
    "trendyolmilla" -> "Trendyolmilla"
    else -> source.replaceFirstChar { it.uppercase(TR) }
}
