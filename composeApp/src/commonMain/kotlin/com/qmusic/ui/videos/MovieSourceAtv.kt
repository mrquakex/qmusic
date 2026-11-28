package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

// ATV, the channel's own site: the series in its menu, every episode (the episode picker of `/<series>/bolumler`, and
// the season list endpoint for the other seasons), and each episode's 1080p MP4 from the page's video data.
internal object AtvSource {

    private val MENU_SERIES = Regex("""(?is)<a\s+href\s*=\s*"(/[a-z0-9-]+)"(?:\s+data-prop\s*=\s*"[^"]*")?\s+class\s*=\s*"blankpage"[^>]*>([^<]+)""")
    private val TITLE = Regex("""(?is)<title>(.*?)</title>""")
    private val DESCRIPTION = Regex("""(?i)<meta\b[^>]*\bname\s*=\s*"description"[^>]*\bcontent\s*=\s*"([^"]+)"""")
    // An `<option value="...">` of the page, or a `"Value":"..."` of the season list endpoint's JSON.
    private val EPISODE_OPTION = Regex("""(?i)(?:value\s*=\s*|"value"\s*:\s*)"(/([a-z0-9-]+)/(\d+)-bolum/izle)"""")
    private val SEASON_SELECT = Regex("""(?is)<select\b[^>]*\bid\s*=\s*"season-combobox"[^>]*>(.*?)</select>""")
    private val SEASON_OPTION = Regex("""(?i)<option\b[^>]*\bvalue\s*=\s*"(\d+)"""")
    private val SERIES_ID = Regex("""(?i)id\s*=\s*"category-id"\s+value\s*=\s*"([0-9a-f-]+)"""")
    private val VIDEO_TYPE = Regex("""(?i)id\s*=\s*"video-type-id"\s+value\s*=\s*"(\d+)"""")
    private val CONTENT_URL = Regex("""(?i)"contentUrl"\s*:\s*"(https?://[^"]+\.(?:mp4|m3u8)[^"]*)"""")
    private val OG_IMAGE = Regex("""(?i)<meta\b[^>]*\bproperty\s*=\s*"og:image"[^>]*\bcontent\s*=\s*"([^"]+)"""")

    fun isAtvPage(pageUrl: String): Boolean = pageUrl.contains("atv.com.tr", ignoreCase = true)

    /** The series named in the site's menu (on air now): address and name, without the menu's other pages. */
    fun extractMenuSeries(html: String, pageUrl: String): List<Pair<String, String>> {
        val skip = setOf("/diziler", "/eski-diziler", "/canli-yayin", "/a2tv", "/dizi-tv", "/bize-ulasin", "/adblock")
        return MENU_SERIES.findAll(html).mapNotNull { m ->
            val path = m.groupValues[1]
            if (path in skip) return@mapNotNull null
            val name = decodeEntities(m.groupValues[2]).replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            (resolveUrl(pageUrl, path) ?: return@mapNotNull null) to name
        }.distinctBy { it.first }.toList()
    }

    /** The episodes an episode picker lists (`<option value="/series/10-bolum/izle">`), all in [season]. */
    fun extractEpisodeOptions(text: String, pageUrl: String, season: Int): List<MovieEpisode> =
        EPISODE_OPTION.findAll(text.replace("\\/", "/")).mapNotNull { m ->
            val n = m.groupValues[3].toIntOrNull() ?: return@mapNotNull null
            val href = resolveUrl(pageUrl, m.groupValues[1]) ?: return@mapNotNull null
            MovieEpisode(season = season, episode = n, title = "$n. Bölüm", pageUrl = href)
        }.distinctBy { it.pageUrl }.toList()

    /** The seasons a series' episode page offers, or empty when it has a single season. */
    fun extractSeasons(html: String): List<Int> =
        SEASON_SELECT.find(html)?.groupValues?.get(1)?.let { body -> SEASON_OPTION.findAll(body).mapNotNull { it.groupValues[1].toIntOrNull() }.distinct().sorted().toList() }
            .orEmpty()

    fun extractSeriesId(html: String): String? = SERIES_ID.find(html)?.groupValues?.get(1)

    fun extractVideoType(html: String): String = VIDEO_TYPE.find(html)?.groupValues?.get(1) ?: "10"

    /** An episode page's video file: the `contentUrl` of its video data (a 1080p MP4). */
    fun extractVideo(html: String): String? = CONTENT_URL.find(html)?.groupValues?.get(1)?.replace("\\/", "/")

    /** A series' name from its own page's title ("Güneşin Doğduğu Yer Dizisi - Dizi İzle, Tüm Bölümler | atv"). */
    fun extractName(html: String): String? =
        TITLE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
            ?.substringBefore(" - ")
            ?.replace(Regex("""(?i)\s+dizisi\s*$"""), "")
            ?.replace(Regex("\\s+"), " ")?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun extractDescription(html: String): String? = DESCRIPTION.find(html)?.groupValues?.get(1)?.let(::decodeEntities)

    /** A picture of the series: its page's image, or else the first of the site's images named after it. */
    fun extractImage(html: String, slug: String): String? =
        OG_IMAGE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
            ?: Regex("""https?://[^"' ]*tmgrup\.com\.tr[^"' ]*""" + Regex.escape(slug) + """[^"' ]*\.(?:jpg|jpeg|png|webp)""")
                .find(html)?.value
}

/**
 * ATV's series (the ones on air, from the site's menu), with each series' picture taken from its own page; a search is
 * matched against that list. Null for any other source.
 */
internal suspend fun fetchAtvCatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!AtvSource.isAtvPage(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val target = pageUrlOverride?.takeIf { it.isNotBlank() } ?: "$origin/diziler"
    val res = probeOrNull { fetch(target, headers, "$origin/") } ?: return null
    val q = query.trim()
    val series = AtvSource.extractMenuSeries(res.body, res.finalUrl)
        .filter { (_, name) -> q.isEmpty() || matchesQuery(name, q) }
        .take(24)
    val cards = supervisorScope {
        series.map { (url, name) ->
            async {
                val page = probeOrNull { fetch(url, headers, "$origin/") }?.body
                MovieCard(
                    title = name,
                    pageUrl = url,
                    poster = page?.let { AtvSource.extractImage(it, url.substringAfterLast('/')) },
                    qualityBadge = "YERLİ",
                    sourceName = source.name,
                    headers = headers,
                )
            }
        }.awaitAll()
    }
    return MovieCatalogPage(items = cards)
}

/**
 * Resolves an ATV series page (`/<series>`, which opens on its newest episode) or episode page
 * (`/<series>/10-bolum/izle`): every episode from `/<series>/bolumler` (and the season list endpoint when there are
 * several seasons), the video from the episode page's data (a 1080p MP4 reached through a short redirect).
 */
internal suspend fun resolveAtvStreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!AtvSource.isAtvPage(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val path = pageUrl.substringAfter("atv.com.tr").substringBefore('?')
    val slug = Regex("""^/([a-z0-9-]+)""").find(path)?.groupValues?.get(1) ?: return null
    val isEpisode = Regex("""^/[a-z0-9-]+/\d+-bolum/izle""").containsMatchIn(path)
    val seriesUrl = "$origin/$slug"
    val listUrl = "$seriesUrl/bolumler"
    val listHtml = probeOrNull { fetch(listUrl, headers, seriesUrl) }?.body ?: return null
    val seriesHtml = if (!isEpisode && path.trimEnd('/') == "/$slug") html else probeOrNull { fetch(seriesUrl, headers, "$origin/") }?.body
    val seasons = AtvSource.extractSeasons(listHtml)
    val seriesId = AtvSource.extractSeriesId(listHtml)
    val episodes = if (seasons.size > 1 && seriesId != null) {
        val type = AtvSource.extractVideoType(listHtml)
        supervisorScope {
            seasons.take(12).map { season ->
                async {
                    val url = "$origin/ajax/get-season-episode-list?seriesid=$seriesId&season=$season&type=$type"
                    probeOrNull { fetch(url, headers + ("Accept" to "application/json"), listUrl) }?.body
                        ?.let { AtvSource.extractEpisodeOptions(it, origin + "/", season) }
                        .orEmpty()
                }
            }.awaitAll().flatten()
        }
    } else {
        AtvSource.extractEpisodeOptions(listHtml, listUrl, seasons.singleOrNull() ?: 1)
    }.filter { it.pageUrl.contains("/$slug/") }
        .distinctBy { it.pageUrl }
        .sortedWith(compareBy<MovieEpisode> { it.season }.thenBy { it.episode })
    val epUrl = if (isEpisode) pageUrl else episodes.lastOrNull()?.pageUrl ?: return null
    val epHtml = if (isEpisode) html else probeOrNull { fetch(epUrl, headers, listUrl) }?.body ?: return null
    val video = AtvSource.extractVideo(epHtml) ?: return null
    val height = Regex("""_(\d{3,4})p_""").find(video)?.groupValues?.get(1)?.toIntOrNull() ?: 1080
    val streams = expandGenericHls(
        listOf(VideoQuality(height = height, fps = 25, videoUrl = video, audioUrl = null, isLive = false, headers = headers + ("Referer" to "$origin/"))),
        fetch,
    )
    if (streams.streams.isEmpty() && !streams.placeholderOnly) return null
    return ResolvedMovieStream(
        title = seriesHtml?.let { AtvSource.extractName(it) },
        poster = seriesHtml?.let { AtvSource.extractImage(it, slug) } ?: AtvSource.extractImage(listHtml, slug),
        synopsis = seriesHtml?.let { AtvSource.extractDescription(it) },
        streams = streams.streams,
        audioTracks = streams.audioTracks,
        defaultAudioTrackId = streams.defaultAudioTrackId,
        seasons = episodes.map { it.season }.distinct().sorted(),
        seriesOrigin = origin,
        seriesUrl = seriesUrl,
        episodes = episodes,
        activeEpisodeUrl = epUrl,
        unavailable = streams.streams.isEmpty() && streams.placeholderOnly,
    )
}
