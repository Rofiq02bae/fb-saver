package com.app.statussaver.utils

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.repository.FbRepository
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object PlatformErrors {
    fun privateOrDeleted(
        platform: SupportedPlatform,
        detail: String,
        message: String? = null,
    ): FbSaverException =
        FbSaverException(
            FbErrorType.PRIVATE_OR_DELETED,
            detail,
            message ?: "Postingan ${platform.label} ini bersifat pribadi, memerlukan login, atau sudah dihapus.",
        )

    fun audienceRestricted(detail: String): FbSaverException =
        FbSaverException(
            FbErrorType.PRIVATE_OR_DELETED,
            detail,
            "Postingan Threads ini dibatasi audiensnya (tidak tersedia untuk semua orang), jadi tidak dapat diunduh tanpa login.",
        )

    fun xUnavailable(detail: String): FbSaverException =
        FbSaverException(
            FbErrorType.PRIVATE_OR_DELETED,
            detail,
            "Postingan X ini tidak tersedia, bersifat pribadi, dibatasi usia, atau sudah dihapus.",
        )

    fun formatChanged(
        platform: SupportedPlatform,
        detail: String,
        message: String? = null,
    ): FbSaverException = FbSaverException(
        FbErrorType.FORMAT_CHANGED,
        detail,
        message ?: "Format halaman ${platform.label} berubah, coba lagi nanti.",
    )

    fun network(platform: SupportedPlatform, detail: String): FbSaverException =
        FbSaverException(
            FbErrorType.NETWORK,
            detail,
            "Terjadi gangguan jaringan saat mengambil halaman ${platform.label}. Periksa koneksi internet Anda dan coba lagi.",
        )
}

object PlatformNet {
    data class FetchResult(val body: String, val finalUrl: String)

