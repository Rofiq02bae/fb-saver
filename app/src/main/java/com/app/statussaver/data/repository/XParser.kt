package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbMediaItem
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.SupportedPlatform
import com.app.statussaver.utils.arr
import com.app.statussaver.utils.asJsonObject
import com.app.statussaver.utils.forEachJsonObject
import com.app.statussaver.utils.num
import com.app.statussaver.utils.obj
import com.app.statussaver.utils.str
import java.net.URI

object XParser {
    private data class XMedia(
        val type: String,
        val mediaUrl: String?,
        val variants: List<Pair<Double, String>>,
    )

    private data class ConvertedMedia(
        val mediaType: MediaType,
        val photoUrl: String?,
        val hdVideoUrl: String?,
        val sdVideoUrl: String?,
        val thumbnailUrl: String?,
    )

    fun parseHtml(
        htmlBody: String,
        sourceUrl: String,
        tweetId: String,
    ): FbMediaInfo {
        if (htmlBody.isBlank()) {
            throw PlatformErrors.formatChanged(
                SupportedPlatform.X,
                "Empty HTML",
                "Halaman X kosong. Coba lagi nanti.",
            )
        }
        val roots = mutableListOf<Any?>()
        roots.addAll(PlatformNet.extractEmbeddedJsonRoots(htmlBody))
        PlatformNet.extractJsonValueForKey(htmlBody, "extended_entities")?.let { roots.add(it) }

        val rawMedia = collectMedia(roots)
        val meta = PlatformNet.parseMetaTags(htmlBody)
        val title = resolveTitle(roots, meta)

        val mediaToConvert = if (rawMedia.isNotEmpty()) {
            rawMedia
        } else {
            mediaFromOpenGraph(meta)
        }
        val converted = mediaToConvert.mapNotNull { convert(it) }
        if (converted.isEmpty()) {
            val lower = htmlBody.lowercase()
            val privateMarkers = listOf(
                "this post is unavailable",
                "this tweet is unavailable",
                "this page is unavailable",
                "these posts are unavailable",
                "account suspended",
                "log in to x",
                "sign in to x",
                "you’re unable to view",
                "you're unable to view",
                "age-restricted",
                "protected account",
                "something went wrong. try reloading",
            )
            if (privateMarkers.any { lower.contains(it) }) {
                throw PlatformErrors.privateOrDeleted(
                    SupportedPlatform.X,
                    "Post unavailable/login/private marker found",
                )
            }
            if (lower.contains("javascript is not available") ||
                htmlBody.contains("__INITIAL_DATA__") ||
                htmlBody.trim().length < 1500
            ) {
                throw PlatformErrors.formatChanged(
                    SupportedPlatform.X,
                    "X returned JS-only shell without embedded media for tweet $tweetId",
                    "X tidak menyertakan data postingan di halaman HTML (hanya JavaScript). Coba lagi nanti atau gunakan tautan publik lain.",
                )
            }
            throw PlatformErrors.formatChanged(
                SupportedPlatform.X,
                "No embedded extended_entities/video_info media for tweet $tweetId",
            )
        }

        if (converted.size == 1) {
            val single = converted.first()
            return if (single.mediaType.isVideoLike) {
                FbMediaInfo(
                    sourceUrl = sourceUrl,
                    mediaType = MediaType.VIDEO,
                    title = title,
                    thumbnailUrl = single.thumbnailUrl ?: single.hdVideoUrl,
                    hdVideoUrl = single.hdVideoUrl,
                    sdVideoUrl = single.sdVideoUrl,
                )
            } else {
                val photo = single.photoUrl ?: single.thumbnailUrl
                FbMediaInfo(
                    sourceUrl = sourceUrl,
                    mediaType = MediaType.PHOTO,
                    title = title,
                    thumbnailUrl = photo,
                    photoUrls = listOfNotNull(photo),
                )
            }
        }

        val albumItems = converted.map { item ->
            if (item.mediaType.isVideoLike) {
                FbMediaItem(
                    mediaType = MediaType.VIDEO,
                    url = item.hdVideoUrl.orEmpty(),
                    hdVideoUrl = item.hdVideoUrl,
                    sdVideoUrl = item.sdVideoUrl,
                    thumbnailUrl = item.thumbnailUrl,
                )
            } else {
                val photo = item.photoUrl.orEmpty()
                FbMediaItem(
                    mediaType = MediaType.PHOTO,
                    url = photo,
                    thumbnailUrl = photo,
                )
            }
        }
        val photos = albumItems.filterNot { it.isVideoLike }.map { it.url }
        return FbMediaInfo(
            sourceUrl = sourceUrl,
            mediaType = MediaType.ALBUM,
            title = title,
            thumbnailUrl = converted.first().thumbnailUrl
                ?: converted.first().photoUrl
                ?: converted.first().hdVideoUrl,
            photoUrls = photos,
            albumItems = albumItems,
        )
    }

