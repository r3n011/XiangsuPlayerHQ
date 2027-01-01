package com.theveloper.pixelplay.presentation.bit

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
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
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.bit.BitCardAction
import com.theveloper.pixelplay.data.bit.BitConsentState
import com.theveloper.pixelplay.data.bit.BitMessage
import com.theveloper.pixelplay.data.bit.BitMessageState
import com.theveloper.pixelplay.data.bit.BitRole
import com.theveloper.pixelplay.data.bit.BitSongRef
import com.theveloper.pixelplay.data.bit.BitTaskState
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.ui.components.BitAction
import com.theveloper.pixelplay.ui.components.BitMascotCanvas
import com.theveloper.pixelplay.ui.components.BitMood
import com.theveloper.pixelplay.ui.components.rememberBitController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class BitChatMode { MUSIC, LIBRARY, TAGS }

@Composable
private fun BitChatMode.label(): String = stringResource(
    when (this) {
        BitChatMode.MUSIC -> R.string.bit_chat_mode_music
        BitChatMode.LIBRARY -> R.string.bit_chat_mode_library
        BitChatMode.TAGS -> R.string.bit_chat_mode_tags
    }
)

/** Bit 全屏对话页（纯 M3E：翡翠色阶、零描边、零外发光、Spatial Spring 转场）。 */
@Composable
fun BitChatScreen(
    host: BitHost,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSettingsCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) = BitChatTheme {
    val visuals = LocalBitVisuals.current
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val enterScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.90f,
        animationSpec = BitSpatialSpring,
        label = "bitChatEnterScale",
    )
    val enterCorner by animateDpAsState(
        targetValue = if (entered) 0.dp else 32.dp,
        animationSpec = BitSpatialDpSpring,
        label = "bitChatEnterCorner",
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(visuals.pageBackground),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = enterScale
                    scaleY = enterScale
                }
                .clip(RoundedCornerShape(enterCorner.coerceAtLeast(0.dp))),
        ) {
            BitChatContent(
                host = host,
                onBack = onBack,
                onOpenSettings = onOpenSettings,
                onOpenSettingsCategory = onOpenSettingsCategory,
            )
        }
    }
}

