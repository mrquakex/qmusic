package com.qmusic.ui

import com.qmusic.ui.videos.MovieHtmlParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Show TV's own site: series cards, search suggestions, the episode picker and the player's video address. */
class ShowTvSourceTest {

    private val base = "https://www.showtv.com.tr"

    @Test
    fun readsTheSeriesCards() {
        val html = """
            <a class="flex items-center" href="/dizi/tanitim/kizilcik-serbeti/2875">
              <img class="h-14 w-14" src="https://mo.ciner.com.tr/showtv/iu/400x400/kizilcik-serbeti.jpg?v=1" alt="Kızılcık Şerbeti" width="56">
              <span class="text-base font-semibold">Kızılcık Şerbeti</span>
            </a>
            <a href="/dizi/tanitim/cukur/2076"><img src="https://mo.ciner.com.tr/showtv/iu/400x400/cukur.jpg" alt="Çukur"></a>
            <a href="/dizi/tanitim/cukur/2076">Çukur</a>
            <a href="/diziler/arsivdeki-diziler">Arşivdeki Diziler</a>
        """.trimIndent()
        val page = assertNotNull(MovieHtmlParser.extractShowTvCatalogPage(html, "$base/diziler", "Show TV"))
        assertEquals(listOf("Kızılcık Şerbeti", "Çukur"), page.items.map { it.title })
        assertEquals("$base/dizi/tanitim/kizilcik-serbeti/2875", page.items[0].pageUrl)
        assertEquals(listOf("Arşivdeki Diziler"), page.genres.map { it.first })
    }

    @Test
    fun keepsOnlySeriesFromTheSearch() {
        val json = """{"items":[{"title":"Kızılcık Şerbeti Son Bölüm","url":"\/dizi\/tanitim\/kizilcik-serbeti\/2875","type":""},{"title":"Kızılcık Şerbeti Yeni Bölüm Fragmanı","url":"\/dizi\/fragman\/kizilcik-serbeti-149-bolum-fragmani\/136501","type":""}]}"""
        val cards = MovieHtmlParser.parseShowTvSearchJson(json, base, "Show TV", emptyMap())
        assertEquals(1, cards.size)
        assertEquals("Kızılcık Şerbeti", cards[0].title)
        assertEquals("$base/dizi/tanitim/kizilcik-serbeti/2875", cards[0].pageUrl)
        assertEquals("https://mo.ciner.com.tr/showtv/iu/400x400/kizilcik-serbeti.jpg", cards[0].poster)
    }

    @Test
    fun listsEveryEpisodeBySeason() {
        val html = """
            <option value="/dizi/tum_bolumler/kizilcik-serbeti-sezon-2-bolum-30-izle/113600" data-season-id="2">30. Bölüm</option>
            <option value="/dizi/tum_bolumler/kizilcik-serbeti-sezon-1-bolum-29-izle/112158" data-season-id="1">29. Bölüm</option>
            <a href="/dizi/tum_bolumler/kizilcik-serbeti-sezon-2-bolum-30-izle/113600" title="30. Bölüm">x</a>
        """.trimIndent()
        val eps = MovieHtmlParser.extractShowTvEpisodes(html, "$base/dizi/tanitim/kizilcik-serbeti/2875")
        assertEquals(listOf(1 to 29, 2 to 30), eps.map { it.season to it.episode })
        assertEquals("$base/dizi/tum_bolumler/kizilcik-serbeti-sezon-1-bolum-29-izle/112158", eps[0].pageUrl)
    }

    @Test
    fun findsTheSeriesOfAnEpisodePage() {
        val html = """<a href="/dizi/tanitim/sevdan-bir-ates/3087">x</a><a href="/dizi/tanitim/kizilcik-serbeti/2875">y</a>"""
        val url = MovieHtmlParser.extractShowTvSeriesUrl(html, "$base/dizi/tum_bolumler/kizilcik-serbeti-sezon-5-bolum-148-izle/136500")
        assertEquals("$base/dizi/tanitim/kizilcik-serbeti/2875", url)
    }

    @Test
    fun readsThePlayersVideo() {
        val html = """<div data-hope-video="{&quot;id&quot;:&quot;hope-video-924341&quot;,&quot;media&quot;:{&quot;m3u8&quot;:[{&quot;label&quot;:&quot;Auto&quot;,&quot;src&quot;:&quot;https://vmcdn.ciner.com.tr/ht/2026/11/27/0C5F.m3u8&quot;,&quot;type&quot;:&quot;application/x-mpegURL&quot;}],&quot;mp4&quot;:[{&quot;label&quot;:&quot;240p&quot;,&quot;src&quot;:&quot;https://vmcdn.ciner.com.tr/a_426x240.mp4&quot;}]}}"></div>"""
        assertEquals("https://vmcdn.ciner.com.tr/ht/2026/11/27/0C5F.m3u8", MovieHtmlParser.extractShowTvVideo(html))
    }
}
