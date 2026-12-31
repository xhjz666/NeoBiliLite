package com.bililite.ui

import com.bililite.app.BILICARD
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bililite.core.BiliApi
import com.bililite.core.LoginSession
import com.bililite.plugin.PluginRuntime
import com.bililite.core.C
import com.bililite.core.Teak
import com.bililite.core.TeakCard
import com.bililite.core.TeakChip
import com.bililite.core.TeakIconBubble
import com.bililite.core.TeakPageHeader
import com.bililite.core.TeakPrimaryButton
import com.bililite.core.TeakSectionTitle
import com.bililite.core.TeakSegmented
import com.bililite.core.teakClickable
import com.bililite.core.BiliTheme
import com.bililite.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext
import com.bililite.core.TeakDialog
import com.bililite.core.TeakHeadTitle
import com.bililite.core.TeakBackChip
import com.bililite.core.TeakLoading
import com.bililite.core.TeakTextField
import com.bililite.core.teakEnter

// ---------- ViewModel ----------
class BiliViewModel(private val db: BiliDb, private val ctx: Context) : ViewModel() {
    val api = BiliApi(ctx).apply {
        assignCookie(LoginSession.cookieString(ctx))
        dedeUserId = LoginSession.dedeUserId(ctx)
    }
    /**
     * v1.0.0 fix（启动闪退根因）：
     * `var guest by mutableStateOf(false)` 的委托字段按【声明顺序】初始化，
     * 而 init 块里的 loadProfile() 会读 guest。当 guest 声明在 init 之后（原来在第 318 行）时，
     * 构造期读到的是未初始化的委托 → NullPointerException("$this$getValue is null")
     * → 整个 BiliViewModel 构造失败 → 开屏结束进入主界面那一帧直接崩溃。
     *
     * 现在把状态放到构造器最前面，并额外用一个普通 Boolean 供构造期读取（不依赖委托），
     * 任何初始化顺序下都不会再 NPE。
     */
    @Volatile private var guestFlag = false
    var guest by mutableStateOf(false)
        private set
    private fun setGuestState(v: Boolean) { guestFlag = v; guest = v }
    // v0.4.1 离线缓存状态(必须在 init 块之前声明,否则 loadCached() 访问未初始化委托导致闪退)
    data class CachedVideo(val bvid: String, val cid: Long, val title: String, val partTitle: String, val path: String, val size: Long)
    enum class CacheStatus { QUEUED, DOWNLOADING, FAILED }
    data class CacheTask(
        val id: Long, val bvid: String, val requestedCid: Long, val title: String,
        val partTitle: String, val qn: Int, val cid: Long = requestedCid,
        val status: CacheStatus = CacheStatus.QUEUED, val done: Long = 0, val total: Long = 0,
        val error: String = ""
    ) {
        val progress: Int get() = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
        fun matches(bvid: String, cid: Long) = this.bvid == bvid && (this.cid == cid || requestedCid == cid)
    }
    var cachedVideos by mutableStateOf<List<CachedVideo>>(emptyList()); private set
    var cacheTasks by mutableStateOf<List<CacheTask>>(emptyList()); private set
    var caching by mutableStateOf(false); private set
    var cacheMsg by mutableStateOf(""); private set
    private var cacheQueueRunner: kotlinx.coroutines.Job? = null
    private var cacheHintJob: kotlinx.coroutines.Job? = null
    private var nextCacheTaskId = 0L
    private val deletingCachePaths = mutableSetOf<String>()
    var ups by mutableStateOf<List<Up>>(emptyList()); private set
    var vids by mutableStateOf<List<Video>>(emptyList()); private set
    var feedVids by mutableStateOf<List<Video>>(emptyList()); private set  // 首页稳定随机顺序
    var favs by mutableStateOf<List<Video>>(emptyList()); private set        // 收藏列表
    var history by mutableStateOf<List<Watch>>(emptyList()); private set      // 播放历史
    var syncing by mutableStateOf(false); private set
    // 首页 UI 状态(提升到 VM,退出播放后保留排序/搜索/筛选)
    var homeSortMode by mutableStateOf(0)                 // 0 综合 1 播放量 2 按时间
    var homeKeyword by mutableStateOf("")                 // 已提交搜索词
    var homeBvidMode by mutableStateOf(false)             // 是否在 bvid 结果页
    var homeFilterMids by mutableStateOf<Set<String>>(emptySet())  // UP 筛选
    var watchFilter by mutableStateOf(0)                  // v0.3.1: 0 全部 1 未看 2 已看
    var msg by mutableStateOf(""); private set
    var uname by mutableStateOf(LoginSession.uname(ctx)); private set
    var face by mutableStateOf(LoginSession.face(ctx)); private set
    var sign by mutableStateOf(LoginSession.sign(ctx)); private set

    /** 拉取真实用户资料(头像/用户名/签名),失败时用缓存 */
    fun loadProfile() {
        if (guestFlag) return           // v1.0.0: 构造期安全读取（guest 委托此时可能尚未初始化）
        if (uname.isNotBlank()) return  // 已有缓存,不再重复请求
        viewModelScope.launch {
            try {
                val nav = withContext(Dispatchers.IO) { api.nav().optJSONObject("data") }
                if (nav != null) {
                    val n = nav.optString("uname", "")
                    if (n.isNotEmpty()) {
                        val f = nav.optString("face", "")
                        val s = nav.optString("sign", "")
                        LoginSession.setProfile(ctx, n, f, s)
                        uname = n; face = f; sign = s
                    }
                }
            } catch (_: Exception) { /* 无网时保持缓存 */ }
        }
    }

    init {
        viewModelScope.launch {
            try {
                reload()
                history = withContext(Dispatchers.IO) { db.watchDao().history() }
                // v2.8.0: 截图记录随启动加载（播放器分栏与「我的 → 截图」共用）
                try { screenshots = withContext(Dispatchers.IO) { db.screenshotDao().all() } } catch (_: Exception) {}
            } catch (_: Exception) { /* 数据库异常不崩主界面 */ }
            // 启动自动检查 UP 更新
            if (ups.isNotEmpty()) checkUpdates()
        }
        loadProfile()
        cleanInterruptedDownloads()
        loadCached()
    }

