package com.bililite.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * v2.4.1: 账号绑定 —— 把「取 UID」从被动等待改成用户主动填写。
 *
 * 为什么还需要这一层：v2.4 已经把 mid 来源重排成
 * 「cookies.DedeUserID → cloud_mid → nav 兜底」，并给 register 加了 token 非空校验。
 * 但仍有一批用户永远连不上云端，原因是他们的三条来源同时为空：
 *   ① 扫码登录后 cookies 里没有 DedeUserID（B 站扫码回调很常见）；
 *   ② 本地从没注册成功过，cloud_mid 一直是空；
 *   ③ nav 被风控（-352/-412）或网络异常，兜底也拿不到 mid。
 * 这类用户重登多少次都会回到同一个状态，因为卡点不在「登录」，而在「登录之后拿不到账号标识」。
 *
 * 所以这里给一条确定能走通的路：让用户自己填 UID（B 站 UID 是公开数字 ID，
 * 在「我的 → 点头像 → 资料页」或 space.bilibili.com/数字 就能看到），
 * 填一次即永久固化到本地，之后再也不依赖 nav / cookie 的运气。
 */
object AccountBinding {

    private const val PREFS = "account_binding"
    private const val K_BOUND_BY_USER = "bound_by_user"
    private const val K_BOUND_AT = "bound_at"
    private const val K_LAST_ERROR = "last_error"

    /** 绑定结果。UI 直接按 kind 给不同的引导文案。 */
    sealed class BindResult {
        data class Ok(val mid: String, val name: String) : BindResult()

        data class Fail(
            val kind: Kind,
            val message: String,
        ) : BindResult()

        enum class Kind {
            /** UID 格式不合法（非数字 / 长度不对 / 为 0） */
            INVALID_MID,

            /** 网络不可达、超时、DNS 失败 */
            NETWORK,

            /** 后端返回非 0 业务码或 5xx */
            BACKEND,

            /** 后端没发 token（register 的 token 校验） */
            NO_TOKEN,

            UNKNOWN,
        }
    }

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 是否由用户手动填写过 UID（设置页用来显示「手动绑定」标记） */
    fun isManual(ctx: Context): Boolean = prefs(ctx).getBoolean(K_BOUND_BY_USER, false)

    fun boundAt(ctx: Context): Long = prefs(ctx).getLong(K_BOUND_AT, 0L)

    fun lastError(ctx: Context): String = prefs(ctx).getString(K_LAST_ERROR, "") ?: ""

    fun clearManualFlag(ctx: Context) {
        prefs(ctx).edit().remove(K_BOUND_BY_USER).remove(K_BOUND_AT).remove(K_LAST_ERROR).apply()
    }

    /**
     * 是否需要主动弹出绑定引导。
     *
     * 判定刻意保守：只认「本地确定没有可用账号」的情况，绝不因为一次网络失败就打扰用户
     * （v2.4 之前的「总提示过期」就是栽在这个把失败当结论的思路上）。
     */
    fun needsGuide(ctx: Context): Boolean {
        if (!com.bililite.core.LoginSession.isLoggedIn(ctx)) return false
        if (com.bililite.core.LoginSession.isGuest(ctx)) return false
        // 有 token 且 mid 不空 = 云端账号已经能用，不打扰
        if (BackendApi.isAuthed(ctx) && BackendApi.cloudMid(ctx).isNotBlank()) return false
        // 本地既没有 mid 也没有 token —— 一定是绑不上，需要用户介入
        return BackendApi.cloudMid(ctx).isBlank() &&
            com.bililite.core.LoginSession.dedeUserId(ctx).isBlank()
    }

    /** 云端账号当前是否可用（供设置页显示状态） */
    fun isLinked(ctx: Context): Boolean = BackendApi.isAuthed(ctx) && BackendApi.cloudMid(ctx).isNotBlank()

