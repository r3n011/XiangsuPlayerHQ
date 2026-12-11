package com.theveloper.pixelplay.di

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.theveloper.pixelplay.data.backup.format.BackupFormatDetector
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.module.AiModuleHandler
import com.theveloper.pixelplay.data.backup.module.AnnualReportModuleHandler
import com.theveloper.pixelplay.data.backup.module.AppStateModuleHandler
import com.theveloper.pixelplay.data.backup.module.ArrayModuleHandler
import com.theveloper.pixelplay.data.backup.module.AssetsModuleHandler
import com.theveloper.pixelplay.data.backup.module.BackupModuleHandler
import com.theveloper.pixelplay.data.backup.module.BitModuleHandler
import com.theveloper.pixelplay.data.backup.module.CredentialsModuleHandler
import com.theveloper.pixelplay.data.backup.module.FavoritesModuleHandler
import com.theveloper.pixelplay.data.backup.module.IntegrationsModuleHandler
import com.theveloper.pixelplay.data.backup.module.LibraryModuleHandler
import com.theveloper.pixelplay.data.backup.module.ListeningStatsModuleHandler
import com.theveloper.pixelplay.data.backup.module.LyricsModuleHandler
import com.theveloper.pixelplay.data.backup.module.PlaybackHistoryModuleHandler
import com.theveloper.pixelplay.data.backup.module.PlaylistsModuleHandler
import com.theveloper.pixelplay.data.backup.module.PluginsModuleHandler
import com.theveloper.pixelplay.data.backup.module.ResearchModuleHandler
import com.theveloper.pixelplay.data.backup.module.SearchHistoryModuleHandler
import com.theveloper.pixelplay.data.backup.module.SettingsModuleHandler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object BackupModule {

    @Provides
    @Singleton
    @BackupGson
    fun provideBackupGson(): Gson {
        return GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .create()
    }

    @Provides
    @Singleton
    fun provideBackupFormatDetector(): BackupFormatDetector {
        return BackupFormatDetector()
    }

    @Provides
    @Singleton
    fun provideModuleHandlers(
        library: LibraryModuleHandler,
        playlists: PlaylistsModuleHandler,
        favorites: FavoritesModuleHandler,
        playbackHistory: PlaybackHistoryModuleHandler,
        listeningStats: ListeningStatsModuleHandler,
        lyrics: LyricsModuleHandler,
        searchHistory: SearchHistoryModuleHandler,
        settings: SettingsModuleHandler,
        ai: AiModuleHandler,
        bit: BitModuleHandler,
        research: ResearchModuleHandler,
        integrations: IntegrationsModuleHandler,
        plugins: PluginsModuleHandler,
        assets: AssetsModuleHandler,
        annualReport: AnnualReportModuleHandler,
        array: ArrayModuleHandler,
        appState: AppStateModuleHandler,
        credentials: CredentialsModuleHandler
    ): Map<BackupSection, BackupModuleHandler> {
        return mapOf(
            BackupSection.LIBRARY to library,
            BackupSection.PLAYLISTS to playlists,
            BackupSection.FAVORITES to favorites,
            BackupSection.PLAYBACK_HISTORY to playbackHistory,
            BackupSection.LISTENING_STATS to listeningStats,
            BackupSection.LYRICS to lyrics,
            BackupSection.SEARCH_HISTORY to searchHistory,
            BackupSection.SETTINGS to settings,
            BackupSection.AI to ai,
            BackupSection.BIT to bit,
            BackupSection.RESEARCH to research,
            BackupSection.INTEGRATIONS to integrations,
            BackupSection.PLUGINS to plugins,
            BackupSection.ASSETS to assets,
            BackupSection.ANNUAL_REPORT to annualReport,
            BackupSection.ARRAY to array,
            BackupSection.APP_STATE to appState,
            BackupSection.CREDENTIALS to credentials
        )
    }
}
