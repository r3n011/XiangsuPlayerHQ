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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.bit.BitActionCategory
import com.theveloper.pixelplay.data.bit.BitConsentState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** 设置页内的「Bit 智能体」管理页。 */
@Composable
fun BitSettingsScreen(
    host: BitHost,
    onBack: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier = Modifier
) = BitTheme {
    BitSettingsContent(host, onBack, onOpenChat, onOpenAiSettings, modifier)
}

@Composable
private fun BitSettingsContent(
    host: BitHost,
    onBack: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier
) {
    val visuals = LocalBitVisuals.current
    val session = host.session
    val consent by host.consentStore.state.collectAsStateWithLifecycle(
        initialValue = BitConsentState()
    )
    val sessionState by session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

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

    var totalActions by remember { mutableIntStateOf(0) }
    var categories by remember { mutableStateOf<List<Pair<BitActionCategory, Int>>>(emptyList()) }
    var showAllCapabilities by remember { mutableStateOf(false) }
    var showRevokeConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(host.registry) {
        host.registry.reload()
        totalActions = host.registry.actionCount
        categories = host.registry.categorySummary()
    }

    val displayedCategories = if (showAllCapabilities) categories else categories.take(4)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(visuals.pageBackground)
            // ⚡ 顶栏让出状态栏，避免被通知栏压住
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.bit_settings_back),
                    tint = visuals.textPrimary
                )
            }
            Text(
                text = stringResource(R.string.bit_settings_title),
                color = visuals.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            BitSettingsHero(
                isBusy = sessionState.isBusy,
                fullyAuthorized = consent.isFullyAuthorized,
                totalActions = totalActions,
                onOpenChat = onOpenChat
            )

            BitSettingsSection(
                title = stringResource(R.string.bit_settings_section_auth),
                detail = stringResource(R.string.bit_settings_section_auth_desc)
            ) {
                BitSettingsCard {
                    BitStatusRow(
                        title = stringResource(R.string.bit_settings_agent_row_title),
                        detail = stringResource(R.string.bit_settings_agent_row_detail),
                        granted = consent.agentGranted
                    )
                    BitSettingsDivider()
                    BitStatusRow(
                        title = stringResource(R.string.bit_settings_ai_row_title),
                        detail = stringResource(R.string.bit_settings_ai_row_detail),
                        granted = consent.aiGranted
                    )
                    consent.grantedAt?.let { grantedAt ->
                        BitSettingsDivider()
                        BitInfoRow(
                            title = stringResource(R.string.bit_settings_granted_at),
                            value = BitDateFormatter.format(Date(grantedAt))
                        )
                    }
                }
            }

            BitSettingsSection(
                title = stringResource(R.string.bit_settings_section_model),
                detail = stringResource(R.string.bit_settings_section_model_desc)
            ) {
                BitSettingsCard {
                    BitInfoRow(
                        title = stringResource(R.string.bit_settings_provider),
                        value = provider.displayName,
                        tint = if (keyConfigured) visuals.success else visuals.warning
                    )
                    BitSettingsDivider()
                    BitInfoRow(
                        title = stringResource(R.string.bit_settings_credential),
                        value = stringResource(
                            if (keyConfigured) R.string.bit_settings_available else R.string.bit_settings_unconfigured
                        ),
                        tint = if (keyConfigured) visuals.success else visuals.error
                    )
                    if (!keyConfigured) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(visuals.warning.copy(alpha = 0.07f))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = visuals.warning,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(R.string.bit_settings_key_missing),
                                color = visuals.warning,
                                fontSize = 10.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    BitSettingsDivider()
                    BitActionRow(
                        title = stringResource(R.string.bit_settings_open_ai),
                        value = null,
                        onClick = onOpenAiSettings
                    )
                }
            }

            BitSettingsSection(
                title = stringResource(R.string.bit_settings_section_capability),
                detail = stringResource(
                    R.string.bit_settings_capability_desc,
                    totalActions,
                    categories.size
                )
            ) {
                BitSettingsCard {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        displayedCategories.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { (category, count) ->
                                    BitCapabilityTile(
                                        category = category,
                                        count = count,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (categories.size > 4) {
                        BitSettingsDivider()
                        BitActionRow(
                            title = stringResource(
                                if (showAllCapabilities) {
                                    R.string.bit_settings_collapse
                                } else {
                                    R.string.bit_settings_show_all
                                },
                                categories.size
                            ),
                            value = null,
                            onClick = { showAllCapabilities = !showAllCapabilities }
                        )
                    }
                }
            }

            BitSettingsSection(title = stringResource(R.string.bit_settings_section_session)) {
                BitSettingsCard {
                    BitActionRow(
                        title = stringResource(R.string.bit_settings_clear),
                        value = stringResource(
                            if (sessionState.messages.isEmpty()) {
                                R.string.bit_settings_clear_empty
                            } else {
                                R.string.bit_settings_clear_count
                            },
                            sessionState.messages.size
                        ),
                        onClick = { session.clearConversation() }
                    )
                    BitSettingsDivider()
                    BitActionRow(
                        title = stringResource(R.string.bit_settings_revoke),
                        value = stringResource(R.string.bit_settings_revoke_detail),
                        destructive = true,
                        onClick = { showRevokeConfirm = true }
                    )
                }
            }
        }
    }

    if (showRevokeConfirm) {
        AlertDialog(
            onDismissRequest = { showRevokeConfirm = false },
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
                        session.stop()
                        scope.launch { host.consentStore.revokeAll() }
                    }
                ) {
                    Text(
                        text = stringResource(R.string.bit_settings_revoke_confirm_action),
                        color = visuals.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeConfirm = false }) {
                    Text(stringResource(R.string.bit_settings_cancel))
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
) = BitTheme {
    BitSettingsEntryCardContent(onClick, modifier)
}

@Composable
private fun BitSettingsEntryCardContent(
    onClick: () -> Unit,
    modifier: Modifier
) {
    val visuals = LocalBitVisuals.current
    val host = rememberBitHost()
    val consent by host.consentStore.state.collectAsStateWithLifecycle(
        initialValue = BitConsentState()
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(visuals.cardBackground)
            .border(
                1.dp,
                visuals.accent.copy(alpha = 0.14f),
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BitOrb(
            size = 30.dp,
            glowIntensity = if (consent.isFullyAuthorized) 0.9f else 0.4f,
            isActive = consent.isFullyAuthorized
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.bit_settings_title),
                color = visuals.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(
                    if (consent.isFullyAuthorized) {
                        R.string.bit_settings_status_enabled
                    } else {
                        R.string.bit_settings_subtitle_pending
                    }
                ),
                color = visuals.textSecondary,
                fontSize = 11.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = visuals.textDisabled,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun BitSettingsHero(
    isBusy: Boolean,
    fullyAuthorized: Boolean,
    totalActions: Int,
    onOpenChat: () -> Unit
) {
    val visuals = LocalBitVisuals.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(visuals.cardBackground)
            .border(
                1.dp,
                visuals.accent.copy(alpha = 0.16f),
                RoundedCornerShape(20.dp)
            )
            .bitGlowRing(
                active = isBusy,
                cornerRadius = 20.dp,
                lineWidth = 1.6.dp,
                intensity = 0.6f
            )
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BitOrb(
                    size = 44.dp,
                    glowIntensity = if (fullyAuthorized) 0.9f else 0.4f,
                    isActive = fullyAuthorized
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bit_title),
                            color = visuals.textPrimary,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(
                                if (fullyAuthorized) {
                                    R.string.bit_settings_status_enabled
                                } else {
                                    R.string.bit_settings_status_pending
                                }
                            ),
                            color = if (fullyAuthorized) {
                                visuals.accentText
                            } else {
                                visuals.warning
                            },
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    (if (fullyAuthorized) {
                                        visuals.accent
                                    } else {
                                        visuals.warning
                                    }).copy(alpha = 0.13f)
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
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
                        color = visuals.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(visuals.accentGradient))
                    .clickable(onClick = onOpenChat)
                    .height(42.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(
                        if (fullyAuthorized) {
                            R.string.bit_settings_start_chat
                        } else {
                            R.string.bit_settings_finish_auth
                        }
                    ),
                    color = visuals.onAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = visuals.onAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun BitSettingsSection(
    title: String,
    detail: String? = null,
    content: @Composable () -> Unit
) {
    val visuals = LocalBitVisuals.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                color = visuals.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            if (detail != null) {
                Text(
                    text = detail,
                    color = visuals.textDisabled,
                    fontSize = 10.sp
                )
            }
            Spacer(Modifier.weight(1f))
        }
        content()
    }
}

@Composable
private fun BitSettingsCard(content: @Composable () -> Unit) {
    val visuals = LocalBitVisuals.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(visuals.cardBackground)
            .border(
                1.dp,
                visuals.stroke,
                RoundedCornerShape(16.dp)
            )
    ) {
        content()
    }
}

@Composable
private fun BitSettingsDivider() {
    val visuals = LocalBitVisuals.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 50.dp)
            .height(1.dp)
            .background(visuals.divider)
    )
}

