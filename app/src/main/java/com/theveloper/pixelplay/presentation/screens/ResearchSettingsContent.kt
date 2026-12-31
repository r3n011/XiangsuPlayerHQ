package com.theveloper.pixelplay.presentation.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.research.ResearchPhase
import com.theveloper.pixelplay.data.research.ResearchUiState
import com.theveloper.pixelplay.presentation.viewmodel.ResearchViewModel
import com.theveloper.pixelplay.ui.theme.ShapeCache
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 设置 → 听歌数据研究计划 活动页。
 *
 * 页面生命周期引导（规范 05 §1.1 / 服务端契约 v1）：同一套卡片按 [ResearchPhase] 换文案/颜色/主按钮。
 * v1 起 minEvents 恒为 0（上传无最低条数门槛），因此本页不再出现「还差 N 首」类文案；
 * 余额、密钥、设备名、各类日期全部来自 /status，客户端只展示与本地化格式化。
 */
@Composable
fun ResearchSettingsContent(
    onOpenLegal: (consentMode: Boolean) -> Unit,
    onOpenNotices: () -> Unit,
    viewModel: ResearchViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var showExitDialog by remember { mutableStateOf(false) }
    var toastText by remember { mutableStateOf<String?>(null) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var recoverySuffix by remember { mutableStateOf("") }
    var recoveryBusy by remember { mutableStateOf(false) }
    var recoveryMessage by remember { mutableStateOf<String?>(null) }
    var recoveredLicense by remember { mutableStateOf<String?>(null) }
    var recoveryEmail by remember { mutableStateOf("") }
    var showEmailDialog by remember { mutableStateOf(false) }
    var emailDraft by remember { mutableStateOf("") }
    var emailBusy by remember { mutableStateOf(false) }
    var emailMessage by remember { mutableStateOf<String?>(null) }
    var showCaptchaDialog by remember { mutableStateOf(false) }
    var showUnfreezeDialog by remember { mutableStateOf(false) }
    var showDeviceNameDialog by remember { mutableStateOf(false) }
    var showKeyPlain by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportRecords(uri) { ok ->
                toastText = context.getString(
                    if (ok) R.string.research_export_success else R.string.research_export_failed
                )
            }
        }
    }

    LaunchedEffect(toastText) {
        toastText?.let {
            kotlinx.coroutines.delay(2500)
            toastText = null
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // 公告条：最新 1 条 + 未读红点（规范 §2 结构 1）
        uiState.latestNotice?.let { notice ->
            NoticeBanner(
                title = notice.title,
                showDot = uiState.hasUnreadNotice,
                onClick = onOpenNotices
            )
            Spacer(Modifier.height(10.dp))
        }

        when (uiState.phase) {
            ResearchPhase.NOT_PARTICIPATING -> NotParticipatingCard(
                onJoin = { showCaptchaDialog = true },
                onRecover = {
                    recoverySuffix = ""
                    recoveryMessage = null
                    recoveredLicense = null
                    showRecoveryDialog = true
                }
            )
            ResearchPhase.COOLDOWN -> CooldownCard(
                uiState = uiState,
                onUnfreeze = { showUnfreezeDialog = true }
            )
            ResearchPhase.ENDED -> EndedCard()
            else -> ParticipatingContent(
                uiState = uiState,
                viewModel = viewModel,
                showKeyPlain = showKeyPlain,
                onToggleKeyVisibility = { showKeyPlain = !showKeyPlain },
                onCopyKey = { key ->
                    clipboard.setText(AnnotatedString(key))
                    toastText = context.getString(R.string.research_key_copied)
                },
                onEditDeviceName = { showDeviceNameDialog = true },
                onOpenLegal = { onOpenLegal(false) },
                onOpenNotices = onOpenNotices,
                onExport = { exportLauncher.launch("xiangsplayer_listen_records.json") },
                onConfirmExit = { showExitDialog = true }
            )
        }

        // 联系邮箱（可选、不验证）：仅用于找回密钥核对
        if (uiState.licenseKeyMasked != null && uiState.phase != ResearchPhase.COOLDOWN) {
            Spacer(Modifier.height(10.dp))
            ContactEmailRow(
                email = uiState.email,
                onEdit = {
                    emailDraft = uiState.email
                    emailMessage = null
                    showEmailDialog = true
                }
            )
        }

        // 额度变更 / 密钥恢复等一次性提示（来自服务端 quota.updatedAt 变化）
        uiState.notice?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { viewModel.dismissNotice() },
            )
        }

        toastText?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showCaptchaDialog) {
        ResearchCaptchaDialog(
            uiState = uiState,
            onLoad = { viewModel.requestCaptcha() },
            onConfirm = { answer, deviceName ->
                viewModel.confirmCaptcha(answer, deviceName)
                showCaptchaDialog = false
                onOpenLegal(true)
            },
            onDismiss = {
                showCaptchaDialog = false
                viewModel.cancelCaptcha()
            }
        )
    }

    if (showUnfreezeDialog) {
        UnfreezeDialog(
            uiState = uiState,
            onConfirm = { code ->
                viewModel.unfreeze(code) { ok ->
                    if (ok) {
                        showUnfreezeDialog = false
                        toastText = context.getString(R.string.research_unfreeze_success)
                    }
                }
            },
            onDismiss = { showUnfreezeDialog = false },
            onClearError = { viewModel.clearUnfreezeError() }
        )
    }

    if (showDeviceNameDialog) {
        DeviceNameDialog(
            current = uiState.deviceName,
            saving = uiState.deviceNameSaving,
            onConfirm = { value ->
                viewModel.updateDeviceName(value) { ok ->
                    showDeviceNameDialog = false
                    toastText = context.getString(
                        if (ok) R.string.research_device_name_saved else R.string.research_device_name_failed
                    )
                }
            },
            onDismiss = { showDeviceNameDialog = false }
        )
    }

    if (showExitDialog) {
        val cooldownDays = ((uiState.cooldownUntil - System.currentTimeMillis() / 1000)
            .coerceAtLeast(0) / 86400L).coerceAtLeast(30)
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text(stringResource(R.string.research_exit_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.research_exit_confirm_body_fmt,
                        cooldownDays
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitDialog = false
                        viewModel.withdraw { }
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(stringResource(R.string.research_exit_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text(stringResource(R.string.research_cancel))
                }
            }
        )
    }

    if (showRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { if (!recoveryBusy) showRecoveryDialog = false },
            title = { Text(stringResource(R.string.research_recover_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.research_recover_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = recoverySuffix,
                        onValueChange = {
                            recoverySuffix = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(4)
                            recoveryMessage = null
                        },
                        enabled = recoveredLicense == null && !recoveryBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.research_recover_suffix_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = recoveryEmail,
                        onValueChange = {
                            recoveryEmail = it.trim()
                            recoveryMessage = null
                        },
                        enabled = recoveredLicense == null && !recoveryBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.research_recover_email_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    recoveredLicense?.let { key ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.research_recover_found_fmt, maskResearchKey(key)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    recoveryMessage?.let { message ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !recoveryBusy && (recoveredLicense != null || recoverySuffix.length == 4),
                    onClick = {
                        val found = recoveredLicense
                        if (found != null) {
                            recoveryBusy = true
                            viewModel.adoptKey(found) { ok ->
                                recoveryBusy = false
                                if (ok) {
                                    showRecoveryDialog = false
                                } else {
                                    recoveryMessage = context.getString(R.string.research_recover_failed)
                                }
                            }
                        } else {
                            recoveryBusy = true
                            viewModel.lookupKey(recoverySuffix, recoveryEmail) { result, error ->
                                recoveryBusy = false
                                if (result != null && result.licenseKey.isNotBlank()) {
                                    recoveredLicense = result.licenseKey
                                    recoveryMessage = result.keyStatus.ifBlank { "—" }
                                } else {
                                    recoveryMessage = error
                                        ?: context.getString(R.string.research_recover_not_found)
                                }
                            }
                        }
                    }
                ) {
                    Text(
                        if (recoveredLicense == null) stringResource(R.string.research_recover_query)
                        else stringResource(R.string.research_recover_apply)
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !recoveryBusy,
                    onClick = { showRecoveryDialog = false }
                ) {
                    Text(stringResource(R.string.research_cancel))
                }
            }
        )
    }

    if (showEmailDialog) {
        AlertDialog(
            onDismissRequest = { if (!emailBusy) showEmailDialog = false },
            title = { Text(stringResource(R.string.research_email_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.research_email_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = emailDraft,
                        onValueChange = {
                            emailDraft = it.trim()
                            emailMessage = null
                        },
                        enabled = !emailBusy,
                        singleLine = true,
                        label = { Text("name@example.com") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    emailMessage?.let { message ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !emailBusy,
                    onClick = {
                        emailBusy = true
                        viewModel.updateEmail(emailDraft) { ok ->
                            emailBusy = false
                            if (ok) {
                                showEmailDialog = false
                            } else {
                                emailMessage = context.getString(R.string.research_email_save_failed)
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.research_device_name_save))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !emailBusy,
                    onClick = { showEmailDialog = false }
                ) {
                    Text(stringResource(R.string.research_cancel))
                }
            }
        )
    }
}

/* ── 加入验证码（活动页 / 协议页共用） ─────────────────────────────────── */

@Composable
internal fun ResearchCaptchaDialog(
    uiState: ResearchUiState,
    onLoad: () -> Unit,
    onConfirm: (answer: String, deviceName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var answer by remember { mutableStateOf("") }
    var selectedOption by remember { mutableStateOf<String?>(null) }
    var deviceName by remember {
        mutableStateOf(uiState.deviceName.ifBlank { defaultResearchDeviceName() })
    }
    LaunchedEffect(Unit) { onLoad() }

    val captcha = uiState.captcha
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.research_captcha_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it.take(40) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.research_device_name_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                when {
                    uiState.captchaLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.research_captcha_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    captcha == null -> Column {
                        Text(
                            text = researchErrorCodeText(uiState.captchaErrorCode)
                                ?: stringResource(R.string.research_captcha_load_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = onLoad) {
                            Text(stringResource(R.string.research_captcha_retry))
                        }
                    }
                    else -> Column {
                        Text(
                            text = stringResource(R.string.research_captcha_question_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = captcha.question,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                        captcha.options.forEach { option ->
                            CaptchaOptionRow(
                                text = option,
                                selected = selectedOption == option,
                                onClick = {
                                    selectedOption = option
                                    answer = option
                                }
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = answer,
                            onValueChange = {
                                answer = it
                                selectedOption = null
                            },
                            singleLine = true,
                            label = { Text(stringResource(R.string.research_captcha_answer_label)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (captcha.expiresAt > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(
                                    R.string.research_captcha_expires_fmt,
                                    researchDateTime(captcha.expiresAt)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = captcha != null && answer.isNotBlank() && !uiState.captchaLoading,
                onClick = { onConfirm(answer, deviceName) }
            ) {
                Text(stringResource(R.string.research_captcha_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.research_cancel))
            }
        }
    )
}

@Composable
private fun CaptchaOptionRow(text: String, selected: Boolean, onClick: () -> Unit) {
    // 选中 / 未选中走主题的两套容器色对；勾选图标槽位常驻，切换选中时文字不会左右跳
    val colors = MaterialTheme.colorScheme
    val checkAlpha by animateFloatAsState(if (selected) 1f else 0f, label = "captcha_check_alpha")
    Surface(
        onClick = onClick,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
        shape = ShapeCache.smooth12,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colors.onSecondaryContainer,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { alpha = checkAlpha },
                )
            }
        }
    }
}

/* ── 解冻 / 设备名对话框 ───────────────────────────────────────────────── */

@Composable
private fun UnfreezeDialog(
    uiState: ResearchUiState,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    onClearError: () -> Unit,
) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!uiState.unfreezeBusy) onDismiss() },
        title = { Text(stringResource(R.string.research_unfreeze_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.research_unfreeze_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it.trim()
                        onClearError()
                    },
                    enabled = !uiState.unfreezeBusy,
                    singleLine = true,
                    label = { Text(stringResource(R.string.research_unfreeze_code_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                researchErrorCodeText(uiState.unfreezeErrorCode)?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !uiState.unfreezeBusy && code.isNotBlank(),
                onClick = { onConfirm(code) }
            ) {
                Text(stringResource(R.string.research_unfreeze_confirm))
            }
        },
        dismissButton = {
            TextButton(enabled = !uiState.unfreezeBusy, onClick = onDismiss) {
                Text(stringResource(R.string.research_cancel))
            }
        }
    )
}

@Composable
private fun DeviceNameDialog(
    current: String,
    saving: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(current) }
    val valid = draft.trim().isNotEmpty() && draft.trim().length <= 40
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.research_device_name_label)) },
        text = {
            Column {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(40) },
                    enabled = !saving,
                    singleLine = true,
                    label = { Text(stringResource(R.string.research_device_name_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!valid) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.research_device_name_invalid),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && valid,
                onClick = { onConfirm(draft.trim()) }
            ) {
                Text(stringResource(R.string.research_device_name_save))
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(R.string.research_cancel))
            }
        }
    )
}

@Composable
private fun ContactEmailRow(email: String, onEdit: () -> Unit) {
    SettingsCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.research_email_row_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onEdit) {
                    Text(stringResource(R.string.research_device_name_edit))
                }
            }
            Text(
                text = email.ifBlank { stringResource(R.string.research_email_not_set) },
                style = MaterialTheme.typography.bodyMedium,
                color = if (email.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.research_email_row_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun maskResearchKey(key: String): String {
    if (key.length <= 8) return key
    val prefix = key.substringBefore('-')
    val tail = key.substringAfterLast('-')
    return "$prefix-****-****-$tail"
}

/* ── 未参与 / 冷却 / 已截止 ───────────────────────────────────────────── */

@Composable
private fun NotParticipatingCard(onJoin: () -> Unit, onRecover: () -> Unit) {
    SettingsCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Insights,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.research_state_not_participating_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
            // 形状走主题默认（与其它页面的主按钮一致），不再手写 22dp 圆角
            Button(
                onClick = onJoin,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.research_join))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.research_not_participating_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onRecover) {
                Text(stringResource(R.string.research_recover_entry))
            }
        }
    }
}

@Composable
private fun CooldownCard(uiState: ResearchUiState, onUnfreeze: () -> Unit) {
    SettingsCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.research_withdrawn_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            if (uiState.withdrawnAt > 0) {
                Text(
                    text = stringResource(
                        R.string.research_withdrawn_at_fmt,
                        researchDateTime(uiState.withdrawnAt)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = if (uiState.cooldownUntil > 0) {
                    stringResource(
                        R.string.research_cooldown_until_fmt,
                        researchDateTime(uiState.cooldownUntil)
                    )
                } else {
                    stringResource(R.string.research_cooldown_until_none)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.research_cooldown_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onUnfreeze) {
                Text(stringResource(R.string.research_unfreeze_entry))
            }
        }
    }
}

@Composable
private fun EndedCard() {
    SettingsCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.research_ended_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.research_ended_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/* ── 参与中的完整内容 ─────────────────────────────────────────────────── */

@Composable
private fun ParticipatingContent(
    uiState: ResearchUiState,
    viewModel: ResearchViewModel,
    showKeyPlain: Boolean,
    onToggleKeyVisibility: () -> Unit,
    onCopyKey: (String) -> Unit,
    onEditDeviceName: () -> Unit,
    onOpenLegal: () -> Unit,
    onOpenNotices: () -> Unit,
    onExport: () -> Unit,
    onConfirmExit: () -> Unit
) {
    val context = LocalContext.current

    // 状态卡：阶段 + 密钥 + 设备名
    SettingsSubsection(title = stringResource(R.string.research_state_label)) {
        SettingsCard {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = phaseTitle(uiState),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = phaseTitleColor(uiState),
                        modifier = Modifier.weight(1f),
                    )
                    if (uiState.uploadInProgress) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp))
                    }
                }

                KeyRow(
                    licenseKey = uiState.licenseKey,
                    keyStatus = uiState.keyStatus,
                    visible = showKeyPlain,
                    onToggleVisibility = onToggleKeyVisibility,
                    onCopy = { key -> onCopyKey(key) },
                )

                Spacer(Modifier.height(12.dp))
                DeviceNameRow(
                    deviceName = uiState.deviceName,
                    saving = uiState.deviceNameSaving,
                    onEdit = onEditDeviceName,
                )

                uiState.uploadError?.let { error ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    // 余额：剩余可用 / 总额度 + 进度条 + 重置日期 + 到期时间
    SettingsSubsection(title = stringResource(R.string.research_section_quota)) {
        QuotaCard(uiState)
    }

    // 上传：待传条数、上次/下次上传 + 立即上传（说明与主操作同卡，同 ActionSettingsItem）；
    // 两个上传开关是连体卡片堆里各自独立的条目（同其它设置页的 SwitchSettingItem），
    // 不再嵌在说明卡里缩进两层、用原生 Switch。
    SettingsSubsection(title = stringResource(R.string.research_section_upload)) {
        SettingsCard {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (uiState.collectedEvents > 0) {
                        stringResource(R.string.research_pending_events_fmt, uiState.collectedEvents)
                    } else {
                        stringResource(R.string.research_pending_events_none)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.research_upload_ready_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.research_last_upload) + "：" +
                        formatLastUpload(context, uiState),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (uiState.nextUploadAfter > 0) {
                        stringResource(
                            R.string.research_next_upload_fmt,
                            researchDateTime(uiState.nextUploadAfter)
                        )
                    } else {
                        stringResource(R.string.research_next_upload_anytime)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { viewModel.uploadNow() },
                    enabled = !uiState.uploadInProgress && uiState.collectedEvents > 0,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (uiState.uploadInProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.research_uploading))
                    } else {
                        Text(stringResource(R.string.research_upload_now))
                    }
                }
            }
        }
        SwitchSettingItem(
            title = stringResource(R.string.research_switch_auto_daily),
            subtitle = stringResource(R.string.research_switch_auto_daily_note),
            checked = uiState.autoDaily,
            onCheckedChange = { viewModel.setAutoDaily(it) }
        )
        SwitchSettingItem(
            title = stringResource(R.string.research_switch_wifi),
            subtitle = stringResource(R.string.research_switch_wifi_note),
            checked = uiState.wifiOnly,
            onCheckedChange = { viewModel.setWifiOnly(it) }
        )
    }

    // 公告 / 协议 / 导出 / 退出：统一走标准设置条目行（图标 + 标题 + 副标题 + 箭头）
    SettingsSubsection(title = stringResource(R.string.research_section_notices)) {
        ResearchActionRow(
            icon = Icons.Rounded.Campaign,
            title = stringResource(R.string.research_section_notices),
            subtitle = stringResource(R.string.research_notices_entry_subtitle),
            showDot = uiState.hasUnreadNotice,
            onClick = onOpenNotices,
        )
        ResearchActionRow(
            icon = Icons.Rounded.Description,
            title = stringResource(R.string.research_legal_entry_title),
            subtitle = stringResource(R.string.research_legal_entry_subtitle),
            onClick = onOpenLegal,
        )
    }

    SettingsSubsection(title = stringResource(R.string.research_section_data)) {
        ResearchActionRow(
            icon = Icons.Rounded.FileDownload,
            title = stringResource(R.string.research_export),
            subtitle = stringResource(R.string.research_export_subtitle),
            onClick = onExport,
        )
        ResearchActionRow(
            icon = Icons.Rounded.DeleteOutline,
            title = stringResource(R.string.research_exit),
            subtitle = stringResource(R.string.research_exit_subtitle),
            isDanger = true,
            onClick = onConfirmExit,
        )
    }

    Spacer(Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.research_progress_autodaily_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

/* ── 密钥行：完整密钥（显示/隐藏、复制）+ 状态标签 ────────────────────── */

@Composable
private fun KeyRow(
    licenseKey: String?,
    keyStatus: String,
    visible: Boolean,
    onToggleVisibility: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val key = licenseKey.orEmpty()
    if (key.isBlank()) return
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.research_key_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        KeyStatusTag(keyStatus)
    }
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (visible) key else maskResearchKey(key),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onToggleVisibility) {
            Text(
                text = stringResource(
                    if (visible) R.string.research_key_hide else R.string.research_key_show
                ),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Icon(
            Icons.Rounded.ContentCopy,
            contentDescription = stringResource(R.string.research_key_copy),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(18.dp)
                .clickable { onCopy(key) },
        )
    }
}

@Composable
private fun KeyStatusTag(status: String) {
    val label: String
    val container: Color
    val content: Color
    val scheme = MaterialTheme.colorScheme
    when (status) {
        "active" -> {
            label = stringResource(R.string.research_key_status_active)
            container = scheme.primaryContainer
            content = scheme.onPrimaryContainer
        }
        "pending" -> {
            label = stringResource(R.string.research_key_status_pending)
            container = scheme.tertiaryContainer
            content = scheme.onTertiaryContainer
        }
        "disabled", "revoked" -> {
            label = stringResource(R.string.research_key_status_revoked)
            container = scheme.errorContainer
            content = scheme.onErrorContainer
        }
        "expired" -> {
            label = stringResource(R.string.research_key_status_expired)
            container = scheme.surfaceContainerHigh
            content = scheme.onSurfaceVariant
        }
        else -> return
    }
    Surface(color = container, contentColor = content, shape = ShapeCache.smoothPill) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/* ── 设备名行（点按修改，失败保留旧值） ───────────────────────────────── */

@Composable
private fun DeviceNameRow(deviceName: String, saving: Boolean, onEdit: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !saving) { onEdit() },
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.research_device_name_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = deviceName.ifBlank { defaultResearchDeviceName() },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (saving) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
            TextButton(onClick = onEdit) {
                Text(stringResource(R.string.research_device_name_edit))
            }
        }
    }
}

