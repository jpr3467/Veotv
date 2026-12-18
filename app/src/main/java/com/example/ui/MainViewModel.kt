package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.IptvRepository
import com.example.data.repository.PlayableStream
import com.example.model.AddonEpisode
import com.example.model.AddonMediaItem
import com.example.model.AddonPlatform
import com.example.model.AddonStreamOption
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.model.EpgProgram
import com.example.model.InstalledAddon
import com.example.model.Playlist
import com.example.model.StreamCategory
import com.example.model.WatchHistoryItem
import com.example.player.PlayerUiState
import com.example.player.VortexPlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppDestination(val route: String, val label: String) {
    HOME("home", "Inicio"),
    LIVE_CHANNELS("live_channels", "Canales"),
    MOVIES_SERIES("movies_series", "Películas y Series"),
    EPG("epg", "Guía EPG"),
    FAVORITES("favorites", "Favoritos"),
    PLAYLISTS("playlists", "Listas M3U"),
    HISTORY("history", "Historial"),
    SEARCH("search", "Buscar"),
    PLAYER("player", "Reproductor")
}

enum class MoviesSeriesFilter(val label: String, val category: StreamCategory?) {
    ALL("Todo", null),
    MOVIES("Películas", StreamCategory.PELICULAS),
    SERIES("Series", StreamCategory.SERIES)
}

