package com.example

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.AppDestination
import com.example.ui.MainViewModel
import com.example.ui.components.ChannelInfoBottomSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.EpgScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveChannelsScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HighlightNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.VortexTVTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VortexTVTheme {
                val windowSizeClass = calculateWindowSizeClass(this)
                val isWide = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
                VortexTvApp(isWideLayout = isWide)
            }
        }
    }
}

private data class NavDrawerMenuItem(
    val destination: AppDestination,
    val icon: ImageVector,
    val testTag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VortexTvApp(
    isWideLayout: Boolean,
    viewModel: MainViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val selectedChannelInfo by viewModel.selectedChannelInfo.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AppDestination.HOME.route

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var pendingFileCallback by remember { mutableStateOf<((Uri, String) -> Unit)?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = resolveFileName(context, uri)
            val callback = pendingFileCallback
            pendingFileCallback = null
            if (callback != null) {
                callback(uri, fileName)
            } else {
                viewModel.importFromFile(
                    name = fileName.substringBeforeLast('.'),
                    uri = uri,
                    displayFileName = fileName,
                    epgUrl = null
                )
            }
        } else {
            pendingFileCallback = null
        }
    }

    LaunchedEffect(uiState.importFeedback.errorMessage, uiState.importFeedback.successMessage) {
        val msg = uiState.importFeedback.errorMessage ?: uiState.importFeedback.successMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    val drawerItems = remember {
        listOf(
            NavDrawerMenuItem(AppDestination.HOME, Icons.Filled.Home, "nav_home"),
            NavDrawerMenuItem(AppDestination.LIVE_CHANNELS, Icons.Filled.LiveTv, "nav_live"),
            NavDrawerMenuItem(AppDestination.EPG, Icons.Filled.CalendarMonth, "nav_epg"),
            NavDrawerMenuItem(AppDestination.FAVORITES, Icons.Filled.Favorite, "nav_favorites"),
            NavDrawerMenuItem(AppDestination.PLAYLISTS, Icons.Filled.PlaylistPlay, "nav_playlists"),
            NavDrawerMenuItem(AppDestination.HISTORY, Icons.Filled.History, "nav_history"),
            NavDrawerMenuItem(AppDestination.SEARCH, Icons.Filled.Search, "nav_search")
        )
    }

    fun navigateTo(destination: AppDestination) {
        navController.navigate(destination.route) {
            popUpTo(AppDestination.HOME.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val isPlayerFullscreen = currentRoute == AppDestination.PLAYER.route && playerState.isFullscreen
    val currentTitle = AppDestination.entries.firstOrNull { it.route == currentRoute }?.label ?: "VortexTV"

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isPlayerFullscreen,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MidnightNavy,
                drawerContentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(290.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 18.dp, horizontal = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_vortextv_icon),
                            contentDescription = "VortexTV",
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Column {
                            Text(
                                text = "VortexTV",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "IPTV M3U & HLS",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricBlue
                            )
                        }
                    }

                    HorizontalDivider(
                        color = NavyOutline,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )

                    drawerItems.forEach { item ->
                        val selected = currentRoute == item.destination.route
                        NavigationDrawerItem(
                            icon = {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = if (selected) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            label = {
                                Text(
                                    text = item.destination.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            badge = {
                                when (item.destination) {
                                    AppDestination.LIVE_CHANNELS -> if (uiState.allChannels.isNotEmpty()) {
                                        Text("${uiState.allChannels.size}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    AppDestination.FAVORITES -> if (uiState.favoriteChannels.isNotEmpty()) {
                                        Text("${uiState.favoriteChannels.size}", style = MaterialTheme.typography.labelSmall, color = CrimsonRed)
                                    }
                                    AppDestination.PLAYLISTS -> if (uiState.playlists.isNotEmpty()) {
                                        Text("${uiState.playlists.size}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    else -> Unit
                                }
                            },
                            selected = selected,
                            onClick = {
                                coroutineScope.launch { drawerState.close() }
                                navigateTo(item.destination)
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = HighlightNavy,
                                selectedTextColor = Color.White,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier
                                .padding(vertical = 2.dp)
                                .testTag(item.testTag)
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(ObsidianBlack, MidnightNavy.copy(alpha = 0.7f), ObsidianBlack)
                    )
                ),
            containerColor = ObsidianBlack,
            contentWindowInsets = if (isPlayerFullscreen) WindowInsets(0) else WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (!isPlayerFullscreen && currentRoute != AppDestination.PLAYER.route) {
                    CenterAlignedTopAppBar(
                        title = {
                            Text(
                                text = if (currentRoute == AppDestination.HOME.route) "VortexTV" else currentTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = { coroutineScope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("open_drawer_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Menu,
                                    contentDescription = stringResource(R.string.cd_open_drawer),
                                    tint = Color.White
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { navigateTo(AppDestination.SEARCH) },
                                modifier = Modifier.testTag("top_search_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = stringResource(R.string.nav_search),
                                    tint = ElectricBlue
                                )
                            }
                        },
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = ObsidianBlack.copy(alpha = 0.92f),
                            titleContentColor = Color.White
                        )
                    )
                }
            },
            bottomBar = {
                if (!isPlayerFullscreen && currentRoute != AppDestination.PLAYER.route && playerState.activeChannel != null) {
                    Box(modifier = Modifier.navigationBarsPadding()) {
                        MiniPlayerBar(
                            playerState = playerState,
                            onExpandPlayer = { navigateTo(AppDestination.PLAYER) },
                            onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                            onClosePlayer = { viewModel.playerController.stopPlayback() }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideLayout && !isPlayerFullscreen) {
                    NavigationRail(
                        containerColor = MidnightNavy,
                        contentColor = Color.White
                    ) {
                        Spacer(modifier = Modifier.height(8.dp))
                        drawerItems.forEach { item ->
                            val selected = currentRoute == item.destination.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(item.destination) },
                                icon = {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.destination.label
                                    )
                                },
                                label = { Text(item.destination.label, maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricBlue,
                                    selectedTextColor = ElectricBlue,
                                    indicatorColor = HighlightNavy,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppDestination.HOME.route,
                    enterTransition = { fadeIn() },
                    exitTransition = { fadeOut() },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    composable(AppDestination.HOME.route) {
                        HomeScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onPlayChannel = { channel ->
                                viewModel.playChannel(channel) {
                                    navigateTo(AppDestination.PLAYER)
                                }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo,
                            onOpenCategory = { category ->
                                viewModel.selectCategory(category)
                                navigateTo(AppDestination.LIVE_CHANNELS)
                            },
                            onOpenPlaylists = { navigateTo(AppDestination.PLAYLISTS) },
                            onQuickImportFile = {
                                pendingFileCallback = null
                                filePickerLauncher.launch(
                                    arrayOf(
                                        "audio/x-mpegurl",
                                        "application/x-mpegurl",
                                        "application/vnd.apple.mpegurl",
                                        "text/plain",
                                        "*/*"
                                    )
                                )
                            },
                            onOpenHistory = { navigateTo(AppDestination.HISTORY) }
                        )
                    }

                    composable(AppDestination.LIVE_CHANNELS.route) {
                        LiveChannelsScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onSelectCategory = viewModel::selectCategory,
                            onPlayChannel = { channel ->
                                viewModel.playChannel(channel) {
                                    navigateTo(AppDestination.PLAYER)
                                }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo,
                            onOpenPlaylists = { navigateTo(AppDestination.PLAYLISTS) }
                        )
                    }

                    composable(AppDestination.EPG.route) {
                        EpgScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onPlayChannel = { channel ->
                                viewModel.playChannel(channel) {
                                    navigateTo(AppDestination.PLAYER)
                                }
                            },
                            onRefreshEpg = viewModel::refreshEpg,
                            onOpenPlaylists = { navigateTo(AppDestination.PLAYLISTS) }
                        )
                    }

                    composable(AppDestination.FAVORITES.route) {
                        FavoritesScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onPlayChannel = { channel ->
                                viewModel.playChannel(channel) {
                                    navigateTo(AppDestination.PLAYER)
                                }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo
                        )
                    }

                    composable(AppDestination.PLAYLISTS.route) {
                        PlaylistsScreen(
                            uiState = uiState,
                            onImportUrl = viewModel::importFromUrl,
                            onRequestFilePicker = { onChosen ->
                                pendingFileCallback = onChosen
                                filePickerLauncher.launch(
                                    arrayOf(
                                        "audio/x-mpegurl",
                                        "application/x-mpegurl",
                                        "application/vnd.apple.mpegurl",
                                        "text/plain",
                                        "*/*"
                                    )
                                )
                            },
                            onImportFile = viewModel::importFromFile,
                            onEditPlaylist = viewModel::editPlaylist,
                            onRefreshPlaylist = viewModel::refreshPlaylist,
                            onToggleActive = viewModel::togglePlaylistActive,
                            onDeletePlaylist = viewModel::deletePlaylist
                        )
                    }

                    composable(AppDestination.HISTORY.route) {
                        HistoryScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onPlayChannel = { channel ->
                                viewModel.playChannel(channel) {
                                    navigateTo(AppDestination.PLAYER)
                                }
                            },
                            onClearHistory = viewModel::clearHistory
                        )
                    }

                    composable(AppDestination.SEARCH.route) {
                        SearchScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onQueryChange = viewModel::updateSearchQuery,
                            onPlayChannel = { channel ->
                                viewModel.playChannel(channel) {
                                    navigateTo(AppDestination.PLAYER)
                                }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo
                        )
                    }

                    composable(AppDestination.PLAYER.route) {
                        PlayerScreen(
                            playerController = viewModel.playerController,
                            playerState = playerState,
                            allChannels = uiState.allChannels,
                            isWideLayout = isWideLayout,
                            onBack = { navController.popBackStack() },
                            onPlayChannel = { channel ->
                                viewModel.playChannel(channel)
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo
                        )
                    }
                }
            }
        }
    }

    selectedChannelInfo?.let { info ->
        ChannelInfoBottomSheet(
            item = info,
            onDismiss = { viewModel.showChannelInfo(null) },
            onPlay = {
                viewModel.playChannel(info.channel) {
                    navigateTo(AppDestination.PLAYER)
                }
            },
            onToggleFavorite = { viewModel.toggleFavorite(info.channel) }
        )
    }
}

private fun resolveFileName(context: Context, uri: Uri): String {
    var name = "lista.m3u"
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && cursor.moveToFirst()) {
            name = cursor.getString(idx) ?: name
        }
    }
    return name
}
