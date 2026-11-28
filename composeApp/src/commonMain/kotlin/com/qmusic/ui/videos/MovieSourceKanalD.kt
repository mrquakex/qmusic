package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

// Kanal D, the channel's own site: its series (`/diziler`), every episode (`/<series>/bolumler`, by season and page),
// and each episode's HLS master named in the page's video data (up to 1080p).
internal object KanalDSource {

    private val CARD = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*"(/([a-z0-9-]+))"[^>]*>(.*?)</a>""")
    private val IMG = Regex("""(?is)<img\b([^>]*)>""")
    private val ATTR = Regex("""(?i)\b(alt|src|data-src)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val SEASON_COUNT = Regex("""(?i)activeSeasonNumber=(\d+)(?:&amp;|&)seasonCount=(\d+)""")
    private val PAGE = Regex("""(?i)[?&](?:amp;)?page=(\d+)""")
    private val CONTENT_URL = Regex("""(?i)"contentUrl"\s*:\s*"(https?://[^"]+\.m3u8[^"]*)"""")
    private val TITLE = Regex("""(?is)<title>(.*?)</title>""")
    private val DESCRIPTION = Regex("""(?i)<meta\b[^>]*\bname\s*=\s*"description"[^>]*\bcontent\s*=\s*"([^"]+)"""")
    private val OG_IMAGE = Regex("""(?i)<meta\b[^>]*\bproperty\s*=\s*"og:image"[^>]*\bcontent\s*=\s*"([^"]+)"""")

    /** Pages of the site's menu and footer that are not series. */
    private val NOT_SERIES = setOf("diziler", "canli-yayin", "haber", "foto-galeri", "foto-galeriler", "basvurular", "yayin-akisi", "programlar")

    fun isKanalDPage(pageUrl: String): Boolean = pageUrl.contains("kanald.com.tr", ignoreCase = true)

    private fun attrsOf(imgAttrs: String): Map<String, String> =
        ATTR.findAll(imgAttrs).associate { it.groupValues[1].lowercase() to decodeEntities(it.groupValues[2].ifEmpty { it.groupValues[3] }) }

    /** The series cards of `/diziler` (a link around a poster whose alt is the name). */
    fun extractCatalogPage(html: String, pageUrl: String, sourceName: String, headers: Map<String, String> = emptyMap()): MovieCatalogPage {
        val items = ArrayList<MovieCard>()
        val seen = HashSet<String>()
        CARD.findAll(html).forEach { m ->
            if (m.groupValues[2] in NOT_SERIES) return@forEach
            val imgAttrs = IMG.find(m.groupValues[3])?.groupValues?.get(1) ?: return@forEach
            val attrs = attrsOf(imgAttrs)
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

    /** How many seasons a series' episode list offers (`activeSeasonNumber=2&seasonCount=2`), at least one. */
    fun seasonCount(html: String): Int = SEASON_COUNT.findAll(html).mapNotNull { it.groupValues[2].toIntOrNull() }.maxOrNull() ?: 1

    /** How many pages one season's episode list has (`?page=3&...`), at least one. */
    fun pageCount(html: String): Int = PAGE.findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1

    /** The episodes an episode list page links to (`/<series>/bolumler/<series>-45-bolum`), all in [season]. */
    fun extractEpisodes(html: String, pageUrl: String, slug: String, season: Int): List<MovieEpisode> =
        Regex("""(?i)href\s*=\s*"(/""" + Regex.escape(slug) + """/bolumler/[a-z0-9-]*?-(\d+)-bolum)"""").findAll(html).mapNotNull { m ->
            val n = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            val href = resolveUrl(pageUrl, m.groupValues[1]) ?: return@mapNotNull null
            MovieEpisode(season = season, episode = n, title = "$n. Bölüm", pageUrl = href)
        }.distinctBy { it.pageUrl }.toList()

    /** An episode page's HLS master: the `contentUrl` of its video data. */
    fun extractVideo(html: String): String? = CONTENT_URL.find(html)?.groupValues?.get(1)?.replace("\\/", "/")

    fun extractName(html: String): String? =
        TITLE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
            ?.substringBefore(" | ")?.substringBefore(" - ")
            ?.replace(Regex("""(?i)\s+(?:dizisi|izle).*$"""), "")
            ?.trim()?.takeIf { it.isNotEmpty() }

    fun extractDescription(html: String): String? = DESCRIPTION.find(html)?.groupValues?.get(1)?.let(::decodeEntities)

    fun extractImage(html: String): String? = OG_IMAGE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
}

/** Kanal D's series list, or null for any other source; a search is matched against it (Turkish marks ignored). */
internal suspend fun fetchKanalDCatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!KanalDSource.isKanalDPage(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val target = pageUrlOverride?.takeIf { it.isNotBlank() } ?: "$origin/diziler"
    val res = probeOrNull { fetch(target, headers, "$origin/") } ?: return null
    val page = KanalDSource.extractCatalogPage(res.body, res.finalUrl, source.name, headers)
    val q = query.trim()
    return if (q.isEmpty()) page else page.copy(items = page.items.filter { matchesQuery(it.title, q) })
}

/** At most this many episode list pages are read for one series (Arka Sokaklar has 20 seasons of pages). */
private const val KANALD_MAX_LIST_PAGES = 40

/**
 * Resolves a Kanal D series page (`/<series>`, which opens on its newest episode) or episode page
 * (`/<series>/bolumler/<series>-45-bolum`): the episodes from every season's list pages (newest seasons first when
 * there are more pages than [KANALD_MAX_LIST_PAGES]), the video from the episode page's data.
 */
internal suspend fun resolveKanalDStreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!KanalDSource.isKanalDPage(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val path = pageUrl.substringAfter("kanald.com.tr").substringBefore('?')
    val slug = Regex("""^/([a-z0-9-]+)""").find(path)?.groupValues?.get(1) ?: return null
    val isEpisode = Regex("""^/[a-z0-9-]+/bolumler/[a-z0-9-]+-\d+-bolum""").containsMatchIn(path)
    val seriesUrl = "$origin/$slug"
    val listUrl = "$seriesUrl/bolumler"
    val seriesHtml = if (!isEpisode && path.trimEnd('/') == "/$slug") html else probeOrNull { fetch(seriesUrl, headers, "$origin/") }?.body
    val firstList = probeOrNull { fetch(listUrl, headers, seriesUrl) }?.body ?: return null
    val seasons = KanalDSource.seasonCount(firstList)
    val episodes = supervisorScope {
        // Page one of every season (newest first), then the further pages each one reports, within the budget.
        val firstPages = (seasons downTo 1).map { season ->
            async {
                val url = "$listUrl?activeSeasonNumber=$season&seasonCount=$seasons"
                season to (probeOrNull { fetch(url, headers, listUrl) }?.body)
            }
        }.awaitAll()
        var budget = KANALD_MAX_LIST_PAGES - firstPages.size
        val more = firstPages.flatMap { (season, body) ->
            if (body == null) return@flatMap emptyList()
            val pages = (2..KanalDSource.pageCount(body)).toList()
            val take = pages.take(budget.coerceAtLeast(0))
            budget -= take.size
            take.map { page ->
                async {
                    val url = "$listUrl?page=$page&orderby=" + MovieHtmlParser.percentEncode("EpisodeNumber asc") + "&activeSeasonNumber=$season"
                    probeOrNull { fetch(url, headers, listUrl) }?.body?.let { KanalDSource.extractEpisodes(it, listUrl, slug, season) }.orEmpty()
                }
            }
        }.awaitAll().flatten()
        firstPages.flatMap { (season, body) -> body?.let { KanalDSource.extractEpisodes(it, listUrl, slug, season) }.orEmpty() } + more
    }.distinctBy { it.pageUrl }.sortedWith(compareBy<MovieEpisode> { it.season }.thenBy { it.episode })
    val epUrl = if (isEpisode) pageUrl else episodes.lastOrNull()?.pageUrl ?: return null
    val epHtml = if (isEpisode) html else probeOrNull { fetch(epUrl, headers, listUrl) }?.body ?: return null
    val video = KanalDSource.extractVideo(epHtml) ?: return null
    val expanded = expandGenericHls(
        listOf(VideoQuality(height = 1080, fps = 25, videoUrl = video, audioUrl = null, isLive = false, headers = headers + ("Referer" to "$origin/"))),
        fetch,
    )
    if (expanded.streams.isEmpty() && !expanded.placeholderOnly) return null
    return ResolvedMovieStream(
        title = seriesHtml?.let { KanalDSource.extractName(it) },
        poster = seriesHtml?.let { KanalDSource.extractImage(it) },
        synopsis = seriesHtml?.let { KanalDSource.extractDescription(it) },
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
