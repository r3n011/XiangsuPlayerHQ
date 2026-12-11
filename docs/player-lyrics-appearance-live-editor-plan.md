# 播放器与歌词外观：实时预览 / 实时调节编辑器实施计划

> 项目：PixelPlay（Android / Kotlin / Jetpack Compose）
>
> 文档状态：方案稿，未实施
>
> 目标：把现有「播放器与歌词外观」设置页改造成类似国产手机厂商锁屏编辑器的体验：**上方始终显示真实效果，下方集中调节；切换样式、拖动滑块、点选字体时立即预览，且预览与真实播放器保持一致。**
>
> 本文可直接交给其他 AI 或开发者执行。除特别标注为“建议新增”的项目外，不发明新功能，不迁移现有设置存储。

---

## 1. 目标与边界

### 1.1 必须实现

1. 一个统一的「播放器与歌词外观」编辑入口。
2. 四种可切换的真实预览：
   - 迷你播放条；
   - 全屏播放器；
   - 歌词界面；
   - 悬浮歌词（应用内模拟，不真的创建系统悬浮窗）。
3. 所有现有外观选项改变后，相关预览立即更新，不需要退出页面或重启播放器。
4. 预览内可执行有限交互：
   - 播放 / 暂停预览动画；
   - 拖动预览进度；
   - 点击歌词行跳转预览时间；
   - 展开 / 收起悬浮歌词控制区；
   - 切换全屏预览。
5. 预览播放、进度、歌词滚动均使用虚拟状态，**不得影响真实播放、队列、历史、统计、通知栏或系统媒体会话**。
6. 竖屏、横屏、平板均有可用布局；设置项不能被固定预览遮挡。
7. 支持恢复默认、重置当前分组；所有新增文案补齐项目现有 11 种语言。

### 1.2 明确不做

- 不在预览中发起真实音频播放或 seek。
- 不复制一套“看起来差不多”的简化播放器作为最终预览。
- 不为了预览请求网络歌词、Apple Music 动态封面或 AI 内容。
- 不因打开设置页申请悬浮窗权限，也不真正显示桌面悬浮歌词。
- 第一阶段不迁移 DataStore key、不改变真实播放器的默认外观。
- 不把设置编辑器做成静态截图、`@Preview` 展示或图片 mock。
- 不顺手重构播放引擎、歌词搜索、在线来源、歌词翻译业务。

---

## 2. 现状盘点与主要问题

### 2.1 现有入口

- 路由：`Screen.PlayerLyricsAppearance`，见 `presentation/navigation/Screen.kt`。
- 页面：`presentation/screens/PlayerLyricsAppearanceScreen.kt`，当前约 1500 行。
- 从 `SettingsCategoryScreen` 的「播放器与歌词外观」进入。
- 页面注释明确写着：**“顶部实时预览已下线，改回纯选项列表。”** 因此本项目不是从零加预览，而是重新设计一个可持续维护的编辑器。

### 2.2 设置来源分散

当前外观设置并不都来自一个 `SettingsUiState`：

| 来源 | 例子 | 预览需要注意 |
|---|---|---|
| `SettingsViewModel.uiState` | 播放器样式、背景样式、自定义背景、悬浮歌词、沉浸歌词 | 可复用现有状态，但不要假设它包含全部外观配置 |
| `PlayerViewModel` 暴露的 StateFlow | 迷你条圆角、歌词字体、播放器/歌词背景、封面取色结果 | 真实播放器使用的值必须以这些流为准 |
| 页面直接读取 DataStore | 迷你条样式、迷你条圆角等 | 预览不能只监听 `SettingsUiState`，否则漏更新 |
| `settingsViewModel.playerProgressPreferences` | 进度条轨道、滑块、旋转 | 有独立设置页和 Apply 语义，需要统一协调 |
| `LyricsSheet` 内部直接读取的偏好 | 歌词动画、模糊开关、模糊强度、对齐等 | 如果预览只接页面级状态，会和真实歌词页不一致 |

**结论：先建立统一的外观快照和写入协调层，再做 UI。不要在 Composable 里继续散落 `dataStore.data.map { ... }`。**

### 2.3 真实渲染组件较复杂

- 全屏播放器主入口：`presentation/components/player/FullPlayerContent.kt`。
  - 函数本身接收大量播放状态和回调；
  - 内部仍直接 collect 多个 `PlayerViewModel` 配置流；
  - 包含经典 / Expressive、横竖屏、平板、背景、自定义背景、Canvas 等分支；
  - 还包含歌曲信息弹层、歌词弹层、收藏、下载等真实业务行为。
- 播放器 Sheet：`UnifiedPlayerSheetV2.kt` 与 `scoped/SheetVisualState.kt` 负责折叠、展开、圆角、边距和手势，不应整体塞进设置预览。
- 歌词主页面：`presentation/components/LyricsSheet.kt`，包含搜索、AI 翻译/解释、分享、同步偏移等，不应整体实例化到预览。
- 可复用歌词核心：`LyricsSheet.kt` 中公开的 `SyncedLyricsList`（约 1633 行），已经支持：
  - 外部 `StateFlow<Long>` 播放位置；
  - `positionOverrideMs` 预览位置；
  - 当前行定位、逐行动画、逐字效果；
  - 动画模糊、沉浸模式、对齐、翻译、罗马音、渐变遮罩。
- 进度条：`StyledPlayerSeekBar.kt` 已可独立复用，支持多种轨道与滑块样式。
- 悬浮歌词：`presentation/floating/FloatingLyricsView.kt` 是普通 Android View，可通过 `AndroidView` 嵌入预览并调用 `applyState(FloatingLyricsUiState)`，无需 `WindowManager`。

