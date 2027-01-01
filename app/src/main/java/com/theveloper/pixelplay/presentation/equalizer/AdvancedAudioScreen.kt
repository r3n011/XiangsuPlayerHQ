@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.theveloper.pixelplay.presentation.equalizer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.equalizer.NightModePreset
import com.theveloper.pixelplay.data.equalizer.ParametricEq
import com.theveloper.pixelplay.data.equalizer.ParametricFilter
import com.theveloper.pixelplay.data.equalizer.ParametricFilterType
import com.theveloper.pixelplay.data.equalizer.parametricResponseDb
import com.theveloper.pixelplay.presentation.components.ConnectedToggleButtonRow
import com.theveloper.pixelplay.presentation.components.PixelAlertDialog
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import com.theveloper.pixelplay.presentation.screens.SliderSettingsItem
import com.theveloper.pixelplay.presentation.viewmodel.AdvancedAudioViewModel
import com.theveloper.pixelplay.presentation.viewmodel.EqualizerUiState as VmEqualizerUiState
import kotlinx.collections.immutable.persistentListOf
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

private val CurveFrequencies = DoubleArray(128) { 20.0 * 1_000.0.pow(it / 127.0) }

@Composable
fun AdvancedAudioScreen(
    vmState: VmEqualizerUiState,
    autoEqProfile: String,
    crossfeedEnabled: Boolean,
    crossfeedLevel: Float,
    systemVolume: Float,
    onCrossfeedEnabledChange: (Boolean) -> Unit,
    onCrossfeedLevelChange: (Float) -> Unit,
    onSystemVolumeChange: (Float) -> Unit,
    onVirtualizerEnabledChange: (Boolean) -> Unit,
    onVirtualizerStrengthChange: (Float) -> Unit,
    onLoudnessEnabledChange: (Boolean) -> Unit,
    onLoudnessStrengthChange: (Float) -> Unit,
    onOpenAutoEQ: () -> Unit,
    onOpenDeviceConfig: () -> Unit,
    onBack: () -> Unit,
    viewModel: AdvancedAudioViewModel = hiltViewModel(),
) {
    BackHandler(onBack = onBack)
    val parametricEq by viewModel.parametricEq.collectAsStateWithLifecycle()
    val nightModeEnabled by viewModel.nightModeEnabled.collectAsStateWithLifecycle()
    val nightModePreset by viewModel.nightModePreset.collectAsStateWithLifecycle()
    var editingIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var isResetting by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.advanced_audio_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    ExpressiveBackButton(onClick = onBack, modifier = Modifier.padding(horizontal = 12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp),
        ) {
            // Headphone correction
            AdvancedSection(stringResource(R.string.headphone_correction_title)) {
                Surface(
                    onClick = onOpenAutoEQ,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(Icons.Rounded.Headphones, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = autoEqProfile.takeIf { it.isNotBlank() && it != "None" }
                                    ?: stringResource(R.string.headphone_correction_none),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (autoEqProfile.isNotBlank() && autoEqProfile != "None") {
                                    stringResource(R.string.headphone_correction_on)
                                } else {
                                    stringResource(R.string.headphone_correction_subtitle)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Surface(
                    onClick = onOpenDeviceConfig,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = stringResource(R.string.eq_manage_device),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                    }
                }
            }

            // Parametric EQ
            AdvancedSection(stringResource(R.string.parametric_eq_title)) {
                EqSwitchSettingItem(
                    title = stringResource(R.string.parametric_eq_title),
                    subtitle = stringResource(R.string.parametric_eq_subtitle),
                    checked = parametricEq.enabled,
                    onCheckedChange = viewModel::setParametricEnabled,
                    leadingIcon = { Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary) },
                )
                Spacer(Modifier.height(2.dp))
                ParametricResponseCurve(parametricEq)
                Spacer(Modifier.height(2.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ValueSlider(
                        label = stringResource(R.string.parametric_eq_preamp),
                        valueText = formatDb(parametricEq.preampDb),
                        value = parametricEq.preampDb.toFloat(),
                        valueRange = -ParametricEq.MAX_PREAMP_DB.toFloat()..0f,
                        onValueChange = { viewModel.setPreamp(roundTo(it.toDouble(), 0.5)) },
                        onValueChangeFinished = viewModel::commitParametric,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                if (parametricEq.filters.isEmpty()) {
                    Text(
                        text = stringResource(R.string.parametric_eq_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                parametricEq.filters.forEachIndexed { index, filter ->
                    Spacer(Modifier.height(2.dp))
                    FilterRow(
                        index = index,
                        count = parametricEq.filters.size,
                        filter = filter,
                        enabled = parametricEq.enabled,
                        onClick = { editingIndex = index },
                        onDelete = { viewModel.removeFilter(index) },
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { viewModel.addFilter()?.let { editingIndex = it } },
                        shapes = ButtonDefaults.shapes(),
                        enabled = parametricEq.filters.size < ParametricEq.MAX_FILTERS,
                    ) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.parametric_eq_add_filter))
                    }
                    TextButton(
                        onClick = { isResetting = true },
                        shapes = ButtonDefaults.shapes(),
                        enabled = parametricEq.filters.isNotEmpty() || parametricEq.preampDb != 0.0,
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.parametric_eq_reset))
                    }
                }
            }

            // Sound effects
            val offLabel = stringResource(R.string.label_off)
            AdvancedSection(stringResource(R.string.eq_sound_effects)) {
                SliderSettingsItem(
                    label = stringResource(R.string.equalizer_virtualizer),
                    value = vmState.virtualizerStrength,
                    valueRange = 0f..1000f,
                    steps = 0,
                    onValueChange = { value ->
                        if (value > 0f && !vmState.virtualizerEnabled) onVirtualizerEnabledChange(true)
                        if (value <= 0f && vmState.virtualizerEnabled) onVirtualizerEnabledChange(false)
                        onVirtualizerStrengthChange(value)
                    },
                    valueText = { value ->
                        if (value <= 0f) offLabel
                        else NumberFormat.getPercentInstance().format(value / 1000.0)
                    },
                )
                Spacer(Modifier.height(2.dp))
                SliderSettingsItem(
                    label = stringResource(R.string.equalizer_loudness),
                    value = vmState.loudnessEnhancerStrength,
                    valueRange = 0f..1000f,
                    steps = 0,
                    onValueChange = { value ->
                        if (value > 0f && !vmState.loudnessEnhancerEnabled) onLoudnessEnabledChange(true)
                        if (value <= 0f && vmState.loudnessEnhancerEnabled) onLoudnessEnabledChange(false)
                        onLoudnessStrengthChange(value)
                    },
                    valueText = { value ->
                        if (value <= 0f) offLabel else "${signedDb((value / 100.0).roundToInt())} dB"
                    },
                )
            }

            // Crossfeed
            val crossfeedIndex = when {
                crossfeedLevel <= 0.3f -> 0
                crossfeedLevel <= 0.65f -> 1
                else -> 2
            }
            AdvancedSection(stringResource(R.string.crossfeed_title)) {
                EqSwitchSettingItem(
                    title = stringResource(R.string.crossfeed_title),
                    subtitle = stringResource(R.string.crossfeed_subtitle),
                    checked = crossfeedEnabled,
                    onCheckedChange = onCrossfeedEnabledChange,
                    leadingIcon = { Icon(Icons.Rounded.Radio, null, tint = MaterialTheme.colorScheme.primary) },
                )
                Spacer(Modifier.height(2.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ConnectedToggleButtonRow(
                        labels = persistentListOf(
                            stringResource(R.string.crossfeed_level_light),
                            stringResource(R.string.crossfeed_level_medium),
                            stringResource(R.string.crossfeed_level_strong),
                        ),
                        selectedIndex = if (crossfeedEnabled) crossfeedIndex else -1,
                        onSelect = { index ->
                            if (!crossfeedEnabled) onCrossfeedEnabledChange(true)
                            onCrossfeedLevelChange(if (index == 0) 0.2f else if (index == 1) 0.5f else 0.8f)
                        },
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }

            // Night mode
            AdvancedSection(stringResource(R.string.night_mode_title)) {
                EqSwitchSettingItem(
                    title = stringResource(R.string.night_mode_title),
                    subtitle = stringResource(R.string.night_mode_subtitle),
                    checked = nightModeEnabled,
                    onCheckedChange = viewModel::setNightModeEnabled,
                    leadingIcon = { Icon(Icons.Rounded.Radio, null, tint = MaterialTheme.colorScheme.primary) },
                )
                Spacer(Modifier.height(2.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ConnectedToggleButtonRow(
                        labels = persistentListOf(
                            stringResource(R.string.night_mode_light),
                            stringResource(R.string.night_mode_medium),
                            stringResource(R.string.night_mode_strong),
                        ),
                        selectedIndex = if (nightModeEnabled) nightModePreset.ordinal else -1,
                        onSelect = { index ->
                            if (!nightModeEnabled) viewModel.setNightModeEnabled(true)
                            viewModel.setNightModePreset(NightModePreset.entries[index])
                        },
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }

            // System volume (kept from local advanced panel)
            AdvancedSection(stringResource(R.string.equalizer_volume)) {
                SliderSettingsItem(
                    label = stringResource(R.string.equalizer_volume),
                    value = systemVolume,
                    valueRange = 0f..1f,
                    steps = 0,
                    onValueChange = onSystemVolumeChange,
                    valueText = { "${(it * 100).roundToInt()}%" },
                )
            }
        }
    }

    val editingFilter = editingIndex?.let { parametricEq.filters.getOrNull(it) }
    if (editingIndex != null && editingFilter != null) {
        FilterEditorSheet(
            index = editingIndex!!,
            filter = editingFilter,
            onChange = { viewModel.updateFilter(editingIndex!!, it) },
            onChangeFinished = viewModel::commitParametric,
            onDelete = { viewModel.removeFilter(editingIndex!!); editingIndex = null },
            onDismiss = { editingIndex = null },
        )
    }
    if (isResetting) {
        PixelAlertDialog(
            onDismissRequest = { isResetting = false },
            title = { Text(stringResource(R.string.parametric_eq_reset_confirm_title)) },
            text = { Text(stringResource(R.string.parametric_eq_reset_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    isResetting = false
                    viewModel.resetParametric()
                }) {
                    Text(stringResource(R.string.parametric_eq_reset), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { isResetting = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun AdvancedSection(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp, top = 11.dp, bottom = 11.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun ParametricResponseCurve(eq: ParametricEq) {
    val response = remember(eq.filters, eq.preampDb) { parametricResponseDb(eq.filters, eq.preampDb, CurveFrequencies) }
    val rangeDb = remember(response) { max(12.0, response.maxOf { abs(it) } + 3.0).toFloat() }
    val curveColor = if (eq.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val description = stringResource(R.string.parametric_eq_curve_cd)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics { contentDescription = description }
                .drawWithCache {
                    val midY = size.height / 2f
                    val gridStrokePx = 1.dp.toPx()
                    val curveStroke = Stroke(width = 2.5.dp.toPx())
                    val path = Path()
                    val lastIndex = (response.size - 1).coerceAtLeast(1)
                    response.forEachIndexed { i, db ->
                        val x = size.width * i / lastIndex
                        val y = midY - (db.toFloat() / rangeDb) * midY
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    onDrawBehind {
                        drawLine(gridColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = gridStrokePx)
                        drawPath(path, curveColor, style = curveStroke)
                    }
                },
        )
    }
}

@Composable
private fun FilterRow(
    index: Int,
    count: Int,
    filter: ParametricFilter,
    enabled: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val contentAlpha = if (enabled) 1f else 0.6f
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.parametric_eq_filter_title, index + 1, filterTypeLabel(filter.type)),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                )
                Text(
                    text = stringResource(
                        R.string.parametric_eq_filter_summary,
                        formatFrequency(filter.frequencyHz),
                        formatDb(filter.gainDb),
                        formatQ(filter.q),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                )
            }
            IconButton(onClick = onDelete, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.parametric_eq_delete_filter))
            }
        }
    }
}

@Composable
private fun FilterEditorSheet(
    index: Int,
    filter: ParametricFilter,
    onChange: (ParametricFilter) -> Unit,
    onChangeFinished: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.parametric_eq_filter_title, index + 1, filterTypeLabel(filter.type)),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            ConnectedToggleButtonRow(
                labels = persistentListOf(
                    stringResource(R.string.parametric_eq_type_peaking),
                    stringResource(R.string.parametric_eq_type_low_shelf),
                    stringResource(R.string.parametric_eq_type_high_shelf),
                ),
                selectedIndex = filter.type.ordinal,
                onSelect = {
                    onChange(filter.copy(type = ParametricFilterType.entries[it]))
                    onChangeFinished()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            ValueSlider(
                label = stringResource(R.string.parametric_eq_frequency),
                valueText = formatFrequency(filter.frequencyHz),
                value = frequencyToPosition(filter.frequencyHz),
                valueRange = 0f..1f,
                onValueChange = { onChange(filter.copy(frequencyHz = positionToFrequency(it))) },
                onValueChangeFinished = onChangeFinished,
            )
            ValueSlider(
                label = stringResource(R.string.parametric_eq_gain),
                valueText = formatDb(filter.gainDb),
                value = filter.gainDb.toFloat(),
                valueRange = -ParametricFilter.MAX_GAIN_DB.toFloat()..ParametricFilter.MAX_GAIN_DB.toFloat(),
                onValueChange = { onChange(filter.copy(gainDb = roundTo(it.toDouble(), 0.1))) },
                onValueChangeFinished = onChangeFinished,
            )
            ValueSlider(
                label = stringResource(R.string.parametric_eq_q),
                valueText = formatQ(filter.q),
                value = qToPosition(filter.q),
                valueRange = 0f..1f,
                onValueChange = { onChange(filter.copy(q = positionToQ(it))) },
                onValueChangeFinished = onChangeFinished,
            )
            FlowRow(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDelete, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.parametric_eq_delete_filter))
                }
                FilledTonalButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.parametric_eq_done))
                }
            }
        }
    }
}

@Composable
private fun ValueSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(text = label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
        )
    }
}

