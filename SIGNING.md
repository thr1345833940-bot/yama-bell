# Android 签名

长期签名从 `0.1.0-beta01` 起使用应用 ID `org.yamabell.app`。此前的 `0.1.0-alpha01` 使用 `org.yamabell.app.debug` 和调试证书。Android 将两者作为独立应用安装，各自保存设置。

## 发布流程

每次发布递增 `app/build.gradle.kts` 中的 `versionCode`，更新 `versionName`，再推送与版本名匹配的 annotated tag，例如 `v0.1.0-beta01` 或 `v0.1.0`。工作流从标签说明生成 Release 文案，`-beta` 标签发布为预发行版。

如果上传前的任务失败，可在 Actions 中从 `main` 手动运行 `Publish signed Android release`，选用原有标签重试。

编译任务生成未签名 APK。发布任务使用仓库 Actions Secrets 中的 `YAMABELL_KEYSTORE_BASE64` 和 `YAMABELL_STORE_PASSWORD` 签名，验证包名、版本和 [证书 SHA-256 指纹](tools/release-certificate-sha256.txt)，再发布 APK 和 `SHA256SUMS`。签名使用 PKCS#12 格式，别名为 `yamabell`，密钥与密钥库共用口令。

后续覆盖安装沿用签名证书与应用 ID，并提高 `versionCode`。有独立保管的密钥时，可在电脑上设置 `YAMABELL_KEYSTORE` 路径及 `YAMABELL_STORE_PASSWORD`，执行 `./gradlew :app:assembleRelease`。用 Android Build Tools 的 `apksigner verify --print-certs` 核对证书指纹。

GitHub 设置页只显示 Secrets 的名称及更新时间。仓库或 Secrets 丢失后，恢复同一签名身份依赖维护者独立保管的密钥库和口令。
