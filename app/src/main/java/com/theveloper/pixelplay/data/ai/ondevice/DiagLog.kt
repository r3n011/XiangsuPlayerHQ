package com.theveloper.pixelplay.data.ai.ondevice

import com.theveloper.pixelplay.PixelPlayApplication
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 端侧 AI / 歌词排障用的诊断日志：追加写到应用外部文件目录
 * （`Android/data/<包名>/files/diag.log`），adb 可以直接 `cat` 出来看。
 *
 * release 包会裁掉 Timber / android.util.Log，这里用文件留痕，方便定位真机上的问题。
 * 单文件上限 512KB，超出后轮换成 diag.1.log。
 */
object DiagLog {

    private const val TAG = "DiagLog"
    private const val FILE_NAME = "diag.log"
    private const val MAX_BYTES = 512L * 1024

    @Volatile
    private var logFile: File? = null

    fun log(tag: String, message: String) {
        val file = ensureFile() ?: return
        runCatching {
            val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            synchronized(this) {
                if (file.length() > MAX_BYTES) {
                    val old = File(file.parentFile, "diag.1.log")
                    old.delete()
                    file.renameTo(old)
                    logFile = File(file.parentFile, FILE_NAME)
                }
                (logFile ?: file).appendText("$time [$tag] $message\n")
            }
        }
    }

    private fun ensureFile(): File? {
        logFile?.let { return it }
        return runCatching {
            val dir = PixelPlayApplication.appContext().getExternalFilesDir(null) ?: return null
            val file = File(dir, FILE_NAME)
            logFile = file
            file
        }.getOrNull()
    }

    /** 当前日志文件（可能尚未创建）；给日志查看页分享 / 导出用 */
    fun currentFile(): File? = ensureFile()?.takeIf { it.exists() }

    fun rotatedFile(): File? = ensureFile()?.let { File(it.parentFile, "diag.1.log") }?.takeIf { it.exists() }

    fun totalBytes(): Long = (currentFile()?.length() ?: 0L) + (rotatedFile()?.length() ?: 0L)

    /** 读取日志文本（旧轮转文件在前 + 当前文件，截取最近 [maxChars] 个字符） */
    fun readText(maxChars: Int = 200_000): String {
        return runCatching {
            val old = rotatedFile()?.readText().orEmpty()
            val cur = currentFile()?.readText().orEmpty()
            (old + cur).takeLast(maxChars)
        }.getOrDefault("")
    }

    /** 清空日志（当前 + 轮转文件） */
    fun clear() {
        runCatching { currentFile()?.delete() }
        runCatching { rotatedFile()?.delete() }
        runCatching { ensureFile()?.let { File(it.parentFile, FILE_NAME).delete() } }
    }
}
