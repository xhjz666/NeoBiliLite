# NeoBiliLite

![NeoBiliLite](docs/assets/banner.png)

**把 B 站，变成你的学习台。** 一款学习专注型的第三方 B 站客户端：AI 流式总结、BiliLearn 视频转笔记、番茄钟与自律模式、自托管云端后端，以及 1:1 移植 PiliGlass 的液态玻璃底栏。

[![Release](https://img.shields.io/github/v/release/xhjz666/NeoBiliLite?color=FB7299&label=Release)](https://github.com/xhjz666/NeoBiliLite/releases)
[![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)
[![Android](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?logo=android&logoColor=white)](#-下载与安装)
[![iOS](https://img.shields.io/badge/iOS-16%2B-000000?logo=apple&logoColor=white)](#-下载与安装)
[![Backend](https://img.shields.io/badge/Backend-Cloudflare%20Worker%20%2B%20KV-F38020?logo=cloudflare&logoColor=white)](backend/README.md)

> 第三方非官方客户端，与哔哩哔哩官方无关 · 开源协议 GPL-3.0-or-later · 后端已部署并开源

---

## ✨ 一屏看懂

![功能总览](docs/assets/features.png)

| 模块 | 能做什么 |
|---|---|
| **AI 学习助手** | SSE 流式输出，思考过程逐字可见、正文开始即自动折叠；多轮对话、字幕/画面总结、积分透明；悬浮 AI 岛可拖动缩放 |
| **BiliLearn 学习闭环** | 视频一键转结构化 Markdown 笔记、KaTeX 公式、表格、时间戳定位、5 题自测（单选/判断/填空）与笔记库、Agent 找课 |
| **PiliGlass 液态玻璃底栏** | 按压缩放、清玻璃透镜胶囊、拖动水波拉伸、越界橡胶回弹、弹簧落位，完全对齐 PiliGlass |
| **沉浸式播放器** | DASH 优先 + durl 兜底多线路播放、清晰度/分P/倍速/续播/截图、弹幕分轨避让、字幕、后台音频 |
| **专注与自律** | 番茄钟、每日专注目标、娱乐模式限时到点自动上锁、观看历史、学习统计、每日签到 |
| **双端 + 自托管后端** | Android Compose 与 iOS SwiftUI 同源体验；Cloudflare Worker + KV 单文件后端，积分/档位/额度/更新分发一站式管理 |

---

## 🧊 液态玻璃底栏 · 1:1 对齐 PiliGlass

![液态玻璃底栏](docs/assets/dock.png)

底栏按 PiliGlass 的 `liquid_glass_navigation_bar.dart` + `lens_motion.dart` 逐参数移植，
Android 用 Compose + AGSL `RuntimeShader`，iOS 用 SwiftUI + `interpolatingSpring` 复刻同一套物理：

- **按压缩放**：`barScale = 1 + 16 / barW * press`，整条玻璃随按压微微鼓起；选中胶囊从 56 鼓起到 78 并溢出上下沿。
- **清玻璃透镜**：按压时胶囊内叠加透镜层（折射 10/14、色散 0.5、rim 1、innerShadow 1）与手指径向光晕 `(dark 0.08 / light 0.15) × press`。
- **选中强调**：胶囊内图标/文字切换品牌强调色 `#FB7299` 并随按压放大 1 → 1.2，胶囊外保持 `t2` 次级色。
- **跟手拖动**：`drag` 弹簧 1024 / 0.9 让胶囊跟手，速度越快水波拉伸越明显（`jelly` 100 / 0.4，横向拉伸 / 纵向压扁 1.4×）。
- **越界橡胶**：拖出底栏两端时 `rubberBand` 位移（极限 7/32 栏高），整条栏 `stretch = 1 + |pull| / barW × 0.5` 被拉长；松手 `pull` 弹簧 2400 / 1 瞬间回弹。
- **落位与切换**：松手按 `flingIndex` 预测落点，`travel` 弹簧 886 / 0.85 带回弹贴近；快速点击与长按拖动由 `DraggableDockHost` 协同（支持长按抬起拖动、双击回中）。
- **材质**：shell alpha 0.30、blur 3、saturation 1.5、折射 24/24、rim 0.75，Android 12L 以下自动回落到半透明磨砂胶囊。

对应实现：
`android/app/src/main/java/com/bililite/ui/PiliGlassDock.kt`（`PiliGlassNavigationBar` / `DockPhysics` / `SpringFollower`）、
`android/app/src/main/java/com/bililite/core/glass/LiquidGlass.kt`（透镜与内阴影）、
`ios/NeoBiliLite/Components.swift`（`GlassDock`）。
底栏之外，其它玻璃面板也统一使用同一套 `LiquidGlassPanel` / `GlassStyle` 材质。

---

## 📱 界面

| 首页 · 学习封面流 | 播放页 · 弹幕与字幕 | AI 助手 |
|---|---|---|
| 继续学习、学习封面流、每日签到 | DASH 多线路、倍速、弹幕分轨、字幕 | SSE 流式输出、思考可折叠、字幕/画面总结 |

- 设计语言：`core/TeakDesign.kt` + `core/NeoDesign.kt` + `ui_tokens` 同源的深/浅色主题、品牌粉强调色、圆角卡片与玻璃叠层。
- 支持平板：底栏自动收成居中悬浮岛；主题插件系统可替换背景与配色。

---

## 🏗 项目结构

```
NeoBiliLite/
├── android/                 # Android 客户端（Kotlin · Jetpack Compose · Media3）
│   ├── app/src/main/java/com/bililite/
│   │   ├── ainotes/         # AI 助手、字幕/画面总结、笔记库
│   │   ├── learn/           # BiliLearn：转笔记、自测、脑图、Agent 找课
│   │   ├── pomodoro/        # 番茄钟悬浮服务
│   │   ├── plugin/          # 主题插件与扩展
│   │   ├── core/            # 播放/接口/后端/液态玻璃材质与主题
│   │   └── ui/              # 主界面、播放器、PiliGlassDock 等
│   └── BUILD.md             # 构建与签名说明
├── ios/                     # iOS 客户端（SwiftUI · XcodeGen · iOS 16+）
│   └── NeoBiliLite/
│       ├── Components.swift # GlassDock 液态玻璃底栏
│       ├── PlayerView.swift # 播放器与弹幕
│       ├── AIAssistantView.swift / LearnView.swift / PomodoroView.swift
│       └── BackendApi.swift / BiliApi.swift
├── backend/                 # Cloudflare Worker 后端源码与部署说明
│   ├── bililite-backend-worker.js
│   ├── wrangler.toml.example
│   ├── CHANGELOG-v3.5.1.md
│   └── README.md
├── docs/assets/             # 宣传图（HTML Canvas 绘制）
├── docs/promo/              # 宣传图生成脚本
└── .github/workflows/       # iOS 未签名 IPA 自动构建
```

---

## 📥 下载与安装

前往 **[Releases](https://github.com/xhjz666/NeoBiliLite/releases/latest)** 下载：

| 文件 | 说明 | 安装方式 |
|---|---|---|
| `NeoBiliLite-3.5.1.apk` | Android 安装包（`com.bililite.ai`，versionCode 40，minSdk 24） | 直接安装；本包使用 debug 签名（仓库未内置正式密钥），升级时请保持同一签名或先导出学习数据备份 |
| `NeoBiliLite-3.5.1-unsigned.ipa` | iOS 未签名安装包（3.5.1 / build 40，iOS 16+） | GitHub Actions 无签名构建，需自行签名：Sideloadly / AltStore / TrollStore / 自签证书重签 |

> 首次安装若提示「未知来源」，请在系统设置中允许对应安装器。IPA 无签名属正常现象，不是文件损坏。

### 内置后端

- 官方实例 `https://api.375969.xyz` 已部署最新版 `bililite-backend`（Cloudflare Worker + KV）。
- 健康检查：`GET /` 返回 `{"ok":true,"name":"bililite-backend","v":2,...}`。
- 想自己部署：完整源码与步骤见 **[backend/README.md](backend/README.md)**（KV 绑定、两个 Cron、`secret:admin/salt/enc` 初始化、管理台用法）。

---

## 🔨 从源码构建

### Android

```bash
cd android
export ANDROID_HOME=/path/to/android-sdk   # 或在 local.properties 写 sdk.dir
./gradlew assembleRelease                  # 产物 app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest                # 单元测试
```

- 需要 JDK 17+、Android SDK Platform 36、Build Tools 36.0.0，自带 Gradle 8.13 Wrapper。
- 正式签名通过 Gradle 属性注入（`NEOBILI_STORE_FILE` / `NEOBILI_STORE_PASSWORD` / `NEOBILI_KEY_ALIAS` / `NEOBILI_KEY_PASSWORD`）；未配置时自动回退 debug 签名。详见 [android/BUILD.md](android/BUILD.md)。

### iOS（未签名 IPA）

```bash
cd ios
xcodegen generate
xcodebuild -project NeoBiliLite.xcodeproj -scheme NeoBiliLite -configuration Release \
  -sdk iphoneos -destination 'generic/platform=iOS' \
  CODE_SIGN_IDENTITY="" CODE_SIGNING_REQUIRED=NO CODE_SIGNING_ALLOWED=NO archive
```

或直接 push 到 `main`，由 [`.github/workflows/ios-ipa.yml`](.github/workflows/ios-ipa.yml) 在 macOS Runner 上自动生成 artifact。

### 宣传图

三张图均由 `docs/promo/` 下的 Canvas 2D 脚本绘制，无需设计软件：

```bash
cd docs/promo
chromium --headless=new --window-size=1920,1080 --screenshot=../assets/banner.png banner.html
```

---

## 🗒 v3.5.1 更新要点

- **液态玻璃底栏重写**：Android / iOS 按 PiliGlass 源码移植完整弹簧物理（按压放大、胶囊 56→78、透镜、拖动水波、橡胶拉伸、fling 落位）。
- **后端修复**：>20MB 更新包删除后残留分块清理、失败上传自动清理、缺块发布/下载校验、`rel:latest` 自动回退、档位与额度限额、余额可为负、KV 分页、思考 token 计费对齐。
- **客户端对齐**：错误提示中文化、PIN 登录换设备续连、流式末尾内容不再丢失、移除 `max_tokens` 预算避免推理模型被截断、更新弹窗接入下载地址。
- **双端同源**：iOS 端重写 `GlassDock` 并对齐 Android 版交互与主题。

完整后端修复记录见 [backend/CHANGELOG-v3.5.1.md](backend/CHANGELOG-v3.5.1.md)。

---

## 🙏 致谢

- [PiliGlass](https://github.com/Xstars3279/PiliGlass)（GPL-3.0-or-later）——液态玻璃底栏、弹簧物理与材质参数
- [bdFun](https://github.com/QxTeak/bdFun)（GPL-3.0）——Dock 拖动/回中交互与设计语言
- [BiliLearn-AI](https://github.com/yxyusage/BiliLearn-AI)（MIT）——学习闭环与笔记体验参考
- [prism_ui](https://github.com/chen08209/prism_ui)（GPL-3.0）、[SukiSU-Ultra](https://github.com/SukiSU-Ultra/SukiSU-Ultra)（GPL-3.0）、[AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（Apache-2.0）、[miuix](https://github.com/compose-miuix-ui/miuix)（Apache-2.0）——PiliGlass 所源自的上游实现
- 以及 PiliPlus / PiliPalaX / pilipala 等 GPL 开源客户端生态

完整第三方声明见 [NOTICE.md](NOTICE.md)。

## 📄 开源协议

本项目以 **GPL-3.0-or-later** 发布，完整条款见 [LICENSE](LICENSE)。
你可以自由使用、修改与再分发，但再分发时须保留同样的开源协议、版权与第三方声明。
