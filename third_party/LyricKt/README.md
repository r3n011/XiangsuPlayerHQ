# LyricKt

中文 | [English](README_EN.md)

Android 原生歌词组件，提供 `NativeLyricsView`、TTML 解析器和 `LyricSong` 数据模型，支持逐字扫光、焦点滚动、对唱、和声、间奏、Ruby 注音以及译文和音译。可作为 Gradle 模块或 AAR 接入。

## 环境要求

- `minSdk = 26`（距离模糊需要 Android 12 / API 31 及以上）
- `compileSdk = 35`
- JDK 17

## 构建 AAR

```powershell
.\gradlew.bat :lyrics:assembleRelease
```

macOS 和 Linux 运行 `./gradlew :lyrics:assembleRelease`。构建产物在 `lyrics/build/outputs/aar/lyrics-release.aar`。

## 接入方式

**按源码模块接入**

将 `lyrics/` 目录放入宿主工程，在 `settings.gradle.kts` 中加入 `include(":lyrics")`，再在宿主模块的 `build.gradle.kts` 添加依赖：

```kotlin
dependencies {
    implementation(project(":lyrics"))
}
```

**按 AAR 接入**

把 `lyrics-release.aar` 放到宿主模块的 `libs/` 目录。本地 AAR 不携带传递依赖，需要在宿主模块手动加上以下依赖：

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

## 播放与显示

- 切句速度随句间节奏调整。点句时各行按跳转方向错峰移动，手动浏览后平稳回到当前句。
- 逐字扫光跟随演唱时码，首字不必等整行滚动到位。相邻歌词组的演唱区间重叠至少 50 ms 时才会同时高亮。
- 主唱和和声的长音辉光随扫光起亮，增强了 1～2 秒长音的字外光晕。同一英文单词的相邻音节间隔不超过 300 ms 时共享一次辉光，各音节保留原时码。
- 拖动进度条时可实时预览歌词。宿主可提供局部背景亮度，让浅色背景上的辉光更柔和。
- 默认使用 SDR。宿主已有 HDR 输出时，可通过 [`hdrHeadroom`](lyrics/README.md#hdr) 为已扫亮的长音笔画和内层光晕提供额外亮度。此功能需要 Android 13（API 33）及以上和硬件加速。

## 歌词断行

ICU 判断可换行位置，BudouX 离线分析中文、日文和泰文短语。纯汉字片段参考 `LyricSong.language` 选择日文、简中或繁中模型。译文独立分词。

保留显式换行，优先减少行数，再兼顾词组完整和行宽，避免因标点留下过短的行。原文偏向均衡，翻译偏向保留短语，音译偏向空格。逐字歌词优先在词列间换行，同一句的不同唱法可按各自停顿选择断点。单列超宽时，正文和 Ruby 注音也可在列内折行，原有时码保持不变。

在后台线程调用 `NativeLyricsView.prepareSong(song, initialLyricTimeMs)` 可优先准备播放位置附近的断行。省略时间时从开头准备。视图挂载后，组件会在后台补齐其余断点，并提前缓存即将显示的字形。直接在主线程设置歌曲时，先使用缓存或 ICU 排版。模型不可用时回退到可用模型或 ICU。

可选调用 `lyricsView.setProtectedPhrases(listOf("周杰伦", "New York"))` 保护能放进一行的词组。按原文精确匹配，区分大小写。每次调用替换当前视图的词表，传入 `emptyList()` 清空。

## 基本用法

在后台线程解析并预处理歌词，回到主线程安装到 `NativeLyricsView`。播放状态或进度更新时调用 `syncPlayback(positionMs, playing)`，点击歌词时通过 `onSeek` 触发播放器跳转：

```kotlin
val prepared = withContext(Dispatchers.Default) {
    val song = TtmlLyricsParser.parse(xml, preferredLanguage = "zh-Hans")
    NativeLyricsView.prepareSong(song)
}

val lyricsView = NativeLyricsView(context).apply {
    onSeek = { targetMs -> player.seekTo(targetMs) }
    setPreparedSong(prepared, player.currentPosition, player.isPlaying)
}
container.addView(lyricsView, LayoutParams(MATCH_PARENT, MATCH_PARENT))
```

Jetpack Compose 页面可以通过 `AndroidView` 挂载同一个 `NativeLyricsView`。如果已有结构化歌词数据，也可以直接构造 `LyricSong` 传入，不经过 TTML 解析器。

拖动时调用 `lyricsView.previewSeek(targetMs, dragging = true)`。松手时调用 `lyricsView.previewSeek(targetMs)` 并向播放器发送一次跳转请求。点句和拖动跳转完成后，调用 `lyricsView.confirmSeek(actualPositionMs, playing, requestedPositionMs = targetMs)` 确认实际位置。

完整的播放器同步协议、API 列表、自定义主题和排版参数见 [lyrics/README.md](lyrics/README.md)。

## 致谢

- [AMLL (Apple Music-like Lyrics)](https://github.com/amll-dev/applemusic-like-lyrics) 提供了逐字上浮、长音辉光、间奏点、行高亮和排版的基础实现。
- [MelismaKit](https://github.com/kmgcc/melismakit) 提供了动态切句弹簧、双向错峰、扫光衔接、注解过渡和字形预热的实现参考。
- [bezier-easing](https://github.com/gre/bezier-easing)：`AmllWordMotion.kt` 中的三次贝塞尔曲线求解参考自该项目。
- [Fantastic-Android](https://github.com/kid141252010/Fantastic-Android)

## 开源许可

本项目以 GNU Affero General Public License v3.0（仅限第 3 版，`AGPL-3.0-only`）分发，完整协议见 [LICENSE](LICENSE)。AMLL 和 MelismaKit 的移植说明及其他第三方组件许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

分发 AAR 时，请同时附带许可证、第三方声明以及该构建对应的完整源码。
