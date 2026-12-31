# `:lyrics` 模块文档

中文 | [English](README_EN.md)

`:lyrics` 模块提供 `NativeLyricsView`、TTML 歌词解析器和 `LyricSong` 数据模型，支持逐字扫光、焦点滚动、对唱、和声、间奏、Ruby 注音以及译文和音译。

## 依赖配置

模块使用 `compileSdk = 35`、`minSdk = 26` 和 JVM 17，依赖仓库需要包含 `google()` 和 `mavenCentral()`。本仓库使用的构建版本为 Gradle 8.11.1、AGP 8.7.3、Kotlin 2.1.0。

**按源码接入**

把 `lyrics/` 放入宿主工程，在 `settings.gradle.kts` 中加入 `include(":lyrics")`，在宿主模块添加：

```kotlin
dependencies {
    implementation(project(":lyrics"))
}
```

**按 AAR 接入**

在仓库根目录运行 `./gradlew :lyrics:assembleRelease`（Windows 用 `.\gradlew.bat`），把产物 `lyrics/build/outputs/aar/lyrics-release.aar` 放入宿主模块的 `libs/`，并补齐以下依赖：

```kotlin
dependencies {
    implementation(files("libs/lyrics-release.aar"))
    implementation("com.google.budoux:budoux:0.10.5")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
}
```

版本与 [模块构建文件](build.gradle.kts) 一致。

## 接入示例

在主线程协程里调用 `mountLyrics`：后台解析并预处理歌词，准备好之后读取当前播放位置并挂载 View。切歌时取消旧任务，或在提交前核对曲目 ID。Compose 页面可以在 `AndroidView` 里挂载同一个 `NativeLyricsView`。

```kotlin
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import io.github.zennmn.lyrickt.NativeLyricsView
import io.github.zennmn.lyrickt.TtmlLyricsParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PlaybackSample(val positionMs: Long, val playing: Boolean)

suspend fun FrameLayout.mountLyrics(
    xml: String,
    readPlayback: () -> PlaybackSample,
    requestSeek: (targetMs: Long) -> Unit,
): NativeLyricsView {
    val prepared = withContext(Dispatchers.Default) {
        NativeLyricsView.prepareSong(TtmlLyricsParser.parse(xml, preferredLanguage = "zh-Hans"))
    }
    val sample = readPlayback()
    val view = NativeLyricsView(context).apply {
        onSeek = requestSeek
        setPreparedSong(prepared, sample.positionMs, sample.playing)
    }
    addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    return view
}
```

## 播放器同步

所有歌词和播放位置均使用同一媒体时间轴上的毫秒值。View 的方法和回调都在主线程调用。

| 宿主事件 | 调用方式 |
| --- | --- |
| 进度采样、开始播放、暂停或缓冲变化 | `syncPlayback(positionMs, playing)`。默认由组件在两次上报之间推进内部时钟。 |
| 播放时由宿主提供逐帧位置（可选） | 设置 `playbackPositionReader`，回调返回播放器的毫秒位置。返回 `null` 时保持当前歌词位置。播放状态和跳转继续通过对应方法上报。 |
| 逐字扫光提前量 | `wordLeadMs` 默认为 0 毫秒。正值只提前正文和注音的扫光。文字上浮、行焦点、间奏和跳转目标保持原时序。 |
| 歌词整体偏移 | `lyricOffsetMs` 默认为 0 毫秒。正值延后，负值提前；修改后会自动刷新渲染。宿主可从 `LyricSong.audioOffsets` 选取适用值，切歌或切换音频格式时重新设置。播放进度仍使用媒体时间；点击和长按回调自动换算为 `(line.begin + lyricOffsetMs).coerceAtLeast(0L)`。 |
| 单曲循环或外部跳转（当前无预览） | `syncPlayback(positionMs, playing, discontinuity = true)`。 |
| 用户点击歌词 | `onSeek(targetMs)` 回调换算后的目标媒体时间 `(line.begin + lyricOffsetMs).coerceAtLeast(0L)`，组件已切到预览状态，宿主执行一次播放器跳转。 |
| 拖动进度条 | 每次移动调用 `previewSeek(targetMs, dragging = true)`。组件每帧使用最新位置，暂时关闭距离模糊和点句交互，不触发 `onSeek`。 |
| 松开进度条 | 用松手位置调用 `previewSeek(targetMs)` 退出拖动态并保留预览，再向播放器发送一次跳转请求。单参数调用等同于 `dragging = false`。 |
| 跳转完成 | `confirmSeek(actualPositionMs, playing, requestedPositionMs = targetMs)`，传入播放器接受跳转后的实际位置和对应请求目标。 |
| 跳转失败或取消拖动 | `confirmSeek(actualPositionMs, playing)` 恢复到实际位置。宿主需要确保结束的是最新一次请求。 |

