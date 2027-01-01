package com.theveloper.pixelplay.data.repository

// import kotlinx.coroutines.withContext // May not be needed for Flow transformations

// import kotlinx.coroutines.sync.withLock // May not be needed if directoryScanMutex logic changes

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log

import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.repository.ArtistImageRepository
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import androidx.core.net.toUri
import com.theveloper.pixelplay.data.database.FavoritesDao
import com.theveloper.pixelplay.data.database.LibraryIdSpace
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.data.database.SearchHistoryDao
import com.theveloper.pixelplay.data.database.SearchHistoryEntity
import com.theveloper.pixelplay.data.database.SongEntity
import com.theveloper.pixelplay.data.database.TelegramChannelEntity
import com.theveloper.pixelplay.data.database.TelegramDao
import com.theveloper.pixelplay.data.database.toAlbum
import com.theveloper.pixelplay.data.database.toArtist
import com.theveloper.pixelplay.data.database.toSearchHistoryItem
import com.theveloper.pixelplay.data.database.toSong
import com.theveloper.pixelplay.data.database.toTelegramEntity
import com.theveloper.pixelplay.data.database.toTelegramEntityWithThread
import com.theveloper.pixelplay.data.database.TelegramTopicEntity
import com.theveloper.pixelplay.data.model.Album
import com.theveloper.pixelplay.data.model.Artist
import com.theveloper.pixelplay.data.model.Genre
import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.data.model.LyricsSourcePreference
import com.theveloper.pixelplay.data.model.MusicFolder
import com.theveloper.pixelplay.data.model.Playlist
import com.theveloper.pixelplay.data.model.SearchFilterType
import com.theveloper.pixelplay.data.model.SearchHistoryItem
import com.theveloper.pixelplay.data.model.SearchResultItem
import com.theveloper.pixelplay.data.model.SortOption
import com.theveloper.pixelplay.data.model.FolderSource
import com.theveloper.pixelplay.data.model.StorageFilter
import com.theveloper.pixelplay.data.preferences.PlaylistPreferencesRepository
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.ui.theme.GenreThemeUtils
import com.theveloper.pixelplay.utils.DirectoryFilterUtils
import com.theveloper.pixelplay.utils.LogUtils
import com.theveloper.pixelplay.utils.StorageType
import com.theveloper.pixelplay.utils.StorageUtils
import com.theveloper.pixelplay.utils.toHexString
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.paging.filter
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import com.theveloper.pixelplay.utils.PinyinSortKey

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class MusicRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val playlistPreferencesRepository: PlaylistPreferencesRepository,
    private val searchHistoryDao: SearchHistoryDao,
    private val musicDao: MusicDao,
    private val lyricsRepository: LyricsRepository,
    private val telegramDao: TelegramDao,
    private val telegramCacheManagerProvider: Lazy<com.theveloper.pixelplay.data.telegram.TelegramCacheManager>,
    private val telegramRepositoryProvider: Lazy<com.theveloper.pixelplay.data.telegram.TelegramRepository>,
    private val favoritesDao: FavoritesDao,
    private val artistImageRepository: ArtistImageRepository,
    private val folderTreeBuilder: FolderTreeBuilder,
    private val musicBrainzRepository: com.theveloper.pixelplay.data.musicbrainz.MusicBrainzRepository,
    private val metadataAutoCompleter: com.theveloper.pixelplay.data.musicbrainz.MetadataAutoCompleter
) : MusicRepository {

    companion object {
        /** Maximum number of search results to load at once to avoid memory issues with large libraries. */
        private const val SEARCH_RESULTS_LIMIT = 100
        /** 搜索历史最多保留条数（超出按时间淘汰）。 */
        private const val MAX_SEARCH_HISTORY_ENTRIES = 50
        private const val UNKNOWN_GENRE_NAME = "Unknown"
        private const val UNKNOWN_GENRE_ID = "unknown"
    }

    private val directoryScanMutex = Mutex()
    private val repositoryScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val defaultLibraryPagingConfig = PagingConfig(
        pageSize = 50,
        enablePlaceholders = true,
        maxSize = 250
    )
    // Tracks the active prefetch job so a new flow emission cancels the previous one.
    @Volatile private var prefetchJob: Job? = null
    @Volatile private var currentSongArtistPrefetchJob: Job? = null
    @Volatile private var currentSongArtistPrefetchSongId: Long? = null
    @Volatile private var telegramDownloadSyncObserverStarted = false
    private val telegramCacheManager: com.theveloper.pixelplay.data.telegram.TelegramCacheManager
        get() = telegramCacheManagerProvider.get()
    override val telegramRepository: com.theveloper.pixelplay.data.telegram.TelegramRepository
        get() = telegramRepositoryProvider.get()

    private fun normalizePath(path: String): String =
        runCatching { File(path).canonicalPath }.getOrElse { File(path).absolutePath }

    /** Cached directory filter — recomputed when allowed/blocked dirs preferences change or when the set of song folders changes. */
    data class CachedDirFilter(val allowedParentDirs: List<String> = emptyList(), val applyFilter: Boolean = false)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val cachedDirFilter: StateFlow<CachedDirFilter> = combine(
        userPreferencesRepository.allowedDirectoriesFlow,
        userPreferencesRepository.blockedDirectoriesFlow
    ) { allowed, blocked -> allowed to blocked }
        .flatMapLatest { (allowed, blocked) ->
            if (blocked.isEmpty()) {
                // No blocked dirs => no directory filter is applied. Avoid observing the
                // songs table at all in this (common) case.
                flowOf(CachedDirFilter(emptyList(), false))
            } else {
                // Recompute whenever the set of song folders changes (e.g. after a sync),
                // so the filter never freezes at a stale/empty snapshot. Previously this
                // was computed once, eagerly at construction — before the first sync — which
                // on some devices left allowedParentDirs empty while applyFilter stayed true,
                // making queue-building queries (getSongIdsSorted) return nothing and collapse
                // the playback queue to just the tapped song.
                musicDao.getDistinctParentDirectoriesFlow()
                    .distinctUntilChanged()
                    .map { parentDirs ->
                        val (dirs, apply) = DirectoryFilterUtils.computeAllowedParentDirs(
                            allowedDirs = allowed,
                            blockedDirs = blocked,
                            getAllParentDirs = { parentDirs },
                            normalizePath = ::normalizePath
                        )
                        CachedDirFilter(dirs, apply)
                    }
            }
        }
        .stateIn(repositoryScope, SharingStarted.Eagerly, CachedDirFilter())

    private fun ensureTelegramDownloadSyncObserverStarted() {
        if (telegramDownloadSyncObserverStarted) return
        telegramDownloadSyncObserverStarted = true

        repositoryScope.launch {
            telegramRepository.songFileUpdated.collect {
                androidx.work.WorkManager.getInstance(context).enqueue(
                    com.theveloper.pixelplay.data.worker.SyncWorker.incrementalSyncWork()
                )
            }
        }
    }

    private fun List<Artist>.missingImageCandidates(): List<Pair<Long, String>> =
        asSequence()
            .filter { it.effectiveImageUrl.isNullOrBlank() && it.name.isNotBlank() }
            .map { it.id to it.name }
            .distinctBy { (_, name) -> name.trim().lowercase() }
            .toList()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getAudioFiles(): Flow<List<Song>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(
                    musicDao.getAllSongs(
                        allowedParentDirs = allowedParentDirs,
                        applyDirectoryFilter = applyDirectoryFilter
                    ).catch { error ->
                        // 取消必须照常向上传播，不能被当成读取失败降级
                        if (error is CancellationException) throw error
                        // CursorWindow 兜底：单行超过 2MB 窗口时 Room 的读取会抛
                        // IllegalStateException("Couldn't read row N, col 0 from CursorWindow")，
                        // 这里降级为「先取 id、再分批取行」，让曲库照常加载而不是整 App 崩掉。
                        Log.e("MusicRepo", "getAllSongs failed; falling back to chunked read", error)
                        emitAll(readSongsChunkedFlow(allowedParentDirs, applyDirectoryFilter))
                    }
                )
            }.flatMapLatest { it }
        }.map { entities ->
            entities.map { it.toSong() }
        }.distinctUntilChanged().conflate().flowOn(Dispatchers.IO)
    }

    /**
     * 与 [getAudioFiles] 完全相同的目录过滤逻辑，但走 COUNT 查询：
     * 只用于判空/计数，避免把全部歌曲实体加载出来再映射成 Song（大曲库下省一次全表读取与 N 次映射）。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getSongCount(): Flow<Int> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            val (allowedParentDirs, applyDirectoryFilter) =
                computeAllowedDirs(allowedDirs, blockedDirs)
            musicDao.getSongCountWithDirectoryFilter(
                allowedParentDirs = allowedParentDirs,
                applyDirectoryFilter = applyDirectoryFilter
            )
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getPaginatedSongs(sortOption: SortOption, storageFilter: com.theveloper.pixelplay.data.model.StorageFilter): Flow<PagingData<Song>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(
                    Pager(
                        config = defaultLibraryPagingConfig,
                        pagingSourceFactory = {
                            musicDao.getSongsPaginated(
                                allowedParentDirs = allowedParentDirs,
                                applyDirectoryFilter = applyDirectoryFilter,
                                sortOrder = sortOption.storageKey,
                                filterMode = storageFilter.toFilterMode()
                            )
                        }
                    ).flow
                )
            }.flatMapLatest { it }
        }.map { pagingData ->
            pagingData.map { entity -> entity.toSong() }
        }.flowOn(Dispatchers.IO)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getPaginatedAlbums(
        sortOption: SortOption,
        storageFilter: StorageFilter,
        minTracks: Int
    ): Flow<PagingData<Album>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(
                    Pager(
                        config = defaultLibraryPagingConfig,
                        pagingSourceFactory = {
                            musicDao.getAlbumsPaginated(
                                allowedParentDirs = allowedParentDirs,
                                applyDirectoryFilter = applyDirectoryFilter,
                                filterMode = storageFilter.toFilterMode(),
                                sortOrder = sortOption.storageKey,
                                minTracks = minTracks
                            )
                        }
                    ).flow
                )
            }.flatMapLatest { it }
        }.map { pagingData ->
            pagingData.map { entity -> entity.toAlbum() }
        }.flowOn(Dispatchers.IO)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getPaginatedArtists(
        sortOption: SortOption,
        storageFilter: StorageFilter
    ): Flow<PagingData<Artist>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(
                    Pager(
                        config = defaultLibraryPagingConfig,
                        pagingSourceFactory = {
                            musicDao.getArtistsPaginated(
                                allowedParentDirs = allowedParentDirs,
                                applyDirectoryFilter = applyDirectoryFilter,
                                filterMode = storageFilter.toFilterMode(),
                                sortOrder = sortOption.storageKey
                            )
                        }
                    ).flow
                )
            }.flatMapLatest { it }
        }.map { pagingData ->
            pagingData.map { entity -> entity.toArtist() }
        }.flowOn(Dispatchers.IO)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getPaginatedFavoriteSongs(sortOption: SortOption, storageFilter: StorageFilter): Flow<PagingData<Song>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(
                    Pager(
                        config = defaultLibraryPagingConfig,
                        pagingSourceFactory = {
                            musicDao.getFavoriteSongsPaginated(
                                allowedParentDirs = allowedParentDirs,
                                applyDirectoryFilter = applyDirectoryFilter,
                                sortOrder = sortOption.storageKey,
                                filterMode = storageFilter.toFilterMode()
                            )
                        }
                    ).flow
                )
            }.flatMapLatest { it }
        }.map { pagingData ->
            pagingData.map { entity -> entity.toSong().copy(isFavorite = true) }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getFavoriteSongsOnce(storageFilter: StorageFilter): List<Song> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getFavoriteSongsList(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            filterMode = storageFilter.toFilterMode()
        ).map { entity -> entity.toSong().copy(isFavorite = true) }
    }

    override suspend fun getFavoriteSongsPage(
        limit: Int,
        offset: Int,
        sortOption: SortOption,
        storageFilter: StorageFilter
    ): List<Song> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getFavoriteSongsPage(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            sortOrder = sortOption.storageKey,
            filterMode = storageFilter.toFilterMode(),
            limit = limit,
            offset = offset
        ).map { it.toSong() }
    }

    override fun getFavoriteSongCountFlow(storageFilter: StorageFilter): Flow<Int> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(Pair(allowedParentDirs, applyDirectoryFilter))
            }.flatMapLatest { (allowedDirs, applyFilter) ->
                musicDao.getFavoriteSongCount(
                    allowedParentDirs = allowedDirs,
                    applyDirectoryFilter = applyFilter,
                    filterMode = storageFilter.toFilterMode()
                )
            }
        }.flowOn(Dispatchers.IO)
    }

    override fun getSongCountFlow(): Flow<Int> {
        // 与 getAudioFiles / getSongCount 同口径：带目录过滤，避免屏蔽目录里的歌被计入
        return getSongCount()
    }

    override fun getCloudSongCountFlow(): Flow<Int> {
        return musicDao.getCloudSongCount().distinctUntilChanged()
    }

    override suspend fun getRandomSongs(limit: Int): List<Song> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getRandomSongs(limit, filter.allowedParentDirs, filter.applyFilter).map { it.toSong() }
    }

    override suspend fun getSongsPage(
        limit: Int,
        offset: Int,
        sortOption: SortOption,
        storageFilter: StorageFilter
    ): List<Song> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getSongsPage(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            sortOrder = sortOption.storageKey,
            filterMode = storageFilter.toFilterMode(),
            limit = limit,
            offset = offset
        ).map { it.toSong() }
    }

    override suspend fun getAlbumsPage(
        limit: Int,
        offset: Int,
        sortOption: SortOption,
        storageFilter: StorageFilter,
        minTracks: Int
    ): List<Album> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getAlbumsPage(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            sortOrder = sortOption.storageKey,
            filterMode = storageFilter.toFilterMode(),
            minTracks = minTracks,
            limit = limit,
            offset = offset
        ).map { it.toAlbum() }
    }

    override suspend fun getArtistsPage(
        limit: Int,
        offset: Int,
        sortOption: SortOption,
        storageFilter: StorageFilter
    ): List<Artist> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getArtistsPage(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            sortOrder = sortOption.storageKey,
            filterMode = storageFilter.toFilterMode(),
            limit = limit,
            offset = offset
        ).map { it.toArtist() }
    }

    override suspend fun getFirstPlayableSong(): Song? = withContext(Dispatchers.IO) {
        val allowedDirs = userPreferencesRepository.allowedDirectoriesFlow.first()
        val blockedDirs = userPreferencesRepository.blockedDirectoriesFlow.first()
        val (allowedParentDirs, applyDirectoryFilter) =
            computeAllowedDirs(allowedDirs, blockedDirs)
        musicDao.getFirstPlayableSong(
            allowedParentDirs = allowedParentDirs,
            applyDirectoryFilter = applyDirectoryFilter
        )?.toSong()
    }

    override suspend fun saveTelegramSongs(songs: List<Song>) {
        val entities = songs.mapNotNull { it.toTelegramEntity() }
        if (entities.isNotEmpty()) {
            ensureTelegramDownloadSyncObserverStarted()
            telegramDao.insertSongs(entities)
            telegramRepository.warmUpArtworkForSongs(entities)
            // Trigger sync to update main DB
            androidx.work.WorkManager.getInstance(context).enqueue(
                com.theveloper.pixelplay.data.worker.SyncWorker.incrementalSyncWork()
            )
        }
    }

    override suspend fun replaceTelegramSongsForChannel(chatId: Long, songs: List<Song>) {
        val entities = songs.mapNotNull { it.toTelegramEntity() }.filter { it.chatId == chatId }
        ensureTelegramDownloadSyncObserverStarted()
        telegramDao.deleteSongsByChatId(chatId)
        if (entities.isNotEmpty()) {
            telegramDao.insertSongs(entities)
            telegramRepository.warmUpArtworkForSongs(entities)
        }
        // Sync into the unified `songs` table is triggered later by saveTelegramChannel().
        // We deliberately do NOT enqueue here: the SyncWorker gates Telegram processing on
        // an existing channel row (telegramDao.getAllChannels()), and on first add this
        // function runs BEFORE the channel entity is persisted. Triggering here would race
        // and skip the sync, leaving songs invisible until the next app launch.
    }

    /**
     * Compute allowed parent directories by subtracting blocked dirs from all known dirs.
     * Returns Pair(allowedDirs, applyFilter) for use with Room DAO filtered queries.
     */
    private suspend fun computeAllowedDirs(
        allowedDirs: Set<String>,
        blockedDirs: Set<String>
    ): Pair<List<String>, Boolean> {
        return DirectoryFilterUtils.computeAllowedParentDirs(
            allowedDirs = allowedDirs,
            blockedDirs = blockedDirs,
            getAllParentDirs = { musicDao.getDistinctParentDirectories() },
            normalizePath = ::normalizePath
        )
    }

    private fun StorageFilter.toFilterMode(): Int = when (this) {
        StorageFilter.ALL -> 0
        StorageFilter.OFFLINE -> 1
        StorageFilter.ONLINE -> 2
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getAlbums(storageFilter: StorageFilter, minTracks: Int): Flow<List<Album>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            val (allowedParentDirs, applyFilter) = computeAllowedDirs(allowedDirs, blockedDirs)
            musicDao.getAlbums(allowedParentDirs, applyFilter, storageFilter.toFilterMode(), minTracks)
                .map { entities -> entities.map { it.toAlbum() } }
                .distinctUntilChanged()
        }.conflate().flowOn(Dispatchers.IO)
    }

    override fun getAlbumById(id: Long): Flow<Album?> {
        return musicDao.getAlbumById(id).map { it?.toAlbum() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getArtists(storageFilter: StorageFilter): Flow<List<Artist>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            val (allowedParentDirs, applyFilter) = computeAllowedDirs(allowedDirs, blockedDirs)
            musicDao.getArtistsWithSongCountsFiltered(
                allowedParentDirs = allowedParentDirs,
                applyDirectoryFilter = applyFilter,
                filterMode = storageFilter.toFilterMode()
            )
                .distinctUntilChanged()
                .map { entities ->
                    val artists = entities.map { it.toArtist() }
                    // Trigger prefetch for missing images (non-blocking)
                    val missingImages = artists.missingImageCandidates()
                    if (missingImages.isNotEmpty()) {
                        // Cancel any in-flight prefetch before starting a new one — the flow
                        // can emit multiple times during sync, and concurrent launches would
                        // create N × artist-count coroutines simultaneously.
                        prefetchJob?.cancel()
                        prefetchJob = repositoryScope.launch {
                            artistImageRepository.prefetchArtistImages(missingImages)
                        }
                    }
                    artists
                }
        }.conflate().flowOn(Dispatchers.IO)
    }

    override fun getSongsForAlbum(albumId: Long): Flow<List<Song>> {
        return musicDao.getSongsByAlbumId(albumId).map { entities ->
            entities.map { it.toSong() }.sortedBy { it.trackNumber }
        }.flowOn(Dispatchers.IO)
    }

    override fun getArtistById(artistId: Long): Flow<Artist?> {
        return musicDao.getArtistById(artistId).map { it?.toArtist() }
    }

    override suspend fun getArtistIdByName(name: String): Long? = withContext(Dispatchers.IO) {
        musicDao.getArtistIdByName(name)
    }

    override suspend fun getAlbumIdByName(albumName: String): Long? = withContext(Dispatchers.IO) {
        musicDao.getAlbumIdByName(albumName)
    }

    override fun getArtistsForSong(songId: Long): Flow<List<Artist>> {
        return musicDao.getArtistsForSong(songId)
            .map { entities -> entities.map { it.toArtist() } }
            .distinctUntilChanged()
            .onEach { artists ->
                val missingImages = artists.missingImageCandidates()
                if (missingImages.isNotEmpty()) {
                    val isNewSong = currentSongArtistPrefetchSongId != songId
                    if (isNewSong) {
                        currentSongArtistPrefetchJob?.cancel()
                        currentSongArtistPrefetchSongId = songId
                    } else if (currentSongArtistPrefetchJob?.isActive == true) {
                        // Room re-emits as artist rows are updated; keep the current song batch
                        // alive so one successful image write does not cancel the remaining fetches.
                        return@onEach
                    }

                    currentSongArtistPrefetchJob = repositoryScope.launch {
                        artistImageRepository.prefetchArtistImages(missingImages)
                    }
                }
            }
            .flowOn(Dispatchers.IO)
    }

    override fun getSongsForArtist(artistId: Long): Flow<List<Song>> {
        return musicDao.getSongsForArtist(artistId).map { entities ->
            entities.map { it.toSong() }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getAllUniqueAudioDirectories(): Set<String> = withContext(Dispatchers.IO) {
        LogUtils.d(this, "getAllUniqueAudioDirectories")
        directoryScanMutex.withLock {
            val directories = mutableSetOf<String>()
            val projection = arrayOf(MediaStore.Audio.Media.DATA)
            val selection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DATA} LIKE '%.m4a' OR ${MediaStore.Audio.Media.DATA} LIKE '%.flac')"
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection, selection, null, null
            )?.use { c ->
                val dataColumn = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                while (c.moveToNext()) {
                    File(c.getString(dataColumn)).parent?.let { directories.add(it) }
                }
            }
            LogUtils.i(this, "Found ${directories.size} unique audio directories")
            return@withLock directories
        }
    }

    override fun getAllUniqueAlbumArtUris(): Flow<List<Uri>> {
        return musicDao.getAllUniqueAlbumArtUrisFromSongs().map { uriStrings ->
            uriStrings.mapNotNull { it.toUri() }
        }.flowOn(Dispatchers.IO)
    }

    // --- Métodos de Búsqueda ---

    override fun searchSongs(query: String, titleOnly: Boolean): Flow<List<Song>> {
        if (query.isBlank()) return flowOf(emptyList())
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow,
            userPreferencesRepository.hideLocalMediaFlow,
            effectiveFilterState
        ) { allowedDirs, blockedDirs, hideLocal, storageFilter ->
            SearchContext(allowedDirs, blockedDirs, resolveEffectiveFilter(storageFilter, hideLocal))
        }.flatMapLatest { ctx ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(ctx.allowedDirs, ctx.blockedDirs)
                emit(
                    musicDao.searchSongsLimited(
                        query = query,
                        allowedParentDirs = allowedParentDirs,
                        applyDirectoryFilter = applyDirectoryFilter,
                        limit = SEARCH_RESULTS_LIMIT,
                        titleOnly = titleOnly,
                        filterMode = ctx.filter.toFilterMode()
                    )
                )
            }.flatMapLatest { it }
        }.map { entities ->
            entities.map { it.toSong() }
        }.flowOn(Dispatchers.IO)
    }


    override fun searchAlbums(query: String, minTracks: Int): Flow<List<Album>> {
        if (query.isBlank()) return flowOf(emptyList())
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow,
            userPreferencesRepository.hideLocalMediaFlow,
            effectiveFilterState
        ) { allowedDirs, blockedDirs, hideLocal, storageFilter ->
            SearchContext(allowedDirs, blockedDirs, resolveEffectiveFilter(storageFilter, hideLocal))
        }.flatMapLatest { ctx ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(ctx.allowedDirs, ctx.blockedDirs)
                emit(
                    musicDao.searchAlbums(
                        query = query,
                        allowedParentDirs = allowedParentDirs,
                        applyDirectoryFilter = applyDirectoryFilter,
                        minTracks = minTracks,
                        filterMode = ctx.filter.toFilterMode()
                    )
                )
            }.flatMapLatest { it }
        }.map { entities ->
            entities.map { it.toAlbum() }
        }.flowOn(Dispatchers.IO)
    }

    override fun searchArtists(query: String): Flow<List<Artist>> {
        if (query.isBlank()) return flowOf(emptyList())
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow,
            userPreferencesRepository.hideLocalMediaFlow,
            effectiveFilterState
        ) { allowedDirs, blockedDirs, hideLocal, storageFilter ->
            SearchContext(allowedDirs, blockedDirs, resolveEffectiveFilter(storageFilter, hideLocal))
        }.flatMapLatest { ctx ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(ctx.allowedDirs, ctx.blockedDirs)
                emit(
                    musicDao.searchArtists(
                        query = query,
                        allowedParentDirs = allowedParentDirs,
                        applyDirectoryFilter = applyDirectoryFilter,
                        filterMode = ctx.filter.toFilterMode()
                    )
                )
            }.flatMapLatest { it }
        }.map { entities ->
            entities.map { it.toArtist() }
        }.flowOn(Dispatchers.IO)
    }

    private data class SearchContext(
        val allowedDirs: Set<String>,
        val blockedDirs: Set<String>,
        val filter: StorageFilter
    )

    /** 当前存储过滤（由 LibraryStateHolder 在用户切换时写入；默认 ALL）。 */
    @Volatile
    private var effectiveFilterState = kotlinx.coroutines.flow.MutableStateFlow(StorageFilter.ALL)

    override fun setActiveStorageFilter(filter: StorageFilter) {
        effectiveFilterState.value = filter
    }

    private fun resolveEffectiveFilter(filter: StorageFilter, hideLocal: Boolean): StorageFilter =
        if (hideLocal) StorageFilter.ONLINE else filter

    override suspend fun searchPlaylists(query: String): List<Playlist> {
        if (query.isBlank()) return emptyList()
        return playlistPreferencesRepository.userPlaylistsFlow.first()
            .filter { playlist ->
                playlist.name.contains(query, ignoreCase = true)
            }
    }

    override fun searchAll(query: String, filterType: SearchFilterType): Flow<List<SearchResultItem>> {
        if (query.isBlank()) return flowOf(emptyList())
        val playlistsFlow = flow { emit(searchPlaylists(query)) }

        return combine(
            userPreferencesRepository.minTracksPerAlbumFlow
        ) { (minTracks) ->
            minTracks
        }.flatMapLatest { minTracks ->
            when (filterType) {
                SearchFilterType.ALL -> {
                    combine(
                        searchSongs(query),
                        searchAlbums(query, minTracks),
                        searchArtists(query),
                        playlistsFlow
                    ) { songs, albums, artists, playlists ->
                        mutableListOf<SearchResultItem>().apply {
                            songs.forEach { add(SearchResultItem.SongItem(it)) }
                            albums.forEach { add(SearchResultItem.AlbumItem(it)) }
                            artists.forEach { add(SearchResultItem.ArtistItem(it)) }
                            playlists.forEach { add(SearchResultItem.PlaylistItem(it)) }
                        }
                    }
                }
                SearchFilterType.SONGS -> searchSongs(query, titleOnly = true).map { songs -> songs.map { SearchResultItem.SongItem(it) } }
                SearchFilterType.ALBUMS -> searchAlbums(query, minTracks).map { albums -> albums.map { SearchResultItem.AlbumItem(it) } }
                SearchFilterType.ARTISTS -> searchArtists(query).map { artists -> artists.map { SearchResultItem.ArtistItem(it) } }
                SearchFilterType.PLAYLISTS -> playlistsFlow.map { playlists -> playlists.map { SearchResultItem.PlaylistItem(it) } }
                SearchFilterType.ONLINE -> flowOf(emptyList())
                SearchFilterType.KUWO_MUSIC -> flowOf(emptyList())
                SearchFilterType.BILIBILI_MUSIC -> flowOf(emptyList())
                SearchFilterType.LX_MUSIC -> flowOf(emptyList())
                SearchFilterType.SOULSEEK -> flowOf(emptyList())
                SearchFilterType.AI_SEARCH -> flowOf(emptyList())
            }
        }.flowOn(Dispatchers.Default)
    }

    override suspend fun addSearchHistoryItem(query: String) {
        val normalized = query.trim()
            .replace(Regex("\\s+"), " ")
            .take(200)
        if (normalized.isBlank()) return
        withContext(Dispatchers.IO) {
            // 关键词相同（忽略大小写）视为同一条：删除旧记录再插入，等价于「置顶并刷新时间」
            searchHistoryDao.deleteByQuery(normalized)
            searchHistoryDao.insert(
                SearchHistoryEntity(query = normalized, timestamp = System.currentTimeMillis())
            )
            searchHistoryDao.pruneTo(MAX_SEARCH_HISTORY_ENTRIES)
        }
    }

    override suspend fun getRecentSearchHistory(limit: Int): List<SearchHistoryItem> {
        return withContext(Dispatchers.IO) {
            searchHistoryDao.getRecentSearches(limit).map { it.toSearchHistoryItem() }
        }
    }

    override suspend fun deleteSearchHistoryItemByQuery(query: String) {
        withContext(Dispatchers.IO) {
            searchHistoryDao.deleteByQuery(query)
        }
    }

    override suspend fun clearSearchHistory() {
        withContext(Dispatchers.IO) {
            searchHistoryDao.clearAll()
        }
    }

    override fun getMusicByGenre(genreId: String): Flow<List<Song>> {
        return combine(
            userPreferencesRepository.mockGenresEnabledFlow,
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { mockEnabled, allowedDirs, blockedDirs ->
            Triple(mockEnabled, allowedDirs, blockedDirs)
        }.flatMapLatest { (mockEnabled, allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                val genreName = if (mockEnabled) "Mock" else genreId
                emit(
                    if (genreName.equals("unknown", ignoreCase = true)) {
                        musicDao.getSongsWithNullGenre(
                            allowedParentDirs = allowedParentDirs,
                            applyDirectoryFilter = applyDirectoryFilter
                        )
                    } else {
                        // getSongsByGenreContaining uses a LIKE query so that a song stored as
                        // "Rock, Pop" is returned when browsing either "Rock" or "Pop".
                        musicDao.getSongsByGenreContaining(
                            genreName = genreName,
                            genrePrefix = "$genreName,%",          // "Rock,..." / "Rock, ..."
                            genreSuffixWithSpace = "%, $genreName", // "..., Rock"
                            genreSuffix = "%,$genreName",          // "...,Rock"
                            genreMiddleWithSpace = "%, $genreName,%", // "..., Rock,..."
                            genreMiddle = "%,$genreName,%",        // "...,Rock,..."
                            allowedParentDirs = allowedParentDirs,
                            applyDirectoryFilter = applyDirectoryFilter
                        )
                    }
                )
            }.flatMapLatest { it }
        }.map { entities ->
            entities.map { it.toSong() }
        }.flowOn(Dispatchers.IO)
    }

    override fun getSongsByIds(songIds: List<String>): Flow<List<Song>> {
        if (songIds.isEmpty()) return flowOf(emptyList())
        val longIds = songIds.mapNotNull { it.toLongOrNull() }
        if (longIds.isEmpty()) return flowOf(emptyList())
        return musicDao.getSongsByIds(longIds, emptyList(), false).map { entities ->
            val songMap = entities.associate { it.id.toString() to it.toSong() }
            // Preserve the requested order
            songIds.mapNotNull { songMap[it] }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getSongByPath(path: String): Song? {
        return withContext(Dispatchers.IO) {
            musicDao.getSongByPath(path)?.toSong()
        }
    }

    override suspend fun invalidateCachesDependentOnAllowedDirectories() {
        Log.i("MusicRepo", "invalidateCachesDependentOnAllowedDirectories called. Reactive flows will update automatically.")
    }

    // Implementación de las nuevas funciones suspend para carga única
    override suspend fun getAllSongsOnce(): List<Song> = withContext(Dispatchers.IO) {
        val allowedDirs = userPreferencesRepository.allowedDirectoriesFlow.first()
        val blockedDirs = userPreferencesRepository.blockedDirectoriesFlow.first()
        val (allowedParentDirs, applyDirectoryFilter) =
            computeAllowedDirs(allowedDirs, blockedDirs)
        runCatching {
            musicDao.getAllSongs(
                allowedParentDirs = allowedParentDirs,
                applyDirectoryFilter = applyDirectoryFilter
            ).first().map { it.toSong() }
        }.getOrElse { error ->
            // runCatching 会连取消一起吞掉，取消必须照常传播
            if (error is CancellationException) throw error
            // 同 [getAudioFiles]：单行超过 CursorWindow 时降级为分块读取，避免崩溃。
            Log.e("MusicRepo", "getAllSongsOnce failed; falling back to chunked read", error)
            readSongsChunked(allowedParentDirs, applyDirectoryFilter).map { it.toSong() }
        }
    }

    /**
     * CursorWindow 兜底读取的 Flow 形式（见 [com.theveloper.pixelplay.data.database.SongPayloadGuard]）。
     */
    private fun readSongsChunkedFlow(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>> = flow {
        emit(readSongsChunked(allowedParentDirs, applyDirectoryFilter))
    }

    /**
     * 分块读取整库：先只取 id（单列窗口体积极小，绝不会溢出），再按 [MusicDao.SONG_BATCH_SIZE]
     * 分批取行，保证任何一次查询的单窗口负载都在预算内。
     *
     * 顺序与 [MusicDao.getAllSongs]（无 ORDER BY → rowid 顺序）保持一致：ids 查询按 id 升序，
     * 每批再按 id 在本批中的位置排回原顺序（DAO 的 `IN (:ids)` 查询没有 ORDER BY）。
     */
    private suspend fun readSongsChunked(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): List<SongEntity> {
        val ids = musicDao.getAllSongIdsForRead(
            allowedParentDirs = allowedParentDirs,
            applyDirectoryFilter = applyDirectoryFilter
        )
        if (ids.isEmpty()) return emptyList()

        val result = ArrayList<SongEntity>(ids.size)
        for (chunkIds in ids.chunked(MusicDao.SONG_BATCH_SIZE)) {
            val positionById = HashMap<Long, Int>(chunkIds.size)
            chunkIds.forEachIndexed { index, id -> positionById[id] = index }
            musicDao.getSongsByIdsListSimple(chunkIds)
                .sortedBy { positionById[it.id] ?: Int.MAX_VALUE }
                .forEach { result += it }
        }
        return result
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getDistinctAlbumArtSongs(): Flow<List<Song>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(
                    musicDao.getDistinctAlbumArtSongs(
                        allowedParentDirs = allowedParentDirs,
                        applyDirectoryFilter = applyDirectoryFilter
                    )
                )
            }.flatMapLatest { it }
        }.map { entities ->
            entities.map { it.toSong() }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getHomeMixPreviewSongs(limit: Int): Flow<List<Song>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(
                    musicDao.getHomeMixPreviewSongs(
                        limit = limit,
                        allowedParentDirs = allowedParentDirs,
                        applyDirectoryFilter = applyDirectoryFilter
                    )
                )
            }.flatMapLatest { it }
        }.map { entities ->
            entities.map { it.toSong() }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    override suspend fun getAllAlbumsOnce(storageFilter: StorageFilter, minTracks: Int): List<Album> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getAlbumsPage(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            sortOrder = SortOption.AlbumTitleAZ.storageKey,
            filterMode = storageFilter.toFilterMode(),
            minTracks = minTracks,
            limit = Int.MAX_VALUE,
            offset = 0
        ).map { it.toAlbum() }
    }

    override suspend fun getAllArtistsOnce(): List<Artist> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getArtistsWithSongCountsFiltered(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            filterMode = StorageFilter.ALL.toFilterMode()
        ).first().map { it.toArtist() }
    }

    override suspend fun setFavoriteStatus(songId: String, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        val id = songId.toLongOrNull() ?: return@withContext
        if (isFavorite) {
            favoritesDao.setFavorite(
                com.theveloper.pixelplay.data.database.FavoritesEntity(
                    songId = id,
                    isFavorite = true
                )
            )
        } else {
            favoritesDao.removeFavorite(id)
        }
    }

    override suspend fun getFavoriteSongIdsOnce(): Set<String> = withContext(Dispatchers.IO) {
        favoritesDao.getFavoriteSongIdsOnce()
            .map { it.toString() }
            .toSet()
    }

    override fun getFavoriteSongIdsFlow(): Flow<Set<String>> {
        return favoritesDao.getFavoriteSongIds()
            .map { ids -> ids.asSequence().map(Long::toString).toSet() }
            .distinctUntilChanged()
    }

    override suspend fun toggleFavoriteStatus(songId: String): Boolean = withContext(Dispatchers.IO) {
        val id = songId.toLongOrNull() ?: return@withContext false
        val isFav = favoritesDao.isFavorite(id) ?: false
        val newFav = !isFav
        setFavoriteStatus(songId, newFav)
        return@withContext newFav
    }

    // ── Cloud/JS-engine song persistence ──────────────────────────────────────

    private fun stablePositiveHash(input: String): Long {
        var hash = 1125899906842597L // Large prime
        for (c in input) {
            hash = (hash * 31 + c.code.toLong())
        }
        // Ensure positive non-zero
        val result = hash and Long.MAX_VALUE
        return if (result == 0L) 1L else result
    }

    private fun buildCloudContentUri(song: com.theveloper.pixelplay.data.lx.LxSongInfo): String {
        val source = LibraryIdSpace.normalizeSource(song.source)
        val platformId = LibraryIdSpace.platformIdFor(source, song)
        return LibraryIdSpace.contentUriFor(source, platformId, song)
    }

    /**
     * 统一在线歌曲身份查找：按 (cloud_source, cloud_id) → content URI → 历史稳定哈希 ID /
     * 旧网易云负偏移 ID 依次查找，避免同一首歌在媒体库中出现多行。
     */
    private suspend fun findExistingCloudSong(
        source: String,
        platformId: String,
        contentUri: String,
        legacyIds: List<Long>
    ): SongEntity? {
        if (platformId.isNotBlank()) {
            musicDao.getSongByCloudIdentity(source, platformId)?.let { return it }
        }
        if (contentUri.isNotBlank()) {
            musicDao.getSongByContentUri(contentUri)?.let { return it }
        }
        // 旧数据：cloud_source/cloud_id 为空但 content_uri 相同（或旧 hash id）
        for (id in legacyIds) {
            if (id == 0L) continue
            musicDao.getSongEntityByIdOnce(id)?.let { return it }
        }
        return null
    }

    private suspend fun upsertCloudSongEntity(
        songInfo: com.theveloper.pixelplay.data.lx.LxSongInfo,
        source: String,
        platformId: String,
        contentUri: String,
        legacyIds: List<Long>,
        overrideSourceType: Int? = null,
        overrideParentDir: String? = null,
        isRadio: Boolean = false,
    ): Long {
        val normalizedSource = LibraryIdSpace.normalizeSource(source)
        val songArtistName = songInfo.singer.ifBlank { "Unknown Artist" }
        val isNeteaseSong = normalizedSource == "wy"

        val artistNames = if (isNeteaseSong) {
            com.theveloper.pixelplay.data.stream.CloudMusicUtils.parseNeteaseArtistNames(songArtistName)
        } else {
            com.theveloper.pixelplay.data.stream.CloudMusicUtils.parseArtistNames(songArtistName)
        }
        val artistIdList = songInfo.artistIds.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val artistRefs = artistNames.mapIndexed { index, name ->
            com.theveloper.pixelplay.data.model.ArtistRef(
                id = artistIdList.getOrNull(index)?.toLongOrNull()
                    ?: stablePositiveHash("lx_artist_$name"),
                name = name,
                isPrimary = index == 0
            )
        }
        val artistId = artistRefs.first().id
        val albumId = LibraryIdSpace.albumIdFor(
            normalizedSource,
            songInfo.albumName.ifBlank { songInfo.name }.ifBlank { "Unknown Album" }
        )
        val canonicalSongId = LibraryIdSpace.songIdFor(normalizedSource, platformId)
        val existing = findExistingCloudSong(normalizedSource, platformId, contentUri, legacyIds)
        val songId = existing?.id ?: canonicalSongId

        val now = System.currentTimeMillis()
        val albumTitle = songInfo.albumName.ifBlank { songInfo.name }.ifBlank { "Unknown Album" }
        val sourceType = overrideSourceType ?: LibraryIdSpace.sourceTypeFor(normalizedSource)
        val parentDir = overrideParentDir ?: LibraryIdSpace.parentDirFor(normalizedSource)
        val durationMs = LibraryIdSpace.normalizeDurationMs(normalizedSource, songInfo.duration)

        musicDao.insertArtists(
            artistRefs.map { ref ->
                com.theveloper.pixelplay.data.database.ArtistEntity(
                    id = ref.id,
                    name = ref.name,
                    trackCount = 1,
                    imageUrl = songInfo.pic.ifBlank { null }
                )
            }
        )
        musicDao.insertAlbums(
            listOf(
                com.theveloper.pixelplay.data.database.AlbumEntity(
                    id = albumId,
                    title = albumTitle,
                    artistName = songArtistName,
                    artistId = artistId,
                    albumArtUriString = songInfo.pic.ifBlank { null },
                    songCount = 1,
                    dateAdded = now,
                    year = 0
                )
            )
        )

        val songEntity = com.theveloper.pixelplay.data.database.SongEntity(
            id = songId,
            title = songInfo.name.ifBlank { existing?.title.orEmpty() },
            artistName = songArtistName,
            artistId = artistId,
            albumArtist = songInfo.singer.ifBlank { null },
            albumName = albumTitle,
            albumId = albumId,
            contentUriString = contentUri,
            albumArtUriString = songInfo.pic.ifBlank { existing?.albumArtUriString },
            duration = durationMs,
            genre = existing?.genre ?: LibraryIdSpace.genreFor(normalizedSource),
            filePath = existing?.localFilePath ?: contentUri,
            parentDirectoryPath = existing?.parentDirectoryPath?.takeIf {
                it.isNotBlank() && it != "cloud" && it != "radio"
            } ?: parentDir,
            dateAdded = existing?.dateAdded?.takeIf { it > 0L } ?: now,
            dateModified = existing?.dateModified ?: 0L,
            sourceType = sourceType,
            artistsJson = com.theveloper.pixelplay.data.database.serializeArtistRefs(artistRefs),
            isFavorite = existing?.isFavorite ?: false,
            cloudSource = normalizedSource,
            cloudId = platformId.takeIf { it.isNotBlank() },
            isUserSaved = true,
            localFilePath = existing?.localFilePath
        )
        musicDao.insertSongs(listOf(songEntity))
        musicDao.deleteCrossRefsBySongIds(listOf(songId))
        musicDao.insertSongArtistCrossRefs(
            artistRefs.map { ref ->
                com.theveloper.pixelplay.data.database.SongArtistCrossRef(
                    songId = songId,
                    artistId = ref.id,
                    isPrimary = ref.isPrimary
                )
            }
        )
        return songId
    }

    override suspend fun saveCloudSong(songInfo: com.theveloper.pixelplay.data.lx.LxSongInfo): Long = withContext(Dispatchers.IO) {
        val source = LibraryIdSpace.normalizeSource(songInfo.source)
        val platformId = LibraryIdSpace.platformIdFor(source, songInfo)
        val contentUri = LibraryIdSpace.contentUriFor(source, platformId, songInfo)
        val legacyIds = buildList {
            add(stablePositiveHash("lx_song_" + songInfo.id + "|" + songInfo.name + "|" + songInfo.singer))
            add(LibraryIdSpace.songIdFor(source, platformId))
            val numeric = songInfo.id.toLongOrNull()
            if (source == "wy" && numeric != null && numeric > 0) {
                add(-(3_000_000_000_000L + numeric))
            }
        }
        upsertCloudSongEntity(
            songInfo = songInfo,
            source = source,
            platformId = platformId,
            contentUri = contentUri,
            legacyIds = legacyIds
        )
    }

    override suspend fun isCloudSongSaved(songInfo: com.theveloper.pixelplay.data.lx.LxSongInfo): Boolean = withContext(Dispatchers.IO) {
        val source = LibraryIdSpace.normalizeSource(songInfo.source)
        val platformId = LibraryIdSpace.platformIdFor(source, songInfo)
        val contentUri = LibraryIdSpace.contentUriFor(source, platformId, songInfo)
        val legacyIds = listOf(
            stablePositiveHash("lx_song_" + songInfo.id + "|" + songInfo.name + "|" + songInfo.singer),
            LibraryIdSpace.songIdFor(source, platformId)
        )
        findExistingCloudSong(source, platformId, contentUri, legacyIds) != null
    }

    private fun buildCloudContentUriBasic(title: String, artist: String, album: String?): String {
        val json = org.json.JSONObject().apply {
            put("id", "basic_" + title + "_" + artist)
            put("songmid", "")
            put("hash", "")
            put("name", title)
            put("singer", artist)
            put("album", (album ?: title))
            put("pic", "")
            put("duration", 0)
        }.toString()
        return "cloud://lx/" + java.net.URLEncoder.encode(json, "UTF-8")
    }

    /**
     * 从 HTTP URL 中提取网易云歌曲 ID。识别以下模式：
     * - music.163.com/song/media/outer/url?id=12345
     * - music.163.com/song?id=12345
     * - any URL with ?id=12345& (netease domain check)
     */
    private fun extractNeteaseIdFromUrl(url: String): Long? {
        val lowerUrl = url.lowercase()
        // 仅限网易云域名的 URL 才尝试提取
        val isNeteaseDomain = "music.163.com" in lowerUrl ||
            "music.126.net" in lowerUrl ||
            "163.com" in lowerUrl
        if (!isNeteaseDomain) return null

        // 尝试解析 URL 的 query 参数
        val uri = android.net.Uri.parse(url)
        // ?id=
        uri.getQueryParameter("id")?.toLongOrNull()?.let { if (it > 0) return it }
        // 路径中的数字（/song/12345/...）
        uri.pathSegments?.forEach { segment ->
            segment.toLongOrNull()?.let { if (it > 0) return it }
        }
        return null
    }

    override suspend fun saveCloudSongBasic(
        title: String,
        artist: String,
        album: String?,
        albumArt: String?,
        duration: Long,
        directPlayUrl: String?,
        neteaseIdRaw: Long?,
        isRadio: Boolean
    ): Long = withContext(Dispatchers.IO) {
        val cleanTitle = title.ifBlank { "Unknown Title" }
        val cleanArtist = artist.ifBlank { "Unknown Artist" }
        val cleanAlbum = album?.ifBlank { cleanTitle } ?: cleanTitle

        // 识别可用的平台身份：网易云 ID / 电台 URL / 其它 → cloud://lx 占位
        val extractedNetease = neteaseIdRaw ?: directPlayUrl?.let { extractNeteaseIdFromUrl(it) }
        val source = when {
            isRadio -> "radio"
            extractedNetease != null && extractedNetease > 0L -> "wy"
            else -> "lx"
        }
        val platformId = when {
            isRadio -> directPlayUrl?.takeIf { it.isNotBlank() } ?: "radio_$cleanTitle|$cleanArtist"
            extractedNetease != null && extractedNetease > 0L -> extractedNetease.toString()
            else -> "basic_${cleanTitle}_${cleanArtist}"
        }
        val placeholder = com.theveloper.pixelplay.data.lx.LxSongInfo(
            id = platformId,
            songmid = platformId,
            hash = platformId,
            name = cleanTitle,
            singer = cleanArtist,
            albumName = cleanAlbum,
            duration = duration,
            pic = albumArt.orEmpty(),
            source = source
        )
        val contentUri = if (isRadio && !directPlayUrl.isNullOrBlank()) {
            directPlayUrl
        } else {
            LibraryIdSpace.contentUriFor(source, platformId, placeholder)
        }
        val legacyIds = buildList {
            add(stablePositiveHash("lx_song_cloud|" + cleanTitle + "|" + cleanArtist))
            if (extractedNetease != null && extractedNetease > 0L) {
                add(LibraryIdSpace.songIdFor("wy", extractedNetease.toString()))
            }
        }
        upsertCloudSongEntity(
            songInfo = placeholder,
            source = source,
            platformId = platformId,
            contentUri = contentUri,
            legacyIds = legacyIds,
            overrideSourceType = when {
                isRadio -> com.theveloper.pixelplay.data.database.SourceType.CLOUD_LX
                extractedNetease != null && extractedNetease > 0L -> com.theveloper.pixelplay.data.database.SourceType.NETEASE
                else -> com.theveloper.pixelplay.data.database.SourceType.CLOUD_LX
            },
            overrideParentDir = if (isRadio) "radio" else null,
            isRadio = isRadio
        )
    }

    override suspend fun getCloudSongIdByTitleArtist(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        val cleanTitle = title.ifBlank { "" }
        val cleanArtist = artist.ifBlank { "" }
        if (cleanTitle.isBlank()) return@withContext null
        // 统一云歌表（任意 source_type != 0）精确匹配
        val directMatch = if (cleanArtist.isNotBlank()) {
            musicDao.getAnyCloudSongByTitleArtist(cleanTitle, cleanArtist)?.id
        } else {
            null
        }
        if (directMatch != null) return@withContext directMatch.toString()

        // 兼容旧逻辑：source_type = 7 的按歌名+歌手查找
        if (cleanArtist.isNotBlank()) {
            musicDao.getCloudSongByTitleArtist(cleanTitle, cleanArtist)?.let { return@withContext it.toString() }
        }

        // Fallback: try the stable hash from same algorithm used when saving
        val hashId = stablePositiveHash("lx_song_cloud|" + cleanTitle + "|" + cleanArtist)
        if (musicDao.getSongByIdOnce(hashId) != null) {
            return@withContext hashId.toString()
        }

        null
    }

    override fun getSong(songId: String): Flow<Song?> {
        val longId = songId.toLongOrNull()
        return if (longId != null) {
            musicDao.getSongById(longId).map { it?.toSong() }.flowOn(Dispatchers.IO)
        } else {
            combine(
                telegramDao.getSongsByIds(listOf(songId)),
                telegramDao.getAllChannels()
            ) { songs, channels ->
                val channelMap = channels.associateBy { it.chatId }
                songs.firstOrNull()?.let {
                    it.toSong(channelTitle = channelMap[it.chatId]?.title)
                }
            }.flowOn(Dispatchers.IO)
        }
    }

    override suspend fun getLegacyRadioLibrarySongs(): List<Song> = withContext(Dispatchers.IO) {
        musicDao.getLegacyRadioLibrarySongs().map { it.toSong() }
    }

    override suspend fun removeLegacyRadioLibrarySongs(): List<Song> = withContext(Dispatchers.IO) {
        musicDao.deleteLegacyRadioLibrarySongs().map { it.toSong() }
    }

    override fun getGenres(): Flow<List<Genre>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow
        ) { allowedDirs, blockedDirs ->
            allowedDirs to blockedDirs
        }.flatMapLatest { (allowedDirs, blockedDirs) ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) =
                    computeAllowedDirs(allowedDirs, blockedDirs)
                emit(
                    combine(
                        musicDao.getUniqueGenres(
                            allowedParentDirs = allowedParentDirs,
                            applyDirectoryFilter = applyDirectoryFilter
                        ),
                        musicDao.hasUnknownGenre(
                            allowedParentDirs = allowedParentDirs,
                            applyDirectoryFilter = applyDirectoryFilter
                        )
                    ) { genreNames, hasUnknown ->
                        val knownGenres = genreNames
                            .asSequence()
                            .flatMap { raw -> raw.split(",") } // split "Rock, Pop" → ["Rock", "Pop"]
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .map { buildGenre(it) }
                            .distinctBy { it.id }
                            .sortedWith(PinyinSortKey.ascending { it.name })
                            .toList()
                        val unknownAlreadyPresent = knownGenres.any { it.id == UNKNOWN_GENRE_ID }
                        if (hasUnknown && !unknownAlreadyPresent) {
                            knownGenres + buildGenre(UNKNOWN_GENRE_NAME)
                        } else {
                            knownGenres
                        }
                    }
                )
            }.flatMapLatest { it }
        }.conflate().flowOn(Dispatchers.IO)
    }

    private fun buildGenre(genreName: String): Genre {
        val id = if (genreName.equals(UNKNOWN_GENRE_NAME, ignoreCase = true)) {
            UNKNOWN_GENRE_ID
        } else {
            genreName
                .lowercase()
                .replace(" ", "_")
                .replace("/", "_")
        }
        val lightThemeColor = GenreThemeUtils.getGenreThemeColor(id, isDark = false)
        val darkThemeColor = GenreThemeUtils.getGenreThemeColor(id, isDark = true)
        return Genre(
            id = id,
            name = genreName,
            lightColorHex = lightThemeColor.container.toHexString(),
            onLightColorHex = lightThemeColor.onContainer.toHexString(),
            darkColorHex = darkThemeColor.container.toHexString(),
            onDarkColorHex = darkThemeColor.onContainer.toHexString()
        )
    }

    override suspend fun getLyrics(
        song: Song,
        sourcePreference: LyricsSourcePreference,
        forceRefresh: Boolean
    ): Lyrics? {
        return lyricsRepository.getLyrics(song, sourcePreference, forceRefresh)
    }

    override suspend fun getStoredLyrics(song: Song): Pair<Lyrics, String>? {
        return lyricsRepository.getStoredLyrics(song)
    }

    override suspend fun getStoredRawLyrics(song: Song): String? {
        return lyricsRepository.getStoredRawLyrics(song)
    }

    /**
     * Obtiene la letra de una canción desde la API de LRCLIB, la persiste en la base de datos
     * y la devuelve como un objeto Lyrics parseado.
     *
     * @param song La canción para la cual se buscará la letra.
     * @return Un objeto Result que contiene el objeto Lyrics si se encontró, o un error.
     */
    override suspend fun getLyricsFromRemote(song: Song): Result<Pair<Lyrics, String>> {
        return lyricsRepository.fetchFromRemote(song)
    }

    override suspend fun searchRemoteLyrics(song: Song): Result<Pair<String, List<LyricsSearchResult>>> {
        return lyricsRepository.searchRemote(song)
    }

    override suspend fun searchRemoteLyricsByQuery(title: String, artist: String?): Result<Pair<String, List<LyricsSearchResult>>> {
        return lyricsRepository.searchRemoteByQuery(title, artist)
    }

    override suspend fun updateLyrics(songId: Long, lyrics: String) {
        lyricsRepository.updateLyrics(songId, lyrics)
    }

    override suspend fun resetLyrics(songId: Long) {
        lyricsRepository.resetLyrics(songId)
    }

    override suspend fun resetAllLyrics() {
        lyricsRepository.resetAllLyrics()
    }

    override fun clearLyricsCacheForCloudSongs() {
        lyricsRepository.clearLyricsCacheForCloudSongs()
    }

    override fun getMusicFolders(storageFilter: StorageFilter): Flow<List<MusicFolder>> {
        return combine(
            userPreferencesRepository.allowedDirectoriesFlow,
            userPreferencesRepository.blockedDirectoriesFlow,
            userPreferencesRepository.isFolderFilterActiveFlow,
            userPreferencesRepository.foldersSourceFlow
        ) { allowedDirs, blockedDirs, isFolderFilterActive, folderSource ->
            FolderFlowConfig(
                allowedDirs = allowedDirs,
                blockedDirs = blockedDirs,
                isFolderFilterActive = isFolderFilterActive,
                folderSource = folderSource
            )
        }.flatMapLatest { config ->
            flow {
                val (allowedParentDirs, applyDirectoryFilter) = computeAllowedDirs(
                    allowedDirs = config.allowedDirs,
                    blockedDirs = config.blockedDirs
                )
                emit(
                    musicDao.getFolderSongs(
                        allowedParentDirs = allowedParentDirs,
                        applyDirectoryFilter = applyDirectoryFilter,
                        filterMode = storageFilter.toFilterMode()
                    ).map { folderSongs ->
                        folderTreeBuilder.buildFolderTree(
                            folderSongs = folderSongs,
                            allowedDirs = config.allowedDirs,
                            blockedDirs = config.blockedDirs,
                            isFolderFilterActive = config.isFolderFilterActive,
                            folderSource = config.folderSource,
                            context = context
                        )
                    }
                )
            }.flatMapLatest { it }
        }.conflate().flowOn(Dispatchers.IO)
    }

    private data class FolderFlowConfig(
        val allowedDirs: Set<String>,
        val blockedDirs: Set<String>,
        val isFolderFilterActive: Boolean,
        val folderSource: FolderSource
    )

    override suspend fun deleteById(id: Long) {
        // 统一删除：清理 songs / favorites / lyrics / 关联并清理孤儿专辑/歌手
        musicDao.deleteSongExplicitly(id)
    }

    override suspend fun clearTelegramData() {
        // Delete all Telegram playlists from app playlists
        val allChannels = telegramDao.getAllChannels().first()
        allChannels.forEach { channel ->
            telegramRepository.deleteAppPlaylistForTelegramChannel(channel.chatId)
            telegramRepository.deleteAllTopicPlaylistsForChannel(channel.chatId)
        }

        musicDao.clearAllTelegramSongs()
        telegramDao.clearAll()
        // Clear all Telegram caches (TDLib files, embedded art, memory)
        telegramRepository.clearMemoryCache()
        telegramCacheManager.clearAllCache()
    }

    override suspend fun saveTelegramChannel(channel: TelegramChannelEntity) {
        telegramDao.insertChannel(channel)

        // Create or update the corresponding app playlist.
        // Forum channels use per-topic playlists (managed by replaceTelegramSongsForTopic),
        // so we skip the flat channel-level playlist when topics exist.
        try {
            val topics = withContext(Dispatchers.IO) {
                telegramDao.getTopicsByChannelOnce(channel.chatId)
            }
            if (topics.isEmpty()) {
                // Flat (non-forum) channel: create/update a single channel playlist
                val channelSongs = withContext(Dispatchers.IO) {
                    telegramDao.getSongsByChatId(channel.chatId)
                }
                telegramRepository.updateAppPlaylistForTelegramChannel(
                    channel.chatId,
                    channel.title,
                    channelSongs
                )
            }
            // Forum channels: topic playlists are managed by replaceTelegramSongsForTopic
        } catch (e: Exception) {
            Log.e("MusicRepo", "Failed to update app playlist for Telegram channel ${channel.chatId}", e)
        }

        // Trigger the unified-library sync now that the channel row exists. SyncWorker's
        // Telegram phase is gated on telegramDao.getAllChannels() being non-empty, so this
        // is the earliest moment the sync can succeed. KEEP (not REPLACE) ensures we never
        // cancel a heavier full/rebuild that might be running under the same unique name.
        requestTelegramUnifiedSync()
    }

    override fun getAllTelegramChannels(): Flow<List<TelegramChannelEntity>> {
        return telegramDao.getAllChannels()
    }

    override suspend fun deleteTelegramChannel(chatId: Long) {
        musicDao.clearTelegramSongsForChat(chatId)
        telegramDao.deleteSongsByChatId(chatId)
        telegramDao.deleteTopicsByChannel(chatId)     // NEW: remove topics
        telegramDao.deleteChannel(chatId)
        telegramRepository.deleteAppPlaylistForTelegramChannel(chatId)
        telegramRepository.deleteAllTopicPlaylistsForChannel(chatId)  // NEW: remove topic playlists
    }

    override suspend fun saveTelegramTopics(chatId: Long, topics: List<TelegramTopicEntity>) {
        telegramDao.insertTopics(topics)
    }

    override suspend fun replaceTopicsForChannel(
        chatId: Long,
        freshTopics: List<TelegramTopicEntity>
    ) {
        val existingTopics = telegramDao.getTopicsByChannelOnce(chatId)
        val freshThreadIds = freshTopics.map { it.threadId }.toSet()

        // Delete topics that are no longer returned by Telegram
        val removedTopics = existingTopics.filter { it.threadId !in freshThreadIds }
        for (removed in removedTopics) {
            // Delete their songs from the telegram_songs table
            telegramDao.deleteSongsByTopicId(chatId, removed.threadId)
            // Delete their songs from the main music DB
            musicDao.clearTelegramSongsForTopic(chatId, removed.threadId)
            // Delete their playlist from the app playlist store
            telegramRepository.deleteAppPlaylistForTopic(chatId, removed.threadId)
            // Delete the topic row itself
            telegramDao.deleteTopic(removed.id)
        }

        // Insert/update the fresh topic list
        if (freshTopics.isNotEmpty()) {
            telegramDao.insertTopics(freshTopics)
        }
    }

    override suspend fun getTopicsForChannel(chatId: Long): List<TelegramTopicEntity> {
        return telegramDao.getTopicsByChannelOnce(chatId)
    }
    override fun getAllTelegramTopics(): Flow<List<TelegramTopicEntity>> {
        return telegramDao.getAllTopics()
    }

    override suspend fun replaceTelegramSongsForTopic(
        chatId: Long,
        threadId: Long,
        topicName: String,
        songs: List<Song>
    ) {
        // Stamp each song entity with the threadId before inserting
        val entities = songs.mapNotNull { it.toTelegramEntityWithThread(threadId) }
            .filter { it.chatId == chatId }

        ensureTelegramDownloadSyncObserverStarted()
        telegramDao.deleteSongsByTopicId(chatId, threadId)
        if (entities.isNotEmpty()) {
            telegramDao.insertSongs(entities)
            telegramRepository.warmUpArtworkForSongs(entities)
        }

        // Create/update the per-topic app playlist
        telegramRepository.updateAppPlaylistForTopic(chatId, threadId, topicName, entities)

        // Best-effort sync trigger: if no worker is in flight yet, KEEP enqueues a fresh
        // incremental run that will catch the rows being committed during the topic
        // loop. This is the safety net for forum flows that fail mid-loop and never
        // reach the final saveTelegramChannel() call (the dashboard's syncForumChannel
        // path in particular — its only sync trigger is the end-of-flow channel save).
        // Subsequent topic insertions are no-ops here because the existing worker is
        // running; the calling VM's finally block ensures a follow-up sync runs
        // afterwards to pick up rows added past the worker's Telegram phase.
        requestTelegramUnifiedSync()
    }

    override suspend fun getSongIdsSorted(
        sortOption: SortOption,
        storageFilter: com.theveloper.pixelplay.data.model.StorageFilter
    ): List<Long> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getSongIdsSorted(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            sortOrder = sortOption.storageKey,
            filterMode = storageFilter.toFilterMode()
        )
    }

    override suspend fun getFavoriteSongIdsSorted(
        sortOption: SortOption,
        storageFilter: com.theveloper.pixelplay.data.model.StorageFilter
    ): List<Long> = withContext(Dispatchers.IO) {
        val filter = cachedDirFilter.value
        musicDao.getFavoriteSongIdsSorted(
            allowedParentDirs = filter.allowedParentDirs,
            applyDirectoryFilter = filter.applyFilter,
            sortOrder = sortOption.storageKey,
            filterMode = storageFilter.toFilterMode()
        )
    }

    override suspend fun getSongIdByContentUri(contentUri: String): Long? =
        withContext(Dispatchers.IO) {
            musicDao.getSongIdByContentUri(contentUri)
        }

    override fun requestTelegramUnifiedSync() {
        // KEEP — never disturb a full/rebuild sync that shares this unique work name.
        // If no worker is queued or running, this enqueues a fresh incremental run.
        // If one is already in flight, we let it complete; its Telegram phase reads
        // telegram_songs at run time and will pick up rows committed before then.
        androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
            com.theveloper.pixelplay.data.worker.SyncWorker.WORK_NAME,
            androidx.work.ExistingWorkPolicy.KEEP,
            com.theveloper.pixelplay.data.worker.SyncWorker.incrementalSyncWork()
        )
    }

    override suspend fun completeMetadataForSong(song: Song) {
        withContext(Dispatchers.IO) {
            metadataAutoCompleter.completeMetadataIfNeeded(song)
        }
    }

    override suspend fun completeMetadataForAllLocalSongs() {
        withContext(Dispatchers.IO) {
            val localSongs = getAllSongsOnce().filter { song ->
                !song.contentUriString.startsWith("telegram://") &&
                        !song.contentUriString.startsWith("netease://") &&
                        !song.contentUriString.startsWith("gdrive://") &&
                        !song.contentUriString.startsWith("qqmusic://") &&
                        !song.contentUriString.startsWith("navidrome://") &&
                        !song.contentUriString.startsWith("jellyfin://") &&
                        !song.contentUriString.startsWith("cloud://")
            }

            localSongs.forEach { song ->
                if (song.title.isBlank() || song.artist.isBlank() || song.album.isBlank() || song.albumArtUriString.isNullOrBlank()) {
                    metadataAutoCompleter.completeMetadataIfNeeded(song)
                }
            }
        }
    }
}
