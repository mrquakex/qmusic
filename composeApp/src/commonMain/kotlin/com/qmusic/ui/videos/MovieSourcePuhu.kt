package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// puhutv (puhutv.com): Turkish series, free and without DRM. Its pages carry `__NEXT_DATA__`; each episode names a video
// id (`PUHU_...`) that the Doğuş video service (the one Star uses, publisher 29) answers with an HLS master up to 1080p.
internal object PuhuSource {
    private val CARD = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*["'](/[a-z0-9-]+-detay)["'][^>]*>(.*?)</a>""")
    private val NAME = Regex("""(?is)<span class="content-name">(.*?)</span>""")
    private val POSTER = Regex("""(?is)<noscript>\s*<img\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""")
    private val NEXT_DATA = Regex("""(?s)<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""")
    private val EPISODE_NUMBER = Regex("""(?i)-(\d+)-bolum-izle$""")

    fun isPuhuPage(pageUrl: String): Boolean = pageUrl.contains("puhutv.com", ignoreCase = true)

    /** puhutv's series list (`/dizi`): every series with its poster (the real address sits inside a `<noscript>`). */
    fun extractCatalogPage(html: String, pageUrl: String, sourceName: String, headers: Map<String, String> = emptyMap()): MovieCatalogPage? {
        if (!isPuhuPage(pageUrl)) return null
        val items = ArrayList<MovieCard>()
        val seen = HashSet<String>()
        CARD.findAll(html).forEach { m ->
            val body = m.groupValues[2]
            val title = NAME.find(body)?.groupValues?.get(1)?.let { decodeEntities(it).trim() }?.takeIf { it.isNotEmpty() }
                ?: return@forEach
            val href = resolveUrl(pageUrl, m.groupValues[1]) ?: return@forEach
            if (!seen.add(href)) return@forEach
            items += MovieCard(
                title = title,
                pageUrl = href,
                poster = POSTER.find(body)?.groupValues?.get(1)?.let { decodeEntities(it) }?.takeIf { it.startsWith("http") },
                qualityBadge = "YERLİ",
                sourceName = sourceName,
                headers = headers,
            )
        }
        return if (items.isEmpty()) null else MovieCatalogPage(items = items)
    }

    /** `props.pageProps` of a page's `__NEXT_DATA__`. */
    fun pageProps(html: String): JsonObject? {
        val raw = NEXT_DATA.find(html)?.groupValues?.get(1) ?: return null
        val root = runCatching { Json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return null
        return (root["props"] as? JsonObject)?.get("pageProps") as? JsonObject
    }

    /** The number in an episode page's address (`baskalarinin-hayati-8-bolum-izle` is 8). */
    fun episodeNumber(slug: String): Int? = EPISODE_NUMBER.find(slug)?.groupValues?.get(1)?.toIntOrNull()

    /** The video id of the episode with this address among the episode lists a page carries (`episodes` or `episodeData`). */
    fun videoIdFor(props: JsonObject, slug: String): String? {
        for (key in listOf("episodes", "episodeData")) {
            val list = ((props[key] as? JsonObject)?.get("data") as? JsonObject)?.get("episodes") as? JsonArray ?: continue
            for (el in list) {
                val o = el as? JsonObject ?: continue
                if (o["slug"].puhuText() == slug) return o["video_id"].puhuText()
            }
        }
        return null
    }
}

private fun JsonElement?.puhuText(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement?.puhuObject(): JsonObject? = this as? JsonObject

/** puhutv's series list (`/dizi`), or null for any other source. A search is matched against that list. */
internal suspend fun fetchPuhuCatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!PuhuSource.isPuhuPage(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val target = pageUrlOverride?.takeIf { it.isNotBlank() } ?: "$origin/dizi"
    val res = probeOrNull { fetch(target, headers, "$origin/") } ?: return null
    val page = PuhuSource.extractCatalogPage(res.body, res.finalUrl, source.name, headers) ?: return MovieCatalogPage()
    val q = query.trim()
    return if (q.isEmpty()) page else page.copy(items = page.items.filter { matchesQuery(it.title, q) })
}

/** The publisher the Doğuş video service knows puhutv by. */
private const val PUHU_PUBLISHER_ID = 29

/**
 * Resolves a puhutv series page (`/cirkin-detay`), episode page (`/cirkin-1-bolum-izle`) or film page: the episodes come
 * from the series page's list, the stream from the Doğuş video service the site's own player asks (an HLS master up to
 * 1080p, played without the site's ads).
 */
internal suspend fun resolvePuhuStreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!PuhuSource.isPuhuPage(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val slug = pageUrl.substringAfter("puhutv.com/", "").substringBefore('?').substringBefore('#').trim('/')
    if (!slug.endsWith("-detay") && !slug.endsWith("-izle")) return null
    val props = PuhuSource.pageProps(html) ?: return null
    val hdr = headers + ("Referer" to "$origin/")
    val watch = props["watchDetails"].puhuObject()?.get("data").puhuObject()
    val isSeries = slug.endsWith("-detay") || watch?.get("type").puhuText() == "title_serie"

    if (!isSeries) {
        val movie = props["movieAssets"].puhuObject()?.get("data").puhuObject() ?: return null
        val videoId = movie["video_id"].puhuText() ?: return null
        val expanded = expandedPuhuStream(videoId, origin, hdr, fetch) ?: return null
        return ResolvedMovieStream(
            title = watch?.get("name").puhuText() ?: movie["title"].puhuText(),
            poster = movie["image"].puhuText(),
            synopsis = watch?.get("meta").puhuObject()?.get("description").puhuText(),
            streams = expanded.streams,
            audioTracks = expanded.audioTracks,
            defaultAudioTrackId = expanded.defaultAudioTrackId,
            unavailable = expanded.streams.isEmpty() && expanded.placeholderOnly,
        )
    }

    val seriesSlug = if (slug.endsWith("-detay")) slug else watch?.get("slug").puhuText()?.takeIf { it.endsWith("-detay") } ?: return null
    val seriesUrl = "$origin/$seriesSlug"
    val seriesProps = if (seriesSlug == slug) props
    else probeOrNull { fetch(seriesUrl, hdr, "$origin/") }?.body?.let(PuhuSource::pageProps) ?: return null
    val details = seriesProps["details"].puhuObject()?.get("data").puhuObject()
    val all = seriesProps["allEpisodes"] as? JsonArray ?: return null
    // The site numbers a series' episodes in one run (a later season goes on from the last number), so they are one season.
    val episodes = all.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val epSlug = o["slug"].puhuText() ?: return@mapNotNull null
        val number = PuhuSource.episodeNumber(epSlug) ?: return@mapNotNull null
        MovieEpisode(season = 1, episode = number, title = o["title"].puhuText() ?: "$number. Bölüm", pageUrl = "$origin/$epSlug")
    }.distinctBy { it.pageUrl }.sortedBy { it.episode }
    if (episodes.isEmpty()) return null

    val activeSlug = if (slug.endsWith("-izle")) slug
    else details?.get("to_watch_asset_slug").puhuText() ?: episodes.last().pageUrl.substringAfterLast('/')
    val videoId = PuhuSource.videoIdFor(props, activeSlug)
        ?: PuhuSource.videoIdFor(seriesProps, activeSlug)
        ?: probeOrNull { fetch("$origin/$activeSlug", hdr, seriesUrl) }?.body
            ?.let(PuhuSource::pageProps)?.let { PuhuSource.videoIdFor(it, activeSlug) }
        ?: return null
    val expanded = expandedPuhuStream(videoId, origin, hdr, fetch) ?: return null
    return ResolvedMovieStream(
        title = details?.get("name").puhuText(),
        poster = details?.get("image").puhuText(),
        synopsis = details?.get("meta").puhuObject()?.get("description").puhuText(),
        streams = expanded.streams,
        audioTracks = expanded.audioTracks,
        defaultAudioTrackId = expanded.defaultAudioTrackId,
        seasons = listOf(1),
        seriesOrigin = origin,
        seriesUrl = seriesUrl,
        episodes = episodes,
        activeEpisodeUrl = "$origin/$activeSlug",
        unavailable = expanded.streams.isEmpty() && expanded.placeholderOnly,
    )
}

/** An episode's or film's HLS master from the Doğuş video service, opened into its qualities. */
private suspend fun expandedPuhuStream(
    videoId: String,
    origin: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): GenericStreamResult? {
    val infoUrl = "$DYG_VIDEO_INFO?akamai=true&PublisherId=$PUHU_PUBLISHER_ID&ReferenceId=" + MovieHtmlParser.percentEncode(videoId) +
        "&SecretKey=" + MovieHtmlParser.percentEncode(DYG_PLAYER_KEY)
    val info = probeOrNull { fetch(infoUrl, headers + ("Accept" to "application/json"), "$origin/") }?.body ?: return null
    val hls = StarSource.parseDygVideoHls(info) ?: return null
    val expanded = expandGenericHls(
        listOf(VideoQuality(height = 1080, fps = 25, videoUrl = hls, audioUrl = null, isLive = false, headers = headers)),
        fetch,
    )
    return expanded.takeIf { it.streams.isNotEmpty() || it.placeholderOnly }
}
