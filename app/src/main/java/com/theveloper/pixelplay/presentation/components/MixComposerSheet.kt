@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.theveloper.pixelplay.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import coil.size.Size
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.playlist.nlp.MixMoment
import com.theveloper.pixelplay.data.playlist.nlp.MixSuggestion
import com.theveloper.pixelplay.data.playlist.nlp.SmartMixRequest
import com.theveloper.pixelplay.presentation.components.subcomps.PlayingEqIcon
import com.theveloper.pixelplay.presentation.viewmodel.MixPreview
import com.theveloper.pixelplay.presentation.viewmodel.suggestionText
import com.theveloper.pixelplay.ui.theme.GoogleSansRounded
import kotlin.math.roundToInt

private enum class MixComposerPage { Request, Refine, Preview }

private data class MixSuggestionPill(
    val key: String,
    val label: String,
    val description: String?,
    val icon: ImageVector,
    val polygon: RoundedPolygon,
)

private val PromptMinHeight = 112.dp
private val PromptActionWidth = 68.dp
private val PreviewFabSize = 80.dp
private val PreviewBarHeight = 64.dp
private val RequestBottomPadding = 12.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MixComposerSheet(
    isDailyMix: Boolean,
    preview: MixPreview?,
    isGenerating: Boolean,
    isSaving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onGenerate: (String, Int) -> Unit,
    onEditRequest: () -> Unit,
    onClearError: () -> Unit,
    onPlay: () -> Unit,
    onSave: (String) -> Unit,
    onUseForToday: () -> Unit,
    suggestions: List<List<MixSuggestion>> = emptyList(),
) {
    var request by rememberSaveable(isDailyMix) { mutableStateOf("") }
    var selectedCount by rememberSaveable(isDailyMix) { mutableStateOf<Int?>(null) }
    var selectedEnergy by rememberSaveable(isDailyMix) { mutableStateOf<Int?>(null) }
    var refining by rememberSaveable(isDailyMix) { mutableStateOf(false) }
    var lastPreview by remember { mutableStateOf<MixPreview?>(null) }
    SideEffect { preview?.let { lastPreview = it } }
    val shownPreview = preview ?: lastPreview
    var playlistName by rememberSaveable(shownPreview?.requestId) {
        mutableStateOf(shownPreview?.suggestedName.orEmpty())
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val haptics = rememberMixHaptics()
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val palette = neuralMixPalette()
    val motion = remember { MotionScheme.expressive() }
    val requestLabel = stringResource(R.string.mix_request_label)
    val actionLabel = stringResource(R.string.mix_preview_action)
    val thinkingLabel = stringResource(R.string.mix_thinking)
    val ime = WindowInsets.ime
    val keyboardVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = colors.surfaceContainerHighest,
        unfocusedContainerColor = palette.panel,
        disabledContainerColor = palette.panel,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
    )
    val maxHeight = LocalWindowInfo.current.containerDpSize.height * .94f
    val page = when { preview != null -> MixComposerPage.Preview; refining -> MixComposerPage.Refine; else -> MixComposerPage.Request }
    val composerTitle = stringResource(if (isDailyMix) R.string.mix_tune_today else R.string.mix_title)
    val requestScroll = rememberScrollState()
    val refineScroll = rememberScrollState()
    val stage = remember { NeuralMixStage() }
    val stageVisibility = androidx.compose.animation.core.animateFloatAsState(
        if (keyboardVisible) 0f else 1f, motion.defaultEffectsSpec(), label = "mix_stage"
    )

    val expanded = isGenerating || preview != null
    val expansionState = androidx.compose.animation.core.animateFloatAsState(
        if (expanded) 1f else 0f,
        remember { MotionScheme.standard().slowSpatialSpec() }, label = "mix_expansion"
    )
    val expansion = { expansionState.value }
    val expandedLayout by remember { derivedStateOf { expansionState.value > 0f } }
    val requestMetrics = remember { IntArray(2) }
    val bodyBottomPx = with(density) { RequestBottomPadding.roundToPx() }
    val statusTop = WindowInsets.statusBars.getTop(density)
    val navBottom = WindowInsets.navigationBars.getBottom(density)
    val navBottomDp = with(density) { navBottom.toDp() }

    val promptStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSansRounded)
    val placeholder = stringResource(R.string.mix_request_placeholder)
    val windowWidth = LocalWindowInfo.current.containerSize.width
    var promptArea by remember(windowWidth) {
        mutableStateOf(
            with(density) {
                IntSize(
                    (windowWidth - (32 + 40 + 4 + 32).dp.roundToPx() - PromptActionWidth.roundToPx()).coerceAtLeast(0),
                    (PromptMinHeight - 32.dp).roundToPx()
                )
            }
        )
    }
    val promptFontSize = rememberFittedFontSize(
        request.ifEmpty { placeholder }, promptStyle, promptArea, max = 30.sp, min = promptStyle.fontSize
    )
    val sendInteraction = remember { MutableInteractionSource() }
    val sendPressed by sendInteraction.collectIsPressedAsState()
    val sendRound = sendPressed || isGenerating
    val sendInner = animateDpAsState(if (sendRound) PromptActionWidth / 2 else 8.dp, motion.fastSpatialSpec(), label = "mix_send_inner")
    val sendOuter = animateDpAsState(if (sendRound) PromptActionWidth / 2 else 26.dp, motion.fastSpatialSpec(), label = "mix_send_outer")
    val sendShape = remember(sendInner, sendOuter) {
        DeferredShape {
            val inner = sendInner.value.coerceAtLeast(0.dp)
            val outer = sendOuter.value.coerceAtLeast(0.dp)
            RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
        }
    }
    val generate = {
        if (request.isNotBlank() && !isGenerating && !isSaving) {
            haptics.perform(MixHapticLevel.Strong)
            keyboard?.hide()
            focus.clearFocus()
            onGenerate(SmartMixRequest.prompt(request.trim(), selectedEnergy, selectedCount), selectedCount ?: 25)
        }
    }
    var mixUsed by remember { mutableStateOf(false) }
    val editRequest = { haptics.perform(MixHapticLevel.Light); keyboard?.hide(); focus.clearFocus(); onEditRequest() }

    BottomFloatingCard(
        page = page,
        parentPage = if (page == MixComposerPage.Request) null else MixComposerPage.Request,
        pageOrder = { it.ordinal },
        title = composerTitle,
        dismissEnabled = !isSaving,
        swipeDismissEnabled = !expandedLayout,
        expansion = expansion,
        restingHeight = if (expanded) null else ({
            requestMetrics[0] + requestMetrics[1] + bodyBottomPx + (navBottom * expansion().coerceIn(0f, 1f)).roundToInt()
        }),
        onNavigateBack = {
            keyboard?.hide(); focus.clearFocus(); refining = false
            if (preview != null) onEditRequest()
        },
        onDismissRequest = onDismiss,
    ) { currentPage, back, close ->
        Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) {
            NeuralMixAtmosphere(Modifier.matchParentSize(), strength = .75f)
            if (currentPage == MixComposerPage.Request) {
                NeuralMixThinking(stage, Modifier.matchParentSize(), active = isGenerating, visibility = { stageVisibility.value })
            }
            Column(
                Modifier.fillMaxWidth().then(if (expandedLayout) Modifier else Modifier.heightIn(max = maxHeight)),
                verticalArrangement = remember(currentPage) {
                    TopReportingHeader(if (currentPage == MixComposerPage.Request) requestMetrics else null)
                }
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .expansionInsets(expansion, top = statusTop)
                        .padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (currentPage != MixComposerPage.Request) {
                        IconButton(
                            { haptics.perform(MixHapticLevel.Light); back() },
                            enabled = !isSaving,
                            modifier = Modifier.background(palette.panel, RoundedCornerShape(50))
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mix_back), Modifier.size(22.dp))
                        }
                    } else NeuralMixEmblem()
                    Text(
                        if (currentPage == MixComposerPage.Refine) stringResource(R.string.mix_refine) else composerTitle,
                        Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = GoogleSansRounded,
                        fontWeight = FontWeight.Medium,
                    )
                    IconButton(
                        close,
                        enabled = !isSaving,
                        modifier = Modifier.background(palette.panel, RoundedCornerShape(50))
                    ) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.mix_close), Modifier.size(22.dp))
                    }
                }

                when (currentPage) {
                    MixComposerPage.Request -> {
                        Column(
                            Modifier.weight(1f, fill = expandedLayout)
                                .expansionInsets(expansion, bottom = navBottom)
                                .verticalScroll(requestScroll).padding(bottom = RequestBottomPadding),
                            verticalArrangement = remember { SlackAroundFirst(16.dp, requestMetrics) { !keyboardVisible } },
                        ) {
                            AnimatedVisibility(
                                !keyboardVisible,
                                enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.defaultSpatialSpec()),
                                exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(tween(220, easing = FastOutSlowInEasing))
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                                ) {
                                    Spacer(Modifier.fillMaxWidth().height(128.dp).neuralMixStage(stage))
                                    Text(
                                        requestLabel,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontFamily = GoogleSansRounded,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp).semantics { heading() }
                                    )
                                    AnimatedContent(
                                        isGenerating,
                                        transitionSpec = {
                                            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec())
                                        },
                                        label = "mix_status"
                                    ) { working ->
                                        Text(
                                            if (working) thinkingLabel else stringResource(
                                                if (isDailyMix) R.string.mix_daily_subtitle else R.string.mix_library_subtitle
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }
                                        )
                                    }
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val fittedStyle = promptStyle.copy(fontSize = promptFontSize, lineHeight = promptFontSize * 1.2f)
                                TextField(
                                    request,
                                    onValueChange = { request = it; onClearError() },
                                    modifier = Modifier.weight(1f).heightIn(min = PromptMinHeight)
                                        .onSizeChanged {
                                            val inset = with(density) { 32.dp.roundToPx() }
                                            promptArea = IntSize(
                                                (it.width - inset).coerceAtLeast(0),
                                                with(density) { (PromptMinHeight - 32.dp).roundToPx() }
                                            )
                                        }
                                        .semantics { contentDescription = requestLabel },
                                    placeholder = { Text(placeholder, style = fittedStyle) },
                                    maxLines = 5,
                                    shape = RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                                    colors = fieldColors,
                                    textStyle = fittedStyle,
                                    enabled = !isGenerating,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { generate() })
                                )
                                NeuralMixButton(
                                    { generate() },
                                    enabled = request.isNotBlank() && !isGenerating,
                                    busy = isGenerating,
                                    interactionSource = sendInteraction,
                                    modifier = Modifier.width(PromptActionWidth).fillMaxHeight().semantics {
                                        contentDescription = actionLabel
                                        if (isGenerating) {
                                            stateDescription = thinkingLabel
                                        }
                                    },
                                    shape = sendShape,
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    AnimatedContent(
                                        isGenerating,
                                        transitionSpec = {
                                            (fadeIn(motion.fastEffectsSpec()) + scaleIn(initialScale = 0.6f)) togetherWith
                                                (fadeOut(motion.fastEffectsSpec()) + scaleOut(targetScale = 0.6f))
                                        },
                                        label = "mix_prompt_action"
                                    ) { working ->
                                        if (working) {
                                            PlayingEqIcon(
                                                Modifier.size(28.dp),
                                                color = LocalContentColor.current,
                                                bars = 4,
                                                minHeightFraction = 0.3f,
                                                phaseDurationMillis = 1800
                                            )
                                        } else {
                                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(28.dp))
                                        }
                                    }
                                }
                            }
                            MixSuggestionRows(
                                suggestions, request, visible = !keyboardVisible, enabled = !isGenerating,
                                onChoose = { haptics.perform(MixHapticLevel.Medium); request = it; onClearError() }
                            )
                            error?.let { Box(Modifier.padding(horizontal = 20.dp)) { MixError(it) } }
                            MixRefineRow(
                                selectedCount, selectedEnergy, enabled = !isGenerating,
                                onClick = {
                                    haptics.perform(MixHapticLevel.Medium)
                                    keyboard?.hide(); focus.clearFocus(); refining = true
                                }
                            )
                        }
                    }

                    MixComposerPage.Refine -> {
                        Column(
                            Modifier.weight(1f, fill = false).verticalScroll(refineScroll).padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                request.ifBlank { requestLabel },
                                style = MaterialTheme.typography.headlineSmall,
                                fontFamily = GoogleSansRounded,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                            Surface(color = colors.surfaceContainer, shape = RoundedCornerShape(22.dp)) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.mix_length), style = MaterialTheme.typography.titleMedium)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(null, 15, 25, 50).forEach { count ->
                                            NeuralMixChoice(
                                                if (count == null) stringResource(R.string.mix_auto) else stringResource(R.string.mix_up_to, count),
                                                selectedCount == count, true,
                                                onClick = { haptics.perform(MixHapticLevel.Tick); selectedCount = count; onClearError() }
                                            )
                                        }
                                    }
                                }
                            }
                            Surface(color = colors.surfaceContainer, shape = RoundedCornerShape(22.dp)) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.mix_energy), style = MaterialTheme.typography.titleMedium)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(
                                            null to R.string.mix_auto,
                                            85 to R.string.mix_energy_calm,
                                            120 to R.string.mix_energy_steady,
                                            165 to R.string.mix_energy_energetic
                                        ).forEach { (bpm, label) ->
                                            NeuralMixChoice(
                                                stringResource(label), selectedEnergy == bpm, true,
                                                onClick = { haptics.perform(MixHapticLevel.Tick); selectedEnergy = bpm; onClearError() }
                                            )
                                        }
                                    }
                                }
                            }
                            Text(stringResource(R.string.mix_refine_hint), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        NeuralMixButton(
                            { haptics.perform(MixHapticLevel.Light); back() },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)
                        ) {
                            Text(stringResource(R.string.mix_done), fontFamily = GoogleSansRounded)
                        }
                    }

                    MixComposerPage.Preview -> {
                        if (shownPreview != null) {
                            Box(Modifier.weight(1f, fill = expandedLayout).fillMaxWidth()) {
                                MixPreviewList(
                                    shownPreview, isDailyMix, isSaving, error, playlistName, fieldColors,
                                    onNameChange = { playlistName = it; onClearError() },
                                    onNameDone = { keyboard?.hide(); focus.clearFocus() },
                                    bottomPadding = PreviewFabSize + navBottomDp + 32.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                                MixPreviewActionBar(
                                    isDailyMix = isDailyMix,
                                    saved = shownPreview.savedName != null,
                                    saving = isSaving,
                                    saveEnabled = !isSaving && shownPreview.savedName == null && playlistName.isNotBlank(),
                                    onEdit = editRequest,
                                    onSave = {
                                        haptics.perform(MixHapticLevel.Strong)
                                        keyboard?.hide(); focus.clearFocus(); onSave(playlistName)
                                    },
                                    onPrimary = {
                                        if (!mixUsed) {
                                            mixUsed = true
                                            haptics.perform(MixHapticLevel.Strong)
                                            if (isDailyMix) onUseForToday() else onPlay()
                                            close()
                                        }
                                    },
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                        .padding(start = 16.dp, end = 16.dp, bottom = navBottomDp + 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.expansionInsets(expansion: () -> Float, top: Int = 0, bottom: Int = 0) = layout { measurable, constraints ->
    val e = expansion().coerceIn(0f, 1f)
    val above = (top * e).roundToInt()
    val below = (bottom * e).roundToInt()
    val placeable = measurable.measure(constraints.offset(vertical = -(above + below)))
    layout(placeable.width, (placeable.height + above + below).coerceIn(constraints.minHeight, constraints.maxHeight)) {
        placeable.place(0, above)
    }
}

private class TopReportingHeader(private val metrics: IntArray?) : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        metrics?.set(0, sizes.firstOrNull() ?: 0)
        var y = 0
        sizes.forEachIndexed { index, size -> outPositions[index] = y; y += size }
    }
}

private class SlackAroundFirst(
    override val spacing: Dp,
    private val metrics: IntArray,
    private val hasHero: () -> Boolean,
) : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val gap = spacing.roundToPx()
        val used = sizes.sum() + gap * (sizes.size - 1).coerceAtLeast(0)
        metrics[1] = used
        val slack = (totalSize - used).coerceAtLeast(0)
        if (hasHero() && sizes.isNotEmpty()) {
            var y = slack / 2
            sizes.forEachIndexed { index, size ->
                outPositions[index] = y
                y += size + gap
                if (index == 0) y += slack - slack / 2
            }
        } else {
            var y = 0
            sizes.forEachIndexed { index, size ->
                outPositions[index] = y
                y += size + gap
            }
        }
    }
}

@Composable
private fun MixRefineRow(selectedCount: Int?, selectedEnergy: Int?, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val length = selectedCount?.let { stringResource(R.string.mix_up_to, it) } ?: stringResource(R.string.mix_auto)
    val energy = stringResource(
        when (selectedEnergy) {
            85 -> R.string.mix_energy_calm
            120 -> R.string.mix_energy_steady
            165 -> R.string.mix_energy_energetic
            else -> R.string.mix_auto
        }
    )
    val summary = stringResource(R.string.mix_selection_summary, length, energy)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(28.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { stateDescription = summary }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            Modifier.size(44.dp).clip(remember { MixPolygonShape(MaterialShapes.Cookie4Sided) }).background(colors.tertiaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Tune, null, Modifier.size(22.dp), tint = colors.onTertiaryContainer)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.mix_refine),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = GoogleSansRounded,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RefineValue(Icons.Rounded.FormatListNumbered, length)
                RefineValue(Icons.Rounded.Bolt, energy)
            }
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
            Modifier.padding(end = 8.dp).size(22.dp), tint = colors.onSurface
        )
    }
}

