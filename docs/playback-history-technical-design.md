# 听歌历史技术文档

> 适用范围：PixelPlayer Android 客户端（`app` 模块）
> 覆盖内容：本地听歌历史的采集、存储、查询、统计聚合、界面消费、备份恢复与外部上报
> 最后核对代码基线：`2cb67881 feat(v1.8.5)`

---

## 1. 概览

PixelPlayer 里的「听歌历史」并不是指搜索历史，也不是单指网易云打卡记录，而是一套以**播放事件（PlaybackEvent）**为核心的本地数据设施，承担四类职责：

1. **最近播放**：首页「最近播放」胶囊、独立「Recently Played」页、「媒体库 → 历史」tab。
2. **收听统计**：今日/本周/本月/今年/全部时长的统计页、Dot 小组件图像、AI 用户画像摘要。
3. **推荐输入**：每日推荐（Daily Mix）的播放计数、听歌数据研究计划的历史导入。
4. **备份迁移**：播放历史作为独立备份模块随 `.pxpl` / `.pxpbak` 导出与恢复。

此外还有一条**独立**的网易云听歌打卡链路（`NeteaseListenHistoryReporter`），它不读写本地历史文件，只负责把网易云歌曲的真实收听时长回传官方，见第 9 节。

### 1.1 核心设计取舍

| 维度 | 方案 |
| --- | --- |
| 存储介质 | 单个 JSON 文件 `filesDir/playback_history.json`，**不是 Room 表** |
| 写入方式 | `AtomicFile` + 临时文件 + `fd.sync()`，失败重试 3 次 |
| 常驻内存 | 完整事件列表缓存在 `cachedEvents`（写后失效） |
| 历史保留 | 约 730 天（2 年），写入时顺手裁剪 |
| 内存 UI 上限 | 最近 5000 条（`loadPlaybackHistory` 默认/硬上限） |
| 记录粒度 | 一次「播放会话」一条事件，不是进度心跳 |
| 最小有效时长 | 5 秒，低于该值丢弃 |

这样设计的好处是：统计与历史共享同一份事件源，范围裁剪、去重、会话合并都能在内存里完成；代价是全量文件读写和全量聚合，数据量增长后需要关注主线程之外的开销（当前均通过 `Dispatchers.IO` 规避）。

---

## 2. 数据模型

定义于 `data/stats/PlaybackStatsRepository.kt`。

### 2.1 存储事件 `PlaybackEvent`

```kotlin
data class PlaybackEvent(
    val songId: String,
    val timestamp: Long,          // 事件结束时间（Unix ms）
    val durationMs: Long,         // 本次实际收听时长
    val startTimestamp: Long? = null,
    val endTimestamp: Long? = null
)
```

不变式（由 `sanitizeEvent` 保证）：

- `endTimestamp >= 0`，缺省回落到 `timestamp`；
- `startTimestamp ∈ [0, endTimestamp]`，缺省由 `end - durationMs` 推导；
- `durationMs` 归一化为 `end - start`，不会超过事件跨度；
- 读取、写入、导入三条路径都会执行 `sanitizeEvent`，因此历史文件里允许存在旧字段缺失的数据。

### 2.2 查询投影 `PlaybackHistoryEntry`

```kotlin
data class PlaybackHistoryEntry(val songId: String, val timestamp: Long)
```

UI 只需要「哪首歌、最后什么时候播的」，因此 `loadPlaybackHistory` 把事件投影成该结构，避免把时长等细节带进 Compose 状态。

### 2.3 统计结果结构

`PlaybackStatsRepository` 内部/对外还定义了：

- `SongPlaybackSummary` / `ArtistPlaybackSummary` / `AlbumPlaybackSummary` / `GenrePlaybackSummary`
- `TimelineEntry`（时间轴桶）
- `PlaybackSegment`（同曲合并后的连续收听段）
- `PlaybackSpan`（跨曲合并后的整体收听区间）
- `DayListeningDistribution`（按 5 分钟粒度的一天分布）
- `PlaybackStatsSummary`（聚合总结果）
- `StatsTimeRange`：`DAY / WEEK / MONTH / YEAR / ALL`

