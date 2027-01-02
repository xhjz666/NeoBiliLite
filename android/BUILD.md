# 构建说明

Android 客户端使用 Kotlin + Jetpack Compose，工程位于 `android/`。
v3.7.3 起学习工作台（`com.bililite.study`）为原生 Compose 模块，直接编进同一个 APK。

## 环境

- JDK 17 及以上
- Android SDK Platform 36、Build Tools 36.0.0
- 项目自带 Gradle Wrapper（8.13），无需单独安装 Gradle

在 `android/local.properties` 中写入 `sdk.dir=/你的/Android/SDK` 路径，或设置 `ANDROID_HOME` 环境变量。

## 构建

```bash
cd android
./gradlew assembleRelease
```

产物位于 `android/app/build/outputs/apk/release/app-release.apk`（约 5MB）。

## 签名

Release 包统一使用工程内置的发布签名 `android/keystore/bililite-ai.p12`（已在 `app/build.gradle.kts` 配置），
与官方发布包签名一致，可直接覆盖升级。不再回退 debug 签名。

## 测试

```bash
./gradlew testDebugUnitTest
```

学习模块核心（FSRS-6 排期、讲稿规整、字幕/题目 JSON 解析）的测试见
`android/app/src/test/java/com/bililite/study/StudyCoreTest.kt`。
