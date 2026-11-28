package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.extractJsonStringField
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

// NOW (formerly FOX), the channel's own site: its series (`/dizi-izle`, `/dizi-arsivi`), every episode by season (the
// site's `/ajax/videos` list), and each episode's signed HLS master from `/ajax/stream`.
internal object NowSource {

    private val CARD = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*"(?:https?://www\.nowtv\.com\.tr)?(/([A-Za-z0-9-]+)/izle)"[^>]*>(.*?)</a>""")
    private val IMG = Regex("""(?is)<img\b([^>]*)>""")
    private val ATTR = Regex("""(?i)\b(alt|src|data-src)\s*=\s*"([^"]*)"""")
    private val PROGRAM_ID = Regex("""(?i)data-program-id\s*=\s*"(\d+)"""")
    private val SEASON_SELECT = Regex("""(?is)<select\b[^>]*\bid\s*=\s*"video-filter-changer"[^>]*>(.*?)<select""")
    private val SEASON_OPTION = Regex("""(?i)<option\b[^>]*\bvalue\s*=\s*"(\d+)"""")
    private val VIDEO_ID = Regex("""(?i)id\s*=\s*"ADMPlayer_\d+"[^>]*\bdata-video-id\s*=\s*"(\d+)"""")
    private val TITLE = Regex("""(?is)<title>(.*?)</title>""")
    private val DESCRIPTION = Regex("""(?i)<meta\b[^>]*\bname\s*=\s*"description"[^>]*\bcontent\s*=\s*"([^"]+)"""")
    private val OG_IMAGE = Regex("""(?i)<meta\b[^>]*\bproperty\s*=\s*"og:image"[^>]*\bcontent\s*=\s*"([^"]+)"""")

    fun isNowPage(pageUrl: String): Boolean = pageUrl.contains("nowtv.com.tr", ignoreCase = true)

    /** The series cards of `/dizi-izle` or `/dizi-arsivi` (a link to `/<Series>/izle` around its poster). */
    fun extractCatalogPage(html: String, pageUrl: String, sourceName: String, headers: Map<String, String> = emptyMap()): MovieCatalogPage {
        val items = ArrayList<MovieCard>()
        val seen = HashSet<String>()
        CARD.findAll(html).forEach { m ->
            val imgAttrs = IMG.find(m.groupValues[3])?.groupValues?.get(1) ?: return@forEach
            val attrs = ATTR.findAll(imgAttrs).associate { it.groupValues[1].lowercase() to decodeEntities(it.groupValues[2]) }
            val title = attrs["alt"]?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            val href = resolveUrl(pageUrl, m.groupValues[1]) ?: return@forEach
            if (!seen.add(href)) return@forEach
            items += MovieCard(
                title = title,
                pageUrl = href,
                poster = (attrs["data-src"] ?: attrs["src"])?.takeIf { it.startsWith("http") },
                qualityBadge = "YERLİ",
                sourceName = sourceName,
                headers = headers,
            )
        }
        return MovieCatalogPage(items = items)
    }

    fun extractProgramId(html: String): String? = PROGRAM_ID.find(html)?.groupValues?.get(1)

    /** The seasons the episode list offers (its season picker), newest first as the site lists them. */
    fun extractSeasons(html: String): List<Int> =
        SEASON_SELECT.find(html)?.groupValues?.get(1)?.let { body -> SEASON_OPTION.findAll(body).mapNotNull { it.groupValues[1].toIntOrNull() }.distinct().toList() }
            .orEmpty()

    /** The episodes a list (a page, or the HTML inside `/ajax/videos`' answer) links to, all in [season]. */
    fun extractEpisodes(text: String, origin: String, slug: String, season: Int): List<MovieEpisode> {
        val html = text.replace("\\/", "/").replace("\\\"", "\"")
        return Regex("""(?i)href\s*=\s*"(?:https?://www\.nowtv\.com\.tr)?(/""" + Regex.escape(slug) + """/bolum/(\d+))"""").findAll(html).mapNotNull { m ->
            val n = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            MovieEpisode(season = season, episode = n, title = "$n. Bölüm", pageUrl = resolveUrl("$origin/", m.groupValues[1]) ?: return@mapNotNull null)
        }.distinctBy { it.pageUrl }.toList()
    }

    /** An episode page's video id (`<div id="ADMPlayer_137856" ... data-video-id="137856">`). */
    fun extractVideoId(html: String): String? = VIDEO_ID.find(html)?.groupValues?.get(1)

    /** The signed HLS address in `/ajax/stream`'s answer (`{"code":200,"video_url":"..."}`). */
    fun parseStreamAnswer(json: String): String? =
        extractJsonStringField(json, "\"video_url\"")?.takeIf { it.startsWith("http", ignoreCase = true) }

    fun extractName(html: String): String? =
        TITLE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
            ?.substringBefore(" | ")?.substringBefore(" - ")
            ?.replace(Regex("""(?i)\s+(?:dizisi|izle|son b[öo]l[üu]m).*$"""), "")
            ?.trim()?.takeIf { it.isNotEmpty() }

    fun extractDescription(html: String): String? = DESCRIPTION.find(html)?.groupValues?.get(1)?.let(::decodeEntities)

    fun extractImage(html: String): String? = OG_IMAGE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
}

/**
 * NOW's series: those on air (`/dizi-izle`) and, for a search, the archive too (`/dizi-arsivi`), matched by name with
 * Turkish marks ignored. Null for any other source.
 */
