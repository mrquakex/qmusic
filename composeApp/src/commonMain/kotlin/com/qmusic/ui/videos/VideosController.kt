package com.qmusic.ui.videos

import com.qmusic.engine.auth.YouTubeAuth
import com.qmusic.engine.video.VideoAudioTrack
import com.qmusic.engine.video.VideoChannelPage
import com.qmusic.engine.video.VideoCaption
import com.qmusic.engine.video.VideoChip
import com.qmusic.engine.video.VideoPlaylist
import com.qmusic.engine.video.VideoComment
import com.qmusic.engine.video.VideoDetails
import com.qmusic.engine.video.VideoEntry
import com.qmusic.engine.video.VideoFeed
import com.qmusic.engine.video.VideoItem
import com.qmusic.engine.video.VideoLiveChatMessage
import com.qmusic.engine.video.VideoQuality
import com.qmusic.engine.video.VideoSearchFilter
import com.qmusic.engine.video.VideoService
import com.qmusic.engine.video.VideoSignInRequired
import com.qmusic.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** What a list of the Videos section shows right now. */
data class FeedState(
    val entries: List<VideoEntry> = emptyList(),
    val chips: List<VideoChip> = emptyList(),
    val continuation: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** True once a load has finished (with videos, nothing, or an error). */
    val loaded: Boolean = false,
    val error: Boolean = false,
    val signInNeeded: Boolean = false,
)

