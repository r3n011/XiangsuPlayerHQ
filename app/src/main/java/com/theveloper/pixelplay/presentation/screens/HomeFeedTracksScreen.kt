package com.theveloper.pixelplay.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.netease.HomeFeedTrack
import com.theveloper.pixelplay.data.netease.toHomeFeedTrack
import com.theveloper.pixelplay.presentation.components.MiniPlayerHeight
import com.theveloper.pixelplay.presentation.components.RankRow
import com.theveloper.pixelplay.presentation.components.startOfTodayMillis
import com.theveloper.pixelplay.presentation.navigation.Screen
import com.theveloper.pixelplay.presentation.viewmodel.DailyRecommendUiState
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel

/**
 * 首页在线推荐卡片的完整列表页。
 *
 * 与「最近播放 / 收藏歌手」等原生卡片保持一致：点击卡片的「查看全部」进入完整界面，
 * 不再弹出底部 Sheet。[section] 对应首页卡片的 id。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeFeedTracksScreen(
    section: String,
    playerViewModel: PlayerViewModel,
    navController: NavController,
) {
    val dailyRecommendState by playerViewModel.dailyRecommendState.collectAsStateWithLifecycle()
    val homeFeedSections by playerViewModel.homeFeedSections.collectAsStateWithLifecycle()

    val isDaily = section == Screen.HomeFeedSection.DAILY_RECOMMEND
    val titleRes = when (section) {
        Screen.HomeFeedSection.DAILY_RECOMMEND -> R.string.home_card_daily_recommend
        Screen.HomeFeedSection.FOR_YOU -> R.string.home_card_for_you
        Screen.HomeFeedSection.TODAY_TRENDING -> R.string.home_card_today_trending
        else -> R.string.home_card_today_hot
    }
    val title = stringResource(titleRes)

    val tracks: List<HomeFeedTrack> = remember(section, dailyRecommendState, homeFeedSections) {
        when (section) {
            Screen.HomeFeedSection.DAILY_RECOMMEND -> (dailyRecommendState as? DailyRecommendUiState.Ready)
                ?.songs
                ?.map { it.toHomeFeedTrack(addedAtMs = startOfTodayMillis()) }
                .orEmpty()

            Screen.HomeFeedSection.FOR_YOU -> homeFeedSections?.forYou.orEmpty()
            Screen.HomeFeedSection.TODAY_TRENDING -> homeFeedSections?.todayTrending.orEmpty()
            else -> homeFeedSections?.todayHot.orEmpty()
        }
    }

    val playAt: (Int) -> Unit = { index ->
        if (index in tracks.indices) {
            if (isDaily) {
                playerViewModel.playDailyRecommend(startIndex = index)
            } else {
                playerViewModel.playHomeFeedTracks(
                    tracks = tracks,
                    startIndex = index,
                    queueName = title,
                )
            }
        }
    }

    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.playlist_search_result_count, tracks.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledIconButton(
                onClick = { playAt(0) },
                enabled = tracks.isNotEmpty(),
                modifier = Modifier
                    .size(44.dp),
                shape = androidx.compose.foundation.shape.CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.action_play_all)
                )
            }
        }

        if (tracks.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.home_card_see_all),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = MiniPlayerHeight + bottomInset + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(
                    items = tracks,
                    key = { index, track -> "${track.id}_$index" }
                ) { index, track ->
                    RankRow(
                        rank = index + 1,
                        track = track,
                        onClick = { playAt(index) }
                    )
                }
            }
        }
    }
}
