package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbMediaItem
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.utils.PlatformErrors
import com.app.statussaver.utils.PlatformNet
import com.app.statussaver.utils.SupportedPlatform
import com.app.statussaver.utils.arr
import com.app.statussaver.utils.asJsonObject
import com.app.statussaver.utils.bool
import com.app.statussaver.utils.forEachJsonObject
import com.app.statussaver.utils.num
import com.app.statussaver.utils.obj
import com.app.statussaver.utils.str

/**
 * Ekstraksi node media dari JSON tertanam Threads/Instagram (format Polaris/GraphQL)
 * beserta fallback format lama (display_url/video_url/edge_sidecar_to_children).
 */
object EmbeddedMediaParser {
    private val mediaKeys = listOf(
        "image_versions2",
        "video_versions",
        "carousel_media",
        "display_url",
        "display_uri",
        "video_url",
        "edge_sidecar_to_children",
        "carousel_media_count",
    )

    fun findMediaNode(roots: List<Any?>, shortcode: String): Map<String, Any?>? {
        var found: Map<String, Any?>? = null
        for (root in roots) {
            root.forEachJsonObject { node ->
                val code = node.str("code") ?: node.str("shortcode")
                if (code == shortcode && mediaKeys.any { node.containsKey(it) }) {
                    found = node
                    true
                } else {
                    false
                }
            }
            if (found != null) return found
        }
        return null
    }

    fun buildFromNode(
        node: Map<String, Any?>,
        sourceUrl: String,
        hintedType: MediaType,
        platform: SupportedPlatform,
    ): FbMediaInfo? {
        val ownerPrivate = node.obj("user")?.bool("is_private") == true ||
            node.obj("owner")?.bool("is_private") == true ||
            node.bool("is_private") == true
        if (ownerPrivate) {
            throw PlatformErrors.privateOrDeleted(platform, "Owner is private")
        }

        val title = resolveTitle(node)
        val children = carouselChildren(node)
        if (children.isNotEmpty()) {
            val items = mutableListOf<FbMediaItem>()
            for (child in children) {
                val variants = videoVariantUrls(child)
                if (variants.isNotEmpty()) {
                    items.add(
                        FbMediaItem(
                            mediaType = MediaType.VIDEO,
                            url = variants.first(),
                            hdVideoUrl = variants.first(),
                            sdVideoUrl = if (variants.size > 1) variants.last() else null,
                            thumbnailUrl = bestImageUrl(child),
                        ),
                    )
                } else {
                    val image = bestImageUrl(child) ?: directImageField(child)
                    if (!image.isNullOrBlank() && isHttpUrl(image)) {
                        items.add(
                            FbMediaItem(
                                mediaType = MediaType.PHOTO,
                                url = image,
                                thumbnailUrl = image,
                            ),
                        )
                    }
                }
            }
            if (items.isNotEmpty()) {
                val thumbnail = bestImageUrl(node)
                    ?: directImageField(node)
                    ?: items.first().thumbnailUrl
                    ?: items.first().url
                return FbMediaInfo(
                    sourceUrl = sourceUrl,
                    mediaType = MediaType.ALBUM,
                    title = title,
                    thumbnailUrl = thumbnail,
                    photoUrls = items.filterNot { it.isVideoLike }.map { it.url },
                    albumItems = items,
                )
            }
            return null
        }

        val variants = videoVariantUrls(node)
        if (variants.isNotEmpty()) {
            val isReel = hintedType == MediaType.REEL ||
                node.str("product_type") == "clips" ||
                sourceUrl.contains("/reel/", ignoreCase = true) ||
                sourceUrl.contains("/reels/", ignoreCase = true)
            val mediaType = if (isReel) MediaType.REEL else MediaType.VIDEO
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = mediaType,
                title = title,
                thumbnailUrl = bestImageUrl(node) ?: directImageField(node),
                hdVideoUrl = variants.first(),
                sdVideoUrl = if (variants.size > 1) variants.last() else null,
            )
        }

        val image = bestImageUrl(node) ?: directImageField(node)
        if (!image.isNullOrBlank() && isHttpUrl(image)) {
            return FbMediaInfo(
                sourceUrl = sourceUrl,
                mediaType = MediaType.PHOTO,
                title = title,
                thumbnailUrl = image,
                photoUrls = listOf(image),
            )
        }
        return null
    }

    fun bestImageUrl(node: Map<String, Any?>): String? {
        val candidates = node.obj("image_versions2")?.arr("candidates")
            ?.mapNotNull { it.asJsonObject() }
            .orEmpty()
        val best = candidates
            .mapNotNull { candidate ->
                val url = candidate.str("url") ?: return@mapNotNull null
                if (!isHttpUrl(url)) return@mapNotNull null
                val area = (candidate.num("width") ?: 0.0) * (candidate.num("height") ?: 1.0)
                url to area
            }
            .maxByOrNull { it.second }
            ?.first
        return best ?: directImageField(node)
    }

    private fun directImageField(node: Map<String, Any?>): String? {
        val direct = node.str("display_url")
            ?: node.str("display_uri")
            ?: node.obj("image")?.str("url")
        return direct?.takeIf { isHttpUrl(it) }
    }

    fun videoVariantUrls(node: Map<String, Any?>): List<String> {
        val rootArea = ((node.num("original_width") ?: node.num("width") ?: 0.0) *
            (node.num("original_height") ?: node.num("height") ?: 1.0))
        val bestByUrl = LinkedHashMap<String, Double>()
        val versions = node.arr("video_versions")
        for (entry in versions.orEmpty()) {
            val variant = entry.asJsonObject() ?: continue
            val url = variant.str("url") ?: continue
            if (!isHttpUrl(url)) continue
            val width = variant.num("width") ?: 0.0
            val height = variant.num("height") ?: 0.0
            val area = if (width > 0 && height > 0) width * height else rootArea
            val existing = bestByUrl[url]
            if (existing == null || area > existing) bestByUrl[url] = area
        }
        node.str("video_url")?.takeIf { isHttpUrl(it) }?.let { direct ->
            if (!bestByUrl.containsKey(direct)) bestByUrl[direct] = rootArea
        }
        return bestByUrl.entries
            .sortedByDescending { it.value }
            .map { it.key }
    }

    private fun carouselChildren(node: Map<String, Any?>): List<Map<String, Any?>> {
        val result = mutableListOf<Map<String, Any?>>()
        node.arr("carousel_media")?.forEach { entry ->
            entry.asJsonObject()?.let { result.add(it) }
        }
        if (result.isNotEmpty()) return result
        val edgeCarousel = node.obj("edge_sidecar_to_children")?.arr("edges")
            ?: node.obj("children")?.arr("edges")
        edgeCarousel?.forEach { edge ->
            edge.asJsonObject()?.obj("node")?.let { result.add(it) }
        }
        return result
    }

    private fun resolveTitle(node: Map<String, Any?>): String? {
        val captionText = when (val caption = node["caption"]) {
            is Map<*, *> -> caption.asJsonObject()?.str("text")
            is String -> caption
            else -> null
        }
        val raw = captionText
            ?: node.str("accessibility_caption")
            ?: node.obj("user")?.str("username")
        return PlatformNet.cleanText(raw)
    }

    private fun isHttpUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}
