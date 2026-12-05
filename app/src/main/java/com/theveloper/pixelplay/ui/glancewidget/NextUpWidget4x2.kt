package com.theveloper.pixelplay.ui.glancewidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.theveloper.pixelplay.MainActivity
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.PlayerInfo
import kotlin.text.ifEmpty

/**
 * 4x2 「正在播放 + 下一首」小组件。
 *
 * 版式对齐参考图：封面 + 歌名/歌手 → NEXT UP 卡片（下一首）→ 一排控制按钮
 * （上一首 / 播放暂停 / 下一首 / 收藏）。
 *
 * ⚠️ 关于「按压两侧挤压动画」：桌面小组件（Glance / RemoteViews）运行在**桌面进程**，
 * 只支持点击跳转/回调，系统不提供自定义按压动画的能力 —— 这与应用内的 Compose 按钮
 * 不是一回事。这里保留了系统默认的点击水波纹；只要用户点下去，桌面会立刻给出反馈，
 * 但无法做「两侧挤压」这种自定义动效。
 */
class NextUpWidget4x2 : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PlayerInfoStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val playerInfo = currentState<PlayerInfo>()
            GlanceTheme {
                NextUpWidgetContent(playerInfo = playerInfo, context = context)
            }
        }
    }

    @Composable
    private fun NextUpWidgetContent(playerInfo: PlayerInfo, context: Context) {
        val title = playerInfo.songTitle.ifEmpty { "PixelPlay" }
        val artist = playerInfo.artistName.ifEmpty { context.getString(R.string.widget_next_up_4x2_desc) }
        val isPlaying = playerInfo.isPlaying
        val isFavorite = playerInfo.isFavorite
        val colors = playerInfo.getWidgetColors()

        Box(
            modifier = GlanceModifier
                .background(colors.surface)
                .cornerRadius(28.dp)
                .padding(14.dp)
                .clickable(actionStartActivity<MainActivity>())
        ) {
            Column(modifier = GlanceModifier.fillMaxSize()) {

                // ── 正在播放 ──
                Row(verticalAlignment = Alignment.Top) {
                    AlbumArtImage(
                        modifier = GlanceModifier.size(64.dp),
                        bitmapData = playerInfo.albumArtBitmapData,
                        albumArtUri = playerInfo.albumArtUri,
                        size = 64.dp,
                        context = context,
                        cornerRadius = 16.dp
                    )
                    Spacer(GlanceModifier.width(12.dp))
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = title,
                            style = TextStyle(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            ),
                            maxLines = 2
                        )
                        Spacer(GlanceModifier.height(2.dp))
                        Text(
                            text = artist,
                            style = TextStyle(fontSize = 14.sp, color = colors.artist),
                            maxLines = 1
                        )
                    }
                }

                Spacer(GlanceModifier.defaultWeight())

                // ── NEXT UP 卡片 ──
                if (playerInfo.nextSongTitle.isNotBlank()) {
                    Column(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(colors.prevNextBackground)
                            .cornerRadius(18.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = context.getString(R.string.widget_next_up_label),
                            style = TextStyle(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.artist
                            )
                        )
                        Spacer(GlanceModifier.height(4.dp))
                        Text(
                            text = playerInfo.nextSongTitle,
                            style = TextStyle(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            ),
                            maxLines = 1
                        )
                        if (playerInfo.nextSongArtist.isNotBlank()) {
                            Text(
                                text = playerInfo.nextSongArtist,
                                style = TextStyle(fontSize = 13.sp, color = colors.artist),
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(GlanceModifier.height(10.dp))
                }

                // ── 控制按钮：上一首 / 播放暂停 / 下一首 / 收藏 ──
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PreviousButton(
                        modifier = GlanceModifier.size(48.dp),
                        backgroundColor = colors.prevNextBackground,
                        iconColor = colors.prevNextIcon,
                        cornerRadius = 24.dp
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    PlayPauseButton(
                        modifier = GlanceModifier.defaultWeight().height(48.dp),
                        isPlaying = isPlaying,
                        backgroundColor = colors.playPauseBackground,
                        iconColor = colors.playPauseIcon,
                        cornerRadius = 18.dp
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    NextButton(
                        modifier = GlanceModifier.size(48.dp),
                        backgroundColor = colors.prevNextBackground,
                        iconColor = colors.prevNextIcon,
                        cornerRadius = 24.dp
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    Box(
                        modifier = GlanceModifier
                            .size(48.dp)
                            .background(colors.prevNextBackground)
                            .cornerRadius(24.dp)
                            .clickable(
                                actionRunCallback<PlayerControlActionCallback>(
                                    actionParametersOf(PlayerActions.key to PlayerActions.FAVORITE)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(
                                if (isFavorite) R.drawable.round_favorite_24
                                else R.drawable.rounded_favorite_24
                            ),
                            contentDescription = context.getString(R.string.cd_favorite),
                            modifier = GlanceModifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
