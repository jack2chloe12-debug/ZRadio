# 第三方电台回放 · 实验分支记录

> 分支：`spike/replay-radio`（从 `main` 的 `1e25e3d` 新建；工作区原有 2.2.6 未提交改动全部保留）。
> 目的：验证能否拿到类似喜马拉雅 / 蜻蜓 FM 的电台目录、节目单与已播节目回放，并在 ZRadio 里做一条可用的最小闭环。
> 结论先行：**两家的回放都能拿到，且都能直接流式播放。** 喜马拉雅在本次抽样中更稳；蜻蜓 FM 的地址需要按网页播放器规则签名，且有单台 403。

## 1. 实测结论（2026-12-28 00:05–00:14 CST，本机网络）

| 平台 | 目录 | 节目单 | 回放地址 | 抽样结果 |
|---|---|---|---|---|
| 喜马拉雅 | 手机网页接口，公开、免登录，`total=300`，可分页 | `getPlayPageInfo` 返回昨天 / 今天 / 明天，每个节目带 `radioPlayUrlDTO` | 直接给出历史 HLS 点播列表（`.m3u8`，`VOD` + `ENDLIST`） | 抽首屏 30 台：30/30 详情成功、30/30 昨天有回放地址、30/30 首个历史 m3u8 返回 200 且为完整 VOD |
| 蜻蜓 FM | 手机网页接口，公开、免登录，首屏 20 台（另有地区/分类筛选项） | `api/mobile/radio/channels/{id}` 返回 `playBill.yesterday/today/tomorrow` | 网页播放器用 `msite_id` + 内置常量做 HMAC-MD5 后拼出渐进式 M4A 地址 | 抽目录 20 台：20/20 节目单成功、20/20 昨天有节目、19/20 首个回放 Range 请求返回 206 且文件头为 M4A `ftyp`；1 台返回 403 |

两家的接口都是**移动网页自己在用的非官方接口**，不是开放平台正式 API，没有稳定性承诺；没有调用需要登录的 App 私有接口，没有绕过付费或 DRM，只读取免登录可见的免费电台回放。

## 2. 接口与媒体证据

### 2.1 喜马拉雅

- 目录：`GET https://m.ximalaya.com/radio-first-page-app/search?locationId=0&locationTypeId=0&pageNum=1&pageSize=30&categoryId=0`
  - `ret=0`，`data.total=300`，本次返回 30 台，含 `id/name/categoryName/coverLarge/playUrl` 等字段。
- 节目单：`GET https://m.ximalaya.com/radio-first-page-app/radio/getPlayPageInfo?radioId=1789`
  - 返回 `radio`、`currentProgram`、`yesterdayPrograms`、`todayPrograms`、`tomorrowPrograms`。
  - 每个节目含 `name/startTime/endTime/programScheduledId`，历史地址在 `radioPlayUrlDTO.aac64`（或 `aac24`）：
    `http://live.ximalaya.com/radio-first-page-app/history/{streamId}/64.m3u8?start={epochMs}&end={epochMs}`，实测改为 `https://` 可直接取。
  - `streamId` 不一定等于 `radioId`（如北京新闻广播 `radioId=1789`，流为 `1994`），App 直接使用接口返回的 URL，不自行拼接。
- 播放验证：北京新闻广播 2026-12-27 00:00–01:00
  - `https://live.ximalaya.com/radio-first-page-app/history/1994/64.m3u8?start=1798300800000&end=1798304400000` → HTTP 200，`application/vnd.apple.mpegurl`。
  - `#EXTM3U / #EXT-X-VERSION:3 / #EXT-X-PLAYLIST-TYPE:VOD / #EXT-X-ENDLIST`，505 个分片，`#EXTINF` 合计 3535 秒。
  - 首、次、中、尾分片均 HTTP 200 `audio/x-aac`，约 57 KB/片；`ffprobe`：AAC，44.1 kHz，双声道，约 64.9 kbps，单片 7.027 秒，可直接解码。
- 口径：`todayPrograms` 里也会带尚未结束时段的 URL，App 以 `end <= 当前时间` 过滤，只展示已结束节目；`tomorrowPrograms` 不使用。

### 2.2 蜻蜓 FM

- 目录：`GET https://webapi.qtfm.cn/api/mobile/radio/list/0/0` → `radioList` 20 台（`content_id/title/categories/region/nowplaying` 等）。
  - `https://webapi.qtfm.cn/api/mobile/radio/filter` 可拿到 32 个地区与 14 个分类，后续可按 `radio/list/{filterId}/{regionId}` 扩目录（本分支先接首屏 20 台）。
- 节目单：`GET https://webapi.qtfm.cn/api/mobile/radio/channels/{channelId}` → `playBill.yesterday/today/tomorrow`。
  - 每条含 `title/broadcasterNames/programId/startTime/endTime`（ISO UTC）及 `mediaParams{channelId,date,startTime,endTime}`。
- 回放地址（与 `m.qtfm.cn` 公开播放器脚本同款）：
  - 先访问 `https://m.qtfm.cn/categories/5/`，从 `Set-Cookie` 取 `msite_id`（UUID）。
  - `sig = hex(HMAC-MD5(key = 网页播放器内置常量, message = channelId + date + startTime + endTime + msite_id))`。
  - `https://webapi.qtfm.cn/media/live/{channelId}/{date}/{startTime}/{endTime}/{sig}.m4a?msite_id={msite_id}`。
  - 实测向量：`4804 / 20261227 / 000000 / 010000 / aeb44732-cecd-4e7b-826f-e92f5a29b083` → `1a27ad7f6d04c2d0df11d3b528bc70af`（已写入单测防止回归）。
