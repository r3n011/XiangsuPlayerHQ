# 备份格式 v4（Android / iOS 共用协议）

本文是实现契约，两端字段名、枚举值、匹配规则必须逐字一致。

## 1. 容器

- 扩展名：`.pxpl`
- 字节：ASCII `PXPL`（4 字节）+ ZIP（DEFLATE）
- ZIP 条目：
  - `manifest.json`
  - `<moduleKey>.json`（每个模块一个）
  - `assets/<relativePath>`（仅 assets 模块的二进制）

限制：整包 ≤ 200MB；单模块 JSON ≤ 64MB；解压总量 ≤ 512MB；压缩比 ≤ 100。

## 2. manifest.json

```json
{
  "schemaVersion": 4,
  "minReaderVersion": 4,
  "appVersion": "1.9.0",
  "buildNumber": "82",
  "platform": "android",
  "createdAt": 1765324800000,
  "createdAtIso": "2026-12-10T06:40:00Z",
  "deviceInfo": { "manufacturer": "", "model": "", "systemVersion": "" },
  "modules": {
    "library": { "checksum": "sha256:<hex>", "entryCount": 1234, "sizeBytes": 45678, "sensitive": false }
  }
}
```

- `checksum`：模块 JSON 原始 UTF-8 字节的 SHA-256（小写 hex，前缀 `sha256:`）。
- `assets` 的 checksum：把所有 `assets/` 条目按路径字典序排序，对 `路径 + "\n" + sha256(内容) + "\n"` 拼接结果再取 SHA-256。
- `entryCount`：模块顶层记录数量（对象模块记其主数组长度或 1）。
- 读取端按模块校验 checksum；失败只跳过该模块并记录原因。

## 3. 模块 key（18 个）

`library` `playlists` `favorites` `playback_history` `listening_stats` `lyrics` `search_history` `settings` `ai` `bit` `research` `integrations` `plugins` `assets` `annual_report` `array` `app_state` `credentials`

分组（两端 UI 一致）：
- 曲库与播放：library, playlists, favorites, playback_history, listening_stats, lyrics, search_history
- 偏好：settings
- AI 与智能：ai, bit, annual_report, array
- 账号与生态：research, integrations, plugins, credentials
- 资源：assets

## 4. 公共类型

### SongRef
```json
{
  "songId": "netease_123456",
  "title": "橘子酸",
  "artist": "那艺娜",
  "album": "疼痛部",
  "durationMs": 213000,
  "filePath": "Music/album/01.flac",
  "sourceType": "local",
  "externalId": "123456"
}
```
`filePath` 使用相对路径（去掉音乐根目录）；`songId` 统一字符串。

### PreferenceEntry
```json
{"key":"player.skin","type":"string","stringValue":"cassette"}
```
`type ∈ {string,int,long,boolean,float,double,string_set}`；string_set 用 `stringSetValue: string[]`。

## 5. 各模块 payload

### library
```json
{
  "songs": [{
    "songId":"...","title":"","artist":"","album":"","durationMs":0,
    "filePath":"","sourceType":"local","externalId":null,
    "trackNumber":0,"discNumber":0,"year":0,"mimeType":null,
    "bitrate":0,"sampleRate":0,"sizeBytes":0,"dateAddedMs":0,
    "artworkBase64":null
  }],
  "albums": [{"albumId":"","name":"","artist":"","albumArtist":"","year":0,"songCount":0,"dateAddedMs":0,"artworkBase64":null}],
  "artists": [{"artistId":"","name":"","imageUrl":"","customImageBase64":null,"albumCount":0,"songCount":0,"biography":null}]
}
```

### playlists
```json
{
  "sortOption": "custom",
  "orderModes": {"<playlistId>":"<mode>"},
  "playlists": [{
    "id":"","name":"","createdAtMs":0,"lastModifiedMs":0,
    "isAiGenerated":false,"isQueueGenerated":false,
    "coverImageBase64":null,"coverColorArgb":null,"coverIconName":null,
    "coverShapeType":null,"coverShapeDetail1":null,"coverShapeDetail2":null,
    "coverShapeDetail3":null,"coverShapeDetail4":null,
    "source":"LOCAL",
    "songs":[SongRef]
  }]
}
```

### favorites
```json
[{"songId":"","timestampMs":0,"song":SongRef|null}]
```

### playback_history
```json
[{"songId":"","song":SongRef|null,"playedAtMs":0,"durationMs":0,"startedAtMs":null,"endedAtMs":null,"completed":null}]
```

### listening_stats
```json
[{"songId":"","song":SongRef|null,"playCount":0,"totalPlayDurationMs":0,"lastPlayedTimestampMs":0}]
```

### lyrics
```json
[{"songId":"","song":SongRef|null,"content":"","isSynced":false,"source":null}]
```

### search_history
```json
[{"query":"","timestampMs":0}]
```

### settings
```json
{
  "preferences": [PreferenceEntry],
  "transitionRules": [{"id":"","playlistId":"","fromSongId":null,"toSongId":null,"settings":{"mode":"NONE","durationMs":0,"curveIn":"LINEAR","curveOut":"LINEAR"}}]
}
```
旧 v3 的 `global_settings`、`quick_fill`、`equalizer`、`transitions` 合并到此。

