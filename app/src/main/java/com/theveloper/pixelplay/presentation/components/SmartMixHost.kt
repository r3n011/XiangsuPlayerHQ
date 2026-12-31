package com.theveloper.pixelplay.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.SmartMixViewModel

/** Single host for the Smart Mix composer sheet, overlaid above the active screen. */
@Composable
fun SmartMixHost(
    playerViewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    smartMixViewModel: SmartMixViewModel = hiltViewModel(),
) {
    val target by smartMixViewModel.target.collectAsStateWithLifecycle()
    val preview by smartMixViewModel.mixPreview.collectAsStateWithLifecycle()
    val isGenerating by smartMixViewModel.isGenerating.collectAsStateWithLifecycle()
    val isSaving by smartMixViewModel.mixActionInProgress.collectAsStateWithLifecycle()
    val error by smartMixViewModel.error.collectAsStateWithLifecycle()
    val suggestions by smartMixViewModel.mixSuggestions.collectAsStateWithLifecycle()

    LaunchedEffect(smartMixViewModel, playerViewModel) {
        smartMixViewModel.messages.collect { playerViewModel.sendToast(it) }
    }

    target?.let {
        MixComposerSheet(
            isDailyMix = false,
            preview = preview,
            isGenerating = isGenerating,
            isSaving = isSaving,
            error = error,
            onDismiss = smartMixViewModel::dismiss,
            onGenerate = smartMixViewModel::generate,
            onEditRequest = smartMixViewModel::editMixRequest,
            onClearError = smartMixViewModel::clearError,
            onPlay = {
                smartMixViewModel.mixPreviewForPlayback()?.let { mix ->
                    val start = mix.songs.firstOrNull() ?: return@let
                    playerViewModel.playSongs(mix.songs, start, mix.savedName ?: mix.suggestedName)
                }
            },
            onSave = smartMixViewModel::saveMixPreview,
            onUseForToday = smartMixViewModel::applyMixPreviewForToday,
            suggestions = suggestions,
        )
    }
}