### 2.4 现有“预览”不覆盖完整体验

当前只有局部预览：

- 自定义播放器背景有按比例预览、显示模式和模糊滑块；
- 进度条独立设置页有 `StyledPlayerSeekBar` 预览和 Apply；
- 其他设置仍靠文字理解。

新编辑器应复用这些能力，但升级为统一的预览宿主，不再每个选项各做一小块。

### 2.5 已发现的一致性问题（预览前必须核对）

这些问题不是新编辑器要“顺带美化”的内容，而是直接决定预览能否做到所见即所得：

1. **普通 / 平行歌词设置读取不一致**：普通歌词和设置弹层使用 `show_lyrics_romanization`，`ParallelLyricsPanel` 有读取 `show_romanization` 的路径，开关可能失效。
2. **平行歌词还有漏接项**：模糊强度固定值、静态歌词翻译 / 罗马音未完整透传、单色文字与全局禁用模糊未完整应用。新预览必须同时覆盖普通和平行两条链路，不能掩盖这些差异。
3. **歌词控件透明度需验证**：`LyricsSheet` 接收 `customPlayerControlsOpacity`，但函数体内未实际消费；播放器前景层则有使用。若设置宣称同时作用于歌词，需先补齐或修正文案。
4. **玻璃控制开关未真正接线**：`playerGlassControls` 有偏好和 ViewModel Flow，但 FullPlayerContent 当前存在硬编码关闭的路径。不得把它作为“已支持预览”的设置宣传。
5. **Canvas 默认值注释矛盾**：设置页注释称默认关闭，但 Repository / State 默认值为 true。新预览不得复制“默认关闭”的错误说明，且预览自身不能触发 Canvas 网络请求。
6. **主题预览可能用了错误配色**：现有进度设置页优先使用原始 `currentAlbumArtColorSchemePair`，真实 Sheet 还会按 `playerThemePreference`、封面 URI 和无封面回退。新预览必须复用“生效配色”决策。
7. **局部背景预览与真实页面不完全相同**：真实歌词调用会显式传 `scrimAlpha`，页面还存在多层渐变和 fading edges；不能只把现有 `CustomPlayerBackground` 小预览放大就认为完成。
8. **设置提交策略不统一**：迷你条圆角松手保存，背景模糊 / 透明度连续写，进度条和调色板 Apply 保存，悬浮歌词连续写并直接更新真实窗口。新编辑器应统一协调，不要继续复制各种策略。
9. **部分批量操作不是原子的**：进度样式 / 滑块 / 旋转分三次写，自定义背景 URI 与 enabled 分两次写，可能短暂出现混合状态。新协调层应提供批量写入。
10. **过期注释和遗留入口**：入口注释仍写“顶部固定实时预览”，但主页面已移除；`playerViewModel` 参数、`MiniFullPlayerSkeletonPreview` 注释等也有遗留。执行时以实际渲染链路为准。
11. **背景默认值和低版本行为有分歧**：Android 11 以下 Repository 默认 `SOLID`，部分 State 初始值仍是 `VIBRANT`。预览必须等待有效偏好值或按同一回退逻辑处理，避免首帧跳变。
12. **进度设置页底部预留固定使用普通迷你条高度**：Expressive 迷你条为 84dp，新编辑器必须按实际槽位和窗口 inset 处理。

处理原则：能在共享视觉层修正的，在阶段 2 一并修正；暂不具备修复条件的设置，不得在预览中伪造正确效果，应标记为已知限制并先修真实链路。

---

## 3. 推荐产品形态

### 3.1 页面结构：上方预览 + 下方调节面板

#### 手机竖屏

```text
┌──────────────────────────────────┐
│ 返回   播放器与歌词外观   重置  全屏 │
├──────────────────────────────────┤
│ 迷你条 / 播放器 / 歌词 / 悬浮歌词   │
│                                  │
│        实时预览区域               │
│   （可播放、拖动、点击歌词）        │
│                                  │
├──────────────────────────────────┤
│ 拖动把手 / 当前分组               │
│ 设置项列表（可滚动）              │
│ 样式、背景、字体、控件、动画…       │
└──────────────────────────────────┘
```

- 默认预览约占可用高度 42%–48%，设置面板占剩余区域。
- 面板可拖动：
  - 半展开：预览与设置同时可见；
  - 大展开：设置约占 80%–90%，预览缩成顶部小条；
  - 全屏预览：隐藏设置面板和标题栏，仅保留退出预览按钮。
- 切换设置分组不丢失预览模式和预览播放位置。
- 页面返回时若某个滑块仍在拖动，先提交其最终值。

#### 横屏 / 平板

- 左侧预览、右侧设置双栏；建议比例 45:55。
- 宽度足够时可固定双栏，不使用底部抽屉。
- 「平板播放器布局」设置必须在平板预览环境中立即可见。

### 3.2 四种预览模式

| 模式 | 预览内容 | 设置面板默认分组 |
|---|---|---|
| 迷你条 | 真实迷你条视觉、封面、标题、按钮、圆角、图形 | 迷你播放条 |
| 播放器 | 经典 / Expressive 完整播放器、封面、歌曲信息、进度条、控制区、背景 | 正在播放 |
| 歌词 | 真实歌词列表、字体、对齐、当前行、动画、背景、控制区、歌曲信息 | 歌词界面 |
| 悬浮歌词 | 模拟桌面壁纸上的真实 FloatingLyricsView | 悬浮歌词 |

切换模式只改变预览，不应清空用户尚未提交的滑块值。

### 3.3 “调哪项，看哪里”

