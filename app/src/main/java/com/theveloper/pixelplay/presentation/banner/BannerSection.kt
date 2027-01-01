package com.theveloper.pixelplay.presentation.banner

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.theveloper.pixelplay.data.banner.BannerItem
import com.theveloper.pixelplay.data.banner.BannerSong
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 首页 Today 推荐：轮播卡片 + 公众号式文章详情 + 内嵌多组歌曲卡。
 * 与服务端 activity.js 的 BannerV2、iOS 的 XS 桥协议保持一致。
 */
@Composable
fun HomeBannerSection(
    playerViewModel: PlayerViewModel,
    isNeteaseLoggedIn: Boolean,
    onRequireNeteaseLogin: () -> Unit,
    onOpenReport: (Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BannerViewModel = hiltViewModel()
) {
    val banners by viewModel.banners.collectAsStateWithLifecycle()
    var detail by remember { mutableStateOf<BannerItem?>(null) }
    val context = LocalContext.current

    // 回前台强制刷新一次，保证后台改的 Banner 能尽快生效
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (banners.isEmpty()) return
    val list = banners.take(5)

    // 文章里的歌曲卡可能分散在多组 songBlocks 里，先扁平化再去重
    val queueOf: (BannerItem) -> List<Song> = { item ->
        (item.songBlocks.flatten() + item.songs)
            .distinctBy { it.id }
            .mapNotNull { it.toPlayerSong() }
    }

    val play: (BannerItem, String) -> Unit = { item, rawId ->
        if (!isNeteaseLoggedIn) {
            onRequireNeteaseLogin()
        } else {
            val queue = queueOf(item)
            val start = queue.firstOrNull { it.neteaseId?.toString() == rawId } ?: queue.firstOrNull()
            if (start == null) {
                Toast.makeText(context, "这首歌暂不可播放", Toast.LENGTH_SHORT).show()
            } else {
                playerViewModel.playSongs(queue, start, queueName = item.title.ifBlank { "首页推荐" })
            }
        }
    }
    val playAll: (BannerItem) -> Unit = { item ->
        if (!isNeteaseLoggedIn) {
            onRequireNeteaseLogin()
        } else {
            val queue = queueOf(item)
            if (queue.isEmpty()) {
                Toast.makeText(context, "这首歌暂不可播放", Toast.LENGTH_SHORT).show()
            } else {
                playerViewModel.playSongs(queue, queue.first(), queueName = item.title.ifBlank { "首页推荐" })
            }
        }
    }

    val open: (BannerItem) -> Unit = { item ->
        val year = item.actionPayload?.year ?: java.time.Year.now().value
        // ⚡ 与 iOS 对齐：id 含 report 或标题含「年度报告」时优先按年度报告处理，
        //    不依赖服务端 cardAction 是否写对。
        val looksLikeReport = item.id.contains("report", ignoreCase = true) ||
            item.title.contains("年度报告")
        if (looksLikeReport) {
            onOpenReport(year)
        } else when (item.cardAction) {
            "detail" -> detail = item
            "open_report" -> onOpenReport(year)
            "play_all" -> playAll(item)
            "open_url" -> item.actionPayload?.url
                ?.takeIf { it.startsWith("https://") }
                ?.let { url ->
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(url)
                            )
                        )
                    }
                }

            "none" -> Unit
            else -> detail = item
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (list.size == 1) {
            BannerCard(item = list[0], onOpen = { open(list[0]) })        } else {
            val pager = rememberPagerState(pageCount = { list.size })
            // ⚡ 原生卡片：高度只用服务端 height（缺省 180），统一取最大值，不再依赖 HTML 测量。
            val pagerHeightDp = list.maxOf { (it.height.takeIf { h -> h > 0 } ?: 180).coerceIn(120, 400) }

            // 6 秒自动轮播；用户拖动时重置计时（自动轮播自身触发的滚动不计）。
            var autoplayResetKey by remember { mutableIntStateOf(0) }
            var autoScrolling by remember { mutableStateOf(false) }
            LaunchedEffect(pager, list.size) {
                snapshotFlow { pager.isScrollInProgress }.collect { scrolling ->
                    if (scrolling && !autoScrolling) autoplayResetKey++
                }
            }
            LaunchedEffect(autoplayResetKey, list.size) {
                if (list.size <= 1) return@LaunchedEffect
                while (true) {
                    delay(6000)
                    autoScrolling = true
                    try {
                        pager.animateScrollToPage((pager.currentPage + 1) % list.size)
                    } finally {
                        autoScrolling = false
                    }
                }
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pagerHeightDp.dp)
            ) { page ->
                val item = list[page]
                BannerCard(
                    item = item,
                    onOpen = { open(item) },
                    targetHeightDp = pagerHeightDp,
                    onHeightMeasured = { }
                )
            }
            Spacer(Modifier.height(10.dp))
            BannerProgressIndicator(
                pagerState = pager,
                count = list.size,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    detail?.let { item ->
        BannerDetailDialog(
            item = item,
            onClose = { detail = null },
            onPlay = { id -> play(item, id) },
            onPlayAll = { playAll(item) },
            onOpenReport = { year ->
                detail = null
                onOpenReport(year)
            }
        )
    }
}

/** M3E 分段进度条：随 pager 滑动连续交接填充，替代旧版橙色/灰色圆点。 */
@Composable
private fun BannerProgressIndicator(
    pagerState: PagerState,
    count: Int,
    modifier: Modifier = Modifier
) {
    if (count <= 1) return
    val visualProgress = pagerState.currentPage + pagerState.currentPageOffsetFraction
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val fill = (1f - kotlin.math.abs(visualProgress - index)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(track)
            ) {
                if (fill > 0.001f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fill)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(primary)
                    )
                }
            }
        }
    }
}