internal suspend fun fetchNowCatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!NowSource.isNowPage(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val q = query.trim()
    if (!pageUrlOverride.isNullOrBlank() || q.isEmpty()) {
        val target = pageUrlOverride?.takeIf { it.isNotBlank() } ?: "$origin/dizi-izle"
        val res = probeOrNull { fetch(target, headers, "$origin/") } ?: return null
        return NowSource.extractCatalogPage(res.body, res.finalUrl, source.name, headers)
    }
    val pages = supervisorScope {
        listOf("$origin/dizi-izle", "$origin/dizi-arsivi").map { url ->
            async { probeOrNull { fetch(url, headers, "$origin/") }?.let { NowSource.extractCatalogPage(it.body, it.finalUrl, source.name, headers).items }.orEmpty() }
        }.awaitAll()
    }
    return MovieCatalogPage(items = pages.flatten().distinctBy { it.pageUrl }.filter { matchesQuery(it.title, q) })
}

/** NOW's episode list gives this many a page, and a season is read for at most this many pages. */
private const val NOW_PAGE_SIZE = 24
private const val NOW_MAX_PAGES = 12

/**
 * Resolves a NOW series page (`/<Series>/izle`, which opens on its newest episode) or episode page
 * (`/<Series>/bolum/23`): the episodes of every season from the site's `/ajax/videos` list (NOW numbers episodes
 * through the whole series, so each address is unique), the stream from `/ajax/stream` (a signed HLS master).
 */
internal suspend fun resolveNowStreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
    postForm: ScraperFormPoster,
): ResolvedMovieStream? {
    if (!NowSource.isNowPage(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val path = pageUrl.substringAfter("nowtv.com.tr").substringBefore('?')
    val slug = Regex("""^/([A-Za-z0-9-]+)/(?:izle|bolum/\d+)""").find(path)?.groupValues?.get(1) ?: return null
    val isEpisode = Regex("""^/[A-Za-z0-9-]+/bolum/\d+""").containsMatchIn(path)
    val seriesUrl = "$origin/$slug/izle"
    val seriesHtml = if (!isEpisode) html else probeOrNull { fetch(seriesUrl, headers, "$origin/") }?.body ?: html
    val ajax = headers + mapOf("X-Requested-With" to "XMLHttpRequest", "Referer" to seriesUrl)
    val programId = NowSource.extractProgramId(seriesHtml) ?: NowSource.extractProgramId(html)
    // The season picker is on episode pages only: from the series page, one of its episodes is read for it.
    val seasons = NowSource.extractSeasons(html).ifEmpty {
        val anyEpisode = NowSource.extractEpisodes(seriesHtml, origin, slug, 1).maxByOrNull { it.episode }?.pageUrl
        anyEpisode?.let { url -> probeOrNull { fetch(url, headers, seriesUrl) }?.body }?.let { NowSource.extractSeasons(it) }.orEmpty()
    }
    val episodes = if (programId != null && seasons.isNotEmpty()) {
        supervisorScope {
            seasons.take(12).map { season ->
                async {
                    // The site gives at most 24 a page (a bigger count returns nothing): pages are read until one is
                    // empty or the season's count is reached.
                    val found = ArrayList<MovieEpisode>()
                    for (page in 0 until NOW_MAX_PAGES) {
                        val form = mapOf(
                            "filter" to "season", "program_id" to programId, "season" to season.toString(), "page" to page.toString(),
                            "type" to "2", "count" to NOW_PAGE_SIZE.toString(), "orderBy" to "id", "sorting" to "DESC",
                        )
                        val body = probeOrNull { postForm("$origin/ajax/videos", form, ajax) }?.body ?: break
                        val eps = NowSource.extractEpisodes(body, origin, slug, season)
                        if (eps.isEmpty()) break
                        found += eps
                        val total = Regex(""""count"\s*:\s*(\d+)""").find(body)?.groupValues?.get(1)?.toIntOrNull() ?: break
                        if ((page + 1) * NOW_PAGE_SIZE >= total) break
                    }
                    found
                }
            }.awaitAll().flatten()
        }
    } else {
        NowSource.extractEpisodes(seriesHtml, origin, slug, 1)
    }.distinctBy { it.pageUrl }.sortedWith(compareBy<MovieEpisode> { it.season }.thenBy { it.episode })
    val epUrl = if (isEpisode) pageUrl else episodes.lastOrNull()?.pageUrl ?: return null
    val epHtml = if (isEpisode) html else probeOrNull { fetch(epUrl, headers, seriesUrl) }?.body ?: return null
    val videoId = NowSource.extractVideoId(epHtml) ?: return null
    val answer = probeOrNull { postForm("$origin/ajax/stream", mapOf("video_id" to videoId), headers + mapOf("X-Requested-With" to "XMLHttpRequest", "Referer" to epUrl)) }
        ?.body ?: return null
    val hls = NowSource.parseStreamAnswer(answer) ?: return null
    val expanded = expandGenericHls(
        listOf(VideoQuality(height = 1080, fps = 25, videoUrl = hls, audioUrl = null, isLive = false, headers = headers + ("Referer" to "$origin/"))),
        fetch,
    )
    if (expanded.streams.isEmpty() && !expanded.placeholderOnly) return null
    return ResolvedMovieStream(
        title = NowSource.extractName(seriesHtml),
        poster = NowSource.extractImage(seriesHtml),
        synopsis = NowSource.extractDescription(seriesHtml),
        streams = expanded.streams,
        audioTracks = expanded.audioTracks,
        defaultAudioTrackId = expanded.defaultAudioTrackId,
        seasons = episodes.map { it.season }.distinct().sorted(),
        seriesOrigin = origin,
        seriesUrl = seriesUrl,
        episodes = episodes,
        activeEpisodeUrl = epUrl,
        unavailable = expanded.streams.isEmpty() && expanded.placeholderOnly,
    )
}
