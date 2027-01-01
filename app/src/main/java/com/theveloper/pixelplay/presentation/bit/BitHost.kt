package com.theveloper.pixelplay.presentation.bit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.theveloper.pixelplay.data.bit.BitActionRegistry
import com.theveloper.pixelplay.data.bit.BitBridgeHolder
import com.theveloper.pixelplay.data.bit.BitConsentStore
import com.theveloper.pixelplay.data.bit.BitEngine
import com.theveloper.pixelplay.data.bit.BitSession
import com.theveloper.pixelplay.data.bit.DefaultBitBridge
import com.theveloper.pixelplay.data.preferences.AiPreferencesRepository
import com.theveloper.pixelplay.data.preferences.PlaybackExtrasPreferences
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.research.ResearchAiClient
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import com.theveloper.pixelplay.presentation.viewmodel.CastStateHolder
import com.theveloper.pixelplay.presentation.viewmodel.PlaybackStateHolder
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Bit 在 UI 层需要的进程级单例集合。 */
data class BitHost(
    val session: BitSession,
    val engine: BitEngine,
    val consentStore: BitConsentStore,
    val registry: BitActionRegistry,
    val bridgeHolder: BitBridgeHolder,
    val defaultBridge: DefaultBitBridge,
    val aiPreferences: AiPreferencesRepository,
    val researchAiClient: ResearchAiClient,
    val playbackStateHolder: PlaybackStateHolder,
    val dualPlayerEngine: DualPlayerEngine,
    val castStateHolder: CastStateHolder,
    val musicRepository: MusicRepository,
    val playbackExtrasPreferences: PlaybackExtrasPreferences
)

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BitHostEntryPoint {
    fun bitSession(): BitSession
    fun bitEngine(): BitEngine
    fun bitConsentStore(): BitConsentStore
    fun bitActionRegistry(): BitActionRegistry
    fun bitBridgeHolder(): BitBridgeHolder
    fun defaultBitBridge(): DefaultBitBridge
    fun aiPreferencesRepository(): AiPreferencesRepository
    fun researchAiClient(): ResearchAiClient
    fun playbackStateHolder(): PlaybackStateHolder
    fun dualPlayerEngine(): DualPlayerEngine
    fun castStateHolder(): CastStateHolder
    fun musicRepository(): MusicRepository
    fun playbackExtrasPreferences(): PlaybackExtrasPreferences
}

/** 从应用容器取回 Bit 的单例；同一进程内始终复用同一实例。 */
@Composable
fun rememberBitHost(): BitHost {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        val entryPoint = EntryPointAccessors.fromApplication(
            context,
            BitHostEntryPoint::class.java
        )
        BitHost(
            session = entryPoint.bitSession(),
            engine = entryPoint.bitEngine(),
            consentStore = entryPoint.bitConsentStore(),
            registry = entryPoint.bitActionRegistry(),
            bridgeHolder = entryPoint.bitBridgeHolder(),
            defaultBridge = entryPoint.defaultBitBridge(),
            aiPreferences = entryPoint.aiPreferencesRepository(),
            researchAiClient = entryPoint.researchAiClient(),
            playbackStateHolder = entryPoint.playbackStateHolder(),
            dualPlayerEngine = entryPoint.dualPlayerEngine(),
            castStateHolder = entryPoint.castStateHolder(),
            musicRepository = entryPoint.musicRepository(),
            playbackExtrasPreferences = entryPoint.playbackExtrasPreferences()
        )
    }
}
