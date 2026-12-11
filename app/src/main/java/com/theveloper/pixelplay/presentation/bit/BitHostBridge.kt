package com.theveloper.pixelplay.presentation.bit

import androidx.media3.common.Player
import com.theveloper.pixelplay.data.bit.BitBridge
import com.theveloper.pixelplay.data.bit.BitCastState
import com.theveloper.pixelplay.data.bit.BitPlaybackState
import com.theveloper.pixelplay.data.bit.BitSongRef
import com.theveloper.pixelplay.data.bit.BitUiIntent
import com.theveloper.pixelplay.data.bit.BitUiIntentBus
import com.theveloper.pixelplay.data.bit.DefaultBitBridge
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import com.theveloper.pixelplay.presentation.viewmodel.CastStateHolder
import com.theveloper.pixelplay.presentation.viewmodel.PlaybackStateHolder
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 真实 BitBridge：把播放 / 队列 / 收藏等操作落到现有 PlayerViewModel 与播放器上。
 *
 * 读操作复用 [DefaultBitBridge]；导航类方法仍走 [com.theveloper.pixelplay.data.bit.BitUiIntentBus]，
 * 由导航层统一消费。所有写操作切回主线程，避免 MediaController 跨线程调用。
 */
class BitHostBridge(
    private val playerViewModel: PlayerViewModel,
    private val defaultBridge: DefaultBitBridge,
    private val playbackStateHolder: PlaybackStateHolder,
    private val dualPlayerEngine: DualPlayerEngine,
    private val castStateHolder: CastStateHolder,
    private val tabProvider: () -> String = { "" },
    private val depthProvider: () -> Int = { 0 }
) : BitBridge {

    override fun currentState(): BitPlaybackState = defaultBridge.currentState()

    override fun currentQueue(): List<BitSongRef> = defaultBridge.currentQueue()

    override fun currentTab(): String = tabProvider()

    override fun currentRouteDepth(): Int = depthProvider()

    override suspend fun playSongs(
        songs: List<Song>,
        start: Song,
        queueName: String
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        if (songs.isEmpty()) return@withContext false
        playerViewModel.playSongs(songsToPlay = songs, startSong = start, queueName = queueName)
        true
    }

    override suspend fun shuffleAll(): Boolean = withContext(Dispatchers.Main.immediate) {
        playerViewModel.shuffleAllSongs()
        true
    }

    override suspend fun shuffleFavorites(): Boolean = withContext(Dispatchers.Main.immediate) {
        playerViewModel.shuffleFavoriteSongs()
        true
    }

    override suspend fun addToQueue(song: Song): Boolean = withContext(Dispatchers.Main.immediate) {
        playerViewModel.addSongToQueue(song)
        true
    }

    override suspend fun playNext(song: Song): Boolean = withContext(Dispatchers.Main.immediate) {
        playerViewModel.addSongNextToQueue(song)
        true
    }

    override suspend fun removeFromQueue(index: Int): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val player = runCatching { dualPlayerEngine.masterPlayer }.getOrNull()
                ?: return@withContext false
            val mediaId = runCatching { player.getMediaItemAt(index).mediaId }.getOrNull()
                ?: return@withContext false
            playerViewModel.removeSongFromQueue(mediaId)
            true
        }

    override suspend fun jumpToQueueIndex(index: Int): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val player = runCatching { dualPlayerEngine.masterPlayer }.getOrNull()
                ?: return@withContext false
            if (index < 0 || index >= player.mediaItemCount) return@withContext false
            player.seekToDefaultPosition(index)
            player.prepare()
            player.play()
            true
        }

    override suspend fun reorderQueue(fromIndex: Int, toIndex: Int): Boolean =
        withContext(Dispatchers.Main.immediate) {
            playerViewModel.reorderQueueItem(fromIndex, toIndex)
            true
        }

    override suspend fun clearQueue(): Boolean = withContext(Dispatchers.Main.immediate) {
        val player = runCatching { dualPlayerEngine.masterPlayer }.getOrNull()
            ?: return@withContext false
        player.clearMediaItems()
        true
    }

    override suspend fun setPlayMode(mode: String): Boolean =
        withContext(Dispatchers.Main.immediate) {
            when (mode) {
                "shuffle" -> {
                    if (!playbackStateHolder.stablePlayerState.value.isShuffleEnabled) {
                        playerViewModel.toggleShuffle()
                    }
                    true
                }
                "sequential" -> {
                    if (playbackStateHolder.stablePlayerState.value.isShuffleEnabled) {
                        playerViewModel.toggleShuffle()
                    }
                    playbackStateHolder.setRepeatMode(Player.REPEAT_MODE_OFF)
                    true
                }
                else -> defaultBridge.setPlayMode(mode)
            }
        }

    override suspend fun toggleFavoriteCurrentSong(): Boolean =
        withContext(Dispatchers.Main.immediate) {
            playerViewModel.toggleFavorite()
            true
        }

    override suspend fun setQueue(
        songs: List<Song>,
        startIndex: Int,
        queueName: String
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        if (songs.isEmpty()) return@withContext false
        val start = songs.getOrNull(startIndex) ?: songs.first()
        playerViewModel.playSongs(songsToPlay = songs, startSong = start, queueName = queueName)
        true
    }

    override fun castState(): BitCastState = BitCastState(
        active = castStateHolder.isRemotePlaybackActive.value,
        connecting = castStateHolder.isCastConnecting.value,
        deviceName = castStateHolder.selectedRoute.value
            ?.takeUnless { it.isDefault }
            ?.name,
        availableDevices = castStateHolder.castRoutes.value.size
    )

    override suspend fun castCurrent(): Boolean {
        if (castStateHolder.isRemotePlaybackActive.value) return true
        // 未连接时统一打开投送面板，由面板触发设备发现与选择。
        return BitUiIntentBus.dispatch(BitUiIntent.OpenCastPanel)
    }

    override suspend fun stopCast(): Boolean = withContext(Dispatchers.Main.immediate) {
        if (!castStateHolder.isRemotePlaybackActive.value &&
            !castStateHolder.isCastConnecting.value
        ) {
            return@withContext false
        }
        playerViewModel.disconnect()
        true
    }
}
