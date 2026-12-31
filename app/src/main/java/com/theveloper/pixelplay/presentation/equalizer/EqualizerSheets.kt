@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.theveloper.pixelplay.presentation.equalizer

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.equalizer.EqualizerPreset
import com.theveloper.pixelplay.presentation.components.PixelAlertDialog
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun segmentShape(index: Int, total: Int) = when {
    total <= 1 -> RoundedCornerShape(24.dp)
    index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
    index == total - 1 -> RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
    else -> RoundedCornerShape(8.dp)
}

@Composable
internal fun PresetsSheet(
    state: EqualizerUiState,
    onSelect: (EqualizerPreset) -> Unit,
    onPinnedOrderChange: (presetIds: List<String>) -> Unit,
    onPinnedChange: (presetId: String, isPinned: Boolean) -> Unit,
    onRename: (EqualizerPreset) -> Unit,
    onDelete: (EqualizerPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftOrder by remember { mutableStateOf<List<String>?>(null) }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        draftOrder = draftOrder?.toMutableList()?.apply { add(to.index, removeAt(from.index)) }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val savedTitle = stringResource(R.string.presentation_batch_g_presets_saved_title)
    val builtInTitle = stringResource(R.string.eq_presets_built_in)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun closeSheet(after: () -> Unit = {}) {
        scope.launch {
            sheetState.hide()
            after()
            onDismiss()
        }
    }

    AppBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        EqSheetTitle(
            text = stringResource(R.string.presentation_batch_d_eq_presets_cd),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            val order = draftOrder
            if (order == null) {
                TextButton(onClick = { draftOrder = state.pinnedPresetIds - EqualizerPreset.FLAT.name }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.presentation_batch_d_eq_edit_tab_title))
                }
            } else {
                TextButton(
                    onClick = { draftOrder = EqualizerPreset.ALL_PRESETS.map { it.name } - EqualizerPreset.FLAT.name },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.cd_reset)) }
                TextButton(
                    onClick = {
                        onPinnedOrderChange(order)
                        draftOrder = null
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.action_done)) }
            }
        }
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            val order = draftOrder
            if (order != null) {
                val presets = order.mapNotNull { id ->
                    state.savedPresets.find { it.name == id } ?: EqualizerPreset.ALL_PRESETS.find { it.name == id }
                }
                itemsIndexed(presets, key = { _, it -> it.name }, contentType = { _, _ -> "reorder" }) { index, preset ->
                    ReorderableItem(reorderState, key = preset.name) { isDragging ->
                        PresetRow(
                            preset = preset,
                            shape = Modifier.clip(segmentShape(index, presets.size)),
                            isSelected = isDragging,
                            onClick = null,
                        ) {
                            PinButton(isPinned = true) { draftOrder = order - preset.name }
                            IconButton(onClick = {}, modifier = Modifier.draggableHandle()) {
                                Icon(Icons.Rounded.DragIndicator, contentDescription = stringResource(R.string.presentation_batch_b_reorder))
                            }
                        }
                    }
                }
                return@LazyColumn
            }
            fun togglePin(preset: EqualizerPreset) = onPinnedChange(preset.name, preset.name !in state.pinnedPresetIds)
            fun pick(preset: EqualizerPreset) {
                onSelect(preset)
                closeSheet()
            }
            if (state.savedPresets.isNotEmpty()) {
                presetGroup(
                    savedTitle,
                    state.savedPresets, state, ::pick, ::togglePin
                ) { preset ->
                    SavedPresetMenu(onRename = { onRename(preset) }, onDelete = { onDelete(preset) })
                }
            }
            presetGroup(
                builtInTitle,
                EqualizerPreset.ALL_PRESETS, state, ::pick, ::togglePin
            )
        }
    }
}

