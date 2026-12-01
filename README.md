# YamaBell · 山铃 · 山鈴

原生 Android 户外铃声工具，支持运动感应、定时及旋律模式。内置熊活动样本，可在离线状态按地区查询。

**签名预览版 `0.1.0-beta01` · Android 10 及以上**
[下载 APK](https://github.com/thr1345833940-bot/yama-bell/releases/download/v0.1.0-beta01/YamaBell-0.1.0-beta01.apk) · [发布记录](https://github.com/thr1345833940-bot/yama-bell/releases/tag/v0.1.0-beta01) · [产品页](https://thr1345833940-bot.github.io/yama-bell/) · [熊活动数据项目](https://github.com/thr1345833940-bot/japan-bear-data)

- 点按主界面铃铛试听。运动模式按虚拟铃舌惯性和碰撞发声，定时模式支持固定、波动和随机间隔，旋律支持固定、随步伐和程序生成。
- 桌面小部件可直接控制运行。放大后提供模式、音色、音量、灵敏度或间隔和五分钟休息。不同小部件可设置各自的音色列表。
- 通知和快捷磁贴使用同一个运行状态。磁贴在冷启动时打开 App 并启动。
- 附近报告默认使用内置 SQLite，可手动选地区或在授权后用一次大致位置做查询。下载更新要通过数据版本、范围和 SHA-256 校验。

## 构建

本机准备 JDK 17、Android SDK 36 与 Build Tools 36.0.0。使用仓库自带的 Gradle Wrapper。

```sh
./gradlew :core:check :app:assembleDebug :app:lintDebug
./gradlew :app:connectedDebugAndroidTest
```

签名版使用 `org.yamabell.app`。此前安装过 `0.1.0-alpha01` 的设备会将签名版安装为独立应用，各自保存设置。后续覆盖更新见 [SIGNING.md](SIGNING.md)。

[开发进度](PROGRESS.md) · [架构](ARCHITECTURE.md) · [测试记录](TEST_REPORT.md) · [隐私](PRIVACY.md) · [音频素材](AUDIO_LICENSES.md)

## 日本語

山鈴は歩行などの動きで音を鳴らせる Android アプリです。タイマーやメロディー、ウィジェットからの操作に対応しています。山梨県などの出没報告サンプルをオフラインで閲覧できます。

## English

YamaBell is an offline Android trail bell with motion, timer, and melody modes. Its widgets control the same playback session. An embedded set of sourced bear reports supports offline browsing by place.
