package com.theveloper.pixelplay.presentation.bit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.bit.BitActionCategory
import com.theveloper.pixelplay.data.bit.BitConsentState
import com.theveloper.pixelplay.ui.components.BitAction
import com.theveloper.pixelplay.ui.components.BitMascotCanvas
import com.theveloper.pixelplay.ui.components.BitMood
import com.theveloper.pixelplay.ui.components.rememberBitController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** 设置页内的「Bit 智能体」管理页（M3E 设计）。 */
@Composable
fun BitSettingsScreen(
    host: BitHost,
    onBack: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberBitSettingsPalette()
    val session = host.session
    val consent by host.consentStore.state.collectAsStateWithLifecycle(
        initialValue = BitConsentState()
    )
    val sessionState by session.state.collectAsStateWithLifecycle()
    val bitDanceEnabled by host.playbackExtrasPreferences.bitDanceEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    val playerState by host.playbackStateHolder.stablePlayerState
        .collectAsStateWithLifecycle()
    val audioEnergy by host.dualPlayerEngine.bitDanceEnergy
        .collectAsStateWithLifecycle(initialValue = 0f)
    val scope = rememberCoroutineScope()
    val bitController = rememberBitController()

    val providerName by host.aiPreferences.aiProvider.collectAsStateWithLifecycle(
        initialValue = "GEMINI"
    )
    val provider = remember(providerName) { AiProvider.fromString(providerName) }
    val apiKeyFlow = remember(provider, host.aiPreferences) {
        host.aiPreferences.getApiKey(provider)
    }
    val apiKey by apiKeyFlow.collectAsStateWithLifecycle(initialValue = "")
    val proxyAvailable = remember { host.researchAiClient.isProxyAvailable() }
    val keyConfigured = proxyAvailable || apiKey.isNotBlank()

    var categories by remember { mutableStateOf<List<Pair<BitActionCategory, Int>>>(emptyList()) }
    var showAllCapabilities by remember { mutableStateOf(false) }
    var showRevokeConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(host.registry) {
        host.registry.reload()
        categories = host.registry.categorySummary()
    }

    val enabledCategories = categories
    val enabledActionCount = categories.sumOf { it.second }
    val displayedCategories = if (showAllCapabilities) categories else categories.take(4)

    // 能力卡片只做展示与轻微点头反馈，不能再停用分类（否则 Bit 会丢失大量可执行动作）。
    LaunchedEffect(host.playbackExtrasPreferences) {
        host.playbackExtrasPreferences.setBitDisabledCategories(emptySet())
        host.registry.setDisabledCategories(emptySet())
    }

    val isPlaying = playerState.isPlaying
    val heroMood = when {
        !consent.agentGranted || !consent.aiGranted -> BitMood.IDLE
        bitDanceEnabled && isPlaying -> BitMood.DANCING
        isPlaying -> BitMood.GROOVE
        else -> BitMood.IDLE
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BitPressCircleButton(
                onClick = onBack,
                size = 40.dp,
                containerColor = palette.mid
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.bit_settings_back),
                    tint = palette.onSurface,
                    modifier = Modifier.size(21.dp)
                )
            }
            Text(
                text = stringResource(R.string.bit_settings_title),
                color = palette.onSurface,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 38.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            BitSettingsHero(
                palette = palette,
                fullyAuthorized = consent.isFullyAuthorized,
                totalActions = enabledActionCount,
                mood = heroMood,
                isPlaying = isPlaying,
                audioEnergy = audioEnergy,
                controller = bitController,
                onOpenChat = {
                    bitController.perform(BitAction.NOD)
                    onOpenChat()
                }
            )

            M3ESection(
                palette = palette,
                title = stringResource(R.string.bit_settings_section_auth),
                detail = stringResource(R.string.bit_settings_section_auth_desc)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_agent_row_title),
                        subtitle = stringResource(R.string.bit_settings_agent_row_detail),
                        isFirst = true,
                        onClick = {
                            bitController.perform(BitAction.NOD)
                            scope.launch {
                                host.consentStore.setAgentGranted(!consent.agentGranted)
                            }
                        },
                        trailing = {
                            M3ESwitch(checked = consent.agentGranted, palette = palette)
                        }
                    )
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_ai_row_title),
                        subtitle = stringResource(R.string.bit_settings_ai_row_detail),
                        onClick = {
                            bitController.perform(BitAction.NOD)
                            scope.launch {
                                host.consentStore.setAiGranted(!consent.aiGranted)
                            }
                        },
                        trailing = {
                            M3ESwitch(checked = consent.aiGranted, palette = palette)
                        }
                    )
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_granted_at),
                        isLast = true,
                        trailing = {
                            Text(
                                text = consent.grantedAt?.let { BitDateFormatter.format(Date(it)) } ?: "—",
                                color = palette.onSurfaceVariant,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    )
                }
            }

            M3ESection(
                palette = palette,
                title = stringResource(R.string.bit_settings_section_model),
                detail = stringResource(R.string.bit_settings_section_model_desc)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_provider),
                        isFirst = true,
                        trailing = {
                            M3EValuePill(text = provider.displayName, palette = palette)
                        }
                    )
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_credential),
                        trailing = {
                            M3EValuePill(
                                text = stringResource(
                                    if (keyConfigured) {
                                        R.string.bit_settings_available
                                    } else {
                                        R.string.bit_settings_unconfigured
                                    }
                                ),
                                palette = palette,
                                containerColor = if (keyConfigured) {
                                    palette.primaryContainer
                                } else {
                                    palette.errorContainer
                                },
                                contentColor = if (keyConfigured) {
                                    palette.onPrimaryContainer
                                } else {
                                    palette.onErrorContainer
                                }
                            )
                        }
                    )
                    if (!keyConfigured) {
                        M3ERow(
                            palette = palette,
                            title = stringResource(R.string.bit_settings_key_missing),
                            warning = true,
                            trailing = {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = palette.onErrorContainer.copy(alpha = 0.8f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    }
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_open_ai),
                        isLast = true,
                        onClick = {
                            bitController.perform(BitAction.NOD)
                            onOpenAiSettings()
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = palette.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }

            M3ESection(
                palette = palette,
                title = stringResource(R.string.bit_settings_section_capability),
                detail = stringResource(
                    R.string.bit_settings_capability_desc,
                    enabledActionCount,
                    enabledCategories.size
                )
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    displayedCategories.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { (category, count) ->
                                M3ECapabilityCard(
                                    category = category,
                                    count = count,
                                    enabled = true,
                                    palette = palette,
                                    onClick = { bitController.perform(BitAction.NOD) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    if (categories.size > 4) {
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (showAllCapabilities) 180f else 0f,
                            animationSpec = BitSpatialSpring,
                            label = "bitSettingsExpandChevron"
                        )
                        BitPressPill(
                            onClick = {
                                bitController.perform(BitAction.NOD)
                                showAllCapabilities = !showAllCapabilities
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            containerColor = palette.low,
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            restCorner = 22.dp,
                            pressedCorner = 14.dp
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(
                                        if (showAllCapabilities) {
                                            R.string.bit_settings_collapse
                                        } else {
                                            R.string.bit_settings_show_all
                                        },
                                        categories.size
                                    ),
                                    color = palette.onSurface,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = palette.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { rotationZ = chevronRotation }
                                )
                            }
                        }
                    }
                }
            }

            M3ESection(
                palette = palette,
                title = stringResource(R.string.bit_settings_section_session)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_dance_title),
                        subtitle = stringResource(R.string.bit_settings_dance_detail),
                        isFirst = true,
                        onClick = {
                            bitController.perform(BitAction.NOD)
                            scope.launch {
                                host.playbackExtrasPreferences.setBitDanceEnabled(!bitDanceEnabled)
                            }
                        },
                        trailing = {
                            M3ESwitch(checked = bitDanceEnabled, palette = palette)
                        }
                    )
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_clear),
                        subtitle = stringResource(
                            if (sessionState.messages.isEmpty()) {
                                R.string.bit_settings_clear_empty
                            } else {
                                R.string.bit_settings_clear_count
                            },
                            sessionState.messages.size
                        ),
                        onClick = {
                            bitController.perform(BitAction.REFRESH)
                            session.clearConversation()
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = palette.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                    M3ERow(
                        palette = palette,
                        title = stringResource(R.string.bit_settings_revoke),
                        subtitle = stringResource(R.string.bit_settings_revoke_detail),
                        isLast = true,
                        destructive = true,
                        onClick = {
                            bitController.perform(BitAction.NOD)
                            showRevokeConfirm = true
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = palette.onErrorContainer.copy(alpha = 0.7f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }
        }
    }

    if (showRevokeConfirm) {
        AlertDialog(
            onDismissRequest = { showRevokeConfirm = false },
            containerColor = palette.mid,
            titleContentColor = palette.onSurface,
            textContentColor = palette.onSurfaceVariant,
            title = {
                Text(stringResource(R.string.bit_settings_revoke_confirm_title))
            },
            text = {
                Text(stringResource(R.string.bit_settings_revoke_confirm_message))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRevokeConfirm = false
                        bitController.perform(BitAction.NOD)
                        session.stop()
                        scope.launch { host.consentStore.revokeAll() }
                    }
                ) {
                    Text(
                        text = stringResource(R.string.bit_settings_revoke_confirm_action),
                        color = palette.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeConfirm = false }) {
                    Text(
                        text = stringResource(R.string.bit_settings_cancel),
                        color = palette.onSurfaceVariant
                    )
                }
            }
        )
    }
}

