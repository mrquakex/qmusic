package com.qmusic.ui

import com.qmusic.ui.videos.MovieEpisode
import com.qmusic.ui.videos.savedMovieEpisode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MovieResumeSelectionTest {
    @Test
    fun remembersDizilabEpisodeWhenItsSlugChanges() {
        val old = "https://dizilab.cc/bolum/reacher-4-sezon-1-bolum-old-21392/"
        val newer = "https://dizilab.cc/bolum/reacher-4-sezon-1-bolum-new-21392/"
        val episode = MovieEpisode(4, 1, "1. Bölüm", newer)
        assertEquals(episode.copy(pageUrl = old), savedMovieEpisode(listOf(episode), old))
        assertNull(savedMovieEpisode(listOf(episode), "https://another.example/a-21392/"))
        assertNull(savedMovieEpisode(listOf(episode), null))
    }
}
