package com.streamcore.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.streamcore.app.ui.player.PlayerScreen
import com.streamcore.app.ui.screens.DetailsScreen
import com.streamcore.app.ui.screens.ExtensionsScreen
import com.streamcore.app.ui.screens.FindScreen
import com.streamcore.app.ui.screens.HomeScreen
import com.streamcore.app.ui.screens.LiveTvScreen
import com.streamcore.app.ui.screens.LibraryScreen
import com.streamcore.app.ui.screens.MeScreen
import com.streamcore.app.ui.screens.SearchScreen
import com.streamcore.app.ui.screens.SettingsScreen
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary

object Routes {
    const val HOME = "home"
    const val FIND = "find"
    const val TV = "tv"
    const val DOWNLOAD = "download"
    const val ME = "me"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val EXTENSIONS = "extensions"
    const val SETTINGS = "settings"

    const val DETAILS_ROUTE = "details?addonId={addonId}&mediaUrl={mediaUrl}"
    const val PLAYER_ROUTE =
        "player?addonId={addonId}&episodeData={episodeData}&title={title}" +
            "&mediaUrl={mediaUrl}&season={season}&episode={episode}&offlineUri={offlineUri}"

    fun details(addonId: String, mediaUrl: String): String =
        "details?addonId=${Uri.encode(addonId)}&mediaUrl=${Uri.encode(mediaUrl)}"

    fun player(
        addonId: String,
        episodeData: String,
        title: String,
        mediaUrl: String = "",
        season: Int = 0,
        episode: Int = 0,
        offlineUri: String = "",
    ): String =
        "player?addonId=${Uri.encode(addonId)}&episodeData=${Uri.encode(episodeData)}" +
            "&title=${Uri.encode(title)}&mediaUrl=${Uri.encode(mediaUrl)}" +
            "&season=$season&episode=$episode&offlineUri=${Uri.encode(offlineUri)}"
}

private data class BottomDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val BottomDestinations = listOf(
    BottomDestination(Routes.HOME, "Home", Icons.Filled.Home),
    BottomDestination(Routes.FIND, "Find", Icons.Filled.Search),
    BottomDestination(Routes.TV, "TV", Icons.Filled.Tv),
    BottomDestination(Routes.DOWNLOAD, "Download", Icons.Filled.Download),
    BottomDestination(Routes.ME, "Me", Icons.Filled.Person),
)

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val topLevelRoutes = setOf(
        Routes.HOME,
        Routes.FIND,
        Routes.TV,
        Routes.DOWNLOAD,
        Routes.ME,
    )
    val showBottomBar = currentRoute in topLevelRoutes

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = OledBackground,
        contentColor = TextPrimary,
        bottomBar = {
            if (showBottomBar) {
                StreamCoreBottomBar(
                    currentRoute = currentRoute,
                    onNavigate = { route -> navigateToTab(route) },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenDetails = { addonId, mediaUrl ->
                        navController.navigate(Routes.details(addonId, mediaUrl))
                    },
                    onPlay = { playAddonId, playMediaUrl, playTitle ->
                        navController.navigate(
                            Routes.player(
                                addonId = playAddonId,
                                episodeData = "",
                                title = playTitle,
                                mediaUrl = playMediaUrl,
                            ),
                        )
                    },
                    onOpenExtensions = { navigateToTab(Routes.EXTENSIONS) },
                )
            }

            composable(Routes.FIND) {
                FindScreen(
                    onOpenDetails = { addonId, mediaUrl ->
                        navController.navigate(Routes.details(addonId, mediaUrl))
                    },
                )
            }

            composable(Routes.TV) {
                LiveTvScreen(
                    onOpenDetails = { addonId, mediaUrl ->
                        navController.navigate(Routes.details(addonId, mediaUrl))
                    },
                )
            }

            composable(Routes.DOWNLOAD) {
                LibraryScreen(
                    onOpenDetails = { addonId, mediaUrl ->
                        navController.navigate(Routes.details(addonId, mediaUrl))
                    },
                    onPlayDownload = { download ->
                        val uri = download.localUri.orEmpty()
                        if (uri.isNotBlank()) {
                            navController.navigate(
                                Routes.player(
                                    addonId = "",
                                    episodeData = "",
                                    title = download.title,
                                    offlineUri = uri,
                                ),
                            )
                        }
                    },
                )
            }

            composable(Routes.ME) {
                MeScreen(
                    onOpenSettings = { navigateToTab(Routes.SETTINGS) },
                    onOpenExtensions = { navigateToTab(Routes.EXTENSIONS) },
                )
            }

            composable(Routes.EXTENSIONS) {
                ExtensionsScreen()
            }

            composable(Routes.SETTINGS) {
                SettingsScreen()
            }

            composable(
                route = Routes.DETAILS_ROUTE,
                arguments = listOf(
                    navArgument("addonId") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("mediaUrl") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                val addonId = entry.arguments?.getString("addonId").orEmpty()
                val mediaUrl = entry.arguments?.getString("mediaUrl").orEmpty()
                DetailsScreen(
                    addonId = addonId,
                    mediaUrl = mediaUrl,
                    onBack = { navController.popBackStack() },
                    onPlay = { playAddonId, playEpisodeData, playTitle, playMediaUrl, playSeason, playEpisode ->
                        navController.navigate(
                            Routes.player(
                                addonId = playAddonId,
                                episodeData = playEpisodeData,
                                title = playTitle,
                                mediaUrl = playMediaUrl,
                                season = playSeason,
                                episode = playEpisode,
                            ),
                        )
                    },
                )
            }

            composable(
                route = Routes.PLAYER_ROUTE,
                arguments = listOf(
                    navArgument("addonId") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("episodeData") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("title") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("mediaUrl") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("season") {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    navArgument("episode") {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    navArgument("offlineUri") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                val addonId = entry.arguments?.getString("addonId").orEmpty()
                val episodeData = entry.arguments?.getString("episodeData").orEmpty()
                val title = entry.arguments?.getString("title").orEmpty()
                val mediaUrl = entry.arguments?.getString("mediaUrl").orEmpty()
                val season = entry.arguments?.getInt("season") ?: 0
                val episode = entry.arguments?.getInt("episode") ?: 0
                val offlineUri = entry.arguments?.getString("offlineUri").orEmpty()
                PlayerScreen(
                    addonId = addonId,
                    episodeData = episodeData,
                    title = title,
                    onBack = { navController.popBackStack() },
                    mediaUrl = mediaUrl,
                    season = season,
                    episode = episode,
                    offlineUri = offlineUri,
                )
            }
        }
    }
}

@Composable
private fun StreamCoreBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
) {
    NavigationBar(
        containerColor = GlassSurface.copy(alpha = 0.98f),
        contentColor = TextPrimary,
        tonalElevation = 0.dp,
    ) {
        BottomDestinations.forEach { destination ->
            NavigationBarItem(
                selected = currentRoute == destination.route,
                onClick = { onNavigate(destination.route) },
                icon = {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = destination.label,
                    )
                },
                label = {
                    Text(
                        text = destination.label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.White,
                    selectedTextColor = CyanHighlight,
                    indicatorColor = PrimaryAccent.copy(alpha = 0.3f),
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary,
                ),
            )
        }
    }
}
