package com.qmusic.ui.videos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.qmusic.ui.chat.ChatMusic
import com.qmusic.ui.chat.MovieSource
import com.qmusic.ui.chat.ShareKind
import com.qmusic.ui.chat.SharedItem
import com.qmusic.ui.motion.Motion
import com.qmusic.ui.motion.pressScale
import com.qmusic.ui.theme.BorderHover
import com.qmusic.ui.theme.BorderSubtle
import com.qmusic.ui.theme.Ink
import com.qmusic.ui.theme.InkInverse
import com.qmusic.ui.theme.QMusicIcons
import com.qmusic.ui.theme.QMusicShapes
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull


/** Extracts an 11-char YouTube video ID from common youtube.com / youtu.be URLs, or null if not YouTube. */
internal fun extractYouTubeIdFromUrl(url: String): String? {
    val clean = url.trim()
    val idRegex = Regex("""^[A-Za-z0-9_-]{11}$""")
    val patterns = listOf(
        Regex("""(?i)youtu\.be/([A-Za-z0-9_-]{11})"""),
        Regex("""(?i)youtube\.com/watch\?[^#]*\bv=([A-Za-z0-9_-]{11})"""),
        Regex("""(?i)youtube\.com/(?:shorts|embed|live)/([A-Za-z0-9_-]{11})"""),
    )
    for (p in patterns) {
        val m = p.find(clean)?.groupValues?.getOrNull(1)
        if (m != null && idRegex.matches(m)) return m
    }
    return null
}

/** Adaptive column count for the Film poster grid across phone and tablets. */
/**
 * The sources the film tab uses: the admins' list, plus every built-in source whose site that list does not mention
 * (so a list made for one site does not hide the others). A site the admins listed and switched off stays off.
 */
internal fun effectiveMovieSources(admin: List<MovieSource>): List<MovieSource> {
    fun site(s: MovieSource) = MovieHtmlParser.originOf(s.normalizedBaseUrl).removePrefix("https://").removePrefix("http://")
        .removePrefix("www.").lowercase()
    val listed = admin.mapTo(HashSet()) { site(it) }
    val builtIn = com.qmusic.ui.chat.DEFAULT_MOVIE_SOURCES.filter { site(it) !in listed }
    return (admin.filter { it.enabled } + builtIn).distinctBy { site(it) }.sortedBy { it.order }
}

/** A source's site name without "www." (`showtv.com.tr`), to tell sources apart whatever id the admins gave them. */
internal fun movieSourceHost(source: MovieSource): String =
    source.normalizedBaseUrl.substringAfter("://").removePrefix("www.").substringBefore('/').lowercase()

/** The film archive the home is built from: the one with the most to browse that is on, else the first source. */
internal fun primaryMovieSource(sources: List<MovieSource>): MovieSource? {
    val preferred = listOf("fullhdfilmizlesene", "filmmodu", "hdfilmcehennemi")
    return preferred.firstNotNullOfOrNull { name -> sources.firstOrNull { movieSourceHost(it).contains(name) } }
        ?: sources.firstOrNull()
}

/** One shelf of the film home: its caption and the sites (by name) whose first pages fill it. */
internal class MovieShelf(val key: String, val en: String, val tr: String, val hosts: List<String>)

internal val MOVIE_SHELVES = listOf(
    MovieShelf(
        "tv-series", "Series from TV channels", "Kanallardan diziler",
        listOf("showtv.com.tr", "startv.com.tr", "kanald.com.tr", "atv.com.tr", "nowtv.com.tr", "trt1.com.tr", "puhutv.com"),
    ),
    MovieShelf("foreign-series", "Series", "Diziler", listOf("dizifilmizle.to", "diziyou.net", "dizilab.cc")),
    MovieShelf("films", "More films", "Daha fazla film", listOf("filmmodu.cc", "hdfilmcehennemi.vip", "fullhdfilmizlesene.now")),
    MovieShelf("series-archive", "Series archive", "Dizi arşivi", listOf("dizidad.com")),
    MovieShelf("shows", "Shows", "Yarışma ve programlar", listOf("tv8.com.tr")),
)

/**
 * Which parts of the film home came in during this visit, and how many came together just now. A part rises and fades
 * in once (the rows one after another, a beat apart), not again each time it scrolls back; leaving the Film section and
 * coming back plays it again.
 */
private class RevealGate {
    val seen = HashSet<String>()
    var wave = 0
}

private val revealGate = RevealGate()

/** The part [key] fading in and rising a little, once per visit, a short beat after the one before it. */
@Composable
private fun Modifier.revealOnce(key: String): Modifier {
    val first = remember(key) { revealGate.seen.add(key) }
    val beat = remember(key) { if (first) (revealGate.wave++).coerceAtMost(5) * 70 else 0 }
    val progress = remember(key) { androidx.compose.animation.core.Animatable(if (first) 0f else 1f) }
    LaunchedEffect(key) {
        if (first) {
            delay(beat.toLong())
            progress.animateTo(1f, tween(Motion.LONG + 100, easing = Motion.EmphasizedDecelerate))
        }
    }
    return this.graphicsLayer {
        val v = progress.value
        alpha = v
        translationY = (1f - v) * 28.dp.toPx()
    }
}

/** Finds the saved series episode even when Dizilab changes the decorative part of its URL. */
internal fun savedMovieEpisode(episodes: List<MovieEpisode>, savedUrl: String?): MovieEpisode? {
    if (savedUrl == null) return null
    val episode = episodes.firstOrNull { ep ->
        ep.pageUrl == savedUrl || (DiziLabSource.isPage(ep.pageUrl) && DiziLabSource.isPage(savedUrl) &&
            DiziLabSource.episodeId(ep.pageUrl) != null && DiziLabSource.episodeId(ep.pageUrl) == DiziLabSource.episodeId(savedUrl))
    } ?: return null
    return episode.copy(pageUrl = savedUrl)
}

internal fun movieGridColumnCount(widthDp: Float): Int = when {
    widthDp >= 1100f -> 5
    widthDp >= 840f -> 4
    widthDp >= 600f -> 3
    else -> 2
}

