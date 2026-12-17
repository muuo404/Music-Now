package com.cloudmint.musicnow.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmint.musicnow.data.GoogleSession
import com.cloudmint.musicnow.data.GitHubRelease
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.data.UpdateCheck
import com.cloudmint.musicnow.data.UpdateRepository
import com.cloudmint.musicnow.data.SpotifyPlaylistEntry
import com.cloudmint.musicnow.data.SpotifyRepository
import com.cloudmint.musicnow.data.SpotifySession
import com.cloudmint.musicnow.data.SpotifySource
import com.cloudmint.musicnow.data.YtmApi
import com.cloudmint.musicnow.data.YtChannel
import com.cloudmint.musicnow.data.parseSpotifySource
import com.cloudmint.musicnow.model.ArtistPage
import com.cloudmint.musicnow.model.BrowseTarget
import com.cloudmint.musicnow.model.CollectionPage
import com.cloudmint.musicnow.model.ExploreData
import com.cloudmint.musicnow.model.HomeFeed
import com.cloudmint.musicnow.model.MoodPageData
import com.cloudmint.musicnow.model.MusicCard
import com.cloudmint.musicnow.model.SearchResults
import com.cloudmint.musicnow.model.SearchSuggestion
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.player.PlayerManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface NavRoute {
    data object Home : NavRoute
    data object Explore : NavRoute
    data object Search : NavRoute
    data object Library : NavRoute
    data object Settings : NavRoute
    data class Album(val id: String) : NavRoute
    data class Playlist(val id: String) : NavRoute
    data class Artist(val id: String) : NavRoute
    data class Mood(val params: String) : NavRoute
    data class LocalPlaylist(val id: String) : NavRoute
}

@Immutable
data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val feed: HomeFeed? = null,
    val selectedChipParams: String? = null
)

@Immutable
data class ExploreUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val data: ExploreData? = null
)

@Immutable
data class SearchUiState(
    val query: String = "",
    val suggestions: List<SearchSuggestion> = emptyList(),
    val suggestedHits: List<MusicCard> = emptyList(),
    val searching: Boolean = false,
    val results: SearchResults? = null,
    val error: String? = null
)

@Immutable
data class DetailUiState(
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
    val collection: CollectionPage? = null,
    val artist: ArtistPage? = null,
    val mood: MoodPageData? = null,
    val loadingMorePlaylist: Boolean = false
)

@Immutable
data class AccountUiState(
    val session: GoogleSession? = null,
    val signingIn: Boolean = false,
    val signInSheetOpen: Boolean = false,
    val syncingLibrary: Boolean = false,
    val authError: String? = null,
    val syncedLibrary: YtmApi.SyncedAccountLibrary = YtmApi.SyncedAccountLibrary(),
)

@Immutable
data class SpotifyUiState(
    val session: SpotifySession? = null,
    val connecting: Boolean = false,
    val signInSheetOpen: Boolean = false,
    val importing: Boolean = false,
    val importStage: String? = null,
    val importDone: Int = 0,
    val importTotal: Int = 0,
    val statusMessage: String? = null,
    val error: String? = null
)

sealed interface ManualUpdateState {
    data object Idle : ManualUpdateState
    data object Checking : ManualUpdateState
    data class Newer(val release: GitHubRelease) : ManualUpdateState
    data object Current : ManualUpdateState
    data object Failed : ManualUpdateState
}

class AppViewModel : ViewModel() {

    private var updateRepository: UpdateRepository? = null
    private val updatePrompt = UpdatePromptSession()
    private val _availableUpdate = MutableStateFlow<GitHubRelease?>(null)
    val availableUpdate: StateFlow<GitHubRelease?> = _availableUpdate.asStateFlow()
    private val _manualUpdate = MutableStateFlow<ManualUpdateState>(ManualUpdateState.Idle)
    val manualUpdate: StateFlow<ManualUpdateState> = _manualUpdate.asStateFlow()

    fun attachUpdates(repository: UpdateRepository) {
        updateRepository = repository
    }

    fun onLauncherEntry() {
        val repository = updateRepository ?: return
        val launch = updatePrompt.launch(repository.cachedNewer())
        _availableUpdate.value = updatePrompt.release
        viewModelScope.launch {
            val result = repository.check()
            if (result != UpdateCheck.Failed) {
                _availableUpdate.value = updatePrompt.resolveIfCurrent(launch, (result as? UpdateCheck.Newer)?.release)
            }
        }
    }

