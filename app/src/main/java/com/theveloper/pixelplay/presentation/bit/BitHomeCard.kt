package com.theveloper.pixelplay.presentation.bit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.bit.BitConsentState
import com.theveloper.pixelplay.data.bit.BitSession

/** 首页 Bit 入口卡：运行中点亮跑马灯并展示当前步骤。 */
@Composable
fun BitHomeCard(
    session: BitSession,
    consent: BitConsentState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) = BitTheme {
    BitHomeCardContent(session, consent, onClick, modifier)
}

@Composable
private fun BitHomeCardContent(
    session: BitSession,
    consent: BitConsentState,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val visuals = LocalBitVisuals.current
    val state by session.state.collectAsStateWithLifecycle()
    val isBusy = state.isBusy
    val ringActive = isBusy
    val stepText = stringResource(R.string.bit_home_step_badge, state.runningStepIndex, state.runningStepCount)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .bitFocusable("home.bit")
            .clip(RoundedCornerShape(20.dp))
            .background(visuals.cardBackground)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            visuals.accent.copy(alpha = if (isBusy) 0.16f else 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.92f, size.height * 0.1f),
                        radius = size.maxDimension * 0.9f
                    )
                )
            }
            .border(
                width = 1.dp,
                color = visuals.accent.copy(alpha = if (isBusy) 0.28f else 0.14f),
                shape = RoundedCornerShape(20.dp)
            )
            .bitGlowRing(
                active = ringActive,
                cornerRadius = 20.dp,
                lineWidth = 2.2.dp,
                intensity = 0.95f
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            BitOrb(
                size = 44.dp,
                glowIntensity = if (ringActive) 1.05f else 0.55f,
                isActive = ringActive
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.bit_title),
                        color = visuals.textPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (isBusy) {
                        Text(
                            text = stepText,
                            color = visuals.accentText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(visuals.accent.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 1.5.dp)
                        )
                    }
                }
                Text(
                    text = state.statusSummary,
                    color = if (isBusy) visuals.accentText else visuals.textSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(visuals.accent.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isBusy) Icons.Rounded.GraphicEq else Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = visuals.accent,
                        modifier = Modifier
                            .size(15.dp)
                            .then(if (isBusy) Modifier else Modifier.rotate(45f))
                    )
                }
                if (!consent.isFullyAuthorized) {
                    Text(
                        text = stringResource(R.string.bit_home_pending_auth),
                        color = visuals.textDisabled,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