@Composable
private fun BitChatContent(
    host: BitHost,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSettingsCategory: (String) -> Unit,
) {
    val visuals = LocalBitVisuals.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = host.session
    val consent by host.consentStore.state.collectAsStateWithLifecycle(initialValue = BitConsentState())
    val state by session.state.collectAsStateWithLifecycle()
    val pendingPrompt by BitPromptRelay.pendingPrompt.collectAsStateWithLifecycle()
    val playerState by host.playbackStateHolder.stablePlayerState.collectAsStateWithLifecycle()
    val currentSong = playerState.currentSong
    val isPlaying = playerState.isPlaying
    val audioEnergy by host.dualPlayerEngine.bitDanceEnergy.collectAsStateWithLifecycle(initialValue = 0f)
    val danceEnabled by host.playbackExtrasPreferences.bitDanceEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    val dialogBitController = rememberBitController()

    var mode by rememberSaveable { mutableStateOf(BitChatMode.MUSIC) }
    var modeMenuExpanded by remember { mutableStateOf(false) }
    var contextEnabled by rememberSaveable { mutableStateOf(true) }
    var isListening by remember { mutableStateOf(false) }
    var lastSubmittedPrompt by remember { mutableStateOf("") }

    val dialogMood = bitMoodForSession(
        taskState = state.taskState,
        inputText = state.inputText,
        runningStepTitle = state.runningStepTitle,
        isListening = isListening,
        isPlaying = isPlaying,
        danceEnabled = danceEnabled,
        submittedPrompt = lastSubmittedPrompt,
        isAssistantStreaming = state.messages.any { it.state == BitMessageState.STREAMING },
    )

    LaunchedEffect(state.taskState) {
        when (state.taskState) {
            BitTaskState.FINISHED -> dialogBitController.perform(BitAction.CELEBRATE)
            BitTaskState.STOPPED, BitTaskState.FAILED -> dialogBitController.perform(BitAction.NOD)
            else -> Unit
        }
    }
    var previousSongId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(currentSong?.id) {
        val id = currentSong?.id
        if (previousSongId != null && id != null && id != previousSongId) {
            dialogBitController.perform(BitAction.SWIPE_RIGHT)
        }
        previousSongId = id
    }
    LaunchedEffect(pendingPrompt, consent.agentGranted) {
        if (pendingPrompt != null && consent.agentGranted) {
            val prompt = BitPromptRelay.consume()
            if (prompt != null && !state.isBusy) session.send(prompt)
        }
    }

    // Provider 可用性：活动代理可用，或当前 Provider 已配置 Key。
    val aiProviderKey by host.aiPreferences.aiProvider.collectAsStateWithLifecycle(initialValue = "")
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
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshAiAvailability()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isListening = false
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) session.updateInput(spoken)
    }
    fun toggleVoiceInput() {
        if (isListening) {
            isListening = false
            dialogBitController.perform(BitAction.NOD)
            return
        }
        isListening = true
        dialogBitController.perform(BitAction.PEEK)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault().toLanguageTag())
        }
        runCatching { voiceLauncher.launch(intent) }.onFailure {
            isListening = false
            dialogBitController.perform(BitAction.NOD)
        }
    }

    fun sendPrompt(prompt: String) {
        if (prompt.isNotBlank() && !state.isBusy) {
            lastSubmittedPrompt = prompt
            dialogBitController.perform(
                if (bitLooksLikeSearchText(prompt)) BitAction.SEARCH else BitAction.NOD
            )
            session.send(prompt)
        }
    }

    fun handleAction(action: BitCardAction) {
        // 对话卡片操作按用途匹配 Bit 动作：授权/打开设置/研究计划分别给出对应反馈
        val actionFeedback = when (action.routeKey) {
            "grantAI" -> BitAction.CELEBRATE
            "ai_integration", "aiSettings", "research" -> BitAction.SCAN
            "bit_consent", "consent" -> BitAction.NOD
            else -> BitAction.NOD
        }
        dialogBitController.perform(actionFeedback)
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
        dialogBitController.perform(BitAction.CELEBRATE)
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

    LaunchedEffect(state.taskState, state.didHideForStage) {
        if (state.taskState == BitTaskState.RUNNING && !state.didHideForStage) {
            session.markHiddenForStage()
            onBack()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(visuals.pageBackground)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        BitChatTopBar(
            mode = mode,
            menuExpanded = modeMenuExpanded,
            onBack = {
                dialogBitController.perform(BitAction.NOD)
                onBack()
            },
            onNewChat = {
                session.clearConversation()
                dialogBitController.perform(BitAction.REFRESH)
            },
            onMenuExpandedChange = {
                modeMenuExpanded = it
                if (it) dialogBitController.perform(BitAction.NOD)
            },
            onModeSelected = { selected ->
                mode = selected
                modeMenuExpanded = false
                dialogBitController.perform(
                    if (selected == BitChatMode.MUSIC) BitAction.NOD else BitAction.SCAN
                )
            },
            danceEnabled = danceEnabled,
            onDanceEnabledChange = { enabled ->
                scope.launch { host.playbackExtrasPreferences.setBitDanceEnabled(enabled) }
                // 设置开关只做轻微点头微弹 + 单次眨眼，不旋转/不夸大动作
                dialogBitController.perform(BitAction.NOD)
            },
        )

        if (!consent.agentGranted) {
            BitConsentScreen(
                consentStore = host.consentStore,
                onEnabled = { },
                onBack = null,
                modifier = Modifier.weight(1f),
            )
        } else {
            val stageHeight by animateDpAsState(
                targetValue = if (state.messages.isEmpty()) 196.dp else 102.dp,
                animationSpec = BitSpatialDpSpring,
                label = "bitStageHeight",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(stageHeight),
                contentAlignment = Alignment.Center,
            ) {
                BitMascotCanvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(stageHeight),
                    mood = dialogMood,
                    controller = dialogBitController,
                    radiusFactor = 0.29f,
                    bodyColor = visuals.accent,
                    faceColor = visuals.onAccent,
                    accentColor = visuals.hudText,
                    enableSensors = true,
                    danceBpm = 96f,
                    audioEnergy = if (isPlaying) audioEnergy else 0f,
                )
            }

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
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (state.messages.isEmpty()) {
                    item(key = "bit.welcome") {
                        BitWelcome(
                            currentSong = currentSong,
                            showProviderGuide = !aiAvailable,
                            onConfigureAi = { onOpenSettingsCategory("ai_integration") },
                            onSuggestion = { sendPrompt(it) },
                        )
                    }
                } else {
                    state.messages.forEach { message ->
                        item(key = message.id) {
                            BitMessageRow(
                                message = message,
                                onAction = ::handleAction,
                                onPlaySong = ::playSong,
                            )
                        }
                    }
                }
                item(key = "bit.bottom") { Spacer(Modifier.height(1.dp)) }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(visuals.pageBackground)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(horizontal = 14.dp)
                    .padding(top = 8.dp, bottom = 10.dp),
            ) {
                BitComposer(
                    inputText = state.inputText,
                    taskState = state.taskState,
                    runningStepIndex = state.runningStepIndex,
                    runningStepCount = state.runningStepCount,
                    contextTitle = currentSong?.title,
                    contextArtist = currentSong?.displayArtist,
                    contextEnabled = contextEnabled,
                    isListening = isListening,
                    onToggleContext = {
                        contextEnabled = !contextEnabled
                        dialogBitController.perform(if (contextEnabled) BitAction.PEEK else BitAction.NOD)
                    },
                    onToggleListening = ::toggleVoiceInput,
                    onInputChange = session::updateInput,
                    onSend = { sendPrompt(state.inputText) },
                    onStop = {
                        dialogBitController.perform(BitAction.NOD)
                        session.stop()
                    },
                )
            }
        }
    }
}