每个设置定义一个 `PreviewFocusTarget`：

- 修改背景：预览背景层短暂高亮；
- 修改封面形状：封面区域描边 / 呼吸一次；
- 修改进度条：自动切到播放器预览并高亮进度区；
- 修改播放按钮：高亮传输控制区；
- 修改歌词字体：自动切到歌词预览并高亮当前行；
- 修改悬浮歌词行数：自动切到悬浮歌词预览。

高亮只存在于编辑器，不得进入真实播放器。若第一版无法精确取得子组件 bounds，可先做“自动切页 + 整个预览轻微强调”，后续再接精确 bounds；不要为了高亮侵入每个播放器组件。

### 3.4 预览环境工具

在预览区域提供不持久化的环境切换：

- 浅色 / 深色；
- 手机竖屏 / 手机横屏 / 平板；
- 示例封面（当前歌曲封面 + 2～3 张内置示例封面）；
- 播放 / 暂停；
- 有歌词 / 无歌词（用于验证空态）。

这些只影响预览，不得修改应用主题、真实歌曲或用户设置。

---

## 4. 现有设置项梳理

> 原则：现有设置继续读写原存储，不在本次迁移 key。下表是编辑器需要覆盖的范围；具体默认值和范围必须读取现有常量，不在 UI 再写一套。

### 4.1 迷你播放条

| 设置 | 类型 / 选项 | 预览目标 |
|---|---|---|
| 迷你条样式 | 经典 / Material / Expressive（以 `MiniPlayerStyle` 与实际 UI 文案为准） | 整体布局与 64/84dp 槽位高度 |
| 迷你条圆角 | 0–32dp，现有独立设置 | 容器圆角 |
| Expressive 迷你播放器封面图形 | 图形库 shape id / 预设 | 封面形状 |

### 4.2 正在播放

| 设置 | 类型 / 选项 | 备注 |
|---|---|---|
| 播放器主题 | 封面取色 / 动态 / 沉浸 | 使用真实播放器主题决策 |
| 沉浸式：暂停时缩回封面 | 开关，默认开启（v1.8.7 新增） | 关闭后暂停仍保持沉浸背景；清晰层从封面矩形等比缩放/淡出 |
| Apple Music 动态封面 Canvas | 开关 | 预览只显示能力状态，不联网请求动态视频 |
| 平板播放器布局 | 垂直 / 平行 | 在平板预览环境验证 |
| 播放器样式 | 经典 / Expressive | 决定后续可用设置组 |
| 经典：传输按钮纯图标 | 开关 | 仅经典样式显示 |
| Expressive：强调色背景 | 开关 | 仅 Expressive 显示 |
| Expressive：合并控件 | 开关 | 仅 Expressive 显示 |
| Expressive：封面图形 | shape id | 复用真实图形库 |
| Expressive：控制按钮图形 | shape id | 复用真实图形库 |
| Expressive：整套图形预设 | preset key | 原子更新一组相关值 |
| 播放器背景样式 | 绚丽 / 取色 / 纯色 | 与自定义背景按真实优先级处理 |
| 播放器文字/按钮单色 | 开关 | 与歌词单色开关独立 |
| 自定义背景启用 | 开关 | 与背景样式联动 |
| 自定义背景图片 | URI | 必须持久化读取权限；预览复用 `CustomPlayerBackground` |
| 自定义背景显示模式 | Cover / Stretch | 现有局部预览可迁入统一预览 |
| 自定义背景模糊半径 | Int | 滑块实时预览、松手写入 |
| 控件不透明度 | 百分比 | 实时预览、松手写入 |
| 显示文件信息 | 开关 | 验证长文本和不同音频元数据 |
| 封面取色方案 | 跳转到现有调色板设置或纳入子面板 | 预览需跟随新的 palette 结果 |
| 进度条轨道样式 | 现有 `PlayerProgressStyle` 全部样式 | 直接复用 `StyledPlayerSeekBar` |
| 进度条滑块样式 | 现有 `PlayerThumbStyle` 全部样式 | 同上 |
| 播放时滑块旋转 | 开关 | 预览播放状态下可见 |

### 4.3 歌词界面

| 设置 | 类型 / 选项 | 备注 |
|---|---|---|
| 歌词背景样式 | 绚丽 / 取色 / 纯色 | 与播放器背景独立 |
| 歌词文字/按钮单色 | 开关 | 与播放器单色独立 |
| 歌词渐变遮罩 | 开关 | 复用 `SyncedLyricsList` 参数 |
| 歌词字号 | `SMALL/DEFAULT/LARGE/EXTRA_LARGE`，当前对应 14/20/26/32sp | 从真实偏好读取，行高沿用现有 1.4 倍规则 |
| 歌词字体 | 系统 / 内置 / 自定义字体 | 复用现有字体解析与导入逻辑 |
| 歌词对齐 | 左 / 中 / 右（以现有偏好为准） | 复用 `SyncedLyricsList` |
| 显示已有翻译 | 开关，默认 true | 读取 `show_lyrics_translation`，与“AI 翻译”动作分开 |
| 显示罗马音 | 开关，默认 true | 读取 `show_lyrics_romanization`，同时验证普通和平行布局 |
| 歌词动画 | 开关 | 真实设置目前由 LyricsSheet 内部读取 |
| 非当前行模糊 | 开关 | 受全局“禁用模糊”约束 |
| 模糊强度 | Float | 滑块实时预览、松手写入 |
| 自动沉浸 | 开关 | 预览有独立沉浸模拟，不影响系统栏 |
| 沉浸延迟 | 3 / 4 / 5 / 6 秒（以现有选项为准） | 预览可用加速模拟，实际存储值不变 |
| 沉浸时保持字号 | 开关 | 验证沉浸前后字号 |
| 显示歌曲信息 | 开关 | 验证歌词页头部 |
| 自定义背景与控件透明度 | 与播放器共享现有配置 | 两个预览都必须反映 |