- 播放验证：怀集音乐之声 `4804`，2026-12-27 00:00–01:00《（都市夜归人）》
  - Range `bytes=0-2047` → HTTP 206；完整 GET → HTTP 200，响应头写 `audio/mpeg`，实际字节是 `ftypM4A `。
  - 完整文件 11,442,594 字节；`ffprobe`：容器 `mov/mp4/m4a`，AAC-LC，44.1 kHz，双声道，约 24 kbps，时长 3597.37 秒；`ffmpeg` 解码前 20 秒退出码 0。
  - 同一台在 12-27 23:4x 还验证了「昨天」4 段 +「今天」已结束 4 段，8/8 均 HTTP 206。
  - **重定向坑（模拟器实测）**：签名入口返回 `302`，`Location: http://lcache.qtfm.cn/cache/...m4a`。Media3 `DefaultHttpDataSource` 默认拒绝 HTTPS→HTTP 跨协议跳转，首轮模拟器报 `InvalidResponseCodeException: Response code: 302`；改为 `setAllowCrossProtocolRedirects(true)` 后复测正常播放。
- 边界：
  - 节目单只列出昨天 / 今天 / 明天；只回放已结束的昨天与今天时段，明天及进行中时段不展示。没有找到比昨天更早的公开回放入口，本分支不承诺 7 天回放。
  - 抽样 20 台中 `清晨音乐台(4915)` 的首段回放返回 HTTP 403 `application/xml`（目录与节目单正常），App 会显示源站拒绝/失效错误，不崩溃。

## 3. 分支里实际嫁接了什麼

新增 `com.eric.zradio.replay`，与原有直播 `Station / RadioEngine` 隔离，原直播选台、节目单、音效管线不改：

- `ReplayModels.kt`：平台、回放电台、回放节目、界面与播放状态。
- `ReplayParsers.kt`：两家目录/节目单解析、只保留已结束节目、蜻蜓签名；不依赖 Android 框架，可 JVM 单测。
- `ReplayRepository.kt`：OkHttp 访问公开接口；媒体地址只交给播放器流式请求，不落盘。
- `ReplayController.kt`：独立 Media3 `ExoPlayer` 点播 HLS / 渐进式 M4A，支持缓冲、播放、暂停、拖动、播完、错误提示；申请音频焦点。
- `ReplayViewModel.kt`：平台切换、目录分页/搜索、选台加载节目、播放协调。
- `ui/replay/ReplayScreen.kt`：手机竖屏（平台切换 + 搜索 + 横向电台条 + 节目列表 + 底部播放条），宽屏/车机（左侧电台目录 + 右侧节目单 + 单行紧凑播放条；横屏实测后专门压缩过高度）。
- 入口分两级：
  - **对应电台的入口**：手机电台行在收藏星标左侧新增蓝色历史时钟「听回放」；手机行「…」菜单也有「听回放」；车机电台行同样在收藏前新增「听回放」。只给已映射的 228 个内置台显示。
  - **全局入口**：手机顶栏「节目回放」、车机左侧工具行「回放」仍在，打开平台完整目录。

### 3.1 内置电台 → 回放电台的对应表（离线维护，运行时按 ID 不按名字）

上一版只有全局入口，这一轮把「对应电台自己的入口」补上了。不能直接在运行时按名字字符串匹配：把 `经典音乐广播` 规范化后会同时命中 `经典音乐广播FM94.8`、`经典音乐调频`、`经典音乐 FM90.5` 三个不同台；`CCTV-13 新闻` 也会误中 `新闻881`。所以对应表是构建时生成、逐条人工复核的静态资产 `app/src/main/assets/replay_station_map.json`：

- **覆盖**：495 个内置台中有 **228 个**（46%）给出至少一家平台的对应；喜马拉雅 **134** 个、蜻蜓 FM **216** 个、两家都有 **122** 个；中国大陆 226/391。其余 **267 个**在两家目录中找不到可靠对应，不显示逐台入口，仍可进平台总目录按名称搜索。
- **350 条外部引用**：274 条 `canonical`（NFKC、繁转简、去括号口号、去频率数字和「广播/电台/频率」等通用后缀后，名称唯一命中）；76 条 `alias`（同台别名或同城同频人工判断）。例：`上海流行音乐广播 动感101 FM101.7` → 上海动感101；`上海经典音乐广播` → 上海经典947；`上海第一财经广播 FM90.9` → 第一财经广播；`广州经济交通广播` → 广州交通广播。
- **防错配**：自动匹配必须唯一命中；有歧义的（如 4 经典音乐广播、17 CCTV-13 新闻、20 CCTV-15 音乐）一律不自动采用，宁可没有逐台入口。每条引用固化外部数字 `remoteId`（如 北京新闻广播 → 喜马拉雅 1789 / 蜻蜓 339），App 运行时只查表、不按名字猜。
- **锁定态**：从某个台的「听回放」进入后，回放页只选中该台并显示它的节目；切到另一平台时若该台也有映射就仍停在同一个台（北京新闻广播：喜马拉雅 15 段 / 蜻蜓 16 段）。再点顶栏全局「节目回放」才回到完整平台目录。