@Composable
private fun filterTypeLabel(type: ParametricFilterType): String = stringResource(
    when (type) {
        ParametricFilterType.PEAKING -> R.string.parametric_eq_type_peaking
        ParametricFilterType.LOW_SHELF -> R.string.parametric_eq_type_low_shelf
        ParametricFilterType.HIGH_SHELF -> R.string.parametric_eq_type_high_shelf
    }
)

@Composable
private fun formatDb(db: Double): String =
    stringResource(R.string.audio_value_db, signedDb(db.roundToInt()))

@Composable
private fun formatFrequency(hz: Double): String = if (hz < 1_000) {
    stringResource(R.string.audio_value_hz, hz.roundToInt().toString())
} else {
    stringResource(R.string.audio_value_khz, "%.1f".format(hz / 1_000.0))
}

private fun formatQ(q: Double): String = "%.2f".format(q)

private fun roundTo(value: Double, step: Double): Double = (value / step).roundToInt() * step

private const val MIN_FREQUENCY_HZ = 20.0
private const val MAX_FREQUENCY_HZ = 20_000.0
private val LogSpan = ln(MAX_FREQUENCY_HZ / MIN_FREQUENCY_HZ)
private val QLogSpan = ln(ParametricFilter.MAX_Q / ParametricFilter.MIN_Q)

private fun frequencyToPosition(hz: Double): Float =
    (ln(hz.coerceIn(MIN_FREQUENCY_HZ, MAX_FREQUENCY_HZ) / MIN_FREQUENCY_HZ) / LogSpan).toFloat()

private fun positionToFrequency(position: Float): Double =
    MIN_FREQUENCY_HZ * kotlin.math.exp(position.coerceIn(0f, 1f) * LogSpan)

private fun qToPosition(q: Double): Float =
    (ln(q.coerceIn(ParametricFilter.MIN_Q, ParametricFilter.MAX_Q) / ParametricFilter.MIN_Q) / QLogSpan).toFloat()

private fun positionToQ(position: Float): Double =
    ParametricFilter.MIN_Q * kotlin.math.exp(position.coerceIn(0f, 1f) * QLogSpan)
