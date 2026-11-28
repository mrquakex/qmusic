package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoCaption
import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

// DiziFilmizle (dizifilmizle.to): foreign series and films, Turkish dub and subtitles, up to 1080p. The site's pages are
// a Next.js app: the page carries every episode of the series (each with its player address), a film its "parts". The
// player is Bepeak (vidmixi.com): its page keeps the HLS master, the audio and the subtitles in an AES box whose
// passphrase is in the page itself.
internal object DiziFilmSource {
    private val FLIGHT = Regex("""self\.__next_f\.push\(\[1,"((?:[^"\\]|\\.)*)"\]\)""")
    private val EPISODE = Regex(""""season_number":(\d+),"episode_number":(\d+),"title":"((?:[^"\\]|\\.)*)"""")
    private val EMBED_1 = Regex(""""embed_player_url_1":"([^"]+)"""")
    private val FILM_PART = Regex(""""parts":\[\{[^\]]*?"url":"(https?://[^"]+)"""")
    private val SERIES_TITLE = Regex(""""series":\{"_id":"[^"]*","id":\d+,"title":"((?:[^"\\]|\\.)*)"""")
    private val BE_PLAYER = Regex("""(?s)bePlayer\(\s*'([^']+)'\s*,\s*'(\{.*?\})'\s*\)""")
    private val SEASON_EPISODE_PATH = Regex("""/sezon-(\d+)/bolum-(\d+)""")

    internal data class DiziFilmEpisode(val season: Int, val episode: Int, val title: String, val embed: String?)

    fun isDiziFilmPage(pageUrl: String): Boolean = pageUrl.contains("dizifilmizle", ignoreCase = true)

    /** The page's streamed React data, whole: every `self.__next_f.push` chunk, unescaped, one after the other. */
    fun flightPayload(html: String): String = buildString {
        FLIGHT.findAll(html).forEach { m ->
            val raw = m.groupValues[1]
            val text = (runCatching { Json.parseToJsonElement("\"$raw\"") }.getOrNull() as? JsonPrimitive)?.content ?: raw
            append(text)
        }
    }

    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun unescape(raw: String): String =
        (runCatching { Json.parseToJsonElement("\"$raw\"") }.getOrNull() as? JsonPrimitive)?.content ?: raw

    /** The site's search answer (`/api/search?q=`): its series and films as cards (people in the answer are left out). */
    fun parseSearch(json: String, origin: String, sourceName: String, headers: Map<String, String> = emptyMap()): List<MovieCard> {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return emptyList()
        val results = root["results"] as? JsonArray ?: return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<MovieCard>()
        for (el in results) {
            val o = el as? JsonObject ?: continue
            val folder = when (o["content_type"].text()) {
                "series" -> "dizi"
                "movie" -> "film"
                else -> continue
            }
            val slug = o["slug"].text() ?: continue
            val title = o["title"].text()?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val pageUrl = "$origin/$folder/$slug"
            if (!seen.add(pageUrl)) continue
            val year = ((o["year"] as? JsonPrimitive) ?: (o["start_year"] as? JsonPrimitive))?.content?.takeIf { it != "null" }
            val rating = (o["imdb_rating"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { it > 0 }
                ?.let { ((it * 10).roundToInt() / 10.0).toString() }
            out += MovieCard(
                title = title,
                pageUrl = pageUrl,
                poster = o["poster_url"].text()?.takeIf { it.startsWith("http") },
                year = year,
                rating = rating,
                sourceName = sourceName,
                headers = headers,
            )
        }
        return out
    }

    /** Every episode of a series page (all its seasons), each with its player address; one record per season and number. */
    fun parseEpisodes(payload: String): List<DiziFilmEpisode> {
        val hits = EPISODE.findAll(payload).toList()
        val all = ArrayList<DiziFilmEpisode>()
        hits.forEachIndexed { i, m ->
            val after = m.range.last + 1
            val end = minOf(hits.getOrNull(i + 1)?.range?.first ?: payload.length, after + 6000)
            val embed = if (end > after) EMBED_1.find(payload.substring(after, end))?.groupValues?.get(1) else null
            all += DiziFilmEpisode(
                season = m.groupValues[1].toInt(),
                episode = m.groupValues[2].toInt(),
                title = unescape(m.groupValues[3]),
                embed = embed?.takeIf { it.startsWith("http", ignoreCase = true) },
            )
        }
        return all.groupBy { it.season to it.episode }
            .map { (_, list) -> list.firstOrNull { it.embed != null } ?: list.first() }
            .sortedWith(compareBy({ it.season }, { it.episode }))
    }

    /** A film page's player address (its first "part"). */
    fun parseFilmEmbed(payload: String): String? = FILM_PART.find(payload)?.groupValues?.get(1)

    fun parseSeriesTitle(payload: String): String? = SERIES_TITLE.find(payload)?.groupValues?.get(1)?.let(::unescape)

    /** The season and episode a page's address names (`/dizi/reacher-hd/sezon-4/bolum-1`), if it names one. */
    fun episodeInPath(path: String): Pair<Int, Int>? =
        SEASON_EPISODE_PATH.find(path)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }

    private fun hexBytes(s: String): ByteArray? {
        if (s.length % 2 != 0) return null
        return runCatching { ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() } }.getOrNull()
    }

    private fun base64Bytes(input: String): ByteArray? {
        val clean = input.trim().filter { !it.isWhitespace() }
        if (clean.length < 4) return null
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val out = ArrayList<Byte>(clean.length * 3 / 4)
        var buf = 0
        var bits = 0
        for (ch in clean) {
            if (ch == '=') break
            val v = alphabet.indexOf(ch)
            if (v < 0) return null
            buf = (buf shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out += ((buf shr bits) and 0xFF).toByte()
            }
        }
        return out.toByteArray()
    }

    /**
     * The Bepeak player page's settings: `bePlayer('passphrase', '{"ct": ..., "iv": ..., "s": ...}')` is a CryptoJS AES box
     * (salt `s`, key and iv from the passphrase by MD5 key derivation, here the iv given). Null when the page has none.
     */
    fun decodeBePlayer(html: String): JsonObject? {
        val m = BE_PLAYER.find(html) ?: return null
        val pass = m.groupValues[1].encodeToByteArray()
        val box = runCatching { Json.parseToJsonElement(m.groupValues[2]) }.getOrNull() as? JsonObject ?: return null
        val data = box["ct"].text()?.let(::base64Bytes) ?: return null
        val iv = box["iv"].text()?.let(::hexBytes) ?: return null
        val salt = box["s"].text()?.let(::hexBytes) ?: return null
        var derived = ByteArray(0)
        var block = ByteArray(0)
        while (derived.size < 32) {
            block = movieMd5(block + pass + salt)
            derived += block
        }
        val plain = movieAesCbcDecrypt(derived.copyOf(32), iv, data)?.decodeToString() ?: return null
        return runCatching { Json.parseToJsonElement(plain) }.getOrNull() as? JsonObject
    }

    /** The player's subtitle files (`strSubtitles`), resolved against the player page; ones without a file are left out. */
    fun parseCaptions(cfg: JsonObject, playerUrl: String): List<VideoCaption> {
        val list = cfg["strSubtitles"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val file = o["file"].text()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val url = resolveUrl(playerUrl, file) ?: return@mapNotNull null
            val label = o["label"].text()?.trim().orEmpty().ifEmpty { "Türkçe" }
            val folded = foldTurkish(label)
            val lang = when {
                "forced" in folded || "zorunlu" in folded -> "tr-forced"
                "english" in folded || "ingilizce" in folded -> "en"
                else -> "tr"
            }
            VideoCaption(language = lang, label = label, url = url, auto = false, mimeType = "text/vtt")
        }.distinctBy { it.url }
    }
}

/** DiziFilmizle's search (it answers JSON: series and films), or null for any other source. */
internal suspend fun fetchDiziFilmCatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!DiziFilmSource.isDiziFilmPage(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val url = "$origin/api/search?q=" + MovieHtmlParser.percentEncode(query.trim())
    val res = probeOrNull { fetch(url, headers + ("Accept" to "application/json"), "$origin/") } ?: return null
    val items = DiziFilmSource.parseSearch(res.body, origin, source.name, headers)
    // With no words asked, the site's own list fills the foreign-series shelf: series only (the films have their shelves).
    return MovieCatalogPage(items = if (query.isBlank()) items.filter { "/dizi/" in it.pageUrl } else items)
}

/** The stream of one Bepeak player page (a film's part or an episode), its qualities opened and its subtitles read. */
private suspend fun resolveBepeakPlayer(
    embed: String,
    origin: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): GenericStreamResult? {
    val page = probeOrNull { fetch(embed, headers, "$origin/") } ?: return null
    val cfg = DiziFilmSource.decodeBePlayer(page.body) ?: return null
    val master = (cfg["video_location"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return null
    val streamHeaders = headers + ("Referer" to page.finalUrl)
    val expanded = expandGenericHls(
        listOf(VideoQuality(height = 1080, fps = 24, videoUrl = master, audioUrl = null, isLive = false, headers = streamHeaders, isHls = true)),
        fetch,
    )
    if (expanded.streams.isEmpty() && !expanded.placeholderOnly) return null
    return expanded.copy(captions = DiziFilmSource.parseCaptions(cfg, page.finalUrl))
}

/**
 * Resolves a DiziFilmizle series page (`/dizi/reacher-hd`), episode page (`/dizi/reacher-hd/sezon-4/bolum-1`) or film
 * page (`/film/thor-4-...`): the series page already lists every episode of every season, so the episodes come from it
 * and the stream from the episode's (or the film's) Bepeak player.
 */
internal suspend fun resolveDiziFilmStreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!DiziFilmSource.isDiziFilmPage(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val path = pageUrl.substringAfter("dizifilmizle.to", "").substringBefore('?').substringBefore('#').trimEnd('/')
    val isSeries = path.startsWith("/dizi/")
    val isFilm = path.startsWith("/film/")
    if (!isSeries && !isFilm) return null
    val payload = DiziFilmSource.flightPayload(html)
    if (payload.isEmpty()) return null
    val poster = MovieHtmlParser.extractPoster(html, pageUrl)
    val synopsis = MovieHtmlParser.extractSynopsis(html)
    val year = MovieHtmlParser.extractYear(html)
    val rating = MovieHtmlParser.extractRating(html)

    if (isFilm) {
        val embed = DiziFilmSource.parseFilmEmbed(payload) ?: return null
        val res = resolveBepeakPlayer(embed, origin, headers, fetch) ?: return null
        return ResolvedMovieStream(
            title = MovieHtmlParser.cleanMovieTitle(MovieHtmlParser.extractTitle(html)),
            poster = poster,
            synopsis = synopsis,
            year = year,
            rating = rating,
            streams = res.streams,
            captions = res.captions,
            audioTracks = res.audioTracks,
            defaultAudioTrackId = res.defaultAudioTrackId,
            unavailable = res.streams.isEmpty() && res.placeholderOnly,
        )
    }

    val slug = path.removePrefix("/dizi/").substringBefore('/')
    val seriesUrl = "$origin/dizi/$slug"
    val episodes = DiziFilmSource.parseEpisodes(payload)
    if (episodes.isEmpty()) return null
    val named = DiziFilmSource.episodeInPath(path)
    val active = named?.let { (s, e) -> episodes.firstOrNull { it.season == s && it.episode == e } }
        ?: episodes.firstOrNull { it.embed != null }
        ?: return null
    val embed = active.embed ?: return null
    val res = resolveBepeakPlayer(embed, origin, headers, fetch) ?: return null
    fun episodeUrl(e: DiziFilmSource.DiziFilmEpisode) = "$seriesUrl/sezon-${e.season}/bolum-${e.episode}"
    return ResolvedMovieStream(
        title = DiziFilmSource.parseSeriesTitle(payload) ?: MovieHtmlParser.cleanMovieTitle(MovieHtmlParser.extractTitle(html)),
        poster = poster,
        synopsis = synopsis,
        year = year,
        rating = rating,
        streams = res.streams,
        captions = res.captions,
        audioTracks = res.audioTracks,
        defaultAudioTrackId = res.defaultAudioTrackId,
        seasons = episodes.map { it.season }.distinct().sorted(),
        seriesOrigin = origin,
        seriesUrl = seriesUrl,
        episodes = episodes.map { MovieEpisode(season = it.season, episode = it.episode, title = it.title, pageUrl = episodeUrl(it)) },
        activeEpisodeUrl = episodeUrl(active),
        unavailable = res.streams.isEmpty() && res.placeholderOnly,
    )
}
