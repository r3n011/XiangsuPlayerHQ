package com.theveloper.pixelplay.data.soulseek

sealed interface SoulseekConnectionState {
    data object Disconnected : SoulseekConnectionState
    data object Connecting : SoulseekConnectionState
    data class Connected(val username: String) : SoulseekConnectionState
    data class Error(val message: String) : SoulseekConnectionState
}

enum class SoulseekFormatFilter { ALL, LOSSLESS, HIGH_BITRATE }

enum class SoulseekSortOrder { AVAILABILITY, SPEED, QUALITY, SIZE }

data class SoulseekSearchResult(
    val id: String,
    val username: String,
    val filename: String,
    val displayName: String,
    val folderName: String,
    val fullFolderPath: String,
    val extension: String,
    val sizeBytes: Long,
    val bitrateKbps: Int = 0,
    val durationSec: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val hasFreeSlot: Boolean = false,
    val uploadSpeedBytesPerSec: Long = 0L,
    val queueLength: Int = 0,
) {
    val isLossless: Boolean get() = extension in LOSSLESS_EXTENSIONS

    /** 无损优先；有 320k 以上码率也算高质量。 */
    val isHighQuality: Boolean get() = isLossless || bitrateKbps >= 320

    val qualityBadge: String
        get() = buildString {
            append(extension.uppercase().ifBlank { "AUDIO" })
            if (bitDepth > 0 && sampleRateHz > 0) {
                val khz = if (sampleRateHz % 1000 == 0) {
                    "${sampleRateHz / 1000}"
                } else {
                    String.format("%.1f", sampleRateHz / 1000.0)
                }
                append(" • ${bitDepth}bit/${khz}kHz")
            } else if (bitrateKbps > 0) {
                append(" • $bitrateKbps kbps")
            }
        }

    val formattedSize: String get() = formatBytes(sizeBytes)

    /** 从 "Artist - Title.flac" 解析标题/歌手；解析失败时退回文件名。 */
    fun parsedTitle(): String {
        val base = displayName.substringBeforeLast('.').trim()
        val dash = base.indexOf(" - ")
        return if (dash > 0) base.substring(dash + 3).trim().ifBlank { base } else base
    }

    fun parsedArtist(): String {
        val base = displayName.substringBeforeLast('.').trim()
        val dash = base.indexOf(" - ")
        return if (dash > 0) base.substring(0, dash).trim() else ""
    }

    companion object {
        val LOSSLESS_EXTENSIONS = setOf("flac", "wav", "alac", "aiff", "aif", "wv", "ape", "dsf", "dff")
        val AUDIO_EXTENSIONS = LOSSLESS_EXTENSIONS + setOf("mp3", "m4a", "aac", "ogg", "opus", "wma")

        fun formatBytes(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) String.format("%.1f MB", mb)
            else String.format("%.0f KB", (bytes / 1024.0).coerceAtLeast(1.0))
        }

        fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return ""
            val mbps = bytesPerSec / (1024.0 * 1024.0)
            return if (mbps >= 1.0) String.format("%.1f MB/s", mbps)
            else String.format("%.0f KB/s", (bytesPerSec / 1024.0).coerceAtLeast(1.0))
        }
    }
}

enum class SoulseekStreamStatus { QUEUED, CONNECTING, STREAMING, COMPLETED, FAILED }

data class SoulseekStreamState(
    val status: SoulseekStreamStatus = SoulseekStreamStatus.QUEUED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val queuePlace: Int = 0,
    val errorMessage: String? = null,
) {
    val progress: Float
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}