private fun LazyListScope.presetGroup(
    title: String,
    presets: List<EqualizerPreset>,
    state: EqualizerUiState,
    onPick: (EqualizerPreset) -> Unit,
    onTogglePin: (EqualizerPreset) -> Unit,
    trailing: @Composable (EqualizerPreset) -> Unit = {},
) {
    item(key = "title_$title", contentType = "title") {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
        )
    }
    itemsIndexed(presets, key = { _, it -> it.name }, contentType = { _, _ -> "preset" }) { index, preset ->
        PresetRow(
            preset = preset,
            shape = Modifier.clip(segmentShape(index, presets.size)),
            isSelected = preset.name == state.activePresetId,
            onClick = { onPick(preset) },
        ) {
            if (preset.name != EqualizerPreset.FLAT.name) {
                PinButton(isPinned = preset.name in state.pinnedPresetIds) { onTogglePin(preset) }
            }
            trailing(preset)
        }
    }
}

@Composable
private fun PresetRow(
    preset: EqualizerPreset,
    shape: Modifier,
    isSelected: Boolean,
    onClick: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = shape
            .fillMaxWidth()
            .background(if (isSelected) colors.secondaryContainer else colors.surfaceContainerHigh)
            .then(if (onClick != null) Modifier.clickable(interactionSource, LocalIndication.current, onClick = onClick) else Modifier)
            .semantics { selected = isSelected }
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 8.dp),
    ) {
        MiniCurve(
            bands = preset.bandLevels,
            color = if (isSelected) colors.onSecondaryContainer else colors.primary,
            zeroColor = colors.outlineVariant,
            modifier = Modifier.size(width = 48.dp, height = 24.dp),
        )
        Text(
            text = preset.label(),
            style = MaterialTheme.typography.bodyLarge,
            color = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
        )
        actions()
    }
}

@Composable
private fun PinButton(isPinned: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
        Icon(
            imageVector = if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            contentDescription = stringResource(if (isPinned) R.string.presentation_batch_g_presets_cd_unpin else R.string.presentation_batch_g_presets_cd_pin),
            tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SavedPresetMenu(onRename: () -> Unit, onDelete: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.presentation_batch_b_more_options))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.presentation_batch_g_presets_cd_rename)) },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = { isOpen = false; onRename() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.presentation_batch_g_presets_cd_delete)) },
                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                onClick = { isOpen = false; onDelete() },
            )
        }
    }
}

@Composable
internal fun BandListSheet(
    levels: State<List<Int>>,
    onBandChange: (Int, Int) -> Unit,
    onBandChangeFinished: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        EqSheetTitle(
            text = stringResource(R.string.eq_all_bands),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        )
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            EqualizerPreset.BAND_FREQUENCIES_HZ.forEachIndexed { band, hz ->
                BandRow(band, hz, levels, onBandChange, onBandChangeFinished)
            }
        }
    }
}

@Composable
private fun BandRow(
    band: Int,
    hz: Int,
    levels: State<List<Int>>,
    onBandChange: (Int, Int) -> Unit,
    onBandChangeFinished: () -> Unit,
) {
    val level by remember(levels, band) { derivedStateOf { levels.value.getOrElse(band) { 0 } } }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(56.dp)) {
        Text(
            text = bandLabel(hz),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 56.dp),
        )
        Slider(
            value = level.toFloat(),
            onValueChange = { onBandChange(band, it.roundToInt()) },
            onValueChangeFinished = onBandChangeFinished,
            valueRange = -EQ_MAX_DB.toFloat()..EQ_MAX_DB.toFloat(),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(
            text = stringResource(R.string.audio_value_db, signedDb(level)),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = if (level == 0) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 56.dp),
        )
    }
}

@Composable
internal fun DeletePresetDialog(name: String, onDismiss: () -> Unit, onDelete: () -> Unit) {
    PixelAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.presentation_batch_g_presets_cd_delete)) },
        text = { Text(name) },
        confirmButton = {
            Button(onClick = { onDelete(); onDismiss() }) {
                Text(stringResource(R.string.equalizer_presets_cd_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
