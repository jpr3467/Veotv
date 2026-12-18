package com.example.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.data.repository.PlayableStream
import com.example.model.AddonEpisode
import com.example.model.AddonSubtitleTrack
import com.example.model.Channel
import com.example.model.EpgProgram
import com.example.model.StreamCategory
import com.example.model.VodSourceOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.TimeUnit

data class TrackChoice(
    val id: String,
    val label: String,
    val languageCode: String,
    val isSelected: Boolean,
    val mediaTrackGroup: TrackGroup,
    val trackIndex: Int
)

enum class AudioLanguagePreference(val label: String, val codes: List<String>) {
    AUTO("Automático", emptyList()),
    SPANISH("Español", listOf("es", "spa", "es-419", "es-mx", "es-es", "lat")),
    ENGLISH("Inglés", listOf("en", "eng", "en-us", "en-gb"))
}

data class PlayerUiState(
    val activeChannel: Channel? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isLiveStream: Boolean = true,
    val isVodContent: Boolean = false,
    val mediaOverview: String = "",
    val seasonEpisodeLabel: String = "",
    val sourceLabel: String = "",
    val activeStreamUrl: String = "",
    val vodSources: List<VodSourceOption> = emptyList(),
    val episodes: List<AddonEpisode> = emptyList(),
    val activeEpisodeId: String? = null,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val errorMessage: String? = null,
    val isFullscreen: Boolean = false,
    val upcomingPrograms: List<EpgProgram> = emptyList(),
    val audioTracks: List<TrackChoice> = emptyList(),
    val subtitleTracks: List<TrackChoice> = emptyList(),
    val subtitlesEnabled: Boolean = false,
    val preferredAudio: AudioLanguagePreference = AudioLanguagePreference.SPANISH,
    val externalSubtitlesCount: Int = 0
)

