# 已知问题清单（真机反馈）

> 来源：2026-12-06 用户真机验证 v1.8.7-79（构建批次 20261206）后的反馈。
> 处理状态：**未修复**，次日继续。每条附已排查到的线索，避免重复定位。

---

## 1. 沉浸封面 → 全屏过渡「中间卡一下」才出现全屏图片

**现象**：播放中封面放大到全屏的动画中间有明显空档，之后全屏图才突然出现。

**已做**：
- `844ea502`：Expressive 异形封面改用 `Morph` 轮廓连续过渡（BUN/花形 → 矩形），普通封面只淡出不缩放。
- `3a6a000b`：清晰层切歌时预热同 size(1024) ImageRequest（辅助）。
- 本轮：**用户反馈经典播放器不卡 → 排除缓存**；确认根因是 `morphingCoverShape` 的 `createOutline` **每帧新建 Morph + 测量/变换路径**（重计算，650ms ≈ 40 次全量重建）。已改为按 **1/32 档位 remember 缓存**轮廓 Shape（`ImmersiveCoverBackdrop.kt`），整个动画最多重建 32 次。**待真机复验**。

**若复验仍卡，下一步线索**：
- `Morph.toPath(fraction)` 本身的逐帧插值开销 —— 可把插值挪到 CPU 预烘焙（离线生成 N 档 Path 缓存表）。
- 清晰层 `AsyncImage` 与底层 `BlurryBackdrop` 叠加的两次大图 draw；`DstIn` 溶解在 fraction ≥ 0.999 切矩形的衔接。

## 2. 投放（Cast）卡片依旧不可用 → **决定：撤回全部弹出卡片修改**（✅ 已于 2026-12-06 夜执行）

**现象**：播放器右上角投放按钮点击后卡片仍弹不出来；歌词设置卡 / 播放器「更多」菜单本身能弹出，但用户反馈模糊效果不明显。

**决定**（用户 2026-12-06 明确）：**撤回所有对弹出卡片的修改**，回到 v1.8.7 引入弹窗外观之前的弹窗行为。

**要撤回的范围**（commit `844ea502` 中）：
- `presentation/components/sheet/AppBottomSheet.kt` —— 回弹移到内容层的 Column 包装（55 处调用点都受影响，含投放卡 `CastBottomSheet.kt:349`）
- `presentation/components/sheet/SheetChrome.kt` —— `Window.setBackgroundBlurRadius` 补调用
- `presentation/components/PixelAlertDialog.kt` —— 64 处居中弹窗的模糊 + 回弹（如果保留模糊只撤回弹，需单独确认；用户口径是「所有修改」→ 整体撤回）
- 投放卡片走的就是 `AppBottomSheet`，撤回后需单独验证 CastBottomSheet 弹出是否恢复（它之前也弹不出，说明问题可能不只在回弹 —— 撤回后若仍弹不出，问题在 `UnifiedPlayerCastLayer` 的显示条件或 GMS 门控 `BuildConfig.GMS_ENABLED`）。

**注意**：撤回属于行为回退，`CHANGELOG.md` v1.8.7 里「弹出卡片统一外观」「弹窗背景模糊」「全屏弹窗弹不出来」几条要同步改写为「已撤回」。
**执行记录**（2026-12-06 夜）：`AppBottomSheet` 改为 ModalBottomSheet 纯透传（55 处调用点不动）；`PixelAlertDialog` 还原到 `3777931f` 之前的版本（无模糊无回弹）；`SheetChrome.kt` 删除。**投放卡撤回后是否恢复弹出未验证** —— 若仍弹不出，按上文查 `UnifiedPlayerCastLayer` / GMS 门控。

## 2b. 外部拉起播放：进度条冻结（⚠️ 状态升级后又回滚，仍未解决）

**时间线**：
- `cbf721b0`（initialize 启动轮询）后：**全屏**进度卡在某个百分比、暂停再播放恢复；迷你条正常
- `844ea502`（放开错位采样）后：**两个进度条都冻住**（更糟）
- 本轮（2026-12-06 夜）：**已回滚**到有界阻塞版本（`PlaybackStateHolder.kt` 错位分支恢复 `delay+continue`），恢复「迷你条正常」状态

**为什么回滚**：错位时用外部 mediaId 调 `resolveUiPosition → activatePlaybackOccurrence`（未注册的 id + 非主线程）疑似把位置钉死或直接杀死 progressJob（循环无 try/catch，任何异常 = `_currentPosition` 永久冻结）。

**全屏独有的冻结点（新分析，未改）**：全屏滑块不直接读 `_currentPosition`，走 `rememberSmoothProgress`（`presentation/components/scoped/ComposeLoader.kt:52`）自己的采样协程：
- 不可见/未播放时进入**死等循环**：`restored = isVisible && (isPlaying || position != initialPos)` —— 外部歌曲若 `stablePlayerState.isPlaying` 迟迟为 false 且位置不推进，就永远等不到恢复（用户观察「暂停再播放才刷新」与此吻合）
- 整个循环 `LaunchedEffect(totalDuration)` 键控：外部播放时长抖动（0↔真值）会反复重启协程
- **下一步方向**：外部歌曲播放状态没进 `stablePlayerState`（真正根因），或给 wait 循环加超时兜底；先抓 logcat 看 `isPlaying` 状态流

## 3. P2P（Soulseek）依旧无法加载

**现象**：搜索能出结果，点击播放后无法加载出声音（上一轮「很慢/放不出来」的延续）。

**已做**（commit `844ea502`）：本地代理立即回 HTTP 响应头（原来等 256KB 预缓冲，最长 20s）+ 逐块 flush；播放链路独立 OkHttp 客户端，连接 15s / 读 30s。

**待查线索**（响应头时序已排除，问题在更深处）：
- 传输建立链路本身：`SoulseekClient.runTransfer` —— peer 地址查询（≤8s）→ 连 peer → `QueueUpload` → 等对方连回 F 连接（`withTimeoutOrNull(120_000)`）→ `receiveFile`。peer 排队期间整个链路静止，播放器 30s 读超时就会断。
- **先拿日志再动手**：`adb logcat` 过滤 `SoulseekStreamProxy` / `DffDecoder` / ExoPlayer error code（`MediaCodec`/`HttpDataSource`）；关键看有没有走到 `DSF: ...` / `DFF streaming` / `Stream transfer failed` / `Transfer timed out`。
- 若日志显示代理侧已收到字节而播放器仍断 → 查 ExoPlayer 对 `audio/dsd` mime 的 extractor 选择（DSF 走本地代理 URL 时 `mimeType` 是 `audio/dsd`，Media3 可能不认，需要靠 `.dsf` 后缀或 `WavConversionDataSource` 链路）。
- 若日志显示 transfer 从未开始 → 排队/协议问题，考虑「结果预连接」或把排队状态暴露给 UI。

---

## 备忘

- 修复后需重新编译 + 打包 + 更新 CHANGELOG。
- `dist/` 当前 20261206 批次包含上述三个问题的现状（问题 2 撤回后需重打）。
