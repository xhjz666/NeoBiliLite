plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "com.bililite.app"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig { applicationId = "com.bililite.ai"; minSdk = 24; targetSdk = 35
        versionCode = 40; versionName = "3.5.1" }
    // v2.0 打包：签名信息从 Gradle 属性读取（可放 ~/.gradle/gradle.properties），
    // 未提供时 release 回退到 debug 签名，保证任何人拉下源码都能直接构建。
    val releaseStore = (project.findProperty("NEOBILI_STORE_FILE") as String?)
        ?: System.getenv("NEOBILI_STORE_FILE")
    signingConfigs {
        if (!releaseStore.isNullOrBlank()) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = project.findProperty("NEOBILI_STORE_PASSWORD") as String?
                keyAlias = project.findProperty("NEOBILI_KEY_ALIAS") as String?
                keyPassword = project.findProperty("NEOBILI_KEY_PASSWORD") as String?
            }
        }
    }
    buildTypes {
        // v0.4.17 发布加固:release 开启混淆与资源压缩(依赖库自带 consumer rules,无需额外 keep)
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // v2.0 打包：有正式密钥就用正式密钥，否则沿用 debug 签名便于自测安装
            signingConfig = if (!releaseStore.isNullOrBlank())
                signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
        debug { isDebuggable = true }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
    implementation("io.coil-kt:coil-compose:2.6.0")
    // 真·液态玻璃：背景折射引擎(Kotlin 2.2 / Compose 1.10)
    implementation("io.github.fletchmckee.liquid:liquid:1.1.1")
    // 插件系统：Lua 脚本引擎(LuaJ,纯 JVM 实现)
    implementation("org.luaj:luaj-jse:3.0.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation(platform("androidx.compose:compose-bom:2025.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
