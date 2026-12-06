@file:kotlin.OptIn(ExperimentalMaterial3Api::class)

package com.theveloper.pixelplay.presentation.navigation

import androidx.compose.material3.ExperimentalMaterial3Api
import com.theveloper.pixelplay.presentation.screens.DelimiterConfigScreen
import com.theveloper.pixelplay.presentation.screens.MashupScreen
import com.theveloper.pixelplay.presentation.screens.WordDelimiterConfigScreen
import com.theveloper.pixelplay.presentation.screens.ArtistWhitelistConfigScreen
import com.theveloper.pixelplay.presentation.screens.EasterEggScreen
import com.theveloper.pixelplay.presentation.screens.DeviceCapabilitiesScreen
import com.theveloper.pixelplay.presentation.screens.ResearchLegalScreen
import com.theveloper.pixelplay.presentation.screens.ResearchNoticesScreen
import android.annotation.SuppressLint
import androidx.annotation.OptIn
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.theveloper.pixelplay.R
import androidx.compose.ui.unit.IntOffset
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.theveloper.pixelplay.data.preferences.LaunchTab
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.presentation.screens.AlbumDetailScreen
import com.theveloper.pixelplay.presentation.screens.AccountsScreen
import com.theveloper.pixelplay.presentation.screens.SourceMarketScreen
import com.theveloper.pixelplay.presentation.screens.ArtistDetailScreen
import com.theveloper.pixelplay.presentation.screens.ArtistHomepageScreen
import com.theveloper.pixelplay.presentation.screens.ArtistSettingsScreen
import com.theveloper.pixelplay.presentation.screens.DailyMixScreen
import com.theveloper.pixelplay.presentation.screens.DailyRecommendScreen
import com.theveloper.pixelplay.presentation.screens.AiMixScreen
import com.theveloper.pixelplay.presentation.screens.AiAssistantScreen
import com.theveloper.pixelplay.presentation.screens.DotDeviceSettingsScreen
import com.theveloper.pixelplay.presentation.screens.EditTransitionScreen
import com.theveloper.pixelplay.presentation.screens.ExperimentalSettingsScreen
import com.theveloper.pixelplay.presentation.screens.GenreDetailScreen
import com.theveloper.pixelplay.presentation.screens.NavBarCornerRadiusScreen
import com.theveloper.pixelplay.presentation.screens.PaletteStyleSettingsScreen
import com.theveloper.pixelplay.presentation.screens.PlayerProgressStyleSettingsScreen
import com.theveloper.pixelplay.presentation.screens.DownloadManagerScreen
import com.theveloper.pixelplay.presentation.screens.PluginCenterScreen
import com.theveloper.pixelplay.presentation.screens.PlaylistDetailScreen
import com.theveloper.pixelplay.presentation.screens.RecentlyPlayedScreen
import com.theveloper.pixelplay.presentation.screens.RadioScreen

import com.theveloper.pixelplay.presentation.screens.AboutScreen
import com.theveloper.pixelplay.presentation.screens.StatsScreen
import com.theveloper.pixelplay.presentation.annual.AnnualReportScreen
import com.theveloper.pixelplay.presentation.screens.SettingsCategoryScreen
import com.theveloper.pixelplay.presentation.screens.PlayerLyricsAppearanceScreen
import com.theveloper.pixelplay.presentation.screens.ToplistDetailScreen
import com.theveloper.pixelplay.presentation.screens.EqualizerScreen
import com.theveloper.pixelplay.presentation.screens.LxMusicScreen
import com.theveloper.pixelplay.presentation.viewmodel.PlaylistViewModel
import kotlinx.coroutines.flow.first
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.components.ScreenWrapper

import com.theveloper.pixelplay.presentation.netease.chat.ChatScreen
import com.theveloper.pixelplay.presentation.netease.chat.MessagesScreen
import com.theveloper.pixelplay.presentation.netease.dashboard.NeteaseDashboardScreen
import com.theveloper.pixelplay.presentation.qqmusic.dashboard.QqMusicDashboardScreen
import com.theveloper.pixelplay.presentation.navidrome.dashboard.NavidromeDashboardScreen
import com.theveloper.pixelplay.presentation.jellyfin.dashboard.JellyfinDashboardScreen
import com.theveloper.pixelplay.presentation.telegram.dashboard.TelegramDashboardScreen
import com.theveloper.pixelplay.presentation.components.BilibiliFavoritesScreen

