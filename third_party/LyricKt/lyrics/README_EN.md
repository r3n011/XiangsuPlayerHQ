# `:lyrics` Module Guide

[中文](README.md) | English

The `:lyrics` module provides `NativeLyricsView`, a TTML lyrics parser, and the `LyricSong` model, with support for word-by-word sweep, focus scrolling, duets, background vocals, interludes, Ruby annotations, translations, and pronunciations.

## Dependencies

The module targets `compileSdk = 35`, `minSdk = 26`, and JVM 17, with `google()` and `mavenCentral()` configured. This repository builds with Gradle 8.11.1, AGP 8.7.3, and Kotlin 2.1.0.

**Source module**

Copy `lyrics/` into your project, add `include(":lyrics")` to `settings.gradle.kts`, and add the dependency in your host module:

```kotlin
dependencies {
    implementation(project(":lyrics"))
}
```

**AAR**

Run `./gradlew :lyrics:assembleRelease` (`.\gradlew.bat` on Windows) from the repository root, copy `lyrics/build/outputs/aar/lyrics-release.aar` into your host module's `libs/`, and declare its runtime dependencies:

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

Dependency versions match [lyrics/build.gradle.kts](build.gradle.kts).

## Minimal Example

Call `mountLyrics` from a main-thread coroutine. Parsing and preparation run on `Dispatchers.Default`, and the view is created and bound on the main thread. Cancel pending loads on track changes or verify the track ID before attaching. Compose screens can mount the same `NativeLyricsView` via `AndroidView`.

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

## Playback Synchronization

All timestamps are in milliseconds on the same media timeline. View methods and callbacks run on the main thread.

| Host event | Call |
| --- | --- |
| Position sample, play, pause, or buffering change | `syncPlayback(positionMs, playing)`. By default, the view advances its own clock between samples. |
| Host position on each playing frame (optional) | Set `playbackPositionReader` to a callback that returns the player position in milliseconds. Return `null` to hold the displayed position. Continue reporting playback state and seeks through their corresponding methods. |
| Word sweep lead | `wordLeadMs` defaults to 0 ms. Positive values advance only the sweep over lyrics and readings. Word lift, line focus, interludes, and seek targets keep their original timing. |
| Overall lyric offset | `lyricOffsetMs` defaults to 0 ms. Positive values delay lyrics and negative values advance them; updating it automatically refreshes rendering. The host can select a value from `LyricSong.audioOffsets` and should update it when the track or audio format changes. Playback samples stay in media time, while tap and long-press callbacks return the shifted media time `(line.begin + lyricOffsetMs).coerceAtLeast(0L)`. |
| Track loop or external seek (no active preview) | `syncPlayback(positionMs, playing, discontinuity = true)`. |
| User taps a lyric line | `onSeek(targetMs)` receives the shifted target media time `(line.begin + lyricOffsetMs).coerceAtLeast(0L)`. The view enters seek preview automatically; trigger a player seek in the host. |
| User drags the seek bar | Call `previewSeek(targetMs, dragging = true)` on each move. The view uses the latest position per frame, suspends distance blur and line gestures, and does not call `onSeek`. |
| User releases the seek bar | Call `previewSeek(targetMs)` with the release position to end dragging and hold the preview, then send one seek request to the player. The single-argument call is equivalent to passing `dragging = false`. |
| Seek accepted by player | `confirmSeek(actualPositionMs, playing, requestedPositionMs = targetMs)` with the player's reported position and the requested target. |
| Seek failed or scrub cancelled | `confirmSeek(actualPositionMs, playing)` to return to the real position. Ensure you only finish the latest request. |

The read-only `isScrubbing` flag tracks the drag. After release it becomes `false` even if the preview is still awaiting confirmation. Continue calling `syncPlayback` during a preview. Tap previews expire after 8 seconds and return to the latest player position. The host ends seek bar previews explicitly. Track a request ID and ignore stale responses when seeking in quick succession, since `requestedPositionMs` cannot distinguish repeated seeks to the same position.

## API Reference

