package com.qmusic.ui

import com.qmusic.ui.videos.MovieHtmlParser
import com.qmusic.ui.videos.FullHdSource
import com.qmusic.ui.videos.mergeSameFilms
import com.qmusic.ui.videos.MovieCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** FullHDFilmizlesene: its film cards, its players (ROT13 + Base64) and its atom player's settings (`window._p8`). */
class FullHdSourceTest {

    private val listPage = """
        <ul class="list">
        <li class="film">
            <a class="tt" href="https://www.fullhdfilmizlesene.now/film/batman-arkham-a-saldiri/">Batman Arkham'a Saldırı - Batman Assault on Arkham izle</a>
            <h2 class="film-tt"><span class="film-title">Batman Arkham'a Saldırı</span> <span class="kt">Batman Assault on Arkham</span></h2>
            <span class="trz trz-dual" title="Dublaj &amp; Altyazı">Dublaj - Altyazı</span>        <span class="uhd">4K</span>    <span class="imdb">7.4</span>
            <span class="film-yil">2014</span>    <span class="ktt">Aksiyon, Animasyon, Bilim Kurgu</span>    <picture>
                <source srcset="https://img.fullhdfilmizlesene.now/poster/film/a.webp 1x" type="image/webp">
                <img src="data:image/svg+xml,%3Csvg%3E" data-src="https://img.fullhdfilmizlesene.now/poster/film/a.jpg" data-srcset="https://img.fullhdfilmizlesene.now/poster/film/a.jpg 1x" alt="x" class="lazy afis">
            </picture>
        </li>
        <li class="film">
            <a class="tt" href="https://www.fullhdfilmizlesene.now/film/kara-sovalye/">Kara Şövalye izle</a>
            <h2 class="film-tt"><span class="film-title">Kara Şövalye</span></h2>
            <span class="trz" title="Altyazı">Altyazı</span> <span class="imdb">9,0</span> <span class="film-yil">2008</span>
            <img data-src="https://img.fullhdfilmizlesene.now/poster/film/b.jpg">
        </li>
        </ul>
        <a href="https://www.fullhdfilmizlesene.now/filmizle/aksiyon-filmleri">Aksiyon Filmleri</a>
        <a href="https://www.fullhdfilmizlesene.now/filmizle/korku-filmleri">Korku Filmleri</a>
        <a class="ileri" href="https://www.fullhdfilmizlesene.now/yeni-filmler/2" aria-label="Sonraki sayfa">›</a>
    """.trimIndent()

    @Test
    fun readsTheFilmCards() {
        val page = MovieHtmlParser.extractCatalogPage(listPage, "https://www.fullhdfilmizlesene.now/", "FullHD")
        assertEquals(2, page.items.size)
        val first = page.items[0]
        assertEquals("Batman Arkham'a Saldırı", first.title)
        assertEquals("https://www.fullhdfilmizlesene.now/film/batman-arkham-a-saldiri/", first.pageUrl)
        assertEquals("https://img.fullhdfilmizlesene.now/poster/film/a.jpg", first.poster)
        assertEquals("2014", first.year)
        assertEquals("7.4", first.rating)
        assertEquals("DUBLAJ", first.qualityBadge)
        assertEquals("Aksiyon, Animasyon, Bilim Kurgu", first.subtitle)
        assertEquals("9.0", page.items[1].rating)
        assertEquals("ALTYAZI", page.items[1].qualityBadge)
        assertEquals("https://www.fullhdfilmizlesene.now/yeni-filmler/2", page.nextPageUrl)
        assertEquals(listOf("Aksiyon", "Korku"), page.genres.map { it.first })
    }

    @Test
    fun selectsTheLargestAdvertisedPosterAndRealBackdrop() {
        val block = """<img data-src="https://img.test/film/a.jpg" data-srcset="https://img.test/film/a.jpg 1x, https://img.test/film-lg/a.jpg 1.5x">"""
        assertEquals("https://img.test/film-lg/a.jpg", FullHdSource.catalogPoster(block))
        assertEquals("https://img.test/cover/izle/a.jpg", FullHdSource.heroCover("""{"thumbnailUrl":"https://img.test/cover/izle/a.jpg"}"""))
        assertEquals(null, FullHdSource.heroCover("""{"thumbnailUrl":"https://img.test/poster/a.jpg"}"""))
    }

