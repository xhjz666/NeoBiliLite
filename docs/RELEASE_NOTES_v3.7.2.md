## NeoBiliLite v3.7.2（内测 beta）

**把 B 站，变成你的学习台。**

![NeoBiliLite](https://raw.githubusercontent.com/xhjz666/NeoBiliLite/main/docs/assets/banner.png)

### 📦 下载文件

| 文件 | 平台 | 版本 | 说明 |
|---|---|---|---|
| `NeoBiliLite-3.7.2.apk` | Android 7.0+（API 24+） | versionCode 51 / 3.7.2 | 统一发布签名，可直接覆盖升级 |
| `NeoBiliLite-3.7.2-unsigned.ipa` | iOS 16+ | build 51 / 3.7.2 | 无签名包，需自行签名安装 |

> 本版本是 **beta 内测版**，在 App「我的 → 内测通道」加入后可收到推送。

### 🧊 液态玻璃底栏：改为照搬 PiliGlass 的渲染管线

- 不再用第三方 `liquid` 库的着色器。改成 PiliGlass 原版管线：
  宿主内容录进 `GraphicsLayer`（背景快照）→ 玻璃面板在自己的 `RenderEffect` 图层里
  画这张快照 → 依次 **RenderEffect 模糊 → AGSL 透镜（PiliGlass 的 `liquid_glass_lens.frag`
  逐行移植版）** → tint → 内容 → rim 高光。
- 材质参数恢复 PiliGlass「极致」档原值：透明 0.30 / 模糊 3 / 饱和度 1.95 / 折射 24+24 / rim 0.75。
- 上一版按压时盖在图标上的透镜层已移除（它采不到 tab 自己，导致文字消失）。