@Composable
private fun RefineValue(icon: ImageVector, text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(50)
    ) {
        Row(
            Modifier.padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, null, Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontFamily = GoogleSansRounded, maxLines = 1)
        }
    }
}

@Composable
private fun MixPreviewList(
    preview: MixPreview, isDailyMix: Boolean, isSaving: Boolean, error: String?, playlistName: String,
    fieldColors: TextFieldColors, onNameChange: (String) -> Unit, onNameDone: () -> Unit, bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        modifier, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "summary") {
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    preview.request,
                    style = MaterialTheme.typography.headlineMedium,
                    fontFamily = GoogleSansRounded,
                    fontWeight = FontWeight.Medium
                )
                val minutes = (preview.songs.sumOf { it.duration } / 60_000L).toInt()
                Surface(color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer, shape = RoundedCornerShape(16.dp)) {
                    Text(
                        pluralStringResource(R.plurals.mix_matching_songs, preview.songs.size, preview.songs.size, minutes),
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                if (preview.requestedCount != null && preview.songs.size < preview.requestedCount) {
                    Text(stringResource(R.string.mix_short_result), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (!isDailyMix && preview.savedName == null) {
                    TextField(
                        playlistName, onValueChange = onNameChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.mix_playlist_name)) },
                        shape = RoundedCornerShape(28.dp),
                        colors = fieldColors,
                        singleLine = true,
                        enabled = !isSaving,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onNameDone() })
                    )
                }
                preview.savedName?.let {
                    Text(stringResource(R.string.mix_saved, it), style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                }
                error?.let { MixError(it) }
                Spacer(Modifier.height(4.dp))
            }
        }
        itemsIndexed(preview.songs, key = { _, song -> song.id }, contentType = { _, _ -> "mix_song" }) { index, song ->
            val trackShape = RoundedCornerShape(
                topStart = if (index == 0) 24.dp else 8.dp,
                topEnd = if (index == 0) 24.dp else 8.dp,
                bottomStart = if (index == preview.songs.lastIndex) 24.dp else 8.dp,
                bottomEnd = if (index == preview.songs.lastIndex) 24.dp else 8.dp
            )
            Row(
                Modifier.fillMaxWidth().clip(trackShape).background(colors.surfaceContainer).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OptimizedAlbumArt(
                    song.albumArtUriString, song.title,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)),
                    targetSize = Size(156, 156)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        song.displayArtist,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MixPreviewActionBar(
    isDailyMix: Boolean, saved: Boolean, saving: Boolean, saveEnabled: Boolean,
    onEdit: () -> Unit, onSave: () -> Unit, onPrimary: () -> Unit, modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val palette = neuralMixPalette()
    val motion = remember { MotionScheme.expressive() }
    val fabInteraction = remember { MutableInteractionSource() }
    val fabPressed by fabInteraction.collectIsPressedAsState()
    val fabCorner = animateDpAsState(if (fabPressed) PreviewFabSize / 2 else 20.dp, motion.fastSpatialSpec(), label = "mix_fab_shape")
    val fabShape = remember(fabCorner) { DeferredShape { RoundedCornerShape(fabCorner.value.coerceAtLeast(0.dp)) } }
    val primaryLabel = stringResource(if (isDailyMix) R.string.mix_use_today else R.string.mix_play)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            modifier = Modifier.weight(1f).height(PreviewBarHeight),
            shape = CircleShape,
            color = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledIconButton(
                    onEdit, enabled = !saving, modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = colors.onSecondaryContainer.copy(alpha = .10f),
                        contentColor = colors.onSecondaryContainer,
                        disabledContainerColor = colors.onSecondaryContainer.copy(alpha = .06f),
                        disabledContentColor = colors.onSecondaryContainer.copy(alpha = .38f),
                    )
                ) {
                    Icon(Icons.Rounded.Edit, stringResource(R.string.mix_edit_request), Modifier.size(22.dp))
                }
                Button(
                    onSave, enabled = saveEnabled,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.secondary,
                        contentColor = colors.onSecondary,
                        disabledContainerColor = if (saved || saving) colors.secondary else colors.onSecondaryContainer.copy(alpha = .12f),
                        disabledContentColor = if (saved || saving) colors.onSecondary else colors.onSecondaryContainer.copy(alpha = .38f),
                    ),
                    contentPadding = PaddingValues(start = 14.dp, end = 18.dp)
                ) {
                    AnimatedContent(
                        when { saving -> 0; saved -> 1; else -> 2 },
                        transitionSpec = { fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
                        label = "mix_save_icon"
                    ) { stage ->
                        when (stage) {
                            0 -> LoadingIndicator(Modifier.size(18.dp), color = colors.onSecondary)
                            1 -> Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                            else -> Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(if (saved) R.string.mix_saved_action else R.string.mix_save),
                        fontFamily = GoogleSansRounded,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        NeuralMixButton(
            onPrimary,
            enabled = !saving,
            interactionSource = fabInteraction,
            modifier = Modifier.size(PreviewFabSize)
                .shadow(10.dp, fabShape, ambientColor = palette.lights[0], spotColor = palette.lights[1])
                .semantics { contentDescription = primaryLabel },
            shape = fabShape,
            contentPadding = PaddingValues(0.dp)
        ) {
            Icon(if (isDailyMix) Icons.Rounded.EventAvailable else Icons.Rounded.PlayArrow, null, Modifier.size(32.dp))
        }
    }
}

@Composable
private fun MixSuggestionRows(
    suggestions: List<List<MixSuggestion>>, request: String, visible: Boolean, enabled: Boolean, onChoose: (String) -> Unit,
) {
    val resources = LocalContext.current.resources
    val configuration = LocalConfiguration.current
    val rows = remember(suggestions, configuration) {
        suggestions.map { row -> row.map { it.toPill(resources) } }.filter { it.isNotEmpty() }
    }
    val motion = remember { MotionScheme.expressive() }
    AnimatedVisibility(
        visible && rows.isNotEmpty(),
        enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.defaultSpatialSpec()),
        exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(tween(220, easing = FastOutSlowInEasing))
    ) {
        StaggeredPillRows(
            rows, itemWidth = null, itemKey = { it.key },
            rowHeight = 48.dp, contentPadding = PaddingValues(horizontal = 20.dp)
        ) { pill, modifier ->
            MixSuggestionChip(
                pill.label, pill.description, pill.icon, pill.polygon, request == pill.label, enabled,
                { onChoose(pill.label) }, modifier
            )
        }
    }
}

private fun MixSuggestion.toPill(resources: android.content.res.Resources): MixSuggestionPill {
    val label = suggestionText(resources, this)
    return when (this) {
        is MixSuggestion.Recent -> MixSuggestionPill(
            key, label, resources.getString(R.string.mix_suggest_recent, text),
            Icons.Rounded.History, MaterialShapes.Circle
        )
        is MixSuggestion.Artist -> if (rediscover) {
            MixSuggestionPill(
                key, label, resources.getString(R.string.mix_suggest_rediscover, name),
                Icons.Rounded.Explore, MaterialShapes.Cookie4Sided
            )
        } else {
            MixSuggestionPill(key, label, null, Icons.Rounded.Person, MaterialShapes.Circle)
        }
        is MixSuggestion.Genre -> MixSuggestionPill(key, label, null, Icons.Rounded.GraphicEq, MaterialShapes.PuffyDiamond)
        is MixSuggestion.DecadeGenre -> MixSuggestionPill(key, label, null, Icons.Rounded.Album, MaterialShapes.PuffyDiamond)
        is MixSuggestion.Moment -> MixSuggestionPill(key, label, null, moment.icon, MaterialShapes.Cookie4Sided)
    }
}

private val MixMoment.icon: ImageVector get() = when (this) {
    MixMoment.MORNING -> Icons.Rounded.WbSunny
    MixMoment.STUDY -> Icons.Rounded.Headphones
    MixMoment.WORKOUT -> Icons.AutoMirrored.Rounded.DirectionsRun
    MixMoment.FEEL_GOOD -> Icons.Rounded.Mood
    MixMoment.CHILL_EVENING -> Icons.Rounded.NightsStay
    MixMoment.LATE_NIGHT -> Icons.Rounded.Bedtime
    MixMoment.PARTY -> Icons.Rounded.Celebration
}

@Composable
private fun MixSuggestionChip(
    label: String, description: String?, icon: ImageVector, polygon: RoundedPolygon, selected: Boolean, enabled: Boolean,
    onClick: () -> Unit, modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = remember(polygon) { MixPolygonShape(polygon) }
    val motion = remember { MotionScheme.expressive() }
    val container by animateColorAsState(
        if (selected) colors.secondaryContainer else colors.surfaceContainer,
        motion.fastEffectsSpec(), label = "mix_suggestion_fill"
    )
    val iconContainer by animateColorAsState(
        if (selected) colors.secondary else colors.surfaceContainerHighest,
        motion.fastEffectsSpec(), label = "mix_suggestion_icon"
    )
    Surface(
        onClick, modifier = modifier.then(
            if (description != null) Modifier.semantics { contentDescription = description } else Modifier
        ),
        enabled = enabled, shape = RoundedCornerShape(50), color = container
    ) {
        Row(
            Modifier.fillMaxHeight().padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(36.dp).clip(shape).background(iconContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, Modifier.size(20.dp), tint = if (selected) colors.onSecondary else colors.onSurfaceVariant)
            }
            Text(
                label, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.labelLarge,
                fontFamily = GoogleSansRounded,
                color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                maxLines = 1, softWrap = false
            )
        }
    }
}

@Composable
private fun MixError(message: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.errorContainer) {
        Text(
            message, Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun rememberFittedFontSize(text: String, style: TextStyle, area: IntSize, max: TextUnit, min: TextUnit): TextUnit {
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val target = remember(text, style, area, max, min) {
        if (area.width <= 0 || area.height <= 0) return@remember null
        fun fits(size: Float) = !measurer.measure(
            text,
            style.copy(fontSize = size.sp, lineHeight = (size * 1.2f).sp),
            constraints = Constraints(maxWidth = area.width, maxHeight = area.height)
        ).hasVisualOverflow
        if (fits(max.value)) return@remember max.value
        var low = min.value
        var high = max.value
        repeat(7) {
            val mid = (low + high) / 2
            if (fits(mid)) low = mid else high = mid
        }
        (kotlin.math.floor(low * 2) / 2).coerceAtLeast(min.value)
    }
    val size = remember { Animatable(0f) }
    val spec = remember { MotionScheme.expressive().defaultEffectsSpec<Float>() }
    LaunchedEffect(target) {
        val value = target ?: return@LaunchedEffect
        if (size.value == 0f) size.snapTo(value) else size.animateTo(value, spec)
    }
    return (if (size.value == 0f) target ?: max.value else size.value).sp
}
