package com.qmusic.ui.videos

import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

// TRT 1, the channel's own site: its series (`/diziler`, paged), every episode (`/diziler/<series>/bolum/<page>`), and
// each episode as the channel's own full upload on YouTube, played through the app's YouTube engine.
internal object Trt1Source {

    private val CARD = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*"(/diziler/([a-z][a-z0-9-]*))"[^>]*>(.*?)</a>""")
    private val IMG = Regex("""(?is)<img\b([^>]*)>""")
    private val ATTR = Regex("""(?i)\b(alt|src)\s*=\s*"([^"]*)"""")
    private val LIST_PAGE = Regex("""href\s*=\s*"/diziler/(\d+)"""")
    private val EPISODE = Regex("""(?i)href\s*=\s*"(/diziler/([a-z0-9-]+)/bolum/(\d+)-bolum)"""")
    private val YOUTUBE = Regex("""(?i)"(?:contentUrl|embedUrl)"\s*:\s*"https?://(?:www\.)?(?:youtube\.com/(?:watch\?v=|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})""")
    private val TITLE = Regex("""(?is)<title>(.*?)</title>""")
    private val DESCRIPTION = Regex("""(?i)<meta\b[^>]*\bname\s*=\s*"description"[^>]*\bcontent\s*=\s*"([^"]+)"""")
    private val OG_IMAGE = Regex("""(?i)<meta\b[^>]*\bproperty\s*=\s*"og:image"[^>]*\bcontent\s*=\s*"([^"]+)"""")

    fun isTrt1Page(pageUrl: String): Boolean = pageUrl.contains("trt1.com.tr", ignoreCase = true)

    /** The series cards of a `/diziler` page (each a link with its picture), and the next list page if there is one. */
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
                poster = attrs["src"]?.takeIf { it.startsWith("http") },
                qualityBadge = "YERLİ",
                sourceName = sourceName,
                headers = headers,
            )
        }
        val current = Regex("""/diziler/(\d+)/?$""").find(pageUrl)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val next = LIST_PAGE.findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }.filter { it == current + 1 }.firstOrNull()
        return MovieCatalogPage(items = items, nextPageUrl = next?.let { resolveUrl(pageUrl, "/diziler/$it") })
    }

    /** How many pages a `/diziler` list has (its highest page link). */
    fun listPageCount(html: String): Int = LIST_PAGE.findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1

    /** How many pages a series' episode list has (`/diziler/<series>/bolum/2`, ...). */
    fun episodePageCount(html: String, slug: String): Int =
        Regex("""href\s*=\s*"/diziler/""" + Regex.escape(slug) + """/bolum/(\d+)"""").findAll(html)
            .mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1

    /** The episodes an episode list page links to; TRT numbers them through the whole series, so all are season 1. */
    fun extractEpisodes(html: String, pageUrl: String, slug: String): List<MovieEpisode> =
        EPISODE.findAll(html).mapNotNull { m ->
            if (m.groupValues[2] != slug) return@mapNotNull null
            val n = m.groupValues[3].toIntOrNull() ?: return@mapNotNull null
            val href = resolveUrl(pageUrl, m.groupValues[1]) ?: return@mapNotNull null
            MovieEpisode(season = 1, episode = n, title = "$n. Bölüm", pageUrl = href)
        }.distinctBy { it.pageUrl }.toList()

    /** The YouTube video an episode page's video data names (the channel's own full upload). */
    fun extractYouTubeId(html: String): String? = YOUTUBE.find(html)?.groupValues?.get(1)

    fun extractName(html: String): String? =
        TITLE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
            ?.substringBefore(" | ")?.substringBefore(" - ")
            ?.replace(Regex("""(?i)\s+(?:dizisi|izle).*$"""), "")
            ?.trim()?.takeIf { it.isNotEmpty() }

    fun extractDescription(html: String): String? = DESCRIPTION.find(html)?.groupValues?.get(1)?.let(::decodeEntities)

    /** The series' picture from its page (the channel's logo, which some pages give instead, is not one). */
    fun extractImage(html: String): String? =
        OG_IMAGE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)?.takeIf { !it.contains("/icons/") && !it.contains("logo", ignoreCase = true) }
}

