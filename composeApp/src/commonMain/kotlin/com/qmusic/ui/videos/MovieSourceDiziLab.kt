package com.qmusic.ui.videos

import com.qmusic.engine.video.VideoCaption
import com.qmusic.engine.video.VideoQuality
import com.qmusic.ui.chat.MovieSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Dizilab's catalog is HTML; its player publishes an HLS master and subtitles in NP_CONFIG. */
internal object DiziLabSource {
    private val episodeLink = Regex("""href=["']([^"']*/bolum/[^"']*?(\d+)-sezon-(\d+)-bolum-[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val seriesLink = Regex("""href=["']([^"']*/dizi/[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val iframe = Regex("""<iframe\b[^>]*\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val config = Regex("""(?s)window\.NP_CONFIG\s*=\s*(\{.*?\})\s*;\s*</script>""")
    private val id = Regex("""-(\d+)/?(?:[?#].*)?$""")

    fun isPage(url: String) = MovieHtmlParser.originOf(url).substringAfter("://").removePrefix("www.").equals("dizilab.cc", true)
    fun episodeId(url: String): String? = id.find(url)?.groupValues?.get(1)
    fun seriesUrl(html: String, pageUrl: String): String? = seriesLink.find(html)?.groupValues?.get(1)?.let { MovieHtmlParser.resolveUrl(pageUrl, it) }
    fun playerUrl(html: String, pageUrl: String): String? = iframe.find(html)?.groupValues?.get(1)?.let { MovieHtmlParser.resolveUrl(pageUrl, it) }
    fun episodes(html: String, pageUrl: String): List<MovieEpisode> = episodeLink.findAll(html).mapNotNull { m ->
        val season = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
        val episode = m.groupValues[3].toIntOrNull() ?: return@mapNotNull null
        val url = MovieHtmlParser.resolveUrl(pageUrl, m.groupValues[1]) ?: return@mapNotNull null
        MovieEpisode(season = season, episode = episode, title = "$episode. Bölüm", pageUrl = url)
    }.distinctBy { it.season to it.episode }.sortedWith(compareBy({ it.season }, { it.episode })).toList()
    fun playerConfig(html: String): JsonObject? = config.find(html)?.groupValues?.get(1)?.let {
        runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull()
    }
    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
    fun master(cfg: JsonObject): String? = (cfg["sources"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonObject)?.text("master") }
    fun captions(cfg: JsonObject, playerUrl: String): List<VideoCaption> = (cfg["subtitles"] as? JsonArray).orEmpty().mapNotNull { value ->
        val item = value as? JsonObject ?: return@mapNotNull null
        val url = item.text("url")?.let { MovieHtmlParser.resolveUrl(playerUrl, it) } ?: return@mapNotNull null
        val lang = item.text("lang") ?: "tr"
        VideoCaption(language = lang, label = item.text("label") ?: lang, url = url, auto = false, mimeType = "text/vtt")
    }.distinctBy { it.url }
}

internal suspend fun fetchDiziLabCatalogOrNull(
    source: MovieSource, query: String, pageUrlOverride: String?, headers: Map<String, String>, fetch: ScraperFetcher,
): MovieCatalogPage? {
    if (!DiziLabSource.isPage(source.baseUrl)) return null
    val origin = source.normalizedBaseUrl
    val url = pageUrlOverride ?: if (query.isBlank()) "$origin/diziler/" else "$origin/?s=${MovieHtmlParser.percentEncode(query.trim())}"
    val res = probeOrNull { fetch(url, headers, "$origin/") } ?: return null
    val parsed = MovieHtmlParser.extractCatalogPage(res.body, res.finalUrl, source.name, headers)
    return parsed.copy(items = parsed.items.filter { "/dizi/" in it.pageUrl })
}

internal suspend fun resolveDiziLabStreamOrNull(
    pageUrl: String, html: String, headers: Map<String, String>, fetch: ScraperFetcher,
): ResolvedMovieStream? {
    if (!DiziLabSource.isPage(pageUrl)) return null
    val isEpisode = "/bolum/" in pageUrl.substringBefore('?')
    val seriesUrl = if (isEpisode) DiziLabSource.seriesUrl(html, pageUrl) ?: return null else pageUrl
    val series = if (isEpisode) probeOrNull { fetch(seriesUrl, headers, pageUrl) } ?: return null
        else ScraperResponse(pageUrl, html, "text/html")
    var episodes = DiziLabSource.episodes(series.body, series.finalUrl)
    if (episodes.isEmpty()) return null
    val activeId = if (isEpisode) DiziLabSource.episodeId(pageUrl) else null
    val active = if (isEpisode) episodes.firstOrNull { DiziLabSource.episodeId(it.pageUrl) == activeId } ?: return null else episodes.first()
    val activeUrl = if (isEpisode) pageUrl else active.pageUrl
    if (isEpisode) episodes = episodes.map { if (it.season == active.season && it.episode == active.episode) it.copy(pageUrl = activeUrl) else it }
    val episodePage = if (isEpisode) ScraperResponse(pageUrl, html, "text/html")
        else probeOrNull { fetch(activeUrl, headers, series.finalUrl) } ?: return null
    val embed = DiziLabSource.playerUrl(episodePage.body, episodePage.finalUrl) ?: return null
    val player = probeOrNull { fetch(embed, headers, episodePage.finalUrl) } ?: return null
    val cfg = DiziLabSource.playerConfig(player.body) ?: return null
    val master = DiziLabSource.master(cfg)?.let { MovieHtmlParser.resolveUrl(player.finalUrl, it) } ?: return null
    val streamHeaders = headers + ("Referer" to player.finalUrl)
    val result = expandGenericHls(listOf(VideoQuality(height = 720, fps = 24, videoUrl = master, audioUrl = null, isLive = false, headers = streamHeaders, isHls = true)), fetch)
    if (result.streams.isEmpty() && !result.placeholderOnly) return null
    return ResolvedMovieStream(
        title = MovieHtmlParser.cleanMovieTitle(MovieHtmlParser.extractTitle(series.body)),
        poster = MovieHtmlParser.extractPoster(series.body, series.finalUrl),
        synopsis = MovieHtmlParser.extractSynopsis(series.body),
        year = MovieHtmlParser.extractYear(series.body), rating = MovieHtmlParser.extractRating(series.body),
        streams = result.streams, captions = DiziLabSource.captions(cfg, player.finalUrl),
        audioTracks = result.audioTracks, defaultAudioTrackId = result.defaultAudioTrackId,
        seasons = episodes.map { it.season }.distinct(), episodes = episodes,
        seriesOrigin = MovieHtmlParser.originOf(series.finalUrl), seriesUrl = series.finalUrl,
        activeEpisodeUrl = activeUrl, unavailable = result.streams.isEmpty() && result.placeholderOnly,
    )
}
