package com.theveloper.pixelplay.presentation.annual

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.FileProvider
import com.theveloper.pixelplay.R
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
import androidx.compose.ui.res.stringResource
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** 年度报告分享页上传接口（插件中心服务，无需登录）。 */
private const val SHARE_API = "https://xiangsudev.cn/plugin-center/api/report/share"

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
    val reportWebViewHolder = remember { mutableStateOf<WebView?>(null) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor(0xFFF7F0E7))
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
                    year = payload.year,
                    modifier = Modifier.fillMaxSize()
                ) { reportWebViewHolder.value = it }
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
                        text = state.error?.let { "年度报告加载失败" }
                            ?: stringResource(R.string.annual_empty_title, year),
                        color = ComposeColor(0xFF4A4038),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = state.error?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.annual_empty_subtitle),
                        color = ComposeColor(0xFF7A6A5E),
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = onClose) { Text(stringResource(R.string.annual_back)) }
                }
            }
        }

        IconButton(
            onClick = {
                stopReportMedia(reportWebViewHolder.value)
                reportWebViewHolder.value = null
                onClose()
            },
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
private fun AnnualReportWebView(
    json: String,
    year: Int,
    modifier: Modifier = Modifier,
    onWebViewCreated: (WebView?) -> Unit = {}
) {
    val context = LocalContext.current
    val jsonRef by rememberUpdatedState(json)
    var webRef by remember { mutableStateOf<WebView?>(null) }
    // 记录已经推给 WebView 的 JSON；AI 文案回填后 state.json 变化 → 触发 renderReport 重渲染。
    var appliedJson by remember { mutableStateOf<String?>(null) }
    // ⚡ 渲染进度：WebView 加载 + JS 渲染期间显示进度浮层，避免「打开后长时间黑屏、看不到进度」。
    var loadProgress by remember { mutableStateOf(0) }
    var pageRendered by remember { mutableStateOf(false) }
    val bridge = remember {
        AnnualReportBridge(
            webViewProvider = { webRef },
            context = context.applicationContext,
            year = year
        )
    }

    // 兜底：onPageFinished 万一不回调（资源缺失等），15s 后也要把进度浮层收起来。
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(15_000L)
        pageRendered = true
    }

    DisposableEffect(Unit) {
        onDispose {
            val web = webRef
            if (web != null) {
                stopReportMedia(web)
                runCatching { web.stopLoading() }
                runCatching { web.onPause() }
                web.postDelayed({ runCatching { web.destroy() } }, 80L)
            }
            webRef = null
            onWebViewCreated(null)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                if (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                    WebView.setWebContentsDebuggingEnabled(true)
                }
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // 本地 assets 里的 ink-studio / ink-webgl 用相对路径加载，必须允许 file:// 访问。
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                settings.allowFileAccessFromFileURLs = true
                settings.allowUniversalAccessFromFileURLs = true
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = false
                settings.mediaPlaybackRequiresUserGesture = false
                setPadding(0, 0, 0, 0)
                scrollBarStyle = WebView.SCROLLBARS_INSIDE_OVERLAY
                setBackgroundColor(Color.parseColor("#F7F0E7"))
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

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        // 单文件报告（AnnualReport2027.html）在注入 HTML 时已带入本地 JSON，
                        // 页面同步完成首屏渲染；这里收起进度浮层。
                        appliedJson = jsonRef
                        loadProgress = 100
                        view?.postDelayed({ pageRendered = true }, 420L)
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val uri = request?.url ?: return null
                        return interceptReportRequest(ctx, uri)
                    }
                }
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        super.onProgressChanged(view, newProgress)
                        if (newProgress in 0..100) {
                            loadProgress = newProgress
                        }
                    }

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
                    REPORT_BASE_URL,
                    buildReportHtml(ctx, jsonRef),
                    "text/html",
                    "utf-8",
                    null
                )
                addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    if (v.width > 0 && v.height > 0) applyReportFit(this)
                }
                webRef = this
                onWebViewCreated(this)
            }
        },
        update = { web ->
            // AI 文案回填后重新调用页面自带的 renderReport；首次加载由页面 boot 读取注入的 __REPORT__。
            val latest = jsonRef
            if (latest != appliedJson) {
                appliedJson = latest
                web.evaluateJavascript(renderReportScript(latest), null)
            }
        }
    )

        if (!pageRendered) {
            RenderProgressOverlay(progress = loadProgress)
        }
    }
}