交互闭环：进入回放页前暂停正在直播的 `RadioEngine`；点已结束节目即播；同一节目再点或点底部按钮可暂停/继续；底部滑杆可拖动定位；返回直播页会停止回放。

### 本分支刻意没做的（实验边界）

- ~~只做前台回放：退后台/锁屏不继续，不接通知栏、蓝牙按键、车机 MediaSession，也不与直播的定时节目单联动。~~ 已在第 6 节改为与直播共享 MediaSessionService：回放可锁屏继续、通知栏/系统媒体键可控制；回放期间跳过节目单自动切台。
- 不缓存目录/节目单，不支持收藏/下载/倍速/跳过片头；没有做蜻蜓全地区目录；没有做喜马拉雅搜索（其 PC 搜索接口实测触发风控 `risk invalid`，本分支只用电台目录）。
- 蜻蜓签名常量来自公开网页脚本，源站改版/轮换即可能失效；喜马拉雅节目名可能返回「无节目 / 歌曲 / 未知节目」等原始占位名，App 原样展示。
- 第三方内容版权、服务条款与地区可用性由源站决定；本分支只做技术验证，未发布正式包。

## 4. 构建与验证

- 单元测试：`gradlew.bat testDebugUnitTest -PzradioBuildRoot=C:/build/zradio` → 15 个测试类 64 项全部通过；`ReplayParsersTest` 5 项（两家目录解析、只保留已结束节目、蜻蜓签名向量、URL 拼接），`ReplayStationMappingTest` 2 项（对应表解析、内置资产 228 条）。
- 调试包：`gradlew.bat assembleDebug -PzradioBuildRoot=C:/build/zradio` → `BUILD SUCCESSFUL`，产物在 ASCII 构建目录 `C:/build/zradio/app/outputs/apk/debug/app-debug.apk`（约 21.0 MB，未提交，未签名发布）。
- 实测环境：JDK 17，Android SDK Platform 34 / Build Tools 37.0.0，依赖使用本机已有 Gradle 缓存。
- 运行时检查：见下方「模拟器验收」小节。

## 5. 模拟器验收

环境：本机 `zradio_test` AVD，Android 14（API 34，x86_64），1080×2340 / 420 dpi，无窗口且 `-no-audio` 启动；安装的是本次 `assembleDebug` 调试包。因为模拟器关闭了音频输出，下面的「正在播放」是 Media3 实际进入 PLAYING、音频焦点被申请、进度持续推进的观测，不等同于人工听到了扬声器声音；文件可解码性由上面的 ffprobe / ffmpeg 单独证明。

1. **手机竖屏 · 喜马拉雅**：点顶栏「节目回放」→ 自动加载真实目录（清晨音乐台、北京新闻广播、怀集音乐之声…）并选中清晨音乐台，显示「昨天 10 段可回放」。点《清晨广播剧》→ 行内与底栏均显示「播放中 / 正在播放 · 清晨音乐台」，底部进度 `0:12 / 59:58`；点底栏暂停 → 「已暂停」、进度停在 `0:23`，按钮变为「播放回放」。
2. **手机竖屏 · 蜻蜓 FM**：切到「蜻蜓FM」→ 加载两广之声音乐台、怀集音乐之声、河北新闻广播等 20 台，首台显示「昨天 13 段可回放」。修复重定向后点《都市夜眠人》→ 「播放中 / 正在播放 · 两广之声音乐台」，进度 `0:11`，Media3 报告该段实际时长 `38:41`（短于节目单标称的 59:00，播放器以实际文件为准）。暂停到 `0:24` → 再点恢复，4 秒后 `0:30`；点进度条约一半 → 跳到 `19:24` 并继续推进；按 Home 退后台再回来 → 自动变为「已暂停」`19:32`。
3. **403 错误闭环**：在蜻蜓目录滑到并选择 `清晨音乐台(4915)`，节目单正常显示 8 段；点《清晨剧场》→ 行内「失败」、底栏「源站未提供这段回放（HTTP 403）」，应用未崩溃；logcat 为 `InvalidResponseCodeException: Response code: 403`，与接口抽样一致。
4. **车机横屏 / 宽屏**：旋转到 2340×1080 后进入车机布局，左侧工具行出现「回放」入口；回放页变为左目录右节目单两栏。首版底部大播放条在横屏挤得只剩一行，已改为单行紧凑播放条并复测：喜马拉雅《清晨广播剧》在横屏显示「正在播放 · 清晨音乐台」`0:10 / 59:58`，同时可见多个电台与多条节目。
5. **与直播互斥**：在直播页播放《中国交通广播》时点「节目回放」→ 进入回放页；从回放页返回后直播页停在「播放」按钮与「暂停」状态，没有自动续播；回放底栏消失（`closeReplay()` 已 stop + clear）。
6. **逐台入口（手机，复测）**：滚到 `北京新闻广播` 行，星标左侧出现蓝色历史时钟「听回放」；点它进入后回放页只选中 `北京新闻广播`（喜马拉雅 · 新闻台 · 今天 15 段可回放），不是目录首台。切到「蜻蜓FM」仍是 `北京新闻广播`（资讯台 · 北京 · 今天 16 段）；点《整点快报》→「正在播放 · 北京新闻广播」`0:09 / 13:57`。返回后再点顶栏「节目回放」→ 恢复完整蜻蜓 FM 目录（两广之声音乐台等），说明全局入口不受锁定态影响。
7. **逐台入口（车机，复测）**：车机布局滚到 `Shanghai FM 101 上海动感101` 行，收藏星标左侧出现同款蓝色「听回放」图标；点它进入回放页，左栏电台目录只剩 `上海动感101`，右栏显示「喜马拉雅 · 音乐台 · 今天 1 段可回放 / 昨天 9 段」，证明用的是该台的远程 ID 而非目录首台。截图：`replay-spike-mapped-car.png`。

