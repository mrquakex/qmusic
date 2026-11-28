package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.videos.MovieHtmlParser.decodeEntities
import com.qmusic.ui.videos.MovieHtmlParser.resolveUrl

// Star TV, the channel's own site: its series list, the episode list API, and each episode's stream from the Doğuş
// video service the channel's own player asks.
internal object StarSource {
    // ------------------------------------------------------------------ Star TV (the channel's own site)

    private val STAR_CARD = Regex("""(?is)<a\b[^>]*\bhref\s*=\s*["'](/dizi/([a-z0-9-]+))["'][^>]*>(.*?)</a>""")
    private val STAR_IMG = Regex("""(?is)<img\b([^>]*)>""")
    private val STAR_API = Regex("""\\?"apiUrl\\?"\s*:\s*\\?"(/api/tv-series/[0-9a-f]+/episodes)""")
    private val HTML_ATTR = Regex("""(?i)\b(alt|src)\s*=\s*["']([^"']*)["']""")

    fun isStarPage(pageUrl: String): Boolean = pageUrl.contains("startv.com.tr", ignoreCase = true)

    /** Star's series list (`/dizi`): every series with its poster. */
    fun extractStarCatalogPage(html: String, pageUrl: String, sourceName: String, headers: Map<String, String> = emptyMap()): MovieCatalogPage? {
        if (!isStarPage(pageUrl)) return null
        val items = ArrayList<MovieCard>()
        val seen = HashSet<String>()
        STAR_CARD.findAll(html).forEach { m ->
            val imgAttrs = STAR_IMG.find(m.groupValues[3])?.groupValues?.get(1) ?: return@forEach
            val attrs = HTML_ATTR.findAll(imgAttrs).associate { it.groupValues[1].lowercase() to decodeEntities(it.groupValues[2]) }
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
        return if (items.isEmpty()) null else MovieCatalogPage(items = items)
    }

    /** The address of a Star series' episode list API, from its series page. */
    fun extractStarEpisodesApi(html: String): String? = STAR_API.find(html)?.groupValues?.get(1)

    /** A Star episode from the episode list API: its season, number, page and the video's reference id. */
    internal data class StarEpisode(val episode: MovieEpisode, val referenceId: String?)

    fun parseStarEpisodes(json: String, origin: String): List<StarEpisode> {
        val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(json) }.getOrNull() ?: return emptyList()
        val items = (root as? kotlinx.serialization.json.JsonObject)?.get("items") as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        fun kotlinx.serialization.json.JsonElement?.text(): String? =
            (this as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        fun kotlinx.serialization.json.JsonElement?.number(): Int? =
            (this as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()
        return items.mapNotNull { el ->
            val o = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val url = o["url"].text() ?: return@mapNotNull null
            val episode = o["episodeNo"].number() ?: return@mapNotNull null
            val season = o["seasonNo"].number()?.takeIf { it > 0 } ?: 1
            val video = o["video"] as? kotlinx.serialization.json.JsonObject
            StarEpisode(
                MovieEpisode(season = season, episode = episode, title = o["title"].text() ?: "$episode. Bölüm", pageUrl = resolveUrl("$origin/", url) ?: return@mapNotNull null),
                video?.get("referenceId").text(),
            )
        }.distinctBy { it.episode.pageUrl }.sortedWith(compareBy<StarEpisode> { it.episode.season }.thenBy { it.episode.episode })
    }

    /** The HLS address in the Doğuş video service's answer (`data.flavors.hls`, signed and short-lived). */
    fun parseDygVideoHls(json: String): String? {
        val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(json) }.getOrNull() as? kotlinx.serialization.json.JsonObject ?: return null
        val data = root["data"] as? kotlinx.serialization.json.JsonObject ?: return null
        val flavors = data["flavors"] as? kotlinx.serialization.json.JsonObject
        // puhutv: `flavors` is `{"0": {"file_url_1": "https://.../playlist.m3u8?st=..."}}`.
        val numbered = flavors?.values?.firstNotNullOfOrNull { f ->
            ((f as? kotlinx.serialization.json.JsonObject)?.get("file_url_1") as? kotlinx.serialization.json.JsonPrimitive)
                ?.takeIf { it.isString }?.content?.takeIf { it.startsWith("http", ignoreCase = true) }
        }
        val hls = (flavors?.get("hls") as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: (data["hls_link"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
            ?: numbered
        return hls?.takeIf { it.startsWith("http", ignoreCase = true) }
    }
}

/**
 * Star's series list (`/dizi`, every series the channel has), or null for any other source. Star has no search an app
 * can ask, so a search is matched against that list (Turkish marks ignored).
 */
internal suspend fun fetchStarCatalogOrNull(
    source: MovieSource,
    query: String,
    pageUrlOverride: String?,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!StarSource.isStarPage(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val target = pageUrlOverride?.takeIf { it.isNotBlank() } ?: "$origin/dizi"
    val res = probeOrNull { fetch(target, headers, "$origin/") } ?: return null
    val page = StarSource.extractStarCatalogPage(res.body, res.finalUrl, source.name, headers) ?: return MovieCatalogPage()
    val q = query.trim()
    return if (q.isEmpty()) page else page.copy(items = page.items.filter { matchesQuery(it.title, q) })
}

/** The Doğuş video service the channel's own player asks for an episode's stream (its public player key). */
internal const val DYG_VIDEO_INFO = "https://dygvideo.dygdigital.com/api/video_info"
internal const val DYG_PLAYER_KEY = "NtvApiSecret2014*"

/**
 * Resolves a Star series page (`/dizi/yali-capkini`, which opens on its newest episode) or episode page
 * (`/dizi/yali-capkini/bolumler/101-bolum`): every episode comes from the site's episode list API, the stream from the
 * Doğuş video service the channel's player uses (an HLS master up to 720p, played without the site's ads).
 */
internal suspend fun resolveStarStreamOrNull(
    pageUrl: String,
    html: String,
    headers: Map<String, String>,
    fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!StarSource.isStarPage(pageUrl)) return null
    val origin = MovieHtmlParser.originOf(pageUrl)
    val slug = Regex("""/dizi/([a-z0-9-]+)""").find(pageUrl)?.groupValues?.get(1) ?: return null
    val seriesUrl = "$origin/dizi/$slug"
    val seriesHtml = if (pageUrl.trimEnd('/').equals(seriesUrl, ignoreCase = true)) html
    else probeOrNull { fetch(seriesUrl, headers, "$origin/") }?.body ?: return null
    val api = StarSource.extractStarEpisodesApi(seriesHtml) ?: StarSource.extractStarEpisodesApi(html) ?: return null
    val listUrl = "$origin$api?sort=" + MovieHtmlParser.percentEncode("sys.published_at desc") + "&skip=0&limit=400"
    val list = probeOrNull { fetch(listUrl, headers + ("Accept" to "application/json"), seriesUrl) }?.body ?: return null
    val episodes = StarSource.parseStarEpisodes(list, origin)
    if (episodes.isEmpty()) return null
    val wanted = Regex("""/bolumler/([a-z0-9-]+)""").find(pageUrl)?.groupValues?.get(1)
    val active = (if (wanted != null) episodes.firstOrNull { it.episode.pageUrl.trimEnd('/').endsWith("/$wanted") } else null)
        ?: episodes.last()
    val ref = active.referenceId ?: return null
    val infoUrl = "$DYG_VIDEO_INFO?akamai=true&PublisherId=1&ReferenceId=" + MovieHtmlParser.percentEncode("StarTv_$ref") +
        "&SecretKey=" + MovieHtmlParser.percentEncode(DYG_PLAYER_KEY)
    val info = probeOrNull { fetch(infoUrl, headers + ("Accept" to "application/json"), "$origin/") }?.body ?: return null
    val hls = StarSource.parseDygVideoHls(info) ?: return null
    val expanded = expandGenericHls(
        listOf(VideoQuality(height = 720, fps = 25, videoUrl = hls, audioUrl = null, isLive = false, headers = headers + ("Referer" to "$origin/"))),
        fetch,
    )
    if (expanded.streams.isEmpty() && !expanded.placeholderOnly) return null
    val seriesTitle = MovieHtmlParser.extractTitle(seriesHtml)
        ?.replace(Regex("""(?i)\s*[-|–].*$"""), "")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    return ResolvedMovieStream(
        title = seriesTitle,
        poster = MovieHtmlParser.extractPoster(seriesHtml, seriesUrl),
        synopsis = MovieHtmlParser.extractSynopsis(seriesHtml),
        streams = expanded.streams,
        audioTracks = expanded.audioTracks,
        defaultAudioTrackId = expanded.defaultAudioTrackId,
        seasons = episodes.map { it.episode.season }.distinct().sorted(),
        seriesOrigin = origin,
        seriesUrl = seriesUrl,
        episodes = episodes.map { it.episode },
        activeEpisodeUrl = active.episode.pageUrl,
        unavailable = expanded.streams.isEmpty() && expanded.placeholderOnly,
    )
}
