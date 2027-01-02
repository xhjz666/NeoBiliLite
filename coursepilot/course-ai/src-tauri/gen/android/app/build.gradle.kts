import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("rust")
}

// v3.7.3：宿主 app 模块 = 内嵌 CoursePilot（Tauri/Rust+React）+ NeoBiliLite 主界面（:bililite 库模块）。
// package / 版本号 / 签名仍沿用 NeoBiliLite 原值，保证老用户可直接覆盖升级。
val tauriProperties = Properties().apply {
    val propFile = file("tauri.properties")
    if (propFile.exists()) {
        propFile.inputStream().use { load(it) }
    }
}

android {
    compileSdk = 36
    namespace = "dev.courseai.app"
    defaultConfig {
        manifestPlaceholders["usesCleartextTraffic"] = "false"
        applicationId = "com.bililite.ai"
        minSdk = 24
        targetSdk = 35
        versionCode = 52
        versionName = "3.7.3"
    }
    signingConfigs {
        create("release") {
            // 沿用 NeoBiliLite 的项目内置发布签名（android/keystore/bililite-ai.p12）。
            // rootProject 为 coursepilot/course-ai/src-tauri/gen/android，向上 5 层即仓库根目录。
            storeFile = rootProject.file("../../../../../android/keystore/bililite-ai.p12")
            storePassword = "8ef59f842865407e9e10aa49b5c6da6f"
            keyAlias = "bililite-ai"
            keyPassword = "8ef59f842865407e9e10aa49b5c6da6f"
            // 兼容更多国产 ROM / 旧安装器：同时写入 JAR(v1)、APK v2、v3 签名块
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["usesCleartextTraffic"] = "true"
            isDebuggable = true
            isJniDebuggable = true
            isMinifyEnabled = false
            packaging {
                jniLibs.keepDebugSymbols.add("*/arm64-v8a/*.so")
                jniLibs.keepDebugSymbols.add("*/armeabi-v7a/*.so")
                jniLibs.keepDebugSymbols.add("*/x86/*.so")
                jniLibs.keepDebugSymbols.add("*/x86_64/*.so")
            }
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                *fileTree(".") { include("**/*.pro") }
                    .plus(getDefaultProguardFile("proguard-android-optimize.txt"))
                    .toList().toTypedArray()
            )
        }
    }
    packaging {
        // sherpa-onnx 的构建脚本把整个 jniLibs 都拷了过来；我们走 C API（Rust 绑定），
        // 不用它的 Java 绑定，这个 4.6MB 的 JNI 库不必进安装包。
        jniLibs.excludes.add("**/libsherpa-onnx-jni.so")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
}

rust {
    rootDirRel = "../../../"
}

dependencies {
    // v3.7.3：NeoBiliLite 主界面（Compose / Room / AI 面板 / 学习日历 / 插件系统…）
    implementation(project(":bililite"))
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-process:2.10.0")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.4")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.0")
}

apply(from = "tauri.build.gradle.kts")
