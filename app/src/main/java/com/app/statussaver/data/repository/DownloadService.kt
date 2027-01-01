package com.app.statussaver.data.repository

import android.content.Context
import com.app.statussaver.data.model.DownloadHistoryItem
import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbMediaItem
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.utils.GallerySaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * Layanan download bersama untuk Threads/Instagram/X.
 * Menangani progres, cancel, album/carousel campuran, penyimpanan MediaStore, dan riwayat.
 */
class DownloadService(private val context: Context) {
    data class DownloadProgress(
        val progress: Float,
        val receivedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Double,
        val currentIndex: Int,
        val totalItems: Int,
    )

    data class Options(val filePrefix: String)

    suspend fun downloadAndSave(
        media: FbMediaInfo,
        quality: VideoQuality,
        options: Options,
        onProgress: (DownloadProgress) -> Unit,
    ): List<DownloadHistoryItem> = withContext(Dispatchers.IO) {
        val savedDir = File(context.filesDir, "fb_saver_media").apply { mkdirs() }
        val thumbDir = File(context.filesDir, "fb_saver_thumbs").apply { mkdirs() }
        val timestamp = System.currentTimeMillis()
        val results = mutableListOf<DownloadHistoryItem>()

        if (media.albumItems.isNotEmpty()) {
            val items = media.albumItems
            val total = items.size
            items.forEachIndexed { index, item ->
                downloadAlbumItem(
                    item = item,
                    index = index,
                    total = total,
                    quality = quality,
                    prefix = options.filePrefix,
                    timestamp = timestamp,
                    savedDir = savedDir,
                    thumbDir = thumbDir,
                    sourceUrl = media.sourceUrl,
                    onProgress = onProgress,
                )?.let { results.add(it) }
            }
            return@withContext results
        }

        if (media.mediaType.isVideoLike) {
            val url = media.videoUrlForQuality(quality)
                ?: throw FbSaverException(FbErrorType.FORMAT_CHANGED, "No video URL")
            val qualitySuffix = if (quality == VideoQuality.HD && media.hasHd) "hd" else "sd"
            val fileName = "${options.filePrefix}_${media.mediaType.name.lowercase()}_${timestamp}_$qualitySuffix.mp4"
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
                relativeDir = GallerySaver.relativeDirFor(isVideo = true, isFb = false),
            )
            val localThumb = cacheThumbnail(
                media.thumbnailUrl,
                File(thumbDir, "thumb_${timestamp}.jpg"),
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
            return@withContext results
        }

        val urls = media.photoUrls.ifEmpty { listOfNotNull(media.thumbnailUrl) }
        if (urls.isEmpty()) {
            throw FbSaverException(FbErrorType.FORMAT_CHANGED, "No photo URL")
        }
        urls.forEachIndexed { index, url ->
            val ext = inferImageExtension(url)
            val indexLabel = if (urls.size > 1) "_${index + 1}" else ""
            val fileName = "${options.filePrefix}_photo_${timestamp}$indexLabel$ext"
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
                relativeDir = GallerySaver.relativeDirFor(isVideo = false, isFb = false),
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
        results
    }

    private suspend fun downloadAlbumItem(
        item: FbMediaItem,
        index: Int,
        total: Int,
        quality: VideoQuality,
        prefix: String,
        timestamp: Long,
        savedDir: File,
        thumbDir: File,
        sourceUrl: String,
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadHistoryItem? {
        val indexLabel = if (total > 1) "_${index + 1}" else ""
        if (item.isVideoLike) {
            val url = item.videoUrlForQuality(quality) ?: return null
            val qualitySuffix = if (quality == VideoQuality.HD && !item.hdVideoUrl.isNullOrEmpty()) "hd" else "sd"
            val fileName = "${prefix}_video_${timestamp}${indexLabel}_$qualitySuffix.mp4"
            val localFile = File(savedDir, fileName)
            val size = downloadSingleFile(
                url = url,
                destination = localFile,
                currentIndex = index + 1,
                totalItems = total,
                onProgress = onProgress,
            )
            GallerySaver.saveFile(
                context = context,
                sourceFile = localFile,
                displayName = fileName,
                mimeType = "video/mp4",
                isVideo = true,
                relativeDir = GallerySaver.relativeDirFor(isVideo = true, isFb = false),
            )
            val localThumb = cacheThumbnail(
                item.thumbnailUrl,
                File(thumbDir, "thumb_${timestamp}_$index.jpg"),
            )
            return DownloadHistoryItem(
                id = "${timestamp}_$index",
                fileName = fileName,
                filePath = localFile.absolutePath,
                mediaType = MediaType.VIDEO,
                downloadedAt = System.currentTimeMillis(),
                thumbnailPath = localThumb?.absolutePath,
                thumbnailUrl = item.thumbnailUrl,
                fileSizeBytes = size,
                sourceUrl = sourceUrl,
            )
        }

        val ext = inferImageExtension(item.url)
        val fileName = "${prefix}_photo_${timestamp}${indexLabel}$ext"
        val localFile = File(savedDir, fileName)
        val size = downloadSingleFile(
            url = item.url,
            destination = localFile,
            currentIndex = index + 1,
            totalItems = total,
            onProgress = onProgress,
        )
        GallerySaver.saveFile(
            context = context,
            sourceFile = localFile,
            displayName = fileName,
            mimeType = mimeTypeForImage(ext),
            isVideo = false,
            relativeDir = GallerySaver.relativeDirFor(isVideo = false, isFb = false),
        )
        return DownloadHistoryItem(
            id = "${timestamp}_$index",
            fileName = fileName,
            filePath = localFile.absolutePath,
            mediaType = MediaType.PHOTO,
            downloadedAt = System.currentTimeMillis(),
            thumbnailPath = localFile.absolutePath,
            thumbnailUrl = item.url,
            fileSizeBytes = size,
            sourceUrl = sourceUrl,
        )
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
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36",
                )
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
        val path = runCatching { URI(url).path?.lowercase().orEmpty() }.getOrDefault("")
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
}
