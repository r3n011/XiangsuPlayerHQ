package com.theveloper.pixelplay.presentation.bit

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.bit.BitTaskState

/**
 * 底部双行悬浮输入框（Gemini 风格 Composer）：
 * 上行为透明 BasicTextField，下行为「当前歌曲上下文胶囊 + 语音聆听 + 发送」。
 */
@Composable
fun BitComposer(
    inputText: String,
    taskState: BitTaskState,
    runningStepIndex: Int,
    runningStepCount: Int,
    contextTitle: String?,
    contextArtist: String?,
    contextEnabled: Boolean,
    isListening: Boolean,
    onToggleContext: () -> Unit,
    onToggleListening: () -> Unit,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visuals = LocalBitVisuals.current
    val isBusy = taskState.isBusy
    val canSend = !isBusy && inputText.isNotBlank()
    val contextLabel = when {
        !contextTitle.isNullOrBlank() && !contextArtist.isNullOrBlank() ->
            stringResource(R.string.bit_chat_context_song, contextTitle, contextArtist)
        !contextTitle.isNullOrBlank() -> stringResource(R.string.bit_chat_context_song, contextTitle, "")
        else -> stringResource(R.string.bit_chat_context_none)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(visuals.cardBackground, RoundedCornerShape(28.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BasicTextField(
                value = inputText,
                onValueChange = onInputChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 2.dp),
                enabled = !isBusy,
                textStyle = LocalTextStyle.current.copy(
                    color = visuals.textPrimary,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                ),
                cursorBrush = SolidColor(visuals.accent),
                maxLines = 5,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = if (isBusy && runningStepCount > 0) {
                                    stringResource(R.string.bit_stage_step, runningStepIndex, runningStepCount)
                                } else {
                                    stringResource(R.string.bit_chat_placeholder)
                                },
                                color = visuals.textDisabled,
                                fontSize = 15.sp,
                            )
                        }
                        innerTextField()
                    }
                },
            )

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BitPressPill(
                    onClick = onToggleContext,
                    enabled = !isBusy,
                    containerColor = if (contextEnabled) visuals.accentDeep else visuals.cardElevated,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .widthIn(max = 218.dp),
                ) {
                    Text(
                        text = contextLabel,
                        color = if (contextEnabled) visuals.hudText else visuals.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BitPressCircleButton(
                        onClick = onToggleListening,
                        enabled = !isBusy,
                        size = 38.dp,
                        containerColor = if (isListening) visuals.accent else visuals.cardElevated,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(R.string.bit_chat_listen),
                            tint = if (isListening) visuals.onAccent else visuals.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    BitPressCircleButton(
                        onClick = { if (isBusy) onStop() else if (canSend) onSend() },
                        enabled = isBusy || canSend,
                        size = 38.dp,
                        containerColor = if (canSend || isBusy) visuals.accent else visuals.cardElevated,
                    ) {
                        Icon(
                            imageVector = if (isBusy) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                            contentDescription = stringResource(
                                if (isBusy) R.string.bit_stop else R.string.bit_send
                            ),
                            tint = if (canSend || isBusy) visuals.onAccent else visuals.textDisabled,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 零态欢迎区的快捷胶囊（横向滚动由调用方提供）。 */
@Composable
fun BitSuggestionChips(
    suggestions: List<String>,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visuals = LocalBitVisuals.current
    androidx.compose.foundation.layout.Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        suggestions.forEach { text ->
            BitPressPill(
                onClick = { onSuggestion(text) },
                containerColor = visuals.cardBackground,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
                modifier = Modifier.height(40.dp),
            ) {
                Text(
                    text = text,
                    color = visuals.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}
