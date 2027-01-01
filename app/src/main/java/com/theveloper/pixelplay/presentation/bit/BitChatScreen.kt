package com.theveloper.pixelplay.presentation.bit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.bit.BitCardAction
import com.theveloper.pixelplay.data.bit.BitConsentState
import com.theveloper.pixelplay.data.bit.BitMessage
import com.theveloper.pixelplay.data.bit.BitMessageState
import com.theveloper.pixelplay.data.bit.BitSongRef
import com.theveloper.pixelplay.data.bit.BitTaskState
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.ui.components.BitAction
import com.theveloper.pixelplay.ui.components.BitMascotCanvas
import com.theveloper.pixelplay.ui.components.BitMood
import com.theveloper.pixelplay.ui.components.rememberBitController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Bit 全屏对话页。 */
@Composable
fun BitChatScreen(
    host: BitHost,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSettingsCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) = BitTheme {
    BitChatContent(host, onBack, onOpenSettings, onOpenSettingsCategory, modifier)
}

@Composable
private fun BitChatContent(
    host: BitHost,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSettingsCategory: (String) -> Unit,
    modifier: Modifier
) {
    val visuals = LocalBitVisuals.current
    val session = host.session
    val consent by host.consentStore.state.collectAsStateWithLifecycle(
        initialValue = BitConsentState()
    )
    val state by session.state.collectAsStateWithLifecycle()
    val dialogBitController = rememberBitController()
    val pendingPrompt by BitPromptRelay.pendingPrompt.collectAsStateWithLifecycle()
    val dialogMood = when {
        state.taskState == BitTaskState.THINKING -> {
            val text = state.inputText
            if (text.contains("搜") || text.contains("相似") || text.contains("找")) BitMood.SEARCHING else BitMood.THINKING
        }
        state.taskState == BitTaskState.RUNNING -> BitMood.SCANNING
        state.taskState == BitTaskState.FINISHED -> BitMood.HAPPY
        else -> BitMood.IDLE
    }
    LaunchedEffect(state.taskState) {
        when (state.taskState) {
            BitTaskState.FINISHED -> dialogBitController.perform(BitAction.CELEBRATE)
            BitTaskState.STOPPED, BitTaskState.FAILED -> dialogBitController.perform(BitAction.NOD)
            else -> Unit
        }
    }
    LaunchedEffect(pendingPrompt, consent.agentGranted) {
        if (pendingPrompt != null && consent.agentGranted) {
            val prompt = BitPromptRelay.consume()
            if (prompt != null && !state.isBusy) session.send(prompt)
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showMenu by remember { mutableStateOf(false) }
    // Provider 可用性：活动代理可用，或当前 Provider 已配置 Key。
    val aiProviderKey by host.aiPreferences.aiProvider.collectAsStateWithLifecycle(
        initialValue = ""
    )
    var aiAvailable by remember { mutableStateOf(true) }
    fun refreshAiAvailability() {
        scope.launch {
            aiAvailable = runCatching {
                host.researchAiClient.isProxyAvailable() ||
                    host.aiPreferences
                        .getApiKey(AiProvider.fromString(aiProviderKey))
                        .first()
                        .isNotBlank()
            }.getOrDefault(true)
        }
    }
    LaunchedEffect(aiProviderKey) { refreshAiAvailability() }
    // 从 AI 设置页配置完 Key 返回时刷新引导卡状态。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshAiAvailability()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val suggestions = listOf(
        stringResource(R.string.bit_suggestion_coding),
        stringResource(R.string.bit_suggestion_playlist),
        stringResource(R.string.bit_suggestion_shuffle),
        stringResource(R.string.bit_suggestion_equalizer)
    )

    LaunchedEffect(state.taskState, state.didHideForStage) {
        if (state.taskState == BitTaskState.RUNNING && !state.didHideForStage) {
            session.markHiddenForStage()
            onBack()
        }
    }

    fun handleAction(action: BitCardAction) {
        scope.launch {
            when (action.routeKey) {
                "grantAI" -> host.consentStore.grantAi()
                "ai_integration", "aiSettings" -> onOpenSettingsCategory("ai_integration")
                "research" -> onOpenSettingsCategory("research")
                "bit_consent", "consent" -> Unit
                else -> Unit
            }
        }
    }

    fun playSong(ref: BitSongRef) {
        scope.launch {
            val song = resolveBitSong(host.musicRepository, ref)
            if (song == null) {
                host.bridgeHolder.bridge.showToast(
                    context.getString(R.string.bit_action_play_song_failed, ref.title)
                )
                return@launch
            }
            val queue = runCatching {
                host.musicRepository.searchSongs(ref.title).first()
            }.getOrDefault(emptyList())
            val playQueue = if (queue.any { it.id == song.id }) queue else listOf(song) + queue
            val started = host.bridgeHolder.bridge.playSongs(playQueue, song, "Bit")
            if (!started) {
                host.bridgeHolder.bridge.showToast(
                    context.getString(R.string.bit_action_play_song_failed, ref.title)
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(visuals.pageBackground)
            // ⚡ 顶栏让出状态栏：旧实现顶栏贴屏幕顶，会被通知栏/状态栏压住。
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(visuals.cardElevated)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.bit_settings_back),
                    tint = visuals.textPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            BitMascotCanvas(
                modifier = Modifier.size(52.dp),
                mood = dialogMood,
                controller = dialogBitController,
                radiusFactor = 0.33f,
                enableSensors = state.isBusy
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.bit_title),
                        color = visuals.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.taskState.displayName,
                        color = if (state.isBusy) visuals.accentText else visuals.textSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (state.isBusy) {
                                    visuals.accent.copy(alpha = 0.14f)
                                } else {
                                    visuals.divider
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = stringResource(
                        if (state.isBusy) R.string.bit_chat_subtitle_busy else R.string.bit_chat_subtitle_idle
                    ),
                    color = visuals.textSecondary,
                    fontSize = 10.5.sp
                )
            }
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(visuals.cardElevated)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = visuals.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bit_menu_clear)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Delete, contentDescription = null)
                        },
                        onClick = {
                            session.clearConversation()
                            dialogBitController.perform(BitAction.REFRESH)
                            showMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bit_menu_settings)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Settings, contentDescription = null)
                        },
                        onClick = {
                            showMenu = false
                            onOpenSettings()
                        }
                    )
                }
            }
        }

        if (!consent.agentGranted) {
            BitConsentScreen(
                consentStore = host.consentStore,
                onEnabled = { },
                onBack = null,
                modifier = Modifier.weight(1f)
            )
        } else {
            val listState = rememberLazyListState()
        val lastCardsCount = state.messages.lastOrNull()?.cards?.size ?: 0
        LaunchedEffect(state.messages.size, lastCardsCount, state.taskState) {
            val target = if (state.messages.isEmpty()) 0 else state.messages.size
            runCatching { listState.animateScrollToItem(target) }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 10.dp,
                bottom = 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.messages.isEmpty()) {
                item(key = "bit.empty") {
                    BitEmptyState(
                        orbActive = state.isBusy,
                        suggestions = suggestions,
                        showProviderGuide = !aiAvailable,
                        onConfigureAi = { onOpenSettingsCategory("ai_integration") },
                        onSuggestion = { session.updateInput(it) }
                    )
                }
            } else {
                state.messages.forEach { message ->
                    item(key = message.id) {
                        BitMessageView(
                            message = message,
                            onAction = ::handleAction,
                            onPlaySong = ::playSong
                        )
                    }
                }
            }
            item(key = "bit.bottom") {
                Spacer(Modifier.height(1.dp))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(visuals.pageBackground)
                // ⚡ 输入区跟随输入法/导航栏：旧实现没有 inset，键盘弹出时输入框被挡住。
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(visuals.divider)
            )
            if (!state.isBusy && state.messages.isNotEmpty()) {
                BitSuggestionChips(
                    suggestions = suggestions.take(2),
                    onSuggestion = { session.updateInput(it) }
                )
            }
            BitComposer(
                inputText = state.inputText,
                taskState = state.taskState,
                runningStepIndex = state.runningStepIndex,
                runningStepCount = state.runningStepCount,
                onInputChange = session::updateInput,
                onSend = { session.send() },
                onStop = { session.stop() }
            )
            }
        }
    }
}

