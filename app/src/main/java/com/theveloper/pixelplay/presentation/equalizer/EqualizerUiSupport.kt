@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.theveloper.pixelplay.presentation.equalizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.HapticFeedbackConstantsCompat
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.presentation.utils.LocalAppHapticsConfig
import com.theveloper.pixelplay.presentation.utils.performAppCompatHapticFeedback
import com.theveloper.pixelplay.ui.theme.LocalAppFontFamily

/** Exact upstream segmented-group geometry. */
internal val SegmentedGroupCorner: Dp = 24.dp
internal val SegmentedRowCorner: Dp = 10.dp
internal val SegmentedRowGap: Dp = 2.dp

@Composable
internal fun eqTitleStyle(): TextStyle =
    MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp, letterSpacing = 0.sp)

@Composable
internal fun eqSubtitleStyle(): TextStyle =
    MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp)

/** The rounded column every equalizer group uses. */
@Composable
internal fun EqualizerSettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SegmentedGroupCorner)),
        content = { content() },
    )
}

@Composable
internal fun ExpressiveBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.auth_cd_back),
        )
    }
}

@Composable
internal fun Modifier.pressMorphClip(
    interactionSource: InteractionSource,
    restCorner: Dp = SegmentedRowCorner,
    pressedCorner: Dp = SegmentedGroupCorner,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val corner = animateDpAsState(
        targetValue = if (pressed) pressedCorner else restCorner,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressMorphCorner",
    )
    return graphicsLayer {
        clip = true
        shape = RoundedCornerShape(corner.value.coerceAtLeast(0.dp))
    }
}

/** Upstream SwitchSettingItem: whole row toggles, haptic on toggle, morphing pressed corner. */
@Composable
internal fun EqSwitchSettingItem(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leadingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val appHapticsConfig = LocalAppHapticsConfig.current
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .pressMorphClip(interactionSource)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { newValue ->
                    performAppCompatHapticFeedback(
                        view, appHapticsConfig,
                        if (newValue) HapticFeedbackConstantsCompat.TOGGLE_ON
                        else HapticFeedbackConstantsCompat.TOGGLE_OFF,
                    )
                    onCheckedChange(newValue)
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leadingIcon != null) {
                Box(modifier = Modifier.padding(end = 4.dp).size(24.dp), contentAlignment = Alignment.Center) {
                    leadingIcon()
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = eqTitleStyle(),
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = eqSubtitleStyle(),
                        color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                interactionSource = interactionSource,
                thumbContent = {
                    val iconFade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                    AnimatedContent(
                        targetState = checked,
                        transitionSpec = { fadeIn(iconFade) togetherWith fadeOut(iconFade) },
                        label = "switch_thumb_icon",
                    ) { isChecked ->
                        Icon(
                            imageVector = if (isChecked) Icons.Rounded.Check else Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                        )
                    }
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedIconColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurface,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedIconColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            )
        }
    }
}

/** Upstream SliderSettingsItem with the same 10 dp row shape and typography. */
@Composable
internal fun EqSliderSettingsItem(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    valueText: (Float) -> String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(SegmentedRowCorner)),
    ) {
        val currentValueText = valueText(value)
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = eqTitleStyle(),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = currentValueText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Slider(
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                valueRange = valueRange,
                steps = steps,
            )
        }
    }
}

@Composable
private fun PresetNameError(isBlank: Boolean, isTaken: Boolean) {
    val messageRes = when {
        isTaken -> R.string.eq_preset_name_taken
        isBlank -> R.string.equalizer_error_name_empty
        else -> return
    }
    Text(
        text = stringResource(messageRes),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
internal fun EqSavePresetDialog(
    isNameTaken: (String) -> Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var isError by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val isTaken = name.isNotBlank() && isNameTaken(name)
    com.theveloper.pixelplay.presentation.components.PixelAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.equalizer_save_custom_preset_title),
                fontFamily = LocalAppFontFamily.current,
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.equalizer_save_custom_preset_body),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; isError = false },
                    label = { Text(stringResource(R.string.equalizer_preset_name_label)) },
                    singleLine = true,
                    isError = isError || isTaken,
                    modifier = Modifier.fillMaxWidth(),
                )
                PresetNameError(isBlank = isError, isTaken = isTaken)
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(
                enabled = !isTaken,
                onClick = {
                    if (name.isBlank()) isError = true else {
                        onSave(name.trim())
                        onDismiss()
                    }
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}

@Composable
internal fun EqRenamePresetDialog(
    currentName: String,
    isNameTaken: (String) -> Boolean,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
) {
    var name by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(currentName) }
    var isError by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val isTaken = name.isNotBlank() && isNameTaken(name)
    com.theveloper.pixelplay.presentation.components.PixelAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.equalizer_rename_preset_title),
                fontFamily = LocalAppFontFamily.current,
            )
        },
        text = {
            Column {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; isError = false },
                    label = { Text(stringResource(R.string.equalizer_preset_name_label)) },
                    singleLine = true,
                    isError = isError || isTaken,
                    modifier = Modifier.fillMaxWidth(),
                )
                PresetNameError(isBlank = isError, isTaken = isTaken)
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(
                enabled = !isTaken,
                onClick = {
                    if (name.isBlank()) isError = true else {
                        onRename(name.trim())
                        onDismiss()
                    }
                },
            ) { Text(stringResource(R.string.action_rename)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}

@Composable
internal fun EqDeletePresetDialog(name: String, onDismiss: () -> Unit, onDelete: () -> Unit) {
    com.theveloper.pixelplay.presentation.components.PixelAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.eq_preset_delete_title, name),
                fontFamily = LocalAppFontFamily.current,
            )
        },
        text = { Text(stringResource(R.string.eq_preset_delete_body)) },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { onDelete(); onDismiss() },
            ) {
                Text(
                    text = stringResource(R.string.presentation_batch_g_presets_cd_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}

@Composable
internal fun EqSheetTitle(text: String, modifier: Modifier = Modifier, contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Start,
        modifier = modifier.fillMaxWidth().padding(contentPadding).semantics { heading() },
    )
}
