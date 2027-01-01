package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.utils.PlatformNet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ThreadsExtractorTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/$name"))
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    @Test
    fun shareLinkRedirectsToCanonicalShellThenFallsBackToEmbedOnce() {
        val requests = mutableListOf<String>()
        val shareShell = fixture("threads_share_js_shell.html")
        val embedHtml = fixture("threads_embed_video_post.html")
        val canonical = "https://www.threads.net/@zuck/post/DMF6uUgx9f9"
        val info = ThreadsExtractor.extract(
            rawUrl = "https://www.threads.com/share/DMF6uUgx9f9?x=1",
            fetch = { url ->
                requests.add(url)
                when (url) {
                    "https://www.threads.net/share/DMF6uUgx9f9" ->
                        PlatformNet.FetchResult(shareShell, canonical)
                    "$canonical/embed" ->
                        PlatformNet.FetchResult(embedHtml, "$canonical/embed")
                    else -> error("Unexpected URL: $url")
                }
            },
        )
        assertEquals(
            listOf(
                "https://www.threads.net/share/DMF6uUgx9f9",
                "$canonical/embed",
            ),
            requests,
        )
        assertEquals(MediaType.VIDEO, info.mediaType)
        assertEquals(
            "https://scontent.cdninstagram.com/v/t51/threads-video.mp4?efg=abc&_nc_cat=1",
            info.hdVideoUrl,
        )
        assertEquals(
            "https://scontent.cdninstagram.com/v/t51/threads-video-low.mp4?efg=low&_nc_cat=1",
            info.sdVideoUrl,
        )
        assertEquals(
            "https://scontent.cdninstagram.com/v/t51/threads-thumb.jpg?efg=big",
            info.thumbnailUrl,
        )
        assertTrue(info.title.orEmpty().contains("multi-GW clusters"))
    }

    @Test
    fun canonicalPostWithMediaDoesNotRequestEmbed() {
        val requests = mutableListOf<String>()
        val html = fixture("threads_video_post.html")
        val canonical = "https://www.threads.net/@zuck/post/DMF6uUgx9f9"
        val info = ThreadsExtractor.extract(
            rawUrl = canonical,
            fetch = { url ->
                requests.add(url)
                PlatformNet.FetchResult(html, canonical)
            },
        )
        assertEquals(listOf(canonical), requests)
        assertEquals(MediaType.VIDEO, info.mediaType)
        assertNotNull(info.hdVideoUrl)
    }

    @Test
    fun shareShellWithoutRedirectUsesShortCanonicalEmbedFallbackOnce() {
        val requests = mutableListOf<String>()
        val shell = fixture("threads_share_js_shell.html")
        val embedHtml = fixture("threads_embed_video_post.html")
        val info = ThreadsExtractor.extract(
            rawUrl = "https://www.threads.net/share/DMF6uUgx9f9",
            fetch = { url ->
                requests.add(url)
                when (url) {
                    "https://www.threads.net/share/DMF6uUgx9f9" ->
                        PlatformNet.FetchResult(shell, url)
                    "https://www.threads.net/t/DMF6uUgx9f9/embed" ->
                        PlatformNet.FetchResult(embedHtml, url)
                    else -> error("Unexpected URL: $url")
                }
            },
        )
        assertEquals(
            listOf(
                "https://www.threads.net/share/DMF6uUgx9f9",
                "https://www.threads.net/t/DMF6uUgx9f9/embed",
            ),
            requests,
        )
        assertEquals(MediaType.VIDEO, info.mediaType)
        assertNotNull(info.hdVideoUrl)
    }

    @Test
    fun audienceRestrictionGivesSpecificMessage() {
        val html = fixture("threads_audience_restricted.html")
        val requests = mutableListOf<String>()
        try {
            ThreadsExtractor.extract(
                rawUrl = "https://www.threads.net/@zuck/post/DMF6uUgx9f9",
                fetch = { url ->
                    requests.add(url)
                    PlatformNet.FetchResult(
                        html,
                        "https://www.threads.net/@zuck/post/DMF6uUgx9f9",
                    )
                },
            )
            fail("Expected PRIVATE_OR_DELETED audience restriction")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
            assertTrue(e.userMessage.contains("dibatasi audiensnya"))
            assertTrue(e.userMessage.contains("tidak tersedia untuk semua orang"))
        }
        assertEquals(1, requests.size)
    }

    @Test
    fun audienceRestrictionMarkerIsRecognizedWithCurlyApostrophe() {
        assertTrue(
            ThreadsParser.isAudienceRestricted(
                "<p>This content isn\u2019t available to everyone</p>",
            ),
        )
        assertTrue(
            ThreadsParser.isAudienceRestricted(
                "<p>This content isn&#39;t available to everyone</p>",
            ),
        )
    }

    @Test
    fun embedFallbackFailureReturnsHonestErrorWithoutRetrying() {
        val requests = mutableListOf<String>()
        val shell = fixture("threads_share_js_shell.html")
        val canonical = "https://www.threads.net/@zuck/post/DMF6uUgx9f9"
        try {
            ThreadsExtractor.extract(
                rawUrl = "https://www.threads.net/share/DMF6uUgx9f9",
                fetch = { url ->
                    requests.add(url)
                    when (url) {
                        "https://www.threads.net/share/DMF6uUgx9f9" ->
                            PlatformNet.FetchResult(shell, canonical)
                        else -> PlatformNet.FetchResult(
                            "<html><body>Log in to continue</body></html>",
                            "$canonical/embed",
                        )
                    }
                },
            )
            fail("Expected PRIVATE_OR_DELETED when embed also fails")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
        }
        assertEquals(2, requests.size)
    }
}
