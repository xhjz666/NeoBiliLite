// ============================================================================
// NeoBiliLite v1.2 — 自建后端对接（阶段 8）
// Base URL: https://api.375969.xyz
// 契约见「软件Agent提示词」§8。所有 AI Key 只在云端，客户端仅持有登录 token
// （Bearer），不再内嵌任何第三方 API Key。
// 统一用 HttpURLConnection + org.json，不引入新依赖；网络操作全部切到 IO 线程。
// ============================================================================
package com.bililite.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object BackendApi {
    const val BASE_URL = "https://api.375969.xyz"

    private const val PREF = "bililite_backend"
    private const val K_TOKEN = "token"
    private const val K_UID = "uid"
    private const val K_PIN_SET = "pin_set"
    // v2.3.5: 固化 B站 UID（mid）作为后端连接的唯一钥匙。
    // 只要成功注册过一次就永久保存——即使 B站 cookie 过期、LoginSession 的 mid 被覆盖/清空，
    // 后端连接也绝不依赖它们。这是"非游客 100% 连得上"的最后一道保险。
    private const val K_MID = "cloud_mid"
    // v2.5：最近一次「确认 B 站登录态可用」的时间。用于探测失败时兜底，避免误报过期。
    private const val K_COOKIE_OK_AT = "bili_cookie_ok_at"
    // v3.6.3: 内测（beta）身份本地缓存。后端 user:<uid>.beta 是唯一权威，
    // 这里只存最近一次同步结果，供 UI 立即显示与更新检查兜底。
    private const val K_BETA = "beta_user"

    /** 后端返回的 402：积分不足。UI 据此引导签到/说明规则。 */
    class CreditsRequired(message: String) : Exception(message)
    class HttpError(val status: Int, message: String) : Exception(message)

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun token(ctx: Context): String = prefs(ctx).getString(K_TOKEN, "") ?: ""
    // v2.1 fix: 后端 uid 是 24 位十六进制字符串，不能用 Long 解析（会变 0 导致 PIN 登录找不到账号）
    fun uid(ctx: Context): String = prefs(ctx).getString(K_UID, "") ?: ""
    fun isPinSet(ctx: Context): Boolean = prefs(ctx).getBoolean(K_PIN_SET, false)
    fun isAuthed(ctx: Context): Boolean = token(ctx).isNotEmpty()
    /** v2.3.5: 固化的 B站 UID——后端连接的最终依据，不随 token/cookie 失效而丢失。 */
    fun cloudMid(ctx: Context): String = prefs(ctx).getString(K_MID, "") ?: ""

    fun saveAuth(ctx: Context, uid: String, token: String) {
        prefs(ctx).edit().putString(K_UID, uid).putString(K_TOKEN, token).apply()
    }

    /** v2.3.5: 连同 mid 一起保存（注册成功后调用）。 */
    fun saveAuthWithMid(ctx: Context, uid: String, token: String, mid: String) {
        prefs(ctx).edit().putString(K_UID, uid).putString(K_TOKEN, token)
            .putString(K_MID, mid).apply()
    }

    /** v3.6.3: 本地缓存的内测身份（后端为准，这里只做展示与兜底）。 */
    fun isBetaUser(ctx: Context): Boolean = prefs(ctx).getBoolean(K_BETA, false)

    fun saveBetaUser(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(K_BETA, on).apply()
    }

    fun markPinSet(ctx: Context, set: Boolean) {
        prefs(ctx).edit().putBoolean(K_PIN_SET, set).apply()
    }

    /** v2.4.1: 由用户手动填写 UID 时写入——这是「确定性绑定」，优先级高于任何自动探测结果。
     *  与 ensureRegistered 里自动写入的区别：这里不做任何校验，调用方（AccountBinding）
     *  已经做过格式检查，写入即代表用户确认。 */
    fun setCloudMid(ctx: Context, mid: String) {
        if (mid.isBlank()) return
        prefs(ctx).edit().putString(K_MID, mid).apply()
    }

    /** v2.3.5: 只清 token/uid，保留固化的 mid 和 PIN 设置——
     *  否则 token 失效自愈会把 mid 和 PIN 状态一起清掉，导致再也连不上/要重设 PIN。 */
    fun clear(ctx: Context) {
        prefs(ctx).edit().remove(K_TOKEN).remove(K_UID).apply()
    }

    /** v2.3.5: 真正退出 B站登录时调用——连固化 mid 一起清，避免换账号后连到旧云端账号。 */
    fun clearAll(ctx: Context) {
        prefs(ctx).edit().clear().apply()
    }

    // ---------- 底层请求 ----------
    private enum class M { GET, POST, DELETE }

    /** v3.5.1: 后端 err() 返回 {ok:false,error,message}，非 2xx 时把原始 JSON 直接抛给界面会很难看；
     *  这里优先取 message，其次 error，再退回截断后的原始文本。 */
    private fun friendlyError(text: String): String {
        val raw = text.trim()
        if (raw.startsWith("{")) {
            try {
                val j = JSONObject(raw)
                val m = j.optString("message", "").ifBlank { j.optString("error", "") }
                if (m.isNotBlank()) return m
            } catch (_: Exception) {
            }
        }
        return raw.take(200)
    }

    private fun requestRaw(
        ctx: Context,
        path: String,
        method: M,
        body: JSONObject?,
        auth: Boolean,
        query: Map<String, String> = emptyMap()
    ): String {
        var urlStr = BASE_URL + path
        if (query.isNotEmpty()) {
            urlStr += "?" + query.entries.joinToString("&") { (k, v) ->
                URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
            }
        }
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = when (method) {
            M.GET -> "GET"; M.POST -> "POST"; M.DELETE -> "DELETE"
        }
        conn.connectTimeout = 12_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "NeoBiliLite/2.0 (Android)")
        if (body != null || method == M.POST) {
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true
        }
        if (auth) {
            val t = token(ctx)
            if (t.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $t")
        }
        try {
            if (conn.doOutput) {
                conn.outputStream.use { it.write((body?.toString() ?: "{}").toByteArray(Charsets.UTF_8)) }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (status == 402) throw CreditsRequired("积分不足，请签到或查看积分规则")
            if (status !in 200..299) throw HttpError(status, friendlyError(text))
            return text
        } finally {
            try { conn.disconnect() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
        }
    }

    private suspend fun call(
        ctx: Context, path: String, method: M = M.POST,
        body: JSONObject? = null, auth: Boolean = true,
        query: Map<String, String> = emptyMap()
    ): JSONObject = withContext(Dispatchers.IO) {
        // v3.2.0 fix：云端 token 过期后，积分/AI/记忆这些接口会一直 401，用户重登 B 站也没用。
        // 这里统一自愈：清 token → 用本地 mid 重新注册 → 原请求重试一次。
        val text = try {
            requestRaw(ctx, path, method, body, auth, query)
        } catch (e: HttpError) {
            if (e.status != 401 || !auth) throw e
            com.bililite.core.BiliLog.w("Backend", "401，自动重连后重试 $path")
            clear(ctx)
            if (!ensureRegistered(ctx)) throw e
            requestRaw(ctx, path, method, body, auth, query)
        }
        val json = try { JSONObject(text) } catch (_: Exception) { JSONObject().put("raw", text) }
        // 业务码约定：code=0 成功；非 0 用 message 报错
        val code = if (json.has("code")) json.optInt("code", 0) else 0
        if (code != 0) {
            if (code == 402) throw CreditsRequired(json.optString("message", "积分不足"))
            throw HttpError(code, json.optString("message", "请求失败"))
        }
        json
    }

    // ---------- 用户 / 积分 ----------
    /** 登录即注册：mid 为 B 站账号 ID；返回 uid/token/credits 并落盘。
     *  v2.3: 带上 B 站昵称，管理台用户列表可显示用户名；同 mid 永远得到同一云端 uid。 */
    suspend fun register(ctx: Context, mid: String, name: String = ""): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("mid", mid)
        if (name.isNotBlank()) body.put("name", name)
        val json = call(ctx, "/api/user/register", M.POST, body, auth = false)
        // 兼容 data 包裹与根节点两种返回结构
        val d = json.optJSONObject("data")
        val uid = d?.optString("uid", "")?.takeIf { it.isNotBlank() } ?: json.optString("uid", "")
        val token = d?.optString("token", "")?.takeIf { it.isNotBlank() } ?: json.optString("token", "")
        // v2.4 修复：token 为空时静默存空会导致 isAuthed 永远 false、积分/云功能一直 401，
        // 用户重登多少次都没用。这里明确报错，把真实原因抛给上层。
        if (token.isBlank()) {
            throw HttpError(401, "云端未返回授权（token 为空），请检查后端 /api/user/register 返回")
        }
        saveAuthWithMid(ctx, uid, token, mid)
        json
    }

    // ==================== 连接机制（v2.3.4 重构，机制见下）====================
    // 【唯一标识】B站 UID（mid）是区分用户的唯一标识。登录成功那一刻必须落盘（见 LoginViewModel）。
    // 【连接条件】只要不是游客（本地有 mid）就能连后端——与 B站 cookie 是否过期完全无关。
    // 【自动注册】mid 有、后端没账号 → register 幂等建号（同 mid 永远同 uid）；已有账号直接返回 token。
    // 【cookie 过期】只影响 B站 自身功能（清晰度/收藏），由 biliCookieHealthy() 单独检测，
    //               仅作 UI 小字提示 + 重登入口，绝不阻塞后端连接。

    /** v2.3.5: 确保云端账号可用——"非游客 100% 能连"的核心。
     *  mid 三级来源：① 固化的 cloud_mid（最可靠，注册成功后永久保存）→ ② LoginSession 本地 mid
     *  → ③ 仅前两个都空时才用 nav 取一次并固化（一次性补 UID，取到后永不再依赖 nav）。
     *  B站 cookie 是否过期完全不影响：只要曾经注册成功过，① 就一定在。
     *  失败不抛（返回 false），调用方可重试。 */
    suspend fun ensureRegistered(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        // v3.5 fix：mid 来源优先级
        //   ① 用户手动填写的 UID（AccountBinding.isManual）——确定性绑定，最高优先级，
        //      不能在后面被旧 cookie 里的 DedeUserID 或 nav 结果覆盖（否则手动绑定白填，
        //      还会 clear token 重注册到旧账号）。
        //   ② 当前 cookies 的 DedeUserID（自动登录账号）。
        //   ③ 固化 cloud_mid（曾经注册成功的账号）。
        //   ④ 仅前三者都没有时才 nav 取一次并固化。
        val manualMid = if (com.bililite.core.AccountBinding.isManual(ctx)) {
            cloudMid(ctx).takeIf { it.isNotBlank() && it != "0" }
        } else null
        val cookieMid = com.bililite.core.LoginSession.dedeUserId(ctx).takeIf { it.isNotBlank() && it != "0" }
        var candidate: String? = manualMid ?: cookieMid
        if (candidate == null) candidate = cloudMid(ctx).takeIf { it.isNotBlank() && it != "0" }
        if (candidate == null) {
            candidate = runCatching {
                val nav = com.bililite.core.BiliApi(ctx).nav()
                val d = nav.optJSONObject("data")
                val ok = nav.optInt("code", -1) == 0 && d?.optBoolean("isLogin", false) == true
                val m = if (ok) (d?.optString("mid", "") ?: "") else ""
                if (m.isNotBlank() && m != "0") {
                    com.bililite.core.LoginSession.setDedeUserId(ctx, m)
                    prefs(ctx).edit().putString(K_MID, m).apply()
                    if (d != null) com.bililite.core.LoginSession.setProfile(
                        ctx, d.optString("uname", ""), d.optString("face", ""), d.optString("sign", ""))
                }
                m
            }.getOrDefault("").takeIf { it.isNotBlank() && it != "0" }
        }
        val mid: String = candidate ?: run {
            com.bililite.core.BiliLog.w("Backend", "本地无 B站 UID（游客或未登录），不连后端")
            return@withContext false
        }
        val storedMid = cloudMid(ctx)
        // 当前账号与固化值不一致（换号 / 曾写入错误值）→ 以当前账号为准并覆盖，清旧 token 重注册
        if (mid != storedMid) {
            prefs(ctx).edit().putString(K_MID, mid).apply()
            if (storedMid.isNotBlank()) clear(ctx)
        }
        // 手动绑定 / 解析出的 mid 同步回本地会话，保证 BiliApi 的 Cookie 串里 DedeUserID 一致
        if (com.bililite.core.LoginSession.dedeUserId(ctx) != mid) {
            com.bililite.core.LoginSession.setDedeUserId(ctx, mid)
        }
        if (isAuthed(ctx)) {
            syncProfile(ctx)   // 刷新 B站 昵称给管理台显示，失败静默
            return@withContext true
        }
        try {
            register(ctx, mid, com.bililite.core.LoginSession.uname(ctx))  // 内部会固化 mid
            markProfileSynced(ctx)
            true
        } catch (_: Exception) {
            com.bililite.core.BiliLog.w("Backend", "云端账号注册失败，稍后自动重试 mid=$mid")
            false
        }
    }

    /** v2.3.6: 强制补 UID 并重连——供积分弹窗「重新登录/重连」按钮调用。
     *  老用户升级后本地可能只有 SESSDATA、没有 mid/cloud_mid，导致连不上后端。
     *  这里主动用 nav 取一次 mid 并固化，再注册；成功返回 true。
     *  与 ensureRegistered 的区别：这个由用户显式触发，允许忍受一次网络延迟。 */
    suspend fun recoverMidAndConnect(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        // v2.4：不再「仅在 cloud_mid 为空时才取 mid」。
        // 先信当前 cookies 的 DedeUserID；没有再用 nav 取；无论如何都覆盖 cloud_mid，
        // 修掉「早期存了错误 mid / 换号后仍连旧账号」导致的积分、云功能不可用。
        val cookieMid = com.bililite.core.LoginSession.dedeUserId(ctx).takeIf { it.isNotBlank() && it != "0" }
        var candidate: String? = cookieMid
        if (candidate == null) {
            val nav = runCatching { com.bililite.core.BiliApi(ctx).nav() }.getOrDefault(null)
            // cookie 已过期时 nav 返回 code=-101、mid=0（字符串 "0"），必须校验后再用，
            // 否则会把 "0" 存成 uid 注册出错误账号。
            val d = nav?.optJSONObject("data")
            val isLogin = nav?.optInt("code", -1) == 0 && d?.optBoolean("isLogin", false) == true
            val navMid = if (isLogin) (d?.optString("mid", "") ?: "") else ""
            if (navMid.isNotBlank() && navMid != "0") {
                candidate = navMid
                com.bililite.core.LoginSession.setDedeUserId(ctx, navMid)
                com.bililite.core.LoginSession.setProfile(
                    ctx, d?.optString("uname", "") ?: "", d?.optString("face", "") ?: "",
                    d?.optString("sign", "") ?: "")
            }
        }
        val mid: String = candidate ?: return@withContext false
        // 覆盖固化值 + 清旧 token/uid，用当前账号重新注册
        prefs(ctx).edit().putString(K_MID, mid).apply()
        clear(ctx)
        try {
            register(ctx, mid, com.bililite.core.LoginSession.uname(ctx))
            markProfileSynced(ctx)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** B站 cookie 状态三态，区分「真失效」与「风控/网络抖动」。 */
    enum class BiliCookieState { HEALTHY, EXPIRED, UNKNOWN }

    /**
     * v2.4 修复「总是提示登录过期」：
     *  - 只有 B站明确返回 code=-101（账号未登录）才判 EXPIRED；
     *  - -352 / -412 / -799 等风控码、以及网络/解析异常 → 不计为过期（重试后仍不确定则 UNKNOWN）；
     *  - 风控码重试 2 次再放弃，避免瞬时抖动误报。
     *  该状态仅用于 UI 小字提示，绝不参与后端连接判断。
     *
     * v2.5 再补两层，专治「能正常看视频却提示过期」：
     *  ① BiliApi 现在会自动带上登录 cookie（此前 new 出来的实例是空 cookie，
     *     nav 必然 -101——这才是误报的真正根因）；
     *  ② nav 报 -101 时不再立刻下结论，用「观看历史」这类登录专用接口复核一次；
     *  ③ 全都探测失败时，只要最近 3 天内有成功证据，就按健康处理，不弹提示。
     */
    suspend fun biliCookieState(ctx: Context): BiliCookieState = withContext(Dispatchers.IO) {
        if (!com.bililite.core.LoginSession.isLoggedIn(ctx)) return@withContext BiliCookieState.EXPIRED
        val api = com.bililite.core.BiliApi(ctx)
        for (attempt in 0..2) {
            val nav = try { api.nav() } catch (_: Exception) { null }
            if (nav != null) {
                val code = nav.optInt("code", -1)
                val isLogin = nav.optJSONObject("data")?.optBoolean("isLogin", false) == true
                when {
                    code == 0 && isLogin -> {
                        markCookieHealthy(ctx)
                        return@withContext BiliCookieState.HEALTHY
                    }
                    code == -101 -> {
                        // nav 单点也可能被风控打成「未登录」。用需要登录的接口复核一次。
                        if (privateApiUsable(api)) {
                            markCookieHealthy(ctx)
                            return@withContext BiliCookieState.HEALTHY
                        }
                        return@withContext BiliCookieState.EXPIRED
                    }
                    else -> Unit  // -352/-412/-799 等风控或其它异常，重试
                }
            }
            if (attempt < 2) kotlinx.coroutines.delay(650L)
        }
        // 探测不确定：3 天内有成功证据就不打扰（视频能放、收藏能读，说明凭证是好的）
        val last = lastCookieHealthyAt(ctx)
        if (last > 0 && System.currentTimeMillis() - last < 3L * 24 * 3600 * 1000) {
            BiliCookieState.HEALTHY
        } else {
            BiliCookieState.UNKNOWN
        }
    }

    /** 需要登录才能通过的接口：返回 code=0 即说明 cookie 有效。 */
    private suspend fun privateApiUsable(api: com.bililite.core.BiliApi): Boolean = runCatching {
        api.publicGet("https://api.bilibili.com/x/v2/history?pn=1&ps=1").optInt("code", -1) == 0
    }.getOrDefault(false)

    private fun markCookieHealthy(ctx: Context) {
        prefs(ctx).edit().putLong(K_COOKIE_OK_AT, System.currentTimeMillis()).apply()
    }

    fun lastCookieHealthyAt(ctx: Context): Long = prefs(ctx).getLong(K_COOKIE_OK_AT, 0L)

    /** 兼容旧调用：只有明确 EXPIRED 才返回 false；风控/网络不确定一律视为「健康」，
     *  不再用「探测失败 = 过期」骚扰用户。 */
    suspend fun biliCookieHealthy(ctx: Context): Boolean =
        biliCookieState(ctx) != BiliCookieState.EXPIRED

    /** 把 B站 用户名同步到云端用户档案（管理台用户列表显示用户名）。
     *  复用 register（同 mid 幂等，顺带更新 name）；名字没变就跳过，避免每次都打网络。 */
    suspend fun syncProfile(ctx: Context): Unit = withContext(Dispatchers.IO) {
        try {
            var mid = cloudMid(ctx)
            if (mid.isBlank()) mid = com.bililite.core.LoginSession.dedeUserId(ctx)
            val name = com.bililite.core.LoginSession.uname(ctx)
            if (mid.isBlank()) return@withContext
            val sp = prefs(ctx)   // v2.3.5 fix: 原来是 "backend"，与真实 prefs 名不符，缓存永远失效
            if (sp.getString("profile_name", null) == name && isAuthed(ctx)) return@withContext
            register(ctx, mid, name)
            markProfileSynced(ctx)
        } catch (_: Exception) {
            // 静默：下次再试
        }
    }

    private fun markProfileSynced(ctx: Context) {
        try {
            val name = com.bililite.core.LoginSession.uname(ctx)
            prefs(ctx).edit().putString("profile_name", name).apply()
        } catch (_: Exception) {}
    }

    suspend fun credits(ctx: Context): JSONObject = call(ctx, "/api/credits", M.GET)

    /** 查积分 + 云端 token 自愈。401 = 本地 token 失效（清数据/换设备/后端清库），
     *  自动清掉旧 token 用本地 mid 重新注册一次再查。 */
    suspend fun creditsOrReauth(ctx: Context): JSONObject {
        try {
            return credits(ctx)
        } catch (e: HttpError) {
            if (e.status != 401) throw e
            com.bililite.core.BiliLog.w("Backend", "云端 token 失效，用本地 mid 自动重连")
            clear(ctx)
            if (!ensureRegistered(ctx)) throw e
            return credits(ctx)
        }
    }

    /** 每日签到 +10（连签 7 天 +20）。 */
    suspend fun checkin(ctx: Context): JSONObject = call(ctx, "/api/credits/checkin", M.POST)

    /** 模型列表 + 各功能默认模型 + 计费费率（模型选择 UI 数据源）。 */
    suspend fun scenes(ctx: Context): JSONObject = call(ctx, "/api/config/scenes", M.GET)

    // ---------- AI 代理（Key 在云端） ----------
    /**
     * feature: summary / ask / asr / translate / quiz
     * modelId 可空：不传则用该场景默认模型；402=积分不足。
     * messages: [{role, content}] 或带 image_url 的多模态数组。
     */
    suspend fun aiChat(
        ctx: Context,
        feature: String,
        messages: JSONArray,
        modelId: String? = null,
        params: JSONObject? = null,
        // v2.1 feat: 云端记忆 key（summary=BV号 / asr=BV号:cid）。传了服务端会先查记忆、生成后自动存
        cacheKey: String? = null
    ): JSONObject {
        val body = JSONObject()
            .put("feature", feature)
            .put("messages", messages)
        if (!modelId.isNullOrBlank()) body.put("modelId", modelId)
        if (params != null) body.put("params", params)
        if (!cacheKey.isNullOrBlank()) body.put("cacheKey", cacheKey)
        return call(ctx, "/api/ai/chat", M.POST, body)
    }

    /** v2.6: 后端不支持流式的信号——调用方 catch 后降级回一次性 [aiChat]。 */
    class StreamUnsupported : Exception()

    /**
     * v2.9.0: 模型只写了思考过程，正文一个字都没出。
     *
     * 这不是网络错误，也不是「没返回文本」——推理模型（GLM / R1 系）会先把过程写进
     * `reasoning_content`，正文要在思考结束后才开始生成。如果 `max_tokens` 在思考阶段就被吃光，
     * 流会在思考中途结束，正文永远出不来。
     *
     * 旧逻辑把这种思考过程当正文返回并落库，于是用户看到一大段英文内心独白被存成笔记。
     * 现在明确区分：思考过程只通过 onThinking 逐字展示给界面，永远不进正文；
     * 正文为空时抛出本异常，界面据此提示重试，而不是把独白存成笔记。
     */
    class ThinkingOnly(val reasoningChars: Int) : Exception()

    /**
     * v2.5.0: 流式 AI 转发。请求 /api/ai/chat 带 stream=true，按 SSE 逐块解析 delta 回调 [onDelta]。
     *  - 后端回 SSE（data:{...}）：边收边回调，界面逐字显示，不再空转等整段；
     *  - 后端忽略 stream、直接回整段 JSON：解析后一次性回调（等价同步，不报错）；
     *  - 后端明确拒绝流式（400/422）：抛 [StreamUnsupported]，调用方降级回 [aiChat]。
     * 返回完整正文。
     *
     * [onThinking] 收到的是 `reasoning_content` 的**增量**（不是字数），
     * 界面可以像正文一样逐字长出来；正文开始后就不会再有思考增量。
     */
    suspend fun aiChatStream(
        ctx: Context,
        feature: String,
        messages: JSONArray,
        modelId: String? = null,
        params: JSONObject? = null,
        cacheKey: String? = null,
        onThinking: ((String) -> Unit)? = null,
        onDelta: (String) -> Unit
    ): String {
        // v3.5.1：去掉这里重复构造的 body（旧版从未被使用，每次重试真正发送的是
        // buildPayload()）。保留注释说明为什么必须重建 payload。
        // v3.2.0：令牌与模型都可能失效，所以每次重试都重建 payload。
        var usedModel = modelId
        fun buildPayload(): ByteArray {
            val b = JSONObject()
                .put("feature", feature)
                .put("messages", messages)
                .put("stream", true)
            if (!usedModel.isNullOrBlank()) b.put("modelId", usedModel)
            if (params != null) b.put("params", params)
            if (!cacheKey.isNullOrBlank()) b.put("cacheKey", cacheKey)
            return b.toString().toByteArray(Charsets.UTF_8)
        }

        // v2.6.0: 上游偶发 502/503/504（模型池被打满、实例临时摘除）时自动重试一次。
        var attempt = 0
        var reauthed = false
        var modelFallback = false
        while (true) {
            try {
                return withContext(Dispatchers.IO) {
                    streamOnce(ctx, buildPayload(), onThinking, onDelta)
                }
            } catch (e: HttpError) {
                val retryable = e.status == 502 || e.status == 503 || e.status == 504
                if (retryable && attempt < 1) {
                    attempt++
                    kotlinx.coroutines.delay(800)
                    continue
                }
                // v3.2.0 fix：令牌过期时 AI 一直「认证失败」。清 token 自动重注册后重试一次。
                if (e.status == 401 && !reauthed) {
                    reauthed = true
                    clear(ctx)
                    if (runCatching { ensureRegistered(ctx) }.getOrDefault(false)) continue
                }
                // 模型已下架（404）时摘掉用户选择，回落后端默认模型再试一次。
                if (e.status == 404 && !modelFallback && usedModel != null) {
                    modelFallback = true
                    usedModel = null
                    runCatching { ModelChoice.save(ctx, feature, null) }
                    continue
                }
                throw e
            } catch (e: StreamUnsupported) {
                // 400/422 有两种可能：服务端不支持 stream，或用户选的模型不存在。
                // 先摘掉 modelId 再试一次，仍不支持才交给上层降级为一次性请求。
                if (!modelFallback && usedModel != null) {
                    modelFallback = true
                    usedModel = null
                    runCatching { ModelChoice.save(ctx, feature, null) }
                    continue
                }
                throw e
            }
        }
    }

    /**
     * 单次流式请求。抽出来是为了让 [aiChatStream] 能在外层做 5xx 重试。
     * 返回完整正文。**只返回正文**：推理过程（reasoning_content）只走 [onThinking]，
     * 正文为空而推理非空时抛 [ThinkingOnly]。
     */
    private fun streamOnce(
        ctx: Context,
        payload: ByteArray,
        onThinking: ((String) -> Unit)?,
        onDelta: (String) -> Unit
    ): String {
        val conn = URL(BASE_URL + "/api/ai/chat").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 12_000
        // v3.7.0: 与 AiClient 对齐——推理模型安静思考期间不能把连接判死
        conn.readTimeout = 300_000
        conn.setRequestProperty("Accept", "text/event-stream")
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.setRequestProperty("User-Agent", "NeoBiliLite/2.0 (Android)")
        conn.doOutput = true
        val tk = token(ctx)
        if (tk.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $tk")
        try {
            conn.outputStream.use { it.write(payload) }
            val status = conn.responseCode
            if (status == 402) throw CreditsRequired("积分不足，请签到或查看积分规则")
            if (status == 400 || status == 422) throw StreamUnsupported()
            if (status !in 200..299) {
                val err = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                throw HttpError(status, friendlyError(err))
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val firstLine = generateSequence { reader.readLine() }.firstOrNull { it.isNotBlank() }.orEmpty()
                // 后端没走 SSE（直接回整段 JSON）：整段读完按同步解析，一次性回调
                if (firstLine.trimStart().startsWith("{")) {
                    // 留一条日志：用户反馈「还是同步的」时，先看这里是不是没走 SSE
                    com.bililite.core.BiliLog.d("AI", "服务端整段返回（未走 SSE），本次无逐字效果")
                    val raw = StringBuilder(firstLine)
                    while (true) { val rest = reader.readLine() ?: break; raw.append('\n').append(rest) }
                    val json = try { JSONObject(raw.toString()) } catch (_: Exception) { JSONObject().put("raw", raw.toString()) }
                    val code = if (json.has("code")) json.optInt("code", 0) else 0
                    if (code == 402) throw CreditsRequired(json.optString("message", "积分不足"))
                    if (code != 0) throw HttpError(code, json.optString("message", "请求失败"))
                    val content = extractText(json).trim()
                    if (content.isEmpty()) {
                        // 整段 JSON 也可能只有 reasoning_content（推理模型非流式响应）
                        val r = json.optJSONArray("choices")?.optJSONObject(0)
                            ?.optJSONObject("message")?.optString("reasoning_content").orEmpty()
                        if (r.isNotBlank()) {
                            onThinking?.invoke(r)
                            throw ThinkingOnly(r.length)
                        }
                    }
                    if (content.isNotEmpty()) onDelta(content)
                    return@use content
                }
                // SSE：逐行解析 data:{...} 的 delta 增量。
                // 正文与思考分开：思考走 onThinking 逐字上屏，绝不并入正文。
                val sb = StringBuilder()
                val reasoning = StringBuilder()
                var line: String = firstLine
                while (true) {
                    if (line.startsWith("data:")) {
                        val payloadLine = line.removePrefix("data:").trim()
                        if (payloadLine == "[DONE]") break
                        if (payloadLine.isNotEmpty()) {
                            val chunk = try { JSONObject(payloadLine) } catch (_: Exception) { null }
                            if (chunk != null) {
                                if (chunk.has("error") && !chunk.isNull("error")) {
                                    throw HttpError(422, "生成过程中服务返回错误，请重试")
                                }
                                val code = if (chunk.has("code")) chunk.optInt("code", 0) else 0
                                if (code == 402) throw CreditsRequired(chunk.optString("message", "积分不足"))
                                if (code != 0) throw HttpError(code, chunk.optString("message", "请求失败"))
                                // 推理模型先把过程写进 reasoning_content；有的实现会和 content 同块到达，
                                // 所以两个都要取，不能一有正文就丢掉同块的思考。
                                val r = extractReasoningDelta(chunk)
                                if (r.isNotEmpty()) {
                                    reasoning.append(r)
                                    onThinking?.invoke(r)
                                }
                                val delta = extractDelta(chunk)
                                if (delta.isNotEmpty()) {
                                    sb.append(delta); onDelta(delta)
                                }
                                // v3.5.1 fix: finish_reason 可能和最后一个 delta 在同一个 chunk 里。
                                // 旧代码在取 delta 之前就 break，会丢掉最后一段正文（甚至整段只有这一块时直接丢光）。
                                // 先消费完本块的思考/正文，再决定结束。
                                val finish = chunk.optJSONArray("choices")?.optJSONObject(0)?.opt("finish_reason")
                                if (finish == "length" || finish == "content_filter") {
                                    // 输出被截断不是网络错误——保留已生成部分，界面标注「不完整」。
                                    com.bililite.core.BiliLog.w("AI", "流被截断 finish=$finish，保留已生成内容")
                                    break
                                }
                            }
                        }
                    }
                    line = reader.readLine() ?: break
                }
                // 只有思考、正文一个字没有：交给界面提示重试（思考本身已经流式展示过）。
                if (sb.isEmpty() && reasoning.isNotEmpty()) throw ThinkingOnly(reasoning.length)
                sb.toString()
            }
        } finally {
            try { conn.disconnect() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: (空异常体)") }
        }
    }

    /** v2.9.0: 只取推理增量（reasoning_content / reasoning），用于界面逐字展示思考过程。 */
    private fun extractReasoningDelta(chunk: JSONObject): String {
        val choice = chunk.optJSONArray("choices")?.optJSONObject(0) ?: return ""
        val raw = choice.optJSONObject("delta")?.opt("reasoning_content")
            ?: choice.optJSONObject("delta")?.opt("reasoning")
            ?: choice.optJSONObject("message")?.opt("reasoning_content")
        return raw as? String ?: ""
    }

    /** 从 SSE 单个 chunk 里提取增量文本，兼容 delta.content / message.content（OpenAI 流式格式）。 */
    private fun extractDelta(chunk: JSONObject): String {
        val choice = chunk.optJSONArray("choices")?.optJSONObject(0) ?: return ""
        val raw = choice.optJSONObject("delta")?.opt("content")
            ?: choice.optJSONObject("message")?.opt("content")
        return when (raw) {
            is String -> raw
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val p = raw.optJSONObject(i) ?: continue
                    if (p.optString("type") == "text") append(p.optString("text"))
                }
            }
            else -> ""
        }
    }

    /** v2.1: 云端记忆读取。type=summary（key=BV号）/ asr（key=BV号:分Pcid）。未命中返回 null。 */
    suspend fun cacheGet(ctx: Context, type: String, k: String): String? = withContext(Dispatchers.IO) {
        try {
            val json = call(ctx, "/api/cache/get", M.GET, auth = true, query = mapOf("type" to type, "k" to k))
            if (json.optBoolean("hit", false)) json.optString("content", "") else null
        } catch (_: Exception) { null }
    }

    /** v2.1: 云端记忆写入（默认保留 180 天，所有人共享）。 */
    suspend fun cachePut(ctx: Context, type: String, k: String, content: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                call(ctx, "/api/cache/put", M.POST, JSONObject().put("type", type).put("k", k).put("content", content))
                true
            } catch (_: Exception) { false }
        }

    /** 从 /api/ai/chat 响应里提取正文，兼容 choices[].message.content / reply / content / data.reply。 */
    fun extractText(json: JSONObject): String {
        json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.opt("content")?.let {
            return when (it) {
                is String -> it
                is JSONArray -> buildString {
                    for (i in 0 until it.length()) {
                        val p = it.optJSONObject(i) ?: continue
                        if (p.optString("type") == "text") append(p.optString("text"))
                    }
                }
                else -> ""
            }.trim()
        }
        for (k in arrayOf("reply", "content", "text", "answer")) {
            val v = json.opt(k)
            if (v is String && v.isNotBlank()) return v.trim()
        }
        json.optJSONObject("data")?.let { d ->
            // v2.1 fix: 后端把上游 OpenAI 响应整个放在 data 里（data.choices[0].message.content），
            // 旧版只找 data.reply 导致提取为空、报"AI 服务未返回有效文本"
            d.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.opt("content")?.let {
                if (it is String && it.isNotBlank()) return it.trim()
            }
            for (k in arrayOf("reply", "content", "text")) {
                val v = d.opt(k)
                if (v is String && v.isNotBlank()) return v.trim()
            }
        }
        return ""
    }

    // ---------- PIN 登录（替代凭证登录） ----------
    /** 设置 3 个密码 + cookie 加密上云。需先 register 拿到 token。 */
    suspend fun pinSetup(
        ctx: Context, pin1: String, pin2: String, pin3: String, cookie: String
    ): JSONObject = withContext(Dispatchers.IO) {
        val json = call(ctx, "/api/pin/setup", M.POST, JSONObject()
            .put("pin1", pin1).put("pin2", pin2).put("pin3", pin3).put("cookie", cookie))
        markPinSet(ctx, true)
        json
    }

    /** 清数据/换设备后，用 3 个密码换回 cookie 直接进入。
     *  v2.3: uidOrMid 传云端 uid 或纯数字 B 站 UID 均可（数字按 mid 处理）。
     *  v3.7.0: uidOrMid 可传空串——后端用「三个密码」的索引直接定位账号，免填 UID。 */
    suspend fun pinLogin(
        ctx: Context, uidOrMid: String, pin1: String, pin2: String, pin3: String
    ): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("pin1", pin1).put("pin2", pin2).put("pin3", pin3)
        val raw = uidOrMid.trim()
        if (raw.isNotEmpty()) {
            if (raw.matches(Regex("^\\d{1,20}$")) && !raw.all { it == '0' }) body.put("mid", raw) else body.put("uid", raw)
        }
        val json = call(ctx, "/api/pin/login", M.POST, body, auth = false)
        // 换回 cookie：后端可能直接下发 cookie，或下发 token 后再取
        val d = json.optJSONObject("data") ?: json
        val cookie = d.optString("cookie", "")
        if (cookie.isNotBlank()) {
            val tri = CredentialVault.parseCookie(cookie)
            LoginSession.setCookies(ctx, tri.first, tri.second, tri.third)
        }
        d.optString("token", "").takeIf { it.isNotBlank() }?.let { tk ->
            // v3.5.1 fix: 旧代码 saveAuth(ctx, uid(ctx), it) 用的是本地旧 uid（换设备/清数据后为空），
            // 会导致后续 uid 缺失。后端现在返回 uid / mid，这里一并固化，token 过期时也能自动续上。
            val newUid = d.optString("uid", "").ifBlank { uid(ctx) }
            val newMid = d.optString("mid", "").ifBlank { cloudMid(ctx) }
            if (newMid.isNotBlank()) saveAuthWithMid(ctx, newUid, tk, newMid) else saveAuth(ctx, newUid, tk)
        }
        markPinSet(ctx, true)
        json
    }

    // ---------- 用户数据云备份（60 天自动过期） ----------
    suspend fun dataUpload(ctx: Context, name: String, data: String): JSONObject =
        call(ctx, "/api/data/upload", M.POST, JSONObject().put("name", name).put("data", data))

    suspend fun dataList(ctx: Context): JSONArray {
        val j = call(ctx, "/api/data/list", M.GET)
        return j.optJSONArray("data") ?: j.optJSONArray("items") ?: JSONArray()
    }

    suspend fun dataGet(ctx: Context, id: String): JSONObject =
        call(ctx, "/api/data/get", M.POST, JSONObject().put("id", id))

    suspend fun dataDelete(ctx: Context, id: String): JSONObject =
        call(ctx, "/api/data/delete", M.POST, JSONObject().put("id", id))

    // ---------- 文件两段式分发（App 不接触存储密钥） ----------
    suspend fun fileUpload(ctx: Context, name: String, kind: String, dataB64: String): JSONObject =
        call(ctx, "/api/file/upload", M.POST, JSONObject()
            .put("name", name).put("kind", kind).put("dataB64", dataB64))

    suspend fun fileList(ctx: Context): JSONArray {
        val j = call(ctx, "/api/file/list", M.GET)
        return j.optJSONArray("data") ?: j.optJSONArray("items") ?: JSONArray()
    }

    suspend fun fileGet(ctx: Context, id: String): JSONObject =
        call(ctx, "/api/file/get", M.POST, JSONObject().put("id", id))

    suspend fun fileDelete(ctx: Context, id: String): JSONObject =
        call(ctx, "/api/file/delete", M.POST, JSONObject().put("id", id))

    // ---------- 检查更新 ----------
    /**
     * v3.6.3: 分平台 + 分通道。
     * 带上 platform 与登录 token：后端按用户的内测身份决定能否看到 beta 通道的包。
     * 未登录时 auth=false，退化为只看正式通道（与老行为一致）。
     */
    suspend fun updateCheck(ctx: Context, vc: Int, platform: String = "android"): JSONObject =
        call(
            ctx, "/api/update/check", M.GET,
            auth = isAuthed(ctx),
            query = mapOf("vc" to vc.toString(), "platform" to platform)
        )

    // ---------- 内测（beta）通道 ----------
    /** 读取云端内测身份并同步到本地缓存。 */
    suspend fun betaGet(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        try {
            val json = call(ctx, "/api/user/beta", M.GET, auth = true)
            val on = json.optBoolean("beta", false)
            saveBetaUser(ctx, on)
            on
        } catch (_: Exception) { isBetaUser(ctx) }
    }

    /** 切换内测身份：成功后写回本地缓存。 */
    suspend fun betaSet(ctx: Context, on: Boolean): Boolean = withContext(Dispatchers.IO) {
        val json = call(ctx, "/api/user/beta", M.POST, JSONObject().put("beta", on), auth = true)
        val v = json.optBoolean("beta", on)
        saveBetaUser(ctx, v)
        v
    }

    /** Base64 编码文件字节（file/upload 用），避免 App 直接用 Java 8 Base64 之外的新 API。 */
    fun b64(bytes: ByteArray): String = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)

    /** 读取响应里的二进制（dataB64 / url 由后端给出），返回解码字节。 */
    fun unb64(s: String): ByteArray = try {
        android.util.Base64.decode(s, android.util.Base64.NO_WRAP)
    } catch (_: Exception) { ByteArray(0) }
}

/** 工具：限制读取大小，防止异常响应撑爆内存。 */
internal fun java.io.InputStream.readToEnd(limit: Int = 8 * 1024 * 1024): String {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0
    while (true) {
        val n = read(buf)
        if (n < 0) break
        total += n
        if (total > limit) throw java.io.IOException("响应过大")
        out.write(buf, 0, n)
    }
    return String(out.toByteArray(), Charsets.UTF_8)
}
