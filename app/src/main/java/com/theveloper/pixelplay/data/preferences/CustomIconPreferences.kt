package com.theveloper.pixelplay.data.preferences

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 自定义桌面快捷方式图标的偏好与图片存储。
 *
 * 只影响通过 `CustomIconShortcut` 创建的桌面快捷方式：Android 不允许运行时替换
 * 应用列表里的启动图标，所以这里不、也无法改动 launcher icon 本身。
 */
@Singleton
class CustomIconPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
) {
    data class Settings(
        val enabled: Boolean = false,
        val backgroundPath: String? = null,
        val logoEnabled: Boolean = false,
        val gradientEnabled: Boolean = false,
        val solidColor: Int = DEFAULT_SOLID,
        val gradientStart: Int = DEFAULT_GRADIENT_START,
        val gradientEnd: Int = DEFAULT_GRADIENT_END,
        val foregroundPath: String? = null,
        val logoScale: Float = 0.62f,
        val iconShape: String = "rounded",
    ) {
        val hasBackground: Boolean get() = !backgroundPath.isNullOrBlank()
        val hasForeground: Boolean get() = !foregroundPath.isNullOrBlank()
    }

    companion object {
        const val DEFAULT_SOLID = 0xFFFFFFFF.toInt()
        const val DEFAULT_GRADIENT_START = 0xFFFF8A3D.toInt()
        const val DEFAULT_GRADIENT_END = 0xFFFF3D77.toInt()

        private const val BACKGROUND_DIR = "custom_icon"
        private const val BACKGROUND_SIZE = 1024

        private val KEY_ENABLED = booleanPreferencesKey("custom_icon_enabled")
        private val KEY_BACKGROUND = stringPreferencesKey("custom_icon_background_path")
        private val KEY_LOGO_ENABLED = booleanPreferencesKey("custom_icon_logo_enabled")
        private val KEY_GRADIENT_ENABLED = booleanPreferencesKey("custom_icon_gradient_enabled")
        private val KEY_SOLID = intPreferencesKey("custom_icon_solid_color")
        private val KEY_GRADIENT_START = intPreferencesKey("custom_icon_gradient_start")
        private val KEY_GRADIENT_END = intPreferencesKey("custom_icon_gradient_end")
        private val KEY_FOREGROUND = stringPreferencesKey("custom_icon_foreground_path")
        private val KEY_LOGO_SCALE = floatPreferencesKey("custom_icon_logo_scale")
        private val KEY_ICON_SHAPE = stringPreferencesKey("custom_icon_shape")
    }

    val settings: StateFlow<Settings> = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs ->
            Settings(
                enabled = prefs[KEY_ENABLED] ?: false,
                backgroundPath = prefs[KEY_BACKGROUND]?.takeIf { File(it).isFile },
                logoEnabled = prefs[KEY_LOGO_ENABLED] ?: false,
                gradientEnabled = prefs[KEY_GRADIENT_ENABLED] ?: false,
                solidColor = prefs[KEY_SOLID] ?: DEFAULT_SOLID,
                gradientStart = prefs[KEY_GRADIENT_START] ?: DEFAULT_GRADIENT_START,
                gradientEnd = prefs[KEY_GRADIENT_END] ?: DEFAULT_GRADIENT_END,
                foregroundPath = prefs[KEY_FOREGROUND]?.takeIf { File(it).isFile },
                logoScale = (prefs[KEY_LOGO_SCALE] ?: 0.62f).coerceIn(0.25f, 0.92f),
                iconShape = prefs[KEY_ICON_SHAPE] ?: "rounded",
            )
        }
        .stateIn(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO),
            SharingStarted.Eagerly,
            Settings(),
        )

    suspend fun setEnabled(enabled: Boolean) = dataStore.edit { it[KEY_ENABLED] = enabled }

    suspend fun setLogoEnabled(enabled: Boolean) = dataStore.edit { it[KEY_LOGO_ENABLED] = enabled }

    suspend fun setGradientEnabled(enabled: Boolean) = dataStore.edit { it[KEY_GRADIENT_ENABLED] = enabled }

    suspend fun setSolidColor(color: Int) = dataStore.edit { it[KEY_SOLID] = color }

    suspend fun setGradient(start: Int, end: Int) = dataStore.edit { prefs ->
        prefs[KEY_GRADIENT_START] = start
        prefs[KEY_GRADIENT_END] = end
    }

    suspend fun setLogoScale(scale: Float) = dataStore.edit {
        it[KEY_LOGO_SCALE] = scale.coerceIn(0.25f, 0.92f)
    }

    suspend fun setIconShape(shape: String) = dataStore.edit {
        it[KEY_ICON_SHAPE] = if (shape == "circle") "circle" else "rounded"
    }

    fun backgroundFile(path: String?): File? {
        if (path.isNullOrBlank()) return null
        val dir = File(context.filesDir, BACKGROUND_DIR).absoluteFile
        val file = File(path).absoluteFile
        if (!file.path.startsWith(dir.path + File.separator)) return null
        return file.takeIf { it.isFile }
    }

    fun foregroundFile(path: String?): File? = backgroundFile(path)

    /** 导入自定义前景图，裁成正方形保存在私有目录。 */
    suspend fun importForeground(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeSquare(uri, BACKGROUND_SIZE) ?: return@runCatching false
            val dir = File(context.filesDir, BACKGROUND_DIR).apply { mkdirs() }
            val target = File(dir, "foreground_${System.currentTimeMillis()}.png")
            FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            dataStore.edit { it[KEY_FOREGROUND] = target.absolutePath }
            dir.listFiles()?.forEach { file ->
                if (file != target && file.name.startsWith("foreground_")) file.delete()
            }
            true
        }.getOrDefault(false)
    }

    suspend fun clearForeground() {
        val old = foregroundFile(settings.value.foregroundPath)
        dataStore.edit { it.remove(KEY_FOREGROUND) }
        old?.delete()
    }

    /** 把用户选的图片裁成正方形存进应用私有目录；返回是否成功。 */
    suspend fun importBackground(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeSquare(uri, BACKGROUND_SIZE) ?: return@runCatching false
            val dir = File(context.filesDir, BACKGROUND_DIR).apply { mkdirs() }
            val target = File(dir, "background_${System.currentTimeMillis()}.png")
            FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            dataStore.edit { it[KEY_BACKGROUND] = target.absolutePath }
            // 只保留最新一张，避免反复换图把私有目录撑大。
            dir.listFiles()?.forEach { file ->
                if (file != target && file.name.startsWith("background_")) file.delete()
            }
            true
        }.getOrDefault(false)
    }

    suspend fun clearBackground() {
        val old = backgroundFile(settings.value.backgroundPath)
        dataStore.edit { it.remove(KEY_BACKGROUND) }
        old?.delete()
    }

    private fun decodeSquare(uri: Uri, size: Int): Bitmap? {
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(uri, size)
        } else {
            null
        } ?: decodeSampled(uri, size)

        if (bitmap == null) return null
        val side = minOf(bitmap.width, bitmap.height)
        if (side <= 0) return null
        val left = (bitmap.width - side) / 2
        val top = (bitmap.height - side) / 2
        val square = Bitmap.createBitmap(bitmap, left, top, side, side)
        if (square !== bitmap) bitmap.recycle()
        if (square.width == size && square.height == size) return square
        val scaled = Bitmap.createScaledBitmap(square, size, size, true)
        if (scaled !== square) square.recycle()
        return scaled
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(uri: Uri, size: Int): Bitmap? = runCatching {
        val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
        android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val side = minOf(info.size.width, info.size.height).coerceAtLeast(1)
            val scale = size.toFloat() / side
            val targetW = (info.size.width * scale).toInt().coerceIn(1, size)
            val targetH = (info.size.height * scale).toInt().coerceIn(1, size)
            decoder.setTargetSize(targetW, targetH)
        }
    }.getOrNull()

    private fun decodeSampled(uri: Uri, size: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > size * 2 || bounds.outHeight / sample > size * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }
}
