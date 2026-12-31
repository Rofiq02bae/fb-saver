package com.app.statussaver.data.repository

import android.content.Context
import android.net.Uri
import com.app.statussaver.data.model.DownloadHistoryItem
import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.utils.FbUrlUtils
import com.app.statussaver.utils.GallerySaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

class FbRepository(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences("fb_saver_prefs", Context.MODE_PRIVATE)
    }

    suspend fun extractMedia(rawUrl: String): FbMediaInfo = withContext(Dispatchers.IO) {
        val cleanedUrl = FbUrlUtils.normalizeAndCleanUrl(rawUrl)
        val initialUri = Uri.parse(cleanedUrl)
        val initialType = FbUrlUtils.detectMediaTypeFromUrl(initialUri)

        val (htmlBody, finalUrl) = fetchHtml(cleanedUrl)
        if (htmlBody.isBlank()) {
            throw FbSaverException(FbErrorType.FORMAT_CHANGED, "Empty HTML")
        }
        val finalUri = Uri.parse(finalUrl)
        if (finalUri.path?.lowercase()?.let { it.contains("/login") || it.contains("/checkpoint") } == true) {
            throw FbSaverException(FbErrorType.PRIVATE_OR_DELETED, "Redirected to login page")
        }

        val info = parseHtml(
            htmlBody = htmlBody,
            sourceUrl = finalUrl,
            hintedType = initialType,
        )

        val primaryUrl = if (info.mediaType.isVideoLike) {
            info.videoUrlForQuality(VideoQuality.HD)
        } else {
            info.photoUrls.firstOrNull()
        }
        if (primaryUrl != null) {
            val size = probeFileSize(primaryUrl)
            if (size != null) return@withContext info.copy(fileSizeBytes = size)
        }
        info
    }

    fun parseHtml(
        htmlBody: String,
        sourceUrl: String,
        hintedType: MediaType = MediaType.UNKNOWN,
    ): FbMediaInfo {
        val metaTags = mutableMapOf<String, String>()
        val metaRegex = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
        val attrRegex = Regex("""([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
        for (match in metaRegex.findAll(htmlBody)) {
            val attrs = mutableMapOf<String, String>()
            for (attr in attrRegex.findAll(match.value)) {
                val key = attr.groupValues[1].lowercase()
                val value = attr.groupValues[2].ifEmpty {
                    attr.groupValues[3].ifEmpty { attr.groupValues[4] }
                }
                attrs[key] = value
            }
            val property = (attrs["property"] ?: attrs["name"] ?: "").trim().lowercase()
            val content = attrs["content"]?.trim()
            if (property.isNotEmpty() && !content.isNullOrEmpty()) {
                metaTags.putIfAbsent(property, content)
            }
        }

        if (looksLikePrivateOrDeleted(htmlBody, metaTags)) {
            throw FbSaverException(
                FbErrorType.PRIVATE_OR_DELETED,
                "Login wall or unavailable marker found",
            )
        }

        val ogTitle = cleanText(
            metaTags["og:title"] ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(htmlBody)?.groupValues?.getOrNull(1),
        )
        val ogDescription = cleanText(metaTags["og:description"])
        val title = if (!ogDescription.isNullOrEmpty()) ogDescription else ogTitle

        val ogImage = metaTags["og:image:secure_url"] ?: metaTags["og:image"]
        val ogVideo = metaTags["og:video:secure_url"]
            ?: metaTags["og:video:url"]
            ?: metaTags["og:video"]

        val hdVideoUrl = firstMatch(
            htmlBody,
            listOf(
                Regex("\"browser_native_hd_url\"\\s*:\\s*\"([^\"]+)\""),
                Regex("\"playable_url_quality_hd\"\\s*:\\s*\"([^\"]+)\""),
                Regex("\"hd_src_no_ratelimit\"\\s*:\\s*\"([^\"]+)\""),
                Regex("\"hd_src\"\\s*:\\s*\"([^\"]+)\""),
            ),
        )
        val sdVideoUrl = firstMatch(
            htmlBody,
            listOf(
                Regex("\"browser_native_sd_url\"\\s*:\\s*\"([^\"]+)\""),
                Regex("\"playable_url\"\\s*:\\s*\"([^\"]+)\""),
                Regex("\"sd_src_no_ratelimit\"\\s*:\\s*\"([^\"]+)\""),
                Regex("\"sd_src\"\\s*:\\s*\"([^\"]+)\""),
            ),
        ) ?: ogVideo?.takeIf { isLikelyMediaUrl(it) }

        val hasVideo = !hdVideoUrl.isNullOrEmpty() || !sdVideoUrl.isNullOrEmpty()
        if (hasVideo) {
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = if (hintedType == MediaType.REEL) MediaType.REEL else MediaType.VIDEO,
                title = title,
                thumbnailUrl = ogImage,
                hdVideoUrl = hdVideoUrl,
                sdVideoUrl = sdVideoUrl,
            )
        }

        val albumPhotos = extractAlbumPhotoUrls(htmlBody, ogImage)
        if (hintedType == MediaType.ALBUM && albumPhotos.isNotEmpty()) {
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = MediaType.ALBUM,
                title = title,
                thumbnailUrl = ogImage ?: albumPhotos.first(),
                photoUrls = albumPhotos,
            )
        }

        val bestPhoto = extractHighResPhotoUrl(htmlBody) ?: ogImage
        if (!bestPhoto.isNullOrEmpty() && isLikelyMediaUrl(bestPhoto)) {
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = if (albumPhotos.size > 1) MediaType.ALBUM else MediaType.PHOTO,
                title = title,
                thumbnailUrl = ogImage ?: bestPhoto,
                photoUrls = if (albumPhotos.size > 1) albumPhotos else listOf(bestPhoto),
            )
        }

        throw FbSaverException(
            FbErrorType.FORMAT_CHANGED,
            "No Open Graph or fallback media URLs found",
        )
    }

    private fun fetchHtml(urlString: String): Pair<String, String> {
        var currentUrl = URL(urlString)
        var redirects = 0
        while (redirects <= 8) {
            val connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 25_000
                defaultHeaders.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw FbSaverException(FbErrorType.NETWORK, "Redirect tanpa Location")
                    connection.disconnect()
                    currentUrl = URL(currentUrl, location)
                    redirects++
                    continue
                }
                when {
                    code == 404 || code == 410 ->
                        throw FbSaverException(FbErrorType.PRIVATE_OR_DELETED, "HTTP $code")
                    code == 401 || code == 403 ->
                        throw FbSaverException(FbErrorType.PRIVATE_OR_DELETED, "HTTP $code")
                    code == 400 ->
                        throw FbSaverException(FbErrorType.NETWORK, "HTTP 400")
                    code >= 500 ->
                        throw FbSaverException(FbErrorType.NETWORK, "HTTP $code")
                    code >= 400 ->
                        throw FbSaverException(FbErrorType.NETWORK, "HTTP $code")
                }
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val finalUrl = connection.url.toString()
                return body to finalUrl
            } catch (e: FbSaverException) {
                throw e
            } catch (e: IOException) {
                throw FbSaverException(FbErrorType.NETWORK, e.message)
            } finally {
                connection.disconnect()
            }
        }
        throw FbSaverException(FbErrorType.NETWORK, "Terlalu banyak redirect")
    }

    private fun probeFileSize(url: String): Long? {
        return try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = true
                connectTimeout = 6_000
                readTimeout = 6_000
                defaultHeaders.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            try {
                val header = connection.getHeaderField("Content-Length")
                header?.toLongOrNull()
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun looksLikePrivateOrDeleted(
        htmlBody: String,
        metaTags: Map<String, String>,
    ): Boolean {
        val hasAnyMedia = metaTags.containsKey("og:video") ||
            metaTags.containsKey("og:video:url") ||
            metaTags.containsKey("og:video:secure_url") ||
            metaTags.containsKey("og:image")
        val lower = htmlBody.lowercase()
        val pageTitle = (metaTags["og:title"] ?: "").lowercase()
        if (!hasAnyMedia) {
            if (lower.contains("content isn't available") ||
                lower.contains("this content isn&#039;t available") ||
                lower.contains("konten ini tidak tersedia") ||
                lower.contains("halaman tidak ditemukan") ||
                lower.contains("page not found") ||
                lower.contains("must log in to continue") ||
                lower.contains("masuk untuk melanjutkan") ||
                pageTitle.contains("log in") ||
                pageTitle.contains("masuk ke facebook")
            ) {
                return true
            }
        }
        return false
    }

    private fun firstMatch(source: String, patterns: List<Regex>): String? {
        for (pattern in patterns) {
            val match = pattern.find(source) ?: continue
            val raw = match.groupValues.getOrNull(1) ?: continue
            if (raw.isNotEmpty()) {
                val decoded = unescapeJsonUrl(raw)
                if (isLikelyMediaUrl(decoded)) return decoded
            }
        }
        return null
    }

    private fun extractHighResPhotoUrl(htmlBody: String): String? = firstMatch(
        htmlBody,
        listOf(
            Regex("\"viewer_image\"\\s*:\\s*\\{\"uri\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"full_view_image\"\\s*:\\s*\\{\"uri\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"currMedia\"\\s*:\\s*\\{[^}]*\"image\"\\s*:\\s*\\{\"uri\"\\s*:\\s*\"([^\"]+)\""),
        ),
    )

    private fun extractAlbumPhotoUrls(htmlBody: String, ogImage: String?): List<String> {
        val urls = linkedSetOf<String>()
        val patterns = listOf(
            Regex("\"viewer_image\"\\s*:\\s*\\{\"uri\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"photo_image\"\\s*:\\s*\\{\"uri\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"url\"\\s*:\\s*\"(https:\\\\/\\\\/scontent[^\"]+?\\.jpg[^\"]*)\"", RegexOption.IGNORE_CASE),
        )
        for (pattern in patterns) {
            for (match in pattern.findAll(htmlBody)) {
                val raw = match.groupValues.getOrNull(1) ?: continue
                val decoded = unescapeJsonUrl(raw)
                if (isLikelyMediaUrl(decoded) && decoded.contains("scontent")) {
                    urls.add(decoded)
                }
            }
        }
        if (urls.isEmpty() && !ogImage.isNullOrEmpty() && isLikelyMediaUrl(ogImage)) {
            urls.add(ogImage)
        }
        return urls.toList()
    }

    private fun unescapeJsonUrl(raw: String): String = raw
        .replace("\\/", "/")
        .replace("\\u0025", "%")
        .replace("\\u0026", "&")
        .replace("\\u003C", "<")
        .replace("\\u003E", ">")
        .replace("\\u002F", "/")
        .replace("&amp;", "&")

    private fun cleanText(input: String?): String? {
        if (input == null) return null
        val trimmed = input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
        return trimmed.ifEmpty { null }
    }

    private fun isLikelyMediaUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    data class DownloadProgress(
        val progress: Float,
        val receivedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Double,
        val currentIndex: Int,
        val totalItems: Int,
    )

    suspend fun downloadAndSave(
        media: FbMediaInfo,
        quality: VideoQuality,
        onProgress: (DownloadProgress) -> Unit,
    ): List<DownloadHistoryItem> = withContext(Dispatchers.IO) {
        val docsDir = context.filesDir
        val savedDir = File(docsDir, "fb_saver_media").apply { mkdirs() }
        val thumbDir = File(docsDir, "fb_saver_thumbs").apply { mkdirs() }
        val timestamp = System.currentTimeMillis()
        val results = mutableListOf<DownloadHistoryItem>()

        if (media.mediaType.isVideoLike) {
            val url = media.videoUrlForQuality(quality)
                ?: throw FbSaverException(FbErrorType.FORMAT_CHANGED, "No video URL")
            val qualitySuffix = if (quality == VideoQuality.HD && media.hasHd) "hd" else "sd"
            val fileName = "FB_${media.mediaType.name.lowercase()}_${timestamp}_$qualitySuffix.mp4"
            val localFile = File(savedDir, fileName)
            val size = downloadSingleFile(
                url = url,
                destination = localFile,
                currentIndex = 1,
                totalItems = 1,
                onProgress = onProgress,
            )
            GallerySaver.saveFile(
                context = context,
                sourceFile = localFile,
                displayName = fileName,
                mimeType = "video/mp4",
                isVideo = true,
                relativeDir = GallerySaver.relativeDirFor(isVideo = true, isFb = true),
            )
            val localThumb = cacheThumbnail(
                media.thumbnailUrl,
                File(thumbDir, "thumb_$timestamp.jpg"),
            )
            results.add(
                DownloadHistoryItem(
                    id = timestamp.toString(),
                    fileName = fileName,
                    filePath = localFile.absolutePath,
                    mediaType = media.mediaType,
                    downloadedAt = System.currentTimeMillis(),
                    thumbnailPath = localThumb?.absolutePath,
                    thumbnailUrl = media.thumbnailUrl,
                    fileSizeBytes = size,
                    sourceUrl = media.sourceUrl,
                ),
            )
        } else {
            val urls = media.photoUrls.ifEmpty {
                listOfNotNull(media.thumbnailUrl)
            }
            if (urls.isEmpty()) {
                throw FbSaverException(FbErrorType.FORMAT_CHANGED, "No photo URL")
            }
            urls.forEachIndexed { index, url ->
                val ext = inferImageExtension(url)
                val indexLabel = if (urls.size > 1) "_${index + 1}" else ""
                val fileName = "FB_photo_${timestamp}$indexLabel$ext"
                val localFile = File(savedDir, fileName)
                val size = downloadSingleFile(
                    url = url,
                    destination = localFile,
                    currentIndex = index + 1,
                    totalItems = urls.size,
                    onProgress = onProgress,
                )
                GallerySaver.saveFile(
                    context = context,
                    sourceFile = localFile,
                    displayName = fileName,
                    mimeType = mimeTypeForImage(ext),
                    isVideo = false,
                    relativeDir = GallerySaver.relativeDirFor(isVideo = false, isFb = true),
                )
                results.add(
                    DownloadHistoryItem(
                        id = "${timestamp}_$index",
                        fileName = fileName,
                        filePath = localFile.absolutePath,
                        mediaType = MediaType.PHOTO,
                        downloadedAt = System.currentTimeMillis(),
                        thumbnailPath = localFile.absolutePath,
                        thumbnailUrl = url,
                        fileSizeBytes = size,
                        sourceUrl = media.sourceUrl,
                    ),
                )
            }
        }
        results
    }

    private suspend fun downloadSingleFile(
        url: String,
        destination: File,
        currentIndex: Int,
        totalItems: Int,
        onProgress: (DownloadProgress) -> Unit,
    ): Long {
        val mobileUserAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        var currentUrl = URL(url)
        var redirects = 0
        val connection: HttpURLConnection
        while (true) {
            val candidate = (currentUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 300_000
                setRequestProperty("User-Agent", mobileUserAgent)
            }
            val code = try {
                candidate.responseCode
            } catch (e: IOException) {
                candidate.disconnect()
                throw FbSaverException(FbErrorType.NETWORK, e.message)
            }
            if (code in 300..399) {
                val location = candidate.getHeaderField("Location")
                candidate.disconnect()
                if (location == null || redirects >= 8) {
                    throw FbSaverException(FbErrorType.NETWORK, "Redirect gagal")
                }
                currentUrl = URL(currentUrl, location)
                redirects++
                continue
            }
            if (code >= 400) {
                candidate.disconnect()
                throw FbSaverException(FbErrorType.NETWORK, "HTTP $code")
            }
            connection = candidate
            break
        }

        val stopwatchStart = System.currentTimeMillis()
        var lastReceived = 0L
        var lastElapsedMs = 0L
        var smoothedSpeed = 0.0
        val totalBytes = connection.contentLengthLong.takeIf { it > 0 } ?: 0L

        try {
            connection.inputStream.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var received = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        received += read

                        val elapsedMs = System.currentTimeMillis() - stopwatchStart
                        val deltaMs = elapsedMs - lastElapsedMs
                        if (deltaMs >= 200 || (totalBytes > 0 && received >= totalBytes)) {
                            val deltaBytes = received - lastReceived
                            if (deltaMs > 0 && deltaBytes >= 0) {
                                val instantSpeed = deltaBytes * 1000.0 / deltaMs
                                smoothedSpeed = if (smoothedSpeed == 0.0) {
                                    instantSpeed
                                } else {
                                    smoothedSpeed * 0.65 + instantSpeed * 0.35
                                }
                            }
                            lastReceived = received
                            lastElapsedMs = elapsedMs
                        }
                        val fileProgress = if (totalBytes > 0) {
                            (received.toDouble() / totalBytes).coerceIn(0.0, 1.0)
                        } else {
                            0.0
                        }
                        val overall = if (totalItems > 1) {
                            (((currentIndex - 1) + fileProgress) / totalItems).coerceIn(0.0, 1.0)
                        } else {
                            fileProgress
                        }
                        onProgress(
                            DownloadProgress(
                                progress = overall.toFloat(),
                                receivedBytes = received,
                                totalBytes = totalBytes,
                                speedBytesPerSec = smoothedSpeed,
                                currentIndex = currentIndex,
                                totalItems = totalItems,
                            ),
                        )
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            runCatching { destination.delete() }
            throw e
        } catch (e: IOException) {
            runCatching { destination.delete() }
            throw FbSaverException(FbErrorType.NETWORK, e.message)
        } finally {
            connection.disconnect()
        }
        if (!destination.exists()) {
            throw FbSaverException(FbErrorType.STORAGE_SAVE, "File missing after download")
        }
        return destination.length()
    }

    private fun cacheThumbnail(url: String?, destination: File): File? {
        if (url.isNullOrEmpty()) return null
        return try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
            }
            try {
                if (connection.responseCode in 200..299) {
                    connection.inputStream.use { input ->
                        destination.outputStream().use { out -> input.copyTo(out) }
                    }
                    destination.takeIf { it.exists() && it.length() > 0 }
                } else {
                    null
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun inferImageExtension(url: String): String {
        val path = runCatching { Uri.parse(url).path?.lowercase().orEmpty() }.getOrDefault("")
        return when {
            path.endsWith(".png") -> ".png"
            path.endsWith(".webp") -> ".webp"
            else -> ".jpg"
        }
    }

    private fun mimeTypeForImage(ext: String): String = when (ext) {
        ".png" -> "image/png"
        ".webp" -> "image/webp"
        else -> "image/jpeg"
    }

    fun loadHistory(): List<DownloadHistoryItem> {
        val raw = prefs.getString(HISTORY_KEY, null)
        if (raw.isNullOrEmpty()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(DownloadHistoryItem.fromJson(obj))
                }
            }.sortedByDescending { it.downloadedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistory(items: List<DownloadHistoryItem>) {
        val array = JSONArray()
        items.forEach { array.put(it.toJson()) }
        prefs.edit().putString(HISTORY_KEY, array.toString()).apply()
    }

    companion object {
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        val defaultHeaders = mapOf(
            "User-Agent" to DESKTOP_USER_AGENT,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Cache-Control" to "no-cache",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none",
            "Sec-Fetch-User" to "?1",
        )

        private const val HISTORY_KEY = "fb_saver_download_history_v1"
    }
}
