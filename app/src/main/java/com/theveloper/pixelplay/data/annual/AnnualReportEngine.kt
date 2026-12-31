package com.theveloper.pixelplay.data.annual

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 从本地播放记录计算年度报告。口径与 iOS AnnualReportEngine.swift 保持一致，
 * 不依赖具体存储层，输入为 [AnnualReportRecord]。
 */
object AnnualReportEngine {

    private data class SongAgg(
        var title: String,
        var artist: String,
        var album: String,
        var artworkUrl: String,
        var plays: Int = 0,
        var seconds: Double = 0.0,
        val days: MutableSet<Long> = HashSet()
    )

    private data class ArtistAgg(
        val name: String,
        var plays: Int = 0,
        var seconds: Double = 0.0,
        var artworkUrl: String = "",
        val days: MutableSet<Long> = HashSet()
    )

    private data class AlbumAgg(
        val album: String,
        val artist: String,
        var artworkUrl: String,
        var plays: Int = 0,
        var seconds: Double = 0.0,
        val days: MutableSet<Long> = HashSet()
    )

    private val dayFormatter = DateTimeFormatter.ofPattern("MM.dd", Locale.US)
    private val timeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.US)

    private val seasonDefs: List<Pair<String, Set<Int>>> = listOf(
        "春" to setOf(3, 4, 5),
        "夏" to setOf(6, 7, 8),
        "秋" to setOf(9, 10, 11),
        "冬" to setOf(12, 1, 2)
    )

    fun build(
        records: List<AnnualReportRecord>,
        year: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AnnualReportPayload {
        fun zoned(millis: Long): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(zoneId)

        val sorted = records
            .filter { zoned(it.playedAtMillis).year == year }
            .sortedBy { it.playedAtMillis }
        if (sorted.isEmpty()) return emptyPayload(year)

        val songs = HashMap<String, SongAgg>()
        val artists = HashMap<String, ArtistAgg>()
        val albums = HashMap<String, AlbumAgg>()
        val monthly = IntArray(12)
        val hours = IntArray(24)
        val weekly = IntArray(53)
        val nightHours = IntArray(24)
        val days = HashSet<Long>()
        val months = HashSet<Int>()
        val songDayCounts = HashMap<String, HashMap<Long, Int>>()
        val incompleteSongIds = HashSet<String>()
        var totalSeconds = 0.0
        var completedCount = 0
        var nightCount = 0
        var lateCount = 0

        for (record in sorted) {
            val z = zoned(record.playedAtMillis)
            totalSeconds += record.playedSeconds
            if (record.completed) completedCount++ else incompleteSongIds.add(record.songId)

            val dayKey = z.toLocalDate().toEpochDay()
            days.add(dayKey)
            val dayCounts = songDayCounts.getOrPut(record.songId) { HashMap() }
            dayCounts[dayKey] = (dayCounts[dayKey] ?: 0) + 1

            val month = z.monthValue
            val hour = z.hour
            val week = z.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
            months.add(month)
            monthly[(month - 1).coerceIn(0, 11)]++
            hours[hour.coerceIn(0, 23)]++
            weekly[(week - 1).coerceIn(0, 52)]++
            if (hour < 6) {
                nightHours[hour.coerceIn(0, 23)]++
                lateCount++
            }
            if (hour >= 22 || hour < 6) nightCount++

            val key = if (record.songId.isEmpty()) "${record.title}|${record.artist}" else record.songId
            val song = songs.getOrPut(key) {
                SongAgg(record.title, record.artist, record.album, record.artworkUrl)
            }
            song.plays++
            song.seconds += record.playedSeconds
            song.days.add(dayKey)
            if (song.title.isEmpty()) song.title = record.title
            if (song.artist.isEmpty()) song.artist = record.artist
            if (song.album.isEmpty()) song.album = record.album
            if (song.artworkUrl.isEmpty()) song.artworkUrl = record.artworkUrl

            val artistKey = record.artist.ifEmpty { "未知歌手" }
            val artist = artists.getOrPut(artistKey) {
                ArtistAgg(artistKey, artworkUrl = record.artworkUrl)
            }
            artist.plays++
            artist.seconds += record.playedSeconds
            artist.days.add(dayKey)
            if (artist.artworkUrl.isEmpty()) artist.artworkUrl = record.artworkUrl

            if (record.album.isNotEmpty()) {
                val albumKey = record.album
                val album = albums.getOrPut(albumKey) {
                    AlbumAgg(albumKey, record.artist, record.artworkUrl)
                }
                album.plays++
                album.seconds += record.playedSeconds
                album.days.add(dayKey)
                if (album.artworkUrl.isEmpty()) album.artworkUrl = record.artworkUrl
            }
        }

        val totalPlays = sorted.size
        val totalHours = round1(totalSeconds / 3600.0)
        val uniqueSongs = songs.size
        val uniqueArtists = artists.size
        val uniqueAlbums = albums.size

        val topSongs = songs.entries.sortedWith(
            compareByDescending<Map.Entry<String, SongAgg>> { it.value.seconds }
                .thenByDescending { it.value.plays }
                .thenBy { it.value.title }
        )
        val topArtists = artists.values.sortedWith(
            compareByDescending<ArtistAgg> { it.seconds }
                .thenByDescending { it.plays }
                .thenBy { it.name }
        )
        val topAlbums = albums.values.sortedWith(
            compareByDescending<AlbumAgg> { it.seconds }
                .thenByDescending { it.plays }
                .thenBy { it.album }
        )

        val first = sorted.first()
        val last = sorted.last()
        val activeDays = days.size
        val totalDays = max(
            1,
            (zoned(last.playedAtMillis).toLocalDate().toEpochDay() -
                zoned(first.playedAtMillis).toLocalDate().toEpochDay() + 1).toInt()
        )
        val sortedDays = days.sorted()
        val longestStreak = longestStreak(sortedDays)

        val maxWeekPlays = weekly.maxOrNull() ?: 0
        val maxWeek = (weekly.indexOfFirst { it == maxWeekPlays }.takeIf { it >= 0 } ?: 0) + 1

        val topSongEntry = topSongs.firstOrNull()
        val topSongKey = topSongEntry?.key ?: ""
        val topSongDay = songDayCounts[topSongKey]?.maxByOrNull { it.value }
        val topSongMaxDayPlays = topSongDay?.value ?: (topSongEntry?.value?.plays ?: 0)
        val topSongMaxDayDate = topSongDay?.let { dayLabel(it.key) } ?: ""

        fun topSongOf(entry: Map.Entry<String, SongAgg>): AnnualReportTopSong {
            val songTopDay = songDayCounts[entry.key]?.maxByOrNull { it.value }
            val isTop = entry.key == topSongKey
            return AnnualReportTopSong(
                songId = entry.key,
                title = entry.value.title,
                subtitle = entry.value.album,
                artist = entry.value.artist,
                artworkUrl = entry.value.artworkUrl,
                plays = entry.value.plays,
                maxDayPlays = if (isTop) topSongMaxDayPlays else (songTopDay?.value ?: entry.value.plays),
                maxDayDate = if (isTop) topSongMaxDayDate else (songTopDay?.let { dayLabel(it.key) } ?: ""),
                playDays = entry.value.days.size.coerceAtLeast(1)
            )
        }
        val topSongPayload = topSongEntry?.let { topSongOf(it) }
        val topSongPayloads = topSongs.take(10).map { topSongOf(it) }
        val topArtistPayload = topArtists.take(10).map {
            AnnualReportTopArtist(
                name = it.name,
                plays = it.plays,
                hours = round1(it.seconds / 3600.0),
                artworkUrl = it.artworkUrl,
                playDays = it.days.size.coerceAtLeast(1)
            )
        }
        val topAlbumPayloads = topAlbums.take(10).map {
            AnnualReportTopAlbum(
                album = it.album,
                artist = it.artist,
                artworkUrl = it.artworkUrl,
                plays = it.plays,
                hours = round1(it.seconds / 3600.0),
                playDays = it.days.size.coerceAtLeast(1)
            )
        }

        val peakHour = hours.indices.maxByOrNull { hours[it] } ?: 0
        val nightShare = if (totalPlays > 0) round3(nightCount.toDouble() / totalPlays) else 0.0
        val latestRecord = sorted.maxByOrNull { zoned(it.playedAtMillis).hour } ?: last

        val seasons = seasonPayload(sorted, zoneId)
        val keywords = buildKeywords(
            topSong = topSongPayload,
            topArtist = topArtistPayload.firstOrNull(),
            peakHour = peakHour,
            completionRate = if (totalPlays > 0) completedCount.toDouble() / totalPlays else 0.0,
            seasons = seasons
        )

        val unfinishedCount = totalPlays - completedCount
        val unfinishedPercent = if (totalPlays > 0) {
            (unfinishedCount.toDouble() / totalPlays * 100).roundToInt()
        } else 0
        val fullyListenedSongs = max(0, uniqueSongs - incompleteSongIds.size)

        return AnnualReportPayload(
            year = year,
            generatedAt = Instant.now().toString(),
            totalHours = totalHours,
            totalPlays = totalPlays,
            uniqueSongs = uniqueSongs,
            uniqueArtists = uniqueArtists,
            uniqueAlbums = uniqueAlbums,
            activeDays = activeDays,
            totalDays = totalDays,
            firstPlay = AnnualReportEvent(dayLabel(first.playedAtMillis, zoneId), first.title, first.artist),
            lastPlay = AnnualReportEvent(dayLabel(last.playedAtMillis, zoneId), last.title, last.artist),
            longestStreakDays = longestStreak,
            topSong = topSongPayload,
            topSongs = topSongPayloads,
            topArtists = topArtistPayload,
            topAlbum = topAlbums.firstOrNull()?.album ?: "",
            topAlbums = topAlbumPayloads,
            peakHour = peakHour,
            nightShare = nightShare,
            latestTime = timeLabel(latestRecord.playedAtMillis, zoneId),
            latestSong = latestRecord.title,
            keywords = keywords,
            loopCount = topSongPayload?.plays ?: 0,
            loopSong = topSongPayload?.title ?: "",
            loopArtist = topSongPayload?.artist ?: "",
            unfinishedCount = unfinishedCount,
            unfinishedPercent = unfinishedPercent,
            fullyListenedSongs = fullyListenedSongs,
            maxWeek = maxWeek,
            maxWeekPlays = maxWeekPlays,
            silenceDays = maxSilenceDays(sortedDays),
            medals = listOf(
                AnnualReportMedal(timeLabel(latestRecord.playedAtMillis, zoneId), "最晚的一次"),
                AnnualReportMedal(topSongMaxDayPlays.toString(), "一天循环"),
                AnnualReportMedal(maxWeekPlays.toString(), "最响的一周")
            ),
            seasons = seasons,
            monthly = monthly.toList(),
            hours = hours.toList(),
            weekly = weekly.toList(),
            nightHours = nightHours.toList(),
            treeStats = AnnualReportTreeStats(
                hours = totalHours,
                plays = totalPlays,
                songs = uniqueSongs,
                artists = uniqueArtists,
                days = activeDays,
                nightShare = nightShare,
                late = lateCount,
                months = months.size
            ),
            treeNote = "这棵树按你的 ${formatHours(totalHours)} 小时、$uniqueSongs 首歌长成。",
            ai = null
        )
    }

    private fun seasonPayload(records: List<AnnualReportRecord>, zoneId: ZoneId): List<AnnualReportSeason> {
        return seasonDefs.map { (name, months) ->
            val subset = records.filter {
                Instant.ofEpochMilli(it.playedAtMillis).atZone(zoneId).monthValue in months
            }
            if (subset.isEmpty()) {
                return@map AnnualReportSeason(name, "—", "还没有记录", 0)
            }
            val counts = HashMap<String, Triple<String, String, Int>>()
            for (record in subset) {
                val key = if (record.songId.isEmpty()) "${record.title}|${record.artist}" else record.songId
                val item = counts[key] ?: Triple(record.title, record.artist, 0)
                counts[key] = Triple(item.first, item.second, item.third + 1)
            }
            val top = counts.values.maxByOrNull { it.third }
            AnnualReportSeason(name, top?.first ?: "—", top?.second ?: "还没有记录", top?.third ?: 0)
        }
    }

    private fun buildKeywords(
        topSong: AnnualReportTopSong?,
        topArtist: AnnualReportTopArtist?,
        peakHour: Int,
        completionRate: Double,
        seasons: List<AnnualReportSeason>
    ): List<String> {
        val words = ArrayList<String>()
        fun add(word: String) {
            val value = word.trim()
            if (value.isNotEmpty() && !words.contains(value)) words.add(value)
        }
        topSong?.let { add(it.title) }
        add("凌晨${peakHour}点")
        topArtist?.let { add(it.name) }
        if ((topSong?.plays ?: 0) >= 20) add("单曲循环")
        if (completionRate >= 0.7) add("完整听完") else add("未听完")
        seasons.filter { it.plays > 0 }.forEach { add(it.song) }
        return words.take(6)
    }

    private fun longestStreak(sortedDays: List<Long>): Int {
        if (sortedDays.isEmpty()) return 0
        var longest = 1
        var current = 1
        for (index in 1 until sortedDays.size) {
            val diff = sortedDays[index] - sortedDays[index - 1]
            if (diff == 1L) {
                current++
                longest = max(longest, current)
            } else if (diff > 1L) {
                current = 1
            }
        }
        return longest
    }

    private fun maxSilenceDays(sortedDays: List<Long>): Int {
        if (sortedDays.size <= 1) return 0
        var longest = 0
        for (index in 1 until sortedDays.size) {
            val diff = sortedDays[index] - sortedDays[index - 1]
            longest = max(longest, (diff - 1).toInt())
        }
        return longest
    }

    private fun emptyPayload(year: Int): AnnualReportPayload {
        return AnnualReportPayload(
            year = year,
            generatedAt = Instant.now().toString(),
            seasons = seasonDefs.map { AnnualReportSeason(it.first, "—", "还没有记录", 0) },
            treeNote = "再听听，年底再来看看。"
        )
    }

    private fun dayLabel(millis: Long, zoneId: ZoneId): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(dayFormatter)

    private fun dayLabel(epochDay: Long): String =
        java.time.LocalDate.ofEpochDay(epochDay).format(dayFormatter)

    private fun timeLabel(millis: Long, zoneId: ZoneId): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(timeFormatter)

    private fun round1(value: Double): Double = (value * 10).roundToInt() / 10.0

    private fun round3(value: Double): Double = (value * 1000).roundToInt() / 1000.0

    private fun formatHours(value: Double): String {
        if (value >= 100 || value == value.roundToInt().toDouble()) {
            return value.roundToInt().toString()
        }
        return String.format(Locale.US, "%.1f", value)
    }
}