/**
 * TRT 1's series list, or null for any other source. A search goes through every list page at once and keeps the
 * series whose name matches (Turkish marks ignored).
 */
internal suspend fun fetchTrt1CatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!Trt1Source.isTrt1Page(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val q = query.trim()
    val first = pageUrlOverride?.takeIf { it.isNotBlank() } ?: "$origin/diziler"
    val res = probeOrNull { fetch(first, headers, "$origin/") } ?: return null
    val page = Trt1Source.extractCatalogPage(res.body, res.finalUrl, source.name, headers)
    if (q.isEmpty() || !pageUrlOverride.isNullOrBlank()) return page
    val pages = Trt1Source.listPageCount(res.body).coerceAtMost(12)
    val more = supervisorScope {
        (2..pages).map { n ->
            async {
                probeOrNull { fetch("$origin/diziler/$n", headers, "$origin/diziler") }
                    ?.let { Trt1Source.extractCatalogPage(it.body, it.finalUrl, source.name, headers).items }
                    .orEmpty()
            }
        }.awaitAll().flatten()
    }
    return MovieCatalogPage(items = (page.items + more).distinctBy { it.pageUrl }.filter { matchesQuery(it.title, q) })
}

/**
 * Resolves a TRT 1 series page (`/diziler/<series>`, which opens on its newest episode) or episode page
 * (`/diziler/<series>/bolum/14-bolum`). TRT puts its full episodes on its YouTube channels, so the answer carries the
 * video's id with no streams of its own; the film library looks it up with the app's YouTube engine.
 */
internal suspend fun resolveTrt1StreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!Trt1Source.isTrt1Page(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val slug = Regex("""/diziler/([a-z][a-z0-9-]*)""").find(pageUrl)?.groupValues?.get(1) ?: return null
    val isEpisode = Regex("""/bolum/\d+-bolum""").containsMatchIn(pageUrl)
    val seriesUrl = "$origin/diziler/$slug"
    val seriesHtml = if (!isEpisode && pageUrl.trimEnd('/').endsWith("/diziler/$slug")) html
    else probeOrNull { fetch(seriesUrl, headers, "$origin/diziler") }?.body
    val listUrl = "$seriesUrl/bolum"
    val listHtml = probeOrNull { fetch(listUrl, headers, seriesUrl) }?.body ?: return null
    val pageCount = Trt1Source.episodePageCount(listHtml, slug).coerceAtMost(20)
    val episodes = supervisorScope {
        val first = async { Trt1Source.extractEpisodes(listHtml, listUrl, slug) }
        val rest = (2..pageCount).map { n ->
            async {
                probeOrNull { fetch("$listUrl/$n", headers, listUrl) }
                    ?.let { Trt1Source.extractEpisodes(it.body, it.finalUrl, slug) }
                    .orEmpty()
            }
        }
        (listOf(first) + rest).awaitAll().flatten()
    }.distinctBy { it.pageUrl }.sortedBy { it.episode }
    val epUrl = if (isEpisode) pageUrl else episodes.lastOrNull()?.pageUrl ?: return null
    val epHtml = if (isEpisode) html else probeOrNull { fetch(epUrl, headers, listUrl) }?.body ?: return null
    val youtubeId = Trt1Source.extractYouTubeId(epHtml) ?: return null
    return ResolvedMovieStream(
        title = seriesHtml?.let { Trt1Source.extractName(it) },
        poster = seriesHtml?.let { Trt1Source.extractImage(it) },
        synopsis = seriesHtml?.let { Trt1Source.extractDescription(it) },
        seasons = if (episodes.isEmpty()) emptyList() else listOf(1),
        seriesOrigin = origin,
        seriesUrl = seriesUrl,
        episodes = episodes,
        activeEpisodeUrl = epUrl,
        youtubeId = youtubeId,
    )
}