### ai
```json
{
  "provider":"deepseek","model":"","baseUrl":null,
  "systemPrompt":null,
  "providers":{"<provider>":{"model":"","baseUrl":null,"systemPrompt":null}},
  "chatHistory":[],
  "mcp":{"clients":[],"deviceId":null},
  "usageLogs":[{"timestampMs":0,"provider":"","model":"","promptType":"","promptTokens":0,"outputTokens":0,"thoughtTokens":0}]
}
```

### bit
```json
{"consent":{"agentGranted":false,"aiGranted":false,"grantedAt":0,"agreementVersion":""},"session":null,"settings":{}}
```

### research
```json
{
  "deviceCode":null,"email":null,
  "quota":{"limit":0,"used":0,"resetAtMs":0,"updatedAtMs":0},
  "agreements":{"activity":"","privacy":""},
  "lastSyncedPlayedAtMs":0,
  "pendingEvents":[]
}
```

### integrations
```json
{
  "netease":{"userId":null,"nickname":null,"autoSyncAt":0},
  "qqmusic":{"userId":null,"nickname":null,"autoSyncAt":0},
  "bilibili":{"userId":null,"nickname":null},
  "kugou":{"userId":null},
  "gdrive":{"account":null},
  "jellyfin":{"baseUrl":"","username":""},
  "navidrome":{"baseUrl":"","username":""},
  "soulseek":{"username":""},
  "telegram":{"channels":[]},
  "webdav":{"serverUrl":"","username":"","backupPath":"","autoBackup":false},
  "nas":{"url":""},
  "handheld":{"devices":[]},
  "dot":{"apiKey":null,"deviceId":null,"enabled":false,"displayMode":"","pushInterval":0},
  "band":{"enabled":false,"port":0,"pkg":"","mode":""},
  "analytics":{"enabled":false,"device":null}
}
```

### plugins
```json
{
  "registry":[{"id":"","version":"","enabled":false,"agreed":false,"installedAt":0,"source":"","lastError":null,"manifest":{}}],
  "kv":{"<pluginId>":{"<key>":"<value>"}},
  "store":{"baseUrl":"","agreed":false,"versions":{"<id>":""}},
  "imported":[{"id":"","manifest":{},"main":"","agreement":""}]
}
```

### assets
```json
{"files":[{"path":"fonts/xxx.ttf","sizeBytes":0,"sha256":""}]}
```
对应二进制在 ZIP 的 `assets/<path>`。

### annual_report
```json
{"settings":{"aiEnabled":true},"years":{"2026":{"aiCopy":{},"songMoods":{}}}}
```

### array
```json
{"dailies":[],"vectors":[{"songId":"","version":0,"dim":0,"level":"","source":"","updatedAtMs":0}],"playlistLinks":[],"settings":{}}
```

### app_state
```json
{"onboardingCompleted":false,"skippedVersion":null,"lastAnnouncementId":null,"hints":{},"widget":{},"misc":{}}
```

### credentials
```json
{
  "aiKeys":{"deepseek":"","mimo":"","mimoTokenPlan":""},
  "netease":{"cookies":""},
  "qqmusic":{"cookies":""},
  "bilibili":{"cookies":""},
  "kugou":{"cookies":""},
  "research":{"licenseKey":"","signKey":"","signKeyId":""},
  "webdav":{"password":""},
  "nas":{"token":""},
  "jellyfin":{"password":""},
  "navidrome":{"password":""},
  "soulseek":{"password":""},
  "telegram":{}
}
```

## 6. 恢复语义

模式：`merge`（默认）/ `overwrite`。

| 模块 | merge | overwrite |
|---|---|---|
| library | 按匹配规则 upsert | 保留本机曲库，覆盖匹配到的元数据 |
| playlists | 同 id 更新，否则新增 | 先清空 LOCAL/AI 歌单再写入 |
| favorites | 按 songId 去重合并（保留较早 timestamp） | 清空后写入 |
| playback_history | 按 (songId, playedAtMs, durationMs) 去重 | 清空后写入 |
| listening_stats | 按 songId 合并取 max | 清空后写入 |
| lyrics | 按 songId upsert | 清空后写入 |
| search_history | 按 (query, timestampMs) 去重，保留最近 500 条 | 清空后写入 |
| settings | 按 key 覆盖，缺省键保留 | 覆盖白名单内全部键，白名单外不动 |
| ai/bit/research/integrations/app_state | 按 key 覆盖 | 覆盖 |
| plugins | 按 pluginId upsert | 覆盖注册表 |
| annual_report/array | 按年份/日期 upsert | 覆盖 |
| assets | 同名覆盖 | 覆盖 |
| credentials | 非空字段覆盖 | 非空字段覆盖（不做清空） |

### 歌曲匹配顺序
1. `songId` 完全一致
2. `externalId` 一致
3. `filePath` 相对路径一致
4. `title + artist` 归一化（小写、去空格/标点）
5. `album + durationMs`（±2000ms）

仍不唯一 → 跳过并计入 `unmatched`。

## 7. 结果报告

每模块：`{ "key": "", "restored": 0, "skipped": 0, "failed": 0, "unmatched": 0, "error": null }`。
恢复前对选中模块快照，任一模块抛错则回滚已恢复模块，返回失败模块与原因。
