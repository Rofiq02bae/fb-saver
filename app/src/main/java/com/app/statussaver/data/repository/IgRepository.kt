package com.app.statussaver.data.repository

import android.content.Context
import com.app.statussaver.data.model.DownloadHistoryItem
import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.SupportedPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class IgRepository(private val context: Context) {
    private val downloadService = DownloadService(context)

    suspend fun extractMedia(rawUrl: String): FbMediaInfo = withContext(Dispatchers.IO) {
        IgExtractor.extract(
            rawUrl = rawUrl,
            fetch = { url -> PlatformNet.fetchHtml(url, SupportedPlatform.INSTAGRAM) },
            probeSize = { url -> PlatformNet.probeFileSize(url) },
        )
    }

    suspend fun downloadAndSave(
        media: FbMediaInfo,
        quality: VideoQuality,
        onProgress: (DownloadService.DownloadProgress) -> Unit,
    ): List<DownloadHistoryItem> = downloadService.downloadAndSave(
        media = media,
        quality = quality,
        options = DownloadService.Options(filePrefix = "IG"),
        onProgress = onProgress,
    )
}
