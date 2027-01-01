package com.theveloper.pixelplay.data.equalizer

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live editing of the simple sound effects (virtualizer / loudness) for the advanced audio screen.
 * The Android effects manager applies them immediately and [AdvancedEffectsController] persists
 * them together with their previous counterparts in the equalizer preferences.
 */
@Singleton
class GraphicEqController @Inject constructor(
    private val controller: AdvancedEffectsController,
) {
    fun setVirtualizer(strength: Int) = controller.previewVirtualizer(strength)

    fun storeVirtualizer() = controller.persistVirtualizer()

    fun setLoudness(gainMb: Int) = controller.previewLoudness(gainMb)

    fun storeLoudness() = controller.persistLoudness()
}
