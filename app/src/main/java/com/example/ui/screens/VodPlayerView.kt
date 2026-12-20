package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.AddonEpisode
import com.example.model.Channel
import com.example.model.StreamCategory
import com.example.model.VodSourceOption
import com.example.player.AudioLanguagePreference
import com.example.player.PlaybackProfileSelector
import com.example.player.PlayerUiState
import com.example.player.VortexPlayerController
import com.example.ui.components.tvFocusOutline
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.HighlightNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PrimeCyan
import java.util.Locale

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VodPlayerView(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    activeChannel: Channel,
    isWideLayout: Boolean,
    controlsVisible: Boolean,
    onToggleControls: () -> Unit,
    onUserInteraction: () -> Unit = {},
    onBack: () -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onOpenTracks: () -> Unit,
    onSwitchSource: (VodSourceOption) -> Unit,
    onSelectEpisode: (AddonEpisode) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSourcesSheet by remember { mutableStateOf(false) }

    val currentEpisodeIdx = remember(playerState.episodes, playerState.activeEpisodeId) {
        playerState.episodes.indexOfFirst { it.id == playerState.activeEpisodeId }
    }
    val prevEpisode = playerState.episodes.getOrNull(currentEpisodeIdx - 1)
    val nextEpisode = if (currentEpisodeIdx >= 0) playerState.episodes.getOrNull(currentEpisodeIdx + 1) else null

    if (playerState.isFullscreen) {
        CinemaVideoStage(
            playerController = playerController,
            playerState = playerState,
            activeChannel = activeChannel,
            controlsVisible = controlsVisible,
            prevEpisode = prevEpisode,
            nextEpisode = nextEpisode,
            onToggleControls = onToggleControls,
            onUserInteraction = onUserInteraction,
            onBack = { playerController.setFullscreen(false) },
            onOpenTracks = onOpenTracks,
            onOpenSources = { showSourcesSheet = true },
            onSelectEpisode = onSelectEpisode,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        )
    } else if (isWideLayout) {
        Row(modifier = modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CinemaVideoStage(
                    playerController = playerController,
                    playerState = playerState,
                    activeChannel = activeChannel,
                    controlsVisible = controlsVisible,
                    prevEpisode = prevEpisode,
                    nextEpisode = nextEpisode,
                    onToggleControls = onToggleControls,
                    onUserInteraction = onUserInteraction,
                    onBack = onBack,
                    onOpenTracks = onOpenTracks,
                    onOpenSources = { showSourcesSheet = true },
                    onSelectEpisode = onSelectEpisode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(20.dp))
                )
                CinemaMetadataCard(
                    activeChannel = activeChannel,
                    playerState = playerState,
                    onToggleFavorite = { onToggleFavorite(activeChannel) },
                    onOpenTracks = onOpenTracks
                )
            }

            VodCinemaSidePanel(
                playerController = playerController,
                playerState = playerState,
                onOpenTracks = onOpenTracks,
                onSwitchSource = onSwitchSource,
                onSelectEpisode = onSelectEpisode,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MidnightNavy)
            )
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            CinemaVideoStage(
                playerController = playerController,
                playerState = playerState,
                activeChannel = activeChannel,
                controlsVisible = controlsVisible,
                prevEpisode = prevEpisode,
                nextEpisode = nextEpisode,
                onToggleControls = onToggleControls,
                onUserInteraction = onUserInteraction,
                onBack = onBack,
                onOpenTracks = onOpenTracks,
                onOpenSources = { showSourcesSheet = true },
                onSelectEpisode = onSelectEpisode,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    CinemaMetadataCard(
                        activeChannel = activeChannel,
                        playerState = playerState,
                        onToggleFavorite = { onToggleFavorite(activeChannel) },
                        onOpenTracks = onOpenTracks
                    )
                }

                // Quick 1-tap Audio (Español / Inglés) & Subtitles Bar
                item {
                    CinemaAudioSubtitleBar(
                        playerController = playerController,
                        playerState = playerState,
                        onOpenFullSheet = onOpenTracks
                    )
                }

                // Sources Switcher (M3U + Stremio/Nuvio Addons)
                if (playerState.vodSources.isNotEmpty()) {
                    item {
                        Text(
                            text = "Fuentes disponibles (${playerState.vodSources.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricBlue
                        )
                    }
                    itemsIndexed(
                        items = playerState.vodSources,
                        key = { idx, source -> "src_${idx}_${source.id}" }
                    ) { _, source ->
                        val isActiveSource = source.streamUrl == playerState.activeStreamUrl
                        VodSourceSwitchCard(
                            source = source,
                            isActive = isActiveSource,
                            onClick = { onSwitchSource(source) }
                        )
                    }
                }

                // Series Episodes list (replaces Live TV's "Canales rápidos")
                if (playerState.episodes.isNotEmpty()) {
                    item {
                        Text(
                            text = "Episodios (${playerState.episodes.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                    }
                    itemsIndexed(
                        items = playerState.episodes,
                        key = { idx, ep -> "ep_${idx}_${ep.id}" }
                    ) { _, ep ->
                        val isCurrent = ep.id == playerState.activeEpisodeId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectEpisode(ep) },
                            color = if (isCurrent) HighlightNavy else ElevatedNavy,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isCurrent) ElectricBlue else NavyOutline)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "T${ep.season}:E${ep.episode}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricBlue
                                )
                                Text(
                                    text = ep.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Reproducir episodio",
                                    tint = if (isCurrent) ElectricBlue else Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSourcesSheet) {
        VodSourcesBottomSheet(
            sources = playerState.vodSources,
            activeStreamUrl = playerState.activeStreamUrl,
            onSelectSource = {
                showSourcesSheet = false
                onSwitchSource(it)
            },
            onDismiss = { showSourcesSheet = false }
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CinemaVideoStage(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    activeChannel: Channel,
    controlsVisible: Boolean,
    prevEpisode: AddonEpisode?,
    nextEpisode: AddonEpisode?,
    onToggleControls: () -> Unit,
    onUserInteraction: () -> Unit = {},
    onBack: () -> Unit,
    onOpenTracks: () -> Unit,
    onOpenSources: () -> Unit,
    onSelectEpisode: (AddonEpisode) -> Unit,
    modifier: Modifier = Modifier
) {
    val fullscreenFocusRequester = remember { FocusRequester() }
    LaunchedEffect(controlsVisible, playerState.isFullscreen) {
        if (controlsVisible && playerController.isTvDevice && !playerState.isFullscreen) {
            runCatching { fullscreenFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                onUserInteraction()
                when (event.key) {
                    Key.MediaPlayPause -> {
                        playerController.togglePlayPause()
                        true
                    }
                    Key.MediaPlay -> {
                        if (!playerState.isPlaying) playerController.togglePlayPause()
                        true
                    }
                    Key.MediaPause -> {
                        if (playerState.isPlaying) playerController.togglePlayPause()
                        true
                    }
                    Key.MediaRewind -> {
                        playerController.seekTo(playerState.currentPositionMs - 10_000L)
                        true
                    }
                    Key.MediaFastForward -> {
                        playerController.seekTo(playerState.currentPositionMs + 10_000L)
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.DirectionUp, Key.DirectionDown -> {
                        if (!controlsVisible) {
                            onToggleControls()
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!controlsVisible && playerState.durationMs > 0L) {
                            playerController.seekTo(playerState.currentPositionMs - 10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionRight -> {
                        if (!controlsVisible && playerState.durationMs > 0L) {
                            playerController.seekTo(playerState.currentPositionMs + 10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleControls
            )
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setKeepContentOnPlayerReset(true)
                    player = playerController.exoPlayer
                    resizeMode = playerState.resizeMode
                }
            },
            update = { playerView ->
                runCatching {
                    if (playerView.player !== playerController.exoPlayer) {
                        playerView.player = playerController.exoPlayer
                    }
                    playerView.resizeMode = playerState.resizeMode
                }
            },
            onRelease = { playerView ->
                runCatching { playerView.player = null }
            },
            modifier = Modifier.fillMaxSize()
        )

        val showOverlay = controlsVisible || playerState.isBuffering || playerState.errorMessage != null || !playerState.isPlaying
        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                ObsidianBlack.copy(alpha = 0.85f),
                                Color.Transparent,
                                ObsidianBlack.copy(alpha = 0.92f)
                            )
                        )
                    )
            ) {
                // Cinema Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("vod_player_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeChannel.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = ElectricBlue.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = if (activeChannel.category == StreamCategory.SERIES) "SERIE" else "PELÍCULA",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            PlaybackProfileSelector.formatVideoResolutionLabel(
                                playerState.videoWidth,
                                playerState.videoHeight
                            )?.let { resLabel ->
                                val is4k = PlaybackProfileSelector.is4kVideo(
                                    playerState.videoWidth,
                                    playerState.videoHeight
                                )
                                val extras = buildString {
                                    append(resLabel)
                                    if (playerState.videoCodecLabel.isNotBlank()) {
                                        append(" • ")
                                        append(playerState.videoCodecLabel)
                                    }
                                    PlaybackProfileSelector.formatBitrateMbps(playerState.videoBitrateBps)?.let { bps ->
                                        append(" • ")
                                        append(bps)
                                    }
                                }
                                Surface(
                                    color = if (is4k) PrimeCyan else PrimeCyan.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = extras,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (is4k) ObsidianBlack else PrimeCyan,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    onUserInteraction()
                                    playerController.cycleQualityPreset()
                                },
                                color = ElevatedNavy.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, PrimeCyan.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .tvFocusOutline(RoundedCornerShape(6.dp))
                                    .testTag("vod_player_quality_preset_button")
                            ) {
                                Text(
                                    text = playerState.qualityPreset.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                            val sub = playerState.seasonEpisodeLabel.ifBlank { playerState.sourceLabel }
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (playerState.vodSources.size > 1) {
                        IconButton(
                            onClick = onOpenSources,
                            modifier = Modifier.testTag("vod_player_sources_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SwapHoriz,
                                contentDescription = "Cambiar fuente",
                                tint = ElectricBlue
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenTracks,
                        modifier = Modifier.testTag("vod_player_audio_subtitles_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ClosedCaption,
                            contentDescription = "Audio y Subtítulos",
                            tint = if (playerState.subtitlesEnabled) ElectricBlue else Color.White
                        )
                    }
                }

                // Cinema Center Transport Controls
                Box(modifier = Modifier.align(Alignment.Center)) {
                    when {
                        playerState.errorMessage != null -> {
                            Surface(
                                color = MidnightNavy.copy(alpha = 0.94f),
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.7f)),
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = CrimsonRed,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = playerState.errorMessage,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { playerController.retryCurrentStream() },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ElectricBlue,
                                                contentColor = ObsidianBlack
                                            )
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Reintentar", fontWeight = FontWeight.Bold)
                                        }
                                        if (playerState.vodSources.size > 1) {
                                            Button(
                                                onClick = onOpenSources,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = ElevatedNavy,
                                                    contentColor = ElectricBlue
                                                )
                                            ) {
                                                Text("Otra fuente")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        playerState.isBuffering -> {
                            CircularProgressIndicator(
                                color = ElectricBlue,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(48.dp)
                            )
                        }

                        else -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (prevEpisode != null) {
                                    IconButton(onClick = { onSelectEpisode(prevEpisode) }) {
                                        Icon(
                                            imageVector = Icons.Filled.SkipPrevious,
                                            contentDescription = "Episodio anterior",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { playerController.seekTo(playerState.currentPositionMs - 10_000L) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay10,
                                        contentDescription = "Retroceder 10 segundos",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                Surface(
                                    onClick = { playerController.togglePlayPause() },
                                    shape = CircleShape,
                                    color = ElectricBlue,
                                    modifier = Modifier
                                        .size(60.dp)
                                        .tvFocusOutline(CircleShape)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = stringResource(R.string.cd_play_pause),
                                            tint = ObsidianBlack,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { playerController.seekTo(playerState.currentPositionMs + 10_000L) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Forward10,
                                        contentDescription = "Adelantar 10 segundos",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                if (nextEpisode != null) {
                                    IconButton(onClick = { onSelectEpisode(nextEpisode) }) {
                                        Icon(
                                            imageVector = Icons.Filled.SkipNext,
                                            contentDescription = "Siguiente episodio",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Cinema Bottom Timeline + Speed + Volume + Fullscreen
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (playerState.durationMs > 0L) {
                        val safeDuration = playerState.durationMs.coerceAtLeast(1L)
                        var scrubbingPositionMs by remember(playerState.activeStreamUrl) {
                            mutableStateOf<Long?>(null)
                        }
                        val displayPositionMs = (scrubbingPositionMs ?: playerState.currentPositionMs)
                            .coerceIn(0L, safeDuration)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = formatVodTime(displayPositionMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                            Slider(
                                value = displayPositionMs.toFloat().coerceIn(0f, safeDuration.toFloat()),
                                onValueChange = { scrubbingPositionMs = it.toLong().coerceIn(0L, safeDuration) },
                                onValueChangeFinished = {
                                    val target = scrubbingPositionMs
                                    scrubbingPositionMs = null
                                    if (target != null) {
                                        playerController.seekTo(target)
                                    }
                                },
                                valueRange = 0f..safeDuration.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = ElectricBlue,
                                    activeTrackColor = ElectricBlue,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp)
                            )
                            Text(
                                text = formatVodTime(safeDuration),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(onClick = { playerController.toggleMute() }) {
                                Icon(
                                    imageVector = if (playerState.isMuted || playerState.volume == 0f) {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    },
                                    contentDescription = stringResource(R.string.cd_volume),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Slider(
                                value = if (playerState.isMuted) 0f else playerState.volume,
                                onValueChange = { playerController.setVolume(it) },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ElectricBlue,
                                    activeTrackColor = ElectricBlue,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier.width(86.dp)
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                onClick = { playerController.cyclePlaybackSpeed() },
                                color = ElevatedNavy.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, NavyOutline)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.Speed, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "${playerState.playbackSpeed}x",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                            val resizeLabel = PlaybackProfileSelector.formatResizeModeLabel(playerState.resizeMode)
                            Surface(
                                onClick = {
                                    onUserInteraction()
                                    playerController.cycleResizeMode()
                                },
                                color = ElevatedNavy.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, NavyOutline),
                                modifier = Modifier
                                    .padding(horizontal = 6.dp)
                                    .tvFocusOutline(RoundedCornerShape(8.dp))
                                    .testTag("vod_player_resize_mode_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AspectRatio,
                                        contentDescription = "Relación de aspecto",
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = resizeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    onUserInteraction()
                                    playerController.setFullscreen(!playerState.isFullscreen)
                                },
                                color = if (playerState.isFullscreen) ElevatedNavy.copy(alpha = 0.9f) else ElectricBlue,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = if (playerState.isFullscreen) 0.6f else 1f)),
                                modifier = Modifier
                                    .focusRequester(fullscreenFocusRequester)
                                    .tvFocusOutline(RoundedCornerShape(8.dp))
                                    .testTag("vod_player_fullscreen_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (playerState.isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                        contentDescription = stringResource(R.string.cd_fullscreen),
                                        tint = if (playerState.isFullscreen) ElectricBlue else ObsidianBlack,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (playerState.isFullscreen) "Salir" else "Pantalla completa",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (playerState.isFullscreen) Color.White else ObsidianBlack,
                                        fontWeight = FontWeight.Bold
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
private fun CinemaMetadataCard(
    activeChannel: Channel,
    playerState: PlayerUiState,
    onToggleFavorite: () -> Unit,
    onOpenTracks: () -> Unit
) {
    Surface(
        color = ElevatedNavy,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, NavyOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MidnightNavy,
                    modifier = Modifier
                        .width(54.dp)
                        .aspectRatio(2f / 3f)
                ) {
                    if (activeChannel.logoUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(activeChannel.logoUrl)
                                .size(220)
                                .build(),
                            contentDescription = activeChannel.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeChannel.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaLine = listOfNotNull(
                        playerState.seasonEpisodeLabel.takeIf { it.isNotBlank() },
                        playerState.sourceLabel.takeIf { it.isNotBlank() },
                        PlaybackProfileSelector.formatVideoResolutionLabel(
                            playerState.videoWidth,
                            playerState.videoHeight
                        )
                    ).joinToString(" • ")
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (activeChannel.id > 0L) {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (activeChannel.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (activeChannel.isFavorite) CrimsonRed else Color.White
                        )
                    }
                }
            }

            if (playerState.mediaOverview.isNotBlank()) {
                Text(
                    text = playerState.mediaOverview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onOpenTracks,
                    color = MidnightNavy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Language, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                        Text("Audio: ${playerState.preferredAudio.label}", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
                Surface(
                    onClick = onOpenTracks,
                    color = MidnightNavy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (playerState.subtitlesEnabled) ElectricBlue else NavyOutline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.ClosedCaption, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (playerState.subtitlesEnabled) "Subtítulos: Activos" else "Subtítulos: Off",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CinemaAudioSubtitleBar(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    onOpenFullSheet: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Audio y Subtítulos rápidos",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(AudioLanguagePreference.entries) { pref ->
                FilterChip(
                    selected = playerState.preferredAudio == pref,
                    onClick = { playerController.selectAudioPreference(pref) },
                    label = { Text("Audio: ${pref.label}") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricBlue,
                        selectedLabelColor = ObsidianBlack,
                        containerColor = ElevatedNavy,
                        labelColor = Color.White
                    )
                )
            }
            item {
                FilterChip(
                    selected = playerState.subtitlesEnabled,
                    onClick = {
                        if (playerState.subtitlesEnabled) {
                            playerController.setSubtitleLanguage(null)
                        } else {
                            playerController.setSubtitleLanguage("es")
                        }
                    },
                    label = { Text(if (playerState.subtitlesEnabled) "Subs: Español" else "Subs: Off") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricBlue,
                        selectedLabelColor = ObsidianBlack,
                        containerColor = ElevatedNavy,
                        labelColor = Color.White
                    )
                )
            }
            item {
                FilterChip(
                    selected = false,
                    onClick = onOpenFullSheet,
                    label = { Text("Más pistas...") },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MidnightNavy,
                        labelColor = ElectricBlue
                    )
                )
            }
        }
    }
}

@Composable
private fun VodCinemaSidePanel(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    onOpenTracks: () -> Unit,
    onSwitchSource: (VodSourceOption) -> Unit,
    onSelectEpisode: (AddonEpisode) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            CinemaAudioSubtitleBar(
                playerController = playerController,
                playerState = playerState,
                onOpenFullSheet = onOpenTracks
            )
        }
        if (playerState.vodSources.isNotEmpty()) {
            item {
                Text(
                    text = "Fuentes Stremio / Nuvio & M3U",
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricBlue
                )
            }
            itemsIndexed(
                items = playerState.vodSources,
                key = { idx, source -> "side_src_${idx}_${source.id}" }
            ) { _, source ->
                VodSourceSwitchCard(
                    source = source,
                    isActive = source.streamUrl == playerState.activeStreamUrl,
                    onClick = { onSwitchSource(source) }
                )
            }
        }
        if (playerState.episodes.isNotEmpty()) {
            item {
                Text(
                    text = "Episodios (${playerState.episodes.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
            itemsIndexed(
                items = playerState.episodes,
                key = { idx, ep -> "side_ep_${idx}_${ep.id}" }
            ) { _, ep ->
                val isCurrent = ep.id == playerState.activeEpisodeId
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectEpisode(ep) },
                    color = if (isCurrent) HighlightNavy else ElevatedNavy,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (isCurrent) ElectricBlue else NavyOutline)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("T${ep.season}:E${ep.episode}", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                        Text(
                            text = ep.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VodSourceSwitchCard(
    source: VodSourceOption,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = if (isActive) HighlightNavy else ElevatedNavy,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isActive) ElectricBlue else NavyOutline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.sourceBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (source.isFromM3u) CrimsonRed else ElectricBlue
                )
                Text(
                    text = source.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (source.details.isNotBlank()) {
                    Text(
                        text = source.details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (isActive) {
                Icon(Icons.Filled.Check, contentDescription = "Fuente activa", tint = ElectricBlue)
            } else {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Usar fuente", tint = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VodSourcesBottomSheet(
    sources: List<VodSourceOption>,
    activeStreamUrl: String,
    onSelectSource: (VodSourceOption) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MidnightNavy
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Cambiar fuente (M3U / Stremio / Nuvio)",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White
            )
            HorizontalDivider(color = NavyOutline)
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(320.dp)
            ) {
                itemsIndexed(
                    items = sources,
                    key = { idx, source -> "sheet_src_${idx}_${source.id}" }
                ) { _, source ->
                    VodSourceSwitchCard(
                        source = source,
                        isActive = source.streamUrl == activeStreamUrl,
                        onClick = { onSelectSource(source) }
                    )
                }
            }
        }
    }
}

private fun formatVodTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
