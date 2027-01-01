package com.theveloper.pixelplay.utils

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.theveloper.pixelplay.R
import java.util.Locale

/**
 * 彩蛋：播放《Never Gonna Give You Up》时，以「像素安全卫士」的名义提醒用户
 * 可能正在遭受诈骗，并附上 B 站索尼音乐官方 MV。
 */
object RickRollEasterEgg {
    const val BILIBILI_MV_URL = "https://www.bilibili.com/video/BV1GJ411x7h7"

    private const val CHANNEL_ID = "pixel_guard_rickroll"
    private const val NOTIFICATION_ID = 0x5249434B

    private val punctuationRegex = Regex("[\\p{P}\\p{S}]+")
    private val whitespaceRegex = Regex("\\s+")

    /** 判断当前媒体元数据是否为目标歌曲（容忍版本后缀 / 标点 / 中英文歌手写法）。 */
    fun isRickRoll(title: String?, artist: String?): Boolean {
        val normalizedTitle = normalize(title)
        if (!normalizedTitle.contains("never gonna give you up")) return false
        val normalizedArtist = normalize(artist)
        if (normalizedArtist.isBlank()) return true
        return normalizedArtist.contains("rick astley") ||
            normalizedTitle.contains("rick astley") ||
            normalizedArtist.contains("索尼音乐") ||
            normalizedArtist.contains("sony music")
    }

    private fun normalize(value: String?): String =
        value.orEmpty()
            .lowercase(Locale.ROOT)
            .replace(punctuationRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()

    /** 发送（或更新）彩蛋通知。通知权限不可用时静默失败，不影响播放。 */
    fun notify(context: Context) {
        val appContext = context.applicationContext
        ensureChannel(appContext)

        val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(BILIBILI_MV_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val contentIntent = PendingIntent.getActivity(
            appContext,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = appContext.getString(R.string.easter_egg_rickroll_title)
        val contentText = appContext.getString(R.string.easter_egg_rickroll_text)
        val bigText = appContext.getString(R.string.easter_egg_rickroll_big_text)
        val actionText = appContext.getString(R.string.easter_egg_rickroll_action)

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.monochrome_player)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .addAction(0, actionText, contentIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.easter_egg_rickroll_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.easter_egg_rickroll_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }
}
