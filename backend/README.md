# 自托管后端（Cloudflare Worker + KV）

NeoBiliLite 的内置 AI、语音识别、积分、云备份、更新分发都走同一个 Cloudflare Worker 单文件后端。
本目录包含后端完整源码（`bililite-backend-worker.js`），可自行部署到自己的 Cloudflare 账号。

线上实例：`https://api.375969.xyz`（客户端默认地址，可在客户端「我的 → AI 设置/后端」中查看）。
自建后端只需把客户端 `BackendApi` 的 `BASE_URL` 改成你的域名后重新打包。

## 一、准备

1. 一个 Cloudflare 账号，开通 Workers 与 Workers KV（免费额度即可起步）。
2. 安装 [Wrangler](https://developers.cloudflare.com/workers/wrangler/)：`npm i -g wrangler && wrangler login`。

## 二、创建 KV 命名空间

```bash
wrangler kv namespace create NEOBILI_KV
```

记下输出的 `id`，填入下面的 `wrangler.toml`。

## 三、wrangler.toml

参考 `wrangler.toml.example`，复制为 `wrangler.toml` 并修改：

```toml
name = "bililite-backend"
main = "bililite-backend-worker.js"
compatibility_date = "2026-11-01"

[[kv_namespaces]]
binding = "KV"
id = "你的 KV 命名空间 id"

[triggers]
crons = ["0 16 1 * *", "0 17 * * *"]
```

- `KV` 是唯一绑定，Worker 代码里只用到 `env.KV`。
- 两个 Cron：每月 1 日 16:00 UTC 发月度基础积分、每天 17:00 UTC 清理孤儿 APK 分块等定时任务。

## 四、部署

```bash
wrangler deploy
```

或使用 Cloudflare 控制台上传单文件 `bililite-backend-worker.js`（模块 Worker，入口 `default`）。
注意控制台新建 Worker 时不要选「Hello World 模板」后直接粘贴旧脚本，保证是 ES Module 格式即可。

部署后访问：

```bash
curl https://你的域名/
# {"ok":true,"name":"bililite-backend","v":2,...}
```

## 五、初始化密钥（首次必做）

Worker 的管理密钥与加密密钥都存在 KV 里（不会写进源码），首次部署需要手工写入三条记录。
在 Cloudflare 控制台 → Workers → KV → 你的命名空间 → 添加条目：

| Key | 说明 | 示例 |
|---|---|---|
| `secret:admin` | 管理台登录 Token（`/admin` 与 `/api/admin/*` 鉴权用） | 随机长字符串 |
| `secret:salt` | uid 派生盐（改动后所有用户 uid 会变化） | 随机长字符串，如 32 位 |
| `secret:enc` | 32 字节随机数的 base64，用于加密上游 AI API Key | `openssl rand -base64 32` 的输出 |

也可以部署后打开 `https://你的域名/admin`，用管理台登录后进入「密钥轮换」提交。
注意：`secret:enc` 一旦更换，已保存的上游 API Key 将无法解密，需要在管理台重新录入。

## 六、管理台与常用接口

- `GET /admin`：管理台（用户、积分档位、版本发布、上游模型、对象存储、密钥轮换）。
- `POST /api/admin/secrets`：`{ adminToken?, uidSalt?, encKey? }` 设置/轮换密钥。
- `POST /api/admin/releases`、`POST /api/admin/apk`、`DELETE /api/admin/apk`：版本与 APK 分块管理（每块 10MB）。
- `/api/ai/chat`：OpenAI 兼容代理 + SSE 流式，支持按用户档位限额（5 小时 / 周滚动窗口）与积分计费。
- `/api/user/*`、`/api/credits`、`/api/update/check`：注册、资料、积分与客户端更新检查。

## 七、更新说明

本目录 `CHANGELOG-v3.5.1.md` 记录了 v3.5.1 对后端的修复：超过 20MB 更新包删除后的分块残留、
管理员上传失败自动清理、缺块发布/下载校验、`rel:latest` 重算、档位限额体系、余额可为负、
KV 分页列举、AI 参数安全与思考 token 计费等。源码即最新版，已实际部署在 `bililite-backend`。
