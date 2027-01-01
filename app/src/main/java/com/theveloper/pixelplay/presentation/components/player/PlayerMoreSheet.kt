package com.theveloper.pixelplay.presentation.components.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiEngine
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.ai.StemMixerSheet
import com.theveloper.pixelplay.presentation.ai.canRunSeparation
import com.theveloper.pixelplay.presentation.ai.rememberOnDeviceAi
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import com.theveloper.pixelplay.ui.theme.LocalAppFontFamily
import com.theveloper.pixelplay.ui.theme.ShapeCache

/**
 * 播放器右下角「省略号」打开的歌曲操作菜单。
 *
 * 头部是「封面 + 标题/歌手」，下面的操作按语义分成连体分组（歌曲 / 音源 / 分享与互动），
 * 每组一个强调色小节标题；「歌曲信息」入口直接落到 SongInfoBottomSheet 的信息页（initialPage = 1）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PlayerMoreSheet(
    song: Song,
    /** 网易云 / B 站来源歌曲才有评论 */
    canShowComments: Boolean,
    /** 在线歌曲才有下载 */
    canDownload: Boolean,
    onDismiss: () -> Unit,
    onShowSongInfo: () -> Unit,
    onShowComments: () -> Unit,
    /** 在线歌曲重新解析/换源；本地歌曲可传 null 隐藏该入口 */
    onRefreshSource: (() -> Unit)? = null,
    /** 手动选择音源；本地歌曲可传 null 隐藏该入口 */
    onChooseSource: (() -> Unit)? = null,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onStartListenTogether: () -> Unit,
    onViewArtist: () -> Unit,
    onViewAlbum: () -> Unit,
    /** 打开全局番茄专注钟悬浮小窗 */
    onOpenFocusClock: () -> Unit = {},
    /** 把当前播放位置存为音频书签 */
    onAddBookmark: () -> Unit = {},
    /** 打开音频书签列表 */
    onOpenBookmarks: () -> Unit = {},
    /** 当前歌曲是否已置顶到主页 */
    isPinnedToHome: Boolean = false,
    /** 置顶 / 取消置顶当前歌曲到主页 */
    onToggleHomePin: () -> Unit = {},
    /** 打开全屏实时频谱可视化 */
    onOpenVisualizer: () -> Unit = {},
    /**
     * ⚡ 取色方案：播放器里传「封面派生配色」（`LocalMaterialTheme`），
     *    让这张菜单（含里面每一行）跟随**播放器取色**而不是 App 主题色。
     *    默认回退到 App 主题，便于其它入口复用。
     */
    scheme: ColorScheme = MaterialTheme.colorScheme
) {
    // ⚡ 必须跳过「半展开」状态：默认的半展开会让 sheet 自身的展开手势与内容滚动
    //    争抢竖直拖动，上滑一次之后所有条目都点不动了。直接全展开 + 内容自己滚动
    //    （与 LyricsMoreBottomSheet 同款做法）。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSeparationSheet by remember { mutableStateOf(false) }
    var mixerJobId by remember { mutableStateOf<String?>(null) }
    val aiEntry = rememberOnDeviceAi()
    val aiFeaturesEnabled by aiEntry.onDeviceAiPreferences().aiFeaturesEnabled
        .collectAsStateWithLifecycle(
            initialValue = com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiFeatureGate.enabled
        )
    val separationJobs by aiEntry.separationJobStore().jobs.collectAsStateWithLifecycle()
    val completedSeparationJob = separationJobs.firstOrNull { it.songId == song.id && it.isCompleted }
    val runningSeparationJob = separationJobs.firstOrNull { it.songId == song.id && it.isRunning }
    // ⚡ 整张菜单（含里面每一行）统一使用**播放器取色**：
    //    只覆盖 colorScheme，typography / shapes 沿用当前主题，
    //    避免字体与圆角被 M3 默认值替换掉。
    MaterialTheme(
        colorScheme = scheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes
    ) {
        AppBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = scheme.surfaceContainerLow,
            tonalElevation = 0.dp
        ) {
        // ⚡ 禁用内容列表的 stretch overscroll：material3（1.5.0-alpha）弹窗里，列表滚到顶部后
        //    继续下拉的位移会先被系统拉伸效果吃掉（列表先"拉丝"），剩下的才交给 sheet 移动，
        //    两个动画互相争抢就是「下拉关闭时抽搐」的来源。关掉 overscroll 后下拉位移
        //    全部直达 sheet 的嵌套滚动，跟手不抖。
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // ⚡ 可上下滑动：分组后条目更多，小屏或横屏下总高度会超过弹窗上限，
                    //    最后几条会被挤出屏幕点不到。内容整体滚动（ModalBottomSheet 自身
                    //    已处理系统栏 insets，这里不再重复留白）。
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp)
            ) {
            // ── 头部：封面 + 标题/歌手 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 12.dp)
                    .height(80.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmartImage(
                    model = song.albumArtUriString,
                    contentDescription = stringResource(R.string.widget_album_art),
                    shape = ShapeCache.smooth20,
                    modifier = Modifier.size(80.dp),
                    contentScale = ContentScale.Crop
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = LocalAppFontFamily.current,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        val platformBadge = com.theveloper.pixelplay.presentation.components.subcomps.resolvePlatformBadge(song)
                        if (platformBadge != null) {
                            Spacer(Modifier.width(6.dp))
                            com.theveloper.pixelplay.presentation.components.subcomps.PlatformBadgeChip(badge = platformBadge)
                        }
                    }
                    Text(
                        text = song.displayArtist,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = LocalAppFontFamily.current,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // ── 歌曲 ──
            MoreActionGroup(
                title = stringResource(R.string.player_more_section_song),
                accent = scheme.primary,
                actions = listOf(
                    MoreAction(
                        label = stringResource(R.string.player_cd_song_info),
                        onClick = onShowSongInfo
                    ),
                    MoreAction(
                        iconVector = Icons.Rounded.Person,
                        label = stringResource(R.string.player_more_view_artist),
                        onClick = onViewArtist
                    ),
                    MoreAction(
                        iconVector = Icons.Rounded.Album,
                        label = stringResource(R.string.player_more_view_album),
                        onClick = onViewAlbum
                    )
                )
            )

            // ── 音源：仅在线歌曲 ──
            if (onRefreshSource != null || onChooseSource != null || canDownload) {
                val sourceActions = mutableListOf<MoreAction>()
                onRefreshSource?.let { onRefresh ->
                    sourceActions += MoreAction(
                        iconVector = Icons.Rounded.Refresh,
                        label = stringResource(R.string.player_more_refresh_source),
                        onClick = onRefresh
                    )
                }
                onChooseSource?.let { onChoose ->
                    sourceActions += MoreAction(
                        iconVector = Icons.Rounded.SwapHoriz,
                        label = stringResource(R.string.player_more_choose_source),
                        onClick = onChoose
                    )
                }
                if (canDownload) {
                    sourceActions += MoreAction(
                        iconPainter = painterResource(R.drawable.rounded_download_24),
                        label = stringResource(R.string.player_more_download),
                        onClick = onDownload
                    )
                }
                MoreActionGroup(
                    title = stringResource(R.string.player_more_section_source),
                    accent = scheme.secondary,
                    actions = sourceActions
                )
            }

            // ── 工具：番茄专注钟悬浮小窗 ──
            MoreActionGroup(
                title = "工具",
                accent = scheme.tertiary,
                actions = listOf(
                    MoreAction(
                        iconVector = Icons.Rounded.Timer,
                        label = "专注钟",
                        onClick = onOpenFocusClock
                    ),
                    MoreAction(
                        iconVector = Icons.Rounded.BookmarkAdd,
                        label = "添加书签",
                        onClick = onAddBookmark
                    ),
                    MoreAction(
                        iconVector = Icons.Rounded.Bookmarks,
                        label = "音频书签",
                        onClick = onOpenBookmarks
                    ),
                    MoreAction(
                        iconVector = Icons.Rounded.PushPin,
                        label = if (isPinnedToHome) "取消置顶" else "置顶到主页",
                        onClick = onToggleHomePin
                    ),
                    MoreAction(
                        iconVector = Icons.Rounded.GraphicEq,
                        label = "频谱可视化",
                        onClick = onOpenVisualizer
                    )
                )
            )

            // ── 分享与互动 ──
            val socialActions = mutableListOf<MoreAction>()
            socialActions += MoreAction(
                iconVector = Icons.Rounded.Share,
                label = stringResource(R.string.action_share),
                onClick = onShare
            )
            // ⚡ 菜单项直接叫「一起听」（点进去就用当前播放队列开房，不用选歌）
            socialActions += MoreAction(
                iconVector = Icons.Rounded.Podcasts,
                label = stringResource(R.string.listen_together_title),
                onClick = onStartListenTogether
            )
            if (canShowComments) {
                socialActions += MoreAction(
                    iconPainter = painterResource(R.drawable.rounded_mode_comment_24),
                    label = stringResource(R.string.player_more_comments),
                    onClick = onShowComments
                )
            }
            MoreActionGroup(
                title = stringResource(R.string.player_more_section_social),
                accent = scheme.tertiary,
                actions = socialActions
            )

            // ── AI 工具：本地歌曲直接分离；在线歌曲运行时会先解析直链下载到临时缓存再分离 ──
            if (aiFeaturesEnabled && song.canRunSeparation() && OnDeviceAiEngine.isSupported()) {
                val aiActions = mutableListOf(
                    MoreAction(
                        iconVector = Icons.Rounded.GraphicEq,
                        label = stringResource(R.string.ai_sep_entry_title),
                        onClick = { showSeparationSheet = true }
                    )
                )
                // 这首歌已经分离过：提供混音入口，单独调整人声 / 伴奏音量
                completedSeparationJob?.let { job ->
                    aiActions += MoreAction(
                        iconVector = Icons.Rounded.Tune,
                        label = stringResource(R.string.ai_sep_mixer_title),
                        onClick = { mixerJobId = job.id }
                    )
                }
                MoreActionGroup(
                    title = stringResource(R.string.player_more_section_ai),
                    accent = scheme.primary,
                    actions = aiActions
                )
                // 分离进行中：进度直接显示在按钮下面，不用去别的页面看
                runningSeparationJob?.let { job ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 4.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(scheme.surfaceContainer)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(
                                    R.string.ai_sep_status_running,
                                    (job.progress * 100).toInt().coerceIn(0, 100)
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = scheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { aiEntry.separationRunner().cancel(job.id) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(stringResource(R.string.ai_sep_action_cancel))
                            }
                        }
                        LinearProgressIndicator(
                            progress = { job.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = scheme.primary,
                            trackColor = scheme.surfaceContainerHighest,
                            strokeCap = StrokeCap.Round
                        )
                        Text(
                            text = stringResource(R.string.ai_sep_progress_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        }
        }
        // 人声分离确认弹层：叠在菜单之上，是唯一的启动入口
        if (showSeparationSheet) {
            com.theveloper.pixelplay.presentation.ai.SeparationRequestSheet(
                song = song,
                onDismiss = { showSeparationSheet = false }
            )
        }
        // 混音面板：已完成的分离任务可分别调节人声 / 伴奏音量
        val mixJob = mixerJobId?.let { id -> separationJobs.firstOrNull { it.id == id && it.isCompleted } }
        if (mixJob != null) {
            StemMixerSheet(
                jobId = mixJob.id,
                title = mixJob.title,
                artist = mixJob.artist,
                coverUri = mixJob.albumArtUri,
                onDismiss = { mixerJobId = null }
            )
        }
    }
}

/** 菜单里的一行 */
private class MoreAction(
    val label: String,
    val iconVector: ImageVector? = null,
    val iconPainter: Painter? = null,
    val onClick: () -> Unit
)

/**
 * 一个语义分组：可选的小节标题 + 连体圆角的操作行。
 * 行底色 surfaceContainer（面板底是 surfaceContainerLow，行高一级），
 * 图标块用 [accent] 的 14% 着色，标题用 [accent] 对应的强调色。
 */
@Composable
private fun MoreActionGroup(
    title: String?,
    actions: List<MoreAction>,
    accent: Color
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontFamily = LocalAppFontFamily.current,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 8.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            actions.forEachIndexed { index, action ->
                MoreActionRow(
                    iconPainter = action.iconPainter,
                    iconVector = action.iconVector,
                    label = action.label,
                    accent = accent,
                    shape = groupRowShape(index = index, count = actions.size),
                    onClick = action.onClick
                )
            }
        }
    }
}

/**
 * 连体分组的圆角：首尾行的外侧 26dp、内侧 12dp，与播放页其它面板
 * （如歌手选择面板）的分组卡片同一套设计。
 */
private fun groupRowShape(index: Int, count: Int): RoundedCornerShape {
    val outerCorner = 26.dp
    val innerCorner = 12.dp
    return when {
        count <= 1 -> RoundedCornerShape(outerCorner)
        index == 0 -> RoundedCornerShape(
            topStart = outerCorner,
            topEnd = outerCorner,
            bottomStart = innerCorner,
            bottomEnd = innerCorner
        )
        index == count - 1 -> RoundedCornerShape(
            topStart = innerCorner,
            topEnd = innerCorner,
            bottomStart = outerCorner,
            bottomEnd = outerCorner
        )
        else -> RoundedCornerShape(innerCorner)
    }
}

/**
 * 分组里的一行：圆角方块图标块 + 文案，行高不小于 60dp。
 */
@Composable
private fun MoreActionRow(
    iconPainter: Painter? = null,
    iconVector: ImageVector? = null,
    label: String,
    accent: Color,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            when {
                iconVector != null -> Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )

                iconPainter != null -> Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )

                else -> Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontFamily = LocalAppFontFamily.current,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
