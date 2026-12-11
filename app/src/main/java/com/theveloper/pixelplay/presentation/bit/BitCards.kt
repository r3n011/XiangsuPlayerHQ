package com.theveloper.pixelplay.presentation.bit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.bit.BitCard
import com.theveloper.pixelplay.data.bit.BitCardAction
import com.theveloper.pixelplay.data.bit.BitCardKind
import com.theveloper.pixelplay.data.bit.BitPlanStep
import com.theveloper.pixelplay.data.bit.BitSongRef
import com.theveloper.pixelplay.data.bit.BitStepState
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.SmartImageListTargetSize

/** 七类卡片的路由入口。 */
@Composable
fun BitCardView(
    card: BitCard,
    onAction: (BitCardAction) -> Unit,
    onPlaySong: (BitSongRef) -> Unit,
    modifier: Modifier = Modifier
) {
    when (card.kind) {
        BitCardKind.TEXT -> BitTextCard(card, modifier)
        BitCardKind.SUMMARY -> BitSummaryCard(card, modifier)
        BitCardKind.PLAN -> BitPlanCard(card, modifier)
        BitCardKind.TOOL -> BitToolCard(card, modifier)
        BitCardKind.SONGS -> BitSongsCard(card, onPlaySong, modifier)
        BitCardKind.CONFIRM -> BitConfirmCard(card, onAction, modifier)
        BitCardKind.ERROR -> BitErrorCard(card, modifier)
    }
}

@Composable
private fun BitCardContainer(
    modifier: Modifier = Modifier,
    tint: Color? = null,
    glow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val visuals = LocalBitVisuals.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(visuals.cardBackground)
    ) {
        if (glow) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    visuals.accent.copy(alpha = 0.12f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.85f, size.height * 0.9f),
                                radius = size.maxDimension
                            )
                        )
                    }
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            content = content
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(1.dp, tint ?: visuals.stroke, RoundedCornerShape(18.dp))
        )
    }
}

@Composable
private fun BitTextCard(card: BitCard, modifier: Modifier) {
    val visuals = LocalBitVisuals.current
    BitCardContainer(
        modifier = modifier,
        tint = if (card.isStreaming) visuals.accent.copy(alpha = 0.4f) else visuals.stroke,
        glow = card.isStreaming
    ) {
        if (!card.title.isNullOrBlank()) {
            Text(
                text = card.title,
                color = visuals.accentText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.size(8.dp))
        }
        BitStreamingText(text = card.text.orEmpty(), isStreaming = card.isStreaming)
    }
}

/** 流式文本：尾部字符高亮并带青绿光晕，结束后光晕淡出。 */
@Composable
fun BitStreamingText(
    text: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier
) {
    val visuals = LocalBitVisuals.current
    val annotated = remember(text, isStreaming, visuals) {
        buildAnnotatedString {
            if (isStreaming && text.isNotEmpty()) {
                val tail = minOf(4, text.length)
                append(text.dropLast(tail))
                withStyle(SpanStyle(color = visuals.accentText)) {
                    append(text.takeLast(tail))
                }
                withStyle(SpanStyle(color = visuals.accentText)) {
                    append("▍")
                }
            } else {
                append(text)
            }
        }
    }
    Text(
        text = annotated,
        modifier = modifier.fillMaxWidth(),
        color = visuals.textPrimary,
        style = MaterialTheme.typography.bodyMedium.copy(
            shadow = if (isStreaming) {
                Shadow(color = visuals.accent.copy(alpha = 0.42f), blurRadius = 6f)
            } else {
                null
            }
        ),
        lineHeight = 21.sp
    )
}

@Composable
private fun BitSummaryCard(card: BitCard, modifier: Modifier) {
    val visuals = LocalBitVisuals.current
    BitCardContainer(
        modifier = modifier,
        tint = visuals.accent.copy(alpha = 0.22f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.List,
                contentDescription = null,
                tint = visuals.accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = card.title ?: stringResource(R.string.bit_card_summary_default),
                color = visuals.accentText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = card.text.orEmpty(),
            color = visuals.textPrimary,
            fontSize = 14.sp,
            lineHeight = 20.sp
        )
    }
}