data class ImportFeedbackState(
    val isImporting: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

data class AddonSelectionState(
    val selectedMedia: AddonMediaItem? = null,
    val episodes: List<AddonEpisode> = emptyList(),
    val streams: List<AddonStreamOption> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class MainUiState(
    val playlists: List<Playlist> = emptyList(),
    val totalChannelCount: Int = 0,
    val featuredChannels: List<ChannelWithEpg> = emptyList(),
    val liveChannels: List<ChannelWithEpg> = emptyList(),
    val hasMoreLiveChannels: Boolean = false,
    val moviesSeriesChannels: List<ChannelWithEpg> = emptyList(),
    val hasMoreMoviesSeries: Boolean = false,
    val moviesSeriesFilter: MoviesSeriesFilter = MoviesSeriesFilter.ALL,
    val moviesSeriesQuery: String = "",
    val favoriteChannels: List<ChannelWithEpg> = emptyList(),
    val watchHistory: List<WatchHistoryItem> = emptyList(),
    val quickSwitcherChannels: List<ChannelWithEpg> = emptyList(),
    val categoryCounts: Map<StreamCategory, Int> = emptyMap(),
    val selectedCategory: StreamCategory? = null,
    val searchQuery: String = "",
    val searchResults: List<ChannelWithEpg> = emptyList(),
    val hasMoreSearchResults: Boolean = false,
    val epgProgramsByChannel: Map<String, List<EpgProgram>> = emptyMap(),
    val importFeedback: ImportFeedbackState = ImportFeedbackState(),
    val hasEpgData: Boolean = false,
    val addons: List<InstalledAddon> = emptyList(),
    val addonCatalogItems: List<AddonMediaItem> = emptyList(),
    val isLoadingAddonCatalog: Boolean = false,
    val addonSelection: AddonSelectionState = AddonSelectionState()
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = IptvRepository(application.applicationContext)
    val playerController = VortexPlayerController(application.applicationContext, viewModelScope)

    private val _selectedCategory = MutableStateFlow<StreamCategory?>(null)
    private val _liveLimit = MutableStateFlow(120)

    private val _moviesSeriesFilter = MutableStateFlow(MoviesSeriesFilter.ALL)
    private val _moviesSeriesQuery = MutableStateFlow("")
    private val _moviesSeriesLimit = MutableStateFlow(120)

    private val _searchQuery = MutableStateFlow("")
    private val _searchLimit = MutableStateFlow(120)

    private val _importFeedback = MutableStateFlow(ImportFeedbackState())
    private val _selectedChannelInfo = MutableStateFlow<ChannelWithEpg?>(null)
    val selectedChannelInfo: StateFlow<ChannelWithEpg?> = _selectedChannelInfo.asStateFlow()

    private val _addonCatalogItems = MutableStateFlow<List<AddonMediaItem>>(emptyList())
    private val _isLoadingAddonCatalog = MutableStateFlow(false)
    private val _addonSelection = MutableStateFlow(AddonSelectionState())

    val playerState: StateFlow<PlayerUiState> = playerController.uiState

    private val nowWindowStart = System.currentTimeMillis() - 2 * 3600_000L
    private val nowWindowEnd = System.currentTimeMillis() + 12 * 3600_000L

    private val epgGroupedFlow = repository.observeEpgWindow(nowWindowStart, nowWindowEnd)
        .combine(MutableStateFlow(Unit)) { epgList, _ ->
            epgList.groupBy { it.channelEpgId.lowercase() }
        }
        .flowOn(Dispatchers.Default)

    private val liveChannelsPagedFlow = combine(_selectedCategory, _liveLimit) { cat, limit ->
        cat to limit
    }.flatMapLatest { (cat, limit) ->
        repository.observeChannelsByCategoryPaged(cat, limit)
    }

    private val moviesSeriesPagedFlow = combine(
        _moviesSeriesFilter,
        _moviesSeriesQuery.debounce(180),
        _moviesSeriesLimit
    ) { filter, query, limit ->
        Triple(filter.category, query, limit)
    }.flatMapLatest { (cat, query, limit) ->
        repository.observeMoviesAndSeriesPaged(cat, query, limit)
    }

    private val searchPagedFlow = combine(
        _searchQuery.debounce(180),
        _searchLimit
    ) { query, limit ->
        query to limit
    }.flatMapLatest { (query, limit) ->
        repository.searchActiveChannelsPaged(query, limit)
    }

    private val metaSummaryFlow = combine(
        repository.observePlaylists(),
        repository.observeActiveChannelCount(),
        repository.observeCategoryCounts(),
        repository.observeFeaturedChannels(20),
        repository.observeFavoriteChannels()
    ) { playlists, totalCount, categoryCounts, featured, favorites ->
        MetaSummary(playlists, totalCount, categoryCounts, featured, favorites)
    }

    private val pagedListsFlow = combine(
        liveChannelsPagedFlow,
        moviesSeriesPagedFlow,
        searchPagedFlow,
        repository.observeQuickSwitcherChannels(80),
        repository.observeWatchHistory()
    ) { live, moviesSeries, search, switcher, history ->
        PagedLists(live, moviesSeries, search, switcher, history)
    }

    private val addonsCombinedFlow = combine(
        repository.observeAddons(),
        _addonCatalogItems,
        _isLoadingAddonCatalog,
        _addonSelection
    ) { addons, catalog, loading, selection ->
        AddonSnapshot(addons, catalog, loading, selection)
    }

    private val filterControlStateFlow = combine(
        _selectedCategory,
        _liveLimit,
        _moviesSeriesFilter,
        _moviesSeriesQuery,
        _moviesSeriesLimit
    ) { cat, liveLim, msFilter, msQuery, msLim ->
        FilterControls(cat, liveLim, msFilter, msQuery, msLim)
    }

    val uiState: StateFlow<MainUiState> = combine(
        metaSummaryFlow,
        pagedListsFlow,
        epgGroupedFlow,
        filterControlStateFlow,
        combine(_searchQuery, _searchLimit, _importFeedback, addonsCombinedFlow) { sq, sl, fb, ad ->
            ExtraUiControls(sq, sl, fb, ad)
        }
    ) { meta, paged, epgGrouped, filters, extra ->
        val now = System.currentTimeMillis()
        fun enrichList(list: List<Channel>): List<ChannelWithEpg> {
            return list.map { ch ->
                val key = ch.tvgId.ifBlank { ch.tvgName.ifBlank { ch.name } }.lowercase()
                val progs = epgGrouped[key].orEmpty()
                val current = progs.firstOrNull { now in it.startTimeMillis..it.endTimeMillis }
                val next = progs.firstOrNull { it.startTimeMillis > now }
                ChannelWithEpg(channel = ch, currentProgram = current, nextProgram = next)
            }
        }

        val enrichedLive = enrichList(paged.live)
        val enrichedMovies = enrichList(paged.moviesSeries)
        val enrichedSearch = enrichList(paged.search)

        MainUiState(
            playlists = meta.playlists,
            totalChannelCount = meta.totalCount,
            featuredChannels = enrichList(meta.featured),
            liveChannels = enrichedLive,
            hasMoreLiveChannels = paged.live.size >= filters.liveLimit,
            moviesSeriesChannels = enrichedMovies,
            hasMoreMoviesSeries = paged.moviesSeries.size >= filters.moviesSeriesLimit,
            moviesSeriesFilter = filters.moviesSeriesFilter,
            moviesSeriesQuery = filters.moviesSeriesQuery,
            favoriteChannels = enrichList(meta.favorites),
            watchHistory = paged.history,
            quickSwitcherChannels = enrichList(paged.switcher),
            categoryCounts = meta.categoryCounts,
            selectedCategory = filters.selectedCategory,
            searchQuery = extra.searchQuery,
            searchResults = enrichedSearch,
            hasMoreSearchResults = paged.search.size >= extra.searchLimit,
            epgProgramsByChannel = epgGrouped,
            importFeedback = extra.feedback,
            hasEpgData = epgGrouped.isNotEmpty(),
            addons = extra.addonSnapshot.addons,
            addonCatalogItems = extra.addonSnapshot.catalogItems,
            isLoadingAddonCatalog = extra.addonSnapshot.isLoadingCatalog,
            addonSelection = extra.addonSnapshot.selection
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MainUiState()
        )

    init {
        viewModelScope.launch {
            repository.observeAddons().collect { addons ->
                if (addons.any { it.isEnabled } && _addonCatalogItems.value.isEmpty()) {
                    refreshAddonCatalogs()
                }
            }
        }
    }

    fun selectCategory(category: StreamCategory?) {
        _selectedCategory.value = category
        _liveLimit.value = 120
    }

    fun loadMoreLiveChannels() {
        _liveLimit.update { it + 120 }
    }

    fun selectMoviesSeriesFilter(filter: MoviesSeriesFilter) {
        _moviesSeriesFilter.value = filter
        _moviesSeriesLimit.value = 120
        refreshAddonCatalogs()
    }

    fun updateMoviesSeriesQuery(query: String) {
        _moviesSeriesQuery.value = query
        _moviesSeriesLimit.value = 120
    }

    fun loadMoreMoviesSeries() {
        _moviesSeriesLimit.update { it + 120 }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        _searchLimit.value = 120
    }

    fun loadMoreSearchResults() {
        _searchLimit.update { it + 120 }
    }

    fun showChannelInfo(channel: ChannelWithEpg?) {
        _selectedChannelInfo.value = channel
    }

    fun playChannel(channel: Channel, onOpenPlayer: () -> Unit = {}) {
        viewModelScope.launch {
            val playable = repository.resolvePlayableStream(channel.id)
            if (playable == null) {
                _importFeedback.update {
                    it.copy(errorMessage = "No se pudo descifrar la URL del canal seleccionado.")
                }
                return@launch
            }
            val epg = repository.getUpcomingEpgForChannel(channel)
            playerController.playStream(playable, epg)
            repository.recordWatchHistory(channel.id, channel.playlistId)
            onOpenPlayer()
        }
    }

    fun installAddon(manifestUrl: String, platform: AddonPlatform) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.installAddon(manifestUrl, platform)
                .onSuccess { addon ->
                    _importFeedback.value = ImportFeedbackState(
                        successMessage = "Addon ${addon.platform.displayName} \"${addon.name}\" agregado."
                    )
                    refreshAddonCatalogs()
                }
                .onFailure { err ->
                    _importFeedback.value = ImportFeedbackState(
                        errorMessage = err.message ?: "No se pudo instalar el addon."
                    )
                }
        }
    }

    fun toggleAddonEnabled(addonId: Long, enabled: Boolean) {
        viewModelScope.launch {
            repository.setAddonEnabled(addonId, enabled)
            refreshAddonCatalogs()
        }
    }

    fun deleteAddon(addonId: Long) {
        viewModelScope.launch {
            repository.deleteAddon(addonId)
            _importFeedback.value = ImportFeedbackState(successMessage = "Addon eliminado.")
            refreshAddonCatalogs()
        }
    }

    fun refreshAddonCatalogs(searchQuery: String = _moviesSeriesQuery.value) {
        viewModelScope.launch {
            _isLoadingAddonCatalog.value = true
            val typeFilter = when (_moviesSeriesFilter.value) {
                MoviesSeriesFilter.ALL -> null
                MoviesSeriesFilter.MOVIES -> "movie"
                MoviesSeriesFilter.SERIES -> "series"
            }
            repository.loadAddonCatalogs(typeFilter = typeFilter, searchQuery = searchQuery)
                .onSuccess { items -> _addonCatalogItems.value = items }
            _isLoadingAddonCatalog.value = false
        }
    }

    fun openAddonMedia(item: AddonMediaItem) {
        viewModelScope.launch {
            _addonSelection.value = AddonSelectionState(
                selectedMedia = item,
                isLoading = true
            )
            if (item.type == "series") {
                val episodes = repository.loadSeriesEpisodes(item.addonDbId, item.type, item.id)
                    .getOrDefault(emptyList())
                if (episodes.isNotEmpty()) {
                    _addonSelection.update {
                        it.copy(episodes = episodes, isLoading = false)
                    }
                    return@launch
                }
            }
            val streamsRes = repository.loadStreamsForMedia(item.type, item.id)
            streamsRes.onSuccess { streams ->
                _addonSelection.update {
                    it.copy(
                        streams = streams,
                        isLoading = false,
                        errorMessage = if (streams.isEmpty()) "Ningún addon activo devolvió enlaces para este título." else null
                    )
                }
            }.onFailure { err ->
                _addonSelection.update {
                    it.copy(isLoading = false, errorMessage = err.message ?: "Error al buscar enlaces.")
                }
            }
        }
    }

    fun loadEpisodeStreams(item: AddonMediaItem, episode: AddonEpisode) {
        viewModelScope.launch {
            _addonSelection.update { it.copy(isLoading = true, errorMessage = null, streams = emptyList()) }
            repository.loadStreamsForMedia("series", episode.id)
                .onSuccess { streams ->
                    _addonSelection.update {
                        it.copy(
                            streams = streams,
                            isLoading = false,
                            errorMessage = if (streams.isEmpty()) "No se encontraron enlaces para este episodio." else null
                        )
                    }
                }
                .onFailure { err ->
                    _addonSelection.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Error al cargar episodio.")
                    }
                }
        }
    }

    fun playAddonStream(media: AddonMediaItem, stream: AddonStreamOption, onOpenPlayer: () -> Unit) {
        val syntheticChannel = Channel(
            id = -media.id.hashCode().toLong().let { if (it == 0L) -1L else it },
            playlistId = -1L,
            name = media.title,
            tvgId = media.id,
            tvgName = media.title,
            logoUrl = media.posterUrl,
            rawGroupTitle = stream.addonName,
            category = if (media.type == "series") StreamCategory.SERIES else StreamCategory.PELICULAS,
            maskedStreamUrl = stream.addonName,
            language = "",
            country = "",
            isFavorite = false,
            isFeatured = false,
            sortOrder = 0
        )
        val playable = PlayableStream(
            channel = syntheticChannel,
            streamUrl = stream.streamUrl,
            headers = stream.headers,
            externalSubtitles = stream.externalSubtitles
        )
        _addonSelection.value = AddonSelectionState()
        playerController.playStream(playable)
        onOpenPlayer()
    }

    fun dismissAddonSelection() {
        _addonSelection.value = AddonSelectionState()
    }

    fun toggleFavorite(channel: Channel) {
        if (channel.id <= 0L) return
        viewModelScope.launch {
            repository.toggleFavorite(channel.id, !channel.isFavorite)
            val active = playerState.value.activeChannel
            if (active?.id == channel.id) {
                val updated = active.copy(isFavorite = !channel.isFavorite)
                _selectedChannelInfo.update { current ->
                    if (current?.channel?.id == channel.id) current.copy(channel = updated) else current
                }
            }
        }
    }

    fun importFromUrl(
        name: String,
        url: String,
        epgUrl: String?,
        username: String,
        password: String,
        userAgent: String
    ) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.importPlaylistFromUrl(name, url, epgUrl, username, password, userAgent)
                .onSuccess { playlist ->
                    _importFeedback.value = ImportFeedbackState(
                        successMessage = "Lista \"${playlist.name}\" importada (${playlist.channelCount} canales)."
                    )
                }
                .onFailure { err ->
                    _importFeedback.value = ImportFeedbackState(
                        errorMessage = err.message ?: "Error al importar la lista desde URL."
                    )
                }
        }
    }

    fun importFromFile(name: String, uri: Uri, displayFileName: String, epgUrl: String?) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.importPlaylistFromUri(name, uri, displayFileName, epgUrl)
                .onSuccess { playlist ->
                    _importFeedback.value = ImportFeedbackState(
                        successMessage = "Archivo \"${playlist.name}\" importado (${playlist.channelCount} canales)."
                    )
                }
                .onFailure { err ->
                    _importFeedback.value = ImportFeedbackState(
                        errorMessage = err.message ?: "No se pudo importar el archivo M3U/M3U8."
                    )
                }
        }
    }

    fun editPlaylist(
        playlistId: Long,
        newName: String,
        newUrlOrPath: String?,
        newEpgUrl: String?,
        newUsername: String?,
        newPassword: String?,
        newUserAgent: String?,
        clearCredentials: Boolean
    ) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.updatePlaylist(
                playlistId, newName, newUrlOrPath, newEpgUrl, newUsername, newPassword, newUserAgent, clearCredentials
            ).onSuccess { playlist ->
                _importFeedback.value = ImportFeedbackState(successMessage = "Lista \"${playlist.name}\" actualizada.")
            }.onFailure { err ->
                _importFeedback.value = ImportFeedbackState(errorMessage = err.message ?: "No se pudo actualizar la lista.")
            }
        }
    }

    fun refreshPlaylist(playlistId: Long) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.refreshPlaylist(playlistId)
                .onSuccess { count -> _importFeedback.value = ImportFeedbackState(successMessage = "Lista actualizada ($count canales).") }
                .onFailure { err -> _importFeedback.value = ImportFeedbackState(errorMessage = err.message ?: "Error al actualizar la lista.") }
        }
    }

    fun refreshEpg(playlistId: Long) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.refreshEpgForPlaylist(playlistId)
                .onSuccess { count -> _importFeedback.value = ImportFeedbackState(successMessage = "Guía EPG actualizada ($count programas).") }
                .onFailure { err -> _importFeedback.value = ImportFeedbackState(errorMessage = err.message ?: "No se pudo cargar la guía EPG.") }
        }
    }

    fun togglePlaylistActive(playlistId: Long, active: Boolean) {
        viewModelScope.launch { repository.setPlaylistActive(playlistId, active) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            if (playerState.value.activeChannel?.playlistId == playlistId) {
                playerController.stopPlayback()
            }
            repository.deletePlaylist(playlistId)
            _importFeedback.value = ImportFeedbackState(successMessage = "Lista eliminada.")
        }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearWatchHistory() }
    }

    fun clearFeedback() {
        _importFeedback.value = ImportFeedbackState()
    }

    override fun onCleared() {
        playerController.release()
        super.onCleared()
    }

    private data class MetaSummary(
        val playlists: List<Playlist>,
        val totalCount: Int,
        val categoryCounts: Map<StreamCategory, Int>,
        val featured: List<Channel>,
        val favorites: List<Channel>
    )

    private data class PagedLists(
        val live: List<Channel>,
        val moviesSeries: List<Channel>,
        val search: List<Channel>,
        val switcher: List<Channel>,
        val history: List<WatchHistoryItem>
    )

    private data class AddonSnapshot(
        val addons: List<InstalledAddon>,
        val catalogItems: List<AddonMediaItem>,
        val isLoadingCatalog: Boolean,
        val selection: AddonSelectionState
    )

    private data class FilterControls(
        val selectedCategory: StreamCategory?,
        val liveLimit: Int,
        val moviesSeriesFilter: MoviesSeriesFilter,
        val moviesSeriesQuery: String,
        val moviesSeriesLimit: Int
    )

    private data class ExtraUiControls(
        val searchQuery: String,
        val searchLimit: Int,
        val feedback: ImportFeedbackState,
        val addonSnapshot: AddonSnapshot
    )
}
