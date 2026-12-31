package com.theveloper.pixelplay.data.preferences

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Remembers where the user stopped in long audio (podcasts, audiobooks, mixes). */
@Singleton
class LongAudioResumeStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs by lazy {
        context.applicationContext.getSharedPreferences("long_audio_resume", Context.MODE_PRIVATE)
    }

    fun positionFor(songId: String): Long {
        if (songId.isBlank()) return 0L
        return prefs.getLong(key(songId), 0L)
    }

    fun save(songId: String, positionMs: Long) {
        if (songId.isBlank() || positionMs <= 0L) return
        prefs.edit().putLong(key(songId), positionMs).apply()
    }

    fun clear(songId: String) {
        if (songId.isBlank()) return
        prefs.edit().remove(key(songId)).apply()
    }

    private fun key(songId: String): String = "pos_${songId.hashCode()}_$songId"
}