### 4.4 悬浮歌词

| 设置 | 类型 / 选项 | 备注 |
|---|---|---|
| 启用悬浮歌词 | 开关 | 真正开启时才走系统权限；仅预览不需要权限 |
| 行数模式 | 单行 / 双行 / 多行 | 直接驱动 `FloatingLyricsUiState.lineMode` |
| 锁定位置 | 开关 | 预览中展示锁定状态，不修改真实悬浮窗位置 |
| 贴边收起 | 开关 | 可在模拟屏幕中演示 |
| 动画 | 开关 | 预览开启 / 关闭切换动画 |
| 缩放 | 80%–140%，默认 100%，现有 UI 步长 10 | 实时预览、松手写入 |
| 背景不透明度 | 0%–100%，默认 85%，现有 UI 步长 10 | 实时预览、松手写入 |

### 4.5 建议新增，但不属于首期必做

以下选项可以显著提升编辑能力，但当前不能假装已经存在，应单独立项确认：

- 歌词行距、上下留白、当前行缩放幅度；
- 歌词高亮颜色自定义；
- 播放器封面大小、位置、圆角自由拖拽；
- 多套外观方案命名保存、导入导出；
- 把预览环境（深色、设备形态）持久化。

首期不要加入这些新存储，避免扩大范围。

---

## 5. 总体架构

### 5.1 数据流

```text
UserPreferencesRepository / ThemePreferencesRepository / 现有偏好流
                         │
                         ▼
          AppearanceSettingsSnapshot（统一只读快照）
                         │
          ┌──────────────┴──────────────┐
          ▼                             ▼
真实 Player / Lyrics / Floating     AppearanceEditorViewModel
                                        │
                       编辑器当前值 + 预览环境 + 虚拟播放状态
                                        │
                                        ▼
                             AppearancePreviewHost
                                        │
                ┌───────────┬───────────┼───────────┐
                ▼           ▼           ▼           ▼
              Mini       FullPlayer   Lyrics     Floating
              Preview    Preview      Preview    Preview
                │           │           │           │
                └───────────┴──── 共享真实渲染组件 ───┘
```

### 5.2 核心原则

1. **DataStore 仍是真实设置的唯一持久化来源。**
2. 编辑器可以保存“当前正在拖动的值”，但不能另建一套持久化外观配置。
3. 真实播放器和预览必须调用同一套视觉组件及背景优先级逻辑。
4. 播放状态、预览环境、外观配置三类状态分离，避免进度每帧变化导致整个设置页重组。
5. 不在纯视觉组件中注入 `PlayerViewModel`；由真实页面和预览页面分别提供状态。

---

## 6. 状态模型设计

建议新增以下模型，命名可调整，但职责不要混：

```kotlin
enum class AppearancePreviewMode {
    MINI_PLAYER, FULL_PLAYER, LYRICS, FLOATING_LYRICS
}

enum class PreviewDeviceForm {
    PHONE_PORTRAIT, PHONE_LANDSCAPE, TABLET
}

enum class PreviewFocusTarget {
    NONE, BACKGROUND, ARTWORK, TRACK_INFO, PROGRESS,
    TRANSPORT_CONTROLS, SECONDARY_CONTROLS,
    LYRICS_ACTIVE_LINE, LYRICS_CONTAINER, FLOATING_PILL
}

data class PreviewEnvironment(
    val darkTheme: Boolean,
    val deviceForm: PreviewDeviceForm,
    val sampleArtworkId: String,
    val lyricsScenario: LyricsScenario,
    val immersivePreview: Boolean
)

data class PreviewPlaybackState(
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
    val favorite: Boolean
)

data class AppearanceEditorUiState(
    val settings: AppearanceSettingsSnapshot,
    val mode: AppearancePreviewMode,
    val environment: PreviewEnvironment,
    val playback: PreviewPlaybackState,
    val focusTarget: PreviewFocusTarget,
    val fullScreenPreview: Boolean,
    val activeSlider: ActiveSlider?,
    val undoSnapshot: AppearanceSettingsSnapshot?
)
```

### 6.1 预览歌曲和歌词

- 进入页面时冻结当前歌曲、封面、时长、当前歌词的快照；真实播放器切歌不强制打断编辑。
- 提供“使用当前歌曲 / 使用示例歌曲”切换。
- 没有当前歌曲时使用本地内置示例数据，不联网。
- 歌词优先使用进入页面时已有的歌词；没有则使用内置 LRC：
  - 至少 12 行；
  - 包含足够时长，可演示自动滚动；
  - 另备逐字歌词样例，用于验证逐字高亮；
  - 另备无翻译、有翻译、长行、RTL 文本样例供测试。
- 示例数据只用于预览，不写入数据库、歌词缓存或媒体库。

### 6.2 虚拟播放时钟

- `isPlaying=true` 且预览可见时推进 `positionMs`；离开页面或 App 进入后台立即停止。
- 拖动预览进度只更新 `PreviewPlaybackState`。
- 点击歌词行只改变预览时间。
- 到达结尾可暂停或循环，建议循环，方便持续观察。
- 进度更新与设置快照分离；参考 `SyncedLyricsList` 现有的派生状态方式，避免每帧重组整个页面。

---

## 7. 设置写入策略

### 7.1 推荐：预览立即变化，真实设置也立即生效