    fun dismissUpdate() {
        updatePrompt.dismiss()
        _availableUpdate.value = null
    }

    fun checkForUpdates() {
        val repository = updateRepository ?: return
        if (_manualUpdate.value == ManualUpdateState.Checking) return
        _manualUpdate.value = ManualUpdateState.Checking
        viewModelScope.launch {
            _manualUpdate.value = when (val result = repository.check(manual = true)) {
                is UpdateCheck.Newer -> ManualUpdateState.Newer(result.release)
                UpdateCheck.Current -> ManualUpdateState.Current
                UpdateCheck.Failed -> ManualUpdateState.Failed
            }
        }
    }

    private val _backStack = MutableStateFlow<List<NavRoute>>(listOf(NavRoute.Home))
    val backStack: StateFlow<List<NavRoute>> = _backStack.asStateFlow()
    private val _openDownloadsRequest = MutableStateFlow<Long?>(null)
    val openDownloadsRequest: StateFlow<Long?> = _openDownloadsRequest.asStateFlow()
    private var downloadsRequestSequence = 0L

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _exploreState = MutableStateFlow(ExploreUiState())
    val exploreState: StateFlow<ExploreUiState> = _exploreState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _detailState = MutableStateFlow(DetailUiState())
    val detailState: StateFlow<DetailUiState> = _detailState.asStateFlow()

    private val _selectedTrackForMenu = MutableStateFlow<Track?>(null)
    val selectedTrackForMenu: StateFlow<Track?> = _selectedTrackForMenu.asStateFlow()

    private val _nowPlayingOpen = MutableStateFlow(false)
    val nowPlayingOpen: StateFlow<Boolean> = _nowPlayingOpen.asStateFlow()

    private val _accountState = MutableStateFlow(
        AccountUiState(session = YtmApi.authStore?.currentSession),
    )
    val accountState: StateFlow<AccountUiState> = _accountState.asStateFlow()

    private val _spotifyState = MutableStateFlow(
        SpotifyUiState(session = SpotifyRepository.authStore?.currentSession),
    )
    val spotifyState: StateFlow<SpotifyUiState> = _spotifyState.asStateFlow()

    private val collectionCache = mutableMapOf<String, CollectionPage>()
    private val artistCache = mutableMapOf<String, ArtistPage>()
    private val moodCache = mutableMapOf<String, MoodPageData>()

    private var suggestJob: Job? = null
    private var searchJob: Job? = null
    private var detailJob: Job? = null

    init {
        viewModelScope.launch {
            YtmApi.authStore?.sessionFlow?.collect { session ->
                _accountState.value = _accountState.value.copy(session = session)
            }
        }
        viewModelScope.launch {
            SpotifyRepository.authStore?.sessionFlow?.collect { session ->
                _spotifyState.value = _spotifyState.value.copy(session = session)
            }
        }
        loadHome(params = null)
        loadExplore()
        if (YtmApi.authStore?.currentSession?.isSignedIn == true) {
            refreshAccountSessionAndLibrary()
        }
    }

    val currentRoute: NavRoute
        get() = _backStack.value.lastOrNull() ?: NavRoute.Home

    fun openNowPlaying(open: Boolean) {
        _nowPlayingOpen.value = open
    }

    fun openTrackMenu(track: Track?) {
        _selectedTrackForMenu.value = track
    }

    fun selectTab(tab: NavRoute) {
        if (tab != NavRoute.Library) _openDownloadsRequest.value = null
        if (currentRoute == tab) {
            when (tab) {
                NavRoute.Home -> loadHome(_homeState.value.selectedChipParams)
                NavRoute.Explore -> loadExplore(force = true)
                else -> Unit
            }
            return
        }
        _backStack.value = listOf(tab)
    }

    fun openDownloads() {
        _selectedTrackForMenu.value = null
        _nowPlayingOpen.value = false
        selectTab(NavRoute.Library)
        _openDownloadsRequest.value = ++downloadsRequestSequence
    }

    fun consumeOpenDownloadsRequest(request: Long) {
        if (_openDownloadsRequest.value == request) _openDownloadsRequest.value = null
    }

    fun navigateTo(route: NavRoute) {
        if (currentRoute == route) return
        _backStack.value = _backStack.value + route
        when (route) {
            is NavRoute.Album -> loadCollection(route.id, isAlbum = true)
            is NavRoute.Playlist -> loadCollection(route.id, isAlbum = false)
            is NavRoute.Artist -> loadArtist(route.id)
            is NavRoute.Mood -> loadMood(route.params)
            else -> Unit
        }
    }

