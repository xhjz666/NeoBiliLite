# NeoBiliLite v3.5.1 后端修复 + 源码对齐说明

## 一、交付文件

- `bililite-backend-worker.js`：改好的 Cloudflare Worker 单文件（替换 / 直接粘贴到 Worker 部署即可）。
- `客户端修改文件/android/app/src/main/java/...`：4 个改动后的 Kotlin 文件，可直接覆盖到源码对应路径。
- 已用 Node 模拟 KV 跑完全流程测试；客户端已通过 `compileReleaseKotlin` 编译检查。

---

## 二、核心问题：>20MB 更新包删除后残留分块

### 根因
APK 按分块存 KV（`apk:<vc>:<index>`），单块 20MB。超过 20MB 的更新包会有 `apk:<vc>:0..n-1` 多块。

旧后端 `DELETE /api/admin/releases` 只做：

```js
await KV.delete("rel:" + vc);
await KV.delete("apk:" + vc + ":0");   // ← 只删了第 0 块
```

超过 1 块的部分（`apk:<vc>:1..n-1`）永远留在 KV；另外以下路径也会产生残留/坏包：

| 场景 | 旧行为 | 修复 |
|---|---|---|
| 删除 >20MB 版本 | 只删第 0 块 | 按 `apk:<vc>:` 前缀删光所有分块；已分发到 S3 的 pointer 同时删 S3 对象 |
| 同版本重发、新包分块更少 | 旧的多余分块残留 | 发布时清理 `index >= chunks` 的分块 |
| 上传中途失败/中断 | 已上传分块成为孤儿 | 管理台上传 `try/catch`，失败自动调 `DELETE /api/admin/apk?vc=&all=1` 清理本次分块 |
| 上传半截却点发布 | 写入缺块的「空壳版本」 | 发布前校验 `0..chunks-1` 全在，缺失直接 400 拒绝 |
| 删除最新版 / 补发旧版 | `rel:latest` 不变，仍指向已删版本 | 每次发布/删除都按现存 `rel:*` 重算最大版本号为 `latest` |
| 每块上传 | 无参数校验、无元数据 | 校验 vc/index/base64/单块大小，写入 `metadata.ts` |
| 历史孤儿块 | 永远没人清 | `scheduled()` 每天清理：无 `rel` 或 `index >= chunks` 的块删除（新上传块留 1 小时宽限） |
| 下载多块包 | 缺块静默跳过，返回 200 坏 APK | 先校验第 0 块；后续缺块 `w.abort()` 让下载失败，不再给坏包；补上 `content-length` |
| 未上传 APK 的版本 | 下载返回 200 空文件 / update 给 404 链接 | `chunks=0` 时下载 404、`apkUrl` 返回 `null` |

管理台页面也同步改了：
- 每块从 20MB 降为 **10MB**（20MB 经 base64 后近 28MB，Worker 内存/KV 上限贴边，正是大包最易失败的地方）；
- 重发同版本先删除旧版本再上传；
- 上传/发布失败会提示并清理已上传分块，不再留半截分块。

---

## 三、后端其它修复（与源码对齐）

1. **删除 402 余额预检 + 允许负余额**（上一轮“积分可以扣成负数”的服务端遗留）：
   - 去掉 `/api/ai/chat` 的「余额 < 预估成本 → 402」；
   - `deduct()` 超出可用 grant 的部分记入 `st.overdraft`，`balanceMilli()` 扣减 overdraft，余额可为负（如 -25）；
   - 管理台手工扣分、后续发放积分自然抵债。
2. **补齐 v3.5.1 `UserTier` 档位体系**（客户端 `core/UserTier.kt` 一直显示但后端没实现）：
   - 用户档案新增 `tier`（默认 free），`/api/credits` 下发 `tier` 和 `tierLimits`；
   - 管理台用户页新增“档位 + 改档”；
   - 每月基础 / 每日签到按档位表发放：free 50 / 5，plus 150 / 10，pro 250 / 25；
   - AI 消耗按 **5 小时 / 周滚动窗口**限额：free 5 / 45，plus 10 / 90，pro 25 / 225；超限返回 **429** 与中文提示（不是 402，避免 UI 一律显示“积分不足”）；
   - 注意：限额基于 AI 消耗记录 `st.spend`（`deduct` 中按 `ai:` 记账写入，保留 8 天）。