| 喜马拉雅 · 手机竖屏回放 | 蜻蜓 FM · 手机竖屏回放 | 喜马拉雅 · 车机横屏回放 |
|---|---|---|
| ![喜马拉雅手机回放](replay-spike-ximalaya-phone.png) | ![蜻蜓FM手机回放](replay-spike-qingting-phone.png) | ![喜马拉雅横屏回放](replay-spike-ximalaya-car.png) |

| 手机电台行的「听回放」图标 | 从该台进入后的锁定回放页 | 车机电台上「听回放」图标 |
|---|---|---|
| ![手机逐台入口](replay-spike-mapped-phone.png) | ![手机锁定北京新闻广播](replay-spike-focused.png) | ![车机逐台入口](replay-spike-mapped-car.png) |

## 6. v2 整合：按现有 UI / 播放逻辑重做（2026-12-28）

上一轮留下的三个问题这一轮全部处理：日期二选一、回放明面提示、锁屏停止。方向不再做独立实验页+独立 ExoPlayer，而是并回现有收听体系。

### 6.1 日期：今天 / 昨天 是两个选项，不是小标题

`EpisodesList` 去掉了按天分组的两行 header，改成等宽两段选择条：`今天 · 18 段` / `昨天 · 48 段`（数字实时）。默认今天；今天为空自动落昨天；点选项只过滤列表、不打断正在播的节目；正在播的节目属于哪一天，该选项会显示圆点 +「回放中」（即使你在看另一天也能找到它）。某天为 0 时给对应空态。`ReplayStationSheet`、全量 `ReplayScreen` 共用这一组件。截图：`replay-spike-v2-sheet.png`。

### 6.2 明面提示：四处都能一眼看出是回放

- **底部小播放条**（手机主界面，取代回放专属大底栏）：新增实心「回放」徽标（历史时钟图标），标题用节目名，第二行`正在回放 · 北京新闻广播 · 昨天 · 23:12–00:00`，下面有细进度线与 `0:10 / 48:04`。回放态默认取代原直播 dock，正在直播的旧状态不会冒充回放。点击进入回放 NowPlaying。
- **正在回放页**（沿用 NowPlayingSheet 的 ModalBottomSheet 外形）：顶部「正在回放」，显示节目名、电台 · 昨天 23:12–00:00、`回放 · 喜马拉雅 · 已结束节目` 标签、可拖动进度条、`结束回放，回到直播`。直播专属的线路健康度、实时响度、协议延迟在回放态不出现。截图：`replay-spike-v2-now.png`。
- **系统通知 / 锁屏**：MediaMetadata title = `回放 · 声音档案`，artist = `北京新闻广播 · 昨天 23:12–00:00`，MediaSession 显示 Pause 动作。
- **车机横屏**：回放时整屏进入 `CarReplayStage`：`回放模式` 徽标、`回放 · 喜马拉雅`、节目名、`北京新闻广播 · 今天 10:15–10:25`、`正在回放`、可拖的进度条和暂停键；`返回直播列表` 即退出回放。截图：`replay-spike-v2-car.png`。
- 原全屏 `ReplayScreen`（顶栏「节目回放」进入的完整平台目录）保留为找台兜底，它的 `ReplayPlayerBar` 也改成「回放 · 节目名」/「正在回放 · …」文字。

### 6.3 锁屏：并回现有 MediaSessionService，而不是给 ReplayController 再开服务

- `ReplayController` 提升为 `ZRadioApp.replayController`（app 级单例）。`ReplayViewModel` 不再 `onCleared()` 释放它；`ReplayScreen` 的 `ON_STOP -> onPauseForBackground()` 已删除。
- `RadioPlaybackService`（现有那个 `MediaSessionService`）新增 `ACTION_USE_REPLAY` / `ACTION_USE_LIVE`：`mediaSession.setPlayer(replayController.playerOrNull())` 接管回放 Player，返回时换回直播 `livePlayer`；继续走原通知渠道 `zradio2_media_playback`、原 `DefaultMediaNotificationProvider`、原 MediaSession。`onTaskRemoved` 现在同时看 `replayController.state.value.isEngaged`，不会因直播不活跃而停服务。
- `RadioEngine.playStation()` 开头：如果回放在播则 `replayController.stop()`；并 `requestLivePlayer()` 把会话交回直播。`ProgramAlarms.playIfDue()` 在回放在播时直接返回 false，避免定时节目单打断回放。
- 回放 MediaItem 带 MediaMetadata（标题带「回放 ·」+ 电台/日期），ExoPlayer 的 onPlaybackStateChanged 仍驱动同一个 `ReplayPlaybackState` 给 UI；`RadioUiState` 新增 `replayPlayback`，MainActivity 用 `stateWithReplay = state.copy(replayPlayback = replayPlayback)` 喂给 PhoneLayout/CarLayout。
- 从电台行「听回放」进入改成 `ReplayStationSheet` 的 `ModalBottomSheet`（同 NowPlayingSheet 的用法），只显示该台；两家都有映射时才出现「来源」喜马拉雅/蜻蜓FM 切换；选完节目面板收起回主界面底部 dock。点顶栏「节目回放」仍是 `ReplayScreen` 全局目录。

