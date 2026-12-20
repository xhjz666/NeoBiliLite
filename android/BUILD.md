# NeoBiliLite 2.0.0 构建与签名

应用 ID 为 `com.bililite.ai`，`versionCode` 为 `50`，最低支持 Android API 24，`targetSdk` 为 35，`compileSdk` 为 36。

## 环境

- JDK 17 及以上。
- Android SDK Platform 36，Build Tools 36.0.0。
- 自带 Gradle 8.13 Wrapper。

`settings.gradle.kts` 已把阿里云 Maven 镜像排在 `google()` 之前，国内网络可以直接构建；
若网络正常也可以删掉这三行 `maven { url = uri("https://maven.aliyun.com/...") }` 走官方源。

## 构建

1. 在 Android Studio 打开压缩包内的 `android` 工程。命令行使用时，设置 `ANDROID_HOME` 指向本机 SDK，
   或在工程根目录的 `local.properties` 中设置 `sdk.dir`。
2. `./gradlew assembleDebug` 构建调试 APK，产物位于 `app/build/outputs/apk/debug/`。
3. `./gradlew testDebugUnitTest` 运行单元测试。
4. `./gradlew assembleRelease` 构建发布 APK，产物位于 `app/build/outputs/apk/release/`。

## 签名

v2.0 起签名信息从 Gradle 属性读取，不写死在工程里：

```properties
# ~/.gradle/gradle.properties
NEOBILI_STORE_FILE=/绝对路径/neobili-release.jks
NEOBILI_STORE_PASSWORD=你的密码
NEOBILI_KEY_ALIAS=neobili
NEOBILI_KEY_PASSWORD=你的密码
```

- 提供了上述属性 → release 用你的正式密钥签名；
- 未提供 → release 自动回退 debug 签名，仍可直接安装自测；
- 也可以继续用 Android Studio 的 **Build → Generate Signed App Bundle or APK**。

生成新密钥：

```bash
keytool -genkeypair -v -keystore neobili-release.jks -keyalg RSA -keysize 2048 \
  -validity 10950 -alias neobili
```

后续升级必须沿用同一个 `.jks`，否则无法覆盖安装。

如需覆盖安装既有版本，使用与已安装应用匹配的签名。先从「我的」导出学习数据备份，再执行涉及卸载或清除应用数据的操作。
备份中的可选登录凭据绑定到当前安装。换机或重装后，先登录，再单独导入学习数据。

## AI 服务

自定义 AI 使用用户填写的 OpenAI 兼容 HTTPS 地址、模型和 API Key。分析画面时选用支持图片输入的模型。
内置 AI、语音识别、云端备份和「Agent 找课」依赖后端服务授权（`https://api.375969.xyz`），B 站登录与后端授权各自独立。
v2.0 起登录成功会自动用 `DedeUserID` 调用 `/api/auth/register` 换取 token；游客模式不调用任何 AI 接口。
