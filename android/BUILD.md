# 构建说明（v3.7.3 起）

## 结构变化

v3.7.3 起，原「BiliLearn」模块被 **CoursePilot（MIT，https://github.com/wansui976/CoursePilot）**
整体替代并内嵌进 APK：CoursePilot 的 Tauri（Rust + React）工程随仓库附带在
`coursepilot/course-ai/`，NeoBiliLite 主界面（`android/app`，Kotlin + Compose）改为
**库模块 `:bililite`** 由 CoursePilot 的 Android 宿主工程引用。

构建根工程：`coursepilot/course-ai/src-tauri/gen/android`（Tauri CLI 生成的 Gradle 工程）。

## 环境

- JDK 17+
- Node 20+ / pnpm 10
- Rust stable + `rustup target add aarch64-linux-android`
- Android SDK（platform 36 / build-tools 36.0.0）+ NDK（29.0.13846066）
- `ANDROID_HOME`、`NDK_HOME` 环境变量

## 构建

```bash
cd coursepilot/course-ai
pnpm install --frozen-lockfile
pnpm tauri android build --apk --target aarch64
```

产物：`coursepilot/course-ai/src-tauri/gen/android/app/build/outputs/apk/**/release/*.apk`
（applicationId `com.bililite.ai`，使用 `android/keystore/bililite-ai.p12` 发布签名，可直接覆盖升级。）

## CI

GitHub Actions：`.github/workflows/android-apk.yml`（push main 或手动触发），
runner 自带 Android SDK/NDK，Rust 交叉编译 + Gradle 打包全在云端完成。
旧版 `android/` 单独的 Gradle 根（settings/build/gradlew）已移除。

## 关键文件

| 文件 | 作用 |
|---|---|
| `android/app` | NeoBiliLite 主界面（库模块 `:bililite`），清单里保留启动 Activity / 番茄钟服务 / FileProvider |
| `coursepilot/course-ai/src-tauri/gen/android/app` | 宿主 app 模块：applicationId / 版本号 / 签名 / 混淆 / 合并清单 |
| `coursepilot/course-ai/src-tauri/gen/android/settings.gradle` | 引入 `:bililite`（`projectDir` 指回 `android/app`）与 Tauri 生成的模块 |
| `coursepilot/course-ai/src-tauri/src/host_bridge.rs` | 启动时读取 NeoBiliLite 的桥接文件（登录 token → 云端 AI 配置；B 站 Cookie → bilibili.txt） |
| `android/app/.../ui/CoursePilotEntry.kt` | 底部「学习」栏入口：写桥接文件 + 拉起 `dev.courseai.app.MainActivity` |
