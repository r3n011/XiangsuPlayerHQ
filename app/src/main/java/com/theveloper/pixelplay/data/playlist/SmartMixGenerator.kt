package com.theveloper.pixelplay.data.playlist

import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.playlist.nlp.LibraryIndex
import com.theveloper.pixelplay.data.playlist.nlp.PlaylistIntentEngine
import com.theveloper.pixelplay.data.repository.MusicRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline Smart Mix generator ported from upstream PixelPlayer.
 *
 * Uses the bundled artist-genre and concept tables plus the pure [PlaylistIntentEngine]
 * scorer (TF-IDF + synonyms + mood/energy ranking). Nothing leaves the device.
 */
@Singleton
class SmartMixGenerator @Inject constructor(
    private val musicRepository: MusicRepository,
    private val artistGenreLoader: ArtistGenreLoader,
    private val conceptTableLoader: ConceptTableLoader,
) {
    private val indexMutex = Mutex()

    @Volatile
    private var cachedIndex: LibraryIndex? = null

    @Volatile
    private var cachedSignature: Long = 0L

    suspend fun generate(query: String, count: Int = 25): List<Song> = withContext(Dispatchers.Default) {
        val request = query.trim()
        if (request.isEmpty()) return@withContext emptyList()

        val songs = musicRepository.getAllSongsOnce()
        if (songs.isEmpty()) return@withContext emptyList()

        val signature = LibraryIndex.signatureOf(songs)
        val index = cachedIndex?.takeIf { cachedSignature == signature } ?: indexMutex.withLock {
            cachedIndex?.takeIf { cachedSignature == signature } ?: LibraryIndex.build(
                songs = songs,
                artistGenres = artistGenreLoader.load(LibraryIndex.artistKeysOf(songs)),
            ).also {
                cachedIndex = it
                cachedSignature = signature
            }
        }

        val concepts = conceptTableLoader.load()
        val maxTracks = count.coerceIn(5, 100)
        val ids = PlaylistIntentEngine.generate(
            query = request,
            minLength = maxTracks,
            maxLength = maxTracks,
            index = index,
            engagements = emptyMap(),
            concepts = concepts,
        )
        val songsById = songs.associateBy { it.id }
        ids.mapNotNull { songsById[it] }
    }
}
