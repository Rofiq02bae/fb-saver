package com.app.statussaver.utils

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import java.net.URI

enum class SupportedPlatform(val label: String) {
    FACEBOOK("Facebook"),
    THREADS("Threads"),
    INSTAGRAM("Instagram"),
    X("X"),
    UNKNOWN("Tidak dikenal"),
}

data class PlatformLink(
    val platform: SupportedPlatform,
    val url: String,
    val id: String,
    val mediaHint: MediaType,
)

/**
 * Deteksi & normalisasi tautan multi-platform (Threads, Instagram, X/Twitter).
 * Validasi lengkap Facebook tetap memakai FbUrlUtils/FbRepository agar perilaku FB tidak berubah.
 */
object PlatformUrlUtils {
    private val urlInTextRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = Regex("""[.,;!?)\]]+$""")

    private val facebookHosts = setOf(
        "facebook.com", "www.facebook.com", "m.facebook.com", "mbasic.facebook.com",
        "web.facebook.com", "touch.facebook.com", "fb.watch", "www.fb.watch",
        "fb.com", "www.fb.com",
    )
    private val threadsHosts = setOf(
        "threads.net", "www.threads.net", "threads.com", "www.threads.com",
    )
    private val instagramHosts = setOf(
        "instagram.com", "www.instagram.com", "m.instagram.com",
    )
    private val xHosts = setOf(
        "x.com", "www.x.com", "mobile.x.com",
        "twitter.com", "www.twitter.com", "mobile.twitter.com", "m.twitter.com",
    )

    private val threadsPostRegex = Regex("""^/(@[A-Za-z0-9_.]+)/post/([A-Za-z0-9_-]+)/?$""")
    private val threadsShortRegex = Regex("""^/t/([A-Za-z0-9_-]+)/?$""")
    private val threadsShareRegex = Regex("""^/share/([A-Za-z0-9_-]+)/?$""")
    private val instagramPostRegex = Regex("""^/(p|reel|reels|tv)/([A-Za-z0-9_-]+)(?:/.*)?$""")
    private val xStatusRegex = Regex("""^/([A-Za-z0-9_]+|i/web|i)/status(?:es)?/([0-9]+)(?:/.*)?$""")

    fun extractUrlFromText(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val match = urlInTextRegex.find(trimmed)
        return if (match != null) {
            match.value.replace(trailingPunctuation, "")
        } else {
            trimmed
        }
    }