---

## 3. 采集链路

### 3.1 组件职责

| 组件 | 文件 | 职责 |
| --- | --- | --- |
| `MusicService` | `data/service/MusicService.kt` | 监听 ExoPlayer/MediaSession 状态，把播放事实转成 tracker 调用 |
| `ListeningStatsTracker` | `presentation/viewmodel/ListeningStatsTracker.kt` | 维护「当前活跃会话」，累计真实收听时长，结算后分发 |
| `PlaybackStatsRepository` | `data/stats/PlaybackStatsRepository.kt` | 事件持久化、历史读取、统计聚合 |
| `DailyMixManager` | `data/DailyMixManager.kt` | 将播放写入 Room 的 `SongEngagement`（播放次数/累计时长） |
| `ResearchEventRecorder` | `data/research/ResearchEventRecorder.kt` | 将会话写入研究计划的 Room 待上传队列（默认哈希化） |

### 3.2 时序

```mermaid
sequenceDiagram
    participant P as ExoPlayer/MediaSession
    participant S as MusicService
    participant T as ListeningStatsTracker
    participant R as PlaybackStatsRepository
    participant D as DailyMixManager
    participant E as ResearchEventRecorder

    P->>S: onMediaItemTransition / onIsPlayingChanged / onPlaybackStateChanged
    S->>T: ensureSession() 或 onTrackChanged(forceNewSession)
    T->>T: finalizeCurrentSession()（切歌时先结算上一首）
    Note over T: 仅在 isPlaying 时按<br/>SystemClock.elapsedRealtime() 累计
    S->>T: (播放结束/切歌/服务销毁) finalizeCurrentSession()
    T->>T: 结算，listened >= 5s 才产生事件
    T->>T: 更新 StateFlow playbackHistory（内存即时可见）
    T-->>R: persistenceScope.launch → recordPlayback()
    T-->>D: persistenceScope.launch → recordPlay()
    T-->>E: persistenceScope.launch → recordSession()
    R->>R: 裁剪 730 天 + 追加事件 + 原子写文件
    R->>R: refreshFlow++（通知统计页重算）
```

### 3.3 触发点明细（MusicService）

| 回调 | 行为 |
| --- | --- |
| `publishMediaSessionPlayer()` | `syncLocalListeningStatsFromPlayer()`，确保 session 存在 |
| `onCreate()` | `listeningStatsTracker.initialize(appScope)` 预加载历史 |
| `onIsPlayingChanged` | 同步 tracker，暂停/恢复影响累计计时 |
| `onMediaItemTransition` | `forceNewSession = true`，强制切歌结算 |
| `onPlaybackStateChanged(STATE_ENDED)` | `finalizeCurrentSession()` |
| `onPlaybackStateChanged(其他)` | 同步 session 状态 |
| `onDestroy()` | `finalizeCurrentSession(forceSynchronousPersistence = true)` |

### 3.4 会话结算规则

`ListeningStatsTracker` 的 `ActiveSession` 记录：

- `songId`、`totalDurationMs`（歌曲总长，用于展示/校验）
- `startedAtEpochMs`（墙钟，用于历史时间戳）
- `accumulatedListeningMs`（单调时钟累计的真实收听）
- `lastRealtimeMs`、`lastUpdateEpochMs`、`isPlaying`
- `isVoluntary`（是否为用户主动点播）

结算流程：

1. 把最后一次 `elapsedRealtime` 增量累加进 `accumulatedListeningMs`（仅 `isPlaying == true` 时累加，暂停/缓冲不计）。
2. `listened < 5s` → 直接丢弃，不写任何历史。
3. 结束时间戳：
   - 正在播放 → 当前墙钟；
   - 已暂停 → `lastUpdateEpochMs`；
   - 兜底 → `startedAtEpochMs + listened`；
   - 最终 clamp 到 `[开始时间, 当前时间]`。
4. 先同步更新内存 `_playbackHistory`：`(新条目 + 旧列表).take(5000)`，保证 UI 立即可见。
5. 再异步分发三类持久化（见 3.2），**彼此独立、互不阻塞**。

