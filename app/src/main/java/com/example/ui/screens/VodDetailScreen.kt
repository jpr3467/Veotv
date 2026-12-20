package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.AddonEpisode
import com.example.model.AddonPlatform
import com.example.model.Channel
import com.example.model.DebridProvider
import com.example.model.InstalledAddon
import com.example.model.TorrentBridgeConfig
import com.example.model.VodSourceOption
import com.example.model.VodWatchProgress
import com.example.ui.VodDetailUiState
import com.example.ui.components.TorrentBridgeDialog
import com.example.ui.components.formatVodTimeMs
import com.example.ui.components.tvFocusOutline
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.HighlightNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VodDetailScreen(
    vodState: VodDetailUiState,
    addons: List<InstalledAddon>,
    torrentBridgeConfig: TorrentBridgeConfig = TorrentBridgeConfig(),
    onBack: () -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisode: (AddonEpisode) -> Unit,
    onPlaySource: (VodSourceOption) -> Unit,
    onResumeProgress: (VodWatchProgress) -> Unit = {},
    onOpenMagnet: (String) -> Unit = {},
    onSaveTorrentBridge: (torrServerUrl: String, provider: DebridProvider, token: String?) -> Unit = { _, _, _ -> },
    onRefreshStreams: () -> Unit,
    onInstallAddon: (String, AddonPlatform) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddAddonDialog by remember { mutableStateOf(false) }
    var showBridgeDialog by remember { mutableStateOf(false) }
    var pendingMagnetSource by remember { mutableStateOf<VodSourceOption?>(null) }

    val hasActiveBridge = torrentBridgeConfig.torrServerUrl.startsWith("http", true) ||
        (torrentBridgeConfig.debridProvider != DebridProvider.NONE && torrentBridgeConfig.hasDebridToken)

    val seasons = remember(vodState.episodes) {
        vodState.episodes.map { it.season }.distinct().sorted()
    }
    val seasonEpisodes = remember(vodState.episodes, vodState.selectedSeason) {
        vodState.episodes.filter { it.season == vodState.selectedSeason }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Backdrop + Poster
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(MidnightNavy)
            ) {
                val heroImg = vodState.backgroundUrl.ifBlank { vodState.posterUrl }
                if (heroImg.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(heroImg)
                            .size(900)
                            .build(),
                        contentDescription = vodState.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    ObsidianBlack.copy(alpha = 0.55f),
                                    MidnightNavy.copy(alpha = 0.55f),
                                    ObsidianBlack
                                )
                            )
                        )
                )

                // Top bar buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ObsidianBlack.copy(alpha = 0.55f))
                            .testTag("vod_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        vodState.m3uChannel?.let { ch ->
                            IconButton(
                                onClick = { onToggleFavorite(ch) },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(ObsidianBlack.copy(alpha = 0.55f))
                            ) {
                                Icon(
                                    imageVector = if (ch.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = stringResource(R.string.cd_favorite),
                                    tint = if (ch.isFavorite) CrimsonRed else Color.White
                                )
                            }
                        }
                    }
                }

                // Poster + Title overlay at bottom
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ElevatedNavy,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .width(96.dp)
                            .aspectRatio(2f / 3f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (vodState.mediaType == "series") Icons.Filled.Tv else Icons.Filled.Movie,
                                contentDescription = null,
                                tint = ElectricBlue.copy(alpha = 0.5f),
                                modifier = Modifier.size(34.dp)
                            )
                            if (vodState.posterUrl.isNotBlank()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(vodState.posterUrl)
                                        .size(360)
                                        .build(),
                                    contentDescription = vodState.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = if (vodState.mediaType == "series") CrimsonRed else ElectricBlue,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (vodState.mediaType == "series") "SERIE" else "PELÍCULA",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (vodState.mediaType == "series") Color.White else ObsidianBlack,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = vodState.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (vodState.releaseInfo.isNotBlank()) {
                            Text(
                                text = vodState.releaseInfo,
                                style = MaterialTheme.typography.bodySmall,
                                color = ElectricBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Primary CTA Row (+ Continue Watching when saved progress exists)
        item {
            val saved = vodState.savedProgress
            val hasResume = saved != null && saved.positionMs > 5_000L
            val primarySource = vodState.sources.firstOrNull { !it.isTorrentP2P }
                ?: vodState.sources.firstOrNull()

            fun handleSourceAction(src: VodSourceOption) {
                if (src.isTorrentP2P && !hasActiveBridge) {
                    pendingMagnetSource = src
                } else {
                    onPlaySource(src)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasResume && saved != null) {
                    val resumeLabel = buildString {
                        append("Seguir viendo • ")
                        if (saved.mediaType == "series" && saved.episodeSeason > 0) {
                            append("T${saved.episodeSeason}:E${saved.episodeNumber} • ")
                        }
                        append(formatVodTimeMs(saved.positionMs))
                    }
                    Button(
                        onClick = { onResumeProgress(saved) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .tvFocusOutline(RoundedCornerShape(14.dp))
                            .testTag("vod_continue_watching_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonRed,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = resumeLabel,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { primarySource?.let(::handleSourceAction) },
                        enabled = primarySource != null,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .tvFocusOutline(RoundedCornerShape(14.dp))
                            .testTag("vod_primary_play_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = ObsidianBlack,
                            disabledContainerColor = ElevatedNavy,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Icon(
                            imageVector = if (hasResume) Icons.Filled.RestartAlt else Icons.Filled.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                primarySource != null && primarySource.isTorrentP2P && !hasActiveBridge ->
                                    "Opciones P2P / Magnet"
                                vodState.selectedEpisode != null && primarySource != null ->
                                    if (hasResume) "Desde inicio (T${vodState.selectedEpisode.season}:E${vodState.selectedEpisode.episode})"
                                    else "Ver T${vodState.selectedEpisode.season}:E${vodState.selectedEpisode.episode}"
                                primarySource != null -> if (hasResume) "Desde inicio" else "Reproducir ahora"
                                vodState.isLoadingStreams -> "Buscando fuentes..."
                                else -> "Sin fuente lista"
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = { showAddAddonDialog = true },
                        modifier = Modifier
                            .height(50.dp)
                            .tvFocusOutline(RoundedCornerShape(14.dp))
                            .testTag("vod_detail_add_addon_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Extension,
                            contentDescription = null,
                            tint = ElectricBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Addons (${addons.count { it.isEnabled }})", color = ElectricBlue)
                    }
                }
            }
        }

        // Genres + Synopsis
        if (vodState.genres.isNotEmpty() || vodState.description.isNotBlank() || vodState.isLoadingMeta) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (vodState.genres.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            vodState.genres.take(4).forEach { genre ->
                                Surface(
                                    color = ElevatedNavy,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, NavyOutline)
                                ) {
                                    Text(
                                        text = genre,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (vodState.description.isNotBlank()) {
                        Text(
                            text = vodState.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (vodState.isLoadingMeta) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = ElectricBlue,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Cargando sinopsis en español latino...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Seasons & Episodes (for Series)
        if (seasons.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = NavyOutline, modifier = Modifier.padding(horizontal = 16.dp))
                    Text(
                        text = "Temporadas y Episodios",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(seasons) { seasonNum ->
                            val selected = seasonNum == vodState.selectedSeason
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectSeason(seasonNum) },
                                label = { Text("Temporada $seasonNum") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricBlue,
                                    selectedLabelColor = ObsidianBlack,
                                    containerColor = ElevatedNavy,
                                    labelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = seasonEpisodes,
                key = { idx, ep -> "ep_${idx}_${ep.id}" }
            ) { _, ep ->
                val isSelected = vodState.selectedEpisode?.id == ep.id
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .tvFocusOutline(RoundedCornerShape(14.dp))
                        .clickable { onSelectEpisode(ep) },
                    color = if (isSelected) HighlightNavy else ElevatedNavy,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isSelected) ElectricBlue else NavyOutline)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = if (isSelected) ElectricBlue else MidnightNavy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(width = 60.dp, height = 42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "T${ep.season}:E${ep.episode}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) ObsidianBlack else ElectricBlue
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ep.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ep.overview.isNotBlank()) {
                                Text(
                                    text = ep.overview,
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
        }

        // Sources Section (M3U + Stremio / Nuvio)
        item {
            HorizontalDivider(color = NavyOutline, modifier = Modifier.padding(horizontal = 16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Fuentes disponibles (${vodState.sources.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = ElectricBlue
                    )
                    Text(
                        text = "M3U y Addons Stremio / Nuvio activos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefreshStreams) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Buscar fuentes en addons",
                        tint = ElectricBlue
                    )
                }
            }
        }

        if (vodState.isLoadingStreams) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = ElectricBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Aplicando addons de Stremio y Nuvio...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!vodState.errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    color = ElevatedNavy,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = vodState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                        if (vodState.torrentOnlyCount > 0 || addons.none { it.isEnabled }) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (vodState.torrentOnlyCount > 0) {
                                    Button(
                                        onClick = { showBridgeDialog = true },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ElectricBlue,
                                            contentColor = ObsidianBlack
                                        ),
                                        modifier = Modifier.testTag("configure_p2p_bridge_button")
                                    ) {
                                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Configurar TorrServer / Debrid", fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showAddAddonDialog = true },
                                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.65f))
                                ) {
                                    Icon(Icons.Filled.Extension, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Agregar Addon HTTP (Nuvio)", color = ElectricBlue)
                                }
                            }
                        }
                    }
                }
            }
        }

        itemsIndexed(
            items = vodState.sources,
            key = { idx, source -> "src_${idx}_${source.id}" }
        ) { _, source ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .tvFocusOutline(RoundedCornerShape(14.dp))
                    .clickable {
                        if (source.isTorrentP2P && !hasActiveBridge) {
                            pendingMagnetSource = source
                        } else {
                            onPlaySource(source)
                        }
                    }
                    .testTag("vod_source_${source.id}"),
                color = ElevatedNavy,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    when {
                        source.isFromM3u -> NavyOutline
                        source.isTorrentP2P && !hasActiveBridge -> CrimsonRed.copy(alpha = 0.55f)
                        else -> ElectricBlue.copy(alpha = 0.45f)
                    }
                )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = if (source.isFromM3u || (source.isTorrentP2P && !hasActiveBridge)) {
                                    CrimsonRed.copy(alpha = 0.2f)
                                } else {
                                    ElectricBlue.copy(alpha = 0.18f)
                                },
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = source.sourceBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (source.isFromM3u || (source.isTorrentP2P && !hasActiveBridge)) CrimsonRed else ElectricBlue,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (source.isTorrentP2P) {
                                Surface(
                                    color = MidnightNavy,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, if (hasActiveBridge) ElectricBlue.copy(alpha = 0.45f) else CrimsonRed.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = if (hasActiveBridge) "P2P • Puente listo" else "P2P Torrent",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hasActiveBridge) ElectricBlue else Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (source.externalSubtitles.isNotEmpty()) {
                                Icon(
                                    imageVector = Icons.Filled.Subtitles,
                                    contentDescription = "Incluye subtítulos",
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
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
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (source.isTorrentP2P && !hasActiveBridge) MidnightNavy else ElectricBlue,
                        border = if (source.isTorrentP2P && !hasActiveBridge) BorderStroke(1.dp, CrimsonRed) else null,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (source.isTorrentP2P && !hasActiveBridge) Icons.Filled.Link else Icons.Filled.PlayArrow,
                                contentDescription = "Reproducir fuente",
                                tint = if (source.isTorrentP2P && !hasActiveBridge) CrimsonRed else ObsidianBlack,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddAddonDialog) {
        AddAddonDialog(
            onDismiss = { showAddAddonDialog = false },
            onInstall = { url, platform ->
                showAddAddonDialog = false
                onInstallAddon(url, platform)
            }
        )
    }

    if (showBridgeDialog) {
        TorrentBridgeDialog(
            currentConfig = torrentBridgeConfig,
            onDismiss = { showBridgeDialog = false },
            onSave = { torrUrl, provider, token ->
                showBridgeDialog = false
                onSaveTorrentBridge(torrUrl, provider, token)
            }
        )
    }

    pendingMagnetSource?.let { magnetSrc ->
        AlertDialog(
            onDismissRequest = { pendingMagnetSource = null },
            containerColor = MidnightNavy,
            title = { Text("Fuente P2P (Torrent)", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Este enlace viene de un addon torrent (${magnetSrc.sourceBadge}). Para reproducirlo dentro de VortexTV sin lag, conecta TorrServer o Debrid, o ábrelo en un reproductor torrent externo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            pendingMagnetSource = null
                            showBridgeDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = ObsidianBlack
                        )
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Configurar TorrServer / Debrid", fontWeight = FontWeight.Bold)
                    }
                    if (magnetSrc.magnetUri.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                val uri = magnetSrc.magnetUri
                                pendingMagnetSource = null
                                onOpenMagnet(uri)
                            },
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Link, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Abrir enlace magnet en app externa", color = ElectricBlue)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingMagnetSource = null }) {
                    Text("Cerrar")
                }
            }
        )
    }
}
