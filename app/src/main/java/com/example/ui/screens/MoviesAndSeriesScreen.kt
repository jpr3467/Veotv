package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.model.AddonMediaItem
import com.example.model.AddonPlatform
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.model.DebridProvider
import com.example.model.EditorialCarousel
import com.example.model.InstalledAddon
import com.example.model.VodWatchProgress
import com.example.ui.MainUiState
import com.example.ui.MoviesSeriesFilter
import com.example.ui.components.ChannelGridCard
import com.example.ui.components.ContinueWatchingVodCard
import com.example.ui.components.TorrentBridgeDialog
import com.example.ui.components.tvFocusOutline
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack

@Composable
fun MoviesAndSeriesScreen(
    uiState: MainUiState,
    activeChannelId: Long?,
    onSelectFilter: (MoviesSeriesFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onLoadMoreVod: () -> Unit,
    onLoadMoreAddonCatalog: () -> Unit,
    onOpenVodChannel: (Channel) -> Unit,
    onPlayLiveMatchChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onShowChannelInfo: (ChannelWithEpg) -> Unit,
    onInstallAddon: (manifestUrl: String, platform: AddonPlatform) -> Unit,
    onToggleAddonEnabled: (Long, Boolean) -> Unit,
    onDeleteAddon: (Long) -> Unit,
    onRefreshAddons: () -> Unit,
    onOpenAddonMedia: (AddonMediaItem) -> Unit,
    onResumeProgress: (VodWatchProgress) -> Unit = {},
    onRemoveProgress: (String) -> Unit = {},
    onSaveTorrentBridge: (String, DebridProvider, String?) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var showAddAddonDialog by remember { mutableStateOf(false) }
    var showManageAddonsSheet by remember { mutableStateOf(false) }
    var showBridgeDialog by remember { mutableStateOf(false) }

    val moviesCount = uiState.vodMoviesCount
    val seriesCount = uiState.vodSeriesCount
    val isSearching = uiState.moviesSeriesQuery.isNotBlank()

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { showAddAddonDialog = true },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("add_stremio_nuvio_addon_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricBlue,
                    contentColor = ObsidianBlack
                )
            ) {
                Icon(Icons.Filled.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Agregar Addon Stremio / Nuvio",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold
                )
            }

            if (uiState.addons.isNotEmpty()) {
                OutlinedButton(
                    onClick = { showManageAddonsSheet = true },
                    modifier = Modifier
                        .height(48.dp)
                        .tvFocusOutline(RoundedCornerShape(50))
                        .testTag("manage_addons_button"),
                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.6f))
                ) {
                    Text("${uiState.addons.size} Addons", color = ElectricBlue)
                }
            }

            val hasBridge = uiState.torrentBridgeConfig.torrServerUrl.startsWith("http", true) ||
                (uiState.torrentBridgeConfig.debridProvider != DebridProvider.NONE && uiState.torrentBridgeConfig.hasDebridToken)
            OutlinedButton(
                onClick = { showBridgeDialog = true },
                modifier = Modifier
                    .height(48.dp)
                    .tvFocusOutline(RoundedCornerShape(50))
                    .testTag("movies_p2p_bridge_button"),
                border = BorderStroke(1.dp, if (hasBridge) ElectricBlue else NavyOutline)
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Configurar P2P / TorrServer / Debrid",
                    tint = if (hasBridge) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (hasBridge) "P2P ON" else "P2P",
                    color = if (hasBridge) ElectricBlue else Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        OutlinedTextField(
            value = uiState.moviesSeriesQuery,
            onValueChange = onQueryChange,
            placeholder = { Text("Buscar película, serie o canal...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = ElectricBlue) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (uiState.moviesSeriesQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_search_clear))
                        }
                    }
                    IconButton(onClick = onRefreshAddons) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Actualizar catálogo", tint = ElectricBlue)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MidnightNavy,
                unfocusedContainerColor = MidnightNavy,
                focusedBorderColor = ElectricBlue,
                unfocusedBorderColor = NavyOutline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("movies_series_search_input")
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(MoviesSeriesFilter.entries) { filter ->
                val selected = uiState.moviesSeriesFilter == filter
                val countSuffix = when (filter) {
                    MoviesSeriesFilter.ALL -> " (${moviesCount + seriesCount})"
                    MoviesSeriesFilter.MOVIES -> " ($moviesCount)"
                    MoviesSeriesFilter.SERIES -> " ($seriesCount)"
                }
                FilterChip(
                    selected = selected,
                    onClick = { onSelectFilter(filter) },
                    label = { Text("${filter.label}$countSuffix") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricBlue,
                        selectedLabelColor = ObsidianBlack,
                        containerColor = ElevatedNavy,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = NavyOutline
                    ),
                    modifier = Modifier.testTag("movies_filter_${filter.name}")
                )
            }
        }

        val hasAddonsCatalog = uiState.addonCatalogItems.isNotEmpty()
        val hasVodChannels = uiState.moviesSeriesChannels.isNotEmpty()
        val hasLiveMatches = isSearching && uiState.vodLiveQueryMatches.isNotEmpty()

        if (!hasAddonsCatalog && !hasVodChannels && !hasLiveMatches && !uiState.isLoadingAddonCatalog) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Movie,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(52.dp)
                    )
                    Text(
                        text = if (isSearching) "Sin coincidencias para \"${uiState.moviesSeriesQuery}\"" else "Sin películas o series aún",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isSearching) {
                            "Prueba con otro título o limpia la búsqueda para explorar todo el catálogo."
                        } else {
                            "Agrega un addon de Stremio o Nuvio con el botón superior o importa una lista M3U."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (uiState.isLoadingAddonCatalog) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = ElectricBlue, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (isSearching) "Buscando en todo el catálogo..." else "Cargando estrenos y catálogo...",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                // Seguir viendo row when user has watched movies/series
                if (!isSearching && uiState.vodWatchHistory.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "vod_continue_watching_section") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Seguir viendo",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = ElectricBlue,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Continúa justo donde dejaste tu película o capítulo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = uiState.vodWatchHistory.take(15),
                                    key = { "cw_${it.mediaKey}" }
                                ) { progress ->
                                    ContinueWatchingVodCard(
                                        progress = progress,
                                        onContinueClick = { onResumeProgress(progress) },
                                        onRemoveClick = { onRemoveProgress(progress.mediaKey) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Curated Editorial Carousels when browsing
                if (!isSearching && uiState.editorialCarousels.isNotEmpty()) {
                    items(
                        items = uiState.editorialCarousels,
                        key = { "carousel_${it.key}" },
                        span = { GridItemSpan(maxLineSpan) }
                    ) { carousel ->
                        EditorialCarouselSection(
                            carousel = carousel,
                            activeChannelId = activeChannelId,
                            onOpenAddonMedia = onOpenAddonMedia,
                            onOpenVodChannel = onOpenVodChannel,
                            onPlayMusicChannel = onPlayLiveMatchChannel,
                            onToggleFavorite = onToggleFavorite,
                            onShowChannelInfo = onShowChannelInfo
                        )
                    }
                }

                if (hasAddonsCatalog) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = if (isSearching) {
                                "Resultados en Stremio / Nuvio (${uiState.addonCatalogItems.size})"
                            } else {
                                "Explorar catálogo completo (${uiState.addonCatalogItems.size})"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricBlue,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }

                    itemsIndexed(
                        items = uiState.addonCatalogItems,
                        key = { idx, item -> "addon_${idx}_${item.type}_${item.id}" },
                        contentType = { _, _ -> "addon_poster" }
                    ) { _, media ->
                        AddonPosterCard(
                            media = media,
                            onClick = { onOpenAddonMedia(media) }
                        )
                    }

                    if (!isSearching && uiState.hasMoreAddonCatalog) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            OutlinedButton(
                                onClick = onLoadMoreAddonCatalog,
                                enabled = !uiState.isLoadingAddonCatalog,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .testTag("load_more_addon_catalog_button"),
                                border = BorderStroke(1.dp, ElectricBlue)
                            ) {
                                Text("Cargar más del catálogo", color = ElectricBlue)
                            }
                        }
                    }
                }

                if (hasVodChannels) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "Listas M3U (Películas y Series)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }

                    itemsIndexed(
                        items = uiState.moviesSeriesChannels,
                        key = { idx, item -> "vod_${idx}_${item.channel.id}" },
                        contentType = { _, _ -> "vod_channel" }
                    ) { _, item ->
                        ChannelGridCard(
                            item = item,
                            isActive = item.channel.id == activeChannelId,
                            onPlay = { onOpenVodChannel(item.channel) },
                            onToggleFavorite = { onToggleFavorite(item.channel) },
                            onShowInfo = { onShowChannelInfo(item) }
                        )
                    }

                    if (uiState.hasMoreMoviesSeries) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            OutlinedButton(
                                onClick = onLoadMoreVod,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                border = BorderStroke(1.dp, ElectricBlue)
                            ) {
                                Text("Cargar más títulos M3U", color = ElectricBlue)
                            }
                        }
                    }
                }

                if (hasLiveMatches) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "También en tus canales M3U (${uiState.vodLiveQueryMatches.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = CrimsonRed,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }

                    itemsIndexed(
                        items = uiState.vodLiveQueryMatches,
                        key = { idx, item -> "live_match_${idx}_${item.channel.id}" }
                    ) { _, item ->
                        ChannelGridCard(
                            item = item,
                            isActive = item.channel.id == activeChannelId,
                            onPlay = { onPlayLiveMatchChannel(item.channel) },
                            onToggleFavorite = { onToggleFavorite(item.channel) },
                            onShowInfo = { onShowChannelInfo(item) }
                        )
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

    if (showManageAddonsSheet) {
        ManageAddonsBottomSheet(
            addons = uiState.addons,
            onDismiss = { showManageAddonsSheet = false },
            onAddNew = {
                showManageAddonsSheet = false
                showAddAddonDialog = true
            },
            onOpenTorrentBridge = {
                showManageAddonsSheet = false
                showBridgeDialog = true
            },
            onToggleEnabled = onToggleAddonEnabled,
            onDelete = onDeleteAddon
        )
    }

    if (showBridgeDialog) {
        TorrentBridgeDialog(
            currentConfig = uiState.torrentBridgeConfig,
            onDismiss = { showBridgeDialog = false },
            onSave = { torrUrl, provider, token ->
                showBridgeDialog = false
                onSaveTorrentBridge(torrUrl, provider, token)
            }
        )
    }
}

