# 测试记录

## 0.1.0-beta01 · 2026-12-01

| 检验 | 结果 |
| --- | --- |
| 构建 | GitHub Actions 上的 `:core:check`、`:app:lintRelease` 和 `:app:assembleRelease` 通过 |
| 长期签名 | 工作流从 Actions Secrets 读取密钥库和口令。发布 APK 的 v3 签名有效，证书 SHA-256 与仓库记录一致 |
| APK 元数据 | `org.yamabell.app`，版本 `0.1.0-beta01`，版本代码 2，minSdk 29，targetSdk 36 |
| 公开下载 | 匿名重新下载 APK 与 `SHA256SUMS`，通过 SHA-256、ZIP 对齐、签名、包名和版本校验 |
| 内置数据 | 已发布 APK 内的 SQLite 文件与源码中的 Japan Bear Data v0.1.0 样本具有一致的 SHA-256 |

首次运行的签名步骤通过，上传因 GitHub CLI 的发布参数冲突而停止。修正后从 `main` 以原标签重跑并完成发布。设备测试记录见下方的 alpha 版本，签名版的真机安装与锁屏运行待验证。[发布工作流](https://github.com/thr1345833940-bot/yama-bell/actions/runs/46586991881) · [APK 校验文件](https://github.com/thr1345833940-bot/yama-bell/releases/download/v0.1.0-beta01/SHA256SUMS)

## 0.1.0-alpha01 · 2026-11-30

环境为 JDK 17、Gradle 8.13、Android SDK 36，执行日期为 2026-11-30。

| 检验 | 结果 |
| --- | --- |
| 纯 Kotlin 核心 | 通过静止、横向与斜向模拟步态、微振抑制、定时间隔、旋律重置和距离误差测试 |
| Android 编译 | `:app:assembleDebug` 和 `:app:assembleDebugAndroidTest` 通过 |
| 静态检查 | `:app:lintDebug` 通过 |
| APK 元数据与签名 | Android Build Tools 验证调试证书，包名 `org.yamabell.app.debug`，minSdk 29，targetSdk 36 |
| 音频样本 | 五个 WAV 均为单声道 16-bit PCM，峰值低于满量程且满足 SoundPool 样本长度限制 |
| Android 15 模拟器 | 两项设备端自动化测试通过。定时服务能启动、暂停、恢复和停止。山梨县 9 条、长冈市 8 条报告离线可查，东京返回暂无覆盖。 |
| 熄屏检查 | 模拟器进入 Asleep 后仍有正在运行的音频前台服务和部分唤醒锁。停止后服务退出。 |
| 公开下载 | 重新下载预览 APK 并核对 SHA-256、签名、包名与嵌入 SQLite 的 SHA-256。 |

模拟器检查还生成了实际的主界面和报告页面截图，已用于产品页。结果见 [Android 15 工作流](https://github.com/thr1345833940-bot/yama-bell/actions/runs/46425830254)。设备厂商后台管理、桌面启动器兼容性、数小时锁屏、续航、音色实际外放和蓝牙路由仍需真机验证。