/** 渲染进度浮层：黑底 + 环形进度 + 百分比文案，页面绘制完成后淡出之前一直在。 */
@Composable
private fun RenderProgressOverlay(progress: Int) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor(0xFFF7F0E7)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(
                progress = { (progress.coerceIn(0, 100) / 100f) },
                modifier = Modifier.size(44.dp),
                color = ComposeColor(0xFFFF5A1F),
                trackColor = ComposeColor(0x22000000),
                strokeWidth = 3.dp
            )
            Text(
                text = stringResource(R.string.annual_report_rendering, progress.coerceIn(0, 100)),
                color = ComposeColor(0xCC4A4038),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/** 把报告容器与每一页的高度写成 WebView 视口高度，保证一屏一页、scroll-snap 按页吸附。 */
private fun applyReportFit(view: WebView) {
    if (view.width <= 0 || view.height <= 0) return
    val hCss = (view.height / view.resources.displayMetrics.density).toInt()
    if (hCss <= 0) return
    view.evaluateJavascript(
        "(function(){var s=document.getElementById('xs-vh-fit');" +
            "if(!s){s=document.createElement('style');s.id='xs-vh-fit';document.head.appendChild(s);}" +
            "s.textContent='html.xs-embedded .screen{height:${hCss}px!important}'+" +
            "'html.xs-embedded .page{min-height:${hCss}px!important}';})();",
        null
    )
}

/** 把 JSON 安全地推给页面：window.renderReport(data) 内已有合并与兜底渲染逻辑。 */
private fun renderReportScript(json: String): String {
    val safeJson = json.replace("</", "<\\/")
    return "try{window.renderReport($safeJson)}catch(e){console.error('renderReport',e)}"
}

private const val REPORT_ASSET_HOST = "appassets.androidplatform.net"
private const val REPORT_ASSET_DIR = "annual2027"
private const val REPORT_BASE_URL = "https://appassets.androidplatform.net/"
private const val REPORT_CDN_PREFIX = "/ur/rzPQ7yuR-date"
private val REPORT_EXTERNAL_HOSTS = setOf(
    "m7.music.126.net",
    "p1.music.126.net",
    "p5.music.126.net",
    "p6.music.126.net",
    "s8.music.126.net",
    "s9.music.126.net",
    "vodkgeyttp9.vod.126.net",
    "sg.music.163.com",
)

/** 退出报告/切换页面时立即停止网页里的音频/视频，避免背景乐继续播放。 */
private fun stopReportMedia(web: WebView?) {
    if (web == null) return
    runCatching {
        web.evaluateJavascript(
            "(function(){try{var m=document.querySelectorAll('audio,video');" +
                "for(var i=0;i<m.length;i++){try{m[i].pause();m[i].muted=true;m[i].autoplay=false;" +
                "m[i].removeAttribute('src');m[i].load();}catch(e){}}}catch(e){}})();",
            null
        )
    }
}

private fun interceptReportRequest(context: Context, uri: Uri): WebResourceResponse? {
    val host = uri.host?.lowercase() ?: return null
    val path = uri.path ?: "/"
    val rel = when {
        host == REPORT_ASSET_HOST -> when {
            path == "/" || path.isEmpty() -> "index.html"
            path.startsWith("$REPORT_CDN_PREFIX/") -> path.removePrefix("$REPORT_CDN_PREFIX/")
            else -> path.trimStart('/')
        }
        host == "sg.music.163.com" && path.startsWith("$REPORT_CDN_PREFIX/") ->
            path.removePrefix("$REPORT_CDN_PREFIX/")
        host in REPORT_EXTERNAL_HOSTS -> "external/$host/${path.trimStart('/')}"
        else -> return null
    }
    return serveReportAssetFile(context, rel)
}

private fun serveReportAssetFile(context: Context, rel: String): WebResourceResponse {
    if (rel.contains("..") || rel.contains('\\')) {
        return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
    val mime = reportAssetMime(rel)
    val encoding = if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")) "utf-8" else null
    val assetPath = "$REPORT_ASSET_DIR/$rel"
    return try {
        val stream = context.applicationContext.assets.open(assetPath)
        WebResourceResponse(mime, encoding, 200, "OK", mapOf("Cache-Control" to "no-cache"), stream)
    } catch (e: Exception) {
        Timber.tag("AnnualReport").w(e, "Missing report asset: %s", assetPath)
        WebResourceResponse(mime, encoding, 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
}

/**
 * 年度回顾：使用完全离线、自带 window.renderReport 的 AnnualReport2027.html。
 * 之前的网易复刻页依赖大量分包脚本 / 本地 API 拦截 / blob XHR，在部分 Android WebView
 * 上会停在空白页；这里改回单文件渲染，AI 文案更新继续调用 window.renderReport。
 */
private fun buildReportHtml(context: Context, json: String): String {
    val raw = runCatching {
        context.assets.open("AnnualReport2027.html").bufferedReader().use { it.readText() }
    }.getOrElse {
        return "<html><body style='background:#F7F0E7;color:#4A4038;padding:40px'>年度回顾资源缺失</body></html>"
    }
    val safeJson = json
        .replace("</", "<\\/")
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")
    val inject = """
        <script>
        (function(){
          window.__REPORT_EMBEDDED__ = true;
          window.__PP_LOCAL_REPORT__ = $safeJson;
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
        raw.contains("<head>") -> raw.replaceFirst("<head>", "<head>$inject")
        else -> raw.replaceFirst("<body>", "<body>$inject")
    }
}

private fun serveReportAsset(context: Context, uri: Uri): WebResourceResponse {
    val rawPath = uri.path ?: "/"
    val rel = when {
        rawPath.startsWith("/ur/") || rawPath == "/" || rawPath.isNullOrEmpty() -> "index.html"
        else -> rawPath.trimStart('/')
    }
    if (rel.contains("..") || rel.contains('\\')) {
        return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
    val assetPath = "$REPORT_ASSET_DIR/$rel"
    val mime = reportAssetMime(rel)
    val encoding = if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")) "utf-8" else null
    return try {
        val stream = context.applicationContext.assets.open(assetPath)
        WebResourceResponse(mime, encoding, 200, "OK", mapOf("Cache-Control" to "no-cache"), stream)
    } catch (e: Exception) {
        Timber.tag("AnnualReport").w(e, "Missing report asset: %s", assetPath)
        WebResourceResponse(mime, encoding, 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
}

private fun reportAssetMime(path: String): String {
    val ext = path.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "apng" -> "image/apng"
        "svg" -> "image/svg+xml"
        "ico" -> "image/x-icon"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        else -> "application/octet-stream"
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
        val payload = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val type = payload.optString("type")
        val dataUrl = payload.optString("dataUrl").takeIf { it.startsWith("data:image") }
        when (type) {
            "savePoster" -> mainHandler.post { savePoster(dataUrl) }
            "share" -> mainHandler.post { share(dataUrl, payload) }
        }
    }

    private fun savePoster(dataUrl: String?) {
        // 优先用页面传来的 data URL（base64）解码；没有时退回截屏当前 WebView。
        val direct = decodeDataUrl(dataUrl)
        if (direct != null) {
            val saved = saveBitmap(context, direct)
            toast(
                if (saved) R.string.annual_save_success else R.string.annual_save_failed
            )
            return
        }
        val webView = webViewProvider()
        if (webView == null) {
            toast(R.string.annual_save_failed)
            return
        }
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
            toast(
                if (saved) R.string.annual_save_success else R.string.annual_save_failed
            )
        }, 120L)
    }

    private fun share(dataUrl: String?, meta: JSONObject) {
        val bitmap = decodeDataUrl(dataUrl) ?: webViewProvider()?.let { capture(it) }
        if (bitmap == null) {
            toast(R.string.annual_share_failed)
            return
        }
        toast(R.string.annual_share_uploading)
        // 上传海报到服务端换分享页；失败时退回「只分享图片」，保证离线也能用。
        val imagePayload = dataUrl ?: encodePngDataUrl(bitmap) ?: run {
            toast(R.string.annual_share_failed)
            return
        }
        Thread({
            val link = uploadPoster(imagePayload, meta)
            mainHandler.post {
                if (!link.isNullOrBlank()) shareLink(link) else shareImage(bitmap)
            }
        }, "annual-report-share").start()
    }

    /** 直接复用页面生成的 JPEG data URL，避免再次编码成更大的 PNG。 */
    private fun encodePngDataUrl(bitmap: Bitmap): String? = runCatching {
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }.getOrNull()

    /** 把海报和关键数据传到服务端，返回 https://xiangsudev.cn/plugin-center/r/<id>。 */
    private fun uploadPoster(image: String, meta: JSONObject): String? {
        val body = JSONObject().apply {
            put("year", meta.optInt("year", year))
            put("hours", meta.optString("hours"))
            put("songs", meta.optString("songs"))
            put("artists", meta.optString("artists"))
            put("topSong", meta.optString("topSong"))
            put("image", image)
        }
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(SHARE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) {
                Timber.tag("AnnualReport").w("share upload http %s", connection.responseCode)
                null
            } else {
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                JSONObject(text).optString("url").takeIf { it.startsWith("http") }
            }
        } catch (error: Exception) {
            Timber.tag("AnnualReport").w(error, "share upload failed")
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun shareLink(link: String) {
        val text = context.getString(R.string.annual_share_text, year, link)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startChooser(intent)
    }

    private fun shareImage(bitmap: Bitmap) {
        val file = writeCacheImage(bitmap)
        val uri = file?.let {
            runCatching { FileProvider.getUriForFile(context, "${context.packageName}.provider", it) }.getOrNull()
        }
        if (uri == null) {
            toast(R.string.annual_share_failed)
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startChooser(intent)
    }

    private fun startChooser(intent: Intent) {
        runCatching {
            val chooser = Intent.createChooser(intent, context.getString(R.string.annual_share_chooser))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }.onFailure { error ->
            Timber.tag("AnnualReport").w(error, "share failed")
            toast(R.string.annual_share_failed)
        }
    }

    private fun toast(messageRes: Int) {
        Toast.makeText(context, context.getString(messageRes), Toast.LENGTH_SHORT).show()
    }

    private fun decodeDataUrl(dataUrl: String?): Bitmap? {
        if (dataUrl == null) return null
        val comma = dataUrl.indexOf(',')
        if (comma < 0) return null
        val bytes = runCatching {
            Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
        }.getOrNull() ?: return null
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    private fun writeCacheImage(bitmap: Bitmap): File? {
        val dir = File(context.cacheDir, "shared")
        if (!dir.exists() && !dir.mkdirs()) return null
        val file = File(dir, "xiangsu-annual-report-$year-${System.currentTimeMillis()}.png")
        return runCatching {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            file
        }.getOrNull()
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