    private fun collectMedia(roots: List<Any?>): List<XMedia> {
        val result = mutableListOf<XMedia>()
        val seen = mutableSetOf<String>()
        for (root in roots) {
            root.forEachJsonObject { node ->
                val mediaUrl = node.str("media_url_https")
                val videoInfo = node.obj("video_info")
                val rawType = node.str("type")?.lowercase()
                val looksLikeMedia = mediaUrl != null || videoInfo != null
                if (looksLikeMedia && (rawType == "photo" || rawType == "video" || rawType == "animated_gif" || videoInfo != null)) {
                    val variants = videoInfo?.arr("variants")
                        ?.mapNotNull { it.asJsonObject() }
                        ?.filter { it.str("content_type") == "video/mp4" }
                        ?.mapNotNull { variant ->
                            val url = variant.str("url") ?: return@mapNotNull null
                            if (!isAllowedTwitterMediaUrl(url)) return@mapNotNull null
                            val bitrate = variant.num("bitrate") ?: 0.0
                            bitrate to url
                        }
                        ?.sortedByDescending { it.first }
                        ?.distinctBy { it.second }
                        .orEmpty()
                    val type = rawType ?: when {
                        variants.isNotEmpty() -> "video"
                        else -> "photo"
                    }
                    if (mediaUrl != null || variants.isNotEmpty()) {
                        val key = mediaUrl ?: variants.joinToString("|") { it.second }
                        if (seen.add(key)) {
                            result.add(XMedia(type = type, mediaUrl = mediaUrl, variants = variants))
                        }
                    }
                }
                false
            }
        }
        return result
    }

    private fun mediaFromOpenGraph(meta: Map<String, String>): List<XMedia> {
        val result = mutableListOf<XMedia>()
        val ogImage = meta["og:image:secure_url"] ?: meta["og:image"]
        val ogVideo = meta["og:video:secure_url"] ?: meta["og:video:url"] ?: meta["og:video"]
        if (!ogVideo.isNullOrBlank() && isAllowedTwitterMediaUrl(ogVideo)) {
            result.add(
                XMedia(
                    type = "video",
                    mediaUrl = ogImage?.takeIf { isAllowedTwitterMediaUrl(it) },
                    variants = listOf(0.0 to PlatformNet.unescapeJsonUrl(ogVideo)),
                ),
            )
        }
        if (!ogImage.isNullOrBlank() &&
            isTwitterPhotoMediaUrl(ogImage) &&
            !ogImage.contains("ext_tw_video_thumb") &&
            !ogImage.contains("amplify_video_thumb")
        ) {
            result.add(
                XMedia(
                    type = "photo",
                    mediaUrl = PlatformNet.unescapeJsonUrl(ogImage),
                    variants = emptyList(),
                ),
            )
        }
        return result
    }

    private fun convert(media: XMedia): ConvertedMedia? {
        if (media.type == "video" || media.type == "animated_gif") {
            val variants = media.variants
                .filter { isAllowedTwitterMediaUrl(it.second) }
                .distinctBy { it.second }
                .sortedByDescending { it.first }
            if (variants.isEmpty()) return null
            val hd = variants.first().second
            val sd = if (variants.size > 1) variants.last().second else null
            return ConvertedMedia(
                mediaType = MediaType.VIDEO,
                photoUrl = null,
                hdVideoUrl = hd,
                sdVideoUrl = sd,
                thumbnailUrl = media.mediaUrl?.let { PlatformNet.unescapeJsonUrl(it) },
            )
        }
        val photoRaw = media.mediaUrl ?: return null
        val photo = normalizeTwitterPhotoUrl(PlatformNet.unescapeJsonUrl(photoRaw))
        if (!isHttpUrl(photo)) return null
        return ConvertedMedia(
            mediaType = MediaType.PHOTO,
            photoUrl = photo,
            hdVideoUrl = null,
            sdVideoUrl = null,
            thumbnailUrl = photo,
        )
    }

    private fun resolveTitle(roots: List<Any?>, meta: Map<String, String>): String? {
        var tweetText: String? = null
        for (root in roots) {
            root.forEachJsonObject { node ->
                val full = node.str("full_text")
                if (!full.isNullOrBlank()) {
                    tweetText = full
                    true
                } else if (node.str("id_str") != null && !node.str("text").isNullOrBlank()) {
                    tweetText = node.str("text")
                    true
                } else {
                    false
                }
            }
            if (tweetText != null) break
        }
        val fromMeta = meta["og:description"] ?: meta["og:title"]
        return PlatformNet.cleanText(tweetText ?: fromMeta)
    }

    private fun normalizeTwitterPhotoUrl(url: String): String {
        val base = url.substringBefore('#').substringBefore('?')
        val cleaned = base.replace(
            Regex(""":(?:small|medium|large|orig|thumb)$""", RegexOption.IGNORE_CASE),
            "",
        )
        return if (isTwitterPhotoMediaUrl(cleaned)) "$cleaned?name=orig" else cleaned
    }

    private fun isTwitterPhotoMediaUrl(url: String): Boolean {
        return hostOf(url) == "pbs.twimg.com" && pathOf(url).contains("/media/")
    }

    private fun isAllowedTwitterMediaUrl(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return host == "video.twimg.com" || host == "pbs.twimg.com"
    }

    private fun hostOf(url: String): String? = try {
        URI(url).host?.lowercase()
    } catch (_: Exception) {
        null
    }

    private fun pathOf(url: String): String = try {
        URI(url).path.orEmpty()
    } catch (_: Exception) {
        ""
    }

    private fun isHttpUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}