@Composable
private fun BitStatusRow(
    title: String,
    detail: String,
    granted: Boolean
) {
    val visuals = LocalBitVisuals.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(visuals.accent.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                tint = if (granted) visuals.accent else visuals.textDisabled,
                modifier = Modifier.size(15.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = visuals.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = detail,
                color = visuals.textSecondary,
                fontSize = 10.5.sp
            )
        }
        Text(
            text = stringResource(
                if (granted) R.string.bit_settings_granted else R.string.bit_settings_not_granted
            ),
            color = if (granted) visuals.success else visuals.warning,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun BitInfoRow(
    title: String,
    value: String,
    tint: Color? = null
) {
    val visuals = LocalBitVisuals.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            color = visuals.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = tint ?: visuals.textSecondary,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BitActionRow(
    title: String,
    value: String?,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    val visuals = LocalBitVisuals.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (destructive) visuals.error else visuals.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            if (value != null) {
                Text(
                    text = value,
                    color = visuals.textSecondary,
                    fontSize = 10.5.sp
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = visuals.textDisabled,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun BitCapabilityTile(
    category: BitActionCategory,
    count: Int,
    modifier: Modifier = Modifier
) {
    val visuals = LocalBitVisuals.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(visuals.accent.copy(alpha = 0.05f))
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(visuals.accent.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = visuals.accent,
                modifier = Modifier.size(13.dp)
            )
        }
        Column {
            Text(
                text = category.displayName,
                color = visuals.textPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.bit_settings_capability_item, count),
                color = visuals.textSecondary,
                fontSize = 9.5.sp
            )
        }
    }
}

private val BitDateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
