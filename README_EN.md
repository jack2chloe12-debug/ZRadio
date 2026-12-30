# ZRadio for Android

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)

[简体中文](README.md) · [Changes](CHANGELOG.md) · [Security](SECURITY.md)

**Free and ad-free · Scheduled station switching · Replay · One APK for phones and Android head units**

[Download ZRadio.apk](https://github.com/jack2chloe12-debug/ZRadio/releases/latest/download/ZRadio.apk) · Android 7+ · Chinese interface

Schedule news at 7 am and traffic at 8 am on weekdays. Search by name, frequency or pinyin initials, save favorites and listen in the background. Missed a broadcast? Open 听回放 on a station row to play finished programmes from Ximalaya or Qingting FM.

The app inserts no ads. Broadcasters may carry their own advertising. Late alarms can be skipped after the scheduled minute. Replay covers 228 mapped stations and includes today/yesterday lists, ±5 s skips, draggable progress, 48-hour resume, auto-next and a sleep timer.

## Disclaimer

Station data comes from publicly accessible internet sources. ZRadio is an independent player. Third-party servers deliver the audio directly. All station names, trademarks and programs belong to their respective owners. The software license grants no rights to third-party content. Replay programme data and audio come from third-party operators such as Ximalaya and Qingting FM; their interfaces are unofficial and may change. Replay shows finished programmes only and offers no downloads. Follow local laws and provider terms. Availability varies by region, some streams use plain HTTP and mobile data charges may apply. [Request correction or removal](https://github.com/jack2chloe12-debug/ZRadio/issues/new) with the station name and official page. Do not post credentials or private information.

## Screens

<p>
<img src="docs/screenshots/stations.png" width="260" alt="ZRadio 2.4.0 station list">
<img src="docs/screenshots/replay-resume.png" width="260" alt="Replay sheet with the 上次听到 resume card">
<img src="docs/screenshots/replay-queue.png" width="260" alt="Replay now playing with 上一段 and 下一段">
</p>
<p>
<img src="docs/screenshots/replay-conflict.png" width="260" alt="Schedule conflict reminder while replaying">
<img src="docs/screenshots/replay-schedule-prompt.png" width="260" alt="Post-replay switch confirmation dialog">
<img src="docs/screenshots/replay-source-fallback.png" width="260" alt="Automatic Ximalaya to Qingting FM fallback">
</p>

## Build

Use JDK 17, Android SDK Platform 34 and Build Tools 37.0.0. Set ANDROID_HOME or configure Android Studio.

```sh
./gradlew testDebugUnitTest lintRelease assembleRelease
```

Use `gradlew.bat` on Windows. For non-ASCII Windows paths add `-PzradioBuildRoot=C:/build/zradio`. Release builds are unsigned. Use `assembleDebug` for local testing on a separate device.

## Privacy and licensing

Streaming servers see your IP address. Settings and history are stored locally and may be backed up by Android. Diagnostic exports may include station names and device details. Review them before sharing. See [privacy information](PRIVACY.md).

Original code is licensed under [MITNC-1.0 (MIT + NO CLAUDE)](LICENSE) (SPDX: `LicenseRef-MITNC-1.0`). Broadcast rights remain with their owners. See [third-party notices](THIRD_PARTY_NOTICES.md).
