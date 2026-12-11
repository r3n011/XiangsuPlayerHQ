package com.theveloper.pixelplay.presentation.bit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.bit.BitAgreementTexts
import com.theveloper.pixelplay.data.bit.BitConsentState
import com.theveloper.pixelplay.data.bit.BitConsentStore
import kotlinx.coroutines.launch

/** Bit 双授权引导页。 */
@Composable
fun BitConsentScreen(
    consentStore: BitConsentStore,
    onEnabled: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) = BitTheme {
    BitConsentContent(consentStore, onEnabled, onBack, modifier)
}

@Composable
private fun BitConsentContent(
    consentStore: BitConsentStore,
    onEnabled: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier
) {
    val visuals = LocalBitVisuals.current
    val consent by consentStore.state.collectAsStateWithLifecycle(initialValue = BitConsentState())
    val scope = rememberCoroutineScope()
    var allowAgent by rememberSaveable { mutableStateOf(true) }
    var allowAi by rememberSaveable { mutableStateOf(true) }
    var agreementRead by rememberSaveable { mutableStateOf(false) }
    var showDocs by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(consent.isFullyAuthorized) {
        if (consent.isFullyAuthorized) onEnabled()
    }

    val canEnable = allowAgent && allowAi && agreementRead

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(visuals.pageBackground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 24.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        if (onBack != null) {
            Row(modifier = Modifier.fillMaxWidth()) {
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
                        tint = visuals.textPrimary
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                contentAlignment = Alignment.Center
            ) {
                BitOrb(size = 78.dp, glowIntensity = 1.12f, isActive = true)
            }
            Text(
                text = stringResource(R.string.bit_consent_title),
                color = visuals.textPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.bit_consent_subtitle),
                color = visuals.textSecondary,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(visuals.cardBackground)
                .border(1.dp, visuals.stroke, RoundedCornerShape(20.dp))
        ) {
            BitPermissionRow(
                title = stringResource(R.string.bit_consent_agent_title),
                detail = stringResource(R.string.bit_consent_agent_detail),
                checked = allowAgent,
                onCheckedChange = { allowAgent = it }
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 62.dp)
                    .height(1.dp)
                    .background(visuals.divider)
            )
            BitPermissionRow(
                title = stringResource(R.string.bit_consent_ai_title),
                detail = stringResource(R.string.bit_consent_ai_detail),
                checked = allowAi,
                onCheckedChange = { allowAi = it }
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Checkbox(
                checked = agreementRead,
                onCheckedChange = { checked ->
                    if (checked) {
                        showDocs = true
                    } else {
                        agreementRead = false
                    }
                },
                colors = CheckboxDefaults.colors(
                    checkedColor = visuals.accent,
                    uncheckedColor = visuals.textSecondary,
                    checkmarkColor = visuals.onAccent
                )
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.bit_consent_agree),
                    color = visuals.textPrimary,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp
                )
                Text(
                    text = stringResource(R.string.bit_consent_view_docs),
                    color = visuals.accentText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { showDocs = true }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (canEnable) {
                            Brush.linearGradient(visuals.accentGradient)
                        } else {
                            Brush.linearGradient(
                                listOf(
                                    visuals.cardElevated,
                                    visuals.cardElevated
                                )
                            )
                        }
                    )
                    .clickable(enabled = canEnable) {
                        scope.launch { consentStore.grantAll() }
                    }
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.bit_consent_enable),
                    color = if (canEnable) visuals.onAccent else visuals.textDisabled,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (!agreementRead) {
                Text(
                    text = stringResource(R.string.bit_consent_need_read),
                    color = visuals.textSecondary,
                    fontSize = 10.5.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }

        Text(
            text = stringResource(R.string.bit_consent_revoke_hint),
            color = visuals.textSecondary,
            fontSize = 10.5.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        )
    }

    if (showDocs) {
        BitAgreementDialog(
            onDismiss = { showDocs = false },
            onAllRead = {
                agreementRead = true
                showDocs = false
            }
        )
    }
}

@Composable
private fun BitPermissionRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val visuals = LocalBitVisuals.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(visuals.accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = visuals.accent,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                color = visuals.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = detail,
                color = visuals.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 17.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = visuals.onAccent,
                checkedTrackColor = visuals.accent,
                uncheckedThumbColor = visuals.textDisabled,
                uncheckedTrackColor = visuals.divider,
                uncheckedBorderColor = visuals.stroke
            )
        )
    }
}

@Composable
private fun BitAgreementDialog(
    onDismiss: () -> Unit,
    onAllRead: () -> Unit
) {
    val visuals = LocalBitVisuals.current
    val docs = listOf(
        stringResource(R.string.bit_docs_user_agreement) to BitAgreementTexts.userAgreement,
        stringResource(R.string.bit_docs_privacy) to BitAgreementTexts.privacyPolicy,
        stringResource(R.string.bit_docs_disclaimer) to BitAgreementTexts.disclaimer
    )
    var selected by rememberSaveable { mutableStateOf(0) }
    var readDocs by remember { mutableStateOf(setOf<Int>()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = visuals.pageBackground
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.bit_docs_title),
                        color = visuals.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.bit_docs_close),
                            color = visuals.textSecondary
                        )
                    }
                }
                TabRow(
                    selectedTabIndex = selected,
                    containerColor = visuals.pageBackground,
                    contentColor = visuals.accentText
                ) {
                    docs.forEachIndexed { index, doc ->
                        Tab(
                            selected = selected == index,
                            onClick = { selected = index },
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = doc.first,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (index in readDocs) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = visuals.success,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
                key(selected) {
                    BitDocReader(
                        text = docs[selected].second,
                        onReachBottom = { readDocs = readDocs + selected },
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = onAllRead,
                    enabled = readDocs.size >= docs.size,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = visuals.accent,
                        contentColor = visuals.onAccent,
                        disabledContainerColor = visuals.cardElevated,
                        disabledContentColor = visuals.textDisabled
                    )
                ) {
                    Text(
                        text = stringResource(R.string.bit_docs_read_all),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BitDocReader(
    text: String,
    onReachBottom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val lines = remember(text) { text.split('\n') }
    val visuals = LocalBitVisuals.current

    LaunchedEffect(listState, text) {
        snapshotFlow { listState.canScrollForward }
            .collect { canScrollForward ->
                if (!canScrollForward && listState.layoutInfo.totalItemsCount > 0) {
                    onReachBottom()
                }
            }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(lines) { line ->
            when {
                line.startsWith("# ") -> Text(
                    text = line.removePrefix("# "),
                    color = visuals.textPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold
                )
                line.startsWith("## ") -> Text(
                    text = line.removePrefix("## "),
                    color = visuals.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                line.startsWith("> ") -> Text(
                    text = line.removePrefix("> "),
                    color = visuals.textSecondary,
                    fontSize = 11.5.sp
                )
                line.isBlank() -> Spacer(Modifier.height(2.dp))
                else -> Text(
                    text = line,
                    color = visuals.textPrimary,
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp
                )
            }
        }
    }
}
