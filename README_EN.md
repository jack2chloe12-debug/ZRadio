# ZRadio for Android

[简体中文](README.md) · [Changes](CHANGELOG.md) · [Security](SECURITY.md)

**Free and ad-free · Scheduled station switching · One APK for phones and Android head units**

[Download ZRadio.apk](https://github.com/jack2chloe12-debug/ZRadio/releases/latest/download/ZRadio.apk) · Android 7+ · Chinese interface

Schedule news at 7 am and traffic at 8 am on weekdays. Search by name, frequency or pinyin initials, save favorites and listen in the background. The same APK offers a driving layout on Android head units that allow APK installation. Set it up while parked.

The app inserts no ads. Broadcasters may carry their own advertising. Late alarms can be skipped after the scheduled minute.

## Disclaimer

Station data comes from publicly accessible internet sources. ZRadio is an independent player. Third-party servers deliver the audio directly. All station names, trademarks and programs belong to their respective owners. The software license grants no rights to third-party content. Follow local laws and provider terms. Availability varies by region, some streams use plain HTTP and mobile data charges may apply. [Request correction or removal](https://github.com/jack2chloe12-debug/ZRadio/issues/new) with the station name and official page. Do not post credentials or private information.

<img src="docs/screenshots/stations.png" width="300" alt="Station list on an Android 14 emulator">

## Build

Use JDK 17, Android SDK Platform 34 and Build Tools 37.0.0. Set ANDROID_HOME or configure Android Studio.

```sh
./gradlew testDebugUnitTest lintRelease assembleRelease
```

Use `gradlew.bat` on Windows. For non-ASCII Windows paths add `-PzradioBuildRoot=C:/build/zradio`. Release builds are unsigned. Use `assembleDebug` for local testing on a separate device.

## Privacy and licensing

Streaming servers see your IP address. Settings and history are stored locally and may be backed up by Android. Diagnostic exports may include station names and device details. Review them before sharing. See [privacy information](PRIVACY.md).

Original code is licensed under [Apache-2.0](LICENSE). Broadcast rights remain with their owners. See [third-party notices](THIRD_PARTY_NOTICES.md).