不引入“整套草稿 + 最后 Apply”的第二套事务模型，原因是：

- 当前绝大多数设置本来就会立即写入；
- 进度条独立页虽使用 Apply，但新编辑器应统一行为；
- 即时生效最容易验证“预览与真实播放器一致”；
- 减少返回、旋转、进程死亡时丢失草稿的问题。

### 7.2 不同控件写入规则

| 控件 | 预览更新 | 持久化 |
|---|---|---|
| 开关 / 单选 / 样式 / 字体 | 立即 | 立即调用现有 setter |
| 滑块 | `onValueChange` 每次更新编辑器快照 | `onValueChangeFinished` 写一次 |
| 自定义背景 URI | 选完立即 | 立即，保留现有 URI 权限处理 |
| 图形预设 | 一次更新快照中的所有相关字段 | 一次调用现有批量 setter，避免部分应用 |
| 重置分组 | 立即 | 批量恢复该组默认值 |
| 撤销 | 立即恢复上一操作前快照 | 写回原存储 |

### 7.3 防止滑块回跳

拖动期间 DataStore 仍可能发出旧值，必须处理：

1. `onValueChange` 更新本地 `activeSlider` 和当前值；
2. 拖动期间该字段不被外部流旧值覆盖；
3. 松手后写入；
4. 收到存储新值后清除 `activeSlider`；
5. 写入失败要恢复存储值并提示，不能假装成功。

同一字段写入必须串行，避免快速操作时旧协程最后落盘。

### 7.4 重置和撤销

- “重置当前分组”只重置当前模式相关设置，避免误伤其他外观。
- “全部恢复默认”需要二次确认。
- 默认值调用 Repository 中现有常量，禁止在编辑器硬编码另一份默认值。
- 撤销快照按一次用户操作记录：
  - 一次开关切换 = 一个操作；
  - 一次完整滑块拖动 = 一个操作；
  - 一个图形预设 = 一个操作。

---

## 8. 真实渲染组件复用方案

### 8.1 全屏播放器：复用布局与 slot，不整体搬 FullPlayerContent

`FullPlayerContent` 已经把封面、歌曲信息、进度、控制等做成 composable slot，并交给不同布局。优先复用这条现有结构，而不是先发明一个巨型新组件：

```text
FullPlayerContent（真实入口）
  - collect PlayerViewModel / 配置流
  - 处理真实业务回调和弹层
  - 创建真实视觉 slots
  └─ FullPlayerPortraitContent / FullPlayerExpressiveContent
     FullPlayerLandscapeContent / FullPlayerParallelLayout

FullPlayerPreview（预览入口）
  - 使用同一份外观快照、虚拟歌曲 / 播放状态
  - 创建同一组视觉 slots
  └─ 调用同一批布局函数
```

步骤：

1. 定义 `FullPlayerVisualState`，只包含视觉需要的歌曲、播放状态、歌词摘要、配色和外观配置。
2. 把封面、歌曲信息、进度、传输控制等 slot 的构造抽为共享纯 UI 组件。
3. 将现有 `FullPlayerPortraitContent`、`FullPlayerExpressiveContent`、`FullPlayerLandscapeContent`、`FullPlayerParallelLayout` 调整为真实入口与预览均可调用的 internal / public 组件。
4. 背景和生效配色单独抽共享决策，不能只看原始封面 scheme。
5. 真实入口传真实回调；预览传虚拟回调。弹层、下载、AI、分享、AutoEQ、Canvas 检索、真实收藏等不进入预览组件。

如果一次抽取过大，按以下顺序拆：背景与配色 → 封面和歌曲信息 → 进度条与传输控制 → 经典布局 → Expressive 布局 → 平行 / 横屏布局。

**禁止为了赶进度新建 `FakeFullPlayer` 复制布局，也禁止直接组合完整 `UnifiedPlayerSheetV2`、透明预热层或完整 `FullPlayerContent` 作为设置预览。** 这些入口还承担权限、导航、AutoEQ、Canvas、真实业务回调及播放位置采样策略，即使 alpha = 0 也会执行副作用。

### 8.2 迷你播放条

优先直接复用 `UnifiedPlayerSheetShared.kt` 的 `MiniPlayerContentInternal`，无需挂载整个 Sheet：

- 注入固定 / 示例 `Song`、虚拟 `isPlaying`、position 和 duration provider；
- 播放、上下曲等回调全部 noop 或只改预览状态；
- 提供正确的 `LocalMaterialTheme`；
- 按样式提供 `LocalMiniPlayerSlotHeight`：Expressive 84dp，其余 64dp，避免封面和按钮被裁剪；
- Classic / Material 共用主体，Expressive 通过同一分发入口进入，不能另画一套；
- 圆角使用真实 `miniPlayerCornerRadius`。

不携带真实 Sheet 手势、展开动画、导航和 MediaController。预览中额外验证“有导航栏 / 隐藏导航栏”两种环境，避免再次出现圆角被硬编码覆盖的问题。注意：迷你条进度是自绘 / 填充式进度，不是 `StyledPlayerSeekBar`，不要错误地把全屏进度条样式套到迷你条上。

### 8.3 歌词

优先复用：

- `SyncedLyricsList`：歌词列表和动画；
- 真实歌词字体解析函数；
- 真实背景组件；
- 现有歌词页头部 / 底部控制组件（抽出纯视觉部分）。

预览不需要：

- 歌词搜索；
- AI 翻译和解释；
- 分享；
- 手动导入；
- 同步偏移写入；
- 真实播放控制。

