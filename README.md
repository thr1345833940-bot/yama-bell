# YamaBell / 山铃 / 山鈴

Initial source checkpoint 0.1.0-alpha01. NOT an installable or validated release. Android 10+; target API 36, Kotlin; native Views and RemoteViews temporarily used for a dependency-light prototype. Core motion model is pure Kotlin. Run `tools/test-core.sh` with kotlinc and Java. Generate original WAVs with `python3 tools/generate_audio.py`.

With Android SDK 36, JDK 17 and Gradle 8.11.1, run `gradle :app:assembleDebug :app:lintDebug`. A GitHub Actions CI recipe is included but not executed. No remote or APK yet. Never use debug signing for a stable public release. Product app ID `org.yamabell.app` provisional until owner confirms. See PROGRESS.md.
