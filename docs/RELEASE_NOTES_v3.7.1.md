## NeoBiliLite v3.7.1（内测 beta）

**把 B 站，变成你的学习台。**

![NeoBiliLite](https://raw.githubusercontent.com/xhjz666/NeoBiliLite/main/docs/assets/banner.png)

### 📦 下载文件

| 文件 | 平台 | 版本 | 说明 |
|---|---|---|---|
| `NeoBiliLite-3.7.1.apk` | Android 7.0+（API 24+） | versionCode 50 / 3.7.1 | 统一发布签名，可直接覆盖升级 |
| `NeoBiliLite-3.7.1-unsigned.ipa` | iOS 16+ | build 50 / 3.7.1 | 无签名包，需自行签名安装 |

> 本版本是 **beta 内测版**，在 App「我的 → 内测通道」加入后可收到推送。

### 🧊 液态玻璃底栏修复

- **修掉「文字消失」**：按压时原本会盖上一层「清玻璃透镜」，而它采样的只有页面内容、
  不含图标文字，按下瞬间图标和标签会被整块抹掉。现在移除了这层透镜，保留胶囊放大与弹簧手感。
- **观感更接近参考视频**：模糊从 3 提到 14（之前的 3 在 Compose 里几乎等于没模糊，页面黑字会以灰条形式透出来），
  饱和度 1.8，折射从 24 收到 12，边缘不再拧出波浪。
