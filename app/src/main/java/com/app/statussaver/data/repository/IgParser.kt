package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.SupportedPlatform
import com.app.statussaver.utils.bool
import com.app.statussaver.utils.obj

object IgParser {
    private val videoUrlRegex = Regex(""""video_url"\s*:\s*"((?:\\.|[^"\\])*)"""")
    private val imgTagRegex = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val htmlAttrRegex = Regex(
        """([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
    )

    fun parseHtml(
        htmlBody: String,
        sourceUrl: String,
        shortcode: String,
        hintedType: MediaType = MediaType.UNKNOWN,
    ): FbMediaInfo {
        if (htmlBody.isBlank()) {
            throw PlatformErrors.privateOrDeleted(SupportedPlatform.INSTAGRAM, "Empty HTML")
        }
        val roots = PlatformNet.extractEmbeddedJsonRoots(htmlBody)
        val node = EmbeddedMediaParser.findMediaNode(roots, shortcode)
        if (node != null) {
            val info = EmbeddedMediaParser.buildFromNode(
                node = node,
                sourceUrl = sourceUrl,
                hintedType = hintedType,
                platform = SupportedPlatform.INSTAGRAM,
            )
            if (info != null) return info
            throw PlatformErrors.formatChanged(
                SupportedPlatform.INSTAGRAM,
                "Instagram media node found but no media URLs",
            )
        }

        // Fallback OG meta hanya dipakai kalau og:url benar-benar menunjuk post shortcode ini.
        val meta = PlatformNet.parseMetaTags(htmlBody)
        val ogUrl = meta["og:url"].orEmpty()
        val ogMatchesPost = listOf("/p/", "/reel/", "/reels/", "/tv/").any { prefix ->
            ogUrl.contains(prefix + shortcode, ignoreCase = true)
        }
        if (ogMatchesPost) {
            val title = PlatformNet.cleanText(meta["og:description"] ?: meta["og:title"])
            val thumbnail = meta["og:image:secure_url"] ?: meta["og:image"]
            val ogVideo = meta["og:video:secure_url"] ?: meta["og:video:url"] ?: meta["og:video"]
            if (!ogVideo.isNullOrBlank() && isHttpUrl(ogVideo)) {
                val isReel = hintedType == MediaType.REEL ||
                    sourceUrl.contains("/reel/", ignoreCase = true) ||
                    sourceUrl.contains("/reels/", ignoreCase = true)
                return FbMediaInfo(
                    sourceUrl = sourceUrl,
                    mediaType = if (isReel) MediaType.REEL else MediaType.VIDEO,
                    title = title,
                    thumbnailUrl = thumbnail,
                    hdVideoUrl = PlatformNet.unescapeJsonUrl(ogVideo),
                )
            }
            if (!thumbnail.isNullOrBlank() && isHttpUrl(thumbnail)) {
                val cleanImage = PlatformNet.unescapeJsonUrl(thumbnail)
                return FbMediaInfo(
                    sourceUrl = sourceUrl,
                    mediaType = MediaType.PHOTO,
                    title = title,
                    thumbnailUrl = cleanImage,
                    photoUrls = listOf(cleanImage),
                )
            }
        }

        // Halaman login / HTML kosong / redirect profil tanpa media => PRIVATE_OR_DELETED (tanpa retry).
        val lower = htmlBody.lowercase()
        val hasMediaMarkers = lower.contains("\"video_versions\"") ||
            lower.contains("\"image_versions2\"") ||
            lower.contains("\"carousel_media\"") ||
            lower.contains("\"display_url\"")
        if (hasMediaMarkers) {
            throw PlatformErrors.formatChanged(
                SupportedPlatform.INSTAGRAM,
                "Instagram page has media markers but no matching shortcode node",
            )
        }
        throw PlatformErrors.privateOrDeleted(
            SupportedPlatform.INSTAGRAM,
            "Login wall, empty page, or unavailable post (no embedded media)",
        )
    }

    /**
     * Parser halaman embed captioned Instagram (fallback saat halaman utama kena login wall).
     * Sumber utama: field `video_url` (JSON escape) lalu fallback gambar `EmbeddedMediaImage`.
     */
    fun parseEmbedHtml(
        htmlBody: String,
        sourceUrl: String,
        shortcode: String,
        hintedType: MediaType = MediaType.UNKNOWN,
    ): FbMediaInfo {
        if (htmlBody.isBlank()) {
            throw PlatformErrors.privateOrDeleted(
                SupportedPlatform.INSTAGRAM,
                "Empty embed HTML for $shortcode",
            )
        }
        val meta = PlatformNet.parseMetaTags(htmlBody)
        val title = PlatformNet.cleanText(
            meta["og:description"]
                ?: meta["og:title"]
                ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(htmlBody)?.groupValues?.getOrNull(1),
        )
        val poster = extractEmbeddedMediaImage(htmlBody)
        val videoUrl = extractVideoUrl(htmlBody)
        if (videoUrl != null) {
            val isReel = hintedType == MediaType.REEL ||
                sourceUrl.contains("/reel/", ignoreCase = true) ||
                sourceUrl.contains("/reels/", ignoreCase = true)
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = if (isReel) MediaType.REEL else MediaType.VIDEO,
                title = title,
                thumbnailUrl = poster,
                hdVideoUrl = videoUrl,
            )
        }
        if (poster != null) {
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = MediaType.PHOTO,
                title = title,
                thumbnailUrl = poster,
                photoUrls = listOf(poster),
            )
        }
        throw PlatformErrors.privateOrDeleted(
            SupportedPlatform.INSTAGRAM,
            "Embed captioned page has no media (login wall/private) for $shortcode",
        )
    }

    private fun extractVideoUrl(htmlBody: String): String? {
        for (match in videoUrlRegex.findAll(htmlBody)) {
            val decoded = PlatformNet.decodeJsonString(match.groupValues[1])
            if (isHttpUrl(decoded)) return decoded
        }
        return null
    }

    private fun extractEmbeddedMediaImage(htmlBody: String): String? {
        for (tagMatch in imgTagRegex.findAll(htmlBody)) {
            val tag = tagMatch.value
            val attrs = mutableMapOf<String, String>()
            for (attr in htmlAttrRegex.findAll(tag)) {
                val key = attr.groupValues[1].lowercase()
                val value = attr.groupValues[2].ifEmpty {
                    attr.groupValues[3].ifEmpty { attr.groupValues[4] }
                }
                attrs[key] = value
            }
            val classAttr = attrs["class"].orEmpty()
            val hasMarker = classAttr.split(Regex("""\s+""")).any {
                it.equals("EmbeddedMediaImage", ignoreCase = true)
            }
            if (!hasMarker) continue
            val rawSrc = attrs["src"] ?: continue
            val decoded = PlatformNet.cleanText(PlatformNet.decodeJsonString(rawSrc))
            if (decoded != null && isHttpUrl(decoded)) return decoded
        }
        return null
    }

    private fun isHttpUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}
