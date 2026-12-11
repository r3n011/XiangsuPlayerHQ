package com.theveloper.pixelplay.presentation.bit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.bit.BitTaskState

/** Bit 输入栏：输入 / 发送 / 停止。 */
@Composable
fun BitComposer(
    inputText: String,
    taskState: BitTaskState,
    runningStepIndex: Int,
    runningStepCount: Int,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBusy = taskState.isBusy
    val visuals = LocalBitVisuals.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isBusy) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = visuals.accent
                )
                Text(
                    text = taskState.displayName +
                        if (runningStepCount > 0) {
                            " · " + stringResource(
                                R.string.bit_stage_step,
                                runningStepIndex,
                                runningStepCount
                            )
                        } else {
                            ""
                        },
                    color = visuals.textSecondary,
                    fontSize = 11.5.sp
                )
                Box(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(visuals.error.copy(alpha = 0.12f))
                        .clickable(onClick = onStop)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        tint = visuals.error,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = stringResource(R.string.bit_stop),
                        color = visuals.error,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        text = stringResource(R.string.bit_composer_hint),
                        color = visuals.textSecondary,
                        fontSize = 14.sp
                    )
                },
                maxLines = 4,
                // 与播放器卡片一致的 22dp 圆角（配色仍用 Bit 自己的一套）
                shape = RoundedCornerShape(22.dp),
                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                    color = visuals.textPrimary,
                    fontSize = 14.sp
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = visuals.accent.copy(alpha = 0.65f),
                    unfocusedBorderColor = visuals.stroke,
                    focusedContainerColor = visuals.cardElevated,
                    unfocusedContainerColor = visuals.cardElevated,
                    cursorColor = visuals.accent,
                    focusedTextColor = visuals.textPrimary,
                    unfocusedTextColor = visuals.textPrimary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() })
            )

            val canSend = !isBusy && inputText.isNotBlank()
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        if (canSend) {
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
                    .border(
                        width = 1.dp,
                        color = visuals.stroke,
                        shape = CircleShape
                    )
                    .clickable(enabled = canSend, onClick = onSend),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = stringResource(R.string.bit_send),
                    tint = if (canSend) visuals.onAccent else visuals.textDisabled,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** 建议话题 chips：点击把话题填入输入框。 */
@Composable
fun BitSuggestionChips(
    suggestions: List<String>,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val visuals = LocalBitVisuals.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        suggestions.forEach { text ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(visuals.accent.copy(alpha = 0.09f))
                    .border(
                        width = 1.dp,
                        color = visuals.accent.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onSuggestion(text) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = text,
                    color = visuals.accentText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Box(Modifier.width(1.dp))
    }
}
