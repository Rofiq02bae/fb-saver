package com.app.statussaver.utils

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlatformUrlUtilsTest {
    @Test
    fun detectsAndNormalizesThreadsPost() {
        val raw = "https://www.threads.net/@zuck/post/DMF6uUgx9f9?igsh=abc"
        assertEquals(SupportedPlatform.THREADS, PlatformUrlUtils.detectPlatform(raw))
        val link = PlatformUrlUtils.parse("Lihat ini $raw keren")
        assertEquals(SupportedPlatform.THREADS, link.platform)
        assertEquals("DMF6uUgx9f9", link.id)
        assertEquals("https://www.threads.net/@zuck/post/DMF6uUgx9f9", link.url)
        assertEquals(MediaType.UNKNOWN, link.mediaHint)

        val fromCom = PlatformUrlUtils.parse("https://threads.com/@zuck/post/DMF6uUgx9f9")
        assertEquals("https://www.threads.net/@zuck/post/DMF6uUgx9f9", fromCom.url)
    }

    @Test
    fun acceptsThreadsShareLinkAndBuildsEmbedUrlFromCanonical() {
        val share = PlatformUrlUtils.parse("https://www.threads.com/share/DMF6uUgx9f9?igsh=abc")
        assertEquals(SupportedPlatform.THREADS, share.platform)
        assertEquals("DMF6uUgx9f9", share.id)
        assertEquals("https://www.threads.net/share/DMF6uUgx9f9", share.url)
        assertTrue(PlatformUrlUtils.isThreadsPostUrl(share.url))
        assertEquals(
            false,
            PlatformUrlUtils.isThreadsCanonicalPostUrl("https://www.threads.net/share/DMF6uUgx9f9"),
        )
        assertEquals(
            "https://www.threads.net/@zuck/post/DMF6uUgx9f9/embed",
            PlatformUrlUtils.threadsEmbedUrl(
                "https://www.threads.net/@zuck/post/DMF6uUgx9f9?igsh=abc",
            ),
        )
        assertEquals(
            "https://www.threads.net/t/DMF6uUgx9f9/embed",
            PlatformUrlUtils.threadsEmbedUrl("https://www.threads.com/t/DMF6uUgx9f9/"),
        )
        assertEquals(
            null,
            PlatformUrlUtils.threadsEmbedUrl("https://www.threads.net/share/DMF6uUgx9f9"),
        )
    }

    @Test
    fun buildsInstagramEmbedUrlForPostAndReel() {
        val post = PlatformUrlUtils.parse("https://www.instagram.com/p/C3xroZhsXsN/")
        assertEquals(
            "https://www.instagram.com/p/C3xroZhsXsN/embed/captioned/",
            PlatformUrlUtils.instagramEmbedUrl(post),
        )
        val reel = PlatformUrlUtils.parse("https://www.instagram.com/reel/DDrNmEpv3wn/")
        assertEquals(
            "https://www.instagram.com/reel/DDrNmEpv3wn/embed/captioned/",
            PlatformUrlUtils.instagramEmbedUrl(reel),
        )
    }

    @Test
    fun detectsInstagramPostAndReel() {
        assertEquals(
            SupportedPlatform.INSTAGRAM,
            PlatformUrlUtils.detectPlatform("https://www.instagram.com/p/C3xroZhsXsN/?igsh=xyz"),
        )
        val post = PlatformUrlUtils.parse("https://www.instagram.com/p/C3xroZhsXsN/?igsh=xyz")
        assertEquals("C3xroZhsXsN", post.id)
        assertEquals("https://www.instagram.com/p/C3xroZhsXsN/", post.url)
        assertEquals(MediaType.UNKNOWN, post.mediaHint)

        val reel = PlatformUrlUtils.parse("https://instagram.com/reel/DDrNmEpv3wn/?igsh=1")
        assertEquals("DDrNmEpv3wn", reel.id)
        assertEquals("https://www.instagram.com/reel/DDrNmEpv3wn/", reel.url)
        assertEquals(MediaType.REEL, reel.mediaHint)

        val reels = PlatformUrlUtils.parse("https://www.instagram.com/reels/DDrNmEpv3wn/")
        assertEquals("https://www.instagram.com/reel/DDrNmEpv3wn/", reels.url)
        assertEquals(MediaType.REEL, reels.mediaHint)
    }

    @Test
    fun detectsXAndTwitterStatus() {
        val x = PlatformUrlUtils.parse("https://x.com/NASA/status/1882872996031066248?s=20")
        assertEquals(SupportedPlatform.X, x.platform)
        assertEquals("1882872996031066248", x.id)
        assertEquals("https://x.com/NASA/status/1882872996031066248", x.url)

        val twitter = PlatformUrlUtils.parse("https://twitter.com/NASA/status/1882872996031066248/video/1")
        assertEquals("https://x.com/NASA/status/1882872996031066248", twitter.url)

        val web = PlatformUrlUtils.parse("https://x.com/i/web/status/20")
        assertEquals("20", web.id)
        assertEquals("https://x.com/i/web/status/20", web.url)
    }

    @Test
    fun facebookLinksAreDelegatedToExistingFbFlow() {
        val raw = "https://www.facebook.com/watch/?v=123456"
        assertEquals(SupportedPlatform.FACEBOOK, PlatformUrlUtils.detectPlatform(raw))
        val link = PlatformUrlUtils.parse(raw)
        assertEquals(SupportedPlatform.FACEBOOK, link.platform)
    }

    @Test
    fun rejectsUnsupportedPathsWithClearErrors() {
        assertFailsWithType(FbErrorType.UNSUPPORTED_LINK) {
            PlatformUrlUtils.parse("https://www.instagram.com/stories/someone/123/")
        }
        assertFailsWithType(FbErrorType.UNSUPPORTED_LINK) {
            PlatformUrlUtils.parse("https://www.instagram.com/instagram/")
        }
        assertFailsWithType(FbErrorType.UNSUPPORTED_LINK) {
            PlatformUrlUtils.parse("https://x.com/NASA")
        }
        assertFailsWithType(FbErrorType.UNSUPPORTED_LINK) {
            PlatformUrlUtils.parse("https://www.threads.net/@zuck")
        }
    }

    @Test
    fun rejectsUnknownOrInvalidHosts() {
        assertEquals(SupportedPlatform.UNKNOWN, PlatformUrlUtils.detectPlatform("https://example.com/p/abc"))
        assertEquals(SupportedPlatform.UNKNOWN, PlatformUrlUtils.detectPlatform("bukan url"))
        assertFailsWithType(FbErrorType.INVALID_LINK) {
            PlatformUrlUtils.parse("https://example.com/p/abc")
        }
        assertFailsWithType(FbErrorType.INVALID_LINK) {
            PlatformUrlUtils.parse("")
        }
    }

    @Test
    fun customErrorMessageOnlyAffectsPlatformSpecificErrors() {
        val custom = FbSaverException(
            FbErrorType.PRIVATE_OR_DELETED,
            "detail",
            "Postingan Threads ini bersifat pribadi, memerlukan login, atau sudah dihapus.",
        )
        assertTrue(custom.userMessage.contains("Threads"))
        val default = FbSaverException(FbErrorType.PRIVATE_OR_DELETED, "detail")
        assertTrue(default.userMessage.contains("Postingan ini bersifat pribadi"))
    }

    private fun assertFailsWithType(type: FbErrorType, block: () -> Unit) {
        try {
            block()
            fail("Expected FbSaverException($type)")
        } catch (e: FbSaverException) {
            assertEquals(type, e.type)
            assertTrue(e.userMessage.isNotBlank())
        }
    }
}
