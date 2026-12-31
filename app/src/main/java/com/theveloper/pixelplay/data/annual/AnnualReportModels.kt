package com.theveloper.pixelplay.data.annual

import kotlinx.serialization.Serializable

/**
 * 年度报告注入 HTML 的 JSON（字段与 iOS AnnualReportModels.swift、
 * 05_设计宣发与合规/年度报告与Banner/03-数据模型与接口规范.md 完全一致）。
 */
@Serializable
data class AnnualReportPayload(
    val schema: Int = 1,
    val year: Int,
    val generatedAt: String,
    val totalHours: Double = 0.0,
    val totalPlays: Int = 0,
    val uniqueSongs: Int = 0,
    val uniqueArtists: Int = 0,
    val uniqueAlbums: Int = 0,
    val activeDays: Int = 0,
    val totalDays: Int = 0,
    val firstPlay: AnnualReportEvent? = null,
    val lastPlay: AnnualReportEvent? = null,
    val longestStreakDays: Int = 0,
    val topSong: AnnualReportTopSong? = null,
    val topSongs: List<AnnualReportTopSong> = emptyList(),
    val topArtists: List<AnnualReportTopArtist> = emptyList(),
    val topAlbum: String = "",
    val topAlbums: List<AnnualReportTopAlbum> = emptyList(),
    val peakHour: Int = 0,
    val nightShare: Double = 0.0,
    val latestTime: String = "--:--",
    val latestSong: String = "",
    val keywords: List<String> = emptyList(),
    val loopCount: Int = 0,
    val loopSong: String = "",
    val loopArtist: String = "",
    val unfinishedCount: Int = 0,
    val unfinishedPercent: Int = 0,
    val fullyListenedSongs: Int = 0,
    val maxWeek: Int = 0,
    val maxWeekPlays: Int = 0,
    val silenceDays: Int = 0,
    val medals: List<AnnualReportMedal> = emptyList(),
    val seasons: List<AnnualReportSeason> = emptyList(),
    val monthly: List<Int> = List(12) { 0 },
    val hours: List<Int> = List(24) { 0 },
    val weekly: List<Int> = List(53) { 0 },
    val nightHours: List<Int> = List(24) { 0 },
    val treeStats: AnnualReportTreeStats = AnnualReportTreeStats(),
    val treeNote: String = "",
    val ai: AnnualReportAI? = null
)

@Serializable
data class AnnualReportEvent(
    val date: String,
    val song: String,
    val artist: String
)

@Serializable
data class AnnualReportTopSong(
    val songId: String,
    val title: String,
    val subtitle: String,
    val artist: String,
    val artworkUrl: String,
    val plays: Int,
    val maxDayPlays: Int,
    val maxDayDate: String,
    val playDays: Int = 1
)

@Serializable
data class AnnualReportTopArtist(
    val name: String,
    val plays: Int,
    val hours: Double,
    val artworkUrl: String = "",
    val playDays: Int = 1
)

@Serializable
data class AnnualReportTopAlbum(
    val album: String,
    val artist: String,
    val artworkUrl: String,
    val plays: Int,
    val hours: Double,
    val playDays: Int = 1
)

@Serializable
data class AnnualReportMedal(
    val value: String,
    val label: String
)

@Serializable
data class AnnualReportSeason(
    val name: String,
    val song: String,
    val artist: String,
    val plays: Int
)

@Serializable
data class AnnualReportTreeStats(
    val hours: Double = 0.0,
    val plays: Int = 0,
    val songs: Int = 0,
    val artists: Int = 0,
    val days: Int = 0,
    val nightShare: Double = 0.0,
    val late: Int = 0,
    val months: Int = 0
)

@Serializable
data class AnnualReportAI(
    val headline: String,
    val summary: String,
    val keywords: List<String>,
    val palette: AnnualReportPalette,
    val canopyBoost: Double,
    val seed: Int,
    val songMoods: List<AnnualReportSongMood>
)

@Serializable
data class AnnualReportPalette(
    val bark: String,
    val leafWarm: String,
    val leafCool: String,
    val accent: String,
    val glow: String
)

@Serializable
data class AnnualReportSongMood(
    val songId: String,
    val title: String,
    val artist: String,
    val emotion: String,
    val themes: List<String>,
    val color: String,
    val energy: Double,
    val imagery: String
)

/** 供 AI 歌词/情绪分析使用的歌曲引用（与 iOS AnnualReportSongRef 对齐，不进 HTML） */
data class AnnualReportSongRef(
    val songId: String,
    val title: String,
    val artist: String,
    val album: String,
    val plays: Int,
    val seconds: Double
)

/** 引擎输入：一条播放记录（与 iOS AnnualReportRecord 对齐） */
data class AnnualReportRecord(
    val songId: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val durationSeconds: Double,
    val playedSeconds: Double,
    val playedAtMillis: Long,
    val completed: Boolean
)
