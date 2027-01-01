package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ThreadsParserTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/$name"))
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    @Test
    fun parsesPublicVideoPostFixture() {
        val html = fixture("threads_video_post.html")
        val info = ThreadsParser.parseHtml(
            htmlBody = html,
            sourceUrl = "https://www.threads.net/@zuck/post/DMF6uUgx9f9",
            shortcode = "DMF6uUgx9f9",
        )
        assertEquals(MediaType.VIDEO, info.mediaType)
        assertNotNull(info.hdVideoUrl)
        assertTrue(info.hdVideoUrl!!.startsWith("https://"))
        assertTrue(info.hdVideoUrl!!.contains("fbcdn"))
        assertNotNull(info.thumbnailUrl)
        assertTrue(info.thumbnailUrl!!.startsWith("https://"))
        assertTrue(info.title.orEmpty().contains("multi-GW clusters"))
    }

    @Test
    fun parsesPublicCarouselFixtureInOrder() {
        val html = fixture("threads_carousel_post.html")
        val info = ThreadsParser.parseHtml(
            htmlBody = html,
            sourceUrl = "https://www.threads.net/@zuck/post/DhD-7YKEjlC",
            shortcode = "DhD-7YKEjlC",
        )
        assertEquals(MediaType.ALBUM, info.mediaType)
        assertEquals(3, info.albumItems.size)
        assertTrue(info.albumItems.all { it.mediaType == MediaType.PHOTO })
        assertEquals(3, info.photoUrls.size)
        assertEquals(3, info.albumItems.map { it.url }.toSet().size)
        assertTrue(info.title.orEmpty().contains("Welcome baby Leo"))
        assertNotNull(info.thumbnailUrl)
    }

    @Test
    fun loginWallIsPrivateOrDeleted() {
        try {
            ThreadsParser.parseHtml(
                htmlBody = "<html><body>Log in to continue</body></html>",
                sourceUrl = "https://www.threads.net/@user/post/abc",
                shortcode = "abc",
            )
            fail("Expected PRIVATE_OR_DELETED")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
            assertTrue(e.userMessage.contains("Threads"))
        }
    }
}