    /** v0.4.6: 登出→重登后重置登录态并重载数据(避免复用旧账号的 cookie 与列表) */
    fun rebind() {
        api.assignCookie(LoginSession.cookieString(ctx))
        api.dedeUserId = LoginSession.dedeUserId(ctx)
        uname = LoginSession.uname(ctx)
        face = LoginSession.face(ctx)
        sign = LoginSession.sign(ctx)
        ups = emptyList(); vids = emptyList(); feedVids = emptyList()
        favs = emptyList(); history = emptyList(); bookmarks = emptyList()
        watchedIds = emptySet()
        lastFeedIds = emptySet()
        viewModelScope.launch {
            try {
                reload()
                history = withContext(Dispatchers.IO) { db.watchDao().history() }
            } catch (_: Exception) {
                com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)")
            }
            loadProfile()
        }
    }

    suspend fun reload() {
        val u = withContext(Dispatchers.IO) { db.upDao().all() }
        ups = u
        val v = if (u.isEmpty()) emptyList()
                else withContext(Dispatchers.IO) { db.videoDao().byUps(u.map { it.id }) }
        vids = v
        // 稳定随机顺序:仅当视频集合真正变化时才重新打乱(切 tab/回首页/重载不重排,
        // 这是"退出播放回到原位置"的前提)
        val newIds = v.map { it.id }.toHashSet()
        if (newIds != lastFeedIds) {
            feedVids = v.shuffled()
            lastFeedIds = newIds
        }
        // 同步收藏列表
        favs = withContext(Dispatchers.IO) { db.videoDao().favorites() }
        // 同步书签列表(持久化,App 启动即加载)
        bookmarks = withContext(Dispatchers.IO) { db.bookmarkDao().all() }
        // v0.3.1: 同步已看标记
        refreshWatched()
    }

    /** 上次 feed 的视频 id 集合(用于判断"视频集合是否真正变化") */
    private var lastFeedIds: Set<Long> = emptySet()

    /** 懒解析分P的 cid(播放前用),失败返回 0。 */
    suspend fun resolveCid(bvid: String): Long {
        val arr = withContext(Dispatchers.IO) { api.pagelist(bvid) }
        val first = arr.optJSONObject(0)
        return first?.optLong("cid", 0L) ?: 0L
    }

    /** 从真实 API 拉取 UP 的全部视频并入库(参考 space/wbi/arc/search,自动翻页)。带重试应对偶发风控。
     *  v0.4.6: try/finally 复位 syncing,避免 reload 抛异常导致永久卡"同步中"。 */
    fun syncUp(mid: String, name: String) {
        if (syncing) return
        syncing = true; msg = "同步 $name …"
        viewModelScope.launch {
            try {
                var lastErr = ""
                var all = emptyList<Video>()
                var ok = false
                for (attempt in 1..3) {
                    try {
                        all = withContext(Dispatchers.IO) { fetchAllVideos(mid) }
                        ok = true; break
                    } catch (e: Exception) {
                        lastErr = e.message ?: "网络错误"
                        // 412/风控偶发:短暂等待后重试
                        if (attempt < 3) kotlinx.coroutines.delay(1200L * attempt)
                    }
                }
                if (!ok) { msg = "同步失败: $lastErr"; return@launch }
                if (all.isEmpty()) {
                    msg = "该 UP 暂无公开视频"
                } else {
                    val merged = withContext(Dispatchers.IO) { mergeFavorites(all) }
                    withContext(Dispatchers.IO) { db.videoDao().upsertAll(merged) }
                    reload()
                    msg = "已同步 ${all.size} 个视频"
                }
            } catch (e: Exception) {
                com.bililite.core.BiliLog.e("Sync", "同步 UP $mid 失败: ${e.message}", e)
                msg = "同步失败: ${e.message ?: "未知错误"}"
            } finally {
                syncing = false
            }
        }
    }

    var checking by mutableStateOf(false); private set
    var newCount by mutableStateOf(0); private set
    var updateFailed by mutableStateOf(false); private set

    /** 启动时静默检查所有已添加 UP 是否有新视频并入库。 */
    fun checkUpdates() {
        if (checking || syncing || ups.isEmpty()) return
        checking = true
        updateFailed = false
        newCount = 0
        viewModelScope.launch {
            try {
                var added = 0
                for (u in ups) {
                    try {
                        // 每次只取近期投稿，避免启动时全量同步。
                        val fresh = withContext(Dispatchers.IO) { fetchAllVideos(u.id, maxPages = 5) }
                        if (fresh.isNotEmpty()) {
                            val newVideos = withContext(Dispatchers.IO) {
                                val existing = db.videoDao().byUps(listOf(u.id)).map { it.id }.toSet()
                                fresh.distinctBy { it.id }.filterNot { it.id in existing }.also {
                                    if (it.isNotEmpty()) db.videoDao().upsertAll(it)
                                }
                            }
                            added += newVideos.size
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        updateFailed = true
                    }
                }
                newCount = added
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                updateFailed = true
            } finally {
                checking = false
            }
        }
    }

    /** 入库前保留已有的收藏标记(避免 REPLACE 把 favorite 重置为 false)。 */
    private suspend fun mergeFavorites(fresh: List<Video>): List<Video> {
        val favIds = db.videoDao().favoriteIds().toSet()
        if (favIds.isEmpty()) return fresh
        return fresh.map { if (it.id in favIds) it.copy(favorite = true) else it }
    }
    private suspend fun fetchAllVideos(mid: String, maxPages: Int = 60): List<Video> {
        val out = ArrayList<Video>()
        var pn = 1
        var useWbi = false      // 默认走 arc/list(稳定)
        var fallbackTried = false
        while (pn <= maxPages) {  // 安全上限
            val j = try {
                if (useWbi) api.userVideos(mid.toLongOrNull() ?: 0L, pn)
                else api.userVideosNoWbi(mid.toLongOrNull() ?: 0L, pn)
            } catch (e: Exception) {
                if (!useWbi && !fallbackTried) {
                    useWbi = true; fallbackTried = true
                    continue
                }
                throw e
            }
            val code = j.optInt("code", 0)
            if (code != 0) {
                // arc/list 偶发业务错误:回退 arc/search
                if (!useWbi && !fallbackTried) { useWbi = true; fallbackTried = true; continue }
                throw Exception(j.optString("message", "code=$code"))
            }
            val data = j.optJSONObject("data")
            // arc/search → data.list.vlist; arc/list → data.archives(平铺数组) 或 data.vlist
            val list = data?.optJSONObject("list")?.optJSONArray("vlist")
                ?: data?.optJSONArray("archives")
                ?: data?.optJSONArray("vlist")
            val total = data?.optJSONObject("page")?.optInt("count", 0)
                ?: data?.optInt("count", 0)
                ?: data?.optInt("total_count", 0) ?: 0
            if (list == null || list.length() == 0) break
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val bvid = o.optString("bvid", "")
                val aid = o.optLong("aid", bvid.hashCode().toLong())
                val title = o.optString("title", "").replace("<em class=\"keyword\">", "").replace("</em>", "")
                // duration 可能是秒数(number)或 mm:ss 字符串
                val dur = if (o.has("duration")) o.optInt("duration", 0)
                          else lengthToSec(o.optString("length", ""))
                // 分P数: videos(number) 或 pages(数组)
                val pages = if (o.has("videos")) o.optInt("videos", 1)
                            else o.optJSONArray("pages")?.length() ?: 1
                out.add(Video(
                    id = aid, bvid = bvid, upId = mid, title = title,
                    durationSec = dur, pages = pages,
                    pic = normalizeCover(o.optString("pic", o.optString("cover", ""))),
                    playCount = o.optJSONObject("stat")?.optLong("view", 0L)
                        ?: o.optLong("play", 0L),
                    pubdate = o.optLong("pubdate", 0L)
                ))
            }
            if (out.size >= total || list.length() < 30) break
            pn++
        }
        return out
    }

    fun addUpAndSync(up: Up) {
        viewModelScope.launch {
            try {
                ups = withContext(Dispatchers.IO) {
                    db.upDao().upsert(up)
                    db.upDao().all()
                }
            } catch (e: Exception) {
                msg = "添加失败: ${e.message ?: "数据库错误"}"
                return@launch
            }
            syncUp(up.id, up.name)
        }
    }

    // ---------- 搜索真实 UP(带粉丝数,防选错) ----------
    private var _search = mutableStateOf<List<Up>>(emptyList())
    var searchResults: List<Up> get() = _search.value; set(v) { _search.value = v }
    var searching by mutableStateOf(false); private set
    var searchingUps by mutableStateOf(false); private set

    // ---------- 按 bvid 搜索(唯一视频码) ----------
    private var _bvidResult = mutableStateOf<Video?>(null)
    var bvidResult: Video? get() = _bvidResult.value; set(v) { _bvidResult.value = v }
    var bvidSearchError by mutableStateOf(""); private set

    // ---------- v0.8.0 游客模式 ----------
    // 游客与登录用户用【完全相同的本地订阅库】作为首页数据源:
    // 搜索/添加 UP 主、同步视频、追更走的都是 B 站公开接口,本来就不需要登录。
    // 游客唯一的区别是不能登录态:云端收藏夹、账号资料等需 SESSDATA 的功能不可用。
    // 注：guest 状态已在类顶部声明（v1.0.0 修复构造期 NPE）。

    /** 游客态进入:标记游客并像登录用户一样检查已订阅 UP 的更新。 */
    fun enterGuest() {
        setGuestState(true)
        if (ups.isNotEmpty()) checkUpdates()
    }

    /** 退出游客态(登录后调用):清除游客标记,数据(本地订阅库)原样保留。 */
    fun exitGuest() { setGuestState(false) }

    /** 通过 bvid(形如 BV1xx 或其中的唯一段)查找视频。 */
    fun searchByBvid(input: String) {
        val bvid = normalizeBvid(input.trim())
        if (bvid.isEmpty()) { msg = "请输入正确的视频码(如 BV 开头)"; return }
        searching = true; msg = "查找视频…"
        bvidSearchError = ""
        viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { api.videoView(bvid) }.optJSONObject("data")
                if (data == null) {
                    bvidSearchError = "未找到该视频"
                    msg = bvidSearchError
                    _bvidResult.value = null
                } else {
                    val owner = data.optJSONObject("owner")
                    val v = Video(
                        id = data.optLong("aid", 0L),
                        bvid = data.optString("bvid", bvid),
                        cid = data.optLong("cid", 0L),
                        upId = owner?.optString("mid", "") ?: "",
                        title = data.optString("title", ""),
                        durationSec = data.optInt("duration", 0),
                        pages = data.optJSONArray("pages")?.length() ?: 1,
                        pic = normalizeCover(data.optString("pic", ""))
                    )
                    _bvidResult.value = v
                    msg = "找到: ${v.title}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                bvidSearchError = "查找失败，请检查网络后重试"
                msg = bvidSearchError
            } finally { searching = false }
        }
    }

    fun searchUps(keyword: String) {
        val kw = keyword.trim()
        if (kw.isEmpty() || searchingUps) return
        searchingUps = true
        searchResults = emptyList()
        msg = "搜索…"
        viewModelScope.launch {
            try {
                val arr = withContext(Dispatchers.IO) { api.searchUser(kw) }
                val list = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i); if (o == null) null else {
                        Up(id = o.optString("mid", ""),
                           name = o.optString("uname", "?").replace("<em class=\"keyword\">", "").replace("</em>", ""),
                           fans = o.optLong("fans", 0L),
                           face = normalizeCover(o.optString("upic", o.optString("face", ""))))
                    }
                }
                searchResults = list.filter { it.id.isNotBlank() }.distinctBy { it.id }
                msg = if (searchResults.isEmpty()) "无结果" else "找到 ${searchResults.size} 个 UP"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                msg = "搜索失败: ${e.message ?: "网络错误"}"
            } finally { searchingUps = false }
        }
    }

    fun removeUp(mid: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.upDao().delete(mid)
                db.videoDao().deleteByUp(mid)
            }
            reload()
        }
    }

    /** 切换收藏状态(不触发 feed 重排) */
    fun toggleFavorite(video: Video, category: String = "") {
        val newFav = !video.favorite
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.videoDao().setFavorite(video.id, newFav)
                if (newFav && category.isNotEmpty()) db.videoDao().setFavCategory(video.id, category)
            }
            // 原位更新 vids / feedVids 的 favorite 标记,不 shuffle
            val upd: (Video) -> Video = { if (it.id == video.id) it.copy(favorite = newFav, favCategory = if (newFav && category.isNotEmpty()) category else if (newFav) it.favCategory else "") else it }
            vids = vids.map(upd)
            feedVids = feedVids.map(upd)
            // 更新收藏列表
            favs = if (newFav) (favs + video.copy(favorite = true, favCategory = category.ifEmpty { video.favCategory })).distinctBy { it.id }
                    else favs.filter { it.id != video.id }
        }
    }

    /** 修改已收藏视频的分类 */
    fun setFavCategory(video: Video, category: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.videoDao().setFavCategory(video.id, category) }
            val upd: (Video) -> Video = { if (it.id == video.id) it.copy(favCategory = category) else it }
            vids = vids.map(upd)
            feedVids = feedVids.map(upd)
            favs = favs.map(upd)
        }
    }

    /** 已使用的收藏分类(去重排序,""归为"未分类") */
    val favCategories: List<String>
        get() = favs.map { it.favCategory.ifBlank { "未分类" } }.distinct().sorted()

    /** 加载收藏列表 */
    fun loadFavorites() {
        viewModelScope.launch {
            favs = withContext(Dispatchers.IO) { db.videoDao().favorites() }
        }
    }

    // ---------- UP 分组 ----------
    /** 已设置的 UP 分组名(去重排序) */
    val upGroups: List<String>
        get() = ups.mapNotNull { it.grp.takeIf { g -> g.isNotBlank() } }.distinct().sorted()

    /** 设置/清除某 UP 的分组 */
    fun setUpGroup(up: Up, group: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.upDao().upsert(up.copy(grp = group.trim())) }
            reload()
        }
    }

    // ---------- 播放历史 / 断点续播 ----------
    private val progressWrites = Mutex()
    private var lastProgressWriteAt = -4_000L

    fun recordProgress(videoId: Long, secs: Long, durSec: Int, cid: Long = 0) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastProgressWriteAt < 4_000L) return
        lastProgressWriteAt = now
        saveProgress(videoId, secs, durSec, cid, refreshHistory = false)
    }

    fun flushProgress(videoId: Long, secs: Long, durSec: Int, cid: Long = 0) {
        lastProgressWriteAt = -4_000L
        saveProgress(videoId, secs, durSec, cid, refreshHistory = true)
    }

    private fun saveProgress(videoId: Long, secs: Long, durSec: Int, cid: Long, refreshHistory: Boolean) {
        viewModelScope.launch {
            // 顺序保存，避免旧分 P 的定期保存晚于切换分 P 时的保存。
            progressWrites.withLock {
                val progress = if (durSec > 0) ((secs * 100) / durSec).toInt().coerceIn(0, 100) else 0
                val learned = progress >= 90
                withContext(Dispatchers.IO) {
                    val dao = db.watchDao()
                    val old = dao.get(videoId)
                    val startedAt = old?.startedAt ?: System.currentTimeMillis()
                    // v3.5.1 fix：secs 是断点位置，不是观看时长。只有位置前进且幅度合理
                    // （4 秒一次上报，留余量到 12 秒）才计入真实观看时长；拖动进度不计。
                    val delta = (secs - (old?.secs ?: 0L)).coerceIn(0L, 12L)
                    dao.upsert(Watch(
                        videoId = videoId, cid = cid, progress = progress, secs = secs,
                        learned = learned, startedAt = startedAt,
                        // 保留用户手动标记与总结，旧版每次保存进度都会把它们抹掉。
                        hidden = old?.hidden ?: false,
                        summary = old?.summary.orEmpty(),
                        watchedSecs = (old?.watchedSecs ?: 0L) + delta,
                        lastWatchedAt = System.currentTimeMillis()
                    ))
                }
                if (refreshHistory) history = withContext(Dispatchers.IO) { db.watchDao().history() }
                if (refreshHistory || learned) refreshWatched()
            }
        }
    }

    /** 已看视频 id 集合(v0.3.1,用于列表标记与筛选) */
    var watchedIds by mutableStateOf<Set<Long>>(emptySet()); private set

    private suspend fun refreshWatched() {
        val ids = withContext(Dispatchers.IO) { db.watchDao().learnedIds() }
        if (ids.toSet() != watchedIds) watchedIds = ids.toSet()
    }

    /** 手动标记已看/未看 */
    fun setWatched(videoId: Long, watched: Boolean) {
        viewModelScope.launch {
            val w = withContext(Dispatchers.IO) { db.watchDao().get(videoId) }
                ?: Watch(videoId = videoId, progress = if (watched) 100 else 0)
            withContext(Dispatchers.IO) {
                db.watchDao().upsert(w.copy(learned = watched, progress = if (watched) 100 else w.progress))
            }
            history = withContext(Dispatchers.IO) { db.watchDao().history() }
            refreshWatched()
        }
    }

    /**
     * v2.6.0: 从「继续学习」里移除某条。
     * 和「标记已学」分开：只是不想再看到它，不改变完成统计。
     */
    fun hideFromResume(videoId: Long, hidden: Boolean = true) {
        viewModelScope.launch {
            val w = withContext(Dispatchers.IO) { db.watchDao().get(videoId) } ?: return@launch
            withContext(Dispatchers.IO) { db.watchDao().upsert(w.copy(hidden = hidden)) }
            history = withContext(Dispatchers.IO) { db.watchDao().history() }
        }
    }

    /** 取某视频上次进度(秒),无记录返回 0 */
    suspend fun lastPosition(videoId: Long): Long =
        withContext(Dispatchers.IO) { db.watchDao().get(videoId)?.secs ?: 0L }

    /** v0.4.15: 上次播放的分P cid(用于重新进入时恢复上次的分P,而非回到第一P) */
    suspend fun lastWatchCid(videoId: Long): Long =
        withContext(Dispatchers.IO) { db.watchDao().get(videoId)?.cid ?: 0L }

    /** 取某视频上次观看记录(含 cid + secs),无记录返回 null */
    suspend fun lastWatch(videoId: Long): Watch? = progressWrites.withLock {
        withContext(Dispatchers.IO) { db.watchDao().get(videoId) }
    }

    /** 加载历史列表 */
    fun loadHistory() {
        viewModelScope.launch {
            history = withContext(Dispatchers.IO) { db.watchDao().history() }
        }
    }

    /** 清空历史 */
    fun clearHistory() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.watchDao().clear() }
            history = emptyList()
            refreshWatched()
        }
    }

    // ---------- 视频书签 ----------
    var bookmarks by mutableStateOf<List<Bookmark>>(emptyList()); private set

    /** 加载全部书签 */
    fun loadBookmarks() {
        viewModelScope.launch {
            bookmarks = withContext(Dispatchers.IO) { db.bookmarkDao().all() }
        }
    }

    /** 打书签(返回新书签 id) */
    fun addBookmark(bvid: String, videoTitle: String, cid: Long, pageIndex: Int, pageTitle: String, timeSec: Long) {
        viewModelScope.launch {
            val b = Bookmark(bvid = bvid, videoTitle = videoTitle, cid = cid,
                pageIndex = pageIndex, pageTitle = pageTitle, timeSec = timeSec)
            withContext(Dispatchers.IO) { db.bookmarkDao().upsert(b) }
            bookmarks = withContext(Dispatchers.IO) { db.bookmarkDao().all() }
        }
    }

    /** 重命名书签 */
    fun renameBookmark(id: Long, note: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.bookmarkDao().rename(id, note) }
            bookmarks = withContext(Dispatchers.IO) { db.bookmarkDao().all() }
        }
    }

    /** 删除书签 */
    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.bookmarkDao().delete(id) }
            bookmarks = withContext(Dispatchers.IO) { db.bookmarkDao().all() }
        }
    }

    // ---------- 视频截图(v2.8.0) ----------
    /** 供截图库读取应用上下文（存相册等系统操作用）。 */
    val appContext: Context get() = ctx

    var screenshots by mutableStateOf<List<Screenshot>>(emptyList()); private set

    /** 加载全部截图（进「截图」分栏时调用）。 */
    fun loadScreenshots() {
        viewModelScope.launch {
            screenshots = withContext(Dispatchers.IO) { db.screenshotDao().all() }
        }
    }

    /** 入库一张截图（图片文件已由 ScreenshotStore 落盘）。 */
    suspend fun addScreenshot(rec: Screenshot) {
        screenshots = withContext(Dispatchers.IO) {
            db.screenshotDao().insert(rec)
            db.screenshotDao().all()
        }
    }

    /** 删除一条截图记录（不删相册里那份）。 */
    fun deleteScreenshot(rec: Screenshot) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.screenshotDao().delete(rec.id)
                try { java.io.File(rec.filePath).delete() } catch (_: Exception) {}
            }
            screenshots = withContext(Dispatchers.IO) { db.screenshotDao().all() }
        }
    }

    /** 截图写进系统相册后，回写本地记录（v3.1.0：之前只提示成功，角标永远是未入相册）。 */
    fun markScreenshotAlbum(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.screenshotDao().markAlbum(id) }
            screenshots = withContext(Dispatchers.IO) { db.screenshotDao().all() }
        }
    }

    /** 按 bvid 找订阅库里的视频（截图跳回进度时用）。 */
    fun findVideoByBvid(bvid: String): Video? =
        vids.firstOrNull { it.bvid == bvid }
            ?: feedVids.firstOrNull { it.bvid == bvid }
            ?: favs.firstOrNull { it.bvid == bvid }

    // ---------- UP 主合集(seasons/series) ----------
    /** 合集条目:type=season(合集) / series(系列) */
    data class SeasonInfo(val seasonId: Long, val title: String, val total: Int, val type: String = "season")

    var seasons by mutableStateOf<List<SeasonInfo>>(emptyList()); private set
    var seasonsLoading by mutableStateOf(false); private set
    var seasonsOwnerMid: String = ""; private set
    var seasonsOwnerName: String = ""; private set
    /** v1.1.2:合集列表/合集内容加载失败的真实原因(之前只弹一句 msg，页面仍是「暂无/为空」)。 */
    var seasonsError by mutableStateOf(""); private set

    /** 拉取某 UP 的合集+系列列表 */
    fun loadSeasons(mid: String, upName: String) {
        seasonsOwnerMid = mid; seasonsOwnerName = upName
        seasons = emptyList(); seasonsLoading = true; seasonsError = ""
        viewModelScope.launch {
            try {
                val j = withContext(Dispatchers.IO) { api.seasonsSeriesList(mid.toLongOrNull() ?: 0L) }
                if (j.optInt("code", -1) != 0) throw Exception(j.optString("message", "无数据"))
                // v0.4.4 修复:正确结构是 data.items_lists.{seasons_list,series_list},
                // 每个元素带 meta{season_id/series_id,name,total}。之前误解析为 seasons_lists[].seasons[] 导致"暂无合集"。
                val items = j.optJSONObject("data")?.optJSONObject("items_lists")
                    ?: throw Exception("无数据")
                val out = ArrayList<SeasonInfo>()
                val seasonsList = items.optJSONArray("seasons_list")
                if (seasonsList != null) for (i in 0 until seasonsList.length()) {
                    val meta = seasonsList.optJSONObject(i)?.optJSONObject("meta") ?: continue
                    val id = meta.optLong("season_id", 0L)
                    if (id != 0L) out.add(SeasonInfo(id, meta.optString("name", "未命名合集"), meta.optInt("total", 0), "season"))
                }
                val seriesList = items.optJSONArray("series_list")
                if (seriesList != null) for (i in 0 until seriesList.length()) {
                    val meta = seriesList.optJSONObject(i)?.optJSONObject("meta") ?: continue
                    val id = meta.optLong("series_id", 0L)
                    if (id != 0L) out.add(SeasonInfo(id, meta.optString("name", "未命名系列"), meta.optInt("total", 0), "series"))
                }
                seasons = out
            } catch (e: Exception) {
                seasonsError = e.message ?: "网络错误"
                msg = "合集加载失败: ${seasonsError}"
            } finally { seasonsLoading = false }
        }
    }

    var seasonVideos by mutableStateOf<List<Video>>(emptyList()); private set
    var seasonVideosLoading by mutableStateOf(false); private set
    var seasonTitle by mutableStateOf(""); private set
    // v1.2.0 feat: 合集返回栈与上次观看集记忆（阶段2：合集→选集→播放→返回合集并定位）
    /** 合集浏览器内部 stage（0 选UP / 1 合集列表 / 2 合集视频），提升后播放返回不丢失 */
    var seasonStage by mutableStateOf(0)
    /** 播放返回后是否要恢复合集浏览器页面 */
    var seasonReturnOpen by mutableStateOf(false)
    /** 合集上次观看到的 bvid（用于下次进入自动定位+高亮） */
    var seasonLastBvid by mutableStateOf("")
    /** v1.1.2:合集内容加载失败原因 + 上次参数（用于「重试」不用再回退一级）。 */
    var seasonError by mutableStateOf(""); private set
    private var lastSeasonId: Long = 0L
    private var lastSeasonType: String = "season"
    private var lastSeasonMid: String = ""

    /** v1.2.0 feat: 记住某合集上次观看的集（本地持久化，下次进入自动定位+高亮） */
    fun saveSeasonLastWatched(title: String, bvid: String) {
        ctx.getSharedPreferences("bililite_season", android.content.Context.MODE_PRIVATE)
            .edit().putString("last_$title", bvid).apply()
        seasonLastBvid = bvid
    }
    fun lastWatchedBvid(title: String): String =
        ctx.getSharedPreferences("bililite_season", android.content.Context.MODE_PRIVATE)
            .getString("last_$title", "") ?: ""

    /** 拉取某合集/系列的视频列表(自动翻页,作为连播列表)。type=season|series */
    fun loadSeasonVideos(seasonId: Long, title: String, type: String = "season",
                         mid: String = "", onDone: () -> Unit = {}) {
        val useMid = mid.ifBlank { seasonsOwnerMid }
        lastSeasonId = seasonId; lastSeasonType = type; lastSeasonMid = useMid
        seasonTitle = title; seasonVideos = emptyList(); seasonVideosLoading = true; seasonError = ""
        viewModelScope.launch {
            try {
                val out = ArrayList<Video>()
                var pn = 1
                while (pn <= 20) {  // 安全上限
                    // v0.4.4:系列走 /x/series/archives,合集走 seasons_archives_list(之前系列也用 season_id,导致系列为空)
                    // v1.1.2:两者都带 mid(官方 web 端同样带),并改为直连优先、WBI 兜底
                    val j = withContext(Dispatchers.IO) {
                        if (type == "series") api.seriesArchivesList(seasonId, useMid, pn)
                        else api.seasonArchivesList(seasonId, useMid, pn)
                    }
                    val code = j.optInt("code", -1)
                    if (code != 0) throw Exception("接口返回 $code ${j.optString("message", "")}".trim())
                    val d = j.optJSONObject("data") ?: break
                    val arr = d.optJSONArray("archives") ?: break
                    if (arr.length() == 0) break
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val bvid = o.optString("bvid", "")
                        if (bvid.isEmpty()) continue
                        out.add(Video(
                            id = o.optLong("aid", bvid.hashCode().toLong()),
                            bvid = bvid, upId = useMid,
                            cid = o.optLong("cid", 0L),
                            title = o.optString("title", ""),
                            durationSec = o.optInt("duration", 0),
                            pic = normalizeCover(o.optString("pic", "")),
                            pubdate = o.optLong("pubdate", 0L)))
                    }
                    val page = d.optJSONObject("page")
                    val total = page?.optInt("total", 0) ?: 0
                    val size = page?.optInt("page_size", page?.optInt("size", 30) ?: 30) ?: 30
                    if (total > 0 && out.size >= total) break
                    if (arr.length() < size) break
                    pn++
                }
                if (out.isEmpty()) {
                    // 接口返回 0 条：再用视频详情里的 ugc_season 兜一次（这条链路不依赖合集接口）
                    seasonError = "接口返回 0 集（可能被风控或合集已隐藏）"
                    com.bililite.core.BiliLog.w("Season", "合集 $seasonId 返回 0 集 type=$type mid=$useMid")
                } else {
                    seasonVideos = out
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                seasonError = e.message ?: "网络错误"
                msg = "合集视频加载失败: ${seasonError}"
                com.bililite.core.BiliLog.e("Season",
                    "合集 $seasonId 加载失败 type=$type mid=$useMid: ${e.message}", e)
            } finally { seasonVideosLoading = false; onDone() }
        }
    }

    /** 重试当前合集内容。 */
    fun retrySeasonVideos() {
        if (lastSeasonId != 0L) loadSeasonVideos(lastSeasonId, seasonTitle, lastSeasonType, lastSeasonMid)
    }

    /** v1.1.2:直接按视频读它所属的合集（view 接口的 ugc_season，扁平化所有 section）。
     *  这条链路不依赖合集接口，用于「从播放页/链接进来的视频看不到合集」的情况。 */
    fun loadSeasonByVideo(bvid: String, onDone: (Boolean) -> Unit = {}) {
        if (bvid.isBlank()) { onDone(false); return }
        seasonVideosLoading = true; seasonError = ""
        viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { api.videoView(bvid) }.optJSONObject("data")
                    ?: throw Exception("视频信息获取失败")
                val se = data.optJSONObject("ugc_season")
                    ?: throw Exception("该视频不属于任何合集")
                seasonTitle = se.optString("title", "")
                val mid = se.optString("mid", "")
                lastSeasonId = se.optLong("id", 0L)
                lastSeasonType = "season"
                lastSeasonMid = mid
                if (mid.isNotBlank()) seasonsOwnerMid = mid
                val out = ArrayList<Video>()
                val secs = se.optJSONArray("sections")
                if (secs != null) for (i in 0 until secs.length()) {
                    val eps = secs.optJSONObject(i)?.optJSONArray("episodes") ?: continue
                    for (k in 0 until eps.length()) {
                        val o = eps.optJSONObject(k) ?: continue
                        val bv = o.optString("bvid", "")
                        if (bv.isEmpty()) continue
                        out.add(Video(
                            id = o.optLong("aid", bv.hashCode().toLong()),
                            bvid = bv, upId = mid,
                            cid = o.optLong("cid", 0L),
                            title = o.optString("title", ""),
                            durationSec = o.optInt("duration", 0),
                            pic = normalizeCover(o.optString("pic", "")),
                            pubdate = o.optLong("pubdate", 0L)))
                    }
                }
                if (out.isEmpty()) throw Exception("合集里没有可播放的视频")
                seasonVideos = out
                onDone(true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                seasonError = e.message ?: "网络错误"
                onDone(false)
            } finally { seasonVideosLoading = false }
        }
    }

    // v1.2.0 feat(需求3): 合集分栏数据（标题行 + 分栏 tab + 每栏横滑视频卡片）
    data class SeasonSection(val name: String, val videos: List<Video>)
    var seasonSections by mutableStateOf<List<SeasonSection>>(emptyList()); private set

    /** 按视频所属合集解析出「分栏」结构（ugc_season.sections），供播放页下方合集区块使用。 */
    suspend fun fetchSeasonSectioned(bvid: String): Pair<String, List<SeasonSection>> {
        if (bvid.isBlank()) return "" to emptyList()
        return try {
            val data = withContext(Dispatchers.IO) { api.videoView(bvid) }.optJSONObject("data")
                ?: return "" to emptyList()
            val se = data.optJSONObject("ugc_season") ?: return "" to emptyList()
            val title = se.optString("title", "").removePrefix("合集·").removePrefix("系列·")
            val mid = se.optString("mid", "")
            val out = ArrayList<SeasonSection>()
            se.optJSONArray("sections")?.let { secs ->
                for (i in 0 until secs.length()) {
                    val so = secs.optJSONObject(i) ?: continue
                    val secName = so.optString("title", "第${i + 1}部分")
                    val eps = so.optJSONArray("episodes") ?: continue
                    val list = ArrayList<Video>()
                    for (k in 0 until eps.length()) {
                        val o = eps.optJSONObject(k) ?: continue
                        val bv = o.optString("bvid", "")
                        if (bv.isBlank()) continue
                        list.add(Video(
                            id = o.optLong("aid", bv.hashCode().toLong()),
                            bvid = bv, upId = mid, cid = o.optLong("cid", 0L),
                            title = o.optString("title", ""), durationSec = o.optInt("duration", 0),
                            pic = normalizeCover(o.optString("pic", "")), pubdate = o.optLong("pubdate", 0L)))
                    }
                    if (list.isNotEmpty()) out.add(SeasonSection(secName, list))
                }
            }
            seasonSections = out
            title to out
        } catch (_: Exception) { "" to emptyList() }
    }

    /** v1.1.2:无状态版——给播放页补全「所属合集」连播列表用。返回 (合集名, 集列表)，失败返回空。 */
    suspend fun fetchSeason(bvid: String): Pair<String, List<Video>> {
        if (bvid.isBlank()) return "" to emptyList()
        return try {
            val data = withContext(Dispatchers.IO) { api.videoView(bvid) }.optJSONObject("data")
                ?: return "" to emptyList()
            val se = data.optJSONObject("ugc_season") ?: return "" to emptyList()
            val title = se.optString("title", "").removePrefix("合集·").removePrefix("系列·")
            val mid = se.optString("mid", "")
            val out = ArrayList<Video>()
            se.optJSONArray("sections")?.let { secs ->
                for (i in 0 until secs.length()) {
                    val eps = secs.optJSONObject(i)?.optJSONArray("episodes") ?: continue
                    for (k in 0 until eps.length()) {
                        val o = eps.optJSONObject(k) ?: continue
                        val bv = o.optString("bvid", "")
                        if (bv.isEmpty()) continue
                        out.add(Video(
                            id = o.optLong("aid", bv.hashCode().toLong()),
                            bvid = bv, upId = mid,
                            cid = o.optLong("cid", 0L),
                            title = o.optString("title", ""),
                            durationSec = o.optInt("duration", 0),
                            pic = normalizeCover(o.optString("pic", "")),
                            pubdate = o.optLong("pubdate", 0L)))
                    }
                }
            }
            com.bililite.core.BiliLog.i("Season", "视频 $bvid 所属合集: $title (${out.size} 集)")
            title to out
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            com.bililite.core.BiliLog.w("Season", "读取视频 $bvid 的合集失败: ${e.message}")
            "" to emptyList()
        }
    }

    // ---------- 云端收藏夹(B 站账号) ----------
    data class FavFolder(val id: Long, val title: String, val count: Int)

    var favFolders by mutableStateOf<List<FavFolder>>(emptyList()); private set
    var favFoldersLoading by mutableStateOf(false); private set

    private val favPrefs get() = ctx.getSharedPreferences("bililite_bili_fav", Context.MODE_PRIVATE)

    /** 读收藏夹列表的本地缓存(上次同步成功的),避免每次打开都请求导致风控。 */
    private fun loadFavFoldersCache(): List<FavFolder> {
        val s = favPrefs.getString("folders", "[]") ?: "[]"
        return try {
            val arr = org.json.JSONArray(s)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                FavFolder(o.optLong("id", 0L), o.optString("title", "未命名"), o.optInt("count", 0))
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun saveFavFoldersCache(list: List<FavFolder>) {
        val arr = org.json.JSONArray()
        list.forEach { f ->
            arr.put(org.json.JSONObject().apply {
                put("id", f.id); put("title", f.title); put("count", f.count)
            })
        }
        favPrefs.edit().putString("folders", arr.toString()).apply()
    }

    fun loadFavFolders() {
        favFoldersLoading = true
        // 先显示本地缓存(若有),再后台刷新,避免风控时看不到任何内容
        val cached = loadFavFoldersCache()
        if (cached.isNotEmpty()) favFolders = cached
        viewModelScope.launch {
            try {
                val j = withContext(Dispatchers.IO) { api.favFolders() }
                if (j.optInt("code", -1) != 0) {
                    val code = j.optInt("code")
                    throw Exception(when (code) {
                        -101 -> "登录已失效，请重新登录"
                        -400 -> "参数被拒(code -400)：账号 ID 缺失，已尝试自动补全，请重试或重新登录"
                        -352, -412 -> "被 B 站风控(code $code)，请过几分钟再试"
                        else -> "code $code：${j.optString("message", "未知错误")}"
                    })
                }
                val arr = j.optJSONObject("data")?.optJSONArray("list")
                    ?: throw Exception("未获取到收藏夹")
                val list = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    FavFolder(o.optLong("id", 0L), o.optString("title", "未命名"), o.optInt("media_count", 0))
                }
                favFolders = list
                saveFavFoldersCache(list)   // 同步成功 → 刷新缓存
            } catch (e: Exception) {
                // 风控/网络失败:保留缓存(若缓存为空才提示)
                if (favFolders.isEmpty()) msg = "收藏夹加载失败: ${e.message ?: "网络错误"}"
            } finally { favFoldersLoading = false }
        }
    }

    var favFolderVideos by mutableStateOf<List<Video>>(emptyList()); private set
    var favFolderVideosLoading by mutableStateOf(false); private set
    var favFolderTitle by mutableStateOf(""); private set

    /** 读某收藏夹视频的本地缓存(上次同步成功),风控时兜底显示 */
    private fun loadFavVideosCache(mediaId: Long): List<Video> {
        val s = favPrefs.getString("videos_$mediaId", "[]") ?: "[]"
        return try {
            val arr = org.json.JSONArray(s)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Video(
                    id = o.optLong("id", 0L),
                    bvid = o.optString("bvid", ""),
                    upId = o.optString("upId", ""),
                    title = o.optString("title", ""),
                    durationSec = o.optInt("durationSec", 0),
                    pic = o.optString("pic", ""),
                    pubdate = o.optLong("pubdate", 0L))
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun saveFavVideosCache(mediaId: Long, list: List<Video>) {
        val arr = org.json.JSONArray()
        list.forEach { v ->
            arr.put(org.json.JSONObject().apply {
                put("id", v.id); put("bvid", v.bvid); put("upId", v.upId)
                put("title", v.title); put("durationSec", v.durationSec)
                put("pic", v.pic); put("pubdate", v.pubdate)
            })
        }
        favPrefs.edit().putString("videos_$mediaId", arr.toString()).apply()
    }

    /** 拉取某云端收藏夹的视频(自动翻页)。
     *  v0.4.19 修复:参考 fetchAllVideos 的翻页方式——用收藏夹总数 media_count 作为终止条件,
     *  而非仅依赖 has_more(某些接口/账号下 has_more 不可靠导致只拉一页)。
     *  v0.4.20 持久化:先显示本地缓存,再后台刷新;风控/失败时保留缓存兜底。 */
    fun loadFavFolderVideos(mediaId: Long, title: String, total: Int = 0) {
        favFolderTitle = title; favFolderVideosLoading = true
        val cached = loadFavVideosCache(mediaId)
        if (cached.isNotEmpty()) favFolderVideos = cached   // 先显示缓存
        else favFolderVideos = emptyList()
        viewModelScope.launch {
            try {
                val out = ArrayList<Video>()
                var pn = 1
                var totalCount = total  // media_count(已知总数),0=未知
                while (pn <= 500) {
                    val j = withContext(Dispatchers.IO) { api.favResourceList(mediaId, pn) }
                    if (j.optInt("code", -1) != 0) throw Exception(j.optString("message", "加载失败"))
                    val d = j.optJSONObject("data") ?: break
                    val arr = d.optJSONArray("medias") ?: break
                    if (arr.length() == 0) break
                    // 若调用时未传总数,从本页 data 里就地读取 media_count 兜底
                    if (totalCount <= 0) {
                        val mc = d.optJSONObject("info")?.optInt("media_count", 0) ?: 0
                        if (mc > 0) totalCount = mc
                    }
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val bvid = o.optString("bvid", "")
                        if (bvid.isEmpty()) continue   // 失效视频(bvid 空)
                        out.add(Video(
                            id = o.optLong("id", bvid.hashCode().toLong()),
                            bvid = bvid,
                            upId = o.optJSONObject("upper")?.optString("mid", "") ?: "",
                            title = o.optString("title", ""),
                            durationSec = o.optInt("duration", 0),
                            pic = normalizeCover(o.optString("cover", "")),
                            pubdate = o.optLong("pubtime", 0L)))
                    }
                    // 终止条件(修复 600 只加载 39 的 bug):
                    // ① 已取满总数(media_count)→ 停(最可靠,不依赖 has_more)
                    if (totalCount > 0 && out.size >= totalCount) break
                    // ② has_more=false → 停(字段在 data 顶层)
                    val hasNext = d.optBoolean("has_more", false)
                    // ③ 若本页原始条数为 0 才停(去掉 arr.length()<20 的误伤判断——
                    //    失效视频被过滤后本页可能 <20 但仍有下一页)
                    if (!hasNext) break
                    pn++
                }
                favFolderVideos = out
                saveFavVideosCache(mediaId, out)   // 同步成功 → 刷新缓存
            } catch (e: Exception) {
                // 风控/网络失败:保留已显示的缓存(仅当无缓存才提示)
                if (favFolderVideos.isEmpty()) msg = "收藏夹内容加载失败: ${e.message ?: "网络错误"}"
            } finally { favFolderVideosLoading = false }
        }
    }

    // ---------- 离线缓存 ----------
    private val cachePrefs get() = ctx.getSharedPreferences("bililite_cache", Context.MODE_PRIVATE)
    private val cacheDir get() = File(ctx.filesDir, "cache_videos")
    private fun cacheFile(bvid: String, cid: Long) = File(cacheDir, "${safeBvid(bvid)}_${cid}.mp4")

    private fun cleanInterruptedDownloads() {
        // 仅清理本下载器的临时文件，且仅在启动队列之前执行。
        val tempName = Regex("[A-Za-z0-9_-]+_[0-9]+[.]mp4[.]part")
        cacheDir.listFiles()?.filter { it.isFile && tempName.matches(it.name) }?.forEach { it.delete() }
    }

    fun loadCached() {
        val raw = cachePrefs.getString("list", "[]") ?: "[]"
        val arr = try { org.json.JSONArray(raw) } catch (_: org.json.JSONException) { return }
        val valid = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val c = CachedVideo(o.optString("bvid"), o.optLong("cid"), o.optString("title"),
                o.optString("partTitle"), o.optString("path"), o.optLong("size"))
            val f = validCacheFile(c) ?: return@mapNotNull null
            c.copy(size = f.length())
        }.distinctBy { it.path }
        if (valid.size != arr.length()) saveCached(valid) else cachedVideos = valid
    }

    private fun ownedCacheFile(c: CachedVideo): File? {
        val f = cacheFile(c.bvid, c.cid)
        if (c.bvid.isBlank() || c.cid < 0 || c.path != f.absolutePath) return null
        return try {
            f.takeIf { it.isFile && it.canonicalFile == File(cacheDir.canonicalFile, f.name) }
        } catch (_: IOException) { null }
    }

    private fun validCacheFile(c: CachedVideo): File? = ownedCacheFile(c)?.takeIf {
        val length = it.length()
        length > 0 && (c.size <= 0 || c.size == length)
    }

    private fun saveCached(list: List<CachedVideo>) {
        val arr = org.json.JSONArray()
        list.forEach { c ->
            arr.put(org.json.JSONObject().apply {
                put("bvid", c.bvid); put("cid", c.cid); put("title", c.title)
                put("partTitle", c.partTitle); put("path", c.path); put("size", c.size)
            })
        }
        cachePrefs.edit().putString("list", arr.toString()).apply()
        cachedVideos = list
    }

    /** 仅匹配指定分 P，CID 未解析时不能假定任意缓存就是第一 P。 */
    fun cachedPath(bvid: String, cid: Long): String? =
        cachedVideos.firstOrNull { it.bvid == bvid && it.cid == cid }?.let { validCacheFile(it)?.absolutePath }

    fun cacheVideo(v: Video, cid: Long, qn: Int = 64, partTitle: String = "") {
        if (v.bvid.isBlank() || cid < 0) return
        if (cachedPath(v.bvid, cid) != null) {
            cacheToast("该分 P 已缓存")
            return
        }
        if (cacheTasks.any { it.status != CacheStatus.FAILED && it.matches(v.bvid, cid) }) {
            cacheToast("该分 P 已在缓存队列中")
            return
        }
        val failed = cacheTasks.firstOrNull { it.status == CacheStatus.FAILED && it.matches(v.bvid, cid) }
        val task = if (failed == null) CacheTask(++nextCacheTaskId, v.bvid, cid, v.title, partTitle, qn)
            else failed.copy(qn = qn, partTitle = partTitle.ifBlank { failed.partTitle })
        enqueueCacheTask(task)
        cacheToast("已加入缓存队列")
    }

    fun retryCacheTask(id: Long) {
        val task = cacheTasks.firstOrNull { it.id == id && it.status == CacheStatus.FAILED } ?: return
        if (cacheTasks.any { it.status != CacheStatus.FAILED &&
                (it.matches(task.bvid, task.cid) || it.matches(task.bvid, task.requestedCid)) }) {
            cacheToast("该分 P 已在缓存队列中")
            return
        }
        enqueueCacheTask(task)
    }

    fun dismissCacheTask(id: Long) {
        cacheTasks = cacheTasks.filterNot { it.id == id && it.status == CacheStatus.FAILED }
    }

    private fun cacheToast(text: String) {
        android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun enqueueCacheTask(task: CacheTask) {
        val queued = task.copy(status = CacheStatus.QUEUED, done = 0, total = 0, error = "")
        cacheTasks = cacheTasks.filterNot { it.id == task.id } + queued
        if (cacheQueueRunner?.isActive != true) {
            cacheQueueRunner = viewModelScope.launch { processCacheQueue() }
        }
    }

    private fun updateTask(id: Long, transform: (CacheTask) -> CacheTask) {
        cacheTasks = cacheTasks.map { if (it.id == id) transform(it) else it }
    }

    private suspend fun processCacheQueue() {
        caching = true
        try {
            while (true) {
                val t = cacheTasks.firstOrNull { it.status == CacheStatus.QUEUED } ?: break
                cacheHintJob?.cancel()
                cacheMsg = "准备缓存 · ${t.title.take(12)}"
                updateTask(t.id) { it.copy(status = CacheStatus.DOWNLOADING) }
                try {
                    downloadOne(t)
                    val completed = cacheTasks.firstOrNull { it.id == t.id } ?: t
                    cacheTasks = cacheTasks.filterNot {
                        it.id == t.id || (it.status == CacheStatus.FAILED && it.matches(completed.bvid, completed.cid))
                    }
                    cacheMsg = "缓存完成 · ${t.title.take(12)}"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val reason = if (e is CacheFailure) e.message.orEmpty() else "无法下载，请检查网络和可用空间"
                    updateTask(t.id) { it.copy(status = CacheStatus.FAILED, error = reason) }
                    cacheMsg = "缓存失败 · $reason"
                }
            }
        } finally {
            caching = false
            cacheHintJob = viewModelScope.launch {
                delay(2500)
                cacheMsg = ""
            }
        }
    }

    private class CacheFailure(message: String) : IOException(message)

    private suspend fun downloadOne(t: CacheTask) {
        var cid = t.cid
        var partTitle = t.partTitle
        if (cid == 0L || partTitle.isBlank()) {
            val pages = try {
                withContext(Dispatchers.IO) { api.pagelist(t.bvid) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { null }
            val page = if (cid == 0L) pages?.optJSONObject(0) else (0 until (pages?.length() ?: 0))
                .firstNotNullOfOrNull { pages?.optJSONObject(it)?.takeIf { p -> p.optLong("cid") == cid } }
            if (cid == 0L) cid = page?.optLong("cid") ?: 0L
            if (cid <= 0L) throw CacheFailure("未能识别分 P，请检查网络后重试")
            if (partTitle.isBlank()) partTitle = page?.optString("part").orEmpty()
            updateTask(t.id) { it.copy(cid = cid, partTitle = partTitle) }
        }
        // 未知 CID 和已知 CID 的请求可能在这里收敛到同一分 P。
        val dest = cacheFile(t.bvid, cid)
        if (dest.absolutePath in deletingCachePaths) throw CacheFailure("正在删除该分 P 的旧缓存，请稍后重试")
        if (cachedPath(t.bvid, cid) != null) return

        var stream = withContext(Dispatchers.IO) { api.playStream(t.bvid, cid, t.qn) }
        val fallbackQualities = listOf(80, 64, 32, 16).filter { t.qn == 0 || it < t.qn }
        for (qn in fallbackQualities) {
            if (stream.audioUrl.isBlank()) break
            stream = withContext(Dispatchers.IO) { api.playStream(t.bvid, cid, qn) }
        }
        if (stream.videoUrl.isBlank()) throw CacheFailure("未能获取下载地址，请稍后重试")
        if (stream.audioUrl.isNotBlank()) throw CacheFailure("此分 P 只有音视频分离的下载源")

        val temp = File(cacheDir, "${dest.name}.part")
        try {
            val downloaded = withContext(Dispatchers.IO) {
                if (!cacheDir.isDirectory && !cacheDir.mkdirs()) throw CacheFailure("无法创建缓存目录")
                if (temp.exists() && !temp.delete()) throw CacheFailure("无法清除上次下载的临时文件")
                val downloadContext = coroutineContext
                var expected = -1L
                var lastUpdate = 0L
                val ok = api.downloadToFileProgress(stream.videoUrl, temp) { done, total ->
                    downloadContext.ensureActive()
                    expected = total
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastUpdate >= 250 || (total > 0 && done == total)) {
                        lastUpdate = now
                        viewModelScope.launch {
                            val active = cacheTasks.firstOrNull { it.id == t.id && it.status == CacheStatus.DOWNLOADING }
                            if (active != null) {
                                val updated = active.copy(done = done, total = total)
                                updateTask(t.id) { updated }
                                val progress = if (total > 0) "${updated.progress}%" else fmtSize(done)
                                cacheMsg = "缓存中 $progress · ${t.title.take(12)}"
                            }
                        }
                    }
                }
                ok && temp.length() > 0 && (expected <= 0 || temp.length() == expected)
            }
            if (!downloaded) throw CacheFailure("下载中断或文件不完整，请重试")
            // 同目录重命名后才登记成品；本段不挂起，避免发布记录与其他队列操作交错。
            if (dest.absolutePath in deletingCachePaths) throw CacheFailure("正在删除该分 P 的旧缓存，请稍后重试")
            if (!temp.renameTo(dest)) throw CacheFailure("无法保存缓存文件，请检查可用空间")
            val c = CachedVideo(t.bvid, cid, t.title, partTitle, dest.absolutePath, dest.length())
            saveCached(cachedVideos.filterNot { it.path == c.path || (it.bvid == c.bvid && it.cid == c.cid) } + c)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { temp.delete() }
        }
    }

    fun deleteCache(path: String) {
        viewModelScope.launch {
            val c = cachedVideos.firstOrNull { it.path == path } ?: return@launch
            if (!deletingCachePaths.add(path)) return@launch
            try {
                val removed = withContext(Dispatchers.IO) { ownedCacheFile(c)?.delete() ?: true }
                if (removed) saveCached(cachedVideos.filterNot { it.path == path })
                else cacheToast("无法删除缓存，请稍后重试")
            } finally {
                deletingCachePaths.remove(path)
            }
        }
    }

    // ---------- v0.4.4: 多端同步(导出/导入 JSON) ----------

    private fun upToJson(u: Up) = org.json.JSONObject().apply {
        put("id", u.id); put("name", u.name); put("fans", u.fans); put("face", u.face)
        put("tags", org.json.JSONArray(u.tags)); put("grp", u.grp); put("addedAt", u.addedAt)
    }
    private fun videoToJson(v: Video) = org.json.JSONObject().apply {
        put("id", v.id); put("bvid", v.bvid); put("cid", v.cid); put("upId", v.upId)
        put("title", v.title); put("durationSec", v.durationSec); put("pages", v.pages)
        put("series", v.series); put("pic", v.pic); put("playCount", v.playCount)
        put("pubdate", v.pubdate); put("favorite", v.favorite)
        put("favCategory", v.favCategory); put("tags", org.json.JSONArray(v.tags))
    }
    private fun watchToJson(w: Watch) = org.json.JSONObject().apply {
        put("videoId", w.videoId); put("cid", w.cid); put("mode", w.mode)
        put("progress", w.progress); put("summary", w.summary); put("learned", w.learned)
        put("startedAt", w.startedAt); put("secs", w.secs)
    }
    private fun bookmarkToJson(b: Bookmark) = org.json.JSONObject().apply {
        put("id", b.id); put("bvid", b.bvid); put("videoTitle", b.videoTitle); put("cid", b.cid)
        put("pageIndex", b.pageIndex); put("pageTitle", b.pageTitle); put("timeSec", b.timeSec)
        put("note", b.note); put("createdAt", b.createdAt)
    }
    private fun queueToJson(q: QueueItem) = org.json.JSONObject().apply {
        put("videoId", q.videoId); put("status", q.status); put("addedAt", q.addedAt)
    }

    /** 导出全部本地数据(UP/全部视频/收藏标记/已看/书签/队列/缓存元数据/设置)为 JSON 字符串。
     *  v0.4.5 修复:之前只导出收藏,不导出视频库——导入到新设备后首页空无一物,用户以为无效。
     *  现在导出全部视频(含 favorite 标记),导入后首页/收藏/历史完整恢复。 */
    suspend fun exportAllData(includeCredential: Boolean = false, includeLatex: Boolean = false): String = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val upsAll = db.upDao().all()
        val allVideos = if (upsAll.isEmpty()) emptyList() else db.videoDao().byUps(upsAll.map { it.id })
        val favVideos = db.videoDao().favorites()
        val watches = db.watchDao().all()
        val bookmarks = db.bookmarkDao().all()
        val queue = db.queueDao().all()
        val prefs = ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
        com.bililite.core.BiliLog.i("Export", "开始导出: UP ${upsAll.size} / 视频 ${allVideos.size} / 收藏 ${favVideos.size} / 已看 ${watches.size} / 书签 ${bookmarks.size} / 队列 ${queue.size}")
        val json = org.json.JSONObject().apply {
            put("app", "BiliLite"); put("version", 2)
            put("exportedAt", System.currentTimeMillis())
            put("ups", org.json.JSONArray().apply { upsAll.forEach { put(upToJson(it)) } })
            put("videos", org.json.JSONArray().apply { allVideos.forEach { put(videoToJson(it)) } })
            put("favs", org.json.JSONArray().apply { favVideos.forEach { put(videoToJson(it)) } })
            put("watch", org.json.JSONArray().apply { watches.forEach { put(watchToJson(it)) } })
            put("bookmarks", org.json.JSONArray().apply { bookmarks.forEach { put(bookmarkToJson(it)) } })
            put("queue", org.json.JSONArray().apply { queue.forEach { put(queueToJson(it)) } })
            put("cached", org.json.JSONArray().apply {
                cachedVideos.forEach { put(org.json.JSONObject().apply {
                    put("bvid", it.bvid); put("cid", it.cid); put("title", it.title); put("size", it.size)
                    put("partTitle", it.partTitle)
                }) }
            })
            // v1.1.0: 登录凭据（仅用户勾选时写入，AES-256-GCM 加密，默认不写）
            if (includeCredential) {
                val cookie = LoginSession.cookieString(ctx)
                check(cookie.isNotBlank()) { "请先登录，或取消勾选登录凭据后再导出。" }
                val sealed = com.bililite.core.CredentialVault.seal(cookie)
                check(sealed.isNotBlank()) { "无法加密登录凭据，可取消勾选后导出学习数据。" }
                put("credential", org.json.JSONObject().apply {
                    put("v", com.bililite.core.CredentialVault.FORMAT_VERSION)
                    put("alg", "AES-256-GCM")
                    put("data", sealed)
                    put("savedAt", System.currentTimeMillis())
                })
            }
            // v1.1.0: AI 笔记（Markdown 正文；画面截图不导出，文件会太大）
            // v2.5: LaTeX 正文按需导出——勾选「含 LaTeX 笔记」才写，云端备份固定不写（调用处传 false）。
            put("notes", org.json.JSONArray().apply {
                try {
                    val store = com.bililite.ainotes.AiNotesStore(ctx)
                    store.listThreads().take(80).forEach { t ->
                        val exported = runCatching { store.export(t.threadId) }.getOrNull()
                        val md = exported?.markdown.orEmpty()
                        if (md.isNotBlank()) put(org.json.JSONObject().apply {
                            put("bvid", t.bvid)
                            put("cid", t.cid ?: 0L)
                            put("title", t.title)
                            put("updatedAt", t.updatedAtMs)
                            put("markdown", md.take(40000))
                            val tex = exported?.latex.orEmpty()
                            if (includeLatex && tex.isNotBlank()) put("latex", tex.take(80000))
                        })
                    }
                } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常(空体)") }
            })
            put("themePlugin", prefs.getString("theme_plugin_id", "") ?: "")
            put("settings", org.json.JSONObject().apply {
                put("speed", prefs.getFloat("speed", 1.0f))
                put("auto_next", prefs.getBoolean("auto_next", true))
                put("quality", prefs.getInt("quality", 64))
                // v0.4.9: 字幕设置与深色模式随备份导出
                put("sub_size", prefs.getInt("sub_size", 1))
                put("sub_pos", prefs.getInt("sub_pos", 0))
                put("dark", prefs.getBoolean("dark", false))
            })
        }.toString()
        com.bililite.core.BiliLog.i("Export", "导出完成: ${json.length} 字符,耗时 ${System.currentTimeMillis() - t0}ms")
        json
    }

    /** 导入 JSON 数据(合并式:UP/视频/收藏/已看/书签/队列 upsert,设置覆盖)。返回结果提示。
     *  v0.4.5 修复:①导入全部视频(旧备份只有 favs 的仍兼容);②导入后重建首页 feed/收藏/历史;
     *  ③全程日志。 */
    suspend fun importAllData(json: String): String = withContext(Dispatchers.IO) {
        try {
            val t0 = System.currentTimeMillis()
            com.bililite.core.BiliLog.i("Import", "开始导入,文件大小 ${json.length} 字符")
            val root = org.json.JSONObject(json)
            // v1.1.0: 同时接受官方 BiliLite 备份与 NeoBiliLite 备份（结构同源，可直接迁移）
            val appTag = root.optString("app")
            if (appTag != "BiliLite" && appTag != "NeoBiliLite") {
                return@withContext "不是有效的备份文件（来源标识：${appTag.ifBlank { "未知" }}）"
            }
            var nUp = 0; var nVideo = 0; var nFav = 0; var nWatch = 0; var nBookmark = 0; var nQueue = 0
            // UP
            val upsArr = root.optJSONArray("ups")
            if (upsArr != null) for (i in 0 until upsArr.length()) {
                val o = upsArr.optJSONObject(i) ?: continue
                val tags = o.optJSONArray("tags")?.let { (0 until it.length()).map { k -> it.optString(k) } } ?: emptyList()
                db.upDao().upsert(Up(
                    id = o.optString("id"), name = o.optString("name"),
                    fans = o.optLong("fans", 0), face = o.optString("face"),
                    tags = tags, grp = o.optString("grp"), addedAt = o.optLong("addedAt", System.currentTimeMillis())))
                nUp++
            }
            // 全部视频(v0.4.5 新增:导入后首页直接可见)。旧备份无 videos 数组则退回 favs。
            val videosArr = root.optJSONArray("videos") ?: root.optJSONArray("favs")
            if (videosArr != null) for (i in 0 until videosArr.length()) {
                val o = videosArr.optJSONObject(i) ?: continue
                val tags = o.optJSONArray("tags")?.let { (0 until it.length()).map { k -> it.optString(k) } } ?: emptyList()
                val fav = o.optBoolean("favorite", true)
                db.videoDao().upsertAll(listOf(Video(
                    id = o.optLong("id"), bvid = o.optString("bvid"), cid = o.optLong("cid", 0),
                    upId = o.optString("upId"), title = o.optString("title"),
                    durationSec = o.optInt("durationSec", 0), pages = o.optInt("pages", 1),
                    series = o.optString("series"), pic = o.optString("pic"),
                    playCount = o.optLong("playCount", 0), pubdate = o.optLong("pubdate", 0),
                    favorite = fav, favCategory = o.optString("favCategory"), tags = tags)))
                nVideo++
                if (fav) nFav++
            }
            // 已看记录
            val watchArr = root.optJSONArray("watch")
            if (watchArr != null) for (i in 0 until watchArr.length()) {
                val o = watchArr.optJSONObject(i) ?: continue
                db.watchDao().upsert(Watch(
                    videoId = o.optLong("videoId"), cid = o.optLong("cid", 0),
                    mode = o.optString("mode", "deep"), progress = o.optInt("progress", 0),
                    summary = o.optString("summary"), learned = o.optBoolean("learned", false),
                    startedAt = o.optLong("startedAt", System.currentTimeMillis()),
                    secs = o.optLong("secs", 0)))
                nWatch++
            }
            // 书签
            val bmArr = root.optJSONArray("bookmarks")
            if (bmArr != null) for (i in 0 until bmArr.length()) {
                val o = bmArr.optJSONObject(i) ?: continue
                db.bookmarkDao().upsert(Bookmark(
                    id = o.optLong("id", 0), bvid = o.optString("bvid"),
                    videoTitle = o.optString("videoTitle"), cid = o.optLong("cid", 0),
                    pageIndex = o.optInt("pageIndex", 0), pageTitle = o.optString("pageTitle"),
                    timeSec = o.optLong("timeSec", 0), note = o.optString("note"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())))
                nBookmark++
            }
            // 队列
            val queueArr = root.optJSONArray("queue")
            if (queueArr != null) for (i in 0 until queueArr.length()) {
                val o = queueArr.optJSONObject(i) ?: continue
                db.queueDao().upsert(QueueItem(
                    videoId = o.optLong("videoId"), status = o.optString("status", "todo"),
                    addedAt = o.optLong("addedAt", System.currentTimeMillis())))
                nQueue++
            }
            // 备份仅含元数据，恢复要求本机已经有对应的完整文件。
            val cachedArr = root.optJSONArray("cached")
            if (cachedArr != null) {
                val imported = (0 until cachedArr.length()).mapNotNull { i ->
                    val o = cachedArr.optJSONObject(i) ?: return@mapNotNull null
                    val bvid = o.optString("bvid")
                    val cid = o.optLong("cid")
                    val f = cacheFile(bvid, cid)
                    val c = CachedVideo(bvid, cid, o.optString("title"), o.optString("partTitle"), f.absolutePath, o.optLong("size"))
                    validCacheFile(c)?.let { c.copy(size = it.length()) }
                }
                withContext(Dispatchers.Main.immediate) {
                    val existing = cachedVideos.filter { validCacheFile(it) != null }
                    val restorable = imported.filter { it.path !in deletingCachePaths && validCacheFile(it) != null }
                    saveCached((existing + restorable).distinctBy { it.path })
                }
            }
            // 设置
            val st = root.optJSONObject("settings")
            if (st != null) {
                ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).edit()
                    .putFloat("speed", st.optDouble("speed", 1.0).toFloat())
                    .putBoolean("auto_next", st.optBoolean("auto_next", true))
                    .putInt("quality", st.optInt("quality", 64))
                    // v0.4.9: 字幕设置与深色模式
                    .putInt("sub_size", st.optInt("sub_size", 1))
                    .putInt("sub_pos", st.optInt("sub_pos", 0))
                    .putBoolean("dark", st.optBoolean("dark", false))
                    .apply()
                // 深色模式立即生效
                BiliTheme.applyDark(st.optBoolean("dark", false))
            }
            reload()
            // v0.4.5: 导入后同步刷新历史(之前 history 不刷新,历史页看不到导入的记录)
            history = db.watchDao().history()
            // v1.1.0: AI 笔记
            var nNote = 0
            val notesArr = root.optJSONArray("notes")
            if (notesArr != null) {
                try {
                    val store = com.bililite.ainotes.AiNotesStore(ctx)
                    val existing = store.listThreads().map { it.threadId }.toHashSet()
                    for (i in 0 until notesArr.length()) {
                        val o = notesArr.optJSONObject(i) ?: continue
                        val md = o.optString("markdown", "")
                        if (md.isBlank()) continue
                        val bvid = o.optString("bvid", "")
                        val cid = o.optLong("cid", 0L).takeIf { it > 0 }
                        val title = o.optString("title", "AI 笔记")
                        val id = if (cid != null) "$bvid:$cid" else bvid
                        if (id in existing) continue
                        store.appendMessage(bvid, cid, title,
                            com.bililite.ainotes.AiChatMessage(
                                role = com.bililite.ainotes.AiRole.ASSISTANT,
                                content = md,
                                kind = com.bililite.ainotes.AiMessageKind.ANSWER))
                        nNote++
                    }
                } catch (e: Exception) {
                    com.bililite.core.BiliLog.e("Import", "笔记导入失败（其余数据已导入）: ${e.message}", e)
                }
            }
            com.bililite.core.BiliLog.i("Import", "导入完成: UP $nUp / 视频 $nVideo / 收藏 $nFav / 已看 $nWatch / 书签 $nBookmark / 队列 $nQueue / 笔记 $nNote,耗时 ${System.currentTimeMillis() - t0}ms")
            "导入完成: UP $nUp / 视频 $nVideo / 收藏 $nFav / 已看 $nWatch / 书签 $nBookmark / 队列 $nQueue" +
                (if (nNote > 0) " / 笔记 $nNote" else "") +
                (if (root.optJSONObject("credential") != null) "\n数据导入不会恢复登录状态。换机或清除应用数据后，请重新登录。" else "")
        } catch (e: Exception) {
            com.bililite.core.BiliLog.e("Import", "导入失败: ${e.message}", e)
            "导入失败: ${e.message ?: "文件格式错误"}"
        }
    }
}

