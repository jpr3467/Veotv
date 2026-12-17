package com.example.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.data.repository.PlayableStream
import com.example.model.Channel
import com.example.model.EpgProgram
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
import java.util.concurrent.TimeUnit

data class PlayerUiState(
    val activeChannel: Channel? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isLiveStream: Boolean = true,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val isMuted: Boolean = false,
    val resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val errorMessage: String? = null,
    val isFullscreen: Boolean = false,
    val upcomingPrograms: List<EpgProgram> = emptyList()
)

@OptIn(UnstableApi::class)
class VortexPlayerController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _uiState = MutableStateFlow(PlayerUiState(volume = readInitialVolume()))
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var lastStream: PlayableStream? = null
    private var progressJob: Job? = null

    val exoPlayer: ExoPlayer by lazy {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(4_000, 30_000, 1_500, 2_500)
            .build()

        ExoPlayer.Builder(context)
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
                // Never auto-play unselected links; playback starts only when user selects a channel
                playWhenReady = false
                addListener(playerListener)
            }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            _uiState.update { state ->
                state.copy(
                    isBuffering = buffering,
                    isLiveStream = exoPlayer.isCurrentMediaItemLive || exoPlayer.duration == C.TIME_UNSET,
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startProgressTicker()
            } else {
                progressJob?.cancel()
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _uiState.update {
                it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val friendlyMessage = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "No se pudo conectar con la transmisión. Verifica tu conexión a internet."
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                    "El canal no está disponible o el enlace devolvió un error del servidor."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                    "El formato del flujo M3U8/HLS no es compatible o está dañado."
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED ->
                    "Error al decodificar el video en este dispositivo."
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

    fun playStream(stream: PlayableStream, epgPrograms: List<EpgProgram> = emptyList()) {
        lastStream = stream
        _uiState.update {
            it.copy(
                activeChannel = stream.channel,
                isBuffering = true,
                errorMessage = null,
                currentPositionMs = 0L,
                durationMs = 0L,
                upcomingPrograms = epgPrograms
            )
        }

        val httpFactory = OkHttpDataSource.Factory(okHttpClient).apply {
            val props = LinkedHashMap<String, String>()
            props["User-Agent"] = stream.headers["User-Agent"] ?: "VortexTV/1.0 (Android)"
            stream.headers.forEach { (k, v) -> props[k] = v }
            setDefaultRequestProperties(props)
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        val uri = Uri.parse(stream.streamUrl)
        val isHls = stream.streamUrl.contains(".m3u8", ignoreCase = true) ||
            stream.streamUrl.contains("m3u8", ignoreCase = true)

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(uri)
            .setMediaId(stream.channel.id.toString())

        if (isHls) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        val mediaItem = mediaItemBuilder.build()
        val mediaSource = if (isHls) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
        } else {
            DefaultMediaSourceFactory(dataSourceFactory).createMediaSource(mediaItem)
        }

        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun retryCurrentStream() {
        lastStream?.let { playStream(it, _uiState.value.upcomingPrograms) }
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
        if (!exoPlayer.isCurrentMediaItemLive && exoPlayer.isCurrentMediaItemSeekable) {
            exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
            _uiState.update { it.copy(currentPositionMs = positionMs) }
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

    fun updateUpcomingPrograms(programs: List<EpgProgram>) {
        _uiState.update { it.copy(upcomingPrograms = programs) }
    }

    fun stopPlayback() {
        progressJob?.cancel()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _uiState.update {
            it.copy(
                activeChannel = null,
                isPlaying = false,
                isBuffering = false,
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
                _uiState.update {
                    it.copy(
                        currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        isLiveStream = exoPlayer.isCurrentMediaItemLive || exoPlayer.duration == C.TIME_UNSET
                    )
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