/* ── 余额卡：剩余 / 总额度 + 进度条 + 重置日期 + 到期时间 ─────────────── */

@Composable
private fun QuotaCard(uiState: ResearchUiState) {
    val limit = uiState.quotaLimitTokens
    val remaining = uiState.quotaRemainingTokens
    val ratio = if (limit > 0) (remaining.toFloat() / limit).coerceIn(0f, 1f) else 0f
    // 额度告急 / 偏低 / 正常：error → tertiary → primary，全部取自主题，不再写死红橙色值
    val barColor = when {
        limit <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        ratio < 0.05f -> MaterialTheme.colorScheme.error
        ratio < 0.2f -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val now = System.currentTimeMillis() / 1000
    val expired = uiState.expiresAt in 1..now

    SettingsCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(
                    R.string.research_balance_fmt,
                    formatTokensWan(remaining),
                    formatTokensWan(limit)
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (limit > 0) barColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (uiState.quotaResetAt > 0) {
                    stringResource(
                        R.string.research_quota_reset_fmt,
                        researchDateTime(uiState.quotaResetAt)
                    )
                } else {
                    stringResource(R.string.research_quota_reset_none)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    uiState.expiresAt <= 0 -> stringResource(R.string.research_none_value)
                    expired -> stringResource(R.string.research_expired_value)
                    else -> stringResource(
                        R.string.research_valid_until_fmt,
                        researchDateTime(uiState.expiresAt)
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (expired) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 标准设置条目行：与 [SettingsItem] 同一套令牌（surfaceContainer、16dp 内边距、
 * titleMedium + bodyMedium、24dp 纯图标、ChevronRight 箭头），
 * 额外支持未读红点，以及危险项的图标与标题取 error 色。
 */
@Composable
private fun ResearchActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    showDot: Boolean = false,
    isDanger: Boolean = false,
) {
    val accent = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
    SettingsCard(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.padding(end = 16.dp).size(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent)
            }
            Column(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isDanger) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showDot) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun phaseTitle(uiState: ResearchUiState): String = when (uiState.phase) {
    ResearchPhase.COLLECTING, ResearchPhase.READY_FIRST_UPLOAD ->
        stringResource(R.string.research_ready_title)
    ResearchPhase.ACTIVE -> stringResource(
        R.string.research_active_quota_fmt,
        formatTokensWan(uiState.quotaUsedTokens),
        formatTokensWan(uiState.quotaLimitTokens)
    )
    ResearchPhase.EXPIRING_SOON -> {
        val diffSec = (uiState.expiresAt - System.currentTimeMillis() / 1000).coerceAtLeast(0)
        val days = (diffSec / 86400).toInt()
        val hours = ((diffSec % 86400) / 3600).toInt()
        stringResource(
            R.string.research_expiring_title,
            if (days > 0) stringResource(R.string.research_days_hours_fmt, days, hours)
            else stringResource(R.string.research_hours_fmt, hours)
        )
    }
    ResearchPhase.EXPIRED -> stringResource(R.string.research_expired_title)
    ResearchPhase.QUOTA_EXHAUSTED -> stringResource(R.string.research_quota_exhausted_title)
    ResearchPhase.UPLOAD_FAILED -> stringResource(R.string.research_upload_failed_title)
    else -> stringResource(R.string.research_state_not_participating_title)
}

@Composable
private fun phaseTitleColor(uiState: ResearchUiState): Color = when (uiState.phase) {
    ResearchPhase.EXPIRING_SOON, ResearchPhase.UPLOAD_FAILED -> MaterialTheme.colorScheme.error
    ResearchPhase.EXPIRED -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> MaterialTheme.colorScheme.onSurface
}

/* ── 通用小件 ─────────────────────────────────────────────────────────── */

/** 分区标题 + 内容（与设置页其它分区完全一致：labelMedium/primary、start 12dp、底部 10dp） */
@Composable
private fun SettingsSubsection(title: String, content: @Composable () -> Unit) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        content()
    }
    Spacer(modifier = Modifier.height(10.dp))
}

@Composable
private fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        content()
    }
}

