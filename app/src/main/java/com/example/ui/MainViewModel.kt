package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.IptvRepository
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.model.EpgProgram
import com.example.model.Playlist
import com.example.model.StreamCategory
import com.example.model.WatchHistoryItem
import com.example.player.PlayerUiState
import com.example.player.VortexPlayerController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppDestination(val route: String, val label: String) {
    HOME("home", "Inicio"),
    LIVE_CHANNELS("live_channels", "Canales"),
    EPG("epg", "Guía EPG"),
    FAVORITES("favorites", "Favoritos"),
    PLAYLISTS("playlists", "Listas M3U"),
    HISTORY("history", "Historial"),
    SEARCH("search", "Buscar"),
    PLAYER("player", "Reproductor")
}

data class ImportFeedbackState(
    val isImporting: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

data class MainUiState(
    val playlists: List<Playlist> = emptyList(),
    val allChannels: List<ChannelWithEpg> = emptyList(),
    val featuredChannels: List<ChannelWithEpg> = emptyList(),
    val favoriteChannels: List<ChannelWithEpg> = emptyList(),
    val watchHistory: List<WatchHistoryItem> = emptyList(),
    val categoryCounts: Map<StreamCategory, Int> = emptyMap(),
    val selectedCategory: StreamCategory? = null,
    val searchQuery: String = "",
    val searchResults: List<ChannelWithEpg> = emptyList(),
    val epgProgramsByChannel: Map<String, List<EpgProgram>> = emptyMap(),
    val importFeedback: ImportFeedbackState = ImportFeedbackState(),
    val hasEpgData: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = IptvRepository(application.applicationContext)
    val playerController = VortexPlayerController(application.applicationContext, viewModelScope)

    private val _selectedCategory = MutableStateFlow<StreamCategory?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _importFeedback = MutableStateFlow(ImportFeedbackState())
    private val _selectedChannelInfo = MutableStateFlow<ChannelWithEpg?>(null)
    val selectedChannelInfo: StateFlow<ChannelWithEpg?> = _selectedChannelInfo.asStateFlow()

    val playerState: StateFlow<PlayerUiState> = playerController.uiState

    private val nowWindowStart = System.currentTimeMillis() - 2 * 3600_000L
    private val nowWindowEnd = System.currentTimeMillis() + 12 * 3600_000L

    private val baseDataFlow = combine(
        repository.observePlaylists(),
        repository.observeActiveChannels(),
        repository.observeFavoriteChannels(),
        repository.observeWatchHistory(),
        repository.observeEpgWindow(nowWindowStart, nowWindowEnd)
    ) { playlists, channels, favorites, history, epgList ->
        val now = System.currentTimeMillis()
        val epgGrouped = epgList.groupBy { it.channelEpgId.lowercase() }

        fun enrich(channel: Channel): ChannelWithEpg {
            val key = channel.tvgId.ifBlank { channel.tvgName.ifBlank { channel.name } }.lowercase()
            val progs = epgGrouped[key].orEmpty()
            val current = progs.firstOrNull { now in it.startTimeMillis..it.endTimeMillis }
            val next = progs.firstOrNull { it.startTimeMillis > now }
            return ChannelWithEpg(channel = channel, currentProgram = current, nextProgram = next)
        }

        val enrichedAll = channels.map(::enrich)
        val enrichedFeatured = enrichedAll.filter { it.channel.isFeatured }.take(15).ifEmpty {
            enrichedAll.take(12)
        }
        val enrichedFavorites = favorites.map(::enrich)
        val counts = StreamCategory.entries.associateWith { cat ->
            enrichedAll.count { it.channel.category == cat }
        }

        BaseSnapshot(
            playlists = playlists,
            allChannels = enrichedAll,
            featuredChannels = enrichedFeatured,
            favoriteChannels = enrichedFavorites,
            watchHistory = history,
            categoryCounts = counts,
            epgByChannel = epgGrouped,
            hasEpg = epgList.isNotEmpty()
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        baseDataFlow,
        _selectedCategory,
        _searchQuery,
        _importFeedback
    ) { snapshot, selectedCat, query, feedback ->
        val trimmed = query.trim().lowercase()
        val searchMatches = if (trimmed.isEmpty()) {
            snapshot.allChannels
        } else {
            snapshot.allChannels.filter { item ->
                item.channel.name.lowercase().contains(trimmed) ||
                    item.channel.rawGroupTitle.lowercase().contains(trimmed) ||
                    item.channel.category.displayName.lowercase().contains(trimmed) ||
                    (item.currentProgram?.title?.lowercase()?.contains(trimmed) == true)
            }
        }

        MainUiState(
            playlists = snapshot.playlists,
            allChannels = snapshot.allChannels,
            featuredChannels = snapshot.featuredChannels,
            favoriteChannels = snapshot.favoriteChannels,
            watchHistory = snapshot.watchHistory,
            categoryCounts = snapshot.categoryCounts,
            selectedCategory = selectedCat,
            searchQuery = query,
            searchResults = searchMatches,
            epgProgramsByChannel = snapshot.epgByChannel,
            importFeedback = feedback,
            hasEpgData = snapshot.hasEpg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState()
    )

    fun selectCategory(category: StreamCategory?) {
        _selectedCategory.value = category
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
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

    fun toggleFavorite(channel: Channel) {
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
            val result = repository.importPlaylistFromUrl(
                name = name,
                url = url,
                epgUrl = epgUrl,
                username = username,
                password = password,
                userAgent = userAgent
            )
            result.onSuccess { playlist ->
                _importFeedback.value = ImportFeedbackState(
                    successMessage = "Lista \"${playlist.name}\" importada (${playlist.channelCount} canales)."
                )
            }.onFailure { err ->
                _importFeedback.value = ImportFeedbackState(
                    errorMessage = err.message ?: "Error al importar la lista desde URL."
                )
            }
        }
    }

    fun importFromFile(name: String, uri: Uri, displayFileName: String, epgUrl: String?) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            val result = repository.importPlaylistFromUri(
                name = name,
                uri = uri,
                displayFileName = displayFileName,
                epgUrl = epgUrl
            )
            result.onSuccess { playlist ->
                _importFeedback.value = ImportFeedbackState(
                    successMessage = "Archivo \"${playlist.name}\" importado (${playlist.channelCount} canales)."
                )
            }.onFailure { err ->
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
            val result = repository.updatePlaylist(
                playlistId = playlistId,
                newName = newName,
                newUrlOrPath = newUrlOrPath,
                newEpgUrl = newEpgUrl,
                newUsername = newUsername,
                newPassword = newPassword,
                newUserAgent = newUserAgent,
                clearCredentials = clearCredentials
            )
            result.onSuccess { playlist ->
                _importFeedback.value = ImportFeedbackState(
                    successMessage = "Lista \"${playlist.name}\" actualizada."
                )
            }.onFailure { err ->
                _importFeedback.value = ImportFeedbackState(
                    errorMessage = err.message ?: "No se pudo actualizar la lista."
                )
            }
        }
    }

    fun refreshPlaylist(playlistId: Long) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.refreshPlaylist(playlistId)
                .onSuccess { count ->
                    _importFeedback.value = ImportFeedbackState(
                        successMessage = "Lista actualizada ($count canales)."
                    )
                }
                .onFailure { err ->
                    _importFeedback.value = ImportFeedbackState(
                        errorMessage = err.message ?: "Error al actualizar la lista."
                    )
                }
        }
    }

    fun refreshEpg(playlistId: Long) {
        viewModelScope.launch {
            _importFeedback.value = ImportFeedbackState(isImporting = true)
            repository.refreshEpgForPlaylist(playlistId)
                .onSuccess { count ->
                    _importFeedback.value = ImportFeedbackState(
                        successMessage = "Guía EPG actualizada ($count programas)."
                    )
                }
                .onFailure { err ->
                    _importFeedback.value = ImportFeedbackState(
                        errorMessage = err.message ?: "No se pudo cargar la guía EPG."
                    )
                }
        }
    }

    fun togglePlaylistActive(playlistId: Long, active: Boolean) {
        viewModelScope.launch {
            repository.setPlaylistActive(playlistId, active)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            val activeChannel = playerState.value.activeChannel
            if (activeChannel?.playlistId == playlistId) {
                playerController.stopPlayback()
            }
            repository.deletePlaylist(playlistId)
            _importFeedback.value = ImportFeedbackState(successMessage = "Lista eliminada.")
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearWatchHistory()
        }
    }

    fun clearFeedback() {
        _importFeedback.value = ImportFeedbackState()
    }

    override fun onCleared() {
        playerController.release()
        super.onCleared()
    }

    private data class BaseSnapshot(
        val playlists: List<Playlist>,
        val allChannels: List<ChannelWithEpg>,
        val featuredChannels: List<ChannelWithEpg>,
        val favoriteChannels: List<ChannelWithEpg>,
        val watchHistory: List<WatchHistoryItem>,
        val categoryCounts: Map<StreamCategory, Int>,
        val epgByChannel: Map<String, List<EpgProgram>>,
        val hasEpg: Boolean
    )
}
