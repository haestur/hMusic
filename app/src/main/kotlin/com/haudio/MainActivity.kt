package com.haudio

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.haudio.core.designsystem.components.HAudioNavItem
import com.haudio.core.designsystem.components.HAudioNavigationBar
import com.haudio.core.designsystem.components.HAudioNavigationRail
import com.haudio.core.designsystem.components.HAudioTopBar
import com.haudio.core.designsystem.components.LocalHazeState
import com.haudio.core.designsystem.components.computeAdaptiveSpec
import com.haudio.core.designsystem.theme.HAudioTheme
import com.haudio.core.designsystem.theme.LocalIsDarkTheme
import com.haudio.core.model.TrackSortOrder
import com.haudio.feature.analyzer.AnalyzerRoute
import com.haudio.feature.analyzer.AnalyzerViewModel
import com.haudio.feature.dsp.EqualizerRoute
import com.haudio.feature.library.AlbumDetailRoute
import com.haudio.feature.library.AlbumDetailViewModel
import com.haudio.feature.library.FoldersRoute
import com.haudio.feature.library.LibraryRoute
import com.haudio.feature.library.LibraryUiIntent
import com.haudio.feature.library.LibraryViewModel
import com.haudio.feature.library.PlaylistDetailRoute
import com.haudio.feature.library.PlaylistDetailViewModel
import com.haudio.feature.library.PlaylistsRoute
import com.haudio.feature.library.SearchRoute
import com.haudio.feature.library.SourcesRoute
import com.haudio.feature.player.MiniPlayerBar
import com.haudio.feature.player.PlayerRoute
import com.haudio.feature.player.PlayerUiIntent
import com.haudio.feature.player.PlayerViewModel
import com.haudio.feature.settings.SettingsRoute
import com.haudio.feature.tageditor.TagEditorRoute
import com.haudio.feature.tageditor.TagEditorViewModel
import com.haudio.navigation.MainTab
import dagger.hilt.android.AndroidEntryPoint
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

private object AppRoutes {
    const val ALBUM_DETAIL = "album_detail/{${AlbumDetailViewModel.ARG_ALBUM_ID}}"
    const val PLAYLIST_DETAIL = "playlist_detail/{${PlaylistDetailViewModel.ARG_PLAYLIST_ID}}"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val PLAYER = "player"
    const val EQUALIZER = "equalizer"
    const val ANALYZER = "analyzer?${AnalyzerViewModel.ARG_TRACK_ID}={${AnalyzerViewModel.ARG_TRACK_ID}}"
    const val TAG_EDITOR =
        "tageditor?${TagEditorViewModel.ARG_TRACK_ID}={${TagEditorViewModel.ARG_TRACK_ID}}&" +
            "${TagEditorViewModel.ARG_ALBUM_ID}={${TagEditorViewModel.ARG_ALBUM_ID}}"

    fun albumDetail(albumId: String): String = "album_detail/$albumId"
    fun playlistDetail(playlistId: Long): String = "playlist_detail/$playlistId"
    fun analyzer(trackId: String): String =
        "analyzer?${AnalyzerViewModel.ARG_TRACK_ID}=${Uri.encode(trackId)}"

    fun tagEditorTrack(trackId: String): String =
        "tageditor?${TagEditorViewModel.ARG_TRACK_ID}=${Uri.encode(trackId)}&" +
            "${TagEditorViewModel.ARG_ALBUM_ID}="

    fun tagEditorAlbum(albumId: String): String =
        "tageditor?${TagEditorViewModel.ARG_TRACK_ID}=&" +
            "${TagEditorViewModel.ARG_ALBUM_ID}=${Uri.encode(albumId)}"
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        setContent {
            val mainViewModel: MainViewModel = hiltViewModel()
            val preferences by mainViewModel.preferences.collectAsStateWithLifecycle()

            HAudioTheme(
                themeMode = preferences.themeMode,
                amoledBlack = preferences.amoledBlack,
                accentPalette = preferences.accentPalette,
                visualStyle = preferences.visualStyle,
            ) {
                val isDarkTheme = LocalIsDarkTheme.current
                val view = LocalView.current

                DisposableEffect(isDarkTheme, view) {
                    enableEdgeToEdge(
                        statusBarStyle = if (isDarkTheme) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(
                                AndroidColor.TRANSPARENT,
                                AndroidColor.TRANSPARENT,
                            )
                        },
                        navigationBarStyle = if (isDarkTheme) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(
                                AndroidColor.TRANSPARENT,
                                AndroidColor.TRANSPARENT,
                            )
                        },
                    )
                    if (!view.isInEditMode) {
                        WindowCompat.getInsetsController(window, view).apply {
                            isAppearanceLightStatusBars = !isDarkTheme
                            isAppearanceLightNavigationBars = !isDarkTheme
                        }
                    }
                    onDispose {}
                }

