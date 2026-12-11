package com.theveloper.pixelplay.data.service.transition

/** 双轨混音连接器：下一步由 DualPlayerEngine 实现预载、起播、混音与中止。 */
interface TransitionConnector {
    suspend fun prepareNextTrack(mediaId: String, startOffsetMs: Long = 0L): Boolean

    fun isNextTrackReady(): Boolean

    suspend fun startTransition(plan: TransitionPlan, currentPositionMs: Long): Boolean

    fun abortTransition(reason: String)
}
