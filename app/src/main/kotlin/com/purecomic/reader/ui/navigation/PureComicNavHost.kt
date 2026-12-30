package com.purecomic.reader.ui.navigation

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.purecomic.core.network.cookie.WebViewCookieBridge
import com.purecomic.reader.R
import com.purecomic.reader.ui.bookshelf.BookshelfScreen
import com.purecomic.reader.ui.cf.CloudflareChallengeCoordinator
import com.purecomic.reader.ui.cf.CloudflareVerifyDialog
import com.purecomic.reader.ui.common.AdaptiveGridCalculator
import com.purecomic.reader.ui.detail.DetailScreen
import com.purecomic.reader.ui.discover.DiscoverScreen
import com.purecomic.reader.ui.downloads.DownloadsScreen
import com.purecomic.feature.reader.ui.ReaderScreen
import com.purecomic.reader.ui.search.SearchScreen
import com.purecomic.reader.ui.settings.SettingsScreen
import com.purecomic.reader.ui.sources.DiagnosticsScreen
import com.purecomic.reader.ui.sources.SourcesScreen
import com.purecomic.reader.ui.theme.pureColors
import com.purecomic.reader.ui.wifi.WifiTransferScreen
import org.koin.compose.koinInject

enum class BottomNavTab(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    BOOKSHELF("bookshelf", R.string.tab_bookshelf, Icons.Outlined.Book),
    DISCOVER("discover", R.string.tab_discover, Icons.Outlined.Explore),
    SOURCES("sources", R.string.tab_sources, Icons.Outlined.Extension),
    SETTINGS("settings", R.string.tab_settings, Icons.Outlined.Settings),
}

private object Routes {
    const val SEARCH = "search"
    const val DOWNLOADS = "downloads"
    const val WIFI_TRANSFER = "wifi_transfer"
    const val DETAIL = "detail?sourceId={sourceId}&comicId={comicId}&title={title}"
    const val DIAGNOSTICS = "diagnostics?sourceId={sourceId}"
    const val READER_PLACEHOLDER =
        "reader_placeholder?workId={workId}&sourceId={sourceId}&comicId={comicId}&chapterPath={chapterPath}&chapterTitle={chapterTitle}"

    fun detail(sourceId: String, comicId: String, title: String): String =
        "detail?sourceId=${Uri.encode(sourceId)}&comicId=${Uri.encode(comicId)}&title=${Uri.encode(title)}"

    fun diagnostics(sourceId: String): String =
        "diagnostics?sourceId=${Uri.encode(sourceId)}"

    fun readerPlaceholder(
        workId: String,
        sourceId: String,
        comicId: String,
        chapterPath: String,
        chapterTitle: String,
    ): String = "reader_placeholder?workId=${Uri.encode(workId)}&sourceId=${Uri.encode(sourceId)}" +
        "&comicId=${Uri.encode(comicId)}&chapterPath=${Uri.encode(chapterPath)}&chapterTitle=${Uri.encode(chapterTitle)}"
}

