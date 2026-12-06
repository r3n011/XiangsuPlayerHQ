package com.theveloper.pixelplay.presentation.annual

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import timber.log.Timber
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * 年度听歌报告（声年轮）：本地计算 + assets 里的 HTML 全屏渲染，
 * 与 iOS AnnualReportScreen/AnnualReportWebView 行为对齐。
 */
@Composable
fun AnnualReportScreen(
    year: Int,
    onClose: () -> Unit,
    viewModel: AnnualReportViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(year) { viewModel.load(year) }

    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    HideSystemBars(activity, view)

    val payload = state.payload
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor.Black)
    ) {
        when {
            state.loading && payload == null -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = ComposeColor(0xFFFF5A1F)
                )
            }

            payload != null && payload.totalPlays > 0 -> {
                AnnualReportWebView(
                    json = state.json,
                    year = year,
                    modifier = Modifier.fillMaxSize()
                )
            }

            else -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "$year 还没有足够的播放记录",
                        color = ComposeColor(0xFFF4F1E8),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "再听听，年底再来看看。",
                        color = ComposeColor(0xFF8E8E93),
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = onClose) { Text("返回") }
                }
            }
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 14.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(ComposeColor.Black.copy(alpha = 0.42f))
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "关闭",
                tint = ComposeColor.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/* ── WebView + 桥 ─────────────────────────────────────────────────── */

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AnnualReportWebView(json: String, year: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val jsonRef by rememberUpdatedState(json)
    var webRef by remember { mutableStateOf<WebView?>(null) }
    val bridge = remember {
        AnnualReportBridge(
            webViewProvider = { webRef },
            context = context.applicationContext,
            year = year
        )
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.mediaPlaybackRequiresUserGesture = false
                setBackgroundColor(Color.BLACK)
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                addJavascriptInterface(bridge, "XSReport")
                // ⚡ 控制台/加载错误接入 Timber：黑屏类问题不再无迹可寻
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?,
                        error: android.webkit.WebResourceError?
                    ) {
                        Timber.tag("AnnualReport").w(
                            "Resource error: %s (%s)", error?.description, request?.url
                        )
                        super.onReceivedError(view, request, error)
                    }
                }
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onConsoleMessage(message: android.webkit.ConsoleMessage?): Boolean {
                        Timber.tag("AnnualReport").w(
                            "JS console [%s] %s:%s: %s",
                            message?.messageLevel(),
                            message?.sourceId()?.substringAfterLast('/'),
                            message?.lineNumber(),
                            message?.message()
                        )
                        return super.onConsoleMessage(message)
                    }
                }
                loadDataWithBaseURL(
                    "file:///android_asset/",
                    buildReportHtml(ctx, jsonRef),
                    "text/html",
                    "utf-8",
                    null
                )
                webRef = this
            }
        }
    )
}

private fun buildReportHtml(context: Context, json: String): String {
    val raw = runCatching {
        context.assets.open("AnnualReport2026.html").bufferedReader().use { it.readText() }
    }.getOrElse {
        return "<html><body style='background:#050507;color:#F4F1E8;padding:40px'>年度报告资源缺失</body></html>"
    }
    val safeJson = json.replace("</", "<\\/")
    val shim = """
        <script>
        (function(){
          window.__REPORT_EMBEDDED__ = true;
          window.__REPORT__ = $safeJson;
          window.webkit = window.webkit || {};
          window.webkit.messageHandlers = window.webkit.messageHandlers || {};
          window.webkit.messageHandlers.xsReport = {
            postMessage: function(msg){ try { XSReport.postMessage(JSON.stringify(msg || {})); } catch(e){} }
          };
        })();
        </script>
    """.trimIndent()
    return when {
        raw.contains("<head>") -> raw.replace("<head>", "<head>$shim")
        else -> raw.replace("<body>", "<body>$shim")
    }
}

private class AnnualReportBridge(
    private val webViewProvider: () -> WebView?,
    private val context: Context,
    private val year: Int
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun postMessage(raw: String) {
        val type = runCatching { JSONObject(raw).optString("type") }.getOrDefault("")
        when (type) {
            "savePoster" -> mainHandler.post { savePoster() }
            "share" -> mainHandler.post { share() }
        }
    }

    private fun savePoster() {
        val webView = webViewProvider() ?: return
        webView.evaluateJavascript(
            "(function(){var e=document.querySelector('.share');if(e)e.style.visibility='hidden';})()",
            null
        )
        mainHandler.postDelayed({
            val bitmap = capture(webView)
            webView.evaluateJavascript(
                "(function(){var e=document.querySelector('.share');if(e)e.style.visibility='visible';})()",
                null
            )
            val saved = bitmap != null && saveBitmap(context, bitmap)
            Toast.makeText(
                context,
                if (saved) "海报已保存到相册" else "海报保存失败",
                Toast.LENGTH_SHORT
            ).show()
        }, 120L)
    }

    private fun share() {
        val text = "我的 $year 年度听歌报告 · 像素播放器\nxiangsuplayer://report/$year"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "分享年度报告").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun capture(view: WebView): Bitmap? = runCatching {
        val width = view.width.coerceAtLeast(1)
        val height = view.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        bitmap
    }.getOrNull()

    private fun saveBitmap(context: Context, bitmap: Bitmap): Boolean = runCatching {
        val name = "xiangsu-annual-report-$year-${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/XiangsuPlayer")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "XiangsuPlayer"
            )
            val target = File(dir, name)
            val file = if (dir.exists() || dir.mkdirs()) {
                target
            } else {
                File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), name)
            }
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/png"), null)
            true
        }
    }.getOrDefault(false)
}

/* ── 沉浸式全屏 ───────────────────────────────────────────────────── */

@Composable
private fun HideSystemBars(activity: Activity?, view: View) {
    DisposableEffect(activity, view) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousFlags = window?.attributes?.flags ?: 0
        val previousBehavior = controller?.systemBarsBehavior
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        controller?.let {
            it.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )
        }
        onDispose {
            if (window != null) {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
                window.attributes = window.attributes.apply { flags = previousFlags }
            }
            controller?.let {
                it.show(
                    WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
                )
                previousBehavior?.let { behavior -> it.systemBarsBehavior = behavior }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