    fun openTarget(target: BrowseTarget) {
        when (target) {
            is BrowseTarget.Song -> PlayerManager.playRadio(target.track)
            is BrowseTarget.Album -> navigateTo(NavRoute.Album(target.id))
            is BrowseTarget.Playlist -> navigateTo(NavRoute.Playlist(target.id))
            is BrowseTarget.Artist -> navigateTo(NavRoute.Artist(target.id))
        }
    }

    fun navigateBack(): Boolean {
        if (_nowPlayingOpen.value) {
            _nowPlayingOpen.value = false
            return true
        }
        val stack = _backStack.value
        if (stack.size <= 1) {
            if (stack.firstOrNull() != NavRoute.Home) {
                _backStack.value = listOf(NavRoute.Home)
                return true
            }
            return false
        }
        val popped = stack.dropLast(1)
        _backStack.value = popped
        when (val top = popped.last()) {
            is NavRoute.Album -> loadCollection(top.id, isAlbum = true)
            is NavRoute.Playlist -> loadCollection(top.id, isAlbum = false)
            is NavRoute.Artist -> loadArtist(top.id)
            is NavRoute.Mood -> loadMood(top.params)
            else -> Unit
        }
        return true
    }

    // ------------------------------------------------------------------ Home

    fun loadHome(params: String?, isPullRefresh: Boolean = false) {
        viewModelScope.launch {
            val keepVisible = isPullRefresh && _homeState.value.feed != null
            _homeState.value = _homeState.value.copy(
                loading = !keepVisible && (_homeState.value.feed == null || params != _homeState.value.selectedChipParams),
                refreshing = keepVisible,
                error = null,
                selectedChipParams = params
            )
            runCatching { YtmApi.fetchHome(params) }
                .onSuccess { feed ->
                    _homeState.value = _homeState.value.copy(
                        loading = false,
                        refreshing = false,
                        feed = feed,
                        error = null
                    )
                    // Seed initial track softly into player if nothing loaded yet
                    if (PlayerManager.currentTrack.value == null) {
                        val firstTrack = feed.shelves.firstNotNullOfOrNull { s ->
                            when (val c = s.content) {
                                is com.cloudmint.musicnow.model.ShelfContent.Songs -> c.tracks.firstOrNull()
                                is com.cloudmint.musicnow.model.ShelfContent.Cards ->
                                    (c.items.firstOrNull()?.target as? BrowseTarget.Song)?.track
                            }
                        }
                        if (firstTrack != null && PlayerManager.queue.value.isEmpty()) {
                            // Keep queue ready without auto-playing until user taps
                        }
                    }
                }
                .onFailure { e ->
                    _homeState.value = _homeState.value.copy(
                        loading = false,
                        refreshing = false,
                        error = e.message ?: "Could not load Home feed"
                    )
                }
        }
    }

    fun loadMoreHome() {
        val state = _homeState.value
        val token = state.feed?.continuation ?: return
        if (state.loadingMore) return
        viewModelScope.launch {
            _homeState.value = _homeState.value.copy(loadingMore = true)
            runCatching { YtmApi.fetchHomeMore(token) }
                .onSuccess { more ->
                    val current = _homeState.value.feed ?: return@onSuccess
                    _homeState.value = _homeState.value.copy(
                        loadingMore = false,
                        feed = current.copy(
                            shelves = current.shelves + more.shelves,
                            continuation = more.continuation
                        )
                    )
                }
                .onFailure {
                    _homeState.value = _homeState.value.copy(loadingMore = false)
                }
        }
    }

    // ------------------------------------------------------------------ Explore

    fun loadExplore(force: Boolean = false, isPullRefresh: Boolean = false) {
        if (!force && _exploreState.value.data != null) return
        viewModelScope.launch {
            val keepVisible = isPullRefresh && _exploreState.value.data != null
            _exploreState.value = _exploreState.value.copy(
                loading = !keepVisible && _exploreState.value.data == null,
                refreshing = keepVisible,
                error = null
            )
            runCatching { YtmApi.fetchExplore() }
                .onSuccess { data ->
                    _exploreState.value = ExploreUiState(loading = false, refreshing = false, data = data)
                }
                .onFailure { e ->
                    _exploreState.value = _exploreState.value.copy(
                        loading = false,
                        refreshing = false,
                        error = e.message ?: "Could not load Explore"
                    )
                }
        }
    }

