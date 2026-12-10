# YamaBell · 山铃 · 山鈴

原生 Android 户外铃声工具，支持运动感应、定时及旋律模式。内置熊活动样本，可离线按地区或周边半径查询。

**签名预览版 `0.1.0-beta03` · Android 10 及以上**
[下载 APK](https://github.com/thr1345833940-bot/yama-bell/releases/download/v0.1.0-beta03/YamaBell-0.1.0-beta03.apk) · [发布记录](https://github.com/thr1345833940-bot/yama-bell/releases/tag/v0.1.0-beta03) · [产品页](https://thr1345833940-bot.github.io/yama-bell/) · [熊活动数据项目](https://github.com/thr1345833940-bot/japan-bear-data)

- 点按主界面铃铛试听，点按音色名称可切换音色。运动模式按虚拟铃舌惯性和碰撞发声，定时模式支持固定、波动和随机间隔，旋律支持固定、随步伐和程序生成。
- 桌面小部件可直接控制运行。放大后提供模式、音色、音量、灵敏度或间隔和五分钟休息。不同小部件可设置各自的音色列表。
- 通知和快捷磁贴使用同一个运行状态。磁贴在冷启动时打开 App 并启动。
- 熊出没页支持手动选地区、一次性粗略定位或上次位置，使用离线行政区索引显示地名。数据包单独更新，支持 v1 样本与 v2 移动快照。

## 构建

本机准备 JDK 17、Android SDK 36 与 Build Tools 36.0.0。使用仓库自带的 Gradle Wrapper。

```sh
./gradlew :core:check :app:assembleDebug :app:lintDebug
./gradlew :app:connectedDebugAndroidTest
```

签名版使用 `org.yamabell.app`。此前安装过 `0.1.0-alpha01` 的设备会将签名版安装为独立应用，各自保存设置。后续覆盖更新见 [SIGNING.md](SIGNING.md)。

[开发进度](PROGRESS.md) · [架构](ARCHITECTURE.md) · [测试记录](TEST_REPORT.md) · [隐私](PRIVACY.md) · [音频素材](AUDIO_LICENSES.md) · [地名数据](GEO_DATA.md)

## 日本語

山鈴は歩行などの動きで音を鳴らせる Android アプリです。タイマーやメロディー、ウィジェットからの操作に対応しています。山梨県などの出没報告サンプルをオフラインで閲覧できます。

## English

YamaBell is an offline Android trail bell with motion, timer, and melody modes. Its widgets control the same playback session. An embedded set of sourced bear reports supports offline browsing by place.