    @Test
    fun decodesThePlayersOfAFilmPage() {
        val html = """<script>var scx = {"atom":{"tt":"QXRvbQ==","sx":{"p":[],"t":["nUE0pUZ6Yl9lLKOcMUMcMP5ipzpiqatiqwS4AGLlMJD2ZQL="]},"order":1}};
</script>"""
        assertTrue(FullHdSource.isFullHdPage("https://example.test/film/x/", html))
        assertEquals(listOf("Atom" to "https://rapidvid.org/vx/v1x562ed606"), FullHdSource.extractFullHdPlayers(html))
    }

    @Test
    fun decodesTheAtomPlayerSettings() {
        val page = "<script>window._p8='==gPysVW70ERLtHV1hWautUZ1lkRL9WZ4o3cMt0dGdVbLljSFVWbMplW11EROxmUKd2M3YlT4BlbbtmOFd2eYpUZ3B1bbRzT180dx1HZ5VVSmJ3SrJlaXp0Yy1lbLZnS7Zmd7olYyUUWb12SrJlaTB3YydnbLpTduJlaTZjWrpnaL12SZx1dyo1Y4RFNl92Uw9UePZTT4J3elp3UKdGcMxGUrNDSmxGerx0aMplW45WVklnU1YWbUFXT6BFNOlHc8ZGeUtUZx1kaRxWM0wla5xmSs1EWbxGcsxUcMZUTrp2RlxGcsxUdMxnZ';</script>"
        val json = assertNotNull(FullHdSource.decodeAtomPlayerConfig(page))
        val (file, captions) = FullHdSource.parseAtomPlayerConfig(json, "https://rapidvid.org/vx/abc")
        assertEquals("https://s1.test/m9/abc", file)
        assertEquals(1, captions.size)
        assertEquals("https://subs.test/abc/1.vtt", captions[0].url)
        assertEquals("tr", captions[0].language)
        assertEquals("Türkçe Altyazı", captions[0].label)
    }

    @Test
    fun decodesTheNewerVodPlayerPage() {
        val page = """
            sources = [{
              "default": true,
              "file": av('/AkUPx3WwBVcqtkT8hjRlN3VwBFeqpUZ2lUMjpXZ1UWNI5mT5lEWP5kNJh2NEd0WVtmVVZ1VGhFeypUZUNnMjNjQzUFVI1WZHF1Vl10WHRGWmFHWz1lMm1VeZZlVzgkYMlVbkx0VGh1TqVjV482VnF1T8VmYY1WZ59GWmhVby80MzUTT5xDSj1nNFJFNH13T3V1Mb1XZZVWc3wmT8xjeOljTKZWMUtkY'),
              "label": "0", "type": "hls"
            }];
            jwSetup.tracks = [{"kind":"captions","file":"https:\/\/subs.test\/a\/1.vtt","label":"Türkçe","default":true}];
        """.trimIndent()
        val url = assertNotNull(FullHdSource.decodeVodStream(page))
        assertTrue(url.startsWith("https://s2.imgscdn7178.shop/mv/"))
        val captions = FullHdSource.parseVodCaptions(page, "https://rapidvid.org/vod/x")
        assertEquals(1, captions.size)
        assertEquals("https://subs.test/a/1.vtt", captions[0].url)
        assertEquals("Türkçe", captions[0].label)
    }

    private fun fullHdPage(player: String) = """
        <html><head><title>Jumanji: Büyük Kaçış HD Film izle (2026)</title></head><body>
        <script>
        var scx = {"atom":{"tt":"QXRvbQ==","sx":{"p":[],"t":["$player"]},"order":1}};
        </script>
        </body></html>
    """.trimIndent()

    @Test
    fun aPageWhoseOnlyPlayerIsATrailerSaysTheFilmIsNotOutYet() = kotlinx.coroutines.test.runTest {
        val r = assertNotNull(
            com.qmusic.ui.videos.resolveFullHdStreamOrNull(
                "https://www.fullhdfilmizlesene.now/film/jumanji-buyuk-kacis/",
                fullHdPage("nUE0pUZ6Yl93q3phrJ91qUIvMF5wo20iMJ1vMJDiMzubLyMgZ1p4ZGt/p2x9LJWw"),
                emptyMap(),
            ) { _, _, _ -> null },
        )
        assertEquals("fhhbVm3W818", r.trailerId)
        assertTrue(r.unavailable)
        assertTrue(r.streams.isEmpty())
    }

