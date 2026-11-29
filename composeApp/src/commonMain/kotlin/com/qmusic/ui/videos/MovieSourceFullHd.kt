package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoCaption
import com.qmusic.engine.video.VideoQuality
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import com.qmusic.ui.videos.MovieHtmlParser.STRIP_TAGS
import com.qmusic.ui.videos.MovieHtmlParser.decodeBase64String
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.extractJsonStringField
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl
import com.qmusic.ui.videos.MovieHtmlParser.rot13

// FullHDFilmizlesene: films with Turkish and original audio. Cards are `<li class="film">`; a film page names its
// players in `var scx` (ROT13 + Base64) and the "atom" player keeps its HLS master in `window._p8`.
internal object FullHdSource {
    // ------------------------------------------------------------------ FullHDFilmizlesene

    private val FULLHD_CARD = Regex("""(?is)<li\s+class\s*=\s*["']film["'][^>]*>(.*?)</li>""")
    private val FULLHD_HREF = Regex("""(?i)<a\b[^>]*\bclass\s*=\s*["']tt["'][^>]*\bhref\s*=\s*["']([^"']+)["']""")
    private val FULLHD_TITLE = Regex("""(?is)<span\b[^>]*\bclass\s*=\s*["']film-title["'][^>]*>(.*?)</span>""")
    private val FULLHD_YEAR = Regex("""(?i)<span\b[^>]*\bclass\s*=\s*["']film-yil["'][^>]*>\s*(\d{4})""")
    private val FULLHD_IMDB = Regex("""(?i)<span\b[^>]*\bclass\s*=\s*["']imdb["'][^>]*>\s*([0-9]+(?:[.,][0-9]+)?)""")
    private val FULLHD_GENRES = Regex("""(?is)<span\b[^>]*\bclass\s*=\s*["']ktt["'][^>]*>(.*?)</span>""")
    private val FULLHD_DUB = Regex("""(?is)<span\b[^>]*\bclass\s*=\s*["']trz[^"']*["'][^>]*>(.*?)</span>""")
    private val FULLHD_POSTER_SET = Regex("""(?i)\bdata-srcset\s*=\s*["']([^"']+)["']""")
    private val FULLHD_COVER = Regex("""["']thumbnailUrl["']\s*:\s*["'](https?://[^"']+/cover/[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val FULLHD_POSTER = Regex("""(?i)\bdata-src\s*=\s*["'](https?://[^"']+)["']""")
    private val FULLHD_NEXT = Regex("""(?i)<a\b[^>]*\bclass\s*=\s*["']ileri["'][^>]*\bhref\s*=\s*["']([^"']+)["']""")
    private val FULLHD_GENRE_LINK = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*["']([^"']*/filmizle/[^"']+)["'][^>]*>(.*?)</a>""")
    private val FULLHD_H1 = Regex("""(?is)<h1\b[^>]*>(.*?)</h1>""")
    private val FULLHD_SYNOPSIS = Regex("""(?is)<div\b[^>]*\bclass\s*=\s*["']ozet-ic["'][^>]*>(.*?)</div>""")
    private val FULLHD_DESC_YEAR = Regex("""(?i)<meta\b[^>]*\bname\s*=\s*["']description["'][^>]*\bcontent\s*=\s*["'][^"']*\((\d{4})\)""")
    private val FULLHD_SCX = Regex("""(?s)var\s+scx\s*=\s*(\{.*?\})\s*;\s*(?:\n|</script>)""")
    private val ATOM_P8 = Regex("""window\._p8\s*=\s*['"]([A-Za-z0-9+/=_-]+)['"]""")
    private val SCX_PLAYER = Regex("""(?s)"([A-Za-z0-9_-]+)"\s*:\s*\{\s*"tt"\s*:\s*"([^"]*)"\s*,\s*"sx"\s*:\s*\{(.*?)\}\s*(?:,\s*"order"\s*:\s*(\d+))?""")
    private val SCX_LIST = Regex("""(?s)"[tp]"\s*:\s*\[(.*?)]""")
    private val JSON_STRING = Regex(""""((?:[^"\\]|\\.)*)"""")

    fun isFullHdPage(pageUrl: String, html: String = ""): Boolean =
        pageUrl.contains("fullhdfilmizlesene", ignoreCase = true) || html.contains("var scx =")

    private fun plainText(raw: String): String =
        decodeEntities(STRIP_TAGS.replace(raw, " ")).replace(Regex("\\s+"), " ").trim()

    /** The largest image explicitly advertised in the card's responsive image set. */
    fun catalogPoster(block: String): String? {
        val candidates = FULLHD_POSTER_SET.find(block)?.groupValues?.get(1)?.split(',').orEmpty()
        return candidates.mapNotNull { entry ->
            val parts = entry.trim().split(Regex("""\s+"""))
            val url = parts.firstOrNull()?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return@mapNotNull null
            val size = parts.getOrNull(1)?.dropLast(1)?.toFloatOrNull() ?: 1f
            url to size
        }.maxByOrNull { it.second }?.first ?: FULLHD_POSTER.find(block)?.groupValues?.get(1)
    }

    fun heroCover(html: String): String? = FULLHD_COVER.find(html)?.groupValues?.get(1)

    /** A FullHDFilmizlesene list (home, search, genre, year): its `<li class="film">` cards, next page and genres. */
    fun extractFullHdCatalogPage(
        html: String,
        pageUrl: String,
        sourceName: String,
        headers: Map<String, String> = emptyMap(),
    ): MovieCatalogPage? {
        if (!isFullHdPage(pageUrl, html)) return null
        val items = ArrayList<MovieCard>()
        val seen = HashSet<String>()
        FULLHD_CARD.findAll(html).forEach { m ->
            val block = m.groupValues[1]
            val href = FULLHD_HREF.find(block)?.groupValues?.get(1)?.let { resolveUrl(pageUrl, it) } ?: return@forEach
            if (!seen.add(href)) return@forEach
            val title = FULLHD_TITLE.find(block)?.groupValues?.get(1)?.let(::plainText)?.takeIf { it.isNotEmpty() }
                ?: return@forEach
            val dub = FULLHD_DUB.find(block)?.groupValues?.get(1)?.let(::plainText).orEmpty()
            items += MovieCard(
                title = title,
                pageUrl = href,
                poster = catalogPoster(block),
                subtitle = FULLHD_GENRES.find(block)?.groupValues?.get(1)?.let(::plainText)?.takeIf { it.isNotEmpty() },
                year = FULLHD_YEAR.find(block)?.groupValues?.get(1),
                rating = FULLHD_IMDB.find(block)?.groupValues?.get(1)?.replace(',', '.'),
                qualityBadge = when {
                    dub.contains("Dublaj", ignoreCase = true) -> "DUBLAJ"
                    dub.contains("Altyaz", ignoreCase = true) -> "ALTYAZI"
                    else -> null
                },
                sourceName = sourceName,
                headers = headers,
            )
        }
        if (items.isEmpty()) return null
        val next = FULLHD_NEXT.find(html)?.groupValues?.get(1)?.let { resolveUrl(pageUrl, it) }
            ?.takeIf { !it.equals(pageUrl, ignoreCase = true) }
        val genres = ArrayList<Pair<String, String>>()
        val seenGenres = HashSet<String>()
        FULLHD_GENRE_LINK.findAll(html).forEach { g ->
            if (genres.size >= 24) return@forEach
            val href = resolveUrl(pageUrl, g.groupValues[1]) ?: return@forEach
            val label = plainText(g.groupValues[2])
                .replace(Regex("""(?i)\s+(?:filmleri|filmler)(?:\s+izle)?$"""), "")
                .trim()
            if (label.length in 2..26 && seenGenres.add(label.lowercase())) genres += label to href
        }
        return MovieCatalogPage(items = items, nextPageUrl = next, genres = genres)
    }

    /** A film page's own title, synopsis and year (its `<h1>`, the summary box, the description's "(2014)"). */
    fun extractFullHdMeta(html: String): Triple<String?, String?, String?> = Triple(
        FULLHD_H1.find(html)?.groupValues?.get(1)?.let(::plainText)?.takeIf { it.isNotEmpty() },
        FULLHD_SYNOPSIS.find(html)?.groupValues?.get(1)?.let(::plainText)?.takeIf { it.isNotEmpty() },
        FULLHD_DESC_YEAR.find(html)?.groupValues?.get(1),
    )

    /**
     * The players a FullHDFilmizlesene film page offers, in the page's order: `var scx = {"atom": {"tt": base64 name,
     * "sx": {"t": [...], "p": [...]}, "order": 1}, ...}`, each address ROT13 then Base64.
     */
    fun extractFullHdPlayers(html: String): List<Pair<String, String>> {
        val scx = FULLHD_SCX.find(html)?.groupValues?.get(1) ?: return emptyList()
        val players = ArrayList<Triple<Int, String, String>>()
        SCX_PLAYER.findAll(scx).forEach { m ->
            val name = decodeBase64String(m.groupValues[2])?.trim()?.takeIf { it.isNotEmpty() } ?: m.groupValues[1]
            val order = m.groupValues[4].toIntOrNull() ?: 99
            SCX_LIST.findAll(m.groupValues[3]).forEach { list ->
                JSON_STRING.findAll(list.groupValues[1]).forEach { s ->
                    val raw = s.groupValues[1].replace("\\/", "/")
                    val url = decodeBase64String(rot13(raw))?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: decodeBase64String(raw)?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: raw.takeIf { it.startsWith("http", ignoreCase = true) }
                    if (url != null) players += Triple(order, name, url)
                }
            }
        }
        return players.sortedBy { it.first }.map { it.second to it.third }.distinctBy { it.second }
    }

    /**
     * The settings of an "atom" (rapidvid) player page, as JSON: `window._p8` read backwards and Base64-decoded, each
     * character moved back by the key "K9L" (its code mod 5, plus one), then Base64-decoded again.
     */
    fun decodeAtomPlayerConfig(html: String): String? {
        val raw = ATOM_P8.find(html)?.groupValues?.get(1) ?: return null
        return decodeAtomString(raw)
    }

    /** The player's own decoder: reversed, Base64, each character moved back by the key "K9L", Base64 again. */
    private fun decodeAtomString(raw: String): String? {
        val first = decodeBase64String(raw.reversed()) ?: return null
        val key = "K9L"
        val shifted = buildString(first.length) {
            first.forEachIndexed { i, c -> append((c.code - (key[i % 3].code % 5 + 1)).toChar()) }
        }
        return decodeBase64String(shifted)
    }

    private val VOD_FILE = Regex("""["']file["']\s*:\s*av\(\s*['"]([A-Za-z0-9+/=_-]+)['"]\s*\)""")
    private val VOD_TRACK = Regex("""(?s)\{[^{}]*"file"\s*:\s*"([^"]+\.(?:vtt|srt)[^"]*)"[^{}]*\}""")
    private val VOD_LABEL = Regex(""""label"\s*:\s*"((?:[^"\\]|\\.)*)"""")

    /**
     * The newer rapidvid player page (`/vod/...`): no `window._p8`, its HLS master is `"file": av('...')` in the JW Player
     * setup, hidden with the same decoder. Null for any other page.
     */
    fun decodeVodStream(html: String): String? {
        val raw = VOD_FILE.find(html)?.groupValues?.get(1) ?: return null
        return decodeAtomString(raw)?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
    }

    /** The subtitle files of that page (`jwSetup.tracks`). */
    fun parseVodCaptions(html: String, playerUrl: String): List<VideoCaption> {
        val out = ArrayList<VideoCaption>()
        VOD_TRACK.findAll(html).forEach { t ->
            val url = resolveUrl(playerUrl, t.groupValues[1].replace("\\/", "/")) ?: return@forEach
            val label = VOD_LABEL.find(t.value)?.groupValues?.get(1)?.let { decodeJsonEscapes(it) }?.trim().orEmpty().ifEmpty { "Türkçe" }
            val folded = label.lowercase()
            val lang = when {
                folded.contains("ingilizce") || folded.contains("english") -> "en"
                folded.contains("forced") || folded.contains("zorunlu") -> "tr-forced"
                else -> "tr"
            }
            out += VideoCaption(language = lang, label = label, url = url, auto = false, mimeType = if (url.endsWith(".srt", true)) "application/x-subrip" else "text/vtt")
        }
        return out.distinctBy { it.url }
    }

    private fun decodeJsonEscapes(s: String): String =
        Regex("""\\u([0-9a-fA-F]{4})""").replace(s) { it.groupValues[1].toInt(16).toChar().toString() }.replace("\\/", "/")

    /** From an atom player's settings: its HLS address (`cm`, H.264) and its subtitle files (`ct`). */
    fun parseAtomPlayerConfig(json: String, playerUrl: String): Pair<String?, List<VideoCaption>> {
        val file = extractJsonStringField(json, "\"cm\"")?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: extractJsonStringField(json, "\"tm\"")?.takeIf { it.startsWith("http", ignoreCase = true) }
        val captions = ArrayList<VideoCaption>()
        val ct = Regex("""(?s)"ct"\s*:\s*\[(.*?)]""").find(json)?.groupValues?.get(1).orEmpty()
        Regex("""(?s)\{(.*?)\}""").findAll(ct).forEach { t ->
            val body = "{" + t.groupValues[1] + "}"
            val url = extractJsonStringField(body, "\"file\"")?.let { resolveUrl(playerUrl, it) } ?: return@forEach
            val label = extractJsonStringField(body, "\"label\"")?.trim().orEmpty().ifEmpty { "Türkçe" }
            val folded = label.lowercase()
            val lang = when {
                folded.contains("ingilizce") || folded.contains("english") -> "en"
                folded.contains("forced") -> "tr-forced"
                else -> "tr"
            }
            captions += VideoCaption(language = lang, label = label, url = url, auto = false, mimeType = "text/vtt")
        }
        return file to captions
    }
}

/**
 * Resolves a FullHDFilmizlesene film page: its players come from `var scx` (addresses ROT13 + Base64); an "atom"
 * (rapidvid) player gives its HLS master in `window._p8` (1080p, Turkish and original audio, Turkish subtitles); any
 * other player goes through the generic embed resolver. The trailer the page also carries (a YouTube embed) is never
 * taken for the film.
 */
internal suspend fun resolveFullHdStreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!FullHdSource.isFullHdPage(pageUrl, html)) return null
    val allPlayers = FullHdSource.extractFullHdPlayers(html)
    if (allPlayers.isEmpty()) return null
    // A YouTube player on a film page is its trailer: it is kept apart, never taken for the film.
    val trailerId = allPlayers.firstNotNullOfOrNull { (_, embed) -> extractYouTubeIdFromUrl(embed) }
    val players = allPlayers.filter { (_, embed) -> extractYouTubeIdFromUrl(embed) == null }
    val origin = MovieHtmlParser.originOf(pageUrl)
    fun trailerOnly(): ResolvedMovieStream {
        val (title, synopsis, year) = FullHdSource.extractFullHdMeta(html)
        return ResolvedMovieStream(
            title = title ?: MovieHtmlParser.cleanMovieTitle(MovieHtmlParser.extractTitle(html)),
            poster = MovieHtmlParser.extractPoster(html, pageUrl),
            synopsis = synopsis ?: MovieHtmlParser.extractSynopsis(html),
            year = year ?: MovieHtmlParser.extractYear(html),
            rating = MovieHtmlParser.extractRating(html),
            unavailable = true,
            trailerId = trailerId,
        )
    }
    // Only the trailer on the page: the film is not out yet. (Other sources are still asked for it by the library.)
    if (players.isEmpty()) return if (trailerId != null) trailerOnly() else null
    val found = supervisorScope {
        players.take(3).map { (_, embed) ->
            async {
                val res = probeOrNull { fetch(embed, headers, "$origin/") } ?: return@async null
                val config = FullHdSource.decodeAtomPlayerConfig(res.body)
                if (config != null) {
                    val (file, captions) = FullHdSource.parseAtomPlayerConfig(config, res.finalUrl)
                    if (file == null) return@async null
                    val streamHeaders = headers + ("Referer" to MovieHtmlParser.originOf(res.finalUrl) + "/")
                    GenericStreamResult(
                        // The atom player's address has no ".m3u8" but is always an HLS master.
                        streams = listOf(VideoQuality(height = 1080, fps = 25, videoUrl = file, audioUrl = null, isLive = false, headers = streamHeaders, isHls = true)),
                        captions = captions,
                    )
                } else {
                    val vod = FullHdSource.decodeVodStream(res.body)
                    if (vod != null) {
                        val streamHeaders = headers + ("Referer" to MovieHtmlParser.originOf(res.finalUrl) + "/")
                        GenericStreamResult(
                            streams = listOf(VideoQuality(height = 1080, fps = 25, videoUrl = vod, audioUrl = null, isLive = false, headers = streamHeaders, isHls = true)),
                            captions = FullHdSource.parseVodCaptions(res.body, res.finalUrl),
                        )
                    } else {
                        resolveGenericStreams(res.finalUrl, res.body, headers, fetch, maxDepth = 2, maxPerLevel = 3, expandHls = false)
                    }
                }
            }
        }.awaitAll()
    }.filterNotNull()
    val streams = found.flatMap { it.streams }.distinctBy { it.videoUrl }
    val captions = found.flatMap { it.captions }.distinctBy { it.url }
    val expanded = expandGenericHls(streams, fetch)
    if (expanded.streams.isEmpty() && !expanded.placeholderOnly) return null
    val (title, synopsis, year) = FullHdSource.extractFullHdMeta(html)
    return ResolvedMovieStream(
        title = title ?: MovieHtmlParser.cleanMovieTitle(MovieHtmlParser.extractTitle(html)),
        poster = MovieHtmlParser.extractPoster(html, pageUrl),
        synopsis = synopsis ?: MovieHtmlParser.extractSynopsis(html),
        year = year ?: MovieHtmlParser.extractYear(html),
        rating = MovieHtmlParser.extractRating(html),
        streams = expanded.streams,
        captions = (captions + expanded.captions).distinctBy { it.url },
        audioTracks = expanded.audioTracks,
        defaultAudioTrackId = expanded.defaultAudioTrackId,
        unavailable = expanded.streams.isEmpty() && expanded.placeholderOnly,
    )
}