    /**
     * Fetch halaman post dengan desktop headers yang sama seperti FbRepository.
     * Mobile UA hanya boleh dipakai untuk download file dari CDN, bukan untuk fetch halaman.
     */
    fun fetchHtml(urlString: String, platform: SupportedPlatform): FetchResult {
        var currentUrl = try {
            URL(urlString)
        } catch (e: Exception) {
            throw PlatformErrors.network(platform, "Bad URL: ${e.message}")
        }
        var redirects = 0
        while (redirects <= 8) {
            val connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 25_000
                FbRepository.defaultHeaders.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                    connection.disconnect()
                    if (location.isNullOrBlank()) {
                        throw PlatformErrors.network(platform, "Redirect tanpa Location")
                    }
                    currentUrl = URL(currentUrl, location)
                    redirects++
                    continue
                }
                when {
                    code == 404 || code == 410 || code == 401 || code == 403 ->
                        throw PlatformErrors.privateOrDeleted(platform, "HTTP $code")
                    code == 400 || code == 429 || code >= 500 ->
                        throw PlatformErrors.network(platform, "HTTP $code")
                    code >= 400 ->
                        throw PlatformErrors.network(platform, "HTTP $code")
                }
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                return FetchResult(body, connection.url.toString())
            } catch (e: FbSaverException) {
                throw e
            } catch (e: IOException) {
                throw PlatformErrors.network(platform, e.message ?: "IOException")
            } finally {
                connection.disconnect()
            }
        }
        throw PlatformErrors.network(platform, "Terlalu banyak redirect")
    }

    fun probeFileSize(url: String?): Long? {
        if (url.isNullOrBlank()) return null
        return try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = true
                connectTimeout = 6_000
                readTimeout = 6_000
                FbRepository.defaultHeaders.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            try {
                connection.getHeaderField("Content-Length")?.toLongOrNull()
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    fun parseMetaTags(htmlBody: String): Map<String, String> {
        val metaTags = mutableMapOf<String, String>()
        val metaRegex = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
        val attrRegex = Regex("""([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
        for (match in metaRegex.findAll(htmlBody)) {
            val attrs = mutableMapOf<String, String>()
            for (attr in attrRegex.findAll(match.value)) {
                val key = attr.groupValues[1].lowercase()
                val value = attr.groupValues[2].ifEmpty {
                    attr.groupValues[3].ifEmpty { attr.groupValues[4] }
                }
                attrs[key] = value
            }
            val property = (attrs["property"] ?: attrs["name"] ?: "").trim().lowercase()
            val content = attrs["content"]?.trim()
            if (property.isNotEmpty() && !content.isNullOrEmpty()) {
                metaTags.putIfAbsent(property, content)
            }
        }
        return metaTags
    }

    /** Mengambil seluruh blok <script type="application/json"> dan assignment JSON umum. */
    fun extractEmbeddedJsonRoots(html: String): List<Any?> {
        val roots = mutableListOf<Any?>()
        val scriptRegex = Regex(
            """<script\b[^>]*type\s*=\s*["']application/json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (match in scriptRegex.findAll(html)) {
            val raw = match.groupValues[1].trim()
            if (raw.startsWith("{") || raw.startsWith("[")) {
                runCatching { Json.parse(raw) }.getOrNull()?.let { roots.add(it) }
            }
        }
        val assignmentRegex = Regex(
            """(?:window\.)?(?:__INITIAL_STATE__|__INITIAL_DATA__|__APOLLO_STATE__)\s*=\s*""",
        )
        for (match in assignmentRegex.findAll(html)) {
            val start = skipWhitespace(html, match.range.last + 1)
            if (start >= html.length) continue
            val open = html[start]
            if (open != '{' && open != '[') continue
            val end = findBalancedEnd(html, start) ?: continue
            runCatching { Json.parse(html.substring(start, end)) }.getOrNull()?.let { roots.add(it) }
        }
        return roots
    }

    /**
     * Mencari nilai JSON setelah key tertentu langsung di dalam teks HTML/JS.
     * Berguna untuk X yang menanam extended_entities di script inline.
     */
    fun extractJsonValueForKey(html: String, key: String): Any? {
        val regex = Regex(""""${Regex.escape(key)}"\s*:\s*""")
        for (match in regex.findAll(html)) {
            val start = skipWhitespace(html, match.range.last + 1)
            if (start >= html.length) continue
            val open = html[start]
            if (open != '{' && open != '[') continue
            val end = findBalancedEnd(html, start) ?: continue
            val parsed = runCatching { Json.parse(html.substring(start, end)) }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun skipWhitespace(text: String, start: Int): Int {
        var i = start
        while (i < text.length && text[i].isWhitespace()) i++
        return i
    }

    private fun findBalancedEnd(text: String, start: Int): Int? {
        val open = text[start]
        val close = if (open == '{') '}' else ']'
        var depth = 0
        var inString = false
        var escaped = false
        var i = start
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0) return i + 1
                    }
                }
            }
            i++
        }
        return null
    }

    /** Mengubah isi string JSON yang sudah di-escape (mis. `https:\/\/...\u0026...`) menjadi teks biasa. */
    fun decodeJsonString(raw: String): String {
        val parsed = runCatching { Json.parse("\"$raw\"") as? String }.getOrNull()
        return parsed ?: unescapeJsonUrl(raw)
    }

    fun unescapeJsonUrl(raw: String): String = raw
        .replace("\\/", "/")
        .replace("\\u0025", "%")
        .replace("\\u0026", "&")
        .replace("\\u003C", "<")
        .replace("\\u003E", ">")
        .replace("\\u002F", "/")
        .replace("\\u003D", "=")
        .replace("&amp;", "&")

    fun cleanText(input: String?): String? {
        if (input == null) return null
        val trimmed = input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("\\u0026", "&")
            .replace(Regex("\\s+"), " ")
            .trim()
        return trimmed.ifEmpty { null }
    }

    fun looksLikeLoginWall(lowerHtml: String): Boolean {
        val markers = listOf(
            "log in to continue",
            "log in to see",
            "login to continue",
            "masuk untuk melanjutkan",
            "must log in",
            "content isn't available",
            "this content isn't available",
            "sorry, this page isn't available",
            "post not found",
            "this post is unavailable",
            "this tweet is unavailable",
            "halaman tidak ditemukan",
            "accounts/login",
            "/login",
            "checkpoint",
            "error=invalid_post",
        )
        return markers.any { lowerHtml.contains(it) }
    }
}