/** 设置页 AI 分组里的 Bit 入口卡。 */
@Composable
fun BitSettingsEntryCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberBitSettingsPalette()
    val host = rememberBitHost()
    val consent by host.consentStore.state.collectAsStateWithLifecycle(
        initialValue = BitConsentState()
    )
    val controller = rememberBitController()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = BitSpatialSpring,
        label = "bitEntryScale"
    )
    val background by animateColorAsState(
        targetValue = if (pressed) palette.mid else palette.low,
        animationSpec = tween(160),
        label = "bitEntryBackground"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(24.dp))
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    controller.perform(BitAction.NOD)
                    onClick()
                }
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.stage),
            contentAlignment = Alignment.Center
        ) {
            BitMascotCanvas(
                modifier = Modifier.fillMaxSize(),
                mood = BitMood.IDLE,
                controller = controller,
                radiusFactor = 0.34f,
                bodyColor = palette.primary,
                faceColor = palette.onPrimary,
                accentColor = palette.onPrimaryContainer,
                enableSensors = false
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.bit_settings_title),
                color = palette.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(
                    if (consent.isFullyAuthorized) {
                        R.string.bit_settings_status_enabled
                    } else {
                        R.string.bit_settings_subtitle_pending
                    }
                ),
                color = palette.onSurfaceVariant,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = palette.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun BitSettingsHero(
    palette: BitSettingsPalette,
    fullyAuthorized: Boolean,
    totalActions: Int,
    mood: BitMood,
    isPlaying: Boolean,
    audioEnergy: Float,
    controller: com.theveloper.pixelplay.ui.components.BitController,
    onOpenChat: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(palette.hero)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(palette.stage),
                contentAlignment = Alignment.Center
            ) {
                BitMascotCanvas(
                    modifier = Modifier.fillMaxSize(),
                    mood = mood,
                    controller = controller,
                    radiusFactor = 0.33f,
                    bodyColor = palette.primary,
                    faceColor = palette.onPrimary,
                    accentColor = palette.onPrimaryContainer,
                    danceBpm = 96f,
                    audioEnergy = if (isPlaying) audioEnergy else 0f
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.bit_title),
                        color = palette.heroTitle,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.8).sp
                    )
                    Row(
                        modifier = Modifier
                            .height(24.dp)
                            .clip(CircleShape)
                            .background(palette.primaryContainer)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(palette.primary)
                        )
                        Text(
                            text = stringResource(
                                if (fullyAuthorized) {
                                    R.string.bit_settings_status_enabled
                                } else {
                                    R.string.bit_settings_status_pending
                                }
                            ),
                            color = palette.primary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = stringResource(
                        if (fullyAuthorized) {
                            R.string.bit_settings_subtitle_authorized
                        } else {
                            R.string.bit_settings_subtitle_pending
                        },
                        totalActions
                    ),
                    color = palette.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 18.sp
                )
            }
        }
        BitPressPill(
            onClick = onOpenChat,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            containerColor = palette.primary,
            contentPadding = PaddingValues(horizontal = 22.dp),
            restCorner = 27.dp,
            pressedCorner = 18.dp
        ) {
            Text(
                text = stringResource(
                    if (fullyAuthorized) {
                        R.string.bit_settings_start_chat
                    } else {
                        R.string.bit_settings_finish_auth
                    }
                ),
                color = palette.onPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = palette.onPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun M3ESection(
    palette: BitSettingsPalette,
    title: String,
    detail: String? = null,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = palette.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.1.sp
            )
            if (detail != null) {
                Spacer(Modifier.weight(1f))
                Text(
                    text = detail,
                    color = palette.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
        }
        content()
    }
}

@Composable
private fun M3ERow(
    palette: BitSettingsPalette,
    title: String,
    subtitle: String? = null,
    isFirst: Boolean = false,
    isLast: Boolean = false,
    destructive: Boolean = false,
    warning: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {}
) {
    val shape = groupShape(isFirst, isLast)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val isClickable = onClick != null
    val scale by animateFloatAsState(
        targetValue = if (pressed && isClickable) 0.985f else 1f,
        animationSpec = BitSpatialSpring,
        label = "m3RowScale"
    )
    val targetBackground = when {
        destructive || warning -> palette.errorContainer
        pressed && isClickable -> palette.mid
        else -> palette.low
    }
    val background by animateColorAsState(
        targetValue = targetBackground,
        animationSpec = tween(160),
        label = "m3RowBackground"
    )
    val isErrorRow = destructive || warning
    val titleColor = if (isErrorRow) palette.onErrorContainer else palette.onSurface
    val subtitleColor = if (isErrorRow) {
        palette.onErrorContainer.copy(alpha = 0.75f)
    } else {
        palette.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(background)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                color = titleColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 19.5.sp
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = subtitleColor,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 17.5.sp
                )
            }
        }
        trailing()
    }
}

