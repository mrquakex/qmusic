package com.qmusic.ui

import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.videos.MovieHtmlParser
import com.qmusic.ui.videos.ScraperFetcher
import com.qmusic.ui.videos.ScraperResponse
import com.qmusic.ui.videos.expandGenericHls
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A site's short "this episode cannot be played right now" clip is not taken for the film. */
class StandInClipTest {

    private fun media(seconds: Int, segment: Int = 6): String = buildString {
        append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:$segment\n#EXT-X-PLAYLIST-TYPE:VOD\n")
        var left = seconds
        var i = 0
        while (left > 0) {
            val d = minOf(segment, left)
            append("#EXTINF:$d.000,\nseg$i.ts\n")
            left -= d
            i++
        }
        append("#EXT-X-ENDLIST\n")
    }

    private fun master(variantUrl: String) =
        "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=1280x720\n$variantUrl\n"

    private fun hls(url: String, body: String) = ScraperResponse(url, body, "application/vnd.apple.mpegurl")

    private fun web(pages: Map<String, String>): ScraperFetcher = { url, _, _ -> pages[url]?.let { hls(url, it) } }

    private fun stream(url: String) = VideoQuality(height = 1080, fps = 30, videoUrl = url, audioUrl = null)

    @Test
    fun measuresAFinishedMediaPlaylist() {
        assertEquals(30_000L, MovieHtmlParser.hlsMediaDurationMs(media(30)))
        assertEquals(2_700_000L, MovieHtmlParser.hlsMediaDurationMs(media(45 * 60)))
        // A master playlist and a live one have no length of their own.
        assertNull(MovieHtmlParser.hlsMediaDurationMs(master("https://cdn.test/v.m3u8")))
        assertNull(MovieHtmlParser.hlsMediaDurationMs("#EXTM3U\n#EXTINF:6.0,\na.ts\n#EXTINF:6.0,\nb.ts\n"))
    }

    @Test
    fun twoMinutesOrLessIsAStandIn() {
        assertTrue(MovieHtmlParser.isStandInLength(30_000L))
        assertTrue(MovieHtmlParser.isStandInLength(120_000L))
        assertFalse(MovieHtmlParser.isStandInLength(121_000L))
        assertFalse(MovieHtmlParser.isStandInLength(0L))
        assertFalse(MovieHtmlParser.isStandInLength(null))
    }

    @Test
    fun skipsTheStandInAndTakesTheNextPlayer() = runTest {
        val fetch = web(
            mapOf(
                "https://a.test/master.m3u8" to master("https://a.test/720.m3u8"),
                "https://a.test/720.m3u8" to media(30),
                "https://b.test/master.m3u8" to master("https://b.test/720.m3u8"),
                "https://b.test/720.m3u8" to media(50 * 60),
            ),
        )
        val result = expandGenericHls(listOf(stream("https://a.test/master.m3u8"), stream("https://b.test/master.m3u8")), fetch)
        assertFalse(result.placeholderOnly)
        assertEquals(listOf("https://b.test/720.m3u8"), result.streams.map { it.videoUrl })
    }

    @Test
    fun onlyStandInsLeavesNothingToPlay() = runTest {
        val fetch = web(
            mapOf(
                "https://a.test/master.m3u8" to master("https://a.test/720.m3u8"),
                "https://a.test/720.m3u8" to media(30),
            ),
        )
        val result = expandGenericHls(listOf(stream("https://a.test/master.m3u8")), fetch)
        assertTrue(result.placeholderOnly)
        assertTrue(result.streams.isEmpty())
    }

    @Test
    fun aRealFilmIsExpandedAsBefore() = runTest {
        val fetch = web(
            mapOf(
                "https://a.test/master.m3u8" to master("https://a.test/720.m3u8"),
                "https://a.test/720.m3u8" to media(95 * 60),
            ),
        )
        val result = expandGenericHls(listOf(stream("https://a.test/master.m3u8"), stream("https://c.test/film.mp4")), fetch)
        assertFalse(result.placeholderOnly)
        assertEquals(listOf("https://a.test/720.m3u8", "https://c.test/film.mp4"), result.streams.map { it.videoUrl })
    }
}
