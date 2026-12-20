// ============================================================================
// NeoBiliLite v2.0 — Agent 实验性功能：AI 智能找视频（Beta）
// ----------------------------------------------------------------------------
// 用户描述「哪里没听懂」或拍照上传题目 → AI 先解答/理解 → 提炼搜索关键词
// → 搜 B 站（全站 / 仅已订阅 UP 主）→ 本地排序 → 给出可播放的网课列表。
//
// 设计取舍：
//  · 只调 1 次大模型（feature=ask，复用现有计费与模型选择），把「解题 + 关键词」
//    一次问完，避免多轮往返拖慢体验、也避免后端新增 feature 白名单的风险。
//  · 搜索走 BiliApi.searchVideo（已带 WBI 签名），按标题命中词数 + 播放量排序，
//    不做二次 AI 精排——Beta 阶段先保证「找得到、点得开」。
//  · 结果仅作学习参考，界面常驻 Beta 提示；游客不可使用（由调用方与 AiClient 双重拦截）。
// ============================================================================
package com.bililite.ainotes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.bililite.core.BiliApi
import com.bililite.core.C
import com.bililite.core.ModelChoice
import com.bililite.core.Neo
import com.bililite.core.TierBanner
import com.bililite.data.Video
import com.bililite.ui.BiliViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import com.bililite.core.TeakDialog
import com.bililite.core.TeakTextField
import com.bililite.core.TeakTopBar
import com.bililite.core.teakClickable

/** 搜索范围：全站 / 只在已订阅 UP 主中找。 */
enum class AgentScope { ALL, SUBSCRIBED }

/**
 * 进程内会话：从 Agent 结果点开视频再返回时，保留上一次的提问与结果。
 * 只存内存，不落盘；退出 App 后自然清空。
 */
object AgentSession {
    val queryState = mutableStateOf("")
    val planState = mutableStateOf<AgentEngine.Plan?>(null)
    val resultsState = mutableStateOf<List<Video>>(emptyList())
    val scopeState = mutableStateOf(AgentScope.ALL)
    val searchedState = mutableStateOf(false)
}

/**
 * Agent 的纯逻辑层。所有不依赖 Android UI 的函数都放在这里，便于 JVM 单测
 * （见 app/src/test/.../AgentFindCourseTest.kt）。
 */
object AgentEngine {

    data class Plan(
        val subject: String,
        val explanation: String,
        val keywords: List<String>,
        /** AI 原文解析失败、退回用户原文搜索时为 true，界面据此提示。 */
        val fallback: Boolean = false
    )

    private const val SYSTEM_PROMPT = """你是「AI 找课助手」，服务对象是正在自学的学生。
用户会描述一个没听懂的知识点，或上传一张不会做的题目照片。

你的任务：
1. 如果收到题目图片，先用 3-6 句话把解题思路讲清楚（用简体中文，公式用普通文本）。
2. 判断这属于哪个学科/主题。
3. 提炼 2-3 个适合在 B 站搜索网课的关键词。关键词要具体、口语化、带学科名，
   例如「泰勒展开 直观理解」「考研数学 泰勒公式」「高中物理 电磁感应」。
   不要用「教程」「视频」这类泛词单独作为关键词。

只输出一个 JSON 对象，不要 Markdown 代码块，不要任何解释文字。格式：
{"subject":"学科或主题","explain":"解答或一句话诊断","keywords":["关键词1","关键词2"]}"""

    /** HTML 高亮标签清理（B 站搜索结果标题带 <em class="keyword">）。 */
    fun stripHtml(raw: String): String = raw
        .replace(Regex("<[^>]+>"), "")
        .replace("&quot;", "\"")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#39;", "'")
        .trim()

