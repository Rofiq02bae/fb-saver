package com.app.statussaver.utils

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    fun fileSize(bytes: Long?): String {
        if (bytes == null || bytes <= 0) return "-"
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        if (bytes < 1024L * 1024 * 1024) {
            return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }

    fun speed(bytesPerSecond: Double): String {
        if (bytesPerSecond <= 0) return "0 KB/s"
        if (bytesPerSecond < 1024) {
            return String.format(Locale.US, "%.0f B/s", bytesPerSecond)
        }
        if (bytesPerSecond < 1024 * 1024) {
            return String.format(Locale.US, "%.1f KB/s", bytesPerSecond / 1024.0)
        }
        return String.format(Locale.US, "%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0))
    }

    fun dateIndonesian(epochMillis: Long): String {
        val locale = Locale("id", "ID")
        val format = SimpleDateFormat("d MMM yyyy, HH:mm", locale)
        return format.format(Date(epochMillis))
    }
}
