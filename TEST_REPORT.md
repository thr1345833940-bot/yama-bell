# 测试记录 · 0.1.0-alpha01

环境为 JDK 17、Gradle 8.13、Android SDK 36，执行日期为 2026-11-30。

| 检验 | 结果 |
| --- | --- |
| 纯 Kotlin 核心 | 通过静止、横向与斜向模拟步态、微振抑制、定时间隔、旋律重置和距离误差测试 |
| Android 编译 | `:app:assembleDebug` 和 `:app:assembleDebugAndroidTest` 通过 |
| 静态检查 | `:app:lintDebug` 通过 |
| APK 元数据与签名 | Android Build Tools 验证调试证书，包名 `org.yamabell.app.debug`，minSdk 29，targetSdk 36 |
| 音频样本 | 五个 WAV 均为单声道 16-bit PCM，峰值低于满量程且满足 SoundPool 样本长度限制 |

设备端测试入口为 `:app:connectedDebugAndroidTest`，覆盖预览应用中定时服务的启停、恢复，以及内置数据库的离线地区查询。设备厂商后台管理、数小时锁屏、续航、音色实际外放和蓝牙路由仍需真机验证。
