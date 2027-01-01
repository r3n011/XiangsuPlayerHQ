package com.theveloper.pixelplay.presentation.share

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object ShareCardExporter {
    private const val CACHE_DIRECTORY = "share_cards"
    private const val GALLERY_DIRECTORY = "XiangsuPlayer"
    private const val MIME_PNG = "image/png"

    suspend fun capture(layer: GraphicsLayer): Bitmap {
        val captured = layer.toImageBitmap().asAndroidBitmap()
        return if (captured.config == Bitmap.Config.HARDWARE) {
            withContext(Dispatchers.Default) { captured.copy(Bitmap.Config.ARGB_8888, false) }
        } else {
            captured
        }
    }

    suspend fun share(context: Context, bitmap: Bitmap, fileStem: String, chooserTitle: String) {
        val uri = withContext(Dispatchers.IO) {
            val directory = File(context.cacheDir, CACHE_DIRECTORY).apply { mkdirs() }
            val file = File(directory, "${fileStem}_${System.currentTimeMillis()}.png")
            file.outputStream().use { stream -> encode(bitmap, stream) }
            directory.listFiles()?.forEach { existing ->
                if (existing.name != file.name) existing.delete()
            }
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = MIME_PNG
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, chooserTitle)
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    suspend fun saveToGallery(context: Context, bitmap: Bitmap, fileStem: String): Uri = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "XiangsuPlayer_${fileStem}_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, MIME_PNG)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$GALLERY_DIRECTORY")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore refused the image")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("No output stream for $uri")
            stream.use { encode(bitmap, it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        uri
    }

    private fun encode(bitmap: Bitmap, stream: java.io.OutputStream) {
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "PNG encoding failed" }
    }
}