@Composable
private fun BitPlanCard(card: BitCard, modifier: Modifier) {
    val visuals = LocalBitVisuals.current
    BitCardContainer(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.List,
                contentDescription = null,
                tint = visuals.accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = card.title ?: stringResource(R.string.bit_card_plan_default),
                color = visuals.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            val done = card.steps.count { it.state == BitStepState.DONE }
            Text(
                text = "$done/${card.steps.size}",
                color = visuals.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(visuals.accent.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Spacer(Modifier.size(10.dp))
        card.steps.forEachIndexed { index, step ->
            BitPlanStepRow(index = index, step = step)
            if (index != card.steps.lastIndex) Spacer(Modifier.size(10.dp))
        }
    }
}

@Composable
private fun BitPlanStepRow(index: Int, step: BitPlanStep) {
    val visuals = LocalBitVisuals.current
    val tint = when (step.state) {
        BitStepState.PENDING -> visuals.textDisabled
        BitStepState.RUNNING -> visuals.accent
        BitStepState.DONE -> visuals.success
        BitStepState.FAILED -> visuals.error
        BitStepState.INTERRUPTED -> visuals.warning
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            when (step.state) {
                BitStepState.PENDING -> Text(
                    text = "${index + 1}",
                    color = tint,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                BitStepState.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.5.dp,
                    color = tint
                )
                else -> Icon(
                    imageVector = stepIcon(step.state),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = step.title,
                color = if (step.state == BitStepState.PENDING) {
                    visuals.textDisabled
                } else {
                    visuals.textPrimary
                },
                fontSize = 13.5.sp
            )
            if (step.argsSummary.isNotBlank() && step.argsSummary != "无参数") {
                Text(
                    text = step.argsSummary,
                    color = visuals.textSecondary,
                    fontSize = 10.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!step.error.isNullOrBlank()) {
                Text(
                    text = step.error.orEmpty(),
                    color = visuals.error,
                    fontSize = 10.5.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun stepIcon(state: BitStepState): ImageVector = when (state) {
    BitStepState.DONE -> Icons.Rounded.Check
    BitStepState.FAILED -> Icons.Rounded.Close
    BitStepState.INTERRUPTED -> Icons.Rounded.Stop
    BitStepState.RUNNING -> Icons.Rounded.PlayArrow
    BitStepState.PENDING -> Icons.Rounded.Schedule
}

@Composable
private fun BitToolCard(card: BitCard, modifier: Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val visuals = LocalBitVisuals.current
    val tint = when (card.toolState) {
        BitStepState.FAILED -> visuals.error
        BitStepState.DONE -> visuals.success
        BitStepState.INTERRUPTED -> visuals.warning
        else -> visuals.accent
    }
    BitCardContainer(modifier = modifier, tint = tint.copy(alpha = 0.28f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Build,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = card.toolTitle ?: card.title ?: stringResource(R.string.bit_card_details),
                color = visuals.textPrimary,
                fontSize = 13.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = card.toolState.displayName,
                color = tint,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(tint.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        if (!card.toolId.isNullOrBlank()) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = card.toolId.orEmpty(),
                color = visuals.textSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        if (expanded) {
            if (!card.toolArgs.isNullOrBlank()) {
                Spacer(Modifier.size(8.dp))
                BitToolDetail(title = stringResource(R.string.bit_card_args), content = card.toolArgs.orEmpty())
            }
            if (!card.toolResult.isNullOrBlank()) {
                Spacer(Modifier.size(8.dp))
                BitToolDetail(title = stringResource(R.string.bit_card_result), content = card.toolResult.orEmpty())
            }
        } else if (!card.toolResult.isNullOrBlank()) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = card.toolResult.orEmpty(),
                color = visuals.textSecondary,
                fontSize = 11.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.size(8.dp))
        Row(
            modifier = Modifier.clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (expanded) {
                    stringResource(R.string.bit_card_collapse)
                } else {
                    stringResource(R.string.bit_card_details)
                },
                color = visuals.accentText,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Icon(
                imageVector = if (expanded) {
                    Icons.Rounded.KeyboardArrowUp
                } else {
                    Icons.Rounded.KeyboardArrowDown
                },
                contentDescription = null,
                tint = visuals.accentText,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun BitToolDetail(title: String, content: String) {
    val visuals = LocalBitVisuals.current
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            color = visuals.textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = content,
            color = visuals.textPrimary,
            fontSize = 11.5.sp
        )
    }
}

@Composable
private fun BitSongsCard(
    card: BitCard,
    onPlaySong: (BitSongRef) -> Unit,
    modifier: Modifier
) {
    val visuals = LocalBitVisuals.current
    BitCardContainer(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = visuals.accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = card.title ?: stringResource(R.string.bit_card_result),
                color = visuals.accentText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.bit_card_songs_count, card.songs.size),
                color = visuals.textSecondary,
                fontSize = 10.sp
            )
        }
        Spacer(Modifier.size(8.dp))
        card.songs.forEachIndexed { index, ref ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onPlaySong(ref) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${index + 1}",
                    color = visuals.textDisabled,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.width(16.dp)
                )
                SmartImage(
                    model = ref.albumArtUri,
                    contentDescription = null,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    targetSize = SmartImageListTargetSize
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = ref.title,
                        color = visuals.textPrimary,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = ref.artist.ifBlank { "—" },
                        color = visuals.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = visuals.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun BitConfirmCard(
    card: BitCard,
    onAction: (BitCardAction) -> Unit,
    modifier: Modifier
) {
    val visuals = LocalBitVisuals.current
    BitCardContainer(
        modifier = modifier,
        tint = visuals.accent.copy(alpha = 0.3f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = visuals.accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = stringResource(R.string.bit_card_confirm_title),
                color = visuals.accentText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.size(10.dp))
        Text(
            text = card.text.orEmpty(),
            color = visuals.textPrimary,
            fontSize = 14.sp,
            lineHeight = 20.sp
        )
        if (card.actions.isNotEmpty()) {
            Spacer(Modifier.size(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                card.actions.forEachIndexed { index, action ->
                    val primary = index == 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (primary) {
                                    Brush.linearGradient(visuals.accentGradient)
                                } else {
                                    Brush.linearGradient(
                                        listOf(
                                            visuals.accent.copy(alpha = 0.10f),
                                            visuals.accent.copy(alpha = 0.10f)
                                        )
                                    )
                                }
                            )
                            .clickable { onAction(action) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = action.title,
                            color = if (primary) visuals.onAccent else visuals.accentText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BitErrorCard(card: BitCard, modifier: Modifier) {
    val visuals = LocalBitVisuals.current
    BitCardContainer(
        modifier = modifier,
        tint = visuals.error.copy(alpha = 0.35f)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = visuals.error,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = card.text ?: stringResource(R.string.bit_card_error_default),
                color = visuals.textPrimary,
                fontSize = 13.5.sp,
                lineHeight = 19.sp
            )
        }
    }
}
