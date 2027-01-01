package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.PlatformUrlUtils
import com.app.statussaver.utils.SupportedPlatform
import java.net.URI

/**
 * Alur ekstraksi Instagram yang bisa diuji offline lewat fetcher injeksi.
 * Bila halaman utama mengarah ke login wall, coba SATU fallback /embed/captioned/.
 * Bila keduanya gagal, lempar pesan login wall jujur (PRIVATE_OR_DELETED) tanpa retry.
 */
object IgExtractor {
    fun extract(
        rawUrl: String,
        fetch: (String) -> PlatformNet.FetchResult,
        probeSize: (String?) -> Long? = { null },
    ): FbMediaInfo {
        val link = PlatformUrlUtils.parse(rawUrl)
        val main = fetch(link.url)
        val mainPath = pathOf(main.finalUrl)
        val mainIsLoginWall = isLoginPath(mainPath) ||
            !PlatformUrlUtils.isInstagramPostUrl(main.finalUrl)
        if (!mainIsLoginWall) {
            try {
                val info = IgParser.parseHtml(
                    htmlBody = main.body,
                    sourceUrl = main.finalUrl,
                    shortcode = link.id,
                    hintedType = link.mediaHint,
                )
                return withSize(info, probeSize)
            } catch (e: FbSaverException) {
                // Hanya login wall / post tidak tersedia yang memicu fallback embed;
                // FORMAT_CHANGED tetap dilempar apa adanya.
                if (e.type != FbErrorType.PRIVATE_OR_DELETED) throw e
            }
        }

        val embedUrl = PlatformUrlUtils.instagramEmbedUrl(link)
        val embed = try {
            fetch(embedUrl)
        } catch (e: FbSaverException) {
            if (e.type == FbErrorType.PRIVATE_OR_DELETED) {
                throw PlatformErrors.privateOrDeleted(
                    SupportedPlatform.INSTAGRAM,
                    "Embed fallback unavailable: ${e.debugDetail}",
                )
            }
            throw e
        }
        if (isLoginPath(pathOf(embed.finalUrl))) {
            throw PlatformErrors.privateOrDeleted(
                SupportedPlatform.INSTAGRAM,
                "Embed fallback redirected to login: ${embed.finalUrl}",
            )
        }
        return try {
            val info = IgParser.parseEmbedHtml(
                htmlBody = embed.body,
                sourceUrl = link.url,
                shortcode = link.id,
                hintedType = link.mediaHint,
            )
            withSize(info, probeSize)
        } catch (e: FbSaverException) {
            if (e.type == FbErrorType.PRIVATE_OR_DELETED) {
                throw PlatformErrors.privateOrDeleted(
                    SupportedPlatform.INSTAGRAM,
                    "Main page and embed fallback hit login wall: ${e.debugDetail}",
                )
            }
            throw e
        }
    }

    private fun isLoginPath(path: String): Boolean {
        val lower = path.lowercase()
        return lower.contains("/accounts/login") ||
            lower.contains("/challenge") ||
            lower.contains("/login") ||
            lower.contains("/checkpoint") ||
            lower.contains("/signup")
    }

    private fun pathOf(url: String): String =
        runCatching { URI(url).path.orEmpty() }.getOrDefault("")

    private fun withSize(
        info: FbMediaInfo,
        probeSize: (String?) -> Long?,
    ): FbMediaInfo {
        val primaryUrl = if (info.mediaType.isVideoLike) {
            info.videoUrlForQuality(VideoQuality.HD) ?: info.thumbnailUrl
        } else {
            info.photoUrls.firstOrNull() ?: info.thumbnailUrl
        }
        val size = probeSize(primaryUrl)
        return if (size != null) info.copy(fileSizeBytes = size) else info
    }
}