可新增 `LyricsVisualScaffold`，由真实 `LyricsSheet` 与预览共同调用。若首版抽取 scaffold 风险太大，第一阶段至少保证 `SyncedLyricsList`、字体、背景、配色和动画参数完全一致，后续再收拢外壳。

额外约束：

- **不要直接嵌入完整 `LyricsSheet`**：它一进入组合就会设置 `FLAG_FULLSCREEN`、隐藏系统栏，并包含返回手势、横滑切歌、搜索和弹窗。
- `SyncedLyricsList.positionOverrideMs` 表示已经校正过的预览歌词时间，不会再额外加 `lyricsSyncOffset`；预览 ViewModel 必须按此语义传值。
- 逐字 / 逐行由歌词数据中的 `words` 决定，不是独立外观开关；预览样例必须同时覆盖两种数据。
- 平板 / 车机的 `ParallelLyricsPanel` 也必须纳入对照，不能只验证普通 `LyricsSheet`。

### 8.4 悬浮歌词

使用 `AndroidView` 创建 `FloatingLyricsView`：

- 放在模拟设备桌面容器中，不调用 `FloatingLyricsWindow.show()`；
- 通过 `applyState` 更新行数、播放态、展开态和歌词文本；
- 拖动仅更新预览中的 x/y；
- 播放、切歌、关闭按钮均为预览回调；
- AndroidView 的 `update` 只调用 `applyState`，不要每次重组都重新创建 View。

### 8.5 进度条

直接复用 `StyledPlayerSeekBar` 和现有进度设置项：

- 样式、滑块、旋转全部接真实 `PlayerProgressPreferences`；
- 旧 `PlayerProgressStyleSettingsScreen` 可保留路由兼容，但主入口并入新编辑器；
- 新编辑器中不再维护另一套进度样式枚举或 Apply 状态。

### 8.6 背景与取色

- 复用 `CustomPlayerBackground`、`ImmersiveCoverBackdrop` 和真实背景选择逻辑。
- 背景优先级必须抽成共享函数，例如：

```kotlin
resolvePlayerBackgroundModel(
    customBackgroundEnabled,
    customBackgroundUri,
    backgroundStyle,
    albumColorScheme,
    appColorScheme
)
```

- 真实播放器和预览必须调用同一决策，不得各自写 `if`。
- 当前歌曲配色优先复用已计算的 `currentAlbumArtColorSchemePair`；示例封面使用缓存的 Palette 结果。
- 不在预览中重复运行大图取色或网络下载。

---

## 9. 设置联动和预览规则

| 条件 | UI 行为 | 预览行为 |
|---|---|---|
| 播放器样式 = 经典 | 显示经典专属控件，隐藏 Expressive 组 | 切经典布局 |
| 播放器样式 = Expressive | 显示强调色、合并控件、图形库 | 切 Expressive 布局 |
| 自定义背景开启但没有 URI | 提示选择图片 | 按真实播放器回退，不自行编造背景 |
| 自定义背景开启且 URI 有效 | 显示模式 / 模糊 / 透明度控件 | 遵循真实背景优先级 |
| 全局禁用模糊开启 | 模糊强度可显示为不可用或说明 | 与真实歌词一致，不强行模糊 |
| 歌词动画关闭 | 动画相关项降级显示 | 停止相应歌词动画 |
| 自动沉浸关闭 | 隐藏 / 禁用延迟和字号联动项 | 不进入自动沉浸 |
| 悬浮歌词未启用 | 仍允许预览 | 不申请权限；真实开关仍需权限 |
| 无歌词场景 | 字体等设置仍可调整 | 显示真实无歌词空态 |
| Apple Canvas 开启 | 显示说明 | 使用静态帧 / 能力标识，不请求网络 |
| 深色 / 浅色预览切换 | 不修改应用主题设置 | 仅预览 ColorScheme 改变 |

---

## 10. 建议新增 / 修改文件

### 10.1 编辑器与状态

```text
presentation/settings/appearance/
  AppearanceEditorScreen.kt
  AppearanceEditorViewModel.kt
  AppearanceEditorUiState.kt
  AppearanceSettingsSnapshot.kt
  AppearanceSettingDefinition.kt
  AppearanceSettingsCoordinator.kt
  AppearanceSettingsSections.kt
```

职责：

- `Screen`：布局、导航、权限回调，不写业务规则；
- `ViewModel`：收集配置、处理预览环境和虚拟播放；
- `Snapshot`：统一外观配置；
- `Definition`：设置 key、目标预览、所属分组、焦点目标、是否依赖其他设置；
- `Coordinator`：串行写入、滑块提交、撤销、重置；
- `Sections`：设置列表声明式组织，减少 1500 行页面继续膨胀。

### 10.2 预览组件

```text
presentation/settings/appearance/preview/
  AppearancePreviewHost.kt
  VirtualDeviceFrame.kt
  MiniPlayerPreview.kt
  FullPlayerPreview.kt
  LyricsPreview.kt
  FloatingLyricsPreview.kt
  PreviewSampleData.kt
  PreviewEnvironmentControls.kt
  PreviewFocusOverlay.kt
```

### 10.3 共享视觉层抽取

```text
presentation/components/player/
  FullPlayerContent.kt             # 保留真实入口，逐步瘦身
  FullPlayerVisualSlots.kt         # 新增共享封面/信息/进度/控制 slots
  FullPlayerVisualState.kt         # 新增
  PlayerBackgroundResolver.kt      # 新增共享背景优先级

presentation/components/
  UnifiedPlayerSheetShared.kt      # 直接复用 MiniPlayerContentInternal
  LyricsVisualScaffold.kt          # 需要时抽取
  LyricsSheet.kt                   # 保留真实业务入口

presentation/floating/
  FloatingLyricsView.kt            # 尽量不改，仅复用
```

