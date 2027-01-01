package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.PlatformUrlUtils
import com.app.statussaver.utils.SupportedPlatform

/**
 * Alur ekstraksi Threads yang bisa diuji offline lewat fetcher injeksi.
 * 1. Fetch link (termasuk /share/<kode>) -> PlatformNet sudah mengikuti redirect dgn desktop headers.
 * 2. Parsing JSON tertanam dari halaman kanonis.
 * 3. Bila halaman utama hanya JS shell tanpa media, coba SATU kali halaman /embed.
 */
object ThreadsExtractor {
    fun extract(
        rawUrl: String,
        fetch: (String) -> PlatformNet.FetchResult,
        probeSize: (String?) -> Long? = { null },
    ): FbMediaInfo {
        val link = PlatformUrlUtils.parse(rawUrl)
        val first = fetch(link.url)
        if (first.finalUrl.lowercase().contains("error=invalid_post")) {
            throw PlatformErrors.privateOrDeleted(
                SupportedPlatform.THREADS,
                "Redirected to invalid post: ${first.finalUrl}",
            )
        }

        val direct = ThreadsParser.findMediaInfo(
            htmlBody = first.body,
            sourceUrl = first.finalUrl,
            shortcode = link.id,
            hintedType = link.mediaHint,
        )
        if (direct != null) return withSize(direct, probeSize)

        val canonicalUrl = when {
            PlatformUrlUtils.isThreadsCanonicalPostUrl(first.finalUrl) -> first.finalUrl
            PlatformUrlUtils.isThreadsCanonicalPostUrl(link.url) -> link.url
            // /share/<kode> yang tetap berupa JS shell (tanpa redirect kanonis):
            // bentuk kanonis pendek /t/<kode> dapat dipakai untuk halaman /embed.
            else -> "https://www.threads.net/t/${link.id}"
        }
        val embedUrl = canonicalUrl?.let { PlatformUrlUtils.threadsEmbedUrl(it) }
        if (embedUrl != null) {
            val embedResult = fetch(embedUrl)
            if (embedResult.finalUrl.lowercase().contains("error=invalid_post")) {
                throw PlatformErrors.privateOrDeleted(
                    SupportedPlatform.THREADS,
                    "Embed redirected to invalid post: ${embedResult.finalUrl}",
                )
            }
            val embedInfo = ThreadsParser.findMediaInfo(
                htmlBody = embedResult.body,
                sourceUrl = canonicalUrl,
                shortcode = link.id,
                hintedType = link.mediaHint,
            )
            if (embedInfo != null) return withSize(embedInfo, probeSize)
            return withSize(
                ThreadsParser.parseHtml(
                    htmlBody = embedResult.body,
                    sourceUrl = embedResult.finalUrl,
                    shortcode = link.id,
                    hintedType = link.mediaHint,
                ),
                probeSize,
            )
        }

        return withSize(
            ThreadsParser.parseHtml(
                htmlBody = first.body,
                sourceUrl = first.finalUrl,
                shortcode = link.id,
                hintedType = link.mediaHint,
            ),
            probeSize,
        )
    }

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
