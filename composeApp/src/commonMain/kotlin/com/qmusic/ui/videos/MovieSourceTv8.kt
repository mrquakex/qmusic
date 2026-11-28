package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

// TV8, the channel's own site: its series and shows (MasterChef, Survivor...), their full episodes from
// `/<show>/tum-bolumler` (paged), and each episode's signed HLS master named in the page.
internal object Tv8Source {

    private val CARD = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*"(?:https://www\.tv8\.com\.tr)?(/([a-z0-9-]+))"[^>]*>(.*?)</a>""")
    private val IMG = Regex("""(?is)<img\b([^>]*)>""")
    private val ATTR = Regex("""(?i)\b(alt|src|data-src)\s*=\s*"([^"]*)"""")
    private val LIST_PAGE = Regex("""tum-bolumler\?page=(\d+)""")
    private val HLS = Regex("""https://video-cdn\.tv8\.com\.tr/[^"'\s<>]+?playlist\.m3u8[^"'\s<>]*""")
    private val MP4 = Regex(""""contentUrl"\s*:\s*"(https://[^"]+\.mp4[^"]*)"""")
    private val TITLE = Regex("""(?is)<title>(.*?)</title>""")
    private val DESCRIPTION = Regex("""(?i)<meta\b[^>]*\bname\s*=\s*"description"[^>]*\bcontent\s*=\s*"([^"]+)"""")
    private val OG_IMAGE = Regex("""(?i)<meta\b[^>]*\bproperty\s*=\s*"og:image"[^>]*\bcontent\s*=\s*"([^"]+)"""")

    /** Clips that are not episodes. */
    private val NOT_EPISODE = Regex("""(?i)tanitim|fragman|ozet|kisa-video|kamera-arkasi|klip|sahne|ozel-video""")
    private val EPISODE_NUMBER = Regex("""(?i)-(\d{1,4})-bolum""")
    private val NUMERIC_DATE = Regex("""(?<!\d)(\d{1,2})-(\d{1,2})-(\d{4})(?!\d)""")
    private val MONTHS = listOf("ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik")
    // "10112026" or "1112026": day, two-digit month, year run together.
    private val COMPACT_DATE = Regex("""(?<!\d)(\d{1,2})(\d{2})(20\d{2})(?!\d)""")
    private val WORD_DATE = Regex("""(?i)(?<!\d)(\d{1,2})-(""" + MONTHS.joinToString("|") + """)-(\d{4})(?!\d)""")

    fun isTv8Page(pageUrl: String): Boolean = pageUrl.contains("tv8.com.tr", ignoreCase = true)

    /** The show cards of `/diziler` or `/programlar` (a link around a picture whose alt is the name). */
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

    /** How many pages `/<show>/tum-bolumler` has (its highest `?page=` link). */
    fun listPageCount(html: String): Int = LIST_PAGE.findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1

    /** A full episode found in a list: its page, the site's id (which grows with time), and its number or date. */
    internal data class Tv8Episode(val pageUrl: String, val id: Long, val number: Int?, val label: String?)

    /**
     * The full episodes a list page links to (`/<show>/<name>-<id>-video.htm`): those whose name carries an episode
     * number or an air date, without trailers, recaps and clips.
     */
    fun extractEpisodes(html: String, pageUrl: String, slug: String): List<Tv8Episode> =
        Regex("""(?i)href\s*=\s*"(?:https://www\.tv8\.com\.tr)?(/""" + Regex.escape(slug) + """/([a-z0-9-]+)-(\d+)-video\.htm)"""").findAll(html).mapNotNull { m ->
            val name = m.groupValues[2]
            if (NOT_EPISODE.containsMatchIn(name)) return@mapNotNull null
            val number = EPISODE_NUMBER.find(name)?.groupValues?.get(1)?.toIntOrNull()
            val label = NUMERIC_DATE.find(name)?.let { d -> "${d.groupValues[1].padStart(2, '0')}.${d.groupValues[2].padStart(2, '0')}.${d.groupValues[3]}" }
                ?: WORD_DATE.find(name)?.let { d ->
                    val month = MONTHS.indexOf(d.groupValues[2].lowercase()) + 1
                    "${d.groupValues[1].padStart(2, '0')}.${month.toString().padStart(2, '0')}.${d.groupValues[3]}"
                }
                ?: COMPACT_DATE.find(name)?.takeIf { (it.groupValues[2].toIntOrNull() ?: 0) in 1..12 }?.let { d ->
                    "${d.groupValues[1].padStart(2, '0')}.${d.groupValues[2]}.${d.groupValues[3]}"
                }
            if (number == null && label == null) return@mapNotNull null
            Tv8Episode(resolveUrl(pageUrl, m.groupValues[1]) ?: return@mapNotNull null, m.groupValues[3].toLongOrNull() ?: return@mapNotNull null, number, label)
        }.distinctBy { it.pageUrl }.toList()

    /**
     * The episodes in the order they aired (the site's ids), each with its own number when its name has one and
     * otherwise its place in that order; the air date, when known, is in the title.
     */
    fun toMovieEpisodes(found: List<Tv8Episode>): List<MovieEpisode> =
        found.distinctBy { it.pageUrl }.sortedBy { it.id }.mapIndexed { i, e ->
            val n = e.number ?: (i + 1)
            MovieEpisode(season = 1, episode = n, title = listOfNotNull("$n. Bölüm", e.label).joinToString(" · "), pageUrl = e.pageUrl)
        }.distinctBy { it.episode }

    /** An episode page's video: its signed HLS master, or else the MP4 its video data names. */
    fun extractVideo(html: String): String? =
        HLS.find(html)?.value?.let(::decodeEntities) ?: MP4.find(html)?.groupValues?.get(1)?.let(::decodeEntities)

    fun extractName(html: String): String? =
        TITLE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
            ?.substringBefore(" | ")?.substringBefore(" - ")
            ?.replace(Regex("""(?i)\s+(?:izle|tüm bölümler|tum bolumler).*$"""), "")
            ?.trim()?.takeIf { it.isNotEmpty() }

    fun extractDescription(html: String): String? = DESCRIPTION.find(html)?.groupValues?.get(1)?.let(::decodeEntities)

    fun extractImage(html: String): String? = OG_IMAGE.find(html)?.groupValues?.get(1)?.let(::decodeEntities)
}

/** TV8's series and shows (`/diziler` and `/programlar`), or null for any other source; a search is matched by name. */
internal suspend fun fetchTv8CatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!Tv8Source.isTv8Page(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val lists = pageUrlOverride?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: listOf("$origin/programlar", "$origin/diziler")
    val cards = supervisorScope {
        lists.map { url ->
            async { probeOrNull { fetch(url, headers, "$origin/") }?.let { Tv8Source.extractCatalogPage(it.body, it.finalUrl, source.name, headers).items }.orEmpty() }
        }.awaitAll().flatten()
    }.distinctBy { it.pageUrl }
    val q = query.trim()
    return MovieCatalogPage(items = if (q.isEmpty()) cards else cards.filter { matchesQuery(it.title, q) })
}

/** At most this many pages of a show's episode list are read (newest first; MasterChef has hundreds of episodes). */
private const val TV8_MAX_LIST_PAGES = 8

/**
 * Resolves a TV8 show page (`/<show>`, which opens on its newest episode) or episode page
 * (`/<show>/<name>-<id>-video.htm`): the full episodes from `/<show>/tum-bolumler`, the stream from the episode page.
 */
internal suspend fun resolveTv8StreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!Tv8Source.isTv8Page(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val path = pageUrl.substringAfter("tv8.com.tr").substringBefore('?')
    val slug = Regex("""^/([a-z0-9-]+)""").find(path)?.groupValues?.get(1) ?: return null
    val isEpisode = path.endsWith("-video.htm")
    val showUrl = "$origin/$slug"
    val showHtml = if (!isEpisode && path.trimEnd('/') == "/$slug") html else probeOrNull { fetch(showUrl, headers, "$origin/") }?.body
    val listUrl = "$showUrl/tum-bolumler"
    val firstList = probeOrNull { fetch(listUrl, headers, showUrl) }?.body ?: return null
    val pages = Tv8Source.listPageCount(firstList).coerceAtMost(TV8_MAX_LIST_PAGES)
    val found = supervisorScope {
        val more = (2..pages).map { n ->
            async { probeOrNull { fetch("$listUrl?page=$n", headers, listUrl) }?.let { Tv8Source.extractEpisodes(it.body, it.finalUrl, slug) }.orEmpty() }
        }
        Tv8Source.extractEpisodes(firstList, listUrl, slug) + more.awaitAll().flatten()
    }
    val episodes = Tv8Source.toMovieEpisodes(found)
    val epUrl = if (isEpisode) pageUrl else episodes.lastOrNull()?.pageUrl ?: return null
    val epHtml = if (isEpisode) html else probeOrNull { fetch(epUrl, headers, listUrl) }?.body ?: return null
    val video = Tv8Source.extractVideo(epHtml) ?: return null
    val expanded = expandGenericHls(
        listOf(VideoQuality(height = 720, fps = 25, videoUrl = video, audioUrl = null, isLive = false, headers = headers + ("Referer" to "$origin/"))),
        fetch,
    )
    if (expanded.streams.isEmpty() && !expanded.placeholderOnly) return null
    return ResolvedMovieStream(
        title = showHtml?.let { Tv8Source.extractName(it) },
        poster = showHtml?.let { Tv8Source.extractImage(it) },
        synopsis = showHtml?.let { Tv8Source.extractDescription(it) },
        streams = expanded.streams,
        audioTracks = expanded.audioTracks,
        defaultAudioTrackId = expanded.defaultAudioTrackId,
        seasons = if (episodes.isEmpty()) emptyList() else listOf(1),
        seriesOrigin = origin,
        seriesUrl = showUrl,
        episodes = episodes,
        activeEpisodeUrl = epUrl,
        unavailable = expanded.streams.isEmpty() && expanded.placeholderOnly,
    )
}
