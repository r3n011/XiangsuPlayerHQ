package com.theveloper.pixelplay.data.service.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.theveloper.pixelplay.MainActivity
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.ondevice.AiTaskCenter
import com.theveloper.pixelplay.data.ai.ondevice.AiTaskInfo
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * 端侧 AI 任务的前台服务：模型下载、人声分离期间挂一条进度通知，保证切到后台不被冻结。
 *
 * 自己不含业务逻辑，只跟随 [AiTaskCenter]：有任务就保持前台并刷新进度，清空就退出。
 * 写法与手表传输的 [com.theveloper.pixelplay.data.service.wear.WatchTransferForegroundService] 一致。
 */
@AndroidEntryPoint
class AiTaskService : Service() {

    @Inject lateinit var taskCenter: AiTaskCenter

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var hasStartedForeground = false

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        observeTasks()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 必须在系统给的 5 秒内进入前台，所以这里不等登记处，直接用当前快照起通知
        startInForeground(buildNotification(taskCenter.tasks.value.values.toList()))
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun observeTasks() {
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            taskCenter.tasks.collect { tasks ->
                if (tasks.isEmpty()) {
                    stopForegroundCompat()
                    stopSelf()
                    return@collect
                }
                notificationManager().notify(NOTIFICATION_ID, buildNotification(tasks.values.toList()))
            }
        }
    }

    private fun startInForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            hasStartedForeground = true
        } catch (error: Exception) {
            Timber.tag(TAG).e(error, "端侧 AI 前台服务启动失败")
            stopSelf()
        }
    }

    private fun stopForegroundCompat() {
        if (!hasStartedForeground) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        hasStartedForeground = false
    }

    private fun buildNotification(tasks: List<AiTaskInfo>): Notification {
        // 单任务显示它自己的进度；多任务合并成一行汇总
        val single = tasks.singleOrNull()
        val title = single?.title ?: getString(R.string.ai_task_multiple, tasks.size)
        val text = single?.text
            ?: tasks.joinToString(" · ") { it.title }
        val progress = single?.progress ?: tasks.mapNotNull { it.progress.takeIf { p -> p >= 0f } }
            .takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: -1f
        val percent = (progress * 100).toInt().coerceIn(0, 100)

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.monochrome_player)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(createOpenAppPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(100, percent, progress < 0f)
            .build()
    }

    private fun createOpenAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            setPackage(packageName)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.ai_task_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.ai_task_channel_desc)
            setShowBadge(false)
        }
        notificationManager().createNotificationChannel(channel)
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        private const val TAG = "AiTaskService"
        private const val NOTIFICATION_CHANNEL_ID = "pixelplay_ai_tasks"
        private const val NOTIFICATION_ID = 1019

        fun start(context: Context) {
            val intent = Intent(context, AiTaskService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { error ->
                Timber.tag(TAG).w(error, "端侧 AI 前台服务启动请求失败")
            }
        }
    }
}
