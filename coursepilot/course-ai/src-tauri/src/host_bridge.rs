//! v3.7.3：NeoBiliLite 宿主桥接。
//!
//! 本学习模块以独立 Activity 内嵌在 NeoBiliLite APK 里（同一个包名、同一个数据沙箱）。
//! NeoBiliLite 主界面在每次拉起本模块前，会把一份桥接文件写到应用数据目录：
//!
//! ```json
//! {
//!   "token": "<NeoBiliLite 后端登录 token>",
//!   "baseUrl": "https://api.375969.xyz/v1",
//!   "model": "auto",
//!   "sessdata": "...", "biliJct": "...", "dedeUserId": "..."
//! }
//! ```
//!
//! 这里在启动与读取模型配置时读取它：
//! - 把「NeoBiliLite 云端」注册成一份 OpenAI 兼容的大模型配置（Key = 登录 token，
//!   上游是我们后端的 /v1/chat/completions 网关，计费走 NeoBiliLite 的积分与档位限额）；
//!   用户没有任何模型配置时默认全部任务都用它，已有配置则只补充、不覆盖；
//! - 把 NeoBiliLite 已登录的 B 站 Cookie 写成本模块能读的 cookies.txt，
//!   不用再扫一次码就能用收藏夹导入 / B 站在线学习。

use crate::commands::bilibili_login::{cookie_file_path, write_private_file, COOKIES_SETTING};
use crate::commands::settings::{get_setting, set_setting};
use crate::db::Db;
use crate::llm::keychain;
use crate::llm::profiles::{parse_profiles, LlmProfile, ProviderKind};
use serde::Deserialize;
use tauri::Manager;

/// 内置模型配置的 id。用户看到的名字是「NeoBiliLite 云端」。
pub const PROFILE_ID: &str = "bililite-cloud";
const PROFILE_NAME: &str = "NeoBiliLite \u{4e91}\u{7aef}";
const BRIDGE_FILE: &str = "bililite_bridge.json";
/// 未知过期时间的 Cookie 统一按 30 天写：过期列必须为正数，太长没有意义，
/// NeoBiliLite 那边每次拉起都会重写最新值。
const COOKIE_LIFETIME_SECS: i64 = 30 * 24 * 3600;
const DEFAULT_BASE_URL: &str = "https://api.375969.xyz/v1";

#[derive(Debug, Default, Deserialize)]
struct BridgeFile {
    #[serde(default)]
    token: String,
    #[serde(default, rename = "baseUrl")]
    base_url: String,
    #[serde(default)]
    model: String,
    #[serde(default)]
    sessdata: String,
    #[serde(default, rename = "biliJct")]
    bili_jct: String,
    #[serde(default, rename = "dedeUserId")]
    dede_user_id: String,
}

/// NeoBiliLite 的 filesDir 与 Tauri 的 app_data_dir（activity.dataDir）不一定是同一层，
/// 两个候选位置都试一遍。
fn read_bridge(app: &tauri::AppHandle) -> Option<BridgeFile> {
    let dir = app.path().app_data_dir().ok()?;
    let mut candidates = vec![dir.join(BRIDGE_FILE)];
    if let Some(files) = dir.file_name().and_then(|n| n.to_str()) {
        let _ = files; // dataDir 即 /data/user/0/<pkg>，filesDir 在其下
        candidates.push(dir.join("files").join(BRIDGE_FILE));
    }
    for candidate in candidates {
        let Ok(text) = std::fs::read_to_string(&candidate) else {
            continue;
        };
        let Ok(mut file) = serde_json::from_str::<BridgeFile>(&text) else {
            continue;
        };
        file.base_url = file.base_url.trim().trim_end_matches('/').to_string();
        if file.base_url.is_empty() {
            file.base_url = DEFAULT_BASE_URL.to_string();
        }
        file.model = file.model.trim().to_string();
        if file.model.is_empty() {
            file.model = "auto".to_string();
        }
        return Some(file);
    }
    None
}

/// 把桥接文件里的账号信息落进本模块自己的配置。所有失败都只记日志，不影响启动。
pub async fn sync(app: &tauri::AppHandle, db: &Db) {
    let Some(bridge) = read_bridge(app) else {
        return;
    };
    if let Err(error) = sync_llm_profile(db, &bridge).await {
        tracing::warn!(%error, "接入 NeoBiliLite 云端模型配置失败");
    }
    if let Err(error) = sync_bilibili_cookies(app, db, &bridge).await {
        tracing::warn!(%error, "同步 NeoBiliLite 的 B 站登录态失败");
    }
}

