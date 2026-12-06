package com.theveloper.pixelplay.presentation.banner

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
        when (item.cardAction) {
            "open_report" -> onOpenReport(
                item.actionPayload?.year ?: java.time.Year.now().value
            )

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
            BannerCard(item = list[0], onOpen = { open(list[0]) })
        } else {
            val pager = rememberPagerState(pageCount = { list.size })
            // ⚡ 轮播高度 = 各卡内容实测高度的最大值（未测出前用服务端 height 兜底）
            val measuredHeights = remember { mutableStateMapOf<String, Int>() }
            val pagerHeightDp = list.maxOf { measuredHeights[it.id] ?: it.height }
            LaunchedEffect(list.size) {
                while (true) {
                    delay(6000)
                    if (list.size > 1) {
                        pager.animateScrollToPage((pager.currentPage + 1) % list.size)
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
                    onHeightMeasured = { h -> measuredHeights[item.id] = h }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 4.dp)) {
                repeat(list.size) { index ->
                    val active = index == pager.currentPage
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .size(width = if (active) 16.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) ComposeColor(0xFFFF5A1F)
                                else ComposeColor(0xFF9E9E9E).copy(alpha = 0.35f)
                            )
                    )
                }
            }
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

@Composable
private fun BannerCard(
    item: BannerItem,
    onOpen: () -> Unit,
    onHeightMeasured: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    // ⚡ 高度按 WebView 实际内容自适应：服务端 height 只是兜底初值，内容更矮就收缩，
    //    避免整卡上下大片空白（真机复现的「布局不对」）。
    var contentHeight by remember(item.id) { mutableStateOf(item.height) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(contentHeight.dp)
            .clip(RoundedCornerShape(24.dp))
    ) {
        BannerWebView(
            html = item.html,
            songs = item.songs,
            songBlocks = item.songBlocks,
            scrollEnabled = false,
            onPlay = { },
            onPlayAll = { },
            onOpenReport = { },
            onDismiss = { },
            onContentHeight = { cssHeightPx ->
                // 视口 width=device-width + initial-scale=1 → 1 CSS px ≈ 1 dp
                val dp = (cssHeightPx / context.resources.displayMetrics.density)
                    .toInt().coerceIn(96, 360)
                if (dp != contentHeight) {
                    contentHeight = dp
                    onHeightMeasured(dp)
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        Box(modifier = Modifier.fillMaxSize().clickable { onOpen() })
        // ⚡ 关闭按钮已按用户要求移除（观感差）：Banner 显隐改由「自定义首页」控制。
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
                settings.useWideViewPort = false
                setBackgroundColor(Color.TRANSPARENT)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = android.view.View.OVER_SCROLL_NEVER
                addJavascriptInterface(bridge, "XSBannerNative")
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        measureContentHeight(view)
                    }

                    override fun onLoadResource(view: WebView, url: String?) {
                        measureContentHeight(view)
                    }

                    private fun measureContentHeight(view: WebView) {
                        view.evaluateJavascript(
                            "(document.documentElement||document.body).scrollHeight"
                        ) { value ->
                            val px = value?.trim('"', ' ')?.toIntOrNull() ?: return@evaluateJavascript
                            contentHeightRef.value(px)
                        }
                    }
                }
                loadDataWithBaseURL(
                    "https://xiangsudev.cn/",
                    wrapBannerHtml(html, songsJson, blocksJson),
                    "text/html",
                    "utf-8",
                    null
                )
            }
        },
        update = { web ->
            web.isVerticalScrollBarEnabled = scrollEnabled
        }
    )
}

private fun wrapBannerHtml(fragment: String, songsJson: String, blocksJson: String): String = """
<!doctype html>
<html><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover">
<style>
  html,body{margin:0;padding:0;background:transparent;-webkit-text-size-adjust:100%;
    font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Helvetica Neue",sans-serif}
  *{box-sizing:border-box} img{max-width:100%}
</style>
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
    banner: { cover: '' },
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