@Composable
private fun BitMessageView(
    message: BitMessage,
    onAction: (BitCardAction) -> Unit,
    onPlaySong: (BitSongRef) -> Unit
) {
    if (message.role == com.theveloper.pixelplay.data.bit.BitRole.USER) {
        val visuals = LocalBitVisuals.current
        // ⚡ 用户消息右对齐：旧实现把气泡放在 weight(4f, fill=false) 的加权槽里，
        //    文字实际落在槽首（20% 处）= 视觉居中/偏左。改为 Arrangement.End +
        //    最大宽度约束；圆角对齐播放器卡片的 22dp（配色仍用 Bit 自己的）。
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Text(
                text = message.cards.firstOrNull()?.text.orEmpty(),
                color = visuals.textPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(visuals.cardElevated)
                    .border(1.dp, visuals.accent.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            message.cards.forEach { card ->
                BitCardView(
                    card = card,
                    onAction = onAction,
                    onPlaySong = onPlaySong
                )
            }
            if (message.state == BitMessageState.STOPPED) {
                val visuals = LocalBitVisuals.current
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(start = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        tint = visuals.warning,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = stringResource(R.string.bit_status_stopped),
                        color = visuals.warning,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun BitEmptyState(
    orbActive: Boolean,
    suggestions: List<String>,
    showProviderGuide: Boolean,
    onConfigureAi: () -> Unit,
    onSuggestion: (String) -> Unit
) {
    val visuals = LocalBitVisuals.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                contentAlignment = Alignment.Center
            ) {
                BitOrb(size = 76.dp, glowIntensity = 1f, isActive = orbActive)
            }
            Text(
                text = stringResource(R.string.bit_empty_title),
                color = visuals.textPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.bit_empty_subtitle),
                color = visuals.textSecondary,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        if (showProviderGuide) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(visuals.cardBackground)
                    .border(
                        1.dp,
                        visuals.accent.copy(alpha = 0.35f),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.bit_provider_guide_title),
                    color = visuals.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.bit_provider_guide_detail),
                    color = visuals.textSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(visuals.accent)
                        .clickable(onClick = onConfigureAi),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.bit_provider_guide_action),
                        color = visuals.onAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(visuals.cardBackground)
                .border(1.dp, visuals.stroke, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BitCapabilityRow(
                icon = Icons.Rounded.PlayArrow,
                title = stringResource(R.string.bit_capability_playback_title),
                detail = stringResource(R.string.bit_capability_playback_detail)
            )
            BitCapabilityRow(
                icon = Icons.Rounded.MusicNote,
                title = stringResource(R.string.bit_capability_library_title),
                detail = stringResource(R.string.bit_capability_library_detail)
            )
            BitCapabilityRow(
                icon = Icons.Rounded.Extension,
                title = stringResource(R.string.bit_capability_plugin_title),
                detail = stringResource(R.string.bit_capability_plugin_detail)
            )
            BitCapabilityRow(
                icon = Icons.Rounded.Home,
                title = stringResource(R.string.bit_capability_nav_title),
                detail = stringResource(R.string.bit_capability_nav_detail)
            )
        }
        BitSuggestionChips(
            suggestions = suggestions,
            onSuggestion = onSuggestion
        )
    }
}

@Composable
private fun BitCapabilityRow(
    icon: ImageVector,
    title: String,
    detail: String
) {
    val visuals = LocalBitVisuals.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(visuals.accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = visuals.accent,
                modifier = Modifier.size(15.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = title,
                color = visuals.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = detail,
                color = visuals.textSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private suspend fun resolveBitSong(repository: MusicRepository, ref: BitSongRef): Song? {
    if (ref.id.isNotBlank()) {
        runCatching { repository.getSong(ref.id).first() }.getOrNull()?.let { return it }
    }
    val keyword = ref.title.trim()
    if (keyword.isEmpty()) return null
    val hits = runCatching { repository.searchSongs(keyword).first() }.getOrDefault(emptyList())
    val titleKey = keyword.lowercase()
    var matches = hits.filter { it.title.lowercase() == titleKey }
    if (matches.isEmpty()) {
        matches = hits.filter { it.title.lowercase().contains(titleKey) }
    }
    if (matches.isEmpty()) return null
    if (ref.artist.isNotBlank()) {
        val artistKey = ref.artist.lowercase()
        matches.firstOrNull {
            it.displayArtist.lowercase().contains(artistKey) ||
                artistKey.contains(it.displayArtist.lowercase())
        }?.let { return it }
    }
    return matches.first()
}
