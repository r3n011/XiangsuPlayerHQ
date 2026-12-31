package com.theveloper.pixelplay.data.service.tile

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.theveloper.pixelplay.MainActivity
import com.theveloper.pixelplay.MainActivityIntentContract
import com.theveloper.pixelplay.data.preferences.AutoPlaySource
import com.theveloper.pixelplay.data.preferences.PlaybackExtrasPreferences
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Quick Settings tile that starts the source chosen in Settings > Playback > Quick Settings tile. */
@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface PlayMusicTileEntryPoint {
    fun playbackExtrasPreferences(): PlaybackExtrasPreferences
}

class PlayMusicTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        val prefs = EntryPointAccessors.fromApplication(
            applicationContext, PlayMusicTileEntryPoint::class.java
        ).playbackExtrasPreferences()
        scope.launch(Dispatchers.IO) {
            val source = prefs.qsTilePlaySource.first()
            val intent = Intent(this@PlayMusicTileService, MainActivity::class.java).apply {
                setPackage(packageName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                when (source) {
                    is AutoPlaySource.Playlist -> {
                        action = MainActivityIntentContract.ACTION_OPEN_PLAYLIST
                        putExtra(MainActivityIntentContract.EXTRA_PLAYLIST_ID, source.playlistId)
                    }
                    AutoPlaySource.ShuffleAll -> action = MainActivityIntentContract.ACTION_SHUFFLE_ALL
                    AutoPlaySource.LastQueue -> action = Intent.ACTION_MAIN
                }
            }
            launchOnMain { startActivityAndCollapseCompat(intent, REQUEST_CODE_PLAY_MUSIC) }
        }
    }

    private suspend fun launchOnMain(block: () -> Unit) {
        kotlinx.coroutines.withContext(Dispatchers.Main) { block() }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val REQUEST_CODE_PLAY_MUSIC = 1003
    }
}
