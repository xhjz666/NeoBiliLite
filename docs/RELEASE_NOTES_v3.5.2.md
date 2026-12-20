## NeoBiliLite v3.5.2

**把 B 站，变成你的学习台。** 本次更新聚焦特色功能：视频播放与弹幕移植 PiliGlass、AI 岛改为一键总结视频、ChatGPT 风格用量界面、三档积分限额与长 UID 修复。

![NeoBiliLite](https://raw.githubusercontent.com/xhjz666/NeoBiliLite/main/docs/assets/banner.png)

### 📦 下载文件

| 文件 | 平台 | 版本 | 说明 |
|---|---|---|---|
| `NeoBiliLite-3.5.2.apk` | Android 7.0+（API 24+） | versionCode 41 / 3.5.2 | `com.bililite.ai`，debug 签名，可直接安装 |
| `NeoBiliLite-3.5.2-unsigned.ipa` | iOS 16+ | build 41 / 3.5.2 | 无签名包，需用 Sideloadly / AltStore / TrollStore 等自签安装 |

> IPA 为 GitHub Actions 无签名构建，未经签名无法直接安装属正常现象。APK 使用 debug 签名（仓库不含正式 keystore），后续升级请保持签名一致，或在「我的」中先导出学习数据备份。

### 🎬 视频播放 · 完全移植 PiliGlass 取流

- 改为 WBI 签名 `https://api.bilibili.com/x/player/wbi/playurl`，携带 `fnval=4048`、`fourk=1`、`try_look=1`、`qn=129`、`gaia_source=pre-load` 等参数，DASH 主源 + 缺失清晰度补拉合并 + AVC 优先选轨。
- 修复此前一些视频（如 `BV1b1XXYqEk2`）无法播放的问题；旧接口与 durl 保留为兜底与备用线路。
- Android 与 iOS 两端同步实现。

### 💬 弹幕 · PiliGlass 同款设置与渲染

- gRPC `DmSegMobile` 按 6 分钟分段拉取（gRPC 帧 + gzip + protobuf，失败自动回退 XML）。
- 弹幕设置面板：显示区域、不透明度、字号、字重、描边、滚动时长、静态时长、行高、按类型屏蔽（滚动/顶部/底部/彩色/高级）、海量弹幕、固定转滚动、固定速度。
- 渲染层支持滚动、逆向滚动、顶部/底部固定、淡入淡出与多轨道避让。

### 🤖 AI 岛改为一键总结视频

- 移除「不知道上哪节网课？让 Agent 帮你找视频」入口与 Agent 找课页。
- 播放页点击 AI 岛直接触发一键视频总结（BiliLearn 学习笔记）；首页点击进入 BiliLearn 选课。
- 总结完成后仍可继续追问。

### 🧠 ChatGPT 风格 AI 界面与用量进度

- AI 对话页顶部新增「用量限额」面板：档位胶囊 + 5 小时额度 / 每周额度进度条（剩余不足 10% 变红）。
- 对话气泡改为 ChatGPT 风格：用户消息右侧浅色圆角气泡，助手回复无边框直接排版。
- 「我的」页积分卡同步展示档位与两条额度进度。

### 🎫 档位与积分限额（后端可调）

- 每个用户档位可在后端管理台直接下拉调整，默认 `free`。
- 周限额 / 5 小时限额：`free 50/5`、`plus 150/10`、`pro 250/25`。
- 每月基础积分：`free 50`、`plus 150`、`pro 250`；每日签到：`free 5`（原 10 的一半）、`plus 10`、`pro 30`（原 3 倍）。
- 后端 Cloudflare Worker 已同步部署上线。

### 🛠 长 UID 绑定修复

- UID 校验由 3~12 位放宽为 1~20 位数字（禁止全 0），Android / iOS 客户端与后端注册、资料更新均已修复。

### 🙏 致谢与协议

视频取流、gRPC 分段弹幕、弹幕设置与渲染逻辑移植自 [PiliGlass](https://github.com/Xstars3279/PiliGlass)（GPL-3.0-or-later），学习闭环参考 [BiliLearn-AI](https://github.com/yxyusage/BiliLearn-AI)（MIT），交互设计参考 [bdFun](https://github.com/QxTeak/bdFun)（GPL-3.0）。
本项目整体以 **GPL-3.0-or-later** 开源，详见仓库 `LICENSE` 与 `NOTICE.md`。第三方非官方客户端，与哔哩哔哩官方无关。