> 注意：`forceSynchronousPersistence` 目前只作为参数保留，`persistPlayback` 内部被 `@Suppress("UNUSED_PARAMETER")` 标记并统一走 `persistenceScope.launch`。也就是说 `onDestroy` 的「同步落盘」实际上是异步的，进程被立即杀死时存在丢最后一条事件的窗口。

### 3.5 `isVoluntary` 的现状

`onVoluntarySelection(songId)` 由 `PlayerViewModel` 在用户主动点播时调用，用于标记 `ActiveSession.isVoluntary`。但当前**结算/持久化路径没有读取该字段**，它尚未影响历史或统计结果，属于预留能力。

---

## 4. 存储层实现

### 4.1 文件与缓存

| 项 | 值 |
| --- | --- |
| 路径 | `context.filesDir/playback_history.json` |
| 包装 | `android.util.AtomicFile` |
| 序列化 | Gson（`List<PlaybackEvent>`） |
| 读缓存 | `cachedEvents: List<PlaybackEvent>?`，写入成功后置 `null` |
| 文件锁 | `fileLock: Any`，保护原子读/写与缓存指针 |
| 变更通知 | `refreshFlow: StateFlow<Long>`，每次成功写入 +1 |

### 4.2 原子写与并发

`updateEventsAtomically(transform)` 的流程：

1. 最多重试 3 次：
   - 读当前原始文本 `rawSnapshot`；
   - `transform(parse(rawSnapshot))` 生成新列表；
   - 序列化；
   - 加锁后再读一次原始文本，若与 `rawSnapshot` 不一致（说明期间有别的写入）则放弃本轮重试；
   - 一致则 `writePayloadLocked`，成功后清空缓存。
2. 若 3 次都因竞争失败，走一次「无比较直接写」的兜底（可能覆盖并发写入）。

`writePayloadLocked` 使用 `AtomicFile.startWrite()` → `write` → `fd.sync()` → `finishWrite()`，异常时 `failWrite`。

**并发风险**：`recordPlayback` 与 `importEventsFromBackup` 可能同时发生；兜底路径存在丢失并发写入的理论可能。日常单线程结算场景不受影响。

### 4.3 保留策略

`recordPlayback` 在追加前先按 `MAX_HISTORY_AGE_MS = 730 天` 裁剪：

```kotlin
val cutoff = newEvent.endMillis() - MAX_HISTORY_AGE_MS
if (cutoff > 0) events.removeAll { it.endMillis() < cutoff }
```

- 只在新事件写入时触发裁剪，纯读取不会清理旧数据。
- 导入备份时不会套用 730 天裁剪，只做去重与排序（`importEventsFromBackup`）。

### 4.4 去重

- 日常记录**不去重**：同一首歌多次播放会产生多条事件，统计靠「段合并」处理。
- 备份导入去重键：`songId:startMillis:endMillis:durationMs`。
- UI 去重：按 `songId` 只保留最新一条（见 6.1）。

---

## 5. 读取与统计聚合

### 5.1 历史读取

```kotlin
suspend fun loadPlaybackHistory(limit: Int = 5_000): List<PlaybackHistoryEntry>
```

- 读取全部事件；
- 按 `timestamp` 倒序；
- 取前 `min(limit, 5000)` 条；
- 投影为 `(songId, timestamp)`。

`ListeningStatsTracker.initialize()` 会调用一次并写入 `playbackHistory` StateFlow；此后增量更新来自结算逻辑，不会周期性回读文件。因此**如果其他进程/组件直接改了 JSON，UI 不会自动感知**（备份恢复后会通过重新初始化/页面重建体现）。

### 5.2 统计范围

`StatsTimeRange.resolveBounds` 以**设备本地时区**计算：

| 范围 | 起点 | 终点 |
| --- | --- | --- |
| DAY | 今天 00:00 | now |
| WEEK | 本周一 00:00 | now |
| MONTH | 本月 1 日 00:00 | now |
| YEAR | 本年 1 月 1 日 00:00 | now |
| ALL | 最早事件开始时间 | now |

事件与范围按**区间重叠**裁剪：一个跨越范围边界的事件会被截断并保留重叠部分。

### 5.3 段与跨度合并

