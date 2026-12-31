package com.app.statussaver.utils

import android.net.Uri
import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType

object FbUrlUtils {
    private val allowedHosts = setOf(
        "facebook.com",
        "www.facebook.com",
        "m.facebook.com",
        "mbasic.facebook.com",
        "web.facebook.com",
        "touch.facebook.com",
        "fb.watch",
        "www.fb.watch",
        "fb.com",
        "www.fb.com",
    )

    private val trackingParams = setOf(
        "fbclid", "mibextid", "ref", "refid", "refsrc", "rdid", "share_url",
        "sfnsn", "paipv", "eav", "__tn__", "s", "locale", "hc_ref", "fref",
        "notif_id", "notif_t", "utm_source", "utm_medium", "utm_campaign",
        "utm_term", "utm_content",
    )

    private val urlInTextRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = Regex("""[.,;!?)\]]+$""")

    fun extractUrlFromText(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val match = urlInTextRegex.find(trimmed)
        if (match != null) {
            return match.value.replace(trailingPunctuation, "")
        }
        return trimmed
    }

    private fun tryParseUrl(raw: String): Uri? {
        var candidate = raw.trim()
        if (candidate.isEmpty()) return null
        if (!candidate.startsWith("http://") && !candidate.startsWith("https://")) {
            candidate = "https://$candidate"
        }
        val uri = Uri.parse(candidate)
        val host = uri.host ?: return null
        if (host.isEmpty()) return null
        if (uri.scheme != "http" && uri.scheme != "https") return null
        return uri
    }

    fun isValidFacebookUrl(rawUrl: String): Boolean {
        val uri = tryParseUrl(rawUrl) ?: return false
        return allowedHosts.contains(uri.host?.lowercase())
    }

    private fun isUnsupportedPath(uri: Uri): Boolean {
        val path = uri.path?.lowercase().orEmpty()
        val unsupported = listOf(
            "/messages", "/marketplace", "/settings", "/notifications", "/friends",
            "/login", "/recover", "/help", "/privacy", "/policies",
        )
        if (path.isEmpty() || path == "/") return true
        return unsupported.any { path.startsWith(it) }
    }

    fun normalizeAndCleanUrl(rawUrl: String): String {
        val extracted = extractUrlFromText(rawUrl)
        val parsed = tryParseUrl(extracted)
            ?: throw FbSaverException(FbErrorType.INVALID_LINK, "Unparseable URL")
        val host = parsed.host?.lowercase()
            ?: throw FbSaverException(FbErrorType.INVALID_LINK, "Empty host")
        if (!allowedHosts.contains(host)) {
            throw FbSaverException(FbErrorType.INVALID_LINK, "Host not allowed: $host")
        }
        if (isUnsupportedPath(parsed)) {
            throw FbSaverException(FbErrorType.UNSUPPORTED_LINK, "Unsupported path")
        }

        val cleanParams = mutableListOf<Pair<String, String>>()
        for (name in parsed.queryParameterNames) {
            val lower = name.lowercase()
            if (trackingParams.contains(lower) || lower.startsWith("__cft__")) continue
            parsed.getQueryParameter(name)?.let { cleanParams.add(name to it) }
        }

        val isShortLink = host == "fb.watch" || host == "www.fb.watch"
        val builder = Uri.Builder()
            .scheme("https")
            .authority(if (isShortLink) "fb.watch" else host)
            .encodedPath(parsed.encodedPath ?: "/")
        cleanParams.forEach { (key, value) -> builder.appendQueryParameter(key, value) }
        return builder.build().toString()
    }

    fun detectMediaTypeFromUrl(uri: Uri): MediaType {
        val path = uri.path?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val query = uri.queryParameterNames.associateWith { uri.getQueryParameter(it).orEmpty() }

        if (host.contains("fb.watch")) return MediaType.VIDEO
        if (path.contains("/reel/") || path.contains("/reels/")) return MediaType.REEL
        if (path.contains("/media/set/") || query["set"]?.lowercase()?.startsWith("a.") == true) {
            return MediaType.ALBUM
        }
        if (path.contains("/watch") || path.contains("/videos/") ||
            path.contains("/video.php") || query.containsKey("v")
        ) {
            return MediaType.VIDEO
        }
        if (path.contains("/photo") || path.contains("/photos/") || query.containsKey("fbid")) {
            return MediaType.PHOTO
        }
        if (path.contains("/share/r/")) return MediaType.REEL
        if (path.contains("/share/v/")) return MediaType.VIDEO
        if (path.contains("/share/p/")) return MediaType.PHOTO
        return MediaType.UNKNOWN
    }
}
