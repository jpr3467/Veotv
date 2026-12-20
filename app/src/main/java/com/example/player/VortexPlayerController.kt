package com.example.player

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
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
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.data.repository.PlayableStream
import com.example.model.AddonEpisode
import com.example.model.AddonSubtitleTrack
import com.example.model.Channel
import com.example.model.EpgProgram
import com.example.model.StreamCategory
import com.example.model.VodSourceOption
import kotlinx.coroutines.CancellationException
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
import okhttp3.ConnectionPool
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

enum class VideoQualityPreset(
    val label: String,
    val maxWidth: Int,
    val maxHeight: Int,
    val forceHighestBitrate: Boolean
) {
    AUTO_MAX("Máx / 4K", Int.MAX_VALUE, Int.MAX_VALUE, true),
    FHD_1080P("1080p Alta", 1920, 1080, true),
    HD_720P("720p Fluido", 1280, 720, false),
    DATA_SAVER("Ahorro", 854, 480, false)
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
    val videoBitrateBps: Int = 0,
    val videoCodecLabel: String = "",
    val qualityPreset: VideoQualityPreset = VideoQualityPreset.AUTO_MAX,
    val errorMessage: String? = null,
    val isFullscreen: Boolean = false,
    val upcomingPrograms: List<EpgProgram> = emptyList(),
    val audioTracks: List<TrackChoice> = emptyList(),
    val subtitleTracks: List<TrackChoice> = emptyList(),
    val subtitlesEnabled: Boolean = false,
    val preferredAudio: AudioLanguagePreference = AudioLanguagePreference.SPANISH,
    val externalSubtitlesCount: Int = 0
)

/**
 * Sanitizes HTTP headers so OkHttp never throws IllegalArgumentException on
 * non-ASCII, newline, or control characters returned by third-party addons/M3U lists.
 */
object HttpHeaderSanitizer {
    fun isValidHeaderName(name: String): Boolean {
        if (name.isEmpty()) return false
        return name.all { c -> c.code in 0x21..0x7E && c !in "()<>@,;:\\\"/[]?={} " }
    }

    fun sanitizeHeaderValue(value: String): String {
        val sb = StringBuilder(value.length)
        for (c in value) {
            if (c == '\t' || c.code in 0x20..0x7E) {
                sb.append(c)
            }
        }
        return sb.toString().trim()
    }

    fun sanitizeHeaders(raw: Map<String, String>): LinkedHashMap<String, String> {
        val clean = LinkedHashMap<String, String>()
        raw.forEach { (k, v) ->
            val key = k.trim()
            if (!isValidHeaderName(key)) return@forEach
            val value = sanitizeHeaderValue(v)
            if (value.isNotEmpty()) {
                clean[key] = value
            }
        }
        return clean
    }

    fun isPlayableStreamUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase(Locale.ROOT)
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("content://") ||
            lower.startsWith("file://") ||
            lower.startsWith("rtsp://") ||
            lower.startsWith("rtmp://")
    }

    fun normalizeStreamUrl(rawUrl: String): String {
        return rawUrl.trim()
            .replace(" ", "%20")
            .replace("\r", "")
            .replace("\n", "")
    }
}

data class AdaptiveBufferProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val targetBufferBytes: Int,
    val backBufferMs: Int,
    val enableTunneling: Boolean
)

enum class StreamContainerHint {
    HLS,
    DASH,
    PROGRESSIVE
}

/**
 * Pure Kotlin helper that picks lag-free 4K buffer limits, container types,
 * and readable UHD/HD badges for both Android TV boxes and phones.
 */
object PlaybackProfileSelector {
    fun selectBufferProfile(
        memoryClassMb: Int,
        isLowRamDevice: Boolean,
        isTvDevice: Boolean
    ): AdaptiveBufferProfile {
        return when {
            isLowRamDevice || memoryClassMb <= 192 -> AdaptiveBufferProfile(
                minBufferMs = 12_000,
                maxBufferMs = 30_000,
                bufferForPlaybackMs = 800,
                bufferForPlaybackAfterRebufferMs = 2_000,
                targetBufferBytes = 48 * 1024 * 1024,
                backBufferMs = 8_000,
                enableTunneling = false
            )
            memoryClassMb >= 384 -> AdaptiveBufferProfile(
                minBufferMs = 20_000,
                maxBufferMs = 60_000,
                bufferForPlaybackMs = 1_000,
                bufferForPlaybackAfterRebufferMs = 2_500,
                targetBufferBytes = 128 * 1024 * 1024,
                backBufferMs = 15_000,
                // Tunneling can stall/desync on many budget Amlogic/Rockchip TV boxes; async queueing + decoder fallback is smoother.
                enableTunneling = false
            )
            else -> AdaptiveBufferProfile(
                minBufferMs = 18_000,
                maxBufferMs = 45_000,
                bufferForPlaybackMs = 1_000,
                bufferForPlaybackAfterRebufferMs = 2_500,
                targetBufferBytes = 96 * 1024 * 1024,
                backBufferMs = 12_000,
                enableTunneling = false
            )
        }
    }

