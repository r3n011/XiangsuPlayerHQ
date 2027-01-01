@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.theveloper.pixelplay.presentation.screens.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.preferences.ApiProviderPreferences
import com.theveloper.pixelplay.data.preferences.AppThemeMode
import com.theveloper.pixelplay.data.preferences.LibraryNavigationMode
import com.theveloper.pixelplay.data.preferences.NavBarStyle
import com.theveloper.pixelplay.data.preferences.ThemePreferencesRepository
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.presentation.jellyfin.auth.JellyfinLoginActivity
import com.theveloper.pixelplay.presentation.kugou.KugouLoginActivity
import com.theveloper.pixelplay.presentation.navidrome.auth.NavidromeLoginActivity
import com.theveloper.pixelplay.presentation.netease.auth.NeteaseLoginActivity
import com.theveloper.pixelplay.presentation.qqmusic.auth.QqMusicLoginActivity
import com.theveloper.pixelplay.presentation.telegram.auth.TelegramLoginActivity
import com.theveloper.pixelplay.presentation.viewmodel.LxMusicViewModel
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

private enum class SetupPage(
    @StringRes val titleRes: Int,
    val icon: ImageVector,
) {
    WELCOME(R.string.setup_intro_body, Icons.Rounded.LibraryMusic),
    MEDIA_PERMISSION(R.string.setup_permission_title, Icons.Rounded.Storage),
    NOTIFICATIONS(R.string.setup_notification_title, Icons.Rounded.Notifications),
    THEME(R.string.setup_theme_title, Icons.Rounded.Palette),
    SOURCES_ACCOUNTS(R.string.setup_sources_title, Icons.Rounded.Extension),
    EXTERNAL_SERVICES(R.string.setup_external_title, Icons.Rounded.Cloud),
    LIBRARY_LAYOUT(R.string.setup_library_layout_title, Icons.Rounded.Tune),
    NAV_BAR(R.string.setup_navbar_title, Icons.Rounded.PlayCircle),
    FINISH(R.string.setup_finish_title, Icons.Rounded.CheckCircle),
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface OnboardingPreferencesEntryPoint {
    fun apiProviderPreferences(): ApiProviderPreferences
}

@Composable
fun OnboardingScreen(
    themePreferencesRepository: ThemePreferencesRepository,
    userPreferencesRepository: UserPreferencesRepository,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lxViewModel: LxMusicViewModel = hiltViewModel()
    val lxState by lxViewModel.uiState.collectAsStateWithLifecycle()
    val apiPreferences = remember(context) {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            OnboardingPreferencesEntryPoint::class.java
        ).apiProviderPreferences()
    }

    val themeMode by themePreferencesRepository.appThemeModeFlow
        .collectAsStateWithLifecycle(initialValue = AppThemeMode.FOLLOW_SYSTEM)
    val libraryNavMode by userPreferencesRepository.libraryNavigationModeFlow
        .collectAsStateWithLifecycle(initialValue = LibraryNavigationMode.TAB_ROW)
    val navBarStyle by userPreferencesRepository.navBarStyleFlow
        .collectAsStateWithLifecycle(initialValue = NavBarStyle.DEFAULT)
    val lrclibEnabled by apiPreferences.lrclibLyricsEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    val deezerEnabled by apiPreferences.deezerArtistEnabled
        .collectAsStateWithLifecycle(initialValue = true)

    val pages = remember {
        buildList {
            add(SetupPage.WELCOME)
            add(SetupPage.MEDIA_PERMISSION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(SetupPage.NOTIFICATIONS)
            add(SetupPage.THEME)
            add(SetupPage.SOURCES_ACCOUNTS)
            add(SetupPage.EXTERNAL_SERVICES)
            add(SetupPage.LIBRARY_LAYOUT)
            add(SetupPage.NAV_BAR)
            add(SetupPage.FINISH)
        }
    }
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val safeIndex = pageIndex.coerceIn(0, pages.lastIndex)
    val currentPage = pages[safeIndex]

    val audioPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasAudioPermission by remember { mutableStateOf(hasPermission(context, audioPermission)) }
    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAudioPermission = hasPermission(context, audioPermission)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    hasNotificationPermission = hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasAudioPermission = granted }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasNotificationPermission = granted }

    val canProceed = currentPage != SetupPage.MEDIA_PERMISSION || hasAudioPermission
    val isWideScreen = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.width >= 840.dp

    BackHandler(enabled = safeIndex > 0) {
        pageIndex = (safeIndex - 1).coerceAtLeast(0)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            SetupAmbientBackground()
            Scaffold(
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                bottomBar = {
                    SetupBottomNavigationBar(
                        pageIndex = safeIndex,
                        pageCount = pages.size,
                        canProceed = canProceed,
                        isLastPage = safeIndex == pages.lastIndex,
                        onBack = { if (safeIndex > 0) pageIndex = safeIndex - 1 },
                        onNext = {
                            if (safeIndex == pages.lastIndex) {
                                onFinished()
                            } else if (canProceed) {
                                pageIndex = (safeIndex + 1).coerceAtMost(pages.lastIndex)
                            } else if (currentPage == SetupPage.MEDIA_PERMISSION) {
                                audioPermissionLauncher.launch(audioPermission)
                            }
                        },
                    )
                }
            ) { padding ->
                AnimatedContent(
                    targetState = currentPage,
                    transitionSpec = {
                        (slideInHorizontally(tween(260)) { it / 3 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(220)) { -it / 4 } + fadeOut(tween(180)))
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .safeDrawingPadding()
                        .statusBarsPadding(),
                    label = "onboardingPage",
                ) { page ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (page) {
                            SetupPage.WELCOME -> WelcomePage(isWideScreen)
                            SetupPage.MEDIA_PERMISSION -> MediaPermissionPage(
                                granted = hasAudioPermission,
                                onRequest = { audioPermissionLauncher.launch(audioPermission) },
                            )
                            SetupPage.NOTIFICATIONS -> NotificationPermissionPage(
                                granted = hasNotificationPermission,
                                onRequest = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                            )
                            SetupPage.THEME -> ThemePage(
                                selectedMode = themeMode,
                                onSelect = { mode -> scope.launch { themePreferencesRepository.setAppThemeMode(mode) } },
                            )
                            SetupPage.SOURCES_ACCOUNTS -> SourcesAccountsPage(
                                lxViewModel = lxViewModel,
                                lxState = lxState,
                                isWideScreen = isWideScreen,
                            )
                            SetupPage.EXTERNAL_SERVICES -> ExternalServicesPage(
                                lrclibEnabled = lrclibEnabled,
                                deezerEnabled = deezerEnabled,
                                onLrclibChange = { enabled ->
                                    scope.launch { apiPreferences.setLrclibLyricsEnabled(enabled) }
                                },
                                onDeezerChange = { enabled ->
                                    scope.launch { apiPreferences.setDeezerArtistEnabled(enabled) }
                                },
                            )
                            SetupPage.LIBRARY_LAYOUT -> LibraryLayoutPage(
                                selected = libraryNavMode,
                                onSelect = { mode ->
                                    scope.launch { userPreferencesRepository.setLibraryNavigationMode(mode) }
                                },
                            )
                            SetupPage.NAV_BAR -> NavBarLayoutPage(
                                selected = navBarStyle,
                                onSelect = { style ->
                                    scope.launch { userPreferencesRepository.setNavBarStyle(style) }
                                },
                            )
                            SetupPage.FINISH -> FinishPage(
                                jsSourceCount = lxState.scriptInfos.size,
                                hasAudioPermission = hasAudioPermission,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupAmbientBackground() {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        colors.surface,
                        colors.surfaceContainerLowest,
                    )
                )
            )
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(320.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            colors.primaryContainer.copy(alpha = 0.55f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .size(280.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            colors.tertiaryContainer.copy(alpha = 0.42f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

@Composable
private fun SetupPageScaffold(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
private fun WelcomePage(isWideScreen: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(36.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(if (isWideScreen) 132.dp else 108.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    painter = painterResource(R.drawable.splash_icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(if (isWideScreen) 86.dp else 70.dp),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.setup_welcome_prefix) + "XiangsuPlayer",
            style = if (isWideScreen) MaterialTheme.typography.displaySmall
            else MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.setup_intro_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.setup_welcome_prefix).trim() + " · " +
                stringResource(R.string.setup_sources_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MediaPermissionPage(granted: Boolean, onRequest: () -> Unit) {
    SetupPageScaffold(
        title = stringResource(R.string.setup_permission_title),
        subtitle = stringResource(R.string.setup_permission_desc),
    ) {
        PermissionCard(
            icon = Icons.Rounded.Storage,
            title = stringResource(R.string.setup_permission_title),
            description = stringResource(R.string.setup_permission_desc),
            granted = granted,
            buttonLabel = stringResource(R.string.setup_grant_permission),
            onRequest = onRequest,
            required = true,
        )
    }
}

@Composable
private fun NotificationPermissionPage(granted: Boolean, onRequest: () -> Unit) {
    SetupPageScaffold(
        title = stringResource(R.string.setup_notification_title),
        subtitle = stringResource(R.string.setup_notification_desc),
    ) {
        PermissionCard(
            icon = Icons.Rounded.Notifications,
            title = stringResource(R.string.setup_notification_title),
            description = stringResource(R.string.setup_notification_desc),
            granted = granted,
            buttonLabel = stringResource(R.string.setup_notification_enable),
            onRequest = onRequest,
            required = false,
        )
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    onRequest: () -> Unit,
    required: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (granted) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.setup_permission_granted),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onRequest, shape = RoundedCornerShape(50)) {
                        Text(buttonLabel)
                    }
                    if (required) {
                        Text(
                            stringResource(R.string.setup_permission_blocked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePage(selectedMode: String, onSelect: (String) -> Unit) {
    SetupPageScaffold(
        title = stringResource(R.string.setup_theme_title),
        subtitle = stringResource(R.string.setup_theme_subtitle),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ThemeOptionCard(
                icon = Icons.Rounded.Sync,
                title = stringResource(R.string.setup_theme_follow_system),
                description = stringResource(R.string.setup_theme_follow_desc),
                selected = selectedMode == AppThemeMode.FOLLOW_SYSTEM,
                onClick = { onSelect(AppThemeMode.FOLLOW_SYSTEM) },
            )
            ThemeOptionCard(
                icon = Icons.Rounded.LightMode,
                title = stringResource(R.string.setup_theme_light),
                description = stringResource(R.string.setup_theme_light_desc),
                selected = selectedMode == AppThemeMode.LIGHT,
                onClick = { onSelect(AppThemeMode.LIGHT) },
            )
            ThemeOptionCard(
                icon = Icons.Rounded.DarkMode,
                title = stringResource(R.string.setup_theme_dark),
                description = stringResource(R.string.setup_theme_dark_desc),
                selected = selectedMode == AppThemeMode.DARK,
                onClick = { onSelect(AppThemeMode.DARK) },
            )
        }
    }
}

@Composable
private fun ThemeOptionCard(
    icon: ImageVector,
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHighest
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodyMedium)
            }
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourcesAccountsPage(
    lxViewModel: LxMusicViewModel,
    lxState: com.theveloper.pixelplay.presentation.viewmodel.LxUiState,
    isWideScreen: Boolean,
) {
    val context = LocalContext.current
    var jsUrl by rememberSaveable { mutableStateOf("") }
    val jsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            lxViewModel.importFromUri(uri)
        }
    }
    val jsSection: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionTitle(icon = Icons.Rounded.Extension, title = stringResource(R.string.setup_js_title))
                Text(
                    stringResource(R.string.setup_js_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                jsPicker.launch(arrayOf("application/javascript", "text/javascript", "text/plain", "*/*"))
                            }
                        },
                        shape = RoundedCornerShape(50),
                        enabled = !lxState.initing,
                    ) {
                        Icon(Icons.Rounded.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.setup_js_import_file))
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = jsUrl,
                        onValueChange = { jsUrl = it },
                        placeholder = { Text(stringResource(R.string.setup_js_url_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = {
                            val url = jsUrl.trim()
                            if (url.isNotEmpty()) {
                                lxViewModel.importFromUrl(url)
                                jsUrl = ""
                            }
                        },
                        shape = RoundedCornerShape(50),
                        enabled = jsUrl.isNotBlank() && !lxState.initing,
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.setup_js_import_url))
                    }
                }
                if (lxState.initing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            lxState.progressLabel ?: stringResource(R.string.setup_js_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (!lxState.importError.isNullOrBlank() && lxState.scriptInfos.isEmpty() && !lxState.initing) {
                    Text(
                        lxState.importError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (lxState.scriptInfos.isEmpty()) {
                    Text(
                        stringResource(R.string.setup_js_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        lxState.scriptInfos.forEach { info ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        info.name.ifBlank { info.fileName },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val detail = listOfNotNull(
                                        info.version.takeIf { it.isNotBlank() }?.let { "v$it" },
                                        info.author.takeIf { it.isNotBlank() }
                                    ).joinToString(" · ")
                                    if (detail.isNotBlank()) {
                                        Text(
                                            detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { lxViewModel.removeJs(info.fileName) },
                                ) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = stringResource(
                                            R.string.setup_js_delete_cd,
                                            info.fileName
                                        ),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    val accountsSection: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionTitle(icon = Icons.Rounded.Cloud, title = stringResource(R.string.setup_accounts_title))
                Text(
                    stringResource(R.string.setup_accounts_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val platforms = listOf(
                    Triple(R.string.setup_platform_netease, Icons.Rounded.GraphicEq, NeteaseLoginActivity::class.java),
                    Triple(R.string.setup_platform_qq, Icons.Rounded.LibraryMusic, QqMusicLoginActivity::class.java),
                    Triple(R.string.setup_platform_kugou, Icons.Rounded.PlayCircle, KugouLoginActivity::class.java),
                    Triple(R.string.setup_platform_navidrome, Icons.Rounded.Storage, NavidromeLoginActivity::class.java),
                    Triple(R.string.setup_platform_jellyfin, Icons.Rounded.Cloud, JellyfinLoginActivity::class.java),
                    Triple(R.string.setup_platform_telegram, Icons.Rounded.Notifications, TelegramLoginActivity::class.java),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    platforms.forEach { (labelRes, icon, activityClass) ->
                        Surface(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(context, activityClass))
                                }
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.heightIn(min = 52.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column {
                                    Text(
                                        stringResource(labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                    Text(
                                        stringResource(R.string.setup_open_login),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = if (isWideScreen) 1040.dp else 720.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.setup_sources_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.setup_sources_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isWideScreen) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.weight(1f)) { jsSection() }
                    Box(Modifier.weight(1f)) { accountsSection() }
                }
            } else {
                jsSection()
                accountsSection()
            }
        }
    }
}

@Composable
private fun SectionTitle(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ExternalServicesPage(
    lrclibEnabled: Boolean,
    deezerEnabled: Boolean,
    onLrclibChange: (Boolean) -> Unit,
    onDeezerChange: (Boolean) -> Unit,
) {
    SetupPageScaffold(
        title = stringResource(R.string.setup_external_title),
        subtitle = stringResource(R.string.setup_external_subtitle),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToggleCard(
                icon = Icons.Rounded.LibraryMusic,
                title = stringResource(R.string.setup_lrclib_title),
                description = stringResource(R.string.setup_lrclib_desc),
                checked = lrclibEnabled,
                onCheckedChange = onLrclibChange,
            )
            ToggleCard(
                icon = Icons.Rounded.Palette,
                title = stringResource(R.string.setup_deezer_title),
                description = stringResource(R.string.setup_deezer_desc),
                checked = deezerEnabled,
                onCheckedChange = onDeezerChange,
            )
        }
    }
}

@Composable
private fun ToggleCard(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun LibraryLayoutPage(selected: String, onSelect: (String) -> Unit) {
    SetupPageScaffold(
        title = stringResource(R.string.setup_library_layout_title),
        subtitle = stringResource(R.string.setup_library_layout_subtitle),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ThemeOptionCard(
                icon = Icons.Rounded.LibraryMusic,
                title = stringResource(R.string.setup_layout_tab_row),
                description = stringResource(R.string.setup_layout_tab_row_desc),
                selected = selected == LibraryNavigationMode.TAB_ROW,
                onClick = { onSelect(LibraryNavigationMode.TAB_ROW) },
            )
            ThemeOptionCard(
                icon = Icons.Rounded.Tune,
                title = stringResource(R.string.setup_layout_compact_pill),
                description = stringResource(R.string.setup_layout_compact_pill_desc),
                selected = selected == LibraryNavigationMode.COMPACT_PILL,
                onClick = { onSelect(LibraryNavigationMode.COMPACT_PILL) },
            )
        }
    }
}

@Composable
private fun NavBarLayoutPage(selected: String, onSelect: (String) -> Unit) {
    SetupPageScaffold(
        title = stringResource(R.string.setup_navbar_title),
        subtitle = stringResource(R.string.setup_navbar_subtitle),
    ) {
        val options = listOf(
            NavBarStyle.DEFAULT to R.string.setup_navbar_default,
            NavBarStyle.FULL_WIDTH to R.string.setup_navbar_full_width,
            NavBarStyle.FLOATING to R.string.setup_navbar_floating,
            NavBarStyle.EXPRESSIVE to R.string.setup_navbar_expressive,
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            options.forEach { (style, labelRes) ->
                ThemeOptionCard(
                    icon = Icons.Rounded.PlayCircle,
                    title = stringResource(labelRes),
                    description = stringResource(R.string.setup_navbar_subtitle),
                    selected = selected == style,
                    onClick = { onSelect(style) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FinishPage(jsSourceCount: Int, hasAudioPermission: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(56.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.setup_finish_title),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.setup_finish_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    stringResource(R.string.setup_js_title) + " · $jsSourceCount",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            if (hasAudioPermission) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        stringResource(R.string.setup_permission_granted),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupBottomNavigationBar(
    pageIndex: Int,
    pageCount: Int,
    canProceed: Boolean,
    isLastPage: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.setup_step_format, pageIndex + 1, pageCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(pageCount) { index ->
                        Box(
                            modifier = Modifier
                                .size(if (index == pageIndex) 18.dp else 7.dp, 7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (index == pageIndex) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { (pageIndex + 1f) / pageCount.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (pageIndex > 0) {
                    TextButton(onClick = onBack, shape = RoundedCornerShape(50)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.setup_back))
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onNext,
                    enabled = canProceed || pageIndex < pageCount - 1,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Text(
                        stringResource(if (isLastPage) R.string.setup_finish else R.string.setup_continue),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun hasPermission(context: android.content.Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
