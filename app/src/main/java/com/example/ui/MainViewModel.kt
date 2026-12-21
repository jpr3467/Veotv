package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cloud.CloudSyncRepository
import com.example.data.cloud.CloudSyncStatus
import com.example.data.cloud.FirebaseAvailability
import com.example.data.repository.AddonCatalogBundle
import com.example.data.repository.IptvRepository
import com.example.data.repository.PhoneAccountRepository
import com.example.data.repository.PlayableStream
import com.example.model.AddonEpisode
import com.example.model.AddonMediaItem
import com.example.model.AddonPlatform
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.model.DebridProvider
import com.example.model.EditorialCarousel
import com.example.model.EpgProgram
import com.example.model.InstalledAddon
import com.example.model.PhoneAccountProfile
import com.example.model.Playlist
import com.example.model.StreamCategory
import com.example.model.TorrentBridgeConfig
import com.example.model.VodSourceOption
import com.example.model.VodWatchProgress
import com.example.model.WatchHistoryItem
import com.example.parser.M3uTitleCleaner
import com.example.player.PlayerUiState
import com.example.player.VortexPlayerController
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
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
    val progressText: String? = null,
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
    val savedProgress: VodWatchProgress? = null,
    val errorMessage: String? = null
)

data class MainUiState(
    val playlists: List<Playlist> = emptyList(),
    val totalChannelCount: Int = 0,
    val vodMoviesCount: Int = 0,
    val vodSeriesCount: Int = 0,
    val featuredChannels: List<ChannelWithEpg> = emptyList(),
    val liveChannels: List<ChannelWithEpg> = emptyList(),
    val hasMoreLiveChannels: Boolean = false,
    val moviesSeriesChannels: List<ChannelWithEpg> = emptyList(),
    val vodLiveQueryMatches: List<ChannelWithEpg> = emptyList(),
    val hasMoreMoviesSeries: Boolean = false,
    val moviesSeriesFilter: MoviesSeriesFilter = MoviesSeriesFilter.ALL,
    val moviesSeriesQuery: String = "",
    val favoriteChannels: List<ChannelWithEpg> = emptyList(),
    val watchHistory: List<WatchHistoryItem> = emptyList(),
    val vodWatchHistory: List<VodWatchProgress> = emptyList(),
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
    val editorialCarousels: List<EditorialCarousel> = emptyList(),
    val hasMoreAddonCatalog: Boolean = false,
    val isLoadingAddonCatalog: Boolean = false,
    val vodDetail: VodDetailUiState = VodDetailUiState(),
    val cloudSyncStatus: CloudSyncStatus = CloudSyncStatus.Idle,
    val phoneAccount: PhoneAccountProfile? = null,
    val torrentBridgeConfig: TorrentBridgeConfig = TorrentBridgeConfig()
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MainViewModel(
    appContext: Context,
    databaseId: String,
    val currentUserId: String
) : ViewModel() {

    private val repository = IptvRepository(appContext)
    private val phoneAccountRepo = PhoneAccountRepository(appContext, repository)
    private val cloudSync: CloudSyncRepository? = if (
        currentUserId.isNotBlank() && FirebaseAvailability.isReady(appContext)
    ) {
        runCatching { CloudSyncRepository(FirebaseFirestore.getInstance(databaseId)) }.getOrNull()
    } else null
    val playerController = VortexPlayerController(appContext, viewModelScope)

    private val _selectedCategory = MutableStateFlow<StreamCategory?>(null)
    private val _liveLimit = MutableStateFlow(90)

    private val _moviesSeriesFilter = MutableStateFlow(MoviesSeriesFilter.ALL)
    private val _moviesSeriesQuery = MutableStateFlow("")
    private val _moviesSeriesLimit = MutableStateFlow(100)

    private val _searchQuery = MutableStateFlow("")
    private val _searchLimit = MutableStateFlow(90)

    private val _importFeedback = MutableStateFlow(ImportFeedbackState())
    private val _selectedChannelInfo = MutableStateFlow<ChannelWithEpg?>(null)
    val selectedChannelInfo: StateFlow<ChannelWithEpg?> = _selectedChannelInfo.asStateFlow()

    private val _addonCatalogBundle = MutableStateFlow(AddonCatalogBundle())
    private val _isLoadingAddonCatalog = MutableStateFlow(false)
    private val _addonCatalogSkip = MutableStateFlow(0)
    private val _vodDetail = MutableStateFlow(VodDetailUiState())
    private val _cloudSyncStatus = MutableStateFlow<CloudSyncStatus>(CloudSyncStatus.Idle)
    private val _torrentBridgeConfig = MutableStateFlow(repository.getTorrentBridgeConfig())

    private var vodLoadJob: Job? = null
    private var catalogRefreshJob: Job? = null
    private var cloudSyncJob: Job? = null
    private var activeVodRecord: ActiveVodRecord? = null
    private var lastVaultSyncAtMs: Long = 0L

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

    private val vodLiveQueryMatchesFlow = _moviesSeriesQuery
        .debounce(180)
        .flatMapLatest { query ->
            repository.observeLiveChannelsMatchingQuery(query, limit = 30)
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

    private val editorialCarouselsFlow = combine(
        _addonCatalogBundle,
        _moviesSeriesQuery,
        moviesSeriesPagedFlow,
        repository.observeMusicAndConcertChannels(20)
    ) { bundle, query, vodList, musicList ->
        if (query.isNotBlank()) {
            emptyList()
        } else {
            val vodWrapped = vodList.map { ChannelWithEpg(channel = it) }
            val musicWrapped = musicList.map { ChannelWithEpg(channel = it) }
            buildEditorialCarousels(
                bundle = bundle,
                vodChannels = vodWrapped,
                musicChannels = musicWrapped
            )
        }
    }.flowOn(Dispatchers.Default)

    private val vodCountsAndMusicFlow = combine(
        repository.observeVodMoviesCount(),
        repository.observeVodSeriesCount(),
        editorialCarouselsFlow,
        vodLiveQueryMatchesFlow
    ) { mCount, sCount, carousels, liveMatches ->
        VodExtraMeta(mCount, sCount, carousels, liveMatches)
    }

    private val historyCombinedFlow = combine(
        repository.observeWatchHistory(),
        repository.observeVodWatchHistory(),
        phoneAccountRepo.activeProfile,
        _torrentBridgeConfig
    ) { liveHistory, vodHistory, phoneProfile, bridgeCfg ->
        AccountAndHistorySnapshot(liveHistory, vodHistory, phoneProfile, bridgeCfg)
    }

    private val pagedListsFlow = combine(
        liveChannelsPagedFlow,
        moviesSeriesPagedFlow,
        searchPagedFlow,
        repository.observeQuickSwitcherChannels(80),
        historyCombinedFlow
    ) { live, moviesSeries, search, switcher, acctHist ->
        PagedLists(live, moviesSeries, search, switcher, acctHist)
    }

    private val addonsCombinedFlow = combine(
        repository.observeAddons(),
        _addonCatalogBundle,
        _isLoadingAddonCatalog,
        _vodDetail,
        _cloudSyncStatus
    ) { addons, bundle, loading, vodDetail, syncStatus ->
        AddonSnapshot(addons, bundle, loading, vodDetail, syncStatus)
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
        vodCountsAndMusicFlow,
        pagedListsFlow,
        epgGroupedFlow,
        combine(
            filterControlStateFlow,
            _searchQuery,
            _searchLimit,
            _importFeedback,
            addonsCombinedFlow
        ) { filters, sq, sl, fb, ad ->
            ExtraUiControls(filters, sq, sl, fb, ad)
        }
    ) { meta, vodMeta, paged, epgGrouped, extra ->
        val filters = extra.filters
        val now = System.currentTimeMillis()
        fun enrichList(list: List<Channel>): List<ChannelWithEpg> {
            if (list.isEmpty()) return emptyList()
            if (epgGrouped.isEmpty()) return list.map { ChannelWithEpg(channel = it) }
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
        val enrichedVodLiveMatches = enrichList(vodMeta.liveMatches)

        val bundle = extra.addonSnapshot.catalogBundle

        MainUiState(
            playlists = meta.playlists,
            totalChannelCount = meta.totalCount,
            vodMoviesCount = vodMeta.moviesCount,
            vodSeriesCount = vodMeta.seriesCount,
            featuredChannels = enrichList(meta.featured),
            liveChannels = enrichedLive,
            hasMoreLiveChannels = paged.live.size >= filters.liveLimit,
            moviesSeriesChannels = enrichedMovies,
            vodLiveQueryMatches = enrichedVodLiveMatches,
            hasMoreMoviesSeries = paged.moviesSeries.size >= filters.moviesSeriesLimit,
            moviesSeriesFilter = filters.moviesSeriesFilter,
            moviesSeriesQuery = filters.moviesSeriesQuery,
            favoriteChannels = enrichList(meta.favorites),
            watchHistory = paged.accountAndHistory.liveHistory,
            vodWatchHistory = paged.accountAndHistory.vodHistory,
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
            addonCatalogItems = bundle.allItems,
            editorialCarousels = vodMeta.carousels,
            hasMoreAddonCatalog = bundle.hasMore,
            isLoadingAddonCatalog = extra.addonSnapshot.isLoadingCatalog,
            vodDetail = extra.addonSnapshot.vodDetail,
            cloudSyncStatus = extra.addonSnapshot.cloudSyncStatus,
            phoneAccount = paged.accountAndHistory.phoneProfile,
            torrentBridgeConfig = paged.accountAndHistory.bridgeConfig
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MainUiState()
        )

    init {
        playerController.onVodProgressUpdate = { snap ->
            persistVodProgressFromSnapshot(snap)
        }
        viewModelScope.launch(Dispatchers.IO) {
            phoneAccountRepo.loadInitialSession()
        }
        if (currentUserId.isNotBlank() && cloudSync != null) {
            viewModelScope.launch {
                kotlinx.coroutines.delay(550)
                syncWithCloud(showFeedback = false)
            }
        }
        viewModelScope.launch {
            kotlinx.coroutines.delay(650)
            refreshAddonCatalogs(resetSkip = true)
        }
    }

    fun syncWithCloud(showFeedback: Boolean = false) {
        val syncRepo = cloudSync ?: return
        if (currentUserId.isBlank()) return
        cloudSyncJob?.cancel()
        cloudSyncJob = viewModelScope.launch {
            _cloudSyncStatus.value = CloudSyncStatus.Syncing
            try {
                // 1. Upload local URL playlists & addons that are not yet backed up
                val localPlaylists = repository.getSyncableUrlPlaylists()
                val localAddons = repository.getSyncableAddons()

                val cloudPlaylistsRes = syncRepo.fetchCloudPlaylists(currentUserId)
                val cloudAddonsRes = syncRepo.fetchCloudAddons(currentUserId)

                val cloudPlaylists = cloudPlaylistsRes.getOrElse { err ->
                    _cloudSyncStatus.value = CloudSyncStatus.Error(err.localizedMessage ?: "Error de nube")
                    return@launch
                }
                val cloudAddons = cloudAddonsRes.getOrElse { err ->
                    _cloudSyncStatus.value = CloudSyncStatus.Error(err.localizedMessage ?: "Error de nube")
                    return@launch
                }

                val cloudPlaylistUrls = cloudPlaylists.map { it.sourceUrl.lowercase() }.toSet()
                val cloudAddonUrls = cloudAddons.map { it.manifestUrl.lowercase() }.toSet()

                var uploadedCount = 0
                localPlaylists.forEach { pl ->
                    if (!cloudPlaylistUrls.contains(pl.sourceUrl.lowercase())) {
                        syncRepo.upsertPlaylist(
                            name = pl.name,
                            sourceUrl = pl.sourceUrl,
                            epgUrl = pl.epgUrl,
                            userAgent = pl.userAgent,
                            active = pl.isActive
                        )
                        uploadedCount++
                    }
                }
                localAddons.forEach { ad ->
                    if (!cloudAddonUrls.contains(ad.manifestUrl.lowercase())) {
                        syncRepo.upsertAddon(
                            addonId = ad.addonId,
                            name = ad.name,
                            platform = ad.platform.name,
                            manifestUrl = ad.manifestUrl,
                            enabled = ad.isEnabled
                        )
                        uploadedCount++
                    }
                }

                // 2. Restore any cloud-only playlists and addons onto this device
                var restoredCount = 0
                cloudAddons.forEach { ca ->
                    val platform = if (ca.platform.equals("NUVIO", true)) AddonPlatform.NUVIO else AddonPlatform.STREMIO
                    repository.restoreCloudAddonIfMissing(
                        manifestUrl = ca.manifestUrl,
                        platform = platform,
                        enabled = ca.enabled
                    ).onSuccess { added ->
                        if (added) restoredCount++
                    }
                }
                cloudPlaylists.forEach { cp ->
                    repository.restoreCloudPlaylistIfMissing(
                        name = cp.name,
                        sourceUrl = cp.sourceUrl,
                        epgUrl = cp.epgUrl,
                        userAgent = cp.userAgent,
                        active = cp.active
                    ).onSuccess { added ->
                        if (added) restoredCount++
                    }
                }

                if (restoredCount > 0) {
                    refreshAddonCatalogs(resetSkip = true)
                }

                val finalPlaylists = maxOf(localPlaylists.size, cloudPlaylists.size)
                val finalAddons = maxOf(localAddons.size, cloudAddons.size)
                _cloudSyncStatus.value = CloudSyncStatus.Synced(finalPlaylists, finalAddons)

                if (showFeedback) {
                    val msg = when {
                        restoredCount > 0 -> "Se restauraron $restoredCount elementos desde tu cuenta Google."
                        uploadedCount > 0 -> "Se respaldaron $uploadedCount elementos en tu cuenta Google."
                        else -> "Tus listas y addons ya están sincronizados con tu cuenta."
                    }
                    _importFeedback.update { it.copy(successMessage = msg) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _cloudSyncStatus.value = CloudSyncStatus.Error(e.localizedMessage ?: "No se pudo sincronizar.")
            }
        }
    }

    private fun buildEditorialCarousels(
        bundle: AddonCatalogBundle,
        vodChannels: List<ChannelWithEpg>,
        musicChannels: List<ChannelWithEpg>
    ): List<EditorialCarousel> {
        val allItems = bundle.allItems
        if (allItems.isEmpty() && vodChannels.isEmpty() && musicChannels.isEmpty()) return emptyList()

        fun extractYear(text: String): Int? = YEAR_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val estrenosAddon = (bundle.estrenosItems + allItems.filter {
            val yr = extractYear(it.releaseInfo)
            yr != null && yr >= 2024
        }).distinctBy { "${it.type}:${it.id}" }.take(18)

        val estrenosVod = vodChannels.filter {
            val yr = extractYear(it.channel.name) ?: extractYear(it.channel.rawGroupTitle)
            (yr != null && yr >= 2024) || it.channel.rawGroupTitle.contains("estreno", ignoreCase = true)
        }.take(12)

        val loMasVisto = (bundle.topItems.ifEmpty { allItems }).take(18)

        val teRecomiendo = allItems.filter { item ->
            loMasVisto.none { it.id == item.id && it.type == item.type }
        }.ifEmpty { allItems.reversed() }.take(18)

        val teVaAEncantar = allItems.filter { item ->
            val genreText = item.genres.joinToString(" ").lowercase()
            genreText.contains("drama") || genreText.contains("action") ||
                genreText.contains("sci-fi") || genreText.contains("thriller") ||
                genreText.contains("comedy") || genreText.contains("adventure") ||
                item.type == "series"
        }.filter { item ->
            estrenosAddon.none { it.id == item.id }
        }.ifEmpty { allItems.drop(8) }.take(18)

        val nostalgiaAddon = allItems.filter {
            val yr = extractYear(it.releaseInfo)
            yr != null && yr in 1960..2014
        }.take(18)
        val nostalgiaVod = vodChannels.filter {
            val yr = extractYear(it.channel.name)
            (yr != null && yr in 1960..2014) ||
                it.channel.rawGroupTitle.contains("clásic", ignoreCase = true) ||
                it.channel.rawGroupTitle.contains("clasic", ignoreCase = true) ||
                it.channel.rawGroupTitle.contains("retro", ignoreCase = true)
        }.take(12)

        val paraCantarAddon = (bundle.musicItems + allItems.filter { item ->
            val txt = "${item.title} ${item.description} ${item.genres.joinToString(" ")}".lowercase()
            txt.contains("music") || txt.contains("musical") || txt.contains("concert") ||
                txt.contains("música") || txt.contains("concierto")
        }).distinctBy { "${it.type}:${it.id}" }.take(18)

        val paraCantarVod = (vodChannels.filter {
            val txt = "${it.channel.name} ${it.channel.rawGroupTitle}".lowercase()
            txt.contains("music") || txt.contains("música") || txt.contains("concierto") ||
                txt.contains("karaoke") || txt.contains("musical")
        } + musicChannels).distinctBy { it.channel.id }.take(14)

        val carousels = mutableListOf<EditorialCarousel>()
        if (estrenosAddon.isNotEmpty() || estrenosVod.isNotEmpty()) {
            carousels += EditorialCarousel(
                key = "estrenos",
                title = "Estrenos",
                subtitle = "Lo más nuevo en cartelera y listas recientes",
                addonItems = estrenosAddon,
                vodChannels = estrenosVod
            )
        }
        if (loMasVisto.isNotEmpty()) {
            carousels += EditorialCarousel(
                key = "mas_visto",
                title = "Lo más visto",
                subtitle = "Tendencias populares de tus catálogos",
                addonItems = loMasVisto
            )
        }
        if (teRecomiendo.isNotEmpty() || vodChannels.isNotEmpty()) {
            carousels += EditorialCarousel(
                key = "te_recomiendo",
                title = "Te recomiendo",
                subtitle = "Selección destacada de películas y series",
                addonItems = teRecomiendo,
                vodChannels = if (teRecomiendo.isEmpty()) vodChannels.take(12) else emptyList()
            )
        }
        if (teVaAEncantar.isNotEmpty()) {
            carousels += EditorialCarousel(
                key = "te_va_a_encantar",
                title = "Esta te va a encantar",
                subtitle = "Historias imperdibles para maratonear",
                addonItems = teVaAEncantar
            )
        }
        if (nostalgiaAddon.isNotEmpty() || nostalgiaVod.isNotEmpty()) {
            carousels += EditorialCarousel(
                key = "nostalgia",
                title = "Nostalgia",
                subtitle = "Clásicos inolvidables de décadas pasadas",
                addonItems = nostalgiaAddon,
                vodChannels = nostalgiaVod
            )
        }
        if (paraCantarAddon.isNotEmpty() || paraCantarVod.isNotEmpty()) {
            carousels += EditorialCarousel(
                key = "para_cantar",
                title = "Para cantar",
                subtitle = "Musicales, conciertos y canales de música",
                addonItems = paraCantarAddon,
                vodChannels = paraCantarVod
            )
        }
        return carousels
    }

    fun selectCategory(category: StreamCategory?) {
        _selectedCategory.value = category
        _liveLimit.value = 90
    }

    fun loadMoreLiveChannels() {
        _liveLimit.update { it + 90 }
    }

    fun selectMoviesSeriesFilter(filter: MoviesSeriesFilter) {
        _moviesSeriesFilter.value = filter
        _moviesSeriesLimit.value = 100
        refreshAddonCatalogs(resetSkip = true)
    }

    fun updateMoviesSeriesQuery(query: String) {
        _moviesSeriesQuery.value = query
        _moviesSeriesLimit.value = 100
        catalogRefreshJob?.cancel()
        catalogRefreshJob = viewModelScope.launch {
            kotlinx.coroutines.delay(280)
            refreshAddonCatalogs(searchQuery = query, resetSkip = true)
        }
    }

    fun loadMoreMoviesSeries() {
        _moviesSeriesLimit.update { it + 100 }
    }

    fun loadMoreAddonCatalog() {
        if (_isLoadingAddonCatalog.value || _moviesSeriesQuery.value.isNotBlank()) return
        val nextSkip = _addonCatalogSkip.value + 50
        _addonCatalogSkip.value = nextSkip
        refreshAddonCatalogs(searchQuery = "", resetSkip = false)
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        _searchLimit.value = 90
    }

    fun loadMoreSearchResults() {
        _searchLimit.update { it + 90 }
    }

    fun showChannelInfo(channel: ChannelWithEpg?) {
        _selectedChannelInfo.value = channel
    }

    fun isVodChannel(channel: Channel): Boolean {
        return channel.category == StreamCategory.PELICULAS ||
            channel.category == StreamCategory.SERIES ||
            channel.maskedStreamUrl.contains("/movie/", ignoreCase = true) ||
            channel.maskedStreamUrl.contains("/series/", ignoreCase = true) ||
            channel.maskedStreamUrl.contains(".mp4", ignoreCase = true) ||
            channel.maskedStreamUrl.contains(".mkv", ignoreCase = true) ||
            channel.maskedStreamUrl.contains(".avi", ignoreCase = true) ||
            channel.maskedStreamUrl.contains(".mov", ignoreCase = true)
    }

    fun playChannel(channel: Channel, onOpenPlayer: () -> Unit = {}) {
        viewModelScope.launch {
            try {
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
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _importFeedback.update {
                    it.copy(errorMessage = "No se pudo abrir el canal seleccionado.")
                }
            }
        }
    }

    fun openVodFromChannel(channel: Channel, onOpenDetail: () -> Unit) {
        val isSeries = channel.category == StreamCategory.SERIES ||
            channel.maskedStreamUrl.contains("/series/", ignoreCase = true)
        val mediaType = if (isSeries) "series" else "movie"
        val cleaned = M3uTitleCleaner.clean(channel.name)
        val initialTitle = cleaned.title.ifBlank { channel.name }
        val channelMediaKey = buildVodMediaKey(mediaType, null, initialTitle, channel.id)

        _vodDetail.value = VodDetailUiState(
            title = initialTitle,
            mediaType = mediaType,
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
            val savedByChannel = repository.getVodWatchProgress(channelMediaKey)
            if (savedByChannel != null) {
                _vodDetail.update { it.copy(savedProgress = savedByChannel) }
            }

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

            val addonMediaKey = buildVodMediaKey(matchedAddonItem.type, matchedAddonItem.id, matchedAddonItem.title, channel.id)
            val savedProgress = repository.getVodWatchProgress(addonMediaKey) ?: savedByChannel

            val meta = repository.loadAddonMeta(
                addonDbId = matchedAddonItem.addonDbId,
                type = matchedAddonItem.type,
                mediaId = matchedAddonItem.id,
                activeSeason = savedProgress?.episodeSeason?.takeIf { it > 0 } ?: cleaned.season ?: 1
            ).getOrNull()

            val fallbackDesc = if (meta?.description.isNullOrBlank() && matchedAddonItem.description.isNotBlank()) {
                repository.translateDescriptionToLatinSpanish(matchedAddonItem.description)
            } else {
                meta?.description.orEmpty()
            }
            val finalGenres = if (!meta?.genres.isNullOrEmpty()) {
                meta?.genres.orEmpty()
            } else {
                repository.localizeGenresToLatinSpanish(matchedAddonItem.genres)
            }

            val episodes = meta?.episodes.orEmpty()
            val targetEpisode = if (matchedAddonItem.type == "series" && episodes.isNotEmpty()) {
                episodes.firstOrNull { savedProgress != null && it.id == savedProgress.episodeId }
                    ?: episodes.firstOrNull { savedProgress != null && it.season == savedProgress.episodeSeason && it.episode == savedProgress.episodeNumber }
                    ?: if (cleaned.season != null && cleaned.episode != null) {
                        episodes.firstOrNull { it.season == cleaned.season && it.episode == cleaned.episode }
                    } else null
                    ?: episodes.first()
            } else null

            _vodDetail.update { state ->
                state.copy(
                    title = matchedAddonItem.title.ifBlank { state.title },
                    posterUrl = state.posterUrl.ifBlank { meta?.posterUrl.orEmpty().ifBlank { matchedAddonItem.posterUrl } },
                    backgroundUrl = meta?.backgroundUrl.orEmpty().ifBlank { matchedAddonItem.backgroundUrl.ifBlank { state.posterUrl } },
                    releaseInfo = meta?.releaseInfo.orEmpty().ifBlank { matchedAddonItem.releaseInfo.ifBlank { state.releaseInfo } },
                    description = fallbackDesc,
                    genres = finalGenres,
                    addonMediaItem = matchedAddonItem,
                    episodes = episodes,
                    selectedSeason = targetEpisode?.season ?: episodes.firstOrNull()?.season ?: 1,
                    selectedEpisode = targetEpisode,
                    savedProgress = savedProgress,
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

    fun openVodFromAddon(item: AddonMediaItem, preferredEpisodeId: String? = null, onOpenDetail: () -> Unit) {
        val initialSpanishDesc = if (repository.looksAlreadySpanish(item.description)) item.description else ""
        val mediaKey = buildVodMediaKey(item.type, item.id, item.title, 0L)
        _vodDetail.value = VodDetailUiState(
            title = item.title,
            mediaType = item.type,
            posterUrl = item.posterUrl,
            backgroundUrl = item.backgroundUrl.ifBlank { item.posterUrl },
            releaseInfo = item.releaseInfo,
            description = initialSpanishDesc,
            addonMediaItem = item,
            isLoadingMeta = true,
            isLoadingStreams = true
        )
        onOpenDetail()

        vodLoadJob?.cancel()
        vodLoadJob = viewModelScope.launch {
            val savedProgress = repository.getVodWatchProgress(mediaKey)
            val meta = repository.loadAddonMeta(
                addonDbId = item.addonDbId,
                type = item.type,
                mediaId = item.id,
                activeSeason = savedProgress?.episodeSeason?.takeIf { it > 0 } ?: 1
            ).getOrNull()
            val episodes = meta?.episodes.orEmpty()
            val targetEpisode = if (item.type == "series" && episodes.isNotEmpty()) {
                val wantedId = preferredEpisodeId ?: savedProgress?.episodeId
                episodes.firstOrNull { !wantedId.isNullOrBlank() && it.id == wantedId }
                    ?: episodes.firstOrNull {
                        savedProgress != null && savedProgress.episodeSeason > 0 &&
                            it.season == savedProgress.episodeSeason && it.episode == savedProgress.episodeNumber
                    }
                    ?: episodes.first()
            } else null

            val localizedDesc = meta?.description.orEmpty().ifBlank {
                if (item.description.isNotBlank()) {
                    repository.translateDescriptionToLatinSpanish(item.description)
                } else ""
            }
            val localizedGenres = if (!meta?.genres.isNullOrEmpty()) {
                meta?.genres.orEmpty()
            } else {
                repository.localizeGenresToLatinSpanish(item.genres)
            }

            _vodDetail.update { state ->
                state.copy(
                    posterUrl = state.posterUrl.ifBlank { meta?.posterUrl.orEmpty() },
                    backgroundUrl = meta?.backgroundUrl.orEmpty().ifBlank { state.backgroundUrl },
                    releaseInfo = meta?.releaseInfo.orEmpty().ifBlank { state.releaseInfo },
                    description = localizedDesc.ifBlank { state.description },
                    genres = localizedGenres,
                    episodes = episodes,
                    selectedSeason = targetEpisode?.season ?: 1,
                    selectedEpisode = targetEpisode,
                    savedProgress = savedProgress,
                    isLoadingMeta = false
                )
            }

            val targetId = targetEpisode?.id ?: item.id
            fetchAndMergeAddonStreams(
                mediaType = item.type,
                targetId = targetId,
                keepM3uSource = null
            )
        }
    }

    fun selectVodSeason(season: Int) {
        _vodDetail.update { it.copy(selectedSeason = season) }
        val currentEpisodes = _vodDetail.value.episodes
        if (currentEpisodes.any { it.season == season && it.overview.isNotBlank() && !repository.looksAlreadySpanish(it.overview) }) {
            viewModelScope.launch {
                val localized = repository.localizeSeasonEpisodesToLatinSpanish(currentEpisodes, season)
                _vodDetail.update { state ->
                    if (state.episodes == currentEpisodes) {
                        state.copy(episodes = localized)
                    } else state
                }
                if (playerState.value.isVodContent && playerState.value.activeChannel?.name == _vodDetail.value.title) {
                    playerController.updateVodContext(_vodDetail.value.sources, _vodDetail.value.episodes, _vodDetail.value.description)
                }
            }
        }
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
        if (repository.getSyncableAddons().none { it.isEnabled }) {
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
                    val uniqueKey = opt.streamUrl.ifBlank { opt.magnetUri }
                    VodSourceOption(
                        id = "addon_${idx}_${uniqueKey.hashCode()}",
                        title = opt.title,
                        details = opt.subtitleInfo,
                        streamUrl = opt.streamUrl,
                        headers = opt.headers,
                        sourceBadge = badgeParts.joinToString(" • "),
                        externalSubtitles = opt.externalSubtitles,
                        isFromM3u = false,
                        isTorrentP2P = opt.isTorrentP2P,
                        infoHash = opt.infoHash,
                        fileIdx = opt.fileIdx,
                        magnetUri = opt.magnetUri
                    )
                }
                val combined = (baseList + addonSources).distinctBy { it.streamUrl.ifBlank { it.magnetUri } }
                val directHttpCount = combined.count { !it.isTorrentP2P && it.streamUrl.startsWith("http", true) }
                val message = when {
                    combined.isEmpty() -> "Ningún addon activo devolvió enlaces reproducibles para este título."
                    directHttpCount == 0 && result.torrentOnlyCount > 0 ->
                        "Estas ${result.torrentOnlyCount} fuentes son P2P (torrent). Configura TorrServer o Debrid (Real-Debrid / TorBox / AllDebrid), ábrelas en app externa o agrega un addon HTTP como Nuvio."
                    else -> null
                }
                _vodDetail.update {
                    it.copy(
                        sources = combined,
                        isLoadingStreams = false,
                        torrentOnlyCount = result.torrentOnlyCount,
                        errorMessage = message
                    )
                }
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

    fun playVodSource(
        source: VodSourceOption,
        resumePositionMs: Long = 0L,
        onNeedsBridgeOrMagnet: (VodSourceOption) -> Unit = {},
        onOpenPlayer: () -> Unit
    ) {
        val detail = _vodDetail.value
        val ep = detail.selectedEpisode
        viewModelScope.launch {
            try {
                val resolvedSource = if (source.isTorrentP2P) {
                    val bridgeRes = repository.resolveTorrentSourceToHttp(source)
                    bridgeRes.getOrElse { err ->
                        if (source.magnetUri.isNotBlank()) {
                            onNeedsBridgeOrMagnet(source)
                        } else {
                            _importFeedback.update {
                                it.copy(errorMessage = err.message ?: "Fuente P2P sin TorrServer o Debrid configurado.")
                            }
                        }
                        return@launch
                    }
                } else {
                    source
                }

                if (resolvedSource.streamUrl.isBlank()) {
                    _importFeedback.update {
                        it.copy(errorMessage = "Esta fuente no tiene una URL de video válida.")
                    }
                    return@launch
                }

                val epLabel = ep?.let { "T${it.season}:E${it.episode} • ${it.title}" }.orEmpty()
                val channel = detail.m3uChannel ?: Channel(
                    id = -(detail.addonMediaItem?.id ?: detail.title).hashCode().toLong().let { if (it == 0L) 1L else it },
                    playlistId = -1L,
                    name = detail.title,
                    tvgId = detail.addonMediaItem?.id.orEmpty(),
                    tvgName = detail.title,
                    logoUrl = detail.posterUrl,
                    rawGroupTitle = resolvedSource.sourceBadge,
                    category = if (detail.mediaType == "series") StreamCategory.SERIES else StreamCategory.PELICULAS,
                    maskedStreamUrl = resolvedSource.sourceBadge,
                    language = "",
                    country = "",
                    isFavorite = false,
                    isFeatured = false,
                    sortOrder = 0
                )

                val mediaKey = buildVodMediaKey(
                    mediaType = detail.mediaType,
                    addonMediaId = detail.addonMediaItem?.id,
                    title = detail.title,
                    m3uChannelId = detail.m3uChannel?.id ?: 0L
                )
                val record = ActiveVodRecord(
                    mediaKey = mediaKey,
                    title = detail.title,
                    mediaType = detail.mediaType,
                    posterUrl = detail.posterUrl,
                    backgroundUrl = detail.backgroundUrl,
                    releaseInfo = detail.releaseInfo,
                    description = detail.description,
                    addonDbId = detail.addonMediaItem?.addonDbId ?: -1L,
                    addonMediaId = detail.addonMediaItem?.id.orEmpty(),
                    addonName = detail.addonMediaItem?.addonName.orEmpty(),
                    m3uChannelId = detail.m3uChannel?.id ?: 0L,
                    episode = ep,
                    streamUrl = resolvedSource.streamUrl,
                    sourceBadge = resolvedSource.sourceBadge
                )
                activeVodRecord = record

                val playable = PlayableStream(
                    channel = channel,
                    streamUrl = resolvedSource.streamUrl,
                    headers = resolvedSource.headers,
                    externalSubtitles = resolvedSource.externalSubtitles,
                    isVod = true,
                    overview = ep?.overview?.ifBlank { detail.description } ?: detail.description,
                    seasonEpisodeLabel = epLabel,
                    sourceLabel = resolvedSource.sourceBadge
                )

                playerController.playStream(
                    stream = playable,
                    epgPrograms = emptyList(),
                    vodSources = detail.sources,
                    episodes = detail.episodes,
                    activeEpisodeId = ep?.id,
                    resumePositionMs = resumePositionMs
                )

                saveInitialVodHistoryRecord(record, resumePositionMs)
                detail.m3uChannel?.let { m3u ->
                    repository.recordWatchHistory(m3u.id, m3u.playlistId, resumePositionMs)
                }
                onOpenPlayer()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _importFeedback.update {
                    it.copy(errorMessage = "Ocurrió un problema al iniciar la reproducción. Prueba otra fuente.")
                }
            }
        }
    }

    fun resumeVodFromProgress(
        progress: VodWatchProgress,
        onOpenDetail: () -> Unit,
        onOpenPlayer: () -> Unit
    ) {
        viewModelScope.launch {
            try {
            val m3uPlayable = if (progress.m3uChannelId > 0L) {
                repository.resolvePlayableStream(progress.m3uChannelId)
            } else null

            val directUrl = progress.lastStreamUrl.takeIf {
                it.startsWith("http://", true) || it.startsWith("https://", true)
            } ?: m3uPlayable?.streamUrl.orEmpty()

            if (directUrl.isNotBlank()) {
                val mediaItem = if (progress.addonMediaId.isNotBlank()) {
                    AddonMediaItem(
                        id = progress.addonMediaId,
                        type = progress.mediaType,
                        title = progress.title,
                        posterUrl = progress.posterUrl,
                        backgroundUrl = progress.backgroundUrl,
                        releaseInfo = progress.releaseInfo,
                        description = progress.description,
                        addonName = progress.addonName,
                        addonDbId = progress.addonDbId
                    )
                } else null

                val syntheticEp = if (progress.mediaType == "series" && progress.episodeId.isNotBlank()) {
                    AddonEpisode(
                        id = progress.episodeId,
                        season = progress.episodeSeason.coerceAtLeast(1),
                        episode = progress.episodeNumber.coerceAtLeast(1),
                        title = progress.episodeTitle.ifBlank { "Episodio ${progress.episodeNumber}" },
                        overview = "",
                        thumbnailUrl = progress.posterUrl
                    )
                } else null

                val channel = m3uPlayable?.channel ?: Channel(
                    id = -(progress.addonMediaId.ifBlank { progress.title }).hashCode().toLong().let { if (it == 0L) 1L else it },
                    playlistId = -1L,
                    name = progress.title,
                    tvgId = progress.addonMediaId,
                    tvgName = progress.title,
                    logoUrl = progress.posterUrl,
                    rawGroupTitle = progress.lastSourceBadge,
                    category = if (progress.mediaType == "series") StreamCategory.SERIES else StreamCategory.PELICULAS,
                    maskedStreamUrl = progress.lastSourceBadge,
                    language = "",
                    country = "",
                    isFavorite = false,
                    isFeatured = false,
                    sortOrder = 0
                )

                val resumedSource = VodSourceOption(
                    id = "resume_${directUrl.hashCode()}",
                    title = progress.title,
                    details = progress.lastSourceBadge,
                    streamUrl = directUrl,
                    headers = m3uPlayable?.headers.orEmpty(),
                    sourceBadge = progress.lastSourceBadge.ifBlank { "Reanudar" },
                    isFromM3u = progress.m3uChannelId > 0L
                )

                _vodDetail.value = VodDetailUiState(
                    title = progress.title,
                    mediaType = progress.mediaType,
                    posterUrl = progress.posterUrl,
                    backgroundUrl = progress.backgroundUrl.ifBlank { progress.posterUrl },
                    releaseInfo = progress.releaseInfo,
                    description = progress.description,
                    m3uChannel = m3uPlayable?.channel,
                    addonMediaItem = mediaItem,
                    selectedSeason = syntheticEp?.season ?: 1,
                    selectedEpisode = syntheticEp,
                    sources = listOf(resumedSource),
                    savedProgress = progress
                )

                activeVodRecord = ActiveVodRecord(
                    mediaKey = progress.mediaKey,
                    title = progress.title,
                    mediaType = progress.mediaType,
                    posterUrl = progress.posterUrl,
                    backgroundUrl = progress.backgroundUrl,
                    releaseInfo = progress.releaseInfo,
                    description = progress.description,
                    addonDbId = progress.addonDbId,
                    addonMediaId = progress.addonMediaId,
                    addonName = progress.addonName,
                    m3uChannelId = progress.m3uChannelId,
                    episode = syntheticEp,
                    streamUrl = directUrl,
                    sourceBadge = progress.lastSourceBadge
                )

                val epLabel = syntheticEp?.let { "T${it.season}:E${it.episode} • ${it.title}" }.orEmpty()
                playerController.playStream(
                    stream = PlayableStream(
                        channel = channel,
                        streamUrl = directUrl,
                        headers = m3uPlayable?.headers.orEmpty(),
                        isVod = true,
                        overview = progress.description,
                        seasonEpisodeLabel = epLabel,
                        sourceLabel = progress.lastSourceBadge
                    ),
                    epgPrograms = emptyList(),
                    vodSources = listOf(resumedSource),
                    episodes = listOfNotNull(syntheticEp),
                    activeEpisodeId = syntheticEp?.id,
                    resumePositionMs = progress.positionMs
                )
                onOpenPlayer()

                // Hydrate episodes and fresh addon sources in background for switching later
                if (mediaItem != null) {
                    val meta = repository.loadAddonMeta(
                        addonDbId = mediaItem.addonDbId,
                        type = mediaItem.type,
                        mediaId = mediaItem.id,
                        activeSeason = progress.episodeSeason.coerceAtLeast(1)
                    ).getOrNull()
                    if (meta != null) {
                        val hydratedEp = if (progress.mediaType == "series") {
                            meta.episodes.firstOrNull { it.id == progress.episodeId } ?: syntheticEp
                        } else null
                        _vodDetail.update {
                            it.copy(
                                description = meta.description.ifBlank { it.description },
                                genres = meta.genres,
                                episodes = meta.episodes,
                                selectedEpisode = hydratedEp
                            )
                        }
                        playerController.updateVodContext(
                            vodSources = listOf(resumedSource),
                            episodes = meta.episodes,
                            overview = meta.description.ifBlank { progress.description }
                        )
                    }
                }
                return@launch
            }

            if (progress.addonMediaId.isNotBlank()) {
                val item = AddonMediaItem(
                    id = progress.addonMediaId,
                    type = progress.mediaType,
                    title = progress.title,
                    posterUrl = progress.posterUrl,
                    backgroundUrl = progress.backgroundUrl,
                    releaseInfo = progress.releaseInfo,
                    description = progress.description,
                    addonName = progress.addonName,
                    addonDbId = progress.addonDbId
                )
                openVodFromAddon(item, preferredEpisodeId = progress.episodeId.takeIf { it.isNotBlank() }, onOpenDetail = onOpenDetail)
            } else {
                _importFeedback.update {
                    it.copy(errorMessage = "Selecciona nuevamente una fuente para continuar \"${progress.title}\".")
                }
            }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _importFeedback.update {
                    it.copy(errorMessage = "No se pudo reanudar \"${progress.title}\". Selecciona una fuente.")
                }
            }
        }
    }

    fun switchVodSourceInPlayer(source: VodSourceOption) {
        val currentState = playerState.value
        val channel = currentState.activeChannel ?: return
        val resumeMs = currentState.currentPositionMs
        viewModelScope.launch {
            try {
                val resolvedSource = if (source.isTorrentP2P) {
                    repository.resolveTorrentSourceToHttp(source).getOrElse { err ->
                        _importFeedback.update {
                            it.copy(errorMessage = err.message ?: "No se pudo convertir la fuente P2P.")
                        }
                        return@launch
                    }
                } else source

                if (resolvedSource.streamUrl.isBlank()) return@launch
                activeVodRecord = activeVodRecord?.copy(
                    streamUrl = resolvedSource.streamUrl,
                    sourceBadge = resolvedSource.sourceBadge
                )
                val playable = PlayableStream(
                    channel = channel,
                    streamUrl = resolvedSource.streamUrl,
                    headers = resolvedSource.headers,
                    externalSubtitles = resolvedSource.externalSubtitles,
                    isVod = true,
                    overview = currentState.mediaOverview,
                    seasonEpisodeLabel = currentState.seasonEpisodeLabel,
                    sourceLabel = resolvedSource.sourceBadge
                )
                playerController.playStream(
                    stream = playable,
                    epgPrograms = emptyList(),
                    vodSources = currentState.vodSources,
                    episodes = currentState.episodes,
                    activeEpisodeId = currentState.activeEpisodeId,
                    resumePositionMs = resumeMs
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _importFeedback.update {
                    it.copy(errorMessage = "No se pudo cambiar a esta fuente.")
                }
            }
        }
    }

    fun playVodEpisodeInPlayer(episode: AddonEpisode) {
        val detail = _vodDetail.value
        _vodDetail.update { it.copy(selectedEpisode = episode, isLoadingStreams = true) }
        vodLoadJob?.cancel()
        vodLoadJob = viewModelScope.launch {
            try {
                val m3uSource = detail.sources.firstOrNull { it.isFromM3u }
                fetchAndMergeAddonStreams(
                    mediaType = "series",
                    targetId = episode.id,
                    keepM3uSource = m3uSource
                )
                val bestSource = _vodDetail.value.sources.firstOrNull { !it.isTorrentP2P }
                    ?: _vodDetail.value.sources.firstOrNull()
                if (bestSource != null) {
                    playVodSource(bestSource, resumePositionMs = 0L) {}
                } else {
                    _importFeedback.update {
                        it.copy(errorMessage = "No se encontraron enlaces reproducibles para ${episode.title}.")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _importFeedback.update {
                    it.copy(errorMessage = "No se pudo cargar el episodio seleccionado.")
                }
            }
        }
    }

    fun installAddon(manifestUrl: String, platform: AddonPlatform) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.installAddon(manifestUrl, platform)
                .onSuccess { addon ->
                    repository.getAddonSyncInfo(addon.id)?.let { info ->
                        cloudSync?.upsertAddon(
                            addonId = info.addonId,
                            name = info.name,
                            platform = info.platform.name,
                            manifestUrl = info.manifestUrl,
                            enabled = info.isEnabled
                        )
                    }
                    phoneAccountRepo.syncActiveVaultIfSignedIn()
                    _importFeedback.value = ImportFeedbackState(
                        successMessage = if (cloudSync != null || phoneAccountRepo.currentPhoneE164() != null) {
                            "Addon ${addon.platform.displayName} \"${addon.name}\" agregado y guardado en tu cuenta."
                        } else {
                            "Addon ${addon.platform.displayName} \"${addon.name}\" agregado."
                        }
                    )
                    refreshAddonCatalogs(resetSkip = true)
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
            val syncInfo = repository.getAddonSyncInfo(addonId)
            repository.setAddonEnabled(addonId, enabled)
            if (syncInfo != null) {
                cloudSync?.updateAddonEnabled(syncInfo.manifestUrl, enabled)
            }
            phoneAccountRepo.syncActiveVaultIfSignedIn()
            refreshAddonCatalogs(resetSkip = true)
            if (_vodDetail.value.title.isNotBlank()) {
                refreshVodAddonStreams()
            }
        }
    }

    fun deleteAddon(addonId: Long) {
        viewModelScope.launch {
            val syncInfo = repository.getAddonSyncInfo(addonId)
            repository.deleteAddon(addonId)
            if (syncInfo != null) {
                cloudSync?.deleteAddon(syncInfo.manifestUrl)
                phoneAccountRepo.removeAddonFromVault(syncInfo.manifestUrl)
            } else {
                phoneAccountRepo.syncActiveVaultIfSignedIn()
            }
            _importFeedback.value = ImportFeedbackState(successMessage = "Addon eliminado.")
            refreshAddonCatalogs(resetSkip = true)
            if (_vodDetail.value.title.isNotBlank()) {
                refreshVodAddonStreams()
            }
        }
    }

    fun refreshAddonCatalogs(
        searchQuery: String = _moviesSeriesQuery.value,
        resetSkip: Boolean = true
    ) {
        viewModelScope.launch {
            if (resetSkip) {
                _addonCatalogSkip.value = 0
            }
            _isLoadingAddonCatalog.value = true
            val typeFilter = when (_moviesSeriesFilter.value) {
                MoviesSeriesFilter.ALL -> null
                MoviesSeriesFilter.MOVIES -> "movie"
                MoviesSeriesFilter.SERIES -> "series"
            }
            val currentSkip = if (searchQuery.isNotBlank()) 0 else _addonCatalogSkip.value
            repository.loadAddonCatalogs(
                typeFilter = typeFilter,
                searchQuery = searchQuery,
                skip = currentSkip
            ).onSuccess { bundle ->
                if (resetSkip || searchQuery.isNotBlank()) {
                    _addonCatalogBundle.value = bundle
                } else {
                    val prev = _addonCatalogBundle.value
                    _addonCatalogBundle.value = prev.copy(
                        allItems = (prev.allItems + bundle.allItems).distinctBy { "${it.type}:${it.id}" },
                        hasMore = bundle.hasMore
                    )
                }
            }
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
        if (_importFeedback.value.isImporting) return
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(
                isImporting = true,
                progressText = "Conectando y descargando lista M3U..."
            )
            repository.importPlaylistFromUrl(
                name = name,
                url = url,
                epgUrl = epgUrl,
                username = username,
                password = password,
                userAgent = userAgent,
                onProgress = { msg ->
                    _importFeedback.value = ImportFeedbackState(
                        isImporting = true,
                        progressText = msg
                    )
                }
            )
                .onSuccess { playlist ->
                    repository.getPlaylistSyncInfo(playlist.id)?.let { info ->
                        cloudSync?.upsertPlaylist(
                            name = info.name,
                            sourceUrl = info.sourceUrl,
                            epgUrl = info.epgUrl,
                            userAgent = info.userAgent,
                            active = info.isActive
                        )
                    }
                    phoneAccountRepo.syncActiveVaultIfSignedIn()
                    _importFeedback.value = ImportFeedbackState(
                        successMessage = if (cloudSync != null || phoneAccountRepo.currentPhoneE164() != null) {
                            "Lista \"${playlist.name}\" importada (${playlist.channelCount} canales) y guardada en tu cuenta."
                        } else {
                            "Lista \"${playlist.name}\" importada (${playlist.channelCount} canales)."
                        }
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
        if (_importFeedback.value.isImporting) return
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(
                isImporting = true,
                progressText = "Leyendo archivo $displayFileName..."
            )
            repository.importPlaylistFromUri(
                name = name,
                uri = uri,
                displayFileName = displayFileName,
                epgUrl = epgUrl,
                onProgress = { msg ->
                    _importFeedback.value = ImportFeedbackState(
                        isImporting = true,
                        progressText = msg
                    )
                }
            )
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
        if (_importFeedback.value.isImporting) return
        viewModelScope.launch {
            val prevSync = repository.getPlaylistSyncInfo(playlistId)
            _importFeedback.value = ImportFeedbackState(
                isImporting = true,
                progressText = "Actualizando lista M3U..."
            )
            repository.updatePlaylist(
                playlistId,
                newName,
                newUrlOrPath,
                newEpgUrl,
                newUsername,
                newPassword,
                newUserAgent,
                clearCredentials,
                onProgress = { msg ->
                    _importFeedback.value = ImportFeedbackState(
                        isImporting = true,
                        progressText = msg
                    )
                }
            ).onSuccess { playlist ->
                val updatedSync = repository.getPlaylistSyncInfo(playlist.id)
                if (prevSync != null && updatedSync != null && !prevSync.sourceUrl.equals(updatedSync.sourceUrl, true)) {
                    cloudSync?.deletePlaylist(prevSync.sourceUrl)
                    phoneAccountRepo.removePlaylistFromVault(prevSync.sourceUrl)
                }
                if (updatedSync != null) {
                    cloudSync?.upsertPlaylist(
                        name = updatedSync.name,
                        sourceUrl = updatedSync.sourceUrl,
                        epgUrl = updatedSync.epgUrl,
                        userAgent = updatedSync.userAgent,
                        active = updatedSync.isActive
                    )
                }
                phoneAccountRepo.syncActiveVaultIfSignedIn()
                _importFeedback.value = ImportFeedbackState(successMessage = "Lista \"${playlist.name}\" actualizada.")
            }.onFailure { err ->
                _importFeedback.value = ImportFeedbackState(errorMessage = err.message ?: "No se pudo actualizar la lista.")
            }
        }
    }

    fun refreshPlaylist(playlistId: Long) {
        if (_importFeedback.value.isImporting) return
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(
                isImporting = true,
                progressText = "Actualizando canales M3U..."
            )
            repository.refreshPlaylist(
                playlistId = playlistId,
                onProgress = { msg ->
                    _importFeedback.value = ImportFeedbackState(
                        isImporting = true,
                        progressText = msg
                    )
                }
            )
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
        viewModelScope.launch {
            val info = repository.getPlaylistSyncInfo(playlistId)
            repository.setPlaylistActive(playlistId, active)
            if (info != null) {
                cloudSync?.updatePlaylistActive(info.sourceUrl, active)
            }
            phoneAccountRepo.syncActiveVaultIfSignedIn()
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            val info = repository.getPlaylistSyncInfo(playlistId)
            if (playerState.value.activeChannel?.playlistId == playlistId) {
                playerController.stopPlayback()
            }
            repository.deletePlaylist(playlistId)
            if (info != null) {
                cloudSync?.deletePlaylist(info.sourceUrl)
                phoneAccountRepo.removePlaylistFromVault(info.sourceUrl)
            } else {
                phoneAccountRepo.syncActiveVaultIfSignedIn()
            }
            _importFeedback.value = ImportFeedbackState(successMessage = "Lista eliminada.")
        }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearWatchHistory() }
    }

    fun deleteVodWatchHistoryItem(mediaKey: String) {
        viewModelScope.launch {
            repository.deleteVodWatchProgress(mediaKey)
            phoneAccountRepo.syncActiveVaultIfSignedIn()
        }
    }

    fun clearVodWatchHistory() {
        viewModelScope.launch {
            repository.clearVodWatchHistory()
            phoneAccountRepo.syncActiveVaultIfSignedIn()
        }
    }

    fun saveTorrentBridgeConfig(
        torrServerUrl: String,
        debridProvider: DebridProvider,
        debridToken: String?
    ) {
        val updated = repository.saveTorrentBridgeConfig(torrServerUrl, debridProvider, debridToken)
        _torrentBridgeConfig.value = updated
        _importFeedback.update {
            it.copy(successMessage = "Configuración P2P / Debrid guardada.")
        }
        if (_vodDetail.value.title.isNotBlank()) {
            refreshVodAddonStreams()
        }
    }

    suspend fun registerPhoneAccount(
        countryCode: String,
        rawPhone: String,
        displayName: String
    ): Result<PhoneAccountProfile> {
        val res = phoneAccountRepo.registerPhoneAccount(countryCode, rawPhone, displayName)
        res.onSuccess { profile ->
            _importFeedback.update {
                it.copy(
                    successMessage = "Cuenta lista con ${profile.phoneE164} (hasta ${PhoneAccountProfile.MAX_SCREENS} pantallas)."
                )
            }
        }
        return res
    }

    suspend fun signInPhoneAccount(
        countryCode: String,
        rawPhone: String
    ): Result<Pair<PhoneAccountProfile, Int>> {
        val res = phoneAccountRepo.signInPhoneAccount(countryCode, rawPhone)
        res.onSuccess { (profile, summary) ->
            if (summary.restoredCount > 0) {
                refreshAddonCatalogs(resetSkip = true)
            }
            val msg = when {
                summary.restoredCount > 0 && summary.pendingCount > 0 ->
                    "Sesión iniciada (${profile.phoneE164}). Restaurados ${summary.restoredCount}; ${summary.pendingCount} siguen guardados pendientes por red."
                summary.restoredCount > 0 ->
                    "Sesión iniciada (${profile.phoneE164}). Se restauraron ${summary.restoredCount} listas/addons."
                summary.pendingCount > 0 ->
                    "Sesión iniciada (${profile.phoneE164}). ${summary.pendingCount} listas/addons siguen guardados en tu cuenta (reintenta con internet)."
                else ->
                    "Sesión iniciada con ${profile.phoneE164} (${profile.linkedScreensCount}/${profile.maxScreensAllowed} pantallas)."
            }
            _importFeedback.update { it.copy(successMessage = msg) }
        }
        return res.map { (profile, summary) -> profile to summary.restoredCount }
    }

    suspend fun restorePhoneAccountSavedItems(): Result<String> {
        return phoneAccountRepo.restoreActiveVaultNow().map { (profile, summary) ->
            if (summary.restoredCount > 0) {
                refreshAddonCatalogs(resetSkip = true)
            }
            val msg = when {
                summary.restoredCount > 0 && summary.pendingCount > 0 ->
                    "Se restauraron ${summary.restoredCount} elementos (${summary.pendingCount} pendientes por red, siguen guardados)."
                summary.restoredCount > 0 ->
                    "Se restauraron ${summary.restoredCount} listas/addons de tu cuenta."
                summary.pendingCount > 0 ->
                    "${summary.pendingCount} listas/addons siguen guardados; revisa tu conexión para descargarlos."
                else ->
                    "Tu cuenta ya tiene al día ${profile.savedPlaylistsCount} listas M3U y ${profile.savedAddonsCount} addons."
            }
            _importFeedback.update { it.copy(successMessage = msg) }
            msg
        }
    }

    fun signOutPhoneAccount() {
        phoneAccountRepo.signOutPhoneAccount()
        _importFeedback.update { it.copy(successMessage = "Sesión de celular cerrada.") }
    }

    suspend fun exportPhoneBackupEnvelope(): Result<String> {
        return phoneAccountRepo.exportPhoneBackup()
    }

    suspend fun importPhoneBackupEnvelope(
        envelopeJson: String,
        countryCode: String,
        rawPhone: String,
        trustEnvelopePhone: Boolean = false
    ): Result<Pair<PhoneAccountProfile, Int>> {
        val res = phoneAccountRepo.importPhoneBackup(
            envelopeJson = envelopeJson,
            countryCode = countryCode,
            rawPhone = rawPhone,
            trustEnvelopePhone = trustEnvelopePhone
        )
        res.onSuccess { (profile, summary) ->
            if (summary.restoredCount > 0) {
                refreshAddonCatalogs(resetSkip = true)
            }
            val msg = if (summary.pendingCount > 0) {
                "Respaldo de ${profile.phoneE164} guardado (${summary.restoredCount} restaurados, ${summary.pendingCount} pendientes por red)."
            } else {
                "Respaldo de ${profile.phoneE164} restaurado (${summary.restoredCount} elementos)."
            }
            _importFeedback.update { it.copy(successMessage = msg) }
        }
        return res.map { (profile, summary) -> profile to summary.restoredCount }
    }

    suspend fun receivePhoneBackupFromWifi(
        hostAndPort: String,
        code: String,
        countryCode: String,
        rawPhone: String
    ): Result<Unit> {
        val fetched = com.example.security.LocalWifiSyncClient.fetchFromPhone(hostAndPort, code)
        val envelopeJson = fetched.getOrElse { return Result.failure(it) }
        return importPhoneBackupEnvelope(
            envelopeJson = envelopeJson,
            countryCode = countryCode,
            rawPhone = rawPhone,
            trustEnvelopePhone = true
        ).map { Unit }
    }

    fun clearFeedback() {
        _importFeedback.value = ImportFeedbackState()
    }

    private fun buildVodMediaKey(
        mediaType: String,
        addonMediaId: String?,
        title: String,
        m3uChannelId: Long
    ): String {
        val cleanAddon = addonMediaId?.trim().orEmpty()
        return when {
            cleanAddon.isNotBlank() -> "$mediaType:$cleanAddon"
            m3uChannelId > 0L -> "m3u:$m3uChannelId"
            else -> "$mediaType:${title.trim().lowercase()}"
        }
    }

    private fun saveInitialVodHistoryRecord(record: ActiveVodRecord, positionMs: Long) {
        viewModelScope.launch {
            val existing = repository.getVodWatchProgress(record.mediaKey)
            val progress = VodWatchProgress(
                mediaKey = record.mediaKey,
                title = record.title,
                mediaType = record.mediaType,
                posterUrl = record.posterUrl,
                backgroundUrl = record.backgroundUrl,
                releaseInfo = record.releaseInfo,
                description = record.description,
                addonDbId = record.addonDbId,
                addonMediaId = record.addonMediaId,
                addonName = record.addonName,
                m3uChannelId = record.m3uChannelId,
                episodeId = record.episode?.id.orEmpty(),
                episodeSeason = record.episode?.season ?: 0,
                episodeNumber = record.episode?.episode ?: 0,
                episodeTitle = record.episode?.title.orEmpty(),
                lastStreamUrl = record.streamUrl,
                lastSourceBadge = record.sourceBadge,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = existing?.durationMs ?: 0L,
                updatedAtMillis = System.currentTimeMillis()
            )
            repository.saveVodWatchProgress(progress)
            if (_vodDetail.value.title == record.title) {
                _vodDetail.update { it.copy(savedProgress = progress) }
            }
        }
    }

    private fun persistVodProgressFromSnapshot(snap: PlayerUiState) {
        val ch = snap.activeChannel ?: return
        if (!snap.isVodContent) return

        val record = activeVodRecord
        val mediaKey = record?.mediaKey ?: buildVodMediaKey(
            mediaType = if (ch.category == StreamCategory.SERIES) "series" else "movie",
            addonMediaId = ch.tvgId,
            title = ch.name,
            m3uChannelId = if (ch.id > 0L) ch.id else 0L
        )
        val matchedEp = snap.episodes.firstOrNull { it.id == snap.activeEpisodeId } ?: record?.episode

        val progress = VodWatchProgress(
            mediaKey = mediaKey,
            title = record?.title ?: ch.name,
            mediaType = record?.mediaType ?: if (ch.category == StreamCategory.SERIES) "series" else "movie",
            posterUrl = record?.posterUrl?.ifBlank { ch.logoUrl } ?: ch.logoUrl,
            backgroundUrl = record?.backgroundUrl.orEmpty(),
            releaseInfo = record?.releaseInfo.orEmpty(),
            description = snap.mediaOverview.ifBlank { record?.description.orEmpty() },
            addonDbId = record?.addonDbId ?: -1L,
            addonMediaId = record?.addonMediaId ?: ch.tvgId,
            addonName = record?.addonName.orEmpty(),
            m3uChannelId = record?.m3uChannelId ?: if (ch.id > 0L) ch.id else 0L,
            episodeId = matchedEp?.id ?: snap.activeEpisodeId.orEmpty(),
            episodeSeason = matchedEp?.season ?: 0,
            episodeNumber = matchedEp?.episode ?: 0,
            episodeTitle = matchedEp?.title.orEmpty(),
            lastStreamUrl = snap.activeStreamUrl.ifBlank { record?.streamUrl.orEmpty() },
            lastSourceBadge = snap.sourceLabel.ifBlank { record?.sourceBadge.orEmpty() },
            positionMs = snap.currentPositionMs.coerceAtLeast(0L),
            durationMs = snap.durationMs.coerceAtLeast(0L),
            updatedAtMillis = System.currentTimeMillis()
        )

        viewModelScope.launch {
            repository.saveVodWatchProgress(progress)
            if (_vodDetail.value.title == progress.title) {
                _vodDetail.update { it.copy(savedProgress = progress) }
            }
            val now = System.currentTimeMillis()
            if (now - lastVaultSyncAtMs > 20_000L) {
                lastVaultSyncAtMs = now
                phoneAccountRepo.syncActiveVaultIfSignedIn()
            }
        }
    }

    override fun onCleared() {
        cloudSyncJob?.cancel()
        vodLoadJob?.cancel()
        catalogRefreshJob?.cancel()
        playerController.release()
        super.onCleared()
    }

    private data class ActiveVodRecord(
        val mediaKey: String,
        val title: String,
        val mediaType: String,
        val posterUrl: String,
        val backgroundUrl: String,
        val releaseInfo: String,
        val description: String,
        val addonDbId: Long,
        val addonMediaId: String,
        val addonName: String,
        val m3uChannelId: Long,
        val episode: AddonEpisode?,
        val streamUrl: String,
        val sourceBadge: String
    )

    private data class MetaSummary(
        val playlists: List<Playlist>,
        val totalCount: Int,
        val categoryCounts: Map<StreamCategory, Int>,
        val featured: List<Channel>,
        val favorites: List<Channel>
    )

    private data class VodExtraMeta(
        val moviesCount: Int,
        val seriesCount: Int,
        val carousels: List<EditorialCarousel>,
        val liveMatches: List<Channel>
    )

    private data class AccountAndHistorySnapshot(
        val liveHistory: List<WatchHistoryItem>,
        val vodHistory: List<VodWatchProgress>,
        val phoneProfile: PhoneAccountProfile?,
        val bridgeConfig: TorrentBridgeConfig
    )

    private data class PagedLists(
        val live: List<Channel>,
        val moviesSeries: List<Channel>,
        val search: List<Channel>,
        val switcher: List<Channel>,
        val accountAndHistory: AccountAndHistorySnapshot
    )

    private data class AddonSnapshot(
        val addons: List<InstalledAddon>,
        val catalogBundle: AddonCatalogBundle,
        val isLoadingCatalog: Boolean,
        val vodDetail: VodDetailUiState,
        val cloudSyncStatus: CloudSyncStatus
    )

    private data class FilterControls(
        val selectedCategory: StreamCategory?,
        val liveLimit: Int,
        val moviesSeriesFilter: MoviesSeriesFilter,
        val moviesSeriesQuery: String,
        val moviesSeriesLimit: Int
    )

    private data class ExtraUiControls(
        val filters: FilterControls,
        val searchQuery: String,
        val searchLimit: Int,
        val feedback: ImportFeedbackState,
        val addonSnapshot: AddonSnapshot
    )

    companion object {
        private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
    }
}
