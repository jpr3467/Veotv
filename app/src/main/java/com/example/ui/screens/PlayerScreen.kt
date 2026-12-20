package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.model.AddonEpisode
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.model.VodSourceOption
import com.example.player.AudioLanguagePreference
import com.example.player.PlaybackProfileSelector
import com.example.ui.components.tvFocusOutline
import com.example.player.PlayerUiState
import com.example.player.VideoQualityPreset
import com.example.player.VortexPlayerController
import com.example.ui.components.ChannelListRowCard
import com.example.ui.components.ChannelLogoBox
import com.example.ui.components.LivePillBadge
import com.example.ui.components.formatProgramTimeRange
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PrimeCyan
import kotlinx.coroutines.delay
import java.util.Locale

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    quickSwitcherChannels: List<ChannelWithEpg>,
    isWideLayout: Boolean,
    onBack: () -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onShowChannelInfo: (ChannelWithEpg) -> Unit,
    onSwitchVodSource: (VodSourceOption) -> Unit = {},
    onSelectVodEpisode: (AddonEpisode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeChannel = playerState.activeChannel
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showTracksSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val view = LocalView.current
    val isTv = playerController.isTvDevice

    val bumpInteraction: () -> Unit = remember { { interactionTick++ } }

    LaunchedEffect(controlsVisible, playerState.isPlaying, showTracksSheet, interactionTick) {
        if (controlsVisible && playerState.isPlaying && playerState.errorMessage == null && !showTracksSheet) {
            delay(if (isTv) 7_000L else 4_000L)
            controlsVisible = false
        }
    }

    DisposableEffect(playerState.isFullscreen, isTv) {
        val activity = context.findActivity()
        if (activity != null) {
            runCatching {
                val window = activity.window
                val controller = WindowCompat.getInsetsController(window, view)
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (playerState.isFullscreen) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                    if (!isTv) {
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                    if (!isTv) {
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }
            }
        }
        onDispose {
            val act = context.findActivity()
            if (act != null) {
                runCatching {
                    WindowCompat.getInsetsController(act.window, view).show(WindowInsetsCompat.Type.systemBars())
                    if (!isTv) {
                        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }
            }
        }
    }

    BackHandler {
        if (playerState.isFullscreen) {
            playerController.setFullscreen(false)
        } else {
            onBack()
        }
    }

    if (activeChannel == null) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Selecciona un canal o película para reproducir",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Button(onClick = onBack) {
                    Text("Volver al catálogo")
                }
            }
        }
        return
    }

    if (playerState.isVodContent) {
        VodPlayerView(
            playerController = playerController,
            playerState = playerState,
            activeChannel = activeChannel,
            isWideLayout = isWideLayout,
            controlsVisible = controlsVisible,
            onToggleControls = {
                bumpInteraction()
                controlsVisible = !controlsVisible
            },
            onUserInteraction = bumpInteraction,
            onBack = onBack,
            onToggleFavorite = onToggleFavorite,
            onOpenTracks = { showTracksSheet = true },
            onSwitchSource = onSwitchVodSource,
            onSelectEpisode = onSelectVodEpisode,
            modifier = modifier
        )
        if (showTracksSheet) {
            AudioAndSubtitleSheet(
                playerController = playerController,
                playerState = playerState,
                onDismiss = { showTracksSheet = false }
            )
        }
        return
    }

    val activeEnriched = quickSwitcherChannels.firstOrNull { it.channel.id == activeChannel.id }
        ?: ChannelWithEpg(
            channel = activeChannel,
            currentProgram = playerState.upcomingPrograms.firstOrNull(),
            nextProgram = playerState.upcomingPrograms.getOrNull(1)
        )

    if (playerState.isFullscreen) {
        VideoStage(
            playerController = playerController,
            playerState = playerState,
            activeChannel = activeChannel,
            controlsVisible = controlsVisible,
            onToggleControls = {
                bumpInteraction()
                controlsVisible = !controlsVisible
            },
            onUserInteraction = bumpInteraction,
            onBack = { playerController.setFullscreen(false) },
            onToggleFavorite = { onToggleFavorite(activeEnriched.channel) },
            onShowInfo = { onShowChannelInfo(activeEnriched) },
            onOpenTracks = { showTracksSheet = true },
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        )
    } else if (isWideLayout) {
        Row(modifier = modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1.45f)
                    .fillMaxHeight()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                VideoStage(
                    playerController = playerController,
                    playerState = playerState,
                    activeChannel = activeChannel,
                    controlsVisible = controlsVisible,
                    onToggleControls = {
                        bumpInteraction()
                        controlsVisible = !controlsVisible
                    },
                    onUserInteraction = bumpInteraction,
                    onBack = onBack,
                    onToggleFavorite = { onToggleFavorite(activeEnriched.channel) },
                    onShowInfo = { onShowChannelInfo(activeEnriched) },
                    onOpenTracks = { showTracksSheet = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(20.dp))
                )
                ChannelMetadataPanel(
                    enriched = activeEnriched,
                    playerState = playerState,
                    onOpenTracks = { showTracksSheet = true },
                    onToggleFavorite = { onToggleFavorite(activeEnriched.channel) },
                    onShowInfo = { onShowChannelInfo(activeEnriched) }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MidnightNavy)
                    .padding(top = 12.dp)
            ) {
                Text(
                    text = "Acceso rápido (${quickSwitcherChannels.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = quickSwitcherChannels,
                        key = { idx, item -> "wide_ch_${idx}_${item.channel.id}" }
                    ) { _, item ->
                        ChannelListRowCard(
                            item = item,
                            isActive = item.channel.id == activeChannel.id,
                            onPlay = { onPlayChannel(item.channel) },
                            onToggleFavorite = { onToggleFavorite(item.channel) },
                            onShowInfo = { onShowChannelInfo(item) }
                        )
                    }
                }
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            VideoStage(
                playerController = playerController,
                playerState = playerState,
                activeChannel = activeChannel,
                controlsVisible = controlsVisible,
                onToggleControls = {
                    bumpInteraction()
                    controlsVisible = !controlsVisible
                },
                onUserInteraction = bumpInteraction,
                onBack = onBack,
                onToggleFavorite = { onToggleFavorite(activeEnriched.channel) },
                onShowInfo = { onShowChannelInfo(activeEnriched) },
                onOpenTracks = { showTracksSheet = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    ChannelMetadataPanel(
                        enriched = activeEnriched,
                        playerState = playerState,
                        onOpenTracks = { showTracksSheet = true },
                        onToggleFavorite = { onToggleFavorite(activeEnriched.channel) },
                        onShowInfo = { onShowChannelInfo(activeEnriched) }
                    )
                }

                if (playerState.upcomingPrograms.isNotEmpty()) {
                    item {
                        Text(
                            text = "Programación EPG",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    itemsIndexed(
                        items = playerState.upcomingPrograms.take(4),
                        key = { idx, prog -> "epg_${idx}_${prog.id}" }
                    ) { _, prog ->
                        Surface(
                            color = ElevatedNavy,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NavyOutline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = formatProgramTimeRange(prog),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue
                                )
                                Text(
                                    text = prog.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (prog.description.isNotBlank()) {
                                    Text(
                                        text = prog.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (quickSwitcherChannels.isNotEmpty()) {
                    item {
                        Text(
                            text = "Canales rápidos",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    itemsIndexed(
                        items = quickSwitcherChannels,
                        key = { idx, item -> "ch_${idx}_${item.channel.id}" }
                    ) { _, item ->
                        ChannelListRowCard(
                            item = item,
                            isActive = item.channel.id == activeChannel.id,
                            onPlay = { onPlayChannel(item.channel) },
                            onToggleFavorite = { onToggleFavorite(item.channel) },
                            onShowInfo = { onShowChannelInfo(item) }
                        )
                    }
                }
            }
        }
    }

    if (showTracksSheet) {
        AudioAndSubtitleSheet(
            playerController = playerController,
            playerState = playerState,
            onDismiss = { showTracksSheet = false }
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoStage(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    activeChannel: Channel,
    controlsVisible: Boolean,
    onToggleControls: () -> Unit,
    onUserInteraction: () -> Unit = {},
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowInfo: () -> Unit,
    onOpenTracks: () -> Unit,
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
                        if (!playerState.isLiveStream) {
                            playerController.seekTo(playerState.currentPositionMs - 10_000L)
                            true
                        } else false
                    }
                    Key.MediaFastForward -> {
                        if (!playerState.isLiveStream) {
                            playerController.seekTo(playerState.currentPositionMs + 10_000L)
                            true
                        } else false
                    }
                    Key.DirectionCenter, Key.Enter, Key.DirectionUp, Key.DirectionDown -> {
                        if (!controlsVisible) {
                            onToggleControls()
                            true
                        } else false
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
                            colors = listOf(
                                ObsidianBlack.copy(alpha = 0.80f),
                                Color.Transparent,
                                ObsidianBlack.copy(alpha = 0.90f)
                            )
                        )
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("player_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    ChannelLogoBox(
                        logoUrl = activeChannel.logoUrl,
                        channelName = activeChannel.name,
                        size = 34.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeChannel.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (playerState.isLiveStream) {
                                LivePillBadge()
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
                                    .testTag("player_quality_preset_button")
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
                        }
                    }

                    IconButton(
                        onClick = onOpenTracks,
                        modifier = Modifier.testTag("player_audio_subtitles_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ClosedCaption,
                            contentDescription = "Audio y Subtítulos",
                            tint = if (playerState.subtitlesEnabled) ElectricBlue else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onShowInfo) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Información del canal",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (activeChannel.id > 0L) {
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (activeChannel.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = stringResource(R.string.cd_favorite),
                                tint = if (activeChannel.isFavorite) CrimsonRed else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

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
                                    Button(
                                        onClick = { playerController.retryCurrentStream() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ElectricBlue,
                                            contentColor = ObsidianBlack
                                        ),
                                        modifier = Modifier.testTag("player_retry_button")
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.action_retry), fontWeight = FontWeight.Bold)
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
                                horizontalArrangement = Arrangement.spacedBy(20.dp)
                            ) {
                                if (!playerState.isLiveStream && playerState.durationMs > 0) {
                                    IconButton(
                                        onClick = { playerController.seekTo(playerState.currentPositionMs - 10_000L) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Replay10,
                                            contentDescription = "Retroceder 10 segundos",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { playerController.togglePlayPause() },
                                    shape = CircleShape,
                                    color = ElectricBlue.copy(alpha = 0.9f),
                                    modifier = Modifier
                                        .size(58.dp)
                                        .testTag("player_play_pause_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = stringResource(R.string.cd_play_pause),
                                            tint = ObsidianBlack,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }

                                if (!playerState.isLiveStream && playerState.durationMs > 0) {
                                    IconButton(
                                        onClick = { playerController.seekTo(playerState.currentPositionMs + 10_000L) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Forward10,
                                            contentDescription = "Adelantar 10 segundos",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (!playerState.isLiveStream && playerState.durationMs > 0) {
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
                                text = formatDurationMs(displayPositionMs),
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
                                text = formatDurationMs(safeDuration),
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
                            IconButton(
                                onClick = { playerController.toggleMute() },
                                modifier = Modifier.testTag("player_mute_button")
                            ) {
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
                                modifier = Modifier
                                    .width(96.dp)
                                    .testTag("player_volume_slider")
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (playerState.isLiveStream) {
                                Surface(
                                    onClick = { playerController.seekToLiveEdge() },
                                    color = CrimsonRed.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.padding(end = 4.dp)
                                ) {
                                    Text(
                                        text = "DIRECTO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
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
                                    .padding(end = 6.dp)
                                    .tvFocusOutline(RoundedCornerShape(8.dp))
                                    .testTag("player_resize_mode_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AspectRatio,
                                        contentDescription = "Cambiar relación de aspecto",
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
                                border = BorderStroke(1.dp, if (playerState.isFullscreen) ElectricBlue.copy(alpha = 0.6f) else ElectricBlue),
                                modifier = Modifier
                                    .focusRequester(fullscreenFocusRequester)
                                    .tvFocusOutline(RoundedCornerShape(8.dp))
                                    .testTag("player_fullscreen_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (playerState.isFullscreen) {
                                            Icons.Filled.FullscreenExit
                                        } else {
                                            Icons.Filled.Fullscreen
                                        },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioAndSubtitleSheet(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MidnightNavy
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Calidad y tasa de bits",
                style = MaterialTheme.typography.titleMedium,
                color = ElectricBlue,
                fontWeight = FontWeight.Bold
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VideoQualityPreset.entries) { preset ->
                    val selected = playerState.qualityPreset == preset
                    FilterChip(
                        selected = selected,
                        onClick = { playerController.setQualityPreset(preset) },
                        label = { Text(preset.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricBlue,
                            selectedLabelColor = ObsidianBlack,
                            containerColor = ElevatedNavy,
                            labelColor = Color.White
                        ),
                        modifier = Modifier.tvFocusOutline(RoundedCornerShape(10.dp))
                    )
                }
            }
            val liveStats = listOfNotNull(
                PlaybackProfileSelector.formatVideoResolutionLabel(playerState.videoWidth, playerState.videoHeight),
                playerState.videoCodecLabel.takeIf { it.isNotBlank() },
                PlaybackProfileSelector.formatBitrateMbps(playerState.videoBitrateBps)
            ).joinToString(" • ")
            if (liveStats.isNotBlank()) {
                Text(
                    text = "Reproduciendo: $liveStats",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = NavyOutline)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Language, contentDescription = null, tint = ElectricBlue)
                Text(
                    text = "Idioma de Audio",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioLanguagePreference.entries.forEach { pref ->
                    val selected = playerState.preferredAudio == pref
                    FilterChip(
                        selected = selected,
                        onClick = { playerController.selectAudioPreference(pref) },
                        label = { Text(pref.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricBlue,
                            selectedLabelColor = ObsidianBlack,
                            containerColor = ElevatedNavy
                        )
                    )
                }
            }

            if (playerState.audioTracks.isEmpty()) {
                Text(
                    text = "Este flujo usa una única pista de audio predeterminada.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    playerState.audioTracks.forEach { track ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { playerController.selectSpecificAudioTrack(track) },
                            color = if (track.isSelected) ElectricBlue.copy(alpha = 0.16f) else ElevatedNavy,
                            border = BorderStroke(1.dp, if (track.isSelected) ElectricBlue else NavyOutline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = track.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    modifier = Modifier.weight(1f)
                                )
                                if (track.isSelected) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = ElectricBlue)
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = NavyOutline)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.ClosedCaption, contentDescription = null, tint = ElectricBlue)
                Text(
                    text = "Subtítulos",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !playerState.subtitlesEnabled,
                    onClick = { playerController.setSubtitleLanguage(null) },
                    label = { Text("Desactivados") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CrimsonRed,
                        selectedLabelColor = Color.White,
                        containerColor = ElevatedNavy
                    )
                )
                FilterChip(
                    selected = playerState.subtitlesEnabled && playerState.subtitleTracks.any {
                        it.isSelected && (it.languageCode.startsWith("es", true) || it.label.contains("español", true))
                    },
                    onClick = { playerController.setSubtitleLanguage("es") },
                    label = { Text("Español") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricBlue,
                        selectedLabelColor = ObsidianBlack,
                        containerColor = ElevatedNavy
                    )
                )
                FilterChip(
                    selected = playerState.subtitlesEnabled && playerState.subtitleTracks.any {
                        it.isSelected && (it.languageCode.startsWith("en", true) || it.label.contains("inglés", true))
                    },
                    onClick = { playerController.setSubtitleLanguage("en") },
                    label = { Text("Inglés") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricBlue,
                        selectedLabelColor = ObsidianBlack,
                        containerColor = ElevatedNavy
                    )
                )
            }

            if (playerState.subtitleTracks.isEmpty()) {
                Text(
                    text = "No se detectaron pistas de subtítulos integradas en este video.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    playerState.subtitleTracks.forEach { track ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { playerController.selectSpecificSubtitleTrack(track) },
                            color = if (track.isSelected && playerState.subtitlesEnabled) ElectricBlue.copy(alpha = 0.16f) else ElevatedNavy,
                            border = BorderStroke(
                                1.dp,
                                if (track.isSelected && playerState.subtitlesEnabled) ElectricBlue else NavyOutline
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = track.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    modifier = Modifier.weight(1f)
                                )
                                if (track.isSelected && playerState.subtitlesEnabled) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = ElectricBlue)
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
private fun ChannelMetadataPanel(
    enriched: ChannelWithEpg,
    playerState: PlayerUiState,
    onOpenTracks: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowInfo: () -> Unit
) {
    val channel = enriched.channel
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogoBox(
                    logoUrl = channel.logoUrl,
                    channelName = channel.name,
                    size = 52.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val desc = enriched.currentProgram?.title
                        ?: "${channel.category.displayName} • ${channel.rawGroupTitle}"
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = ElectricBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (playerState.videoWidth > 0) {
                        Text(
                            text = "Resolución: ${playerState.videoWidth}×${playerState.videoHeight}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onShowInfo) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = "Detalles",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (channel.id > 0L) {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (channel.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (channel.isFavorite) CrimsonRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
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
                        Text(
                            text = "Audio: ${playerState.preferredAudio.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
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

private fun formatDurationMs(ms: Long): String {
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

