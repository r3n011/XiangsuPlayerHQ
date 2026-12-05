# Expressive 播放器控制区 — 现状 vs 参考截图差异报告

> 参考截图：Rhythm 的 Expressive 全屏播放器（黄底主题）。
> 参考实现：`E:\Rhythm-main\app\src\main\java\chromahub\rhythm\app\shared\presentation\screens\player\ExpressivePlayerScreen.kt`
> 现状实现：`app\src\main\java\com\theveloper\pixelplay\presentation\components\player\FullPlayerContent.kt`
>
> **状态：§3 与 §4 均已实施**（底部一排按推荐口径改完，Play 胶囊按下动画复刻完成）。
> 本文保留原始差异分析，供后续核对。

---

## 1. 已经对上的部分

| 项 | 参考 | 现状 | 结论 |
|---|---|---|---|
| Play 按钮 | `weight(1f)` 宽胶囊，里面是文字 `Play`/`Pause`，`headlineMedium` Bold，无图标 | `FullPlayerContent.kt:3380` `weight(1f)` + `height(controlButtonSize)` 全圆角胶囊，文字 `cd_play`/`cd_pause`，28sp Black | ✅ 一致 |
| 下一首 | 胶囊右侧，方形多瓣花/齿轮形 | `ExpressiveTransportButton(SkipNext)`，`playerControlsShape`（默认 `COOKIE_12`） | ✅ 一致 |
| 上一首 | **在第二行最左**，右边接进度条 | 第二行 `ExpressiveTransportButton(SkipPrevious)` + `playerProgressSection(weight 1f)` | ✅ 一致 |
| 进度条 + 时间 | 细轨道 + `0:03` / `3:48` 左右分布 | `EfficientTimeLabels`，`SpaceBetween`，12sp SemiBold | ✅ 一致 |
| 行间距 | 等距 | `Arrangement.SpaceEvenly`，行高 44dp，水平 padding 2dp | ✅ 一致 |

形状库已具备，无需新增：
`presentation/components/ExpressiveShapes.kt` — `COOKIE_12`（默认，`DEFAULT_PLAYER_CONTROLS`）、`FLOWER`、`CLOVER_4/8` 等，与 Rhythm 的 `ExpressiveShapeProvider.kt` 一一对应。

---

## 2. 底部一排按钮的差异

现状代码：`FullPlayerContent.kt` `functionPillRow`（约 `:3086-3201`），按钮壳 `GlassPillIconButton`（约 `:3534-3582`）。

| # | 参考截图 | PixelPlay 现状 | 差异 |
|---|---|---|---|
| 1 | 歌词 / 评论（气泡 + 音符） | 只有歌词 `Icons.Rounded.Subtitles`；评论被移进 ⋮ 菜单（`showCommentButton = false`） | ⚠️ 缺「歌词·评论」合并按钮 |
| 2 | 点赞（大拇指） | `Icons.Rounded.Favorite` 爱心**收藏** | ⚠️ 图标与语义都不同 |
| 3 | 设备 / 投屏 | 在**顶栏** | ➖ **按要求留在顶栏，不动** |
| 4 | 播放列表 | 在**顶栏** | ➖ **按要求留在顶栏，不动** |
| 5 | 更多 ⋮ | `Icons.Filled.MoreVert` → `PlayerMoreSheet` | ✅ 一致 |
| 额外 | — | 倍速胶囊（条件显示）、随机 `Shuffle`、循环 `Repeat/RepeatOne` | ⚠️ 多 3 个 |

**结构差异**

| 项 | 参考 | 现状 | 结论 |
|---|---|---|---|
| 按钮数量 | 固定 5 个 | 5–6 个（随条件变化） | ❌ |
| 形状 | 圆角方形（squircle），外角 `height/2`、内角 `height*0.3` | `CircleShape` 44dp **正圆** | ❌ |
| 按压反馈 | 外角 22dp → 13.2dp 形变，`weight ×1.25` 撑开，spring `MediumBouncy/Medium` | 仅 ripple，无形状形变 | ❌ |
| 间距 | 2dp（`RhythmGroupedButton` Small 档） | `SpaceEvenly` | ⚠️ 视觉接近但算法不同 |

---

## 3. 已实施的改法（原推荐口径）

按已确认口径：

1. **底部一排固定 5 个**：`歌词·评论 / 点赞 / 随机 / 循环 / 更多`
   - 歌词与评论合并成一个按钮（图标用气泡+音符）
   - 「点赞」换 `Icons.Rounded.ThumbsUp`，**执行的仍是现有收藏功能**（PixelPlay 没有独立的「点赞」概念，不新造）
   - 倍速移出这一排（改由长按 Play 或收进 ⋮）
2. **形状改 squircle**：外角 `height/2`、内角 `height*0.3`，按压时外角收到 `height*0.3`，spring `DampingRatioMediumBouncy / StiffnessMedium`
3. **设备投屏、播放列表保持在顶栏不动**

涉及文件：
- `FullPlayerContent.kt` — `functionPillRow`、`GlassPillIconButton`
- `presentation/components/ExpressiveShapes.kt` — 复用现有形状映射

---

## 4. 已实施：Play 胶囊按下动画（1:1 复刻）

参考实现 `Rhythm-main/.../RhythmControlButton.kt:196-251` `RhythmPlayButton`：

- 状态 `visualActive = isPressed || isTapped`，`isTapped` 在**抬手后**再锁 120ms
- **只有形状形变**：`RoundedCornerShape(size/2 - animCorner)`，`animCorner: 0 → 18dp`
- spring `DampingRatioNoBouncy / StiffnessMedium`，label `playBtnCorner`
- **无缩放、无底色变化、无文字动画**；ripple 被裁进胶囊
- 点击时 `HapticFeedbackType.LongPress`

落地 `FullPlayerContent.kt`（播放/暂停胶囊）：外观完全不变，只加了上面这套按压反馈。

### 备查：花形上/下一首用的是另一套动画（**未改动**）

`RhythmControlButton.kt:122-193`：scale `0.92 ↔ 1`（spring `MediumBouncy/Low`）+ 底色 `lerp(color, Black, 0.18)` + 同样 120ms latch；圆角形变只在 `shape is RoundedCornerShape` 时生效，播放器里是 `COOKIE_12` 多边形所以只走 scale + 压暗。
按要求**外观与动画均未改动**，仅记录备查。