1. 先按 `songId` 分组，组内按开始时间排序；
2. `mergeSongEvents`：相邻事件若 `start <= currentEnd + SEGMENT_JOIN_TOLERANCE_MS`（当前为 0）则合并，得到 `PlaybackSegment`；
3. 所有 segment 展平后再 `mergeSpans`，得到跨歌曲的连续收听 `PlaybackSpan` 列表；
4. **总收听时长 = 所有 span 的并集长度**，因此同一时刻的多条重复事件不会被重复计时；
5. **总播放次数 = segment 数量**（同一首歌连续收听算 1 次，中间断开再听算 2 次）。

### 5.4 会话（Session）

`computeListeningSessions` 以 30 分钟静默为界：

- 相邻 span 间隔 `<= 30 min` → 同一会话；
- 否则开启新会话。

产出：总会话数、平均会话时长、最长会话、日均会话数。

### 5.5 时间轴与分布

| 范围 | 时间轴桶 |
| --- | --- |
| DAY | 6 个 4 小时桶 |
| WEEK | 7 天 |
| MONTH | 4 个「周」桶（1–7、8–14、15–21、22–月末） |
| YEAR | 12 个月 |
| ALL | 每年一个桶 |

- 时长按与桶的重叠部分累加；`playCount` 按 `重叠时长 / 事件总时长` 折算后四舍五入，用于表达「这次播放有多少比例落在该桶」。
- `DayListeningDistribution` 仅对 DAY/WEEK 生成，桶粒度为 **5 分钟**，用于「一天中什么时候听歌」的分布图。

### 5.6 其他聚合口径

- `averageDailyDuration = totalDuration / 首末日期跨度天数`（至少 1 天）。
- 连续收听天数（streak）基于「有收听记录的日期集合」排序后逐日判断。
- `topSongs` 先按总时长、再按播放次数排序，仓库保留前 100，界面通常只取前 5。
- `topArtists` 支持多艺人拆分，按规范化（trim + lowercase）去重，取前 5。
- `topGenres` / `topAlbums` 同样按时长 + 次数排序，各取前 5。
- 无法在歌曲库中解析到元数据的 `songId` 不会进入歌曲/艺人/专辑/流派榜，但其时长仍会计入总时长与时间轴。

### 5.7 刷新机制

- 每次成功写入调用 `notifyStatsChanged()`，`refreshFlow` 自增。
- `StatsViewModel` 收集 `refreshFlow` 以触发重算，也暴露手动 `requestRefresh()`。
- 统计聚合本身是**全量重算**：读全部事件 → 过滤 → 聚合，没有增量索引。

---

## 6. 界面消费

### 6.1 映射与去重：`RecentlyPlayedSongUi.kt`

核心函数：

```kotlin
mapRecentlyPlayedSongs(playbackHistory, songs, range, nowMillis, maxItems)
collectRecentlyPlayedSongIds(playbackHistory, range, nowMillis, maxItems)
```

规则：

1. 以 `timestamp` 倒序（同时间按 `songId` 稳定排序）；
2. 用 `range` 计算起止边界并过滤；
3. 按 `songId` 去重，只保留**最近一次**播放；
4. 通过 `songId -> Song` 映射解析歌曲，解析不到的直接丢弃（歌被删除/未同步/ID 非 `Long`）；
5. 截断到 `maxItems`。

`StatsTimeRange? = null` 与 `ALL` 等价，表示不限时间。

> 依赖：`PlayerViewModel.observeSongs(songIds)` → `MusicRepository.getSongsByIds` → `MusicDao.getSongsByIds`，其中 `songIds.mapNotNull { it.toLongOrNull() }`，因此**非数字 ID 的歌曲不会出现在任何历史界面**（包括部分在线音源歌曲）。

### 6.2 首页「最近播放」

文件：`presentation/components/RecentlyPlayedSection.kt`、`HomeScreen.kt`