### 10.4 入口与导航

- 保留 `Screen.PlayerLyricsAppearance`，原入口直接打开新编辑器，避免深链失效。
- `PlayerProgressStyleSettingsScreen` 路由保留；主入口迁移到新编辑器。
- 如歌词页字体工具入口继续保留，必须读写同一存储，不得出现两个不同值。

### 10.5 测试

```text
app/src/test/.../settings/appearance/
  AppearanceSettingsSnapshotTest.kt
  AppearanceSettingsCoordinatorTest.kt
  AppearanceSettingDependencyTest.kt
  PreviewPlaybackStateTest.kt

app/src/androidTest/.../settings/appearance/
  AppearanceEditorPreviewTest.kt
  AppearanceEditorPersistenceTest.kt
  AppearanceEditorAccessibilityTest.kt
```

---

## 11. 分阶段实施

### 阶段 0：基线与契约（约 0.5～1 天）

任务：

1. 对现有设置项逐项截图，记录经典 / Expressive、三种背景、歌词、悬浮歌词基线。
2. 列出完整 `setting key → storage → setter → renderer` 表。
3. 确认默认值、范围和互斥规则，不在新代码猜默认值。
4. 标记所有直接读 DataStore 的外观设置。
5. 确认真实播放器背景优先级和全局禁用模糊规则。

验收：得到完整映射表，没有“设置存在但预览不知道”的遗漏。

### 阶段 1：统一外观快照与写入协调（约 1～2 天）

任务：

1. 新建 `AppearanceSettingsSnapshot`，聚合现有设置来源。
2. 新建 `AppearanceSettingsCoordinator`，写入仍走现有 Repository。
3. 实现滑块拖动期间防回跳和松手落盘。
4. 实现当前分组重置和单步撤销。
5. 保持真实播放器原有读取方式不变。

验收：

- 开关、滑块、字体、图形预设都能正确写入；
- 快速连续拖多个滑块不出现旧值覆盖；
- 进程重启后设置保持；
- 本阶段真实 UI 视觉无变化。

### 阶段 2：共享视觉层（约 2～4 天，工作量最大）

任务：

1. 通过 `MiniPlayerContentInternal` 建立迷你条预览，补齐主题与槽位高度。
2. 抽全屏播放器共享视觉 slots 和背景决策。
3. 歌词接 `SyncedLyricsList`，逐步抽外壳。
4. 悬浮歌词用 AndroidView 复用。
5. 进度条直接复用。

验收：

- 真实播放器与重构前基线一致；
- 无真实播放行为被预览触发；
- 经典、Expressive、横屏、平板都通过对照。

### 阶段 3：编辑器骨架与四种预览（约 1～2 天）

任务：

1. 手机顶部预览 + 底部面板。
2. 横屏 / 平板双栏。
3. 四种预览模式切换。
4. 虚拟播放、进度、歌词点击、悬浮歌词展开。
5. 全屏预览和预览环境切换。

验收：

- 所有预览无需网络即可展示；
- 切页不丢设置和预览进度；
- 后台停止虚拟时钟；
- 不弹系统悬浮窗，不控制真实播放。

### 阶段 4：接入全部设置与联动（约 1～2 天）

任务：

1. 将现有四组设置迁移到声明式 Sections。
2. 接入进度条设置、歌词字体 / 动画 / 模糊等分散项。
3. 实现条件显隐和背景优先级。
4. 实现自动切页与焦点高亮。
5. 接入重置、撤销和异常提示。

验收：第 4 节所有现有设置均有实时预览，不存在只改文字不见效果的项。

### 阶段 5：性能、测试、翻译与发布（约 1～2 天）

任务：

1. 性能分析与重组检查。
2. 单元测试、Compose 交互测试、持久化测试。
3. 11 语言文案。
4. 真实播放器回归。
5. 更新设置说明和更新日志。

总工作量参考：约 7～12 个开发日；若 FullPlayerContent 抽取遇到强耦合，优先保证共享视觉正确，不用一次性重构整个文件来换取表面进度。

---

## 12. 性能约束

1. **播放进度与外观设置分开存储状态**，进度变化不触发设置列表重组。
2. 背景图片、Palette、字体解析结果缓存；滑块每帧变化时不能重复解码原图。
3. 模糊预览只保留必要的 Haze 源，不复用 MainActivity 全局 HazeState 造成串层。
4. 滑块拖动一次只写一次 DataStore；不能每个像素写一次。
5. AndroidView 悬浮歌词不能在每次重组时销毁重建。
6. 页面不可见后停止预览计时器、动画和非必要采集。
7. 对经典 / Expressive 预览分别做帧耗时检查；中低端设备上拖动模糊和透明度仍需可用。
8. 预览缩放后必须验证点击与拖动坐标，不允许出现“视觉位置正确但点不中”。

---

## 13. 测试与验收标准

### 13.1 功能验收

- [ ] 迷你条经典 / Rhythm、圆角、图形切换立即生效。
- [ ] 播放器经典 / Expressive 切换无需重进页面。
- [ ] 绚丽 / 取色 / 纯色背景均与真实播放器一致。
- [ ] 自定义背景 Cover / Stretch、模糊、控件透明度与真实播放器一致。
- [ ] 全部进度条轨道 / 滑块样式可预览，旋转只在预览播放时运行。
- [ ] 歌词字号、字体、对齐、动画、模糊、渐变、单色、歌曲信息均实时生效。
- [ ] 点击歌词行和拖动进度只改变预览，不改变真实播放位置。
- [ ] 悬浮歌词行数、缩放、透明度、锁定、贴边、动画可预览，未创建系统窗口。
- [ ] 横屏和平板设置不被遮挡，平行播放器布局可验证。
- [ ] 深色 / 浅色预览不修改应用真实主题。
- [ ] 无歌曲、无歌词、长标题、长歌词、RTL 文本有合理表现。
- [ ] 返回、旋转、进程重建后设置不丢失。

