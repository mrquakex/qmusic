package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.STRIP_TAGS
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.extractJsonStringField
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl

// Show TV, the channel's own site: its series, every episode (the series page's episode picker) and each episode's
// HLS master from the player's settings.
internal object ShowTvSource {
    // ------------------------------------------------------------------ Show TV (the channel's own site)

    private val SHOWTV_CARD = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*["'](/dizi/tanitim/([a-z0-9-]+)/\d+)["'][^>]*>(.*?)</a>""")
    private val SHOWTV_IMG = Regex("""(?is)<img\b[^>]*\bsrc\s*=\s*["']([^"']+)["'][^>]*\balt\s*=\s*["']([^"']+)["']""")
    private val SHOWTV_GENRE = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*["'](/diziler/[a-z0-9-]+)["'][^>]*>(.*?)</a>""")
    private val SHOWTV_EPISODE = Regex("""(?i)["'](/dizi/tum_bolumler/([a-z0-9-]+?)-sezon-(\d+)-bolum-(\d+)-izle/\d+)["']""")
    private val SHOWTV_VIDEO = Regex("""(?is)\bdata-hope-video\s*=\s*"([^"]+)"""")
    private val SHOWTV_M3U8 = Regex("""(?s)"m3u8"\s*:\s*\[\s*\{[^}]*?"src"\s*:\s*"([^"]+)"""")
    private val SHOWTV_MP4 = Regex("""(?s)"label"\s*:\s*"(\d+)p"\s*,\s*"src"\s*:\s*"([^"]+\.mp4[^"]*)"""")

    fun isShowTvPage(pageUrl: String): Boolean = pageUrl.contains("showtv.com.tr", ignoreCase = true)

    /** The square poster Show TV keeps for each series, by its address name (`kizilcik-serbeti`). */
    fun showTvPoster(slug: String): String = "https://mo.ciner.com.tr/showtv/iu/400x400/$slug.jpg"

    /** A Show TV series list (`/diziler`, a genre, the archive): its series cards and its genres. */
    fun extractShowTvCatalogPage(html: String, pageUrl: String, sourceName: String, headers: Map<String, String> = emptyMap()): MovieCatalogPage? {
        if (!isShowTvPage(pageUrl)) return null
        val items = ArrayList<MovieCard>()
        val seen = HashSet<String>()
        SHOWTV_CARD.findAll(html).forEach { m ->
            val img = SHOWTV_IMG.find(m.groupValues[3]) ?: return@forEach
            val href = resolveUrl(pageUrl, m.groupValues[1]) ?: return@forEach
            if (!seen.add(href)) return@forEach
            val title = decodeEntities(img.groupValues[2]).trim().takeIf { it.isNotEmpty() } ?: return@forEach
            items += MovieCard(
                title = title,
                pageUrl = href,
                poster = img.groupValues[1].takeIf { it.startsWith("http") } ?: showTvPoster(m.groupValues[2]),
                qualityBadge = "YERLİ",
                sourceName = sourceName,
                headers = headers,
            )
        }
        if (items.isEmpty()) return null
        val genres = ArrayList<Pair<String, String>>()
        val seenGenres = HashSet<String>()
        SHOWTV_GENRE.findAll(html).forEach { g ->
            val href = resolveUrl(pageUrl, g.groupValues[1]) ?: return@forEach
            val label = decodeEntities(STRIP_TAGS.replace(g.groupValues[2], " ")).replace(Regex("\\s+"), " ").trim()
            if (label.length in 2..26 && seenGenres.add(label.lowercase())) genres += label to href
        }
        return MovieCatalogPage(items = items, genres = genres)
    }

    /** Show TV's search suggestions (`/arama/oneriler?q=`): only the series among them, with their posters. */
    fun parseShowTvSearchJson(json: String, origin: String, sourceName: String, headers: Map<String, String>): List<MovieCard> {
        val out = ArrayList<MovieCard>()
        Regex("""(?s)\{[^{}]*?"url"\s*:\s*"([^"]+)"[^{}]*?\}""").findAll(json).forEach { m ->
            val item = m.value
            val url = extractJsonStringField(item, "\"url\"") ?: return@forEach
            val slug = Regex("""/dizi/tanitim/([a-z0-9-]+)/\d+""").find(url)?.groupValues?.get(1) ?: return@forEach
            val title = extractJsonStringField(item, "\"title\"")
                ?.replace(Regex("""(?i)\s+(?:son|yeni)\s+b[öo]l[üu]m.*$"""), "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@forEach
            val href = resolveUrl("$origin/", url) ?: return@forEach
            if (out.none { it.pageUrl == href }) {
                out += MovieCard(title = title, pageUrl = href, poster = showTvPoster(slug), qualityBadge = "YERLİ", sourceName = sourceName, headers = headers)
            }
        }
        return out
    }

    /** Every episode a Show TV series page lists (its episode picker), as season and episode number. */
    fun extractShowTvEpisodes(html: String, pageUrl: String): List<MovieEpisode> {
        val out = LinkedHashMap<String, MovieEpisode>()
        SHOWTV_EPISODE.findAll(html).forEach { m ->
            val href = resolveUrl(pageUrl, m.groupValues[1]) ?: return@forEach
            val season = m.groupValues[3].toIntOrNull() ?: return@forEach
            val episode = m.groupValues[4].toIntOrNull() ?: return@forEach
            out.getOrPut(href) { MovieEpisode(season = season, episode = episode, title = "$episode. Bölüm", pageUrl = href) }
        }
        return out.values.sortedWith(compareBy<MovieEpisode> { it.season }.thenBy { it.episode })
    }

    /** The series page an episode page belongs to: the `/dizi/tanitim/` link whose name starts its own address. */
    fun extractShowTvSeriesUrl(html: String, pageUrl: String): String? {
        val own = SHOWTV_EPISODE.find("\"" + pageUrl.substringAfter("showtv.com.tr") + "\"")?.groupValues?.get(2)
        val links = Regex("""(?i)["'](/dizi/tanitim/([a-z0-9-]+)/\d+)["']""").findAll(html).toList()
        val pick = links.firstOrNull { own != null && own.startsWith(it.groupValues[2]) } ?: return null
        return resolveUrl(pageUrl, pick.groupValues[1])
    }

    /** An episode page's video: the HLS master in its player's settings, or else its sharpest MP4. */
    fun extractShowTvVideo(html: String): String? {
        val settings = SHOWTV_VIDEO.find(html)?.groupValues?.get(1)?.let(::decodeEntities) ?: return null
        SHOWTV_M3U8.find(settings)?.groupValues?.get(1)?.replace("\\/", "/")?.let { return it }
        return SHOWTV_MP4.findAll(settings).maxByOrNull { it.groupValues[1].toIntOrNull() ?: 0 }
            ?.groupValues?.get(2)?.replace("\\/", "/")
    }
}

/**
 * Show TV's series lists and search, or null for any other source. The home is `/diziler` (the series on air); the
 * search goes to the site's own suggestions, which name the series pages.
 */
internal suspend fun fetchShowTvCatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!ShowTvSource.isShowTvPage(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val q = query.trim()
    if (q.isNotEmpty() && pageUrlOverride.isNullOrBlank()) {
        val url = "$origin/arama/oneriler?q=" + MovieHtmlParser.percentEncode(q)
        val res = probeOrNull { fetch(url, headers + ("X-Requested-With" to "XMLHttpRequest"), "$origin/") } ?: return MovieCatalogPage()
        return MovieCatalogPage(items = ShowTvSource.parseShowTvSearchJson(res.body, origin, source.name, headers))
    }
    val target = pageUrlOverride?.takeIf { it.isNotBlank() } ?: (origin + source.catalogPath.trim().ifEmpty { "/diziler" })
    val res = probeOrNull { fetch(target, headers, "$origin/") } ?: return null
    return ShowTvSource.extractShowTvCatalogPage(res.body, res.finalUrl, source.name, headers) ?: MovieCatalogPage()
}

/**
 * Resolves a Show TV series page (`/dizi/tanitim/...`, which opens on its newest episode) or episode page
 * (`/dizi/tum_bolumler/...`): every episode comes from the series page's episode picker, the video from the episode
 * page's player settings (an HLS master up to 1080p, played without the site's ads).
 */
internal suspend fun resolveShowTvStreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!ShowTvSource.isShowTvPage(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val isEpisode = pageUrl.contains("/tum_bolumler/", ignoreCase = true)
    val seriesUrl = if (isEpisode) ShowTvSource.extractShowTvSeriesUrl(html, pageUrl) else pageUrl.takeIf { it.contains("/dizi/tanitim/") }
    val seriesHtml = when {
        !isEpisode -> html
        seriesUrl != null -> probeOrNull { fetch(seriesUrl, headers, "$origin/") }?.body
        else -> null
    }
    val episodes = seriesHtml?.let { ShowTvSource.extractShowTvEpisodes(it, seriesUrl ?: pageUrl) }.orEmpty()
    val epUrl = if (isEpisode) pageUrl else episodes.lastOrNull()?.pageUrl ?: return null
    val epHtml = if (isEpisode) html else probeOrNull { fetch(epUrl, headers, pageUrl) }?.body ?: return null
    val video = ShowTvSource.extractShowTvVideo(epHtml) ?: return null
    val streamHeaders = headers + ("Referer" to "$origin/")
    val expanded = expandGenericHls(
        listOf(VideoQuality(height = 1080, fps = 25, videoUrl = video, audioUrl = null, isLive = false, headers = streamHeaders)),
        fetch,
    )
    if (expanded.streams.isEmpty() && !expanded.placeholderOnly) return null
    val seriesTitle = seriesHtml?.let { MovieHtmlParser.extractTitle(it) }
        ?.replace(Regex("""(?i)\s*\|\s*Show\s*TV.*$"""), "")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    return ResolvedMovieStream(
        title = seriesTitle ?: MovieHtmlParser.cleanMovieTitle(MovieHtmlParser.extractTitle(epHtml)),
        poster = seriesHtml?.let { MovieHtmlParser.extractPoster(it, seriesUrl ?: pageUrl) } ?: MovieHtmlParser.extractPoster(epHtml, epUrl),
        synopsis = seriesHtml?.let { MovieHtmlParser.extractSynopsis(it) },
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