@Composable
private fun M3ESwitch(
    checked: Boolean,
    palette: BitSettingsPalette
) {
    val thumbSize by animateDpAsState(
        targetValue = if (checked) 24.dp else 18.dp,
        animationSpec = BitSpatialDpSpring,
        label = "m3SwitchThumbSize"
    )
    val thumbX by animateDpAsState(
        targetValue = if (checked) 24.dp else 7.dp,
        animationSpec = BitSpatialDpSpring,
        label = "m3SwitchThumbX"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) palette.primary else palette.highest,
        animationSpec = tween(180),
        label = "m3SwitchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) palette.onPrimary else palette.onSurfaceVariant,
        animationSpec = tween(180),
        label = "m3SwitchThumb"
    )

    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = thumbX.roundToPx(),
                        y = ((32.dp - thumbSize) / 2).roundToPx()
                    )
                }
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun M3EValuePill(
    text: String,
    palette: BitSettingsPalette,
    containerColor: Color = palette.primaryContainer,
    contentColor: Color = palette.onPrimaryContainer
) {
    Text(
        text = text,
        color = contentColor,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    )
}

@Composable
private fun M3ECapabilityCard(
    category: BitActionCategory,
    count: Int,
    enabled: Boolean,
    palette: BitSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = BitSpatialSpring,
        label = "m3CapabilityScale"
    )
    val background by animateColorAsState(
        targetValue = if (enabled) palette.mid else palette.low,
        animationSpec = tween(180),
        label = "m3CapabilityBackground"
    )
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(22.dp))
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = count.toString(),
                color = if (enabled) palette.primary else palette.onSurfaceVariant,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.5).sp,
                lineHeight = 26.sp
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (enabled) palette.primaryContainer else palette.highest
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = if (enabled) {
                        palette.primary
                    } else {
                        palette.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = category.displayName,
            color = if (enabled) palette.onSurface else palette.onSurfaceVariant,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.bit_settings_capability_item, count),
            color = palette.onSurfaceVariant,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