    // ------------------------------------------------------------------ Search

    fun updateSearchQuery(query: String) {
        _searchState.value = _searchState.value.copy(query = query)
        suggestJob?.cancel()
        if (query.isBlank()) {
            _searchState.value = _searchState.value.copy(suggestions = emptyList(), suggestedHits = emptyList())
            return
        }
        suggestJob = viewModelScope.launch {
            delay(220L)
            runCatching { YtmApi.fetchSuggestions(query.trim()) }
                .onSuccess { (terms, hits) ->
                    _searchState.value = _searchState.value.copy(suggestions = terms, suggestedHits = hits)
                }
        }
    }

    fun submitSearch(query: String = _searchState.value.query) {
        val q = query.trim()
        if (q.isEmpty()) return
        suggestJob?.cancel()
        searchJob?.cancel()
        _searchState.value = _searchState.value.copy(
            query = q,
            suggestions = emptyList(),
            suggestedHits = emptyList(),
            searching = true,
            error = null
        )
        searchJob = viewModelScope.launch {
            runCatching { YtmApi.searchAll(q) }
                .onSuccess { res ->
                    _searchState.value = _searchState.value.copy(searching = false, results = res)
                }
                .onFailure { e ->
                    _searchState.value = _searchState.value.copy(
                        searching = false,
                        error = e.message ?: "Search failed"
                    )
                }
        }
    }

    fun clearSearch() {
        suggestJob?.cancel()
        searchJob?.cancel()
        _searchState.value = SearchUiState()
    }

    // ------------------------------------------------------------------ Details

    fun reloadCurrentDetail() {
        when (val top = currentRoute) {
            is NavRoute.Album -> loadCollection(top.id, isAlbum = true, forceRefresh = true)
            is NavRoute.Playlist -> loadCollection(top.id, isAlbum = false, forceRefresh = true)
            is NavRoute.Artist -> loadArtist(top.id, forceRefresh = true)
            is NavRoute.Mood -> loadMood(top.params, forceRefresh = true)
            else -> Unit
        }
    }

