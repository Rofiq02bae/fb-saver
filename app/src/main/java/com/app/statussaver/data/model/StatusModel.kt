package com.app.statussaver.data.model

import android.net.Uri

enum class WhatsAppSource(
    val label: String,
    val shortLabel: String,
    val docId: String,
    val prefKey: String,
) {
    REGULAR(
        label = "WA Reguler",
        shortLabel = "WA",
        docId = "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses",
        prefKey = "wa_uri_regular",
    ),
    BUSINESS(
        label = "WA Business",
        shortLabel = "WA Business",
        docId = "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses",
        prefKey = "wa_uri_business",
    ),
}

enum class StatusTab(val label: String) {
    PHOTO("Foto"),
    VIDEO("Video"),
    SAVED("Tersimpan"),
}

data class StatusItem(
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val source: WhatsAppSource? = null,
    val isSaved: Boolean = false,
    val isTemporary: Boolean = false,
    val expiresAtMillis: Long? = null,
) {
    val mimeType: String
        get() {
            val lower = name.lowercase()
            return when {
                lower.endsWith(".mp4") -> "video/mp4"
                lower.endsWith(".png") -> "image/png"
                lower.endsWith(".webp") -> "image/webp"
                lower.endsWith(".jpeg") || lower.endsWith(".jpg") -> "image/jpeg"
                else -> if (isVideo) "video/mp4" else "image/*"
            }
        }

    fun remainingMillis(now: Long = System.currentTimeMillis()): Long {
        val expiresAt = expiresAtMillis ?: return 0L
        return (expiresAt - now).coerceAtLeast(0L)
    }
}