private fun groupShape(isFirst: Boolean, isLast: Boolean): RoundedCornerShape = when {
    isFirst && isLast -> RoundedCornerShape(24.dp)
    isFirst -> RoundedCornerShape(
        topStart = 24.dp,
        topEnd = 24.dp,
        bottomStart = 6.dp,
        bottomEnd = 6.dp
    )
    isLast -> RoundedCornerShape(
        topStart = 6.dp,
        topEnd = 6.dp,
        bottomStart = 24.dp,
        bottomEnd = 24.dp
    )
    else -> RoundedCornerShape(6.dp)
}

private data class BitSettingsPalette(
    val surface: Color,
    val low: Color,
    val mid: Color,
    val high: Color,
    val highest: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val hero: Color,
    val stage: Color,
    val heroTitle: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color
)

@Composable
private fun rememberBitSettingsPalette(): BitSettingsPalette {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    return remember(scheme, dark) {
        if (dark) {
            BitSettingsPalette(
                surface = Color(0xFF0E1311),
                low = Color(0xFF151C19),
                mid = Color(0xFF1B2421),
                high = Color(0xFF232F2B),
                highest = Color(0xFF2C3A35),
                onSurface = Color(0xFFE7EFEA),
                onSurfaceVariant = Color(0xFF95A69E),
                primary = Color(0xFF7CEBC6),
                onPrimary = Color(0xFF053224),
                primaryContainer = Color(0xFF19382F),
                onPrimaryContainer = Color(0xFFC4FBE6),
                hero = Color(0xFF152621),
                stage = Color(0xFF10201B),
                heroTitle = Color(0xFFE3FFF4),
                error = Color(0xFFFFB4AB),
                errorContainer = Color(0xFF381C1F),
                onErrorContainer = Color(0xFFFFDAD6)
            )
        } else {
            BitSettingsPalette(
                surface = scheme.background,
                low = scheme.surfaceContainerLow,
                mid = scheme.surfaceContainer,
                high = scheme.surfaceContainerHigh,
                highest = scheme.surfaceContainerHighest,
                onSurface = scheme.onSurface,
                onSurfaceVariant = scheme.onSurfaceVariant,
                primary = scheme.primary,
                onPrimary = scheme.onPrimary,
                primaryContainer = scheme.primaryContainer,
                onPrimaryContainer = scheme.onPrimaryContainer,
                hero = scheme.surfaceContainerLow,
                stage = scheme.surfaceContainer,
                heroTitle = scheme.onSurface,
                error = scheme.error,
                errorContainer = scheme.errorContainer,
                onErrorContainer = scheme.onErrorContainer
            )
        }
    }
}

private val BitDateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