- 数据源：`playerViewModel.playbackHistory`（内存 StateFlow，最多 5000 条）。
- 展示条件：至少 `RecentlyPlayedSectionMinSongsToShow = 4` 首。
- 数量：手机 10 个胶囊、平板 12 个（每列 3 个）。
- 首页对「瞬时为空」做了保护：`latestRecentlyPlayedSongs` 为空时保留上一次非空快照，避免库同步/刷新瞬间区块闪烁消失。
- 点击「更多」进入 `Screen.RecentlyPlayed`。

### 6.3 独立「最近播放」页

文件：`presentation/screens/RecentlyPlayedScreen.kt`

- 默认范围 `StatsTimeRange.WEEK`，顶部 `RecentlyPlayedRangeSelector` 可切换 DAY/WEEK/MONTH/YEAR/ALL。
- 使用 `mapRecentlyPlayedSongs(range = selectedRange, maxItems = Int.MAX_VALUE)`，即**该范围内全部去重歌曲**。
- 支持「播放全部」「随机播放全部」。
- 按时间分组（`groupRecentlyPlayedSongs`）：
  - DAY：按小时分组，标签为 `HH:mm` / `h a`；
  - 其他范围：今天 / 昨天 / 具体日期；
  - YEAR/ALL：日期标签带年份。
- 空态、加载态、返回、悬浮播放条避让均有处理。

### 6.4 媒体库「历史」tab

文件：`presentation/screens/LibraryHistoryTab.kt`、`LibraryScreen.kt`

- 全量历史（`maxItems = 5000`），不按范围过滤。
- `LazyVerticalGrid` 双列卡片，卡片特性：
  - 专辑取色容器 + 圆形封面；
  - 标题、艺人、**最后播放的相对时间**（`DateUtils.getRelativeTimeSpanString`，如「3 小时前」）；
  - 当前播放歌曲用主题主色高亮并显示 EQ 图标；
  - 右侧「更多」入口。
- 支持下拉刷新（`PullToRefreshBox`）。
- 注册「回到顶部」滚动状态。
- 空态复用 `LibraryExpressiveEmptyState(tabId = HISTORY)`。
- 媒体库顶部的随机按钮在 HISTORY tab 调用 `PlayerViewModel.shuffleHistorySongs()`，后者基于内存历史取 ID → 解析歌曲 → 随机播放。

### 6.5 统计页 / Dot / AI

- `StatsViewModel` 调 `loadSummary(range, songs)`，覆盖总时长、歌曲/艺人/专辑/流派榜、时间轴、会话、streak、时段分布等。
- `DotImageRepository` + `DotScreenRenderer` 用同一份 `PlaybackStatsSummary` 生成点阵图（今日、本周、本月、全部等视图）。
- `UserProfileDigestGenerator` 读取 `ALL` 范围摘要，生成 AI 用户画像文本（plays、uniq、genres、artists、昼夜偏好、多样性等）。

### 6.6 每日推荐与研究计划

- `DailyMixManager.recordPlay` 将每次结算写入 Room 的互动统计，用于 Daily Mix 排序；与 JSON 历史是**两套并行数据**。
- 听歌数据研究计划：
  - 结算时 `ResearchEventRecorder.recordSession` 写入 Room 待上传队列（默认仅哈希标题/艺人/专辑，可开明文）；
  - `ResearchRepository.importExistingHistoryIfNeeded()` 在用户首次参与时，把本地全量历史逐条导入研究队列，且只执行一次。

---

## 7. 备份与恢复

### 7.1 模块定义

- `BackupSection.PLAYBACK_HISTORY`，key = `playback_history`，描述 "Timeline-based listening history for stats."
- `PlaybackHistoryModuleHandler` 负责导出/计数/恢复/回滚。
- 备份条目 `PlaybackHistoryBackupEntry` 与 `PlaybackEvent` 字段一一对应。

### 7.2 格式

| 格式 | 历史承载方式 |
| --- | --- |
| 内部 `.pxpl`（模块化） | 模块 `playback_history` 的 JSON 数组 |
| 外部 `.pxpbak` | 顶层 `playHistory` 字段（`ExternalBackupFormat`） |
| 旧版单文件备份 | `LegacyPayloadAdapter` 兼容 `playbackHistory` / `playback_history` 两种键 |