    private fun loadCollection(id: String, isAlbum: Boolean, forceRefresh: Boolean = false) {
        if (!forceRefresh) {
            collectionCache[id]?.let {
                _detailState.value = DetailUiState(collection = it)
                return
            }
        }
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val keepExisting = forceRefresh && _detailState.value.collection != null
            _detailState.value = _detailState.value.copy(
                loading = !keepExisting,
                refreshing = keepExisting,
                error = null,
                collection = if (keepExisting) _detailState.value.collection else null,
                artist = null,
                mood = null
            )
            runCatching {
                if (isAlbum) YtmApi.fetchAlbum(id) else YtmApi.fetchPlaylist(id)
            }.onSuccess { col ->
                collectionCache[id] = col
                _detailState.value = DetailUiState(collection = col)
            }.onFailure { e ->
                _detailState.value = _detailState.value.copy(
                    loading = false,
                    refreshing = false,
                    error = e.message ?: "Failed to load"
                )
            }
        }
    }

    fun loadMorePlaylistTracks() {
        val col = _detailState.value.collection ?: return
        val token = col.continuation ?: return
        if (_detailState.value.loadingMorePlaylist) return
        viewModelScope.launch {
            _detailState.value = _detailState.value.copy(loadingMorePlaylist = true)
            runCatching { YtmApi.fetchPlaylistMore(token) }
                .onSuccess { (moreTracks, nextToken) ->
                    val updated = col.copy(
                        tracks = col.tracks + moreTracks,
                        continuation = nextToken
                    )
                    collectionCache[col.id] = updated
                    _detailState.value = _detailState.value.copy(
                        collection = updated,
                        loadingMorePlaylist = false
                    )
                }
                .onFailure {
                    _detailState.value = _detailState.value.copy(loadingMorePlaylist = false)
                }
        }
    }

    private fun loadArtist(id: String, forceRefresh: Boolean = false) {
        if (!forceRefresh) {
            artistCache[id]?.let {
                _detailState.value = DetailUiState(artist = it)
                return
            }
        }
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val keepExisting = forceRefresh && _detailState.value.artist != null
            _detailState.value = _detailState.value.copy(
                loading = !keepExisting,
                refreshing = keepExisting,
                error = null,
                artist = if (keepExisting) _detailState.value.artist else null,
                collection = null,
                mood = null
            )
            runCatching { YtmApi.fetchArtist(id) }
                .onSuccess { art ->
                    artistCache[id] = art
                    _detailState.value = DetailUiState(artist = art)
                }
                .onFailure { e ->
                    _detailState.value = _detailState.value.copy(
                        loading = false,
                        refreshing = false,
                        error = e.message ?: "Failed to load artist"
                    )
                }
        }
    }

    private fun loadMood(params: String, forceRefresh: Boolean = false) {
        if (!forceRefresh) {
            moodCache[params]?.let {
                _detailState.value = DetailUiState(mood = it)
                return
            }
        }
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val keepExisting = forceRefresh && _detailState.value.mood != null
            _detailState.value = _detailState.value.copy(
                loading = !keepExisting,
                refreshing = keepExisting,
                error = null,
                mood = if (keepExisting) _detailState.value.mood else null,
                collection = null,
                artist = null
            )
            runCatching { YtmApi.fetchMoodPage(params) }
                .onSuccess { mood ->
                    moodCache[params] = mood
                    _detailState.value = DetailUiState(mood = mood)
                }
                .onFailure { e ->
                    _detailState.value = _detailState.value.copy(
                        loading = false,
                        refreshing = false,
                        error = e.message ?: "Failed to load mood"
                    )
                }
        }
    }

    fun refreshRegionContent() {
        collectionCache.clear()
        artistCache.clear()
        moodCache.clear()
        loadHome(_homeState.value.selectedChipParams)
        loadExplore(force = true)
    }

    fun playCollection(target: BrowseTarget, shuffle: Boolean = false) {
        viewModelScope.launch {
            val col = when (target) {
                is BrowseTarget.Album -> collectionCache[target.id] ?: runCatching { YtmApi.fetchAlbum(target.id) }.getOrNull()
                is BrowseTarget.Playlist -> collectionCache[target.id] ?: runCatching { YtmApi.fetchPlaylist(target.id) }.getOrNull()
                else -> null
            } ?: return@launch
            if (col.tracks.isEmpty()) return@launch
            val list = if (shuffle) col.tracks.shuffled() else col.tracks
            PlayerManager.playQueue(list, 0)
        }
    }

    fun toggleSaveCollection(col: CollectionPage) {
        val card = MusicCard(
            title = col.title,
            subtitle = col.subtitle,
            thumbs = col.thumbs,
            target = if (col.isAlbum) BrowseTarget.Album(col.id) else BrowseTarget.Playlist(col.id)
        )
        LocalStore.toggleSavedCard(card)
    }

    // ------------------------------------------------------------------ Google Account & Sync

    fun openSignInSheet(open: Boolean) {
        _accountState.value = _accountState.value.copy(
            signInSheetOpen = open,
            authError = if (open) null else _accountState.value.authError,
        )
    }

    fun dismissAuthError() {
        _accountState.value = _accountState.value.copy(authError = null)
    }

    fun completeSignInWithCookies(cookies: Map<String, String>) {
        _accountState.value = _accountState.value.copy(
            signInSheetOpen = false,
            signingIn = true,
            authError = null,
        )
        viewModelScope.launch {
            runCatching { YtmApi.inspectSessionFromCookies(cookies) }
                .onSuccess { verified ->
                    YtmApi.authStore?.saveSession(verified)
                    _accountState.value = _accountState.value.copy(
                        session = verified,
                        signingIn = false,
                        authError = null,
                    )
                    refreshRegionContent()
                    syncAccountLibrary()
                }
                .onFailure { e ->
                    _accountState.value = _accountState.value.copy(
                        signingIn = false,
                        authError = e.message ?: "Google sign-in verification failed",
                    )
                }
        }
    }

    fun refreshAccountSessionAndLibrary() {
        val cur = YtmApi.authStore?.currentSession?.takeIf { it.isSignedIn } ?: return
        viewModelScope.launch {
            runCatching { YtmApi.fetchAccountProfileAndChannels(cur) }
                .onSuccess { refreshed ->
                    YtmApi.authStore?.saveSession(refreshed)
                }
            syncAccountLibrary()
        }
    }

    fun syncAccountLibrary() {
        if (YtmApi.authStore?.currentSession?.isSignedIn != true) return
        viewModelScope.launch {
            _accountState.value = _accountState.value.copy(syncingLibrary = true)
            runCatching { YtmApi.fetchSyncedAccountLibrary() }
                .onSuccess { synced ->
                    LocalStore.mergeRemoteLikedTracks(synced.likedTracks)
                    _accountState.value = _accountState.value.copy(
                        syncingLibrary = false,
                        syncedLibrary = synced,
                    )
                }
                .onFailure {
                    _accountState.value = _accountState.value.copy(syncingLibrary = false)
                }
        }
    }

    fun switchAccountChannel(channel: YtChannel) {
        YtmApi.authStore?.switchChannel(channel)
        collectionCache.clear()
        artistCache.clear()
        refreshRegionContent()
        syncAccountLibrary()
    }

    fun signOut() {
        YtmApi.authStore?.signOut()
        _accountState.value = AccountUiState()
        collectionCache.clear()
        artistCache.clear()
        refreshRegionContent()
    }

    // ------------------------------------------------------------------ Spotify Link & Import

    fun openSpotifySignIn(open: Boolean) {
        _spotifyState.value = _spotifyState.value.copy(
            signInSheetOpen = open,
            error = if (open) null else _spotifyState.value.error,
        )
    }

    fun dismissSpotifyStatus() {
        _spotifyState.value = _spotifyState.value.copy(statusMessage = null, error = null)
    }

    fun completeSpotifySignIn(spDc: String) {
        _spotifyState.value = _spotifyState.value.copy(
            signInSheetOpen = false,
            connecting = true,
            error = null,
            statusMessage = null,
        )
        viewModelScope.launch {
            runCatching { SpotifyRepository.connectAndLoadAccount(spDc) }
                .onSuccess { session ->
                    _spotifyState.value = _spotifyState.value.copy(
                        session = session,
                        connecting = false,
                        statusMessage = "Linked Spotify (${session.accountName.ifBlank { "Connected" }}) • ${session.playlists.size} playlists",
                    )
                }
                .onFailure { e ->
                    _spotifyState.value = _spotifyState.value.copy(
                        connecting = false,
                        error = e.message ?: "Spotify connection failed",
                    )
                }
        }
    }

    fun refreshSpotifyLibrary() {
        val spDc = SpotifyRepository.authStore?.currentSession?.spDc?.takeIf { it.isNotBlank() } ?: return
        _spotifyState.value = _spotifyState.value.copy(connecting = true, error = null)
        viewModelScope.launch {
            runCatching { SpotifyRepository.connectAndLoadAccount(spDc) }
                .onSuccess { session ->
                    _spotifyState.value = _spotifyState.value.copy(
                        session = session,
                        connecting = false,
                        statusMessage = "Refreshed ${session.playlists.size} Spotify playlists",
                    )
                }
                .onFailure { e ->
                    _spotifyState.value = _spotifyState.value.copy(
                        connecting = false,
                        error = e.message ?: "Failed to refresh Spotify playlists",
                    )
                }
        }
    }

    fun unlinkSpotify() {
        SpotifyRepository.authStore?.unlink()
        _spotifyState.value = SpotifyUiState()
    }

    fun importSpotifyPlaylist(entry: SpotifyPlaylistEntry) {
        importSpotifySource(entry.source, titleHint = entry.name)
    }

    fun importSpotifyLink(url: String) {
        val source = parseSpotifySource(url)
        if (source == null) {
            _spotifyState.value = _spotifyState.value.copy(
                error = "Paste a valid open.spotify.com/playlist/... URL or Liked Songs link"
            )
            return
        }
        importSpotifySource(source, titleHint = null)
    }

    private fun importSpotifySource(source: SpotifySource, titleHint: String?) {
        if (_spotifyState.value.importing) return
        _spotifyState.value = _spotifyState.value.copy(
            importing = true,
            importStage = "Reading Spotify tracks…",
            importDone = 0,
            importTotal = 0,
            statusMessage = null,
            error = null,
        )
        viewModelScope.launch {
            runCatching {
                SpotifyRepository.importSourceToMusicNow(
                    source = source,
                    titleHint = titleHint,
                    onProgress = { stage, done, total ->
                        _spotifyState.value = _spotifyState.value.copy(
                            importStage = stage,
                            importDone = done,
                            importTotal = total,
                        )
                    },
                )
            }.onSuccess { result ->
                _spotifyState.value = _spotifyState.value.copy(
                    importing = false,
                    importStage = null,
                    statusMessage = "Imported \"${result.title}\": ${result.matchedCount}/${result.totalCount} tracks matched",
                )
            }.onFailure { e ->
                _spotifyState.value = _spotifyState.value.copy(
                    importing = false,
                    importStage = null,
                    error = e.message ?: "Spotify import failed",
                )
            }
        }
    }
}