    fun detectContainer(url: String, path: String?, forceHls: Boolean): StreamContainerHint {
        if (forceHls) return StreamContainerHint.HLS
        val lowerPath = path?.lowercase(Locale.ROOT).orEmpty()
        val lowerUrl = url.lowercase(Locale.ROOT)
        return when {
            lowerPath.endsWith(".m3u8") ||
                lowerPath.contains(".m3u8") ||
                lowerUrl.contains("format=m3u8") ||
                lowerUrl.contains("output=m3u8") ||
                lowerUrl.contains("output=hls") -> StreamContainerHint.HLS
            lowerPath.endsWith(".mpd") ||
                lowerPath.contains(".mpd") ||
                lowerUrl.contains("format=mpd") ||
                lowerUrl.contains("format=dash") ||
                lowerUrl.contains("output=dash") -> StreamContainerHint.DASH
            else -> StreamContainerHint.PROGRESSIVE
        }
    }

    fun is4kVideo(width: Int, height: Int): Boolean =
        width >= 3800 || height >= 2000

    fun formatVideoResolutionLabel(width: Int, height: Int): String? {
        if (width <= 0 && height <= 0) return null
        return when {
            is4kVideo(width, height) -> "4K UHD"
            width >= 2500 || height >= 1400 -> "1440p QHD"
            width >= 1900 || height >= 1000 -> "1080p FHD"
            width >= 1200 || height >= 700 -> "720p HD"
            height > 0 -> "${height}p"
            else -> "${width}w"
        }
    }

    fun formatResizeModeLabel(resizeMode: Int): String = when (resizeMode) {
        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Llenar"
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
        else -> "Ajustar"
    }

    fun formatBitrateMbps(bitrateBps: Int): String? {
        if (bitrateBps <= 0) return null
        return if (bitrateBps >= 1_000_000) {
            String.format(Locale.US, "%.1f Mbps", bitrateBps / 1_000_000.0)
        } else {
            "${(bitrateBps / 1000).coerceAtLeast(1)} kbps"
        }
    }

    fun formatCodecShortLabel(mimeType: String?): String? {
        val lower = mimeType?.lowercase(Locale.ROOT).orEmpty()
        return when {
            lower.contains("hevc") || lower.contains("h265") -> "HEVC"
            lower.contains("av01") || lower.contains("av1") -> "AV1"
            lower.contains("vp9") -> "VP9"
            lower.contains("avc") || lower.contains("h264") -> "H.264"
            lower.contains("dolby-vision") -> "DV"
            else -> null
        }
    }
}