@Composable
private fun BannerCard(
    item: BannerItem,
    onOpen: () -> Unit,
    targetHeightDp: Int? = null,
    onHeightMeasured: (Int) -> Unit = {}
) {
    // ⚡ 保留服务端下发的 HTML 作为内容层；外层用 M3E Tonal Surface 包裹。
    val heightDp = (targetHeightDp ?: item.height.takeIf { it > 0 } ?: 180).coerceIn(120, 400)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp)
                .clip(RoundedCornerShape(26.dp))
        ) {
            if (item.id.startsWith("local_annual_report_")) {
                LocalAnnualReportBanner(item = item, onOpen = onOpen)
            } else {
                BannerWebView(
                    html = item.html,
                    cover = item.cover,
                    songs = item.songs,
                    songBlocks = item.songBlocks,
                    scrollEnabled = false,
                    onPlay = { },
                    onPlayAll = { },
                    onOpenReport = { },
                    onDismiss = { },
                    modifier = Modifier.fillMaxSize()
                )
                Box(modifier = Modifier.fillMaxSize().clickable { onOpen() })
            }
        }
    }
}

@Composable
private fun LocalAnnualReportBanner(item: BannerItem, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(
                        scheme.primaryContainer,
                        scheme.tertiaryContainer,
                        scheme.secondaryContainer
                    )
                )
            )
            .clickable { onOpen() }
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (item.badge.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = scheme.onPrimaryContainer.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = item.badge,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = scheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomEnd),
            shape = CircleShape,
            color = scheme.onPrimaryContainer.copy(alpha = 0.14f)
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.padding(8.dp).size(20.dp)
            )
        }
    }
}

