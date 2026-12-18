package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.model.PhoneAccountProfile
import com.example.model.StreamCategory
import com.example.model.VodWatchProgress
import com.example.ui.MainUiState
import com.example.ui.components.ChannelGridCard
import com.example.ui.components.ChannelLogoBox
import com.example.ui.components.ContinueWatchingVodCard
import com.example.ui.components.LivePillBadge
import com.example.ui.components.tvFocusOutline
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.HighlightNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack

@Composable
fun HomeScreen(
    uiState: MainUiState,
    activeChannelId: Long?,
    isGoogleSignedIn: Boolean = false,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onShowChannelInfo: (ChannelWithEpg) -> Unit,
    onOpenCategory: (StreamCategory) -> Unit,
    onOpenMoviesAndSeries: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onQuickImportFile: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPhoneAuth: () -> Unit = {},
    onResumeVod: (VodWatchProgress) -> Unit = {},
    onRemoveVodProgress: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val moviesSeriesCount = maxOf(
        uiState.vodMoviesCount + uiState.vodSeriesCount,
        (uiState.categoryCounts[StreamCategory.PELICULAS] ?: 0) +
            (uiState.categoryCounts[StreamCategory.SERIES] ?: 0)
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            HeroShowcaseBanner(
                hasChannels = uiState.totalChannelCount > 0,
                featuredChannel = uiState.featuredChannels.firstOrNull(),
                totalChannels = uiState.totalChannelCount,
                totalPlaylists = uiState.playlists.size,
                onPlayFeatured = { ch -> onPlayChannel(ch) },
                onImportPlaylist = onOpenPlaylists,
                onImportLocalFile = onQuickImportFile
            )
        }

        // Phone Account Registration / Sign-In Banner
        if (!isGoogleSignedIn) {
            item {
                PhoneAccountBannerCard(
                    phoneAccount = uiState.phoneAccount,
                    onClick = onOpenPhoneAuth
                )
            }
        }

        // Quick-access banner for Películas y Series + Addons Stremio / Nuvio
        item {
            MoviesSeriesQuickCard(
                vodCount = moviesSeriesCount,
                addonCount = uiState.addons.size,
                onClick = onOpenMoviesAndSeries
            )
        }

        // Seguir viendo (Películas y Series)
        if (uiState.vodWatchHistory.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Seguir viendo",
                    subtitle = "Continúa tu película o capítulo donde lo dejaste",
                    actionLabel = "Historial",
                    onAction = onOpenHistory
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = uiState.vodWatchHistory.take(12),
                        key = { "home_cw_${it.mediaKey}" }
                    ) { progress ->
                        ContinueWatchingVodCard(
                            progress = progress,
                            onContinueClick = { onResumeVod(progress) },
                            onRemoveClick = { onRemoveVodProgress(progress.mediaKey) }
                        )
                    }
                }
            }
        }

        if (uiState.totalChannelCount == 0 && uiState.addonCatalogItems.isEmpty()) {
            item {
                EmptyLibraryOnboardingCard(
                    onImportUrl = onOpenPlaylists,
                    onImportFile = onQuickImportFile
                )
            }
        } else {
            if (uiState.featuredChannels.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Canales destacados",
                        subtitle = "Selección principal de tus listas activas",
                        actionLabel = "Ver todos",
                        onAction = { onOpenCategory(StreamCategory.NACIONALES) }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = uiState.featuredChannels,
                            key = { idx, item -> "feat_${idx}_${item.channel.id}" },
                            contentType = { _, _ -> "channel_card" }
                        ) { _, item ->
                            ChannelGridCard(
                                item = item,
                                isActive = item.channel.id == activeChannelId,
                                onPlay = { onPlayChannel(item.channel) },
                                onToggleFavorite = { onToggleFavorite(item.channel) },
                                onShowInfo = { onShowChannelInfo(item) },
                                modifier = Modifier.width(220.dp)
                            )
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Explorar por categoría",
                    subtitle = "Organización automática inteligente"
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = StreamCategory.primaryCategories,
                        key = { it.name },
                        contentType = { "category_tile" }
                    ) { category ->
                        val count = uiState.categoryCounts[category] ?: 0
                        CategoryHighlightTile(
                            category = category,
                            count = count,
                            onClick = {
                                if (category == StreamCategory.PELICULAS || category == StreamCategory.SERIES) {
                                    onOpenMoviesAndSeries()
                                } else {
                                    onOpenCategory(category)
                                }
                            }
                        )
                    }
                }
            }

            if (uiState.watchHistory.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Vistos recientemente",
                        subtitle = "Retoma tus transmisiones anteriores",
                        actionLabel = "Historial",
                        onAction = onOpenHistory
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = uiState.watchHistory.take(10),
                            key = { idx, item -> "hist_${idx}_${item.channel.id}" },
                            contentType = { _, _ -> "recent_pill" }
                        ) { _, historyItem ->
                            val channel = historyItem.channel
                            RecentChannelPill(
                                channel = channel,
                                isActive = channel.id == activeChannelId,
                                onClick = { onPlayChannel(channel) }
                            )
                        }
                    }
                }
            }

            if (uiState.favoriteChannels.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Tus favoritos",
                        subtitle = "${uiState.favoriteChannels.size} canales guardados"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = uiState.favoriteChannels,
                            key = { idx, item -> "fav_${idx}_${item.channel.id}" },
                            contentType = { _, _ -> "channel_card" }
                        ) { _, item ->
                            ChannelGridCard(
                                item = item,
                                isActive = item.channel.id == activeChannelId,
                                onPlay = { onPlayChannel(item.channel) },
                                onToggleFavorite = { onToggleFavorite(item.channel) },
                                onShowInfo = { onShowChannelInfo(item) },
                                modifier = Modifier.width(210.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneAccountBannerCard(
    phoneAccount: PhoneAccountProfile?,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(18.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .tvFocusOutline(cardShape)
            .clip(cardShape)
            .clickable(onClick = onClick)
            .testTag("home_phone_account_button"),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = ElevatedNavy),
        border = BorderStroke(
            1.dp,
            if (phoneAccount != null) ElectricBlue.copy(alpha = 0.55f) else CrimsonRed.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (phoneAccount != null) ElectricBlue.copy(alpha = 0.16f) else CrimsonRed.copy(alpha = 0.16f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PhoneAndroid,
                    contentDescription = null,
                    tint = if (phoneAccount != null) ElectricBlue else CrimsonRed,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (phoneAccount != null) {
                        "Cuenta activa: ${phoneAccount.phoneE164}"
                    } else {
                        "Iniciar sesión / Registrarse"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (phoneAccount != null) {
                        "${phoneAccount.savedPlaylistsCount} listas M3U • ${phoneAccount.savedAddonsCount} addons • ${phoneAccount.linkedScreensCount}/${phoneAccount.maxScreensAllowed} pantallas"
                    } else {
                        "Solo con tu número de celular, sin PIN y hasta en ${PhoneAccountProfile.MAX_SCREENS} pantallas"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = if (phoneAccount != null) ElectricBlue else CrimsonRed
            )
        }
    }
}

@Composable
private fun MoviesSeriesQuickCard(
    vodCount: Int,
    addonCount: Int,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(18.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .tvFocusOutline(cardShape)
            .clip(cardShape)
            .clickable(onClick = onClick)
            .testTag("home_movies_series_card"),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = ElevatedNavy),
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(listOf(ElectricBlue, CrimsonRed))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Películas y Series",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (addonCount > 0) {
                        "$vodCount títulos en listas • $addonCount addons Stremio/Nuvio"
                    } else {
                        "$vodCount títulos • Agrega addons de Stremio y Nuvio"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = ElectricBlue
            )
        }
    }
}

@Composable
private fun HeroShowcaseBanner(
    hasChannels: Boolean,
    featuredChannel: ChannelWithEpg?,
    totalChannels: Int,
    totalPlaylists: Int,
    onPlayFeatured: (Channel) -> Unit,
    onImportPlaylist: () -> Unit,
    onImportLocalFile: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MidnightNavy)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_hero_banner),
            contentDescription = "Fondo de transmisión VortexTV",
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            ObsidianBlack.copy(alpha = 0.94f),
                            MidnightNavy.copy(alpha = 0.78f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasChannels) {
                    LivePillBadge(text = "DESTACADO")
                } else {
                    Surface(
                        color = ElectricBlue.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = stringResource(R.string.hero_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                if (hasChannels) {
                    Text(
                        text = "$totalChannels canales • $totalPlaylists listas",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (hasChannels && featuredChannel != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ChannelLogoBox(
                        logoUrl = featuredChannel.channel.logoUrl,
                        channelName = featuredChannel.channel.name,
                        size = 56.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = featuredChannel.channel.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = featuredChannel.currentProgram?.title
                                ?: "${featuredChannel.channel.category.displayName} • ${featuredChannel.channel.rawGroupTitle}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { onPlayFeatured(featuredChannel.channel) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("hero_play_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonRed,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LiveTv,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Ver ahora", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onImportPlaylist,
                        modifier = Modifier.height(48.dp),
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricBlue)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Listas")
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.hero_title_empty),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.hero_subtitle_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Button(
                        onClick = onImportPlaylist,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("empty_import_url_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = ObsidianBlack
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_import_playlist), fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onImportLocalFile,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("empty_import_file_button"),
                        border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Archivo M3U")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryOnboardingCard(
    onImportUrl: () -> Unit,
    onImportFile: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MidnightNavy),
        border = BorderStroke(1.dp, NavyOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_channels),
                contentDescription = "Sin listas importadas",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            Text(
                text = "Comienza agregando tu propia lista",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "VortexTV no incluye contenido preinstalado. Importa tus listas autorizadas M3U o M3U8 mediante URL o desde el almacenamiento del dispositivo. Tus credenciales se cifran automáticamente.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onImportUrl,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = ObsidianBlack
                    )
                ) {
                    Text("Desde URL", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onImportFile,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    border = BorderStroke(1.dp, NavyOutline)
                ) {
                    Text("Desde archivo")
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = ElectricBlue)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = ElectricBlue,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun CategoryHighlightTile(
    category: StreamCategory,
    count: Int,
    onClick: () -> Unit
) {
    val icon = categoryIcon(category)
    val tileShape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier
            .width(146.dp)
            .tvFocusOutline(tileShape)
            .clip(tileShape)
            .clickable(onClick = onClick)
            .testTag("home_category_${category.name}"),
        shape = tileShape,
        color = ElevatedNavy,
        border = BorderStroke(1.dp, NavyOutline)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ElectricBlue.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ElectricBlue,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = category.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$count canales",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RecentChannelPill(
    channel: Channel,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val pillShape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier
            .width(196.dp)
            .tvFocusOutline(pillShape)
            .clip(pillShape)
            .clickable(onClick = onClick),
        shape = pillShape,
        color = if (isActive) HighlightNavy else ElevatedNavy,
        border = BorderStroke(1.dp, if (isActive) ElectricBlue else NavyOutline)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ChannelLogoBox(
                logoUrl = channel.logoUrl,
                channelName = channel.name,
                size = 44.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = channel.category.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = ElectricBlue,
                    maxLines = 1
                )
            }
        }
    }
}

fun categoryIcon(category: StreamCategory): ImageVector = when (category) {
    StreamCategory.NACIONALES -> Icons.Filled.Tv
    StreamCategory.INTERNACIONALES -> Icons.Filled.Public
    StreamCategory.DEPORTES -> Icons.Filled.SportsSoccer
    StreamCategory.NOTICIAS -> Icons.Filled.Newspaper
    StreamCategory.PELICULAS -> Icons.Filled.Movie
    StreamCategory.SERIES -> Icons.Filled.LiveTv
    StreamCategory.INFANTILES -> Icons.Filled.ChildCare
    StreamCategory.MUSICA -> Icons.Filled.MusicNote
    StreamCategory.OTROS -> Icons.Filled.Extension
}
