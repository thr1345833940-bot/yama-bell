plugins { id("com.android.application"); kotlin("android") }
android {
    namespace = "org.yamabell.app"
    compileSdk = 36
    defaultConfig { applicationId = "org.yamabell.app"; minSdk = 29; targetSdk = 36; versionCode = 1; versionName = "0.1.0-alpha01" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    val key = System.getenv("YAMABELL_KEYSTORE")
    if (!key.isNullOrBlank()) {
        signingConfigs.create("release") { storeFile = file(key); storePassword = System.getenv("YAMABELL_STORE_PASSWORD"); keyAlias = System.getenv("YAMABELL_KEY_ALIAS"); keyPassword = System.getenv("YAMABELL_KEY_PASSWORD") }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }
}
dependencies { implementation(project(":core")) }