@Composable
private fun BannerDetailDialog(
    item: BannerItem,
    onClose: () -> Unit,
    onPlay: (String) -> Unit,
    onPlayAll: () -> Unit,
    onOpenReport: (Int) -> Unit
) {
    val context = LocalContext.current
    val light = item.kind == "article"
    val view = LocalView.current
    val activity = remember(view) { context.findActivity() }

    // 详情页沉浸式：隐藏状态栏与底部导航栏，退出时恢复
    androidx.compose.runtime.DisposableEffect(view) {
        val window = activity?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val previousFlags = window?.attributes?.flags ?: 0
        val previousBehavior = controller?.systemBarsBehavior
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        controller?.let {
            it.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(
                androidx.core.view.WindowInsetsCompat.Type.statusBars() or
                    androidx.core.view.WindowInsetsCompat.Type.navigationBars()
            )
        }
        onDispose {
            if (window != null) {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
                window.attributes = window.attributes.apply { flags = previousFlags }
            }
            controller?.let {
                it.show(
                    androidx.core.view.WindowInsetsCompat.Type.statusBars() or
                        androidx.core.view.WindowInsetsCompat.Type.navigationBars()
                )
                previousBehavior?.let { behavior -> it.systemBarsBehavior = behavior }
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (light) ComposeColor(0xFFFBFAF7) else ComposeColor.Black)
        ) {
            BannerWebView(
                html = item.detailHtml ?: item.html,
                cover = item.cover,
                songs = item.songs,
                songBlocks = item.songBlocks,
                scrollEnabled = true,
                onPlay = onPlay,
                onPlayAll = onPlayAll,
                onOpenReport = onOpenReport,
                onDismiss = onClose,
                modifier = Modifier.fillMaxSize()
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    // ⚡ 详情页是 decorFitsSystemWindows=false 的全屏 Dialog：内容铺到
                    //    状态栏底下，关闭按钮必须自己让出状态栏 inset，否则与状态栏重叠。
                    .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                    .padding(top = 10.dp, end = 14.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(ComposeColor.Black.copy(alpha = 0.42f))
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = ComposeColor.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/* ── WebView + XS 桥 ─────────────────────────────────────────────── */

private class BannerJsBridge(
    private val playId: (String) -> Unit,
    private val playAll: () -> Unit,
    private val openReport: (Int) -> Unit,
    private val dismiss: () -> Unit
) {
    // ⚡ 显式 Unit 返回类型：表达式体转发函数类型属性时，Kotlin 类型检查
    //    可能陷入递归推断（"recursive problem"），显式标注即可。
    @JavascriptInterface
    fun play(id: String): Unit = playId(id)

    @JavascriptInterface
    fun playAll(): Unit = playAll()

    @JavascriptInterface
    fun openReport(year: Int): Unit = openReport(year)

    @JavascriptInterface
    fun dismiss(): Unit = dismiss()
}

private val bannerJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BannerWebView(
    html: String,
    cover: String = "",
    songs: List<BannerSong>,
    songBlocks: List<List<BannerSong>>,
    scrollEnabled: Boolean,
    onPlay: (String) -> Unit,
    onPlayAll: () -> Unit,
    onOpenReport: (Int) -> Unit,
    onDismiss: () -> Unit,
    /** 内容实测高度回调（CSS px）；详情页全屏模式不需要，默认空 */
    onContentHeight: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val playRef = rememberUpdatedState(onPlay)
    val playAllRef = rememberUpdatedState(onPlayAll)
    val reportRef = rememberUpdatedState(onOpenReport)
    val dismissRef = rememberUpdatedState(onDismiss)
    val contentHeightRef = rememberUpdatedState(onContentHeight)
    val bridge = remember {
        BannerJsBridge(
            playId = { playRef.value(it) },
            playAll = { playAllRef.value() },
            openReport = { reportRef.value(it) },
            dismiss = { dismissRef.value() }
        )
    }
    val songsJson = remember(songs) {
        try {
            bannerJson.encodeToString(ListSerializer(BannerSong.serializer()), songs)
        } catch (e: Exception) {
            "[]"
        }
    }
    val blocksJson = remember(songBlocks) {
        try {
            bannerJson.encodeToString(ListSerializer(ListSerializer(BannerSong.serializer())), songBlocks)
        } catch (e: Exception) {
            "[]"
        }
    }
    // 与 iOS 的 XS.banner.cover 对齐：服务端 HTML 可通过它拿封面 URL
    val coverJson = remember(cover) {
        "\"" + cover.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.loadWithOverviewMode = false
                // ⚡ 保持与「能正常渲染」的旧行为一致：关闭 wide viewport。
                //    WebView 自己按视图宽度布局，卡片 height:100% 仍会撑满 196dp。
                settings.useWideViewPort = false
                settings.loadsImagesAutomatically = true
                settings.blockNetworkImage = false
                // 让 width=device-width 的 viewport meta 生效：1 CSS px ≈ 1 dp，
                // 卡片里的 height:100% 与图片尺寸才和 iOS 一致。
                settings.javaScriptCanOpenWindowsAutomatically = false
                // 卡片模式不使用额外缩放：1 CSS px ≈ 1 dp，高度与实测值同一坐标系。
                setBackgroundColor(Color.TRANSPARENT)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = android.view.View.OVER_SCROLL_NEVER
                addJavascriptInterface(bridge, "XSBannerNative")
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        // ⚡ 离线/网络抖动时 WebView 可能处于销毁或异常状态：所有 JS 注入
                        //    都必须 runCatching 包住（evaluateJavascript 在 detached /
                        //    destroy 的 WebView 上会抛 IllegalStateException → 首页直接崩）。
                        runCatching {
                            view.invalidate()
                            measureContentHeight(view)
                            if (!scrollEnabled) {
                                // ⚡ onPageFinished 时视口已完成布局，innerHeight 可靠（不会再是 0）。
                                //    百分比高度在部分 Android WebView 里会算成内容高度（实测 41px），
                                //    这里直接按视口高度给卡片和 body 写死像素高度，等价于 iOS 的撑满效果。
                                view.evaluateJavascript(
                                    "(function(){var h=window.innerHeight||196;" +
                                        "document.documentElement.style.height=h+'px';" +
                                        "if(document.body)document.body.style.height=h+'px';" +
                                        "var cards=document.querySelectorAll('.xs-glass-card,.card');" +
                                        "for(var i=0;i<cards.length;i++){cards[i].style.height=h+'px';cards[i].style.minHeight=h+'px';}})();",
                                    null
                                )
                            }
                        }
                    }

                    override fun onLoadResource(view: WebView, url: String?) {
                        runCatching { measureContentHeight(view) }
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: android.webkit.WebResourceRequest,
                        error: android.webkit.WebResourceError
                    ) {
                        // 离线时外部图片/资源失败不应把页面打崩：吞掉即可（WebView 默认行为）
                        super.onReceivedError(view, request, error)
                    }

                    private fun measureContentHeight(view: WebView) {
                        runCatching {
                            view.evaluateJavascript(
                                "(function(){var d=document.documentElement||document.body;return d?d.scrollHeight:0;})()"
                            ) { value ->
                                runCatching {
                                    val px = value?.trim('"', ' ')?.toIntOrNull() ?: return@evaluateJavascript
                                    contentHeightRef.value(px)
                                }
                            }
                        }
                    }
                }
                runCatching {
                    loadDataWithBaseURL(
                        "https://xiangsudev.cn/",
                        wrapBannerHtml(html, songsJson, blocksJson, coverJson, fitToHeight = !scrollEnabled),
                        "text/html",
                        "utf-8",
                        null
                    )
                }
            }
        },
        update = { web ->
            web.isVerticalScrollBarEnabled = scrollEnabled
        }
    )
}

private fun wrapBannerHtml(
    fragment: String,
    songsJson: String,
    blocksJson: String,
    coverJson: String,
    fitToHeight: Boolean
): String = """
<!doctype html>
<html><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover">
<style>
  html,body{margin:0;padding:0;background:transparent;-webkit-text-size-adjust:100%;
    font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Helvetica Neue",sans-serif}
  *{box-sizing:border-box} img{max-width:100%}
  ${if (fitToHeight) "html,body{height:100%;overflow:hidden} .card{height:100%;min-height:100%} .xs-glass-card{height:100%!important;min-height:100%!important}" else ""}</style>
${if (fitToHeight) """
<script>
(function(){
  // 卡片模式：只把延迟加载的图片改为立即加载。
  // 注意：这里绝不能设置卡片高度（window.innerHeight 在 WebView 首次布局时可能为 0，
  // 会把整张卡片压成 0 高 → 卡片区域空白）。高度交给 CSS 的 height:100% 处理。
  function eagerImages(){
    var imgs = document.images;
    for (var i = 0; i < imgs.length; i++) {
      if (imgs[i].loading === 'lazy') imgs[i].loading = 'eager';
    }
  }
  document.addEventListener('DOMContentLoaded', eagerImages);
  window.addEventListener('load', eagerImages);
})();
</script>
""" else ""}
<script>
(function(){
  var songs = $songsJson;
  var blocks = $blocksJson;
  function esc(value){
    return String(value == null ? '' : value)
      .replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;')
      .replace(/"/g,'&quot;').replace(/'/g,'&#39;');
  }
  function native(){ return window.XSBannerNative; }
  function play(id){ try { native().play(String(id)); } catch(e) {} }
  function playAll(){ try { native().playAll(); } catch(e) {} }
  function openReport(year){ try { native().openReport(Number(year) || 2026); } catch(e) {} }
  function dismiss(){ try { native().dismiss(); } catch(e) {} }
  // ⚡ 兼容服务端按 iOS「XS 桥」写法的调用（XS.openReport / xs.play 等）：
  //    服务端 HTML 如果不直接调上面的全局函数而是走 XS 对象，没有这个别名时
  //    调用会被服务端自己的 try/catch 静默吞掉 —— 表现就是「听歌回顾打不开」。
  window.XS = { play: play, playAll: playAll, openReport: openReport, dismiss: dismiss };
  window.xs = window.XS;
  function cardStyle(light){
    return light
      ? 'padding:10px;margin-top:8px;border-radius:14px;background:rgba(24,24,26,.05);border:1px solid rgba(0,0,0,.07);color:#1D1D1F;cursor:pointer'
      : 'padding:10px;margin-top:8px;border-radius:14px;background:rgba(255,255,255,.07);border:1px solid rgba(255,255,255,.09);color:#fff;cursor:pointer';
  }
  function subColor(light){ return light ? 'rgba(0,0,0,.55)' : 'rgba(255,255,255,.55)'; }
  function playBg(light){ return light ? '#0B0B0C' : '#fff'; }
  function playColor(light){ return light ? '#fff' : '#0B0B0C'; }
  function badgeStyle(light){
    return light
      ? 'background:rgba(230,0,38,.10);border:1px solid rgba(230,0,38,.25);color:#D7001F'
      : 'background:rgba(230,0,38,.16);border:1px solid rgba(230,0,38,.35);color:#FF5C6C';
  }
  function renderList(host, list){
    if (!host) return;
    var light = !!(host.closest && host.closest('.article'));
    host.innerHTML = (list || []).map(function(song){
      return '<div data-xs-song="' + esc(song.id) + '" style="display:flex;align-items:center;gap:12px;' + cardStyle(light) + '">' +
        (song.cover ? '<img src="' + esc(song.cover) + '" style="width:48px;height:48px;border-radius:10px;object-fit:cover;flex:none" />'
                    : '<div style="width:48px;height:48px;border-radius:10px;background:linear-gradient(135deg,#E60026,#5a0b12);flex:none"></div>') +
        '<div style="min-width:0;flex:1">' +
          '<div style="font-size:14px;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">' + esc(song.title) + '</div>' +
          '<div style="margin-top:2px;font-size:11px;color:' + subColor(light) + ';white-space:nowrap;overflow:hidden;text-overflow:ellipsis">' +
            esc(song.artist) + (song.album ? ' · ' + esc(song.album) : '') + '</div>' +
          '<div style="display:inline-flex;align-items:center;gap:4px;margin-top:4px;padding:2px 7px;border-radius:99px;font-size:9px;' + badgeStyle(light) + '">' +
            '<span style="width:8px;height:8px;border-radius:50%;background:#E60026;display:inline-block"></span>网易云音乐</div>' +
        '</div>' +
        '<div style="width:34px;height:34px;border-radius:50%;background:' + playBg(light) + ';color:' + playColor(light) + ';display:grid;place-items:center;font-size:13px;flex:none">&#9654;</div>' +
      '</div>';
    }).join('') || '<p style="margin:8px 0 0;font-size:12px;opacity:.55">歌曲卡加载中…</p>';
  }
  function renderSongCards(selector){ renderList(document.querySelector(selector), songs); }
  function renderGroups(){
    var hosts = document.querySelectorAll('[data-xs-block]');
    for (var i = 0; i < hosts.length; i++) {
      var index = Number(hosts[i].getAttribute('data-xs-block'));
      renderList(hosts[i], blocks[index] || []);
    }
  }
  function updateCatalog(nextSongs, nextBlocks){
    songs = Array.isArray(nextSongs) ? nextSongs : [];
    blocks = Array.isArray(nextBlocks) ? nextBlocks : [];
    window.XS.songs = songs;
    window.XS.songBlocks = blocks;
    renderGroups();
    renderSongCards('#songs');
  }
  function updateSongs(next){ updateCatalog(next, blocks); }
  window.XS = {
    songs: songs,
    songBlocks: blocks,
    banner: { cover: $coverJson },
    theme: { dark: true, accent: '#FF5A1F' },
    open: function(url){},
    play: play,
    playAll: playAll,
    openReport: openReport,
    dismiss: dismiss,
    renderSongCards: renderSongCards,
    renderGroups: renderGroups,
    updateSongs: updateSongs,
    updateCatalog: updateCatalog
  };
  document.addEventListener('click', function(event){
    var target = event.target && event.target.closest ? event.target.closest('[data-xs-song]') : null;
    if (target) {
      event.preventDefault();
      play(target.getAttribute('data-xs-song'));
    }
  }, true);
  window.addEventListener('load', function(){
    renderGroups();
    if (document.querySelector('#songs')) renderSongCards('#songs');
  });
})();
</script>
</head><body>$fragment</body></html>
"""

private fun BannerSong.toPlayerSong(): Song? {
    if (platform != "netease") return null
    val nid = id.toLongOrNull() ?: return null
    if (nid <= 0L) return null
    return Song(
        id = "banner_netease_$nid",
        title = title.ifBlank { "未知歌曲" },
        artist = artist,
        artistId = -1L,
        album = album,
        albumId = -1L,
        path = "",
        contentUriString = "netease://$nid",
        albumArtUriString = cover.ifBlank { null },
        duration = duration.coerceAtLeast(0) * 1000L,
        mimeType = "audio/mpeg",
        bitrate = null,
        sampleRate = null,
        neteaseId = nid
    )
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