只读属性 `isScrubbing` 表示是否正在拖动。松手后它会变为 `false`，此时预览仍可等待播放器确认。预览期间可以继续调用 `syncPlayback`。点句预览超过 8 秒未确认会自动回到最近的播放器位置，进度条预览由宿主主动结束。连续跳转时建议给请求编号并丢弃旧回调，避免重复跳转到同一位置时无法仅靠 `requestedPositionMs` 区分。

## 主要 API

| API | 说明 |
| --- | --- |
| `TtmlLyricsParser.parse(xml, preferredLanguage)` | 挂起函数，解析 TTML 歌词。`preferredLanguage` 用于选取译文和音译，默认 `zh-Hans`。也可以传入 `TtmlLyricsOptions` 配置可选的 QRC/LRC 注解合并。 |
| `LyricSong` | 结构化歌词模型，可直接构造传入。`timing` 取值 `Word`、`Line` 或 `None`。`LyricLine.main` 和 `background` 同属一行，逐字时间和逐字音译放在各自的 `LyricVoice.tokens` 中，整句译文和音译放在对应 `LyricVoice` 上。 |
| `setSong(song, positionMs, playing)` | 切歌时安装歌词并重置时钟，传 `null` 清空。 |
| `replaceSong(song)` | 替换同一首歌的时间轴或注解，保留进行中的跳转预览和手动滚动位置。 |
| `NativeLyricsView.prepareSong(song)` | 在工作线程整理声部、行顺序和时间线，优先准备开头的断行。多个视图可复用同一份 `PreparedSong`，各自维护播放时钟。 |
| `NativeLyricsView.prepareSong(song, initialLyricTimeMs)` | 从歌曲中途进入时，传入预计的歌词时间 `(positionMs - lyricOffsetMs).coerceAtLeast(0L)`，优先准备附近的断行。此值只决定准备顺序，安装时仍需传入最新的媒体位置。 |
| `setPreparedSong(prepared, positionMs, playing)`、`replacePreparedSong(prepared)` | 在主线程安装或替换已预处理的歌词。 |
| `showAnnotations(translation, pronunciation)` | 分别控制译文和音译。定时歌词在原位切换，行内音译能放下时保留正文断行。 |
| `setLightweightMode(enabled)` | 关闭距离模糊和装饰动效，保留逐字扫光。 |
| `setMotionPaused(paused)` | 暂停或恢复帧轮询、动效、滚动弹簧与点句预览超时，保持当前画面；显式进度上报和排版变更仍会生效。 |
| `setDistanceBlur(enabled, offsetPx)` | 独立控制距离模糊，并以像素增减模糊半径。默认启用，偏移为 0。需要 Android 12（API 31）或更新版本。 |
| `backdropLuminanceAt(x, y)` | 子类可按视图内的像素坐标返回局部 SDR 亮度（`0f..1f`），默认值 `0f` 不衰减辉光。浅色背景会减弱光晕和额外的 HDR 高光，正文的 SDR 基准亮度保持不变。建议从缓存取值，避免在绘制时读回 GPU 像素。 |
| [`hdrHeadroom`](#hdr) | 当前 HDR 可用亮度与 SDR 白色亮度的比值。默认 `1f`，上限为 `NativeLyricsView.MAX_HDR_HEADROOM`（`3f`）。 |
| `setTypography(value)` | 自定义字号、行距和左右边距，立即触发重排。 |
| `setFocusCenter(centerPx)` | 指定相对 View 顶部的焦点纵坐标（例如双栏页面里对齐封面中心）。传 `null` 使用竖屏默认位置。 |
| `focusTop(rowHeight)`（`protected open`） | 子类可根据实测行高返回焦点行顶部的目标纵坐标，单位为像素。默认按设置的焦点居中，未设置时使用 `paddingTop`。 |
| `setViewport(centerPx, typography)` | 合并更新焦点和排版。容器尺寸已确定时可在安装歌词前调用。 |
| `setBottomObstruction(insetPx)` | 传入底部被播放控件遮挡的像素高度，歌词和间奏会按 `height - insetPx` 裁切。传 `0` 恢复。 |
| `NativeLyricsView(context, theme, applyViewportFade)` | 可选。实现 `LyricInkTheme` 自定义字体、点击态背景和译文来源图标。边缘渐隐默认启用，宿主自带渐隐时可传 `false`。 |
| `setFontWeight(weight)`、`refreshTypeface()` | 设置字重。主题字体加载完成或替换后调用 `refreshTypeface()`，以当前播放状态重新排版。 |
| `onLyricLongPress`、`onUserScroll` | 可选。长按回调收到换算后的媒体时间 `(line.begin + lyricOffsetMs).coerceAtLeast(0L)`，返回 `true` 表示消费事件；手动拖动列表时触发 `onUserScroll`。 |

源码入口：[NativeLyricsView](src/main/java/io/github/zennmn/lyrickt/NativeLyricsView.kt)、[TtmlLyricsParser](src/main/java/io/github/zennmn/lyrickt/NativeTtmlParser.kt)、[LyricSong](src/main/java/io/github/zennmn/lyrickt/LyricSong.kt)。

## 时码与逐字显示

TTML 时间可写为冒号时码、裸秒或带 `ms`、`s`、`m`、`h` 单位的数值。例如 `00:01.500`、`1.5`、`1.5s` 和 `1500ms` 均表示 1500 毫秒。冒号时码不能再加单位。

TTML 中的行内 Ruby 注音会解析到 `LyricToken.ruby`。直接构造 `LyricSong` 时，每个 `LyricRuby` 可选填 `begin` 和 `end`（毫秒）。普通音译继续使用 `pronunciation` 字段。

- **主唱与和声**按各自的词时扫光。和声先唱时整组提前展开，和声在主唱上方。没有词时的声部使用声部时间，再回退到行时间。
- **双行高亮**要求相邻歌词组的演唱区间重叠至少 50 ms，和声尾音也计入。重叠不足 50 ms 或首尾相接时直接交接焦点，保留原始词时。末句结束后取消高亮，歌词仍可浏览和点击。
- **切句与扫光**各自控制亮度。行焦点亮度随位移和缩放变化，首字按时扫亮。自然播放时，扫光可略微跨过短词隙，换句时补完已开始的尾字。点句和拖动直接显示目标时刻。
- **长音辉光**沿用 AMLL 动效。主唱或和声以长音开头时，光晕随该声部的扫光起亮，不必等待整行移动。1～2 秒长音的字外光晕更明显，最低扩散半径为 0.13 em。组件提前缓存即将显示的字形，绘制可见行时不会等待后台任务。
- **拆分音节**保留各自的扫光时间。同一个英文单词拆成多个 `span` 时，相邻音节间隔不超过 300 ms 就合并判定长音，辉光连续播放。超过 300 ms、遇到空格或换行时分开判定。

## HDR

逐字歌词（`timing = "Word"`）可在 Android 13（API 33）及以上的硬件加速画布上使用 HDR。只有长音已扫亮的笔画和内层光晕会超过 SDR 白色亮度。普通扫光和未唱部分保持原有亮度。

宿主负责启用和恢复 HDR 窗口、获取当前可用亮度比值，并在合成时保留超过 SDR 白色的高光。窗口或亮度余量变化时，在主线程更新视图。下面的函数由宿主调用。

```kotlin
import io.github.zennmn.lyrickt.NativeLyricsView

fun onHdrOutputChanged(view: NativeLyricsView, hdrActive: Boolean, availableRatio: Float) {
    view.hdrHeadroom = if (hdrActive) availableRatio else 1f
}
```

例如，当前输出可达到 SDR 白色亮度的 1.6 倍时传入 `1.6f`。退出 HDR 或无法确定余量时设为 `1f`。仅设置此属性不会切换窗口模式。软件绘制、轻量模式、拖动预览和 `setMotionPaused(true)` 期间均不施加 HDR 增益。

## 自定义排版

旋转屏幕、分屏或宽屏双栏布局下，宿主可以按当前容器尺寸计算字号和边距并调用 `setTypography`：

```kotlin
import io.github.zennmn.lyrickt.InlinePronunciationLayout
import io.github.zennmn.lyrickt.LyricTypography

lyricsView.setTypography(
    LyricTypography(
        mainTextSizeSp = 42f,
        backgroundTextSizeSp = 28f,
        translationTextSizeSp = 22f,
        pronunciationTextSizeSp = 20f,
        lineSpacingDp = 16f,
        leftContentInsetDp = 40f,
        rightContentInsetDp = 32f,
        backgroundTranslationTextSizeSp = 16f,
        backgroundPronunciationTextSizeSp = 16f,
        inlinePronunciationLayout = InlinePronunciationLayout.CENTERED,
    ),
)
```

| 参数 | 单位 | 默认值与说明 |
| --- | --- | --- |
| `mainTextSizeSp` | sp | 主歌词字号，定时歌词 34，纯文本 20。间奏点随主歌词字号缩放。 |
| `backgroundTextSizeSp` | sp | 和声字号，定时歌词 22，纯文本 16。 |
| `translationTextSizeSp` | sp | 主唱译文字号，定时歌词 20，纯文本 15。 |
| `pronunciationTextSizeSp` | sp | 主唱音译字号，定时歌词 20，纯文本整行音译 15。 |
| `backgroundTranslationTextSizeSp`、`backgroundPronunciationTextSizeSp` | sp | 和声译文和音译字号，定时歌词默认均为 14，纯文本默认均为 13。 |
| `inheritBackgroundAnnotationSizes` | 布尔值 | 默认 `true`。未指定和声注解字号时，继承显式设置的主唱注解字号。 |
| `textSizeOffsetSp` | sp | 默认 0。按主唱字号的变化比例缩放各声部、注解及间奏点。 |
| `lineSpacingDp` | dp | 歌词行之间的额外间距，定时歌词 20，纯文本 14。纯文本行内另有 4 dp 底部留白，默认段内行距合计约 18 dp。 |
| `lineSpacingOffsetDp` | dp | 默认 0。加到歌词行间距上，结果最低为 0。 |
| `leftContentInsetDp`、`rightContentInsetDp` | dp | 左右内容边距，定时歌词各 32，纯文本正文和创作者行各 24。 |
| `inlinePronunciationLayout` | 枚举 | 逐字内联音译列内对齐方式，默认 `CENTERED`（居中）；`AMLL` 向列起点对齐并与音译共享同一条竖直扫字线。 |

省略或传 `null` 的字段沿用默认值。字号须为有限正数，基础间距和边距须为有限非负数。两个偏移接受有限的正负数。更新后会立即重新测量和换行，手动浏览时保留当前可见锚点。传 `LyricTypography()` 可恢复默认排版。

纯文本（`timing == "None"`）按输入顺序阅读。将 `LyricLine.sectionBreakBefore` 设为 `true` 可另起一段，默认值为 `false`。TTML 解析器会标记后续非空 `<div>` 的首行。显示时，首尾空行会被丢弃，两条歌词之间的连续空行合并为一次分段。只要主唱或和声含有正文、词元文字、译文或音译，就会保留该行。段首额外留出 18 dp，默认段间距约 36 dp。创作者行使用 14 sp 字号，与上一行之间也有段间距。

新安装的纯文本歌词从顶部开始。首行上方至少留出 24 dp，启用边缘渐隐时避开顶部 10% 的渐隐区，双栏也使用顶部渐隐。末行下方在宿主遮挡区域之外另留 32 dp。纯文本行支持滚动阅读，点击和长按均不会触发歌词回调。
