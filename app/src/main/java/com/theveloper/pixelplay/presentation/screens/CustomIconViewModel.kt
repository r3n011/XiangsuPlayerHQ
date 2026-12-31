package com.theveloper.pixelplay.presentation.screens

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.customicon.CustomIconComposer
import com.theveloper.pixelplay.data.customicon.CustomIconShortcutManager
import com.theveloper.pixelplay.data.preferences.CustomIconPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@OptIn(FlowPreview::class)
@HiltViewModel
class CustomIconViewModel @Inject constructor(
    private val preferences: CustomIconPreferences,
    private val composer: CustomIconComposer,
    private val shortcutManager: CustomIconShortcutManager,
) : ViewModel() {

    val settings: StateFlow<CustomIconPreferences.Settings> = preferences.settings

    private val _preview = MutableStateFlow<ImageBitmap?>(null)
    val preview: StateFlow<ImageBitmap?> = _preview.asStateFlow()

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages: SharedFlow<Int> = _messages.asSharedFlow()

    val shortcutSupported: Boolean = shortcutManager.isSupported()

    init {
        viewModelScope.launch {
            preferences.settings
                .debounce(80)
                .collectLatest { settings -> renderPreview(settings) }
        }
    }

    private suspend fun renderPreview(settings: CustomIconPreferences.Settings) {
        val bitmap = withContext(Dispatchers.Default) {
            runCatching {
                composer.compose(
                    settings,
                    preferences.backgroundFile(settings.backgroundPath),
                    preferences.foregroundFile(settings.foregroundPath)
                )
            }.getOrNull()
        }
        _preview.value = bitmap?.asImageBitmap()
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setEnabled(enabled) }
    }

    fun setLogoEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setLogoEnabled(enabled) }
    }

    fun setGradientEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setGradientEnabled(enabled) }
    }

    fun setSolidColor(color: Int) {
        viewModelScope.launch { preferences.setSolidColor(color) }
    }

    fun setGradientStart(color: Int) {
        viewModelScope.launch {
            val current = preferences.settings.value
            preferences.setGradient(color, current.gradientEnd)
        }
    }

    fun setGradientEnd(color: Int) {
        viewModelScope.launch {
            val current = preferences.settings.value
            preferences.setGradient(current.gradientStart, color)
        }
    }

    fun importBackground(uri: Uri) {
        viewModelScope.launch {
            val ok = preferences.importBackground(uri)
            _messages.emit(if (ok) R.string.custom_icon_background_imported else R.string.custom_icon_background_failed)
        }
    }

    fun removeBackground() {
        viewModelScope.launch { preferences.clearBackground() }
    }

    fun importForeground(uri: Uri) {
        viewModelScope.launch {
            val ok = preferences.importForeground(uri)
            _messages.emit(if (ok) R.string.custom_icon_foreground_imported else R.string.custom_icon_background_failed)
        }
    }

    fun removeForeground() {
        viewModelScope.launch { preferences.clearForeground() }
    }

    fun setLogoScale(scale: Float) {
        viewModelScope.launch { preferences.setLogoScale(scale) }
    }

    fun setIconShape(shape: String) {
        viewModelScope.launch { preferences.setIconShape(shape) }
    }

    fun createShortcut() {
        viewModelScope.launch {
            val settings = preferences.settings.value
            val bitmap = withContext(Dispatchers.Default) {
                runCatching {
                    composer.compose(
                        settings,
                        preferences.backgroundFile(settings.backgroundPath),
                        preferences.foregroundFile(settings.foregroundPath)
                    )
                }.getOrNull()
            }
            if (bitmap == null) {
                _messages.emit(R.string.custom_icon_shortcut_failed)
                return@launch
            }
            if (!shortcutManager.isSupported()) {
                _messages.emit(R.string.custom_icon_shortcut_unsupported)
                return@launch
            }
            val pinned = shortcutManager.requestPin(bitmap)
            _messages.emit(
                if (pinned) R.string.custom_icon_shortcut_pinned else R.string.custom_icon_shortcut_failed
            )
        }
    }
}
