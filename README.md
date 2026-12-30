# ZRadio · 安卓网络收音机

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)

[English](README_EN.md) · [版本变化](CHANGELOG.md) · [隐私说明](PRIVACY.md) · [安全反馈](SECURITY.md)

**免费无广告 · 定时节目单换台 · 节目回放 · 手机和车机共用**

[下载 ZRadio.apk](https://github.com/jack2chloe12-debug/ZRadio/releases/latest/download/ZRadio.apk) · [查看发布记录](https://github.com/jack2chloe12-debug/ZRadio/releases) · Android 7.0 及以上

早上听新闻，通勤听交通广播，晚上听音乐。把电台和时间排进节目单，ZRadio 就能按星期自动换台；错过直播，还能从电台列表的「听回放」补听已结束的节目。

- **免费无广告** — 无需注册或订阅，应用不插入广告。电台播出的节目可能自带广告。
- **定时节目单换台** — 例如周一到周五 07:00 切到新闻台，08:00 切到交通台。可设置多组节目单，手动选台优先。
- **手机和车机共用** — 同一个安装包适用于安卓手机和可安装 APK 的安卓车机，支持手机布局与横屏驾驶布局。请停车后操作。
- **快速找台** — 按台名、频率或拼音首字母搜索，支持收藏排序、后台播放、锁屏控制、自定义电台及定时关闭。
- **节目回放** — 228 个已核对电台支持喜马拉雅 / 蜻蜓 FM 的已结束节目，今天 / 昨天分天，支持 ±5 秒快退快进、拖动进度、48 小时断点续播、自动连播和定时关闭。

## 界面

<p>
<img src="docs/screenshots/stations.png" width="260" alt="2.4.0 电台列表与播放栏">
<img src="docs/screenshots/replay-resume.png" width="260" alt="回放抽屉：上次听到与继续">
<img src="docs/screenshots/replay-queue.png" width="260" alt="正在回放：上一段与下一段">
</p>
<p>
<img src="docs/screenshots/replay-conflict.png" width="260" alt="节目单到点，正在回放未切台">
<img src="docs/screenshots/replay-schedule-prompt.png" width="260" alt="回放结束后确认是否切台">
<img src="docs/screenshots/replay-source-fallback.png" width="260" alt="喜马拉雅加载失败，已自动切到蜻蜓FM">
</p>

## 收听与节目单

- 内置 495 个台、730 条线路，优先排列 HTTPS 线路。部分旧台仅支持 HTTP，地区限制、网络和电台调整会影响可用性。
- 节目单支持按星期切台。建议允许精确闹钟和后台运行，跨分钟才送达的提醒会跳过。
- 2.1.1 起暂时下架 27 个台（见[更新记录](CHANGELOG.md)），相关节目需要重新选台。请使用同一签名的安装包覆盖安装。

## 免责声明

**电台数据来自网络**，目录整理自公开网络资源。ZRadio 是独立的网络收音机播放器，与所列电台没有官方隶属或合作关系。音频由第三方服务器直接提供，本项目不提供节目音频文件，也不运营转播服务。回放节目数据与音频来自喜马拉雅、蜻蜓 FM 等第三方源站，接口非官方并可能调整或失效；回放仅显示已结束的节目，不提供下载。

电台名称、商标、节目及音频版权归各自权利人所有。软件许可不授予第三方内容的使用或再分发权。请遵守所在地法律及电台服务条款。网络、地区限制或源站调整可能影响收听，项目不保证所有线路持续可用，也不对第三方节目内容作背书。使用移动网络可能产生流量费用。

如涉及侵权、错误信息或希望移除电台，请通过 [GitHub Issues](https://github.com/jack2chloe12-debug/ZRadio/issues/new) 提供台名、地区、官方页面和诉求，维护者将核实并处理。请勿公开个人证件、私密链接或访问凭据。

## 本地构建

运行环境为 Android 7.0 及以上。开发需要 JDK 17、Android SDK Platform 34 和 Build Tools 37.0.0。通过 ANDROID_HOME 或 Android Studio 配置 SDK。

```sh
./gradlew testDebugUnitTest lintRelease assembleRelease
```

Windows 使用 `gradlew.bat`。若路径含中文且单测无法加载类，可追加 `-PzradioBuildRoot=C:/build/zradio`，使用本项目专属输出目录。需要阿里云依赖镜像时追加 `-PuseAliyunMirrors=true`。

默认输出为 `app/build/outputs/apk/release/app-release-unsigned.apk`。本地试用可运行 `assembleDebug`，调试签名不能覆盖正式版。CI 仅检查和构建，正式签名在仓库外完成。

## 许可

原创代码采用 [MITNC-1.0（MIT + NO CLAUDE）](LICENSE)（SPDX: `LicenseRef-MITNC-1.0`）。电台及音频的权利范围见[第三方声明](THIRD_PARTY_NOTICES.md)。
