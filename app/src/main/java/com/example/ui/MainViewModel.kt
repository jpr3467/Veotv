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
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.model.EpgProgram
import com.example.model.InstalledAddon
import com.example.model.Playlist
import com.example.model.StreamCategory
import com.example.model.VodSourceOption
import com.example.model.WatchHistoryItem
import com.example.parser.M3uTitleCleaner
import com.example.player.PlayerUiState
import com.example.player.VortexPlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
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
    VOD_DETAIL("vod_detail", "Detalle"),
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

data class VodDetailUiState(
    val title: String = "",
    val mediaType: String = "movie", // "movie" or "series"
    val posterUrl: String = "",
    val backgroundUrl: String = "",
    val releaseInfo: String = "",
    val description: String = "",
    val genres: List<String> = emptyList(),
    val m3uChannel: Channel? = null,
    val addonMediaItem: AddonMediaItem? = null,
    val episodes: List<AddonEpisode> = emptyList(),
    val selectedSeason: Int = 1,
    val selectedEpisode: AddonEpisode? = null,
    val sources: List<VodSourceOption> = emptyList(),
    val isLoadingMeta: Boolean = false,
    val isLoadingStreams: Boolean = false,
    val torrentOnlyCount: Int = 0,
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
    val vodDetail: VodDetailUiState = VodDetailUiState()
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
    private val _vodDetail = MutableStateFlow(VodDetailUiState())

    private var vodLoadJob: Job? = null
    private var catalogRefreshJob: Job? = null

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
        _vodDetail
    ) { addons, catalog, loading, vodDetail ->
        AddonSnapshot(addons, catalog, loading, vodDetail)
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
            vodDetail = extra.addonSnapshot.vodDetail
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
                } else if (addons.none { it.isEnabled }) {
                    _addonCatalogItems.value = emptyList()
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
        if (uiState.value.addons.any { it.isEnabled }) {
            catalogRefreshJob?.cancel()
            catalogRefreshJob = viewModelScope.launch {
                kotlinx.coroutines.delay(350)
                refreshAddonCatalogs(query)
            }
        }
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

    fun isVodChannel(channel: Channel): Boolean {
        return channel.category == StreamCategory.PELICULAS ||
            channel.category == StreamCategory.SERIES ||
            channel.maskedStreamUrl.contains(".mp4", ignoreCase = true) ||
            channel.maskedStreamUrl.contains(".mkv", ignoreCase = true) ||
            channel.maskedStreamUrl.contains(".avi", ignoreCase = true)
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
            val epg = if (playable.isVod) emptyList() else repository.getUpcomingEpgForChannel(channel)
            playerController.playStream(playable, epg)
            repository.recordWatchHistory(channel.id, channel.playlistId)
            onOpenPlayer()
        }
    }

    fun openVodFromChannel(channel: Channel, onOpenDetail: () -> Unit) {
        val isSeries = channel.category == StreamCategory.SERIES
        val cleaned = M3uTitleCleaner.clean(channel.name)
        _vodDetail.value = VodDetailUiState(
            title = cleaned.title.ifBlank { channel.name },
            mediaType = if (isSeries) "series" else "movie",
            posterUrl = channel.logoUrl,
            backgroundUrl = channel.logoUrl,
            releaseInfo = listOfNotNull(cleaned.year, channel.rawGroupTitle.takeIf { it.isNotBlank() }).joinToString(" • "),
            m3uChannel = channel,
            isLoadingMeta = true,
            isLoadingStreams = true
        )
        onOpenDetail()

        vodLoadJob?.cancel()
        vodLoadJob = viewModelScope.launch {
            val m3uPlayable = repository.resolvePlayableStream(channel.id)
            val m3uSource = m3uPlayable?.let {
                VodSourceOption(
                    id = "m3u_${channel.id}",
                    title = channel.name,
                    details = "Lista M3U • ${channel.rawGroupTitle}",
                    streamUrl = it.streamUrl,
                    headers = it.headers,
                    sourceBadge = "M3U",
                    isFromM3u = true
                )
            }
            if (m3uSource != null) {
                _vodDetail.update { it.copy(sources = listOf(m3uSource)) }
            }

            // Match M3U title with Stremio/Nuvio catalog / Cinemeta so addons apply automatically
            val matchedAddonItem = repository.resolveMediaMatchForM3uTitle(channel.name, isSeries)
            if (matchedAddonItem == null) {
                _vodDetail.update {
                    it.copy(
                        isLoadingMeta = false,
                        isLoadingStreams = false,
                        errorMessage = if (uiState.value.addons.none { a -> a.isEnabled }) {
                            "Agrega un addon de Stremio o Nuvio para obtener más fuentes y subtítulos."
                        } else null
                    )
                }
                return@launch
            }

            val meta = repository.loadAddonMeta(matchedAddonItem.addonDbId, matchedAddonItem.type, matchedAddonItem.id)
                .getOrNull()

            val episodes = meta?.episodes.orEmpty()
            val targetEpisode = if (matchedAddonItem.type == "series" && episodes.isNotEmpty()) {
                if (cleaned.season != null && cleaned.episode != null) {
                    episodes.firstOrNull { it.season == cleaned.season && it.episode == cleaned.episode }
                        ?: episodes.first()
                } else {
                    episodes.first()
                }
            } else null

            _vodDetail.update { state ->
                state.copy(
                    title = matchedAddonItem.title.ifBlank { state.title },
                    posterUrl = state.posterUrl.ifBlank { meta?.posterUrl.orEmpty().ifBlank { matchedAddonItem.posterUrl } },
                    backgroundUrl = meta?.backgroundUrl.orEmpty().ifBlank { matchedAddonItem.backgroundUrl.ifBlank { state.posterUrl } },
                    releaseInfo = meta?.releaseInfo.orEmpty().ifBlank { matchedAddonItem.releaseInfo.ifBlank { state.releaseInfo } },
                    description = meta?.description.orEmpty().ifBlank { matchedAddonItem.description },
                    genres = meta?.genres.orEmpty(),
                    addonMediaItem = matchedAddonItem,
                    episodes = episodes,
                    selectedSeason = targetEpisode?.season ?: episodes.firstOrNull()?.season ?: 1,
                    selectedEpisode = targetEpisode,
                    isLoadingMeta = false
                )
            }

            val streamTargetId = targetEpisode?.id ?: matchedAddonItem.id
            fetchAndMergeAddonStreams(
                mediaType = matchedAddonItem.type,
                targetId = streamTargetId,
                keepM3uSource = m3uSource
            )
        }
    }

    fun openVodFromAddon(item: AddonMediaItem, onOpenDetail: () -> Unit) {
        _vodDetail.value = VodDetailUiState(
            title = item.title,
            mediaType = item.type,
            posterUrl = item.posterUrl,
            backgroundUrl = item.backgroundUrl.ifBlank { item.posterUrl },
            releaseInfo = item.releaseInfo,
            description = item.description,
            addonMediaItem = item,
            isLoadingMeta = true,
            isLoadingStreams = true
        )
        onOpenDetail()

        vodLoadJob?.cancel()
        vodLoadJob = viewModelScope.launch {
            val meta = repository.loadAddonMeta(item.addonDbId, item.type, item.id).getOrNull()
            val episodes = meta?.episodes.orEmpty()
            val firstEpisode = if (item.type == "series") episodes.firstOrNull() else null

            _vodDetail.update { state ->
                state.copy(
                    posterUrl = state.posterUrl.ifBlank { meta?.posterUrl.orEmpty() },
                    backgroundUrl = meta?.backgroundUrl.orEmpty().ifBlank { state.backgroundUrl },
                    releaseInfo = meta?.releaseInfo.orEmpty().ifBlank { state.releaseInfo },
                    description = meta?.description.orEmpty().ifBlank { state.description },
                    genres = meta?.genres.orEmpty(),
                    episodes = episodes,
                    selectedSeason = firstEpisode?.season ?: 1,
                    selectedEpisode = firstEpisode,
                    isLoadingMeta = false
                )
            }

            val targetId = firstEpisode?.id ?: item.id
            fetchAndMergeAddonStreams(
                mediaType = item.type,
                targetId = targetId,
                keepM3uSource = null
            )
        }
    }

    fun selectVodSeason(season: Int) {
        _vodDetail.update { it.copy(selectedSeason = season) }
    }

    fun loadVodEpisodeStreams(episode: AddonEpisode) {
        val current = _vodDetail.value
        val m3uSource = current.sources.firstOrNull { it.isFromM3u }
        _vodDetail.update {
            it.copy(
                selectedEpisode = episode,
                isLoadingStreams = true,
                errorMessage = null,
                torrentOnlyCount = 0
            )
        }
        vodLoadJob?.cancel()
        vodLoadJob = viewModelScope.launch {
            fetchAndMergeAddonStreams(
                mediaType = "series",
                targetId = episode.id,
                keepM3uSource = m3uSource
            )
        }
    }

    fun refreshVodAddonStreams() {
        val current = _vodDetail.value
        val media = current.addonMediaItem
        val m3uChannel = current.m3uChannel
        if (media == null && m3uChannel != null) {
            openVodFromChannel(m3uChannel) {}
            return
        }
        if (media == null) return
        val targetId = current.selectedEpisode?.id ?: media.id
        val m3uSource = current.sources.firstOrNull { it.isFromM3u }
        _vodDetail.update { it.copy(isLoadingStreams = true, errorMessage = null, torrentOnlyCount = 0) }
        vodLoadJob?.cancel()
        vodLoadJob = viewModelScope.launch {
            fetchAndMergeAddonStreams(
                mediaType = media.type,
                targetId = targetId,
                keepM3uSource = m3uSource
            )
        }
    }

    private suspend fun fetchAndMergeAddonStreams(
        mediaType: String,
        targetId: String,
        keepM3uSource: VodSourceOption?
    ) {
        val baseList = listOfNotNull(keepM3uSource)
        if (uiState.value.addons.none { it.isEnabled }) {
            _vodDetail.update {
                it.copy(
                    sources = baseList,
                    isLoadingStreams = false,
                    errorMessage = if (baseList.isEmpty()) "No hay addons de Stremio o Nuvio activos." else null
                )
            }
            return
        }

        repository.loadStreamsForMedia(mediaType, targetId)
            .onSuccess { result ->
                val addonSources = result.streams.mapIndexed { idx, opt ->
                    val badgeParts = listOfNotNull(
                        opt.addonName,
                        opt.qualityTag.takeIf { it.isNotBlank() },
                        opt.languageHint.takeIf { it.isNotBlank() }
                    )
                    VodSourceOption(
                        id = "addon_${idx}_${opt.streamUrl.hashCode()}",
                        title = opt.title,
                        details = opt.subtitleInfo,
                        streamUrl = opt.streamUrl,
                        headers = opt.headers,
                        sourceBadge = badgeParts.joinToString(" • "),
                        externalSubtitles = opt.externalSubtitles,
                        isFromM3u = false
                    )
                }
                val combined = (baseList + addonSources).distinctBy { it.streamUrl }
                val message = when {
                    combined.isNotEmpty() -> null
                    result.torrentOnlyCount > 0 ->
                        "Tus addons devolvieron ${result.torrentOnlyCount} enlaces P2P (torrent) sin servidor HTTP/Debrid directo. Usa un addon HTTP como Nuvio o configura Debrid."
                    else -> "Ningún addon activo devolvió enlaces reproducibles para este título."
                }
                _vodDetail.update {
                    it.copy(
                        sources = combined,
                        isLoadingStreams = false,
                        torrentOnlyCount = result.torrentOnlyCount,
                        errorMessage = message
                    )
                }
                // Update active player sources if already playing this title
                if (playerState.value.isVodContent && playerState.value.activeChannel?.name == _vodDetail.value.title) {
                    playerController.updateVodContext(combined, _vodDetail.value.episodes, _vodDetail.value.description)
                }
            }
            .onFailure { err ->
                _vodDetail.update {
                    it.copy(
                        sources = baseList,
                        isLoadingStreams = false,
                        errorMessage = err.message ?: "Error al consultar los addons."
                    )
                }
            }
    }

    fun playVodSource(source: VodSourceOption, onOpenPlayer: () -> Unit) {
        val detail = _vodDetail.value
        val ep = detail.selectedEpisode
        val epLabel = ep?.let { "T${it.season}:E${it.episode} • ${it.title}" }.orEmpty()
        val channel = detail.m3uChannel ?: Channel(
            id = -(detail.addonMediaItem?.id ?: detail.title).hashCode().toLong().let { if (it == 0L) 1L else it },
            playlistId = -1L,
            name = detail.title,
            tvgId = detail.addonMediaItem?.id.orEmpty(),
            tvgName = detail.title,
            logoUrl = detail.posterUrl,
            rawGroupTitle = source.sourceBadge,
            category = if (detail.mediaType == "series") StreamCategory.SERIES else StreamCategory.PELICULAS,
            maskedStreamUrl = source.sourceBadge,
            language = "",
            country = "",
            isFavorite = false,
            isFeatured = false,
            sortOrder = 0
        )

        val playable = PlayableStream(
            channel = channel,
            streamUrl = source.streamUrl,
            headers = source.headers,
            externalSubtitles = source.externalSubtitles,
            isVod = true,
            overview = ep?.overview?.ifBlank { detail.description } ?: detail.description,
            seasonEpisodeLabel = epLabel,
            sourceLabel = source.sourceBadge
        )

        playerController.playStream(
            stream = playable,
            epgPrograms = emptyList(),
            vodSources = detail.sources,
            episodes = detail.episodes,
            activeEpisodeId = ep?.id
        )

        detail.m3uChannel?.let { m3u ->
            viewModelScope.launch {
                repository.recordWatchHistory(m3u.id, m3u.playlistId)
            }
        }
        onOpenPlayer()
    }

    fun switchVodSourceInPlayer(source: VodSourceOption) {
        val currentState = playerState.value
        val channel = currentState.activeChannel ?: return
        val playable = PlayableStream(
            channel = channel,
            streamUrl = source.streamUrl,
            headers = source.headers,
            externalSubtitles = source.externalSubtitles,
            isVod = true,
            overview = currentState.mediaOverview,
            seasonEpisodeLabel = currentState.seasonEpisodeLabel,
            sourceLabel = source.sourceBadge
        )
        playerController.playStream(
            stream = playable,
            epgPrograms = emptyList(),
            vodSources = currentState.vodSources,
            episodes = currentState.episodes,
            activeEpisodeId = currentState.activeEpisodeId
        )
    }

    fun playVodEpisodeInPlayer(episode: AddonEpisode) {
        val detail = _vodDetail.value
        _vodDetail.update { it.copy(selectedEpisode = episode, isLoadingStreams = true) }
        vodLoadJob?.cancel()
        vodLoadJob = viewModelScope.launch {
            val m3uSource = detail.sources.firstOrNull { it.isFromM3u }
            fetchAndMergeAddonStreams(
                mediaType = "series",
                targetId = episode.id,
                keepM3uSource = m3uSource
            )
            val bestSource = _vodDetail.value.sources.firstOrNull()
            if (bestSource != null) {
                playVodSource(bestSource) {}
            } else {
                _importFeedback.update {
                    it.copy(errorMessage = "No se encontraron enlaces reproducibles para ${episode.title}.")
                }
            }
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
                    if (_vodDetail.value.title.isNotBlank()) {
                        refreshVodAddonStreams()
                    }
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
            if (_vodDetail.value.title.isNotBlank()) {
                refreshVodAddonStreams()
            }
        }
    }

    fun deleteAddon(addonId: Long) {
        viewModelScope.launch {
            repository.deleteAddon(addonId)
            _importFeedback.value = ImportFeedbackState(successMessage = "Addon eliminado.")
            refreshAddonCatalogs()
            if (_vodDetail.value.title.isNotBlank()) {
                refreshVodAddonStreams()
            }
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

    fun toggleFavorite(channel: Channel) {
        if (channel.id <= 0L) return
        viewModelScope.launch {
            val nextFav = !channel.isFavorite
            repository.toggleFavorite(channel.id, nextFav)
            val updated = channel.copy(isFavorite = nextFav)
            _vodDetail.update { current ->
                if (current.m3uChannel?.id == channel.id) current.copy(m3uChannel = updated) else current
            }
            _selectedChannelInfo.update { current ->
                if (current?.channel?.id == channel.id) current.copy(channel = updated) else current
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
        val vodDetail: VodDetailUiState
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