private fun lengthToSec(len: String): Int {
    val parts = len.split(":")
    return if (parts.size == 2) (parts[0].toIntOrNull() ?: 0) * 60 + (parts[1].toIntOrNull() ?: 0)
           else parts.firstOrNull()?.toIntOrNull() ?: 0
}

/** 封面 URL 规范化为 https(Android 禁明文 http),并去掉可能的 @ 缩放后缀。 */
private fun normalizeCover(url: String): String {
    if (url.isEmpty()) return ""
    var u = url.trim()
    if (u.startsWith("//")) u = "https:" + u
    else if (u.startsWith("http://")) u = "https://" + u.substringAfter("http://")
    // 去掉 @xxxw_xxxh 缩放后缀以保兼容(可选保留清晰度)
    u = u.substringBefore("@")
    return u
}

/**
 * 生成 B 站 CDN 缩略图 URL(按目标尺寸缩放并转 webp,大幅减小下载体积,修复首页封面加载慢)。
 * B 站 hdslb CDN 支持在图片 URL 后追加 @宽w_高h_清晰度c.webp 动态缩放。
 */
private fun coverThumb(url: String, w: Int, h: Int): String {
    val base = normalizeCover(url)
    if (base.isEmpty()) return ""
    return "$base@${w}w_${h}h_1c.webp"
}

/** 规范化 bvid:接受 BV1xx 或用户只粘了后半段(如 Xa35Sjj),补全成 BV 开头 */
private fun normalizeBvid(input: String): String {
    var s = input.trim()
    if (s.isEmpty()) return ""
    // 去掉可能误带的前缀
    s = s.substringAfterLast("/")
    s = s.substringBefore("?")
    s = s.trim()
    if (s.startsWith("BV")) return s
    // 若只有后半段,尝试补 BV1 前缀(B站 bvid 常见为 BV1 + 9位)
    if (s.length in 6..11 && s.all { it.isLetterOrDigit() }) return "BV1$s"
    return s
}

class BiliVMFactory(private val c: Context) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        BiliViewModel(BiliDb.get(c), c.applicationContext) as T
}

// ---------- 三个 Tab 屏幕 ----------
/** 播放请求:目标视频 + 连播列表(播放完自动播下一个) + 本地缓存路径(离线播放) */
data class PlayReq(val video: Video, val playlist: List<Video> = emptyList(), val localPath: String? = null)