@Composable
private fun EditorialCarouselSection(
    carousel: EditorialCarousel,
    activeChannelId: Long?,
    onOpenAddonMedia: (AddonMediaItem) -> Unit,
    onOpenVodChannel: (Channel) -> Unit,
    onPlayMusicChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onShowChannelInfo: (ChannelWithEpg) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = carousel.title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = carousel.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(
                items = carousel.addonItems,
                key = { idx, media -> "${carousel.key}_ad_${idx}_${media.type}_${media.id}" }
            ) { _, media ->
                AddonPosterCard(
                    media = media,
                    onClick = { onOpenAddonMedia(media) },
                    modifier = Modifier.width(138.dp)
                )
            }
            itemsIndexed(
                items = carousel.vodChannels,
                key = { idx, item -> "${carousel.key}_ch_${idx}_${item.channel.id}" }
            ) { _, item ->
                val isMusic = carousel.key == "para_cantar" &&
                    item.channel.category != com.example.model.StreamCategory.PELICULAS &&
                    item.channel.category != com.example.model.StreamCategory.SERIES
                ChannelGridCard(
                    item = item,
                    isActive = item.channel.id == activeChannelId,
                    onPlay = {
                        if (isMusic) onPlayMusicChannel(item.channel) else onOpenVodChannel(item.channel)
                    },
                    onToggleFavorite = { onToggleFavorite(item.channel) },
                    onShowInfo = { onShowChannelInfo(item) },
                    modifier = Modifier.width(200.dp)
                )
            }
        }
    }
}