- `.pxpbak` 只承载播放历史；未勾选播放历史时导出会得到空历史（`BackupWriter` 有显式校验/告警）。
- 恢复时 `importEventsFromBackup(clearExisting = true)`：**先清空现有事件**，再导入并去重、按时间排序。
- `rollback` 直接复用 `restore(snapshot)`。
- `ModuleSchemaValidator` 会校验 `playback_history` 必须是 JSON 数组及条目字段类型。

### 7.3 恢复后的可见性

导入成功会 `notifyStatsChanged()`，统计页会重算；但 `ListeningStatsTracker` 的内存 `playbackHistory` 不会自动重新加载，通常要等下一次 `initialize()`（服务/VM 重建）或重新进入页面并触发初始化。实际恢复流程一般伴随应用重启/页面重建，因此多数场景无感。

---

## 8. 数据生命周期

```text
播放会话结算
   ├─ listened < 5s ────────────────► 丢弃
   └─ listened >= 5s
        ├─ 内存 playbackHistory 头插（上限 5000）
        ├─ JSON 追加（写入时裁剪 > 730 天）
        ├─ Room engagement（Daily Mix）
        └─ Room research 队列（≤90 天 / ≤5000 条，插入后裁剪）
```

- 本地 JSON 没有「清空历史」的公开 API 或设置入口；清理只能通过备份恢复（`clearExisting = true`）或应用数据清除。
- 资源里虽残留「clear the statistics cache and force a recalculation」文案，但代码中没有对应的删除/重算入口，当前不能作为清理手段。
- 学习/研究队列有独立保留策略，与历史文件无关。

---

## 9. 网易云听歌打卡（独立链路）

文件：`data/netease/NeteaseListenHistoryReporter.kt`、`MusicService.kt`

- 目的：把网易云歌曲的真实收听回传官方 `feedback/weblog`，计入官方听歌排行/年度报告。
- 计时：`ListenedTimeTracker` 使用 `SystemClock.elapsedRealtime()`，暂停/缓冲不计，seek 不影响累计，最终 clamp 到歌曲总时长。
- 事件：
  - `startplay`：歌曲开始播放；
  - `play`：切歌 / 自然播完 / 服务销毁时结算，`time` 为实际收听秒数。
- 传输：优先 eapi + `clientlog.music.163.com`，失败回落 weapi `music.163.com`。
- 前置条件：`NcmApi.isLogin`；仅网易云歌曲（能解析出 neteaseId）才上报。
- 与本地历史完全解耦：即使本地历史写失败，打卡仍可能成功；反之亦然。

---

## 10. 关键常量

| 常量 | 值 | 位置 | 含义 |
| --- | --- | --- | --- |
| `MIN_SESSION_LISTEN_MS` | 5 秒 | `ListeningStatsTracker` | 最小有效会话 |
| `MAX_INTERNAL_PLAYBACK_HISTORY_ITEMS` | 5000 | `ListeningStatsTracker` | 内存历史上限 |
| `DEFAULT_PLAYBACK_HISTORY_LIMIT` | 5000 | `PlaybackStatsRepository` | 历史读取默认上限 |
| `MAX_PLAYBACK_HISTORY_LIMIT` | 5000 | `PlaybackStatsRepository` | 历史读取硬上限 |
| `MAX_HISTORY_AGE_MS` | 730 天 | `PlaybackStatsRepository` | 本地保留期 |
| `SEGMENT_JOIN_TOLERANCE_MS` | 0 | `PlaybackStatsRepository` | 同曲相邻事件合并容差 |
| `sessionGapThresholdMs` | 30 分钟 | `PlaybackStatsRepository` | 会话切分阈值 |
| `MAX_SONG_STATS_COUNT` | 100 | `PlaybackStatsRepository` | 统计保留歌曲数 |
| `MAX_FILE_UPDATE_RETRIES` | 3 | `PlaybackStatsRepository` | 原子写重试次数 |
| `RecentlyPlayedSectionMinSongsToShow` | 4 | `RecentlyPlayedSection` | 首页区块最小展示数 |
| `HomeRecentlyPlayedPillsLimit` | 10 / 12 | `RecentlyPlayedSection` | 手机/平板胶囊数 |

---

## 11. 已知边界与风险

