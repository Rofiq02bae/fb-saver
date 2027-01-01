package com.app.statussaver.data.model

import org.json.JSONObject

enum class MediaType(val label: String) {
    PHOTO("Foto"),
    VIDEO("Video"),
    REEL("Reel"),
    ALBUM("Album"),
    UNKNOWN("Foto");

    val isVideoLike: Boolean
        get() = this == VIDEO || this == REEL
}

enum class VideoQuality(val label: String) {
    HD("HD"),
    SD("SD"),
}

enum class FbErrorType {
    INVALID_LINK,
    UNSUPPORTED_LINK,
    PRIVATE_OR_DELETED,
    NETWORK,
    FORMAT_CHANGED,
    PERMISSION_DENIED,
    STORAGE_SAVE,
    UNKNOWN,
}

class FbSaverException(
    val type: FbErrorType,
    val debugDetail: String? = null,
    val customUserMessage: String? = null,
) : Exception(debugDetail ?: type.name) {
    val userMessage: String
        get() = customUserMessage ?: when (type) {
            FbErrorType.INVALID_LINK ->
                "Tautan tidak valid. Masukkan tautan postingan Facebook yang benar."
            FbErrorType.UNSUPPORTED_LINK ->
                "Tautan ini belum didukung. Gunakan tautan foto, video, Reel, atau album publik Facebook."
            FbErrorType.PRIVATE_OR_DELETED ->
                "Postingan ini bersifat pribadi, hanya untuk teman, memerlukan login, atau sudah dihapus."
            FbErrorType.NETWORK ->
                "Terjadi gangguan jaringan. Periksa koneksi internet Anda dan coba lagi."
            FbErrorType.FORMAT_CHANGED ->
                "Facebook mengubah format halamannya, coba lagi nanti."
            FbErrorType.PERMISSION_DENIED ->
                "Izin penyimpanan ke galeri ditolak. Silakan aktifkan izin di Pengaturan."
            FbErrorType.STORAGE_SAVE ->
                "Gagal menyimpan file ke galeri perangkat."
            FbErrorType.UNKNOWN ->
                "Terjadi kesalahan yang tidak terduga. Silakan coba lagi."
        }
}

data class FbMediaItem(
    val mediaType: MediaType,
    val url: String,
    val hdVideoUrl: String? = null,
    val sdVideoUrl: String? = null,
    val thumbnailUrl: String? = null,
) {
    val isVideoLike: Boolean get() = mediaType.isVideoLike

    fun videoUrlForQuality(quality: VideoQuality): String? {
        if (quality == VideoQuality.HD && !hdVideoUrl.isNullOrEmpty()) return hdVideoUrl
        if (!sdVideoUrl.isNullOrEmpty()) return sdVideoUrl
        if (!hdVideoUrl.isNullOrEmpty()) return hdVideoUrl
        return url.takeIf { isVideoLike }
    }
}

data class FbMediaInfo(
    val sourceUrl: String,
    val mediaType: MediaType,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val hdVideoUrl: String? = null,
    val sdVideoUrl: String? = null,
    val photoUrls: List<String> = emptyList(),
    val fileSizeBytes: Long? = null,
    val albumItems: List<FbMediaItem> = emptyList(),
) {
    val hasHd: Boolean get() = !hdVideoUrl.isNullOrEmpty()
    val hasSd: Boolean get() = !sdVideoUrl.isNullOrEmpty()

    fun videoUrlForQuality(quality: VideoQuality): String? {
        if (quality == VideoQuality.HD && hasHd) return hdVideoUrl
        if (hasSd) return sdVideoUrl
        if (hasHd) return hdVideoUrl
        return null
    }
}

data class DownloadHistoryItem(
    val id: String,
    val fileName: String,
    val filePath: String,
    val mediaType: MediaType,
    val downloadedAt: Long,
    val thumbnailPath: String? = null,
    val thumbnailUrl: String? = null,
    val fileSizeBytes: Long? = null,
    val sourceUrl: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("fileName", fileName)
        put("filePath", filePath)
        put("mediaType", mediaType.name)
        put("downloadedAt", downloadedAt)
        put("thumbnailPath", thumbnailPath)
        put("thumbnailUrl", thumbnailUrl)
        put("fileSizeBytes", fileSizeBytes)
        put("sourceUrl", sourceUrl)
    }

    companion object {
        fun fromJson(json: JSONObject): DownloadHistoryItem {
            val typeName = json.optString("mediaType", "PHOTO")
            val type = MediaType.entries.firstOrNull { it.name == typeName } ?: MediaType.PHOTO
            return DownloadHistoryItem(
                id = json.optString("id"),
                fileName = json.optString("fileName", "fb_media"),
                filePath = json.optString("filePath"),
                mediaType = type,
                downloadedAt = json.optLong("downloadedAt", System.currentTimeMillis()),
                thumbnailPath = json.optString("thumbnailPath").takeIf { it.isNotBlank() && it != "null" },
                thumbnailUrl = json.optString("thumbnailUrl").takeIf { it.isNotBlank() && it != "null" },
                fileSizeBytes = if (json.has("fileSizeBytes") && !json.isNull("fileSizeBytes")) {
                    json.optLong("fileSizeBytes")
                } else {
                    null
                },
                sourceUrl = json.optString("sourceUrl").takeIf { it.isNotBlank() && it != "null" },
            )
        }
    }
}