    private fun parseUri(raw: String): URI? {
        var candidate = extractUrlFromText(raw)
        if (candidate.isEmpty()) return null
        if (!candidate.startsWith("http://") && !candidate.startsWith("https://")) {
            candidate = "https://$candidate"
        }
        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            if (uri.host.isNullOrBlank()) return null
            uri
        } catch (_: Exception) {
            null
        }
    }

    fun detectPlatform(rawUrl: String): SupportedPlatform {
        val uri = parseUri(rawUrl) ?: return SupportedPlatform.UNKNOWN
        val host = uri.host.lowercase()
        return when {
            facebookHosts.contains(host) -> SupportedPlatform.FACEBOOK
            threadsHosts.contains(host) -> SupportedPlatform.THREADS
            instagramHosts.contains(host) -> SupportedPlatform.INSTAGRAM
            xHosts.contains(host) -> SupportedPlatform.X
            else -> SupportedPlatform.UNKNOWN
        }
    }

    fun parse(rawUrl: String): PlatformLink {
        val uri = parseUri(rawUrl)
            ?: throw FbSaverException(
                FbErrorType.INVALID_LINK,
                "Unparseable URL",
                "Tautan tidak valid. Tempel tautan post publik Facebook, Threads, Instagram, atau X.",
            )
        val host = uri.host.lowercase()
        val path = uri.path.orEmpty().ifEmpty { "/" }
        val platform = detectPlatform(rawUrl)
        return when (platform) {
            SupportedPlatform.FACEBOOK -> PlatformLink(
                platform = SupportedPlatform.FACEBOOK,
                url = uri.toASCIIString(),
                id = "",
                mediaHint = MediaType.UNKNOWN,
            )
            SupportedPlatform.THREADS -> parseThreads(host, path)
            SupportedPlatform.INSTAGRAM -> parseInstagram(path)
            SupportedPlatform.X -> parseX(path)
            SupportedPlatform.UNKNOWN -> throw FbSaverException(
                FbErrorType.INVALID_LINK,
                "Unsupported host: $host",
                "Tautan tidak dikenali. Gunakan tautan post publik Facebook, Threads, Instagram, atau X.",
            )
        }
    }

    private fun parseThreads(host: String, path: String): PlatformLink {
        threadsPostRegex.matchEntire(path)?.let { match ->
            val user = match.groupValues[1]
            val code = match.groupValues[2]
            return PlatformLink(
                platform = SupportedPlatform.THREADS,
                url = "https://www.threads.net/$user/post/$code",
                id = code,
                mediaHint = MediaType.UNKNOWN,
            )
        }
        threadsShortRegex.matchEntire(path)?.let { match ->
            val code = match.groupValues[1]
            return PlatformLink(
                platform = SupportedPlatform.THREADS,
                url = "https://www.threads.net/t/$code",
                id = code,
                mediaHint = MediaType.UNKNOWN,
            )
        }
        threadsShareRegex.matchEntire(path)?.let { match ->
            val code = match.groupValues[1]
            return PlatformLink(
                platform = SupportedPlatform.THREADS,
                url = "https://www.threads.net/share/$code",
                id = code,
                mediaHint = MediaType.UNKNOWN,
            )
        }
        throw FbSaverException(
            FbErrorType.UNSUPPORTED_LINK,
            "Unsupported Threads path on $host: $path",
            "Tautan Threads ini belum didukung. Gunakan tautan post publik Threads (/@user/post/...).",
        )
    }

    private fun parseInstagram(path: String): PlatformLink {
        val lowerPath = path.lowercase()
        if (lowerPath.startsWith("/stories/") || lowerPath.startsWith("/story/")) {
            throw FbSaverException(
                FbErrorType.UNSUPPORTED_LINK,
                "Instagram Story is out of scope",
                "Instagram Story tidak didukung. Gunakan tautan post atau Reel publik (/p/ atau /reel/).",
            )
        }
        val match = instagramPostRegex.matchEntire(path)
            ?: throw FbSaverException(
                FbErrorType.UNSUPPORTED_LINK,
                "Unsupported Instagram path: $path",
                "Tautan Instagram ini belum didukung. Gunakan tautan post atau Reel publik (/p/ atau /reel/).",
            )
        val kind = if (match.groupValues[1].lowercase() == "p") "p" else "reel"
        val code = match.groupValues[2]
        return PlatformLink(
            platform = SupportedPlatform.INSTAGRAM,
            url = "https://www.instagram.com/$kind/$code/",
            id = code,
            mediaHint = if (kind == "reel") MediaType.REEL else MediaType.UNKNOWN,
        )
    }

    private fun parseX(path: String): PlatformLink {
        val match = xStatusRegex.matchEntire(path)
            ?: throw FbSaverException(
                FbErrorType.UNSUPPORTED_LINK,
                "Unsupported X path: $path",
                "Tautan X ini belum didukung. Gunakan tautan post publik X (/status/...).",
            )
        val user = match.groupValues[1]
        val id = match.groupValues[2]
        return PlatformLink(
            platform = SupportedPlatform.X,
            url = "https://x.com/$user/status/$id",
            id = id,
            mediaHint = MediaType.UNKNOWN,
        )
    }

    fun isThreadsPostUrl(url: String): Boolean {
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        return threadsPostRegex.matches(path) ||
            threadsShortRegex.matches(path) ||
            threadsShareRegex.matches(path)
    }

    /** Hanya URL kanonis /@user/post/<kode> atau /t/<kode> (bukan /share/). */
    fun isThreadsCanonicalPostUrl(url: String): Boolean {
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        return threadsPostRegex.matches(path) || threadsShortRegex.matches(path)
    }

    /**
     * URL halaman embed Threads dari URL kanonis: canonical + "/embed".
     * Mengembalikan null bila URL bukan post kanonis.
     */
    fun threadsEmbedUrl(canonicalUrl: String): String? {
        val uri = runCatching { URI(canonicalUrl) }.getOrNull() ?: return null
        val path = uri.path.orEmpty()
        if (!threadsPostRegex.matches(path) && !threadsShortRegex.matches(path)) return null
        val trimmedPath = path.trimEnd('/')
        return "https://www.threads.net$trimmedPath/embed"
    }

    fun instagramEmbedUrl(link: PlatformLink): String {
        val isReel = link.mediaHint == MediaType.REEL ||
            link.url.contains("/reel/", ignoreCase = true)
        val kind = if (isReel) "reel" else "p"
        return "https://www.instagram.com/$kind/${link.id}/embed/captioned/"
    }

    fun isInstagramPostUrl(url: String): Boolean {
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        return instagramPostRegex.matches(path)
    }

    fun isXStatusUrl(url: String): Boolean {
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        return xStatusRegex.matches(path)
    }
}