    @Test
    fun aRealPlayerThatDoesNotAnswerIsNotCalledAFilmNotOutYet() = kotlinx.coroutines.test.runTest {
        val r = com.qmusic.ui.videos.resolveFullHdStreamOrNull(
            "https://www.fullhdfilmizlesene.now/film/x/",
            fullHdPage("nUE0pUZ6Yl9lLKOcMUMcMP5ipzpiqz9xY3LkrUWyLJjjZQNk"),
            emptyMap(),
        ) { _, _, _ -> null }
        assertEquals(null, r)
    }

    @Test
    fun theChannelsOwnSiteBeatsDizidadForTheSameSeries() {
        val merged = mergeSameFilms(
            listOf(
                MovieCard(title = "Taşacak Bu Deniz", pageUrl = "https://www.dizidad.com/diziler/tasacak-bu-deniz-izle-full/", year = "2025", rating = "7.8", poster = "https://d.test/p.jpg"),
                MovieCard(title = "Taşacak Bu Deniz", pageUrl = "https://www.trt1.com.tr/diziler/tasacak-bu-deniz"),
            ),
        )
        assertEquals(1, merged.size)
        assertEquals("https://www.trt1.com.tr/diziler/tasacak-bu-deniz", merged[0].pageUrl)
        assertEquals("2025", merged[0].year)
        assertEquals("7.8", merged[0].rating)
        assertEquals("https://d.test/p.jpg", merged[0].poster)
    }

    @Test
    fun theSameSeriesOnDizidadAndDiziyouShowsOnce() {
        val merged = mergeSameFilms(
            listOf(
                MovieCard(title = "Mahsun J izle", pageUrl = "https://www.dizidad.com/diziler/mahsun-j-izle-hd1/", year = "2024", rating = "8.0"),
                MovieCard(title = "Mahsun J", pageUrl = "https://diziyou.net/dizi/mahsun-j/", year = "2024", rating = "8.1", poster = "https://x.test/p.jpg"),
            ),
        )
        assertEquals(1, merged.size)
        assertEquals("https://x.test/p.jpg", merged[0].poster)
    }

    @Test
    fun theSameFilmFromTwoSourcesShowsOnce() {
        val merged = mergeSameFilms(
            listOf(
                MovieCard(title = "Kara Şövalye", pageUrl = "https://a.test/film/kara-sovalye/", year = "2008"),
                MovieCard(title = "Kara Sovalye izle", pageUrl = "https://b.test/kara-sovalye-izle/", year = "2008", poster = "https://b.test/p.jpg"),
                MovieCard(title = "Kara Şövalye", pageUrl = "https://c.test/kara-sovalye-1966/", year = "1966"),
            ),
        )
        assertEquals(2, merged.size)
        assertEquals("https://a.test/film/kara-sovalye/", merged[0].pageUrl)
        assertEquals("https://b.test/p.jpg", merged[0].poster)
    }

    @Test
    fun cardsWithoutAYearJoinTheFilmAndNeverASeries() {
        val merged = mergeSameFilms(
            listOf(
                MovieCard(title = "Gassal", pageUrl = "https://a.test/gassal/", year = "2003"),
                MovieCard(title = "Gassal izle", pageUrl = "https://b.test/gassal-izle/"),
                MovieCard(title = "Gassal", pageUrl = "https://c.test/gassal-2019/", year = "2019"),
                MovieCard(title = "Gassal", pageUrl = "https://www.nowtv.com.tr/dizi/gassal"),
            ),
        )
        assertEquals(3, merged.size)
        assertEquals("https://a.test/gassal/", merged[0].pageUrl)
        assertEquals("https://c.test/gassal-2019/", merged[1].pageUrl)
        assertEquals("https://www.nowtv.com.tr/dizi/gassal", merged[2].pageUrl)
    }
}
