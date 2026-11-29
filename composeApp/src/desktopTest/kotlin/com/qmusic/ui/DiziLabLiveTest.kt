package com.qmusic.ui

import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.fetchMovieCatalog
import com.qmusic.ui.videos.resolveExternalMovie
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DiziLabLiveTest {
    @Test
    fun findsAndResolvesReacher() = runBlocking {
        if (System.getenv("NUVELO_LIVE") != "1") return@runBlocking
        val source = MovieSource(id = "dizilab", name = "Dizilab", baseUrl = "https://dizilab.cc", catalogPath = "/diziler/")
        val results = fetchMovieCatalog(source, "reacher").getOrThrow()
        val card = assertNotNull(results.items.firstOrNull { it.title.equals("Reacher", true) })
        val show = resolveExternalMovie(card.pageUrl).getOrThrow()
        assertTrue(show.seasons.contains(4), "4th season must be listed")
        val fourth = assertNotNull(show.episodes.firstOrNull { it.season == 4 && it.episode == 1 })
        val episode = resolveExternalMovie(fourth.pageUrl).getOrThrow()
        assertTrue(episode.streams.isNotEmpty(), "episode must expose a stream")
        assertTrue(episode.captions.any { it.language == "tr" }, "Turkish captions must be available")
        println("DIZILAB LIVE: seasons=${show.seasons}, episodes=${show.episodes.size}, streams=${episode.streams.map { it.height }}, audio=${episode.audioTracks.size}, subtitles=${episode.captions.size}")
    }
}
