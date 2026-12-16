package com.haudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.haudio.core.designsystem.theme.HAudioTheme
import com.haudio.feature.library.LibraryRoute
import com.haudio.navigation.MainTab
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HAudioTheme {
                HAudioAppRoot()
            }
        }
    }
}

@Composable
fun HAudioAppRoot(
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    val label = stringResource(tab.labelResId())
                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true

                    NavigationBarItem(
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
                        icon = {
                            Icon(
                                imageVector = tab.icon(),
                                contentDescription = label,
                            )
                        },
                        label = { Text(text = label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        val placeholderSubtitle = stringResource(R.string.tab_subtitle_placeholder)
        NavHost(
            navController = navController,
            startDestination = MainTab.LIBRARY.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            MainTab.entries.forEach { tab ->
                composable(route = tab.route) {
                    val tabTitle = stringResource(tab.labelResId())
                    LibraryRoute(
                        title = tabTitle,
                        subtitle = placeholderSubtitle,
                    )
                }
            }
        }
    }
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
