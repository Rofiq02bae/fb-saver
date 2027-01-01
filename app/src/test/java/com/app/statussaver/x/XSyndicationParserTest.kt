package com.app.statussaver.x

import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class XSyndicationParserTest {

    private fun readFixture(name: String): String =
        requireNotNull(javaClass.classLoader?.getResourceAsStream("fixtures/$name")) {
            "Fixture tidak ditemukan: $name"
        }.bufferedReader().use { it.readText() }

    @Test
    fun getToken_matchesNodeJsVectorForId20() {
        // node -e "console.log(((Number('20') / 1e15) * Math.PI).toString(36).replace(/(0+|\.)/g, ''))"
        assertEquals("6dq1a2xwd93", XSyndicationToken.getToken("20"))
    }

    @Test
    fun getToken_matchesNodeJsForLongTweetIds() {
        // Dihitung offline dengan node -e (rumus react-tweet) dari ID numerik.
        assertEquals("4kb7x3g2zj", XSyndicationToken.getToken("1882872996031066248"))
        assertEquals("4d2v7cbm2xj", XSyndicationToken.getToken("1800000000000000001"))
        assertEquals("2gtjbczh8sl", XSyndicationToken.getToken("1017807493311811584"))
    }

    @Test
    fun getToken_rejectsZeroAndDotAndBuildsEndpointUrl() {
        val token = XSyndicationToken.getToken("20")
        assertEquals("6dq1a2xwd93", token)
        assertFalse(token.contains('0'))
        assertFalse(token.contains('.'))
        assertEquals(
            "https://cdn.syndication.twimg.com/tweet-result?id=20&token=6dq1a2xwd93&lang=en",
            XSyndicationToken.buildEndpointUrl("20"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun getToken_rejectsNonNumericId() {
        XSyndicationToken.getToken("abc123")
    }

    @Test(expected = IllegalArgumentException::class)
    fun getToken_rejectsTooLongId() {
        XSyndicationToken.getToken("1".repeat(41))
    }

    @Test
    fun parse_picksHighestBitrateMp4AndIgnoresHls() {
        val result = XSyndicationParser.parse(readFixture("x_syndication_video.json"))
        assertTrue(result is XSyndicationResult.VideoFound)
        val found = result as XSyndicationResult.VideoFound
        assertFalse(found.fromQuotedTweet)
        assertEquals(2176000L, found.bestVariant.bitrate)
        assertEquals(
            "https://video.twimg.com/ext_tw_video/1/pu/vid/1280x720/high.mp4",
            found.bestVariant.url,
        )
        assertEquals(2, found.mp4Variants.size)
        assertEquals("Contoh video publik", found.text)
    }

    @Test
    fun parse_fallsBackToQuotedTweetVideoAndHandlesZeroBitrateGif() {
        val result = XSyndicationParser.parse(readFixture("x_syndication_quoted_video.json"))
        assertTrue(result is XSyndicationResult.VideoFound)
        val found = result as XSyndicationResult.VideoFound
        assertTrue(found.fromQuotedTweet)
        assertEquals(0L, found.bestVariant.bitrate)
        assertEquals(
            "https://video.twimg.com/tweet_video/sample_gif.mp4",
            found.bestVariant.url,
        )
    }

    @Test
    fun parse_detectsTombstone() {
        val result = XSyndicationParser.parse(readFixture("x_syndication_tombstone.json"))
        assertEquals(XSyndicationResult.Tombstone, result)
    }

    @Test
    fun parse_detectsEmptyObjectAsNotFound() {
        val result = XSyndicationParser.parse(readFixture("x_syndication_empty.json"))
        assertEquals(XSyndicationResult.NotFound, result)
    }

    @Test
    fun parse_detectsPhotoOnlyResponseAsNoVideoMedia() {
        val result = XSyndicationParser.parse(readFixture("x_syndication_photo.json"))
        assertEquals(XSyndicationResult.NoVideoMedia, result)
    }

    @Test
    fun toMediaInfo_mapsVideoFixtureToFbMediaWithHdAndSd() {
        val info = XSyndicationParser.toMediaInfo(
            readFixture("x_syndication_video.json"),
            "https://x.com/example/status/1800000000000000001",
        )
        assertEquals(MediaType.VIDEO, info.mediaType)
        assertEquals(
            "https://video.twimg.com/ext_tw_video/1/pu/vid/1280x720/high.mp4",
            info.hdVideoUrl,
        )
        assertEquals(
            "https://video.twimg.com/ext_tw_video/1/pu/vid/480x270/low.mp4",
            info.sdVideoUrl,
        )
        assertEquals("Contoh video publik", info.title)
    }

    @Test
    fun toMediaInfo_mapsQuotedGifToSingleMp4Video() {
        val info = XSyndicationParser.toMediaInfo(
            readFixture("x_syndication_quoted_video.json"),
            "https://x.com/example/status/1800000000000000002",
        )
        assertEquals(MediaType.VIDEO, info.mediaType)
        assertEquals("https://video.twimg.com/tweet_video/sample_gif.mp4", info.hdVideoUrl)
        assertNull(info.sdVideoUrl)
        assertEquals("Mengutip post dengan video", info.title)
    }

    @Test
    fun toMediaInfo_mapsPhotoAlbumFullResolution() {
        val info = XSyndicationParser.toMediaInfo(
            readFixture("x_syndication_photo.json"),
            "https://x.com/example/status/1800000000000000003",
        )
        assertEquals(MediaType.ALBUM, info.mediaType)
        assertEquals(2, info.albumItems.size)
        assertEquals(
            listOf(
                "https://pbs.twimg.com/media/photo_one.jpg?name=orig",
                "https://pbs.twimg.com/media/photo_two.jpg?name=orig",
            ),
            info.photoUrls,
        )
        assertEquals("Dua foto publik", info.title)
    }

    @Test
    fun toMediaInfo_tombstoneAndEmptyAreHonestPrivateOrDeleted() {
        for (fixtureName in listOf("x_syndication_tombstone.json", "x_syndication_empty.json")) {
            try {
                XSyndicationParser.toMediaInfo(
                    readFixture(fixtureName),
                    "https://x.com/example/status/4",
                )
                fail("Expected PRIVATE_OR_DELETED for $fixtureName")
            } catch (e: FbSaverException) {
                assertEquals(FbErrorType.PRIVATE_OR_DELETED, e.type)
                assertTrue(e.userMessage.contains("X"))
                assertTrue(e.userMessage.contains("tidak tersedia"))
            }
        }
    }

    @Test
    fun toMediaInfo_textOnlyTweetIsClearFormatChanged() {
        val json = """{"__typename":"Tweet","id_str":"5","text":"Tanpa media"}"""
        try {
            XSyndicationParser.toMediaInfo(json, "https://x.com/example/status/5")
            fail("Expected FORMAT_CHANGED for text-only tweet")
        } catch (e: FbSaverException) {
            assertEquals(FbErrorType.FORMAT_CHANGED, e.type)
            assertTrue(e.userMessage.contains("tidak memiliki foto atau video"))
        }
    }
}