@Composable
private fun BitChatTopBar(
    mode: BitChatMode,
    menuExpanded: Boolean,
    onBack: () -> Unit,
    onNewChat: () -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit,
    onModeSelected: (BitChatMode) -> Unit,
    danceEnabled: Boolean,
    onDanceEnabledChange: (Boolean) -> Unit,
) {
    val visuals = LocalBitVisuals.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 10.dp),
    ) {
        BitPressCircleButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterStart),
            size = 38.dp,
            containerColor = Color.Transparent,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.bit_settings_back),
                tint = visuals.textPrimary,
                modifier = Modifier.size(20.dp),
            )
        }

        Box(
            modifier = Modifier.align(Alignment.Center),
            contentAlignment = Alignment.Center,
        ) {
            BitPressPill(
                onClick = { onMenuExpandedChange(!menuExpanded) },
                containerColor = visuals.cardBackground,
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Text(
                    text = "Bit · ${mode.label()}",
                    color = visuals.hudText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = stringResource(R.string.bit_chat_mode_toggle_cd),
                    tint = visuals.textSecondary,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(18.dp),
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { onMenuExpandedChange(false) },
                modifier = Modifier.width(232.dp),
                shape = RoundedCornerShape(22.dp),
                containerColor = visuals.cardBackground,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                BitChatMode.entries.forEach { item ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = item.label(),
                                color = visuals.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (item == mode) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = when (item) {
                                    BitChatMode.MUSIC -> Icons.Rounded.MusicNote
                                    BitChatMode.LIBRARY -> Icons.Rounded.Search
                                    BitChatMode.TAGS -> Icons.Rounded.Build
                                },
                                contentDescription = null,
                                tint = if (item == mode) visuals.accent else visuals.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = if (item == mode) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = visuals.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = { onModeSelected(item) },
                    )
                }
                Spacer(Modifier.height(4.dp))
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.bit_chat_dance),
                            color = visuals.textPrimary,
                            fontSize = 14.sp,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = if (danceEnabled) visuals.accent else visuals.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = {
                        Switch(
                            checked = danceEnabled,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = visuals.onAccent,
                                checkedTrackColor = visuals.accent,
                                uncheckedThumbColor = visuals.textSecondary,
                                uncheckedTrackColor = visuals.cardElevated,
                                uncheckedBorderColor = Color.Transparent,
                                checkedBorderColor = Color.Transparent,
                            ),
                        )
                    },
                    onClick = { onDanceEnabledChange(!danceEnabled) },
                )
            }
        }

        BitPressCircleButton(
            onClick = onNewChat,
            modifier = Modifier.align(Alignment.CenterEnd),
            size = 38.dp,
            containerColor = Color.Transparent,
        ) {
            Icon(
                imageVector = Icons.Rounded.AddComment,
                contentDescription = stringResource(R.string.bit_chat_new),
                tint = visuals.textPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun BitWelcome(
    currentSong: Song?,
    showProviderGuide: Boolean,
    onConfigureAi: () -> Unit,
    onSuggestion: (String) -> Unit,
) {
    val visuals = LocalBitVisuals.current
    val quickPrompts = listOf(
        stringResource(R.string.bit_chat_quick_continue) to stringResource(R.string.bit_chat_prompt_continue),
        stringResource(R.string.bit_chat_quick_similar) to stringResource(R.string.bit_chat_prompt_similar),
        stringResource(R.string.bit_chat_quick_queue) to stringResource(R.string.bit_chat_prompt_queue),
        stringResource(R.string.bit_chat_quick_tags) to stringResource(R.string.bit_chat_prompt_tags),
    )
    val subtitle = currentSong?.title?.takeIf { it.isNotBlank() }?.let { title ->
        stringResource(R.string.bit_chat_welcome_subtitle_playing, title)
    } ?: stringResource(R.string.bit_chat_welcome_subtitle_idle)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.bit_chat_welcome_title),
                color = visuals.hudText,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            )
            Text(
                text = subtitle,
                color = visuals.textSecondary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 28.sp,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            quickPrompts.forEach { (label, prompt) ->
                BitPressPill(
                    onClick = { onSuggestion(prompt) },
                    containerColor = visuals.cardBackground,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.height(40.dp),
                ) {
                    Text(
                        text = label,
                        color = visuals.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
        if (showProviderGuide) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(visuals.cardBackground)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.bit_provider_guide_title),
                    color = visuals.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.bit_provider_guide_detail),
                    color = visuals.textSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                )
                BitPressPill(
                    onClick = onConfigureAi,
                    containerColor = visuals.accentDeep,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        text = stringResource(R.string.bit_provider_guide_action),
                        color = visuals.hudText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun BitMessageRow(
    message: BitMessage,
    onAction: (BitCardAction) -> Unit,
    onPlaySong: (BitSongRef) -> Unit,
) {
    if (message.role == BitRole.USER) {
        val visuals = LocalBitVisuals.current
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val maxBubbleWidth = maxWidth * 0.82f
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = message.cards.firstOrNull()?.text.orEmpty(),
                    color = visuals.textPrimary,
                    fontSize = 14.5.sp,
                    lineHeight = 22.sp,
                    modifier = Modifier
                        .widthIn(max = maxBubbleWidth)
                        .clip(
                            RoundedCornerShape(
                                topStart = 22.dp,
                                topEnd = 22.dp,
                                bottomEnd = 6.dp,
                                bottomStart = 22.dp,
                            )
                        )
                        .background(visuals.cardElevated)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    } else {
        val visuals = LocalBitVisuals.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            BitReplyMark(modifier = Modifier.padding(top = 2.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                message.cards.forEach { card ->
                    BitCardView(
                        card = card,
                        onAction = onAction,
                        onPlaySong = onPlaySong,
                    )
                }
                if (message.state == BitMessageState.STOPPED) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            tint = visuals.warning,
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = stringResource(R.string.bit_status_stopped),
                            color = visuals.warning,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
}

/** 24dp 翡翠圆形四角星标识。 */
@Composable
private fun BitReplyMark(modifier: Modifier = Modifier) {
    val visuals = LocalBitVisuals.current
    Canvas(modifier = modifier.size(24.dp)) {
        val radius = size.minDimension / 2f
        drawCircle(color = visuals.accent, radius = radius, center = center)
        val outer = radius * 0.56f
        val inner = outer * 0.30f
        val path = Path()
        for (i in 0 until 8) {
            val angle = -PI / 2 + i * PI / 4
            val r = if (i % 2 == 0) outer else inner
            val x = center.x + (cos(angle) * r).toFloat()
            val y = center.y + (sin(angle) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color = visuals.onAccent)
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
