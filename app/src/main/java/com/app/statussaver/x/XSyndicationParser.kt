package com.app.statussaver.x

import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbMediaItem
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.utils.Json
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.SupportedPlatform
import com.app.statussaver.utils.arr
import com.app.statussaver.utils.asJsonArray
import com.app.statussaver.utils.asJsonObject
import com.app.statussaver.utils.num
import com.app.statussaver.utils.obj
import com.app.statussaver.utils.str
import java.net.URI

data class XVideoVariant(
    val url: String,
    val bitrate: Long,
    val contentType: String,
)

sealed interface XSyndicationResult {
    data class VideoFound(
        val bestVariant: XVideoVariant,
        val fromQuotedTweet: Boolean,
        val mp4Variants: List<XVideoVariant> = listOf(bestVariant),
        val thumbnailUrl: String? = null,
        val text: String? = null,
    ) : XSyndicationResult

    data object Tombstone : XSyndicationResult
    data object NotFound : XSyndicationResult
    data object NoVideoMedia : XSyndicationResult
}

/**
 * Parser respons endpoint syndication X (cdn.syndication.twimg.com/tweet-result).
 * Memakai parser JSON ringan repo agar bisa diuji di JVM tanpa dependensi baru.
 */
object XSyndicationParser {
    private data class ExtractedMedia(
        val videoVariants: List<XVideoVariant>,
        val photoUrls: List<String>,
        val thumbnailUrl: String?,
    ) {
        val hasAny: Boolean get() = videoVariants.isNotEmpty() || photoUrls.isNotEmpty()
    }

    fun parse(rawJson: String): XSyndicationResult {
        val root = parseObjectOrNull(rawJson) ?: return XSyndicationResult.NotFound
        if (root.isEmpty()) return XSyndicationResult.NotFound
        if (root.str("__typename") == "TweetTombstone") return XSyndicationResult.Tombstone

        val text = root.str("text")?.let { PlatformNet.cleanText(it) }
        val main = extractMedia(root)
        if (main != null && main.videoVariants.isNotEmpty()) {
            return XSyndicationResult.VideoFound(
                bestVariant = main.videoVariants.first(),
                fromQuotedTweet = false,
                mp4Variants = main.videoVariants,
                thumbnailUrl = main.thumbnailUrl,
                text = text,
            )
        }

        val quoted = root.obj("quoted_tweet")
        if (quoted != null) {
            val quotedMedia = extractMedia(quoted)
            if (quotedMedia != null && quotedMedia.videoVariants.isNotEmpty()) {
                return XSyndicationResult.VideoFound(
                    bestVariant = quotedMedia.videoVariants.first(),
                    fromQuotedTweet = true,
                    mp4Variants = quotedMedia.videoVariants,
                    thumbnailUrl = quotedMedia.thumbnailUrl,
                    text = text,
                )
            }
        }

        return XSyndicationResult.NoVideoMedia
    }

    /**
     * Mengubah respons syndication menjadi FbMediaInfo siap unduh (video/GIF/foto/album).
     * 404/tombstone/JSON kosong dipetakan ke PRIVATE_OR_DELETED; post tanpa media ke FORMAT_CHANGED.
     */
    fun toMediaInfo(rawJson: String, sourceUrl: String): FbMediaInfo {
        val root = parseObjectOrNull(rawJson)
        if (root == null || root.isEmpty()) {
            throw PlatformErrors.xUnavailable("Empty or invalid syndication JSON")
        }
        if (root.str("__typename") == "TweetTombstone") {
            throw PlatformErrors.xUnavailable("TweetTombstone")
        }

        val title = root.str("text")?.let { PlatformNet.cleanText(it) }
        val main = extractMedia(root)
        val quoted = root.obj("quoted_tweet")?.let { extractMedia(it) }
        val media = when {
            main != null && main.hasAny -> main
            quoted != null && quoted.hasAny -> quoted
            else -> null
        }
        if (media == null) {
            throw PlatformErrors.formatChanged(
                SupportedPlatform.X,
                "No mediaDetails media in syndication response",
                "Postingan X ini tidak memiliki foto atau video yang dapat diunduh.",
            )
        }

        if (media.videoVariants.isNotEmpty()) {
            val hd = media.videoVariants.first().url
            val sd = media.videoVariants.getOrNull(1)?.url
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = MediaType.VIDEO,
                title = title,
                thumbnailUrl = media.thumbnailUrl,
                hdVideoUrl = hd,
                sdVideoUrl = sd,
            )
        }

