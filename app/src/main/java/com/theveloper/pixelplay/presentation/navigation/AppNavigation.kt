@file:kotlin.OptIn(ExperimentalMaterial3Api::class)

package com.theveloper.pixelplay.presentation.navigation

import androidx.compose.material3.ExperimentalMaterial3Api
import com.theveloper.pixelplay.presentation.screens.DelimiterConfigScreen
import com.theveloper.pixelplay.presentation.screens.MashupScreen
import com.theveloper.pixelplay.presentation.screens.WordDelimiterConfigScreen
import com.theveloper.pixelplay.presentation.screens.ArtistWhitelistConfigScreen
import com.theveloper.pixelplay.presentation.screens.EasterEggScreen
import com.theveloper.pixelplay.presentation.screens.AiSeparationsScreen
import com.theveloper.pixelplay.presentation.screens.CacheManagementScreen
import com.theveloper.pixelplay.presentation.screens.DeviceCapabilitiesScreen
import com.theveloper.pixelplay.presentation.screens.LogViewerScreen
import com.theveloper.pixelplay.presentation.screens.ResearchLegalScreen
import com.theveloper.pixelplay.presentation.screens.ResearchNoticesScreen
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.annotation.OptIn
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import com.theveloper.pixelplay.data.share.ShareLinkCodec
import com.theveloper.pixelplay.presentation.screens.AlbumDetailScreen
import com.theveloper.pixelplay.presentation.screens.AccountsScreen
import com.theveloper.pixelplay.presentation.screens.SourceMarketScreen
import com.theveloper.pixelplay.presentation.screens.ArtistDetailScreen
import com.theveloper.pixelplay.presentation.screens.ArtistHomepageScreen
import com.theveloper.pixelplay.presentation.screens.ArtistSettingsScreen
import com.theveloper.pixelplay.presentation.screens.DailyMixScreen
import com.theveloper.pixelplay.presentation.screens.DailyRecommendScreen
import com.theveloper.pixelplay.presentation.screens.AiMixScreen
import com.theveloper.pixelplay.presentation.screens.SmartMixScreen
import com.theveloper.pixelplay.presentation.bit.BitChatScreen
import com.theveloper.pixelplay.presentation.bit.BitExecutionOverlay
import com.theveloper.pixelplay.presentation.bit.BitExecutionState
import com.theveloper.pixelplay.presentation.bit.BitHostBridge
import com.theveloper.pixelplay.presentation.bit.BitSettingsScreen
import com.theveloper.pixelplay.presentation.bit.BitStageHost
import com.theveloper.pixelplay.presentation.bit.BitStageAnchors
import com.theveloper.pixelplay.presentation.bit.BitStageUiState
import com.theveloper.pixelplay.presentation.bit.LocalBitStageBottomInset
import com.theveloper.pixelplay.presentation.bit.bitExecutionBackdropScale
import com.theveloper.pixelplay.presentation.bit.rememberBitExecutionController
import com.theveloper.pixelplay.presentation.bit.rememberBitHost
import com.theveloper.pixelplay.data.bit.BitActionCategory
import com.theveloper.pixelplay.data.bit.BitStageController
import com.theveloper.pixelplay.data.bit.BitStepState
import com.theveloper.pixelplay.data.bit.BitTaskState
import com.theveloper.pixelplay.data.bit.BitUiIntent
import com.theveloper.pixelplay.data.bit.BitUiIntentBus
import com.theveloper.pixelplay.ui.components.BitMood
import com.theveloper.pixelplay.ui.components.rememberBitController
import com.theveloper.pixelplay.presentation.components.LocalMiniPlayerSlotHeight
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
import com.theveloper.pixelplay.presentation.transition.TransitionSettingsScreen
import com.theveloper.pixelplay.presentation.screens.PlayerLyricsAppearanceScreen
import com.theveloper.pixelplay.presentation.screens.ToplistDetailScreen
import com.theveloper.pixelplay.presentation.screens.EqualizerScreen
import com.theveloper.pixelplay.presentation.screens.LxMusicScreen
import com.theveloper.pixelplay.presentation.viewmodel.PlaylistViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.PlayerSheetState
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

    // ── Bit 智能体：进程级单例 + 真实桥接 + 无边框全屏执行层 ─────────────────────
    val bitHost = rememberBitHost()
    val bitStageHost = remember { BitStageHost() }
    val bitStageState by bitStageHost.state.collectAsStateWithLifecycle()
    val bitSessionState by bitHost.session.state.collectAsStateWithLifecycle()
    val bitStageInset = 0.dp
    val executionBitController = rememberBitController()
    val bitExecutionController = rememberBitExecutionController(
        bitController = executionBitController
    )
    val bitExecutionActive = bitExecutionController.isActive

    DisposableEffect(bitExecutionController, bitHost) {
        bitExecutionController.setExternalStop { bitHost.session.stop() }
        onDispose { bitExecutionController.setExternalStop(null) }
    }
    LaunchedEffect(
        bitStageState.visible,
        bitStageState.stepTitle,
        bitStageState.toolId,
        bitStageState.stepIndex,
        bitStageState.stepCount,
        bitStageState.stepState,
        bitStageState.summarizing,
        bitSessionState.taskState
    ) {
        when {
            bitStageState.visible -> {
                bitExecutionController.syncExternalStep(
                    stepText = bitStageStepText(bitStageState),
                    mood = bitStageMood(bitStageState),
                    isWriteOp = bitStageIsWriteOp(bitStageState.toolId)
                )
            }
            bitSessionState.taskState == BitTaskState.FINISHED &&
                (bitExecutionController.state is BitExecutionState.Running ||
                    bitExecutionController.state is BitExecutionState.ConfirmCancel) -> {
                bitExecutionController.syncExternalDone("已完成全部操作")
            }
            (bitSessionState.taskState == BitTaskState.STOPPED ||
                bitSessionState.taskState == BitTaskState.FAILED) &&
                (bitExecutionController.state is BitExecutionState.Running ||
                    bitExecutionController.state is BitExecutionState.ConfirmCancel) -> {
                bitExecutionController.syncExternalCancelled("已停止执行")
            }
            bitSessionState.taskState == BitTaskState.IDLE -> {
                bitExecutionController.resetExternalIdle()
            }
        }
    }
    LaunchedEffect(bitExecutionActive) {
        playerViewModel.setBitExecutionActive(bitExecutionActive)
    }
    DisposableEffect(playerViewModel) {
        onDispose { playerViewModel.setBitExecutionActive(false) }
    }

    LaunchedEffect(bitHost, playerViewModel) {
        bitHost.engine.stageController = bitStageHost
        bitHost.bridgeHolder.bridge = BitHostBridge(
            playerViewModel = playerViewModel,
            defaultBridge = bitHost.defaultBridge,
            playbackStateHolder = bitHost.playbackStateHolder,
            dualPlayerEngine = bitHost.dualPlayerEngine,
            castStateHolder = bitHost.castStateHolder,
            tabProvider = { navController.currentDestination?.route.orEmpty() },
            depthProvider = {
                navController.currentBackStack.value.size.coerceAtLeast(1) - 1
            }
        )
    }
    LaunchedEffect(bitHost) {
        // 旧版设置页可能写入过停用分类；启动时统一清空，保证所有 Bit 动作都可执行。
        bitHost.playbackExtrasPreferences.setBitDisabledCategories(emptySet())
        bitHost.registry.setDisabledCategories(emptySet())
    }
    // ⚡ 进程级常驻：真实桥只注入一次并保留到进程结束；离开导航页不再回落到默认桥，
    //    这样任何页面（含无 Bit 页）的播放 / 队列 / 收藏 / 投送工具都可用。
    DisposableEffect(bitHost) {
        onDispose {
            bitHost.engine.stageController = BitStageController.Noop
        }
    }

    LaunchedEffect(bitStageState.visible) {
        if (!bitStageState.visible) BitStageAnchors.clearAll()
    }

    val context = LocalContext.current
    val shareViaApp = stringResource(R.string.player_share_via_app)
    var bitLandscapeRequested by remember { mutableStateOf(false) }
    val navigateOrFail: (String) -> Unit = { route ->
        if (!navController.navigateSafely(route)) error("页面跳转失败：$route")
    }
    // 横屏请求在播放器收起后复位为跟随系统，避免离开播放器仍被锁在横屏。
    LaunchedEffect(playerViewModel, context) {
        playerViewModel.sheetState.collect { sheetState ->
            if (sheetState == PlayerSheetState.COLLAPSED && bitLandscapeRequested) {
                (context as? Activity)?.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                bitLandscapeRequested = false
            }
        }
    }

    LaunchedEffect(navController, playerViewModel, context) {
        BitUiIntentBus.requests.collect { request ->
            val handled = runCatching {
                when (val intent = request.intent) {
                    is BitUiIntent.Toast -> playerViewModel.sendToast(intent.message)
                    is BitUiIntent.OpenFullPlayer -> {
                        playerViewModel.showPlayer()
                        playerViewModel.expandPlayerSheet()
                    }
                    is BitUiIntent.OpenLyrics -> {
                        playerViewModel.showPlayer()
                        playerViewModel.expandPlayerSheet()
                        playerViewModel.requestOpenLyricsSheet()
                    }
                    is BitUiIntent.OpenLandscape -> {
                        playerViewModel.showPlayer()
                        playerViewModel.expandPlayerSheet()
                        (context as? Activity)?.let { activity ->
                            activity.requestedOrientation =
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            bitLandscapeRequested = true
                        }
                    }
                    is BitUiIntent.OpenShare -> {
                        val song = playerViewModel.stablePlayerState.value.currentSong
                            ?: error("当前没有播放中的歌曲")
                        val link = ShareLinkCodec.encodeSong(song)
                        val text = buildString {
                            append("《${song.title}》")
                            if (song.displayArtist.isNotBlank()) {
                                append(" — ${song.displayArtist}")
                            }
                            link?.let { append("\n$it") }
                            append("\n$shareViaApp")
                        }
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        val chooser = Intent.createChooser(sendIntent, null)
                        val activity = context as? Activity
                        if (activity != null) {
                            activity.startActivity(chooser)
                        } else {
                            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(chooser)
                        }
                    }
                    is BitUiIntent.ShareCurrentPlaylist -> {
                        val uiState = playerViewModel.playerUiState.value
                        val queue = uiState.currentPlaybackQueue
                        val onlineQueue = queue.filter { it.isOnline }
                        if (onlineQueue.isEmpty()) error("当前播放队列没有在线歌曲")
                        val name = uiState.currentQueueSourceName
                        val link = ShareLinkCodec.encodeOnlinePlaylist(onlineQueue, name)
                            ?: error("在线歌单链接生成失败")
                        val text = buildString {
                            append("《$name》共 ${onlineQueue.size} 首在线歌曲")
                            append("\n$link")
                        }
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        val chooser = Intent.createChooser(sendIntent, null)
                        val activity = context as? Activity
                        if (activity != null) {
                            activity.startActivity(chooser)
                        } else {
                            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(chooser)
                        }
                    }
                    is BitUiIntent.OpenQueue -> playerViewModel.requestOpenQueueSheet()
                    is BitUiIntent.OpenSleepTimer -> {
                        val minutes = intent.minutes
                        if (minutes != null && minutes > 0) {
                            playerViewModel.setSleepTimer(minutes)
                        } else {
                            playerViewModel.requestOpenQueueSheet()
                            playerViewModel.requestOpenSleepTimerPanel()
                        }
                    }
                    is BitUiIntent.OpenCastPanel -> {
                        playerViewModel.showPlayer()
                        playerViewModel.expandPlayerSheet()
                        playerViewModel.requestOpenCastSheet()
                    }
                    is BitUiIntent.OpenFavorites -> {
                        val index = playerViewModel.libraryTabsFlow.value.indexOf("LIKED")
                        if (index < 0) error("收藏页签已在音乐库中隐藏")
                        playerViewModel.saveLastLibraryTabIndex(index)
                        playerViewModel.requestOpenLibraryTab("LIKED")
                        navigateOrFail(Screen.Library.route)
                    }
                    is BitUiIntent.OpenSearch -> {
                        val query = intent.query.orEmpty()
                        playerViewModel.updateSearchQuery(query)
                        if (query.isNotBlank()) playerViewModel.onSearchQuerySubmitted(query)
                        navigateOrFail(Screen.Search.route)
                    }
                    is BitUiIntent.OpenPlaylist -> navigateOrFail(
                        Screen.PlaylistDetail.createRoute(intent.playlistId)
                    )
                    is BitUiIntent.OpenPluginCenter -> navigateOrFail(
                        Screen.PluginCenter.route
                    )
                    is BitUiIntent.OpenSettingsCategory -> navigateOrFail(
                        Screen.SettingsCategory.createRoute(intent.categoryId)
                    )
                    is BitUiIntent.SwitchTab -> {
                        val route = when (intent.tab) {
                            "library" -> Screen.Library.route
                            "settings" -> Screen.Settings.route
                            else -> Screen.Home.route
                        }
                        navigateOrFail(route)
                    }
                    is BitUiIntent.OpenRoute -> {
                        val route = bitRouteForKey(intent.key)
                        if (route == null) error("未知页面 ${intent.key}")
                        navigateOrFail(route)
                    }
                    is BitUiIntent.OpenAlbum -> navigateOrFail(
                        Screen.AlbumDetail.createRoute(intent.albumId)
                    )
                    is BitUiIntent.OpenArtist -> navigateOrFail(
                        Screen.ArtistDetail.createRoute(intent.artistId)
                    )
                    is BitUiIntent.OpenAnnualReport -> navigateOrFail(
                        Screen.AnnualReport.createRoute(intent.year)
                    )
                    is BitUiIntent.Back -> navController.popBackStack()
                    is BitUiIntent.GoHome -> {
                        val ok = navController.navigateSafely(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { inclusive = true }
                        }
                        if (!ok) error("页面跳转失败：home")
                    }
                }
            }.isSuccess
            BitUiIntentBus.complete(request, handled)
        }
    }

    startDestination?.let { initialRoute ->
        // 起始页开始组合 = 启动期最重的一块主线程工作正在进行；MainActivity 据此决定
        // 何时放行系统启动画面（让这段工作藏在静态启动画面后面，而不是品牌动画里）。
        androidx.compose.runtime.SideEffect {
            com.theveloper.pixelplay.utils.AppStartup.markStartDestinationComposed()
        }
        CompositionLocalProvider(LocalBitStageBottomInset provides bitStageInset) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .bitExecutionBackdropScale(bitExecutionActive)
                ) {
                NavHost(
                    navController = navController,
                    startDestination = initialRoute,
                    // ⚡ 执行舞台底部让位统一在这一层处理：HUD 上屏时整条导航栈（含 Bit 聊天页、
                    //    详情页、设置分类等所有 composable 目标）一起向上让出 HUD 高度，
                    //    各页面不再各自叠加 LocalBitStageBottomInset，避免双倍留白。
                    //    全屏播放器在 MainActivity 的独立层里，不经过 NavHost，沉浸模式不受影响。
                    modifier = Modifier.padding(bottom = bitStageInset),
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
                Screen.SmartMixScreen.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    SmartMixScreen(
                        playerViewModel = playerViewModel,
                        navController = navController,
                    )
                }
            }
            composable(
                Screen.Bit.route,
                enterTransition = {
                    scaleIn(
                        initialScale = 0.90f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                    ) + fadeIn(animationSpec = tween(220))
                },
                exitTransition = {
                    scaleOut(
                        targetScale = 0.92f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                    ) + fadeOut(animationSpec = tween(180))
                },
                popEnterTransition = {
                    scaleIn(
                        initialScale = 0.92f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                    ) + fadeIn(animationSpec = tween(220))
                },
                popExitTransition = {
                    scaleOut(
                        targetScale = 0.90f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                    ) + fadeOut(animationSpec = tween(180))
                },
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    BitChatScreen(
                        host = bitHost,
                        onBack = { navController.popBackStack() },
                        onOpenSettings = {
                            navController.navigateSafely(Screen.BitSettings.route)
                        },
                        onOpenSettingsCategory = { categoryId ->
                            navController.navigateSafely(
                                Screen.SettingsCategory.createRoute(categoryId)
                            )
                        }
                    )
                }
            }
            composable(
                Screen.BitSettings.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    BitSettingsScreen(
                        host = bitHost,
                        onBack = { navController.popBackStack() },
                        onOpenChat = {
                            if (!navController.popBackStack(Screen.Bit.route, inclusive = false)) {
                                navController.navigateSafely(Screen.Bit.route)
                            }
                        },
                        onOpenAiSettings = {
                            navController.navigateSafely(
                                Screen.SettingsCategory.createRoute("ai_integration")
                            )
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
                Screen.TransitionSettings.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    TransitionSettingsScreen(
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
                Screen.VisualizerSettings.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    com.theveloper.pixelplay.presentation.visualizer.VisualizerSettingsScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenVisualizer = { navController.navigateSafely(Screen.Visualizer.route) }
                    )
                }
            }
            composable(
                Screen.Visualizer.route,
            ) {
                com.theveloper.pixelplay.presentation.visualizer.VisualizerScreen(
                    onBackClick = { navController.popBackStack() },
                    playerViewModel = playerViewModel
                )
            }
            composable(Screen.AudioBookmarks.route) {
                com.theveloper.pixelplay.presentation.screens.AudioBookmarksScreen(
                    navController = navController,
                    playerViewModel = playerViewModel,
                    onOpenSidebar = { navController.popBackStack() },
                    animatedVisibilityScope = this
                )
            }
            composable(
                route = Screen.AudioBookmarkFolder.route,
                arguments = listOf(navArgument("songId") { type = NavType.StringType }),
            ) { entry ->
                com.theveloper.pixelplay.presentation.screens.AudioBookmarkFolderScreen(
                    songId = entry.arguments?.getString("songId").orEmpty(),
                    navController = navController,
                    playerViewModel = playerViewModel,
                    animatedVisibilityScope = this
                )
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
            // ⚡ 人声分离结果 / 集中缓存管理 / 日志查看：手机单栏布局（外层 NavHost）同样要注册，
            //    之前只注册在平板设置的双栏 detailNavController 里，手机上点进去没有任何反应。
            composable(
                Screen.AiSeparations.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    AiSeparationsScreen(onBack = { navController.popBackStack() })
                }
            }
            composable(
                Screen.CacheManagement.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    CacheManagementScreen(onBack = { navController.popBackStack() })
                }
            }
            composable(
                Screen.LogViewer.route,
            ) {
                ScreenWrapper(navController = navController, playerViewModel = playerViewModel) {
                    LogViewerScreen(onBack = { navController.popBackStack() })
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
                com.theveloper.pixelplay.presentation.components.SmartMixHost(
                    playerViewModel = playerViewModel
                )
                BitExecutionOverlay(
                    controller = bitExecutionController,
                    modifier = Modifier.fillMaxSize()
                )
        }
    }
    }
}

