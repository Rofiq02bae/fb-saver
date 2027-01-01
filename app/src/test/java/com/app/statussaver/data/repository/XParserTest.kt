package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class XParserTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/$name"))
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    @Test
    fun parsesEmbeddedExtendedEntitiesVideoFixtureAndPicksHighestBitrate() {
        val html = fixture("x_embedded_video_status.html")
        val info = XParser.parseHtml(
            htmlBody = html,
            sourceUrl = "https://x.com/example/status/1",
            tweetId = "1",
        )
        assertEquals(MediaType.VIDEO, info.mediaType)
        assertEquals("https://video.twimg.com/ext_tw_video/1/pu/vid/high.mp4", info.hdVideoUrl)
        assertEquals("https://video.twimg.com/ext_tw_video/1/pu/vid/low.mp4", info.sdVideoUrl)
        assertEquals(
            "https://pbs.twimg.com/ext_tw_video_thumb/1/pu/img/thumb.jpg",
            info.thumbnailUrl,
        )
        assertTrue(info.title.orEmpty().contains("Test video post"))
    }

    @Test
    fun parsesAnimatedGifAsVideoUsingMp4Variant() {
        val html = """
            <html><script>
            window.__INITIAL_STATE__={"legacy":{"full_text":"GIF post","extended_entities":{"media":[{"type":"animated_gif","media_url_https":"https://pbs.twimg.com/tweet_video_thumb/a.jpg","video_info":{"variants":[{"bitrate":0,"content_type":"video/mp4","url":"https://video.twimg.com/tweet_video/a.mp4"}]}}]}}}
            </script></html>
        """.trimIndent()
        val info = XParser.parseHtml(html, "https://x.com/example/status/2", "2")
        assertEquals(MediaType.VIDEO, info.mediaType)
        assertEquals("https://video.twimg.com/tweet_video/a.mp4", info.hdVideoUrl)
        assertNull(info.sdVideoUrl)
        assertEquals("GIF post", info.title)
    }

    @Test
    fun parsesPhotoAlbumWithFullResolutionNameOrig() {
        val html = """
            <html><script>
            window.__INITIAL_STATE__={"legacy":{"full_text":"Two photos","extended_entities":{"media":[{"type":"photo","media_url_https":"https://pbs.twimg.com/media/one.jpg?name=small"},{"type":"photo","media_url_https":"https://pbs.twimg.com/media/two.jpg"}]}}}
            </script></html>
        """.trimIndent()
        val info = XParser.parseHtml(html, "https://x.com/example/status/3", "3")
        assertEquals(MediaType.ALBUM, info.mediaType)
        assertEquals(2, info.albumItems.size)
        assertEquals(
            listOf(
                "https://pbs.twimg.com/media/one.jpg?name=orig",
                "https://pbs.twimg.com/media/two.jpg?name=orig",
            ),
            info.photoUrls,
        )
    }

    @Test
    fun parsesRealArchivedPublicPhotoPostFixture() {
        val html = fixture("x_archived_photo_post.html")
        val info = XParser.parseHtml(
            htmlBody = html,
            sourceUrl = "https://twitter.com/SpaceX/status/1017807493311811584",
            tweetId = "1017807493311811584",
        )
        assertEquals(MediaType.PHOTO, info.mediaType)
        assertEquals(
            "https://pbs.twimg.com/media/Dh_2cclVQAAMg4E.jpg?name=orig",
            info.photoUrls.single(),
        )
        assertTrue(!info.title.isNullOrBlank())
    }

    @Test
    fun realLiveJsShellReportsFormatChangedWithoutUsingLoginOrCookies() {
        val html = fixture("x_js_shell.html")
        try {
            XParser.parseHtml(
                htmlBody = html,
                sourceUrl = "https://x.com/NASA/status/1882872996031066248",
                tweetId = "1882872996031066248",
            )
            fail("Expected FORMAT_CHANGED for JS-only shell")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.FORMAT_CHANGED, e.type)
            assertTrue(e.userMessage.contains("X"))
        }
    }

    @Test
    fun unavailableMarkerIsPrivateOrDeleted() {
        try {
            XParser.parseHtml(
                htmlBody = "<html><body><h1>This post is unavailable</h1></body></html>",
                sourceUrl = "https://x.com/example/status/4",
                tweetId = "4",
            )
            fail("Expected PRIVATE_OR_DELETED")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
            assertTrue(e.userMessage.contains("X"))
        }
    }
}
