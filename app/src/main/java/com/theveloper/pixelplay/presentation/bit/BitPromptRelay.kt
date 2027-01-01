package com.theveloper.pixelplay.presentation.bit

import com.theveloper.pixelplay.ui.components.BitAction
import com.theveloper.pixelplay.ui.components.BitController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Carries a quick prompt from the Home Bit card into the full-screen Bit chat page. */
object BitPromptRelay {
    private val _pendingPrompt = MutableStateFlow<String?>(null)
    val pendingPrompt: StateFlow<String?> = _pendingPrompt

    fun request(prompt: String) {
        _pendingPrompt.value = prompt
    }

    fun consume(): String? {
        val prompt = _pendingPrompt.value
        _pendingPrompt.value = null
        return prompt
    }
}

/** Lets the bottom navigation notify the Home Bit mascot (e.g. tapping the Search tab). */
object BitEntryControllerBus {
    var controller: BitController? = null

    fun perform(action: BitAction) {
        controller?.perform(action)
    }
}
