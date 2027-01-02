# NeoBiliLite

![NeoBiliLite](docs/assets/banner.png)

**把 B 站，变成你的学习台。** 一款学习专注型的第三方 B 站客户端：AI 视频总结与 ChatGPT 风格对话、CoursePilot 学习工作台（课程导入 / 笔记整理 / FSRS 复习）、多线路播放与可调弹幕、番茄钟与自律模式、Free / Plus / Pro 额度进度，Android 与 iOS 双端。

[![Release](https://img.shields.io/github/v/release/xhjz666/NeoBiliLite?color=FB7299&label=Release)](https://github.com/xhjz666/NeoBiliLite/releases)
[![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)
[![Android](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?logo=android&logoColor=white)](#-下载与安装)
[![iOS](https://img.shields.io/badge/iOS-16%2B-000000?logo=apple&logoColor=white)](#-下载与安装)

> 第三方非官方客户端，与哔哩哔哩官方无关 · GPL-3.0-or-later 开源

---

## ✨ 功能一览

![功能总览](docs/assets/features.png)

| 模块 | 能做什么 |
|---|---|
| **AI 视频总结与对话** | 一键总结当前视频，生成结构化学习笔记；SSE 流式输出、思考过程可折叠；ChatGPT 风格对话气泡与 5 小时 / 每周额度进度条 |
| **CoursePilot 学习工作台（v3.7.3 整体内嵌）** | 导入本地视频 / B 站 / 网盘 / PDF·Word·EPUB 教材；语音转文稿与课件 OCR；章节、脑图、知识点、练习题、问答带时间戳出处；边看边记、暂停出板书、讲给 AI 听、费曼复述；FSRS-6 间隔复习、错题本、模拟考；Word / Obsidian / Anki 导出、WebDAV 加密同步。基于 MIT 协议的 CoursePilot 完整内嵌，并接入 NeoBiliLite 的云端 AI 配额与登录态 |
| **播放器与弹幕** | durl 渐进式 MP4 主源 + WBI DASH 备选的多线路取流，兼容更多视频；gRPC 分段弹幕；弹幕设置：显示区域、不透明度、字号、字重、描边、滚动 / 静态时长、行高、按类型屏蔽、海量弹幕、固定转滚动、固定速度 |
| **AI 笔记库** | 「问此刻」与对话笔记按视频归档，可搜索、导入导出 ZIP，一键回到原视频或跳转到对应时间 |
| **专注与自律** | 番茄钟、每日专注目标、娱乐模式限时自动上锁、观看历史、学习统计、每日签到 |
| **档位与积分** | Free / Plus / Pro 三档默认 Free，5 小时 / 每周积分限额与签到积分随档位变化，用量进度一目了然 |
| **双端与云端** | Android Compose 与 iOS SwiftUI；支持自托管 Cloudflare Worker 后端 |

---

## 🎯 特色功能

- **学习工作台**：底部「学习」栏一键进入内嵌 CoursePilot；导入课程视频后自动转写、整理笔记与复习排期；AI 全部走 NeoBiliLite 云端配额（也可在设置里换成自己的模型）。
- **后台生成不中断**：生成学习笔记时退出学习页或切到后台，任务仍会继续；通知栏和页面进度条显示当前阶段与百分比，完成后自动保存，下次打开自动续跑。
- **已登录即用**：B 站登录态与云端 token 自动同步给内嵌 CoursePilot，无需重复扫码或填 API Key。
- **AI 笔记回到原视频**：AI 笔记库中每个视频都支持「回到原视频」，对话内的时间戳也可直接跳转对应进度。
- **截图由你决定**：AI 对话中只有明确勾选「发送本次截图给 AI」时才会附带画面；未勾选时对话里不会显示或引用截图。
- **ChatGPT 风格用量面板**：AI 对话页与「我的」积分卡展示档位胶囊与「5 小时额度 / 每周额度」进度条，用量偏高时变色提醒。
- **播放与弹幕更稳**：渐进式 MP4 主源 + 多 CDN 备用 + DASH 备选；弹幕支持分段加载与样式调节。

---

## 📥 下载与安装

前往 **[Releases](https://github.com/xhjz666/NeoBiliLite/releases/latest)** 下载：

| 文件 | 平台 | 说明 |
|---|---|---|
| `NeoBiliLite-3.6.2.apk` | Android 7.0+（API 24+） | 统一发布签名，可直接覆盖升级 |
| `NeoBiliLite-3.6.2-unsigned.ipa` | iOS 16+ | 未签名包，需用 Sideloadly / AltStore / TrollStore 或自签证书重签 |

> 首次安装若提示「未知来源」，请在系统设置中允许对应安装器。IPA 未经签名无法直接安装属正常现象。

**自托管后端**：想搭建自己的积分 / 额度 / 更新分发服务，见 [backend/README.md](backend/README.md)。

---

## 🗒 更新日志

最新版本的变化见 [docs/RELEASE_NOTES_v3.6.2.md](docs/RELEASE_NOTES_v3.6.2.md)，历史版本见 [Releases](https://github.com/xhjz666/NeoBiliLite/releases)。

---

## 🙏 致谢

- [PiliGlass](https://github.com/Xstars3279/PiliGlass)（GPL-3.0-or-later）——液态玻璃底栏材质与交互、视频取流与弹幕体验
- [bdFun](https://github.com/QxTeak/bdFun)（GPL-3.0）——底栏交互与设计语言参考
- [CoursePilot](https://github.com/wansui976/CoursePilot)（MIT）——「学习」模块整体内嵌（课程视频 → 笔记 → 复习），见 `coursepilot/`
- [BiliLearn-AI](https://github.com/yxyusage/BiliLearn-AI)（MIT）——旧版学习闭环的设计参考（v3.7.3 起由 CoursePilot 替代）

完整第三方声明见 [NOTICE.md](NOTICE.md)。

## 📄 开源协议

本项目以 **GPL-3.0-or-later** 发布，完整条款见 [LICENSE](LICENSE)。
你可以自由使用、修改与再分发，但再分发时须保留同样的开源协议、版权与第三方声明。
