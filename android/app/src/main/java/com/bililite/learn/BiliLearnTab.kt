// ============================================================================
// NeoBiliLite v3.4.0 — 底栏「BiliLearn」分栏
// ----------------------------------------------------------------------------
// 原仓库 BiliLearn-AI 的页面顺序在这里保留：选课 → 生成 → 笔记 / 自测 / 脑图 /
// 复盘 / 答疑 / 英语专项。区别只有入口：不是「粘贴 B 站链接」，而是
//   · 从历史记录里挑一门；
//   · 搜索课程名；
//   · 粘贴 BV 号 / 视频链接；
//   · 打开已经生成过的笔记。
// 选好之后走 LearnCourseSource 取字幕，再交给 LearnStudyScreen（与播放器同一套）。
// ============================================================================
package com.bililite.learn

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.core.Teak
import com.bililite.core.TeakCard
import com.bililite.core.TeakPageHeader
import com.bililite.data.Video
import com.bililite.data.Watch
import com.bililite.ui.BiliViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

private data class CoursePick(
    val bvid: String,
    val cid: Long?,
    val title: String,
    val subtitle: String = "",
    val pic: String = "",
    val progress: Int = 0,
)

private data class SearchHit(
    val bvid: String,
    val title: String,
    val author: String,
    val duration: Int,
    val pic: String,
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BiliLearnTabScreen(
    vm: BiliViewModel,
    isTablet: Boolean,
    guestMode: Boolean,
    onPlayAt: (Video, Long) -> Unit,
    onLearnActive: (Boolean) -> Unit,
) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searchError by remember { mutableStateOf("") }

    var notes by remember { mutableStateOf<List<LearnNote>>(emptyList()) }
    var opening by remember { mutableStateOf<CoursePick?>(null) }
    var course by remember { mutableStateOf<LearnCourseSource.Course?>(null) }
    var openError by remember { mutableStateOf("") }
    var showLibrary by remember { mutableStateOf(false) }
    var viewingNote by remember { mutableStateOf<LearnNote?>(null) }
    // v3.6.1: 学段（高中生 / 大学生）+ 科目选择
    var stageIndex by remember { mutableIntStateOf(0) }
    var pickedSubject by remember { mutableStateOf("general") }
    val revision by LearnStore.revision.collectAsState()
    val jobs by LearnJobManager.jobs.collectAsState()

    // v3.5.3: 任何地方生成/删除笔记后自动刷新，底栏始终能看到最新和之前生成的笔记
    LaunchedEffect(revision) {
        notes = withContext(Dispatchers.IO) { LearnStore.list(ctx) }
    }

    // 已打开课程/笔记/笔记库：通知主界面把 Dock 收起来，给全屏内容让位。
    val active = course != null || viewingNote != null || showLibrary
    LaunchedEffect(active) { onLearnActive(active) }
    DisposableEffect(Unit) { onDispose { onLearnActive(false) } }

    LaunchedEffect(opening) {
        val pick = opening ?: return@LaunchedEffect
        openError = ""
        course = null
        try {
            val c = withContext(Dispatchers.IO) {
                LearnCourseSource.load(vm.api, ctx, pick.bvid, pick.cid)
            }
            course = c
        } catch (e: Exception) {
            openError = e.message ?: "课程读取失败"
        } finally {
            opening = null
        }
    }

    fun searchText(text: String) {
        searching = true
        searchError = ""
        scope.launch {
            try {
                val arr = withContext(Dispatchers.IO) { vm.api.searchVideo(text) }
                hits = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val bvid = o.optString("bvid")
                        if (bvid.isBlank()) continue
                        add(
                            SearchHit(
                                bvid = bvid,
                                title = cleanTitle(o.optString("title")),
                                author = o.optString("author"),
                                duration = parseDuration(o.optString("duration")),
                                pic = o.optString("pic").let { if (it.startsWith("//")) "https:$it" else it },
                            )
                        )
                        if (size >= 20) break
                    }
                }
                if (hits.isEmpty()) searchError = "没有搜到课程，换个关键词或直接粘贴 BV 号"
            } catch (e: Exception) {
                searchError = e.message ?: "搜索失败"
            } finally {
                searching = false
            }
        }
    }

    fun submit() {
        val text = query.trim()
        if (text.isEmpty()) return
        val bv = LearnCourseSource.extractBvid(text)
        if (bv != null) {
            opening = CoursePick(bv, null, "")
            return
        }
        searchText(text)
    }

    Box(Modifier.fillMaxSize().background(C.bg)) {
        Column(Modifier.fillMaxSize()) {
            TeakPageHeader(
                title = "BiliLearn",
                subtitle = "把 B 站学习视频转成结构化笔记、自测题与复习资料",
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    // v3.6.1: 学段 + 科目选择（高中生 / 大学生两个框）
                    val stage = LearnSubjects.stages[stageIndex]
                    TeakCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Text("按学段选科目", color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text("先选高中生或大学生，再点科目，直接搜对应网课。",
                            color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LearnSubjects.stages.forEachIndexed { idx, st ->
                                val on = idx == stageIndex
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (on) C.brand.copy(alpha = 0.14f) else C.card,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.2.dp, if (on) C.brand.copy(alpha = 0.6f) else C.line),
                                    modifier = Modifier.weight(1f).clickable { stageIndex = idx }
                                ) {
                                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                        Text(st.title, color = if (on) C.brand else C.t1, fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold)
                                        Text(st.subtitle, color = C.t2, fontSize = 10.sp, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            stage.subjects.forEach { opt ->
                                val on = pickedSubject == opt.id
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (on) C.brand else C.card,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp, if (on) C.brand else C.line),
                                    modifier = Modifier.clickable {
                                        pickedSubject = opt.id
                                        query = opt.searchHint
                                        searchText(opt.searchHint)
                                    }
                                ) {
                                    Text(
                                        opt.label,
                                        color = if (on) C.onBrand else C.t1,
                                        fontSize = 13.sp,
                                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    // 「选课」卡：链接 / BV / 关键词都走这里
                    TeakCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Text("选择要学的网课", color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "粘贴 B 站链接 / BV 号，或输入课程名搜索；也可以用下面的历史记录。",
                            color = C.t2, fontSize = 12.sp, lineHeight = 18.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            placeholder = { Text("BV1xx411c7mD / 课程名 / 链接", color = C.t3, fontSize = 13.sp) },
                            trailingIcon = {
                                IconButton(onClick = { submit() }, enabled = !searching && query.isNotBlank()) {
                                    if (searching) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = C.brand)
                                    } else {
                                        Icon(Icons.Filled.Search, "搜索", tint = C.brand)
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = C.brand,
                                unfocusedBorderColor = C.line,
                                focusedTextColor = C.t1,
                                unfocusedTextColor = C.t1,
                            ),
                        )
                        if (guestMode) {
                            Spacer(Modifier.height(6.dp))
                            Text("游客模式不能调用 AI，选课与笔记仍可查看", color = C.t3, fontSize = 11.sp)
                        }
                    }
                }

                val activeJobs = jobs.filter { it.running || it.status == "failed" }
                if (activeJobs.isNotEmpty()) {
                    items(activeJobs, key = { "job:" + it.id }) { job ->
                        if (job.running) {
                            TeakCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = C.brand)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(job.title.ifBlank { job.bvid }, color = C.t1, fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${job.stage.ifBlank { "正在生成学习笔记…" }} · ${(job.progress * 100).toInt()}%",
                                            color = C.t2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { job.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = C.brand, trackColor = C.line,
                                )
                            }
                        } else {
                            TeakCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("生成失败 · ${job.title.ifBlank { job.bvid }}", color = C.t1,
                                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(job.error.ifBlank { "请重试" }, color = C.t2, fontSize = 11.sp,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    TextButton(onClick = {
                                        LearnJobManager.dismissFailed(ctx, job.id)
                                    }) { Text("知道了", color = C.brand, fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }

                if (searchError.isNotBlank()) {
                    item { Text(searchError, color = C.t2, fontSize = 12.sp) }
                }

                if (hits.isNotEmpty()) {
                    item { SectionTitle("搜索结果", "${hits.size} 门") }
                    items(hits, key = { "s" + it.bvid }) { hit ->
                        CourseRow(
                            title = hit.title,
                            meta = listOf(hit.author, fmtDuration(hit.duration)).filter { it.isNotBlank() }
                                .joinToString(" · "),
                            onClick = { opening = CoursePick(hit.bvid, null, hit.title) },
                        )
                    }
                }

                val history = vm.history
                if (history.isNotEmpty()) {
                    item { SectionTitle("继续学习", "最近 ${history.size} 条 · 左右滑动") }
                    // v3.6.3: 历史记录改成横向滑动的单条封面/标题卡片，一屏一条，
                    // 封面在上、标题在下，右侧露出下一张的边提示还能往左滑。
                    item {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(end = 6.dp),
                        ) {
                            items(history.take(12), key = { "h" + it.videoId }) { w ->
                                val video = vm.vids.firstOrNull { v -> v.id == w.videoId }
                                val bvid = video?.bvid.orEmpty()
                                HistoryCoverCard(
                                    title = video?.title ?: "视频 ${w.videoId}",
                                    pic = video?.pic.orEmpty(),
                                    progress = w.progress,
                                    onClick = {
                                        if (bvid.isBlank()) openError = "这条历史缺少 BV 号，换一条试试"
                                        else opening = CoursePick(bvid, w.cid.takeIf { it > 0 }, video?.title.orEmpty())
                                    },
                                )
                            }
                        }
                    }
                }

                item {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("我的学习笔记", "${notes.size} 份", Modifier.weight(1f))
                        Text(
                            "全部",
                            color = C.brand, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showLibrary = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (notes.isEmpty()) {
                    item {
                        Text("还没有笔记。选一门课，生成后章节、自测、脑图都会出现在这里。",
                            color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                } else {
                    items(notes, key = { "n" + it.bvid }) { n ->
                        CourseRow(
                            title = n.title,
                            meta = buildString {
                                append(LearnSubjects.label(n.subject)).append(" · ").append(n.chapters.size).append(" 章")
                                if (n.quiz.isNotEmpty()) append(" · ").append(n.quiz.size).append(" 题")
                                if (n.words.isNotEmpty()) append(" · ").append(n.words.size).append(" 词")
                                append(" · ").append(when (n.status) {
                                    "done" -> "已学完"; "learning" -> "学习中"; else -> "未学"
                                })
                            },
                            onClick = { viewingNote = n },
                        )
                    }
                }

                item {
                    TeakCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.MenuBook, null, tint = C.brand, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("BiliLearn 怎么用", color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "输入一门课（历史记录 / 搜索 / BV 号或链接都行），程序自动提取字幕、调用你配置的" +
                                "模型生成笔记。知识点按「定义 → 推导 → 例题 → 结论」组织，全部绑定" +
                                " HH:MM:SS 时间戳，点击即跳到视频对应片段；配套阶梯自测、错题本、复盘与" +
                                "思维导图。所有数据只保存在本机，API Key 不上传。",
                            color = C.t2, fontSize = 12.sp, lineHeight = 19.sp,
                        )
                    }
                }
            }
        }

        // 加载中
        val pick = opening
        if (pick != null) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                TeakCard(Modifier.wrapContentWidth(), contentPadding = PaddingValues(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = C.brand)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(if (pick.title.isBlank()) "正在读取课程…" else pick.title,
                                color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("拿分 P 与字幕", color = C.t2, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 错误提示
        if (openError.isNotBlank()) {
            AlertDialog(
                onDismissRequest = { openError = "" },
                containerColor = C.card,
                shape = RoundedCornerShape(22.dp),
                title = { Text("这门课暂时打不开", color = C.t1, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                text = { Text(openError, color = C.t2, fontSize = 13.sp, lineHeight = 20.sp) },
                confirmButton = { TextButton(onClick = { openError = "" }) { Text("好", color = C.brand) } },
            )
        }

        // 已打开：整页交给学习页
        course?.let { c ->
            BackHandler { course = null }
            LearnStudyScreen(
                bvid = c.bvid,
                cid = c.cid,
                title = if (c.partTitle.isBlank()) c.title else "${c.title} · ${c.partTitle}",
                transcript = c.transcript,
                onSeek = { sec ->
                    val video = Video(
                        id = c.aid, bvid = c.bvid, cid = c.cid, upId = "",
                        title = c.title, durationSec = c.durationSec, pic = c.pic,
                    )
                    onPlayAt(video, sec)
                },
                onClose = {
                    course = null
                    scope.launch {
                        notes = withContext(Dispatchers.IO) { LearnStore.list(ctx) }
                    }
                },
                partLabel = c.partTitle,
                initialSubject = pickedSubject,
            )
        }

        // v3.5.3: 直接打开已保存的笔记（不需要重新拉字幕/联网）
        viewingNote?.let { n ->
            LearnNoteViewer(note = n, onBack = { viewingNote = null })
        }

        if (showLibrary) {
            LearnLibraryScreen(
                onBack = { showLibrary = false },
                onOpenNote = { n ->
                    showLibrary = false
                    opening = CoursePick(n.bvid, n.cid.takeIf { it > 0 }, n.title)
                },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String, trailing: String = "", modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        if (trailing.isNotBlank()) Text(trailing, color = C.t3, fontSize = 11.sp)
    }
}

@Composable
private fun CourseRow(title: String, meta: String, onClick: () -> Unit) {
    TeakCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Text(title, color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
        if (meta.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(meta, color = C.t2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * v3.6.3: 「继续学习」的单条卡片——封面在上、标题在下，横向排布可左右滑动。
 * 没有封面（老记录没落封面）时退化成品牌色占位块，卡片宽度固定，滑动时不会跳动。
 */
@Composable
private fun HistoryCoverCard(title: String, pic: String, progress: Int, onClick: () -> Unit) {
    val cover = remember(pic) { if (pic.startsWith("//")) "https:$pic" else pic }
    TeakCard(
        Modifier.width(188.dp),
        onClick = onClick,
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(106.dp).background(C.soft),
            contentAlignment = Alignment.Center,
        ) {
            if (cover.isNotBlank()) {
                coil.compose.AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Filled.MenuBook, contentDescription = null, tint = C.t3,
                    modifier = Modifier.size(28.dp))
            }
            if (progress > 0) {
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp)
                        .background(C.line.copy(alpha = 0.55f))
                ) {
                    Box(
                        Modifier.fillMaxHeight()
                            .fillMaxWidth(progress.coerceIn(1, 100) / 100f)
                            .background(C.brand)
                    )
                }
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(title, color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
            Spacer(Modifier.height(3.dp))
            Text(
                if (progress > 0) "看到 $progress%" else "继续学习",
                color = if (progress > 0) C.brand else C.t3,
                fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun cleanTitle(raw: String): String =
    raw.replace(Regex("<[^>]+>"), "").replace("&quot;", "\"").replace("&amp;", "&")

private fun parseDuration(text: String): Int {
    if (text.isBlank()) return 0
    return try {
        val parts = text.split(":").map { it.trim().toInt() }
        when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    } catch (_: Exception) { 0 }
}

private fun fmtDuration(sec: Int): String {
    if (sec <= 0) return ""
    return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60)
}
