package com.qmusic.ui

import com.qmusic.ui.videos.resolveExternalMovie
import kotlinx.coroutines.runBlocking
import kotlin.test.Test

/**
 * A look at what the real resolvers make of live pages: runs only when NUVELO_LIVE=1 (and the pages to look at are
 * given in NUVELO_URLS, comma separated), so the ordinary test run never touches the network.
 */
class LiveSourceProbeTest {
    @Test
    fun resolvesLivePages() = runBlocking {
        if (System.getenv("NUVELO_LIVE") != "1") return@runBlocking
        val urls = (System.getenv("NUVELO_URLS") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        for (url in urls) {
            println("PROBE ==== $url")
            val result = resolveExternalMovie(url)
            val r = result.getOrNull()
            if (r == null) {
                println("PROBE   failed: ${result.exceptionOrNull()}")
                continue
            }
            println("PROBE   title=${r.title} year=${r.year} rating=${r.rating}")
            println("PROBE   seasons=${r.seasons} episodes=${r.episodes.size} first=${r.episodes.firstOrNull()?.pageUrl} last=${r.episodes.lastOrNull()?.pageUrl}")
            println("PROBE   active=${r.activeEpisodeUrl} seriesUrl=${r.seriesUrl}")
            println("PROBE   streams=${r.streams.map { it.height }} youtubeId=${r.youtubeId} unavailable=${r.unavailable}")
            println("PROBE   synopsis=${r.synopsis?.take(90)}")
        }
    }
}
