# Third-party notices

LyricKt as a whole is distributed under GNU Affero General Public License version 3 only (`AGPL-3.0-only`). See [LICENSE](LICENSE).

## AM++ lyrics component

On 2026-12-31, LyricKt synchronized its Android renderer and regression tests with [AM++ v1.7.6-beta.6](https://github.com/Zennmn/AM-plus-plus/tree/96aea580f727d1e8ab104358cb3f6a7cff0b6c38/lyrics/src).

- [e65e4589](https://github.com/Zennmn/AM-plus-plus/commit/e65e45892f5981033db2b0ca3efc2c784a4c4ee6) aligned the lead and backing halo masks with the word sweep and adjusted glow over bright backgrounds.
- [8e433357](https://github.com/Zennmn/AM-plus-plus/commit/8e433357062b98c24a2cb295c00aa2dd35644b6a) refined weak halos, grouped closely timed Latin syllables within a word for emphasis, and added optional HDR rendering through Android's `RuntimeShader`. The host application manages HDR output and window settings.

## Apple Music-like Lyrics (AMLL)

LyricKt's 2026-11-30 adaptation of AMLL Core uses the source vendored by MusicPlus (`vendor/amll`). It ports per-word lift and emphasis, interlude dots, lyric entry and highlighting rules, and text layout from TypeScript and browser animation APIs to Kotlin and Android.

The 2026-12-29 update retains the AMLL glow, improves its visibility on short sustained notes, and lets hosts attenuate halos over bright backgrounds.

AMLL Core is distributed under `AGPL-3.0-only`. See the [AMLL upstream project](https://github.com/amll-dev/applemusic-like-lyrics) and the [full license](LICENSE).

## MelismaKit

Copyright (C) 2026 the MelismaKit contributors

LyricKt incorporates adaptations of [MelismaKit at a8313e30](https://github.com/kmgcc/melismakit/tree/a8313e30cb41cde2d37487edbbe121c6defaf6fc) under [AGPL-3.0-only](LICENSE). The original [MelismaKit notice](licenses/MelismaKit-NOTICE.txt) is included with this project.

On 2026-12-29, LyricKt integrated the Android adaptations from [AM++ at cb326d51](https://github.com/Zennmn/AM-plus-plus/tree/cb326d516c10765803defd2a34b1ff8af91e5d30/lyrics). These cover cadence-dependent scroll springs, directional staggering, return to playback, coordinated row motion, highlight and blur transitions, word sweep anticipation and completion, coordinated word descent, in-place annotation transitions, progressive layout, and glyph prefetching. LyricKt implements these behaviors with Kotlin, Android views, and the host playback clock. The player, background renderer, demo assets, and fixtures from MelismaKit are outside this library.

## bezier-easing

`AmllWordMotion.kt` adapts the cubic Bézier inverse solver from [bezier-easing](https://github.com/gre/bezier-easing), version 3.2.0, under the MIT License.

```text
Copyright (c) 2014 Gaëtan Renaudeau

Permission is hereby granted, free of charge, to any person
obtaining a copy of this software and associated documentation
files (the "Software"), to deal in the Software without
restriction, including without limitation the rights to use,
copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the
Software is furnished to do so, subject to the following
conditions:

The above copyright notice and this permission notice shall be
included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
OTHER DEALINGS IN THE SOFTWARE.
```

## Apache-2.0

The Gradle Wrapper scripts and JAR are distributed under [Apache License 2.0](licenses/Apache-2.0.txt). The earlier Fantastic-Android code released under Apache-2.0 remains available under that license in its original distribution.