@Composable
private fun NoticeBanner(title: String, showDot: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = ShapeCache.smooth16,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/* ── 格式化工具 ───────────────────────────────────────────────────────── */

/** 124000 → "12.4 万"；300000 → "30 万"（万为单位保留 1 位小数，规范 05 §3） */
internal fun formatTokensWan(tokens: Long): String {
    if (tokens <= 0) return "0"
    val wan = tokens / 10000.0
    val formatted = if (wan >= 100 || wan % 1.0 == 0.0) {
        wan.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", wan)
    }
    return "$formatted 万"
}

/**
 * 服务端 Unix 秒 → 本地时区 "yyyy-MM-dd HH:mm"。
 * 到期 / 下次上传 / 额度重置 / 冷却截止统一走这里，避免各页格式不一致。
 */
internal fun researchDateTime(epochSec: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochSec * 1000))

internal fun defaultResearchDeviceName(): String =
    Build.MODEL?.trim()?.takeIf { it.isNotEmpty() } ?: "Android"

/** 服务端错误码 → 本地化文案（未知码返回 null，由调用方兜底原文案） */
@Composable
internal fun researchErrorCodeText(code: String?): String? = when (code) {
    null, "" -> null
    "CAPTCHA_INVALID" -> stringResource(R.string.research_captcha_invalid)
    "CAPTCHA_EXPIRED" -> stringResource(R.string.research_captcha_expired)
    "CAPTCHA_REQUIRED" -> stringResource(R.string.research_captcha_required)
    "CODE_INVALID" -> stringResource(R.string.research_unfreeze_code_invalid)
    "CODE_EXPIRED" -> stringResource(R.string.research_unfreeze_code_expired)
    "NOT_WITHDRAWN" -> stringResource(R.string.research_unfreeze_not_withdrawn)
    "UNFREEZE_FAILED" -> stringResource(R.string.research_unfreeze_failed)
    "DEVICE_NAME_INVALID" -> stringResource(R.string.research_device_name_invalid)
    "NETWORK" -> stringResource(R.string.research_network_error)
    else -> null
}

private fun formatLastUpload(context: android.content.Context, uiState: ResearchUiState): String {
    if (uiState.lastUploadAt <= 0) {
        return context.getString(R.string.research_last_upload_never)
    }
    return researchDateTime(uiState.lastUploadAt) + " · " + uiState.lastUploadCount
}