| API | Description |
| --- | --- |
| `TtmlLyricsParser.parse(xml, preferredLanguage)` | Suspend function that parses TTML lyrics. `preferredLanguage` selects translations and pronunciations (default `"zh-Hans"`). Pass `TtmlLyricsOptions` for optional QRC/LRC annotation merging. |
| `LyricSong` | Structured lyric model that can be passed directly. `timing` is `"Word"`, `"Line"`, or `"None"`. `LyricLine.main` and `background` belong to the same row; word timings and inline pronunciations live in `LyricVoice.tokens`, and line-level translation/pronunciation live on `LyricVoice`. |
| `setSong(song, positionMs, playing)` | Installs a new track and resets the clock. Pass `null` to clear. |
| `replaceSong(song)` | Updates timings or annotations for the same track while keeping active seek previews and manual scroll position. |
| `NativeLyricsView.prepareSong(song)` | Aligns voices, orders rows, compiles the timeline, and prepares the opening line breaks on a worker thread. Views can share a `PreparedSong` while keeping independent playback cursors. |
| `NativeLyricsView.prepareSong(song, initialLyricTimeMs)` | When opening mid-song, pass the estimated lyric time `(positionMs - lyricOffsetMs).coerceAtLeast(0L)` to prioritize nearby line breaks. This hint only affects preparation order. Supply the latest media position when installing the song. |
| `setPreparedSong(prepared, positionMs, playing)` / `replacePreparedSong(prepared)` | Installs or replaces a pre-prepared song on the main thread. |
| `showAnnotations(translation, pronunciation)` | Toggles translations and pronunciations independently. Timed rows transition in place and keep the original line breaks whenever inline readings fit. |
| `setLightweightMode(enabled)` | Disables distance blur and decorative motion while keeping word sweep. |
| `setMotionPaused(paused)` | Pauses or resumes frame polling, animations, scroll springs, and tap-preview expiry while holding the current presentation; explicit playback samples and layout updates still apply. |
| `setDistanceBlur(enabled, offsetPx)` | Toggles distance blur and adjusts its radius in pixels. Enabled by default with a zero offset. Requires Android 12 (API 31) or newer. |
| `backdropLuminanceAt(x, y)` | Override to return local SDR luminance (`0f..1f`) at pixel coordinates relative to this view. The default `0f` leaves the glow unchanged. Bright backgrounds reduce the halo and the extra HDR highlights while preserving the text's SDR baseline. Use cached values to avoid GPU readbacks during drawing. |
| [`hdrHeadroom`](#hdr) | Ratio of currently available HDR luminance to SDR white. Defaults to `1f` and caps at `NativeLyricsView.MAX_HDR_HEADROOM` (`3f`). |
| `setTypography(value)` | Overrides text sizes, row spacing, and horizontal insets, reflowing the current lyrics immediately. |
| `setFocusCenter(centerPx)` | Sets the focus Y coordinate in pixels relative to the view top (e.g., to align with album art in a two-pane layout). Pass `null` for the default portrait anchor. |
| `focusTop(rowHeight)` (`protected open`) | Subclasses can use the measured row height to return the target Y coordinate of the focused row's top edge in pixels. By default, the row is centered on the configured focus or starts at `paddingTop` if no center is set. |
| `setViewport(centerPx, typography)` | Updates focus center and typography together. Can be called before installing a song once container dimensions are known. |
| `setBottomObstruction(insetPx)` | Clips lyrics and interludes above bottom overlay controls (`height - insetPx`). Pass `0` to restore full height. |
| `NativeLyricsView(context, theme, applyViewportFade)` | Implement `LyricInkTheme` to supply custom typefaces, row press backgrounds, and attribution icons. Edge fading is enabled by default. Pass `false` when the host supplies its own fade. |
| `setFontWeight(weight)` / `refreshTypeface()` | Sets the font weight. Call `refreshTypeface()` after the theme loads or replaces a font to reflow the rows at the current playback state. |
| `onLyricLongPress` / `onUserScroll` | Optional callbacks. Long-press receives the shifted media time `(line.begin + lyricOffsetMs).coerceAtLeast(0L)` and returns `true` if consumed; `onUserScroll` fires when dragging starts. |

Source entry points: [NativeLyricsView](src/main/java/io/github/zennmn/lyrickt/NativeLyricsView.kt), [TtmlLyricsParser](src/main/java/io/github/zennmn/lyrickt/NativeTtmlParser.kt), and [LyricSong](src/main/java/io/github/zennmn/lyrickt/LyricSong.kt).

## Timestamps and word highlighting

TTML accepts clock times, bare seconds, and numbers with a single `ms`, `s`, `m`, or `h` suffix. For example, `00:01.500`, `1.5`, `1.5s`, and `1500ms` all mean 1500 milliseconds. Clock times cannot take a suffix.

Inline TTML Ruby annotations are parsed into `LyricToken.ruby`. When constructing `LyricSong` manually, each `LyricRuby` accepts optional `begin` and `end` timestamps in milliseconds. Plain romanization uses `pronunciation`.

- **Lead and backing vocals** follow their own word timestamps. When backing vocals start first, the group opens early with the backing text above the lead. A voice without word timings uses its own time range or falls back to the line timing.
- **Adjacent groups** can share the highlight when their vocals overlap by at least 50 ms, including backing tails. Shorter overlaps and touching boundaries pass focus directly to the next group without changing word times. After the final line, the highlight clears and lyrics remain available for scrolling and tapping.
- **Row focus and word brightness** change independently. Focus brightness follows row movement and scale. The first word lights up on time. During playback, the sweep can anticipate short gaps and finish a word already in progress at a line change. Taps and scrubs show the target time directly.
- **Sustained notes** retain AMLL motion. A sustained opening word in either voice starts glowing with its own sweep, even if the row has yet to move. Notes lasting 1–2 seconds have a stronger outer halo with a minimum radius of 0.13 em. The view preloads upcoming glyphs without making visible rows wait for background work.
- **Split syllables** keep their individual sweep times. When multiple `span` elements form one English word, adjacent syllables up to 300 ms apart qualify together for one continuous glow. A longer gap, a space or a line break separates the groups.

## HDR

Word-timed lyrics (`timing = "Word"`) support HDR on a hardware-accelerated canvas running Android 13 (API 33) or later. Only the swept strokes of sustained notes and their inner halos can exceed SDR white. Ordinary sweeps and unsung text keep their usual brightness.

The host enables and restores the HDR window, obtains the currently available ratio and preserves highlights above SDR white during compositing. Call this example function on the main thread when the window mode or available headroom changes.

```kotlin
import io.github.zennmn.lyrickt.NativeLyricsView

fun onHdrOutputChanged(view: NativeLyricsView, hdrActive: Boolean, availableRatio: Float) {
    view.hdrHeadroom = if (hdrActive) availableRatio else 1f
}
```

For example, pass `1.6f` when the output can reach 1.6 times SDR white. Reset the value to `1f` when leaving HDR or when the ratio is unknown. Setting this property alone does not switch the window mode. HDR gain stays off during software rendering, lightweight mode, scrubbing and `setMotionPaused(true)`.

## Custom Typography

For rotation, split-screen, or wide two-pane layouts, compute sizes for the current viewport and call `setTypography` on the main thread:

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

| Field | Unit | Default and behavior |
| --- | --- | --- |
| `mainTextSizeSp` | sp | Primary lyric text: 34 for timed lyrics, 20 for plain text. Interlude dots scale with this value. |
| `backgroundTextSizeSp` | sp | Background vocals use 22 for timed lyrics and 16 for plain text. |
| `translationTextSizeSp` | sp | Lead translations: 20 for timed lyrics, 15 for plain text. |
| `pronunciationTextSizeSp` | sp | Lead pronunciations use 20 for timed lyrics and 15 for plain-text line pronunciations. |
| `backgroundTranslationTextSizeSp` / `backgroundPronunciationTextSizeSp` | sp | Background translations and pronunciations both default to 14 for timed lyrics and 13 for plain text. |
| `inheritBackgroundAnnotationSizes` | Boolean | Defaults to `true`. Background annotations use explicitly set lead annotation sizes if they have no override of their own. |
| `textSizeOffsetSp` | sp | Defaults to 0. Scales all voices, annotations, and interlude dots in proportion to the change in lead text size. |
| `lineSpacingDp` | dp | Extra spacing between rows defaults to 20 for timed lyrics and 14 for plain text. Each plain-text row also has 4 dp of bottom padding, giving about 18 dp between lines in a paragraph. |
| `lineSpacingOffsetDp` | dp | Defaults to 0. Adds to the spacing between lyric rows, with a minimum result of 0. |
| `leftContentInsetDp` / `rightContentInsetDp` | dp | Each side defaults to 32 for timed lyrics and 24 for plain-text lyrics and their credits. |
| `inlinePronunciationLayout` | enum | Column alignment for timed inline pronunciation: `CENTERED` by default, or `AMLL` to align to the column start with a shared vertical sweep. |

Any omitted or `null` field keeps its default. Text sizes must be finite positive numbers. Base spacing and insets must be finite and nonnegative. Both offsets accept finite positive or negative values. Existing rows are remeasured and rewrapped immediately while preserving the visible anchor during manual browsing. Pass `LyricTypography()` to reset to defaults.

Plain text (`timing == "None"`) follows the input order. Set `LyricLine.sectionBreakBefore` to `true` to start a paragraph. It defaults to `false`. The TTML parser marks the first line of each subsequent nonempty `<div>`. The reader drops leading and trailing blank lines and turns one or more blank lines between lyrics into a single paragraph break. A row is retained if either voice contains text, token text, a translation, or a pronunciation. Paragraphs have an extra 18 dp above them, giving about 36 dp between paragraphs by default. Writer credits use 14 sp and the same paragraph spacing.

A newly installed plain-text song opens at the top. The first row has at least 24 dp above it and clears the top 10% fade when enabled, including in two-pane layouts. The last row has 32 dp of space above any bottom obstruction. Readers can scroll freely. Taps and long presses do not invoke lyric callbacks.