3. **`/api/user/profile` 崩溃修复**：原代码调用不存在的 `requireAuth(request)` → 每次 500；改为 Bearer token 查 `s:` 会话。
4. **`err()` 返回补 `message` 字段**：保留 `error` 兼容，同时给客户端 `message`，避免 UI 显示原始 JSON 字符串。
5. **`kvList()` 分页修复**：原先只取 KV.list 第一页（最多 1000 个 key），用户/缓存/版本一多后半截数据丢失（管理台列表、清理、发布校验都会漏）；现在自动翻页取全量。
6. **`/api/ai/chat` 参数安全与计费**：
   - `params` 禁止覆盖 `model/messages/stream/stream_options`（否则可篡改模型、绕过倍率）；
   - 剥离 `max_tokens` / `max_completion_tokens`（和「不要思考预算」对齐，旧客户端带的 8192 也不会再截断推理）；
   - `cacheKey` 加正则校验（防止 `::` 污染其它 feature 缓存）；
   - 流式计费 fallback 把 `reasoning_content` 思考 token 计入估算（原只算正文，推理模型会少扣费）；非流式同样修正。
7. **过期 grant 清理**：旧过滤条件 `g.exp > t || g.amt > g.spent` 会让过期未用的 grant 永不删除，改为只保留 `g.exp > t`。
8. **PIN 登录返回 `uid/mid`**：后端 `/api/pin/login` 现在多返回 `uid`、`mid`，配合客户端保存（见下）。

---

## 四、客户端源码修复（4 个文件）

1. `core/BackendApi.kt`
   - `friendlyError()`：非 2xx 时解析后端 `message/error`，不再把整串 JSON 抛到界面；
   - `pinLogin()`：用后端返回的 `uid/mid` 保存 token（旧代码用本地旧 `uid`，换设备后为空，token 过期后无法自动续连）；
   - `streamOnce()`：`finish_reason` 和最后一个 delta 在同一 chunk 时，旧代码先 `break` 丢掉最后一段正文；改成先消费本块思考/正文再判断结束。
2. `ainotes/AiClient.kt`
   - 移除 v3.5.1 又加回来的 `max_tokens = 8192`（与“不要思考预算”相悖，会把推理模型截断在思考阶段）；改为 `genParams = null`，与后端剥离预算的行为对齐。
3. `ui/Main.kt`
   - 更新弹窗接入后端返回的 `apkUrl`：有下载地址时显示「下载更新」按钮（浏览器打开 `BASE_URL + apkUrl`），否则仍只有「知道了」；不再让后端 `apkUrl` 成为死字段。
4. `learn/LearnNoteScreen.kt`
   - **原源码编译错误**：`LearnBackgroundIsland` 是普通 Composable 却直接调用 `Modifier.align(...)`（BoxScope 扩展），`compileReleaseKotlin` 报 `Unresolved reference 'align'`；改为 `BoxScope.LearnBackgroundIsland` 后编译通过。

### 对齐检查后仍未改的说明
- `build.gradle.kts` 里仍是 `versionCode 70 / versionName 3.4.0`，但源码注释/功能已是 v3.5.1；没擅自改版本号，发新版前记得改（否则更新检查按 70 比较）。
- 管理台 JS 里模型名/日志仍直接拼 HTML（潜在 XSS，仅管理员可见页面），本次未动。

---

## 五、测试结果

- `node --check` 通过；
- Node Mock KV 测试通过：
  - 3 分块版本删除后 `apk:<vc>:*` 全清（修复核心残留）；
  - 重发更小包清理越界分块；缺块发布会 400；
  - 删除最新版后 `latest` 回退到次新版；
  - 缺块下载 502、正常下载内容+`content-length` 正确；
  - 档位注册/签到/升级 pro 后限额变化；管理台扣成 -25 分；AI 消耗超额后下一请求 429；
  - `params.max_tokens` / `params.model` 被剥离/忽略，`temperature` 保留；流式思考计入计费；
  - 定时任务清理陈旧孤儿块并保留宽限期内的新块；
  - `kvList` 分页 mock（每页 2 个 key）列出全部版本。
- 客户端 `compileReleaseKotlin` → `BUILD SUCCESSFUL`。

## 六、部署

1. 用 `bililite-backend-worker.js` 覆盖 Worker 代码并部署（无需改 KV/Cron 配置）。
2. 管理台「版本发布」重新上传需要保留的 APK（新分块 10MB）；旧的残留块会在下一次 Cron 清理，或可在管理台删除旧版本再重发。
3. 客户端 4 个文件覆盖后重新构建 APK（记得按需改 versionCode/Name）。
