package com.cleartube.app.ui.components

import java.util.Locale

fun formatDuration(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
}

fun formatMs(ms: Long) = formatDuration(ms / 1000).ifEmpty { "0:00" }

fun formatCount(n: Long): String = when {
    n < 0 -> ""
    n < 1_000 -> n.toString()
    n < 1_000_000 -> trim(n / 1_000.0) + "K"
    n < 1_000_000_000 -> trim(n / 1_000_000.0) + "M"
    else -> trim(n / 1_000_000_000.0) + "B"
}

private fun trim(v: Double) =
    if (v >= 10) v.toLong().toString() else String.format(Locale.US, "%.1f", v).removeSuffix(".0")

fun views(n: Long) = if (n < 0) "" else "${formatCount(n)} views"

fun joinDot(vararg parts: String?) = parts.filterNot { it.isNullOrBlank() }.joinToString(" • ")

/** YouTube sometimes returns ISO timestamps; show them as "3 days ago" like everywhere else. */
fun prettyDate(text: String?): String? {
    if (text == null || !text.matches(Regex("""\d{4}-\d{2}-\d{2}.*"""))) return text
    val then = runCatching { java.time.OffsetDateTime.parse(text).toInstant() }
        .recoverCatching { java.time.LocalDate.parse(text.take(10)).atStartOfDay(java.time.ZoneOffset.UTC).toInstant() }
        .getOrNull() ?: return text
    val days = java.time.Duration.between(then, java.time.Instant.now()).toDays()
    fun plural(n: Long, unit: String) = "$n $unit${if (n == 1L) "" else "s"} ago"
    return when {
        days < 1 -> "today"
        days < 7 -> plural(days, "day")
        days < 30 -> plural(days / 7, "week")
        days < 365 -> plural(days / 30, "month")
        else -> plural(days / 365, "year")
    }
}
