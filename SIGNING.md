# Android 签名

预览 APK 的应用 ID 是 `org.yamabell.app.debug`，来自 Android Gradle Plugin 的调试签名。预览之间的覆盖安装要求签名证书一致。重建预览所用证书变化时，手机会将其识别为不同签名，重新安装预览会涉及其本地数据。

长期升级使用发布包名 `org.yamabell.app`。在开始正式发布前，由维护者确定私钥备份和签名地点。正式自建签名读取 `YAMABELL_KEYSTORE` 路径与 `YAMABELL_STORE_PASSWORD`，要求密钥别名为 `yamabell`，PKCS#12 存储与密钥使用同一个口令。

可在电脑上使用安全保管的 PKCS#12 私钥和系统环境导出的变量构建，并用 Android Build Tools 的 `apksigner verify --print-certs` 核对证书指纹。每次正式升级沿用同一个签名身份、原应用 ID，并递增 `versionCode`。仓库现有自动发布工作流构建预览。
