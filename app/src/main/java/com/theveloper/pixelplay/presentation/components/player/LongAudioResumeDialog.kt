package com.theveloper.pixelplay.presentation.components.player

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.formatBookmarkTime

/** Prompt for long audio (podcast / audiobook / long mix): continue from the saved position. */
@Composable
fun LongAudioResumeDialog(
    suggestion: PlayerViewModel.LongAudioResumeSuggestion,
    onContinue: () -> Unit,
    onStartOver: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("继续上次播放？") },
        text = {
            Text(
                text = "《${suggestion.title}》上次停在 ${formatBookmarkTime(suggestion.positionMs)}，要从这里继续播放吗？",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onContinue,
                shape = RoundedCornerShape(16.dp)
            ) { Text("继续播放") }
        },
        dismissButton = {
            TextButton(onClick = onStartOver) { Text("从头开始") }
        },
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}
