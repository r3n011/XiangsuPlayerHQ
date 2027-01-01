package com.theveloper.pixelplay.presentation.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.preferences.CustomIconPreferences
import kotlin.math.roundToInt

/** 设置 → 外观 → 自定义图标（只影响桌面快捷方式）。 */
@Composable
fun CustomIconSettingsSection(viewModel: CustomIconViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.messages.collect { res ->
            Toast.makeText(context, context.getString(res), Toast.LENGTH_SHORT).show()
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.importBackground(uri)
    }
    val foregroundPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.importForeground(uri)
    }

    var editingColor by remember { mutableStateOf<ColorTarget?>(null) }

    SettingsSubsection(title = stringResource(R.string.custom_icon_section_title)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                IconPreview(preview = preview, iconShape = settings.iconShape)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.custom_icon_preview_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.custom_icon_preview_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        SwitchSettingItem(
            title = stringResource(R.string.custom_icon_enable_title),
            subtitle = stringResource(R.string.custom_icon_enable_desc),
            checked = settings.enabled,
            onCheckedChange = viewModel::setEnabled,
            leadingIcon = {
                Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.secondary)
            }
        )

        if (settings.enabled) {
            SettingsItem(
                title = stringResource(R.string.custom_icon_background_title),
                subtitle = if (settings.hasBackground) {
                    stringResource(R.string.custom_icon_background_selected)
                } else {
                    stringResource(R.string.custom_icon_background_default)
                },
                leadingIcon = {
                    Icon(Icons.Rounded.PhotoLibrary, null, tint = MaterialTheme.colorScheme.secondary)
                },
                trailingIcon = {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )
            if (settings.hasBackground) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = viewModel::removeBackground) {
                        Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.custom_icon_background_remove))
                    }
                }
            }

            SettingsItem(
                title = stringResource(R.string.custom_icon_foreground_title),
                subtitle = if (settings.hasForeground) {
                    stringResource(R.string.custom_icon_foreground_selected)
                } else {
                    stringResource(R.string.custom_icon_foreground_default)
                },
                leadingIcon = {
                    Icon(Icons.Rounded.PhotoLibrary, null, tint = MaterialTheme.colorScheme.secondary)
                },
                trailingIcon = {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = {
                    foregroundPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )
            if (settings.hasForeground) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = viewModel::removeForeground) {
                        Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.custom_icon_foreground_remove))
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.custom_icon_shape_title),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                listOf("rounded" to R.string.custom_icon_shape_rounded, "circle" to R.string.custom_icon_shape_circle)
                    .forEach { (shape, labelRes) ->
                        FilterChip(
                            selected = settings.iconShape == shape,
                            onClick = { viewModel.setIconShape(shape) },
                            label = { Text(stringResource(labelRes)) },
                            modifier = Modifier.padding(start = 6.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.custom_icon_logo_scale_title),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(settings.logoScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Slider(
                    value = settings.logoScale,
                    onValueChange = viewModel::setLogoScale,
                    valueRange = 0.25f..0.92f
                )
            }

            SwitchSettingItem(
                title = stringResource(R.string.custom_icon_logo_title),
                subtitle = stringResource(R.string.custom_icon_logo_desc),
                checked = settings.logoEnabled,
                onCheckedChange = viewModel::setLogoEnabled,
                leadingIcon = {
                    Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary)
                }
            )

            if (settings.logoEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = !settings.gradientEnabled,
                        onClick = { viewModel.setGradientEnabled(false) },
                        label = { Text(stringResource(R.string.custom_icon_fill_solid)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                    FilterChip(
                        selected = settings.gradientEnabled,
                        onClick = { viewModel.setGradientEnabled(true) },
                        label = { Text(stringResource(R.string.custom_icon_fill_gradient)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }

                if (!settings.gradientEnabled) {
                    ColorSwatchRow(
                        label = stringResource(R.string.custom_icon_color_label),
                        selected = settings.solidColor,
                        onPick = viewModel::setSolidColor,
                        onCustom = { editingColor = ColorTarget.Solid }
                    )
                } else {
                    GradientPreview(settings)
                    ColorSwatchRow(
                        label = stringResource(R.string.custom_icon_gradient_start),
                        selected = settings.gradientStart,
                        onPick = viewModel::setGradientStart,
                        onCustom = { editingColor = ColorTarget.GradientStart }
                    )
                    ColorSwatchRow(
                        label = stringResource(R.string.custom_icon_gradient_end),
                        selected = settings.gradientEnd,
                        onPick = viewModel::setGradientEnd,
                        onCustom = { editingColor = ColorTarget.GradientEnd }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = viewModel::createShortcut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.custom_icon_create_shortcut),
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = stringResource(R.string.custom_icon_shortcut_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 4.dp)
            )
        }
    }

    editingColor?.let { target ->
        val initial = when (target) {
            ColorTarget.Solid -> Color(settings.solidColor)
            ColorTarget.GradientStart -> Color(settings.gradientStart)
            ColorTarget.GradientEnd -> Color(settings.gradientEnd)
        }
        HsvColorDialog(
            initial = initial,
            onDismiss = { editingColor = null },
            onConfirm = { color ->
                val argb = color.toArgb()
                when (target) {
                    ColorTarget.Solid -> viewModel.setSolidColor(argb)
                    ColorTarget.GradientStart -> viewModel.setGradientStart(argb)
                    ColorTarget.GradientEnd -> viewModel.setGradientEnd(argb)
                }
                editingColor = null
            }
        )
    }
}

private enum class ColorTarget { Solid, GradientStart, GradientEnd }

@Composable
private fun IconPreview(preview: ImageBitmap?, iconShape: String) {
    // Must match CustomIconComposer: rounded uses a 22% corner radius, circle is a full circle.
    val previewShape = if (iconShape == "circle") CircleShape else RoundedCornerShape(percent = 22)
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(previewShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (preview != null) {
            androidx.compose.foundation.Image(
                bitmap = preview,
                contentDescription = stringResource(R.string.custom_icon_preview_title),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(84.dp)
            )
        } else {
            Icon(
                Icons.Rounded.Image,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

@Composable
private fun GradientPreview(settings: CustomIconPreferences.Settings) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .height(10.dp)
                .weight(1f)
                .clip(CircleShape)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(settings.gradientStart), Color(settings.gradientEnd))
                    )
                )
        )
        Text(
            text = "%08X → %08X".format(settings.gradientStart, settings.gradientEnd),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private val PRESET_COLORS = listOf(
    0xFFFFFFFF.toInt(),
    0xFF1A1A1E.toInt(),
    0xFFFF6B3D.toInt(),
    0xFFFFC24B.toInt(),
    0xFF66B494.toInt(),
    0xFF4C9AFF.toInt(),
    0xFFB48CFF.toInt(),
    0xFFFF6F9C.toInt(),
)

@Composable
private fun ColorSwatchRow(
    label: String,
    selected: Int,
    onPick: (Int) -> Unit,
    onCustom: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(selected))
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PRESET_COLORS.forEach { color ->
                val isSelected = color == selected
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(color))
                        .border(
                            width = if (isSelected) 3.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            shape = CircleShape
                        )
                        .clickable { onPick(color) }
                )
            }
            TextButton(onClick = onCustom) {
                Text(stringResource(R.string.custom_icon_color_custom))
            }
        }
    }
}

@Composable
private fun HsvColorDialog(
    initial: Color,
    onDismiss: () -> Unit,
    onConfirm: (Color) -> Unit,
) {
    val hsv = remember(initial) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val color = Color.hsv(hue, saturation, value)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.custom_icon_color_custom)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(color)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                )
                ColorSlider(
                    label = stringResource(R.string.custom_icon_hue),
                    value = hue,
                    range = 0f..360f,
                    onChange = { hue = it }
                )
                ColorSlider(
                    label = stringResource(R.string.custom_icon_saturation),
                    value = saturation,
                    range = 0f..1f,
                    onChange = { saturation = it }
                )
                ColorSlider(
                    label = stringResource(R.string.custom_icon_brightness),
                    value = value,
                    range = 0f..1f,
                    onChange = { value = it }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(color) }) {
                Text(stringResource(R.string.custom_icon_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.custom_icon_cancel))
            }
        }
    )
}

@Composable
private fun ColorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (range.endInclusive <= 1f) {
                    "${(value * 100).roundToInt()}%"
                } else {
                    value.roundToInt().toString()
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
