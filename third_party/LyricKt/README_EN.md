# LyricKt

[中文](README.md) | English

A native Android lyrics library providing `NativeLyricsView`, a TTML parser, and the `LyricSong` data model, with support for word-by-word sweep, focus scrolling, duets, background vocals, interludes, Ruby annotations, translations, and pronunciations. Available as a Gradle module or AAR.

## Requirements

- `minSdk = 26` (distance blur requires Android 12 / API 31+)
- `compileSdk = 35`
- JDK 17

## Building the AAR

```powershell
.\gradlew.bat :lyrics:assembleRelease
```

On macOS and Linux, run `./gradlew :lyrics:assembleRelease`. The output AAR is written to `lyrics/build/outputs/aar/lyrics-release.aar`.

## Integration

**As a Gradle module**

Copy `lyrics/` into your project, add `include(":lyrics")` to `settings.gradle.kts`, and depend on it from your app module:

```kotlin
dependencies {
    implementation(project(":lyrics"))
}
```

**As an AAR**

Place `lyrics-release.aar` under your app module's `libs/` directory. Local AAR files do not carry transitive dependencies, so declare the required dependencies in the same module:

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

## Playback and rendering

- Scroll speed follows the spacing between lines. Tapping a line staggers the rows in the direction of the jump. After manual scrolling, the view returns to the current line without bouncing.
- The first word lights up on its own timestamp while the row is still moving. Adjacent lyric groups can share the highlight when their vocals overlap by at least 50 ms.
- Sustained notes in lead and backing vocals glow as the sweep begins. Notes lasting 1–2 seconds have a stronger outer halo. Adjacent syllables of an English word share one pulse across gaps of up to 300 ms and keep their original timestamps.
- Hosts can preview lyrics while scrubbing and supply local background luminance to soften the glow over bright areas.
- The view uses SDR by default. Hosts with active HDR output can set [`hdrHeadroom`](lyrics/README_EN.md#hdr) to brighten the swept strokes and inner halo of sustained notes. This feature requires hardware acceleration on Android 13 (API 33) or later.

## Line wrapping

ICU identifies line breaks and BudouX analyzes Chinese, Japanese and Thai phrases offline. For runs of Han characters without kana, `LyricSong.language` helps select the Japanese, Simplified Chinese or Traditional Chinese model. Translations are analyzed independently.

Wrapping preserves explicit breaks and minimizes the row count. Among those layouts, main lyrics favor balanced widths, translations favor intact phrases and readings favor spaces. Punctuation carries less weight beside a very short row. Timed lyrics can wrap at a different pause on each repeat. Oversized text and Ruby annotations can also wrap within a column while retaining their original timing.

Call `NativeLyricsView.prepareSong(song, initialLyricTimeMs)` on a worker thread to prepare line breaks near the playback position first. Omitting the hint starts at the beginning. Once attached, the view prepares the remaining breaks in the background and preloads glyphs for upcoming lines. Songs set on the UI thread initially use cached breaks or ICU. If a model is unavailable, the remaining models or ICU handle that language.

Optionally call `lyricsView.setProtectedPhrases(listOf("周杰伦", "New York"))` to keep phrases together when they fit. Matching is exact and case-sensitive. Each call replaces the list for that view. Pass `emptyList()` to clear it.

## Basic Usage

Parse and prepare lyrics off the main thread, then attach the result to `NativeLyricsView` on the main thread. Report playback updates through `syncPlayback(positionMs, playing)` and wire `onSeek` back to your player:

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

In Jetpack Compose, host the same `NativeLyricsView` inside `AndroidView`. If your app already has structured lyrics, construct `LyricSong` directly without calling `TtmlLyricsParser`.

While scrubbing, call `lyricsView.previewSeek(targetMs, dragging = true)`. On release, call `lyricsView.previewSeek(targetMs)` and send one seek request to the player. After a tap or scrub seek completes, call `lyricsView.confirmSeek(actualPositionMs, playing, requestedPositionMs = targetMs)` with the actual position.

For playback synchronization details, the full API reference, theming, and custom typography options, see [lyrics/README_EN.md](lyrics/README_EN.md).

## Acknowledgements

- [AMLL (Apple Music-like Lyrics)](https://github.com/amll-dev/applemusic-like-lyrics) provided the basis for word lift, sustained-note glow, interlude dots, highlighting, and text layout.
- [MelismaKit](https://github.com/kmgcc/melismakit) informed the adaptive scroll springs, directional staggering, sweep transitions, annotation changes, and glyph prefetching.
- [bezier-easing](https://github.com/gre/bezier-easing): The cubic Bézier solver in `AmllWordMotion.kt` is adapted from bezier-easing.
- [Fantastic-Android](https://github.com/kid141252010/Fantastic-Android)

## License

LyricKt is distributed under the GNU Affero General Public License v3.0 only (`AGPL-3.0-only`). See [LICENSE](LICENSE) for the full text and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for AMLL and MelismaKit adaptation notes and third-party notices.

When distributing a compiled AAR, include the license, third-party notices, and the corresponding source code for that build.