1. **全量读写**：事件全在单个 JSON 里，统计每次全量解析与聚合；2 年数据量较大时，冷启动或统计页首帧会有 IO/CPU 峰值（当前靠 `Dispatchers.IO` + 缓存缓解，没有分页或索引）。
2. **单文件写入竞争**：`recordPlayback` 与备份导入并发时，兜底路径可能覆盖并发写入。
3. **`onDestroy` 并非真正同步**：`forceSynchronousPersistence` 未生效，进程被立即回收可能丢最后一条会话。
4. **内存历史与磁盘可能短暂不一致**：UI 读内存 StateFlow，统计读磁盘；恢复备份后需重建才刷新内存列表。
5. **非数字 ID 丢失**：历史展示依赖 `getSongsByIds` 的 `toLongOrNull()`，非数字 ID 的歌曲不会出现在最近播放/历史 tab。
6. **删除歌曲会「消失」**：历史事件仍在，但映射不到 `Song` 时被 UI 过滤；统计总时长仍包含它。
7. **时区敏感**：范围边界、按天切分、时段分布全部使用 `ZoneId.systemDefault()`，跨时区旅行或修改时区后历史按新时区重新解释。
8. **自动播放也计入**：`isVoluntary` 未参与持久化，自动连播、Daily Mix 自动播放都会进入历史与统计。
9. **没有用户清空入口**：目前只能靠保留期或恢复时清空，产品上若需要「清除历史」需新增 DAO/API。
10. **隐私面**：本地历史含歌曲 ID + 精确播放时间；研究计划另有哈希化与 90 天保留策略，但两者数据源相同，需分别评估。

---

## 12. 关键文件索引

| 主题 | 文件 |
| --- | --- |
| 事件模型 / 存储 / 聚合 | `app/src/main/java/com/theveloper/pixelplay/data/stats/PlaybackStatsRepository.kt` |
| 会话计时与结算 | `app/src/main/java/com/theveloper/pixelplay/presentation/viewmodel/ListeningStatsTracker.kt` |
| 播放器事件接入 | `app/src/main/java/com/theveloper/pixelplay/data/service/MusicService.kt` |
| 历史 → UI 模型映射 | `app/src/main/java/com/theveloper/pixelplay/presentation/model/RecentlyPlayedSongUi.kt` |
| 首页最近播放区块 | `app/src/main/java/com/theveloper/pixelplay/presentation/components/RecentlyPlayedSection.kt` |
| 最近播放独立页 | `app/src/main/java/com/theveloper/pixelplay/presentation/screens/RecentlyPlayedScreen.kt` |
| 媒体库历史 tab | `app/src/main/java/com/theveloper/pixelplay/presentation/screens/LibraryHistoryTab.kt` |
| 范围选择器 | `app/src/main/java/com/theveloper/pixelplay/presentation/components/RecentlyPlayedRangeSelector.kt` |
| 统计页 VM | `app/src/main/java/com/theveloper/pixelplay/presentation/viewmodel/StatsViewModel.kt` |
| 备份模块 | `app/src/main/java/com/theveloper/pixelplay/data/backup/module/PlaybackHistoryModuleHandler.kt` |
| 备份模型/分区 | `app/src/main/java/com/theveloper/pixelplay/data/backup/model/BackupModels.kt`、`BackupSection.kt` |
| 外部备份格式 | `app/src/main/java/com/theveloper/pixelplay/data/backup/format/ExternalBackupFormat.kt` |
| 旧版备份兼容 | `app/src/main/java/com/theveloper/pixelplay/data/backup/format/LegacyPayloadAdapter.kt` |
| 网易云打卡 | `app/src/main/java/com/theveloper/pixelplay/data/netease/NeteaseListenHistoryReporter.kt` |
| 研究事件采集 | `app/src/main/java/com/theveloper/pixelplay/data/research/ResearchEventRecorder.kt` |
| 研究历史导入 | `app/src/main/java/com/theveloper/pixelplay/data/research/ResearchRepository.kt` |
| AI 画像摘要 | `app/src/main/java/com/theveloper/pixelplay/data/ai/UserProfileDigestGenerator.kt` |