@OptIn(UnstableApi::class)
class VortexPlayerController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _uiState = MutableStateFlow(PlayerUiState(volume = readInitialVolume()))
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var lastStream: PlayableStream? = null
    private var progressJob: Job? = null
    private var retriedWithoutExternalSubs = false
    private var retriedForcedHls = false
    private var pendingSeekMs = 0L
    private var lastProgressCallbackMs = 0L

    var onVodProgressUpdate: ((PlayerUiState) -> Unit)? = null

    private val trackSelector by lazy {
        DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setAllowAudioMixedDecoderSupportAdaptiveness(true)
                    .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                    .setPreferredAudioLanguages("es", "spa", "en", "eng")
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            )
        }
    }

    val exoPlayer: ExoPlayer by lazy {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_200, 2_500)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)

        ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                playWhenReady = false
                addListener(playerListener)
            }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val duration = exoPlayer.duration.coerceAtLeast(0L)
            val isLive = if (_uiState.value.isVodContent && duration > 0L) {
                false
            } else {
                exoPlayer.isCurrentMediaItemLive || exoPlayer.duration == C.TIME_UNSET
            }
            if (playbackState == Player.STATE_READY && pendingSeekMs > 1_500L) {
                val targetSeek = if (duration > 5_000L) {
                    pendingSeekMs.coerceAtMost((duration - 3_000L).coerceAtLeast(0L))
                } else {
                    pendingSeekMs
                }
                pendingSeekMs = 0L
                if (targetSeek > 1_000L) {
                    exoPlayer.seekTo(targetSeek)
                    _uiState.update { it.copy(currentPositionMs = targetSeek, durationMs = duration, isLiveStream = isLive) }
                }
            }
            _uiState.update { state ->
                state.copy(
                    isBuffering = buffering,
                    isLiveStream = isLive,
                    durationMs = duration
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            _uiState.update {
                it.copy(
                    isPlaying = isPlaying,
                    currentPositionMs = if (currentPos > 0L) currentPos else it.currentPositionMs,
                    durationMs = if (dur > 0L) dur else it.durationMs
                )
            }
            if (isPlaying) {
                startProgressTicker()
            } else {
                progressJob?.cancel()
                val snap = _uiState.value
                if (snap.activeChannel != null && snap.isVodContent) {
                    onVodProgressUpdate?.invoke(snap)
                }
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _uiState.update {
                it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTrackLists(tracks)
        }

        override fun onPlayerError(error: PlaybackException) {
            val stream = lastStream
            // Auto-recover if an external subtitle URL failed and killed MergingMediaSource
            if (stream != null && stream.externalSubtitles.isNotEmpty() && !retriedWithoutExternalSubs) {
                retriedWithoutExternalSubs = true
                prepareAndPlayInternal(
                    stream = stream.copy(externalSubtitles = emptyList()),
                    forceHls = retriedForcedHls
                )
                return
            }

            // Auto-recover if an extensionless IPTV VOD/stream URL is actually HLS
            val isParserOrManifestError = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
            if (stream != null && isParserOrManifestError && !retriedForcedHls) {
                retriedForcedHls = true
                prepareAndPlayInternal(
                    stream = stream.copy(externalSubtitles = emptyList()),
                    forceHls = true
                )
                return
            }

            val friendlyMessage = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "No se pudo conectar con la fuente. Prueba otra fuente de addon o verifica tu conexión."
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                    "El enlace devolvió un error del servidor o ya expiró. Prueba otra fuente disponible."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                    "Formato de video no compatible con este enlace. Prueba otra fuente Stremio/Nuvio."
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED ->
                    "No se pudo decodificar este archivo en el dispositivo. Intenta con otra fuente."
                else -> "Error de reproducción: ${error.localizedMessage ?: "Señal interrumpida"}"
            }
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = friendlyMessage
                )
            }
        }
    }

    fun playStream(
        stream: PlayableStream,
        epgPrograms: List<EpgProgram> = emptyList(),
        vodSources: List<VodSourceOption> = emptyList(),
        episodes: List<AddonEpisode> = emptyList(),
        activeEpisodeId: String? = null,
        resumePositionMs: Long = 0L
    ) {
        val prevSnapshot = _uiState.value
        if (prevSnapshot.activeChannel != null && prevSnapshot.isVodContent) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(prevSnapshot.currentPositionMs)
            val dur = exoPlayer.duration.coerceAtLeast(prevSnapshot.durationMs)
            onVodProgressUpdate?.invoke(prevSnapshot.copy(currentPositionMs = pos, durationMs = dur))
        }

        lastStream = stream
        retriedWithoutExternalSubs = false
        retriedForcedHls = false
        pendingSeekMs = resumePositionMs.coerceAtLeast(0L)
        lastProgressCallbackMs = System.currentTimeMillis()

        val vodMode = stream.isVod ||
            stream.channel.category == StreamCategory.PELICULAS ||
            stream.channel.category == StreamCategory.SERIES ||
            looksLikeVodFile(stream.streamUrl)

        _uiState.update {
            it.copy(
                activeChannel = stream.channel,
                isBuffering = true,
                errorMessage = null,
                isLiveStream = !vodMode,
                isVodContent = vodMode,
                mediaOverview = stream.overview,
                seasonEpisodeLabel = stream.seasonEpisodeLabel,
                sourceLabel = stream.sourceLabel.ifBlank { stream.channel.rawGroupTitle },
                activeStreamUrl = stream.streamUrl,
                vodSources = vodSources.ifEmpty {
                    if (vodMode) {
                        listOf(
                            VodSourceOption(
                                id = "active_m3u_${stream.channel.id}",
                                title = stream.channel.name,
                                details = stream.sourceLabel.ifBlank { stream.channel.rawGroupTitle },
                                streamUrl = stream.streamUrl,
                                headers = stream.headers,
                                sourceBadge = "M3U",
                                externalSubtitles = stream.externalSubtitles,
                                isFromM3u = true
                            )
                        )
                    } else {
                        emptyList()
                    }
                },
                episodes = episodes,
                activeEpisodeId = activeEpisodeId,
                currentPositionMs = pendingSeekMs,
                durationMs = 0L,
                upcomingPrograms = if (vodMode) emptyList() else epgPrograms,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                externalSubtitlesCount = stream.externalSubtitles.size
            )
        }

        prepareAndPlayInternal(stream = stream, forceHls = false)
    }

    fun updateVodContext(
        vodSources: List<VodSourceOption>,
        episodes: List<AddonEpisode>,
        overview: String
    ) {
        _uiState.update { current ->
            current.copy(
                vodSources = vodSources.ifEmpty { current.vodSources },
                episodes = episodes.ifEmpty { current.episodes },
                mediaOverview = overview.ifBlank { current.mediaOverview }
            )
        }
    }

    private fun prepareAndPlayInternal(stream: PlayableStream, forceHls: Boolean) {
        val sanitizedUrl = sanitizeStreamUrl(stream.streamUrl)
        val mergedHeaders = LinkedHashMap<String, String>()
        var customUa: String? = null
        stream.headers.forEach { (k, v) ->
            if (k.equals("User-Agent", ignoreCase = true) && v.isNotBlank()) {
                customUa = v.trim()
            } else if (v.isNotBlank()) {
                mergedHeaders[k] = v.trim()
            }
        }
        val resolvedUa = customUa
            ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        mergedHeaders["User-Agent"] = resolvedUa

        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(resolvedUa)
            .setDefaultRequestProperties(mergedHeaders)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        val uri = Uri.parse(sanitizedUrl)
        val lowerPath = uri.path?.lowercase().orEmpty()
        val isHls = forceHls ||
            lowerPath.endsWith(".m3u8") ||
            lowerPath.contains(".m3u8") ||
            sanitizedUrl.contains("format=m3u8", ignoreCase = true) ||
            sanitizedUrl.contains("output=m3u8", ignoreCase = true) ||
            sanitizedUrl.contains("output=hls", ignoreCase = true)

        val subtitleConfigs = stream.externalSubtitles
            .filter { it.url.startsWith("http://", true) || it.url.startsWith("https://", true) }
            .take(6)
            .map { buildSubtitleConfig(it) }

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(uri)
            .setMediaId(stream.channel.id.toString())
            .setSubtitleConfigurations(subtitleConfigs)

        if (isHls) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        val mediaItem = mediaItemBuilder.build()
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        val mediaSource = if (isHls && subtitleConfigs.isEmpty()) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
        } else {
            DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
                .createMediaSource(mediaItem)
        }

        exoPlayer.stop()
        exoPlayer.setPlaybackSpeed(_uiState.value.playbackSpeed)
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private fun sanitizeStreamUrl(raw: String): String {
        return raw.trim().replace(" ", "%20")
    }

    private fun looksLikeVodFile(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".mp4") ||
            lower.contains(".mkv") ||
            lower.contains(".avi") ||
            lower.contains(".mov") ||
            lower.contains(".webm") ||
            lower.contains("/movie/") ||
            lower.contains("/series/")
    }

    fun selectAudioPreference(pref: AudioLanguagePreference) {
        _uiState.update { it.copy(preferredAudio = pref) }
        val builder = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)

        if (pref.codes.isNotEmpty()) {
            builder.setPreferredAudioLanguages(*pref.codes.toTypedArray())
        } else {
            builder.setPreferredAudioLanguages()
        }
        exoPlayer.trackSelectionParameters = builder.build()

        if (pref.codes.isNotEmpty()) {
            val matching = _uiState.value.audioTracks.firstOrNull { track ->
                val lang = track.languageCode.lowercase()
                val label = track.label.lowercase()
                pref.codes.any { code -> lang.startsWith(code) } ||
                    (pref == AudioLanguagePreference.SPANISH && (label.contains("español") || label.contains("spanish") || label.contains("latino") || label.contains("castellano"))) ||
                    (pref == AudioLanguagePreference.ENGLISH && (label.contains("english") || label.contains("inglés") || label.contains("ingles")))
            }
            if (matching != null) {
                selectSpecificAudioTrack(matching)
            }
        }
    }

    fun selectSpecificAudioTrack(choice: TrackChoice) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(
                TrackSelectionOverride(choice.mediaTrackGroup, choice.trackIndex)
            )
            .build()
    }

    fun selectSpecificSubtitleTrack(choice: TrackChoice) {
        _uiState.update { it.copy(subtitlesEnabled = true) }
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(
                TrackSelectionOverride(choice.mediaTrackGroup, choice.trackIndex)
            )
            .build()
    }

    fun setSubtitleLanguage(langCode: String?) {
        if (langCode == null) {
            _uiState.update { it.copy(subtitlesEnabled = false) }
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            return
        }

        _uiState.update { it.copy(subtitlesEnabled = true) }
        val codes = if (langCode == "es") arrayOf("es", "spa", "es-419", "lat") else arrayOf("en", "eng")
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setPreferredTextLanguages(*codes)
            .build()

        val match = _uiState.value.subtitleTracks.firstOrNull { sub ->
            val l = sub.languageCode.lowercase()
            val lbl = sub.label.lowercase()
            codes.any { l.startsWith(it) } ||
                (langCode == "es" && (lbl.contains("español") || lbl.contains("spanish") || lbl.contains("latino"))) ||
                (langCode == "en" && (lbl.contains("english") || lbl.contains("inglés") || lbl.contains("ingles")))
        }
        if (match != null) {
            selectSpecificSubtitleTrack(match)
        }
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(1.0f, 1.25f, 1.5f, 0.75f)
        val current = _uiState.value.playbackSpeed
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
        val next = speeds[(idx + 1) % speeds.size]
        exoPlayer.setPlaybackSpeed(next)
        _uiState.update { it.copy(playbackSpeed = next) }
    }

    private fun refreshTrackLists(tracks: Tracks) {
        val audioList = mutableListOf<TrackChoice>()
        val subList = mutableListOf<TrackChoice>()
        var anySubSelected = false

        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        if (!group.isTrackSupported(i)) continue
                        val format = group.getTrackFormat(i)
                        val selected = group.isTrackSelected(i)
                        audioList.add(
                            TrackChoice(
                                id = "a_${groupIdx}_$i",
                                label = buildTrackLabel(format, "Audio ${audioList.size + 1}"),
                                languageCode = format.language.orEmpty(),
                                isSelected = selected,
                                mediaTrackGroup = group.mediaTrackGroup,
                                trackIndex = i
                            )
                        )
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        if (!group.isTrackSupported(i)) continue
                        val format = group.getTrackFormat(i)
                        val selected = group.isTrackSelected(i)
                        if (selected) anySubSelected = true
                        subList.add(
                            TrackChoice(
                                id = "t_${groupIdx}_$i",
                                label = buildTrackLabel(format, "Subtítulo ${subList.size + 1}"),
                                languageCode = format.language.orEmpty(),
                                isSelected = selected,
                                mediaTrackGroup = group.mediaTrackGroup,
                                trackIndex = i
                            )
                        )
                    }
                }
            }
        }

        _uiState.update {
            it.copy(
                audioTracks = audioList,
                subtitleTracks = subList,
                subtitlesEnabled = anySubSelected
            )
        }
    }

    private fun buildTrackLabel(format: Format, fallback: String): String {
        val lang = format.language?.trim().orEmpty()
        val langName = when (lang.lowercase()) {
            "es", "spa", "es-419", "es-mx", "es-es", "lat" -> "Español"
            "en", "eng", "en-us", "en-gb" -> "Inglés"
            "pt", "por", "pt-br" -> "Portugués"
            "fr", "fra", "fre" -> "Francés"
            "" -> ""
            else -> Locale.forLanguageTag(lang).getDisplayLanguage(Locale("es"))
                .replaceFirstChar { c -> c.uppercaseChar() }
                .ifBlank { lang.uppercase() }
        }
        val rawLabel = format.label?.trim().orEmpty()
        return when {
            langName.isNotEmpty() && rawLabel.isNotEmpty() && !rawLabel.equals(langName, true) ->
                "$langName • $rawLabel"
            langName.isNotEmpty() -> langName
            rawLabel.isNotEmpty() -> rawLabel
            else -> fallback
        }
    }

    private fun buildSubtitleConfig(sub: AddonSubtitleTrack): MediaItem.SubtitleConfiguration {
        val lowerUrl = sub.url.lowercase()
        val mime = when {
            lowerUrl.contains(".vtt") -> MimeTypes.TEXT_VTT
            lowerUrl.contains(".ass") || lowerUrl.contains(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        return MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
            .setMimeType(mime)
            .setLanguage(sub.lang)
            .setLabel(sub.label)
            .setSelectionFlags(0)
            .build()
    }

    fun retryCurrentStream() {
        lastStream?.let {
            retriedWithoutExternalSubs = false
            retriedForcedHls = false
            _uiState.update { state -> state.copy(isBuffering = true, errorMessage = null) }
            prepareAndPlayInternal(it, forceHls = false)
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_IDLE || _uiState.value.errorMessage != null) {
                retryCurrentStream()
            } else {
                exoPlayer.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        if (exoPlayer.isCurrentMediaItemSeekable || _uiState.value.isVodContent) {
            exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
            _uiState.update { it.copy(currentPositionMs = positionMs.coerceAtLeast(0L)) }
        }
    }

    fun seekToLiveEdge() {
        if (exoPlayer.isCurrentMediaItemLive) {
            exoPlayer.seekToDefaultPosition()
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        exoPlayer.volume = clamped
        _uiState.update { it.copy(volume = clamped, isMuted = clamped == 0f) }
    }

    fun toggleMute() {
        val currentlyMuted = _uiState.value.isMuted
        if (currentlyMuted) {
            val restored = _uiState.value.volume.takeIf { it > 0.05f } ?: 0.8f
            exoPlayer.volume = restored
            _uiState.update { it.copy(isMuted = false, volume = restored) }
        } else {
            exoPlayer.volume = 0f
            _uiState.update { it.copy(isMuted = true) }
        }
    }

    fun cycleResizeMode() {
        val next = when (_uiState.value.resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        _uiState.update { it.copy(resizeMode = next) }
    }

    fun setFullscreen(fullscreen: Boolean) {
        _uiState.update { it.copy(isFullscreen = fullscreen) }
    }

    fun stopPlayback() {
        progressJob?.cancel()
        val snap = _uiState.value
        if (snap.activeChannel != null && snap.isVodContent) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(snap.currentPositionMs)
            val dur = exoPlayer.duration.coerceAtLeast(snap.durationMs)
            onVodProgressUpdate?.invoke(snap.copy(currentPositionMs = pos, durationMs = dur))
        }
        pendingSeekMs = 0L
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _uiState.update {
            it.copy(
                activeChannel = null,
                isPlaying = false,
                isBuffering = false,
                isVodContent = false,
                errorMessage = null,
                isFullscreen = false
            )
        }
    }

    fun release() {
        progressJob?.cancel()
        exoPlayer.removeListener(playerListener)
        exoPlayer.release()
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val live = if (_uiState.value.isVodContent && dur > 0L) {
                    false
                } else {
                    exoPlayer.isCurrentMediaItemLive || exoPlayer.duration == C.TIME_UNSET
                }
                _uiState.update {
                    it.copy(
                        currentPositionMs = pos,
                        durationMs = dur,
                        isLiveStream = live
                    )
                }
                val snap = _uiState.value
                val now = System.currentTimeMillis()
                if (snap.activeChannel != null && snap.isVodContent && now - lastProgressCallbackMs >= 5_000L) {
                    lastProgressCallbackMs = now
                    onVodProgressUpdate?.invoke(snap)
                }
                delay(1000L)
            }
        }
    }

    private fun readInitialVolume(): Float {
        val manager = audioManager ?: return 1f
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (current.toFloat() / max.toFloat()).coerceIn(0.2f, 1f)
    }
}