### 6.4 模拟器复测（Android 14 AVD，no-audio）

1. **日期选项**：北京新闻广播 → 听回放 → sheet 顶部显示 `今天 18 段` / `昨天 48 段`；点昨天后列表第一条变为《声音档案》23:12–00:00，点今天返回《北广生活时间》等，切换未退出 sheet。
2. **底部 dock 明面提示**：点《声音档案》后 sheet 收起，主界面底部出现 `回放` 徽标 + `声音档案` + `正在回放 · 北京新闻广播 · 昨天 · 23:12–00:00` + 0:09/48:04，并持续走。截图：`replay-spike-v2-dock.png`。
3. **正在回放页**：点 dock 打开：`正在回放`、`声音档案`、`北京新闻广播 · 昨天 23:12–00:00`、`回放 · 喜马拉雅 · 已结束节目`、进度条、`结束回放，回到直播`。截图：`replay-spike-v2-now.png`。
4. **锁屏 / 系统媒体**：屏幕关闭（`dumpsys power`：mWakefulness=Asleep）20 秒后 `dumpsys media_session` 仍 `state=PLAYING(3), position=61048`（锁屏前 40071，20 秒前进约 21 秒）；通知 `android.title=String (回放 · 声音档案)` 且有 `Pause` 动作。`cmd media_session dispatch pause` → `PAUSED`（position 126477），`dispatch play` → `PLAYING`（129515）。说明同一个 MediaSession 的锁屏播放与媒体键控制生效，不再被 ON_STOP 暂停。
5. **车机回放舞台**：回放中旋到 2340×1080 → `回放模式`、`回放 · 喜马拉雅`、`北广生活时间`、`北京新闻广播 · 今天 10:15–10:25`、`正在回放`、进度 0:15/10:02、暂停键，`返回直播列表` 可见。截图：`replay-spike-v2-car.png`。
6. **退出回放**：回放中点直播电台行（同一 `RadioEngine.playStation` 路径）→ 回放 dock 消失，底栏回到直播电台状态（HLS · 1/3 · 缓冲），证明 session 回到 livePlayer；先前 live 流来源错误由源站偶发，非本次改动。

复测后 `gradlew.bat testDebugUnitTest` → 15 个测试类 64 项全部通过；`assembleDebug` → BUILD SUCCESSFUL（APK ≈21.2 MB）。

![v2 日期选项](replay-spike-v2-sheet.png)

| v2 底部回放 dock | v2 正在回放页 | v2 车机回放舞台 |
|---|---|---|
| ![v2 底部回放 dock](replay-spike-v2-dock.png) | ![v2 正在回放页](replay-spike-v2-now.png) | ![v2 车机回放舞台](replay-spike-v2-car.png) |

## 7. v3：±5 秒快进退、dock 拖动定位、48 小时断点续播（2026-12-28）

### 7.1 实现的规则

- **快退/快进 5 秒**：`ReplayNowPlayingSheet` 的中央播放键两侧各加一个按钮：`快退5秒`（Replay5 图标）和 `快进5秒`（Forward5 图标），走 `ReplayController.skipBy(±5000)`；以播放器当前位置为基准，夹在 `[0, duration]`。`CarReplayStage` 同样补了这两个按钮。底栏 dock 本身不放（保持小播放条简洁）。
- **dock 拖动定位**：`PhoneLayout.ReplayBottomDock` 的细进度线换成真正的 Material3 `Slider`；拖动时只改本地 `dragFraction` 预览，不追着每帧 seek；松手 `onValueChangeFinished` 才调用 `onReplaySeek((f*duration).toLong())` → `ReplayViewModel.seekTo` → `ReplayController.seekTo`。时间标签跟着拖动值变；`duration <= 0` 或 ERROR 时禁用。
- **48 小时断点续播**：`ReplayProgressStore`（`SharedPreferences` 文件 `zradio_replay_progress`，独立于现有 UserPreferences）按 `episodeKey` 存 `pos` 与 `at`（unix ms）。过期按 `now - at >= 48h` 判定（与回听窗口一致），`init` 与 `load` 时清理；读到的位置 <3 秒或离结尾 <5 秒视为无意义/已播完，不续。`play(episode)` 先 `progressStore.load` → 初始 `positionMs=startAt`、`resumedFromMs`、`seekTo(startAt)` 后再准备。
- **什么时候写**：① 每 5 秒的 ticker 记一次；② `pause()` / 播放状态变 PAUSED、`onPlayerError` 时立刻记；③ `seekTo` / `skipBy` 后立刻记；④ `stop()`（结束回放回直播 / 切到直播电台）记；`PLAYING -> ENDED` 清除。`resumedFromMs` 给正在回放页面显示绿色 `已从上次 14:36 继续` 的明面提示。
- 设计意图：回放只有昨天/今天、最多 48 小时，所以不无限保留；以 episodeKey（`ximalaya:<programScheduledId>:<startMs>` / `qingting:<channel>:<date>:<start>:<end>`）作为键，同节目重播才恢复，不会串台。若用户从头再播完或拖到末尾结束，记录会清掉。

