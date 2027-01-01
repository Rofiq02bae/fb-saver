package com.app.statussaver.data.repository

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.utils.PlatformNet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class IgExtractorTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/$name"))
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    @Test
    fun mainLoginRedirectFallsBackOnceToReelEmbedVideo() {
        val requests = mutableListOf<String>()
        val loginHtml = fixture("ig_login_wall.html")
        val embedVideo = fixture("ig_embed_captioned_video.html")
        val info = IgExtractor.extract(
            rawUrl = "https://www.instagram.com/reel/DDrNmEpv3wn/?igsh=abc",
            fetch = { url ->
                requests.add(url)
                when (url) {
                    "https://www.instagram.com/reel/DDrNmEpv3wn/" -> PlatformNet.FetchResult(
                        loginHtml,
                        "https://www.instagram.com/accounts/login/?next=/reel/DDrNmEpv3wn/",
                    )
                    "https://www.instagram.com/reel/DDrNmEpv3wn/embed/captioned/" ->
                        PlatformNet.FetchResult(embedVideo, url)
                    else -> error("Unexpected URL: $url")
                }
            },
        )
        assertEquals(
            listOf(
                "https://www.instagram.com/reel/DDrNmEpv3wn/",
                "https://www.instagram.com/reel/DDrNmEpv3wn/embed/captioned/",
            ),
            requests,
        )
        assertEquals(MediaType.REEL, info.mediaType)
        assertEquals(
            "https://scontent.cdninstagram.com/v/t51/embed-video.mp4?efg=abc&_nc_cat=1&ccb=1-7",
            info.hdVideoUrl,
        )
        assertEquals(
            "https://scontent.cdninstagram.com/v/t51/embed-thumb.jpg?stp=dst-jpg&_nc_cat=1&ccb=1-7",
            info.thumbnailUrl,
        )
        assertEquals("Contoh Reel publik untuk fixture embed", info.title)
    }

    @Test
    fun mainLoginWallHtmlFallsBackOnceToPostEmbedImage() {
        val requests = mutableListOf<String>()
        val loginHtml = fixture("ig_login_wall.html")
        val embedImage = fixture("ig_embed_captioned_image.html")
        val postUrl = "https://www.instagram.com/p/Dg1WsrTEQu/"
        val info = IgExtractor.extract(
            rawUrl = postUrl,
            fetch = { url ->
                requests.add(url)
                when (url) {
                    postUrl -> PlatformNet.FetchResult(loginHtml, postUrl)
                    "https://www.instagram.com/p/Dg1WsrTEQu/embed/captioned/" ->
                        PlatformNet.FetchResult(embedImage, url)
                    else -> error("Unexpected URL: $url")
                }
            },
        )
        assertEquals(
            listOf(
                postUrl,
                "https://www.instagram.com/p/Dg1WsrTEQu/embed/captioned/",
            ),
            requests,
        )
        assertEquals(MediaType.PHOTO, info.mediaType)
        assertEquals(
            listOf(
                "https://scontent.cdninstagram.com/v/t51/embed-photo.jpg?stp=dst-jpg&_nc_cat=2&ccb=1-7",
            ),
            info.photoUrls,
        )
        assertEquals("Contoh foto publik untuk fixture embed", info.title)
    }

    @Test
    fun mainPageWithMediaDoesNotRequestEmbed() {
        val requests = mutableListOf<String>()
        val html = fixture("ig_reel_video_post.html")
        val reelUrl = "https://www.instagram.com/reel/DDrNmEpv3wn/"
        val info = IgExtractor.extract(
            rawUrl = reelUrl,
            fetch = { url ->
                requests.add(url)
                PlatformNet.FetchResult(html, reelUrl)
            },
        )
        assertEquals(listOf(reelUrl), requests)
        assertEquals(MediaType.REEL, info.mediaType)
        assertTrue(info.hdVideoUrl!!.startsWith("https://"))
    }

    @Test
    fun embedLoginWallReturnsHonestPrivateMessageWithExactlyOneFallback() {
        val requests = mutableListOf<String>()
        val loginHtml = fixture("ig_login_wall.html")
        val embedLoginHtml = fixture("ig_embed_captioned_login_wall.html")
        val postUrl = "https://www.instagram.com/p/Dg1WsrTEQu/"
        try {
            IgExtractor.extract(
                rawUrl = postUrl,
                fetch = { url ->
                    requests.add(url)
                    when (url) {
                        postUrl -> PlatformNet.FetchResult(
                            loginHtml,
                            "https://www.instagram.com/accounts/login/?next=/p/Dg1WsrTEQu/",
                        )
                        "https://www.instagram.com/p/Dg1WsrTEQu/embed/captioned/" ->
                            PlatformNet.FetchResult(embedLoginHtml, url)
                        else -> error("Unexpected URL: $url")
                    }
                },
            )
            fail("Expected PRIVATE_OR_DELETED when embed also hits login wall")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
            assertEquals(
                "Postingan Instagram ini bersifat pribadi, memerlukan login, atau sudah dihapus.",
                e.userMessage,
            )
        }
        assertEquals(
            listOf(
                postUrl,
                "https://www.instagram.com/p/Dg1WsrTEQu/embed/captioned/",
            ),
            requests,
        )
    }

    @Test
    fun embedRedirectToLoginReturnsHonestPrivateMessage() {
        val requests = mutableListOf<String>()
        val loginHtml = fixture("ig_login_wall.html")
        val postUrl = "https://www.instagram.com/p/Dg1WsrTEQu/"
        try {
            IgExtractor.extract(
                rawUrl = postUrl,
                fetch = { url ->
                    requests.add(url)
                    when (url) {
                        postUrl -> PlatformNet.FetchResult(
                            loginHtml,
                            "https://www.instagram.com/accounts/login/?next=/p/Dg1WsrTEQu/",
                        )
                        else -> PlatformNet.FetchResult(
                            loginHtml,
                            "https://www.instagram.com/accounts/login/?next=/p/Dg1WsrTEQu/embed/captioned/",
                        )
                    }
                },
            )
            fail("Expected PRIVATE_OR_DELETED when embed redirects to login")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
            assertEquals(
                "Postingan Instagram ini bersifat pribadi, memerlukan login, atau sudah dihapus.",
                e.userMessage,
            )
        }
        assertEquals(2, requests.size)
    }
}