import androidx.compose.foundation.layout.PaddingValues

@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@SuppressLint("UnrememberedGetBackStackEntry")
@Composable
fun AppNavigation(
    playerViewModel: PlayerViewModel,
    navController: NavHostController,
    userPreferencesRepository: UserPreferencesRepository,
    paddingValues: PaddingValues = PaddingValues(),
    onSearchBarActiveChange: (Boolean) -> Unit = {},
    onOpenSidebar: () -> Unit = {}
) {
    var startDestination by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        startDestination = userPreferencesRepository.launchTabFlow
            .first()
            .toRoute()
    }

    // MCP tools can ask the UI to open a settings category or a screen. This is a StateFlow so
    // a deep link received before Compose starts is still delivered.
    val mcpCommand by com.theveloper.pixelplay.data.mcp.McpUiCommandBus.pending
        .collectAsStateWithLifecycle()
    LaunchedEffect(mcpCommand) {
        val command = mcpCommand ?: return@LaunchedEffect
        when (command) {
            is com.theveloper.pixelplay.data.mcp.McpUiCommand.OpenSettings ->
                navController.navigate(Screen.SettingsCategory.createRoute(command.categoryId))
            is com.theveloper.pixelplay.data.mcp.McpUiCommand.OpenScreen ->
                navController.navigate(command.route)
        }
        com.theveloper.pixelplay.data.mcp.McpUiCommandBus.consume()
    }

    // 区分"进入主页"的方式：
    // - Tab 切换（Search/Library/Settings 等 Tab → Home）：保留滚动位置，不触发重载
    // - 从详情页/专辑等非 Tab 页面返回主页：递增 homeScrollToTopTrigger，主页回到顶部
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentNavRoute = navBackStackEntry?.destination?.route
    var previousRouteBeforeHome by remember { mutableStateOf<String?>(null) }
    var homeScrollToTopTrigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(currentNavRoute) {
        if (currentNavRoute == Screen.Home.route &&
            previousRouteBeforeHome != null &&
            previousRouteBeforeHome !in MainTabRoutes
        ) {
            homeScrollToTopTrigger++
        }
        previousRouteBeforeHome = currentNavRoute
    }

    startDestination?.let { initialRoute ->
        NavHost(
            navController = navController,
            startDestination = initialRoute,
            enterTransition = { aospSharedAxisEnter() },
            exitTransition = { aospSharedAxisExit() },
            popEnterTransition = { aospSharedAxisPopEnter() },
            popExitTransition = { aospSharedAxisPopExit() }
        ) {
            // Tab 路由: 占位背景，用于预测返回手势时露出正确的背景色（实际内容由 TabContentHost 渲染）
            composable(
                Screen.Home.route,
                enterTransition = { mainRootEnterTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = enterTransition()
                ) },
                exitTransition = { mainRootExitTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = exitTransition()
                ) },
                popEnterTransition = { mainRootEnterTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = popEnterTransition()
                ) },
                popExitTransition = { mainRootExitTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = popExitTransition()
                ) }
            ) {
                TabScreenContent(
                    route = Screen.Home.route,
                    paddingValues = paddingValues,
                    playerViewModel = playerViewModel,
                    navController = navController,
                    onOpenSidebar = onOpenSidebar,
                    homeScrollToTopTrigger = homeScrollToTopTrigger
                )
            }
            composable(
                Screen.Search.route,
                enterTransition = { mainRootEnterTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = enterTransition()
                ) },
                exitTransition = { mainRootExitTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = exitTransition()
                ) },
                popEnterTransition = { mainRootEnterTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = popEnterTransition()
                ) },
                popExitTransition = { mainRootExitTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = popExitTransition()
                ) }
            ) {
                TabScreenContent(
                    route = Screen.Search.route,
                    paddingValues = paddingValues,
                    playerViewModel = playerViewModel,
                    navController = navController,
                    onSearchBarActiveChange = onSearchBarActiveChange
                )
            }
            composable(
                Screen.Library.route,
                enterTransition = { mainRootEnterTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = enterTransition()
                ) },
                exitTransition = { mainRootExitTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = exitTransition()
                ) },
                popEnterTransition = { mainRootEnterTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = popEnterTransition()
                ) },
                popExitTransition = { mainRootExitTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = popExitTransition()
                ) }
            ) {
                TabScreenContent(
                    route = Screen.Library.route,
                    paddingValues = paddingValues,
                    playerViewModel = playerViewModel,
                    navController = navController
                )
            }
            composable(
                Screen.Settings.route,
                enterTransition = { mainRootEnterTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = enterTransition()
                ) },
                exitTransition = { mainRootExitTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = exitTransition()
                ) },
                popEnterTransition = { mainRootEnterTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = popEnterTransition()
                ) },
                popExitTransition = { mainRootExitTransition(
                    fromRoute = initialState.destination.route,
                    toRoute = targetState.destination.route,
                    fallback = popExitTransition()
                ) }
            ) {
                TabScreenContent(
                    route = Screen.Settings.route,
                    paddingValues = paddingValues,
                    playerViewModel = playerViewModel,
                    navController = navController
                )
            }
            composable(
                Screen.CloudMusicSettings.route
            ) {
                TabScreenContent(
                    route = Screen.CloudMusicSettings.route,
                    paddingValues = paddingValues,
                    playerViewModel = playerViewModel,
                    navController = navController
                )
            }
            composable(
                Screen.Accounts.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    AccountsScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenNeteaseDashboard = {
                            navController.navigateSafely(Screen.NeteaseDashboard.route)
                        },
                        onOpenQqMusicDashboard = {
                            navController.navigateSafely(Screen.QqMusicDashboard.route)
                        },
                        onOpenNavidromeDashboard = {
                            navController.navigateSafely(Screen.NavidromeDashboard.route)
                        },
                        onOpenJellyfinDashboard = {
                            navController.navigateSafely(Screen.JellyfinDashboard.route)
                        },
                        onOpenBilibiliDashboard = {
                            navController.navigateSafely(Screen.BilibiliFavorites.route)
                        },
                        onOpenKugouDashboard = {
                            navController.navigateSafely(Screen.KugouDashboard.route)
                        },
                        playerViewModel = playerViewModel
                    )
                }
            }
            composable(
                Screen.SourceMarket.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    SourceMarketScreen(
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                route = Screen.SettingsCategory.route,
                arguments = listOf(
                    navArgument("categoryId") { type = NavType.StringType },
                    navArgument("highlight") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                ),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val categoryId = backStackEntry.arguments?.getString("categoryId")
                    if (categoryId != null) {
                        SettingsCategoryScreen(
                            categoryId = categoryId,
                            navController = navController,
                            playerViewModel = playerViewModel,
                            settingsViewModel = hiltViewModel(),
                            statsViewModel = hiltViewModel(),
                            highlightSetting = backStackEntry.arguments?.getString("highlight"),
                            onBackClick = { navController.popBackStack() }
                        )
                    }
                }
            }
            composable(
                Screen.Equalizer.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    EqualizerScreen(
                        navController = navController,
                        playerViewModel = playerViewModel,
                        equalizerViewModel = hiltViewModel()
                    )
                }
            }
            composable(
                Screen.Stats.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    StatsScreen(
                        navController = navController
                    )
                }
            }
            composable(
                route = Screen.AnnualReport.route,
                arguments = listOf(navArgument("year") { type = NavType.IntType }),
            ) { backStackEntry ->
                AnnualReportScreen(
                    year = backStackEntry.arguments?.getInt("year") ?: java.time.Year.now().value,
                    onClose = { navController.popBackStack() }
                )
            }
            composable(
                Screen.About.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    AboutScreen(
                        navController = navController,
                        viewModel = playerViewModel,
                        onNavigationIconClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.RecentlyPlayed.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    RecentlyPlayedScreen(
                        playerViewModel = playerViewModel,
                        playlistViewModel = hiltViewModel(),
                        navController = navController
                    )
                }
            }
            composable(
                route = Screen.HomeFeedTracks.route,
                arguments = listOf(navArgument("section") { type = NavType.StringType }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    com.theveloper.pixelplay.presentation.screens.HomeFeedTracksScreen(
                        section = backStackEntry.arguments?.getString("section").orEmpty(),
                        playerViewModel = playerViewModel,
                        navController = navController,
                    )
                }
            }
            composable(
                Screen.DailyMixScreen.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    DailyMixScreen(
                        mainViewModel = hiltViewModel(),
                        playlistViewModel = hiltViewModel(),
                        playerViewModel = playerViewModel,
                        navController = navController,
                    )
                }
            }
            composable(
                Screen.DailyRecommendScreen.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    DailyRecommendScreen(
                        playerViewModel = playerViewModel,
                        navController = navController,
                    )
                }
            }
            composable(
                Screen.AiMixScreen.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    AiMixScreen(
                        mainViewModel = hiltViewModel(),
                        playlistViewModel = hiltViewModel(),
                        playerViewModel = playerViewModel,
                        navController = navController,
                    )
                }
            }
            composable(
                Screen.AiAssistant.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    AiAssistantScreen(
                        onBackClick = { navController.popBackStack() },
                        onNavigateToSettings = { category ->
                            navController.navigateSafely(Screen.SettingsCategory.createRoute(category.id))
                        },
                        playerViewModel = playerViewModel,
                        onOpenAlbum = { song ->
                            // 聊天结果只有专辑名；先查本地库，查不到再用网易云歌曲 id 反查真实专辑 id
                            val neteaseId = if (song.source.equals("wy", ignoreCase = true)) {
                                song.id.toLongOrNull()
                            } else null
                            playerViewModel.resolveChatAlbumId(song.albumName, neteaseId) { albumId ->
                                if (albumId != null && albumId > 0L) {
                                    navController.navigateSafely(Screen.AlbumDetail.createRoute(albumId))
                                } else {
                                    android.widget.Toast.makeText(
                                        navController.context,
                                        com.theveloper.pixelplay.R.string.album_not_found,
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    )
                }
            }
            composable(
                route = Screen.ResearchLegal.route,
                arguments = listOf(navArgument("consent") { type = NavType.BoolType; defaultValue = false }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val consentMode = backStackEntry.arguments?.getBoolean("consent") ?: false
                    ResearchLegalScreen(
                        consentMode = consentMode,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(
                route = Screen.ResearchNotices.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    ResearchNoticesScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(
                route = Screen.PlaylistDetail.route,
                arguments = listOf(navArgument("playlistId") { type = NavType.StringType }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val playlistId = backStackEntry.arguments?.getString("playlistId")
                    if (playlistId != null) {
                        PlaylistDetailScreen(
                            playlistId = playlistId,
                            onBackClick = { navController.popBackStack() },
                            onDeletePlayListClick = { /* playlist deletion */ },
                            playerViewModel = playerViewModel,
                            playlistViewModel = hiltViewModel(),
                            navController = navController
                        )
                    }
                }
            }
            // ⚡ 在线歌单复用上面的 playlist_detail 路由：通过「online_playlist:」伪 id 进入只读详情页
            composable(
                route = Screen.AlbumDetail.route,
                arguments = listOf(navArgument("albumId") { type = NavType.StringType }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val albumId = backStackEntry.arguments?.getString("albumId")
                    if (albumId != null) {
                        AlbumDetailScreen(
                            navController = navController,
                            playerViewModel = playerViewModel,
                            playlistViewModel = hiltViewModel(),
                            albumId = albumId
                        )
                    }
                }
            }
            composable(
                route = Screen.ArtistDetail.route,
                arguments = listOf(navArgument("artistId") { type = NavType.StringType }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val artistId = backStackEntry.arguments?.getString("artistId")
                    if (artistId != null) {
                        ArtistDetailScreen(
                            navController = navController,
                            playerViewModel = playerViewModel,
                            playlistViewModel = hiltViewModel(),
                            artistId = artistId
                        )
                    }
                }
            }
            // 网易云歌手主页
            composable(
                route = Screen.ArtistHomepage.route,
                arguments = listOf(navArgument("artistId") { type = NavType.LongType }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val artistId = backStackEntry.arguments?.getLong("artistId") ?: 0L
                    if (artistId > 0L) {
                        ArtistHomepageScreen(
                            artistId = artistId,
                            artistName = null,
                            artistAvatar = null,
                            navController = navController,
                            playerViewModel = playerViewModel
                        )
                    }
                }
            }
            composable(
                route = Screen.GenreDetail.route,
                arguments = listOf(navArgument("genreId") { type = NavType.StringType }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val genreId = backStackEntry.arguments?.getString("genreId")
                    if (genreId != null) {
                        GenreDetailScreen(
                            navController = navController,
                            playerViewModel = playerViewModel,
                            playlistViewModel = hiltViewModel(),
                            genreId = genreId
                        )
                    }
                }
            }
            composable(
                Screen.Experimental.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    ExperimentalSettingsScreen(
                        navController = navController,
                        playerViewModel = playerViewModel,
                        onNavigationIconClick = { navController.popBackStack() },
                        settingsViewModel = hiltViewModel()
                    )
                }
            }
            composable(
                Screen.PaletteStyle.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    PaletteStyleSettingsScreen(
                        playerViewModel = playerViewModel,
                        settingsViewModel = hiltViewModel(),
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.PlayerProgressStyle.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    PlayerProgressStyleSettingsScreen(
                        playerViewModel = playerViewModel,
                        settingsViewModel = hiltViewModel(),
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.PlayerLyricsAppearance.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    PlayerLyricsAppearanceScreen(
                        navController = navController,
                        playerViewModel = playerViewModel,
                        settingsViewModel = hiltViewModel(),
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.DownloadManager.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    DownloadManagerScreen(
                        playerViewModel = playerViewModel,
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.PluginCenter.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    PluginCenterScreen(
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.ArtistSettings.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    ArtistSettingsScreen(
                        navController = navController,
                        viewModel = hiltViewModel()
                    )
                }
            }
            composable(
                Screen.DelimiterConfig.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    DelimiterConfigScreen(
                        navController = navController,
                        viewModel = hiltViewModel()
                    )
                }
            }
            composable(
                Screen.WordDelimiterConfig.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    WordDelimiterConfigScreen(
                        navController = navController,
                        viewModel = hiltViewModel()
                    )
                }
            }
            composable(
                Screen.ArtistWhitelistConfig.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    ArtistWhitelistConfigScreen(
                        navController = navController,
                        viewModel = hiltViewModel()
                    )
                }
            }
            composable(
                Screen.EasterEgg.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    EasterEggScreen(
                        viewModel = playerViewModel,
                        onNavigationIconClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                route = Screen.EditTransition.route,
                arguments = listOf(navArgument("playlistId") { type = NavType.StringType }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val playlistId = backStackEntry.arguments?.getString("playlistId")
                    EditTransitionScreen(
                        navController = navController,
                        viewModel = hiltViewModel()
                    )
                }
            }
            composable(
                Screen.DJSpace.route,
            ) {
                // DJ 打碟台（KI-011）：此前是空占位；MashupScreen 早已实现，这里接上路由
                MashupScreen()
            }
            composable(
                Screen.NavBarCrRad.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    NavBarCornerRadiusScreen(
                        navController = navController,
                        settingsViewModel = hiltViewModel()
                    )
                }
            }
            composable(
                Screen.DeviceCapabilities.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    DeviceCapabilitiesScreen(
                        navController = navController,
                        viewModel = hiltViewModel(),
                        playerViewModel = playerViewModel
                    )
                }
            }
            composable(
                Screen.NeteaseDashboard.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    NeteaseDashboardScreen(
                        onBack = { navController.popBackStack() },
                        onNavigateToAccounts = {
                            navController.navigateSafely(Screen.Accounts.route)
                        }
                    )
                }
            }
            composable(
                Screen.Messages.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    MessagesScreen(
                        onBack = { navController.popBackStack() },
                        onOpenChat = { userId, name, avatar ->
                            navController.navigateSafely(Screen.Chat.createRoute(userId, name, avatar))
                        },
                        onGoLogin = { navController.navigateSafely(Screen.NeteaseDashboard.route) }
                    )
                }
            }
            composable(
                route = Screen.Chat.route,
                arguments = listOf(
                    navArgument("userId") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType; defaultValue = "" },
                    navArgument("avatar") { type = NavType.StringType; defaultValue = "" }
                ),
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    ChatScreen(
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = { albumId ->
                            // 私信里的专辑卡片：直接进专辑详情页。本地库没有这张专辑时，
                            // AlbumDetailViewModel 会自动回退到内置 NCM 接口 /api/v1/album/{id}。
                            if (albumId > 0L) {
                                navController.navigateSafely(Screen.AlbumDetail.createRoute(albumId))
                            }
                        }
                    )
                }
            }
            composable(
                Screen.BilibiliFavorites.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    BilibiliFavoritesScreen(
                        playerViewModel = playerViewModel,
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.QqMusicDashboard.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    QqMusicDashboardScreen(
                        onBack = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.NavidromeDashboard.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    NavidromeDashboardScreen(
                        onBack = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.JellyfinDashboard.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    JellyfinDashboardScreen(
                        onBack = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.KugouDashboard.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    com.theveloper.pixelplay.presentation.kugou.dashboard.KugouDashboardScreen(
                        onBack = { navController.popBackStack() },
                        onOpenPlaylist = { playlistId ->
                            navController.navigateSafely(Screen.PlaylistDetail.createRoute(playlistId))
                        }
                    )
                }
            }
            // ⚡ 听书（酷狗长音频）：书架 / 免费书库 / 搜索 / 专辑详情（章节播放）
            composable(
                Screen.Audiobook.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    com.theveloper.pixelplay.presentation.audiobook.AudiobookScreen(
                        onBack = { navController.popBackStack() },
                        onOpenLibrary = { navController.navigateSafely(Screen.AudiobookLibrary.route) },
                        onOpenSearch = { navController.navigateSafely(Screen.AudiobookSearch.route) },
                        onOpenAlbum = { album ->
                            navController.navigateSafely(
                                Screen.AudiobookAlbum.createRoute(
                                    albumId = album.id,
                                    title = album.name,
                                    coverUrl = album.coverUrl,
                                    author = album.author,
                                    chapterCount = album.chapterCount,
                                )
                            )
                        },
                    )
                }
            }
            composable(
                Screen.AudiobookLibrary.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    com.theveloper.pixelplay.presentation.audiobook.AudiobookLibraryScreen(
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = { album ->
                            navController.navigateSafely(
                                Screen.AudiobookAlbum.createRoute(
                                    albumId = album.id,
                                    title = album.name,
                                    coverUrl = album.coverUrl,
                                    author = album.author,
                                    chapterCount = album.chapterCount,
                                )
                            )
                        },
                    )
                }
            }
            composable(
                Screen.AudiobookSearch.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    com.theveloper.pixelplay.presentation.audiobook.AudiobookSearchScreen(
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = { album ->
                            navController.navigateSafely(
                                Screen.AudiobookAlbum.createRoute(
                                    albumId = album.id,
                                    title = album.name,
                                    coverUrl = album.coverUrl,
                                    author = album.author,
                                    chapterCount = album.chapterCount,
                                )
                            )
                        },
                    )
                }
            }
            composable(
                route = Screen.AudiobookAlbum.route,
                arguments = listOf(
                    navArgument("albumId") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("cover") { type = NavType.StringType; defaultValue = "" },
                    navArgument("author") { type = NavType.StringType; defaultValue = "" },
                    navArgument("count") { type = NavType.IntType; defaultValue = 0 },
                ),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    com.theveloper.pixelplay.presentation.audiobook.AudiobookAlbumScreen(
                        albumId = backStackEntry.arguments?.getString("albumId").orEmpty(),
                        albumTitle = backStackEntry.arguments?.getString("title").orEmpty(),
                        albumCoverUrl = backStackEntry.arguments?.getString("cover")
                            ?.takeIf { it.isNotBlank() },
                        albumAuthor = backStackEntry.arguments?.getString("author")
                            ?.takeIf { it.isNotBlank() },
                        albumChapterCount = backStackEntry.arguments?.getInt("count") ?: 0,
                        onBack = { navController.popBackStack() },
                        playerViewModel = playerViewModel,
                    )
                }
            }
            composable(
                Screen.DotDeviceSettings.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    DotDeviceSettingsScreen(
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
            composable(
                Screen.Radio.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    RadioScreen(
                        navController = navController,
                        playerViewModel = playerViewModel
                    )
                }
            }
            composable(
                route = Screen.ToplistDetail.route,
                arguments = listOf(navArgument("entryId") { type = NavType.StringType }),
            ) { backStackEntry ->
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    val entryId = backStackEntry.arguments?.getString("entryId")
                        ?: com.theveloper.pixelplay.data.toplist.ToplistCatalog.DEFAULT_TOPLIST_ID
                    ToplistDetailScreen(
                        entryId = entryId,
                        playerViewModel = playerViewModel,
                        navController = navController
                    )
                }
            }

        }
    }
}