### 7.2 模拟器复测（Android 14 AVD，no-audio）

1. 北京新闻广播《话里话外》（今天 11:15–11:45，30min）回放页：中央暂停键两侧出现 `快退5秒`、`快进5秒` 按钮和对应图标（`replay-spike-v3-skip.png`）。
2. 快退：`dumpsys media_session` position 26035ms -> 23229ms，期间播放时间过了 2.28s，等效约 -5s；快进：912040 -> 919832（经过 2.94s，等效 +5s）。
3. dock 拖动：`SeekBar` 范围 `[11,2009][1069,2125]`；从 x=120 拖到 x=540 后，media position 51043 -> 859822，dock 显示 `14:22 / 29:59`（`replay-spike-v3-dock-drag.png`）。
4. 断点续播：拖到 ~14:24 后 `adb shell am force-stop com.eric.zradio`，重启 app 并重新选同一集：《话里话外》不是从 0 开始，而是从 `14:42` 继续，`dumpsys media_session` position 884063；正在回放页显示 `已从上次 14:36 继续`（`replay-spike-v3-resume.png`）。`run-as com.eric.zradio cat shared_prefs/zradio_replay_progress.xml` 记录 `pos:ximalaya:514849:1798427700000 = 871554`。
5. `ReplayProgressPolicyTest` 2 项：48h 边界过期、<3s/结尾<5s 不记。总测试 16 个测试类 66 项全部通过。

| v3 ±5s 快进退 | v3 dock 拖动 | v3 48h 续播 |
|---|---|---|
| ![v3 ±5s](replay-spike-v3-skip.png) | ![v3 dock drag](replay-spike-v3-dock-drag.png) | ![v3 resume](replay-spike-v3-resume.png) |

## 8. v4：修复蜻蜓回放不可用、收藏行去掉星标（2026-12-28 下午）

### 8.1 蜻蜓 FM 的回放地址会不会刷新？为什么之前一个都播不了？

实测回答：**签名本身不带时间戳，但签名绑定的是「时段分块」`(channelId, date, startTime, endTime)`，而蜻蜓会重排时段分块**。例：怀集音乐之声 `4804` 的 `003000-010000` 在 23:45 有效（HMAC 对上，`302 -> 206`），隔天同一个 URL 返回 `404 Not Found`——因为后来 `00:00–01:00` 是一个整块，`00:30–01:00` 这个旧分块已不存在。另外，App 之前真正全军覆没的主因不是签名过期，而是两处：

1. **`msite_id` 抓取失败（主因，App 内 0% 可用）**：原代码从 `https://m.qtfm.cn/categories/5/` 的 `Set-Cookie` 取 `msite_id` 参与 HMAC。但 CDN 缓存命中的 HTML 响应**不带 `msite_id` cookie**，于是 `loadEpisodes` 直接抛 `蜻蜓FM未下发 msite_id`（在签名 release 包的模拟器里 100% 复现：界面显示「获取失败：蜻蜓FM未下发 msite_id」）。
   - 验证服务端逻辑：把 HMAC 消息里的 `msite_id` 和 URL 参数 `msite_id` 换成**本地自己生成的 UUID**（与 cookie 完全无关），请求仍返回 `302 -> 206`，拿到 `ftyp` M4A。说明服务端只校验「URL 上的 msite_id 与签名一致」，不要求它来自 Set-Cookie。
2. **旧分块 URL 失效 + 302 跳 HTTP**：节目单隔几小时重排分块后，列表里缓存的旧 URL 就 404；且 `webapi.qtfm.cn` 的 302 `Location` 是 `http://lcache.qtfm.cn/...` 明文 HTTP。

### 8.2 修复方式

- **`msite_id` 改成本地生成并持久化**（`UUID.randomUUID()` 存 `zradio_replay_prefs` SharedPreferences），彻底去掉抓 HTML `Set-Cookie` 的失败点。
- **点播放时实时重签 + 解析 CDN 直链**（`ReplayRepository.resolveQingtingForPlay`）：每次点蜻蜓某集，先拉一次该台最新节目单，找 `key` 完全一致、或包含原 `startMs`、或时间重叠最长的已结束分块重新签名；再向签名 URL 发 `Range: bytes=0-0` 跟随一次 `302`，取出 `lcache.qtfm.cn` 的 `.m4a` 直链，并把 `http://lcache.qtfm.cn/` 升级为 `https://lcache.qtfm.cn/`（实测 HTTPS 直接 206，避免明文跳转折损）。网络失败或找不到分块时回退原 URL。
- **竞态与取消**：解析期间立刻把播放状态置为 `BUFFERING`（主界面 dock 马上显示「回放缓冲中」）；`ReplayViewModel` 用 `playRequestSeq` 忽略过期回调，快速连点不会串台；解析中点暂停、`closeReplay()`、或点直播电台切回直播（触发 `controller.stop()` → `onStopped` 回调）都会取消未完成的蜻蜓解析。
- **仍存在的源站边界**：少数台源站本身不放回放（抽样 20 台中 19 台 OK，`清晨音乐台(4915)` 的缓存文件返回 403），这种会显示「源站未提供这段回放（HTTP 403）」，属于源站限制而非签名失效。

### 8.3 收藏列表去掉星标，避免误触

手机 `收藏` 标签页下的电台行不再显示星标按钮（其他标签页保留星标方便加收藏）；「取消收藏」放进该行最右侧的「…」三点菜单（顺序：听回放、加入节目单、取消收藏）。收藏列表里「听回放」和「…」相距超过 100px，不会误触。