/** One list: loads its first page, then more of it, and for the home page switches between its filter chips. */
class FeedLoader(
    private val scope: CoroutineScope,
    private val service: VideoService,
    /** Where the next parts of this list are asked for: "browse", or "search" for search results. */
    private val endpoint: String = "browse",
    private val first: suspend () -> Result<VideoFeed>,
) {
    private val _state = MutableStateFlow(FeedState())
    val state: StateFlow<FeedState> = _state.asStateFlow()
    private var job: Job? = null

    /** Loads the first page unless there is one already (or [force]). */
    fun load(force: Boolean = false) {
        val s = _state.value
        if (!force && (s.loading || (s.loaded && !s.error))) return
        run(chip = null)
    }

    fun reset() {
        job?.cancel()
        _state.value = FeedState()
    }

    fun selectChip(chip: VideoChip) {
        if (chip.selected) return
        _state.update { s -> s.copy(chips = s.chips.map { it.copy(selected = it.token == chip.token) }) }
        // The chip of the list as it came first ("All") has no token of its own: the first list again.
        run(chip.takeIf { it.token.isNotEmpty() })
    }

    private fun run(chip: VideoChip?) {
        job?.cancel()
        _state.update { it.copy(loading = true, error = false, signInNeeded = false, entries = if (chip != null) emptyList() else it.entries) }
        val keptChips = _state.value.chips
        job = scope.launch {
            val result = if (chip != null) service.more(chip.token, chip.endpoint) else first()
            result.fold(
                onSuccess = { feed ->
                    if (chip == null || _state.value.entries.isEmpty()) VideoWarm.list(feed.entries)
                    _state.value = FeedState(
                        entries = feed.entries,
                        // A filter's own answer carries no chips: keep the row that was there.
                        chips = feed.chips.ifEmpty { keptChips },
                        continuation = feed.continuation,
                        loaded = true,
                        signInNeeded = feed.isEmpty && !service.isSignedIn,
                    )
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _state.update { it.copy(loading = false, loaded = true, error = true, signInNeeded = e is VideoSignInRequired || e.isSignIn()) }
                },
            )
        }
    }

    fun loadMore() {
        val s = _state.value
        val token = s.continuation ?: return
        if (s.loading || s.loadingMore) return
        _state.update { it.copy(loadingMore = true) }
        scope.launch {
            service.more(token, endpoint).fold(
                onSuccess = { feed ->
                    _state.update { cur ->
                        val seen = cur.entries.flatMap { it.ids() }.toHashSet()
                        val fresh = feed.entries.filter { e -> e.ids().let { ids -> ids.isEmpty() || ids.any { it !in seen } } }
                        cur.copy(
                            entries = cur.entries + fresh,
                            // No new videos but a token: stop, or the list would ask forever.
                            continuation = if (fresh.isEmpty()) null else feed.continuation,
                            loadingMore = false,
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _state.update { it.copy(loadingMore = false) }
                },
            )
        }
    }
}

internal fun VideoEntry.ids(): List<String> = when (this) {
    is VideoEntry.Video -> listOf(item.id)
    is VideoEntry.Channel -> listOf(item.id)
    is VideoEntry.Playlist -> listOf(item.id)
    is VideoEntry.Shorts -> items.map { it.id }
}

private fun Throwable.isSignIn() = message?.contains("Sign in", ignoreCase = true) == true

sealed interface VideoRoute {
    data class Search(val query: String) : VideoRoute
    data class Watch(val video: VideoItem) : VideoRoute
    data class Channel(val id: String, val name: String?) : VideoRoute
    data class Playlist(val id: String, val title: String) : VideoRoute
    data object Shorts : VideoRoute
}

enum class VideoTab { HOME, SHORTS, MOVIES, SUBSCRIPTIONS, LIBRARY }

enum class LibrarySection { HISTORY, LIKED, WATCH_LATER, PLAYLISTS }

/** Optional series/catalog metadata passed into [VideosController.openExternalUrl] so the watch screen opens ready. */
data class MovieWatchContext(
    val seriesUrl: String? = null,
    val seriesTitle: String? = null,
    val tvshowId: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val seasons: List<Int> = emptyList(),
    val selectedSeason: Int? = null,
    val episodesBySeason: Map<Int, List<MovieEpisode>> = emptyMap(),
    val activeEpisodeUrl: String? = null,
    val relatedMovies: List<MovieCard> = emptyList(),
)

/** The page of one video: what it is, how it plays, the account's actions on it, its comments. */
data class WatchState(
    val video: VideoItem,
    val details: VideoDetails? = null,
    val detailsError: Boolean = false,
    val qualities: List<VideoQuality> = emptyList(),
    val quality: VideoQuality? = null,
    val streamLoading: Boolean = true,
    val streamError: Boolean = false,
    /** With [streamError]: the film's site (and every other source) had only a short stand-in clip, no real video. */
    val streamUnavailable: Boolean = false,
    /** A film not out yet: its page has only a YouTube trailer (its id); the player offers to play it. */
    val movieTrailerId: String? = null,
    /** The trailer is what plays now (a short clip then is no stand-in for a missing film). */
    val movieTrailerPlaying: Boolean = false,
    val related: List<VideoEntry> = emptyList(),
    val relatedContinuation: String? = null,
    val liked: Boolean = false,
    val saved: Boolean = false,
    val subscribed: Boolean = false,
    val comments: List<VideoComment> = emptyList(),
    val commentsTotal: String? = null,
    val commentsContinuation: String? = null,
    val commentsLoading: Boolean = false,
    val commentsLoaded: Boolean = false,
    val signInPrompt: Boolean = false,
    val captions: List<VideoCaption> = emptyList(),
    val caption: VideoCaption? = null,
    /** The list this video was opened from (a playlist, the history...), and where in it it is. */
    val queue: List<VideoItem> = emptyList(),
    val queueIndex: Int = 0,
    val createToken: String? = null,
    val posting: Boolean = false,
    val replies: Map<String, List<VideoComment>> = emptyMap(),
    val repliesNext: Map<String, String?> = emptyMap(),
    val repliesLoading: Set<String> = emptySet(),
    val audioTracks: List<VideoAudioTrack> = emptyList(),
    val audioTrack: VideoAudioTrack? = null,
    val liveChatOpen: Boolean = false,
    val liveChatMessages: List<VideoLiveChatMessage> = emptyList(),
    val liveChatLoading: Boolean = false,
    val dislikeStats: VideoDislikeStats? = null,
    val movieSeriesUrl: String? = null,
    val movieSeriesTitle: String? = null,
    val movieTvshowId: String? = null,
    val movieYear: String? = null,
    val movieRating: String? = null,
    val movieSeasons: List<Int> = emptyList(),
    val movieSelectedSeason: Int? = null,
    val movieEpisodesBySeason: Map<Int, List<MovieEpisode>> = emptyMap(),
    val movieSeasonLoading: Int? = null,
    val movieActiveEpisodeUrl: String? = null,
    val movieHeaders: Map<String, String> = emptyMap(),
    val relatedMovies: List<MovieCard> = emptyList(),
)

/** The "save to" sheet: the account's playlists, with the ones this video is already in ticked. */
data class SaveSheetState(
    val videoId: String,
    val playlists: List<VideoPlaylist> = emptyList(),
    val loading: Boolean = true,
    val saved: Set<String> = emptySet(),
)

/** The comments of a Short, in the sheet over it (with pagination, replies, and posting). */
data class ShortCommentsState(
    val video: VideoItem,
    val total: String? = null,
    val comments: List<VideoComment> = emptyList(),
    val continuation: String? = null,
    val createToken: String? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val posting: Boolean = false,
    val replies: Map<String, List<VideoComment>> = emptyMap(),
    val repliesNext: Map<String, String?> = emptyMap(),
    val repliesLoading: Set<String> = emptySet(),
)

/** The upright clips being swiped through, and the one on screen. */
data class ShortsState(val items: List<VideoItem> = emptyList(), val index: Int = 0, val loading: Boolean = false)

data class ChannelState(
    val id: String,
    val page: VideoChannelPage? = null,
    val tabParams: String? = null,
    val feed: FeedState = FeedState(loading = true),
    val error: Boolean = false,
    val subscribed: Boolean = false,
    val searchQuery: String = "",
    val searchActive: Boolean = false,
)

/**
 * The state of the Videos section (YouTube itself, not YouTube Music): its pages, its account and its lists. The
 * section has its own stack of pages on top of its three tabs, and its own sign-in: the music account's session is
 * used when that account is YouTube, and signing in here keeps a session of the section alone.
 */
class VideosController(
    val service: VideoService,
    private val scope: CoroutineScope,
    private val settings: AppSettings,
    /** The YouTube Music session, when YouTube is the music account. */
    private val musicSession: () -> YouTubeAuth?,
    /** Whether the connection is Wi-Fi (or another unmetered one): the quality to start at depends on it. */
    private val isUnmetered: () -> Boolean = { true },
) {
    private val cookies = settings.string(KEY_COOKIES, "")

    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    private val _tab = MutableStateFlow(VideoTab.HOME)
    val tab: StateFlow<VideoTab> = _tab.asStateFlow()

    private val _routes = MutableStateFlow<List<VideoRoute>>(emptyList())
    val routes: StateFlow<List<VideoRoute>> = _routes.asStateFlow()

    /** Without an account YouTube's own home is empty: a search of what people watch fills it instead. */
    var fallbackQuery: String = "popüler videolar"

    /**
     * The home page. Every load (a pull down, a tap on the tab) puts what was not shown before first; without an account
     * (YouTube's own home is then empty) it is made of a few searches picked at random, so it is different each time.
     */
    val home = FeedLoader(scope, service) {
        coroutineScope {
            // A row of Shorts is asked for alongside, for a home page that comes without one.
            val shorts = async { discoverFeed(listOf(SHORTS_QUERY) + SHORTS_TOPICS, 2, VideoSearchFilter.SHORTS).getOrNull()?.shortItems().orEmpty() }
            homeFeed().map { feed -> feed.copy(entries = withShortsRow(feed.entries, shorts.await())) }
        }
    }

    /**
     * YouTube's home has a row of Shorts a few videos down: the page keeps the one it came with there, and gets one
     * (the clips not shown lately first) when it came without.
     */
    private fun withShortsRow(entries: List<VideoEntry>, extra: List<VideoItem>): List<VideoEntry> {
        val rows = entries.filterIsInstance<VideoEntry.Shorts>()
        val rest = entries.filter { it !is VideoEntry.Shorts }
        val row = rows.firstOrNull() ?: extra.takeIf { it.size >= 3 }?.let { list ->
            val (fresh, old) = list.distinctBy { it.id }.partition { it.id !in seen }
            VideoEntry.Shorts((fresh + old).take(SHORTS_ROW))
        } ?: return entries
        val at = SHORTS_ROW_AT.coerceAtMost(rest.size)
        return rest.take(at) + row + rest.drop(at) + rows.drop(1)
    }

    private suspend fun homeFeed(): Result<VideoFeed> {
        val r = service.home()
        val feed = r.getOrNull()
        return when {
            feed != null && !feed.isEmpty -> {
                var entries = freshFirst(feed.entries)
                // The account's home barely changed: a few searches fill the top with something new.
                if (entries.count { e -> e.ids().any { it !in seen } } < FRESH_MIN) {
                    discoverFeed(DISCOVER_TOPICS, 2).getOrNull()?.let { extra ->
                        val known = entries.flatMap { it.ids() }.toHashSet()
                        entries = freshFirst(extra.entries.filter { e -> e.ids().none { it in known } } + entries)
                    }
                }
                markSeen(entries)
                Result.success(feed.copy(entries = entries))
            }
            !service.isSignedIn || feed != null ->
                discoverFeed(listOf(fallbackQuery) + DISCOVER_TOPICS, 3).onSuccess { markSeen(it.entries) }
            else -> r
        }
    }

    /** Videos shown lately (kept across launches): a reload puts the others first. */
    private val seenSetting = settings.string(KEY_SEEN, "")
    private val seen = LinkedHashSet(seenSetting.value.split(',').filter { it.isNotBlank() })

    private fun markSeen(entries: List<VideoEntry>) = markSeenIds(entries.flatMap { it.ids() })

    private fun markSeenIds(ids: List<String>) {
        ids.forEach {
            seen.remove(it)
            seen.add(it)
        }
        while (seen.size > SEEN_KEPT) seen.remove(seen.first())
        settings.setString(KEY_SEEN, seen.joinToString(","))
    }

    /** What was not shown lately first, in its own order; then the rest. */
    private fun freshFirst(entries: List<VideoEntry>): List<VideoEntry> {
        val (fresh, old) = entries.partition { e -> e is VideoEntry.Shorts || e.ids().let { ids -> ids.isEmpty() || ids.any { it !in seen } } }
        return fresh + old
    }

    /**
     * A few searches at once ([count] picked at random from [pool], one of them the person's own when there are any),
     * their videos mixed and the ones not shown lately first: a different page each time it is asked for.
     */
    private suspend fun discoverFeed(pool: List<String>, count: Int, filter: String = VideoSearchFilter.VIDEOS): Result<VideoFeed> =
        coroutineScope {
            val own = _searchHistory.value.take(RECENT_SEARCHES_USED).shuffled().take(1)
            val queries = (own + pool.shuffled()).distinct().take(count)
            val results = queries.map { q -> async { service.search(q, filter) } }.awaitAll()
            val feeds = results.mapNotNull { it.getOrNull() }.filter { !it.isEmpty }
            if (feeds.isEmpty()) return@coroutineScope results.firstOrNull { it.isFailure } ?: Result.success(VideoFeed())
            val mixed = ArrayList<VideoEntry>()
            val ids = HashSet<String>()
            val lists = feeds.map { it.entries }
            for (i in 0 until lists.maxOf { it.size }) {
                for (list in lists) {
                    val e = list.getOrNull(i) ?: continue
                    val eIds = e.ids()
                    if (eIds.isNotEmpty() && eIds.all { it in ids }) continue
                    ids += eIds
                    mixed += e
                }
            }
            Result.success(VideoFeed(entries = freshFirst(mixed), continuation = feeds.first().continuation))
        }
    val subscriptions = FeedLoader(scope, service) { service.subscriptions() }
    val subscribedChannels = FeedLoader(scope, service) { service.subscribedChannels() }
    private val library = LibrarySection.entries.associateWith { section ->
        FeedLoader(scope, service) {
            when (section) {
                LibrarySection.HISTORY -> service.history()
                LibrarySection.LIKED -> service.likedVideos()
                LibrarySection.WATCH_LATER -> service.watchLater()
                LibrarySection.PLAYLISTS -> service.playlists()
            }
        }
    }

    fun library(section: LibrarySection): FeedLoader = library.getValue(section)

    init {
        refreshAccount()
        VideoWarm.touch = { item -> warm(item, bytes = true, prepare = true) }
        // "2" always (as YouTube does), "1" on Wi-Fi only, "0" never.
        FeedPreview.allowed = {
            val mode = feedPreviewSetting.value
            mode != "0" && (mode == "2" || isUnmetered()) && _watch.value == null
        }
        // A light picture: 360p at most on Wi-Fi, 240p at most on mobile data (a preview is small).
        FeedPreview.resolve = { item ->
            val most = if (isUnmetered()) 360 else 240
            val list = qualitiesOf(item.id).getOrNull()?.filter { !it.isLive && it.height > 0 }.orEmpty()
            list.filter { it.height <= most }.maxByOrNull { it.height } ?: list.minByOrNull { it.height }
        }
        // The first videos of a list: their streams looked up (cheap); their first seconds only on Wi-Fi.
        VideoWarm.list = { entries ->
            entries.mapNotNull { (it as? VideoEntry.Video)?.item }.take(WARM_LIST).forEach { warm(it, bytes = isUnmetered()) }
        }
    }

    /** Looks [item]'s streams up ahead, and with [bytes] fetches the first seconds of the one it would play. */
    fun warm(item: VideoItem, bytes: Boolean, prepare: Boolean = false) {
        scope.launch {
            qualitiesOf(item.id).onSuccess { list ->
                val q = list.pickDefault(maxHeight()) ?: return@onSuccess
                // With no video open (none playing, none small in the corner) the player may take it now.
                if (prepare && _watch.value == null && resumeFor(item.id) == 0L) VideoWarm.prepare(q)
                else if (bytes) VideoWarm.bytes(q)
            }
        }
    }

    /** Called when the section opens: the first list is asked for with everything ready. */
    fun warmUp() {
        scope.launch { service.warmUp() }
    }

    // ------------------------------------------------------------------ the account

    /** Picks the session to use: the section's own when it has one, else the music account's. */
    fun refreshAccount() {
        val own = cookies.value.takeIf { it.isNotBlank() }?.let { YouTubeAuth(cookieString = it) }?.takeIf { it.isLoggedIn }
        val music = musicSession()?.takeIf { it.isLoggedIn }
        service.auth = own ?: music
        val now = service.isSignedIn
        if (now != _signedIn.value) {
            _signedIn.value = now
            resetLists()
        }
    }

    fun signedInWith(rawCookies: String) {
        settings.setString(KEY_COOKIES, rawCookies)
        service.auth = YouTubeAuth(cookieString = rawCookies)
        _signedIn.value = service.isSignedIn
        resetLists()
    }

    fun signOut() {
        settings.setString(KEY_COOKIES, "")
        // The music account's session stays: only what the section had of its own goes.
        service.auth = null
        refreshAccount()
        _signedIn.value = service.isSignedIn
        resetLists()
    }

    private fun resetLists() {
        home.reset()
        subscriptions.reset()
        subscribedChannels.reset()
        library.values.forEach { it.reset() }
    }

    // ------------------------------------------------------------------ pages

    fun selectTab(tab: VideoTab) {
        _routes.value = emptyList()
        _fullscreen.value = false
        _tab.value = tab
        if (tab == VideoTab.SHORTS) loadShortsTab()
    }

    fun push(route: VideoRoute) {
        // One video at a time: a video opened from a video's page takes its place instead of piling up under it.
        _routes.update { stack -> (if (route is VideoRoute.Watch && stack.lastOrNull() is VideoRoute.Watch) stack.dropLast(1) else stack) + route }
        when (route) {
            is VideoRoute.Search -> search(route.query)
            // The same video that is playing small just opens big again, where it was.
            is VideoRoute.Watch -> {
                val list = pendingQueue
                pendingQueue = null
                if (_watch.value?.video?.id != route.video.id) startWatching(route.video, list?.first.orEmpty(), list?.second ?: 0)
            }
            is VideoRoute.Channel -> loadChannel(route.id, null)
            is VideoRoute.Playlist -> openPlaylist(route.id)
            is VideoRoute.Shorts -> Unit
        }
    }

    /** Every page goes except an open video (moving between the Video and Film sections, or their bar's pages). */
    fun dropPages() {
        _routes.value = _routes.value.filter { it is VideoRoute.Watch }
    }

    /** Back: the topmost page goes; true when there was one. */
    fun pop(): Boolean {
        val stack = _routes.value
        if (stack.isEmpty()) return false
        val gone = stack.last()
        _routes.value = stack.dropLast(1)
        // Leaving the page of a video does not stop it: it goes on in the small player above the bottom bar.
        if (gone is VideoRoute.Watch) _fullscreen.value = false
        return true
    }

    fun open(item: VideoItem) {
        // A film is not a YouTube channel to suggest later.
        if (!isExternalVideoId(item.id)) rememberChannel(item)
        // It was playing in the list: the video goes on from there, as on YouTube.
        if (FeedPreview.playing.value == item.id) {
            val at = FeedPreview.position()
            if (at > 1_500) resume[item.id] = at
            FeedPreview.stopAll()
        }
        // Watched part of it on YouTube (the red line): it goes on from there, as YouTube would, unless this app
        // has its own place for it.
        val percent = item.watchedPercent
        val length = durationMs(item.duration)
        if (percent != null && percent in 1..94 && length != null && resume[item.id] == null) {
            resume[item.id] = length * percent / 100
        }
        push(VideoRoute.Watch(item))
    }

    /** How far the open video is being pulled down into the small player (0-1): the page under it shows meanwhile. */
    val watchDrag = MutableStateFlow(0f)

    /** Opens [item] at [startMs] (a video sent at a second); 0 is as [open]. */
    fun openAt(item: VideoItem, startMs: Long) {
        if (startMs > 0) resume[item.id] = startMs
        open(item)
    }

    // ------------------------------------------------------------------ search

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    private val _filter = MutableStateFlow<String?>(null)
    val filter: StateFlow<String?> = _filter.asStateFlow()

    private var results = newResults("")
    private val _results = MutableStateFlow<FeedLoader?>(null)
    val searchResults: StateFlow<FeedLoader?> = _results.asStateFlow()
    private var suggestJob: Job? = null

    /** Whether the search box is open on its own (before a query is sent). */
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    /**
     * Opens the search box: empty, so the recent searches show; or with [text] in it (the results page's words
     * tapped), to change them and search again.
     */
    fun openSearchBox(text: String = "") {
        _suggestions.value = emptyList()
        _searching.value = true
        if (text.isBlank()) _query.value = "" else typeQuery(text)
    }

    fun closeSearchBox() {
        _searching.value = false
        _suggestions.value = emptyList()
    }

    fun typeQuery(text: String) {
        _query.value = text
        suggestJob?.cancel()
        if (text.isBlank()) {
            _suggestions.value = emptyList()
            return
        }
        suggestJob = scope.launch {
            delay(SUGGEST_DELAY_MS)
            service.suggestions(text.trim()).onSuccess { _suggestions.value = it.take(MAX_SUGGESTIONS) }
        }
    }

    /** Sends [text] as the search: a results page opens on top of the current one. */
    fun submitSearch(text: String) {
        val q = text.trim()
        if (q.isEmpty()) return
        _query.value = q
        rememberSearch(q)
        _searching.value = false
        _suggestions.value = emptyList()
        // A search made from the results page replaces it instead of piling up.
        if (_routes.value.lastOrNull() is VideoRoute.Search) _routes.update { it.dropLast(1) }
        push(VideoRoute.Search(q))
    }

    /** Recently watched films, the person's own list, and the catalog pages and streams already loaded. */
    internal val movies = MovieLibrary(settings, scope) { ytId -> qualitiesOf(ytId).getOrDefault(emptyList()) }

    private val _movieQuery = MutableStateFlow("")
    val movieQuery: StateFlow<String> = _movieQuery.asStateFlow()

    fun submitMovieSearch(text: String) {
        val q = text.trim()
        _movieQuery.value = q
        if (q.isNotEmpty()) rememberSearch(q)
        _searching.value = false
        _suggestions.value = emptyList()
    }

    fun clearMovieSearch() {
        _movieQuery.value = ""
    }

    fun setFilter(params: String?) {
        if (_filter.value == params) return
        _filter.value = params
        (_routes.value.lastOrNull() as? VideoRoute.Search)?.let { search(it.query) }
    }

    private fun newResults(q: String) = FeedLoader(scope, service, endpoint = "search") { service.search(q, _filter.value) }

    private fun search(q: String) {
        _query.value = q
        results = newResults(q)
        _results.value = results
        results.load(force = true)
        // The search keeps the picture of its first video, shown beside it in the past searches (as on YouTube).
        val loader = results
        scope.launch {
            val done = kotlinx.coroutines.withTimeoutOrNull(20_000) { loader.state.first { it.loaded } } ?: return@launch
            done.entries.firstNotNullOfOrNull { (it as? VideoEntry.Video)?.item?.thumbnail }?.let { keepSearchPicture(q, it) }
        }
    }

    // ------------------------------------------------------------------ watching

    private val _watch = MutableStateFlow<WatchState?>(null)
    val watch: StateFlow<WatchState?> = _watch.asStateFlow()
    private var watchJob: Job? = null

    private val externalHeaders = HashMap<String, Map<String, String>>()
    private val externalContexts = HashMap<String, MovieWatchContext>()
    private var movieSeasonJob: Job? = null

    /**
     * Opens an external film/stream URL (direct .m3u8/.mpd/.mp4 or HTML page resolved via pure HTTP scraper)
     * or natively redirects YouTube URLs to the YouTube watch flow.
     */
    fun openExternalUrl(
        rawUrl: String,
        title: String? = null,
        sourceName: String? = null,
        poster: String? = null,
        headers: Map<String, String> = emptyMap(),
        context: MovieWatchContext? = null,
        replaceCurrentWatch: Boolean = false,
    ): Boolean {
        val url = rawUrl.trim()
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return false
        val ytId = extractYouTubeIdFromUrl(url)
        if (ytId != null) {
            open(VideoItem(id = ytId, title = title?.takeIf { it.isNotBlank() } ?: "YouTube", thumbnail = poster))
            return true
        }
        val id = externalVideoId(url)
        if (headers.isNotEmpty()) externalHeaders[id] = headers
        if (context != null) externalContexts[id] = context
        val fallbackTitle = title?.takeIf { it.isNotBlank() }
            ?: url.substringBefore('?').substringAfterLast('/').ifBlank { MovieHtmlParser.originOf(url).removePrefix("https://").removePrefix("http://") }
        val videoItem = VideoItem(
            id = id,
            title = fallbackTitle,
            channelName = sourceName?.takeIf { it.isNotBlank() } ?: MovieHtmlParser.originOf(url).removePrefix("https://").removePrefix("http://"),
            thumbnail = poster,
        )
        if (replaceCurrentWatch && _routes.value.lastOrNull() is VideoRoute.Watch) {
            switchTo(videoItem, emptyList(), 0)
        } else {
            open(videoItem)
        }
        return true
    }

    private fun startWatching(video: VideoItem, queue: List<VideoItem> = emptyList(), queueIndex: Int = 0) {
        watchJob?.cancel()
        movieSeasonJob?.cancel()
        liveChatJob?.cancel()
        _lastSkipped.value = null
        FeedPreview.stopAll()
        val id = video.id
        val ctx = externalContexts[id]
        val hdrs = externalHeaders[id].orEmpty()
        val initialSeason = ctx?.selectedSeason
            ?: ctx?.episodesBySeason?.keys?.minOrNull()
            ?: ctx?.seasons?.firstOrNull()
        _watch.value = WatchState(
            video = video,
            queue = queue,
            queueIndex = queueIndex,
            movieSeriesUrl = ctx?.seriesUrl,
            movieSeriesTitle = ctx?.seriesTitle,
            movieTvshowId = ctx?.tvshowId,
            movieYear = ctx?.year,
            movieRating = ctx?.rating,
            movieSeasons = ctx?.seasons.orEmpty(),
            movieSelectedSeason = initialSeason,
            movieEpisodesBySeason = ctx?.episodesBySeason.orEmpty(),
            movieActiveEpisodeUrl = ctx?.activeEpisodeUrl,
            movieHeaders = hdrs,
            relatedMovies = ctx?.relatedMovies.orEmpty(),
        )
        val extUrl = externalUrlOf(id)
        if (extUrl != null) {
            watchJob = scope.launch { loadExternalStream(id, extUrl, video) }
            return
        }
        watchJob = scope.launch {
            // The stream and the page load side by side: the picture should not wait for the comments' address.
            launch { loadStream(id) }
            launch { loadAudioTracks(id) }
            launch { loadCaptions(id) }
            launch { loadSegments(id) }
            launch { loadDislikes(id) }
            launch { loadPreview(id) }
            service.watch(id).fold(
                onSuccess = { d ->
                    _watch.update { w ->
                        if (w?.video?.id != id) w else w.copy(
                            details = d,
                            related = d.related.entries,
                            relatedContinuation = d.related.continuation,
                            subscribed = d.subscribed == true,
                        )
                    }
                    _watch.value?.takeIf { it.video.id == id }?.let(::prefetchNext)
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _watch.update { w -> if (w?.video?.id != id) w else w.copy(detailsError = true) }
                },
            )
        }
    }

    private suspend fun loadExternalStream(
        id: String,
        url: String,
        video: VideoItem,
        lookup: (suspend () -> Result<ResolvedMovieStream>)? = null,
    ) {
        val headers = externalHeaders[id].orEmpty()
        // The detail sheet has usually resolved this page already: its answer is taken instead of asking again.
        (lookup?.invoke() ?: movies.resolve(url, headers)).fold(
            onSuccess = { resolved ->
                val cleanedResolvedTitle = MovieHtmlParser.cleanMovieTitle(resolved.title)?.takeIf { it.isNotBlank() }
                val rawTitle = cleanedResolvedTitle ?: video.title
                val host = MovieHtmlParser.originOf(url).removePrefix("https://").removePrefix("http://")
                movies.refine(url, cleanedResolvedTitle ?: resolved.title, resolved.poster)
                val start = filmStart(resolved)
                val initialAudio = start.audio
                val caption = start.caption
                val streams = start.streams
                _watch.update { w ->
                    if (w?.video?.id != id) w else {
                        val mergedGrouped = LinkedHashMap<Int, List<MovieEpisode>>(w.movieEpisodesBySeason)
                        if (resolved.episodes.isNotEmpty()) {
                            resolved.episodes.groupBy { it.season }.forEach { (sn, list) ->
                                if (list.isNotEmpty()) mergedGrouped[sn] = list
                            }
                        }
                        val mergedSeasons = (w.movieSeasons + resolved.seasons + mergedGrouped.keys)
                            .distinct()
                            .sorted()
                        val hasSeries = mergedSeasons.isNotEmpty() || mergedGrouped.isNotEmpty()
                        val activeEpUrl = w.movieActiveEpisodeUrl
                            ?: resolved.activeEpisodeUrl
                            ?: url.takeIf { hasSeries }
                        val allMergedEps = mergedGrouped.values.flatten()
                        val matchedEp = activeEpUrl?.let { aUrl ->
                            allMergedEps.firstOrNull { it.pageUrl.equals(aUrl, ignoreCase = true) }
                        }
                        val baseSeriesTitle = w.movieSeriesTitle?.takeIf { it.isNotBlank() }
                            ?: cleanedResolvedTitle?.takeIf { !it.contains("sezon", ignoreCase = true) }
                        val displayTitle = when {
                            matchedEp != null && !baseSeriesTitle.isNullOrBlank() ->
                                "$baseSeriesTitle · ${matchedEp.season}. Sezon ${matchedEp.episode}. Bölüm"
                            video.title.contains("Sezon", ignoreCase = true) && video.title.contains("Bölüm", ignoreCase = true) ->
                                video.title
                            else -> rawTitle
                        }
                        val selectedSeason = matchedEp?.season
                            ?: activeEpUrl?.let { MovieHtmlParser.extractDiziyouEpisodeSeason(it, "") }
                            ?: w.movieSelectedSeason
                            ?: mergedSeasons.firstOrNull()
                        w.copy(
                            video = w.video.copy(title = displayTitle, thumbnail = w.video.thumbnail ?: resolved.poster),
                            details = VideoDetails(
                                id = id,
                                title = displayTitle,
                                channelName = video.channelName ?: host,
                                // A film without a synopsis shows nothing there, not the site's address.
                                description = resolved.synopsis.orEmpty(),
                            ),
                            qualities = streams,
                            quality = streams.pickDefault(maxHeight()),
                            audioTracks = resolved.audioTracks,
                            audioTrack = initialAudio,
                            captions = resolved.captions,
                            caption = caption,
                            streamLoading = false,
                            streamError = streams.isEmpty(),
                            streamUnavailable = streams.isEmpty() && resolved.unavailable,
                            movieTrailerId = resolved.trailerId.takeIf { streams.isEmpty() },
                            movieTrailerPlaying = false,
                            movieSeriesUrl = w.movieSeriesUrl ?: resolved.seriesUrl,
                            movieSeriesTitle = baseSeriesTitle ?: rawTitle,
                            movieTvshowId = w.movieTvshowId ?: resolved.tvshowId,
                            movieYear = w.movieYear ?: resolved.year,
                            movieRating = w.movieRating ?: resolved.rating,
                            movieSeasons = mergedSeasons,
                            movieSelectedSeason = selectedSeason,
                            movieEpisodesBySeason = mergedGrouped,
                            movieActiveEpisodeUrl = activeEpUrl,
                        )
                    }
                }
                if (streams.isNotEmpty()) prefetchNextFilm(id, headers)
            },
            onFailure = { e ->
                if (e is CancellationException) throw e
                _watch.update { w ->
                    if (w?.video?.id != id) w else w.copy(
                        details = VideoDetails(id = id, title = video.title, channelName = video.channelName, description = ""),
                        streamLoading = false,
                        streamError = true,
                        streamUnavailable = false,
                    )
                }
            },
        )
    }

    /** Switches the visible season in [WatchState] and fetches its episodes on demand when needed. */
    fun selectWatchSeason(season: Int) {
        val w = _watch.value ?: return
        _watch.update { cur ->
            if (cur?.video?.id != w.video.id) cur else cur.copy(movieSelectedSeason = season)
        }
        if (w.movieEpisodesBySeason[season]?.isNotEmpty() == true) return
        val seriesUrl = w.movieSeriesUrl ?: return
        val tvId = w.movieTvshowId ?: return
        movieSeasonJob?.cancel()
        _watch.update { cur ->
            if (cur?.video?.id != w.video.id) cur else cur.copy(movieSeasonLoading = season)
        }
        movieSeasonJob = scope.launch {
            fetchSeriesSeasonEpisodes(seriesUrl, tvId, season, w.movieHeaders).onSuccess { eps ->
                _watch.update { cur ->
                    if (cur?.video?.id != w.video.id) cur else {
                        val updated = if (eps.isNotEmpty()) cur.movieEpisodesBySeason + (season to eps) else cur.movieEpisodesBySeason
                        cur.copy(
                            movieEpisodesBySeason = updated,
                            movieSeasonLoading = if (cur.movieSeasonLoading == season) null else cur.movieSeasonLoading,
                        )
                    }
                }
            }.onFailure {
                _watch.update { cur ->
                    if (cur?.video?.id != w.video.id) cur else cur.copy(
                        movieSeasonLoading = if (cur.movieSeasonLoading == season) null else cur.movieSeasonLoading,
                    )
                }
            }
        }
    }

    /** Plays [episode] directly inside the active watch screen while preserving series seasons and episode list. */
    fun watchMovieEpisode(episode: MovieEpisode) {
        val w = _watch.value ?: return
        val baseTitle = w.movieSeriesTitle?.takeIf { it.isNotBlank() }
            ?: w.video.title.substringBefore(" · ").ifBlank { w.video.title }
        val playTitle = "$baseTitle · ${episode.season}. Sezon ${episode.episode}. Bölüm"
        val ctx = MovieWatchContext(
            seriesUrl = w.movieSeriesUrl,
            seriesTitle = baseTitle,
            tvshowId = w.movieTvshowId,
            year = w.movieYear,
            rating = w.movieRating,
            seasons = w.movieSeasons,
            selectedSeason = episode.season,
            episodesBySeason = w.movieEpisodesBySeason,
            activeEpisodeUrl = episode.pageUrl,
            relatedMovies = w.relatedMovies,
        )
        openExternalUrl(
            rawUrl = episode.pageUrl,
            title = playTitle,
            sourceName = w.details?.channelName ?: w.video.channelName,
            poster = episode.poster ?: w.video.thumbnail,
            headers = w.movieHeaders,
            context = ctx,
            replaceCurrentWatch = true,
        )
    }

    /** Opens another movie or series card suggested on the watch screen (replaces current watch item). */
    fun watchRelatedMovie(card: MovieCard) {
        val w = _watch.value ?: return
        val otherRelated = (listOfNotNull(
            w.movieSeriesUrl?.let { sUrl ->
                MovieCard(
                    title = w.movieSeriesTitle ?: w.video.title,
                    pageUrl = sUrl,
                    poster = w.video.thumbnail,
                    year = w.movieYear,
                    rating = w.movieRating,
                    sourceName = w.details?.channelName ?: w.video.channelName.orEmpty(),
                    headers = w.movieHeaders,
                )
            },
        ) + w.relatedMovies.filterNot { it.pageUrl == card.pageUrl }).distinctBy { it.pageUrl }
        movies.recordWatched(card)
        openExternalUrl(
            rawUrl = card.pageUrl,
            title = card.title,
            sourceName = card.sourceName,
            poster = card.poster,
            headers = card.headers,
            context = MovieWatchContext(
                seriesUrl = card.pageUrl,
                seriesTitle = card.title,
                year = card.year,
                rating = card.rating,
                relatedMovies = otherRelated,
            ),
            replaceCurrentWatch = true,
        )
    }

    /** Returns `(previousEpisode, nextEpisode)` for the currently playing TV series episode, or `(null, null)`. */
    /**
     * While a film or episode plays, what comes next is looked up in the background (the next episode, else the first
     * related film), so moving on starts at once instead of waiting for the site. The answer waits in the film
     * library's short-lived cache; nothing plays or downloads.
     */
    private fun prefetchNextFilm(id: String, headers: Map<String, String>) {
        scope.launch {
            delay(NEXT_FILM_PREFETCH_DELAY_MS)
            val w = _watch.value?.takeIf { it.video.id == id } ?: return@launch
            val next = adjacentMovieEpisodes(w).second?.pageUrl
            if (next != null) {
                movies.resolve(next, headers)
            } else {
                w.relatedMovies.firstOrNull()?.let { card -> movies.resolve(card.pageUrl, card.headers, hint = card) }
            }
        }
    }

    fun adjacentMovieEpisodes(w: WatchState): Pair<MovieEpisode?, MovieEpisode?> {
        val activeUrl = w.movieActiveEpisodeUrl ?: externalUrlOf(w.video.id) ?: return null to null
        val ordered = w.movieEpisodesBySeason.values
            .flatten()
            .sortedWith(compareBy<MovieEpisode> { it.season }.thenBy { it.episode })
        if (ordered.isEmpty()) return null to null
        val idx = ordered.indexOfFirst { it.pageUrl.equals(activeUrl, ignoreCase = true) }
        if (idx < 0) return null to null
        return ordered.getOrNull(idx - 1) to ordered.getOrNull(idx + 1)
    }

    /** How a resolved film starts: its sound, its subtitles, its streams (with that sound) and the quality to start at. */
    private data class FilmStart(
        val audio: VideoAudioTrack?,
        val caption: VideoCaption?,
        val streams: List<VideoQuality>,
        val quality: VideoQuality?,
    )

    /** The same choice for the warm-up on the film's page and for the real start, so the warmed-up player is reused. */
    private fun filmStart(resolved: ResolvedMovieStream): FilmStart {
        val initialAudio = resolved.defaultAudioTrackId?.let { defId ->
            resolved.audioTracks.firstOrNull { it.id == defId }
        } ?: resolved.audioTracks.firstOrNull { it.language == "tr" }
            ?: resolved.audioTracks.firstOrNull()
        val turkishCaption = resolved.captions.firstOrNull { it.language.lowercase().let { l -> l.startsWith("tr") || l == "tur" } }
        val audioLanguage = initialAudio?.let { MovieHtmlParser.normalizeHlsLanguage(it.language, it.label) }
        val caption = when {
            captionsSetting.value == "1" -> turkishCaption ?: resolved.captions.firstOrNull()
            // A film whose sound is known not to be Turkish starts with its Turkish subtitles on.
            audioLanguage != null && audioLanguage != "tr" -> turkishCaption
            else -> null
        }
        val streams = resolved.streams.map { applyAudioTrackToQuality(it, initialAudio) }
        return FilmStart(initialAudio, caption, streams, streams.pickDefault(maxHeight()))
    }

    /**
     * A film's page is open and its stream is known: when nothing is playing, the player loads it already (still and
     * silent, where it was left), so Watch starts at once. Series are left alone: Watch opens an episode, not this page.
     */
    fun warmUpFilm(pageUrl: String, resolved: ResolvedMovieStream) {
        if (_watch.value != null) return
        if (resolved.episodes.isNotEmpty() || resolved.activeEpisodeUrl != null) return
        val start = filmStart(resolved)
        val quality = start.quality ?: return
        VideoWarm.prepareFilm(quality, resumeFor(externalVideoId(pageUrl)), start.caption, start.audio?.language, start.audio?.label)
    }

    /** The ways to play recent videos: working them out takes seconds, so a video asked for twice (or ahead) is instant. */
    private class Cached(val at: kotlin.time.TimeMark, val qualities: List<VideoQuality>)

    private val qualityCache = LinkedHashMap<String, Cached>()

    private val inFlight = HashMap<String, kotlinx.coroutines.Deferred<Result<List<VideoQuality>>>>()

    /** One lookup per video at a time: asking ahead and asking for real share the same answer. */
    private suspend fun qualitiesOf(id: String): Result<List<VideoQuality>> {
        // A video on the device plays from it: no lookup, no data, and it works without a network.
        _downloads.value.firstOrNull { it.item.id == id && it.state == DownloadState.DONE }
            ?.let { return Result.success(listOf(it.quality)) }
        qualityCache[id]?.takeIf { it.at.elapsedNow() < CACHE_LIFETIME }?.let { return Result.success(it.qualities) }
        val lookup = inFlight.getOrPut(id) {
            scope.async {
                service.qualities(id).onSuccess { list ->
                    if (list.isNotEmpty()) {
                        qualityCache[id] = Cached(kotlin.time.TimeSource.Monotonic.markNow(), list)
                        while (qualityCache.size > CACHE_SIZE) qualityCache.remove(qualityCache.keys.first())
                    }
                }
            }.also { it.invokeOnCompletion { inFlight.remove(id) } }
        }
        return lookup.await()
    }

    /** While one video plays, the one after it is made ready, so "up next" and autoplay start at once. */
    private fun prefetchNext(w: WatchState) {
        val next = w.related.firstNotNullOfOrNull { (it as? VideoEntry.Video)?.item } ?: return
        scope.launch {
            delay(PREFETCH_DELAY_MS)
            qualitiesOf(next.id)
        }
    }

    private suspend fun loadStream(id: String) {
        qualitiesOf(id).fold(
            onSuccess = { list ->
                _watch.update { w ->
                    if (w?.video?.id != id) w else w.copy(
                        qualities = list,
                        quality = list.pickDefault(maxHeight()),
                        streamLoading = false,
                        streamError = list.isEmpty(),
                    )
                }
            },
            onFailure = { e ->
                if (e is CancellationException) throw e
                _watch.update { w -> if (w?.video?.id != id) w else w.copy(streamLoading = false, streamError = true) }
            },
        )
    }

    /** When a video ends: the first video of "up next" (or next series episode) plays, as on YouTube's autoplay. */
    fun playNext() {
        val w = _watch.value ?: return
        if (isExternalVideoId(w.video.id)) {
            val (_, nextEp) = adjacentMovieEpisodes(w)
            if (nextEp != null) {
                watchMovieEpisode(nextEp)
                return
            }
            val curSeason = w.movieSelectedSeason ?: w.movieSeasons.firstOrNull()
            val nextSeason = curSeason?.let { cur -> w.movieSeasons.firstOrNull { it > cur } }
            val seriesUrl = w.movieSeriesUrl
            val tvId = w.movieTvshowId
            if (nextSeason != null && seriesUrl != null && tvId != null && w.movieEpisodesBySeason[nextSeason] == null) {
                scope.launch {
                    fetchSeriesSeasonEpisodes(seriesUrl, tvId, nextSeason, w.movieHeaders).onSuccess { eps ->
                        if (eps.isNotEmpty() && _watch.value?.video?.id == w.video.id) {
                            _watch.update { cur ->
                                if (cur?.video?.id != w.video.id) cur else cur.copy(
                                    movieEpisodesBySeason = cur.movieEpisodesBySeason + (nextSeason to eps),
                                )
                            }
                            watchMovieEpisode(eps.first())
                        }
                    }
                }
                return
            }
            val nextMovie = w.relatedMovies.firstOrNull()
            if (nextMovie != null) {
                watchRelatedMovie(nextMovie)
                return
            }
        }
        val inList = w.queue.getOrNull(w.queueIndex + 1)
        val next = inList ?: w.related.firstNotNullOfOrNull { (it as? VideoEntry.Video)?.item } ?: return
        switchTo(next, if (inList != null) w.queue else emptyList(), if (inList != null) w.queueIndex + 1 else 0)
    }

    /** The video before this one in the list it was opened from (false when there is none). */
    fun playPrevious(): Boolean {
        val w = _watch.value ?: return false
        if (isExternalVideoId(w.video.id)) {
            val (prevEp, _) = adjacentMovieEpisodes(w)
            if (prevEp != null) {
                watchMovieEpisode(prevEp)
                return true
            }
        }
        val before = w.queue.getOrNull(w.queueIndex - 1) ?: return false
        switchTo(before, w.queue, w.queueIndex - 1)
        return true
    }

    private fun switchTo(video: VideoItem, queue: List<VideoItem>, index: Int) {
        if (_routes.value.lastOrNull() is VideoRoute.Watch) _routes.update { it.dropLast(1) + VideoRoute.Watch(video) }
        startWatching(video, queue, index)
    }

    private var pendingQueue: Pair<List<VideoItem>, Int>? = null

    /** Opens [items] at [index] as a list: next and previous go through it in order. */
    fun openFrom(items: List<VideoItem>, index: Int) {
        val item = items.getOrNull(index) ?: return
        pendingQueue = items to index
        push(VideoRoute.Watch(item))
    }

    /**
     * The film is not out yet and its page has only the trailer: the person asked to see that. It plays through the
     * YouTube engine; when it cannot be had the notice comes back.
     */
    fun playMovieTrailer() {
        val w = _watch.value ?: return
        val id = w.video.id
        val trailer = w.movieTrailerId ?: return
        _watch.update { it?.copy(streamLoading = true, streamError = false, streamUnavailable = false) }
        watchJob?.cancel()
        watchJob = scope.launch {
            val found = movies.trailerStreams(trailer)
            _watch.update { cur ->
                when {
                    cur?.video?.id != id -> cur
                    found.isEmpty() -> cur.copy(streamLoading = false, streamError = true, streamUnavailable = true)
                    else -> cur.copy(
                        qualities = found,
                        quality = found.pickDefault(maxHeight()),
                        streamLoading = false,
                        streamError = false,
                        streamUnavailable = false,
                        movieTrailerPlaying = true,
                    )
                }
            }
        }
    }

    fun retryStream() {
        val w = _watch.value ?: return
        val id = w.video.id
        _watch.update { it?.copy(streamLoading = true, streamError = false, streamUnavailable = false, movieTrailerPlaying = false) }
        val extUrl = externalUrlOf(id)
        // A stream kept from before may be the one that stopped working: retrying asks the site again.
        if (extUrl != null) movies.forgetStream(extUrl)
        watchJob?.cancel()
        watchJob = scope.launch {
            if (extUrl != null) loadExternalStream(id, extUrl, w.video)
            else loadStream(id)
        }
    }

    /** Stand-in clips already seen (video id and stream), so one clip sends the film elsewhere only once. */
    private val standInsSeen = HashSet<String>()

    /**
     * The film that started plays for two minutes or less: the site's stand-in clip ("this episode cannot be played
     * right now"), not the film. Another player of the page is taken if there is one, else the same film or episode
     * on another source, else the page says the film is not on this source.
     */
    fun standInPlaying() {
        val w = _watch.value ?: return
        val id = w.video.id
        val url = externalUrlOf(id) ?: return
        // A trailer the person asked for is short on purpose: it is not a stand-in for a missing film.
        if (w.movieTrailerPlaying) return
        val bad = w.quality ?: return
        if (bad.isLive || !standInsSeen.add(id + "|" + bad.videoUrl)) return
        val badHost = MovieHtmlParser.originOf(bad.videoUrl)
        val others = w.qualities.filter { MovieHtmlParser.originOf(it.videoUrl) != badHost }
        if (others.isNotEmpty()) {
            _watch.update { cur -> if (cur?.video?.id != id) cur else cur.copy(qualities = others, quality = others.pickDefault(maxHeight())) }
            return
        }
        val known = ResolvedMovieStream(
            title = w.movieSeriesTitle ?: w.video.title,
            year = w.movieYear,
            episodes = w.movieEpisodesBySeason.values.flatten(),
            activeEpisodeUrl = w.movieActiveEpisodeUrl ?: url,
        )
        watchJob?.cancel()
        _watch.update { cur ->
            if (cur?.video?.id != id) cur else cur.copy(qualities = emptyList(), quality = null, streamLoading = true, streamError = false)
        }
        watchJob = scope.launch {
            loadExternalStream(id, url, w.video) { Result.success(movies.standIn(url, known)) }
        }
    }

    private fun applyAudioTrackToQuality(quality: VideoQuality, track: VideoAudioTrack?): VideoQuality {
        if (track == null || quality.isLive) return quality
        val isHlsTrack = track.id.startsWith("hls:")
        return when {
            isHlsTrack && quality.height == 0 -> quality.copy(audioUrl = null)
            isHlsTrack -> quality.copy(audioUrl = track.url.takeIf { it.isNotBlank() })
            quality.audioUrl != null -> quality.copy(audioUrl = track.url)
            else -> quality
        }
    }

    fun selectQuality(quality: VideoQuality) {
        _watch.update { cur ->
            if (cur == null) null else cur.copy(quality = applyAudioTrackToQuality(quality, cur.audioTrack))
        }
    }

    private suspend fun loadAudioTracks(id: String) {
        service.audioTracks(id).onSuccess { tracks ->
            if (tracks.size <= 1) return@onSuccess
            _watch.update { w ->
                if (w?.video?.id != id) w else {
                    val initial = w.audioTrack ?: tracks.firstOrNull { it.isOriginal } ?: tracks.first()
                    w.copy(audioTracks = tracks, audioTrack = initial)
                }
            }
        }
    }

    fun selectAudioTrack(track: VideoAudioTrack) {
        _watch.update { w ->
            if (w == null) null else {
                val updatedList = w.qualities.map { q -> applyAudioTrackToQuality(q, track) }
                val cur = w.quality
                val isHlsTrack = track.id.startsWith("hls:")
                val updatedCur = when {
                    cur == null || cur.isLive -> cur
                    isHlsTrack -> applyAudioTrackToQuality(cur, track)
                    cur.audioUrl != null -> cur.copy(audioUrl = track.url)
                    else -> updatedList.firstOrNull { !it.isLive && it.audioUrl != null } ?: cur
                }
                w.copy(audioTrack = track, qualities = updatedList, quality = updatedCur)
            }
        }
    }

    /** Inserts [item] right after the currently playing video (or opens it if nothing is playing). */
    fun playNextInQueue(item: VideoItem, toastText: String? = null) {
        val w = _watch.value
        if (w == null) {
            open(item)
            return
        }
        val base = if (w.queue.isEmpty()) listOf(w.video) else w.queue
        val idx = w.queueIndex.coerceIn(0, base.lastIndex)
        val head = base.take(idx + 1)
        val tail = base.drop(idx + 1).filterNot { it.id == item.id }
        _watch.value = w.copy(queue = head + item + tail, queueIndex = idx)
        toastText?.let(::showToast)
    }

    /** Appends [item] to the end of the playing queue (or opens it if nothing is playing). */
    fun addToQueue(item: VideoItem, toastText: String? = null) {
        val w = _watch.value
        if (w == null) {
            open(item)
            return
        }
        val base = if (w.queue.isEmpty()) listOf(w.video) else w.queue
        val idx = w.queueIndex.coerceIn(0, base.lastIndex)
        val next = if (base.any { it.id == item.id }) base else base + item
        _watch.value = w.copy(queue = next, queueIndex = idx)
        toastText?.let(::showToast)
    }

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()
    private var toastJob: Job? = null

    fun showToast(message: String) {
        toastJob?.cancel()
        _toast.value = message
        toastJob = scope.launch {
            delay(2_200)
            _toast.value = null
        }
    }

    private var liveChatJob: Job? = null

    fun toggleLiveChat() {
        val w = _watch.value ?: return
        val nextOpen = !w.liveChatOpen
        liveChatJob?.cancel()
        _watch.update { cur ->
            if (cur?.video?.id != w.video.id) cur
            else cur.copy(liveChatOpen = nextOpen, liveChatLoading = nextOpen && cur.liveChatMessages.isEmpty())
        }
        if (!nextOpen) return
        val videoId = w.video.id
        var token = w.details?.liveChatToken ?: return
        liveChatJob = scope.launch {
            val seen = HashSet<String>()
            while (true) {
                val page = service.liveChat(token).getOrNull()
                if (_watch.value?.video?.id != videoId || _watch.value?.liveChatOpen != true) break
                if (page != null) {
                    val fresh = page.messages.filter { seen.add(it.id) }
                    _watch.update { cur ->
                        if (cur?.video?.id != videoId) cur
                        else cur.copy(
                            liveChatMessages = (cur.liveChatMessages + fresh).takeLast(150),
                            liveChatLoading = false,
                        )
                    }
                    token = page.continuation ?: break
                    delay(page.timeoutMs.coerceIn(2_500L, 12_000L))
                } else {
                    _watch.update { cur -> if (cur?.video?.id != videoId) cur else cur.copy(liveChatLoading = false) }
                    delay(5_000L)
                }
            }
        }
    }

    private fun stopWatching() {
        watchJob?.cancel()
        liveChatJob?.cancel()
        _lastSkipped.value = null
        _watch.value = null
        _fullscreen.value = false
    }

    /** Ends the video for good (the small player's close button, or leaving the section). */
    fun closeWatch() {
        _routes.update { stack -> stack.filter { it !is VideoRoute.Watch } }
        stopWatching()
    }

    private val _fullscreen = MutableStateFlow(false)
    val fullscreen: StateFlow<Boolean> = _fullscreen.asStateFlow()

    private val _fullscreenUpright = MutableStateFlow(false)

    /** Full screen without turning the phone (the page pulled down from its title); false: turned sideways. */
    val fullscreenUpright: StateFlow<Boolean> = _fullscreenUpright.asStateFlow()

    fun setFullscreen(on: Boolean, upright: Boolean = false) {
        _fullscreenUpright.value = on && upright
        _fullscreen.value = on && _watch.value != null
    }

    fun loadMoreRelated() {
        val w = _watch.value ?: return
        val token = w.relatedContinuation ?: return
        _watch.update { it?.copy(relatedContinuation = null) }
        scope.launch {
            service.more(token).onSuccess { feed ->
                _watch.update { cur ->
                    if (cur?.video?.id != w.video.id) cur else {
                        val seen = cur.related.flatMap { it.ids() }.toHashSet()
                        val fresh = feed.entries.filter { e -> e.ids().any { it !in seen } }
                        cur.copy(related = cur.related + fresh, relatedContinuation = if (fresh.isEmpty()) null else feed.continuation)
                    }
                }
            }
        }
    }

    fun loadComments() {
        val w = _watch.value ?: return
        val token = if (w.commentsLoaded) w.commentsContinuation else w.details?.commentsToken
        if (token == null || w.commentsLoading) return
        _watch.update { it?.copy(commentsLoading = true) }
        scope.launch {
            service.comments(token).fold(
                onSuccess = { page ->
                    _watch.update { cur ->
                        if (cur?.video?.id != w.video.id) cur else cur.copy(
                            comments = cur.comments + page.comments.filter { c -> cur.comments.none { it.id == c.id } },
                            commentsTotal = page.total ?: cur.commentsTotal,
                            createToken = page.createToken ?: cur.createToken,
                            commentsContinuation = page.continuation,
                            commentsLoading = false,
                            commentsLoaded = true,
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _watch.update { it?.copy(commentsLoading = false, commentsLoaded = true) }
                },
            )
        }
    }

    fun toggleLike() = accountAction(
        change = { w -> w.copy(liked = !w.liked) },
        send = { w -> service.setLike(w.video.id, !w.liked) },
    )

    fun toggleSaved() = accountAction(
        change = { w -> w.copy(saved = !w.saved) },
        send = { w -> service.setWatchLater(w.video.id, !w.saved) },
    )

    fun toggleSubscribe() {
        val w = _watch.value ?: return
        val channelId = w.details?.channelId ?: w.video.channelId ?: return
        accountAction(
            change = { cur -> cur.copy(subscribed = !cur.subscribed) },
            send = { cur -> service.setSubscribed(channelId, !cur.subscribed) },
        )
    }

    fun dismissSignInPrompt() {
        _watch.update { it?.copy(signInPrompt = false) }
    }

    /** Does what an account does on the page at once, and puts it back if YouTube refuses. */
    private fun accountAction(change: (WatchState) -> WatchState, send: suspend (WatchState) -> Result<Unit>) {
        val before = _watch.value ?: return
        if (!service.isSignedIn) {
            _watch.update { it?.copy(signInPrompt = true) }
            return
        }
        _watch.value = change(before)
        scope.launch {
            send(before).onFailure { e ->
                if (e is CancellationException) throw e
                _watch.update { cur -> if (cur?.video?.id == before.video.id) before.copy(details = cur.details) else cur }
            }
        }
    }

    // ------------------------------------------------------------------ channels

    private val _channel = MutableStateFlow<ChannelState?>(null)
    val channel: StateFlow<ChannelState?> = _channel.asStateFlow()
    private var channelJob: Job? = null
    private var channelMore: Job? = null

    private fun loadChannel(id: String, params: String?) {
        channelJob?.cancel()
        val keep = _channel.value?.takeIf { it.id == id }
        _channel.value = ChannelState(id = id, page = keep?.page, tabParams = params, subscribed = keep?.subscribed ?: false)
        channelJob = scope.launch {
            service.channel(id, params).fold(
                onSuccess = { page ->
                    _channel.value = ChannelState(
                        id = id,
                        page = page,
                        tabParams = params,
                        feed = FeedState(
                            entries = page.videos.entries,
                            chips = page.videos.chips,
                            continuation = page.videos.continuation,
                            loaded = true,
                        ),
                        subscribed = page.subscribed == true,
                    )
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _channel.update { it?.copy(error = true, feed = FeedState(loaded = true, error = true)) }
                },
            )
        }
    }

    fun openChannelTab(params: String) {
        val id = _channel.value?.id ?: return
        loadChannel(id, params)
    }

    /** Searches inside the currently opened channel. */
    fun searchChannel(query: String) {
        val c = _channel.value ?: return
        val q = query.trim()
        if (q.isEmpty()) {
            clearChannelSearch()
            return
        }
        channelJob?.cancel()
        channelMore?.cancel()
        _channel.value = c.copy(
            searchQuery = q,
            searchActive = true,
            feed = FeedState(loading = true),
        )
        channelJob = scope.launch {
            service.channelSearch(c.id, q).fold(
                onSuccess = { feed ->
                    _channel.update { cur ->
                        if (cur?.id != c.id) cur else cur.copy(
                            feed = FeedState(entries = feed.entries, continuation = feed.continuation, loaded = true),
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _channel.update { cur ->
                        if (cur?.id != c.id) cur else cur.copy(feed = FeedState(loaded = true, error = true))
                    }
                },
            )
        }
    }

    fun clearChannelSearch() {
        val c = _channel.value ?: return
        if (!c.searchActive && c.searchQuery.isEmpty()) return
        loadChannel(c.id, c.tabParams)
    }

    /** A sort chip of the channel's videos ("Latest", "Popular", "Oldest"): its list in place of the shown one. */
    fun selectChannelChip(chip: VideoChip) {
        val c = _channel.value ?: return
        if (chip.selected) return
        if (chip.token.isEmpty()) {
            loadChannel(c.id, c.tabParams)
            return
        }
        channelJob?.cancel()
        channelMore?.cancel()
        _channel.update { cur ->
            cur?.copy(feed = cur.feed.copy(entries = emptyList(), loading = true, continuation = null, chips = cur.feed.chips.map { it.copy(selected = it.token == chip.token) }))
        }
        channelJob = scope.launch {
            service.more(chip.token, chip.endpoint).fold(
                onSuccess = { feed ->
                    _channel.update { cur ->
                        if (cur?.id != c.id) cur else cur.copy(
                            feed = cur.feed.copy(entries = feed.entries, continuation = feed.continuation, loading = false, loaded = true, error = false),
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _channel.update { it?.copy(feed = it.feed.copy(loading = false, loaded = true, error = true)) }
                },
            )
        }
    }

    fun loadMoreChannel() {
        val c = _channel.value ?: return
        val token = c.feed.continuation ?: return
        if (c.feed.loadingMore || channelMore?.isActive == true) return
        _channel.update { it?.copy(feed = it.feed.copy(loadingMore = true)) }
        channelMore = scope.launch {
            service.more(token).fold(
                onSuccess = { feed ->
                    _channel.update { cur ->
                        if (cur?.id != c.id) cur else {
                            val seen = cur.feed.entries.flatMap { it.ids() }.toHashSet()
                            val fresh = feed.entries.filter { e -> e.ids().any { it !in seen } }
                            cur.copy(feed = cur.feed.copy(entries = cur.feed.entries + fresh, continuation = if (fresh.isEmpty()) null else feed.continuation, loadingMore = false))
                        }
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _channel.update { it?.copy(feed = it.feed.copy(loadingMore = false)) }
                },
            )
        }
    }

    fun toggleChannelSubscribe() {
        val c = _channel.value ?: return
        if (!service.isSignedIn) return
        val target = !c.subscribed
        _channel.value = c.copy(subscribed = target)
        scope.launch {
            service.setSubscribed(c.id, target).onFailure { e ->
                if (e is CancellationException) throw e
                _channel.update { cur -> if (cur?.id == c.id) cur.copy(subscribed = !target) else cur }
            }
        }
    }

    // ------------------------------------------------------------------ search history, refresh

    private val searches = settings.string(KEY_SEARCHES, "")
    private val _searchHistory = MutableStateFlow(searches.value.split('\n').filter { it.isNotBlank() })
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private fun saveSearches(list: List<String>) {
        _searchHistory.value = list
        settings.setString(KEY_SEARCHES, list.joinToString("\n"))
    }

    private fun rememberSearch(q: String) = saveSearches((listOf(q) + _searchHistory.value.filterNot { it.equals(q, ignoreCase = true) }).take(MAX_SEARCHES))

    fun forgetSearch(q: String) {
        saveSearches(_searchHistory.value - q)
        keepSearchPictures(_searchPictures.value - q.lowercase())
    }

    fun clearSearches() {
        saveSearches(emptyList())
        keepSearchPictures(emptyMap())
    }

    // The picture beside each past search: its first video's (kept as "query<TAB>address" lines).
    private val searchPicturesSetting = settings.string(KEY_SEARCH_PICTURES, "")
    private val _searchPictures = MutableStateFlow(
        searchPicturesSetting.value.split('\n').mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap(),
    )
    val searchPictures: StateFlow<Map<String, String>> = _searchPictures.asStateFlow()

    private fun keepSearchPictures(map: Map<String, String>) {
        _searchPictures.value = map
        settings.setString(KEY_SEARCH_PICTURES, map.entries.joinToString("\n") { "${it.key}\t${it.value}" })
    }

    private fun keepSearchPicture(q: String, url: String) {
        val kept = _searchHistory.value.map { it.lowercase() }.toSet()
        keepSearchPictures((_searchPictures.value + (q.lowercase().replace('\t', ' ') to url)).filterKeys { it in kept })
    }

    private val picturesAsked = HashSet<String>()

    /** The past searches without a picture yet (made before pictures were kept): theirs looked up once, a few at a time. */
    fun fillSearchPictures() {
        val missing = _searchHistory.value.take(MAX_SEARCH_PICTURES_FILLED)
            .filter { it.lowercase() !in _searchPictures.value && picturesAsked.add(it.lowercase()) }
        if (missing.isEmpty()) return
        scope.launch {
            missing.chunked(4).forEach { group ->
                group.map { q ->
                    async { q to service.search(q, null).getOrNull()?.entries?.firstNotNullOfOrNull { (it as? VideoEntry.Video)?.item?.thumbnail } }
                }.awaitAll().forEach { (q, url) -> if (url != null) keepSearchPicture(q, url) }
            }
        }
    }

    // "You may like": the channels of the videos watched lately, as searches to make (kept as "name<TAB>picture").
    private val watchedChannelsSetting = settings.string(KEY_WATCHED_CHANNELS, "")
    private val _watchedChannels = MutableStateFlow(
        watchedChannelsSetting.value.split('\n').mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { it[0] to it[1].ifBlank { null } } },
    )

    /** Channels watched lately that were not searched for yet, with a picture of theirs. */
    val mayLike: StateFlow<List<Pair<String, String?>>> = kotlinx.coroutines.flow.combine(_watchedChannels, _searchHistory) { channels, history ->
        val searched = history.map { it.lowercase() }.toSet()
        channels.filter { it.first.lowercase() !in searched }.take(MAY_LIKE)
    }.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyList<Pair<String, String?>>())

    private fun rememberChannel(item: VideoItem) {
        val name = item.channelName?.trim()?.replace('\t', ' ')?.takeIf { it.isNotEmpty() } ?: return
        val next = (listOf(name to item.thumbnail) + _watchedChannels.value.filterNot { it.first.equals(name, ignoreCase = true) }).take(WATCHED_CHANNELS_KEPT)
        _watchedChannels.value = next
        settings.setString(KEY_WATCHED_CHANNELS, next.joinToString("\n") { "${it.first}\t${it.second.orEmpty()}" })
    }

    private val _refresh = MutableStateFlow(0)

    /** Ticks when the tab that is open is tapped again: its list reloads and goes back to the top. */
    val refresh: StateFlow<Int> = _refresh.asStateFlow()

    fun refreshCurrent() {
        when (_tab.value) {
            VideoTab.HOME -> home.load(force = true)
            VideoTab.SUBSCRIPTIONS -> subscriptions.load(force = true)
            VideoTab.SHORTS -> reloadShorts()
            else -> Unit
        }
        _refresh.update { it + 1 }
    }

    // ------------------------------------------------------------------ shorts

    private val _shorts = MutableStateFlow(ShortsState())
    val shorts: StateFlow<ShortsState> = _shorts.asStateFlow()
    private var shortsContinuation: String? = null

    /** The token for the next Shorts of YouTube's own Shorts line (null: that line is not in use or is over). */
    private var shortsSequenceToken: String? = null
    private var shortsMore: Job? = null
    private val _liked = MutableStateFlow<Set<String>>(emptySet())

    /** The clips the person liked in this session (the page cannot tell which were liked before). */
    val likedIds: StateFlow<Set<String>> = _liked.asStateFlow()

    private fun VideoFeed.shortItems(): List<VideoItem> = entries.flatMap { e ->
        when (e) {
            is VideoEntry.Shorts -> e.items
            is VideoEntry.Video -> if (e.item.isShort) listOf(e.item) else emptyList()
            else -> emptyList()
        }
    }.distinctBy { it.id }

    /** Opens the clips full screen, starting at [index] of [items] (the row of Shorts that was tapped). */
    fun openShorts(items: List<VideoItem>, index: Int) {
        closeWatch()
        _shorts.value = ShortsState(items, index)
        _routes.update { it + VideoRoute.Shorts }
        prepareShorts(index)
    }

    /** The Shorts tab tapped again: a new set of clips. */
    private fun reloadShorts() {
        if (_shorts.value.loading) return
        _shorts.value = ShortsState()
        loadShortsTab()
    }

    /**
     * The clips of the Shorts tab: a few Shorts searches picked at random (one of them the person's own), the ones not
     * shown lately first and shuffled, so each opening brings new ones.
     */
    private fun loadShortsTab() {
        if (_shorts.value.items.isNotEmpty() || _shorts.value.loading) return
        _shorts.value = ShortsState(loading = true)
        scope.launch {
            // With an account, the Shorts YouTube put on the home page come first: they are the account's own.
            val personal = if (service.isSignedIn) service.home().getOrNull()?.shortItems().orEmpty() else emptyList()
            // As YouTube's Shorts tab: one clip, then the line YouTube itself plays after it (for the account).
            shortsSequenceToken = null
            val seed = personal.firstOrNull()
                ?: discoverFeed(listOf(SHORTS_QUERY), 1, VideoSearchFilter.SHORTS).getOrNull()?.shortItems()?.firstOrNull()
            val line = seed?.let { service.shortsSequence(it.id).getOrNull() }
            if (seed != null && line != null && line.items.isNotEmpty()) {
                shortsSequenceToken = line.continuation
                val items = (listOf(seed) + line.items).distinctBy { it.id }
                markSeenIds(items.map { it.id })
                _shorts.value = ShortsState(items)
                prepareShorts(0)
                return@launch
            }
            // YouTube did not give its line: Shorts searches, as before.
            discoverFeed(listOf(SHORTS_QUERY) + SHORTS_TOPICS, 3, VideoSearchFilter.SHORTS).fold(
                onSuccess = { feed ->
                    shortsContinuation = feed.continuation
                    val all = (personal + feed.shortItems()).distinctBy { it.id }
                    val (fresh, old) = all.partition { it.id !in seen }
                    val items = if (fresh.size >= SHORTS_FRESH_ENOUGH) fresh.shuffled() else fresh.shuffled() + old.shuffled()
                    markSeenIds(items.map { it.id })
                    _shorts.value = ShortsState(items)
                    prepareShorts(0)
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _shorts.value = ShortsState()
                },
            )
        }
    }

    fun setShortIndex(index: Int) {
        _shorts.update { it.copy(index = index) }
        prepareShorts(index)
        if (index >= _shorts.value.items.size - 3) loadMoreShorts()
    }

    /**
     * Gets the clip on screen and the next two ready: their ways to play are worked out ahead (that is what made a
     * swipe wait for seconds), and the channel that search results do not name is looked up.
     */
    private fun prepareShorts(from: Int) {
        val items = _shorts.value.items
        for (i in from..from + 2) {
            val item = items.getOrNull(i) ?: continue
            scope.launch { qualitiesOf(item.id) }
            if (item.channelAvatar == null || item.channelId == null) enrichShort(item.id)
        }
    }

    private val enriching = HashSet<String>()

    private fun enrichShort(id: String) {
        if (!enriching.add(id)) return
        scope.launch {
            service.watch(id).onSuccess { d ->
                _shorts.update { cur ->
                    cur.copy(
                        items = cur.items.map {
                            if (it.id != id) it else it.copy(
                                // YouTube's Shorts line names only the clip: the title comes from here.
                                title = it.title.ifBlank { d.title },
                                views = it.views ?: d.views,
                                channelId = d.channelId ?: it.channelId,
                                channelName = d.channelName ?: it.channelName,
                                channelAvatar = d.channelAvatar ?: it.channelAvatar,
                            )
                        },
                    )
                }
            }
        }
    }

    /**
     * More clips, so the swiping never ends (as on YouTube): the ones YouTube relates to the last, the next page of the
     * search, and when both are dry, new Shorts searches on other topics. Clips already in the list are left out.
     */
    private fun loadMoreShorts() {
        if (shortsMore?.isActive == true) return
        if (_shorts.value.items.isEmpty()) return
        var gotAny = false
        shortsMore = scope.launch {
            fun add(list: List<VideoItem>): Int {
                val before = _shorts.value.items.size
                _shorts.update { cur ->
                    val have = cur.items.mapTo(HashSet()) { it.id }
                    val (fresh, old) = list.distinctBy { it.id }.filter { it.id !in have }.partition { it.id !in seen }
                    cur.copy(items = cur.items + fresh.shuffled() + old.shuffled())
                }
                val added = _shorts.value.items.size - before
                if (added > 0) {
                    markSeenIds(_shorts.value.items.takeLast(added).map { it.id })
                    prepareShorts(_shorts.value.index)
                }
                return added
            }
            var added = 0
            // YouTube's own line first, as long as it goes on.
            shortsSequenceToken?.let { token ->
                service.shortsSequence(null, token).onSuccess { line ->
                    shortsSequenceToken = line.continuation
                    added += add(line.items)
                }.onFailure { shortsSequenceToken = null }
            }
            // Its line can come one clip at a time: started again from the last clip, it goes on.
            if (added < SHORTS_MORE_MIN) {
                _shorts.value.items.lastOrNull()?.let { last ->
                    service.shortsSequence(last.id).onSuccess { line ->
                        if (line.continuation != null) shortsSequenceToken = line.continuation
                        added += add(line.items)
                    }
                }
            }
            if (added >= SHORTS_MORE_MIN) {
                gotAny = true
                return@launch
            }
            for (attempt in 0 until SHORTS_MORE_ATTEMPTS) {
                val last = _shorts.value.items.lastOrNull() ?: return@launch
                added += add(service.watch(last.id).getOrNull()?.related?.shortItems().orEmpty())
                if (added < SHORTS_MORE_MIN) {
                    shortsContinuation?.let { token ->
                        service.more(token).onSuccess { feed ->
                            shortsContinuation = feed.continuation
                            added += add(feed.shortItems())
                        }
                    }
                }
                if (added < SHORTS_MORE_MIN) {
                    discoverFeed(SHORTS_TOPICS, 2, VideoSearchFilter.SHORTS).onSuccess { feed ->
                        if (feed.continuation != null) shortsContinuation = feed.continuation
                        added += add(feed.shortItems())
                    }
                }
                if (added >= SHORTS_MORE_MIN) break
                delay(1_500)
            }
            gotAny = added > 0
        }.also { job ->
            // The person may already be at the end of what came: ask again (only while asking still brings clips).
            job.invokeOnCompletion {
                val s = _shorts.value
                if (it == null && gotAny && s.index >= s.items.size - 3) scope.launch { loadMoreShorts() }
            }
        }
    }

    /** The way to play a Short: a sharp upright picture (up to about 480 wide), light enough to start at once. */
    suspend fun streamFor(id: String): VideoQuality? =
        qualitiesOf(id).getOrNull()?.let { list ->
            list.firstOrNull { it.isLive }
                ?: list.filter { it.height in 1..900 }.maxByOrNull { it.height * 100 + it.fps }
                ?: list.minByOrNull { it.height }
        }

    /** Likes (or unlikes) a clip; false when there is no account to do it with. */
    fun toggleLikeId(id: String): Boolean {
        if (!service.isSignedIn) return false
        val now = id !in _liked.value
        _liked.update { if (now) it + id else it - id }
        scope.launch {
            service.setLike(id, now).onFailure { e ->
                if (e is CancellationException) throw e
                _liked.update { if (now) it - id else it + id }
            }
        }
        return true
    }

    // ------------------------------------------------------------------ autoplay, sleep timer, SponsorBlock, downloads

    /** "1" while the next video starts by itself when one ends, as on YouTube. */
    val autoplay = settings.string(KEY_AUTOPLAY, "1")

    fun setAutoplay(on: Boolean) = settings.setString(KEY_AUTOPLAY, if (on) "1" else "0")

    private val _looping = MutableStateFlow(false)
    val looping: StateFlow<Boolean> = _looping.asStateFlow()

    fun setLooping(on: Boolean) {
        _looping.value = on
    }

    private val speedSetting = settings.string(KEY_SPEED, "1.0")
    private val _playbackSpeed = MutableStateFlow(speedSetting.value.toFloatOrNull()?.coerceIn(0.25f, 2f) ?: 1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    /** Subtitle size: a multiple of the player's own size (1 = as it was). */
    val captionSize = settings.string(KEY_CAPTION_SIZE, "1.0")

    init {
        VideoCaptionStyle.scale.value = captionSize.value.toFloatOrNull() ?: 1f
    }

    fun setCaptionSize(scale: Float) {
        val clamped = scale.coerceIn(0.6f, 2f)
        settings.setString(KEY_CAPTION_SIZE, clamped.toString())
        VideoCaptionStyle.scale.value = clamped
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2f)
        _playbackSpeed.value = clamped
        settings.setString(KEY_SPEED, clamped.toString())
    }

    /** A video ended: looping repeats it, sleep timer stops here, otherwise autoplay goes on to the next one. */
    fun onEnded() {
        if (_looping.value) return
        if (_sleep.value.mode == SleepMode.VIDEO_END) {
            _sleep.value = SleepTimer()
            return
        }
        if (autoplay.value != "0" && _autoplayCancelled.value != _watch.value?.video?.id) playNext()
    }

    /** Returns true when a next queued video, YouTube suggestion, next series episode, or related film exists. */
    fun hasNextWatchItem(w: WatchState): Boolean {
        if (w.queue.size > w.queueIndex + 1 || w.related.isNotEmpty()) return true
        if (!isExternalVideoId(w.video.id)) return false
        if (adjacentMovieEpisodes(w).second != null || w.relatedMovies.isNotEmpty()) return true
        val curSeason = w.movieSelectedSeason ?: w.movieSeasons.firstOrNull() ?: return false
        return w.movieSeasons.any { it > curSeason } && w.movieTvshowId != null && w.movieSeriesUrl != null
    }

    /** What plays when this video ends: next in queue, next series episode, related film, or YouTube suggestion. */
    fun nextUp(): VideoItem? {
        val w = _watch.value ?: return null
        if (isExternalVideoId(w.video.id)) {
            val nextEp = adjacentMovieEpisodes(w).second
            if (nextEp != null) {
                val baseTitle = w.movieSeriesTitle?.takeIf { it.isNotBlank() }
                    ?: w.video.title.substringBefore(" · ").ifBlank { w.video.title }
                return VideoItem(
                    id = externalVideoId(nextEp.pageUrl),
                    title = "$baseTitle · ${nextEp.season}. Sezon ${nextEp.episode}. Bölüm",
                    channelName = w.details?.channelName ?: w.video.channelName,
                    thumbnail = nextEp.poster ?: w.video.thumbnail,
                )
            }
            val firstRelated = w.relatedMovies.firstOrNull()
            if (firstRelated != null) {
                return VideoItem(
                    id = externalVideoId(firstRelated.pageUrl),
                    title = firstRelated.title,
                    channelName = firstRelated.sourceName.ifBlank { w.video.channelName },
                    thumbnail = firstRelated.poster,
                )
            }
        }
        return w.queue.getOrNull(w.queueIndex + 1) ?: w.related.firstNotNullOfOrNull { (it as? VideoEntry.Video)?.item }
    }

    private val _autoplayCancelled = MutableStateFlow<String?>(null)

    /** The video whose "up next" the person dismissed: it ends without going on. */
    val autoplayCancelled: StateFlow<String?> = _autoplayCancelled.asStateFlow()

    fun cancelAutoplay() {
        _autoplayCancelled.value = _watch.value?.video?.id
    }

    private val _fill = MutableStateFlow(false)

    /** Full screen: the picture fills the whole screen (cropped) instead of fitting inside it. */
    val fill: StateFlow<Boolean> = _fill.asStateFlow()

    fun setFill(on: Boolean) {
        _fill.value = on
    }

    private val _preview = MutableStateFlow<com.qmusic.engine.models.PreviewFrames?>(null)

    /** The small pictures of the open video, shown over the seek bar while seeking. */
    val preview: StateFlow<com.qmusic.engine.models.PreviewFrames?> = _preview.asStateFlow()

    private val shortPreviews = mutableMapOf<String, com.qmusic.engine.models.PreviewFrames>()

    /** The small pictures of a Short (shown over its line while it is wound), fetched once. */
    suspend fun shortPreview(id: String): com.qmusic.engine.models.PreviewFrames? =
        shortPreviews[id] ?: service.previewFrames(id).getOrNull()?.also { shortPreviews[id] = it }

    private suspend fun loadPreview(id: String) {
        _preview.value = null
        val frames = service.previewFrames(id).getOrNull()
        if (_watch.value?.video?.id == id) _preview.value = frames
    }

    private val _sleep = MutableStateFlow(SleepTimer())
    val sleep: StateFlow<SleepTimer> = _sleep.asStateFlow()

    fun setSleepMinutes(minutes: Int) = _sleep.update { SleepTimer(SleepMode.TIMER, minutes, it.token + 1) }

    fun setSleepAtVideoEnd() = _sleep.update { SleepTimer(SleepMode.VIDEO_END, 0, it.token + 1) }

    fun clearSleep() = _sleep.update { SleepTimer(SleepMode.OFF, 0, it.token + 1) }

    /** "1" while the stretches SponsorBlock marked are skipped. */
    val sponsorBlock = settings.string(KEY_SPONSOR, "1")

    private val sponsorCatsSetting = settings.string(KEY_SPONSOR_CATS, DEFAULT_SPONSOR_CATEGORIES.joinToString(","))
    private val _sponsorCategories = MutableStateFlow(
        sponsorCatsSetting.value.split(',').map { it.trim() }.filter { it in ALL_SPONSOR_CATEGORIES }.toSet().ifEmpty { DEFAULT_SPONSOR_CATEGORIES },
    )
    val sponsorCategories: StateFlow<Set<String>> = _sponsorCategories.asStateFlow()

    fun toggleSponsorCategory(category: String) {
        if (category !in ALL_SPONSOR_CATEGORIES) return
        val next = if (category in _sponsorCategories.value) _sponsorCategories.value - category else _sponsorCategories.value + category
        _sponsorCategories.value = next
        settings.setString(KEY_SPONSOR_CATS, next.joinToString(","))
        val id = _watch.value?.video?.id
        if (sponsorBlock.value != "0" && id != null) scope.launch { loadSegments(id) }
    }

    fun setSponsorBlock(on: Boolean) {
        settings.setString(KEY_SPONSOR, if (on) "1" else "0")
        val id = _watch.value?.video?.id
        if (on && id != null) scope.launch { loadSegments(id) } else if (!on) _segments.value = emptyList()
    }

    private val _segments = MutableStateFlow<List<SkipSegment>>(emptyList())

    /** The parts of the video that is open to skip (empty while SponsorBlock is off). */
    val segments: StateFlow<List<SkipSegment>> = _segments.asStateFlow()

    private val _skipTick = MutableStateFlow(0)

    /** Counts the parts skipped, so the player can tell the person each time. */
    val skipTick: StateFlow<Int> = _skipTick.asStateFlow()

    private val _lastSkipped = MutableStateFlow<SkipSegment?>(null)
    val lastSkipped: StateFlow<SkipSegment?> = _lastSkipped.asStateFlow()

    fun noteSkipped(segment: SkipSegment? = null) {
        _lastSkipped.value = segment
        _skipTick.update { it + 1 }
    }

    fun clearLastSkipped() {
        _lastSkipped.value = null
    }

    private suspend fun loadSegments(id: String) {
        _segments.value = emptyList()
        if (sponsorBlock.value == "0") return
        val cats = _sponsorCategories.value
        if (cats.isEmpty()) return
        val found = fetchSponsorSegments(id, cats)
        if (_watch.value?.video?.id == id) _segments.value = found
    }

    /** Return YouTube Dislike count + like ratio bar: "1" on (default), "0" off. */
    val showDislikes = settings.string(KEY_DISLIKES, "1")

    fun setShowDislikes(on: Boolean) {
        settings.setString(KEY_DISLIKES, if (on) "1" else "0")
        val id = _watch.value?.video?.id
        if (on && id != null) {
            scope.launch { loadDislikes(id) }
        } else if (!on) {
            _watch.update { it?.copy(dislikeStats = null) }
        }
    }

    /** Most replayed intensity graph above the seek bar: "1" on (default), "0" off. */
    val showHeatmap = settings.string(KEY_HEATMAP, "1")

    fun setShowHeatmap(on: Boolean) {
        settings.setString(KEY_HEATMAP, if (on) "1" else "0")
    }

    private suspend fun loadDislikes(id: String) {
        if (showDislikes.value == "0") return
        val stats = fetchVideoDislikes(id) ?: return
        _watch.update { w -> if (w?.video?.id == id) w.copy(dislikeStats = stats) else w }
    }

    private val _downloads = MutableStateFlow<List<DownloadedVideo>>(emptyList())

    /** The videos on the device and the ones on their way there. */
    val downloads: StateFlow<List<DownloadedVideo>> = _downloads.asStateFlow()

    private var downloadService: VideoDownloads? = null
    private var downloadsJob: kotlinx.coroutines.Job? = null

    /** Whether this device can keep videos. */
    val canDownload: Boolean get() = downloadService != null

    fun attachDownloads(service: VideoDownloads?) {
        if (service === downloadService) return
        downloadService = service
        downloadsJob?.cancel()
        downloadsJob = service?.let { s -> scope.launch { s.items.collect { _downloads.value = it } } }
    }

    /** Keeps the video that is open, in [selectedQuality] (or the currently active quality) plus active subtitles. */
    fun downloadCurrent(selectedQuality: VideoQuality? = null) {
        val w = _watch.value ?: return
        val quality = (selectedQuality ?: w.quality)?.takeIf { !it.isLive } ?: return
        downloadService?.start(w.video, quality, w.caption)
    }

    fun removeDownload(id: String) {
        downloadService?.remove(id)
    }

    // ------------------------------------------------------------------ settings, resume, history

    val wifiQuality = settings.string(KEY_Q_WIFI, "720")
    val mobileQuality = settings.string(KEY_Q_MOBILE, "480")
    private val captionsSetting = settings.string(KEY_CAPTIONS, "0")

    /** The previews in the lists: "2" always (the default, as on YouTube), "1" on Wi-Fi only, "0" off. */
    val feedPreviewSetting = settings.string(KEY_FEED_PREVIEW, "2")

    fun setFeedPreview(mode: String) {
        settings.setString(KEY_FEED_PREVIEW, mode)
        if (mode == "0" || (mode == "1" && !isUnmetered())) FeedPreview.stopAll()
    }

    fun setWifiQuality(height: String) = settings.setString(KEY_Q_WIFI, height)

    fun setMobileQuality(height: String) = settings.setString(KEY_Q_MOBILE, height)

    /** The tallest picture to start a video at: what the person allowed for the connection they are on. */
    private fun maxHeight(): Int = (if (isUnmetered()) wifiQuality.value else mobileQuality.value).toIntOrNull() ?: 720

    /** Playback keeps stalling: the next quality down, and the video carries on from where it was. */
    fun stepDownQuality() {
        val w = _watch.value ?: return
        val current = w.quality ?: return
        val lower = w.qualities.filter { !it.isLive && it.height < current.height }.maxByOrNull { it.height * 100 + it.fps } ?: return
        _watch.update { it?.copy(quality = lower) }
    }

    private val resumeSetting = settings.string(KEY_RESUME, "")

    /**
     * Films are kept apart: their id is a whole address ("url:https://..."), with ':' and ',' in it, which the YouTube
     * list's "id:ms,id:ms" cannot hold (they were lost on every restart). One "ms<TAB>id" per line instead.
     */
    private val movieResumeSetting = settings.string(KEY_MOVIE_RESUME, "")
    private val resume = LinkedHashMap<String, Long>().also { map ->
        resumeSetting.value.split(',').forEach { entry ->
            val parts = entry.split(':')
            if (parts.size == 2) parts[1].toLongOrNull()?.let { map[parts[0]] = it }
        }
        movieResumeSetting.value.split('\n').forEach { line ->
            val tab = line.indexOf('\t')
            if (tab > 0) line.substring(0, tab).toLongOrNull()?.let { map[line.substring(tab + 1)] = it }
        }
    }

    init {
        VideoResume.positions.value = resume.toMap()
    }

    /** Where this video was left (0 when it was not, or was nearly over). */
    fun resumeFor(id: String): Long = resume[id] ?: 0L

    /** "Start from the beginning": the place kept for [id] is let go, so it opens at 0. */
    fun forgetResume(id: String) {
        if (resume.remove(id) == null) return
        val (films, videos) = resume.entries.partition { isExternalVideoId(it.key) }
        settings.setString(KEY_RESUME, videos.joinToString(",") { "${it.key}:${it.value}" })
        settings.setString(KEY_MOVIE_RESUME, films.joinToString("\n") { "${it.value}\t${it.key}" })
        VideoResume.positions.value = resume.toMap()
    }

    fun savePosition(id: String, positionMs: Long, durationMs: Long) {
        if (durationMs < RESUME_MIN_LENGTH_MS) return
        resume.remove(id)
        if (positionMs > RESUME_MIN_POSITION_MS && positionMs < durationMs - RESUME_END_MARGIN_MS) resume[id] = positionMs
        while (resume.size > RESUME_KEPT) resume.remove(resume.keys.first())
        val (films, videos) = resume.entries.partition { isExternalVideoId(it.key) }
        settings.setString(KEY_RESUME, videos.joinToString(",") { "${it.key}:${it.value}" })
        settings.setString(KEY_MOVIE_RESUME, films.joinToString("\n") { "${it.value}\t${it.key}" })
        VideoResume.positions.value = resume.toMap()
        externalUrlOf(id)?.let { url ->
            // An episode's progress goes on its series' row (the series' address comes from the episode page).
            val seriesUrl = _watch.value?.takeIf { it.video.id == id }?.movieSeriesUrl
            movies.updateProgress(url, positionMs, durationMs, seriesUrl)
        }
    }

    /** Tells YouTube this video was watched, so it is in the account's history and the suggestions learn from it. */
    fun reportWatch(id: String) {
        scope.launch { service.reportWatch(id) }
    }

    /** As [reportWatch], waited for: the watch time can be told after it. */
    suspend fun startWatch(id: String) = service.reportWatch(id)

    /** How much of [id] was watched (see VideoService.reportProgress); sent even when the page that asked has gone. */
    fun watchProgress(id: String, fromSec: Double, toSec: Double, lengthSec: Double, ended: Boolean) {
        scope.launch { service.reportProgress(id, fromSec, toSec, lengthSec, ended) }
    }

    // ------------------------------------------------------------------ subtitles

    private suspend fun loadCaptions(id: String) {
        val downloadedCap = _downloads.value.firstOrNull { it.item.id == id && it.state == DownloadState.DONE }?.caption
        val fetched = service.captions(id).getOrNull().orEmpty()
        val lang = service.locale.hl.substringBefore('-').ifBlank { "tr" }
        val trLabel = if (lang.equals("en", ignoreCase = true)) "English (auto-translate)" else "Türkçe (otomatik çeviri)"
        val translated = buildTranslatedCaption(fetched, lang, trLabel)
        val combined = buildList {
            if (downloadedCap != null && fetched.none { it.url == downloadedCap.url }) add(downloadedCap)
            addAll(fetched)
            if (translated != null) add(translated)
        }
        val preferred = if (captionsSetting.value == "1") pickCaption(combined) else null
        _watch.update { w -> if (w?.video?.id != id) w else w.copy(captions = combined, caption = preferred) }
    }

    /** The track in the language of the app, the person's own words before the machine's. */
    private fun pickCaption(list: List<VideoCaption>): VideoCaption? {
        val lang = service.locale.hl.substringBefore('-')
        return list.firstOrNull { it.language.startsWith(lang) && !it.auto }
            ?: list.firstOrNull { it.language.startsWith(lang) }
            ?: list.firstOrNull { !it.auto }
            ?: list.firstOrNull()
    }

    fun selectCaption(caption: VideoCaption?) {
        _watch.update { it?.copy(caption = caption) }
        settings.setString(KEY_CAPTIONS, if (caption != null) "1" else "0")
    }

    // ------------------------------------------------------------------ comments: replies and posting

    fun loadReplies(comment: VideoComment) {
        val w = _watch.value ?: return
        val id = comment.id
        val token = if (w.replies.containsKey(id)) w.repliesNext[id] else comment.repliesToken
        if (token == null || id in w.repliesLoading) return
        _watch.update { it?.copy(repliesLoading = it.repliesLoading + id) }
        scope.launch {
            service.comments(token).fold(
                onSuccess = { page ->
                    _watch.update { cur ->
                        if (cur?.video?.id != w.video.id) cur else cur.copy(
                            replies = cur.replies + (id to (cur.replies[id].orEmpty() + page.comments)),
                            repliesNext = cur.repliesNext + (id to page.continuation),
                            repliesLoading = cur.repliesLoading - id,
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _watch.update { it?.copy(repliesLoading = it.repliesLoading - id) }
                },
            )
        }
    }

    fun hideReplies(commentId: String) {
        _watch.update { it?.copy(replies = it.replies - commentId, repliesNext = it.repliesNext - commentId) }
    }

    /** Posts a comment; false when it cannot be (no account, comments off, nothing written). */
    fun postComment(text: String): Boolean {
        val w = _watch.value ?: return false
        if (!service.isSignedIn) {
            _watch.update { it?.copy(signInPrompt = true) }
            return false
        }
        val token = w.createToken ?: return false
        if (text.isBlank() || w.posting) return false
        _watch.update { it?.copy(posting = true) }
        scope.launch {
            service.postComment(token, text.trim()).fold(
                onSuccess = {
                    // The page of comments is asked for again, with the new one in it.
                    _watch.update { cur ->
                        cur?.copy(posting = false, comments = emptyList(), commentsContinuation = null, commentsLoaded = false, replies = emptyMap(), repliesNext = emptyMap())
                    }
                    loadComments()
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _watch.update { it?.copy(posting = false) }
                },
            )
        }
        return true
    }

    // ------------------------------------------------------------------ save to a playlist, the card menu

    private val _saveSheet = MutableStateFlow<SaveSheetState?>(null)
    val saveSheet: StateFlow<SaveSheetState?> = _saveSheet.asStateFlow()

    /** Opens the "save to" sheet for [videoId]; false when there is no account to save with. */
    fun openSaveSheet(videoId: String): Boolean {
        if (!service.isSignedIn) return false
        _saveSheet.value = SaveSheetState(videoId, saved = if (_watch.value?.takeIf { it.video.id == videoId }?.saved == true) setOf("WL") else emptySet())
        scope.launch {
            val lists = service.playlists().getOrNull()?.entries.orEmpty().filterIsInstance<VideoEntry.Playlist>().map { it.item }
            _saveSheet.update { cur ->
                cur?.takeIf { it.videoId == videoId }?.copy(
                    playlists = listOf(VideoPlaylist("WL", WATCH_LATER_TITLE)) + lists.filter { it.id != "WL" },
                    loading = false,
                )
            }
        }
        return true
    }

    fun closeSaveSheet() {
        _saveSheet.value = null
    }

    fun toggleInPlaylist(playlistId: String) {
        val sheet = _saveSheet.value ?: return
        val add = playlistId !in sheet.saved
        _saveSheet.value = sheet.copy(saved = if (add) sheet.saved + playlistId else sheet.saved - playlistId)
        if (playlistId == "WL") _watch.update { w -> if (w?.video?.id == sheet.videoId) w.copy(saved = add) else w }
        scope.launch {
            service.setInPlaylist(playlistId, sheet.videoId, add).onFailure { e ->
                if (e is CancellationException) throw e
                _saveSheet.update { cur -> cur?.copy(saved = if (add) cur.saved - playlistId else cur.saved + playlistId) }
            }
        }
    }

    private val _menu = MutableStateFlow<VideoItem?>(null)

    /** The video whose ⋮ menu is open. */
    val menu: StateFlow<VideoItem?> = _menu.asStateFlow()

    fun openMenu(item: VideoItem) {
        _menu.value = item
    }

    fun closeMenu() {
        _menu.value = null
    }

    /** "Watch later" from a card's menu; false when there is no account. */
    fun saveForLater(item: VideoItem): Boolean {
        if (!service.isSignedIn) return false
        scope.launch { service.setWatchLater(item.id, true) }
        return true
    }

    // ------------------------------------------------------------------ shorts: subscribing, comments

    private val _subscribedChannels = MutableStateFlow<Set<String>>(emptySet())
    val subscribedChannelIds: StateFlow<Set<String>> = _subscribedChannels.asStateFlow()

    /** Subscribes to (or leaves) the channel of a clip; false when there is no account to do it with. */
    fun toggleSubscribeChannel(channelId: String): Boolean {
        if (!service.isSignedIn) return false
        val now = channelId !in _subscribedChannels.value
        _subscribedChannels.update { if (now) it + channelId else it - channelId }
        scope.launch {
            service.setSubscribed(channelId, now).onFailure { e ->
                if (e is CancellationException) throw e
                _subscribedChannels.update { if (now) it - channelId else it + channelId }
            }
        }
        return true
    }

    private val _shortComments = MutableStateFlow<ShortCommentsState?>(null)
    val shortComments: StateFlow<ShortCommentsState?> = _shortComments.asStateFlow()

    fun openShortComments(item: VideoItem) {
        _shortComments.value = ShortCommentsState(item)
        scope.launch {
            val token = service.watch(item.id).getOrNull()?.commentsToken
            val page = token?.let { service.comments(it).getOrNull() }
            _shortComments.update { cur ->
                cur?.takeIf { it.video.id == item.id }?.copy(
                    total = page?.total,
                    comments = page?.comments.orEmpty(),
                    continuation = page?.continuation,
                    createToken = page?.createToken,
                    loading = false,
                )
            }
        }
    }

    fun loadMoreShortComments() {
        val st = _shortComments.value ?: return
        val token = st.continuation ?: return
        if (st.loadingMore) return
        _shortComments.update { it?.copy(loadingMore = true) }
        scope.launch {
            service.comments(token).fold(
                onSuccess = { page ->
                    _shortComments.update { cur ->
                        if (cur?.video?.id != st.video.id) cur else cur.copy(
                            comments = cur.comments + page.comments.filter { c -> cur.comments.none { it.id == c.id } },
                            continuation = page.continuation,
                            createToken = page.createToken ?: cur.createToken,
                            loadingMore = false,
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _shortComments.update { it?.copy(loadingMore = false) }
                },
            )
        }
    }

    fun loadShortReplies(comment: VideoComment) {
        val st = _shortComments.value ?: return
        val id = comment.id
        val token = if (st.replies.containsKey(id)) st.repliesNext[id] else comment.repliesToken
        if (token == null || id in st.repliesLoading) return
        _shortComments.update { it?.copy(repliesLoading = it.repliesLoading + id) }
        scope.launch {
            service.comments(token).fold(
                onSuccess = { page ->
                    _shortComments.update { cur ->
                        if (cur?.video?.id != st.video.id) cur else cur.copy(
                            replies = cur.replies + (id to (cur.replies[id].orEmpty() + page.comments)),
                            repliesNext = cur.repliesNext + (id to page.continuation),
                            repliesLoading = cur.repliesLoading - id,
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _shortComments.update { it?.copy(repliesLoading = it.repliesLoading - id) }
                },
            )
        }
    }

    fun hideShortReplies(commentId: String) {
        _shortComments.update { it?.copy(replies = it.replies - commentId, repliesNext = it.repliesNext - commentId) }
    }

    fun postShortComment(text: String): Boolean {
        val st = _shortComments.value ?: return false
        if (!service.isSignedIn) return false
        val token = st.createToken ?: return false
        if (text.isBlank() || st.posting) return false
        _shortComments.update { it?.copy(posting = true) }
        scope.launch {
            service.postComment(token, text.trim()).fold(
                onSuccess = { openShortComments(st.video) },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    _shortComments.update { it?.copy(posting = false) }
                },
            )
        }
        return true
    }

    fun closeShortComments() {
        _shortComments.value = null
    }

    // ------------------------------------------------------------------ playlists

    private var playlist = FeedLoader(scope, service) { Result.success(VideoFeed()) }
    private val _playlist = MutableStateFlow<FeedLoader?>(null)
    val openedPlaylist: StateFlow<FeedLoader?> = _playlist.asStateFlow()

    private fun openPlaylist(id: String) {
        playlist = FeedLoader(scope, service) { service.playlist(id) }
        _playlist.value = playlist
        playlist.load(force = true)
    }

    companion object {
        const val KEY_COOKIES = "video_cookies"
        const val KEY_SEARCHES = "video_searches"
        const val KEY_SEEN = "video_seen"
        const val KEY_AUTOPLAY = "video_autoplay"
        const val KEY_SPONSOR = "video_sponsorblock"
        const val KEY_SPONSOR_CATS = "video_sponsor_categories"
        const val KEY_DISLIKES = "video_show_dislikes"
        const val KEY_HEATMAP = "video_show_heatmap"
        const val KEY_SPEED = "video_speed"
        private const val KEY_CAPTION_SIZE = "video_caption_size"
        private const val SEEN_KEPT = 600
        private const val FRESH_MIN = 8
        private const val RECENT_SEARCHES_USED = 6
        private const val SHORTS_FRESH_ENOUGH = 12

        /** What a home without an account is made of: a few of these at a time. */
        private val DISCOVER_TOPICS = listOf(
            "popüler videolar", "trend videolar", "komik videolar", "müzik klipleri", "oyun videoları", "vlog",
            "yemek tarifleri", "teknoloji inceleme", "futbol özetleri", "belgesel", "podcast", "eğlence",
            "sokak röportajı", "araba inceleme", "film fragmanı", "seyahat vlog",
        )

        /** And the Shorts tab of these. */
        private val SHORTS_TOPICS = listOf(
            "komik", "trend", "futbol", "yemek", "oyun", "hayvanlar", "müzik", "dans", "spor", "teknoloji",
            "sokak röportajı", "araba", "makyaj", "fitness", "kedi", "meme",
        )
        const val KEY_Q_WIFI = "video_quality_wifi"
        const val KEY_Q_MOBILE = "video_quality_mobile"
        const val KEY_CAPTIONS = "video_captions"
        const val KEY_FEED_PREVIEW = "video_feed_preview"
        const val KEY_RESUME = "video_resume"
        private const val KEY_MOVIE_RESUME = "movie_resume"
        private const val RESUME_MIN_LENGTH_MS = 120_000L
        /** How long a film plays before what comes after it is looked up (its own start goes first). */
        private const val NEXT_FILM_PREFETCH_DELAY_MS = 8_000L
        private const val RESUME_MIN_POSITION_MS = 10_000L
        private const val RESUME_END_MARGIN_MS = 20_000L
        private const val RESUME_KEPT = 80
        private const val WATCH_LATER_TITLE = "Watch later"
        private const val MAX_SEARCHES = 50
        private const val MAX_SEARCH_PICTURES_FILLED = 30
        private const val MAY_LIKE = 5
        private const val WATCHED_CHANNELS_KEPT = 30
        private const val KEY_SEARCH_PICTURES = "video_search_pictures"
        private const val KEY_WATCHED_CHANNELS = "video_watched_channels"
        private const val SHORTS_QUERY = "#shorts"
        private const val SHORTS_MORE_ATTEMPTS = 3
        private const val SHORTS_MORE_MIN = 6
        private const val SHORTS_ROW = 12
        private const val SHORTS_ROW_AT = 3
        private val CACHE_LIFETIME = kotlin.time.Duration.parse("30m")
        private const val CACHE_SIZE = 12
        private const val WARM_LIST = 2
        private const val PREFETCH_DELAY_MS = 2_500L
        private const val SUGGEST_DELAY_MS = 180L
        private const val MAX_SUGGESTIONS = 8

        val FILTERS: List<Pair<String?, String>> = listOf(
            null to "all",
            VideoSearchFilter.VIDEOS to "videos",
            VideoSearchFilter.CHANNELS to "channels",
            VideoSearchFilter.PLAYLISTS to "playlists",
            VideoSearchFilter.LIVE to "live",
        )
    }
}

/** Plays at 720p when it can (a phone screen gains little from more), else the best below it, else whatever there is. */
internal fun List<VideoQuality>.pickDefault(maxHeight: Int = 720): VideoQuality? =
    // An adaptive playlist first: it lowers the quality by itself when the source cannot keep up, instead of stalling.
    firstOrNull { it.isAdaptive }
        ?: filter { it.height in 1..maxHeight }.maxByOrNull { it.height * 100 + it.fps }
        ?: minByOrNull { it.height }

/**
 * Builds an instant YouTube auto-translated subtitle track (`&tlang=<lang>`) when the video offers subtitles
 * in another language and does not already include a native [targetLang] track.
 */
internal fun buildTranslatedCaption(
    captions: List<VideoCaption>,
    targetLang: String,
    label: String,
): VideoCaption? {
    val lang = targetLang.substringBefore('-').lowercase().ifBlank { return null }
    if (captions.isEmpty()) return null
    if (captions.any { it.language.substringBefore('-').equals(lang, ignoreCase = true) }) return null
    val source = captions.firstOrNull { !it.auto && "timedtext" in it.url }
        ?: captions.firstOrNull { "timedtext" in it.url }
        ?: return null
    val cleaned = source.url.replace(Regex("""([?&])tlang=[^&]*""")) { m ->
        if (m.groupValues[1] == "?") "?" else ""
    }.replace("?&", "?").trimEnd('?', '&')
    val sep = if ('?' in cleaned) '&' else '?'
    return VideoCaption(
        language = "$lang-auto-tlang",
        label = label,
        url = "$cleaned${sep}tlang=$lang",
        auto = true,
        mimeType = source.mimeType,
    )
}
