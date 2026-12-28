package com.bililite.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.bililite.ui.DanmakuItem
import com.bililite.ui.DanmakuParser
import java.net.URLEncoder
import java.util.Locale

/**
 * BilyLite 的 B 站接入层(参考 bilibili-pure-apk 与 MyTVB 的实现):
 *  - cookie 用 SESSDATA + bili_jct + DedeUserID
 *  - 加对了 Referer/Origin(尤其 /x/space/ 用 space.bilibili.com)
 *  - WBI 签名只对 /wbi/ 与 search/type 端点做,避免过度签名被风控
 *  - playurl 解析出可直接播放的 url(durl[0] 或 dash)
 *  - 二维码登录从 data.url 的 query 提取三种 cookie(与官方一致)
 */
class BiliApi(private val ctx: Context) {
    companion object {
        private const val UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
            "Chrome/122.0 Mobile Safari/537.36 bililite/0.1"
    }

    // 由 LoginSession 填好后再注入
    var cookie = ""
    var lastSetCookie: String = ""
    var dedeUserId: String = ""   // 当前登录用户 mid(收藏夹等接口需要)

    // buvid3/buvid4:B 站风控标识。缺了它,部分网络/IP 下 api.bilibili.com 会被限流(返回 -352/412),
    // 表现为播放"获取地址失败"、合集/系列列表为空。这里懒加载一次并缓存,随每个请求携带。
    // v1.1.2:补上 buvid4——只带 buvid3 时风控命中率明显偏高(WBI 接口尤其明显)。
    private var buvid3 = ""
    private var buvid4 = ""