        val photos = media.photoUrls
        if (photos.size == 1) {
            val photo = photos.first()
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = MediaType.PHOTO,
                title = title,
                thumbnailUrl = photo,
                photoUrls = photos,
            )
        }
        val items = photos.map { url ->
            FbMediaItem(
                mediaType = MediaType.PHOTO,
                url = url,
                thumbnailUrl = url,
            )
        }
        return FbMediaInfo(
            sourceUrl = sourceUrl,
            mediaType = MediaType.ALBUM,
            title = title,
            thumbnailUrl = items.first().thumbnailUrl,
            photoUrls = photos,
            albumItems = items,
        )
    }

    private fun extractMedia(tweet: Map<String, Any?>): ExtractedMedia? {
        val details = tweet.arr("mediaDetails") ?: return null
        val mp4Variants = mutableListOf<XVideoVariant>()
        val photoUrls = mutableListOf<String>()
        var thumbnailUrl: String? = null

        for (entry in details) {
            val media = entry.asJsonObject() ?: continue
            val mediaUrl = media.str("media_url_https")?.let { PlatformNet.unescapeJsonUrl(it) }
            val variants = extractMp4Variants(media)
            if (variants.isNotEmpty()) {
                mp4Variants.addAll(variants)
                if (thumbnailUrl == null && !mediaUrl.isNullOrBlank()) {
                    thumbnailUrl = mediaUrl
                }
                continue
            }
            if (!mediaUrl.isNullOrBlank()) {
                normalizePhotoUrl(mediaUrl)?.let { photo ->
                    if (!photoUrls.contains(photo)) photoUrls.add(photo)
                }
            }
        }

        if (mp4Variants.isEmpty() && photoUrls.isEmpty()) return null
        val sortedMp4 = mp4Variants
            .sortedWith(compareByDescending<XVideoVariant> { it.bitrate })
            .distinctBy { it.url }
        return ExtractedMedia(
            videoVariants = sortedMp4,
            photoUrls = photoUrls,
            thumbnailUrl = thumbnailUrl,
        )
    }

    private fun extractMp4Variants(media: Map<String, Any?>): List<XVideoVariant> {
        val variants = media.obj("video_info")?.arr("variants") ?: return emptyList()
        val result = mutableListOf<XVideoVariant>()
        for (entry in variants) {
            val variant = entry.asJsonObject() ?: continue
            val contentType = variant.str("content_type") ?: ""
            if (contentType != "video/mp4") continue
            val url = variant.str("url") ?: continue
            if (!url.startsWith("https://")) continue
            result.add(
                XVideoVariant(
                    url = PlatformNet.unescapeJsonUrl(url),
                    bitrate = (variant.num("bitrate") ?: 0.0).toLong(),
                    contentType = contentType,
                ),
            )
        }
        return result
    }

    private fun normalizePhotoUrl(rawUrl: String): String? {
        val decoded = PlatformNet.unescapeJsonUrl(rawUrl)
        if (!decoded.startsWith("https://") && !decoded.startsWith("http://")) return null
        val host = runCatching { URI(decoded).host?.lowercase() }.getOrNull()
        val path = runCatching { URI(decoded).path.orEmpty() }.getOrDefault("")
        val base = decoded.substringBefore('#').substringBefore('?')
        val cleaned = base.replace(
            Regex(""":(?:small|medium|large|orig|thumb)$""", RegexOption.IGNORE_CASE),
            "",
        )
        return if (host == "pbs.twimg.com" && path.contains("/media/")) "$cleaned?name=orig" else cleaned
    }

    private fun parseObjectOrNull(rawJson: String): Map<String, Any?>? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
        return runCatching { Json.parse(trimmed).asJsonObject() }.getOrNull()
    }
}