@Composable
fun PureComicNavHost(
    cfCoordinator: CloudflareChallengeCoordinator = koinInject(),
    cookieBridge: WebViewCookieBridge = koinInject(),
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = BottomNavTab.entries.any { it.route == currentRoute }
    val activeCfRequest by cfCoordinator.activeRequest.collectAsStateWithLifecycle()

    val pure = MaterialTheme.pureColors

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = showBottomBar && maxWidth.value >= AdaptiveGridCalculator.NAV_RAIL_THRESHOLD_DP
        val navigateTab: (BottomNavTab) -> Unit = { tab ->
            navController.navigate(tab.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottomBar && !useNavRail) {
                    Column {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            thickness = 0.5.dp,
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                        ) {
                            BottomNavTab.entries.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTab(tab) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = pure.brandText,
                                        selectedTextColor = pure.brandText,
                                        indicatorColor = pure.brandSoft,
                                        unselectedIconColor = pure.textSecondary,
                                        unselectedTextColor = pure.textSecondary,
                                    ),
                                    icon = { Icon(imageVector = tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                    label = { Text(text = stringResource(tab.labelRes)) },
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        BottomNavTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTab(tab) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = pure.brandText,
                                    selectedTextColor = pure.brandText,
                                    indicatorColor = pure.brandSoft,
                                    unselectedIconColor = pure.textSecondary,
                                    unselectedTextColor = pure.textSecondary,
                                ),
                                icon = { Icon(imageVector = tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                label = { Text(text = stringResource(tab.labelRes)) },
                            )
                        }
                    }
                    VerticalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = 0.5.dp,
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = BottomNavTab.BOOKSHELF.route,
                        enterTransition = { fadeIn(animationSpec = tween(200)) },
                        exitTransition = { fadeOut(animationSpec = tween(200)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(200)) },
                        popExitTransition = { fadeOut(animationSpec = tween(200)) },
                    ) {
            composable(BottomNavTab.BOOKSHELF.route) {
                BookshelfScreen(
                    onOpenSearch = { navController.navigate(Routes.SEARCH) },
                    onOpenDownloads = { navController.navigate(Routes.DOWNLOADS) },
                    onOpenWifiTransfer = { navController.navigate(Routes.WIFI_TRANSFER) },
                    onOpenDetail = { sid, cid, title -> navController.navigate(Routes.detail(sid, cid, title)) },
                )
            }
            composable(BottomNavTab.DISCOVER.route) {
                DiscoverScreen(
                    onOpenSearch = { navController.navigate(Routes.SEARCH) },
                    onOpenDetail = { sid, cid, title -> navController.navigate(Routes.detail(sid, cid, title)) },
                )
            }
            composable(BottomNavTab.SOURCES.route) {
                SourcesScreen(
                    onOpenDiagnostics = { sid -> navController.navigate(Routes.diagnostics(sid)) },
                )
            }
            composable(BottomNavTab.SETTINGS.route) {
                SettingsScreen(
                    onOpenWifiTransfer = { navController.navigate(Routes.WIFI_TRANSFER) },
                    onOpenDownloads = { navController.navigate(Routes.DOWNLOADS) },
                )
            }
            composable(Routes.DOWNLOADS) {
                DownloadsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.WIFI_TRANSFER) {
                WifiTransferScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SEARCH) {
                SearchScreen(
                    onBack = { navController.popBackStack() },
                    onOpenDetail = { sid, cid, title -> navController.navigate(Routes.detail(sid, cid, title)) },
                )
            }
            composable(
                route = Routes.DETAIL,
                arguments = listOf(
                    navArgument("sourceId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("comicId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                val sid = entry.arguments?.getString("sourceId").orEmpty()
                val cid = entry.arguments?.getString("comicId").orEmpty()
                val title = entry.arguments?.getString("title").orEmpty()
                DetailScreen(
                    sourceId = sid,
                    comicId = cid,
                    initialTitle = title,
                    onBack = { navController.popBackStack() },
                    onOpenChapter = { workId, sId, cId, path, chTitle ->
                        navController.navigate(Routes.readerPlaceholder(workId, sId, cId, path, chTitle))
                    },
                )
            }
            composable(
                route = Routes.DIAGNOSTICS,
                arguments = listOf(
                    navArgument("sourceId") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                val sid = entry.arguments?.getString("sourceId").orEmpty()
                DiagnosticsScreen(
                    sourceId = sid,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = Routes.READER_PLACEHOLDER,
                arguments = listOf(
                    navArgument("workId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("sourceId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("comicId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("chapterPath") { type = NavType.StringType; defaultValue = "" },
                    navArgument("chapterTitle") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                        ReaderScreen(
                            workId = entry.arguments?.getString("workId").orEmpty(),
                            sourceId = entry.arguments?.getString("sourceId").orEmpty(),
                            comicId = entry.arguments?.getString("comicId").orEmpty(),
                            chapterPath = entry.arguments?.getString("chapterPath").orEmpty(),
                            chapterTitle = entry.arguments?.getString("chapterTitle").orEmpty(),
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
                }
            }
        }
    }

    activeCfRequest?.let { req ->
        CloudflareVerifyDialog(
            request = req,
            cookieBridge = cookieBridge,
            onDismiss = { verified -> cfCoordinator.completeVerification(verified) },
        )
    }
}
