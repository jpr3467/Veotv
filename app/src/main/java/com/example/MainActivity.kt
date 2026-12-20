package com.example

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.cloud.CloudSyncStatus
import com.example.data.cloud.FirebaseAvailability
import com.example.model.StreamCategory
import com.example.ui.AppDestination
import com.example.ui.MainViewModel
import com.example.ui.components.ChannelInfoBottomSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.LocalTvMode
import com.example.ui.components.PhoneAccountDialog
import com.example.ui.components.TvPointerController
import com.example.ui.components.TvPointerOverlay
import com.example.ui.components.VortexSplashOverlay
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.EpgScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveChannelsScreen
import com.example.ui.screens.MoviesAndSeriesScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.VodDetailScreen
import com.example.ui.screens.signOutFromAccount
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.HighlightNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PrimeCyan
import com.example.ui.theme.VortexTVTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var tvPointerController: TvPointerController? = null
    @Volatile
    private var isPlayerFullscreenActive: Boolean = false
    @Volatile
    private var isSplashShowing: Boolean = true
    @Volatile
    private var hasWindowFocusFlag: Boolean = true

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvDevice = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val pointerController = TvPointerController(isTvDevice = isTvDevice)
        tvPointerController = pointerController

        setContent {
            CompositionLocalProvider(LocalTvMode provides isTvDevice) {
                VortexTVTheme {
                    val windowSizeClass = calculateWindowSizeClass(this)
                    val isWide = (windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact) || isTvDevice
                    val density = LocalDensity.current.density
                    var showSplash by rememberSaveable { mutableStateOf(true) }
                    LaunchedEffect(Unit) {
                        if (showSplash) {
                            isSplashShowing = true
                            delay(if (isTvDevice) 420L else 780L)
                            showSplash = false
                            isSplashShowing = false
                        } else {
                            isSplashShowing = false
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { sz ->
                                pointerController.updateBounds(sz.width, sz.height, density)
                            }
                    ) {
                        AppContent(
                            isWideLayout = isWide,
                            tvPointerController = pointerController,
                            onPlayerFullscreenChanged = { fs ->
                                isPlayerFullscreenActive = fs
                                if (fs) pointerController.stopMovement()
                            }
                        )
                        AnimatedVisibility(
                            visible = showSplash,
                            enter = fadeIn(animationSpec = tween(if (isTvDevice) 90 else 150)),
                            exit = fadeOut(animationSpec = tween(if (isTvDevice) 160 else 260))
                        ) {
                            VortexSplashOverlay(isTvDevice = isTvDevice)
                        }
                        if (isTvDevice) {
                            TvPointerOverlay(
                                controller = pointerController,
                                isHiddenTemporarily = showSplash || isPlayerFullscreenActive
                            )
                        }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val controller = tvPointerController
        if (controller != null && controller.isTvDevice) {
            val isImeVisible = runCatching {
                ViewCompat.getRootWindowInsets(window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }.getOrDefault(false)
            val bypass = isSplashShowing || isPlayerFullscreenActive || isImeVisible || !hasWindowFocusFlag
            if (controller.onDispatchKeyEvent(event, window.decorView, bypass)) {
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        hasWindowFocusFlag = hasFocus
        if (!hasFocus) {
            tvPointerController?.stopMovement()
        }
    }

    override fun onPause() {
        tvPointerController?.stopMovement()
        super.onPause()
    }

    override fun onDestroy() {
        tvPointerController?.release()
        tvPointerController = null
        super.onDestroy()
    }
}

@Composable
fun AppContent(
    isWideLayout: Boolean,
    tvPointerController: TvPointerController? = null,
    onPlayerFullscreenChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val isFirebaseReady = remember(context) { FirebaseAvailability.isReady(context) }
    var currentUser by remember {
        mutableStateOf(
            if (isFirebaseReady) runCatching { Firebase.auth.currentUser }.getOrNull() else null
        )
    }
    var isLocalMode by rememberSaveable(isFirebaseReady) { mutableStateOf(!isFirebaseReady) }

    DisposableEffect(isFirebaseReady) {
        if (!isFirebaseReady) {
            return@DisposableEffect onDispose {}
        }
        val auth = runCatching { Firebase.auth }.getOrNull()
            ?: return@DisposableEffect onDispose {}
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
            if (firebaseAuth.currentUser != null) {
                isLocalMode = false
            }
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null && !isLocalMode) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = if (isFirebaseReady) runCatching { Firebase.auth.currentUser }.getOrNull() else null
            },
            onContinueLocal = {
                isLocalMode = true
            }
        )
    } else {
        val uid = user?.uid.orEmpty()
        val vmKey = uid.ifBlank { "local_guest" }
        key(vmKey) {
            val viewModel: MainViewModel = viewModel(
                key = vmKey,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = if (isFirebaseReady && uid.isNotBlank()) {
                            runCatching { app.getString(R.string.firestore_database_id) }.getOrDefault("")
                        } else ""
                        MainViewModel(
                            appContext = app.applicationContext,
                            databaseId = databaseId,
                            currentUserId = uid
                        )
                    }
                }
            )
            VortexTvApp(
                isWideLayout = isWideLayout,
                isSignedIn = user != null,
                isFirebaseReady = isFirebaseReady,
                userEmail = user?.email.orEmpty(),
                userDisplayName = user?.displayName.orEmpty(),
                onRequestGoogleSignIn = { isLocalMode = false },
                tvPointerController = tvPointerController,
                onPlayerFullscreenChanged = onPlayerFullscreenChanged,
                viewModel = viewModel
            )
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
    isSignedIn: Boolean,
    isFirebaseReady: Boolean,
    userEmail: String,
    userDisplayName: String,
    onRequestGoogleSignIn: () -> Unit,
    tvPointerController: TvPointerController? = null,
    onPlayerFullscreenChanged: (Boolean) -> Unit = {},
    viewModel: MainViewModel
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
    val isTvDevice = viewModel.playerController.isTvDevice

    var pendingFileCallback by remember { mutableStateOf<((Uri, String) -> Unit)?>(null) }
    var showPhoneAccountDialog by remember { mutableStateOf(false) }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    var pendingImportParams by remember { mutableStateOf<Pair<String, String>?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val json = pendingExportJson
        pendingExportJson = null
        if (uri != null && !json.isNullOrBlank()) {
            coroutineScope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("No se pudo escribir el archivo.")
                }.onSuccess {
                    snackbarHostState.showSnackbar("Respaldo guardado (.vortex) para tus pantallas.")
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.localizedMessage ?: "No se pudo guardar el respaldo.")
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val params = pendingImportParams
        pendingImportParams = null
        if (uri != null && params != null) {
            coroutineScope.launch {
                val rawJson = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        .orEmpty()
                }.getOrDefault("")
                if (rawJson.isBlank()) {
                    snackbarHostState.showSnackbar("El archivo seleccionado está vacío.")
                } else {
                    val res = viewModel.importPhoneBackupEnvelope(
                        envelopeJson = rawJson,
                        countryCode = params.first,
                        rawPhone = params.second
                    )
                    res.onSuccess { showPhoneAccountDialog = false }
                        .onFailure { err ->
                            snackbarHostState.showSnackbar(err.message ?: "No se pudo abrir el respaldo.")
                        }
                }
            }
        }
    }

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

    fun openMagnetExternally(magnetUri: String) {
        if (magnetUri.isBlank()) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(magnetUri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("No hay ninguna aplicación de torrents instalada para abrir el enlace magnet.")
            }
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
            NavDrawerMenuItem(AppDestination.MOVIES_SERIES, Icons.Filled.Movie, "nav_movies_series"),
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

    fun openChannelOrVod(channel: com.example.model.Channel) {
        if (viewModel.isVodChannel(channel)) {
            viewModel.openVodFromChannel(channel) {
                navController.navigate(AppDestination.VOD_DETAIL.route) {
                    launchSingleTop = true
                }
            }
        } else {
            viewModel.playChannel(channel) {
                navigateTo(AppDestination.PLAYER)
            }
        }
    }

    val isPlayerFullscreen = currentRoute == AppDestination.PLAYER.route && playerState.isFullscreen
    val isImmersiveRoute = currentRoute == AppDestination.PLAYER.route || currentRoute == AppDestination.VOD_DETAIL.route
    LaunchedEffect(isPlayerFullscreen) {
        onPlayerFullscreenChanged(isPlayerFullscreen)
    }
    val currentTitle = AppDestination.entries.firstOrNull { it.route == currentRoute }?.label ?: "VortexTV"
    val moviesSeriesTotal = maxOf(
        uiState.vodMoviesCount + uiState.vodSeriesCount,
        (uiState.categoryCounts[StreamCategory.PELICULAS] ?: 0) +
            (uiState.categoryCounts[StreamCategory.SERIES] ?: 0)
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isPlayerFullscreen,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MidnightNavy,
                drawerContentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(296.dp)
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
                                text = "IPTV M3U & Addons",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricBlue
                            )
                        }
                    }

                    // Account / Local Mode & Cloud Sync Card
                    Surface(
                        color = ElevatedNavy,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, NavyOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val phoneAcct = uiState.phoneAccount
                            if (isSignedIn) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = when (uiState.cloudSyncStatus) {
                                            CloudSyncStatus.Syncing -> Icons.Filled.CloudSync
                                            else -> Icons.Filled.CloudDone
                                        },
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (userDisplayName.isNotBlank()) {
                                            Text(
                                                text = userDisplayName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = userEmail.ifBlank { "Cuenta Google conectada" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                val syncLabel = when (val st = uiState.cloudSyncStatus) {
                                    CloudSyncStatus.Syncing -> "Sincronizando nube..."
                                    is CloudSyncStatus.Synced -> "Respaldado (${st.playlists} listas • ${st.addons} addons)"
                                    is CloudSyncStatus.Error -> "Sin conexión a nube"
                                    CloudSyncStatus.Idle -> "Nube lista"
                                }
                                Text(
                                    text = syncLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { viewModel.syncWithCloud(showFeedback = true) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("drawer_sync_cloud_button"),
                                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f))
                                    ) {
                                        Text("Sincronizar", style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            coroutineScope.launch { drawerState.close() }
                                            signOutFromAccount(
                                                credentialManager = CredentialManager.create(context),
                                                scope = coroutineScope,
                                                onBeforeSignOut = {
                                                    viewModel.playerController.stopPlayback()
                                                }
                                            )
                                        },
                                        modifier = Modifier.testTag("drawer_sign_out_button"),
                                        border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.5f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Logout,
                                            contentDescription = "Cerrar sesión",
                                            tint = CrimsonRed,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else if (phoneAcct != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PhoneAndroid,
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = phoneAcct.displayName,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = phoneAcct.phoneE164,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ElectricBlue,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = "${phoneAcct.savedPlaylistsCount} listas M3U • ${phoneAcct.savedAddonsCount} addons",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            coroutineScope.launch { drawerState.close() }
                                            showPhoneAccountDialog = true
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("drawer_phone_backup_button"),
                                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.55f))
                                    ) {
                                        Text("Respaldar", style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.signOutPhoneAccount() },
                                        modifier = Modifier.testTag("drawer_phone_sign_out_button"),
                                        border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.55f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Logout,
                                            contentDescription = "Cerrar sesión",
                                            tint = CrimsonRed,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Devices,
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Sin cuenta activa",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Regístrate con tu celular para no perder listas ni addons.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        coroutineScope.launch { drawerState.close() }
                                        showPhoneAccountDialog = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricBlue,
                                        contentColor = ObsidianBlack
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("drawer_phone_auth_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PhoneAndroid,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Iniciar sesión / Registrarse",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (isFirebaseReady) {
                                    OutlinedButton(
                                        onClick = {
                                            coroutineScope.launch { drawerState.close() }
                                            onRequestGoogleSignIn()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("drawer_connect_google_button"),
                                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Login,
                                            contentDescription = null,
                                            tint = ElectricBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Conectar Gmail", style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = NavyOutline,
                        modifier = Modifier.padding(vertical = 10.dp)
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
                                    AppDestination.LIVE_CHANNELS -> if (uiState.totalChannelCount > 0) {
                                        Text("${uiState.totalChannelCount}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    AppDestination.MOVIES_SERIES -> if (moviesSeriesTotal > 0 || uiState.addons.isNotEmpty()) {
                                        Text(
                                            text = if (moviesSeriesTotal > 0) "$moviesSeriesTotal" else "${uiState.addons.size} addons",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricBlue
                                        )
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
                if (!isPlayerFullscreen && !isImmersiveRoute) {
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
                            if (!isSignedIn) {
                                IconButton(
                                    onClick = { showPhoneAccountDialog = true },
                                    modifier = Modifier.testTag("top_phone_account_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AccountCircle,
                                        contentDescription = "Cuenta de celular",
                                        tint = if (uiState.phoneAccount != null) ElectricBlue else CrimsonRed
                                    )
                                }
                            }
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
                if (!isPlayerFullscreen && currentRoute != AppDestination.PLAYER.route) {
                    Column(modifier = Modifier.navigationBarsPadding()) {
                        if (playerState.activeChannel != null) {
                            MiniPlayerBar(
                                playerState = playerState,
                                onExpandPlayer = { navigateTo(AppDestination.PLAYER) },
                                onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                                onClosePlayer = { viewModel.playerController.stopPlayback() }
                            )
                        }
                        if (!isWideLayout && !isImmersiveRoute) {
                            val mobileItems = remember {
                                listOf(
                                    Triple(AppDestination.HOME, Icons.Filled.Home, "Inicio"),
                                    Triple(AppDestination.MOVIES_SERIES, Icons.Filled.Movie, "Catálogo"),
                                    Triple(AppDestination.LIVE_CHANNELS, Icons.Filled.LiveTv, "En Vivo"),
                                    Triple(AppDestination.SEARCH, Icons.Filled.Search, "Buscar"),
                                    Triple(AppDestination.PLAYLISTS, Icons.Filled.PlaylistPlay, "Listas")
                                )
                            }
                            NavigationBar(
                                containerColor = MidnightNavy.copy(alpha = 0.96f),
                                contentColor = Color.White,
                                tonalElevation = 0.dp
                            ) {
                                mobileItems.forEach { (dest, icon, shortLabel) ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTo(dest) },
                                        icon = {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = dest.label,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = shortLabel,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = Color.White,
                                            selectedTextColor = ElectricBlueBright,
                                            indicatorColor = ElectricBlue.copy(alpha = 0.28f),
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("bottom_nav_${dest.route}")
                                    )
                                }
                            }
                        }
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
                        contentColor = Color.White,
                        header = {
                            Image(
                                painter = painterResource(id = R.drawable.ic_vortextv_icon),
                                contentDescription = "VortexTV",
                                modifier = Modifier
                                    .padding(top = 6.dp, bottom = 4.dp)
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            drawerItems.forEach { item ->
                                val selected = currentRoute == item.destination.route
                                val shortLabel = when (item.destination) {
                                    AppDestination.MOVIES_SERIES -> "Catálogo"
                                    AppDestination.LIVE_CHANNELS -> "En Vivo"
                                    AppDestination.PLAYLISTS -> "Listas"
                                    else -> item.destination.label
                                }
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(item.destination) },
                                    icon = {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = item.destination.label,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = shortLabel,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = Color.White,
                                        selectedTextColor = ElectricBlueBright,
                                        indicatorColor = ElectricBlue.copy(alpha = 0.30f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("rail_nav_${item.destination.route}")
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f, fill = true))
                            if (isTvDevice && tvPointerController != null) {
                                val pointerOn = tvPointerController.isEnabled
                                NavigationRailItem(
                                    selected = pointerOn,
                                    onClick = { tvPointerController.toggleEnabled() },
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Filled.TouchApp,
                                            contentDescription = "Puntero TV",
                                            tint = if (pointerOn) PrimeCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "Puntero",
                                            maxLines = 1,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (pointerOn) PrimeCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = PrimeCyan,
                                        selectedTextColor = PrimeCyan,
                                        indicatorColor = PrimeCyan.copy(alpha = 0.22f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("rail_nav_tv_pointer")
                                )
                            }
                            if (!isSignedIn) {
                                NavigationRailItem(
                                    selected = false,
                                    onClick = { showPhoneAccountDialog = true },
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Filled.AccountCircle,
                                            contentDescription = "Cuenta",
                                            tint = if (uiState.phoneAccount != null) ElectricBlue else CrimsonRed,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "Cuenta",
                                            maxLines = 1,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier
                                        .padding(bottom = 8.dp)
                                        .testTag("rail_nav_account")
                                )
                            }
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppDestination.HOME.route,
                    enterTransition = {
                        if (isTvDevice) EnterTransition.None else fadeIn(animationSpec = tween(90))
                    },
                    exitTransition = {
                        if (isTvDevice) ExitTransition.None else fadeOut(animationSpec = tween(70))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    composable(AppDestination.HOME.route) {
                        HomeScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            isGoogleSignedIn = isSignedIn,
                            onPlayChannel = { channel -> openChannelOrVod(channel) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo,
                            onOpenCategory = { category ->
                                viewModel.selectCategory(category)
                                navigateTo(AppDestination.LIVE_CHANNELS)
                            },
                            onOpenMoviesAndSeries = { navigateTo(AppDestination.MOVIES_SERIES) },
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
                            onOpenHistory = { navigateTo(AppDestination.HISTORY) },
                            onOpenPhoneAuth = { showPhoneAccountDialog = true },
                            onResumeVod = { progress ->
                                viewModel.resumeVodFromProgress(
                                    progress = progress,
                                    onOpenDetail = {
                                        navController.navigate(AppDestination.VOD_DETAIL.route) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenPlayer = { navigateTo(AppDestination.PLAYER) }
                                )
                            },
                            onOpenAddonMedia = { media ->
                                viewModel.openVodFromAddon(media) {
                                    navController.navigate(AppDestination.VOD_DETAIL.route) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onRemoveVodProgress = viewModel::deleteVodWatchHistoryItem
                        )
                    }

                    composable(AppDestination.LIVE_CHANNELS.route) {
                        LiveChannelsScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onSelectCategory = viewModel::selectCategory,
                            onLoadMore = viewModel::loadMoreLiveChannels,
                            onPlayChannel = { channel -> openChannelOrVod(channel) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo,
                            onOpenPlaylists = { navigateTo(AppDestination.PLAYLISTS) }
                        )
                    }

                    composable(AppDestination.MOVIES_SERIES.route) {
                        MoviesAndSeriesScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onSelectFilter = viewModel::selectMoviesSeriesFilter,
                            onQueryChange = viewModel::updateMoviesSeriesQuery,
                            onLoadMoreVod = viewModel::loadMoreMoviesSeries,
                            onLoadMoreAddonCatalog = viewModel::loadMoreAddonCatalog,
                            onOpenVodChannel = { channel ->
                                viewModel.openVodFromChannel(channel) {
                                    navController.navigate(AppDestination.VOD_DETAIL.route) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onPlayLiveMatchChannel = { channel ->
                                viewModel.playChannel(channel) {
                                    navigateTo(AppDestination.PLAYER)
                                }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo,
                            onInstallAddon = viewModel::installAddon,
                            onToggleAddonEnabled = viewModel::toggleAddonEnabled,
                            onDeleteAddon = viewModel::deleteAddon,
                            onRefreshAddons = { viewModel.refreshAddonCatalogs(resetSkip = true) },
                            onOpenAddonMedia = { media ->
                                viewModel.openVodFromAddon(media) {
                                    navController.navigate(AppDestination.VOD_DETAIL.route) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onResumeProgress = { progress ->
                                viewModel.resumeVodFromProgress(
                                    progress = progress,
                                    onOpenDetail = {
                                        navController.navigate(AppDestination.VOD_DETAIL.route) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenPlayer = { navigateTo(AppDestination.PLAYER) }
                                )
                            },
                            onRemoveProgress = viewModel::deleteVodWatchHistoryItem,
                            onSaveTorrentBridge = viewModel::saveTorrentBridgeConfig
                        )
                    }

                    composable(AppDestination.VOD_DETAIL.route) {
                        VodDetailScreen(
                            vodState = uiState.vodDetail,
                            addons = uiState.addons,
                            torrentBridgeConfig = uiState.torrentBridgeConfig,
                            onBack = {
                                if (!navController.popBackStack()) {
                                    navigateTo(AppDestination.HOME)
                                }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onSelectSeason = viewModel::selectVodSeason,
                            onSelectEpisode = viewModel::loadVodEpisodeStreams,
                            onPlaySource = { source ->
                                viewModel.playVodSource(
                                    source = source,
                                    resumePositionMs = 0L,
                                    onNeedsBridgeOrMagnet = { src ->
                                        if (src.magnetUri.isNotBlank()) {
                                            openMagnetExternally(src.magnetUri)
                                        }
                                    },
                                    onOpenPlayer = { navigateTo(AppDestination.PLAYER) }
                                )
                            },
                            onResumeProgress = { progress ->
                                viewModel.resumeVodFromProgress(
                                    progress = progress,
                                    onOpenDetail = {},
                                    onOpenPlayer = { navigateTo(AppDestination.PLAYER) }
                                )
                            },
                            onOpenMagnet = ::openMagnetExternally,
                            onSaveTorrentBridge = viewModel::saveTorrentBridgeConfig,
                            onRefreshStreams = viewModel::refreshVodAddonStreams,
                            onInstallAddon = viewModel::installAddon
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
                            onPlayChannel = { channel -> openChannelOrVod(channel) },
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
                            onPlayChannel = { channel -> openChannelOrVod(channel) },
                            onClearHistory = viewModel::clearHistory,
                            onResumeVod = { progress ->
                                viewModel.resumeVodFromProgress(
                                    progress = progress,
                                    onOpenDetail = {
                                        navController.navigate(AppDestination.VOD_DETAIL.route) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenPlayer = { navigateTo(AppDestination.PLAYER) }
                                )
                            },
                            onDeleteVodItem = viewModel::deleteVodWatchHistoryItem,
                            onClearVodHistory = viewModel::clearVodWatchHistory
                        )
                    }

                    composable(AppDestination.SEARCH.route) {
                        SearchScreen(
                            uiState = uiState,
                            activeChannelId = playerState.activeChannel?.id,
                            onQueryChange = viewModel::updateSearchQuery,
                            onLoadMore = viewModel::loadMoreSearchResults,
                            onPlayChannel = { channel -> openChannelOrVod(channel) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo
                        )
                    }

                    composable(AppDestination.PLAYER.route) {
                        PlayerScreen(
                            playerController = viewModel.playerController,
                            playerState = playerState,
                            quickSwitcherChannels = uiState.quickSwitcherChannels,
                            isWideLayout = isWideLayout,
                            onBack = {
                                if (!navController.popBackStack()) {
                                    navigateTo(AppDestination.HOME)
                                }
                            },
                            onPlayChannel = { channel -> viewModel.playChannel(channel) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onShowChannelInfo = viewModel::showChannelInfo,
                            onSwitchVodSource = viewModel::switchVodSourceInPlayer,
                            onSelectVodEpisode = viewModel::playVodEpisodeInPlayer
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
            onPlay = { openChannelOrVod(info.channel) },
            onToggleFavorite = { viewModel.toggleFavorite(info.channel) }
        )
    }

    if (showPhoneAccountDialog) {
        PhoneAccountDialog(
            activeProfile = uiState.phoneAccount,
            onDismiss = { showPhoneAccountDialog = false },
            onRegister = viewModel::registerPhoneAccount,
            onSignIn = viewModel::signInPhoneAccount,
            onSignOut = viewModel::signOutPhoneAccount,
            onRequestExportBackup = {
                coroutineScope.launch {
                    viewModel.exportPhoneBackupEnvelope()
                        .onSuccess { json ->
                            pendingExportJson = json
                            val digits = uiState.phoneAccount?.phoneE164?.filter { it.isDigit() }.orEmpty().takeLast(6)
                            exportBackupLauncher.launch("vortextv_${digits}.vortex")
                        }
                        .onFailure { err ->
                            snackbarHostState.showSnackbar(err.message ?: "No se pudo generar el respaldo.")
                        }
                }
            },
            onRequestImportBackup = { cc, rawPhone ->
                pendingImportParams = Pair(cc, rawPhone)
                importBackupLauncher.launch(arrayOf("*/*"))
            },
            onRestoreSavedItems = viewModel::restorePhoneAccountSavedItems,
            onBuildWifiBackup = viewModel::exportPhoneBackupEnvelope,
            onReceiveFromWifi = viewModel::receivePhoneBackupFromWifi
        )
    }
}

private fun resolveFileName(context: Context, uri: Uri): String {
    var name = "lista.m3u"
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(idx) ?: name
            }
        }
    }
    return name
}
