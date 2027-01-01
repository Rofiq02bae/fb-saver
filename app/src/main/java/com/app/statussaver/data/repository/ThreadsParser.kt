package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.SupportedPlatform

object ThreadsParser {
    /**
     * Mencari media dari JSON tertanam (halaman post maupun halaman /embed).
     * Mengembalikan null bila tidak ada node media untuk shortcode ini.
     * Melempar error khusus bila ada pembatasan audiens atau akun privat.
     */
    fun findMediaInfo(
        htmlBody: String,
        sourceUrl: String,
        shortcode: String,
        hintedType: MediaType = MediaType.UNKNOWN,
    ): FbMediaInfo? {
        if (htmlBody.isBlank()) return null
        if (isAudienceRestricted(htmlBody)) {
            throw PlatformErrors.audienceRestricted(
                "Threads audience restriction marker found for $shortcode",
            )
        }
        val roots = PlatformNet.extractEmbeddedJsonRoots(htmlBody)
        val node = EmbeddedMediaParser.findMediaNode(roots, shortcode) ?: return null
        val info = EmbeddedMediaParser.buildFromNode(
            node = node,
            sourceUrl = sourceUrl,
            hintedType = hintedType,
            platform = SupportedPlatform.THREADS,
        )
        if (info != null) return info
        throw PlatformErrors.formatChanged(
            SupportedPlatform.THREADS,
            "Media node found but no media URLs",
        )
    }

    fun parseHtml(
        htmlBody: String,
        sourceUrl: String,
        shortcode: String,
        hintedType: MediaType = MediaType.UNKNOWN,
    ): FbMediaInfo {
        if (htmlBody.isBlank()) {
            throw PlatformErrors.privateOrDeleted(SupportedPlatform.THREADS, "Empty HTML")
        }
        findMediaInfo(htmlBody, sourceUrl, shortcode, hintedType)?.let { return it }

        val lower = htmlBody.lowercase()
        if (sourceUrl.lowercase().contains("error=invalid_post") ||
            PlatformNet.looksLikeLoginWall(lower) ||
            htmlBody.trim().length < 2000
        ) {
            throw PlatformErrors.privateOrDeleted(
                SupportedPlatform.THREADS,
                "No media node; login wall, private, or deleted post",
            )
        }
        throw PlatformErrors.formatChanged(
            SupportedPlatform.THREADS,
            "No embedded media node for shortcode $shortcode",
        )
    }

    fun isAudienceRestricted(htmlBody: String): Boolean {
        val normalized = htmlBody.lowercase()
            .replace('\u2019', '\'')
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&rsquo;", "'")
        return normalized.contains("this content isn't available to everyone") ||
            normalized.contains("this content is not available to everyone")
    }
}