    /**
     * 规范化用户输入的 UID。
     * 允许粘贴这几种常见形态：
     *   - 纯数字：`12345678`
     *   - 带空格/换行：`1234 5678`
     *   - 全角数字：`１２３４５６`
     *   - 主页链接：`https://space.bilibili.com/12345678?spm_id_from=...`
     *   - 只写了链接尾巴：`space.bilibili.com/12345678`
     * 只接受 1~20 位数字（兼容 B 站新增长 UID），且不能是 "0"（B 站未登录时 nav 会返回 "0"，
     * 历史上就是它把错误账号写进 cloud_mid 的）。
     */
    fun normalizeMid(raw: String): String? {
        if (raw.isBlank()) return null
        var s = raw.trim()
        // 全角数字转半角
        val sb = StringBuilder(s.length)
        for (ch in s) {
            sb.append(
                when (ch) {
                    in '０'..'９' -> ('0' + (ch - '０'))
                    else -> ch
                }
            )
        }
        s = sb.toString()
        // 从主页链接里取 path 的数字段
        val m = Regex("(\\d{1,20})").findAll(s).map { it.value }.toList()
        val isLink = s.contains("/") || s.contains("bilibili.com", true)
        val digits: String = if (isLink) {
            // 链接形态：取最长的一段数字（避免拿到 spm_id 之类）
            m.maxByOrNull { it.length } ?: return null
        } else {
            // 普通输入：整串必须是数字
            if (!Regex("^\\d{1,20}$").matches(s.replace(" ", ""))) return null
            s.replace(" ", "")
        }
        if (digits.length > 20) return null
        if (digits == "0" || digits.all { it == '0' }) return null
        return digits
    }

    /** 校验昵称：去掉换行/控制字符，限长 40。空串表示「不填」。 */
    fun normalizeName(raw: String): String =
        raw.replace(Regex("[\\r\\n\\t]"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
            .take(40)

    /**
     * 尝试用 UID 从 B 站公开接口取昵称与头像。
     * 只是「锦上添花」：失败返回 null，绝不阻断绑定（很多用户此刻正处于被风控的状态）。
     */
    suspend fun fetchProfile(ctx: Context, mid: String): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val id = mid.toLongOrNull() ?: return@runCatching null
                if (id <= 0L) return@runCatching null
                val j = com.bililite.core.BiliApi(ctx).spaceAccInfo(id)
                val d = j.optJSONObject("data")
                val name = d?.optString("name", "") ?: ""
                val face = d?.optString("face", "") ?: ""
                if (name.isBlank()) null else name to face
            }.getOrNull()
        }

    /**
     * 核心：用用户填写的 UID 强制完成「绑定 + 云端建号」。
     *
     * 顺序刻意设计成「先建号、后改本地」：
     *   1. 校验 UID 格式，昵称没填就顺手取一次（失败不影响）
     *   2. 直接调 register —— 它内部会一并写入 uid / token / cloud_mid
     *   3. 只有建号成功才补写本地身份（DedeUserID / 昵称）与「手动绑定」标记
     *   4. 任何一步失败，本地状态保持原样 —— 避免「改绑失败反而把原本能用的账号搞坏」
     */
    suspend fun bind(ctx: Context, rawMid: String, rawName: String = ""): BindResult =
        withContext(Dispatchers.IO) {
            val mid = normalizeMid(rawMid)
                ?: return@withContext BindResult.Fail(
                    BindResult.Kind.INVALID_MID,
                    "UID 应为 1~20 位数字，请检查后重填"
                )
            var name = normalizeName(rawName)
            var face = com.bililite.core.LoginSession.face(ctx)

            // 昵称没填就尝试自动取一次（失败不影响）
            if (name.isBlank()) {
                val p = fetchProfile(ctx, mid)
                if (p != null) {
                    name = normalizeName(p.first)
                    if (p.second.isNotBlank()) face = p.second
                }
            }

            // 4. 先建号 —— 关键：register 成功前不动本地任何状态。
            // 这样即使填错 UID / 后端 5xx，用户原来的 token 与 mid 原样保留，
            // 不会出现「改绑失败反而把原本能用的账号搞成不可用」。
            try {
                BackendApi.register(ctx, mid, name)
            } catch (e: Exception) {
                val (kind, msg) = classify(e)
                prefs(ctx).edit().putString(K_LAST_ERROR, msg).apply()
                com.bililite.core.BiliLog.w("Backend", "账号绑定失败 mid=$mid reason=$msg")
                return@withContext BindResult.Fail(kind, msg)
            }

            // 5. register 内部已 saveAuthWithMid（含 cloud_mid），这里再显式确认一次，
            //    防止某些后端实现只返回根节点字段导致 mid 没写进去。
            if (!BackendApi.isAuthed(ctx)) {
                val msg = "云端未返回有效授权，请确认后端 /api/user/register 正常"
                prefs(ctx).edit().putString(K_LAST_ERROR, msg).apply()
                return@withContext BindResult.Fail(BindResult.Kind.NO_TOKEN, msg)
            }
            BackendApi.setCloudMid(ctx, mid)
            com.bililite.core.LoginSession.setDedeUserId(ctx, mid)
            if (name.isNotBlank()) {
                com.bililite.core.LoginSession.setProfile(
                    ctx, name, face, com.bililite.core.LoginSession.sign(ctx)
                )
            }

            prefs(ctx).edit()
                .putBoolean(K_BOUND_BY_USER, true)
                .putLong(K_BOUND_AT, System.currentTimeMillis())
                .remove(K_LAST_ERROR)
                .apply()
            com.bililite.core.BiliLog.i("Backend", "账号绑定成功 mid=$mid name=$name")
            BindResult.Ok(mid, name)
        }

