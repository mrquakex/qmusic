package com.qmusic.ui

import com.qmusic.ui.videos.DiziLabSource
import com.qmusic.ui.videos.ScraperResponse
import com.qmusic.ui.videos.resolveDiziLabStreamOrNull
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DiziLabSourceTest {
    @Test
    fun selectsTheCorrectEpisodeDespiteChangingSlugAndReadsPlayer() = runTest {
        val series = "https://dizilab.cc/dizi/reacher-rand-8805/"
        val current = "https://dizilab.cc/bolum/reacher-4-sezon-1-bolum-old-21392/"
        val changing = "https://dizilab.cc/bolum/reacher-4-sezon-1-bolum-new-21392/"
        val one = "https://dizilab.cc/bolum/reacher-1-sezon-1-bolum-abc-21365/"
        val episodeHtml = """<a href="$series">Series</a><iframe src="https://player.test/embed"></iframe>"""
        val seriesHtml = """<title>Reacher izle</title><a href="$one">1</a><a href="$changing">4</a><a href="$changing">duplicate</a>"""
        val player = """<script>window.NP_CONFIG = {"sources":[{"master":"https://player.test/master.m3u8"}],"subtitles":[{"lang":"tr","label":"Türkçe","url":"/tr.vtt"}]};</script>"""
        val playlist = "#EXTM3U\n#EXTINF:200,\nsegment.ts\n#EXT-X-ENDLIST"
        val pages = mapOf(series to seriesHtml, "https://player.test/embed" to player, "https://player.test/master.m3u8" to playlist)
        val result = assertNotNull(resolveDiziLabStreamOrNull(current, episodeHtml, emptyMap()) { url, _, _ ->
            pages[url]?.let { ScraperResponse(url, it, "text/html") }
        })
        assertEquals(listOf(1, 4), result.seasons)
        assertEquals(2, result.episodes.size)
        assertEquals(current, result.activeEpisodeUrl)
        assertEquals(current, result.episodes.last().pageUrl)
        assertTrue(result.streams.isNotEmpty())
        assertEquals("https://player.test/tr.vtt", result.captions.single().url)
    }

    @Test
    fun recognisesOnlyTheSourceDomain() {
        assertTrue(DiziLabSource.isPage("https://dizilab.cc/dizi/a/"))
        assertTrue(!DiziLabSource.isPage("https://dizilab.cc.evil.example/dizi/a/"))
    }
}