private val BIT_WRITE_TOOL_IDS = setOf(
    "queue.add",
    "queue.remove",
    "queue.clear",
    "queue.set",
    "queue.reorder",
    "playlist.create",
)

private fun bitStageIsWriteOp(toolId: String): Boolean = toolId in BIT_WRITE_TOOL_IDS

private fun bitStageStepText(state: BitStageUiState): String {
    val raw = state.stepTitle.trim().trimEnd('…', '.', '。', '!', '！')
    return when {
        raw.isNotBlank() -> if (raw.startsWith("正在")) "$raw…" else "正在$raw…"
        state.summarizing -> "正在整理结果…"
        state.stepCount > 0 -> "正在执行第 ${state.stepIndex}/${state.stepCount} 步…"
        else -> "Bit 正在操作…"
    }
}

private fun bitStageMood(state: BitStageUiState): BitMood =
    com.theveloper.pixelplay.presentation.bit.bitMoodForTool(
        toolId = state.toolId,
        title = state.stepTitle,
        failed = state.stepState == BitStepState.FAILED,
        summarizing = state.summarizing,
    )

private fun bitRouteForKey(key: String): String? = when (key) {
    "home" -> Screen.Home.route
    "library" -> Screen.Library.route
    "search" -> Screen.Search.route
    "settings" -> Screen.Settings.route
    "stats" -> Screen.Stats.route
    "recentlyPlayed" -> Screen.RecentlyPlayed.route
    "dailyRecommend" -> Screen.DailyRecommendScreen.route
    "aiMix" -> Screen.AiMixScreen.route
    "downloadManager" -> Screen.DownloadManager.route
    "pluginCenter" -> Screen.PluginCenter.route
    "equalizer" -> Screen.Equalizer.route
    "playback", "appearance", "download", "ai_integration", "research",
    "web_remote", "plugins", "behavior", "backup_restore", "device_capabilities",
    "about", "usb_exclusive", "soulseek_sharing", "api_management", "updates",
    "glyph_matrix", "developer" -> Screen.SettingsCategory.createRoute(key)
    "accounts" -> Screen.Accounts.route
    else -> null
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