    /** 关键词清洗：去标点/换行，压空格，限长。 */
    fun sanitizeKeyword(raw: String): String = stripHtml(raw)
        .replace(Regex("[\\r\\n\\t]+"), " ")
        // v2.0 fix：补上 / \ · — … 等分隔符。B 站搜索拿到 “线代/特征值” 会当成非法词，
        // 原实现只清了中英文标点，导致这类关键词搜不到结果。
        .replace(Regex("[，。！？、；：\"'“”‘’（）()\\[\\]【】{}<>|/\\\\·•—…]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(24)

    private fun splitLoose(text: String, out: MutableList<String>) {
        text.split(Regex("[\\s,，、;；/]+"))
            .map { sanitizeKeyword(it) }
            .filter { it.length >= 2 }
            .forEach { out += it }
    }

    /**
     * 解析模型返回的 JSON。容错：代码围栏、前后废话、字段别名、关键词写成字符串。
     * 任何失败都退回「用用户原文分词搜索」，保证功能不会因为模型跑偏而完全不可用。
     */
    fun parsePlan(raw: String, fallback: String): Plan {
        val text = raw.trim()
            .removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            .removeSuffix("```").trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        val json = if (start >= 0 && end > start) {
            runCatching { JSONObject(text.substring(start, end + 1)) }.getOrNull()
        } else null

        var subject = json?.optString("subject").orEmpty().trim()
        var explain = json?.optString("explain").orEmpty().trim()
        if (explain.isBlank()) explain = json?.optString("explanation").orEmpty().trim()
        if (explain.isBlank()) explain = json?.optString("answer").orEmpty().trim()

        val kws = mutableListOf<String>()
        json?.optJSONArray("keywords")?.let { arr ->
            for (i in 0 until arr.length()) {
                val s = arr.optString(i)
                if (s.isNotBlank()) kws += s
            }
        }
        if (kws.isEmpty()) {
            val single = json?.optString("keywords").orEmpty()
            if (single.isNotBlank()) splitLoose(single, kws)
        }
        val fromAi = kws.isNotEmpty()
        if (kws.isEmpty()) splitLoose(fallback, kws)

        val cleaned = kws.map { sanitizeKeyword(it) }
            .filter { it.isNotBlank() && it.length >= 2 }
            .distinct()
            .take(3)
        if (subject.isBlank()) subject = "学习视频"
        if (cleaned.isEmpty()) {
            val bare = sanitizeKeyword(fallback)
            return Plan(subject, explain, if (bare.isBlank()) emptyList() else listOf(bare), fallback = true)
        }
        return Plan(subject, explain, cleaned, fallback = !fromAi)
    }

    /** 搜索结果 JSON → Video。字段兼容 search/type 与 view 两种结构。 */
    fun toVideo(o: JSONObject): Video? {
        val bvid = o.optString("bvid").trim()
        if (bvid.isBlank()) return null
        val aid = o.optLong("aid", o.optLong("id", 0L))
        val upId = o.optString("mid").ifBlank {
            o.optJSONObject("owner")?.optString("mid").orEmpty()
        }
        val durRaw = o.opt("duration")
        val secs = when (durRaw) {
            is Number -> durRaw.toInt()
            is String -> parseDuration(durRaw)
            else -> 0
        }
        val pic = o.optString("pic").let {
            when {
                it.startsWith("//") -> "https:$it"
                it.startsWith("http") -> it
                else -> it
            }
        }
        return Video(
            id = aid,
            bvid = bvid,
            upId = upId,
            title = stripHtml(o.optString("title")),
            durationSec = secs,
            pic = pic,
            playCount = o.optLong("play", 0L),
            pubdate = o.optLong("pubdate", 0L)
        )
    }

    /** "12:34" / "1:02:03" → 秒。 */
    fun parseDuration(raw: String): Int {
        val parts = raw.trim().split(":")
        if (parts.isEmpty()) return 0
        var total = 0
        for (p in parts) {
            val n = p.toIntOrNull() ?: return 0
            total = total * 60 + n
        }
        return total
    }

    /** 标题命中关键词越多、播放量越高越靠前。 */
    fun rank(videos: List<Video>, keywords: List<String>): List<Video> {
        val tokens = keywords
            .flatMap { it.split(" ") }
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
        return videos.sortedWith(
            compareByDescending<Video> { v ->
                tokens.count { v.title.contains(it, true) } * 10 +
                    if (keywords.any { v.title.contains(it, true) }) 5 else 0
            }.thenByDescending { it.playCount }
        )
    }

    /** 搜索：关键词逐个搜（最多 2 个），合并去重；订阅范围再做 UP 过滤与本地补足。 */
    suspend fun search(
        api: BiliApi,
        keywords: List<String>,
        scope: AgentScope,
        subscribedMids: Set<String>,
        localVideos: List<Video>
    ): List<Video> = withContext(Dispatchers.IO) {
        val merged = LinkedHashMap<String, Video>()
        keywords.take(2).forEach { kw ->
            val arr: JSONArray = try {
                api.searchVideo(kw)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                JSONArray()
            }
            for (i in 0 until arr.length()) {
                val v = toVideo(arr.optJSONObject(i) ?: continue) ?: continue
                merged.putIfAbsent(v.bvid, v)
            }
        }
        var list = merged.values.toList()
        if (scope == AgentScope.SUBSCRIBED) {
            list = list.filter { it.upId in subscribedMids }
            if (list.size < 4) {
                val extra = localVideos.filter { v ->
                    v.upId in subscribedMids && keywords.any { v.title.contains(it, true) }
                }
                list = (list + extra).distinctBy { it.bvid }
            }
        }
        rank(list, keywords).take(12)
    }

    /** 调一次大模型，拿「解答 + 关键词」。图片走多模态 image_url。 */
    suspend fun askPlan(ctx: Context, query: String, imageJpeg: ByteArray?): Plan =
        withContext(Dispatchers.IO) {
            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
            if (imageJpeg != null) {
                val parts = JSONArray()
                val text = if (query.isBlank()) {
                    "请先解答这道题，再给出能找到对应网课的关键词。"
                } else {
                    "用户补充说明：$query\n\n请先解答题目，再给出能找到对应网课的关键词。"
                }
                parts.put(JSONObject().put("type", "text").put("text", text))
                parts.put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject()
                            .put("url", "data:image/jpeg;base64," + android.util.Base64
                                .encodeToString(imageJpeg, android.util.Base64.NO_WRAP))
                            .put("detail", "high")
                    )
                )
                messages.put(JSONObject().put("role", "user").put("content", parts))
            } else {
                messages.put(JSONObject().put("role", "user").put("content", query))
            }
            val modelId = ModelChoice.selected(ctx, "ask")
            val resp = com.bililite.core.BackendApi.aiChat(ctx, "ask", messages, modelId)
            parsePlan(com.bililite.core.BackendApi.extractText(resp), query)
        }

