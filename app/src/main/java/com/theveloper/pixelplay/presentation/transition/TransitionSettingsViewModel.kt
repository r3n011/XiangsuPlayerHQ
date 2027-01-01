package com.theveloper.pixelplay.presentation.transition

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.service.transition.TransitionPreferencesRepository
import com.theveloper.pixelplay.data.service.transition.TransitionToggle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 智能过渡设置页 ViewModel：只做偏好读写，不含混音逻辑。 */
@HiltViewModel
class TransitionSettingsViewModel @Inject constructor(
    private val repository: TransitionPreferencesRepository,
) : ViewModel() {
    val preferences = repository.preferences

    /**
     * 插件中心的「过渡插件」启停入口。
     *
     * 当前插件中心没有内置过渡插件记录，因此这里只暴露仓库里的预留 key
     * （`plugin.enabled.com.cutedino.xiangsuplayer.transition`），与 `mode != 0` 双向同步：
     * 设置页改模式会写这个 key，插件中心开关也能改回模式。
     */
    val pluginEnabled = repository.pluginEnabled

    fun setPluginEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setPluginEnabled(enabled) }
    }

    fun setMode(mode: Int) {
        viewModelScope.launch { repository.setMode(mode) }
    }

    fun setDurationSeconds(seconds: Float) {
        viewModelScope.launch { repository.setDurationSeconds(seconds) }
    }

    fun setToggle(toggle: TransitionToggle, enabled: Boolean) {
        viewModelScope.launch { repository.setToggle(toggle, enabled) }
    }

    fun setTransitionHaptics(enabled: Boolean) {
        viewModelScope.launch { repository.setTransitionHapticsEnabled(enabled) }
    }
}
