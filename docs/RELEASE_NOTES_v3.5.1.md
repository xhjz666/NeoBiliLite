## NeoBiliLite v3.5.1

**把 B 站，变成你的学习台。** Android + iOS 双端同源更新，液态玻璃底栏 1:1 对齐 PiliGlass，后端同步修复并已上线。

![NeoBiliLite](https://raw.githubusercontent.com/xhjz666/NeoBiliLite/main/docs/assets/banner.png)

### 📦 下载文件

| 文件 | 平台 | 版本 | 说明 |
|---|---|---|---|
| `NeoBiliLite-3.5.1.apk` | Android 7.0+（API 24+） | versionCode 40 / 3.5.1 | `com.bililite.ai`，debug 签名，可直接安装 |
| `NeoBiliLite-3.5.1-unsigned.ipa` | iOS 16+ | build 40 / 3.5.1 | 无签名包，需用 Sideloadly / AltStore / TrollStore 等自签安装 |

> IPA 为 GitHub Actions 无签名构建，未经签名无法直接安装属正常现象。APK 使用 debug 签名（仓库不含正式 keystore），后续升级请保持签名一致，或在「我的」中先导出学习数据备份。

### 🧊 液态玻璃底栏：完全对齐 PiliGlass

- 按压缩放：整条栏 `1 + 16/w` 微微鼓起，选中胶囊 56 → 78 并溢出上下沿
- 清玻璃透镜：折射 10/14、色散 0.5、rim 1、内阴影 + 手指径向光晕
- 图标动效：胶囊内切品牌强调色 `#FB7299` 并 1 → 1.2 放大
- 跟手拖动：`drag 1024 / 0.9`，速度驱动水波拉伸（`jelly 100 / 0.4`，横向拉伸 / 纵向压扁 1.4×）
- 越界橡胶：`rubberBand`（极限 7/32 栏高）+ 整栏拉伸 `1 + |pull|/w × 0.5`，松手 `pull 2400 / 1` 回弹
- 落位切换：`flingIndex` 预测落点，`travel 886 / 0.85` 带回弹贴近
- 修复玻璃内阴影实现：由实心黑块改为模糊描边内阴影

同时保留长按拖动底栏、双击回中、平板居中悬浮岛等原有交互。

### 🔧 Cloudflare Worker 后端（已部署）

- 修复超过 20MB 更新包删除后 KV 分块残留：按 `apk:<vc>:` 前缀清理全部分块
- 上传中断/发布失败自动清理本次分块；重发同版本清理越界旧块
- 发布前校验分块完整性；下载缺块返回错误而非坏包；`content-length` 正确
- 删除/补发版本后自动重算 `rel:latest`
- 每日 Cron 清理孤儿分块（新块保留宽限）
- 补齐 v3.5.1 用户档位体系（free / plus / pro）与 5 小时 / 周滚动限额
- 删除 402 余额预检，允许负余额记入 `overdraft`
- 修复 `/api/user/profile` 500、`kvList` 只取第一页、AI 参数越权、思考 token 漏计费等问题
- Worker 源码与部署文档已开源：`backend/bililite-backend-worker.js`、`backend/README.md`

### 📱 客户端

- Android / iOS 底栏统一为 PiliGlass 同款实现（`PiliGlassDock.kt` / `GlassDock`）
- 修复流式输出末尾丢字、PIN 登录换设备 token 失效、错误提示显示原始 JSON
- 更新弹窗接入后端下载地址，可直接跳转下载新 APK
- 移除 `max_tokens` 预算，推理模型思考过程不再被提前截断

### 🙏 致谢与协议

底栏移植自 [PiliGlass](https://github.com/Xstars3279/PiliGlass)（GPL-3.0-or-later），交互参考 [bdFun](https://github.com/QxTeak/bdFun)（GPL-3.0），学习闭环参考 [BiliLearn-AI](https://github.com/yxyusage/BiliLearn-AI)（MIT）。
本项目整体以 **GPL-3.0-or-later** 开源，详见仓库 `LICENSE` 与 `NOTICE.md`。第三方非官方客户端，与哔哩哔哩官方无关。