@Composable
fun HomeScreen(vm: BiliViewModel,
               onPlay: (Video, List<Video>) -> Unit = { _, _ -> },
               isTablet: Boolean = false,
               listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
               gridState: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()) {
    var input by rememberSaveable { mutableStateOf(vm.homeKeyword) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showAddUp by rememberSaveable { mutableStateOf(false) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = rememberCoroutineScope()
    fun scrollToTop() { scope.launch { if (isTablet) gridState.scrollToItem(0) else listState.scrollToItem(0) } }

    val upName = remember(vm.ups) { vm.ups.associate { it.id to it.name } }
    val selectedUps = vm.homeFilterMids.intersect(upName.keys)
    val filterCount = listOf(vm.homeSortMode != 0, selectedUps.isNotEmpty(), vm.watchFilter != 0).count { it }
    val hasSearch = vm.homeKeyword.isNotBlank() || vm.homeBvidMode
    fun resetFilters() {
        vm.homeSortMode = 0
        vm.homeFilterMids = emptySet()
        vm.watchFilter = 0
    }
    fun clearSearch() {
        input = ""
        vm.homeKeyword = ""
        vm.homeBvidMode = false
        vm.bvidResult = null
    }
    fun doSearch() {
        val query = input.trim()
        val code = Regex("(?i)^BV[A-Z0-9]{6,12}$")
        val candidate = query.substringBefore('?').trimEnd('/').substringAfterLast('/')
        val isBvid = code.matches(candidate) && (candidate == query || query.contains("bilibili.com/video/", true))
        focus.clearFocus()
        if (isBvid) {
            if (vm.searching) return
            vm.homeBvidMode = true
            vm.homeKeyword = ""
            vm.bvidResult = null
            vm.searchByBvid("BV" + candidate.drop(2))
        } else {
            vm.homeBvidMode = false
            vm.homeKeyword = query
        }
        scrollToTop()
    }
    BackHandler(enabled = showAddUp || hasSearch || filterCount > 0) {
        when {
            showAddUp -> showAddUp = false
            hasSearch -> { clearSearch(); scrollToTop() }
            else -> { resetFilters(); scrollToTop() }
        }
    }
    if (showAddUp) {
        AddUpScreen(vm, onBack = { showAddUp = false })
        return
    }

    val feed = remember(vm.feedVids, selectedUps, vm.homeKeyword, vm.homeSortMode, vm.watchFilter, vm.watchedIds) {
        val words = vm.homeKeyword.split(Regex("\\s+")).filter { it.isNotBlank() }
        val base = vm.feedVids.filter { v ->
            (selectedUps.isEmpty() || v.upId in selectedUps) &&
                (words.isEmpty() || words.any { v.title.contains(it, ignoreCase = true) }) &&
                when (vm.watchFilter) {
                    1 -> v.id !in vm.watchedIds
                    2 -> v.id in vm.watchedIds
                    else -> true
                }
        }
        when (vm.homeSortMode) {
            1 -> base.sortedByDescending { it.playCount }
            2 -> base.sortedByDescending { it.pubdate }
            else -> base
        }
    }
    val resumeItems = remember(vm.history, vm.vids, vm.favs, vm.bvidResult, vm.seasonVideos, vm.favFolderVideos) {
        val videos = (vm.bvidResult?.let { listOf(it) }.orEmpty() + vm.seasonVideos + vm.favFolderVideos + vm.vids + vm.favs)
            .associateBy { it.id }
        vm.history.asSequence().filter { it.secs > 0 && !it.learned && !it.hidden }.mapNotNull { watch ->
            videos[watch.videoId]?.takeIf { it.bvid.isNotBlank() }?.let { v ->
                v.copy(cid = watch.cid.takeIf { it > 0L } ?: v.cid) to watch
            }
            // v2.6.0: 不再截到 3 条——封面卡很窄，一屏能放 4~5 个，横向还能继续滑。
        }.take(30).toList()
    }

    if (showFilters) {
        HomeFilterDialog(vm, onReset = { resetFilters(); scrollToTop() }, onClose = {
            showFilters = false
            scrollToTop()
        })
    }
    Box(Modifier.fillMaxSize()) {
        val result = vm.bvidResult
        val shown = if (vm.homeBvidMode) listOfNotNull(result).takeUnless { vm.searching }.orEmpty() else feed
        val statusLine = when {
            vm.syncing -> vm.msg
            vm.checking -> "正在检查订阅更新…"
            vm.updateFailed && vm.newCount > 0 -> "发现 ${vm.newCount} 个新视频 · 部分订阅更新失败"
            vm.updateFailed -> "订阅更新失败，可重试"
            vm.newCount > 0 -> "发现 ${vm.newCount} 个新视频"
            else -> "${vm.ups.size} 位订阅 UP 主 · ${feed.size} 个视频"
        }

        // v3.5.0：主界面改 PiliGlass 风格——顶栏是浮动在内容上的白色胶囊
        // （分段标签 + 右侧操作胶囊 + 胶囊搜索框），列表从下面滚过去。
        var topBarH by remember { mutableIntStateOf(0) }
        val topBar: @Composable () -> Unit = {
            Column(
                Modifier.fillMaxWidth()
                    .onSizeChanged { topBarH = it.height }
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // PiliGlass tab strip：白色胶囊 + 选中胶囊（secondaryContainer）
                    Row(
                        Modifier.height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(50))
                            .padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("全部", "未看", "已看").forEachIndexed { i, label ->
                            val sel = vm.watchFilter == i
                            Box(
                                Modifier.fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (sel) MaterialTheme.colorScheme.secondaryContainer
                                        else Color.Transparent
                                    )
                                    .teakClickable {
                                        vm.watchFilter = i
                                        scrollToTop()
                                    }
                                    .padding(horizontal = 15.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (sel) MaterialTheme.colorScheme.onSecondaryContainer else C.t2,
                                    fontSize = 14.sp,
                                    fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal
                                )
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    // PiliGlass action capsule：添加 UP + 筛选
                    Row(
                        Modifier.height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(50))
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).teakClickable { showAddUp = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "添加 UP 主", tint = C.t1, modifier = Modifier.size(21.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).teakClickable { showFilters = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Tune, contentDescription = "筛选", tint = C.t1, modifier = Modifier.size(19.dp))
                        }
                    }
                }
                // 搜索框：PiliGlass 的全圆角白色胶囊
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = C.t1, fontSize = 15.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(C.brand),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { doSearch() }),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Row(
                                Modifier
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(50))
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Search, null, tint = C.t2, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Box(Modifier.weight(1f)) {
                                    if (input.isEmpty()) {
                                        Text("搜索订阅视频 / BV 号", color = C.t3.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 1)
                                    }
                                    inner()
                                }
                                if (input.isNotEmpty()) {
                                    Icon(
                                        Icons.Filled.Close, "清空", tint = C.t2,
                                        modifier = Modifier.size(16.dp).clip(CircleShape)
                                            .teakClickable { input = ""; vm.homeKeyword = ""; vm.homeBvidMode = false; vm.bvidResult = null; scrollToTop() }
                                    )
                                }
                            }
                        }
                    )
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .teakClickable { doSearch() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Search, contentDescription = "搜索",
                            tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp)
                        )
                    }
                }
                // 状态说明（PiliGlass caption：13sp，低调）
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(statusLine, color = C.t2, fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                if (hasSearch || filterCount > 0) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (hasSearch) PiliFilterPill("“${vm.homeKeyword.ifBlank { vm.bvidResult?.bvid ?: "BV" }}”", true) {
                            clearSearch(); scrollToTop()
                        }
                        if (selectedUps.isNotEmpty()) PiliFilterPill("${selectedUps.size} 位 UP 主", true) { showFilters = true }
                        if (vm.watchFilter != 0) PiliFilterPill(if (vm.watchFilter == 1) "未看" else "已看", true) { vm.watchFilter = 0 }
                        if (vm.homeSortMode != 0) PiliFilterPill(if (vm.homeSortMode == 1) "按播放量" else "按发布时间", true) { vm.homeSortMode = 0 }
                        PiliFilterPill("清除筛选", false) { resetFilters(); clearSearch() }
                    }
                }
            }
        }

        val listHeader: @Composable () -> Unit = {
            Column {
                if (!hasSearch && filterCount == 0 && resumeItems.isNotEmpty()) {
                    TeakSectionTitle(
                        title = "继续学习",
                        action = "${resumeItems.size} 个",
                        onAction = { onPlay(resumeItems.first().first, listOf(resumeItems.first().first)) },
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(resumeItems, key = { it.first.id }) { (video, watch) ->
                            ResumeCard(video, watch,
                                onClick = { onPlay(video, listOf(video)) },
                                onRemove = { vm.hideFromResume(video.id) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            vm.homeBvidMode -> "BV 查找结果"
                            hasSearch -> "搜索结果"
                            else -> "订阅视频"
                        },
                        color = C.t1, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (!hasSearch && !vm.homeBvidMode) {
                        Text(
                            if (vm.checking || vm.syncing) "检查中…" else "检查更新",
                            color = if (vm.checking || vm.syncing) C.t3 else C.brand,
                            fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                .teakClickable(enabled = !vm.checking && !vm.syncing) { vm.checkUpdates() }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                when {
                    vm.homeBvidMode && vm.searching -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(26.dp), color = Teak.accent, strokeWidth = 2.dp)
                    }
                    vm.homeBvidMode && result == null -> HomeEmptyCard(
                        title = vm.bvidSearchError.ifBlank { "没有找到这个视频" },
                        hint = "确认 BV 号是否完整，或在 B 站网页端复制分享链接再粘贴。",
                    )
                    !vm.homeBvidMode && vm.ups.isEmpty() -> HomeEmptyCard(
                        title = "先添加几位 UP 主",
                        hint = "订阅后这里会按发布时间排出新投稿；也可以直接搜索 BV 号看单个视频。",
                        action = "添加 UP 主",
                        onAction = { vm.searchResults = emptyList(); showAddUp = true },
                    )
                    !vm.homeBvidMode && feed.isEmpty() -> HomeEmptyCard(
                        title = if (hasSearch || filterCount > 0) "没有匹配的视频" else "暂无订阅视频",
                        hint = if (hasSearch || filterCount > 0) "换个关键词，或把筛选清掉再试。" else "点右上角 + 添加 UP 主。",
                        action = if (hasSearch || filterCount > 0) "清除筛选" else null,
                        onAction = { resetFilters(); clearSearch() },
                    )
                }
            }
        }

        val localDensity = androidx.compose.ui.platform.LocalDensity.current
        val topInset = with(localDensity) { topBarH.toDp() }
        val barHeightPx = topBarH
        if (isTablet) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(236.dp), state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 10.dp, top = topInset + 8.dp, end = 10.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "home-top", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    listHeader()
                }
                gridItems(shown, key = { it.id }) { v ->
                    Box(Modifier.padding(horizontal = 6.dp)) {
                        PiliVideoCard(v, upName[v.upId].orEmpty(), onClick = { onPlay(v, shown) },
                            onToggleFav = if (vm.homeBvidMode) null else { { vm.toggleFavorite(v) } },
                            watched = v.id in vm.watchedIds)
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = topInset + 8.dp, bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(key = "home-list-header") { listHeader() }
                items(shown, key = { it.id }) { v ->
                    Box(Modifier.padding(horizontal = 14.dp)) {
                        PiliVideoRow(v, upName[v.upId].orEmpty(), onClick = { onPlay(v, shown) },
                            onToggleFav = if (vm.homeBvidMode) null else { { vm.toggleFavorite(v) } },
                            watched = v.id in vm.watchedIds)
                    }
                }
            }
        }
        // 浮动顶栏 + 顶部渐隐遮罩（PiliGlass：内容从玻璃/胶囊下方滚过）
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .height(with(localDensity) { barHeightPx.toDp() } + 18.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()) { topBar() }
    }
    // v2.7.0: 首页 AI 悬浮岛已上移到 Main（玻璃采样层之外），这里不再重复渲染。
}

@Composable
private fun HomeEmptyCard(
    title: String,
    hint: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    TeakCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        contentPadding = PaddingValues(20.dp),
    ) {
        Text(title, color = Teak.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(hint, color = Teak.sub, fontSize = 12.sp, lineHeight = 18.sp)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            TeakPrimaryButton(action, onClick = onAction)
        }
    }
}


@Composable
private fun HomeFilterDialog(vm: BiliViewModel, onReset: () -> Unit, onClose: () -> Unit) {
    val sortLabels = listOf("综合", "播放量", "发布时间")
    val watchLabels = listOf("全部", "未看", "已看")
    TeakDialog(onDismissRequest = onClose, containerColor = C.card,
        title = { Text("筛选订阅视频", color = C.t1) },
        confirmButton = { TextButton(onClick = onClose) { Text("完成", color = C.t1) } },
        dismissButton = { TextButton(onClick = onReset) { Text("重置", color = C.t2) } },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    Text("排序", color = C.t2, fontSize = 12.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        sortLabels.forEachIndexed { index, label ->
                            HomeFilterChip(label, vm.homeSortMode == index) { vm.homeSortMode = index }
                        }
                    }
                }
                item {
                    Text("观看状态", color = C.t2, fontSize = 12.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        watchLabels.forEachIndexed { index, label ->
                            HomeFilterChip(label, vm.watchFilter == index) { vm.watchFilter = index }
                        }
                    }
                }
                if (vm.upGroups.isNotEmpty()) item {
                    Text("分组", color = C.t2, fontSize = 12.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        vm.upGroups.forEach { group ->
                            val mids = vm.ups.filter { it.grp == group }.map { it.id }.toSet()
                            val selected = vm.homeFilterMids == mids
                            HomeFilterChip(group, selected) { vm.homeFilterMids = if (selected) emptySet() else mids }
                        }
                    }
                }
                item { Text("UP 主（可多选）", color = C.t2, fontSize = 12.sp) }
                items(vm.ups, key = { it.id }) { up ->
                    val selected = up.id in vm.homeFilterMids
                    val toggle = { vm.homeFilterMids = if (selected) vm.homeFilterMids - up.id else vm.homeFilterMids + up.id }
                    Row(Modifier.fillMaxWidth().teakClickable(onClick = toggle).heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected, onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = C.block, checkmarkColor = C.onBlock, uncheckedColor = C.t2))
                        Text(up.name, color = C.t1, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        })
}

@Composable
private fun HomeFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    // v3.1.0：M3 FilterChip 换成 bdFun 胶囊 chip
    TeakChip(label, selected, onClick)
}

@Composable
private fun VideoCardVertical(v: Video, upName: String, onClick: () -> Unit, onToggleFav: (() -> Unit)?, watched: Boolean = false) {
    // v3.3.0：记住这张卡在窗口里的位置，播放器进场时从它放大到全屏
    var cardBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    // bdFun：整张白卡、封面顶到边、正文 15sp、说明 11sp，阴影几乎看不见。
    TeakCard(
        modifier = Modifier.fillMaxWidth()
            .onGloballyPositioned { cardBounds = it.boundsInWindow() },
        contentPadding = PaddingValues(0.dp),
        onClick = { VideoOpenMotion.mark(cardBounds); onClick() },
    ) {
        VideoThumbnail(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f), 672, 378)
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 11.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    v.title, color = Teak.ink, fontSize = 15.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onToggleFav != null) FavoriteButton(v.favorite, onToggleFav)
            }
            Spacer(Modifier.height(4.dp))
            VideoMetadata(v, upName, watched)
        }
    }
}

@Composable
fun VideoRow(v: Video, upName: String = "", onClick: () -> Unit = {}, onToggleFav: (() -> Unit)? = null,
             watched: Boolean = false, detail: String? = null, progress: Float? = null) {
    // 横向卡：128dp 封面 + 两行标题，卡与卡之间靠留白分隔，不加边框。
    var rowBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    TeakCard(
        modifier = Modifier.fillMaxWidth()
            .onGloballyPositioned { rowBounds = it.boundsInWindow() },
        contentPadding = PaddingValues(0.dp),
        onClick = { VideoOpenMotion.mark(rowBounds); onClick() },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp, bottom = 10.dp,
                    end = if (onToggleFav == null) 12.dp else 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (v.pic.isNotBlank()) {
                    VideoThumbnail(
                        v,
                        Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)),
                        320, 180,
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        v.title, color = Teak.ink, fontSize = 14.sp, lineHeight = 19.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    VideoMetadata(v, upName, watched, detail)
                }
                if (onToggleFav != null) FavoriteButton(v.favorite, onToggleFav)
            }
            if (progress != null) LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) },
                color = Teak.accent, trackColor = Teak.line, modifier = Modifier.fillMaxWidth().height(3.dp))
        }
    }
}

/**
 * v2.6.0: 「继续学习」的封面卡。
 * 只留封面：这一排是用来「认出刚才看到哪儿」的，标题只会被截成两行废话，还挤掉了能放的数量。
 * 右上角 × 直接把这集从继续学习里拿掉（不动已完成统计）。
 */
@Composable
private fun ResumeCard(v: Video, watch: Watch, onClick: () -> Unit, onRemove: () -> Unit) {
    Box(
        Modifier.width(168.dp).aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(18.dp))
            .background(C.soft)
            .teakClickable(onClick = onClick)
    ) {
        if (v.pic.isNotBlank()) AsyncImage(
            model = coverThumb(v.pic, 360, 203), contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()
        )
        // 进度条贴着底边，代替原来的「看到 12:34」文字
        if (watch.progress > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp)
                .background(Color.Black.copy(alpha = 0.32f)))
            Box(Modifier.align(Alignment.BottomStart)
                .fillMaxWidth((watch.progress / 100f).coerceIn(0f, 1f)).height(3.dp)
                .background(C.brand))
        }
        if (v.durationSec > 0) Surface(
            color = Color.Black.copy(alpha = 0.72f), shape = RoundedCornerShape(4.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
        ) {
            Text(formatVideoTime(v.durationSec.toLong()), color = Color.White, fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp)
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.46f))
                .clickable(onClickLabel = "从继续学习移除", onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Close, contentDescription = "从继续学习移除",
                tint = Color.White, modifier = Modifier.size(13.dp))
        }
    }
}

@Composable
private fun PiliProfileStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = C.t1, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(label, color = C.t2, fontSize = 11.sp)
    }
}

@Composable
private fun PiliShortcut(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
                         modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.teakClickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(value, color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(label, color = C.t2, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun PiliFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
            .teakClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else C.t2,
            fontSize = 12.sp, fontWeight = FontWeight.Medium
        )
    }
}

/** v3.5.0：PiliGlass 首页横向视频卡（无阴影/无白卡，封面 12dp 圆角，正文 15sp）。 */
@Composable
private fun PiliVideoRow(
    v: Video,
    upName: String,
    onClick: () -> Unit,
    onToggleFav: (() -> Unit)?,
    watched: Boolean = false,
    detail: String? = null,
    progress: Float? = null,
) {
    var rowBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    Column(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { rowBounds = it.boundsInWindow() }
            .teakClickable { VideoOpenMotion.mark(rowBounds); onClick() }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (v.pic.isNotBlank()) {
                VideoThumbnail(
                    v,
                    Modifier.width(142.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
                    420, 236,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    v.title, color = C.t1, fontSize = 15.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    upName.takeIf { it.isNotBlank() },
                    detail,
                    "${fmtPlay(v.playCount)} 播放".takeIf { v.playCount > 0 },
                    "已看".takeIf { watched },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        meta, color = C.t2, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onToggleFav != null) FavoriteButton(v.favorite, onToggleFav)
        }
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().height(3.dp)
            )
        }
    }
}

