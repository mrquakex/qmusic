package com.qmusic.ui

import com.qmusic.ui.videos.PuhuSource
import com.qmusic.ui.videos.StarSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PuhuSourceTest {
    @Test
    fun readsTheSeriesListWithPostersFromNoscript() {
        val html = """
            <a href="/cirkin-detay" class="x"><span class="content-name">Çirkin</span><span><img alt="Çirkin" src="data:image/gif;base64,R0lG"/><noscript><img alt="Çirkin" src="https://img-puhutv.mncdn.com/mnresize/432/618/media/c.jpg"/></noscript></span></a>
            <a href="/hero-detay" class="y">no name here</a>
        """.trimIndent()
        val page = assertNotNull(PuhuSource.extractCatalogPage(html, "https://puhutv.com/dizi", "puhutv"))
        assertEquals(1, page.items.size)
        assertEquals("Çirkin", page.items[0].title)
        assertEquals("https://puhutv.com/cirkin-detay", page.items[0].pageUrl)
        assertEquals("https://img-puhutv.mncdn.com/mnresize/432/618/media/c.jpg", page.items[0].poster)
    }

    @Test
    fun findsAnEpisodesVideoIdAndNumber() {
        val html = """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"episodes":{"data":{"episodes":[{"slug":"a-7-bolum-izle","video_id":"PUHU_7"},{"slug":"a-8-bolum-izle","video_id":"PUHU_8"}]}}}}}</script>"""
        val props = assertNotNull(PuhuSource.pageProps(html))
        assertEquals("PUHU_8", PuhuSource.videoIdFor(props, "a-8-bolum-izle"))
        assertEquals(null, PuhuSource.videoIdFor(props, "a-9-bolum-izle"))
        assertEquals(8, PuhuSource.episodeNumber("baskalarinin-hayati-8-bolum-izle"))
    }

    @Test
    fun readsThePuhuHlsFromTheDogusAnswer() {
        val json = """{"data":{"flavors":{"0":{"file_url_1":"https:\/\/puhu-p3.mncdn.com\/smil:a.smil\/playlist.m3u8?st=x&e=1&r=2"}}}}"""
        assertEquals("https://puhu-p3.mncdn.com/smil:a.smil/playlist.m3u8?st=x&e=1&r=2", StarSource.parseDygVideoHls(json))
    }
}