/**
 * Dedicated Cinema / Film tab inside Video's navigation bar (pure Nuvelo monochrome, zero WebView):
 * - Netflix-style home: rotating showcase, continue watching, my list, latest / top rated / genre rows
 * - Segmented source picker, instant local filtering while typing, genre pills, source search + pagination
 * - Instant pre-resolving Movie Detail sheet (backdrop, IMDb, year, genres, synopsis, streams, Watch / Together / Share)
 * - Direct URL modal for any .m3u8 / .mpd / .mp4 / YouTube / film page link
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoviesTab(
    controller: VideosController,
    sources: List<MovieSource>,
    s: VideoStrings,
    tablet: Boolean,
    onShare: (String) -> Unit = {},
    /** The Film section: the tab is split into its pages (home, search, my list), chosen from the section's bar. */
    cinema: Boolean = false,
) {
    val x = s.extras()
    val english = s == VideoStrings.English
    val scope = rememberCoroutineScope()
    // The home's parts come in one after another; the beat count starts over a moment after each wave, and the whole
    // set is forgotten when the section is left (so coming back plays it again).
    DisposableEffect(Unit) { onDispose { revealGate.seen.clear(); revealGate.wave = 0 } }
    LaunchedEffect(Unit) { while (true) { delay(600); revealGate.wave = 0 } }
    val activeSources = remember(sources) { effectiveMovieSources(sources) }
    // A film its own site has no video for is looked for on these.
    LaunchedEffect(activeSources) { controller.movies.sources = activeSources }
    // What the tab shows lives in the controller: the tab is taken down while a film plays, and coming back finds the
    // same source, search, genre, loaded pages, filters and scroll position.
    val mem = controller.movies.tab
    // The home, its genres and its grid come from the film archive with the most to browse; nobody picks a source
    // (the other sources fill the shelves below and every search).
    val activeSource = remember(activeSources) { primaryMovieSource(activeSources) }

    // The film the home's band shows now: the top of the page takes its colours from that poster.
    var heroFocus by remember { mutableStateOf<MovieCard?>(null) }
    var linkDialogOpen by remember { mutableStateOf(false) }
    var selectedCard by remember { mutableStateOf<MovieCard?>(null) }

    var searchQuery by mem.searchQuery
    var submittedQuery by mem.submittedQuery
    var selectedGenreUrl by mem.selectedGenreUrl
    val externalMovieQuery by controller.movieQuery.collectAsState()
    LaunchedEffect(externalMovieQuery) {
        // Each search asked from outside is taken once; coming back from a film does not bring an old one back.
        if (externalMovieQuery == mem.handledExternalQuery) return@LaunchedEffect
        mem.handledExternalQuery = externalMovieQuery
        if (externalMovieQuery.isNotBlank() && externalMovieQuery != submittedQuery) {
            searchQuery = externalMovieQuery
            submittedQuery = externalMovieQuery
            selectedGenreUrl = null
        }
    }
    var cards by mem.cards
    var genres by mem.genres
    var nextPageUrl by mem.nextPageUrl
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }
    val handledTick = remember { intArrayOf(0) }
    val library = controller.movies
    val movieHistory by library.history.collectAsState()
    val myList by library.favorites.collectAsState()
    val recentSearches by library.searches.collectAsState()
    val searchAll = true   // a search always asks every source at once
    var searchFocused by remember { mutableStateOf(false) }
    var sort by mem.sort
    var minRating by mem.minRating   // "Puan 7+"
    var minYear by mem.minYear       // "2020+"
    var kind by mem.kind             // true: dizi, false: film, null: hepsi
    // What the person already has with a film: how far it was watched, and whether it is in their list.
    val progressOf = remember(movieHistory) { movieHistory.associate { it.pageUrl to it.progress } }
    val listUrls = remember(myList) { myList.mapTo(HashSet()) { it.pageUrl } }
    val focusManager = LocalFocusManager.current

    // What was seen of a page before shows at once (this session, or the source's first page from the last one); the
    // site is asked again only when that is old, or when the person asks for it (reload, retry).
    LaunchedEffect(activeSource?.id, activeSource?.baseUrl, submittedQuery, selectedGenreUrl, reloadTick, searchAll, activeSources) {
        val src = activeSource
        if (src == null) {
            cards = emptyList()
            genres = emptyList()
            nextPageUrl = null
            loading = false
            refreshing = false
            loadError = null
            return@LaunchedEffect
        }
        val forced = reloadTick != handledTick[0]
        handledTick[0] = reloadTick
        val query = submittedQuery
        val loadKey = "${src.id}|${src.baseUrl}|$query|${if (query.isBlank()) selectedGenreUrl else null}|" +
            "${searchAll && query.isNotBlank() && activeSources.size > 1}"
        // Back from a film: the same page with what was loaded under it (more pages too) is still here.
        if (!forced && mem.loadedKey == loadKey && cards.isNotEmpty()) {
            loading = false
            loadError = null
            return@LaunchedEffect
        }
        if (searchAll && query.isNotBlank() && activeSources.size > 1) {
            // Every source is asked at the same time and shows the moment it answers: the fast ones are not kept
            // waiting for the slow ones, and a source that takes too long is left out of this search.
            loading = true
            refreshing = false
            loadError = null
            loadMoreError = false
            cards = emptyList()
            nextPageUrl = null
            val lists = arrayOfNulls<List<MovieCard>>(activeSources.size)
            var failed = 0
            var firstError: Throwable? = null
            // Keep networking parallel, but merge immutable snapshots away from the UI thread. Results are
            // consumed serially so an older snapshot can never overwrite a newer one.
            coroutineScope {
                val answers = kotlinx.coroutines.channels.Channel<Pair<Int, Result<MovieCatalogPage>?>>(activeSources.size)
                activeSources.forEachIndexed { i, source ->
                    launch {
                        answers.send(i to withTimeoutOrNull(SEARCH_SOURCE_TIMEOUT_MS) { library.catalog(source, query, null) })
                    }
                }
                var received = 0
                while (received < activeSources.size) {
                    val batch = ArrayList<Pair<Int, Result<MovieCatalogPage>?>>()
                    batch += answers.receive()
                    while (true) batch += answers.tryReceive().getOrNull() ?: break
                    for ((index, result) in batch) {
                        val items = result?.getOrNull()?.items
                        if (items == null) {
                            failed++
                            if (firstError == null) firstError = result?.exceptionOrNull()
                        }
                        lists[index] = items.orEmpty()
                        received++
                    }
                    val shown = lists.map { it.orEmpty() }
                    val merged = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        buildList {
                            for (i in 0 until (shown.maxOfOrNull { it.size } ?: 0)) shown.forEach { l -> l.getOrNull(i)?.let(::add) }
                        }.distinctBy { it.pageUrl }.let(::mergeSameFilms).sortedBy { matchRank(it.title, query) ?: Int.MAX_VALUE }
                    }
                    cards = merged
                    mem.loadedKey = loadKey
                    if (merged.isNotEmpty()) loading = false
                }
                answers.close()
            }
            loading = false
            if (cards.isEmpty() && failed == activeSources.size) loadError = friendlyMovieError(firstError, english)
            return@LaunchedEffect
        }
        val pageUrl = if (query.isBlank()) selectedGenreUrl else null
        val showGenres = selectedGenreUrl == null && query.isBlank()
        loadError = null
        loadMoreError = false
        val cached = library.cachedCatalog(src, query, pageUrl)
        if (cached != null) {
            cards = cached.items
            mem.loadedKey = loadKey
            nextPageUrl = cached.nextPageUrl
            if (cached.genres.isNotEmpty() && showGenres) genres = cached.genres
            loading = false
            if (!forced && library.isCatalogFresh(src, query, pageUrl)) {
                refreshing = false
                return@LaunchedEffect
            }
            refreshing = true
        } else {
            loading = true
            refreshing = false
        }
        library.catalog(src, query, pageUrl).fold(
            onSuccess = { page ->
                // A refresh does not empty a page that showed, nor drop the pages loaded under it meanwhile.
                val keepShown = cached != null && (page.items.isEmpty() || cards.size > cached.items.size)
                if (!keepShown) {
                    cards = page.items
                    mem.loadedKey = loadKey
                    nextPageUrl = page.nextPageUrl
                }
                if (page.genres.isNotEmpty() && showGenres) genres = page.genres
                loading = false
                refreshing = false
            },
            onFailure = { e ->
                loading = false
                refreshing = false
                // What was shown stays (it may be a little old); without it the reason is told plainly.
                if (cached == null) {
                    cards = emptyList()
                    nextPageUrl = null
                    loadError = friendlyMovieError(e, english)
                }
            },
        )
    }

    fun loadNextPage() {
        val src = activeSource ?: return
        val next = nextPageUrl ?: return
        if (loading || loadingMore) return
        loadingMore = true
        loadMoreError = false
        scope.launch {
            library.catalog(src, "", next).fold(
                onSuccess = { page ->
                    val existing = cards.mapTo(HashSet()) { it.pageUrl }
                    val fresh = page.items.filter { it.pageUrl !in existing }
                    cards = cards + fresh
                    nextPageUrl = if (fresh.isEmpty()) null else page.nextPageUrl
                    loadingMore = false
                },
                onFailure = {
                    loadingMore = false
                    loadMoreError = true
                },
            )
        }
    }

    /** Plays [card] (or a picked [episode] on a series): goes first in history, starts where it was left. */
    fun watch(
        card: MovieCard,
        resolved: ResolvedMovieStream? = null,
        episode: MovieEpisode? = null,
        episodesBySeason: Map<Int, List<MovieEpisode>> = emptyMap(),
        relatedMovies: List<MovieCard> = emptyList(),
    ) {
        val baseTitle = MovieHtmlParser.cleanMovieTitle(resolved?.title)?.takeIf { it.isNotBlank() } ?: card.title
        val picked = episode ?: resolved?.activeEpisodeUrl?.let { activeUrl ->
            resolved.episodes.firstOrNull { it.pageUrl == activeUrl }
                ?: episodesBySeason.values.flatten().firstOrNull { it.pageUrl == activeUrl }
        }
        val playUrl = picked?.pageUrl ?: resolved?.activeEpisodeUrl ?: card.pageUrl
        val playTitle = if (picked != null) "$baseTitle · ${picked.season}. Sezon ${picked.episode}. Bölüm" else baseTitle
        val poster = card.poster ?: resolved?.poster
        val mergedBySeason = LinkedHashMap<Int, List<MovieEpisode>>(episodesBySeason)
        resolved?.episodes?.groupBy { it.season }?.forEach { (sn, list) ->
            if (list.isNotEmpty() && mergedBySeason[sn].isNullOrEmpty()) mergedBySeason[sn] = list
        }
        val seasons = (resolved?.seasons.orEmpty() + mergedBySeason.keys).distinct().sorted()
        val ctx = MovieWatchContext(
            seriesUrl = resolved?.seriesUrl ?: card.pageUrl,
            seriesTitle = baseTitle,
            tvshowId = resolved?.tvshowId,
            year = card.year ?: resolved?.year,
            rating = card.rating ?: resolved?.rating,
            seasons = seasons,
            selectedSeason = picked?.season ?: seasons.firstOrNull(),
            episodesBySeason = mergedBySeason,
            activeEpisodeUrl = playUrl.takeIf { seasons.isNotEmpty() || mergedBySeason.isNotEmpty() },
            relatedMovies = relatedMovies.take(12),
        )
        library.recordWatched(card.copy(title = baseTitle, poster = poster))
        // A series opens one of its episodes: the series' row follows that episode's progress.
        if (playUrl != card.pageUrl) library.noteEpisode(card.pageUrl, playUrl)
        controller.openExternalUrl(
            rawUrl = playUrl,
            title = playTitle,
            sourceName = FILM_LABEL, // under the title on the video page: never the site's name
            poster = poster,
            headers = card.headers,
            context = ctx,
        )
    }

    fun sharedItemForUrl(url: String, title: String? = null, sourceName: String = "", poster: String? = null): SharedItem? {
        val clean = url.trim()
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) return null
        val ytId = extractYouTubeIdFromUrl(clean)
        val id = ytId ?: externalVideoId(clean)
        val label = title?.takeIf { it.isNotBlank() }
            ?: clean.substringBefore('?').substringAfterLast('/').ifBlank { MovieHtmlParser.originOf(clean).removePrefix("https://").removePrefix("http://") }
        // Shared films say "Film", not the site they come from.
        val sub = if (ytId != null) "YouTube" else FILM_LABEL
        return SharedItem(ShareKind.VIDEO, id, label, sub, poster)
    }


    fun tr(en: String, tr: String) = if (english) en else tr

    fun submitSearch() {
        val q = searchQuery.trim()
        library.rememberSearch(q)
        if (q != submittedQuery) {
            selectedGenreUrl = null
            submittedQuery = q
            if (q.isEmpty()) controller.clearMovieSearch()
        } else {
            reloadTick++
        }
    }

    fun clearSearch() {
        searchQuery = ""
        if (submittedQuery.isNotEmpty()) {
            submittedQuery = ""
            controller.clearMovieSearch()
        }
    }

    // Back closes the search or the genre first, instead of leaving the tab.
    com.qmusic.ui.PlatformBackHandler(enabled = searchQuery.isNotEmpty() || submittedQuery.isNotBlank() || selectedGenreUrl != null) {
        focusManager.clearFocus()
        if (searchQuery.isNotEmpty() || submittedQuery.isNotBlank()) clearSearch() else selectedGenreUrl = null
    }

    // The Film section's pages share one catalog state: leaving the search page keeps its words for later and shows
    // the home again; leaving the home keeps its genre. Each move happens once (coming back from a film is not one).
    val page = if (cinema) mem.page.value else FilmPage.HOME
    // Typing searches by itself once it pauses (no button to press); only a search that was sent (Enter, the voice
    // button) goes into the recent searches, so half-typed words do not.
    LaunchedEffect(searchQuery, page) {
        val q = searchQuery.trim()
        if (cinema && page != FilmPage.SEARCH) return@LaunchedEffect
        if (q.length < 2 || q == submittedQuery) return@LaunchedEffect
        delay(SEARCH_TYPING_PAUSE_MS)
        selectedGenreUrl = null
        submittedQuery = q
    }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(cinema, page) {
        if (!cinema || page == mem.appliedPage) return@LaunchedEffect
        val from = mem.appliedPage
        mem.appliedPage = page
        if (from == FilmPage.HOME) mem.savedGenre = selectedGenreUrl
        if (from == FilmPage.SEARCH) {
            mem.savedSearch = submittedQuery
            if (searchQuery.isNotEmpty() || submittedQuery.isNotEmpty()) clearSearch()
        }
        when (page) {
            FilmPage.HOME -> selectedGenreUrl = mem.savedGenre
            FilmPage.SEARCH -> {
                selectedGenreUrl = null
                if (mem.savedSearch.isNotBlank()) {
                    searchQuery = mem.savedSearch
                    submittedQuery = mem.savedSearch
                }
            }
            FilmPage.LIBRARY -> selectedGenreUrl = null
        }
    }
    LaunchedEffect(mem.scrollToTop.value) {
        if (mem.scrollToTop.value == mem.handledScrollToTop) return@LaunchedEffect
        mem.handledScrollToTop = mem.scrollToTop.value
        mem.list.animateScrollToItem(0)
    }

    // The first films of "continue watching" are looked up in the background once the home has settled, so their page
    // (and Watch) is ready at once; the answer is kept for a few minutes.
    val resumeCandidates = remember(movieHistory) { movieHistory.filter { it.progress > 0f }.take(PRE_RESOLVE_COUNT) }
    LaunchedEffect(resumeCandidates.map { it.pageUrl }, page) {
        if (page != FilmPage.HOME || resumeCandidates.isEmpty()) return@LaunchedEffect
        delay(PRE_RESOLVE_DELAY_MS)
        resumeCandidates.forEach { library.resolve(it.pageUrl, it.headers) }
    }

    // A new source, search or genre starts at the top, so its results are what shows; coming back from a film keeps
    // the place.
    val listState = mem.list
    LaunchedEffect(activeSource?.id, submittedQuery, selectedGenreUrl, searchAll, page) {
        val key = "${activeSource?.id}|$submittedQuery|$selectedGenreUrl|$searchAll|$page"
        if (mem.scrollKey != null && mem.scrollKey != key) listState.scrollToItem(0)
        mem.scrollKey = key
    }

    var homeCategory by remember { mutableStateOf<Int?>(null) } // null: all, 0: films, 1: series
    val sidePad = if (tablet) 18.dp else 12.dp
    // Instant, local filter over what is already loaded while the user is typing (no network until they submit).
    val localQuery = searchQuery.trim().takeIf { it.isNotEmpty() && it != submittedQuery }
    val selectedGenreLabel = remember(genres, selectedGenreUrl) { genres.firstOrNull { it.second == selectedGenreUrl }?.first }

    // Home page, Netflix style: a rotating showcase on top, then rows that slide sideways.
    val heroPicks = remember(cards) {
        val recent = cards.filter { it.poster != null }
        val rated = recent.sortedByDescending { it.rating?.replace(',', '.')?.toFloatOrNull() ?: 0f }
        buildList<MovieCard> {
            for (i in recent.indices) {
                listOfNotNull(recent.getOrNull(i), rated.getOrNull(i)).forEach { candidate ->
                    if (size < HERO_COUNT && none { movieTitleKey(it.title) == movieTitleKey(candidate.title) }) add(candidate)
                }
                if (size >= HERO_COUNT) break
            }
        }
    }
    val topRated = remember(cards) {
        cards.mapNotNull { c -> c.rating?.replace(',', '.')?.toFloatOrNull()?.let { c to it } }
            .filter { it.second >= 7f }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(ROW_SIZE)
    }
    // One row per genre (the first few), loaded one after another in the background and kept in the cache.
    var genreRows by remember(activeSource?.id) { mutableStateOf<Map<String, List<MovieCard>>>(emptyMap()) }
    val rowGenres = remember(genres) { genres.take(GENRE_ROWS) }
    LaunchedEffect(activeSource?.id, rowGenres) {
        val src = activeSource ?: return@LaunchedEffect
        for ((_, url) in rowGenres) {
            if (genreRows[url] != null) continue
            val page = library.cachedCatalog(src, "", url)?.takeIf { library.isCatalogFresh(src, "", url) }
                ?: library.catalog(src, "", url).getOrNull()
                ?: library.cachedCatalog(src, "", url)
            val items = page?.items?.take(ROW_SIZE).orEmpty()
            if (items.isNotEmpty()) genreRows = genreRows + (url to items)
        }
    }
    // Shelves from the other sources, by kind (Turkish series on the channels, foreign series...), each dealt from its
    // sources' first pages in turn, loaded in the background and kept in the cache like the genre rows.
    var shelfRows by remember { mutableStateOf<Map<String, List<MovieCard>>>(emptyMap()) }
    LaunchedEffect(activeSources, activeSource?.id) {
        val primaryHost = activeSource?.let(::movieSourceHost)
        for (shelf in MOVIE_SHELVES) {
            val sources = activeSources.filter { s -> movieSourceHost(s) != primaryHost && shelf.hosts.any { movieSourceHost(s).endsWith(it) } }
            if (sources.isEmpty()) continue
            val lists = coroutineScope {
                sources.map { src ->
                    async {
                        val page = library.cachedCatalog(src, "", null)?.takeIf { library.isCatalogFresh(src, "", null) }
                            ?: library.catalog(src, "", null).getOrNull()
                            ?: library.cachedCatalog(src, "", null)
                        page?.items.orEmpty().filter { it.poster != null }
                    }
                }.awaitAll()
            }
            val dealt = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                buildList {
                    for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) lists.forEach { l -> l.getOrNull(i)?.let(::add) }
                }.distinctBy { it.pageUrl }.let(::mergeSameFilms).take(ROW_SIZE)
            }
            if (dealt.isNotEmpty()) shelfRows = shelfRows + (shelf.key to dealt)
        }
    }
    var homeRows by remember { mutableStateOf<Map<String, List<MovieCard>>>(emptyMap()) }
    LaunchedEffect(cinema, page, cards, topRated, shelfRows, genreRows, rowGenres) {
        if (cinema && page != FilmPage.HOME) return@LaunchedEffect
        val sourceCards = cards
        val ratedCards = topRated
        val sourceShelves = shelfRows
        val sourceGenres = genreRows
        val genreOrder = rowGenres
        val snapshot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val titleKeys = HashMap<String, String>()
            fun titleKey(card: MovieCard) = titleKeys.getOrPut(card.title) { movieTitleKey(card.title) }
            var previous = emptyList<MovieCard>()
            fun next(items: List<MovieCard>): List<MovieCard> {
                val previousKeys = previous.map { it to titleKey(it) }
                val kept = items.filter { card ->
                    val name = titleKey(card)
                    previousKeys.none { (old, oldKey) ->
                        name.isNotEmpty() && name == oldKey &&
                            (card.year.isNullOrBlank() || old.year.isNullOrBlank() || card.year == old.year) &&
                            (movieKind(card) == null || movieKind(old) == null || movieKind(card) == movieKind(old))
                    }
                }
                if (kept.isNotEmpty()) previous = kept
                return kept
            }
            buildMap<String, List<MovieCard>> {
                put("latest", next(sourceCards.take(ROW_SIZE)))
                listOf("foreign-series", "tv-series", "films", "series-archive", "shows").forEach { put(it, next(sourceShelves[it].orEmpty())) }
                put("top", next(ratedCards))
                genreOrder.forEach { (_, url) -> put("genre:$url", next(sourceGenres[url].orEmpty())) }
            }
        }
        homeRows = snapshot
    }
    val gridCards = remember(cards, localQuery, homeCategory, shelfRows, page, selectedGenreUrl) {
        val source = if (page == FilmPage.HOME && selectedGenreUrl == null && localQuery == null) {
            when (homeCategory) {
                0 -> mergeSameFilms(cards.filter { movieKind(it) != true } + shelfRows["films"].orEmpty())
                1 -> mergeSameFilms(listOf("tv-series", "foreign-series", "series-archive").flatMap { shelfRows[it].orEmpty() } + cards.filter { movieKind(it) == true })
                else -> cards
            }
        } else cards
        if (localQuery != null) source.filter { matchesQuery(it.title, localQuery) } else source
    }
    val countLabel = { n: Int, more: Boolean -> if (more) "$n+" else "$n" }

    // Speak a title instead of typing it (the phone's own speech recognition).
    val voiceSearch = com.qmusic.ui.rememberVoiceSearch { spoken ->
        searchQuery = spoken
        focusManager.clearFocus()
        submitSearch()
    }

    // Suggestions while typing: films already seen anywhere in the tab (this page, the rows, history, my list) and
    // past searches, best matches first.
    val suggestions = remember(searchQuery, submittedQuery, cards, genreRows, movieHistory, myList, recentSearches) {
        val q = searchQuery.trim()
        if (q.length < 2 || q == submittedQuery) {
            emptyList()
        } else {
            val films = (movieHistory.map { it.toCard() } + myList.map { it.toCard() } + cards + genreRows.values.flatten())
                .distinctBy { it.pageUrl }
                .mapNotNull { c -> matchRank(c.title, q)?.let { r -> MovieSuggestion(c.title, c, r) } }
            val words = recentSearches
                .mapNotNull { w -> matchRank(w, q)?.let { r -> MovieSuggestion(w, null, r + 1) } }
                .filterNot { w -> w.text.equals(q, ignoreCase = true) }
            (films + words).sortedBy { it.rank }.distinctBy { foldTurkish(it.text) }.take(SUGGESTION_COUNT)
        }
    }

    // Filters over the shown titles; the dizi/film chips only appear when both kinds can be told apart.
    val kinds = remember(cards) { cards.map { movieKind(it) }.toSet() }
    val filteredCards = remember(gridCards, minRating, minYear, kind) {
        gridCards.filter { c ->
            (minRating == null || (c.rating?.replace(',', '.')?.toFloatOrNull() ?: 0f) >= minRating!!) &&
                (minYear == null || (c.year?.toIntOrNull() ?: 0) >= minYear!!) &&
                (kind == null || movieKind(c) == kind)
        }
    }

    val showSearchUi = !cinema || page == FilmPage.SEARCH
    val showHomeUi = !cinema || page == FilmPage.HOME
    val searchIdle = cinema && page == FilmPage.SEARCH && submittedQuery.isBlank() && localQuery == null && selectedGenreUrl == null
    val idlePopular = remember(topRated, cards) {
        (topRated + cards.filter { it.poster != null }).distinctBy { movieTitleKey(it.title) }.take(ROW_SIZE)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(VideoColors.Background)) {
        // Colour from the film in the band: its poster, blurred, glows from the top of the page and fades into it; it
        // slides away as the page scrolls and crossfades when the band turns to the next film.
        val washPoster = if (cinema && page == FilmPage.HOME) heroFocus?.poster else null
        if (washPoster != null) {
            val scrolled by remember { derivedStateOf { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 9999f } }
            Crossfade(targetState = washPoster, animationSpec = tween(900), label = "heroWash") { poster ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .graphicsLayer {
                            translationY = -scrolled
                            alpha = (1f - scrolled / 760f).coerceIn(0f, 1f)
                        },
                ) {
                    AsyncImage(
                        model = poster,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(48.dp)
                            .graphicsLayer { alpha = if (com.qmusic.ui.theme.lightTheme) 0.55f else 0.4f },
                    )
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, VideoColors.Background))))
                }
            }
        }
        val homeHeroVisible = cinema && page == FilmPage.HOME && homeCategory == null &&
            localQuery == null && submittedQuery.isBlank() && selectedGenreUrl == null &&
            activeSources.isNotEmpty() && !loading && loadError == null && heroPicks.isNotEmpty()
        // Search results come three to a row on a phone, so a screen shows many of them; browsing keeps big posters.
        val cols = movieGridColumnCount(maxWidth.value).let { if (cinema && page == FilmPage.SEARCH) maxOf(it, 3) else it }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = sidePad, end = sidePad, top = if (homeHeroVisible) 0.dp else 6.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Heading: section title, current source summary and the direct-link button.
            // A slim top line: the page's name, then search and a menu (which source, open a link). The home has no
            // counts or source names on it.
            // The search page has no heading: its search box is the top of the page.
            if (!(cinema && page == FilmPage.SEARCH) && !homeHeroVisible) item(key = "cinema-heading") {
              Column(Modifier.revealOnce("heading")) {
                if (cinema) {
                    // The app's written logo on top, as on the music, the messages and the other video pages, with the
                    // search beside it.
                    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
                            com.qmusic.ui.theme.NuveloWordmark(letterHeight = if (tablet) 20.dp else 18.dp, color = VideoColors.Text)
                        }
                        if (page == FilmPage.HOME) {
                            TopIconButton(QMusicIcons.Search, tr("Search", "Ara")) { mem.page.value = FilmPage.SEARCH }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = if (cinema) 0.dp else 6.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        if (!cinema || page == FilmPage.LIBRARY) Text(
                            when (page) {
                                FilmPage.HOME -> x.tabMovies
                                FilmPage.SEARCH -> tr("Search", "Ara")
                                FilmPage.LIBRARY -> tr("My list", "Listem")
                            },
                            color = VideoColors.Text,
                            fontSize = if (tablet) 26.sp else 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        )
                        if (page == FilmPage.LIBRARY) {
                            Text(
                                tr(
                                    "${myList.size} in my list · ${movieHistory.size} watched",
                                    "Listende ${myList.size} · İzlediğin ${movieHistory.size}",
                                ),
                                color = VideoColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                        } else if (refreshing || loading) {
                            Text(
                                if (loading) tr("Loading…", "Yükleniyor…") else tr("Updating…", "Güncelleniyor…"),
                                color = VideoColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
              }
            }

            if (cinema && page == FilmPage.LIBRARY) {
                if (movieHistory.isEmpty() && myList.isEmpty()) {
                    item(key = "lib-empty") {
                        CinemaEmptyState(
                            icon = QMusicIcons.Library,
                            title = tr("Nothing here yet", "Burası henüz boş"),
                            body = tr(
                                "Films you add to My list and films you watch show up here.",
                                "Listene eklediğin ve izlediğin filmler burada görünür.",
                            ),
                            primaryLabel = tr("Browse films", "Filmlere göz at"),
                            primaryIcon = VideoIcons.Film,
                            onPrimary = { mem.page.value = FilmPage.HOME },
                        )
                    }
                }
                if (movieHistory.isNotEmpty()) {
                    item(key = "lib-history") {
                        SavedMovieRow(
                            caption = tr("Continue watching", "İzlemeye devam et"),
                            action = tr("Clear", "Temizle"),
                            onAction = { library.clearHistory() },
                            movies = movieHistory,
                            english = english,
                            onOpen = { selectedCard = it.toCard() },
                            removeLabel = tr("Remove from history", "Geçmişten kaldır"),
                            onRemove = { library.forget(it.pageUrl) },
                        )
                    }
                }
                if (myList.isNotEmpty()) {
                    item(key = "lib-list-caption") {
                        SectionCaption(
                            "${tr("My list", "Listem")} · ${myList.size}",
                            modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                        )
                    }
                    val listRows = myList.map { it.toCard() }.chunked(cols)
                    items(listRows.size, key = { "lrow-$it-${listRows[it].first().pageUrl}" }) { rIdx ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            listRows[rIdx].forEach { card ->
                                MoviePosterTile(
                                    card = card,
                                    watchTogetherLabel = x.watchTogether,
                                    onOpenDetails = { selectedCard = card },
                                    onWatchTogether = {
                                        sharedItemForUrl(card.pageUrl, card.title, card.sourceName, card.poster)?.let {
                                            ChatMusic.offerTogether(it)
                                        }
                                    },
                                    progress = progressOf[card.pageUrl] ?: 0f,
                                    inList = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(cols - listRows[rIdx].size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            } else if (activeSources.isEmpty()) {
                item(key = "no-sources") {
                    CinemaEmptyState(
                        icon = VideoIcons.Film,
                        title = tr("No film sources yet", "Henüz film kaynağı yok"),
                        body = x.movieNoSources,
                        primaryLabel = s.retry,
                        primaryIcon = QMusicIcons.Refresh,
                        onPrimary = { reloadTick++ },
                    )
                }
            } else {
                val browsing = showHomeUi && homeCategory == null && localQuery == null && submittedQuery.isBlank() && selectedGenreUrl == null
                if (browsing && !loading && loadError == null && heroPicks.isNotEmpty()) {
                    item(key = "cinema-hero") {
                        CinemaFeaturedBanner(
                            cards = heroPicks,
                            english = english,
                            tablet = tablet,
                            screenWidth = maxWidth,
                            showHeader = cinema,
                            onSearch = { mem.page.value = FilmPage.SEARCH },
                            rotationEnabled = selectedCard == null,
                            watchLabel = x.moviePlaySolo,
                            isInList = { c -> myList.any { it.pageUrl == c.pageUrl } },
                            onToggleList = { library.toggleFavorite(it) },
                            onOpenDetails = { selectedCard = it },
                            onWatch = { watch(it) },
                            onFocus = { heroFocus = it },
                        )
                    }
                }

                // Search, genre pills and a one-line result status.
                item(key = "cinema-search") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (cinema && page == FilmPage.SEARCH && !searchFocused) {
                            Column(Modifier.padding(start = 4.dp, top = 6.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(tr("Search", "Ara"), color = VideoColors.Text, fontSize = if (tablet) 32.sp else 28.sp, fontWeight = FontWeight.Bold)
                                if (searchIdle) Text(tr("Discover films and series.", "Film ve dizileri keşfet."), color = VideoColors.TextSecondary, fontSize = 14.sp)
                            }
                        }
                        if (showSearchUi) CinemaSearchBar(
                            query = searchQuery,
                            hint = tr("Search films or series…", "Film veya dizi ara…"),
                            pending = searchQuery.trim() != submittedQuery && searchQuery.isNotBlank(),
                            clearLabel = tr("Clear", "Temizle"),
                            searchLabel = tr("Search", "Ara"),
                            onQueryChange = { searchQuery = it },
                            onSubmit = { submitSearch() },
                            onClear = { clearSearch() },
                            onReload = { reloadTick++ },
                            onFocusChange = { searchFocused = it },
                            onVoice = voiceSearch,
                            voiceLabel = tr("Search by voice", "Sesle ara"),
                            focusRequester = searchFocus,
                        )

                        AnimatedVisibility(
                            visible = showSearchUi && searchFocused && suggestions.isNotEmpty(),
                            enter = fadeIn(tween(Motion.SHORT)),
                            exit = fadeOut(tween(Motion.SHORT)),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(QMusicShapes.large)
                                    .background(VideoColors.Surface)
                                    .border(0.5.dp, BorderSubtle, QMusicShapes.large)
                                    .padding(vertical = 6.dp),
                            ) {
                                suggestions.forEach { sug ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                focusManager.clearFocus()
                                                if (sug.card != null) {
                                                    selectedCard = sug.card
                                                } else {
                                                    searchQuery = sug.text
                                                    submitSearch()
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        if (sug.card != null) {
                                            Box(
                                                Modifier
                                                    .size(width = 28.dp, height = 42.dp)
                                                    .clip(QMusicShapes.extraSmall)
                                                    .background(VideoColors.Chip),
                                            ) {
                                                FadeInPoster(url = sug.card.poster, contentDescription = null, iconSize = 14.dp)
                                            }
                                        } else {
                                            Icon(QMusicIcons.History, null, tint = VideoColors.TextSecondary, modifier = Modifier.size(18.dp))
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(sug.text, color = VideoColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val meta = sug.card?.year
                                            if (!meta.isNullOrEmpty()) {
                                                Text(meta, color = VideoColors.TextSecondary, fontSize = 11.sp, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Recent film searches while the empty field is focused: one tap searches again.
                        AnimatedVisibility(
                            visible = showSearchUi && (searchFocused || searchIdle) && searchQuery.isEmpty() && recentSearches.isNotEmpty(),
                            enter = fadeIn(tween(Motion.SHORT)),
                            exit = fadeOut(tween(Motion.SHORT)),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SectionCaption(tr("RECENT SEARCHES", "SON ARAMALAR"), modifier = Modifier.weight(1f))
                                    Text(
                                        tr("Clear", "Temizle"),
                                        color = VideoColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { library.clearSearches() }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(recentSearches, key = { "recent-$it" }) { q ->
                                        RecentSearchChip(
                                            text = q,
                                            removeLabel = tr("Remove", "Kaldır"),
                                            onClick = {
                                                searchQuery = q
                                                focusManager.clearFocus()
                                                submitSearch()
                                            },
                                            onRemove = { library.forgetSearch(q) },
                                        )
                                    }
                                }
                            }
                        }

                        if (cinema && page == FilmPage.HOME) {
                            var genresOpen by remember { mutableStateOf(false) }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item { CinemaPill(tr("All", "Tümü"), homeCategory == null && selectedGenreUrl == null) { homeCategory = null; selectedGenreUrl = null; kind = null } }
                                item { CinemaPill(tr("Movies", "Film"), homeCategory == 0 && selectedGenreUrl == null) { homeCategory = 0; selectedGenreUrl = null; kind = null } }
                                item { CinemaPill(tr("Series", "Dizi"), homeCategory == 1 && selectedGenreUrl == null) { homeCategory = 1; selectedGenreUrl = null; kind = null } }
                                if (genres.isNotEmpty()) item {
                                    Box {
                                        CinemaPill(selectedGenreLabel ?: tr("Genres", "Türler"), selectedGenreUrl != null) { genresOpen = true }
                                        DropdownMenu(expanded = genresOpen, onDismissRequest = { genresOpen = false }, modifier = Modifier.background(VideoColors.Surface)) {
                                            DropdownMenuItem(text = { Text(tr("All genres", "Tüm türler"), color = VideoColors.Text) }, onClick = { genresOpen = false; homeCategory = null; selectedGenreUrl = null; kind = null })
                                            genres.forEach { (label, url) ->
                                                DropdownMenuItem(text = { Text(label, color = VideoColors.Text) }, onClick = {
                                                    genresOpen = false; homeCategory = null; kind = null; searchQuery = ""
                                                    if (submittedQuery.isNotEmpty()) controller.clearMovieSearch()
                                                    submittedQuery = ""; selectedGenreUrl = url
                                                })
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val status: Pair<String, Pair<String, () -> Unit>?>? = when {
                            loading || loadError != null -> null
                            localQuery != null -> tr("Searching…", "Aranıyor…") to null
                            // On the search page the count sits in the filter row and the box's ✕ clears.
                            submittedQuery.isNotBlank() && cinema && page == FilmPage.SEARCH -> null
                            submittedQuery.isNotBlank() -> tr(
                                "${countLabel(cards.size, nextPageUrl != null)} results for “$submittedQuery”",
                                "“$submittedQuery” için ${countLabel(cards.size, nextPageUrl != null)} sonuç",
                            ) to (tr("Clear", "Temizle") to { clearSearch() })
                            selectedGenreLabel != null -> "$selectedGenreLabel · ${countLabel(cards.size, nextPageUrl != null)} ${tr("titles", "yapım")}" to
                                (tr("All", "Tümü") to { selectedGenreUrl = null })
                            else -> null
                        }
                        AnimatedVisibility(visible = status != null, enter = fadeIn(tween(Motion.SHORT)), exit = fadeOut(tween(Motion.SHORT))) {
                            if (status != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        status.first,
                                        color = VideoColors.TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    status.second?.let { (label, action) ->
                                        Text(
                                            label,
                                            color = VideoColors.Text,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .clickable(onClick = action)
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Recently watched (with how far) and the person's own list: on the device, so they show even when the
                // source is slow or down.
                val inProgress = movieHistory.filter { it.progress > 0f }
                if (browsing && inProgress.isNotEmpty()) {
                    item(key = "movie-history") {
                        SavedMovieRow(
                            caption = tr("Continue watching", "İzlemeye devam et"),
                            action = tr("See all", "Tümünü gör"),
                            onAction = { mem.page.value = FilmPage.LIBRARY },
                            movies = inProgress,
                            english = english,
                            continueStyle = true,
                            tablet = tablet,
                            onPlay = { saved ->
                                val card = saved.toCard()
                                val episodeUrl = saved.lastEpisodeUrl
                                if (episodeUrl == null) {
                                    watch(card)
                                } else {
                                    // The player resolves this exact saved episode while it opens.
                                    library.recordWatched(card)
                                    controller.openExternalUrl(
                                        rawUrl = episodeUrl, title = card.title, sourceName = FILM_LABEL,
                                        poster = card.poster, headers = card.headers,
                                        context = MovieWatchContext(seriesUrl = card.pageUrl, seriesTitle = card.title, activeEpisodeUrl = episodeUrl),
                                    )
                                }
                            },
                            onOpen = { selectedCard = it.toCard() },
                            removeLabel = tr("Remove from history", "Geçmişten kaldır"),
                            onRemove = { library.forget(it.pageUrl) },
                        )
                    }
                }
                if (browsing && myList.isNotEmpty()) {
                    item(key = "movie-my-list") {
                        SavedMovieRow(
                            caption = tr("My list", "Listem"),
                            action = null,
                            onAction = {},
                            movies = myList,
                            onOpen = { selectedCard = it.toCard() },
                            removeLabel = tr("Remove from my list", "Listemden çıkar"),
                            onRemove = { library.removeFavorite(it.pageUrl) },
                        )
                    }
                }

                if (searchIdle) {
                    // Nothing typed yet: something to pick instead of an empty page — the genres, what rates highest,
                    // and the shelves of the home (Turkish series on the channels, foreign series...).
                    val idleTogether = { card: MovieCard ->
                        sharedItemForUrl(card.pageUrl, card.title, card.sourceName, card.poster)?.let { ChatMusic.offerTogether(it) }
                        Unit
                    }
                    if (genres.isNotEmpty()) {
                        item(key = "idle-genres") {
                            var allGenres by remember { mutableStateOf(false) }
                            val preferred = remember(genres) {
                                val names = listOf("aksiyon", "dram", "komedi", "bilim kurgu", "aile", "korku")
                                val ranked = genres.sortedBy { (label, _) ->
                                    val position = names.indexOfFirst { foldTurkish(label).contains(it) }
                                    if (position < 0) names.size else position
                                }
                                ranked.distinctBy { it.second }
                            }
                            val visibleGenres = if (allGenres) preferred else preferred.take(6)
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    ShelfTitle(tr("Browse genres", "Türlere göz at"), modifier = Modifier.weight(1f))
                                    if (preferred.size > 6) Text(
                                        if (allGenres) tr("Less", "Daha az") else tr("All", "Tümü"),
                                        modifier = Modifier.clip(QMusicShapes.small).clickable { allGenres = !allGenres }.padding(8.dp),
                                        color = VideoColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                visibleGenres.chunked(2).forEach { pair ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pair.forEach { (label, url) ->
                                            val poster = genreRows[url]?.firstOrNull { it.poster != null }?.poster
                                                ?: cards.firstOrNull { card -> card.poster != null && card.subtitle?.let { foldTurkish(it).contains(foldTurkish(label)) } == true }?.poster
                                            SearchGenreTile(label = label, poster = poster, modifier = Modifier.weight(1f)) {
                                                focusManager.clearFocus()
                                                selectedGenreUrl = url
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    if (idlePopular.isNotEmpty()) {
                        item(key = "idle-popular") {
                            CinemaRow(
                                caption = tr("Popular titles", "Popüler yapımlar"),
                                cards = idlePopular,
                                tablet = tablet,
                                watchTogetherLabel = x.watchTogether,
                                seeAllLabel = null,
                                onSeeAll = null,
                                onOpen = { selectedCard = it },
                                onWatchTogether = idleTogether,
                                progressOf = { progressOf[it.pageUrl] ?: 0f },
                                inListOf = { it.pageUrl in listUrls },
                            )
                        }
                    }
                    MOVIE_SHELVES.forEach { shelf ->
                        val list = shelfRows[shelf.key]
                        if (!list.isNullOrEmpty()) {
                            item(key = "idle-shelf-${shelf.key}") {
                                CinemaRow(
                                    caption = tr(shelf.en, shelf.tr),
                                    cards = list,
                                    tablet = tablet,
                                    watchTogetherLabel = x.watchTogether,
                                    seeAllLabel = null,
                                    onSeeAll = null,
                                    onOpen = { selectedCard = it },
                                    onWatchTogether = idleTogether,
                                    progressOf = { progressOf[it.pageUrl] ?: 0f },
                                    inListOf = { it.pageUrl in listUrls },
                                )
                            }
                        }
                    }
                } else when {
                    loading -> item(key = "movies-loading") {
                        CinemaSkeleton(cols = cols, tablet = tablet, withHero = submittedQuery.isBlank() && selectedGenreUrl == null)
                    }

                    loadError != null -> item(key = "movies-error") {
                        CinemaEmptyState(
                            icon = QMusicIcons.CloudOff,
                            title = tr("Couldn't load films", "Filmler yüklenemedi"),
                            body = loadError ?: s.loadError,
                            primaryLabel = s.retry,
                            primaryIcon = QMusicIcons.Refresh,
                            onPrimary = { reloadTick++ },
                        )
                    }

                    // Still typing: the search starts by itself in a moment, so nothing is "not found" yet.
                    localQuery != null && gridCards.isEmpty() -> item(key = "movies-typing") {
                        CinemaSkeleton(cols = cols, tablet = tablet, withHero = false)
                    }

                    gridCards.isEmpty() -> item(key = "movies-empty") {
                        val searching = submittedQuery.isNotBlank()
                        val q = submittedQuery
                        CinemaEmptyState(
                            icon = if (searching) QMusicIcons.Search else VideoIcons.Film,
                            title = when {
                                searching -> tr("Nothing for “$q”", "“$q” bulunamadı")
                                selectedGenreLabel != null -> tr("No titles in $selectedGenreLabel", "$selectedGenreLabel türünde yapım yok")
                                homeCategory == 1 -> tr("Series are loading", "Diziler yükleniyor")
                                else -> x.movieNoResults
                            },
                            body = when {
                                searching -> tr(
                                    "Every source was searched. Check the spelling or try a shorter title.",
                                    "Bütün kaynaklarda arandı. Yazımı kontrol et ya da daha kısa bir ad dene.",
                                )
                                homeCategory == 1 -> tr("Series from available sources will appear here.", "Kullanılabilir kaynaklardaki diziler burada görünecek.")
                                else -> tr("Try another genre.", "Başka bir tür dene.")
                            },
                            primaryLabel = when {
                                searching -> tr("Clear search", "Aramayı temizle")
                                selectedGenreLabel != null -> s.filterAll
                                else -> s.retry
                            },
                            primaryIcon = null,
                            onPrimary = {
                                when {
                                    searching -> { clearSearch() }
                                    selectedGenreLabel != null -> { selectedGenreUrl = null }
                                    else -> { reloadTick++ }
                                }
                            },
                        )
                    }

                    else -> {
                        if (browsing) {
                            val together = { card: MovieCard ->
                                sharedItemForUrl(card.pageUrl, card.title, card.sourceName, card.poster)?.let {
                                    ChatMusic.offerTogether(it)
                                }
                                Unit
                            }
                            if (!homeRows["latest"].isNullOrEmpty()) item(key = "row-latest") {
                                CinemaRow(
                                    caption = tr("Recently added", "Son eklenenler"),
                                    cards = homeRows["latest"].orEmpty(),
                                    tablet = tablet,
                                    watchTogetherLabel = x.watchTogether,
                                    seeAllLabel = null,
                                    onSeeAll = null,
                                    onOpen = { selectedCard = it },
                                    onWatchTogether = together,
                                    progressOf = { progressOf[it.pageUrl] ?: 0f },
                                    inListOf = { it.pageUrl in listUrls },
                                )
                            }
                            val seriesChoice = (shelfRows["foreign-series"].orEmpty() + shelfRows["tv-series"].orEmpty()).firstOrNull { it.poster != null }
                            val movieChoice = cards.firstOrNull { it.poster != null && movieKind(it) != true }
                            if (seriesChoice != null || movieChoice != null) {
                                item(key = "discover-collections") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        ShelfTitle(tr("What shall we watch?", "Bu akşam ne izlesek?"))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            if (seriesChoice != null) DiscoveryCollection(
                                                title = tr("Discover series", "Dizilere göz at"),
                                                subtitle = tr("Find your next series", "Yeni bir dizi keşfet"),
                                                poster = seriesChoice.poster,
                                                modifier = Modifier.weight(1f),
                                            ) { homeCategory = 1; selectedGenreUrl = null; kind = null; scope.launch { listState.animateScrollToItem(0) } }
                                            if (movieChoice != null) DiscoveryCollection(
                                                title = tr("Movie night", "Film gecesi"),
                                                subtitle = tr("Explore films", "Filmleri keşfet"),
                                                poster = movieChoice.poster,
                                                modifier = Modifier.weight(1f),
                                            ) { homeCategory = 0; selectedGenreUrl = null; kind = null; scope.launch { listState.animateScrollToItem(0) } }
                                        }
                                    }
                                }
                            }
                            listOf("foreign-series", "tv-series", "films", "series-archive", "shows").mapNotNull { key -> MOVIE_SHELVES.firstOrNull { it.key == key } }.forEach { shelf ->
                                val list = homeRows[shelf.key]
                                if (!list.isNullOrEmpty()) {
                                    item(key = "shelf-${shelf.key}") {
                                        CinemaRow(
                                            caption = tr(shelf.en, shelf.tr),
                                            cards = list,
                                            tablet = tablet,
                                            watchTogetherLabel = x.watchTogether,
                                            seeAllLabel = null,
                                            onSeeAll = null,
                                            onOpen = { selectedCard = it },
                                            onWatchTogether = together,
                                            progressOf = { progressOf[it.pageUrl] ?: 0f },
                                            inListOf = { it.pageUrl in listUrls },
                                        )
                                    }
                                }
                            }
                            if (!homeRows["top"].isNullOrEmpty()) {
                                item(key = "row-top-rated") {
                                    CinemaRow(
                                        caption = tr("Top rated", "En yüksek puanlılar"),
                                        ranked = true,
                                        cards = homeRows["top"].orEmpty(),
                                        tablet = tablet,
                                        watchTogetherLabel = x.watchTogether,
                                        seeAllLabel = null,
                                        onSeeAll = null,
                                        onOpen = { selectedCard = it },
                                        onWatchTogether = together,
                                        progressOf = { progressOf[it.pageUrl] ?: 0f },
                                        inListOf = { it.pageUrl in listUrls },
                                    )
                                }
                            }
                            rowGenres.forEach { (label, url) ->
                                val list = homeRows["genre:$url"]
                                if (!list.isNullOrEmpty()) {
                                    item(key = "row-genre-$url") {
                                        CinemaRow(
                                            caption = label.uppercase(),
                                            cards = list,
                                            tablet = tablet,
                                            watchTogetherLabel = x.watchTogether,
                                            seeAllLabel = tr("See all", "Tümü"),
                                            onSeeAll = { selectedGenreUrl = url },
                                            onOpen = { selectedCard = it },
                                            onWatchTogether = together,
                                            progressOf = { progressOf[it.pageUrl] ?: 0f },
                                            inListOf = { it.pageUrl in listUrls },
                                        )
                                    }
                                }
                            }
                            item(key = "grid-caption") {
                                SectionCaption(
                                    tr("ALL TITLES", "TÜM YAPIMLAR"),
                                    modifier = Modifier.padding(top = 8.dp, start = 2.dp),
                                )
                            }
                        }

                        if (gridCards.size > 2) {
                            item(key = "grid-sort") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // One row: how many were found, the kind, then the filters and the order.
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (submittedQuery.isNotBlank()) item(key = "f-count") {
                                            Text(
                                                tr("${filteredCards.size} results", "${filteredCards.size} sonuç"),
                                                color = VideoColors.TextSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(start = 4.dp, end = 4.dp),
                                            )
                                        }
                                        if (true in kinds && false in kinds) {
                                            item(key = "f-film") { CinemaPill(tr("Movies", "Film"), selected = kind == false) { kind = if (kind == false) null else false } }
                                            item(key = "f-dizi") { CinemaPill(tr("Series", "Dizi"), selected = kind == true) { kind = if (kind == true) null else true } }
                                        }
                                        item(key = "f-r7") { CinemaPill(tr("7+", "Puan 7+"), selected = minRating == 7f) { minRating = if (minRating == 7f) null else 7f } }
                                        item(key = "f-y20") { CinemaPill("2020+", selected = minYear == 2020) { minYear = if (minYear == 2020) null else 2020 } }
                                        item(key = "f-y10") { CinemaPill("2010+", selected = minYear == 2010) { minYear = if (minYear == 2010) null else 2010 } }
                                        items(MovieSort.entries.filter { it != MovieSort.SITE }, key = { it.name }) { mode ->
                                            CinemaPill(tr(mode.en, mode.tr), selected = sort == mode, quiet = sort != mode) {
                                                sort = if (sort == mode) MovieSort.SITE else mode
                                            }
                                        }
                                    }
                                    if (filteredCards.size != gridCards.size) {
                                        Text(
                                            tr("${filteredCards.size} of ${gridCards.size} shown", "${gridCards.size} yapımdan ${filteredCards.size} tanesi gösteriliyor"),
                                            color = VideoColors.TextSecondary,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(start = 4.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // Responsive 2..5-column cinema poster grid (one list: which site a film comes from is not shown).
                        val shown = sortedMovies(filteredCards, sort)
                        val groups: List<Pair<String?, List<MovieCard>>> = listOf(null to shown)
                        groups.forEach { (groupName, groupCards) ->
                            if (groupName != null) {
                                item(key = "group-$groupName") {
                                    SectionCaption(
                                        "${groupName.ifBlank { tr("OTHER", "DİĞER") }.uppercase()} · ${groupCards.size}",
                                        modifier = Modifier.padding(top = 8.dp, start = 2.dp),
                                    )
                                }
                            }
                            val rows = groupCards.chunked(cols)
                            items(rows.size, key = { "mrow-${groupName.orEmpty()}-$it-${rows[it].first().pageUrl}" }) { rIdx ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rows[rIdx].forEach { card ->
                                        MoviePosterTile(
                                            card = card,
                                            watchTogetherLabel = x.watchTogether,
                                            onOpenDetails = { selectedCard = card },
                                            onWatchTogether = {
                                                sharedItemForUrl(card.pageUrl, card.title, card.sourceName, card.poster)?.let {
                                                    ChatMusic.offerTogether(it)
                                                }
                                            },
                                            progress = progressOf[card.pageUrl] ?: 0f,
                                            inList = card.pageUrl in listUrls,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(cols - rows[rIdx].size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }

                        if (nextPageUrl != null && localQuery == null && homeCategory != 1) {
                            item(key = "movies-load-more") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    if (loadingMore) {
                                        CircularProgressIndicator(color = Ink, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                                    } else if (loadMoreError) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                tr("Couldn't load more", "Daha fazlası yüklenemedi"),
                                                color = VideoColors.TextSecondary,
                                                fontSize = 12.sp,
                                            )
                                            Text(
                                                s.retry,
                                                color = VideoColors.Text,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .pressScale(0.95f)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(VideoColors.Surface)
                                                    .border(0.5.dp, BorderHover, RoundedCornerShape(50))
                                                    .clickable { loadNextPage() }
                                                    .padding(horizontal = 24.dp, vertical = 11.dp),
                                            )
                                        }
                                    } else {
                                        Text(
                                            s.loadMore,
                                            color = VideoColors.Text,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .pressScale(0.95f)
                                                .clip(RoundedCornerShape(50))
                                                .background(VideoColors.Surface)
                                                .border(0.5.dp, BorderHover, RoundedCornerShape(50))
                                                .clickable { loadNextPage() }
                                                .padding(horizontal = 24.dp, vertical = 11.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Direct URL Play / Watch Together modal dialog
    if (linkDialogOpen) {
        var directUrl by remember { mutableStateOf("") }
        var directError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { linkDialogOpen = false },
            containerColor = VideoColors.Surface,
            shape = QMusicShapes.extraLarge,
            title = { Text(x.movieLinkTitle, color = VideoColors.Text, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(QMusicShapes.medium)
                            .background(VideoColors.Background)
                            .border(0.5.dp, if (directError != null) BorderHover else BorderSubtle, QMusicShapes.medium)
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                    ) {
                        if (directUrl.isEmpty()) {
                            Text(x.movieLinkHint, color = VideoColors.TextSecondary, fontSize = 13.sp)
                        }
                        BasicTextField(
                            value = directUrl,
                            onValueChange = {
                                directUrl = it
                                directError = null
                            },
                            singleLine = true,
                            textStyle = TextStyle(color = VideoColors.Text, fontSize = 14.sp),
                            cursorBrush = SolidColor(Ink),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    directError?.let { Text(it, color = VideoColors.Red, fontSize = 12.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CinemaButton(
                            label = x.moviePlaySolo,
                            icon = QMusicIcons.Play,
                            primary = true,
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) {
                            val url = directUrl.trim()
                            if (controller.openExternalUrl(url)) {
                                linkDialogOpen = false
                                if (extractYouTubeIdFromUrl(url) == null) {
                                    val host = MovieHtmlParser.originOf(url).removePrefix("https://").removePrefix("http://")
                                    val guess = url.substringBefore('?').trimEnd('/').substringAfterLast('/').ifBlank { host }
                                    library.recordWatched(MovieCard(title = guess, pageUrl = url, sourceName = host), titleGuessed = true)
                                }
                            } else {
                                directError = x.movieInvalidUrl
                            }
                        }
                        CinemaButton(
                            label = x.watchTogether,
                            icon = QMusicIcons.Group,
                            primary = false,
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) {
                            val item = sharedItemForUrl(directUrl)
                            if (item == null) {
                                directError = x.movieInvalidUrl
                            } else {
                                linkDialogOpen = false
                                ChatMusic.offerTogether(item)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { linkDialogOpen = false }) { Text(s.close, color = VideoColors.TextSecondary) } },
        )
    }

    selectedCard?.let { card ->
        // "More like this": the genre rows this film is in first, then the open genre, then the best rated, then the rest.
        val similar = remember(card.pageUrl, genreRows, cards, selectedGenreUrl) {
            val key = movieTitleKey(card.title)
            val sameGenre = genreRows.values.filter { row -> row.any { movieTitleKey(it.title) == key } }.flatten()
            val pool = sameGenre + (if (selectedGenreUrl != null) cards else emptyList())
            val list = mergeSameFilms(pool).filter { movieTitleKey(it.title) != key }.take(SIMILAR_COUNT)
            list to true
        }
        MovieDetailSheet(
            card = card,
            similar = similar.first,
            similarCaption = if (similar.second) tr("MORE LIKE THIS", "BENZER YAPIMLAR") else tr("YOU MIGHT ALSO LIKE", "BUNLARA DA BAK"),
            onOpenSimilar = { selectedCard = it },
            genreHint = selectedGenreLabel,
            english = english,
            watchLabel = x.moviePlaySolo,
            togetherLabel = x.watchTogether,
            shareLabel = ChatMusic.words().sendToChat,
            resolve = { library.resolve(card.pageUrl, card.headers, hint = card) },
            onResolved = { controller.warmUpFilm(card.pageUrl, it) },
            inList = myList.any { it.pageUrl == card.pageUrl },
            watchedFraction = progressOf[card.pageUrl] ?: 0f,
            resumeEpisodeUrl = movieHistory.firstOrNull { it.pageUrl == card.pageUrl }?.lastEpisodeUrl,
            onToggleList = { library.toggleFavorite(card) },
            onRestart = { epUrl ->
                controller.forgetResume(externalVideoId(card.pageUrl))
                epUrl?.let { controller.forgetResume(externalVideoId(it)) }
            },
            onDismiss = { selectedCard = null },
            onWatch = { resolved, bySeason ->
                selectedCard = null
                watch(card, resolved, episodesBySeason = bySeason, relatedMovies = similar.first)
            },
            onWatchEpisode = { episode, resolved, bySeason ->
                selectedCard = null
                watch(card, resolved, episode, episodesBySeason = bySeason, relatedMovies = similar.first)
            },
            onWatchTogether = { resolved ->
                selectedCard = null
                val targetUrl = resolved?.activeEpisodeUrl ?: card.pageUrl
                sharedItemForUrl(targetUrl, resolved?.title ?: card.title, card.sourceName, card.poster ?: resolved?.poster)?.let {
                    ChatMusic.offerTogether(it)
                }
            },
            // Sent inside Nuvelo (a friend opens it in the app), not the site's address.
            onShare = {
                sharedItemForUrl(card.pageUrl, card.title, card.sourceName, card.poster)?.let { ChatMusic.offer(it) }
            },
        )
    }
}

// ------------------------------------------------------------------ detail sheet

/**
 * Movie detail bottom sheet: blurred poster backdrop, poster + title, IMDb / year / quality chips, genre tags,
 * stream readiness, expandable synopsis and the Watch / Watch together / Share actions. The stream is resolved in the
 * background as soon as the sheet opens, so Watch starts without waiting.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MovieDetailSheet(
    card: MovieCard,
    similar: List<MovieCard>,
    similarCaption: String,
    onOpenSimilar: (MovieCard) -> Unit,
    genreHint: String?,
    english: Boolean,
    watchLabel: String,
    togetherLabel: String,
    shareLabel: String,
    onDismiss: () -> Unit,
    onWatch: (ResolvedMovieStream?, Map<Int, List<MovieEpisode>>) -> Unit,
    onWatchEpisode: (MovieEpisode, ResolvedMovieStream?, Map<Int, List<MovieEpisode>>) -> Unit,
    onWatchTogether: (ResolvedMovieStream?) -> Unit,
    onShare: () -> Unit,
    resolve: suspend () -> Result<ResolvedMovieStream>,
    /** The stream is known: the player can load it already (see VideosController.warmUpFilm). */
    onResolved: (ResolvedMovieStream) -> Unit = {},
    inList: Boolean,
    /** How much of it was watched (0-1), shown as a line under Watch. */
    watchedFraction: Float = 0f,
    resumeEpisodeUrl: String? = null,
    onToggleList: () -> Unit,
    onRestart: (String?) -> Unit,
) {
    fun tr(en: String, tr: String) = if (english) en else tr
    val scope = rememberCoroutineScope()
    var resolved by remember(card.pageUrl) { mutableStateOf<ResolvedMovieStream?>(null) }
    var resolving by remember(card.pageUrl) { mutableStateOf(true) }
    var resolveErr by remember(card.pageUrl) { mutableStateOf<String?>(null) }
    var selectedSeason by remember(card.pageUrl) { mutableStateOf<Int?>(null) }
    var seasonEpisodes by remember(card.pageUrl) { mutableStateOf<Map<Int, List<MovieEpisode>>>(emptyMap()) }
    var loadingSeason by remember(card.pageUrl) { mutableStateOf<Int?>(null) }
    LaunchedEffect(card.pageUrl) {
        resolving = true
        resolveErr = null
        // The same lookup the player waits for when Watch is pressed: it is not done twice.
        resolve().fold(
            onSuccess = {
                resolved = it
                if (it.episodes.isNotEmpty()) {
                    val grouped = it.episodes.groupBy { ep -> ep.season }
                    seasonEpisodes = grouped
                    val previous = savedMovieEpisode(it.episodes, resumeEpisodeUrl)
                    selectedSeason = previous?.season ?: it.seasons.firstOrNull() ?: grouped.keys.minOrNull()
                } else if (it.seasons.isNotEmpty()) {
                    selectedSeason = it.seasons.first()
                }
                if (it.streams.isEmpty()) {
                    resolveErr = if (it.trailerId != null) {
                        tr("This film is not out yet: only its trailer is available.", "Bu film henüz vizyona girmedi, yalnızca fragmanı var.")
                    } else if (it.unavailable) {
                        tr("This film is not available on this source right now.", "Bu film şu anda bu kaynakta yok.")
                    } else {
                        tr("No playable video was found on this page.", "Bu sayfada oynatılabilir video bulunamadı.")
                    }
                } else {
                    onResolved(it)
                }
                resolving = false
            },
            onFailure = {
                resolveErr = friendlyMovieError(it, english)
                resolving = false
            },
        )
    }
    val positions by VideoResume.positions.collectAsState()
    val r = resolved
    val resumeEpisode = savedMovieEpisode(r?.episodes.orEmpty(), resumeEpisodeUrl)
    val resumeMs = (resumeEpisodeUrl?.let { positions[externalVideoId(it)] }
        ?: r?.activeEpisodeUrl?.let { positions[externalVideoId(it)] } ?: positions[externalVideoId(card.pageUrl)]) ?: 0L
    val title = MovieHtmlParser.cleanMovieTitle(r?.title?.takeIf { it.isNotBlank() } ?: card.title) ?: card.title
    val poster = card.poster ?: r?.poster
    var detailCover by remember(card.pageUrl) { mutableStateOf<String?>(null) }
    LaunchedEffect(card.pageUrl) { detailCover = fetchMovieHeroArtwork(card) }
    val rating = card.rating ?: r?.rating
    val year = card.year ?: r?.year
    val synopsis = r?.synopsis?.takeIf { it.isNotBlank() }
    val tags = remember(card.subtitle, genreHint, year) {
        val fromCard = card.subtitle.orEmpty()
            .split(',', '/', '·', '|')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= 24 && it != year }
        (fromCard + listOfNotNull(genreHint)).distinctBy { it.lowercase() }.take(6)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = VideoColors.Background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // A film opened from "more like this" starts at the top of the sheet.
                .verticalScroll(remember(card.pageUrl) { ScrollState(0) })
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
        ) {
            Box(Modifier.fillMaxWidth()) {
                // Cinematic backdrop: the poster, blurred and faded into the sheet.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .background(VideoColors.Surface),
                ) {
                    if (poster != null) {
                        AsyncImage(
                            model = detailCover ?: poster,
                            contentDescription = null,
                            contentScale = if (detailCover != null) ContentScale.Fit else ContentScale.Crop,
                            alpha = if (detailCover != null) 0.8f else 0.45f,
                            modifier = if (detailCover != null) Modifier.fillMaxSize() else Modifier.fillMaxSize().blur(36.dp),
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to VideoColors.Background.copy(alpha = 0.10f),
                                    0.55f to VideoColors.Background.copy(alpha = 0.55f),
                                    1f to VideoColors.Background,
                                ),
                            ),
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(BorderHover),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 58.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .width(116.dp)
                            .aspectRatio(2f / 3f)
                            .clip(QMusicShapes.medium)
                            .background(VideoColors.Chip)
                            .border(0.5.dp, BorderHover, QMusicShapes.medium),
                    ) {
                        FadeInPoster(url = poster, contentDescription = title, iconSize = 32.dp)
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            title,
                            color = VideoColors.Text,
                            fontSize = 21.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // IMDb / year / quality
                if (rating != null || year != null || card.qualityBadge != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rating?.let { ImdbChip(it) }
                        year?.let { MetaChip(it) }
                        card.qualityBadge?.let { MetaChip(it, strong = true) }
                    }
                }

                if (tags.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        tags.forEach { tag ->
                            Text(
                                tag,
                                color = VideoColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .border(0.5.dp, BorderSubtle, RoundedCornerShape(50))
                                    .padding(horizontal = 11.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                // What it plays in, as small tags (quality, sound, subtitles); the technical box only when it failed.
                val ready = r?.takeIf { it.streams.isNotEmpty() }
                if (ready != null) {
                    val streamTags = buildList {
                        ready.streams.map { it.label }.filter { it.isNotBlank() }.distinct().take(2).forEach(::add)
                        if (ready.audioTracks.any { it.language?.lowercase()?.startsWith("tr") == true || it.label.contains("Türkçe", ignoreCase = true) }) {
                            add(tr("Turkish audio", "Türkçe ses"))
                        }
                        if (ready.audioTracks.size > 1) add(tr("${ready.audioTracks.size} audio", "${ready.audioTracks.size} ses"))
                        if (ready.captions.isNotEmpty()) add(tr("Subtitles", "Altyazı"))
                    }
                    if (streamTags.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            streamTags.forEach { MetaChip(it) }
                        }
                    }
                } else if (!resolving) {
                    StreamStatus(
                        resolving = false,
                        resolved = null,
                        error = resolveErr,
                        pageUrl = card.pageUrl,
                        english = english,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 2.dp)) {
                    CinemaButton(
                        label = if (resumeMs > 0L) tr("Resume · ${clock(resumeMs)}", "Devam et · ${clock(resumeMs)}") else watchLabel,
                        icon = QMusicIcons.Play,
                        primary = true,
                        height = 52.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) { if (resumeEpisode != null) onWatchEpisode(resumeEpisode, r, seasonEpisodes) else onWatch(r, seasonEpisodes) }
                    // Under Watch: a moving line while the film is being prepared, then how much of it was watched.
                    when {
                        resolving -> LinearProgressIndicator(
                            color = Ink,
                            trackColor = BorderSubtle,
                            modifier = Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(50)),
                        )
                        resumeMs > 0L && watchedFraction > 0f -> Box(
                            Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(BorderSubtle),
                        ) {
                            Box(Modifier.fillMaxWidth(watchedFraction).height(3.dp).background(Ink))
                        }
                    }
                    if (resumeMs > 0L) {
                        Text(
                            tr("Start from the beginning", "Baştan izle"),
                            color = VideoColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(QMusicShapes.small)
                                .clickable {
                                    onRestart(resumeEpisodeUrl ?: r?.activeEpisodeUrl)
                                    if (resumeEpisode != null) onWatchEpisode(resumeEpisode, r, seasonEpisodes) else onWatch(r, seasonEpisodes)
                                }
                                .padding(vertical = 8.dp),
                        )
                    }
                    // The other things to do with it, as three small buttons side by side.
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        HeroAction(label = if (inList) tr("In my list", "Listemde") else tr("My list", "Listem"), onClick = onToggleList) {
                            Icon(if (inList) QMusicIcons.Check else QMusicIcons.Add, null, tint = VideoColors.Text, modifier = Modifier.size(22.dp))
                        }
                        HeroAction(label = togetherLabel, onClick = { onWatchTogether(r) }) {
                            Icon(QMusicIcons.Group, null, tint = VideoColors.Text, modifier = Modifier.size(22.dp))
                        }
                        HeroAction(label = shareLabel, onClick = onShare) {
                            Icon(QMusicIcons.Chat, null, tint = VideoColors.Text, modifier = Modifier.size(22.dp))
                        }
                    }
                }

                val seasons = r?.seasons.orEmpty()
                val activeSeason = selectedSeason ?: seasons.firstOrNull() ?: r?.episodes?.firstOrNull()?.season ?: 1
                val activeEpisodes = seasonEpisodes[activeSeason]
                    ?: r?.episodes?.filter { it.season == activeSeason }.orEmpty()
                if (seasons.isNotEmpty() || activeEpisodes.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                        SectionCaption(tr("EPISODES", "BÖLÜMLER"))
                        if (seasons.size > 1) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(seasons, key = { "season-$it" }) { sn ->
                                    CinemaPill(
                                        text = tr("Season $sn", "$sn. Sezon"),
                                        selected = sn == activeSeason,
                                    ) {
                                        selectedSeason = sn
                                        val tvId = r?.tvshowId
                                        if (tvId != null && seasonEpisodes[sn] == null && loadingSeason != sn) {
                                            loadingSeason = sn
                                            scope.launch {
                                                fetchSeriesSeasonEpisodes(card.pageUrl, tvId, sn, card.headers).onSuccess { eps ->
                                                    if (eps.isNotEmpty()) seasonEpisodes = seasonEpisodes + (sn to eps)
                                                }
                                                if (loadingSeason == sn) loadingSeason = null
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        when {
                            loadingSeason == activeSeason -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 8.dp),
                            ) {
                                CircularProgressIndicator(color = Ink, strokeWidth = 1.6.dp, modifier = Modifier.size(16.dp))
                                Text(tr("Loading episodes…", "Bölümler yükleniyor…"), color = VideoColors.TextSecondary, fontSize = 12.sp)
                            }
                            activeEpisodes.isNotEmpty() -> {
                                var showAllEpisodes by remember(card.pageUrl, activeSeason) { mutableStateOf(false) }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    (if (showAllEpisodes) activeEpisodes else {
                                        val current = activeEpisodes.firstOrNull { it.season == resumeEpisode?.season && it.episode == resumeEpisode?.episode }
                                        if (current != null && current !in activeEpisodes.take(8)) activeEpisodes.take(7) + current else activeEpisodes.take(8)
                                    }).forEach { ep ->
                                        val isCurrent = ep.season == resumeEpisode?.season && ep.episode == resumeEpisode?.episode
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clip(QMusicShapes.medium)
                                                .background(VideoColors.Surface)
                                                .border(0.5.dp, if (isCurrent) BorderHover else BorderSubtle, QMusicShapes.medium)
                                                .clickable { onWatchEpisode(ep, r, seasonEpisodes) }.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (ep.poster != null) {
                                                Box(Modifier.width(90.dp).aspectRatio(16f / 9f).clip(QMusicShapes.small).background(VideoColors.Chip)) {
                                                    FadeInPoster(url = ep.poster, contentDescription = null, iconSize = 18.dp)
                                                }
                                            } else {
                                                Box(Modifier.size(40.dp).clip(QMusicShapes.small).background(VideoColors.Chip), contentAlignment = Alignment.Center) {
                                                    Text("${ep.episode}", color = VideoColors.Text, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(tr("Episode ${ep.episode}", "${ep.episode}. Bölüm"), color = VideoColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                if (ep.title.isNotBlank()) Text(ep.title, color = VideoColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                                                val info = listOfNotNull(ep.runtime, if (isCurrent) tr("Continue watching", "İzlemeye devam et") else null).joinToString(" · ")
                                                if (info.isNotEmpty()) Text(info, color = VideoColors.TextSecondary, fontSize = 11.sp)
                                            }
                                            Icon(QMusicIcons.Play, tr("Play", "İzle"), tint = VideoColors.Text, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    if (activeEpisodes.size > 8) {
                                        Text(
                                            if (showAllEpisodes) tr("Show less", "Daha az göster") else tr("Show all ${activeEpisodes.size} episodes", "${activeEpisodes.size} bölümün tümünü göster"),
                                            modifier = Modifier.clip(QMusicShapes.small).clickable { showAllEpisodes = !showAllEpisodes }.padding(vertical = 8.dp),
                                            color = VideoColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Synopsis (tap to expand); shimmer lines while it is still being fetched.
                when {
                    synopsis != null -> {
                        var expanded by remember(card.pageUrl) { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(QMusicShapes.small)
                                .clickable { expanded = !expanded }
                                .animateContentSize(tween(Motion.MEDIUM, easing = Motion.Emphasized)),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SectionCaption(tr("SYNOPSIS", "ÖZET"))
                            Text(
                                synopsis,
                                color = VideoColors.Text.copy(alpha = 0.82f),
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                maxLines = if (expanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!expanded && synopsis.length > 180) {
                                Text(tr("More", "Devamı"), color = VideoColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    resolving -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionCaption(tr("SYNOPSIS", "ÖZET"))
                        listOf(1f, 0.92f, 0.6f).forEach { w ->
                            Box(Modifier.fillMaxWidth(w).height(11.dp).clip(RoundedCornerShape(4.dp)).cinemaShimmer())
                        }
                    }
                }

                if (similar.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                        SectionCaption(similarCaption)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(similar, key = { "similar-${it.pageUrl}" }) { other ->
                                val shape = QMusicShapes.medium
                                Column(
                                    modifier = Modifier
                                        .width(96.dp)
                                        .pressScale(0.97f)
                                        .clip(shape)
                                        .clickable { onOpenSimilar(other) },
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f)
                                            .clip(shape)
                                            .background(VideoColors.Surface)
                                            .border(0.5.dp, BorderSubtle, shape),
                                    ) {
                                        FadeInPoster(url = other.poster, contentDescription = other.title, iconSize = 24.dp)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        other.title,
                                        color = VideoColors.Text,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        lineHeight = 15.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamStatus(
    resolving: Boolean,
    resolved: ResolvedMovieStream?,
    error: String?,
    pageUrl: String,
    english: Boolean,
) {
    val shape = QMusicShapes.medium
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VideoColors.Surface)
            .border(0.5.dp, BorderSubtle, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .animateContentSize(tween(Motion.MEDIUM, easing = Motion.Emphasized)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(if (resolved != null && !resolving) Ink else VideoColors.Chip),
            contentAlignment = Alignment.Center,
        ) {
            when {
                resolving -> CircularProgressIndicator(color = Ink, strokeWidth = 1.6.dp, modifier = Modifier.size(14.dp))
                resolved != null -> Icon(QMusicIcons.Check, null, tint = InkInverse, modifier = Modifier.size(15.dp))
                else -> Icon(QMusicIcons.CloudOff, null, tint = VideoColors.TextSecondary, modifier = Modifier.size(15.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            when {
                resolving -> {
                    Text(if (english) "Preparing stream…" else "Akış hazırlanıyor…", color = VideoColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (english) "Playback starts instantly when ready" else "Hazır olunca anında başlar", color = VideoColors.TextSecondary, fontSize = 12.sp)
                }
                resolved != null -> {
                    val qualities = resolved.streams.map { it.label }.distinct().take(3).joinToString(" / ")
                    val extras = listOfNotNull(
                        qualities.takeIf { it.isNotBlank() },
                        resolved.audioTracks.size.takeIf { it > 1 }?.let { if (english) "$it audio" else "$it ses" },
                        resolved.captions.size.takeIf { it > 0 }?.let { if (english) "$it subtitles" else "$it altyazı" },
                    ).joinToString(" · ")
                    Text(if (english) "Ready to play" else "Oynatmaya hazır", color = VideoColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (extras.isNotEmpty()) Text(extras, color = VideoColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                else -> {
                    Text(if (english) "Stream not found" else "Akış bulunamadı", color = VideoColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    error?.let { Text(it, color = VideoColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        if (!resolving && resolved == null) {
            val uriHandler = LocalUriHandler.current
            Text(
                if (english) "Browser" else "Tarayıcı",
                color = VideoColors.Text,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(0.5.dp, BorderHover, RoundedCornerShape(50))
                    .clickable { runCatching { uriHandler.openUri(pageUrl) } }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ImdbChip(rating: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(VideoColors.Surface)
            .border(0.5.dp, BorderHover, RoundedCornerShape(50))
            .padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(
            "IMDb",
            color = InkInverse,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Ink)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        Text(rating, color = VideoColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (!rating.contains('/')) Text("/10", color = VideoColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(start = 0.dp))
    }
}

@Composable
private fun MetaChip(text: String, strong: Boolean = false) {
    Text(
        text,
        color = if (strong) VideoColors.Text else VideoColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = if (strong) FontWeight.Bold else FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(VideoColors.Surface)
            .border(0.5.dp, if (strong) BorderHover else BorderSubtle, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun SectionCaption(text: String, modifier: Modifier = Modifier) {
    // A small bar in the app's own ink leads each caption.
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 3.dp, height = 13.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Ink.copy(alpha = 0.55f)),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            color = VideoColors.Text.copy(alpha = 0.78f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Monochrome pill: ink-filled when selected, quiet chip otherwise; colours glide between the two. */
@Composable
private fun CinemaPill(text: String, selected: Boolean, quiet: Boolean = false, onClick: () -> Unit) {
    val spec = tween<Color>(Motion.MEDIUM, easing = Motion.Emphasized)
    // The app's own colour: ink-filled when chosen, a quiet chip otherwise.
    val idleBg = if (quiet) Color.Transparent else VideoColors.Chip
    val bg by animateColorAsState(if (selected) Ink else idleBg, spec, label = "pillBg")
    val fg by animateColorAsState(if (selected) InkInverse else VideoColors.Text, spec, label = "pillFg")
    val bd by animateColorAsState(if (selected || quiet) Color.Transparent else BorderSubtle, spec, label = "pillBorder")
    Text(
        text = text,
        color = fg,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier
            .pressScale(0.94f)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(0.5.dp, bd, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp),
    )
}

@Composable
private fun CinemaButton(
    label: String,
    icon: ImageVector,
    primary: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    onClick: () -> Unit,
) {
    val shape = QMusicShapes.medium
    Row(
        modifier = modifier
            .height(height)
            .pressScale(0.97f)
            .clip(shape)
            .background(if (primary) Ink else VideoColors.Surface)
            .then(if (primary) Modifier else Modifier.border(0.5.dp, BorderHover, shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (primary) InkInverse else VideoColors.Text
        Icon(icon, null, tint = fg, modifier = Modifier.size(if (primary) 18.dp else 16.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = fg, fontSize = if (primary) 15.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CinemaSearchBar(
    query: String,
    hint: String,
    pending: Boolean,
    clearLabel: String,
    searchLabel: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onReload: () -> Unit,
    onFocusChange: (Boolean) -> Unit = {},
    onVoice: (() -> Unit)? = null,
    voiceLabel: String = "",
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val border by animateColorAsState(if (focused) BorderHover else BorderSubtle, tween(Motion.SHORT), label = "searchBorder")
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(VideoColors.Surface)
            .border(if (focused) 1.dp else 0.5.dp, border, shape)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(QMusicIcons.Search, null, tint = if (focused) VideoColors.Text else VideoColors.TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(hint, color = VideoColors.TextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = VideoColors.Text, fontSize = 15.sp),
                cursorBrush = SolidColor(Ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboard?.hide()
                    onSubmit()
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged {
                        focused = it.isFocused
                        onFocusChange(it.isFocused)
                    },
            )
        }
        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = fadeIn(tween(Motion.SHORT)) + scaleIn(tween(Motion.SHORT), initialScale = 0.6f),
            exit = fadeOut(tween(Motion.SHORT)) + scaleOut(tween(Motion.SHORT), targetScale = 0.6f),
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(20.dp).clip(CircleShape).background(VideoColors.TextSecondary.copy(alpha = 0.24f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(QMusicIcons.Close, clearLabel, tint = VideoColors.Text, modifier = Modifier.size(11.dp))
                }
            }
        }
        if (onVoice != null && query.isEmpty()) {
            Box(
                modifier = Modifier.size(36.dp).pressScale(0.9f).clip(CircleShape).clickable(onClick = onVoice),
                contentAlignment = Alignment.Center,
            ) {
                Icon(QMusicIcons.Mic, voiceLabel, tint = VideoColors.TextSecondary, modifier = Modifier.size(17.dp))
            }
        }
        // No search or reload button: typing searches by itself, Enter searches at once, the ✕ clears.
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun CinemaEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    primaryLabel: String? = null,
    primaryIcon: ImageVector? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(96.dp).clip(CircleShape).border(0.5.dp, BorderSubtle, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(VideoColors.Surface)
                    .border(0.5.dp, BorderHover, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = VideoColors.Text, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(title, color = VideoColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        Text(
            body,
            color = VideoColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp),
        )
        if ((primaryLabel != null && onPrimary != null) || (secondaryLabel != null && onSecondary != null)) {
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (primaryLabel != null && onPrimary != null) {
                    Row(
                        modifier = Modifier
                            .pressScale(0.95f)
                            .clip(RoundedCornerShape(50))
                            .background(Ink)
                            .clickable(onClick = onPrimary)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        primaryIcon?.let { Icon(it, null, tint = InkInverse, modifier = Modifier.size(14.dp)) }
                        Text(primaryLabel, color = InkInverse, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (secondaryLabel != null && onSecondary != null) {
                    Text(
                        secondaryLabel,
                        color = VideoColors.Text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .pressScale(0.95f)
                            .clip(RoundedCornerShape(50))
                            .border(0.5.dp, BorderHover, RoundedCornerShape(50))
                            .clickable(onClick = onSecondary)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

/** A soft monochrome sweep for loading placeholders (no colour: a faint ink sheen over the surface). */
@Composable
private fun Modifier.cinemaShimmer(): Modifier {
    val transition = rememberInfiniteTransition(label = "cinemaShimmer")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "cinemaShimmerProgress",
    )
    val base = VideoColors.Surface
    val sheen = Ink.copy(alpha = 0.07f)
    return this.drawBehind {
        drawRect(base)
        val w = size.width.coerceAtLeast(1f)
        val start = -w + progress.value * (w * 2.5f)
        drawRect(
            Brush.linearGradient(
                colors = listOf(Color.Transparent, sheen, Color.Transparent),
                start = Offset(start, 0f),
                end = Offset(start + w * 0.8f, size.height),
            ),
        )
    }
}

/** Poster image that fades in over a shimmer once it arrives, and falls back to a film glyph. */
@Composable
private fun FadeInPoster(url: String?, contentDescription: String?, iconSize: Dp = 34.dp) {
    var loaded by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(url == null) }
    val alpha by animateFloatAsState(if (loaded) 1f else 0f, tween(Motion.LONG, easing = Motion.EmphasizedDecelerate), label = "posterFade")
    Box(Modifier.fillMaxSize()) {
        if (!loaded && !failed) Box(Modifier.fillMaxSize().cinemaShimmer())
        if (failed) {
            Icon(
                VideoIcons.Film,
                contentDescription = null,
                tint = VideoColors.TextSecondary.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.Center).size(iconSize),
            )
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { failed = true },
                modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
            )
        }
    }
}

// ------------------------------------------------------------------ hero, tiles, skeleton

/**
 * Large rotating showcase with the poster, film information and quick actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CinemaFeaturedBanner(
    cards: List<MovieCard>,
    english: Boolean,
    tablet: Boolean,
    screenWidth: Dp,
    showHeader: Boolean,
    onSearch: () -> Unit,
    rotationEnabled: Boolean,
    watchLabel: String,
    isInList: (MovieCard) -> Boolean,
    onToggleList: (MovieCard) -> Unit,
    onOpenDetails: (MovieCard) -> Unit,
    onWatch: (MovieCard) -> Unit,
    onFocus: (MovieCard) -> Unit = {},
) {
    fun tr(en: String, tr: String) = if (english) en else tr
    val state = rememberLazyListState()
    val current by remember { derivedStateOf { (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > 0) 1 else 0).coerceIn(0, cards.lastIndex) } }
    LaunchedEffect(cards, current) { cards.getOrNull(current)?.let(onFocus) }
    LaunchedEffect(cards, current, rotationEnabled) {
        if (cards.size < 2 || !rotationEnabled || coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { state.isScrollInProgress }.collectLatest { scrolling ->
            if (!scrolling) {
                delay(HERO_ROTATE_MS)
                state.animateScrollToItem((current + 1) % cards.size)
            }
        }
    }
    Column(modifier = Modifier.revealOnce("hero"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(
            state = state,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            flingBehavior = rememberSnapFlingBehavior(state),
            // A required-width child is already centered in the padded list; do not shift it a second time.
            modifier = Modifier.requiredWidth(screenWidth),
        ) {
            itemsIndexed(cards, key = { _, c -> "feat-${c.pageUrl}" }) { _, c ->
                var cover by remember(c.pageUrl) { mutableStateOf<String?>(null) }
                LaunchedEffect(c.pageUrl) { cover = fetchMovieHeroArtwork(c) }
                Box(
                    modifier = Modifier.fillParentMaxWidth().aspectRatio(if (tablet) 1.5f else 0.90f)
                        .background(Color.Black).clickable { onOpenDetails(c) },
                ) {
                    // Fill the showcase from the top edge; landscape backdrops crop at the sides rather than letterbox.
                    Crossfade(targetState = cover ?: c.poster, animationSpec = tween(Motion.MEDIUM), label = "showcase-art") { art ->
                        AsyncImage(model = art, contentDescription = c.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.58f),
                        0.22f to Color.Transparent,
                        0.44f to Color.Transparent,
                        0.72f to Color.Black.copy(alpha = 0.72f),
                        1f to Color.Black,
                    )))
                    if (showHeader) {
                        Row(
                            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = if (tablet) 24.dp else 16.dp, vertical = 6.dp).height(44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                com.qmusic.ui.theme.NuveloWordmark(letterHeight = if (tablet) 20.dp else 18.dp, color = Color.White)
                            }
                            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onSearch), contentAlignment = Alignment.Center) {
                                Icon(QMusicIcons.Search, tr("Search", "Ara"), tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = if (tablet) 28.dp else 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(MovieHtmlParser.cleanMovieTitle(c.title) ?: c.title, color = Color.White,
                            fontSize = if (tablet) 34.sp else 29.sp, fontWeight = FontWeight.Bold,
                            lineHeight = if (tablet) 38.sp else 33.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val meta = listOfNotNull(c.year, c.subtitle?.takeIf { it.isNotBlank() }, c.rating?.let { "IMDb $it" }).joinToString("  ·  ")
                        if (meta.isNotEmpty()) Text(meta, color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                modifier = Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50)).background(Color.White).clickable { onWatch(c) },
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(QMusicIcons.Play, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(watchLabel, color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            val inList = isInList(c)
                            Row(
                                modifier = Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50))
                                    .border(1.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.26f)).clickable { onToggleList(c) },
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(if (inList) QMusicIcons.Check else QMusicIcons.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (inList) tr("In my list", "Listemde") else tr("My list", "Listem"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A small action under the showcase: an icon over its name. */
@Composable
private fun HeroAction(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .pressScale(0.92f)
            .clip(QMusicShapes.small)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        icon()
        Text(label, color = VideoColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TopIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(40.dp).pressScale(0.9f).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = VideoColors.Text, modifier = Modifier.size(22.dp))
    }
}

/** A genre links to its real source page; artwork is optional when the catalog has none yet. */
@Composable
private fun SearchGenreTile(label: String, poster: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(76.dp).clip(QMusicShapes.medium).background(VideoColors.Surface)
            .border(0.5.dp, BorderSubtle, QMusicShapes.medium).clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (poster != null) {
            AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.88f), Color.Black.copy(alpha = 0.28f)))))
        }
        Text(label, modifier = Modifier.padding(horizontal = 14.dp), color = if (poster != null) Color.White else VideoColors.Text,
            fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DiscoveryCollection(title: String, subtitle: String, poster: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(132.dp).clip(QMusicShapes.medium).background(VideoColors.Surface)
            .clickable(onClick = onClick),
    ) {
        if (poster != null) AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.9f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ShelfTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = VideoColors.Text, fontSize = 18.sp,
        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** One home row: a caption (with "See all" for a genre) and posters that slide sideways. */
@Composable
private fun CinemaRow(
    caption: String,
    cards: List<MovieCard>,
    tablet: Boolean,
    watchTogetherLabel: String,
    seeAllLabel: String?,
    onSeeAll: (() -> Unit)?,
    onOpen: (MovieCard) -> Unit,
    onWatchTogether: (MovieCard) -> Unit,
    progressOf: (MovieCard) -> Float = { 0f },
    inListOf: (MovieCard) -> Boolean = { false },
    ranked: Boolean = false,
) {
    Column(modifier = Modifier.revealOnce("row-$caption"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            ShelfTitle(caption, modifier = Modifier.weight(1f))
            if (seeAllLabel != null && onSeeAll != null) {
                Text(
                    seeAllLabel,
                    color = VideoColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onSeeAll)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(cards, key = { _, card -> card.pageUrl }) { index, card ->
                Box {
                    MoviePosterTile(
                        card = card,
                        watchTogetherLabel = watchTogetherLabel,
                        onOpenDetails = { onOpen(card) },
                        onWatchTogether = { onWatchTogether(card) },
                        progress = progressOf(card),
                        inList = inListOf(card),
                        modifier = Modifier.width(if (tablet) 150.dp else 118.dp),
                    )
                    if (ranked) {
                        Text(
                            "${index + 1}",
                            modifier = Modifier.align(Alignment.BottomStart).padding(start = 4.dp, bottom = 22.dp),
                            color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Black,
                            style = TextStyle(shadow = androidx.compose.ui.graphics.Shadow(color = Color.Black, blurRadius = 8f)),
                        )
                    }
                }
            }
        }
    }
}

/** One line under the search box: a film (opens its page) or a past search (searches it again). */
private data class MovieSuggestion(val text: String, val card: MovieCard?, val rank: Int)

/** Lowercase without Turkish marks, so "yuzuk" finds "Yüzük" and "ISIK" finds "ışık". */
internal fun foldTurkish(s: String): String = buildString(s.length) {
    s.forEach { c ->
        append(
            when (c) {
                'ı', 'İ', 'I', 'î', 'Î' -> 'i'
                'ş', 'Ş' -> 's'
                'ğ', 'Ğ' -> 'g'
                'ü', 'Ü', 'û', 'Û' -> 'u'
                'ö', 'Ö' -> 'o'
                'ç', 'Ç' -> 'c'
                'â', 'Â' -> 'a'
                else -> c.lowercaseChar()
            },
        )
    }
}

internal fun matchesQuery(title: String, query: String): Boolean = foldTurkish(title).contains(foldTurkish(query.trim()))

/** 0: the title starts with it, 1: a word starts with it, 2: it is somewhere inside; null: no match. */
private fun matchRank(text: String, query: String): Int? {
    val t = foldTurkish(text)
    val q = foldTurkish(query.trim())
    // The exact name first ("Yeraltı" before "Yeraltı Canavarı 5"), then names that start with the words, and so on.
    val name = foldTurkish(MovieHtmlParser.cleanMovieTitle(text) ?: text).trim()
    return when {
        q.isEmpty() -> null
        name == q -> 0
        t.startsWith(q) -> 1
        t.split(' ', '-', ':', '.', ',').any { it.startsWith(q) } -> 2
        q in t -> 3
        else -> null
    }
}

/** Dizi (true) or film (false) from the page's address, when the site says so in it; null when it cannot be told. */
private fun movieKind(card: MovieCard): Boolean? {
    val u = card.pageUrl.lowercase()
    return when {
        "/dizi" in u || "-dizi" in u || "/series" in u || "/tv/" in u || "sezon" in u || "bolum" in u -> true
        "/film" in u || "/movie" in u -> false
        else -> null
    }
}

/** A past search: tap searches it again, the × (or a long press) forgets it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentSearchChip(text: String, removeLabel: String, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(VideoColors.Chip)
            .border(0.5.dp, BorderSubtle, RoundedCornerShape(50))
            .combinedClickable(onClick = onClick, onLongClick = onRemove)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = VideoColors.Text, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(vertical = 8.dp))
        Box(
            modifier = Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(QMusicIcons.Close, removeLabel, tint = VideoColors.TextSecondary, modifier = Modifier.size(11.dp))
        }
    }
}

/** How the "all titles" grid is ordered. */
internal enum class MovieSort(val tr: String, val en: String) {
    SITE("Önerilen", "Suggested"),
    RATING("Puan", "Rating"),
    YEAR("En yeni", "Newest"),
    TITLE("A-Z", "A-Z"),
}

private fun sortedMovies(cards: List<MovieCard>, sort: MovieSort): List<MovieCard> = when (sort) {
    MovieSort.SITE -> cards
    MovieSort.RATING -> cards.sortedByDescending { it.rating?.replace(',', '.')?.toFloatOrNull() ?: -1f }
    MovieSort.YEAR -> cards.sortedByDescending { it.year?.toIntOrNull() ?: 0 }
    MovieSort.TITLE -> cards.sortedBy { it.title.lowercase() }
}

/** What a film's page says under its title, and a shared film's line: never the site it comes from. */
internal const val FILM_LABEL = "Film"

private const val SIMILAR_COUNT = 12
private const val PRE_RESOLVE_COUNT = 2
private const val PRE_RESOLVE_DELAY_MS = 1_500L
/** A source that has not answered a search by then is left out of it (the others are already shown). */
private const val SEARCH_SOURCE_TIMEOUT_MS = 8_000L
/** How long typing has to pause before the words are searched. */
private const val SEARCH_TYPING_PAUSE_MS = 600L
private const val SUGGESTION_COUNT = 6
private const val HERO_COUNT = 8
private const val HERO_ROTATE_MS = 7_000L
private const val ROW_SIZE = 20
private const val GENRE_ROWS = 4

/** A horizontal row of films kept on the device (recently watched, my list), each with how far it was watched. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedMovieRow(
    caption: String,
    action: String?,
    onAction: () -> Unit,
    movies: List<SavedMovie>,
    english: Boolean = false,
    continueStyle: Boolean = false,
    tablet: Boolean = false,
    onPlay: ((SavedMovie) -> Unit)? = null,
    onOpen: (SavedMovie) -> Unit,
    removeLabel: String,
    onRemove: (SavedMovie) -> Unit,
) {
    Column(modifier = Modifier.revealOnce("saved-$caption"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            ShelfTitle(caption, modifier = Modifier.weight(1f))
            if (action != null) {
                Text(
                    action,
                    color = VideoColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(movies, key = { it.pageUrl }) { movie ->
                val shape = QMusicShapes.medium
                var menu by remember { mutableStateOf(false) }
                // Tap opens it; a long press offers to take it out of the row.
                Box {
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    modifier = Modifier.background(VideoColors.Surface),
                ) {
                    DropdownMenuItem(
                        text = { Text(removeLabel, color = VideoColors.Text, fontSize = 14.sp) },
                        leadingIcon = { Icon(QMusicIcons.Close, null, tint = VideoColors.TextSecondary, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menu = false
                            onRemove(movie)
                        },
                    )
                }
                Column(
                    modifier = Modifier
                        .width(if (continueStyle) { if (tablet) 150.dp else 118.dp } else if (movie.progress > 0f) 140.dp else 110.dp)
                        .pressScale(0.97f)
                        .clip(shape)
                        .combinedClickable(onClick = { if (continueStyle && onPlay != null) onPlay(movie) else onOpen(movie) }, onLongClick = { menu = true }),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(shape)
                            .background(VideoColors.Surface)
                            .border(0.5.dp, BorderSubtle, shape),
                    ) {
                        FadeInPoster(url = movie.poster, contentDescription = movie.title, iconSize = 26.dp)
                        if (movie.progress > 0f) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(Color.White.copy(alpha = 0.22f)),
                            ) {
                                Box(Modifier.fillMaxWidth(movie.progress).height(3.dp).background(Color.White))
                            }
                        }
                    }
                    if (!continueStyle) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            MovieHtmlParser.cleanMovieTitle(movie.title) ?: movie.title,
                            color = VideoColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                        if (movie.progress > 0f) {
                            val minutes = ((movie.durationMs - movie.positionMs).coerceAtLeast(0L) + 59_999L) / 60_000L
                            Text(if (english) "$minutes min left" else "$minutes dk kaldı", color = VideoColors.TextSecondary,
                                fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp, top = 3.dp))
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun MoviePosterTile(
    card: MovieCard,
    watchTogetherLabel: String,
    onOpenDetails: () -> Unit,
    onWatchTogether: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    inList: Boolean = false,
) {
    val shape = QMusicShapes.medium
    Column(
        modifier = modifier
            .pressScale(0.97f)
            .clip(shape)
            .clickable(onClick = onOpenDetails),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(VideoColors.Surface)
                .border(0.5.dp, BorderSubtle, shape),
        ) {
            FadeInPoster(url = card.poster, contentDescription = card.title)
            // Top-left IMDb rating
            card.rating?.let { rating ->
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(QMusicIcons.Star, null, tint = Color.White, modifier = Modifier.size(10.dp))
                    Text(rating, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            // The poster stays clean: no watch-together button or dubbing badge on it (both are on the film's page).
            // Bottom-right: in my list
            if (inList) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(QMusicIcons.Check, null, tint = Color.Black, modifier = Modifier.size(12.dp))
                }
            }
            // Along the bottom: how far it was watched
            if (progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Box(Modifier.fillMaxWidth(progress).height(3.dp).background(Color.White))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = MovieHtmlParser.cleanMovieTitle(card.title) ?: card.title,
            color = VideoColors.Text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        val meta = card.year.orEmpty()
        Text(
            text = meta.ifEmpty { " " },
            color = VideoColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CinemaSkeleton(cols: Int, tablet: Boolean, withHero: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (withHero) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (tablet) 300.dp else 236.dp)
                    .clip(QMusicShapes.large)
                    .border(0.5.dp, BorderSubtle, QMusicShapes.large)
                    .cinemaShimmer(),
            )
        }
        repeat(2) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(cols) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(QMusicShapes.medium)
                                .border(0.5.dp, BorderSubtle, QMusicShapes.medium)
                                .cinemaShimmer(),
                        )
                        Box(Modifier.fillMaxWidth(0.85f).height(11.dp).clip(RoundedCornerShape(4.dp)).cinemaShimmer())
                        Box(Modifier.fillMaxWidth(0.5f).height(9.dp).clip(RoundedCornerShape(4.dp)).cinemaShimmer())
                    }
                }
            }
        }
    }
}