### 8.4 模拟器复测（Android 14，debug 包）

1. 修复前签名 release 包：全局回放切蜻蜓 FM → 界面显示「获取失败：蜻蜓FM未下发 msite_id」。
2. 修复后全局蜻蜓 FM：加载出 20 台目录，`今天 7 段 / 昨天 13 段`，点《下一站粤听粤爱》→ 「正在回放 · 两广之声音乐台 · 今天 12:00–14:00」，MediaSession `PLAYING(3)` position 8935。
3. 映射台切蜻蜓：北京新闻广播 → 听回放 → 来源选 `蜻蜓FM` → 点《整点快报》→ 正在回放页显示 **`回放 · 蜻蜓FM · 已结束节目`**，进度 `0:09 / 14:54`，`PLAYING(3)`。截图：`replay-spike-v4-qingting.png`。
4. 收藏列表：收藏北京新闻广播后进入「收藏」标签页，该行只有 `听回放` 与 `电台更多` 两个图标、没有星标；点 `…` 弹出「听回放 / 加入节目单 / 取消收藏」。截图：`replay-spike-v4-unfav-menu.png`。
5. 单测 16 个测试类 66 项全部通过。

| 收藏行无星标、取消收藏在菜单里 | 蜻蜓 FM 回放真实播放 |
|---|---|
| ![收藏菜单](replay-spike-v4-unfav-menu.png) | ![蜻蜓FM回放](replay-spike-v4-qingting.png) |

## 9. v6：回放定时暂停（2026-12-30）

回放控制器之前只有直播引擎 `RadioEngine` 的 `sleepEndAtMs` 定时器，回放页没有定时入口；现在回放单独接入同一套定时关闭交互。

### 9.1 规则与实现

- `ReplayPlaybackState` 新增 `sleepRemainingSec`；`ReplayController` 新增 `sleepEndAtMs` 与独立 `sleepJob`（250ms tick），不影响播放进度 ticker 与 48 小时断点。
- `setSleepTimerMinutes(minutes)`：`<=0` 取消并恢复音量 1.0；`>0` 记录截止时间、立即更新剩余秒数并启动倒计时。纯计算抽到 `ReplaySleepTimer`（`endAt/remainingSec/isExpired/fadeVolume`），便于 JVM 单测。
- 到点前 5 秒按 `left/5000` 线性降低 ExoPlayer 音量（最低 0.05），到点恢复音量 1.0、调用 `pause()` 暂停并清空剩余秒数；复用现有 `SleepTimerDialog`（15/30/45/60/90/120 分，显示剩余时间与「取消定时」）。
- 定时器在切换同一回放内节目、暂停/继续时保留；自然播完、播放出错、手动结束回放（stop）或释放控制器时清除。回放定时与直播 `RadioEngine` 的定时互相独立，切回直播后走直播自己的定时状态。
- 入口：手机底部回放 dock 右侧新增「定时」芯片（激活时显示 `${分钟}m`）；「正在回放」页新增「定时关闭」按钮；车机回放舞台右上角新增「定时关闭」按钮。

### 9.2 模拟器复测（Android 14，debug 包，no-audio）

1. 北京新闻广播 → 听回放 → 播放《北京新闻 新闻热线（短版）》：底部回放 dock 出现 `定时` 芯片（`replay-spike-v6-sleep-armed.png` 为选择后状态）。
2. 点 dock「定时」弹出原有 `定时关闭（柔和淡出）` 对话框（15/30/45/60/90/120 分）；选 `15分` 后 dock 芯片变为 `15m`；再次打开对话框显示 `剩余 14:46 · 结束前 5 秒线性淡出` 与「取消定时」。截图：`replay-spike-v6-sleep-dialog.png`。
3. 将模拟器系统时钟推进 16 分钟（adb root + `date -s`）后 3 秒：`dumpsys media_session` 从 `PLAYING(3)` 变为 `PAUSED(2)`，进度停在 0:57；dock 显示 `回放已暂停 · 北京新闻广播 · 今天 · 07:00–07:30`，定时芯片恢复为未激活的 `定时`。截图：`replay-spike-v6-sleep-paused.png`。
4. 暂停后点开「正在回放」页，可见新增的「定时关闭」按钮（`replay-spike-v6-nowplaying-timer.png`）。
5. 单测：新增 `ReplaySleepTimerTest` 3 项（取消/倒计时边界/最后 5 秒淡出）；全部 17 个测试类 69 项通过。

| 定时关闭对话框 | 定时激活（dock 15m） | 到点自动暂停 | 正在回放页入口 |
|---|---|---|---|
| ![定时对话框](replay-spike-v6-sleep-dialog.png) | ![定时激活](replay-spike-v6-sleep-armed.png) | ![到点暂停](replay-spike-v6-sleep-paused.png) | ![正在回放页定时](replay-spike-v6-nowplaying-timer.png) |

## 10. v7：回放体验四项（2026-12-30）

### 10.1 下一段与自动连播

