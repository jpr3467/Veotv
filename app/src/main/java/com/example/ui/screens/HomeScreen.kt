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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.AddonMediaItem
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
import com.example.ui.components.LocalTvMode
import com.example.ui.components.formatVodTimeMs
import com.example.ui.components.tvFocusOutline
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.DisneyBlue
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.GoldBadge
import com.example.ui.theme.HighlightNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PrimeCyan

private data class StudioHubSpec(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val startColor: Color,
    val endColor: Color,
    val accentColor: Color,
    val targetCategory: StreamCategory? = null,
    val openCatalog: Boolean = false
)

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
    onOpenAddonMedia: (AddonMediaItem) -> Unit = {},
    onRemoveVodProgress: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val moviesSeriesCount = maxOf(
        uiState.vodMoviesCount + uiState.vodSeriesCount,
        (uiState.categoryCounts[StreamCategory.PELICULAS] ?: 0) +
            (uiState.categoryCounts[StreamCategory.SERIES] ?: 0)
    )
    val addonSeriesCount = remember(uiState.addonCatalogItems) {
        uiState.addonCatalogItems.count { it.type == "series" }
    }
    val addonMoviesCount = remember(uiState.addonCatalogItems, addonSeriesCount) {
        uiState.addonCatalogItems.size - addonSeriesCount
    }
    val heroVodProgress = uiState.vodWatchHistory.firstOrNull()
    val heroAddonItem = remember(uiState.addonCatalogItems) {
        uiState.addonCatalogItems.firstOrNull {
            it.backgroundUrl.isNotBlank() || it.posterUrl.isNotBlank()
        } ?: uiState.addonCatalogItems.firstOrNull()
    }

    val studioHubs = remember {
        listOf(
            StudioHubSpec(
                id = "live",
                label = "EN VIVO",
                subtitle = "Xuper TV",
                icon = Icons.Filled.LiveTv,
                startColor = Color(0xFF3E0F1C),
                endColor = Color(0xFF191224),
                accentColor = CrimsonRed,
                targetCategory = StreamCategory.NACIONALES
            ),
            StudioHubSpec(
                id = "movies",
                label = "PELÍCULAS",
                subtitle = "4K · HD",
                icon = Icons.Filled.Movie,
                startColor = Color(0xFF122854),
                endColor = Color(0xFF11152C),
                accentColor = PrimeCyan,
                openCatalog = true
            ),
            StudioHubSpec(
                id = "series",
                label = "SERIES",
                subtitle = "Stremio",
                icon = Icons.Filled.Tv,
                startColor = Color(0xFF281A52),
                endColor = Color(0xFF121024),
                accentColor = ElectricBlue,
                openCatalog = true
            ),
            StudioHubSpec(
                id = "sports",
                label = "DEPORTES",
                subtitle = "Directo",
                icon = Icons.Filled.SportsSoccer,
                startColor = Color(0xFF0E3328),
                endColor = Color(0xFF0E1824),
                accentColor = Color(0xFF22C55E),
                targetCategory = StreamCategory.DEPORTES
            ),
            StudioHubSpec(
                id = "kids",
                label = "INFANTILES",
                subtitle = "Familia",
                icon = Icons.Filled.ChildCare,
                startColor = Color(0xFF122E68),
                endColor = Color(0xFF12152E),
                accentColor = Color(0xFF60A5FA),
                targetCategory = StreamCategory.INFANTILES
            ),
            StudioHubSpec(
                id = "music",
                label = "MÚSICA",
                subtitle = "Eventos",
                icon = Icons.Filled.MusicNote,
                startColor = Color(0xFF3B1A4A),
                endColor = Color(0xFF151126),
                accentColor = Color(0xFFE879F9),
                targetCategory = StreamCategory.MUSICA
            )
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 1. Netflix + Prime Video Cinematic Hero Backdrop
        item(key = "home_hero", contentType = "hero") {
            CinemaBlendHeroBanner(
                heroVodProgress = heroVodProgress,
                heroAddonItem = heroAddonItem,
                hasChannels = uiState.totalChannelCount > 0,
                featuredChannel = uiState.featuredChannels.firstOrNull(),
                totalChannels = uiState.totalChannelCount,
                totalPlaylists = uiState.playlists.size,
                addonCount = uiState.addons.size,
                onResumeHero = { onResumeVod(it) },
                onOpenHeroAddon = { onOpenAddonMedia(it) },
                onPlayFeatured = { ch -> onPlayChannel(ch) },
                onOpenMovies = onOpenMoviesAndSeries,
                onImportPlaylist = onOpenPlaylists,
                onImportLocalFile = onQuickImportFile
            )
        }

        // 2. Disney+ Studio Hub Showcase Row
        item(key = "home_studio_hubs", contentType = "hub_row") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = studioHubs,
                    key = { "hub_${it.id}" },
                    contentType = { "studio_hub" }
                ) { hub ->
                    val countLabel = when {
                        hub.openCatalog -> if (hub.id == "movies") {
                            "${uiState.vodMoviesCount + addonMoviesCount} títulos"
                        } else {
                            "${uiState.vodSeriesCount + addonSeriesCount} títulos"
                        }
                        hub.targetCategory != null -> {
                            val c = uiState.categoryCounts[hub.targetCategory] ?: 0
                            if (c > 0) "$c canales" else hub.subtitle
                        }
                        else -> hub.subtitle
                    }
                    DisneyStyleHubTile(
                        hub = hub,
                        metaText = countLabel,
                        onClick = {
                            if (hub.openCatalog) {
                                onOpenMoviesAndSeries()
                            } else if (hub.targetCategory != null) {
                                onOpenCategory(hub.targetCategory)
                            }
                        }
                    )
                }
            }
        }

        // 3. Compact Xuper TV Account & Addons Quick Bar
        if (!isGoogleSignedIn) {
            item(key = "home_account_strip", contentType = "account_strip") {
                CompactAccountStrip(
                    phoneAccount = uiState.phoneAccount,
                    moviesSeriesCount = moviesSeriesCount,
                    addonCount = uiState.addons.size,
                    onOpenAccount = onOpenPhoneAuth,
                    onOpenMovies = onOpenMoviesAndSeries
                )
            }
        }

        // 4. Prime Video "Seguir viendo" Wide Progress Cards
        if (uiState.vodWatchHistory.isNotEmpty()) {
            item(key = "home_continue_watching", contentType = "rail") {
                BlendSectionHeader(
                    title = "Seguir viendo",
                    badgeText = "PRIME HD",
                    badgeColor = PrimeCyan,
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
                        key = { "home_cw_${it.mediaKey}" },
                        contentType = { "cw_card" }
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

        // 5. Netflix "Top 10 Hoy" Numbered Poster Rail
        if (uiState.addonCatalogItems.size >= 3) {
            item(key = "home_top_10", contentType = "top10_rail") {
                BlendSectionHeader(
                    title = "Top 10 hoy",
                    badgeText = "TENDENCIA",
                    badgeColor = CrimsonRed,
                    actionLabel = "Ver todo",
                    onAction = onOpenMoviesAndSeries
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(
                        items = uiState.addonCatalogItems.take(10),
                        key = { idx, item -> "top10_${idx}_${item.type}_${item.id}" },
                        contentType = { _, _ -> "top10_card" }
                    ) { idx, media ->
                        NetflixTop10PosterCard(
                            rank = idx + 1,
                            media = media,
                            onClick = { onOpenAddonMedia(media) }
                        )
                    }
                }
            }
        }

        // 6. Stremio-style Vertical 2:3 Poster Carousels
        val homeCarousels = uiState.editorialCarousels
            .filter { it.addonItems.isNotEmpty() }
            .take(4)
        if (homeCarousels.isNotEmpty()) {
            items(
                items = homeCarousels,
                key = { "home_carousel_${it.key}" },
                contentType = { "poster_rail" }
            ) { carousel ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BlendSectionHeader(
                        title = carousel.title,
                        badgeText = "4K · STREMIO",
                        badgeColor = ElectricBlue,
                        actionLabel = "Explorar",
                        onAction = onOpenMoviesAndSeries
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = carousel.addonItems.take(16),
                            key = { idx, item -> "hc_${carousel.key}_${idx}_${item.type}_${item.id}" },
                            contentType = { _, _ -> "home_poster" }
                        ) { _, media ->
                            StremioHomePosterCard(
                                media = media,
                                onClick = { onOpenAddonMedia(media) }
                            )
                        }
                    }
                }
            }
        } else if (uiState.addonCatalogItems.isNotEmpty()) {
            item(key = "home_addon_fallback_rail", contentType = "poster_rail") {
                BlendSectionHeader(
                    title = "Catálogo Películas y Series",
                    badgeText = "HD · 4K",
                    badgeColor = PrimeCyan,
                    actionLabel = "Ver todo",
                    onAction = onOpenMoviesAndSeries
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(
                        items = uiState.addonCatalogItems.take(16),
                        key = { idx, item -> "haf_${idx}_${item.type}_${item.id}" },
                        contentType = { _, _ -> "home_poster" }
                    ) { _, media ->
                        StremioHomePosterCard(
                            media = media,
                            onClick = { onOpenAddonMedia(media) }
                        )
                    }
                }
            }
        }

        // Empty State Onboarding
        if (uiState.totalChannelCount == 0 && uiState.addonCatalogItems.isEmpty()) {
            item(key = "home_empty_onboarding") {
                EmptyLibraryOnboardingCard(
                    onImportUrl = onOpenPlaylists,
                    onImportFile = onQuickImportFile,
                    onOpenAddons = onOpenMoviesAndSeries
                )
            }
        } else {
            // 7. Xuper TV Live Channels Fast Zapping Rail
            if (uiState.featuredChannels.isNotEmpty()) {
                item(key = "home_featured_live", contentType = "rail") {
                    BlendSectionHeader(
                        title = "TV en vivo destacada",
                        badgeText = "EN VIVO",
                        badgeColor = CrimsonRed,
                        actionLabel = "Todos (${uiState.totalChannelCount})",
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
                                modifier = Modifier.width(216.dp)
                            )
                        }
                    }
                }
            }

            if (uiState.watchHistory.isNotEmpty()) {
                item(key = "home_recent_live", contentType = "rail") {
                    BlendSectionHeader(
                        title = "Canales vistos recientemente",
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
                item(key = "home_favorites", contentType = "rail") {
                    BlendSectionHeader(
                        title = "Mi lista de favoritos",
                        badgeText = "${uiState.favoriteChannels.size}",
                        badgeColor = GoldBadge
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
private fun CinemaBlendHeroBanner(
    heroVodProgress: VodWatchProgress?,
    heroAddonItem: AddonMediaItem?,
    hasChannels: Boolean,
    featuredChannel: ChannelWithEpg?,
    totalChannels: Int,
    totalPlaylists: Int,
    addonCount: Int,
    onResumeHero: (VodWatchProgress) -> Unit,
    onOpenHeroAddon: (AddonMediaItem) -> Unit,
    onPlayFeatured: (Channel) -> Unit,
    onOpenMovies: () -> Unit,
    onImportPlaylist: () -> Unit,
    onImportLocalFile: () -> Unit
) {
    val isTvMode = LocalTvMode.current
    val context = LocalContext.current
    val backdropUrl = when {
        heroVodProgress != null -> heroVodProgress.backgroundUrl.ifBlank { heroVodProgress.posterUrl }
        heroAddonItem != null -> heroAddonItem.backgroundUrl.ifBlank { heroAddonItem.posterUrl }
        else -> ""
    }
    val heroRequest = remember(context, backdropUrl, isTvMode) {
        if (backdropUrl.isNotBlank()) {
            ImageRequest.Builder(context)
                .data(backdropUrl)
                .size(if (isTvMode) 720 else 1080, if (isTvMode) 405 else 608)
                .crossfade(false)
                .build()
        } else null
    }
    val horizontalVignette = remember {
        Brush.horizontalGradient(
            colors = listOf(
                ObsidianBlack.copy(alpha = 0.96f),
                ObsidianBlack.copy(alpha = 0.65f),
                Color.Transparent
            )
        )
    }
    val verticalVignette = remember {
        Brush.verticalGradient(
            colors = listOf(
                ObsidianBlack.copy(alpha = 0.30f),
                Color.Transparent,
                ObsidianBlack.copy(alpha = 0.72f),
                ObsidianBlack
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isTvMode) 256.dp else 276.dp)
            .background(MidnightNavy)
    ) {
        if (heroRequest != null) {
            AsyncImage(
                model = heroRequest,
                contentDescription = "Destacado VortexTV",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.img_hero_banner),
                contentDescription = "Fondo de transmisión VortexTV",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Cached edge-to-edge vignettes (zero allocations, zero blur, 60fps on TV)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(horizontalVignette)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(verticalVignette)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            when {
                heroVodProgress != null -> {
                    val epLabel = if (heroVodProgress.mediaType == "series" && heroVodProgress.episodeSeason > 0) {
                        " • T${heroVodProgress.episodeSeason}:E${heroVodProgress.episodeNumber}"
                    } else ""
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        MicroTagBadge(text = "SEGUIR VIENDO", color = CrimsonRed)
                        MicroTagBadge(text = "HD · ALTA TASA", color = PrimeCyan)
                        Text(
                            text = "${formatVodTimeMs(heroVodProgress.positionMs)}$epLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Text(
                        text = heroVodProgress.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (heroVodProgress.durationMs > 0L) {
                        LinearProgressIndicator(
                            progress = { heroVodProgress.progressFraction.coerceIn(0.03f, 1f) },
                            color = PrimeCyan,
                            trackColor = Color.White.copy(alpha = 0.25f),
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onResumeHero(heroVodProgress) },
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusOutline(RoundedCornerShape(10.dp))
                                .testTag("hero_play_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = ObsidianBlack
                            )
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reanudar", fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = onOpenMovies,
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusOutline(RoundedCornerShape(10.dp)),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianBlack.copy(alpha = 0.45f),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Catálogo")
                        }
                    }
                }

                heroAddonItem != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        MicroTagBadge(
                            text = if (heroAddonItem.type == "series") "SERIE" else "PELÍCULA",
                            color = CrimsonRed
                        )
                        MicroTagBadge(text = "4K · HD", color = PrimeCyan)
                        if (heroAddonItem.releaseInfo.isNotBlank()) {
                            Text(
                                text = heroAddonItem.releaseInfo,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                    Text(
                        text = heroAddonItem.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (heroAddonItem.description.isNotBlank()) {
                        Text(
                            text = heroAddonItem.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(0.82f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onOpenHeroAddon(heroAddonItem) },
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusOutline(RoundedCornerShape(10.dp))
                                .testTag("hero_play_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = ObsidianBlack
                            )
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reproducir", fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = onOpenMovies,
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusOutline(RoundedCornerShape(10.dp)),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianBlack.copy(alpha = 0.45f),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Explorar ($addonCount)")
                        }
                    }
                }

                hasChannels && featuredChannel != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        LivePillBadge(text = "EN VIVO")
                        MicroTagBadge(text = "HD · ALTA TASA", color = PrimeCyan)
                        Text(
                            text = "$totalChannels canales • $totalPlaylists listas",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ChannelLogoBox(
                            logoUrl = featuredChannel.channel.logoUrl,
                            channelName = featuredChannel.channel.name,
                            size = 52.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = featuredChannel.channel.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = featuredChannel.currentProgram?.title
                                    ?: "${featuredChannel.channel.category.displayName} • ${featuredChannel.channel.rawGroupTitle}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onPlayFeatured(featuredChannel.channel) },
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusOutline(RoundedCornerShape(10.dp))
                                .testTag("hero_play_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = ObsidianBlack
                            )
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Ver ahora", fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = onOpenMovies,
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusOutline(RoundedCornerShape(10.dp)),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianBlack.copy(alpha = 0.45f),
                                contentColor = ElectricBlueBright
                            )
                        ) {
                            Icon(Icons.Filled.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Addons")
                        }
                    }
                }

                else -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MicroTagBadge(text = "HD · 4K", color = PrimeCyan)
                        MicroTagBadge(text = "TV & CINE", color = ElectricBlue)
                    }
                    Text(
                        text = stringResource(R.string.hero_title_empty),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onImportPlaylist,
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusOutline(RoundedCornerShape(10.dp))
                                .testTag("empty_import_url_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = ObsidianBlack
                            )
                        ) {
                            Icon(Icons.Filled.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_import_playlist), fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = onImportLocalFile,
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusOutline(RoundedCornerShape(10.dp))
                                .testTag("empty_import_file_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianBlack.copy(alpha = 0.45f),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Archivo M3U")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DisneyStyleHubTile(
    hub: StudioHubSpec,
    metaText: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .width(126.dp)
            .height(68.dp)
            .clip(shape)
            .tvFocusOutline(shape)
            .clickable(onClick = onClick)
            .testTag("home_hub_${hub.id}"),
        shape = shape,
        color = ElevatedNavy,
        border = BorderStroke(1.dp, hub.accentColor.copy(alpha = 0.42f))
    ) {
        val hubBrush = remember(hub.startColor, hub.endColor) {
            Brush.linearGradient(listOf(hub.startColor, hub.endColor))
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(hubBrush)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = hub.icon,
                contentDescription = null,
                tint = hub.accentColor.copy(alpha = 0.25f),
                modifier = Modifier
                    .size(44.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 8.dp, y = 8.dp)
            )
            Column(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = hub.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = hub.accentColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun NetflixTop10PosterCard(
    rank: Int,
    media: AddonMediaItem,
    onClick: () -> Unit
) {
    val posterShape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .width(146.dp)
            .height(176.dp)
            .clip(posterShape)
            .tvFocusOutline(posterShape)
            .clickable(onClick = onClick)
            .testTag("home_top10_${rank}_${media.id}")
    ) {
        Text(
            text = "$rank",
            fontSize = 86.sp,
            fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = 0.16f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-2).dp, y = 8.dp)
        )
        Box(
            modifier = Modifier
                .width(110.dp)
                .aspectRatio(2f / 3f)
                .align(Alignment.CenterEnd)
                .clip(posterShape)
                .background(ElevatedNavy),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (media.type == "series") Icons.Filled.Tv else Icons.Filled.Movie,
                contentDescription = null,
                tint = ElectricBlue.copy(alpha = 0.45f),
                modifier = Modifier.size(28.dp)
            )
            val context = LocalContext.current
            val posterRequest = remember(context, media.posterUrl) {
                if (media.posterUrl.isNotBlank()) {
                    ImageRequest.Builder(context)
                        .data(media.posterUrl)
                        .size(220, 330)
                        .crossfade(false)
                        .build()
                } else null
            }
            if (posterRequest != null) {
                AsyncImage(
                    model = posterRequest,
                    contentDescription = media.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Surface(
                color = ObsidianBlack.copy(alpha = 0.8f),
                shape = RoundedCornerShape(5.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
            ) {
                Text(
                    text = "HD",
                    style = MaterialTheme.typography.labelSmall,
                    color = PrimeCyan,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactAccountStrip(
    phoneAccount: PhoneAccountProfile?,
    moviesSeriesCount: Int,
    addonCount: Int,
    onOpenAccount: () -> Unit,
    onOpenMovies: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val acctShape = RoundedCornerShape(14.dp)
        Surface(
            modifier = Modifier
                .weight(1.15f)
                .tvFocusOutline(acctShape)
                .clip(acctShape)
                .clickable(onClick = onOpenAccount)
                .testTag("home_phone_account_button"),
            shape = acctShape,
            color = ElevatedNavy,
            border = BorderStroke(
                1.dp,
                if (phoneAccount != null) PrimeCyan.copy(alpha = 0.48f) else CrimsonRed.copy(alpha = 0.5f)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PhoneAndroid,
                    contentDescription = null,
                    tint = if (phoneAccount != null) PrimeCyan else CrimsonRed,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = phoneAccount?.phoneE164 ?: "Iniciar sesión / Registrarse",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (phoneAccount != null) {
                            "${phoneAccount.savedPlaylistsCount} listas • ${phoneAccount.savedAddonsCount} addons • ${phoneAccount.linkedScreensCount}/${phoneAccount.maxScreensAllowed}"
                        } else {
                            "Guarda listas y addons en ${PhoneAccountProfile.MAX_SCREENS} pantallas"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val catShape = RoundedCornerShape(14.dp)
        Surface(
            modifier = Modifier
                .weight(0.85f)
                .tvFocusOutline(catShape)
                .clip(catShape)
                .clickable(onClick = onOpenMovies)
                .testTag("home_movies_series_card"),
            shape = catShape,
            color = ElevatedNavy,
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Extension,
                    contentDescription = null,
                    tint = ElectricBlue,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Addons & VOD",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$addonCount addons • $moviesSeriesCount M3U",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricBlueBright,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StremioHomePosterCard(
    media: AddonMediaItem,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .width(126.dp)
            .clip(cardShape)
            .tvFocusOutline(cardShape)
            .clickable(onClick = onClick)
            .testTag("home_poster_${media.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(cardShape)
                .background(ElevatedNavy),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (media.type == "series") Icons.Filled.Tv else Icons.Filled.Movie,
                contentDescription = null,
                tint = ElectricBlue.copy(alpha = 0.45f),
                modifier = Modifier.size(30.dp)
            )
            val context = LocalContext.current
            val posterRequest = remember(context, media.posterUrl) {
                if (media.posterUrl.isNotBlank()) {
                    ImageRequest.Builder(context)
                        .data(media.posterUrl)
                        .size(240, 360)
                        .crossfade(false)
                        .build()
                } else null
            }
            if (posterRequest != null) {
                AsyncImage(
                    model = posterRequest,
                    contentDescription = media.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (media.releaseInfo.isNotBlank()) {
                Surface(
                    color = ObsidianBlack.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = media.releaseInfo.take(4),
                        style = MaterialTheme.typography.labelSmall,
                        color = PrimeCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Text(
            text = media.title,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun EmptyLibraryOnboardingCard(
    onImportUrl: () -> Unit,
    onImportFile: () -> Unit,
    onOpenAddons: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MidnightNavy),
        border = BorderStroke(1.dp, DisneyBlue.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_channels),
                contentDescription = "Sin listas importadas",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
            Text(
                text = "Tu centro de streaming HD / 4K",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Agrega addons de Stremio/Nuvio para cine y series, o importa tus listas M3U para TV en vivo y deportes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenAddons,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .tvFocusOutline(RoundedCornerShape(10.dp)),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = ObsidianBlack
                    )
                ) {
                    Text("Addons", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onImportUrl,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .tvFocusOutline(RoundedCornerShape(10.dp)),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, PrimeCyan.copy(alpha = 0.7f))
                ) {
                    Text("URL M3U", color = PrimeCyan)
                }
                OutlinedButton(
                    onClick = onImportFile,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .tvFocusOutline(RoundedCornerShape(10.dp)),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NavyOutline)
                ) {
                    Text("Archivo")
                }
            }
        }
    }
}

@Composable
private fun BlendSectionHeader(
    title: String,
    badgeText: String? = null,
    badgeColor: Color = PrimeCyan,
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
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeText != null) {
                MicroTagBadge(text = badgeText, color = badgeColor)
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                modifier = Modifier.tvFocusOutline(RoundedCornerShape(10.dp))
            ) {
                Text(actionLabel, color = PrimeCyan)
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = PrimeCyan,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun MicroTagBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.2f),
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun RecentChannelPill(
    channel: Channel,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val pillShape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .width(196.dp)
            .tvFocusOutline(pillShape)
            .clip(pillShape)
            .clickable(onClick = onClick),
        shape = pillShape,
        color = if (isActive) HighlightNavy else ElevatedNavy,
        border = BorderStroke(1.dp, if (isActive) PrimeCyan else NavyOutline)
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
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = channel.category.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = PrimeCyan,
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