private fun String.toRoute(): String = when (this) {
    LaunchTab.SEARCH -> Screen.Search.route
    LaunchTab.LIBRARY -> Screen.Library.route
    else -> Screen.Home.route
}

/** 底部导航栏 / 导航栏对应的 Tab 路由集合，用于区分"Tab 切换"与"从详情页返回主页"。 */
private val MainTabRoutes: Set<String> = setOf(
    Screen.Home.route,
    Screen.Search.route,
    Screen.Library.route,
    Screen.Settings.route
)

private enum class MainRootDirection {
    FORWARD,
    BACKWARD
}

// Base duration for bottom-nav switches at 1x — at 0.5x system scale = ~190 ms.
private const val BOTTOM_NAV_TRANSITION_DURATION = 380

// MD3 Expressive easing for bottom-nav switches
private val BottomNavEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private val MAIN_ROOT_TRANSITION_SPEC =
    tween<IntOffset>(durationMillis = BOTTOM_NAV_TRANSITION_DURATION, easing = BottomNavEasing)

private val MAIN_ROOT_FADE_SPEC =
    tween<Float>(durationMillis = BOTTOM_NAV_TRANSITION_DURATION / 2, easing = BottomNavEasing)

private fun mainRootDirection(
    fromRoute: String?,
    toRoute: String?
): MainRootDirection? {
    val fromIndex = mainRootRouteIndex(fromRoute) ?: return null
    val toIndex = mainRootRouteIndex(toRoute) ?: return null
    if (fromIndex == toIndex) return null
    return if (toIndex > fromIndex) MainRootDirection.FORWARD else MainRootDirection.BACKWARD
}

