# NeoBiliLite

![NeoBiliLite](docs/assets/banner.png)

**把 B 站，变成你的学习台。** 一款学习专注型的第三方 B 站客户端：AI 视频总结与 ChatGPT 风格对话、BiliLearn 视频转笔记、番茄钟与自律模式、多线路 DASH 播放与可调弹幕、Free / Plus / Pro 额度进度，以及可自托管的云端后端。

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
| **AI 视频总结与对话** | AI 岛一键总结当前视频（不再找课），SSE 流式输出、思考过程可折叠、ChatGPT 风格对话气泡、5 小时/每周额度进度条（同款用量面板） |
| **BiliLearn 学习闭环** | 视频一键转结构化 Markdown 笔记、KaTeX 公式、表格、时间戳定位、5 题自测（单选/判断/填空）与笔记库 |
| **播放器与弹幕** | 移植 PiliGlass 取流策略：WBI 签名 + `fnval=4048` DASH 主源 + 缺失清晰度补拉，兼容更多视频；gRPC 分段弹幕 + XML 兜底，弹幕设置（区域/透明/字号/字重/描边/时长/行高/屏蔽类型/海量模式/逆向滚动） |
| **专注与自律** | 番茄钟、每日专注目标、娱乐模式限时到点自动上锁、观看历史、学习统计、每日签到 |
| **档位与额度（后端可调）** | Free / Plus / Pro 三档默认 Free，管理台可直接改档；周/5 小时限额 free 50/5 · plus 150/10 · pro 250/25，签到 5/10/30，每月基础 50/150/250 |
| **双端 + 自托管后端** | Android Compose 与 iOS SwiftUI 同源体验；Cloudflare Worker + KV 单文件后端，积分/档位/额度/更新分发一站式管理 |

---

## 🎯 特色功能

- **视频总结优先**：AI 岛现在只做「一键总结当前视频」——在播放页点击即触发 BiliLearn 学习笔记；首页点击进入 BiliLearn 选课，不再有找不到结果的找课 Agent。
- **ChatGPT 风格 AI 界面**：对话页顶部直接展示档位胶囊与「5 小时额度 / 每周额度」进度条（剩余不足 10% 时变红），用户消息右侧气泡、助手纯文本排版；「我的」页积分卡同样展示用量进度。
- **播放与弹幕更稳**：Android / iOS 均改为 WBI `/x/player/wbi/playurl` + `fnval=4048` + `try_look=1` 的 DASH 主源策略，并对缺失清晰度补拉合并；弹幕走 gRPC `DmSegMobile` 分段拉取（失败自动回退 XML），支持 PiliGlass 同款弹幕设置面板与多模式渲染。
- **后端管理**：Cloudflare Worker 管理台每个用户带档位下拉框（free / plus / pro），默认 free；长 UID（最多 20 位数字）绑定/注册校验已放宽并修复。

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
│   │   ├── learn/           # BiliLearn：转笔记、自测、脑图、视频总结
│   │   ├── pomodoro/        # 番茄钟悬浮服务
│   │   ├── plugin/          # 主题插件与扩展
│   │   ├── core/            # 播放/WBI+gRPC 弹幕/接口/后端/档位与主题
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
| `NeoBiliLite-3.5.2.apk` | Android 安装包（`com.bililite.ai`，versionCode 41，minSdk 24） | 直接安装；本包使用 debug 签名（仓库未内置正式密钥），升级时请保持同一签名或先导出学习数据备份 |
| `NeoBiliLite-3.5.2-unsigned.ipa` | iOS 未签名安装包（3.5.2 / build 41，iOS 16+） | GitHub Actions 无签名构建，需自行签名：Sideloadly / AltStore / TrollStore / 自签证书重签 |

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

宣传图均由 `docs/promo/` 下的 Canvas 2D 脚本绘制，无需设计软件：

```bash
cd docs/promo
chromium --headless=new --window-size=1920,1080 --screenshot=../assets/banner.png banner.html
```

---

## 🗒 v3.5.2 更新要点

- **视频播放移植 PiliGlass**：WBI 签名 `/x/player/wbi/playurl` + `fnval=4048` + `fourk` + `try_look` + `qn=129`，DASH 主源 + 缺失清晰度补拉合并 + AVC 优先选轨，修复 `BV1b1XXYqEk2` 等此前无法播放的视频；旧接口 + durl 作为兜底与备用线路。
- **弹幕移植 PiliGlass**：gRPC `DmSegMobile` 6 分钟分段拉取（gzip 帧 + protobuf，失败回退 XML）；弹幕设置面板（显示区域/不透明度/字号/字重/描边/滚动时长/静态时长/行高/屏蔽类型/海量模式/固定转滚动/固定速度）；渲染层支持滚动/逆向/顶部/底部与淡入淡出。
- **AI 岛改为一键总结视频**：移除「让 Agent 帮你找视频」入口与找课页；播放页点击 AI 岛直接触发学习总结，首页点击进入 BiliLearn。
- **ChatGPT 风格 AI 界面**：AI 对话页与「我的」积分卡增加 5 小时 / 每周额度进度面板与档位胶囊；对话改为用户右侧气泡 + 助手纯文本风格。
- **档位与积分限额**：默认 free，后端管理台每个用户可直接下拉改档；周/5 小时限额 free 50/5、plus 150/10、pro 250/25；每月基础 50/150/250；签到 free 5（原 10 的一半）、plus 10、pro 30（原 3 倍）。后端已部署。
- **长 UID 修复**：UID 校验由 3~12 位放宽至 1~20 位（禁止全 0），Android / iOS / 后端注册与资料更新均已修复。
- **宣传图重做**：去掉液态玻璃底栏宣传图，聚焦视频总结、BiliLearn、播放/弹幕、自律与档位额度等特色功能。

---

## 🙏 致谢

- [PiliGlass](https://github.com/Xstars3279/PiliGlass)（GPL-3.0-or-later）——液态玻璃底栏材质与交互、视频取流（WBI+DASH 补拉）与 gRPC 分段弹幕/弹幕设置
- [bdFun](https://github.com/QxTeak/bdFun)（GPL-3.0）——Dock 拖动/回中交互与设计语言
- [BiliLearn-AI](https://github.com/yxyusage/BiliLearn-AI)（MIT）——学习闭环与笔记体验参考
- [prism_ui](https://github.com/chen08209/prism_ui)（GPL-3.0）、[SukiSU-Ultra](https://github.com/SukiSU-Ultra/SukiSU-Ultra)（GPL-3.0）、[AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（Apache-2.0）、[miuix](https://github.com/compose-miuix-ui/miuix)（Apache-2.0）——PiliGlass 所源自的上游实现
- 以及 PiliPlus / PiliPalaX / pilipala 等 GPL 开源客户端生态

完整第三方声明见 [NOTICE.md](NOTICE.md)。

## 📄 开源协议

本项目以 **GPL-3.0-or-later** 发布，完整条款见 [LICENSE](LICENSE)。
你可以自由使用、修改与再分发，但再分发时须保留同样的开源协议、版权与第三方声明。
