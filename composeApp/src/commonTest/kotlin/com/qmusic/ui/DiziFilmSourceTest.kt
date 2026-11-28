package com.qmusic.ui

import com.qmusic.ui.videos.DiziFilmSource
import com.qmusic.ui.videos.MovieCard
import com.qmusic.ui.videos.isSeriesCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiziFilmSourceTest {
    @Test
    fun readsTheSearchAnswerAndSkipsPeople() {
        val json = """{"success":true,"results":[
            {"id":"a","title":"Reacher","slug":"reacher-hd","poster_url":"https://img.test/r.avif","imdb_rating":8,"start_year":2022,"content_type":"series"},
            {"id":"b","title":"Thor: Aşk ve Gök Gürültüsü","slug":"thor-4-izle-hd8","poster_url":"https://img.test/t.avif","imdb_rating":6.1,"year":2022,"content_type":"movie"},
            {"id":"c","title":" Chris Hemsworth ","slug":"chris-hemsworth","poster_url":null,"content_type":"actor"}
        ]}"""
        val cards = DiziFilmSource.parseSearch(json, "https://dizifilmizle.to", "DiziFilmizle")
        assertEquals(2, cards.size)
        assertEquals("https://dizifilmizle.to/dizi/reacher-hd", cards[0].pageUrl)
        assertEquals("2022", cards[0].year)
        assertEquals("8.0", cards[0].rating)
        assertEquals("https://dizifilmizle.to/film/thor-4-izle-hd8", cards[1].pageUrl)
        assertEquals("6.1", cards[1].rating)
        assertTrue(isSeriesCard(cards[0]))
        assertFalse(isSeriesCard(cards[1]))
    }

    @Test
    fun readsEveryEpisodeOfASeriesPageWithItsPlayer() {
        val payload = """{"episodes":[{"id":1,"season_number":1,"episode_number":1,"title":"Margrave'e Hoş geldin","description":"x","embed_player_url_1":"https://vidmixi.com/embed/AAA"},""" +
            """{"id":2,"season_number":1,"episode_number":2,"title":"Kafes","description":"y","embed_player_url_1":null},""" +
            """{"id":3,"season_number":2,"episode_number":1,"title":"Yeni","description":"z","embed_player_url_1":"https://vidmixi.com/embed/CCC"}]}"""
        val eps = DiziFilmSource.parseEpisodes(payload)
        assertEquals(3, eps.size)
        assertEquals("https://vidmixi.com/embed/AAA", eps[0].embed)
        assertNull(eps[1].embed)
        assertEquals(2, eps[2].season)
        assertEquals("https://vidmixi.com/embed/CCC", eps[2].embed)
        assertEquals(4 to 6, DiziFilmSource.episodeInPath("/dizi/reacher-hd/sezon-4/bolum-6"))
        assertNull(DiziFilmSource.episodeInPath("/dizi/reacher-hd"))
    }

    @Test
    fun findsAFilmsPlayerInItsParts() {
        val payload = """"parts":[{"id":1759665841241,"title":"Tek Part","url":"https://vidmixi.com/embed/c2246dd2","language":"Dublaj & Altyazı","quality":"HD","order":0}],"language_type":"x""""
        assertEquals("https://vidmixi.com/embed/c2246dd2", DiziFilmSource.parseFilmEmbed(payload))
    }

    @Test
    fun unwrapsTheStreamedPageData() {
        val html = """<script>self.__next_f.push([1,"a\"b"])</script><script>self.__next_f.push([1,"cd"])</script>"""
        assertEquals("a\"bcd", DiziFilmSource.flightPayload(html))
    }

    @Test
    fun readsTheSubtitlesOfAPlayerPage() {
        val cfg = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"strSubtitles":[{"file":"/up/tur_forced.vtt","label":"Türkçe(Forced) Altyazı"},{"file":"/up/tur.vtt","label":"Türkçe Altyazı"},{"file":"/up/eng.vtt","label":"İngilizce Altyazı"},{"label":"no file"}]}""",
        ) as kotlinx.serialization.json.JsonObject
        val caps = DiziFilmSource.parseCaptions(cfg, "https://vidmixi.com/embed/x")
        assertEquals(3, caps.size)
        assertEquals("tr-forced", caps[0].language)
        assertEquals("tr", caps[1].language)
        assertEquals("en", caps[2].language)
        assertEquals("https://vidmixi.com/up/tur.vtt", caps[1].url)
        assertNotNull(caps.firstOrNull { it.label.contains("İngilizce") })
    }
}