    /** 懒加载 buvid3/buvid4(从 finger/spi 接口,无需登录)。失败静默。 */
    suspend fun ensureBuvid() {
        val sp = ctx.getSharedPreferences("bililite_buvid", Context.MODE_PRIVATE)
        if (buvid3.isEmpty()) buvid3 = sp.getString("b3", "") ?: ""
        if (buvid4.isEmpty()) buvid4 = sp.getString("b4", "") ?: ""
        if (buvid3.isNotEmpty() && buvid4.isNotEmpty()) return
        try {
            val j = get("https://api.bilibili.com/x/frontend/finger/spi")
            val d = j.optJSONObject("data")
            val b3 = d?.optString("b_3", "") ?: ""
            val b4 = d?.optString("b_4", "") ?: ""
            if (b3.isNotEmpty()) {
                buvid3 = b3
                sp.edit().putString("b3", b3).apply()
            }
            if (b4.isNotEmpty()) {
                buvid4 = b4
                sp.edit().putString("b4", b4).apply()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
    }

    /** 组装完整 Cookie:buvid3 + buvid4 + 登录 cookie。 */
    private fun fullCookie(): String {
        val parts = mutableListOf<String>()
        if (buvid3.isNotEmpty()) parts.add("buvid3=$buvid3")
        if (buvid4.isNotEmpty()) parts.add("buvid4=$buvid4")
        if (cookie.isNotEmpty()) parts.add(cookie)
        return parts.joinToString("; ")
    }

    /**
     * v2.5：首次发请求前自动补登录态。
     *
     * 这里修的是一个很隐蔽的根因：`biliCookieState`、`ensureRegistered`、`AccountBinding`
     * 都各自 `BiliApi(ctx)` 新建了实例，但**没人给它 assignCookie**。cookie 为空时
     * `nav` 必然返回 `code=-101 / isLogin=false`，于是被判定为「B 站登录已过期」——
     * 而用户其实一直是登录态，视频、清晰度、收藏全都正常。
     *
     * 现在任何实例在第一次请求前都会自己读一次 LoginSession；手动注入过的不覆盖。
     */
    private var cookieLoaded = false
    private fun ensureLoggedIn() {
        if (cookieLoaded) return
        cookieLoaded = true
        if (cookie.isNotBlank()) return
        runCatching {
            cookie = LoginSession.cookieString(ctx)
            if (dedeUserId.isBlank()) dedeUserId = LoginSession.dedeUserId(ctx)
        }
    }

    // ---------- HTTP(带 Referer/Origin/Cookie,风控友好) ----------
    /** 日志用:取 path 部分(去掉敏感 query 值) */
    private fun shortUrl(u: String): String =
        u.substringAfter("://").substringBefore("?").removePrefix("api.bilibili.com")
            .removePrefix("passport.bilibili.com").removePrefix("www.bilibili.com")

    private suspend fun get(pathUrl: String, space: Boolean = false, referer: String? = null): JSONObject =
        withContext(Dispatchers.IO) {
            ensureLoggedIn()
            val t0 = System.currentTimeMillis()
            val conn = URL(pathUrl).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", UA)
            conn.connectTimeout = 8000; conn.readTimeout = 10000
            // v0.4.1 修复:Referer 始终携带(原版仅在登录后携带,导致未登录时
            // captcha/qrcode 等登录接口被风控拒绝,手机号验证码登录失败)
            // v1.1.2:空间类接口补上 /{mid},空 Referer 容易触发 -352
            conn.setRequestProperty("Referer",
                referer ?: if (space) "https://space.bilibili.com/" else "https://www.bilibili.com/")
            conn.setRequestProperty("Origin", "https://www.bilibili.com")
            val fc = fullCookie()
            try {
            if (fc.isNotEmpty()) {
                conn.setRequestProperty("Cookie", fc)
            }
            val code = conn.responseCode
            val ms = System.currentTimeMillis() - t0
            if (code !in 200..299) {
                val errBody = try { conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "" } catch (_: Exception) { "" }
                com.bililite.core.BiliLog.e("Http", "GET ${shortUrl(pathUrl)} → HTTP $code (${ms}ms) ${errBody.take(200)}")
                throw Exception("HTTP $code ${errBody.take(200)}")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val j = JSONObject(body)
            val biz = j.optInt("code", 0)
            if (biz != 0) {
                com.bililite.core.BiliLog.w("Http", "GET ${shortUrl(pathUrl)} → 业务码 $biz ${j.optString("message", "")} (${ms}ms)")
            } else {
                com.bililite.core.BiliLog.d("Http", "GET ${shortUrl(pathUrl)} → 200 (${ms}ms, ${body.length}B)")
            }
            j
            } finally {
                // v0.4.17: 释放连接(避免 keep-alive 连接堆积导致卡顿)
                try { conn.disconnect() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
            }
        }

    private suspend fun getResult(pathUrl: String, space: Boolean): Pair<JSONObject, String> =
        withContext(Dispatchers.IO) {
            ensureLoggedIn()
            val t0 = System.currentTimeMillis()
            val conn = URL(pathUrl).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", UA)
            conn.connectTimeout = 8000; conn.readTimeout = 10000
            conn.setRequestProperty("Referer", if (space) "https://space.bilibili.com/" else "https://www.bilibili.com/")
            conn.setRequestProperty("Origin", "https://www.bilibili.com")
            if (cookie.isNotEmpty()) {
                conn.setRequestProperty("Cookie", cookie)
            }
            val code = conn.responseCode
            val ms = System.currentTimeMillis() - t0
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            com.bililite.core.BiliLog.d("Http", "GET ${shortUrl(pathUrl)} → HTTP $code (${ms}ms)")
            var sc = ""
            // v1.2.0 fix: 登录响应常有多个 Set-Cookie 头(SESSDATA/bili_jct/DedeUserID 分开发)，
            // 原来只取第一个导致凭证不全。这里全部合并。
            try {
                sc = conn.headerFields?.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }
                    ?.values?.flatten()?.joinToString("; ") { it.substringBefore("; Path=") } ?: ""
            } catch (_: Exception) { com.bililite.core.BiliLog.d("Http", "读取 Set-Cookie 失败") }
            try { conn.disconnect() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }  // v0.4.17: 释放连接
            JSONObject(body) to sc
        }

    // ---------- 登录：二维码 ----------
    suspend fun qrcodeGenerate(): JSONObject =
        get("https://passport.bilibili.com/x/passport-login/web/qrcode/generate")

    /** 轮询+取 Set-Cookie;成功后通常在 data.url 的 query 里带三种 cookie(优先用那个)。 */
    suspend fun qrcodePollWithCookie(qrcodeKey: String): JSONObject {
        val (j, sc) = getResult("https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=" +
            URLEncoder.encode(qrcodeKey, "UTF-8"), false)
        lastSetCookie = sc
        return j
    }

    fun assignCookie(c: String) { cookie = c }
    fun clearCookie() { cookie = "" }

    /** POST x-www-form-urlencoded,返回 (body, cookies map)。用于登录类接口。 */
    private suspend fun postForm(pathUrl: String, fields: Map<String, String>): Pair<JSONObject, Map<String, String>> =
        withContext(Dispatchers.IO) {
            val conn = URL(pathUrl).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            conn.setRequestProperty("Referer", "https://www.bilibili.com/")
            conn.setRequestProperty("Origin", "https://www.bilibili.com")
            if (cookie.isNotEmpty()) conn.setRequestProperty("Cookie", cookie)
            conn.connectTimeout = 10000; conn.readTimeout = 10000
            val body = fields.entries.joinToString("&") { (k, v) ->
                URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
            }
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val respBody = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            com.bililite.core.BiliLog.d("Http", "POST ${shortUrl(pathUrl)} → HTTP $code ${respBody.take(120)}")
            val cookies = mutableMapOf<String, String>()
            conn.headerFields?.get("Set-Cookie")?.forEach { sc ->
                val part = sc.substringBefore(";"); val eq = part.indexOf("=")
                if (eq > 0) cookies[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
            }
            try { conn.disconnect() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }  // v0.4.17: 释放连接
            JSONObject(respBody) to cookies
        }

    // ---------- 验证码登录 / 密码登录(参考 bilibili-pure) ----------
    /** 获取极验 captcha: 返回 (token, gt, challenge) */
    suspend fun getCaptcha(): Triple<String, String, String> {
        val j = get("https://passport.bilibili.com/x/passport-login/captcha?source=main_web")
        if (j.optInt("code", -1) != 0) throw Exception(j.optString("message", "获取验证码失败"))
        val d = j.optJSONObject("data") ?: return Triple("", "", "")
        val token = d.optString("token", "")
        val g = d.optJSONObject("geetest")
        val gt = g?.optString("gt", "") ?: ""
        val challenge = g?.optString("challenge", "") ?: ""
        return Triple(token, gt, challenge)
    }

    /** 获取 RSA 公钥 (hash/key),用于密码加密 */
    suspend fun getWebKey(): Pair<String, String> {
        val j = get("https://passport.bilibili.com/x/passport-login/web/key")
        if (j.optInt("code", -1) != 0) throw Exception(j.optString("message", "获取密钥失败"))
        val d = j.optJSONObject("data")
        return (d?.optString("hash", "") ?: "") to (d?.optString("key", "") ?: "")
    }

    /** 发送短信验证码: 成功返回 captcha_key */
    suspend fun sendSmsCode(tel: String, token: String, challenge: String, validate: String, seccode: String): String {
        val (j, _) = postForm("https://passport.bilibili.com/x/passport-login/web/sms/send",
            mapOf("cid" to "86", "tel" to tel, "source" to "main_web", "token" to token,
                  "challenge" to challenge, "validate" to validate, "seccode" to seccode))
        if (j.optInt("code", -1) != 0) throw Exception(j.optString("message", "发送失败"))
        return j.optJSONObject("data")?.optString("captcha_key", "") ?: ""
    }

    /** 验证码登录: 成功返回 cookies map */
    suspend fun smsLogin(tel: String, code: String, captchaKey: String): Map<String, String> {
        val (j, cookies) = postForm("https://passport.bilibili.com/x/passport-login/web/login/sms",
            mapOf("cid" to "86", "tel" to tel, "code" to code, "source" to "main_web",
                  "captcha_key" to captchaKey, "go_url" to "https://www.bilibili.com", "keep" to "1"))
        return checkLoginResult(j, cookies)
    }

    /** 密码登录: password 需已用 RSA(hash+key) 加密 */
    suspend fun passwordLogin(username: String, password: String, token: String, challenge: String,
                              validate: String, seccode: String): Map<String, String> {
        val (j, cookies) = postForm("https://passport.bilibili.com/x/passport-login/web/login",
            mapOf("username" to username, "password" to password, "keep" to "0", "token" to token,
                  "challenge" to challenge, "validate" to validate, "seccode" to seccode,
                  "go_url" to "https://www.bilibili.com", "source" to "main_web"))
        return checkLoginResult(j, cookies)
    }

    /**
     * 校验登录结果并合并 cookie。v0.4.4 修复:
     * B 站登录成功时凭证在 data.url 的 query 里(而非仅 Set-Cookie 头),
     * 之前只读 Set-Cookie 头 → 验证码正确却报"无法获取登录凭证"。
     * 现在优先 Set-Cookie,缺失时从 data.url 提取(与二维码登录一致)。
     */
    private fun checkLoginResult(j: JSONObject, cookies: Map<String, String>): Map<String, String> {
        val code = j.optInt("code", -1)
        if (code != 0) throw Exception(j.optString("message", "登录失败($code)"))
        val merged = HashMap(cookies)
        val url = j.optJSONObject("data")?.optString("url", "") ?: ""
        if (url.isNotEmpty()) {
            val tri = extractCookiesFromUrl(url)
            if (tri != null) {
                merged["SESSDATA"] = tri.first
                merged["bili_jct"] = tri.second
                merged["DedeUserID"] = tri.third
            }
        }
        if (!merged.containsKey("SESSDATA") || !merged.containsKey("bili_jct")) {
            val dm = j.optJSONObject("data")?.optString("message", "") ?: ""
            throw Exception(dm.ifBlank { "本次登录环境存在风险，无法获取登录凭证" })
        }
        return merged
    }

    /** 从登录成功 data.url 的 query 提取 SESSDATA/bili_jct/DedeUserID(参考实现). */
    fun extractCookiesFromUrl(url: String): Triple<String, String, String>? {
        return try {
            val q = URLDecoder.decode(url.substringAfter('?'), "UTF-8")
            fun p(k: String) = q.split("&").firstOrNull { it.startsWith("$k=") }?.substringAfter("=") ?: ""
            val s = p("SESSDATA"); val j = p("bili_jct"); val d = p("DedeUserID")
            // 仅要求 SESSDATA + bili_jct(登录必需),DedeUserID 可后续由 nav 补齐
            if (s.isEmpty() || j.isEmpty()) null else Triple(s, j, d)
        } catch (_: Exception) { null }
    }

    /** 登录态下取当前用户信息(拿 uname 等) */
    suspend fun nav(): JSONObject = get("https://api.bilibili.com/x/web-interface/nav")

    // ---------- WBI 签名(缓存 24h,参考实现) ----------
    private var imgKey = ""; private var subKey = ""; private var wbiFetchedAt = 0L
    private val WBI_TTL = 24L * 3600 * 1000

    suspend private fun fetchWbiKeys(): Boolean {
        return try {
            val j = get("https://api.bilibili.com/x/web-interface/nav")
            val wbi = j.optJSONObject("data")?.optJSONObject("wbi_img") ?: return false
            val (ik, sk) = WbiSign.imgKeys(wbi.optString("img_url", ""), wbi.optString("sub_url", ""))
            imgKey = ik; subKey = sk; wbiFetchedAt = System.currentTimeMillis(); true
        } catch (_: Exception) { false }
    }

    suspend private fun wbiGet(path: String, base: Map<String, String>, space: Boolean): JSONObject {
        if (System.currentTimeMillis() - wbiFetchedAt > WBI_TTL || imgKey.isEmpty()) fetchWbiKeys()
        val q = WbiSign.sign(HashMap<String, String>(base), imgKey, subKey)
        return get(path + "?" + q, space)
    }

    // ---------- 搜索 UP(用户) ----------
    suspend fun searchUser(keyword: String): JSONArray {
        // v1.2.0 fix: /wbi/search/type 必须带 WBI 签名(w_rid/wts)，否则被风控返回空结果
        val j = wbiGet("https://api.bilibili.com/x/web-interface/wbi/search/type",
            mapOf("search_type" to "bili_user", "keyword" to keyword), false)
        return j.optJSONObject("data")?.optJSONArray("result") ?: JSONArray()
    }

    /** 搜索视频(供"搜索范围仅限已添加UP的视频库"失败时退回) */
    suspend fun searchVideo(keyword: String): JSONArray {
        // v1.2.0 fix: /wbi/search/type 必须带 WBI 签名(w_rid/wts)，否则被风控返回空结果
        val j = wbiGet("https://api.bilibili.com/x/web-interface/wbi/search/type",
            mapOf("search_type" to "video", "keyword" to keyword), false)
        return j.optJSONObject("data")?.optJSONArray("result") ?: JSONArray()
    }

    // ---------- UP 空间信息 / 视频列表 ----------
    suspend fun spaceAccInfo(mid: Long): JSONObject =
        get("https://api.bilibili.com/x/space/acc/info?mid=$mid", space = true)

    /** 备用资料接口：/x/web-interface/card（acc/info 被风控时仍可拿到昵称头像粉丝数）。 */
    suspend fun userCard(mid: Long): JSONObject =
        get("https://api.bilibili.com/x/web-interface/card?mid=$mid", space = true)

    /** 关注/粉丝数。 */
    suspend fun relationStat(mid: Long): JSONObject =
        get("https://api.bilibili.com/x/relation/stat?mid=$mid", space = true)

    /**
     * v3.6.3：我在 B 站关注的人（每页 50）。
     * 用于「从关注里挑选导入」——不再一股脑全导进来，避免首页变成娱乐版 B 站。
     */
    suspend fun followings(vmid: String, pn: Int = 1): JSONObject =
        get("https://api.bilibili.com/x/relation/followings?vmid=$vmid&pn=$pn&ps=50&order=desc", space = true)

    suspend fun userVideos(mid: Long, page: Int = 1): JSONObject = wbiGet(
        "https://api.bilibili.com/x/space/wbi/arc/search",
        mapOf("mid" to mid.toString(), "ps" to "30", "pn" to page.toString(), "order" to "pubdate"),
        space = true)

    /** 非 WBI 的 UP 视频列表(兜底:arc/search 被 412 风控时用,只需 cookie+referer)。 */
    suspend fun userVideosNoWbi(mid: Long, page: Int = 1): JSONObject =
        get("https://api.bilibili.com/x/space/arc/list?mid=$mid&pn=$page&ps=30", space = true)

    // ---------- 分P / 播放地址 ----------
    suspend fun pagelist(bvid: String): JSONArray {
        val j = get("https://api.bilibili.com/x/player/pagelist?bvid=$bvid")
        return j.optJSONArray("data") ?: JSONArray()
    }

    /** 通过 bvid 取视频详情(标题/UP主/封面/时长/分P)。用于按 bvid 搜索。 */
    suspend fun videoView(bvid: String): JSONObject =
        get("https://api.bilibili.com/x/web-interface/view?bvid=$bvid")

    /** DASH 播放流信息(video + audio 分离,播放器合并) */
    data class StreamInfo(
        val videoUrl: String,
        val audioUrl: String,          // 空 = durl 渐进式(音视频合一),非空 = DASH 分离流
        val qualities: List<Int>,      // support_formats 里的 quality 列表
        val acceptQuality: List<Int>,  // accept_quality(可选清晰度)
        val acceptDesc: List<String>,  // accept_description(清晰度中文名)
        // v1.1.2:同一集的备用 CDN 地址。B 站把 durl 指到 mcdn/PCDN 边缘节点时，
        // 个别宽带/移动网络直接连不上（播放器停在 00:00），换 backup_url 往往就能播。
        val videoBackups: List<String> = emptyList(),
        // v1.1.3:"快速线路"。某些视频(B 站转码成可变帧率)的 durl 里 moov 索引高达数 MB
        // (实测 90 分钟教学片 moov=6.7MB / stts 108933 条)，播放器必须先下完索引才能出第一帧，
        // 弱网下要几十秒，看起来就是"永远 00:00"。DASH 是分片 fMP4，init 段只有 ~900 字节，
        // 几百 KB 就能出画面。durl 起播超时后切到这条线路。
        // 形如 "dash:视频url|音频url"；空 = 该视频没有可用 DASH。
        val dashSrc: String = ""
    )

    /**
     * 解析播放流。v0.4.1 关键修复:
     * ① 优先用 fnval=0 拿 durl(渐进式完整 MP4)——media3 ProgressiveMediaSource 完美支持,
     *    流畅不卡、不黑屏。durl 是 B 站低清晰度(≤1080P 部分)与老视频的稳定格式。
     * ② 仅当 durl 为空(部分视频只给 DASH)时才降级 fnval=16 的 DASH 分离流。
     *    (原版/上一版默认 DASH,ProgressiveMediaSource 硬播 fMP4 导致卡顿黑屏)
     */
    /** 最近一次 playurl 接口的 B 站错误码:信息(用于诊断"获取地址失败"的真实原因)。 */
    var lastApiError = ""

    /** 把 B 站业务错误码翻译成人话——播放失败时用户能看懂到底为什么。 */
    private fun humanPlayError(code: Int, msg: String): String = when (code) {
        -404 -> "视频不存在或已被删除"
        -403 -> "没有观看权限（需登录 / 大会员 / 地区限制）"
        -104 -> "登录已失效，请重新登录"
        -87007, -87008 -> "该视频为充电专属或付费内容"
        -352, -412 -> "请求过于频繁，请稍后重试"
        else -> "$code: $msg"
    }

    private suspend fun tryGet(url: String): JSONObject? = try {
        get(url)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) { null }

    /**
     * 从 DASH 轨道里挑一个最可能连通的地址。
     *
     * B 站 DASH 的 baseUrl 常被指到 mcdn.bilivideo.cn / szbdyd.com 这类 PCDN 边缘节点，
     * 部分宽带/移动网络下这些节点直接连不上（表现为播放器一直 00:00 转圈）。
     * backupUrl 里通常有 upos-* 的正式 CDN，优先用它。
     */
    /**
     * 判断一个视频地址是否落在「PCDN / 运营商地方边缘节点」。
     *
     * B 站会按请求分配节点，常见三类：
     *   ① upos-sz-*.bilivideo.com —— 正式 CDN，最稳，优先用；
     *   ② cn-jsnt-ct-01-07.bilivideo.com —— 江苏电信这类单运营商地方节点，
     *      跨网/异网时直接连不上（ExoPlayer 既不报错也不出画面）；
     *   ③ mcdn.bilivideo.cn / *.szbdyd.com / edge.mountaintoys.cn / *.pcdn.* —— PCDN 边缘，
     *      家宽环境经常不可达。
     *
     * v1.1.3：原来黑名单只写了 ③ 里的两个，漏了 mountaintoys 和 ②，结果挑出来的
     * 「最优地址」恰恰是最不可达的那个——这也是 1.1.0 「DASH 优先」全站黑屏的隐因之一。
     */
    private fun isEdgeNode(u: String): Boolean {
        if (u.isBlank()) return true
        val host = u.substringAfter("://").substringBefore('/').lowercase()
        if (host.contains("mcdn") || host.contains("szbdyd") || host.contains("mountaintoys")) return true
        if (host.contains("pcdn") || host.startsWith("edge.")) return true
        // cn-jsnt-ct-01-07 / cn-sh-ct-01 这类「地区-运营商-序号」地方节点
        if (Regex("""^cn-[a-z]+-(ct|cu|cm)-\d+""").containsMatchIn(host)) return true
        return false
    }

    /** 一条 DASH 轨道的全部候选 CDN（baseUrl + backupUrl），按可用性排序。 */
    private fun dashUrlCandidates(o: JSONObject): List<String> {
        val cands = LinkedHashSet<String>()
        o.optString("baseUrl", "").ifBlank { o.optString("base_url", "") }
            .takeIf { it.isNotBlank() }?.let { cands += it }
        (o.optJSONArray("backupUrl") ?: o.optJSONArray("backup_url"))?.let { a ->
            for (i in 0 until a.length()) {
                a.optString(i).takeIf { it.isNotBlank() }?.let { cands += it }
            }
        }
        if (cands.isEmpty()) return emptyList()
        // 依次：正式 upos CDN → 非边缘节点 → 边缘节点（保持原始顺序）
        return cands.filter { it.contains("upos-") } +
            cands.filter { !it.contains("upos-") && !isEdgeNode(it) } +
            cands.filter { !it.contains("upos-") && isEdgeNode(it) }
    }

    private fun pickDashUrl(o: JSONObject): String = dashUrlCandidates(o).firstOrNull() ?: ""

    /**
     * 从 DASH 响应里挑一条「视频+音频」组合，返回 "dash:v|a"。
     *
     * 用途：durl 的 moov 索引过大导致起播过慢时，切到分片流即时出画面。
     * 选轨规则与主流程一致——同清晰度优先、AVC 优先、取高带宽。
     */
    private fun dashSrcOf(dashD: JSONObject?, qn: Int): String {
        val dash = dashD?.optJSONObject("dash") ?: return ""
        val vlist = (0 until (dash.optJSONArray("video")?.length() ?: 0))
            .mapNotNull { i -> dash.optJSONArray("video")?.optJSONObject(i) }
        if (vlist.isEmpty()) return ""
        // v1.2.0 fix: id==qn 精确匹配在目标清晰度缺失时可能落到最低码率轨；
        // 改为「不高于目标清晰度里最高的一档」降级匹配，同级 AVC 优先。
        val candidate = if (qn > 0) {
            val notHigher = vlist.filter { it.optInt("id", 0) <= qn }
            notHigher.ifEmpty { vlist }
        } else vlist
        val bestId = candidate.maxOfOrNull { it.optInt("id", 0) } ?: 0
        val pool = candidate.filter { it.optInt("id", 0) == bestId }
        val avc = pool.filter { it.optInt("codecid", 0) == 7 }.maxByOrNull { it.optLong("bandwidth", 0) }
        val pick = avc ?: pool.maxByOrNull { it.optLong("bandwidth", 0) } ?: return ""
        val v = pickDashUrl(pick)
        if (v.isEmpty()) return ""
        val audios = mutableListOf<JSONObject>()
        dash.optJSONArray("audio")?.let { a ->
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { audios += it }
        }
        val a = audios.maxByOrNull { it.optLong("bandwidth", 0) }?.let { pickDashUrl(it) } ?: ""
        if (a.isEmpty()) return ""
        return "dash:$v|$a"
    }

    /**
     * 解析播放流。**主线与官方 BiliLite 保持一致：durl(渐进式 mp4) 优先，DASH 仅兜底。**
     *
     * v1.1.1 回滚说明：v1.1.0 曾把顺序改成「DASH 优先」，结果所有视频都停在 00:00。
     * 原因是 DASH 的 baseUrl 多为 PCDN 边缘节点，且音视频是两条独立 fMP4，
     * 与 ProgressiveMediaSource + MergingMediaSource 的组合在真机上极不稳定。
     * 官方一直用 durl，是因为一个完整 mp4 文件对播放器最友好。
     *
     * 现在的策略：
     *  ① 并发请求 durl(platform=html5，官方参数) 与 DASH(fnval=16)，与官方一致，不增加请求数；
     *  ② durl 有地址就直接播（音视频合一，最稳）；
     *  ③ durl 为空时才用 DASH，且地址优选非 PCDN 节点、backupUrl 兜底；
     *  ④ 失败时把 B 站的业务错误码翻成人话。
     */
    /** DASH 轨道列表（video / audio）。 */
    private fun dashList(dash: JSONObject?, key: String): List<JSONObject> {
        val a = dash?.optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }

    /**
     * 选视频轨：先按目标清晰度「不高于 qn 的最高档」降级，再按 AVC(7) → HEVC(12) → AV1(13)
     * 偏好取最高码率——与 PiliGlass 的 findTargetVideo/findVideoByQa 一致。
     */
    private fun pickDashVideoTrack(vlist: List<JSONObject>, qn: Int): JSONObject? {
        if (vlist.isEmpty()) return null
        val ids = vlist.map { it.optInt("id", 0) }.filter { it > 0 }.distinct().sorted()
        if (ids.isEmpty()) return vlist.maxByOrNull { it.optLong("bandwidth", 0) }
        val targetId = if (qn > 0) (ids.lastOrNull { it <= qn } ?: ids.first()) else ids.last()
        val tier = vlist.filter { it.optInt("id", 0) == targetId }
        fun best(codec: Int) = tier.filter { it.optInt("codecid", 0) == codec }
            .maxByOrNull { it.optLong("bandwidth", 0) }
        return best(7) ?: best(12) ?: best(13)
            ?: tier.maxByOrNull { it.optLong("bandwidth", 0) }
    }

    /** 选音频轨：优先 AAC（mp4a.*，Media3 最稳），取最高码率；没有则退回最高码率。 */
    private fun pickDashAudioTrack(alist: List<JSONObject>): JSONObject? {
        if (alist.isEmpty()) return null
        val aac = alist.filter {
            it.optString("codecs", "").startsWith("mp4a") || it.optInt("codecid", 0) == 0
        }
        return (aac.ifEmpty { alist }).maxByOrNull { it.optLong("bandwidth", 0) }
    }

    private fun dashHasQuality(dash: JSONObject?, qn: Int): Boolean =
        dashList(dash, "video").any { it.optInt("id", 0) == qn }

    private fun acceptHasQuality(data: JSONObject?, qn: Int): Boolean {
        val a = data?.optJSONArray("accept_quality") ?: return false
        return (0 until a.length()).any { a.optInt(it, 0) == qn }
    }

    private fun mergeDashVideo(target: JSONObject, extra: JSONObject?) {
        val extraArr = extra?.optJSONArray("video") ?: return
        val cur = target.optJSONArray("video") ?: JSONArray().also { target.put("video", it) }
        val seen = HashSet<String>()
        for (i in 0 until cur.length()) {
            val o = cur.optJSONObject(i) ?: continue
            seen.add(o.optInt("id", 0).toString() + ":" + o.optString("codecs", "") + ":" + o.optLong("bandwidth", 0))
        }
        for (i in 0 until extraArr.length()) {
            val o = extraArr.optJSONObject(i) ?: continue
            val key = o.optInt("id", 0).toString() + ":" + o.optString("codecs", "") + ":" + o.optLong("bandwidth", 0)
            if (seen.add(key)) cur.put(o)
        }
        // PiliGlass 会把补拉到的音频轨也并进来（不同清晰度可能带不同音频）
        val extraAudio = extra?.optJSONArray("audio")
        if (extraAudio != null) {
            val curAudio = target.optJSONArray("audio") ?: JSONArray().also { target.put("audio", it) }
            val seenA = HashSet<String>()
            for (i in 0 until curAudio.length()) {
                val o = curAudio.optJSONObject(i) ?: continue
                seenA.add(o.optInt("id", 0).toString() + ":" + o.optLong("bandwidth", 0))
            }
            for (i in 0 until extraAudio.length()) {
                val o = extraAudio.optJSONObject(i) ?: continue
                if (seenA.add(o.optInt("id", 0).toString() + ":" + o.optLong("bandwidth", 0))) curAudio.put(o)
            }
        }
    }

    /**
     * 解析播放流。v3.5.2：移植 PiliGlass 的取流方式——
     *  ① 先走 WBI 签名的 `/x/player/wbi/playurl`，`fnval=4048`（含 HDR / 4K / 8K /
     *     杜比音轨 / AV1 / HEVC）、`fourk=1`、`try_look=1`（免登录 1080P）、`qn=129`
     *     一次拿全清晰度，缺失清晰度再按目标 qn 补拉并合并（对应 `_supplementVideoQualities`）。
     *     PiliGlass 能播的 BV1b1XXYqEk2 正是靠 WBI + fnval=4048 + DASH 主源。
     *  ② 主源固定为 DASH（AVC 优先、AAC 音轨），durl / 旧 playurl 仅作兜底。
     *  ③ 失败时保留 B 站业务错误码，翻译成人话。
     */
    suspend fun playStream(bvid: String, cid: Long, qn: Int = 64): StreamInfo {
        ensureBuvid()
        lastApiError = ""
        var failCode = 0
        var failMsg = ""
        fun noteError(j: JSONObject?) {
            if (j == null) return
            val c = j.optInt("code", 0)
            if (c != 0 && failCode == 0) { failCode = c; failMsg = j.optString("message", "") }
        }
        fun dashOf(v: String, a: String): String =
            if (a.isNotEmpty()) "dash:$v|$a" else v

        // ---------- 并发请求两个播放地址来源 ----------
        // v3.6.1 关键修复：v3.5.2 起主源被改成 WBI DASH（video/audio 两条独立 fMP4 用
        // MergingMediaSource 合并），真机上停在「正在加载」永远不出画面；而官方稳定的
        // durl 渐进式 mp4（音视频合一、一个完整 MP4）反而只在 WBI 失败时才请求。
        // 现在与官方 BiliLite 一致：
        //   ① durl(platform=html5, fnval=0) 与 WBI DASH 并发请求，互不拖慢；
        //   ② durl 有地址就以它为主源（ProgressiveMediaSource 直接播）；
        //   ③ DASH 只作清晰度列表来源、备用线路与起播加速备选。
        val qnParam = if (qn > 0) "&qn=$qn" else ""
        val durlApi = "https://api.bilibili.com/x/player/playurl?bvid=$bvid&cid=$cid$qnParam&fnver=0&fourk=1&fnval=0&platform=html5"
        val wbiBase = mapOf(
            "bvid" to bvid,
            "cid" to cid.toString(),
            "fnval" to "4048",
            "fourk" to "1",
            "fnver" to "0",
            "try_look" to "1",
            "gaia_source" to "pre-load",
            "isGaiaAvoided" to "true",
            "web_location" to "1315873",
            "voice_balance" to "1",
        )
        var durlData: JSONObject? = null
        var wbiData: JSONObject? = null
        var wbiDash: JSONObject? = null
        coroutineScope {
            val durlJob = async { tryGet(durlApi) }
            val wbiJob = async {
                try {
                    wbiGet("https://api.bilibili.com/x/player/wbi/playurl",
                        wbiBase + ("qn" to "129"), false)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    com.bililite.core.BiliLog.w("PlayUrl", "wbi playurl 异常 bvid=$bvid: ${e.message}")
                    null
                }
            }
            val durlJ = durlJob.await()
            val wbiJ = wbiJob.await()
            noteError(durlJ); noteError(wbiJ)
            if (durlJ?.optInt("code", -1) == 0) {
                durlData = durlJ.optJSONObject("data")
            } else if (durlJ != null) {
                com.bililite.core.BiliLog.w("PlayUrl", "durl playurl 失败 bvid=$bvid code=${durlJ.optInt("code")} msg=${durlJ.optString("message")}")
            }
            if (wbiJ?.optInt("code", -1) == 0) {
                wbiData = wbiJ.optJSONObject("data")
                wbiDash = wbiData?.optJSONObject("dash")
            } else if (wbiJ != null) {
                com.bililite.core.BiliLog.w("PlayUrl", "wbi playurl 失败 bvid=$bvid code=${wbiJ.optInt("code")} msg=${wbiJ.optString("message")}")
            }
        }
        // 目标清晰度不在首批轨道里但接口声明支持 → 按该清晰度补拉一次并合并（PiliGlass 同款）
        if (wbiDash != null && qn > 0 && !dashHasQuality(wbiDash, qn) && acceptHasQuality(wbiData, qn)) {
            try {
                val j2 = wbiGet("https://api.bilibili.com/x/player/wbi/playurl",
                    wbiBase + ("qn" to qn.toString()), false)
                if (j2.optInt("code", -1) == 0) {
                    mergeDashVideo(wbiDash, j2.optJSONObject("data")?.optJSONObject("dash"))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { }
        }

        var videoUrl = ""
        var audioUrl = ""
        var usedDash = false
        val backups = LinkedHashSet<String>()
        var metaData: JSONObject? = null
        var dashMain = ""

        // ---------- DASH 候选（备用 / 快速线路 / 无 durl 时的主源） ----------
        val dashBackups = mutableListOf<String>()
        wbiDash?.let { dash ->
            val vlist = dashList(dash, "video")
            if (vlist.isNotEmpty()) {
                val vTrack = pickDashVideoTrack(vlist, qn)
                val vCands = vTrack?.let { dashUrlCandidates(it) } ?: emptyList()
                val aCands = pickDashAudioTrack(dashList(dash, "audio"))
                    ?.let { dashUrlCandidates(it) } ?: emptyList()
                val v = vCands.firstOrNull().orEmpty()
                val a = aCands.firstOrNull().orEmpty()
                if (v.isNotEmpty()) {
                    dashMain = dashOf(v, a)
                    vCands.drop(1).take(3).forEach { alt -> dashBackups.add(dashOf(alt, a)) }
                    aCands.drop(1).take(3).forEach { alt -> dashBackups.add(dashOf(v, alt)) }
                }
            }
        }

        // ---------- 主源：durl 渐进式 MP4（音视频合一，最稳） ----------
        val durlCands = LinkedHashSet<String>()
        durlData?.let { d ->
            val o = d.optJSONArray("durl")?.optJSONObject(0)
            o?.optString("url", "")?.takeIf { it.isNotBlank() }?.let { durlCands += it }
            o?.optJSONArray("backup_url")?.let { a ->
                for (i in 0 until a.length()) {
                    a.optString(i, "").takeIf { it.isNotBlank() }?.let { durlCands += it }
                }
            }
        }
        // 正式 CDN 排在 PCDN/边缘节点前；主地址保留原顺序里的首个非边缘节点
        val orderedDurl = durlCands.filter { !isEdgeNode(it) } + durlCands.filter { isEdgeNode(it) }
        if (orderedDurl.isNotEmpty()) {
            videoUrl = orderedDurl.first()
            audioUrl = ""
            usedDash = false
            orderedDurl.drop(1).take(3).forEach { backups.add(it) }
            metaData = durlData ?: wbiData
        } else if (dashMain.isNotEmpty()) {
            // durl 为空（部分新视频/互动视频只给 DASH）才退回 DASH 主源
            val body = dashMain.removePrefix("dash:")
            val parts = body.split("|")
            videoUrl = parts.getOrNull(0).orEmpty()
            audioUrl = parts.getOrNull(1).orEmpty()
            usedDash = true
            backups.add(dashMain)
            dashBackups.forEach { backups.add(it) }
            metaData = wbiData
        }

        // ---------- 兜底：旧 fnval=16 接口（WBI 与 html5 durl 都空时） ----------
        if (videoUrl.isEmpty()) {
            val base = "https://api.bilibili.com/x/player/playurl?bvid=$bvid&cid=$cid$qnParam&fnver=0&fourk=1"
            val dashJ = tryGet("$base&fnval=16")
            noteError(dashJ)
            val data = dashJ?.optJSONObject("data")
            val dash = data?.optJSONObject("dash")
            val vlist = dashList(dash, "video")
            if (vlist.isNotEmpty()) {
                val vTrack = pickDashVideoTrack(vlist, qn)
                val vCands = vTrack?.let { dashUrlCandidates(it) } ?: emptyList()
                val aCands = pickDashAudioTrack(dashList(dash, "audio"))
                    ?.let { dashUrlCandidates(it) } ?: emptyList()
                val v = vCands.firstOrNull().orEmpty()
                val a = aCands.firstOrNull().orEmpty()
                if (v.isNotEmpty()) {
                    videoUrl = v; audioUrl = a; usedDash = true
                    dashMain = dashOf(v, a)
                    backups.add(dashMain)
                    vCands.drop(1).take(3).forEach { alt -> backups.add(dashOf(alt, a)) }
                    aCands.drop(1).take(3).forEach { alt -> backups.add(dashOf(v, alt)) }
                }
            }
            val durlObj = data?.optJSONArray("durl")?.optJSONObject(0)
            val durlUrl = durlObj?.optString("url", "").orEmpty()
            if (videoUrl.isEmpty() && durlUrl.isNotBlank()) {
                videoUrl = durlUrl; audioUrl = ""; usedDash = false
                durlObj?.optJSONArray("backup_url")?.let { a ->
                    for (i in 0 until a.length()) {
                        val u = a.optString(i, "")
                        if (u.isNotBlank() && u != durlUrl) backups.add(u)
                        if (backups.size >= 6) break
                    }
                }
            }
            if (metaData == null) metaData = data ?: wbiData
        }

        if (videoUrl.isEmpty()) {
            lastApiError = if (failCode != 0) humanPlayError(failCode, failMsg)
                            else "接口返回空地址（可能被风控，请稍后重试）"
            com.bililite.core.BiliLog.e("PlayUrl", "获取播放地址失败 bvid=$bvid cid=$cid qn=$qn → $lastApiError")
        } else {
            com.bililite.core.BiliLog.i("PlayUrl", "获取播放地址成功 bvid=$bvid cid=$cid qn=$qn " +
                "类型=${if (usedDash) "DASH" else "durl渐进式"} 备用=${backups.size}条 dash备选=${dashMain.isNotBlank()}")
        }

        // 清晰度列表：WBI 的 accept_quality/support_formats 优先
        fun parseQ(src: JSONObject?): List<Int> = src?.optJSONArray("accept_quality")?.let { a ->
            (0 until a.length()).map { i -> a.optInt(i) }
        } ?: emptyList()
        fun parseDesc(src: JSONObject?): List<String> = src?.optJSONArray("accept_description")?.let { a ->
            (0 until a.length()).map { i -> a.optString(i) }
        } ?: emptyList()
        val acceptQuality = parseQ(metaData).ifEmpty { parseQ(wbiData) }
        val acceptDesc = parseDesc(metaData).ifEmpty { parseDesc(wbiData) }
        val qualities = metaData?.optJSONArray("support_formats")?.let { a ->
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.optInt("quality", 0) }
        } ?: emptyList()
        val dashSrc = if (usedDash) {
            if (audioUrl.isNotEmpty()) "dash:$videoUrl|$audioUrl" else ""
        } else dashMain
        return StreamInfo(videoUrl, audioUrl, qualities, acceptQuality, acceptDesc, backups.toList(),
            dashSrc = dashSrc)
    }

    /** 兼容旧调用:返回 "dash:video|audio"(无音频时只返回 video url)。 */
    suspend fun playUrl(bvid: String, cid: Long, qn: Int = 64): String {
        val s = playStream(bvid, cid, qn)
        return when {
            s.videoUrl.isEmpty() -> ""
            s.audioUrl.isNotEmpty() -> "dash:${s.videoUrl}|${s.audioUrl}"
            else -> s.videoUrl
        }
    }

    /** B 站字幕轨道信息。 */
    data class SubtitleTrack(
        val lan: String,          // 如 "zh-CN" / "ai-zh"
        val lanDoc: String,       // 如 "中文(中国)" / "中文(自动生成)"
        val subtitleUrl: String,  // 优先 subtitle_url(明文);缺则 subtitle_url_v2
        val aiType: Int           // 0=人工,1=AI 生成
    )

    /** B 站 CC 字幕轨道列表。返回可能为空列表(视频无字幕)。
     *  v0.4.6 修复:
     *  ① subtitle_url 是明文地址(//aisubtitle.hdslb.com/...),subtitle_url_v2 是加密串
     *     (//subtitle.bilibili.com/... 无法解析)。之前优先取 v2 导致字幕必然下载失败。
     *     现在优先 subtitle_url,v2 仅作兜底。
     *  ② /x/player/wbi/v2 的 WBI 签名必须带 aid(仅 bvid+cid 会被风控拒,返回空字幕)。
     *  ③ 协程取消(CancellationException)不当作错误记录。 */
    suspend fun subtitleTracks(bvid: String, cid: Long): List<SubtitleTrack> {
        ensureBuvid()
        val raw: JSONArray = try {
            val aid = aidOf(bvid)
            val j = wbiGet("https://api.bilibili.com/x/player/wbi/v2",
                mapOf("aid" to aid.toString(), "bvid" to bvid, "cid" to cid.toString(),
                      "platform" to "web", "web_location" to "1550101"), false)
            val code = j.optInt("code", 0)
            if (code != 0) {
                com.bililite.core.BiliLog.e("Subtitle", "wbi/v2 返回错误 code=$code msg=${j.optString("message")} bvid=$bvid")
                JSONArray()
            } else {
                j.optJSONObject("data")?.optJSONObject("subtitle")?.optJSONArray("subtitles")
                    ?: JSONArray()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            com.bililite.core.BiliLog.e("Subtitle", "wbi/v2 请求失败 bvid=$bvid: ${e.message}", e)
            try {
                // 兜底:旧接口(登录用户可返回字幕)
                val j2 = get("https://api.bilibili.com/x/player/v2?bvid=$bvid&cid=$cid")
                j2.optJSONObject("data")?.optJSONObject("subtitle")?.optJSONArray("subtitles")
                    ?: JSONArray()
            } catch (e2: kotlinx.coroutines.CancellationException) {
                throw e2
            } catch (e2: Exception) {
                com.bililite.core.BiliLog.e("Subtitle", "v2 兜底也失败 bvid=$bvid: ${e2.message}", e2)
                JSONArray()
            }
        }
        val tracks = (0 until raw.length()).mapNotNull { i ->
            val o = raw.optJSONObject(i) ?: return@mapNotNull null
            // v0.4.6: 优先明文 subtitle_url;subtitle_url_v2 是加密串,仅作兜底
            val url = o.optString("subtitle_url", "").ifBlank { o.optString("subtitle_url_v2", "") }
            if (url.isBlank()) return@mapNotNull null
            SubtitleTrack(
                lan = o.optString("lan", ""),
                lanDoc = o.optString("lan_doc", ""),
                subtitleUrl = url,
                aiType = o.optInt("ai_type", if (o.optString("lan", "").startsWith("ai-")) 1 else 0))
        }
        com.bililite.core.BiliLog.i("Subtitle", "bvid=$bvid cid=$cid 字幕轨道 ${tracks.size} 条: " +
            tracks.joinToString(" | ") { "${it.lanDoc}(${it.lan})${if (it.aiType == 1) "[AI]" else ""}" })
        return tracks
    }

    /** bvid → aid 缓存(view 接口)。wbi/v2 签名必需,失败返回 0(仍可尝试)。 */
    private var aidCache = mutableMapOf<String, Long>()
    private suspend fun aidOf(bvid: String): Long {
        aidCache[bvid]?.let { return it }
        return try {
            val j = get("https://api.bilibili.com/x/web-interface/view?bvid=$bvid")
            val aid = j.optJSONObject("data")?.optLong("aid", 0L) ?: 0L
            aidCache[bvid] = aid
            aid
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            com.bililite.core.BiliLog.e("Subtitle", "获取 aid 失败 bvid=$bvid: ${e.message}")
            0L
        }
    }

    /** 下载字幕 json 原文(B 站字幕是私有 json 格式,由调用方转 cue)。
     *  v0.4.5: 带完整 cookie(buvid3+登录)与 Origin,否则部分字幕地址被 CDN 拒(403)。 */
    suspend fun downloadText(url: String): String {
        val full = if (url.startsWith("//")) "https:$url" else if (url.startsWith("http")) url else "https:$url"
        return withContext(Dispatchers.IO) {
            val conn = URL(full).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Referer", "https://www.bilibili.com/")
            conn.setRequestProperty("Origin", "https://www.bilibili.com")
            val fc = fullCookie()
            if (fc.isNotEmpty()) conn.setRequestProperty("Cookie", fc)
            conn.connectTimeout = 8000; conn.readTimeout = 15000
            val code = conn.responseCode
            if (code !in 200..299) throw Exception("HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        }
    }

    /** 下载视频流到本地文件(离线缓存)。返回是否成功。 */
    suspend fun downloadToFile(url: String, dest: java.io.File): Boolean = withContext(Dispatchers.IO) {
        try {
            val full = if (url.startsWith("//")) "https:$url" else if (url.startsWith("http")) url else "https:$url"
            val conn = URL(full).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Referer", "https://www.bilibili.com/")
            conn.connectTimeout = 10000; conn.readTimeout = 60000
            conn.inputStream.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.length() > 0
        } catch (_: Exception) { false }
    }

    /** 带进度的视频流下载(离线缓存进度反馈)。onProgress(doneBytes, totalBytes)。 */
    suspend fun downloadToFileProgress(url: String, dest: java.io.File, onProgress: (Long, Long) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val full = if (url.startsWith("//")) "https:$url" else if (url.startsWith("http")) url else "https:$url"
                val conn = URL(full).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("User-Agent", UA)
                conn.setRequestProperty("Referer", "https://www.bilibili.com/")
                conn.connectTimeout = 10000; conn.readTimeout = 120000
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    dest.outputStream().use { output ->
                        val buf = ByteArray(8192)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            onProgress(done, total)
                        }
                    }
                }
                dest.length() > 0
            } catch (_: Exception) { false }
        }

    // ---------- UP 主合集(seasons)与系列(series) ----------
    /** 直连 + WBI 兜底。
     *  v1.1.2:合集/系列这几个 web-space 接口**官方网页端是直连的**，不签名、不带 dm_* 指纹。
     *  之前一律走 wbiGet（会附加假的 dm_img_* 浏览器指纹），在登录态/部分网络下更容易被判风控，
     *  返回 -352 后异常被上层吞掉，界面只剩「合集内容为空」。
     *  现在先按官方方式直连（带上 mid 的 Referer），只有直连失败才退回 WBI 签名。 */
    private suspend fun plainOrWbi(path: String, params: Map<String, String>, mid: String = ""): JSONObject {
        val q = params.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        val ref = if (mid.isNotBlank()) "https://space.bilibili.com/$mid" else "https://space.bilibili.com/"
        var firstErr: Exception? = null
        try {
            val j = get("$path?$q", space = true, referer = ref)
            if (j.optInt("code", -1) == 0) return j
            firstErr = Exception("接口返回 ${j.optInt("code")} ${j.optString("message", "")}".trim())
            com.bililite.core.BiliLog.w("Season", "直连失败(${j.optInt("code")})，改用 WBI 重试: $path")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            firstErr = e
            com.bililite.core.BiliLog.w("Season", "直连异常(${e.message})，改用 WBI 重试: $path")
        }
        return try {
            wbiGet(path, params, space = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw firstErr ?: e
        }
    }

    /** UP 主的合集/系列列表。 */
    suspend fun seasonsSeriesList(mid: Long, pageNum: Int = 1): JSONObject =
        plainOrWbi("https://api.bilibili.com/x/polymer/web-space/seasons_series_list",
            mapOf("mid" to mid.toString(), "page_num" to pageNum.toString(), "page_size" to "20"),
            mid.toString())

    /** 某个合集(season)内的视频列表(分页)。
     *  v1.1.2:补 mid 参数——官方 web 端请求里带 mid，缺了它在部分账号/网络下会返回空。 */
    suspend fun seasonArchivesList(seasonId: Long, mid: String = "", pageNum: Int = 1): JSONObject {
        val p = LinkedHashMap<String, String>()
        if (mid.isNotBlank()) p["mid"] = mid
        p["season_id"] = seasonId.toString()
        p["page_num"] = pageNum.toString()
        p["page_size"] = "30"
        p["sort_reverse"] = "false"
        return plainOrWbi("https://api.bilibili.com/x/polymer/web-space/seasons_archives_list", p, mid)
    }

    /** 某个系列(series)内的视频列表(分页)。
     *  v1.1.2:系列接口**必须**带 mid（B 站按「谁的空间下的系列」鉴权），漏了直接空列表。 */
    suspend fun seriesArchivesList(seriesId: Long, mid: String = "", pageNum: Int = 1): JSONObject {
        val p = LinkedHashMap<String, String>()
        if (mid.isNotBlank()) p["mid"] = mid
        p["series_id"] = seriesId.toString()
        p["pn"] = pageNum.toString()
        p["ps"] = "30"
        p["sort_reverse"] = "false"
        return plainOrWbi("https://api.bilibili.com/x/series/archives", p, mid)
    }

    // ---------- 云端收藏夹(B 站账号收藏夹) ----------
    /** 当前登录用户的收藏夹列表(含默认收藏夹)。
     *  注意:/x/v3/fav 系列接口现在需要 wbi 签名,否则被风控(code=-352)。 */
    suspend fun favFolders(): JSONObject {
        // v1.1.0 fix：收藏夹接口对 up_mid 极敏感，传空串会直接返回 code=-400「请求错误」。
        // 旧版本只依赖登录时写下的 dedeUserId，一旦它为空（旧数据 / 换登录方式），收藏夹必然打不开。
        // 这里先用 nav 接口把 mid 补回来，并回填到内存，后续请求就不用再问一次。
        var mid = dedeUserId
        if (mid.isBlank()) {
            mid = try { nav().optJSONObject("data")?.optString("mid", "") ?: "" } catch (_: Exception) { "" }
            if (mid.isNotBlank()) {
                dedeUserId = mid
                com.bililite.core.BiliLog.i("Fav", "dedeUserId 为空，已从 nav 回填 mid=$mid")
            }
        }
        if (mid.isBlank()) throw Exception("登录信息不完整（缺少账号 ID），请在「我的」重新登录")
        return wbiGet("https://api.bilibili.com/x/v3/fav/folder/created/list-all",
            mapOf("up_mid" to mid), false)
    }

    /** 某个收藏夹内的视频列表(分页,按收藏时间倒序)。 */
    suspend fun favResourceList(mediaId: Long, pn: Int = 1): JSONObject =
        wbiGet("https://api.bilibili.com/x/v3/fav/resource/list",
            mapOf("media_id" to mediaId.toString(), "pn" to pn.toString(), "ps" to "20",
                  "keyword" to "", "order" to "mtime", "type" to "0", "tid" to "0",
                  "platform" to "web"), false)

    // ---------- v2.5: 弹幕 / 评论 / 推荐 / 每周必看 ----------
    /**
     * v3.5.2：PiliGlass 同款 gRPC 分段弹幕。
     *
     * 按 6 分钟一段请求 `DmSegMobile`（oid=cid, type=1, segmentIndex），
     * 解析 DanmakuElem（progress 毫秒、mode、color、midHash、content）。
     * UP 主判定用 mid 的 CRC32 十六进制与 midHash 比较（与 PiliGlass 一致）。
     * 任一段失败/为空时回退旧的 XML 弹幕接口，保证画面不会没弹幕。
     */
    suspend fun danmakuItems(cid: Long, upMid: String, durationSec: Int = 0): List<DanmakuItem> {
        if (cid <= 0L) return emptyList()
        val total = if (durationSec > 0) ((durationSec + 359) / 360).coerceIn(1, 60) else 12
        val upHash = DanmakuGrpc.crc32Hex(upMid)
        val acc = ArrayList<DanmakuItem>(512)
        fun add(res: Pair<List<GrpcDanmaku>, Int>?) {
            res?.first?.forEach { e ->
                acc.add(
                    DanmakuItem(
                        timeSec = (e.progressMs / 1000).coerceAtLeast(0),
                        text = e.content,
                        uid = e.midHash,
                        isUp = upHash.isNotEmpty() && e.midHash.equals(upHash, ignoreCase = true),
                        color = e.color and 0xFFFFFF,
                        mode = e.mode,
                    )
                )
            }
        }
        val first = runCatching { danmakuGrpcSegment(cid, 1) }.getOrNull()
        if (first != null) {
            add(first)
            val rest = (2..total).toList().chunked(4)
            for (chunk in rest) {
                val res = coroutineScope {
                    chunk.map { seg ->
                        async(Dispatchers.IO) {
                            runCatching { danmakuGrpcSegment(cid, seg) }.getOrNull()
                        }
                    }.awaitAll()
                }
                res.forEach { add(it) }
            }
            if (acc.isNotEmpty()) return acc.sortedBy { it.timeSec }
        }
        return runCatching { DanmakuParser.parse(danmakuXml(cid), upMid) }.getOrDefault(emptyList())
    }

    /** 单段 gRPC 弹幕请求。失败返回 null，由 [danmakuItems] 决定回退。 */
    suspend fun danmakuGrpcSegment(cid: Long, segmentIndex: Int): Pair<List<GrpcDanmaku>, Int>? =
        withContext(Dispatchers.IO) {
            ensureLoggedIn()
            val conn = URL("https://app.bilibili.com/bilibili.community.service.dm.v1.DM/DmSegMobile")
                .openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 8000
                conn.readTimeout = 12000
                conn.setRequestProperty("Content-Type", "application/grpc")
                conn.setRequestProperty("TE", "trailers")
                conn.setRequestProperty("Grpc-Encoding", "gzip")
                conn.setRequestProperty("Grpc-Accept-Encoding", "gzip")
                conn.setRequestProperty("User-Agent", UA)
                conn.setRequestProperty("Referer", "https://www.bilibili.com/")
                conn.setRequestProperty("Origin", "https://www.bilibili.com")
                val fc = fullCookie()
                if (fc.isNotEmpty()) conn.setRequestProperty("Cookie", fc)
                conn.outputStream.use { it.write(DanmakuGrpc.encodeRequest(cid, segmentIndex)) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    com.bililite.core.BiliLog.w("Danmaku", "gRPC HTTP $code cid=$cid seg=$segmentIndex")
                    return@withContext null
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                val parsed = DanmakuGrpc.parseReply(bytes)
                if (parsed == null) {
                    com.bililite.core.BiliLog.w("Danmaku", "gRPC 解析失败 cid=$cid seg=$segmentIndex len=${bytes.size}")
                }
                parsed
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.bililite.core.BiliLog.w("Danmaku", "gRPC 请求失败 cid=$cid seg=$segmentIndex: ${e.message}")
                null
            } finally {
                try { conn.disconnect() } catch (_: Exception) { }
            }
        }

    /**
     * 弹幕列表（XML 协议）。
     *
     * B 站 list.so 会按 `Content-Encoding: deflate` 返回**裸 deflate 流**，
     * 而 HttpURLConnection 只自动解 gzip、不解 deflate，直接按字符串读会得到乱码。
     * 这里按响应头解压；个别节点不给编码头却仍压缩，所以再用「能不能看到 <d 」兜底判定一次。
     */
    suspend fun danmakuXml(cid: Long): String = withContext(Dispatchers.IO) {
        ensureLoggedIn()
        // v3.2.0 修复：弹幕一直「加载失败」的根因是 B 站 list.so 返回**裸 deflate**，
        // 而 InflaterInputStream 默认按 zlib 头解，直接抛 incorrect header check。
        // 现在按魔数判定，gzip / zlib / 裸 deflate 都能解；list.so 不给 XML 时再退 comment.bilibili.com。
        val primary = runCatching {
            fetchDanmaku("https://api.bilibili.com/x/v1/dm/list.so?oid=$cid")
        }.getOrNull().orEmpty()
        if (primary.contains("<d ") || primary.contains("<i>")) return@withContext primary
        val fallback = runCatching {
            fetchDanmaku("https://comment.bilibili.com/$cid.xml")
        }.getOrNull().orEmpty()
        if (fallback.contains("<d ") || fallback.contains("<i>")) return@withContext fallback
        if (primary.isNotBlank()) primary else fallback
    }

    /** 单次弹幕请求 + 解压。Referer/Cookie 与网页端一致，避免被风控挡成空体。 */
    private fun fetchDanmaku(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.setRequestProperty("User-Agent", UA)
        conn.setRequestProperty("Referer", "https://www.bilibili.com/")
        // 主动声明不压缩：能拿到明文就少一层解压风险；节点若仍然压缩，decodeBody 兜底。
        conn.setRequestProperty("Accept-Encoding", "identity")
        conn.connectTimeout = 8000
        conn.readTimeout = 12000
        val fc = fullCookie()
        if (fc.isNotEmpty()) conn.setRequestProperty("Cookie", fc)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw Exception("HTTP $code")
            val bytes = conn.inputStream.use { it.readBytes() }
            return decodeDanmakuBody(bytes, conn.contentEncoding)
        } finally {
            try { conn.disconnect() } catch (_: Exception) { }
        }
    }

    /**
     * 按魔数解码响应体：明文 XML / gzip（1f 8b）/ zlib（78 xx）/ 裸 deflate。
     *
     * B 站 list.so 在多数节点上返回的是 **raw deflate**（没有 zlib 头），
     * `InflaterInputStream(stream)` 默认按 zlib 解，会抛 `incorrect header check`，
     * 弹幕于是整片加载失败。这里先用 Inflater(true) 走裸流，再退 zlib。
     */
    private fun decodeDanmakuBody(bytes: ByteArray, encoding: String?): String {
        if (bytes.isEmpty()) return ""
        val head = String(bytes, 0, minOf(bytes.size, 64), Charsets.ISO_8859_1).trimStart()
        if (head.startsWith("<?xml") || head.startsWith("<i>") || head.contains("<d ")) {
            return String(bytes, Charsets.UTF_8)
        }
        val enc = encoding?.lowercase(Locale.US).orEmpty()
        val isGzip = bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()
        if (isGzip || enc.contains("gzip")) {
            runCatching {
                java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(bytes))
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull()?.let { return it }
        }
        val zlib = bytes.size >= 2 && (bytes[0].toInt() and 0x0F) == 8 &&
            (((bytes[0].toInt() and 0xFF) shl 8) + (bytes[1].toInt() and 0xFF)) % 31 == 0
        if (zlib) {
            runCatching {
                java.util.zip.InflaterInputStream(java.io.ByteArrayInputStream(bytes))
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull()?.let { return it }
        }
        runCatching {
            java.util.zip.InflaterInputStream(
                java.io.ByteArrayInputStream(bytes), java.util.zip.Inflater(true)
            ).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()?.let { return it }
        return String(bytes, Charsets.UTF_8)
    }

    /**
     * 视频评论。未登录也能读公开评论；sort=2 按热度、sort=0 按时间。
     * 风控时会返回 code=-352，交给上层提示而不是当成"没有评论"。
     *
     * v2.5：旧版 /x/v2/reply 在部分网络下会被下线或直接 -404，
     * 第一页失败时退回 /x/v2/reply/main（结构一致，都是 data.replies）。
     * 只在第一页回退——main 的分页是游标不是页码，混用会让翻页错乱。
     */
    suspend fun videoReplies(aid: Long, pn: Int = 1, sort: Int = 2): JSONObject {
        val primary = get("https://api.bilibili.com/x/v2/reply?type=1&oid=$aid&sort=$sort&pn=$pn&ps=20&nohot=0")
        if (primary.optInt("code", -1) == 0 || pn > 1) return primary
        val fallback = runCatching {
            get("https://api.bilibili.com/x/v2/reply/main?type=1&oid=$aid&mode=" +
                (if (sort == 2) "3" else "2") + "&next=0&ps=20")
        }.getOrNull()
        return if (fallback != null && fallback.optInt("code", -1) == 0) fallback else primary
    }

    /**
     * v3.6.3：楼中楼回复分页。旧版只在评论里带前 3 条预览，点「共 N 条回复」没有任何反应
     * （用户反馈「回复点不开」）。这里补上 B 站官方的楼中楼接口：
     *   /x/v2/reply/reply?type=1&oid=<aid>&root=<根评论 rpid>&pn=<页>&ps=20
     * 返回结构与主评论一致（data.replies），data.page.count 是总回复数。
     */
    suspend fun replyThread(aid: Long, root: Long, pn: Int = 1, ps: Int = 20): JSONObject =
        get("https://api.bilibili.com/x/v2/reply/reply?type=1&oid=$aid&root=$root&pn=$pn&ps=$ps")

    /** 首页个性化推荐（游客也有，登录后更准）。返回 data.item[]。 */
    suspend fun recommendFeed(ps: Int = 12, freshIdx: Int = 1): JSONArray {
        val j = wbiGet("https://api.bilibili.com/x/web-interface/wbi/index/top/feed/rcmd",
            mapOf("ps" to ps.toString(), "fresh_type" to "4", "feed_version" to "V8",
                "fresh_idx" to freshIdx.toString(), "fresh_idx_1h" to freshIdx.toString(),
                "brush" to freshIdx.toString(), "homepage_ver" to "1", "screen" to "1"),
            space = false)
        return j.optJSONObject("data")?.optJSONArray("item") ?: JSONArray()
    }

    /** 每周必看：期号列表（最新一期在最前）。 */
    suspend fun weeklySeriesList(): JSONArray =
        runCatching { get("https://api.bilibili.com/x/web-interface/popular/series/list") }
            .getOrNull()?.optJSONObject("data")?.optJSONArray("list") ?: JSONArray()

    /** 每周必看：某一期的视频列表。 */
    suspend fun weeklySeriesOne(number: Int): JSONArray =
        runCatching { get("https://api.bilibili.com/x/web-interface/popular/series/one?number=$number") }
            .getOrNull()?.optJSONObject("data")?.optJSONArray("archives") ?: JSONArray()

    /** 插件系统 network.* 用:通用 GET(自动带登录态 cookie + Referer/UA)。仅允许 https。 */
    suspend fun publicGet(url: String): JSONObject =
        if (url.startsWith("https://")) get(url, space = false)
        else throw Exception("仅支持 https 请求")

    /** 插件 system/network 用:通用 POST x-www-form-urlencoded(带登录态)。 */
    suspend fun publicPost(url: String, fields: Map<String, String>): JSONObject =
        withContext(Dispatchers.IO) {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            conn.setRequestProperty("Referer", "https://www.bilibili.com/")
            conn.setRequestProperty("Origin", "https://www.bilibili.com")
            val fc = fullCookie()
            if (fc.isNotEmpty()) conn.setRequestProperty("Cookie", fc)
            conn.connectTimeout = 10000; conn.readTimeout = 15000
            val body = fields.entries.joinToString("&") { (k, v) ->
                URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
            }
            conn.outputStream.use { it.write(body.toByteArray()) }
            val resp = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            try { conn.disconnect() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
            resp
        }
}