- `ReplayQueue` 把同一天的节目按界面顺序排序，提供 `next/previous`；`ReplayViewModel.selectStation` 加载成功后 `setQueue` 给 `ReplayController`。
- `ReplayController.sync()` 首次进入 `ENDED` 时清掉该集断点与定时，并通过 `onEpisodeRequested` 交回 ViewModel `startEpisode`（蜻蜓走重新签名，喜马拉雅直接播）。`ReplayPlaybackState` 新增 `hasNextEpisode/hasPreviousEpisode`。
- 「正在回放」页在快进/快退下新增「上一段 / 下一段」；`RadioPlaybackService.useReplayPlayer` 改用 `ReplayController.sessionPlayerOrNull()` 的 `ForwardingPlayer`，把 `COMMAND_SEEK_TO_NEXT/PREVIOUS` 和 `seekToNext/Previous(MediaItem)` 接到队列切换。
- 模拟器：第一条《北京新闻 新闻热线（短版）》点下一段 →《转播中央人民广播电台《新闻和报纸摘要》》，点上一段回第一条；把进度拖到末尾 6 秒后自动变成第二条且 `PLAYING(3)`；`adb shell cmd media_session dispatch next` 跳到第三条《新闻晨报 新闻热线（长版）》。截图：`replay-spike-v7-queue-controls.png`。

### 10.2 继续上次回放入口

- `ReplayProgressStore` 新增 `ReplayProgressPoint(positionMs, savedAtMs)` 与 `loadPoint`（原 `load` 保留）。`ReplayViewModel.resumeHint` 在该台已加载节目里找最新且仍有效（48h）的断点，写入 `ReplayUiState.resumeEpisode/resumePositionMs`。
- 电台回放抽屉顶部（来源切换下方）显示「上次听到《…》mm:ss · 今天/昨天 · 来源」，带「继续」与「从头播」。继续走原有 `playEpisode`（`ReplayController.play` 自己读断点，并显示「已从上次 … 继续」）；从头播调用 `playEpisodeFromStart`，先清该集断点再播。
- 模拟器：播过《新闻晨报 新闻热线（长版）》后停止，重开抽屉显示《新闻晨报 新闻热线（长版）》0:13 的「上次听到」卡片；点继续进入正在回放，显示「已从上次 0:13 继续」。截图：`replay-spike-v7-resume-card.png`。

### 10.3 节目单与回放冲突提示

- `ProgramAlarms.playIfDue` 不再在回放占用时直接 `return false`：先按原逻辑算 due 并把 occurrence 记入 handled，然后写入 `ReplayScheduleSwitchRequest` 与 `SwitchNotice(blockedByReplay=true)`。`RadioViewModel` 把 `scheduleNotice` 显示为 `08:19 · 节目单到点，正在回放未切台` 并弹一条 Toast；回放正在播放的「正在回放」页也有同一句提醒。
- 待切台请求保存在 `ProgramAlarms.pendingReplaySwitch`；回放 `isEngaged=false` 后 MainActivity 弹 `ReplayScheduleSwitchDialog`「回放挡住了节目单」，确认后 `viewModel.playStation` 切过去，取消清掉。
- 模拟器：用 `files/zradio2_prefs_backup.json` 种一条 08:19 的节目单（station 38 北京新闻广播，auto=true），08:18 前进入第 1 条回放；08:19 一到主页面底部条显示 `08:19 · 节目单到点，正在回放未切台`（截图 `replay-spike-v7-schedule-conflict.png`），打开正在回放也有；点「结束回放，回到直播」后弹确认框（`replay-spike-v7-schedule-prompt.png`），点「切到 北京新闻广播」→ MediaSession `PLAYING(3)`，dock 显示 北京新闻广播。

### 10.4 双源自动降级

- `ReplayViewModel.tryLoadFallback`：`loadEpisodes` 抛错时，如果这份映射还有另一家，自动 `showFocused(alt, notice=…)`，来源 chip 高亮真实源（`state.platform`），底部来源文字按新 station 更新；`sourceNotice` 显示「喜马拉雅加载失败，已自动切到蜻蜓FM」。`tryPlaybackFallback` 由 `ReplayController.onPlaybackError` 触发，用 `ReplayQueue.matchAlternative`（同日时段重叠→同名→10 分钟内）找另一家同一段，切源并重签播放。每轮尝试会记录已试来源，不会来回绕。
- 403 只作为普通播放错误进入自动降级；没有额外加「源站无回放」可见标签。`清晨音乐台(4915)` 这类没有第二映射源的仍走原错误提示，无感知。
- 模拟器：root + iptables `-m string --string m.ximalaya.com --algo bm -j REJECT` 只拦喜马拉雅 HTTPS 后重开 北京新闻广播；约 20 秒后出现绿色「喜马拉雅加载失败，已自动切到蜻蜓FM」，来源 chip 高亮蜻蜓FM，列表从喜马拉雅 12 段变成蜻蜓 14 段（截图 `replay-spike-v7-source-fallback.png`）；随后删掉 iptables 规则。

### 10.5 单测

- 新增 `ReplayQueueTest` 3 项：同日队列顺序/边界、时段重叠匹配、同名/邻近兜底；18 个测试类 72 项全部通过。

| 队列控制 | 继续上次 | 节目单冲突提示 | 回放后确认 | 双源自动降级 |
|---|---|---|---|---|
| ![队列控制](replay-spike-v7-queue-controls.png) | ![继续上次](replay-spike-v7-resume-card.png) | ![冲突提示](replay-spike-v7-schedule-conflict.png) | ![回放后确认](replay-spike-v7-schedule-prompt.png) | ![自动降级](replay-spike-v7-source-fallback.png) |
