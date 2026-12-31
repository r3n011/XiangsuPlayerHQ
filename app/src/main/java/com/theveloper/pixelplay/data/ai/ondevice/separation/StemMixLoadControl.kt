package com.theveloper.pixelplay.data.ai.ondevice.separation

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * 混音流（`stimmix://`）播放时改用短缓冲的 [LoadControl]：
 *
 * 混音数据源是在「读取时」按当前音量把两路 WAV 混合成 PCM 的。ExoPlayer 默认会提前缓冲
 * 30–60 秒音频 —— 提前读进来的几十秒已经按旧音量混好了，滑杆拖动后要等缓冲播完才听得到。
 * 这里在检测到有混音流打开时，把缓冲上限压到 [STEM_MIX_BUFFER_US]（约 0.9 秒），
 * 音量调整基本即时可闻；非混音流全部委托给原来的 [DefaultLoadControl]。
 */
@UnstableApi
class StemMixLoadControl(
    private val delegate: DefaultLoadControl,
) : LoadControl {

    override fun getAllocator(playerId: PlayerId): Allocator = delegate.getAllocator(playerId)

    override fun onPrepared(playerId: PlayerId) = delegate.onPrepared(playerId)

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection>,
    ) {
        delegate.onTracksSelected(parameters, trackGroups, trackSelections)
    }

    override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)

    override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId): Long = delegate.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = delegate.retainBackBufferFromKeyframe(playerId)

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        return if (StemMixRegistry.isStemMixActive()) {
            parameters.bufferedDurationUs < STEM_MIX_BUFFER_US
        } else {
            delegate.shouldContinueLoading(parameters)
        }
    }

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        return if (StemMixRegistry.isStemMixActive()) {
            parameters.bufferedDurationUs >= STEM_MIX_START_US
        } else {
            delegate.shouldStartPlayback(parameters)
        }
    }

    companion object {
        const val STEM_MIX_BUFFER_US = 900_000L
        const val STEM_MIX_START_US = 250_000L
    }
}
