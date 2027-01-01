package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class IgParserTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/$name"))
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    @Test
    fun parsesPublicReelVideoFixture() {
        val html = fixture("ig_reel_video_post.html")
        val info = IgParser.parseHtml(
            htmlBody = html,
            sourceUrl = "https://www.instagram.com/misscharm.tv/reel/DDrNmEpv3wn/",
            shortcode = "DDrNmEpv3wn",
            hintedType = MediaType.REEL,
        )
        assertEquals(MediaType.REEL, info.mediaType)
        assertNotNull(info.hdVideoUrl)
        assertTrue(info.hdVideoUrl!!.startsWith("https://"))
        assertTrue(info.hdVideoUrl!!.contains("fbcdn"))
        assertNotNull(info.thumbnailUrl)
        assertTrue(info.title.orEmpty().contains("Korean luxury"))
    }

    @Test
    fun parsesPublicCarouselFixtureAllSlidesInOrder() {
        val html = fixture("ig_carousel_post.html")
        val info = IgParser.parseHtml(
            htmlBody = html,
            sourceUrl = "https://www.instagram.com/p/Dhfqr25mkzK/",
            shortcode = "Dhfqr25mkzK",
        )
        assertEquals(MediaType.ALBUM, info.mediaType)
        assertEquals(2, info.albumItems.size)
        assertEquals(2, info.photoUrls.size)
        assertEquals(2, info.albumItems.map { it.url }.toSet().size)
        assertTrue(info.albumItems.all { it.mediaType == MediaType.PHOTO && it.url.startsWith("https://") })
        assertTrue(info.title.orEmpty().contains("2 years later"))
    }

    @Test
    fun parsesPublicSinglePhotoFixture() {
        val html = fixture("ig_photo_post.html")
        val info = IgParser.parseHtml(
            htmlBody = html,
            sourceUrl = "https://www.instagram.com/p/C3xroZhsXsN/",
            shortcode = "C3xroZhsXsN",
        )
        assertEquals(MediaType.PHOTO, info.mediaType)
        assertEquals(1, info.photoUrls.size)
        assertTrue(info.photoUrls.single().startsWith("https://"))
        assertNotNull(info.thumbnailUrl)
        assertNotNull(info.title)
    }

    @Test
    fun loginWallOrPageWithoutMediaIsPrivateOrDeleted() {
        val html = fixture("ig_login_wall.html")
        try {
            IgParser.parseHtml(
                htmlBody = html,
                sourceUrl = "https://www.instagram.com/p/Dg1WsrTEQu/",
                shortcode = "Dg1WsrTEQu",
            )
            fail("Expected PRIVATE_OR_DELETED")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
            assertTrue(e.userMessage.contains("Instagram"))
        }

        try {
            IgParser.parseHtml(
                htmlBody = "",
                sourceUrl = "https://www.instagram.com/p/abc/",
                shortcode = "abc",
            )
            fail("Expected PRIVATE_OR_DELETED for empty HTML")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
        }
    }

    @Test
    fun supportsLegacyVideoUrlDisplayUrlAndSidecarEdgesFormat() {
        val legacyVideo = """
            <html><head>
            <meta property="og:url" content="https://www.instagram.com/p/LEGACY1/">
            <meta property="og:video" content="https://scontent.cdninstagram.com/legacy.mp4">
            <meta property="og:image" content="https://scontent.cdninstagram.com/legacy.jpg">
            </head></html>
        """.trimIndent()
        val video = IgParser.parseHtml(
            legacyVideo,
            "https://www.instagram.com/p/LEGACY1/",
            "LEGACY1",
        )
        assertEquals(MediaType.VIDEO, video.mediaType)
        assertEquals("https://scontent.cdninstagram.com/legacy.mp4", video.hdVideoUrl)

        val legacyCarousel = """
            <html><script type="application/json">{"data":{"shortcode":"LEGACY2","display_url":"https://scontent.cdninstagram.com/cover.jpg","edge_sidecar_to_children":{"edges":[{"node":{"display_url":"https://scontent.cdninstagram.com/slide1.jpg","is_video":false}},{"node":{"display_url":"https://scontent.cdninstagram.com/slide2.jpg","is_video":false}}]}}}</script></html>
        """.trimIndent()
        val carousel = IgParser.parseHtml(
            legacyCarousel,
            "https://www.instagram.com/p/LEGACY2/",
            "LEGACY2",
        )
        assertEquals(MediaType.ALBUM, carousel.mediaType)
        assertEquals(
            listOf(
                "https://scontent.cdninstagram.com/slide1.jpg",
                "https://scontent.cdninstagram.com/slide2.jpg",
            ),
            carousel.photoUrls,
        )
    }
}