### 13.2 一致性验收

同一组配置分别打开：

1. 新编辑器预览；
2. 真实全屏播放器；
3. 真实歌词页；
4. 真实悬浮歌词。

逐项对比布局、配色、字体、圆角、进度样式和背景。允许差异仅限：

- 预览缩放；
- 示例数据；
- 编辑器焦点高亮；
- 不联网的动态封面静态替代。

不允许出现“预览有这个效果，真实页面没有”。

### 13.3 副作用验收

进入预览并操作所有交互后：

- 真实歌曲未切换；
- 真实播放 / 暂停状态未改变；
- 真实进度未改变；
- 队列未改变；
- 听歌历史和统计未增加；
- 通知栏未出现新控制；
- 系统悬浮窗未创建；
- 未发起歌词搜索、AI 或动态封面网络请求。

### 13.4 单元测试重点

- 设置快照合并与外部更新；
- 拖动期间旧 DataStore 值不会覆盖本地值；
- 松手只写一次；
- 写入串行，无旧协程覆盖新值；
- 分组重置不越界；
- 撤销快照恢复正确；
- 设置依赖显隐；
- 背景优先级；
- 虚拟播放时钟暂停、拖动、循环、离页停止。

---

## 14. 风险与处理

| 风险 | 后果 | 处理 |
|---|---|---|
| 直接实例化 FullPlayerContent / LyricsSheet | 触发真实播放、弹层、AI、搜索等副作用 | 抽共享视觉层，业务入口不进预览 |
| 新建简化预览 | 预览与真实样式逐渐失真 | 必须复用真实渲染组件 |
| 设置来源漏接 | 某些设置预览不更新 | 阶段 0 完整映射，Snapshot 聚合所有来源 |
| 滑块高频写 DataStore | 卡顿、旧值回跳 | 本地即时更新，松手一次写入，串行协调 |
| 背景优先级复制两份 | 自定义背景表现不一致 | 抽共享 resolver |
| 预览缩放后手势偏移 | 进度条 / 歌词点不中 | 专项测试坐标映射 |
| 模糊和多动画导致卡顿 | 调节不流畅 | 缓存、限制 Haze 源、后台停帧、分离快慢状态 |
| 一次性重构超大文件 | 真实播放器回归 | 小步抽取，每一步做基线对照 |
| 悬浮预览误走系统权限 | 打扰用户或权限异常 | 只实例化 View，不调用 WindowManager |
| 新增设置文案漏翻译 | 多语言缺串 | 同步补齐 11 个 values 目录并检查占位符 |

---

## 15. 给执行 AI 的具体约束

1. 先阅读本计划和引用文件，再列改造点，不要直接重写整个 `FullPlayerContent.kt`。
2. 每个阶段独立可编译、可回滚，不要长时间维持半重构状态。
3. 不修改现有设置 key 和默认值，除非另有明确迁移方案。
4. 不为了让预览容易实现而复制播放器 UI。
5. 不在共享视觉组件中注入 ViewModel 或发起协程业务操作。
6. 不将预览播放回调接到 `PlayerViewModel.playPause()`、`seekTo()`、`playNext()` 等真实方法。
7. 保留真实设置页、进度样式页和歌词工具现有存储兼容性。
8. 每完成一种预览，立即做真实页面对照，不等全部完成后一次性回归。
9. 代码风格跟随现有项目；状态命名、注释和分组保持清晰，避免继续制造超大 Screen。
10. 完成标准不是“页面上有一个预览”，而是**所有现有外观设置都能实时预览，并且与真实界面一致、无副作用。**

---

## 16. 已落地的互斥 / 优先级规则（v1.8.7）

以下规则已经在设置页落地，实时预览实现必须保持一致，不能只做 UI 置灰而在预览里另一套行为：

| 规则 | 设置页行为 | 预览必须遵循 |
|---|---|---|
| 自定义背景图片启用且 URI 非空 | 播放器 / 歌词背景样式、沉浸暂停开关置灰并说明；原值保留，关闭图片后恢复 | 自定义图片优先于背景样式和沉浸背景 |
| 全屏样式 = Classic / Expressive | 仅显示对应样式专属选项 | 切换同一布局；无色块控制按钮是两者共有项 |
| 迷你条样式 = Expressive | 才显示迷你条封面图形 | 迷你条图形与全屏播放器样式解耦 |
| 动态歌词关闭 | 不显示动画模糊设置 | 模糊同样关闭 |
| 全局禁用模糊 | 不显示歌词模糊设置，自定义背景模糊滑块禁用 | 自定义背景 blurRadius 按 0 处理 |
| 轨道 = SEGMENTED / DOTS | 隐藏滑块形状，说明不支持；旋转不可用 | 不绘制滑块，但保留用户原选择，切回轨道后恢复 |
| 滑块 = NONE | 旋转禁用 | 不旋转，保留原设置 |
| 控件不透明度 | 播放器与歌词共用 | 只降低前景层透明度，不影响背景；歌词页同样生效 |

不要额外把以下设置误判为互斥：播放器主题与背景样式、单色文字与动态取色、渐变遮罩与背景样式、Expressive 强调色与玻璃控件。它们可以同时存在，只是作用层不同。
