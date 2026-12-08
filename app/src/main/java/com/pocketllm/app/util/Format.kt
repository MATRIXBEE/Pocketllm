package com.pocketllm.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Format {
    fun bytes(value: Long): String {
        if (value < 0) return "—"
        if (value < 1024) return "$value B"
        val units = listOf("KB", "MB", "GB", "TB")
        var v = value.toDouble() / 1024.0
        var u = 0
        while (v >= 1024.0 && u < units.lastIndex) { v /= 1024.0; u++ }
        return if (v >= 100) String.format(Locale.US, "%.0f %s", v, units[u])
        else String.format(Locale.US, "%.1f %s", v, units[u])
    }

    fun rate(bytesPerSecond: Double): String =
        if (bytesPerSecond <= 0.0) "—" else bytes(bytesPerSecond.toLong()) + "/s"

    fun duration(millis: Long): String {
        if (millis < 0) return "—"
        if (millis < 1000) return "$millis ms"
        val s = millis / 1000.0
        if (s < 60) return String.format(Locale.US, "%.1f s", s)
        val m = TimeUnit.MILLISECONDS.toMinutes(millis)
        val rem = TimeUnit.MILLISECONDS.toSeconds(millis) - m * 60
        if (m < 60) return "${m}m ${rem}s"
        return "${m / 60}h ${m % 60}m"
    }

    fun tokensPerSecond(value: Double): String =
        if (value <= 0.0) "—" else String.format(Locale.US, "%.1f tok/s", value)

    fun params(count: Long): String = when {
        count <= 0 -> "—"
        count >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", count / 1e9)
        count >= 1_000_000 -> String.format(Locale.US, "%.0fM", count / 1e6)
        else -> count.toString()
    }

    fun timestamp(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
        val diff = now - epochMillis
        return when {
            diff < 60_000 -> "Just now"
            diff < 3_600_000 -> "${diff / 60_000} min ago"
            diff < 86_400_000 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))
            diff < 7 * 86_400_000L -> SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(epochMillis))
            else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(epochMillis))
        }
    }

    fun isoTimestamp(epochMillis: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date(epochMillis))

    /** Title for a new conversation from the first user message. */
    fun conversationTitle(firstMessage: String, maxLength: Int = 48): String {
        val oneLine = firstMessage.trim().replace(Regex("\\s+"), " ")
        if (oneLine.isEmpty()) return "New chat"
        return if (oneLine.length <= maxLength) oneLine
        else oneLine.take(maxLength).substringBeforeLast(' ').ifBlank { oneLine.take(maxLength) } + "…"
    }

    /** Safe file name for exports and imports. */
    fun safeFileName(name: String, fallback: String = "file"): String {
        val cleaned = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().trim('.')
        return cleaned.ifEmpty { fallback }.take(120)
    }
}