    /** 把异常翻译成用户能看懂的一句话 —— 别再说「未知错误」。 */
    private fun classify(e: Exception): Pair<BindResult.Kind, String> = when (e) {
        is java.net.UnknownHostException ->
            BindResult.Kind.NETWORK to "域名解析失败，请检查网络（或稍后重试）"

        is java.net.SocketTimeoutException ->
            BindResult.Kind.NETWORK to "连接超时，请检查网络后重试"

        is java.net.ConnectException ->
            BindResult.Kind.NETWORK to "连不上云端服务器，请检查网络后重试"

        is BackendApi.HttpError -> {
            if (e.status == 401)
                BindResult.Kind.NO_TOKEN to (e.message ?: "云端未返回授权")
            else
                BindResult.Kind.BACKEND to "云端建号失败（${e.status}）：${e.message ?: "请稍后重试"}"
        }

        else -> BindResult.Kind.UNKNOWN to (e.message ?: "绑定失败，请重试")
    }

    /**
     * 引导页的「自动读取」按钮：尽力从现有登录态里抠出 UID。
     * 顺序沿用 v2.4 的判定：cookies.DedeUserID → nav。
     * 拿不到就返回 null，让用户手填——这正是本功能存在的意义，不算失败。
     */
    suspend fun autoDetectMid(ctx: Context): String? = withContext(Dispatchers.IO) {
        val cookieMid = com.bililite.core.LoginSession.dedeUserId(ctx)
            .takeIf { it.isNotBlank() && it != "0" }
        if (cookieMid != null) return@withContext cookieMid
        runCatching {
            val nav = com.bililite.core.BiliApi(ctx).nav()
            val d = nav.optJSONObject("data")
            val ok = nav.optInt("code", -1) == 0 && d?.optBoolean("isLogin", false) == true
            if (!ok) return@runCatching null
            val m = d?.optString("mid", "") ?: ""
            if (m.isBlank() || m == "0") return@runCatching null
            // 顺手把昵称/头像带回来，UI 不用再请求一次
            com.bililite.core.LoginSession.setProfile(
                ctx,
                d?.optString("uname", "") ?: "",
                d?.optString("face", "") ?: "",
                d?.optString("sign", "") ?: ""
            )
            m
        }.getOrNull()
    }

    /**
     * 一键重试：先用当前 cookies / nav 再试一次自动路径，
     * 还是不行就交给用户手填 —— 调用方据此决定是否弹引导页。
     */
    suspend fun autoRetry(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        runCatching { BackendApi.recoverMidAndConnect(ctx) }.getOrDefault(false)
    }
}