private fun mainRootEnterTransition(
    fromRoute: String?,
    toRoute: String?,
    fallback: EnterTransition
): EnterTransition = when (mainRootDirection(fromRoute, toRoute)) {
    MainRootDirection.FORWARD -> {
        slideInHorizontally(
            animationSpec = MAIN_ROOT_TRANSITION_SPEC,
            initialOffsetX = { (it * 0.5f).toInt() }
        ) + fadeIn(animationSpec = MAIN_ROOT_FADE_SPEC)
    }
    MainRootDirection.BACKWARD -> {
        slideInHorizontally(
            animationSpec = MAIN_ROOT_TRANSITION_SPEC,
            initialOffsetX = { -(it * 0.5f).toInt() }
        ) + fadeIn(animationSpec = MAIN_ROOT_FADE_SPEC)
    }
    null -> fallback
}

private fun mainRootExitTransition(
    fromRoute: String?,
    toRoute: String?,
    fallback: ExitTransition
): ExitTransition = when (mainRootDirection(fromRoute, toRoute)) {
    MainRootDirection.FORWARD -> {
        slideOutHorizontally(
            animationSpec = MAIN_ROOT_TRANSITION_SPEC,
            // ⚡ 整页滑出、不淡出：旧 Tab 提前淡出（原来 190ms 就透明、380ms 才销毁）会让
            //    屏幕像素与 haze 模糊源不一致 —— 界面已经消失，底栏/顶栏的模糊还挂着旧页
            //    内容直到转场结束（残影）。保持不透明并整页滑出屏幕，转场结束时正好离开
            //    组合，模糊源与屏幕全程一致，不会出现残影、也不会中断模糊。
            targetOffsetX = { -it }
        )
    }
    MainRootDirection.BACKWARD -> {
        slideOutHorizontally(
            animationSpec = MAIN_ROOT_TRANSITION_SPEC,
            targetOffsetX = { it }
        )
    }
    null -> fallback
}