async fn sync_llm_profile(db: &Db, bridge: &BridgeFile) -> anyhow::Result<()> {
    let token = bridge.token.trim();
    if token.is_empty() {
        // 主界面没登录：内置配置对没有 Key 的请求只会失败，不注入。
        return Ok(());
    }
    let stored = get_setting(db, "llm_profiles").await.unwrap_or_default();
    let mut profiles = parse_profiles(stored.as_deref()).unwrap_or_default();
    let first_time = profiles.is_empty();

    let desired = LlmProfile {
        id: PROFILE_ID.to_string(),
        name: PROFILE_NAME.to_string(),
        kind: ProviderKind::Openai,
        base_url: bridge.base_url.clone(),
        model: bridge.model.clone(),
        ..Default::default()
    };
    let mut changed = false;
    match profiles.iter().position(|p| p.id == PROFILE_ID) {
        Some(idx) => {
            let cur = &mut profiles[idx];
            if cur.kind != desired.kind
                || cur.base_url != desired.base_url
                || cur.model != desired.model
                || cur.name != desired.name
            {
                *cur = desired.clone();
                changed = true;
            }
        }
        None => {
            profiles.push(desired.clone());
            changed = true;
        }
    }
    if changed {
        set_setting(db, "llm_profiles", &serde_json::to_string(&profiles)?).await?;
    }

    // Key 跟着登录态走：主界面重新登录/换号后这里同步换。
    let current = keychain::get_api_key(db, PROFILE_ID).await.unwrap_or_default();
    if current.as_deref() != Some(token) {
        keychain::set_api_key(db, PROFILE_ID, token).await?;
    }

    // 第一次接入（之前没有任何模型配置）才接管默认路由；用户已经配过自己的模型就不动。
    if first_time {
        let routing = serde_json::json!({
            "notes": PROFILE_ID,
            "chapters": PROFILE_ID,
            "summary": PROFILE_ID,
            "quiz": PROFILE_ID,
            "mindmap": PROFILE_ID,
            "rag": PROFILE_ID,
            "correction": PROFILE_ID,
            "assistant": PROFILE_ID,
        });
        set_setting(db, "llm_task_routing", &routing.to_string()).await?;
    }
    Ok(())
}

async fn sync_bilibili_cookies(
    app: &tauri::AppHandle,
    db: &Db,
    bridge: &BridgeFile,
) -> anyhow::Result<()> {
    use crate::pipeline::bilibili_login::session::{netscape_file, Cookie};
    let (sessdata, jct, dede) = (
        bridge.sessdata.trim(),
        bridge.bili_jct.trim(),
        bridge.dede_user_id.trim(),
    );
    if sessdata.is_empty() || jct.is_empty() || dede.is_empty() {
        return Ok(());
    }
    let now = chrono::Utc::now().timestamp();
    let expires = now + COOKIE_LIFETIME_SECS;
    // 与 session::DEFAULT_DOMAIN 一致：Cookie 只落在 bilibili.com 及其子域。
    let domain = ".bilibili.com".to_string();
    let make = |name: &str, value: &str| Cookie {
        name: name.to_string(),
        value: value.to_string(),
        domain: domain.clone(),
        path: "/".to_string(),
        secure: true,
        expires,
    };
    let cookies = vec![
        make("SESSDATA", sessdata),
        make("bili_jct", jct),
        make("DedeUserID", dede),
    ];
    let content = netscape_file(&cookies);
    let dest = cookie_file_path(app)?;
    // 已有一致内容就不重写，避免每次拉起都动 Keystore。
    let existing = tokio::task::spawn_blocking({
        let dest = dest.clone();
        move || crate::commands::bilibili_login::read_session(&dest).ok()
    })
    .await
    .unwrap_or_default();
    if existing.as_deref() == Some(content.as_str()) {
        return Ok(());
    }
    let target = dest.clone();
    tokio::task::spawn_blocking(move || write_private_file(&target, &content))
        .await
        .map_err(|e| anyhow::anyhow!("join: {e}"))??;
    set_setting(db, COOKIES_SETTING, &dest.to_string_lossy()).await?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bridge_file_parses_defaults() {
        let b: BridgeFile =
            serde_json::from_str(r#"{"token":"tk"}"#).expect("parse minimal bridge file");
        assert_eq!(b.token, "tk");
        assert!(b.sessdata.is_empty());
    }
}
