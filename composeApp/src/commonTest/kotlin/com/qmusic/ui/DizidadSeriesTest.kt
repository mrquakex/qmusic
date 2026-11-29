package com.qmusic.ui

import com.qmusic.ui.videos.ScraperResponse
import com.qmusic.ui.videos.resolveDizidadStreamOrNull
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DizidadSeriesTest {
    private val seriesUrl = "https://www.dizidad.com/diziler/x-izle-full/"
    private fun ep(n: Int) = "https://www.dizidad.com/x-$n-bolum-izle/"

    /** A Dizidad series page: three episodes, and (as the real ones do) the show's trailer from YouTube. */
    private val seriesHtml = """
        <html><head><title>Taşacak Bu Deniz izle | DiziDAD</title></head><body>
        <div class="bolumust"><a href="${ep(1)}"><div class="baslik">Taşacak 1.Bölüm izle</div></a></div>
        <div class="bolumust"><a href="${ep(2)}"><div class="baslik">Taşacak 2.Bölüm izle</div></a></div>
        <div class="bolumust"><a href="${ep(3)}"><div class="baslik">Taşacak 3.Bölüm izle</div></a></div>
        <iframe src="https://www.youtube.com/embed/QwbAv4zQoX8"></iframe>
        </body></html>
    """.trimIndent()

    private val noPlayer = "<html><body>Bu bölüm yok</body></html>"
    private fun withYouTube(id: String) = """<html><body><iframe src="https://www.youtube.com/embed/$id"></iframe></body></html>"""

    private fun fetcher(pages: Map<String, String>): suspend (String, Map<String, String>, String?) -> ScraperResponse? =
        { url, _, _ -> pages[url]?.let { ScraperResponse(url, it, "text/html") } }

    private val noPost: suspend (String, Map<String, String>, Map<String, String>) -> ScraperResponse? = { _, _, _ -> null }

    @Test
    fun aSeriesWhoseEpisodesHaveNoPlayerKeepsItsListAndIsNotItsTrailer() = runTest {
        val r = assertNotNull(
            resolveDizidadStreamOrNull(
                seriesUrl, seriesHtml, emptyMap(),
                fetcher(mapOf(ep(1) to noPlayer, ep(2) to noPlayer, ep(3) to noPlayer)), noPost,
            ),
        )
        assertEquals(3, r.episodes.size)
        assertEquals(listOf(1), r.seasons)
        assertNull(r.youtubeId, "the series page's trailer must not play as the series")
        assertTrue(r.streams.isEmpty())
        assertTrue(r.unavailable)
    }

    @Test
    fun whenTheFirstEpisodeHasNoPlayerTheNewestOneIsTried() = runTest {
        val r = assertNotNull(
            resolveDizidadStreamOrNull(
                seriesUrl, seriesHtml, emptyMap(),
                fetcher(mapOf(ep(1) to noPlayer, ep(3) to withYouTube("abcdefghijk"))), noPost,
            ),
        )
        assertEquals("abcdefghijk", r.youtubeId)
        assertEquals(ep(3), r.activeEpisodeUrl)
        assertEquals(3, r.episodes.size)
        assertFalse(r.unavailable)
    }

    @Test
    fun theFirstEpisodeStillWinsWhenItPlays() = runTest {
        val r = assertNotNull(
            resolveDizidadStreamOrNull(
                seriesUrl, seriesHtml, emptyMap(),
                fetcher(mapOf(ep(1) to withYouTube("firstfirst1"), ep(3) to withYouTube("newestnewes"))), noPost,
            ),
        )
        assertEquals("firstfirst1", r.youtubeId)
        assertEquals(ep(1), r.activeEpisodeUrl)
    }

    @Test
    fun anEpisodePageWithNothingToPlayStillGivesNoAnswer() = runTest {
        val episodePage = """
            <html><head><title>Taşacak 5.Bölüm izle | DiziDAD</title></head><body>
            <div class="bolumust"><a href="${ep(1)}"><div class="baslik">Taşacak 1.Bölüm izle</div></a></div>
            </body></html>
        """.trimIndent()
        val r = resolveDizidadStreamOrNull(
            ep(5), episodePage, emptyMap(),
            fetcher(mapOf(ep(1) to noPlayer)), noPost,
        )
        assertNull(r)
    }
}
