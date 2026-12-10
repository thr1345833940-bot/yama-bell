# 测试记录

## 0.1.0 · 2026-12-11

- `:core:check`、`:app:lintRelease` 和 `:app:assembleRelease` 通过。
- 公开 APK 为 21.75 MiB，包名 `org.yamabell.app`，版本代码 5，Android 10 起可用。工作流验证 APK v3 签名与原证书一致。重新下载后通过 SHA-256 校验，并核对随包数据与 beta03 一致。
- 在 Android 15 模拟器上安装公开签名的 beta03，选中定时模式，再覆盖安装正式版。正式版可打开，原定时模式保留。
- 界面、数据更新和定位的验收范围见下方 beta03 记录。设备厂商的定位和省电模式行为需真机验证。

[发布与覆盖安装](https://github.com/thr1345833940-bot/yama-bell/actions/runs/48670748876) · [SHA-256 校验文件](https://github.com/thr1345833940-bot/yama-bell/releases/download/v0.1.0/SHA256SUMS)

## 0.1.0-beta03 · 2026-12-10

| 检验 | 结果 |
| --- | --- |
| 构建与静态检查 | `:core:check`、调试与发布编译、`:app:lintDebug`、`:app:lintRelease` 通过 |
| 签名与下载 | 公开 APK 大小 21.75 MiB。重新下载后通过 SHA-256 校验，v3 签名证书与 beta02 一致。包名 `org.yamabell.app`，版本代码 4，minSdk 29，targetSdk 36 |
| 覆盖升级 | Android 15 模拟器先安装公开签名的 beta02 并选择定时模式，再覆盖安装公开签名的 beta03。应用可打开，并保留原定时模式 |
| 山铃界面与服务 | 检查感应、定时和三种旋律选项，音色切换与试听入口，以及媒体音量为零的警告。定时服务在切页及模拟器熄屏后保持运行，停止后退出前台 |
| 熊出没界面 | 核对筛选旁的报告数量、零结果、人员受伤报告详情、数据来源、在线最新状态及离线更新失败提示 |
| 位置与地区 | 验证拒绝权限、系统定位关闭、有界提供者回退、离线地名匹配、跨行政区半径查询。使用 Android 模拟定位验证当前位置和上次位置的区别、切页后保留半径、手动切到新潟县后清除周边条件 |
| 多语言与大字号 | 核对英语基本流程，以及 320 dp 宽、1.5 倍字号下切换简体中文与日语的实际界面 |
| 数据兼容与恢复 | 6 项设备测试通过。内置 SQLite 的 SHA-256 与 v0.1.0 样本一致。从数据项目提交 `eb6bf4c` 构建 v0.3.0 全国移动包，验证更新进度、安装、查询及损坏下载后保留原有数据。公开更新仍提供 v0.1.0 |

上游公开清单仅有发布时间字段。OPPO 真机上的室内与断网定位、锁屏和省电模式、桌面小部件与快捷磁贴仍需实际设备验证。

[构建](https://github.com/thr1345833940-bot/yama-bell/actions/runs/48495788149) · [设备端测试和基本界面](https://github.com/thr1345833940-bot/yama-bell/actions/runs/48494510368/artifacts/16375968905) · [定位与大字号](https://github.com/thr1345833940-bot/yama-bell/actions/runs/48496590070) · [签名发布](https://github.com/thr1345833940-bot/yama-bell/actions/runs/48496166858/job/148980427933) · [覆盖升级](https://github.com/thr1345833940-bot/yama-bell/actions/runs/48508904686)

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