/** v3.5.0：PiliGlass 平板双列视频卡（封面 12dp 圆角，透明底）。 */
@Composable
private fun PiliVideoCard(
    v: Video,
    upName: String,
    onClick: () -> Unit,
    onToggleFav: (() -> Unit)?,
    watched: Boolean = false,
) {
    var cardBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    Column(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { cardBounds = it.boundsInWindow() }
            .teakClickable { VideoOpenMotion.mark(cardBounds); onClick() }
    ) {
        VideoThumbnail(
            v,
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
            672, 378,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    v.title, color = C.t1, fontSize = 15.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    upName.takeIf { it.isNotBlank() },
                    "${fmtPlay(v.playCount)} 播放".takeIf { v.playCount > 0 },
                    "已看".takeIf { watched },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(meta, color = C.t2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (onToggleFav != null) FavoriteButton(v.favorite, onToggleFav)
        }
    }
}

@Composable
private fun VideoThumbnail(v: Video, modifier: Modifier, width: Int, height: Int) {    Box(modifier.background(C.soft), contentAlignment = Alignment.Center) {
        if (v.pic.isNotBlank()) AsyncImage(model = coverThumb(v.pic, width, height), contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (v.durationSec > 0) Surface(
            color = Color.Black.copy(alpha = 0.8f), shape = RoundedCornerShape(4.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
        ) {
            Text(formatVideoTime(v.durationSec.toLong()), color = Color.White, fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
        }
    }
}

@Composable
private fun VideoMetadata(v: Video, upName: String, watched: Boolean, detail: String? = null) {
    val metadata = listOfNotNull(upName.takeIf { it.isNotBlank() }, detail,
        "已看".takeIf { watched }, "${v.pages} P".takeIf { v.pages > 1 },
        "${fmtPlay(v.playCount)} 播放".takeIf { v.playCount > 0 })
    if (metadata.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (upName.isNotBlank()) {
                Box(
                    Modifier.clip(RoundedCornerShape(5.dp)).background(Teak.accentSoft)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text("UP", color = Teak.accent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(4.dp))
            }
            Text(
                metadata.joinToString("  ·  "), color = Teak.sub, fontSize = 11.sp,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FavoriteButton(favorite: Boolean, onClick: () -> Unit) {
    val label = if (favorite) "取消收藏" else "收藏"
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
        Text(if (favorite) "★" else "☆", color = if (favorite) C.t1 else C.t2, fontSize = 20.sp)
    }
}

private fun formatVideoTime(seconds: Long): String {
    val minute = (seconds / 60 % 60).toString().padStart(2, '0')
    val second = (seconds % 60).toString().padStart(2, '0')
    return if (seconds >= 3600) "${seconds / 3600}:$minute:$second" else "$minute:$second"
}

/** UP 头像(圆形,无头像用正色占位 + 首字) */
@Composable
private fun UpAvatar(face: String, name: String, size: androidx.compose.ui.unit.Dp) {
    if (face.isNotEmpty()) {
        AsyncImage(model = coverThumb(face, 96, 96), contentDescription = name,
            modifier = Modifier.size(size).clip(CircleShape).background(C.line))
    } else {
        Box(Modifier.size(size).clip(CircleShape).background(C.line),
            contentAlignment = Alignment.Center) {
            Text(name.take(1), color = C.t2, fontSize = (size.value * 0.4f).sp)
        }
    }
}

private fun fmtPlay(c: Long): String = when {
    c >= 100000000 -> "%.1f亿".format(c / 100000000.0)
    c >= 10000 -> "%.1f万".format(c / 10000.0)
    else -> c.toString()
}

@Composable
fun QueueScreen(vm: BiliViewModel) {
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Text("待学习队列(骨架) · 精读需写总结", color = C.t2, fontSize = 12.sp)
        Text("已学习队列 · 0", color = C.t2, fontSize = 12.sp)
    }
}

/** v0.6.6: 学习报告卡片——接本地 Watch 记录 + 番茄钟会话，真实统计，无后端依赖。 */
@Composable
fun ReportScreen(vm: BiliViewModel, onBack: () -> Unit = {}) {
    val ctx = LocalContextSafe()
    var watches by remember { mutableStateOf<List<com.bililite.data.Watch>>(emptyList()) }
    var sessions by remember { mutableStateOf<List<com.bililite.pomodoro.FocusSession>>(emptyList()) }
    LaunchedEffect(Unit) {
        watches = withContext(Dispatchers.IO) { com.bililite.data.BiliDb.get(ctx).watchDao().all() }
        com.bililite.pomodoro.PomodoroStore.load(ctx)
        sessions = com.bililite.pomodoro.PomodoroStore.loadSessions(ctx)
    }
    val now = System.currentTimeMillis()
    val dayMs = 24L * 60 * 60 * 1000
    val todayStart = now - now % dayMs
    val weekStart = todayStart - 6 * dayMs

    val learnedTotal = watches.count { it.learned }
    val weekSecs = watches.filter { it.startedAt >= weekStart }.sumOf { it.secs }
    val weekHours = weekSecs / 3600f
    val avgProgress = if (watches.isNotEmpty()) watches.sumOf { it.progress } / watches.size else 0
    val todayFocusMin = sessions.filter { it.startMs >= todayStart && it.completed }.sumOf { it.minutes }

    // 近 7 天每天专注分钟
    val perDay = (0..6).map { d ->
        val start = todayStart - d * dayMs
        val end = start + dayMs
        sessions.filter { it.completed && it.startMs in start until end }.sumOf { it.minutes }
    }.reversed()

    Column(Modifier.fillMaxSize().teakEnter().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = C.t1)
            }
            TeakHeadTitle("学习报告 · 本周")
        }
        Spacer(Modifier.height(12.dp))
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("学习时长 %.1f 小时 · 已学 %d · 精读 %d · 平均完成度 %d%%".format(
                    weekHours, watches.size, learnedTotal, avgProgress), color = C.t2, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text("今日专注 %d 分钟".format(todayFocusMin), color = C.t3, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("近 7 天专注（分钟）", color = C.t1, fontSize = 14.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Spacer(Modifier.height(14.dp))
                val maxDay = (perDay.maxOrNull() ?: 0).coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom) {
                    perDay.forEachIndexed { idx, minutes ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth(0.6f)
                                .height((120f * minutes / maxDay).dp.coerceAtLeast(2.dp))
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (idx == 6) C.block else C.line))
                            Spacer(Modifier.height(4.dp))
                            Text("D-${6 - idx}", color = C.t2, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}


// ============================================================================
// v2.3.1: 丰富版学习报告（对齐官方样式）
// 原则：只增添代码，不动后端、不动原 ReportScreen、不动数据层。
// 数据全部来自本地：watch(观看记录) / video(aid→upId) / up(upId→名称) / 番茄钟会话。
// 说明：Watch 表只存 aid，UP 主名需经 Video→Up 关联；关联不到的记录不计入 UP 榜。
// ============================================================================
private fun fmtStudyDur(secs: Long): String {
    val h = secs / 3600
    val m = (secs % 3600) / 60
    val ss = secs % 60
    return when {
        h > 0 -> "$h 小时 ${m} 分"
        m > 0 -> "$m 分 ${ss} 秒"
        else -> "$ss 秒"
    }
}

@Composable
fun RichReportScreen(vm: BiliViewModel, onBack: () -> Unit = {}) {
    val ctx = LocalContextSafe()
    var watches by remember { mutableStateOf<List<com.bililite.data.Watch>>(emptyList()) }
    var videos by remember { mutableStateOf<List<com.bililite.data.Video>>(emptyList()) }
    var ups by remember { mutableStateOf<List<com.bililite.data.Up>>(emptyList()) }
    var sessions by remember { mutableStateOf<List<com.bililite.pomodoro.FocusSession>>(emptyList()) }
    LaunchedEffect(Unit) {
        val w = withContext(Dispatchers.IO) { com.bililite.data.BiliDb.get(ctx).watchDao().all() }
        val u = withContext(Dispatchers.IO) { com.bililite.data.BiliDb.get(ctx).upDao().all() }
        val v = withContext(Dispatchers.IO) {
            if (u.isEmpty()) emptyList<com.bililite.data.Video>()
            else com.bililite.data.BiliDb.get(ctx).videoDao().byUps(u.map { it.id })
        }
        watches = w; ups = u; videos = v
        com.bililite.pomodoro.PomodoroStore.load(ctx)
        sessions = com.bililite.pomodoro.PomodoroStore.loadSessions(ctx)
    }

    val now = System.currentTimeMillis()
    val dayMs = 24L * 60 * 60 * 1000
    val todayStart = now - now % dayMs
    val weekStart = todayStart - 6 * dayMs

    // ---- 概览（v3.5.1：按真实观看时长统计，不再把断点位置当观看时长）----
    fun watchedAt(w: com.bililite.data.Watch): Long =
        if (w.lastWatchedAt > 0L) w.lastWatchedAt else w.startedAt
    fun realSecs(w: com.bililite.data.Watch): Long =
        if (w.watchedSecs > 0L) w.watchedSecs else 0L

    val weekWatches = watches.filter { watchedAt(it) >= weekStart }
    val weekSecs = weekWatches.sumOf { realSecs(it) }
    val halfDone = watches.count { it.progress in 1..89 }

    // ---- 近 7 天：每天真实观看秒数（柱高 + 顶部分钟数 + M/d 日期）----
    val perDaySecs = (0..6).map { d ->
        val st = todayStart - d * dayMs
        val en = st + dayMs
        watches.filter { watchedAt(it) in st until en }.sumOf { realSecs(it) }
    }.reversed()
    val dayLabels = (0..6).map { d ->
        java.text.SimpleDateFormat("M/d", java.util.Locale.getDefault()).format(java.util.Date(todayStart - d * dayMs))
    }.reversed()
    val focusToday = sessions.filter { it.startMs >= todayStart && it.completed }.sumOf { it.minutes }

    // ---- 连续学习：按「当天是否有新的学习记录」往前数 ----
    val hasToday = watches.any { watchedAt(it) >= todayStart }
    var streak = 0
    var cursor = if (hasToday) todayStart else todayStart - dayMs
    while (true) {
        val en = cursor + dayMs
        if (watches.any { watchedAt(it) in cursor until en }) { streak++; cursor -= dayMs } else break
    }
    val streakTitle = if (hasToday) "已连续学习 $streak 天" else "今天还没开始"

    // ---- 学习最多的 UP 主：aid→Video→upId→Up.name ----
    val upNameById = ups.associate { it.id to it.name }
    val videoById = videos.associateBy { it.id }
    val upRank = watches.groupBy { w -> videoById[w.videoId]?.upId.orEmpty() }
        .mapNotNull { (upId, ws) ->
            if (upId.isBlank()) null else upNameById[upId]?.let { name ->
                // 只统计订阅 UP 主的视频（videos 已按订阅列表过滤），按真实停留时长排序
                Triple(name, ws.size, ws.sumOf { realSecs(it) })
            }
        }
        .sortedByDescending { it.third }
        .take(5)

    val blue = Color(0xFF4A9EFF)
    val blueDim = Color(0xFF3C63B8)

    Column(Modifier.fillMaxSize().teakEnter().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = C.t1)
            }
            TeakHeadTitle("学习报告")
            Text(" · 本周", color = C.t2, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))

        // 概览卡
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("新开始学习 ${weekWatches.size} 个视频 · 进度时长 ${fmtStudyDur(weekSecs)}",
                    color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text("有 $halfDone 个视频学到一半，别忘了收尾", color = C.t2, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text("今日专注 $focusToday 分钟", color = C.t3, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))

        // 最近 7 天柱状图
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("最近 7 天", color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(18.dp))
                val maxDay = (perDaySecs.maxOrNull() ?: 0).coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom) {
                    perDaySecs.forEachIndexed { idx, secs ->
                        val min = secs / 60
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)) {
                            Text(if (min > 0) "${min}m" else "", color = C.t2, fontSize = 11.sp)
                            Spacer(Modifier.height(4.dp))
                            Box(Modifier.fillMaxWidth(0.55f)
                                .height((110f * secs / maxDay).dp.coerceAtLeast(3.dp))
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (idx == 6) blue else blueDim))
                            Spacer(Modifier.height(6.dp))
                            Text(dayLabels[idx], color = C.t2, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        // 连续学习
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("连续学习", color = C.t2, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text(streakTitle, color = C.t1, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("按每天是否有新的学习记录统计", color = C.t3, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))

        // 学习最多的 UP 主
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("学习最多的 UP 主", color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                if (upRank.isEmpty()) {
                    Text("暂无数据 · 学习订阅 UP 主的视频后会显示", color = C.t3, fontSize = 12.sp)
                } else {
                    upRank.forEachIndexed { idx, item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${idx + 1}", color = C.t3, fontSize = 14.sp, modifier = Modifier.width(22.dp))
                            Text(item.first, color = C.t1, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text("${item.second} 个 · ${fmtStudyDur(item.third)}", color = C.t2, fontSize = 12.sp)
                        }
                        if (idx < upRank.size - 1) Spacer(Modifier.height(2.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("时长为真实累计播放秒数（拖动进度不计）；「学习最多的 UP 主」只统计订阅 UP 主的视频，按停留时长排序。",
            color = C.t3, fontSize = 11.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(8.dp))
    }
}


@Composable
fun ProfileScreen(vm: BiliViewModel, onLoggedOut: () -> Unit = {},
                  onPlay: (Video, List<Video>) -> Unit = { _, _ -> },
                  onPlayWithCid: (Video, Long, Long, List<Video>) -> Unit = { _, _, _, _ -> },
                  onPlayBookmark: (Video, Long, Long, List<Video>) -> Unit = { _, _, _, _ -> },
                  onPlayCache: (Video, String) -> Unit = { _, _ -> },
                  onOpenAiNotes: () -> Unit = {},
                  onOpenScreenshots: () -> Unit = {},
                  onOpenPomodoro: () -> Unit = {},
                  guestMode: Boolean = false,
                  onLogin: () -> Unit = {}) {
    val ctx = LocalContextSafe()
    var showManage by rememberSaveable { mutableStateOf(false) }
    var showAccount by rememberSaveable { mutableStateOf(false) }
    var showFavs by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showBookmarks by rememberSaveable { mutableStateOf(false) }
    // v3.0.0: BiliLearn 学习笔记库 + 从库中打开的笔记
    var showLearnLibrary by rememberSaveable { mutableStateOf(false) }
    var openedLearnNote by remember { mutableStateOf<com.bililite.learn.LearnNote?>(null) }
    var showDisclaimer by rememberSaveable { mutableStateOf(false) }
    // v1.2.0 feat: 合集浏览状态提升到 VM，播放返回后能恢复；下次进入合集自动定位上次集
    var showSeasons by rememberSaveable { mutableStateOf(vm.seasonReturnOpen) }
    LaunchedEffect(vm.seasonReturnOpen) { if (vm.seasonReturnOpen) showSeasons = true }
    var showCloudFav by rememberSaveable { mutableStateOf(false) }     // v0.3: 云端收藏夹
    var showCache by rememberSaveable { mutableStateOf(false) }        // v0.4.1: 离线缓存
    var showSync by rememberSaveable { mutableStateOf(false) }         // v0.4.4: 数据同步/日志
    var showPlugins by rememberSaveable { mutableStateOf(false) }      // 插件系统:插件管理
    var showReport by rememberSaveable { mutableStateOf(false) }        // v0.6.6: 学习报告
    var showLoginPrompt by rememberSaveable { mutableStateOf(false) }   // v0.8.2: 游客登录引导
    // v2.0 fix: 游客不能使用任何 AI 功能——AI 笔记库入口单独提示
    var showAiGuestPrompt by rememberSaveable { mutableStateOf(false) }
    // v2.2 feat: AI 设置页 + AI 积分（余额/签到/明细）
    var showAiSettings by rememberSaveable { mutableStateOf(false) }
    // v2.3 feat: PIN 码设置入口（我的 → AI 服务）
    var showPinSetup by rememberSaveable { mutableStateOf(false) }
    var showCredits by rememberSaveable { mutableStateOf(false) }
    // v3.7.0: 学习日历（签到后弹出，也可手动打开）
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    // v2.4.1: 账号绑定页（手动填 UID，强制在后端建号）
    var showAccountBind by rememberSaveable { mutableStateOf(false) }
    // v3.6.3: 内测（beta）通道开关
    var showBeta by rememberSaveable { mutableStateOf(false) }
    var betaOn by remember { mutableStateOf(com.bililite.core.BackendApi.isBetaUser(ctx)) }
    var betaBusy by remember { mutableStateOf(false) }
    var betaMsg by remember { mutableStateOf("") }
    val betaScope = rememberCoroutineScope()
    // 进页面时与云端对齐一次内测身份（后端为准）
    LaunchedEffect(guestMode) {
        if (!guestMode) {
            try { betaOn = com.bililite.core.BackendApi.betaGet(ctx) } catch (_: Exception) {}
        }
    }
    var credits by remember { mutableStateOf<Double?>(null) }
    var streak by remember { mutableIntStateOf(0) }
    var checkedToday by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var checkinToast by remember { mutableStateOf("") }
    var creditLedger by remember { mutableStateOf<org.json.JSONArray?>(null) }
    var creditLoadFailed by remember { mutableStateOf(false) }
    var creditLoadError by remember { mutableStateOf("") }
    var creditReload by remember { mutableIntStateOf(0) }
    val creditScope = rememberCoroutineScope()
    var biliCookieCheck by remember { mutableStateOf(0) }   // v2.3.4: B站 cookie 健康检查触发器
    var biliCookieBad by remember { mutableStateOf(false) }  // 仅提示，不影响后端连接
    // B站 cookie 是否过期——独立于后端连接。只影响清晰度/收藏等 B站 功能，重登可选。
    // v2.5: 只有「确认失效」才提示；风控/网络不确定、或近期有成功记录时不打扰。
    LaunchedEffect(guestMode, biliCookieCheck) {
        if (!guestMode) {
            biliCookieBad = com.bililite.core.BackendApi.biliCookieState(ctx) ==
                com.bililite.core.BackendApi.BiliCookieState.EXPIRED
        }
    }
    // v2.3.4 连接机制：非游客（本地有 B站 UID）→ 后端 100% 可连，与 B站 cookie 死活无关。
    // ensureRegistered 只认本地 UID + 自动注册；creditsOrReauth 处理 token 失效自愈。
    // 报错只涉及网络/后端，绝不再扯 B站 登录。
    LaunchedEffect(guestMode, creditReload) {
        if (!guestMode) {
            creditLoadFailed = false
            creditLoadError = ""
            // 网络抖动自动重试 2 次
            var lastErr: Exception? = null
            for (attempt in 0..2) {
                try {
                    com.bililite.core.BackendApi.ensureRegistered(ctx)
                    val j = com.bililite.core.BackendApi.creditsOrReauth(ctx)
                    credits = j.optDouble("credits", 0.0)
                    // v3.5.1: 后端下发 tier 时同步本地展示（free/plus/pro）
                    com.bililite.core.UserTierStore.syncFrom(ctx, j.optString("tier", ""))
                    // v3.5.2: 同步额度快照，供 AI 对话 / 我的页展示 ChatGPT 同款用量进度
                    com.bililite.core.QuotaStore.saveFrom(ctx, j)
                    streak = j.optInt("streak", 0)
                    creditLedger = j.optJSONArray("ledger")
                    checkedToday = j.optString("lastCheck") ==
                        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                            .apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai") }
                            .format(java.util.Date())
                    lastErr = null
                    break
                } catch (e: Exception) {
                    lastErr = e
                    if (attempt < 2) kotlinx.coroutines.delay(900L)
                }
            }
            val err = lastErr
            if (err != null) {
                creditLoadFailed = true
                creditLoadError = when (err) {
                    is java.net.UnknownHostException -> "域名解析失败（DNS），请检查网络后重试"
                    is java.net.SocketTimeoutException -> "连接超时，请检查网络后重试"
                    is java.net.ConnectException -> "无法连接服务器，请检查网络后重试"
                    is com.bililite.core.BackendApi.CreditsRequired -> "积分不足"
                    is com.bililite.core.BackendApi.HttpError -> {
                        if (err.status == 401) {
                            // v2.3.5: 401 = 本地既没有固化 mid 也拿不到 B站 UID。
                            // 明确告诉用户重登 B站即可（一次性），别再笼统说"云端服务错误"。
                            if (com.bililite.core.BackendApi.cloudMid(ctx).isBlank() &&
                                com.bililite.core.LoginSession.dedeUserId(ctx).isBlank())
                                "本地缺少账号标识，请重新扫码登录 B站一次（积分不会丢失）"
                            else "云端连接失效，点「重新加载」会自动重连"
                        } else "云端服务错误（${err.status}），请稍后重试"
                    }
                    else -> "连不上云端服务，请检查网络后重试"
                }
            }
        }
    }

    if (showReport) {
        RichReportScreen(vm, onBack = { showReport = false })
        return
    }
    if (showSync) {
        SyncScreen(vm, onBack = { showSync = false })
        return
    }
    if (showPlugins) {
        com.bililite.ui.PluginScreen(onBack = { showPlugins = false })
        return
    }

    if (showManage) {
        ManageUPScreen(vm, onBack = { showManage = false })
        return
    }
    if (showAccount) {
        AccountScreen(vm, onBack = { showAccount = false }, onLoggedOut = onLoggedOut)
        return
    }
    if (showFavs) {
        FavoritesScreen(vm, onBack = { showFavs = false }, onPlay = onPlay)
        return
    }
    if (showHistory) {
        HistoryScreen(vm, onBack = { showHistory = false }, onPlay = onPlay, onPlayWithCid = onPlayWithCid)
        return
    }
    if (showBookmarks) {
        BookmarkListScreen(vm, onBack = { showBookmarks = false }, onPlay = onPlay, onPlayBookmark = onPlayBookmark)
        return
    }
    // v3.0.0: BiliLearn 学习笔记库
    if (showLearnLibrary) {
        com.bililite.learn.LearnLibraryScreen(
            onBack = { showLearnLibrary = false },
            // 打开笔记时必须退出列表路由，否则列表会一直挡在前面（v3.0.0 修复）
            onOpenNote = { openedLearnNote = it; showLearnLibrary = false })
        return
    }
    openedLearnNote?.let { note ->
        com.bililite.learn.LearnNoteViewer(
            note = note,
            onBack = { openedLearnNote = null; showLearnLibrary = true })
        return
    }
    if (showSeasons) {
        SeasonBrowserScreen(vm, onBack = { showSeasons = false }, onPlay = onPlay)
        return
    }
    if (showCloudFav) {
        CloudFavScreen(vm, onBack = { showCloudFav = false }, onPlay = onPlay)
        return
    }
    if (showCache) {
        CacheScreen(vm, onBack = { showCache = false }, onPlayCache = onPlayCache)
        return
    }
    if (showDisclaimer) {
        DisclaimerScreen(onBack = { showDisclaimer = false })
        return
    }

    if (showPinSetup) {
        PinSetupDialog(onDismiss = { showPinSetup = false }, onDone = { showPinSetup = false })
    }
    // v3.6.3: 内测通道开关
    if (showBeta) {
        TeakDialog(
            onDismissRequest = { if (!betaBusy) showBeta = false },
            title = { Text(if (betaOn) "退出内测" else "成为内测用户") },
            text = {
                Column {
                    Text(
                        if (betaOn)
                            "退出后，你将只收到正式版更新，不再提前拿到 beta 包。"
                        else
                            "加入后可以更快拿到更新、提前体验新功能。beta 版可能存在意料之外的 bug，" +
                            "适合愿意帮忙试错的人。随时可以退出。",
                        color = C.t2, fontSize = 13.sp, lineHeight = 19.sp
                    )
                    if (guestMode) {
                        Spacer(Modifier.height(8.dp))
                        Text("当前是游客模式，请先登录 B 站账号后再加入内测。", color = C.brand, fontSize = 12.sp)
                    }
                    if (betaMsg.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(betaMsg, color = C.t2, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !betaBusy && !guestMode,
                    onClick = {
                        betaBusy = true
                        betaMsg = ""
                        betaScope.launch {
                            try {
                                val now = com.bililite.core.BackendApi.betaSet(ctx, !betaOn)
                                betaOn = now
                                betaMsg = if (now) "已加入内测，下次检查更新会带上 beta 通道。" else "已退出内测。"
                            } catch (e: Exception) {
                                betaMsg = "操作失败：${e.message ?: "网络错误"}"
                            } finally {
                                betaBusy = false
                            }
                        }
                    }
                ) { Text(if (betaBusy) "处理中…" else if (betaOn) "退出内测" else "加入内测") }
            },
            dismissButton = {
                TextButton(enabled = !betaBusy, onClick = { showBeta = false }) { Text("关闭") }
            }
        )
    }
    if (showAiSettings) {
        AiSettingsScreen(
            onBack = { showAiSettings = false },
            onOpenBind = { showAiSettings = false; showAccountBind = true }
        )
        return
    }
    // v2.4.1: 账号绑定（从「我的」页主动进入，可返回）
    if (showAccountBind) {
        AccountGuideScreen(
            onDone = { _, _ ->
                showAccountBind = false
                // v3.5 fix：绑定/改绑 UID 后同步 VM 里 BiliApi 的 DedeUserID，
                // 否则后续请求仍带旧账号 Cookie，表现为「绑定了还是没积分」。
                vm.api.assignCookie(LoginSession.cookieString(ctx))
                vm.api.dedeUserId = LoginSession.dedeUserId(ctx)
                creditReload++          // 立刻刷新积分，用户能马上看到结果
            },
            onSkip = { showAccountBind = false },
            onLogout = {
                showAccountBind = false
                LoginSession.clear(ctx)
                com.bililite.core.BackendApi.clearAll(ctx)
                com.bililite.core.AccountBinding.clearManualFlag(ctx)
                onLoggedOut()
            },
            onBack = { showAccountBind = false }
        )
        return
    }

    // 宽屏限制内容宽度；小屏或启用更多插件时仍可滚动到末尾。
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    val viewportHeight = maxHeight
    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
        .heightIn(min = viewportHeight).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)) {
        // v3.5.0：我的页改 PiliGlass 风格——右上角浮动操作胶囊，头像/名字直接放在页面上，
        // 下方是统计行；不再用 bdFun 的大标题 + 白卡头部。
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).teakClickable { showPlugins = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = "设置", tint = C.t1, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier.size(36.dp).clip(CircleShape).teakClickable { showAccountBind = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Badge, contentDescription = "账号绑定", tint = C.t1, modifier = Modifier.size(19.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        // PiliGlass 个人头部：无卡片，头像 + 名字 + 说明
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                if (guestMode) {
                    Box(Modifier.fillMaxSize().clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center) {
                        Text("游", color = C.t2, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                    }
                } else if (vm.face.isNotEmpty()) {
                    AsyncImage(
                        model = coverThumb(vm.face, 160, 160), contentDescription = "头像",
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                } else {
                    Box(Modifier.fillMaxSize().clip(CircleShape)
                        .background(Brush.linearGradient(listOf(C.brand, C.brand2))),
                        contentAlignment = Alignment.Center) {
                        Text(
                            (vm.uname.ifBlank { "B" }).take(1), color = Color.White,
                            fontSize = 26.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (guestMode) "游客模式" else vm.uname.ifBlank { "B站用户" },
                    color = C.t1, fontWeight = FontWeight.Bold,
                    fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        guestMode -> "未登录 · 订阅与笔记都存在本机"
                        vm.sign.isNotBlank() -> vm.sign
                        vm.ups.isEmpty() -> "还没有订阅 UP 主，去「管理UP主」加一个"
                        else -> "已订阅 ${vm.ups.size} 位 UP 主"
                    },
                    color = C.t2, fontSize = 13.sp, maxLines = 2, lineHeight = 18.sp
                )
            }
            if (guestMode) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                        .teakClickable { onLogin() }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text("登录", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        // PiliGlass 统计行（动态/关注/粉丝 -> 本应用的订阅/已看/收藏）
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PiliProfileStat("订阅 UP", "${vm.ups.size}", Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(28.dp).background(C.line.copy(alpha = 0.55f)))
            PiliProfileStat("已看视频", "${vm.watchedIds.size}", Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(28.dp).background(C.line.copy(alpha = 0.55f)))
            PiliProfileStat("收藏", "${vm.favs.size}", Modifier.weight(1f))
        }

        // v2.2: AI 积分卡（游客隐藏）
        if (!guestMode) {
            Spacer(Modifier.height(12.dp))
            ProfileCreditsCard(
                credits = credits, streak = streak, checkedToday = checkedToday, checking = checking,
                onCheckin = {
                    checking = true
                    creditScope.launch {
                        try {
                            val j = com.bililite.core.BackendApi.checkin(ctx)
                            credits = j.optDouble("credits", credits ?: 0.0)
                            streak = j.optInt("streak", streak)
                            com.bililite.core.QuotaStore.updateCredits(ctx, credits ?: 0.0, streak)
                            checkedToday = true
                            checkinToast = "签到成功，+${j.optInt("gained", 10)} 积分"
                            showCalendar = true
                        } catch (e: com.bililite.core.BackendApi.HttpError) {
                            if (e.status == 409) { checkedToday = true; checkinToast = "今天已签到" }
                            else checkinToast = "签到失败（${e.status}），稍后重试"
                        } catch (_: Exception) {
                            checkinToast = "签到失败，请检查网络"
                        }
                        checking = false
                    }
                },
                onDetail = { showCredits = true }
            )
            // v2.4.1: 未绑定云端账号时主动提示 + 直达入口。
            // 之前这里只有一个「—」，用户以为是自己没登录/被限流，反复重登也没用。
            if (!com.bililite.core.AccountBinding.isLinked(ctx)) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .background(Color(0xFFFF9F0A).copy(alpha = 0.12f), com.bililite.core.Neo.shapeMd())
                        .teakClickable { showAccountBind = true }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Badge, contentDescription = null, tint = Color(0xFFFF9F0A),
                        modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("云端账号未绑定", color = C.t1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text("填一次 B 站 UID 即可开通 AI 积分与云备份", color = C.t2, fontSize = 11.sp)
                    }
                    Text("去绑定 ›", color = Color(0xFFFF9F0A), fontSize = 12.sp)
                }
            }
            // v2.3.4: B站 cookie 过期独立提示——不影响 AI 积分/后端连接，
            // 只影响清晰度、收藏等 B站 自身功能；重登可选，不重登也能正常用 AI。
            if (biliCookieBad) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .background(C.soft, com.bililite.core.Neo.shapeMd())
                        .teakClickable { onLogin() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("B站登录已过期，部分视频清晰度/收藏不可用（不影响 AI）。点此重新登录",
                        color = C.t2, fontSize = 11.sp, modifier = Modifier.weight(1f))
                }
            }
            if (checkinToast.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(checkinToast, color = C.t2, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }

        Spacer(Modifier.height(16.dp))
        // 常用：PiliGlass 分组卡（白块、24 圆角、无阴影、无彩色图标块）
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PiliShortcut("历史记录", "${vm.history.size} 条", Icons.Filled.History, Modifier.weight(1f)) {
                vm.loadHistory(); showHistory = true
            }
            PiliShortcut("本地收藏", "${vm.favs.size} 个", Icons.Filled.Star, Modifier.weight(1f)) {
                vm.loadFavorites(); showFavs = true
            }
            PiliShortcut("离线缓存", "${vm.cachedVideos.size} 个", Icons.Filled.Download, Modifier.weight(1f)) {
                vm.loadCached(); showCache = true
            }
        }
        Spacer(Modifier.height(20.dp))

        // 分组：PiliGlass group（surfaceContainerLow / 24dp / 无阴影 / 单色图标）
        val groupList: @Composable (String, List<ProfileRow>) -> Unit = { title, items ->
            Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                Text(
                    title, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 14.dp, bottom = 8.dp)
                )
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(vertical = 4.dp)
                ) {
                    items.forEachIndexed { idx, item ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .teakClickable(enabled = !item.disabled) { item.action() }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                item.icon, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f).padding(vertical = 9.dp)) {
                                Text(
                                    item.label,
                                    color = if (item.disabled) C.t3 else C.t1,
                                    fontSize = 15.sp, fontWeight = FontWeight.Normal
                                )
                                if (item.sub != null) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        item.sub, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                if (item.disabled) "已禁用" else "›",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = if (item.disabled) 11.sp else 20.sp
                            )
                        }
                        if (idx != items.lastIndex) {
                            HorizontalDivider(
                                Modifier.padding(start = 50.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }

        // v2.4.1: 账号绑定状态一目了然（未绑定时积分卡下方还有一条橙色提示）
        val bindSub = if (com.bililite.core.AccountBinding.isLinked(ctx)) {
            val m = com.bililite.core.BackendApi.cloudMid(ctx)
            if (m.isNotBlank()) "云端已绑定 · UID $m" else "云端已绑定"
        } else {
            "未绑定 · 点此填写 B 站 UID 开通云功能"
        }
        groupList("AI 服务", listOf(
            ProfileRow(Icons.Filled.Paid, Color(0xFFFFB340), "签到",
                if (credits == null) "签到、学习日历与积分明细" else "余额 ${"%.2f".format(credits)} · 连签 $streak 天") {
                showCalendar = true
            },
            ProfileRow(Icons.Filled.SmartToy, Color(0xFF7A5AF8), "AI 模型设置", "总结 / 问答默认模型与积分规则") {
                showAiSettings = true
            },
            ProfileRow(Icons.Filled.Badge, Color(0xFF34C759), "账号绑定", bindSub) {
                showAccountBind = true
            },
            ProfileRow(Icons.Filled.Lock, Color(0xFF32ADE6), "PIN 码登录",
                if (com.bililite.core.BackendApi.isPinSet(ctx)) "已设置 · 换设备/清数据免扫码恢复" else "未设置 · 设置后免扫码恢复") {
                showPinSetup = true
            },
            ProfileRow(Icons.Filled.Science, Color(0xFFFF9F0A), "内测通道",
                if (betaOn) "已加入 · 会收到 beta 版更新" else "未加入 · 只收到正式版更新") {
                showBeta = true
            }))

        groupList("学习工具", listOf(
            ProfileRow(Icons.Filled.Analytics, Color(0xFF34C759), "学习报告", "学习时长与产出统计") { showReport = true },
            ProfileRow(Icons.Filled.Bookmark, Color(0xFFFF9500), "视频书签", "打点标记与笔记") {
                vm.loadBookmarks(); showBookmarks = true
            },
            ProfileRow(Icons.Filled.PhotoCamera, Color(0xFF32ADE6), "截图",
                "按视频归档 · 点一下回到当时进度 · 可存相册") {
                onOpenScreenshots()
            },
            ProfileRow(Icons.Filled.School, Color(0xFFE45C82), "BiliLearn 笔记",
                "教材精编 · 自测 · 脑图 · 复盘 · 答疑") {
                if (guestMode) showAiGuestPrompt = true else showLearnLibrary = true
            },
            ProfileRow(Icons.Filled.AutoAwesome, Color(0xFFAF52DE), "AI 笔记库", "总结与对话笔记") {
                // v2.0 fix: 游客模式禁用 AI；登录用户才进入笔记库
                if (guestMode) showAiGuestPrompt = true else onOpenAiNotes()
            }))

        groupList("订阅", listOf(
            ProfileRow(Icons.Filled.Group, Color(0xFF5AC8FA), "管理 UP 主", "订阅源与分组") { showManage = true },
            ProfileRow(Icons.Filled.MenuBook, Color(0xFF0A84FF), "UP 主合集", "按合集追更学习") { showSeasons = true }))

        val cloudFavDisabled = com.bililite.plugin.FeatureGate.isDisabled("cloudFav")
        val needLogin: () -> Unit = { showLoginPrompt = true }
        groupList("B 站账号", listOf(
            ProfileRow(Icons.Filled.Favorite, Color(0xFFFF2D55),
                if (cloudFavDisabled && !guestMode) "B 站收藏 (已禁用)" else "B 站收藏", "云端收藏夹同步",
                disabled = !guestMode && cloudFavDisabled) {
                if (guestMode) needLogin() else { vm.loadFavFolders(); showCloudFav = true }
            },
            ProfileRow(Icons.Filled.ManageAccounts, Color(0xFF8E8E93), "账号管理", "登录与云端数据") {
                if (guestMode) needLogin() else showAccount = true
            }))

        groupList("数据与外观", listOf(
            ProfileRow(Icons.Filled.CloudSync, Color(0xFF32ADE6), "数据备份与恢复", "云端备份与日志导出") { showSync = true },
            // v2.6.0: 主题即插件——配色、深浅、玻璃、主题包全部收进「主题与插件」一处
            ProfileRow(Icons.Filled.Palette, Color(0xFFAF52DE), "主题与插件",
                "配色 · ${BiliTheme.currentTheme.label} · 插件管理") { showPlugins = true },
            ProfileRow(Icons.Filled.DarkMode, Color(0xFF5856D6), BiliTheme.themeModeLabel(), "浅色 / 深色 / 跟随系统") {
                BiliTheme.cycleThemeMode(ctx)
            }))

        // v0.8.2: 游客点账号功能时的登录引导
        if (showLoginPrompt) {
            TeakDialog(
                onDismissRequest = { showLoginPrompt = false },
                title = { Text("需要登录 B 站账号") },
                text = {
                    Text("B站收藏夹、账号资料这类功能要用你的 B 站账号。\n\n" +
                        "订阅 UP 主、追更、播放、番茄钟等学习功能，游客可直接使用、数据也存在本地。" +
                        "AI 相关功能（AI 笔记、AI 总结、AI 字幕、AI 找课）需要登录后才能使用。",
                        color = C.t1, fontSize = 13.sp, lineHeight = 20.sp)
                },
                confirmButton = {
                    TextButton(onClick = { showLoginPrompt = false; onLogin() }) {
                        Text("去登录", color = C.t1)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showLoginPrompt = false }) {
                        Text("继续游客", color = C.t2)
                    }
                },
                containerColor = BILICARD
            )
        }

        // v2.0 fix: 游客点 AI 功能时的统一提示
        if (showAiGuestPrompt) {
            TeakDialog(
                onDismissRequest = { showAiGuestPrompt = false },
                title = { Text("AI 功能需要登录") },
                text = {
                    Text(
                        "AI 笔记、AI 总结、AI 字幕、AI 找课都要先登录 B 站账号。\n\n" +
                            "游客模式可以看视频、管理订阅、使用番茄钟和本地学习数据，但 AI 请求" +
                            "需要账号身份与用量统计，因此不对游客开放。",
                        color = C.t1, fontSize = 13.sp, lineHeight = 20.sp
                    )
                },
                confirmButton = {
                    TextButton(onClick = { showAiGuestPrompt = false; onLogin() }) {
                        Text("去登录", color = C.t1)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAiGuestPrompt = false }) {
                        Text("继续游客", color = C.t2)
                    }
                },
                containerColor = BILICARD
            )
        }

        // v3.7.0: 学习日历（点火花）
        if (showCalendar) {
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai") }
            val days = checkinDaysOf(creditLedger).toMutableSet().also {
                if (checkedToday) it += fmt.format(java.util.Date())
            }
            StudyCalendarDialog(
                days = days,
                streak = streak,
                onDismiss = { showCalendar = false }
            )
        }

        // v2.2: AI 积分明细弹窗
        if (showCredits) {
            TeakDialog(
                onDismissRequest = { showCredits = false },
                title = { Text("AI 积分明细") },
                text = {
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        Text(
                            when {
                                credits == null && creditLoadFailed -> "加载失败"
                                credits == null -> "加载中…"
                                else -> "当前余额 ${"%.2f".format(credits)} 积分 · 连签 $streak 天"
                            },
                            color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(10.dp))
                        if (credits == null && creditLoadFailed) {
                            Text(creditLoadError.ifBlank { "连不上云端服务，请检查网络后重试" }, color = C.t2, fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            // v2.3.6: 缺账号标识时提供真正可点的重连按钮——先用 nav 补 UID 自动重连；
                            // 仍失败（说明 B站 cookie 已失效）再走 onLogin 让用户重新扫码。
                            val needRelogin = creditLoadError.contains("重新扫码登录")
                            var recovering by remember { mutableStateOf(false) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { creditReload++ }, enabled = !recovering) {
                                    Text("重新加载", color = C.t1)
                                }
                                if (needRelogin) {
                                    TextButton(onClick = {
                                        if (recovering) return@TextButton
                                        recovering = true
                                        creditScope.launch {
                                            val ok = com.bililite.core.BackendApi.recoverMidAndConnect(ctx)
                                            recovering = false
                                            if (ok) creditReload++ else { showCredits = false; onLogin() }
                                        }
                                    }, enabled = !recovering) {
                                        Text(if (recovering) "重连中…" else "重新登录 B站", color = C.t1)
                                    }
                                }
                            }
                        } else {
                        val led = creditLedger
                        if (led == null || led.length() == 0) {
                            Text("暂无积分记录", color = C.t2, fontSize = 12.sp)
                        } else {
                            for (i in 0 until led.length()) {
                                val o = led.optJSONObject(i) ?: continue
                                val op = o.optString("op", "")
                                val src = when (o.optString("src", "")) {
                                    "monthly_base" -> "每月基础积分"
                                    "checkin" -> "每日签到"
                                    "streak7" -> "连签 7 天奖励"
                                    else -> o.optString("src", "其他")
                                }
                                val ts = o.optLong("ts", 0)
                                val date = if (ts > 0) java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                                    .apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai") }
                                    .format(java.util.Date(ts * 1000)) else ""
                                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(op, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                        color = if (op.startsWith("-")) Color(0xFF34C759) else Color(0xFFFF9500))
                                    Spacer(Modifier.width(10.dp))
                                    Text(src, color = C.t1, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text(date, color = C.t2, fontSize = 10.sp)
                                }
                                HorizontalDivider(color = C.line.copy(alpha = 0.4f))
                            }
                        }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showCredits = false }) { Text("关闭", color = C.t1) }
                },
                containerColor = BILICARD
            )
        }

        // v0.4.20 插件系统:渲染插件通过 ui.registerMenu 注册的自定义入口
        val pluginMenus = com.bililite.plugin.PluginMenus.menus
        if (pluginMenus.isNotEmpty()) {
            groupList("插件功能", pluginMenus.map { m ->
                ProfileRow(Icons.Filled.Extension, Color(0xFF8E8E93), m.label) {
                    PluginRuntime.uiHandler?.post { try { m.handler.call() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") } }
                }
            })
        }

        // 底部占满,QQ 群号贴最下方(还原为单一群号,16sp 加粗)
        Spacer(Modifier.weight(1f))
        Text("QQ交流群：479941470", color = C.t1, fontSize = 16.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
    }
    }
}

private data class ProfileRow(
    val icon: ImageVector,
    val tint: Color,
    val label: String,
    val sub: String? = null,
    val disabled: Boolean = false,
    val action: () -> Unit
)

@Composable
private fun ProfileShortcut(label: String, supporting: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    TeakCard(modifier = modifier, contentPadding = PaddingValues(0.dp), onClick = onClick) {
        Column(Modifier.fillMaxWidth().heightIn(min = 94.dp).padding(horizontal = 8.dp, vertical = 13.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Text(label, color = Teak.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(supporting, color = Teak.sub, fontSize = 11.sp, maxLines = 1)
        }
    }
}

// ============================================================================
// v2.2: AI 积分卡（余额 / 签到 / 连签）—— 渐变品牌卡，点按看明细
// ============================================================================
@Composable
private fun ProfileCreditsCard(
    credits: Double?, streak: Int, checkedToday: Boolean, checking: Boolean,
    onCheckin: () -> Unit, onDetail: () -> Unit
) {
    // v3.1.0：积分卡从「蓝紫渐变」改成 bdFun 的粉色品牌渐变（AcPink → 深粉）
    val cardCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val tier = remember(credits, streak) { com.bililite.core.UserTierStore.current(cardCtx) }
    val quota = remember(credits, streak) { com.bililite.core.QuotaStore.load(cardCtx) }
    Column(Modifier.fillMaxWidth()) {
    com.bililite.core.TeakCard(
        onClick = onDetail,
        shape = com.bililite.core.Teak.cardShape,
        color = Color.Transparent,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFFFB7299), Color(0xFFE45C82)))).padding(18.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Paid, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("签到", color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onCheckin,
                        enabled = !checkedToday && !checking && credits != null,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White, contentColor = Color(0xFF4A7CF7),
                            disabledContainerColor = Color.White.copy(alpha = 0.22f),
                            disabledContentColor = Color.White.copy(alpha = 0.85f)
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp),
                        shape = RoundedCornerShape(17.dp)
                    ) {
                        Text(
                            if (checkedToday) "今日已签" else if (checking) "签到中…" else "签到 +${tier.dailyCheckin}",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (credits == null) "—" else "%.2f".format(credits),
                    color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "连签 $streak 天 · ${tier.label} 档 · 每月 ${tier.monthlyBase} 自动发放 · 5 小时 ${tier.fiveHourLimit} / 周 ${tier.weekLimit} · 点卡片看明细",
                    color = Color.White.copy(alpha = 0.78f), fontSize = 10.5.sp, lineHeight = 15.sp
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    // v3.5.2: ChatGPT 同款用量额度进度（5 小时窗口 + 每周窗口）
    com.bililite.core.TeakCard(
        shape = com.bililite.core.Teak.cardShape,
        color = C.card,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        com.bililite.core.QuotaProgressPanel(
            quota = quota,
            modifier = Modifier.fillMaxWidth().padding(14.dp),
        )
    }
    }
}

// ============================================================================
// v2.3: PIN 码 —— 设置（3 密码 + cookie 加密上云）/ 登录（免扫码恢复）
// ============================================================================

@Composable
internal fun PinSetupDialog(onDismiss: () -> Unit, onDone: () -> Unit = {}) {
    val ctx = LocalContextSafe()
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var p3 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    TeakDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置 PIN 码") },
        text = {
            Column {
                Text("设置 3 个密码（各至少 4 位）。之后换设备、清数据时输入它们，即可免扫码/验证码恢复登录和云端数据。",
                    color = C.t2, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(10.dp))
                TeakTextField(p1, { p1 = it }, label = { Text("密码 1") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                TeakTextField(p2, { p2 = it }, label = { Text("密码 2") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                TeakTextField(p3, { p3 = it }, label = { Text("密码 3") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(msg, color = Color(0xFFFF3B30), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (p1.length < 4 || p2.length < 4 || p3.length < 4) { msg = "三个密码均需至少 4 位"; return@TextButton }
                if (p1 == p2 || p2 == p3 || p1 == p3) { msg = "三个密码请互不相同"; return@TextButton }
                busy = true; msg = ""
                scope.launch {
                    try {
                        com.bililite.core.BackendApi.pinSetup(ctx, p1, p2, p3,
                            com.bililite.core.LoginSession.cookieString(ctx))
                        onDone()
                    } catch (e: com.bililite.core.BackendApi.HttpError) {
                        msg = "保存失败（${e.status}）"
                    } catch (_: Exception) {
                        msg = "保存失败，请检查网络"
                    }
                    busy = false
                }
            }) { Text(if (busy) "保存中…" else "保存到云端") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("暂不") } },
        containerColor = BILICARD
    )
}

@Composable
internal fun PinLoginDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContextSafe()
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var p3 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    TeakDialog(
        onDismissRequest = onDismiss,
        title = { Text("PIN 码登录") },
        text = {
            Column {
                // v3.7.0: 不用再填 UID——三个密码本身就能定位账号。
                Text("输入设置 PIN 时的 3 个密码，直接恢复登录和云端数据（免扫码/验证码，也不用记 UID）。",
                    color = C.t2, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(10.dp))
                TeakTextField(p1, { p1 = it }, label = { Text("密码 1") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                TeakTextField(p2, { p2 = it }, label = { Text("密码 2") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                TeakTextField(p3, { p3 = it }, label = { Text("密码 3") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(msg, color = Color(0xFFFF3B30), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (p1.length < 4 || p2.length < 4 || p3.length < 4) {
                    msg = "三个密码均需至少 4 位"; return@TextButton
                }
                busy = true; msg = ""
                scope.launch {
                    try {
                        // v3.7.0: uidOrMid 传空串，后端用密码组合索引定位账号。
                        com.bililite.core.BackendApi.pinLogin(ctx, "", p1, p2, p3)
                        onDone()
                    } catch (e: com.bililite.core.BackendApi.HttpError) {
                        msg = when (e.status) {
                            403 -> "密码错误"
                            404 -> "没有找到匹配的账号，请确认三个密码与设置时一致"
                            429 -> "尝试过多，请 15 分钟后再试"
                            else -> "登录失败（${e.status}）"
                        }
                    } catch (_: Exception) {
                        msg = "登录失败，请检查网络"
                    }
                    busy = false
                }
            }) { Text(if (busy) "登录中…" else "恢复登录") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        containerColor = BILICARD
    )
}

// ============================================================================
// v2.2: AI 设置页 —— 内置服务状态 + 总结/问答默认模型选择 + 积分规则
// ============================================================================
@Composable
private fun AiSettingsScreen(onBack: () -> Unit, onOpenBind: () -> Unit = {}) {
    val ctx = LocalContextSafe()
    var modelConfig by remember { mutableStateOf<com.bililite.core.ModelChoice.Config?>(null) }
    var summaryPick by remember { mutableStateOf(false) }
    var askPick by remember { mutableStateOf(false) }
    // v3.6.3: BiliLearn 笔记生成是独立场景（learn），可单独选模型
    var learnPick by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    // v2.4: 自定义 AI 服务（总结/问答走用户自己的 OpenAI 兼容接口）+ 获取模型
    val aiStore = remember { runCatching { com.bililite.ainotes.AiNotesStore(ctx) }.getOrNull() }
    val rawSettings0 = remember { aiStore?.let { runCatching { it.rawSettings() }.getOrNull() } }
    var serviceCustom by remember { mutableStateOf(rawSettings0?.builtIn == false) }
    var cEndpoint by remember { mutableStateOf(rawSettings0?.endpoint ?: com.bililite.ainotes.AiEndpointPolicy.DEFAULT_ENDPOINT) }
    var cModel by remember { mutableStateOf(rawSettings0?.model ?: "") }
    var cKey by remember { mutableStateOf(rawSettings0?.apiKey ?: "") }
    var aiSaved by remember { mutableStateOf(false) }
    var aiSaveErr by remember { mutableStateOf("") }
    var fetchingModels by remember { mutableStateOf(false) }
    var fetchErr by remember { mutableStateOf("") }
    var fetchedModels by remember { mutableStateOf<org.json.JSONArray?>(null) }
    var showModelPick by remember { mutableStateOf(false) }
    val aiScope = rememberCoroutineScope()
    LaunchedEffect(revision) {
        try {
            val cfg = com.bililite.core.ModelChoice.load(ctx)
            modelConfig = cfg
            com.bililite.core.ModelChoice.reconcile(ctx, "summary", cfg)
            com.bililite.core.ModelChoice.reconcile(ctx, "ask", cfg)
            com.bililite.core.ModelChoice.reconcile(ctx, "learn", cfg)
        } catch (_: Exception) {}
    }
    fun modelEntry(id: String?): Pair<String, String>? {
        if (id.isNullOrBlank()) return null
        val arr = modelConfig?.models ?: return id to ""
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == id) {
                val mult = o.optDouble("multiplier", 1.0)
                return o.optString("name", id) to ("%.2fx".format(mult))
            }
        }
        return id to ""
    }
    fun currentLabel(feature: String): String {
        val sel = com.bililite.core.ModelChoice.selected(ctx, feature)
        val e = modelEntry(sel)
        return e?.first ?: "默认模型（跟随后端）"
    }

    Column(Modifier.fillMaxSize().teakEnter().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("AI 设置")
        }
        Spacer(Modifier.height(12.dp))

        // —— 内置服务状态 ——（revision 变化时重组刷新）
        @Suppress("UNUSED_EXPRESSION") revision
        val authed = com.bililite.core.BackendApi.isAuthed(ctx)
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
            shape = RoundedCornerShape(com.bililite.core.Neo.rMd), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0A84FF).copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.CloudDone, contentDescription = null, tint = Color(0xFF0A84FF), modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("内置 AI 服务", color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(if (authed) "已连接 · 请求走云端转发，Key 不落手机" else "未连接 · B 站登录后自动开通，点右侧按钮重试",
                        color = C.t2, fontSize = 11.sp, lineHeight = 15.sp)
                }
                // v2.3: 手动重连——B 站登录即自动云端账号，这里补注册/修复"未连接"
                var reconnecting by remember { mutableStateOf(false) }
                val reconnScope = rememberCoroutineScope()
                Button(
                    onClick = {
                        reconnecting = true
                        reconnScope.launch {
                            com.bililite.core.BackendApi.ensureRegistered(ctx)
                            reconnecting = false
                            revision++
                        }
                    },
                    enabled = !reconnecting,
                    colors = ButtonDefaults.buttonColors(containerColor = C.t1.copy(alpha = 0.10f), contentColor = C.t1),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(if (reconnecting) "连接中…" else "重新连接", fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        // v2.4.1: 绑定状态 + 主动修复入口。云端连不上时，用户在这里能直接看到原因并补 UID。
        AccountBindRow(onClick = onOpenBind)
        Spacer(Modifier.height(14.dp))

        // —— AI 服务来源（v2.4：总结/问答可走自定义 OpenAI 兼容接口）——
        NeoGroupLabel("AI 服务来源")
        Spacer(Modifier.height(8.dp))
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
            shape = RoundedCornerShape(com.bililite.core.Neo.rMd), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    RadioButton(selected = !serviceCustom, onClick = {
                        serviceCustom = false
                        runCatching { aiStore?.saveSettings(com.bililite.ainotes.AiModelSettings(builtIn = true)) }
                        aiSaved = true; aiSaveErr = ""
                    })
                    Column(Modifier.weight(1f)) {
                        Text("内置 AI 服务", color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("云端转发，按积分计费，无需配置", color = C.t2, fontSize = 11.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    RadioButton(selected = serviceCustom, onClick = { serviceCustom = true })
                    Column(Modifier.weight(1f)) {
                        Text("自定义服务", color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("填自己的 OpenAI 兼容接口，直连不计积分", color = C.t2, fontSize = 11.sp)
                    }
                }
                if (serviceCustom) {
                    Spacer(Modifier.height(8.dp))
                    TeakTextField(cEndpoint, { cEndpoint = it; aiSaved = false },
                        label = { Text("服务地址（如 https://api.xxx.com/v1）") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    TeakTextField(cKey, { cKey = it; aiSaved = false }, label = { Text("API Key") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TeakTextField(cModel, { cModel = it; aiSaved = false }, label = { Text("模型") },
                            singleLine = true, modifier = Modifier.weight(1f),
                            // v2.4.1: 边输边认品牌——输入 glm-4 / gpt-4o / claude 立刻出现对应徽标
                            leadingIcon = {
                                if (cModel.isNotBlank()) {
                                    com.bililite.ainotes.AiBrandBadge(
                                        brand = com.bililite.ainotes.AiBrands.detect(cModel),
                                        name = cModel,
                                        size = 24.dp,
                                        cornerRatio = 0.34f
                                    )
                                }
                            })
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            if (!fetchingModels) {
                                fetchingModels = true; fetchErr = ""
                                aiScope.launch {
                                    try {
                                        val list = com.bililite.ainotes.AiEndpointPolicy.fetchModels(cEndpoint, cKey)
                                        if (list.isEmpty()) fetchErr = "该服务未返回模型"
                                        else {
                                            val arr = org.json.JSONArray()
                                            list.forEach { m -> arr.put(org.json.JSONObject().put("id", m).put("name", m)) }
                                            fetchedModels = arr; showModelPick = true
                                        }
                                    } catch (e: Exception) {
                                        fetchErr = e.message ?: "获取模型失败"
                                    } finally {
                                        fetchingModels = false
                                    }
                                }
                            }
                        }, enabled = !fetchingModels,
                            colors = ButtonDefaults.buttonColors(containerColor = C.t1.copy(alpha = 0.10f), contentColor = C.t1),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(52.dp), shape = RoundedCornerShape(12.dp)) {
                            Text(if (fetchingModels) "获取中…" else "获取模型", fontSize = 12.sp)
                        }
                    }
                    if (fetchErr.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(fetchErr, color = Color(0xFFE5484D), fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        try {
                            aiStore?.saveSettings(com.bililite.ainotes.AiModelSettings(cEndpoint, cModel, cKey, builtIn = false))
                            aiSaved = true; aiSaveErr = ""
                        } catch (e: Exception) {
                            aiSaveErr = e.message ?: "保存失败"; aiSaved = false
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = C.t1, contentColor = BILICARD),
                        shape = RoundedCornerShape(10.dp)) {
                        Text("保存自定义配置", fontSize = 13.sp)
                    }
                }
                if (aiSaved) {
                    Spacer(Modifier.height(6.dp))
                    Text("已保存 ✓", color = C.t2, fontSize = 11.sp)
                }
                if (aiSaveErr.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(aiSaveErr, color = Color(0xFFE5484D), fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        // —— 默认模型 ——
        NeoGroupLabel("默认模型")
        Spacer(Modifier.height(8.dp))
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
            shape = RoundedCornerShape(com.bililite.core.Neo.rMd), modifier = Modifier.fillMaxWidth()) {
            Column {
                val rows = listOf(
                    Triple("视频总结", "summary", Icons.Filled.PlayCircle),
                    Triple("AI 问答", "ask", Icons.Filled.QuestionAnswer),
                    // v3.6.3: BiliLearn 笔记生成独立场景，不跟总结/问答共用模型
                    Triple("BiliLearn 笔记", "learn", Icons.Filled.MenuBook)
                )
                rows.forEachIndexed { idx, (label, feature, icon) ->
                    val sel = com.bililite.core.ModelChoice.selected(ctx, feature)
                    val entry = modelEntry(sel)
                    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp)
                        .teakClickable {
                            when (feature) {
                                "summary" -> summaryPick = true
                                "ask" -> askPick = true
                                else -> learnPick = true
                            }
                        }
                        .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        // v2.4.1: 选了具体模型就显示它的品牌徽标（ChatGPT / Claude / GLM / 通义…），
                        // 没选（跟随后端）则保留功能图标。
                        val brandSel = if (sel.isNullOrBlank()) null
                            else com.bililite.ainotes.AiBrands.detect(sel, currentLabel(feature))
                        if (brandSel != null) {
                            com.bililite.ainotes.AiBrandBadge(
                                brand = brandSel, name = currentLabel(feature), size = 34.dp
                            )
                        } else {
                            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF7A5AF8).copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                                Icon(icon, contentDescription = null, tint = Color(0xFF7A5AF8), modifier = Modifier.size(19.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(label, color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(currentLabel(feature), color = C.t2, fontSize = 11.sp, maxLines = 1)
                                if (entry != null && entry.second.isNotBlank()) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(Modifier.clip(RoundedCornerShape(5.dp))
                                        .background(Color(0xFF5A9CFF).copy(alpha = 0.16f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)) {
                                        Text(entry.second, fontSize = 10.sp, color = Color(0xFF5A9CFF))
                                    }
                                }
                            }
                        }
                        Text("›", color = C.t2, fontSize = 18.sp)
                    }
                    if (idx != rows.lastIndex) {
                        HorizontalDivider(Modifier.padding(start = 60.dp), color = C.line.copy(alpha = 0.55f))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("不选则跟随后端默认模型；后端换默认不影响你的自选，模型下架时自动回落。",
            color = C.t2, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 2.dp))
        Spacer(Modifier.height(14.dp))

        // —— 语音识别（ASR）v3.7.0: 后端不再提供服务，必须自填 ——
        NeoGroupLabel("语音识别（ASR）")
        Spacer(Modifier.height(8.dp))
        com.bililite.ainotes.AiEndpointPolicy.loadAsr(ctx)
        var asrEp by remember { mutableStateOf(com.bililite.ainotes.AiEndpointPolicy.ASR_ENDPOINT) }
        var asrModel by remember { mutableStateOf(com.bililite.ainotes.AiEndpointPolicy.ASR_MODEL) }
        var asrKey by remember { mutableStateOf(com.bililite.ainotes.AiEndpointPolicy.ASR_KEY) }
        var asrSaved by remember { mutableStateOf(false) }
        var asrErr by remember { mutableStateOf("") }
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
            shape = RoundedCornerShape(com.bililite.core.Neo.rMd), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    "后端已不再提供语音识别服务，AI 生成字幕需要你自己填一个 OpenAI 兼容的 ASR 接口。",
                    color = C.t2, fontSize = 11.sp, lineHeight = 16.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "没填的话，生成字幕会直接提示去配置，不再悄悄走云端。",
                    color = C.t3, fontSize = 11.sp, lineHeight = 16.sp
                )
                Spacer(Modifier.height(10.dp))
                TeakTextField(asrEp, { asrEp = it; asrSaved = false; asrErr = "" },
                    label = { Text("Base URL（OpenAI 兼容，如 https://xxx/v1）") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                TeakTextField(asrModel, { asrModel = it; asrSaved = false; asrErr = "" },
                    label = { Text("模型名") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                TeakTextField(asrKey, { asrKey = it; asrSaved = false; asrErr = "" },
                    label = { Text("API Key") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (asrKey.isBlank()) { asrErr = "API Key 不能为空"; return@Button }
                        val ep = asrEp.trim()
                        if (!ep.startsWith("https://")) { asrErr = "Base URL 必须以 https:// 开头"; return@Button }
                        com.bililite.ainotes.AiEndpointPolicy.saveAsr(ctx, ep, asrModel, asrKey)
                        asrSaved = true; asrErr = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = C.t1, contentColor = BILICARD),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("保存 ASR 配置", fontSize = 13.sp) }
                if (asrErr.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(asrErr, color = Color(0xFFE5484D), fontSize = 11.sp)
                }
                if (asrSaved) {
                    Spacer(Modifier.height(6.dp))
                    Text("已保存 ✓", color = C.t2, fontSize = 11.sp)
                }
            }
        }

        // —— 积分规则 ——
        NeoGroupLabel("积分规则")
        Spacer(Modifier.height(8.dp))
        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
            shape = RoundedCornerShape(com.bililite.core.Neo.rMd), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val tier = remember { com.bililite.core.UserTierStore.current(ctx) }
                Text("· 当前档位 ${tier.label}：每月 ${tier.monthlyBase} 积分（30 天过期），每日签到 +${tier.dailyCheckin}，连签 7 天再 +20",
                    color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                Text("· 限额：5 小时 ${tier.fiveHourLimit} 积分 / 每周 ${tier.weekLimit} 积分（free 5/50 · plus 10/150 · pro 25/250）",
                    color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                Text("· 档位由后端调整，默认 free；贡献 API Key / 协助开发 / 有效反馈可升级",
                    color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                Text("· 1000 token = 1 积分（输入输出同价），每次最低 0.01 积分", color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                Text("· 100 积分 ≈ 10 万未命中缓存 token", color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                Text("· 命中缓存 1 积分 ≈ 5000 token，多用户共享总结更省", color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                Text("· 按模型倍率计费，倍率见模型列表右侧", color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }

        Spacer(Modifier.weight(1f))
        TextButton(onClick = {
            com.bililite.core.ModelChoice.save(ctx, "summary", null)
            com.bililite.core.ModelChoice.save(ctx, "ask", null)
            com.bililite.core.ModelChoice.save(ctx, "learn", null)
            revision++
        }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("恢复默认模型（跟随后端）", color = C.t2, fontSize = 12.sp)
        }
    }

    if (summaryPick) {
        com.bililite.ainotes.ModelPickerDialog(
            models = modelConfig?.models,
            currentId = com.bililite.core.ModelChoice.selected(ctx, "summary"),
            onPick = { id -> com.bililite.core.ModelChoice.save(ctx, "summary", id); revision++; summaryPick = false },
            onDismiss = { summaryPick = false }
        )
    }
    if (askPick) {
        com.bililite.ainotes.ModelPickerDialog(
            models = modelConfig?.models,
            currentId = com.bililite.core.ModelChoice.selected(ctx, "ask"),
            onPick = { id -> com.bililite.core.ModelChoice.save(ctx, "ask", id); revision++; askPick = false },
            onDismiss = { askPick = false }
        )
    }
    if (learnPick) {
        com.bililite.ainotes.ModelPickerDialog(
            models = modelConfig?.models,
            currentId = com.bililite.core.ModelChoice.selected(ctx, "learn"),
            onPick = { id -> com.bililite.core.ModelChoice.save(ctx, "learn", id); revision++; learnPick = false },
            onDismiss = { learnPick = false }
        )
    }
    // v2.4: 自定义服务「获取模型」后，复用现成的模型选择弹窗
    if (showModelPick) {
        com.bililite.ainotes.ModelPickerDialog(
            models = fetchedModels,
            currentId = cModel.takeIf { it.isNotBlank() },
            onPick = { id -> if (!id.isNullOrBlank()) { cModel = id; aiSaved = false }; showModelPick = false },
            onDismiss = { showModelPick = false }
        )
    }
}

/** 收藏列表(v0.3:按分类筛选 + 连播上下文) */
@Composable
private fun FavoritesScreen(vm: BiliViewModel, onBack: () -> Unit, onPlay: (Video, List<Video>) -> Unit) {
    val upName = remember(vm.ups) { vm.ups.associate { it.id to it.name } }
    var curCat by rememberSaveable { mutableStateOf("全部") }
    var editCat by remember { mutableStateOf<Video?>(null) }
    var catInput by remember { mutableStateOf("") }
    // v0.4.9: 嵌套分类二级筛选状态(函数顶层,对话框也可访问)
    var curTop by rememberSaveable { mutableStateOf("全部") }
    var curSub by rememberSaveable(curTop) { mutableStateOf("") }
    BackHandler { if (editCat != null) editCat = null else onBack() }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("收藏")
            Spacer(Modifier.weight(1f))
            Text("${vm.favs.size}", color = C.t2, fontSize = 12.sp)
        }
        // v0.4.9: 多级嵌套分类(分类名用 父/子 路径),两级筛选:父类行 → 子类行
        val cats = vm.favCategories
        // 父类集合:未分类→"未分类";"数学"→"数学";"数学/微积分"→"数学"
        val topCats = cats.map { it.substringBefore("/", it).ifBlank { "未分类" } }.distinct()
        // 当前父类下的子类(含"该父类全部"选项)
        val subCats = remember(cats, curTop) {
            cats.mapNotNull { c ->
                val top = c.substringBefore("/", c).ifBlank { "未分类" }
                if (curTop == "全部") null
                else if (top == curTop) c.substringAfter("/", "").ifBlank { null } else null
            }.distinct().filter { it.isNotEmpty() }
        }
        if (cats.size > 1 || (cats.size == 1 && cats[0] != "未分类")) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("全部") + topCats).forEach { c ->
                    val on = curTop == c
                    Surface(
                        color = if (on) C.block else C.card,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        border = if (on) null else androidx.compose.foundation.BorderStroke(1.dp, C.line),
                        modifier = Modifier.teakClickable { curTop = c }
                    ) {
                        Text(c, fontSize = 12.sp,
                            color = if (on) C.onBlock else C.t2,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
        }
        // 子类筛选行(选中父类且有子类时显示)
        if (curTop != "全部" && subCats.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("全部") + subCats).forEach { c ->
                    // v0.4.9: "全部"用空串表示(避免与真实子类名冲突)
                    val on = curSub == c
                    Surface(
                        color = if (on) C.block else C.card,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        border = if (on) null else androidx.compose.foundation.BorderStroke(1.dp, C.line),
                        modifier = Modifier.teakClickable { curSub = if (c == "全部") "" else c }
                    ) {
                        Text(c, fontSize = 12.sp,
                            color = if (on) C.onBlock else C.t2,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (vm.favs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无收藏\n在首页点视频右侧的 ☆ 收藏", color = C.t2,
                    fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            return@Column
        }
        // v0.4.9: 两级筛选匹配(父/子 路径)
        val shown = remember(vm.favs, curTop, curSub) {
            vm.favs.filter { v ->
                val cat = v.favCategory.ifBlank { "未分类" }
                val top = cat.substringBefore("/", cat)
                val sub = if (cat.contains("/")) cat.substringAfter("/") else ""
                when {
                    curTop == "全部" -> true
                    sub.isEmpty() -> top == curTop        // 无子类时按父类匹配
                    curSub.isEmpty() -> top == curTop     // 选中父类未选子类 → 该父类全部
                    else -> top == curTop && sub == curSub
                }
            }
        }
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("该分类暂无收藏", color = C.t2, fontSize = 13.sp)
            }
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { v ->
                Column {
                    VideoRow(v, upName[v.upId] ?: "", onClick = { onPlay(v, shown) },
                        onToggleFav = { vm.toggleFavorite(v) })
                    // v0.3: 分类标签 + 改分类入口
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("分类:${if (v.favCategory.isBlank()) "未分类" else v.favCategory}",
                            color = C.t2, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { editCat = v; catInput = v.favCategory }) {
                            Text("改分类", color = C.t1, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
    // 改分类对话框
    if (editCat != null) {
        val existing = vm.favCategories.filter { it != "未分类" }
        TeakDialog(
            onDismissRequest = { editCat = null },
            title = { Text("收藏分类", fontSize = 15.sp) },
            text = {
                Column {
                    TeakTextField(value = catInput, onValueChange = { catInput = it },
                        singleLine = true, label = { Text("分类名(留空=未分类,支持 父/子 嵌套)") })
                    if (existing.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("已有分类", color = C.t2, fontSize = 11.sp)
                        existing.forEach { c ->
                            TextButton(onClick = { catInput = c }) {
                                Text(c, color = C.t1, fontSize = 13.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setFavCategory(editCat!!, catInput.trim())
                    editCat = null
                    // v0.4.9: 分类变化后重置子类筛选,避免指向已删除子类显示空列表
                    curSub = ""
                }) { Text("确定", color = C.t1) }
            },
            dismissButton = {
                TextButton(onClick = { editCat = null }) { Text("取消", color = C.t2) }
            },
            containerColor = C.card
        )
    }
}

/** 视频书签列表 */
@Composable
private fun BookmarkListScreen(vm: BiliViewModel, onBack: () -> Unit, onPlay: (Video, List<Video>) -> Unit, onPlayBookmark: (Video, Long, Long, List<Video>) -> Unit) {
    val videoByBvid = remember(vm.vids) { vm.vids.associateBy { it.bvid } }
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("视频书签")
        }
        Spacer(Modifier.height(12.dp))
        if (vm.bookmarks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无书签\n播放视频时点书签按钮标记", color = C.t2,
                    fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.bookmarks, key = { it.id }) { b ->
                var renaming by remember(b.id) { mutableStateOf(false) }
                var note by remember(b.id) { mutableStateOf(b.note) }
                val v = videoByBvid[b.bvid]
                TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                    onClick = {
                        if (v != null) onPlayBookmark(v, b.cid, b.timeSec, listOf(v))
                    },
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        // 标题（颜色比备注浅）
                        Text(b.videoTitle, color = C.t2, fontSize = 13.sp, maxLines = 2)
                        Spacer(Modifier.height(6.dp))
                        // 备注（黑体、字号更大、深黑，突出）
                        if (b.note.isNotEmpty()) {
                            Text(b.note, color = C.t1, fontSize = 17.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 2)
                            Spacer(Modifier.height(4.dp))
                        }
                        // 分P + 时间点（次级信息）
                        Text((if (b.pageTitle.isNotEmpty()) "${b.pageTitle} · " else "") +
                             "@ ${b.timeSec / 60}:${(b.timeSec % 60).toString().padStart(2, '0')}",
                             color = C.t2, fontSize = 12.sp)
                        if (renaming) {
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TeakTextField(value = note, onValueChange = { note = it },
                                    singleLine = true, modifier = Modifier.weight(1f),
                                    label = { Text("备注") })
                                Spacer(Modifier.width(8.dp))
                                TextButton(onClick = { vm.renameBookmark(b.id, note); renaming = false }) { Text("确定", color = C.t1) }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { renaming = true }) { Text("重命名", color = C.t2, fontSize = 12.sp) }
                        TextButton(onClick = { vm.deleteBookmark(b.id) }) { Text("删除", color = Color(0xFFFF3B30), fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

/** 播放历史(带进度,点击续播;v0.3:连播上下文) */
@Composable
private fun HistoryScreen(vm: BiliViewModel, onBack: () -> Unit, onPlay: (Video, List<Video>) -> Unit, onPlayWithCid: (Video, Long, Long, List<Video>) -> Unit) {
    val upName = remember(vm.ups) { vm.ups.associate { it.id to it.name } }
    val videoById = remember(vm.vids) { vm.vids.associateBy { it.id } }
    // 历史对应的视频列表(作为连播上下文)
    val historyVideos = remember(vm.history, vm.vids) { vm.history.mapNotNull { videoById[it.videoId] } }
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("历史记录")
            Spacer(Modifier.weight(1f))
            if (vm.history.isNotEmpty()) {
                TextButton(onClick = { vm.clearHistory() }) { Text("清空", color = C.t2) }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (vm.history.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无播放历史", color = C.t2, fontSize = 13.sp)
            }
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.history, key = { it.videoId }) { w ->
                val v = videoById[w.videoId]
                TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                    onClick = { v?.let { onPlayWithCid(it, w.cid, w.secs, historyVideos) } }) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (v != null && v.pic.isNotEmpty()) {
                            AsyncImage(model = coverThumb(v.pic, 320, 180), contentDescription = v.title,
                                modifier = Modifier.width(120.dp).height(68.dp)
                                    .clip(RoundedCornerShape(6.dp)).background(C.line))
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(v?.title ?: "已删除的视频", color = C.t1, fontSize = 14.sp, maxLines = 2)
                            Spacer(Modifier.height(4.dp))
                            Text((v?.let { upName[it.upId] ?: "" }?.let { "$it · " } ?: "") +
                                 "看到 ${w.secs / 60}:${(w.secs % 60).toString().padStart(2, '0')}",
                                 color = C.t2, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

/** 关于与声明(v0.4.19:展示完整的 LEGAL 法律声明 + PRIVACY 隐私政策两份文档) */
@Composable
private fun DisclaimerScreen(onBack: () -> Unit) {
    val ctx = LocalContextSafe()
    val legal = remember { readAsset(ctx, "legal.md") }
    val privacy = remember { readAsset(ctx, "privacy.md") }
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("关于与声明")
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("开源致谢与法律声明", color = C.t1, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
            item { Text(legal, color = C.t3, fontSize = 13.sp, lineHeight = 20.sp) }
            item { Spacer(Modifier.height(8.dp)) }
            item { Text("隐私政策", color = C.t1, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
            item { Text(privacy, color = C.t3, fontSize = 13.sp, lineHeight = 20.sp) }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** 读取 assets 文本(隐私政策/法律声明) */
private fun readAsset(ctx: Context, name: String): String =
    try {
        ctx.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Exception) { "" }

/** 账号管理:退出登录(带二次确认) */
@Composable
private fun AccountScreen(vm: BiliViewModel, onBack: () -> Unit, onLoggedOut: () -> Unit) {
    val ctx = LocalContextSafe()
    var confirmLogout by remember { mutableStateOf(false) }
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("账号管理")
        }
        Spacer(Modifier.height(16.dp))
        Text("退出登录只清除登录状态,本地已添加的 UP 与学习记录会保留。", color = C.t2, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        if (confirmLogout) {
            Text("确认退出登录?", color = C.t1, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { LoginSession.clear(ctx); onLoggedOut() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30)),
                    modifier = Modifier.weight(1f)) {
                    Text("确认退出", color = Color.White)
                }
                OutlinedButton(onClick = { confirmLogout = false }, modifier = Modifier.weight(1f)) {
                    Text("取消", color = C.t1)
                }
            }
        } else {
            OutlinedButton(onClick = { confirmLogout = true },
                modifier = Modifier.fillMaxWidth()) {
                Text("退出登录", color = Color(0xFFFF3B30))
            }
        }
    }
}

/** 管理UP主:三个入口(添加 / 删除 / 分组) */
@Composable
fun ManageUPScreen(vm: BiliViewModel, onBack: () -> Unit = {}) {
    var mode by rememberSaveable { mutableStateOf(0) } // 0 首页 1 添加 2 删除 3 分组
    BackHandler { if (mode == 0) onBack() else mode = 0 }

    if (mode == 0) {
        Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TeakBackChip(onClick = onBack)
                TeakHeadTitle("管理UP主")
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = { mode = 1 },
                colors = ButtonDefaults.buttonColors(containerColor = C.block),
                modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("添加UP主", color = C.onBlock, fontSize = 16.sp)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { mode = 2 },
                modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("删除UP主", color = C.t1, fontSize = 16.sp)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { mode = 3 },
                modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("UP分组(首页快速筛选)", color = C.t1, fontSize = 16.sp)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { mode = 4 },
                modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("从 B 站关注里挑选导入", color = C.t1, fontSize = 16.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text("只导入你勾选的学习类 UP，避免首页变成娱乐版 B 站", color = C.t3, fontSize = 11.sp)
        }
        return
    }

    if (mode == 4) {
        PickFollowingsScreen(vm, onBack = { mode = 0 })
        return
    }

    if (mode == 1) {
        AddUpScreen(vm, onBack = { mode = 0 })
        return
    }
    if (mode == 3) {
        GroupUpScreen(vm, onBack = { mode = 0 })
        return
    }

    // mode == 2: 删除UP主(带二次确认)
    DeleteUpScreen(vm, onBack = { mode = 0 })
}

/**
 * v3.6.3：从 B 站关注列表里勾选导入。
 * 先拉列表 → 搜索/勾选 → 只导入勾中的；已添加的默认不勾、不可重复导入。
 */
@Composable
private fun PickFollowingsScreen(vm: BiliViewModel, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var loading by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var kw by rememberSaveable { mutableStateOf("") }
    var all by remember { mutableStateOf<List<Up>>(emptyList()) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    val scope = rememberCoroutineScope()

    val subscribed = remember(vm.ups) { vm.ups.map { it.id }.toSet() }
    val filtered = remember(all, kw) {
        val k = kw.trim().lowercase()
        if (k.isEmpty()) all else all.filter { it.name.lowercase().contains(k) }
    }
    val importable = remember(filtered, subscribed) { filtered.filter { it.id !in subscribed } }

    fun load() {
        if (loading) return
        loading = true
        msg = "正在拉取关注列表…"
        scope.launch {
            try {
                val mid = com.bililite.core.LoginSession.dedeUserId(ctx)
                if (mid.isBlank()) {
                    msg = "请先登录 B 站账号"
                    return@launch
                }
                val list = withContext(Dispatchers.IO) {
                    val out = ArrayList<Up>()
                    var pn = 1
                    while (pn <= 6) {
                        val j = vm.api.followings(mid, pn)
                        if (j.optInt("code", -1) != 0) {
                            if (pn == 1) throw Exception(j.optString("message", "获取关注列表失败"))
                            break
                        }
                        val arr = j.optJSONObject("data")?.optJSONArray("list") ?: break
                        if (arr.length() == 0) break
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val id = o.optString("mid", "")
                            if (id.isBlank()) continue
                            out.add(
                                Up(
                                    id = id,
                                    name = o.optString("uname", "?"),
                                    face = normalizeCover(o.optString("face", ""))
                                )
                            )
                        }
                        if (arr.length() < 50) break
                        pn++
                    }
                    out.distinctBy { it.id }
                }
                all = list
                msg = if (list.isEmpty()) "没有取到关注列表" else "共 ${list.size} 位关注，勾选后导入"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                msg = "拉取失败：${e.message ?: "网络错误"}"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("挑选导入")
        }
        Spacer(Modifier.height(10.dp))
        TeakTextField(
            value = kw, onValueChange = { kw = it },
            placeholder = { Text("搜索关注的人", color = C.t2, fontSize = 13.sp) },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { picked = importable.map { it.id }.toSet() }) {
                Text("全选当前", color = C.brand, fontSize = 12.sp)
            }
            TextButton(onClick = { picked = emptySet() }) {
                Text("清空", color = C.t2, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("已选 ${picked.size} / 可导入 ${importable.size}", color = C.t3, fontSize = 12.sp)
        }
        if (msg.isNotEmpty()) Text(msg, color = C.t2, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(filtered, key = { it.id }) { up ->
                val already = up.id in subscribed
                val on = up.id in picked
                TeakCard(
                    color = C.card, contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    onClick = {
                        if (already) return@TeakCard
                        picked = if (on) picked - up.id else picked + up.id
                    }
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (already) Icons.Filled.CheckCircle else if (on) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (already) C.t3 else if (on) C.brand else C.t3,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        UpAvatar(up.face, up.name, size = 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                up.name,
                                color = if (already) C.t3 else C.t1,
                                fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1
                            )
                            Text(
                                if (already) "已添加" else "点一下勾选",
                                color = C.t3, fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (importing || picked.isEmpty()) return@Button
                importing = true
                scope.launch {
                    try {
                        val targets = all.filter { it.id in picked && it.id !in subscribed }
                        targets.forEach { vm.addUpAndSync(it) }
                        msg = "已导入 ${targets.size} 位 UP 主"
                        picked = emptySet()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        msg = "导入失败：${e.message ?: "数据库错误"}"
                    } finally {
                        importing = false
                    }
                }
            },
            enabled = !importing && picked.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = C.block),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(
                if (importing) "导入中…" else "导入 ${picked.size} 位",
                color = C.onBlock, fontSize = 15.sp
            )
        }
    }
}

/** v0.3: UP 分组管理(为 UP 设置分组名,首页按组快速筛选视频) */
@Composable
private fun GroupUpScreen(vm: BiliViewModel, onBack: () -> Unit) {
    var editUp by remember { mutableStateOf<Up?>(null) }
    var grpInput by remember { mutableStateOf("") }
    BackHandler { if (editUp != null) editUp = null else onBack() }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("UP分组")
        }
        Spacer(Modifier.height(4.dp))
        Text("为 UP 设置分组(如:数学/英语/物理),设置后首页会出现分组筛选条",
            color = C.t2, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        if (vm.ups.isEmpty()) {
            Text("尚未添加任何 UP", color = C.t2, fontSize = 13.sp)
            return@Column
        }
        LazyColumn {
            items(vm.ups, key = { it.id }) { u ->
                TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        UpAvatar(u.face, u.name, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(u.name, color = C.t1)
                            Text(if (u.grp.isBlank()) "未分组" else "#${u.grp}",
                                color = if (u.grp.isBlank()) C.t2 else C.t1,
                                fontSize = 12.sp)
                        }
                        TextButton(onClick = { editUp = u; grpInput = u.grp }) {
                            Text("分组", color = C.t1, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
    // 分组名输入对话框(可选已有分组或输入新分组)
    if (editUp != null) {
        val existing = vm.upGroups
        TeakDialog(
            onDismissRequest = { editUp = null },
            title = { Text("设置分组:${editUp!!.name}", fontSize = 15.sp) },
            text = {
                Column {
                    TeakTextField(value = grpInput, onValueChange = { grpInput = it },
                        singleLine = true, label = { Text("分组名(留空=取消分组)") })
                    if (existing.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("已有分组", color = C.t2, fontSize = 11.sp)
                        existing.forEach { g ->
                            TextButton(onClick = { grpInput = g }) {
                                Text("#$g", color = C.t1, fontSize = 13.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setUpGroup(editUp!!, grpInput.trim())
                    editUp = null
                }) { Text("确定", color = C.t1) }
            },
            dismissButton = {
                TextButton(onClick = { editUp = null }) { Text("取消", color = C.t2) }
            },
            containerColor = C.card
        )
    }
}

/** 添加 UP:搜索 + 添加 */
@Composable
private fun AddUpScreen(vm: BiliViewModel, onBack: () -> Unit) {
    var kw by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    fun search() {
        if (kw.isBlank() || vm.searchingUps) return
        focus.clearFocus()
        submitted = true
        vm.searchUps(kw)
    }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("添加UP主")
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(value = kw, onValueChange = { kw = it },
                placeholder = { Text("搜索 UP 主名", color = C.t2, fontSize = 13.sp) },
                singleLine = true,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = C.soft,
                    unfocusedContainerColor = C.soft,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = C.t1),
                modifier = Modifier.weight(1f),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search() }))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { search() }, enabled = kw.isNotBlank() && !vm.searchingUps,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = C.block)) {
                Text("搜索", color = C.onBlock)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (submitted && vm.msg.isNotEmpty()) Text(vm.msg, color = C.t2, fontSize = 12.sp)
        LazyColumn {
            items(vm.searchResults, key = { it.id }) { up ->
                val added = remember(up.id, vm.ups) { vm.ups.any { it.id == up.id } }
                TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        // UP 头像
                        UpAvatar(up.face, up.name, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(up.name, color = C.t1, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                            Text(if (up.fans > 0) "粉丝 ${fmtFans(up.fans)}" else "—", color = C.t2, fontSize = 12.sp)
                        }
                        if (added) {
                            Text("已添加", color = C.t2, fontSize = 12.sp)
                        } else {
                            Button(onClick = { vm.addUpAndSync(up) },
                                colors = ButtonDefaults.buttonColors(containerColor = C.block)) { Text("添加", color = C.onBlock) }
                        }
                    }
                }
            }
        }
    }
}

/** 删除 UP:列表 + 二次确认 */
@Composable
private fun DeleteUpScreen(vm: BiliViewModel, onBack: () -> Unit) {
    var confirmMid by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("删除UP主")
        }
        Spacer(Modifier.height(12.dp))
        if (vm.ups.isEmpty()) {
            Text("尚未添加任何 UP", color = C.t2, fontSize = 13.sp)
            return@Column
        }
        LazyColumn {
            items(vm.ups, key = { it.id }) { u ->
                TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        UpAvatar(u.face, u.name, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(u.name, color = C.t1, modifier = Modifier.weight(1f))
                        if (confirmMid == u.id) {
                            Row {
                                TextButton(onClick = { vm.removeUp(u.id); confirmMid = null }) {
                                    Text("确认删除", color = Color(0xFFFF3B30))
                                }
                                TextButton(onClick = { confirmMid = null }) { Text("取消", color = C.t2) }
                            }
                        } else {
                            TextButton(onClick = { confirmMid = u.id }) { Text("删除", color = Color(0xFFFF3B30)) }
                        }
                    }
                }
            }
        }
    }
}

private fun fmtFans(f: Long): String = when {
    f >= 10000 -> "%.1f万".format(f / 10000.0)
    else -> f.toString()
}

// ============================================================================
// v0.3 新增页面:UP 主合集浏览 / 云端收藏夹
// ============================================================================

/** UP 主合集浏览:选 UP → 看该 UP 的合集/系列列表 → 点开合集 → 合集视频(自动连播) */
@Composable
fun SeasonBrowserScreen(vm: BiliViewModel, onBack: () -> Unit, onPlay: (Video, List<Video>) -> Unit) {
    // v1.2.0 feat: stage 提升到 VM（播放返回后停留在合集视频页，不再跳回"我的"）
    val stage = vm.seasonStage
    fun gotoStage(s: Int) { vm.seasonStage = s }
    // v1.2.0 feat(需求2): 合集内搜索（按标题/关键词过滤当前合集视频）
    var seasonQuery by rememberSaveable(vm.seasonTitle) { mutableStateOf("") }
    // v2.6.0: 合集内按分类（B 站合集的 section）筛选，-1 = 全部
    var sectionIndex by rememberSaveable(vm.seasonTitle) { mutableIntStateOf(-1) }
    val seasonSections = vm.seasonSections.filter { it.videos.isNotEmpty() }
    LaunchedEffect(vm.seasonTitle, vm.seasonVideos.size) {
        // 合集视频加载完后，用第一集的详情反查章节结构——合集列表接口本身不带 section。
        if (stage == 2 && seasonSections.isEmpty()) {
            vm.seasonVideos.firstOrNull()?.bvid?.let { vm.fetchSeasonSectioned(it) }
        }
    }
    val goBack: () -> Unit = {
        if (stage == 0) {
            vm.seasonReturnOpen = false
            onBack()
        } else {
            if (stage == 2) seasonQuery = ""
            gotoStage(stage - 1)
        }
    }
    BackHandler(onBack = goBack)
    val upName = remember(vm.ups) { vm.ups.associate { it.id to it.name } }

    when (stage) {
        0 -> {
            Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TeakBackChip(onClick = goBack)
                    TeakHeadTitle("UP主合集")
                }
                Spacer(Modifier.height(4.dp))
                Text("查看 UP 主在 B 站创建的合集/系列(按课程分组,不用再翻播放量找大合集)",
                    color = C.t2, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                if (vm.ups.isEmpty()) {
                    Text("尚未添加任何 UP", color = C.t2, fontSize = 13.sp)
                    return@Column
                }
                LazyColumn {
                    items(vm.ups, key = { it.id }) { u ->
                        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            onClick = { vm.loadSeasons(u.id, u.name); gotoStage(1) }) {
                            Row(Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                UpAvatar(u.face, u.name, size = 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(u.name, color = C.t1)
                                    if (u.grp.isNotBlank()) Text("#${u.grp}", color = C.t2, fontSize = 12.sp)
                                }
                                Text("查看合集 →", color = C.t2, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        1 -> {
            Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TeakBackChip(onClick = goBack)
                    Text("${vm.seasonsOwnerName} 的合集", style = MaterialTheme.typography.titleMedium,
                        color = C.t1, maxLines = 1)
                }
                Spacer(Modifier.height(8.dp))
                if (vm.seasonsLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        TeakLoading()
                    }
                    return@Column
                }
                if (vm.seasons.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (vm.seasonsError.isBlank()) "该 UP 暂无合集/系列\n(合集是 UP 主在 B 站手动创建的章节)"
                                else "合集列表加载失败\n${vm.seasonsError}",
                                color = C.t2, fontSize = 13.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            if (vm.seasonsError.isNotBlank()) {
                                Spacer(Modifier.height(12.dp))
                                TextButton(onClick = { vm.loadSeasons(vm.seasonsOwnerMid, vm.seasonsOwnerName) }) {
                                    Text("重试", color = C.t1)
                                }
                            }
                        }
                    }
                    return@Column
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(vm.seasons, key = { it.seasonId }) { s ->
                        TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                vm.loadSeasonVideos(s.seasonId, s.title, s.type, vm.seasonsOwnerMid)
                                gotoStage(2)
                            }) {
                            Row(Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.title, color = C.t1, fontSize = 14.sp,
                                        maxLines = 2, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                    Text("共 ${s.total} 集", color = C.t2, fontSize = 12.sp)
                                }
                                Text("▶", color = C.t1, fontSize = 16.sp)
                            }
                        }
                    }
                }
            }
        }
        else -> {
            // stage 2: 合集视频(点第一条即开始连播)
            Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TeakBackChip(onClick = goBack)
                    Text(vm.seasonTitle.removePrefix("合集·").removePrefix("系列·"),
                        style = MaterialTheme.typography.titleMedium,
                        color = C.t1, maxLines = 1, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(4.dp))
                Text("共 ${vm.seasonVideos.size} 集 · 播放完自动播下一集",
                    color = C.t2, fontSize = 12.sp)
                // v2.6.0: 合集分类。B 站合集可以分章节，之前只有播放页能看到，列表页看不到。
                if (seasonSections.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HomeFilterChip("全部 ${vm.seasonVideos.size}", sectionIndex < 0) { sectionIndex = -1 }
                        seasonSections.forEachIndexed { index, section ->
                            HomeFilterChip("${section.name} ${section.videos.size}", sectionIndex == index) {
                                sectionIndex = index
                            }
                        }
                    }
                }
                // v1.2.0 feat(需求2): 合集内搜索框
                TeakTextField(
                    value = seasonQuery, onValueChange = { seasonQuery = it },
                    label = { Text("在合集内搜索（标题/关键词）", fontSize = 12.sp) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                if (vm.seasonVideosLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        TeakLoading()
                    }
                    return@Column
                }
                if (vm.seasonVideos.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 24.dp)) {
                            Text(
                                if (vm.seasonError.isBlank()) "合集内容为空"
                                else "合集加载失败\n${vm.seasonError}",
                                color = C.t2, fontSize = 13.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = { vm.retrySeasonVideos() }) { Text("重试", color = C.t1) }
                        }
                    }
                    return@Column
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // v2.6.0: 先按分类取子集，再按关键词过滤
                    val base = if (sectionIndex in seasonSections.indices) seasonSections[sectionIndex].videos
                               else vm.seasonVideos
                    val filtered = if (seasonQuery.isBlank()) base
                        else base.filter {
                            it.title.contains(seasonQuery, true) || it.bvid.contains(seasonQuery, true)
                        }
                    items(filtered, key = { it.bvid.ifBlank { it.id.toString() } }) { v ->
                        VideoRow(v, vm.seasonsOwnerName, onClick = {
                            // v1.2.0 feat: 记住来源合集与本集，播放返回后回到合集并高亮
                            vm.seasonReturnOpen = true
                            vm.seasonLastBvid = v.bvid
                            vm.saveSeasonLastWatched(vm.seasonTitle, v.bvid)
                            onPlay(v, vm.seasonVideos)
                        })
                    }
                }
            }
        }
    }
}

/** 云端收藏夹:登录账号在 B 站的收藏夹(同步展示,可播放) */
@Composable
fun CloudFavScreen(vm: BiliViewModel, onBack: () -> Unit, onPlay: (Video, List<Video>) -> Unit) {
    var openFolder by rememberSaveable { mutableStateOf<Long?>(null) } // null=夹列表, 非null=夹内视频
    LaunchedEffect(openFolder, vm.favFolders) {
        // 旋转等重建场景下，ViewModel 没有内容时才重新载入，避免覆盖当前列表。
        if (openFolder != null && vm.favFolderVideos.isEmpty() && !vm.favFolderVideosLoading) {
            vm.favFolders.firstOrNull { it.id == openFolder }?.let { vm.loadFavFolderVideos(it.id, it.title, it.count) }
        }
    }
    BackHandler { if (openFolder != null) openFolder = null else onBack() }

    if (openFolder == null) {
        Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TeakBackChip(onClick = onBack)
                TeakHeadTitle("B站收藏")
            }
            Spacer(Modifier.height(4.dp))
            Text("B 站账号里的收藏夹(实时读取,点击进入)",
                color = C.t2, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            if (vm.favFoldersLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    TeakLoading()
                }
                return@Column
            }
            if (vm.favFolders.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (vm.msg.isNotEmpty()) vm.msg else "未获取到收藏夹\n(需登录 B 站账号)",
                        color = C.t2, fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                return@Column
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.favFolders, key = { it.id }) { f ->
                    TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { vm.loadFavFolderVideos(f.id, f.title, f.count); openFolder = f.id }) {
                        Row(Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.title, color = C.t1, fontSize = 14.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                Text("共 ${f.count} 条", color = C.t2, fontSize = 12.sp)
                            }
                            Text("▶", color = C.t1, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    } else {
        val folder = vm.favFolders.firstOrNull { it.id == openFolder }
        Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TeakBackChip(onClick = { openFolder = null })
                Text(folder?.title ?: "收藏夹", style = MaterialTheme.typography.titleMedium,
                    color = C.t1, maxLines = 1, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(4.dp))
            Text("共 ${vm.favFolderVideos.size} 条 · 失效视频已自动隐藏",
                color = C.t2, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            if (vm.favFolderVideosLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    TeakLoading()
                }
                return@Column
            }
            if (vm.favFolderVideos.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("收藏夹为空(或全部失效)", color = C.t2, fontSize = 13.sp)
                }
                return@Column
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.favFolderVideos, key = { it.id }) { v ->
                    VideoRow(v, "", onClick = { onPlay(v, vm.favFolderVideos) })
                }
            }
        }
    }
}

/** 离线缓存管理页(v0.4.1) */
@Composable
fun CacheScreen(vm: BiliViewModel, onBack: () -> Unit, onPlayCache: (Video, String) -> Unit) {
    BackHandler(onBack = onBack)
    var pendingDelete by remember { mutableStateOf<BiliViewModel.CachedVideo?>(null) }
    var cacheNotice by remember { mutableStateOf("") }
    val knownVideos = remember(vm.vids, vm.favs, vm.seasonVideos, vm.favFolderVideos, vm.bvidResult) {
        (vm.vids + vm.favs + vm.seasonVideos + vm.favFolderVideos + listOfNotNull(vm.bvidResult)).associateBy { it.bvid }
    }
    val active = vm.cacheTasks.filter { it.status != BiliViewModel.CacheStatus.FAILED }
    val failed = vm.cacheTasks.filter { it.status == BiliViewModel.CacheStatus.FAILED }
    val cached = vm.cachedVideos
    Column(Modifier.fillMaxSize().teakEnter().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("离线缓存")
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (cacheNotice.isNotBlank()) item { Text(cacheNotice, color = C.t2, fontSize = 12.sp) }
            if (active.isNotEmpty()) {
                item(key = "active") { NeoGroupLabel("缓存队列 · ${active.size} 个") }
                items(active, key = { "task-${it.id}" }) { task ->
                    CacheTaskCard(task, onRetry = { vm.retryCacheTask(task.id) }, onDismiss = { vm.dismissCacheTask(task.id) })
                }
            }
            if (failed.isNotEmpty()) {
                item(key = "failed") { NeoGroupLabel("下载失败 · ${failed.size} 个") }
                items(failed, key = { "task-${it.id}" }) { task ->
                    CacheTaskCard(task, onRetry = { vm.retryCacheTask(task.id) }, onDismiss = { vm.dismissCacheTask(task.id) })
                }
            }
            item(key = "cached") {
                NeoGroupLabel("已缓存 · ${cached.size} 个 · ${fmtSize(cached.sumOf { it.size })}")
            }
            if (cached.isEmpty()) item {
                Text(if (active.isNotEmpty()) "下载完成后可在这里离线播放。" else "在播放页点「缓存」，即可下载当前分 P。",
                    color = C.t2, fontSize = 13.sp)
            }
            items(cached, key = { it.path }) { c ->
                TeakCard(color = C.card, contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp)) {
                        Text(c.title, color = C.t1, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                        Text(listOfNotNull(c.partTitle.takeIf { it.isNotBlank() }, fmtSize(c.size)).joinToString(" · "),
                            color = C.t2, fontSize = 12.sp)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = {
                                val path = vm.cachedPath(c.bvid, c.cid)
                                if (path == null) {
                                    vm.loadCached()
                                    cacheNotice = "缓存文件已失效，请重新下载。"
                                } else {
                                    val v = knownVideos[c.bvid]?.copy(cid = c.cid)
                                        ?: Video(id = c.bvid.hashCode().toLong(), bvid = c.bvid, cid = c.cid,
                                            upId = "", title = c.title, durationSec = 0)
                                    onPlayCache(v, path)
                                }
                            }) { Text("离线播放", color = C.t1) }
                            TextButton(onClick = { pendingDelete = c }) { Text("删除", color = C.t2) }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { c ->
        TeakDialog(onDismissRequest = { pendingDelete = null }, containerColor = C.card,
            title = { Text("删除缓存", color = C.t1) },
            text = { Text("删除「${c.partTitle.ifBlank { c.title }.take(30)}」的缓存后，需要重新下载才能离线播放。", color = C.t2) },
            confirmButton = {
                Button(onClick = { vm.deleteCache(c.path); pendingDelete = null },
                    colors = ButtonDefaults.buttonColors(containerColor = C.block, contentColor = C.onBlock)) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消", color = C.t1) } })
    }
}

@Composable
private fun CacheTaskCard(task: BiliViewModel.CacheTask, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val downloading = task.status == BiliViewModel.CacheStatus.DOWNLOADING
    val failed = task.status == BiliViewModel.CacheStatus.FAILED
    TeakCard(color = C.card, contentPadding = PaddingValues(0.dp),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(task.title, color = C.t1, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            if (task.partTitle.isNotBlank()) Text(task.partTitle, color = C.t2, fontSize = 12.sp)
            Text(when {
                failed -> task.error
                !downloading -> "排队中"
                task.total > 0 -> "下载中 ${task.progress}% · ${fmtSize(task.done)} / ${fmtSize(task.total)}"
                task.done > 0 -> "下载中 · 已接收 ${fmtSize(task.done)}"
                else -> "正在准备下载…"
            }, color = C.t2, fontSize = 12.sp)
            if (downloading) {
                val track = Modifier.fillMaxWidth().padding(top = 4.dp)
                if (task.total > 0) LinearProgressIndicator(progress = { task.progress / 100f },
                    modifier = track, color = C.block, trackColor = C.line)
                else LinearProgressIndicator(modifier = track, color = C.block, trackColor = C.line)
            }
            if (failed) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("移除记录", color = C.t2) }
                TextButton(onClick = onRetry) { Text("重试", color = C.t1) }
            }
        }
    }
}

/** v0.4.17 安全加固:bvid 只保留字母数字/横线/下划线,防路径遍历(导入数据可能被篡改) */
private fun safeBvid(bvid: String): String = bvid.replace(Regex("[^A-Za-z0-9_-]"), "_")

private fun fmtSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 * 1024 -> "%.1fGB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024 * 1024 -> "%.1fMB".format(bytes / (1024.0 * 1024))
    bytes >= 1024 -> "%.1fKB".format(bytes / 1024.0)
    else -> "$bytes B"
}

// ============================================================================
// v0.4.4: 数据同步(导出/导入 JSON 备份) + 日志查看/导出
// ============================================================================
@Composable
private fun SyncScreen(vm: BiliViewModel, onBack: () -> Unit) {
    val ctx = LocalContextSafe()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // 可选择随备份写入本设备的加密凭据。
    var includeCredential by rememberSaveable { mutableStateOf(false) }
    // v2.5: LaTeX 笔记正文体积大，默认不写进备份，按需勾选。
    var includeLatex by rememberSaveable { mutableStateOf(false) }
    var resultMsg by remember { mutableStateOf("") }
    var showLog by remember { mutableStateOf(false) }
    var logLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var logTotal by remember { mutableStateOf(0) }
    // 云端数据备份
    var showCloudDialog by remember { mutableStateOf(false) }
    var cloudMsg by remember { mutableStateOf("") }

    // 导出数据 → 用户选择保存位置(JSON)
    val exportLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            busy = true; resultMsg = ""
            try {
                val json = withContext(Dispatchers.IO) { vm.exportAllData(includeCredential, includeLatex) }
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: throw Exception("无法写入文件")
                }
                // v0.4.5: 导出结果带统计,并提示保存路径
                val backup = org.json.JSONObject(json)
                val cnt = "UP ${backup.optJSONArray("ups")?.length() ?: 0} · 视频 ${backup.optJSONArray("videos")?.length() ?: 0}" +
                    " · 已看 ${backup.optJSONArray("watch")?.length() ?: 0} · 书签 ${backup.optJSONArray("bookmarks")?.length() ?: 0}"
                val credentialNote = (if (backup.has("credential")) "包含本设备的加密凭据。" else "未包含登录凭据。") +
                    if (includeLatex) "含 LaTeX 笔记正文。" else "笔记仅导出 Markdown。"
                resultMsg = "导出成功（$cnt）\n$credentialNote 换机后请重新登录，再从本页单独导入数据。单篇笔记建议在「AI 笔记库」导出 zip（含配图）。"
                com.bililite.core.BiliLog.i("SyncUI", "导出数据成功: $cnt")
            } catch (e: Exception) {
                resultMsg = "导出失败: ${e.message}"
                com.bililite.core.BiliLog.e("SyncUI", "导出失败: ${e.message}", e)
            }
            finally { busy = false }
        }
    }
    // 导入数据 → 用户选择 JSON 备份文件
    val importLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            busy = true; resultMsg = ""
            try {
                val json = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: throw Exception("无法读取文件")
                }
                resultMsg = withContext(Dispatchers.IO) { vm.importAllData(json) }
            } catch (e: Exception) {
                resultMsg = "导入失败: ${e.message}"
                com.bililite.core.BiliLog.e("SyncUI", "导入失败: ${e.message}", e)
            }
            finally { busy = false }
        }
    }
    // 导出日志 → 用户选择保存位置(txt)。v0.4.5: 合并当前日志+轮转旧日志
    val logExportLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) scope.launch {
            busy = true; resultMsg = ""
            try {
                val text = withContext(Dispatchers.IO) { com.bililite.core.BiliLog.exportText() }
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                resultMsg = "✓ 日志已导出(${text.lines().size} 行)"
            } catch (e: Exception) { resultMsg = "日志导出失败: ${e.message}" }
            finally { busy = false }
        }
    }

    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().teakEnter().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakBackChip(onClick = onBack)
            TeakHeadTitle("数据备份与恢复")
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { showCloudDialog = true }, modifier = Modifier.fillMaxWidth()) {
            Text("云端数据备份", color = C.t1)
        }
        if (cloudMsg.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(cloudMsg, color = C.t2, fontSize = 11.sp)
        }
        Spacer(Modifier.height(12.dp))
        Text("备份包含订阅、收藏、观看记录、书签、AI 笔记和设置。换机或清除应用数据后，请重新登录，再从本页单独导入备份。离线视频需重新下载。",
            color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(16.dp))

        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = includeCredential,
                onCheckedChange = { includeCredential = it },
                colors = CheckboxDefaults.colors(checkedColor = C.brand))
            Column(Modifier.weight(1f)) {
                Text("包含本设备的登录凭据", color = C.t1, fontSize = 13.sp)
                Text("凭据加密后仅供生成备份的应用使用，换机后需重新登录。",
                    color = C.t3, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = includeLatex,
                onCheckedChange = { includeLatex = it },
                colors = CheckboxDefaults.colors(checkedColor = C.brand))
            Column(Modifier.weight(1f)) {
                Text("包含 LaTeX 笔记正文", color = C.t1, fontSize = 13.sp)
                Text("会明显增大备份体积。单篇导出 zip 请到「AI 笔记库」右上角导出；云端备份不含 LaTeX。",
                    color = C.t3, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
        OutlinedButton(onClick = { exportLauncher.launch("bililite_backup_${System.currentTimeMillis()}.json") },
            enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("导出全部数据(收藏/UP/已看/书签/队列/设置)", color = C.t1)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = {
            importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/*"))
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("从备份文件导入数据", color = C.t1)
        }

        Spacer(Modifier.height(24.dp))
        Text("日志(遇到问题请先导出日志,反馈时附上日志文件)",
            color = C.t2, fontSize = 12.sp)
        // v0.4.19: 标注反馈邮箱,提示带日志反馈
        Text("反馈邮箱：duanyou88@outlook.com（请附上导出的日志文件）",
            color = C.t2, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { logExportLauncher.launch("bililite_log_${System.currentTimeMillis()}.txt") },
            enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("导出日志文件", color = C.t1)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = {
            scope.launch {
                logLines = withContext(Dispatchers.IO) { com.bililite.core.BiliLog.tail(300) }
                logTotal = logLines.size
                showLog = true
            }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (showLog) "刷新日志(已显示 $logTotal 条)" else "查看日志(最近300条)", color = C.t1)
        }

        if (showLog) {
            Spacer(Modifier.height(12.dp))
            if (logLines.isEmpty()) {
                Text("暂无日志", color = C.t2, fontSize = 13.sp)
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    items(logLines) { line ->
                        // v0.4.5: 按级别着色(E 红 / W 橙 / I 蓝 / D 灰),一眼定位问题
                        val color = when {
                            line.contains("] E/") -> Color(0xFFD32F2F)
                            line.contains("] W/") -> Color(0xFFF57C00)
                            line.contains("] I/") -> Color(0xFF1C88E8)
                            else -> C.t2
                        }
                        Text(line, color = color, fontSize = 11.sp,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    }
                }
            }
        }

        if (busy) {
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(color = C.t1, modifier = Modifier.size(28.dp))
        }
        if (resultMsg.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(resultMsg, color = if (resultMsg.startsWith("✓") || resultMsg.startsWith("导出成功") || resultMsg.startsWith("导入完成"))
                Color(0xFF1C88E8) else Color(0xFFFF3B30), fontSize = 13.sp)
        }
        Spacer(Modifier.weight(1f))
    // 云端数据备份
    if (showCloudDialog) {
        TeakDialog(
            onDismissRequest = { showCloudDialog = false },
            title = { Text("云端数据备份") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("上传或查看当前账号的云端数据备份。换机后请重新登录。\n云端备份只含订阅/收藏/记录与 Markdown 笔记，不含 LaTeX 正文与配图（体积与隐私考虑）。",
                        color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                    TextButton(onClick = {
                        scope.launch {
                            cloudMsg = try {
                                val data = withContext(Dispatchers.IO) { vm.exportAllData(false) }
                                com.bililite.core.BackendApi.dataUpload(ctx, "auto_backup", data)
                                "已上传云备份（60 天后自动过期）"
                            } catch (e: Exception) { "上传失败：${e.message ?: "网络错误"}" }
                        }
                    }) { Text("上传数据到云端备份") }
                    TextButton(onClick = {
                        scope.launch {
                            cloudMsg = try {
                                val list = withContext(Dispatchers.IO) { com.bililite.core.BackendApi.dataList(ctx) }
                                "云端备份 ${list.length()} 份"
                            } catch (e: Exception) { "查询失败：${e.message ?: "网络错误"}" }
                        }
                    }) { Text("查看云端备份") }
                    Text("本地备份文件请通过「从备份文件导入数据」恢复。", color = C.t2, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showCloudDialog = false }) { Text("关闭") } }
        )
    }
    }
}
