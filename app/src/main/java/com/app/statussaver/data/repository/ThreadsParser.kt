package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.SupportedPlatform

object ThreadsParser {
    fun parseHtml(
        htmlBody: String,
        sourceUrl: String,
        shortcode: String,
        hintedType: MediaType = MediaType.UNKNOWN,
    ): FbMediaInfo {
        if (htmlBody.isBlank()) {
            throw PlatformErrors.privateOrDeleted(SupportedPlatform.THREADS, "Empty HTML")
        }
        val roots = PlatformNet.extractEmbeddedJsonRoots(htmlBody)
        val node = EmbeddedMediaParser.findMediaNode(roots, shortcode)
        if (node != null) {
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
}
