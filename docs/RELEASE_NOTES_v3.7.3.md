# NeoBiliLite v3.7.3（beta · 仅 Android）

## 本次核心：学习模块整体换新 —— 内嵌 CoursePilot

原「BiliLearn」模块（笔记生成/自测/脑图那套自研实现）已**整体移除**，
替换为 [CoursePilot](https://github.com/wansui976/CoursePilot)（MIT 协议）的**完整原版功能**，
以独立 Activity 内嵌进本 APK，不再是缩水重写版：

- **导入课程**：本地视频 / B 站在线（含 1080P 登录）/ 网盘 / PDF·Word·EPUB 教材
- **识别转写**：语音转文稿（SenseVoice / Qwen3-ASR，本机离线）、课件逐页 OCR（MLKit 中文）
- **整理笔记**：章节、脑图、知识点、练习题；问答带出处（时间戳定位回原视频）
- **边看边学**：边看边记、暂停出板书、讲给 AI 听、费曼复述、考纲对照
- **间隔复习**：FSRS-6 排期（上游 fsrs 7.0.0 算法）、错题本、模拟考
- **导出同步**：Word/docx、Obsidian、Anki 牌组；WebDAV 端到端加密同步
- **更多**：代码运行器、MCP、局域网分享、备份/恢复、B 站扫码登录、桌面小组件与长按快捷方式

## 与 NeoBiliLite 生态的打通（更方便）

- **一个应用**：桌面图标仍是 NeoBiliLite；底部「学习」栏一键进入 CoursePilot，返回即回原页面，数据同在应用沙箱。
- **AI 直连云端配额**：NeoBiliLite 的登录 token 自动同步给 CoursePilot，注册为「NeoBiliLite 云端」内置模型，
  全部 AI 功能默认走我们的后端计费（积分/档位/5 小时与周限额与 App 内一致），**无需自己填 API Key**。
  后端新增 OpenAI 兼容网关 `/v1/chat/completions`、`/v1/models`，管理台「功能默认」的 learn 场景即学习模块默认模型。
- **B 站登录态共享**：已在 NeoBiliLite 登录的 B 站账号自动同步为 CoursePilot 的 cookies.txt，免重复扫码。
- 当然，CoursePilot 自身的模型设置页仍在：想用自己的 DeepSeek/Kimi/GLM… 随时可以换。

## 其它变化

- 移除 BiliLearn 相关 14 个文件（约 4,300 行）与全部引用（播放器菜单「视频总结 · BiliLearn 笔记」、
  学习笔记库、AI 设置里的 learn 场景模型选择、LearnGenService 等）；播放器「深度笔记（分段学习）」保留。
- 版本号：versionCode 52 / versionName 3.7.3（Android）。
- 构建方式变更：NeoBiliLite 主界面改为库模块 `:bililite`，由 CoursePilot 的 Tauri Android 宿主工程统一打包；
  新增 CI 工作流 `android-apk.yml`（Rust 交叉编译 + Gradle 全在 GitHub Actions 完成）。
- 许可：CoursePilot 为 MIT，其版权与许可声明保留于 `coursepilot/LICENSE`、`NOTICE.md` 与应用内法律声明。

## 说明与注意

- **iOS 暂未替换**：CoursePilot 的 iOS 版同样是 Tauri 工程，SwiftUI 内嵌需要单独的工程方案，
  本版 iOS 维持 3.7.2 不变（iOS workflow 未触发）。
- APK 体积显著增大（内含 Rust 核心 + 离线 ASR/OCR 运行库，约 180MB），换来了全功能离线识别与复习算法。
- 首次进入「学习」页如遇初始化较慢，属首次建库的正常现象。
