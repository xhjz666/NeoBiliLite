# 第三方声明 / Third-Party Notices

NeoBiliLite 在设计与实现过程中参考、借鉴并移植了以下开源项目的思路或代码。
其中 PiliGlass 的液态玻璃底栏（弹簧物理、按压放大、透镜胶囊、拖动水波与橡胶拉伸）与
视频取流、gRPC 分段弹幕、弹幕设置/渲染逻辑被移植到本项目的 Android（Kotlin / Jetpack Compose）与 iOS（SwiftUI）实现中，
因此本项目整体以 **GPL-3.0-or-later** 协议开源（见 `LICENSE`）。

| 项目 | 作者/仓库 | 协议 | 在本项目中的使用 |
|---|---|---|---|
| PiliGlass | Xstars3279 · https://github.com/Xstars3279/PiliGlass | GPL-3.0-or-later | 液态玻璃底栏的交互、弹簧参数、材质与几何移植到 `android/.../ui/PiliGlassDock.kt` 与 `ios/NeoBiliLite/Components.swift`（`GlassDock`）、`core/glass/LiquidGlass.kt`；播放取流（WBI playurl + DASH 补拉）与 gRPC 分段弹幕、弹幕设置/渲染移植到 `BiliApi.kt` / `BiliApi.swift`、`DanmakuGrpc.kt`、`DanmakuSettings.kt`、`DanmakuOverlay.kt` |
| PiliPlus / PiliPalaX / pilipala | bggRGjQaUbCoE · https://github.com/bggRGjQaUbCoE/PiliPlus | GPL-3.0 | PiliGlass 的上游项目（PiliPlus → PiliPalaX → pilipala），本次未直接复制其代码，按 GPL-3.0 组合要求保留致谢 |
| prism_ui | chen08209 · https://github.com/chen08209/prism_ui | GPL-3.0 | PiliGlass 底栏指示块弹簧、拉伸、回弹与橡胶带曲线的来源，本项目经由 PiliGlass 移植 |
| SukiSU-Ultra | https://github.com/SukiSU-Ultra/SukiSU-Ultra | GPL-3.0 | PiliGlass 液态玻璃底栏的 Flutter/GLSL 前身，本项目经由 PiliGlass 移植 |
| AndroidLiquidGlass | Kyant0 · https://github.com/Kyant0/AndroidLiquidGlass | Apache-2.0 | 透镜折射算法原作（并入 SukiSU-Ultra / PiliGlass 链路） |
| miuix | compose-miuix-ui · https://github.com/compose-miuix-ui/miuix | Apache-2.0 | 悬浮底栏形态参考（并入 SukiSU-Ultra / PiliGlass 链路） |
| bdFun | QxTeak · https://github.com/QxTeak/bdFun | GPL-3.0 | 底部 Dock 的拖动/回中交互与设计语言借鉴 |
| BiliLearn-AI | yxyusage · https://github.com/yxyusage/BiliLearn-AI | MIT | BiliLearn 学习闭环（视频转笔记、自测、笔记库）的设计参考 |
| CoursePilot | wansui976 · https://github.com/wansui976/CoursePilot | MIT | v3.7.3 起「学习」模块由 CoursePilot 整体内嵌替代原 BiliLearn（Tauri/Rust+React 原版功能，含 FSRS-6 复习、错题本、费曼复述、脑图、导出等）；源码随仓库附带于 `coursepilot/`，完整 MIT 许可文本见 `coursepilot/LICENSE` |
| liquid-glass-web | Web 玻璃折射演示 | MIT | 玻璃折射/高光边缘的材质表现参考 |
| Emil Skills | 动效设计参考 | MIT | 弹簧、过渡等动效手感参考 |

## 协议兼容说明

- PiliGlass 采用 GPL-3.0-or-later，且其上游 PiliPlus、SukiSU-Ultra、prism_ui 均为 GPL-3.0。
  本项目包含其衍生代码，整体按 GPL-3.0-or-later 发布；`AndroidLiquidGlass` 与 `miuix`
  为 Apache-2.0，与 GPL-3.0 兼容。
- bdFun 为 GPL-3.0，本项目未复制其源代码，仅借鉴交互与界面设计，并在协议上保持兼容。
- BiliLearn-AI 为 MIT，仅在功能与交互设计上参考，未直接复制其代码。
- CoursePilot 为 MIT，其源码被完整内嵌到本项目中（`coursepilot/` 目录），本节及 `coursepilot/LICENSE`、应用内法律声明均保留其版权与许可声明。
- 若您再分发本项目，请保留本文件、`LICENSE` 以及上述项目的版权与协议声明。
- PiliGlass 的完整第三方声明见其仓库 `NOTICE`；本项目移植部分的修改说明见仓库提交历史。

## 其它

- 本项目为第三方非官方客户端，与哔哩哔哩（Bilibili）官方无关，未使用其商标与专有代码。
- 所有视频内容、弹幕与字幕版权归原作者与平台所有，客户端仅做播放与学习笔记用途。
