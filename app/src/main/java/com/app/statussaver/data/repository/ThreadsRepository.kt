package com.app.statussaver.data.repository

import android.content.Context
import com.app.statussaver.data.model.DownloadHistoryItem
import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.PlatformUrlUtils
import com.app.statussaver.utils.SupportedPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ThreadsRepository(private val context: Context) {
    private val downloadService = DownloadService(context)

    suspend fun extractMedia(rawUrl: String): FbMediaInfo = withContext(Dispatchers.IO) {
        val link = PlatformUrlUtils.parse(rawUrl)
        val result = PlatformNet.fetchHtml(link.url, SupportedPlatform.THREADS)
        if (result.finalUrl.lowercase().contains("error=invalid_post") ||
            !PlatformUrlUtils.isThreadsPostUrl(result.finalUrl)
        ) {
            throw PlatformErrors.privateOrDeleted(
                SupportedPlatform.THREADS,
                "Redirected or unavailable post: ${result.finalUrl}",
            )
        }
        val info = ThreadsParser.parseHtml(
            htmlBody = result.body,
            sourceUrl = result.finalUrl,
            shortcode = link.id,
            hintedType = link.mediaHint,
        )
        val primaryUrl = if (info.mediaType.isVideoLike) {
            info.videoUrlForQuality(VideoQuality.HD) ?: info.thumbnailUrl
        } else {
            info.photoUrls.firstOrNull() ?: info.thumbnailUrl
        }
        val size = PlatformNet.probeFileSize(primaryUrl)
        if (size != null) info.copy(fileSizeBytes = size) else info
    }

    suspend fun downloadAndSave(
        media: FbMediaInfo,
        quality: VideoQuality,
        onProgress: (DownloadService.DownloadProgress) -> Unit,
    ): List<DownloadHistoryItem> = downloadService.downloadAndSave(
        media = media,
        quality = quality,
        options = DownloadService.Options(filePrefix = "Threads"),
        onProgress = onProgress,
    )
}