@Composable
private fun AddonPosterCard(
    media: AddonMediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(16.dp)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .tvFocusOutline(cardShape)
            .clickable(onClick = onClick),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = ElevatedNavy),
        border = BorderStroke(1.dp, NavyOutline)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(MidnightNavy),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (media.type == "series") Icons.Filled.Tv else Icons.Filled.Movie,
                    contentDescription = null,
                    tint = ElectricBlue.copy(alpha = 0.45f),
                    modifier = Modifier.size(36.dp)
                )
                if (media.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(media.posterUrl)
                            .size(240, 360)
                            .crossfade(false)
                            .build(),
                        contentDescription = media.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Surface(
                    color = ObsidianBlack.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = if (media.type == "series") "SERIE" else "PELÍCULA",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (media.type == "series") CrimsonRed else ElectricBlue,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        media.releaseInfo.takeIf { it.isNotBlank() },
                        media.addonName
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AddAddonDialog(
    onDismiss: () -> Unit,
    onInstall: (manifestUrl: String, platform: AddonPlatform) -> Unit
) {
    var platform by remember { mutableStateOf(AddonPlatform.STREMIO) }
    var manifestUrl by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightNavy,
        title = { Text("Agregar Addon Stremio / Nuvio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Selecciona el tipo e ingresa la URL del manifiesto (manifest.json, https://, stremio:// o nuvio://).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AddonPlatform.entries.forEach { option ->
                        val selected = platform == option
                        FilterChip(
                            selected = selected,
                            onClick = { platform = option },
                            label = { Text(option.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricBlue,
                                selectedLabelColor = ObsidianBlack,
                                containerColor = ElevatedNavy
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = manifestUrl,
                    onValueChange = { manifestUrl = it },
                    label = { Text("URL del addon (manifest.json)") },
                    placeholder = { Text("https://tu-addon.com/manifest.json") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("addon_manifest_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onInstall(manifestUrl, platform) },
                enabled = manifestUrl.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricBlue,
                    contentColor = ObsidianBlack
                ),
                modifier = Modifier.testTag("confirm_install_addon_button")
            ) {
                Text("Instalar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageAddonsBottomSheet(
    addons: List<InstalledAddon>,
    onDismiss: () -> Unit,
    onAddNew: () -> Unit,
    onOpenTorrentBridge: () -> Unit,
    onToggleEnabled: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Addons instalados (${addons.size})",
                    style = MaterialTheme.typography.titleLarge
                )
                Button(
                    onClick = onAddNew,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = ObsidianBlack
                    )
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Nuevo", fontWeight = FontWeight.Bold)
                }
            }

            OutlinedButton(
                onClick = onOpenTorrentBridge,
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manage_addons_bridge_button")
            ) {
                Icon(Icons.Filled.Settings, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Configurar TorrServer / Debrid (P2P)", color = ElectricBlue)
            }

            HorizontalDivider(color = NavyOutline)

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(addons, key = { it.id }) { addon ->
                    Surface(
                        color = ElevatedNavy,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, NavyOutline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        color = ElectricBlue.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = addon.platform.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricBlue,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = addon.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "v${addon.version} • ${addon.catalogs.size} catálogos",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = addon.isEnabled,
                                onCheckedChange = { onToggleEnabled(addon.id, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBlack,
                                    checkedTrackColor = ElectricBlue
                                )
                            )
                            IconButton(onClick = { onDelete(addon.id) }) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = CrimsonRed
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
