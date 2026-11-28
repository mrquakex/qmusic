package com.qmusic.ui

import com.qmusic.ui.videos.MovieHtmlParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Episode pages that only embed the channel's YouTube upload (Dizidad shows tabii's first episodes this way). */
class YouTubeEmbedTest {

    @Test
    fun findsTheEmbeddedYouTubeVideo() {
        val page = """<div class="video"><iframe width="1280" height="720" src="https://www.youtube.com/embed/fPEmBg3tTPM" frameborder="0" allowfullscreen></iframe></div>"""
        assertEquals("fPEmBg3tTPM", MovieHtmlParser.extractYouTubeEmbedId(page))
    }

    @Test
    fun acceptsNoCookieEmbedsWithOptions() {
        val page = """<iframe src='https://www.youtube-nocookie.com/embed/AbC_12-xYz9?autoplay=1&rel=0'></iframe>"""
        assertEquals("AbC_12-xYz9", MovieHtmlParser.extractYouTubeEmbedId(page))
    }

    @Test
    fun ignoresThePlayerIframeAndLinksOutsideIframes() {
        val page = """<a href="https://www.youtube.com/watch?v=fPEmBg3tTPM">fragman</a>
            <iframe title="Video oynatıcı" src="https://hdstreamable.com/tv/video/fad81a058424bc838f04871017bd142b"></iframe>"""
        assertNull(MovieHtmlParser.extractYouTubeEmbedId(page))
    }
}
