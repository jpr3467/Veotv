package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.player.PlayerUiState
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
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    allChannels: List<ChannelWithEpg>,
    isWideLayout: Boolean,
    onBack: () -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onShowChannelInfo: (ChannelWithEpg) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeChannel = playerState.activeChannel
    var controlsVisible by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val view = LocalView.current

    LaunchedEffect(controlsVisible, playerState.isPlaying) {
        if (controlsVisible && playerState.isPlaying && playerState.errorMessage == null) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    DisposableEffect(playerState.isFullscreen) {
        val activity = context as? Activity
        if (activity != null) {
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (playerState.isFullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            val act = context as? Activity
            if (act != null) {
                WindowCompat.getInsetsController(act.window, view).show(WindowInsetsCompat.Type.systemBars())
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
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
                    text = "Selecciona un canal para reproducir",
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

    val activeEnriched = allChannels.firstOrNull { it.channel.id == activeChannel.id }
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
            onToggleControls = { controlsVisible = !controlsVisible },
            onBack = { playerController.setFullscreen(false) },
            onToggleFavorite = { onToggleFavorite(activeEnriched.channel) },
            onShowInfo = { onShowChannelInfo(activeEnriched) },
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
                    onToggleControls = { controlsVisible = !controlsVisible },
                    onBack = onBack,
                    onToggleFavorite = { onToggleFavorite(activeEnriched.channel) },
                    onShowInfo = { onShowChannelInfo(activeEnriched) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(20.dp))
                )
                ChannelMetadataPanel(
                    enriched = activeEnriched,
                    playerState = playerState,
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
                    text = "Canales disponibles (${allChannels.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(allChannels, key = { it.channel.id }) { item ->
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
                onToggleControls = { controlsVisible = !controlsVisible },
                onBack = onBack,
                onToggleFavorite = { onToggleFavorite(activeEnriched.channel) },
                onShowInfo = { onShowChannelInfo(activeEnriched) },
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
                    items(playerState.upcomingPrograms.take(4), key = { it.id }) { prog ->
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

                item {
                    Text(
                        text = "Cambiar de canal",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                items(allChannels, key = { it.channel.id }) { item ->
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

@OptIn(UnstableApi::class)
@Composable
private fun VideoStage(
    playerController: VortexPlayerController,
    playerState: PlayerUiState,
    activeChannel: Channel,
    controlsVisible: Boolean,
    onToggleControls: () -> Unit,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color.Black)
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
                    player = playerController.exoPlayer
                    resizeMode = playerState.resizeMode
                }
            },
            update = { playerView ->
                if (playerView.player !== playerController.exoPlayer) {
                    playerView.player = playerController.exoPlayer
                }
                playerView.resizeMode = playerState.resizeMode
            },
            onRelease = { playerView ->
                playerView.player = null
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
                                ObsidianBlack.copy(alpha = 0.78f),
                                Color.Transparent,
                                ObsidianBlack.copy(alpha = 0.88f)
                            )
                        )
                    )
            ) {
                // Top Overlay Bar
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
                            if (playerState.videoHeight > 0) {
                                Surface(
                                    color = ElectricBlue.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "${playerState.videoHeight}p",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricBlue,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = onShowInfo) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Información del canal",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (activeChannel.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (activeChannel.isFavorite) CrimsonRed else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Center Play/Pause, Buffering, or Error state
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

                // Bottom Overlay Controls: Seek/Live + Volume + Aspect + Fullscreen
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (!playerState.isLiveStream && playerState.durationMs > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = formatDurationMs(playerState.currentPositionMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                            Slider(
                                value = playerState.currentPositionMs.toFloat(),
                                onValueChange = { playerController.seekTo(it.toLong()) },
                                valueRange = 0f..playerState.durationMs.toFloat().coerceAtLeast(1f),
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
                                text = formatDurationMs(playerState.durationMs),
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
                                    .width(110.dp)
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
                            IconButton(onClick = { playerController.cycleResizeMode() }) {
                                Icon(
                                    imageVector = Icons.Filled.AspectRatio,
                                    contentDescription = "Cambiar relación de aspecto",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { playerController.setFullscreen(!playerState.isFullscreen) },
                                modifier = Modifier.testTag("player_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = if (playerState.isFullscreen) {
                                        Icons.Filled.FullscreenExit
                                    } else {
                                        Icons.Filled.Fullscreen
                                    },
                                    contentDescription = stringResource(R.string.cd_fullscreen),
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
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
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                    contentDescription = "Detalles del canal",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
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