                HAudioAppRoot()
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@Composable
fun HAudioAppRoot(
    modifier: Modifier = Modifier,
    playerViewModel: PlayerViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val hazeState = remember { HazeState() }
    val density = LocalDensity.current

    val isTopLevelRoute = MainTab.entries.any { it.route == currentRoute }
    val showBottomNavigation = isTopLevelRoute
    val showMiniPlayer = currentRoute != AppRoutes.PLAYER &&
        currentRoute != AppRoutes.SETTINGS &&
        currentRoute != AppRoutes.EQUALIZER &&
        currentRoute != AppRoutes.ANALYZER &&
        currentRoute != AppRoutes.TAG_EDITOR &&
        playerState.playbackState.currentTrack != null

    val currentTab = MainTab.entries.firstOrNull { it.route == currentRoute } ?: MainTab.LIBRARY
    val statusTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var bottomOverlayHeightPx by remember { mutableIntStateOf(0) }
    val measuredBottomDp = with(density) { bottomOverlayHeightPx.toDp() }
    val effectiveBottomPadding = if (showMiniPlayer || showBottomNavigation) {
        if (bottomOverlayHeightPx > 0) measuredBottomDp else navBottomPadding
    } else {
        0.dp
    }

    val topLevelContentPadding = PaddingValues(
        top = statusTopPadding + 64.dp,
        bottom = effectiveBottomPadding,
    )

    CompositionLocalProvider(LocalHazeState provides hazeState) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val adaptiveSpec = computeAdaptiveSpec(
                    maxWidth = maxWidth,
                    maxHeight = maxHeight,
                )
                val showSideRail = isTopLevelRoute && adaptiveSpec.useSideNavigationRail
                val showBottomNavBar = isTopLevelRoute && !adaptiveSpec.useSideNavigationRail
                val navItems = MainTab.entries.map { tab ->
                    val label = stringResource(tab.labelResId())
                    val selected = currentDestination?.hierarchy?.any {
                        it.route == tab.route
                    } == true
                    HAudioNavItem(
                        label = label,
                        icon = tab.icon(),
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    if (showSideRail) {
                        HAudioNavigationRail(items = navItems)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = MainTab.LIBRARY.route,
                            modifier = Modifier
                                .fillMaxSize()
                                .hazeSource(state = hazeState),
                ) {
                    composable(route = MainTab.LIBRARY.route) {
                        LibraryRoute(
                            onAlbumClick = { albumId ->
                                navController.navigate(AppRoutes.albumDetail(albumId))
                            },
                            onAnalyzeTrack = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onEditTags = { track ->
                                navController.navigate(AppRoutes.tagEditorTrack(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onShowSignalPath = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            topContentPadding = topLevelContentPadding,
                        )
                    }

                    composable(route = MainTab.FOLDERS.route) {
                        FoldersRoute(
                            onAnalyzeTrack = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onEditTags = { track ->
                                navController.navigate(AppRoutes.tagEditorTrack(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onShowSignalPath = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            topContentPadding = topLevelContentPadding,
                        )
                    }

                    composable(route = MainTab.PLAYLISTS.route) {
                        PlaylistsRoute(
                            onPlaylistClick = { playlistId ->
                                navController.navigate(AppRoutes.playlistDetail(playlistId))
                            },
                            topContentPadding = topLevelContentPadding,
                        )
                    }

                    composable(route = MainTab.SOURCES.route) {
                        SourcesRoute(
                            topContentPadding = topLevelContentPadding,
                        )
                    }

                    composable(
                        route = AppRoutes.ALBUM_DETAIL,
                        arguments = listOf(
                            navArgument(AlbumDetailViewModel.ARG_ALBUM_ID) {
                                type = NavType.StringType
                            },
                        ),
                    ) {
                        AlbumDetailRoute(
                            onBackClick = { navController.popBackStack() },
                            onAnalyzeTrack = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onEditTags = { track ->
                                navController.navigate(AppRoutes.tagEditorTrack(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onShowSignalPath = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onBatchEditTagsClick = { albumId ->
                                navController.navigate(AppRoutes.tagEditorAlbum(albumId)) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }

                    composable(
                        route = AppRoutes.PLAYLIST_DETAIL,
                        arguments = listOf(
                            navArgument(PlaylistDetailViewModel.ARG_PLAYLIST_ID) {
                                type = NavType.LongType
                            },
                        ),
                    ) {
                        PlaylistDetailRoute(
                            onBackClick = { navController.popBackStack() },
                            onAnalyzeTrack = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onEditTags = { track ->
                                navController.navigate(AppRoutes.tagEditorTrack(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onShowSignalPath = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            bottomOverlayPadding = effectiveBottomPadding,
                        )
                    }

                    composable(route = AppRoutes.SEARCH) {
                        SearchRoute(
                            onBackClick = { navController.popBackStack() },
                            onAlbumClick = { albumId ->
                                navController.navigate(AppRoutes.albumDetail(albumId))
                            },
                            onAnalyzeTrack = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onEditTags = { track ->
                                navController.navigate(AppRoutes.tagEditorTrack(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onShowSignalPath = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }

                    composable(route = AppRoutes.SETTINGS) {
                        SettingsRoute(
                            appVersionName = BuildConfig.VERSION_NAME,
                            appVersionCode = BuildConfig.VERSION_CODE,
                            onBackClick = { navController.popBackStack() },
                            onManageFoldersClick = {
                                navController.navigate(MainTab.FOLDERS.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onOpenEqualizerClick = {
                                navController.navigate(AppRoutes.EQUALIZER) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }

                    composable(route = AppRoutes.EQUALIZER) {
                        EqualizerRoute(
                            onBackClick = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = AppRoutes.ANALYZER,
                        arguments = listOf(
                            navArgument(AnalyzerViewModel.ARG_TRACK_ID) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                    ) {
                        AnalyzerRoute(
                            onBackClick = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = AppRoutes.TAG_EDITOR,
                        arguments = listOf(
                            navArgument(TagEditorViewModel.ARG_TRACK_ID) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument(TagEditorViewModel.ARG_ALBUM_ID) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                    ) {
                        TagEditorRoute(
                            onBackClick = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = AppRoutes.PLAYER,
                        enterTransition = { slideInVertically { it } },
                        exitTransition = { slideOutVertically { it } },
                        popEnterTransition = { slideInVertically { it } },
                        popExitTransition = { slideOutVertically { it } },
                    ) {
                        PlayerRoute(
                            onCollapseClick = { navController.popBackStack() },
                            onEqualizerClick = {
                                navController.navigate(AppRoutes.EQUALIZER) {
                                    launchSingleTop = true
                                }
                            },
                            onSignalPathClick = { track ->
                                navController.navigate(AppRoutes.analyzer(track.id)) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }
                }

                if (isTopLevelRoute) {
                    val activeEntry = navBackStackEntry
                    HAudioTopBar(
                        title = stringResource(currentTab.labelResId()),
                        modifier = Modifier.align(Alignment.TopCenter),
                        actions = {
                            if (currentTab == MainTab.LIBRARY && activeEntry != null) {
                                val libraryViewModel: LibraryViewModel = hiltViewModel(activeEntry)
                                val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
                                LibraryOverflowMenu(
                                    currentSortOrder = libraryState.sortOrder,
                                    onRescanClick = {
                                        libraryViewModel.onIntent(LibraryUiIntent.TriggerScan)
                                    },
                                    onSelectSortOrder = { order ->
                                        libraryViewModel.onIntent(LibraryUiIntent.UpdateSortOrder(order))
                                    },
                                )
                            }

                            IconButton(
                                onClick = {
                                    navController.navigate(AppRoutes.SEARCH) {
                                        launchSingleTop = true
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Поиск",
                                )
                            }

                            IconButton(
                                onClick = {
                                    navController.navigate(AppRoutes.SETTINGS) {
                                        launchSingleTop = true
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Настройки",
                                )
                            }
                        },
                    )
                }

                if (showMiniPlayer || showBottomNavBar) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .onSizeChanged { bottomOverlayHeightPx = it.height },
                    ) {
                        if (showMiniPlayer) {
                            val miniModifier = if (showBottomNavBar) {
                                Modifier
                            } else {
                                Modifier.navigationBarsPadding()
                            }
                            MiniPlayerBar(
                                playbackState = playerState.playbackState,
                                onTogglePlayPause = {
                                    playerViewModel.onIntent(PlayerUiIntent.TogglePlayPause)
                                },
                                onSkipNext = {
                                    playerViewModel.onIntent(PlayerUiIntent.SkipNext)
                                },
                                onExpandPlayer = {
                                    navController.navigate(AppRoutes.PLAYER) {
                                        launchSingleTop = true
                                    }
                                },
                                modifier = miniModifier,
                            )
                        }

                        if (showBottomNavBar) {
                            HAudioNavigationBar(items = navItems)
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
private fun LibraryOverflowMenu(
    currentSortOrder: TrackSortOrder,
    onRescanClick: () -> Unit,
    onSelectSortOrder: (TrackSortOrder) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Действия библиотеки",
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("Пересканировать библиотеку") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                    )
                },
                onClick = {
                    expanded = false
                    onRescanClick()
                },
            )
            HorizontalDivider()
            TrackSortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = sortOrderTitle(order),
                            color = if (order == currentSortOrder) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                    trailingIcon = if (order == currentSortOrder) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelectSortOrder(order)
                    },
                )
            }
        }
    }
}

private fun sortOrderTitle(order: TrackSortOrder): String = when (order) {
    TrackSortOrder.TITLE -> "Сортировка: по названию"
    TrackSortOrder.ARTIST -> "Сортировка: по исполнителю"
    TrackSortOrder.ALBUM -> "Сортировка: по альбому"
    TrackSortOrder.DATE_ADDED -> "Сортировка: сначала новые"
}

@StringRes
private fun MainTab.labelResId(): Int = when (this) {
    MainTab.LIBRARY -> R.string.tab_library
    MainTab.FOLDERS -> R.string.tab_folders
    MainTab.PLAYLISTS -> R.string.tab_playlists
    MainTab.SOURCES -> R.string.tab_sources
}

private fun MainTab.icon(): ImageVector = when (this) {
    MainTab.LIBRARY -> Icons.Rounded.LibraryMusic
    MainTab.FOLDERS -> Icons.Rounded.Folder
    MainTab.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
    MainTab.SOURCES -> Icons.Rounded.Dns
}
