package com.app.statussaver.data.repository

import android.content.Context
import com.app.statussaver.data.model.DownloadHistoryItem
import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.PlatformUrlUtils
import com.app.statussaver.utils.SupportedPlatform
import com.app.statussaver.x.XSyndicationParser
import com.app.statussaver.x.XSyndicationToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class XRepository(private val context: Context) {
    private val downloadService = DownloadService(context)

    suspend fun extractMedia(rawUrl: String): FbMediaInfo = withContext(Dispatchers.IO) {
        val link = PlatformUrlUtils.parse(rawUrl)
        val endpoint = XSyndicationToken.buildEndpointUrl(link.id)
        val result = try {
            PlatformNet.fetchHtml(endpoint, SupportedPlatform.X)
        } catch (e: FbSaverException) {
            if (e.type == FbErrorType.PRIVATE_OR_DELETED) {
                throw PlatformErrors.xUnavailable("Syndication HTTP unavailable: ${e.debugDetail}")
            }
            throw e
        }
        val info = XSyndicationParser.toMediaInfo(result.body, link.url)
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
        options = DownloadService.Options(filePrefix = "X"),
        onProgress = onProgress,
    )
}