@OptIn(UnstableApi::class)
class VortexPlayerController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val okHttpClient = OkHttpClient.Builder()
        .dispatcher(okhttp3.Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 10
        })
        .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val isTvDevice: Boolean =
        (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)
            ?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

    private val bufferProfile: AdaptiveBufferProfile = PlaybackProfileSelector.selectBufferProfile(
        memoryClassMb = activityManager?.largeMemoryClass?.coerceAtLeast(activityManager.memoryClass) ?: 256,
        isLowRamDevice = activityManager?.isLowRamDevice ?: false,
        isTvDevice = isTvDevice
    )

    private val _uiState = MutableStateFlow(PlayerUiState(volume = readInitialVolume()))
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var lastStream: PlayableStream? = null
    private var progressJob: Job? = null
    private var retriedWithoutExternalSubs = false
    private var retriedForcedHls = false
    private var retriedLiveBehind = false
    private var retriedWithoutTunneling = false
    private var retried1080pFallback = false
    private var pendingSeekMs = 0L
    private var lastProgressCallbackMs = 0L

    @Volatile
    private var isReleased = false

    @Volatile
    private var isPlayerCreated = false

    var onVodProgressUpdate: ((PlayerUiState) -> Unit)? = null

    private val bandwidthMeter by lazy {
        DefaultBandwidthMeter.Builder(context)
            .setInitialBitrateEstimate(if (isTvDevice) 24_000_000L else 16_000_000L)
            .build()
    }

    private val trackSelector by lazy {
        DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setMaxVideoSize(VideoQualityPreset.AUTO_MAX.maxWidth, VideoQualityPreset.AUTO_MAX.maxHeight)
                    .setMaxVideoBitrate(Int.MAX_VALUE)
                    .setForceHighestSupportedBitrate(true)
                    .setExceedVideoConstraintsIfNecessary(false)
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setAllowAudioMixedDecoderSupportAdaptiveness(true)
                    .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                    .setPreferredAudioMimeTypes(
                        MimeTypes.AUDIO_E_AC3_JOC,
                        MimeTypes.AUDIO_E_AC3,
                        MimeTypes.AUDIO_AC3,
                        MimeTypes.AUDIO_AAC
                    )
                    .setTunnelingEnabled(bufferProfile.enableTunneling)
                    .setPreferredAudioLanguages("es", "spa", "en", "eng")
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            )
        }
    }

    val exoPlayer: ExoPlayer by lazy {
        isPlayerCreated = true
        val allocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)
        val loadControl = DefaultLoadControl.Builder()
            .setAllocator(allocator)
            .setBufferDurationsMs(
                /* minBufferMs = */ bufferProfile.minBufferMs,
                /* maxBufferMs = */ bufferProfile.maxBufferMs,
                /* bufferForPlaybackMs = */ bufferProfile.bufferForPlaybackMs,
                /* bufferForPlaybackAfterRebufferMs = */ bufferProfile.bufferForPlaybackAfterRebufferMs
            )
            .setTargetBufferBytes(bufferProfile.targetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(bufferProfile.backBufferMs, true)
            .build()

        // Async MediaCodec queueing eliminates 4K frame drops; decoder fallback keeps playback safe on all chipsets.
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setEnableDecoderFallback(true)
            .forceEnableMediaCodecAsynchronousQueueing()

        ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setBandwidthMeter(bandwidthMeter)
            .setLoadControl(loadControl)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .setWakeMode(C.WAKE_MODE_NETWORK)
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

    private fun safePositionMs(): Long {
        if (!isPlayerCreated || isReleased) return _uiState.value.currentPositionMs
        return runCatching {
            val pos = exoPlayer.currentPosition
            if (pos == C.TIME_UNSET || pos < 0L) 0L else pos
        }.getOrDefault(_uiState.value.currentPositionMs)
    }

    private fun safeDurationMs(): Long {
        if (!isPlayerCreated || isReleased) return _uiState.value.durationMs
        return runCatching {
            val dur = exoPlayer.duration
            if (dur == C.TIME_UNSET || dur < 0L) 0L else dur
        }.getOrDefault(0L)
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isReleased) return
            val buffering = playbackState == Player.STATE_BUFFERING
            val duration = safeDurationMs()
            val isLive = if (_uiState.value.isVodContent && duration > 0L) {
                false
            } else {
                runCatching { exoPlayer.isCurrentMediaItemLive || exoPlayer.duration == C.TIME_UNSET }
                    .getOrDefault(!_uiState.value.isVodContent)
            }
            if (playbackState == Player.STATE_READY && pendingSeekMs > 1_500L) {
                val targetSeek = if (duration > 5_000L) {
                    pendingSeekMs.coerceAtMost((duration - 3_000L).coerceAtLeast(0L))
                } else {
                    pendingSeekMs
                }
                pendingSeekMs = 0L
                if (targetSeek > 1_000L) {
                    runCatching { exoPlayer.seekTo(targetSeek) }
                    _uiState.update {
                        it.copy(
                            currentPositionMs = targetSeek,
                            durationMs = duration,
                            isLiveStream = isLive
                        )
                    }
                }
            }
            _uiState.update { state ->
                if (state.isBuffering == buffering && state.isLiveStream == isLive && state.durationMs == duration) {
                    state
                } else {
                    state.copy(
                        isBuffering = buffering,
                        isLiveStream = isLive,
                        durationMs = duration
                    )
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isReleased) return
            val currentPos = safePositionMs()
            val dur = safeDurationMs()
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
            if (isReleased) return
            _uiState.update {
                if (it.videoWidth == videoSize.width && it.videoHeight == videoSize.height) {
                    it
                } else {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (isReleased) return
            runCatching { refreshTrackLists(tracks) }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (isReleased) return
            val stream = lastStream

            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && !retriedLiveBehind) {
                retriedLiveBehind = true
                runCatching {
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                }
                return
            }

            // Preserve current position across auto-retries so the user never loses their timestamp.
            val currentPos = safePositionMs()
            if (_uiState.value.isVodContent && currentPos > 1_500L) {
                pendingSeekMs = currentPos
            }

            // Some TV boxes advertise tunneling but fail on certain 4K HDR codecs: retry cleanly without tunneling.
            val isDecoderOrFrameError = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
            if (stream != null && isDecoderOrFrameError && bufferProfile.enableTunneling && !retriedWithoutTunneling) {
                retriedWithoutTunneling = true
                runCatching {
                    trackSelector.setParameters(
                        trackSelector.buildUponParameters().setTunnelingEnabled(false)
                    )
                }
                prepareAndPlayInternal(
                    stream = stream,
                    forceHls = retriedForcedHls
                )
                return
            }

            // If a TV box struggles with a 4K HDR/HEVC profile, automatically step down to 1080p and keep playing smoothly
            if (stream != null && isDecoderOrFrameError && !retried1080pFallback && _uiState.value.qualityPreset == VideoQualityPreset.AUTO_MAX) {
                retried1080pFallback = true
                setQualityPreset(VideoQualityPreset.FHD_1080P)
                prepareAndPlayInternal(
                    stream = stream,
                    forceHls = retriedForcedHls
                )
                return
            }

            // Auto-recover if an external subtitle URL failed and broke MergingMediaSource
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
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                    "Este dispositivo no pudo decodificar ese formato/perfil 4K. Prueba una fuente 4K HEVC/H.264 o 1080p."
                PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
                    "Esta fuente HTTP no pudo abrirse por seguridad. Prueba otra fuente HTTPS."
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
        if (isReleased) return
        val prevSnapshot = _uiState.value
        if (prevSnapshot.activeChannel != null && prevSnapshot.isVodContent) {
            val pos = safePositionMs().coerceAtLeast(prevSnapshot.currentPositionMs)
            val dur = safeDurationMs().coerceAtLeast(prevSnapshot.durationMs)
            onVodProgressUpdate?.invoke(prevSnapshot.copy(currentPositionMs = pos, durationMs = dur))
        }

        lastStream = stream
        retriedWithoutExternalSubs = false
        retriedForcedHls = false
        retriedLiveBehind = false
        retriedWithoutTunneling = false
        retried1080pFallback = false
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
                externalSubtitlesCount = stream.externalSubtitles.size,
                isFullscreen = if (isTvDevice) true else it.isFullscreen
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
        if (isReleased) return
        val sanitizedUrl = HttpHeaderSanitizer.normalizeStreamUrl(stream.streamUrl)
        if (!HttpHeaderSanitizer.isPlayableStreamUrl(sanitizedUrl)) {
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = "Este enlace no es una fuente de video HTTP/HLS directa. Selecciona otra fuente o configura TorrServer/Debrid."
                )
            }
            return
        }

        val uri = runCatching { Uri.parse(sanitizedUrl) }.getOrNull()
        val scheme = uri?.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (uri == null || ((scheme == "http" || scheme == "https") && uri.host.isNullOrBlank())) {
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = "La dirección del video no es válida. Prueba otra fuente disponible."
                )
            }
            return
        }

        try {
            val cleanHeaders = HttpHeaderSanitizer.sanitizeHeaders(stream.headers)
            var customUa: String? = null
            val requestProps = LinkedHashMap<String, String>()
            cleanHeaders.forEach { (k, v) ->
                if (k.equals("User-Agent", ignoreCase = true)) {
                    customUa = v
                } else {
                    requestProps[k] = v
                }
            }
            val resolvedUa = customUa
                ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

            val httpFactory = OkHttpDataSource.Factory(okHttpClient)
                .setUserAgent(resolvedUa)
            if (requestProps.isNotEmpty()) {
                httpFactory.setDefaultRequestProperties(requestProps)
            }
            val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

            val container = PlaybackProfileSelector.detectContainer(
                url = sanitizedUrl,
                path = uri.path,
                forceHls = forceHls
            )

            val subtitleConfigs = stream.externalSubtitles
                .take(6)
                .mapNotNull { buildSubtitleConfig(it) }

            val mediaItemBuilder = MediaItem.Builder()
                .setUri(uri)
                .setMediaId(stream.channel.id.toString())
                .setSubtitleConfigurations(subtitleConfigs)

            when (container) {
                StreamContainerHint.HLS -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                StreamContainerHint.DASH -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
                StreamContainerHint.PROGRESSIVE -> Unit
            }

            val mediaItem = mediaItemBuilder.build()
            val mediaSource = when {
                container == StreamContainerHint.HLS && subtitleConfigs.isEmpty() ->
                    HlsMediaSource.Factory(dataSourceFactory)
                        .setAllowChunklessPreparation(true)
                        .createMediaSource(mediaItem)
                container == StreamContainerHint.DASH && subtitleConfigs.isEmpty() ->
                    DashMediaSource.Factory(dataSourceFactory)
                        .createMediaSource(mediaItem)
                else -> {
                    val extractorsFactory = DefaultExtractorsFactory()
                        .setConstantBitrateSeekingEnabled(true)
                        .setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
                        .setTsExtractorFlags(
                            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                                DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
                        )
                    DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
                        .createMediaSource(mediaItem)
                }
            }

            exoPlayer.stop()
            exoPlayer.setPlaybackSpeed(_uiState.value.playbackSpeed)
            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = "No se pudo abrir esta fuente de video. Prueba con otra fuente disponible."
                )
            }
        }
    }

    private fun looksLikeVodFile(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains(".mp4") ||
            lower.contains(".mkv") ||
            lower.contains(".avi") ||
            lower.contains(".mov") ||
            lower.contains(".webm") ||
            lower.contains("/movie/") ||
            lower.contains("/series/")
    }

    fun selectAudioPreference(pref: AudioLanguagePreference) {
        if (isReleased) return
        _uiState.update { it.copy(preferredAudio = pref) }
        runCatching {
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
                    val lang = track.languageCode.lowercase(Locale.ROOT)
                    val label = track.label.lowercase(Locale.ROOT)
                    pref.codes.any { code -> lang.startsWith(code) } ||
                        (pref == AudioLanguagePreference.SPANISH && (label.contains("español") || label.contains("spanish") || label.contains("latino") || label.contains("castellano"))) ||
                        (pref == AudioLanguagePreference.ENGLISH && (label.contains("english") || label.contains("inglés") || label.contains("ingles")))
                }
                if (matching != null) {
                    selectSpecificAudioTrack(matching)
                }
            }
        }
    }

    fun selectSpecificAudioTrack(choice: TrackChoice) {
        if (isReleased) return
        runCatching {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(
                    TrackSelectionOverride(choice.mediaTrackGroup, choice.trackIndex)
                )
                .build()
        }
    }

    fun selectSpecificSubtitleTrack(choice: TrackChoice) {
        if (isReleased) return
        _uiState.update { it.copy(subtitlesEnabled = true) }
        runCatching {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(
                    TrackSelectionOverride(choice.mediaTrackGroup, choice.trackIndex)
                )
                .build()
        }
    }

    fun setSubtitleLanguage(langCode: String?) {
        if (isReleased) return
        if (langCode == null) {
            _uiState.update { it.copy(subtitlesEnabled = false) }
            runCatching {
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            return
        }

        _uiState.update { it.copy(subtitlesEnabled = true) }
        val codes = if (langCode == "es") arrayOf("es", "spa", "es-419", "lat") else arrayOf("en", "eng")
        runCatching {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setPreferredTextLanguages(*codes)
                .build()
        }

        val match = _uiState.value.subtitleTracks.firstOrNull { sub ->
            val l = sub.languageCode.lowercase(Locale.ROOT)
            val lbl = sub.label.lowercase(Locale.ROOT)
            codes.any { l.startsWith(it) } ||
                (langCode == "es" && (lbl.contains("español") || lbl.contains("spanish") || lbl.contains("latino"))) ||
                (langCode == "en" && (lbl.contains("english") || lbl.contains("inglés") || lbl.contains("ingles")))
        }
        if (match != null) {
            selectSpecificSubtitleTrack(match)
        }
    }

    fun setQualityPreset(preset: VideoQualityPreset) {
        if (isReleased) return
        _uiState.update { it.copy(qualityPreset = preset) }
        runCatching {
            trackSelector.setParameters(
                trackSelector.buildUponParameters()
                    .setMaxVideoSize(preset.maxWidth, preset.maxHeight)
                    .setMaxVideoBitrate(Int.MAX_VALUE)
                    .setForceHighestSupportedBitrate(preset.forceHighestBitrate)
            )
        }
    }

    fun cycleQualityPreset() {
        val entries = VideoQualityPreset.entries
        val currentIdx = entries.indexOf(_uiState.value.qualityPreset).coerceAtLeast(0)
        setQualityPreset(entries[(currentIdx + 1) % entries.size])
    }

    fun cyclePlaybackSpeed() {
        if (isReleased) return
        val speeds = listOf(1.0f, 1.25f, 1.5f, 0.75f)
        val current = _uiState.value.playbackSpeed
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
        val next = speeds[(idx + 1) % speeds.size]
        runCatching { exoPlayer.setPlaybackSpeed(next) }
        _uiState.update { it.copy(playbackSpeed = next) }
    }

    private fun refreshTrackLists(tracks: Tracks) {
        val audioList = mutableListOf<TrackChoice>()
        val subList = mutableListOf<TrackChoice>()
        var anySubSelected = false
        var selectedVideoBitrate = 0
        var selectedVideoCodec = ""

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
                C.TRACK_TYPE_VIDEO -> {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) {
                            val format = group.getTrackFormat(i)
                            val bps = when {
                                format.bitrate > 0 -> format.bitrate
                                format.averageBitrate > 0 -> format.averageBitrate
                                format.peakBitrate > 0 -> format.peakBitrate
                                else -> 0
                            }
                            if (bps > 0) selectedVideoBitrate = bps
                            PlaybackProfileSelector.formatCodecShortLabel(format.sampleMimeType)?.let {
                                selectedVideoCodec = it
                            }
                        }
                    }
                }
            }
        }

        val resolvedBitrate = if (selectedVideoBitrate > 0) {
            selectedVideoBitrate
        } else {
            runCatching { bandwidthMeter.bitrateEstimate.toInt().coerceAtLeast(0) }.getOrDefault(0)
        }

        _uiState.update {
            if (it.audioTracks == audioList &&
                it.subtitleTracks == subList &&
                it.subtitlesEnabled == anySubSelected &&
                it.videoBitrateBps == resolvedBitrate &&
                it.videoCodecLabel == selectedVideoCodec
            ) {
                it
            } else {
                it.copy(
                    audioTracks = audioList,
                    subtitleTracks = subList,
                    subtitlesEnabled = anySubSelected,
                    videoBitrateBps = resolvedBitrate,
                    videoCodecLabel = selectedVideoCodec
                )
            }
        }
    }

    private fun buildTrackLabel(format: Format, fallback: String): String {
        val lang = format.language?.trim().orEmpty()
        val langName = when (lang.lowercase(Locale.ROOT)) {
            "es", "spa", "es-419", "es-mx", "es-es", "lat" -> "Español"
            "en", "eng", "en-us", "en-gb" -> "Inglés"
            "pt", "por", "pt-br" -> "Portugués"
            "fr", "fra", "fre" -> "Francés"
            "" -> ""
            else -> runCatching {
                Locale.forLanguageTag(lang).getDisplayLanguage(Locale.forLanguageTag("es"))
                    .replaceFirstChar { c -> c.uppercaseChar() }
                    .ifBlank { lang.uppercase(Locale.ROOT) }
            }.getOrDefault(lang.uppercase(Locale.ROOT))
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

    private fun buildSubtitleConfig(sub: AddonSubtitleTrack): MediaItem.SubtitleConfiguration? {
        val normalized = HttpHeaderSanitizer.normalizeStreamUrl(sub.url)
        val lowerUrl = normalized.lowercase(Locale.ROOT)
        if (!lowerUrl.startsWith("http://") && !lowerUrl.startsWith("https://")) return null
        val uri = runCatching { Uri.parse(normalized) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank()) return null

        val mime = when {
            lowerUrl.contains(".vtt") -> MimeTypes.TEXT_VTT
            lowerUrl.contains(".ass") || lowerUrl.contains(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        return runCatching {
            MediaItem.SubtitleConfiguration.Builder(uri)
                .setMimeType(mime)
                .setLanguage(sub.lang.ifBlank { "es" })
                .setLabel(sub.label.ifBlank { "Subtítulo" })
                .setSelectionFlags(0)
                .build()
        }.getOrNull()
    }

    fun retryCurrentStream() {
        if (isReleased) return
        lastStream?.let {
            val currentPos = safePositionMs()
            if (_uiState.value.isVodContent && currentPos > 1_500L) {
                pendingSeekMs = currentPos
            }
            retriedWithoutExternalSubs = false
            retriedForcedHls = false
            retriedLiveBehind = false
            retriedWithoutTunneling = false
            retried1080pFallback = false
            if (bufferProfile.enableTunneling) {
                runCatching {
                    trackSelector.setParameters(
                        trackSelector.buildUponParameters().setTunnelingEnabled(true)
                    )
                }
            }
            _uiState.update { state -> state.copy(isBuffering = true, errorMessage = null) }
            prepareAndPlayInternal(it, forceHls = false)
        }
    }

    fun togglePlayPause() {
        if (isReleased) return
        runCatching {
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
    }

    fun seekTo(positionMs: Long) {
        if (isReleased) return
        val maxDur = safeDurationMs()
        val clamped = if (maxDur > 0L) {
            positionMs.coerceIn(0L, maxDur)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        runCatching {
            if (exoPlayer.isCurrentMediaItemSeekable || _uiState.value.isVodContent) {
                exoPlayer.seekTo(clamped)
                _uiState.update { it.copy(currentPositionMs = clamped) }
            }
        }
    }

    fun seekToLiveEdge() {
        if (isReleased) return
        runCatching {
            if (exoPlayer.isCurrentMediaItemLive) {
                exoPlayer.seekToDefaultPosition()
            }
        }
    }

    fun setVolume(volume: Float) {
        if (isReleased) return
        val clamped = volume.coerceIn(0f, 1f)
        runCatching { exoPlayer.volume = clamped }
        _uiState.update { it.copy(volume = clamped, isMuted = clamped == 0f) }
    }

    fun toggleMute() {
        if (isReleased) return
        val currentlyMuted = _uiState.value.isMuted
        if (currentlyMuted) {
            val restored = _uiState.value.volume.takeIf { it > 0.05f } ?: 0.8f
            runCatching { exoPlayer.volume = restored }
            _uiState.update { it.copy(isMuted = false, volume = restored) }
        } else {
            runCatching { exoPlayer.volume = 0f }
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
            val pos = safePositionMs().coerceAtLeast(snap.currentPositionMs)
            val dur = safeDurationMs().coerceAtLeast(snap.durationMs)
            onVodProgressUpdate?.invoke(snap.copy(currentPositionMs = pos, durationMs = dur))
        }
        pendingSeekMs = 0L
        if (isPlayerCreated && !isReleased) {
            runCatching {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            }
        }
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
        if (isReleased) return
        isReleased = true
        progressJob?.cancel()
        if (isPlayerCreated) {
            runCatching {
                exoPlayer.removeListener(playerListener)
                exoPlayer.release()
            }
        }
        runCatching { okHttpClient.connectionPool.evictAll() }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch(Dispatchers.Main) {
            while (isActive && !isReleased) {
                try {
                    val dur = safeDurationMs()
                    val pos = safePositionMs()
                    val live = if (_uiState.value.isVodContent && dur > 0L) {
                        false
                    } else {
                        runCatching { exoPlayer.isCurrentMediaItemLive || exoPlayer.duration == C.TIME_UNSET }
                            .getOrDefault(!_uiState.value.isVodContent)
                    }
                    _uiState.update {
                        if (it.currentPositionMs == pos && it.durationMs == dur && it.isLiveStream == live) {
                            it
                        } else {
                            it.copy(
                                currentPositionMs = pos,
                                durationMs = dur,
                                isLiveStream = live
                            )
                        }
                    }
                    val snap = _uiState.value
                    val now = System.currentTimeMillis()
                    if (snap.activeChannel != null && snap.isVodContent && now - lastProgressCallbackMs >= 5_000L) {
                        lastProgressCallbackMs = now
                        onVodProgressUpdate?.invoke(snap)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    // Ignore transient player reads while buffering/switching streams
                }
                delay(1000L)
            }
        }
    }

    private fun readInitialVolume(): Float {
        val manager = audioManager ?: return 1f
        return runCatching {
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            (current.toFloat() / max.toFloat()).coerceIn(0.2f, 1f)
        }.getOrDefault(1f)
    }
}