    /** Uri → 降采样 Bitmap，避免直接解码大图 OOM。 */
    fun decodeBitmap(ctx: Context, uri: Uri, maxSide: Int = 1440): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    /** 压成 JPEG 字节；超过 maxSide 先等比缩放。 */
    fun compressJpeg(bmp: Bitmap, maxSide: Int = 1280, quality: Int = 82): ByteArray {
        val maxDim = maxOf(bmp.width, bmp.height)
        val scaled = if (maxDim > maxSide) {
            val ratio = maxSide.toFloat() / maxDim.toFloat()
            Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * ratio).toInt().coerceAtLeast(1),
                (bmp.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else bmp
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== bmp) scaled.recycle()
        return out.toByteArray()
    }
}

// ============================================================================
// UI
// ============================================================================

private const val PREF_AGENT = "bililite_agent"
private const val KEY_BETA_ACK = "beta_ack_v2"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentScreen(
    vm: BiliViewModel,
    isGuest: Boolean,
    onDismiss: () -> Unit,
    onPlay: (Video, List<Video>) -> Unit,
    onNeedLogin: () -> Unit
) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    // 状态放在 AgentSession：点结果进播放器再返回，仍能看到上一次的搜索结果
    var query by AgentSession.queryState
    var scopeSel by AgentSession.scopeState
    var imageBmp by remember { mutableStateOf<Bitmap?>(null) }
    var imageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var plan by AgentSession.planState
    var results by AgentSession.resultsState
    var error by remember { mutableStateOf("") }
    var searched by AgentSession.searchedState

    val prefs = remember { ctx.getSharedPreferences(PREF_AGENT, Context.MODE_PRIVATE) }
    var showBetaDialog by remember { mutableStateOf(!prefs.getBoolean(KEY_BETA_ACK, false)) }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bmp = AgentEngine.decodeBitmap(ctx, uri)
            if (bmp == null) error = "图片读取失败，换一张试试"
            else {
                imageBmp = bmp
                imageBytes = AgentEngine.compressJpeg(bmp)
            }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            imageBmp = bmp
            imageBytes = AgentEngine.compressJpeg(bmp)
        }
    }

    fun clearImage() {
        imageBmp?.let { if (!it.isRecycled) it.recycle() }
        imageBmp = null
        imageBytes = null
    }

    fun submit() {
        if (busy) return
        if (isGuest) {
            onNeedLogin()
            return
        }
        if (query.isBlank() && imageBytes == null) {
            error = "先说说你哪里没懂，或者拍一张题目照片"
            return
        }
        busy = true
        error = ""
        plan = null
        results = emptyList()
        searched = false
        val q = query.trim()
        val bytes = imageBytes
        val mids = vm.ups.map { it.id }.filter { it.isNotBlank() }.toSet()
        val local = vm.vids.toList()
        scope.launch {
            try {
                val p = AgentEngine.askPlan(ctx, q, bytes)
                plan = p
                if (p.fallback) error = "AI 没按格式返回，已改用你的原话搜索"
                if (p.keywords.isEmpty()) {
                    error = "没能提炼出搜索关键词，换个说法再试一次"
                    busy = false
                    return@launch
                }
                val found = AgentEngine.search(vm.api, p.keywords, scopeSel, mids, local)
                results = found
                searched = true
                if (found.isEmpty()) {
                    error = if (scopeSel == AgentScope.SUBSCRIBED) {
                        "已订阅的 UP 主里没找到相关视频，可以切到「全站」再试"
                    } else {
                        "没搜到合适的视频，换个更具体的说法试试"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: com.bililite.core.BackendApi.CreditsRequired) {
                error = "AI 积分不足，请到「我的 → AI 设置」查看积分或签到"
            } catch (e: com.bililite.core.BackendApi.HttpError) {
                error = when (e.status) {
                    401, 403 -> "AI 服务授权不可用，请重新登录后再试"
                    else -> "AI 请求失败（${e.status}），稍后重试"
                }
            } catch (e: AiNotesException) {
                error = e.message ?: "AI 请求失败"
            } catch (_: Exception) {
                error = "网络异常，请检查网络后重试"
            } finally {
                busy = false
            }
        }
    }

    if (showBetaDialog) {
        TeakDialog(
            onDismissRequest = { showBetaDialog = false },
            title = { Text("实验性功能 · Beta") },
            text = {
                Text(
                    "「AI 找课」还在实验阶段，可能出现：\n\n" +
                        "· 识题不准、关键词跑偏，推荐到不相关的视频；\n" +
                        "· 搜索失败或长时间无响应；\n" +
                        "· 结果排序不理想。\n\n" +
                        "结果仅供参考，请结合课程内容自行判断。遇到问题可以在「我的 → 数据备份与恢复」导出日志反馈。",
                    fontSize = 13.sp, lineHeight = 20.sp, color = C.t1
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.edit().putBoolean(KEY_BETA_ACK, true).apply()
                    showBetaDialog = false
                }) { Text("我知道了", color = C.t1) }
            },
            dismissButton = {
                TextButton(onClick = {
                    prefs.edit().putBoolean(KEY_BETA_ACK, true).apply()
                    showBetaDialog = false
                    onDismiss()
                }) { Text("先不用", color = C.t2) }
            },
            containerColor = C.card
        )
    }

    Scaffold(
        topBar = {
            TeakTopBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("AI 找课", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        BetaBadge()
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = C.t1)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = C.bg, titleContentColor = C.t1)
            )
        },
        containerColor = C.bg
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "beta-notice") { BetaNoticeCard() }

                // v3.5.1: free / plus / pro 档位与额度，一眼可见
                item(key = "tier") { TierBanner() }

                item(key = "input") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = C.card),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, C.line)
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("你哪里没听懂？", color = C.t1, fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("可以直接描述知识点，也可以拍题目照片让 AI 先讲一遍。",
                                color = C.t2, fontSize = 12.sp, lineHeight = 17.sp)
                            Spacer(Modifier.height(10.dp))
                            TeakTextField(
                                value = query,
                                onValueChange = { query = it.take(500) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = {
                                    Text("例如：泰勒展开到底在干什么？为什么用多项式逼近函数？",
                                        color = C.t2, fontSize = 13.sp)
                                },
                                minLines = 3,
                                maxLines = 6,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = C.t1,
                                    unfocusedBorderColor = C.line,
                                    cursorColor = C.t1,
                                    focusedTextColor = C.t1,
                                    unfocusedTextColor = C.t1
                                )
                            )

                            if (imageBmp != null) {
                                Spacer(Modifier.height(10.dp))
                                Box {
                                    Image(
                                        bitmap = imageBmp!!.asImageBitmap(),
                                        contentDescription = "待识别的题目",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 180.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    IconButton(
                                        onClick = { clearImage() },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(28.dp)
                                            .background(Color(0x99000000), CircleShape)
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "移除图片",
                                            tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { camera.launch(null) }) {
                                    Icon(Icons.Filled.PhotoCamera, contentDescription = null,
                                        modifier = Modifier.size(16.dp), tint = C.t1)
                                    Spacer(Modifier.width(6.dp))
                                    Text("拍照", color = C.t1, fontSize = 13.sp)
                                }
                                OutlinedButton(onClick = { gallery.launch("image/*") }) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null,
                                        modifier = Modifier.size(16.dp), tint = C.t1)
                                    Spacer(Modifier.width(6.dp))
                                    Text("相册", color = C.t1, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }

                item(key = "scope") {
                    Column {
                        Text("搜索范围", color = C.t2, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScopeChip(
                                "全站",
                                scopeSel == AgentScope.ALL,
                                Modifier.weight(1f)
                            ) { scopeSel = AgentScope.ALL }
                            ScopeChip(
                                if (vm.ups.isEmpty()) "仅订阅 UP 主" else "仅订阅 UP 主（${vm.ups.size}）",
                                scopeSel == AgentScope.SUBSCRIBED,
                                Modifier.weight(1f)
                            ) { scopeSel = AgentScope.SUBSCRIBED }
                        }
                        if (scopeSel == AgentScope.SUBSCRIBED && vm.ups.isEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("还没有订阅 UP 主，先去首页「添加 UP 主」或改用全站搜索。",
                                color = C.t3, fontSize = 11.sp)
                        }
                    }
                }

                item(key = "submit") {
                    Button(
                        onClick = { submit() },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = C.block, contentColor = C.onBlock)
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                Modifier.size(18.dp), strokeWidth = 2.dp, color = C.onBlock)
                            Spacer(Modifier.width(10.dp))
                            Text("Agent 正在理解你的问题…")
                        } else {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null,
                                modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("让 Agent 找课", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (query.isBlank() && imageBmp == null && !searched) {
                    item(key = "examples") { ExampleChips { query = it } }
                }

                plan?.let { p ->
                    item(key = "plan") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Neo.brandWash(com.bililite.core.BiliTheme.dark)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null,
                                        tint = Neo.Violet, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Agent 的理解", color = C.t1, fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.weight(1f))
                                    Text(p.subject, color = C.t2, fontSize = 11.sp)
                                }
                                if (p.explanation.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(p.explanation, color = C.t1, fontSize = 13.sp,
                                        lineHeight = 20.sp)
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("搜索词：" + p.keywords.joinToString(" · "),
                                    color = C.t2, fontSize = 11.sp)
                            }
                        }
                    }
                }

                if (error.isNotBlank()) {
                    item(key = "error") {
                        Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp,
                            lineHeight = 18.sp)
                    }
                }

                if (results.isNotEmpty()) {
                    item(key = "result-title") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("找到 ${results.size} 个相关视频", color = C.t1,
                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            Text("按相关度排序", color = C.t2, fontSize = 11.sp)
                        }
                    }
                    items(results, key = { it.bvid }) { v ->
                        AgentVideoCard(
                            video = v,
                            upName = vm.ups.firstOrNull { it.id == v.upId }?.name.orEmpty(),
                            onClick = { onPlay(v, results) }
                        )
                    }
                    item(key = "disclaimer") {
                        Text(
                            "以上结果由 AI 理解问题后自动检索，可能不准确。建议先看前两个，不合适就换个说法再问一次。",
                            color = C.t3, fontSize = 11.sp, lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BetaBadge() {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Neo.brandWash(com.bililite.core.BiliTheme.dark))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text("Beta", color = Neo.Violet, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BetaNoticeCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = C.soft),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null,
                tint = Neo.Violet, modifier = Modifier.size(16.dp).padding(top = 1.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "实验性功能（Beta）：识题、关键词与推荐结果都可能出错，遇到异常属于已知风险。",
                color = C.t2, fontSize = 11.sp, lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun ScopeChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) C.block else C.card)
            .border(1.dp, if (selected) Color.Transparent else C.line, RoundedCornerShape(12.dp))
            .teakClickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) C.onBlock else C.t1,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ExampleChips(onPick: (String) -> Unit) {
    val examples = listOf(
        "泰勒展开到底在干什么",
        "线性代数 特征值 听不懂",
        "考研英语 长难句 怎么拆",
        "高中物理 电磁感应 楞次定律"
    )
    Column {
        Text("不知道怎么说？试试这些", color = C.t2, fontSize = 11.sp)
        Spacer(Modifier.height(6.dp))
        // 两列小胶囊，避免横向滚动
        examples.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                row.forEach { text ->
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(C.card)
                            .border(1.dp, C.line, RoundedCornerShape(10.dp))
                            .teakClickable { onPick(text) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(text, color = C.t2, fontSize = 11.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AgentVideoCard(video: Video, upName: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().teakClickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = C.card),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, C.line)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .width(128.dp)
                    .height(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(C.soft),
                contentAlignment = Alignment.Center
            ) {
                if (video.pic.isNotBlank()) {
                    AsyncImage(
                        model = video.pic,
                        contentDescription = video.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = C.t2)
                }
                if (video.durationSec > 0) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xCC000000))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(agentTime(video.durationSec), color = Color.White, fontSize = 9.sp)
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(video.title, color = C.t1, fontSize = 13.sp,
                    fontWeight = FontWeight.Medium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append(upName.ifBlank { "UP 主" })
                        if (video.playCount > 0) append(" · ").append(agentPlay(video.playCount)).append("播放")
                    },
                    color = C.t2, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun agentTime(sec: Int): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

private fun agentPlay(c: Long): String = when {
    c >= 100_000_000L -> "%.1f亿".format(c / 100_000_000.0)
    c >= 10_000L -> "%.1f万".format(c / 10_000.0)
    else -> c.toString()
}
