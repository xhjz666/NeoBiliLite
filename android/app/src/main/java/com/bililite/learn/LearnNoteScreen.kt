// ============================================================================
// NeoBiliLite v3.0.0 — BiliLearn-AI 学习页（完整移植）
// ----------------------------------------------------------------------------
// 对应原仓库 NoteDetail.vue + QuizCard.vue + Review.vue + DictationCard.vue 的
// 学习闭环：结构化笔记（章节时间戳可跳转）→ 阶梯自测（AI 逐题批改 + 错题本 +
// 变式题）→ 复盘（薄弱点 + 复习时间点 + 艾宾浩斯计划）→ 箭头脑图（节点点击跳转）
// → AI 答疑 → 英语专项（词汇表 / 精听听写 cloze）。
// ============================================================================
package com.bililite.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.activity.compose.BackHandler
import androidx.compose.material3.*
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.BiliTheme
import com.bililite.core.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.bililite.core.TeakTextField
import com.bililite.core.teakEnter
import com.bililite.core.teakClickable

// ---------------------------------------------------------------- 入口
/**
 * 学习页总入口。已有笔记直接进入学习视图；否则先选学科再生成。
 * @param transcript 带时间戳的字幕全文（[HH:MM:SS] 行）
 * @param onSeek 跳转视频进度（秒）
 */
@Composable
fun LearnStudyScreen(
    bvid: String,
    cid: Long,
    title: String,
    transcript: String,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    partLabel: String = "",
    initialSubject: String = "general",
) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { com.bililite.ainotes.AiNotesStore(context) }
    val client = remember(store) { com.bililite.ainotes.AiClient(store) }
    val scope = rememberCoroutineScope()
    // 全屏覆盖在播放器上：系统返回键先关学习页，而不是直接退出播放器
    BackHandler { onClose() }

    val jobs by LearnJobManager.jobs.collectAsState()
    val revision by LearnStore.revision.collectAsState()
    var note by remember(bvid, partLabel) { mutableStateOf<LearnNote?>(null) }
    var loaded by remember(bvid, partLabel) { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var subject by remember(initialSubject) { mutableStateOf(initialSubject) }
    var busy by remember { mutableStateOf(false) }        // 自测/复盘/听写等二次生成
    var busyText by remember { mutableStateOf("") }

    // v3.5.3: 生成任务交给全局 LearnJobManager，退出页面/切后台仍继续；
    // 笔记落库后 revision 变化，这里自动刷新并进入笔记详情。
    LaunchedEffect(bvid, partLabel, revision) {
        val saved = withContext(Dispatchers.IO) { LearnStore.load(context, bvid) }
        note = saved
        loaded = true
    }

    val runningJob = jobs.firstOrNull { it.bvid == bvid && it.running }
    val failedJob = if (note == null) jobs.firstOrNull { it.bvid == bvid && it.status == "failed" } else null
    // 失败任务 4 秒后会从全局列表清理；这里保留错误文案，用户能看清原因并重试
    LaunchedEffect(failedJob?.id) {
        if (failedJob != null) error = failedJob.error.ifBlank { "请重试" }
    }

    fun startGenerate(background: Boolean) {
        if (transcript.isBlank()) {
            error = "本视频没有可用字幕，无法生成学习笔记"
            return
        }
        if (runningJob != null) return
        error = ""
        val started = LearnJobManager.start(
            context, bvid, cid, title, subject, transcript
        )
        if (!started) {
            error = "该视频正在生成中，请稍候"
            return
        }
        // 后台生成：收起全屏，回到视频；顶栏/通知会显示进度，完成后自动落库。
        if (background) onClose()
    }

    Box(Modifier.fillMaxSize().background(C.bg)) {
        when {
            !loaded -> {}
            note != null -> LearnNoteDetail(
                note = note!!, title = title, client = client,
                onSeek = onSeek, onClose = onClose,
                onUpdate = { updated ->
                    note = updated
                    scope.launch(Dispatchers.IO) { LearnStore.save(context, updated) }
                },
                busy = busy, busyText = busyText,
                onBusy = { flag, text -> busy = flag; busyText = text },
                transcript = transcript,
            )
            runningJob != null -> GenerationPanel(
                stage = runningJob.stage,
                progress = runningJob.progress,
                title = runningJob.title,
            )
            else -> SetupPanel(
                title = title, transcript = transcript,
                subject = subject, onSubject = { subject = it },
                error = if (error.isNotBlank()) "生成失败：$error" else "",
                onStart = { startGenerate(background = false) },
                onBackground = { startGenerate(background = true) },
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun GenerationPanel(stage: String, progress: Float, title: String) {
    Column(Modifier.fillMaxSize().teakEnter().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = C.brand, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(20.dp))
        Text(title, color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Text(stage.ifBlank { "正在整理课程…" }, color = C.t2, fontSize = 15.sp)
        Spacer(Modifier.height(14.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.width(220.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = C.brand,
            trackColor = C.line,
        )
        Spacer(Modifier.height(8.dp))
        Text("${(progress * 100).toInt()}% · 退出页面或切到后台也会继续生成", color = C.t3, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Text("分段整理 → 汇总章节 → 生成考点与脑图", color = C.t3, fontSize = 12.sp)
    }
}

@Composable
private fun SetupPanel(
    title: String, transcript: String,
    subject: String, onSubject: (String) -> Unit,
    error: String, onStart: () -> Unit, onBackground: () -> Unit, onClose: () -> Unit,
) {
    val hsOnly = LearnSubjects.highSchool.subjects.map { it.id } - setOf("english", "math")
    var stageIndex by remember(subject) {
        mutableIntStateOf(if (subject in hsOnly) 0 else 1)
    }
    val stage = LearnSubjects.stages[stageIndex]
    Column(
        Modifier.fillMaxSize().background(C.bg)
            .padding(horizontal = 20.dp).systemBarsPadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.ArrowBack, "返回", tint = C.t1) }
            Text("BiliLearn 学习笔记", color = C.t1, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(title, color = C.t1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text("字幕 ${transcript.count { it == '\n' } + 1} 行 · 全部生成后保存在本机",
                    color = C.t2, fontSize = 12.sp)
            }
            item {
                Text("选择学段与学科（决定笔记组织方式与自测题型）", color = C.t2, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LearnSubjects.stages.forEachIndexed { idx, st ->
                        val on = idx == stageIndex
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (on) C.brand.copy(alpha = 0.14f) else C.card,
                            border = androidx.compose.foundation.BorderStroke(
                                1.2.dp, if (on) C.brand.copy(alpha = 0.6f) else C.line),
                            modifier = Modifier.weight(1f).teakClickable { stageIndex = idx }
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
            }
            item {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    stage.subjects.forEach { opt ->
                        val selected = opt.id == subject
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) C.brand else C.card,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp, if (selected) C.brand else C.line),
                            modifier = Modifier.teakClickable { onSubject(opt.id) }
                        ) {
                            Text(
                                opt.label,
                                color = if (selected) C.onBrand else C.t1,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
            if (error.isNotEmpty()) item {
                Surface(shape = RoundedCornerShape(12.dp), color = Color(0x1AF04438)) {
                    Text(error, color = Color(0xFFF04438), fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp))
                }
            }
            item { LearnModelPickerRow() }
            item {
                Button(
                    onClick = onStart,
                    colors = ButtonDefaults.buttonColors(containerColor = C.brand, contentColor = C.onBrand),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("生成学习笔记（教材精编）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onBackground, modifier = Modifier.fillMaxWidth().height(42.dp)) {
                    Icon(Icons.Filled.Description, contentDescription = null, tint = C.brand,
                        modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("后台生成（不挡视频，完成直接看笔记）", color = C.brand, fontSize = 13.sp)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 生成模型选择
/**
 * v3.6.3: BiliLearn 笔记生成的模型选择。
 *
 * 选中的模型按场景 "learn" 存在本地（ModelChoice），AiClient 发请求时带上 modelId；
 * 不选就是「跟随后端默认」。只在走内置服务且已授权时显示——自定义 API 用的是用户
 * 自己在 AI 设置里填的模型名，这里选了也不生效，所以直接隐藏。
 */
@Composable
private fun LearnModelPickerRow() {
    val ctx = LocalContext.current.applicationContext
    val store = remember(ctx) { com.bililite.ainotes.AiNotesStore(ctx) }
    var config by remember { mutableStateOf<com.bililite.core.ModelChoice.Config?>(null) }
    var builtIn by remember { mutableStateOf(false) }
    var authed by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }

    LaunchedEffect(revision) {
        builtIn = withContext(Dispatchers.IO) {
            runCatching { store.settings().builtIn }.getOrDefault(false)
        }
        authed = com.bililite.core.BackendApi.isAuthed(ctx)
        if (builtIn && authed) {
            val cfg = runCatching { com.bililite.core.ModelChoice.load(ctx) }.getOrNull()
            config = cfg
            if (cfg != null && cfg.models.length() > 0) {
                com.bililite.core.ModelChoice.reconcile(ctx, "learn", cfg)
            }
        }
    }
    if (!builtIn || !authed) return

    val selected = com.bililite.core.ModelChoice.selected(ctx, "learn")
    val selName = selected?.let { id ->
        (0 until (config?.models?.length() ?: 0)).firstNotNullOfOrNull { i ->
            config?.models?.optJSONObject(i)?.takeIf { it.optString("id") == id }?.optString("name")
        } ?: id
    } ?: "默认模型（跟随后端）"

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = C.card,
        border = androidx.compose.foundation.BorderStroke(1.dp, C.line),
        modifier = Modifier.fillMaxWidth().teakClickable { showPicker = true }
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("生成模型", color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(selName, color = C.t2, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Text("更换", color = C.brand, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }

    if (showPicker) {
        com.bililite.ainotes.ModelPickerDialog(
            models = config?.models,
            currentId = selected,
            onPick = { id ->
                com.bililite.core.ModelChoice.save(ctx, "learn", id)
                revision++
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

// ---------------------------------------------------------------- 笔记详情（六大分区）
@Composable
private fun LearnNoteDetail(
    note: LearnNote,
    title: String,
    client: com.bililite.ainotes.AiClient,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    onUpdate: (LearnNote) -> Unit,
    busy: Boolean, busyText: String,
    onBusy: (Boolean, String) -> Unit,
    transcript: String = "",
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    var tab by remember { mutableStateOf(LearnTab.NOTE) }
    var wrongBook by remember { mutableStateOf<List<LearnWrongRecord>>(emptyList()) }
    LaunchedEffect(Unit) {
        wrongBook = withContext(Dispatchers.IO) { LearnStore.wrongAll(context) }
    }

    fun refreshWrong() {
        scope.launch { wrongBook = withContext(Dispatchers.IO) { LearnStore.wrongAll(context) } }
    }

    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding()) {
        // 顶栏（bdFun/Teak 风格：标题 + 学科徽标）
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.ArrowBack, "返回", tint = C.t1) }
            Column(Modifier.weight(1f)) {
                Text(note.title, color = C.t1, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${LearnSubjects.label(note.subject)} · BiliLearn 教材精编",
                    color = C.t2, fontSize = 11.sp)
            }
            // v3.5.3: 学习状态（未学 / 学习中 / 已学完），点一下切换
            val statusLabel = when (note.status) {
                "done" -> "已学完"; "learning" -> "学习中"; else -> "未学"
            }
            val nextStatus = when (note.status) {
                "unread" -> "learning"; "learning" -> "done"; else -> "unread"
            }
            TextButton(
                onClick = { onUpdate(note.copy(status = nextStatus, updatedAtMs = System.currentTimeMillis())) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) { Text(statusLabel, color = C.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            // v3.3.0: 是否把这份笔记存成 LaTeX，由用户点这一下决定
            TextButton(
                onClick = { LearnExport.shareLatex(context, note) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Filled.Description, contentDescription = null, tint = C.brand,
                    modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("LaTeX", color = C.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        // 分区导航
        TabBar(current = tab, onTab = { tab = it }, note = note)
        HorizontalDivider(color = C.line, thickness = 1.dp)

        when (tab) {
            LearnTab.NOTE -> NoteTab(note, onSeek, client, onBusy)
            LearnTab.QUIZ -> QuizTab(note, title, client, onSeek, onUpdate, onBusy, busy, busyText, ::refreshWrong)
            LearnTab.MINDMAP -> MindmapTab(note, onSeek)
            LearnTab.REVIEW -> ReviewTab(note, wrongBook, onSeek, client, title, onUpdate, onBusy, busy, busyText)
            LearnTab.CHAT -> ChatTab(note, client, onSeek)
            LearnTab.ENGLISH -> EnglishTab(note, onSeek, transcript, client, onUpdate, onBusy, busy, busyText)
        }
    }
}

internal enum class LearnTab(val label: String) {
    NOTE("笔记"), QUIZ("自测"), MINDMAP("脑图"), REVIEW("复盘"), CHAT("答疑"), ENGLISH("英语专项")
}

@Composable
internal fun TabBar(current: LearnTab, onTab: (LearnTab) -> Unit, note: LearnNote) {
    val tabs = if (note.subject == "english") LearnTab.entries.toList()
               else LearnTab.entries.filter { it != LearnTab.ENGLISH }
    LazyRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(tabs) { t ->
            val selected = t == current
            Surface(
                shape = CircleShape,
                color = if (selected) C.brand else C.soft,
                modifier = Modifier.teakClickable { onTab(t) }
            ) {
                Text(t.label, color = if (selected) C.onBrand else C.t2, fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- 笔记 Tab
@Composable
internal fun NoteTab(note: LearnNote, onSeek: (Long) -> Unit,
                    client: com.bililite.ainotes.AiClient,
                    onBusy: (Boolean, String) -> Unit) {
    val scope = rememberCoroutineScope()
    // 记录每个小节「换种讲法」的输出
    var explainFor by remember { mutableStateOf<String?>(null) }
    var explainText by remember { mutableStateOf("") }
    var expandedChapter by remember { mutableStateOf<Int?>(0) }

    fun mdForChapter(ch: LearnChapter): String = buildString {
        if (ch.intro.isNotBlank()) append("> ").append(ch.intro).append("\n\n")
        ch.sections.forEach { append(sectionToMarkdown(it)).append('\n') }
        if (ch.summary.isNotBlank()) append("\n**本章小结**：").append(ch.summary).append('\n')
        if (ch.keyPoints.isNotEmpty()) {
            append("\n**必须掌握**\n")
            ch.keyPoints.forEach { append("- ").append(it).append('\n') }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState()) {
        item { Spacer(Modifier.height(8.dp)) }
        // 概述 + 考点
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = C.card,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("内容概述", color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(note.summary.ifBlank { "（无概述）" }, color = C.t1, fontSize = 14.sp, lineHeight = 22.sp)
                    if (note.examPoints.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("高频考点", color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        note.examPoints.forEach { p ->
                            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                                Text("•", color = C.brand, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
                                Text(p, color = C.t1, fontSize = 13.sp, lineHeight = 19.sp)
                            }
                        }
                    }
                }
            }
        }
        // 章节时间轴（时间戳可点击 → 跳转视频）
        itemsIndexed(note.chapters) { index, ch ->
            Surface(shape = RoundedCornerShape(16.dp), color = C.card,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().teakClickable {
                            expandedChapter = if (expandedChapter == index) null else index
                        }.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(ch.title, color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (ch.intro.isNotBlank()) {
                                Text(ch.intro, color = C.t2, fontSize = 12.sp, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (ch.timeStamp.isNotBlank()) {
                            Surface(shape = CircleShape, color = C.brand.copy(alpha = 0.14f),
                                modifier = Modifier.teakClickable { if (ch.timeSec > 0) onSeek(ch.timeSec) }) {
                                Text(ch.timeStamp, color = C.brand, fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(visible = expandedChapter == index) {
                        Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 12.dp)) {
                            LearnMarkdownView(
                                markdown = mdForChapter(ch), onSeek = onSeek,
                                modifier = Modifier.fillMaxWidth())
                            ch.sections.forEach { sec ->
                                if (sec.important || sec.type == "derivation" || sec.type == "example") {
                                    Row(verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(vertical = 4.dp)) {
                                        Text("没看懂？", color = C.t2, fontSize = 12.sp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("换一种讲法（${sec.heading.take(14)}）",
                                            color = C.brand, fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.teakClickable {
                                                val key = "${ch.title}::${sec.heading}"
                                                explainFor = key
                                                onBusy(true, "换一种讲法生成中…")
                                                scope.launch {
                                                    try {
                                                        explainText = LearnGenerator.reExplain(
                                                            client, note,
                                                            "${sec.heading}\n" + blocksToMarkdown(sec.blocks))
                                                    } catch (e: Exception) {
                                                        explainText = "生成失败：${e.message}"
                                                    } finally { onBusy(false, "") }
                                                }
                                            })
                                    }
                                    if (explainFor == "${ch.title}::${sec.heading}" && explainText.isNotBlank()) {
                                        Surface(shape = RoundedCornerShape(12.dp), color = C.soft,
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                            LearnMarkdownView(explainText,
                                                modifier = Modifier.fillMaxWidth().padding(10.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ---------------------------------------------------------------- 自测 Tab（QuizCard 移植）
@Composable
internal fun QuizTab(
    note: LearnNote, videoTitle: String,
    client: com.bililite.ainotes.AiClient,
    onSeek: (Long) -> Unit,
    onUpdate: (LearnNote) -> Unit,
    onBusy: (Boolean, String) -> Unit,
    busy: Boolean, busyText: String,
    refreshWrong: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    var answers by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var feedbackFor by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var variantFor by remember { mutableStateOf<Map<Int, LearnQuiz>>(emptyMap()) }

    fun submit(quiz: LearnQuiz, index: Int, userAnswer: String) {
        val cleaned = userAnswer.trim()
        answers = answers + (index to cleaned)
        // 本地先判：判断题/单选/计算直接比对；填空按空位逐个比对（“ / ”多等价、“ | ”分空）
        val localOk: Boolean? = when (quiz.type) {
            "judge", "single", "calc" -> cleaned.equals(quiz.answer.trim(), true)
            "fill" -> {
                val std = cleaned.replace('，', ',').replace('；', ';')
                val expect = quiz.answer.split("|").map { it.trim() }
                val got = std.split("|").map { it.trim() }
                if (got.size != expect.size) null else
                    expect.indices.all { i ->
                        expect[i].split("/").map { it.trim().lowercase() }.contains(got[i].lowercase())
                    }
            }
            else -> null
        }
        if (localOk == true || localOk == false) {
            onUpdate(note.copy(updatedAtMs = System.currentTimeMillis()).let { n ->
                val qs = n.quiz.toMutableList(); qs[index] = quiz.copy(userAnswer = cleaned, correct = localOk)
                n.copy(quiz = qs)
            })
            recordResult(context, note, quiz.copy(userAnswer = cleaned, correct = localOk), videoTitle)
            feedbackFor = feedbackFor + (index to (if (localOk) "✓ 回答正确" else "✗ 回答错误\n参考答案：${quiz.answer}\n${quiz.explanation}"))
            refreshWrong()
        } else {
            // 填空等模糊答案 → AI 批改
            onBusy(true, "AI 批改中…")
            scope.launch {
                try {
                    val (ok, feedback) = LearnGenerator.judge(client, note, quiz, cleaned)
                    onUpdate(note.let { n ->
                        val qs = n.quiz.toMutableList(); qs[index] = quiz.copy(userAnswer = cleaned, correct = ok)
                        n.copy(quiz = qs)
                    })
                    recordResult(context, note, quiz.copy(userAnswer = cleaned, correct = ok), videoTitle)
                    feedbackFor = feedbackFor + (index to feedback)
                    refreshWrong()
                } catch (e: Exception) {
                    feedbackFor = feedbackFor + (index to "批改失败：${e.message}")
                } finally { onBusy(false, "") }
            }
        }
    }

    fun makeVariant(quiz: LearnQuiz, index: Int) {
        onBusy(true, "生成变式题…")
        scope.launch {
            try {
                LearnGenerator.variant(client, note, quiz)?.let { v ->
                    variantFor = variantFor + (index to v)
                }
            } catch (_: Exception) { } finally { onBusy(false, "") }
        }
    }

    if (note.quiz.isEmpty()) {
        Column(Modifier.fillMaxSize().teakEnter().padding(24.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("还没有自测题", color = C.t1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("基于笔记生成阶梯式自测：基础 / 中档 / 拔高三档，\n涵盖单选、判断、填空与计算题",
                color = C.t2, fontSize = 13.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                onBusy(true, "生成自测题…")
                scope.launch {
                    try {
                        val quiz = LearnGenerator.generateQuiz(client, note) { onBusy(true, it) }
                        onUpdate(note.copy(quiz = quiz, updatedAtMs = System.currentTimeMillis()))
                    } catch (_: Exception) { } finally { onBusy(false, "") }
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = C.brand, contentColor = C.onBrand),
                shape = RoundedCornerShape(12.dp)) {
                Text("生成自测题", fontWeight = FontWeight.SemiBold)
            }
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item { Spacer(Modifier.height(8.dp)) }
        val grouped = note.quiz.groupBy { it.difficulty }
        listOf("basic", "medium", "advanced").forEach { tier ->
            val qs = grouped[tier] ?: return@forEach
            item {
                Text(
                    when (tier) { "basic" -> "基础档"; "medium" -> "中档"; else -> "拔高档" } + " · ${qs.size} 题",
                    color = C.t2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            items(qs.size, key = { "q:${tier}:${it}" }) { i ->
                val quiz = qs[i]
                val index = note.quiz.indexOf(quiz)
                QuizCard(quiz = quiz,
                    userAnswer = answers[index] ?: quiz.userAnswer,
                    feedback = feedbackFor[index] ?: quiz.feedback,
                    variant = variantFor[index],
                    enabled = !busy && quiz.correct == null,
                    onSeek = onSeek,
                    onSubmit = { ua -> submit(quiz, index, ua) },
                    onVariant = { makeVariant(quiz, index) })
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (busy && busyText.isNotBlank()) BusyOverlay(busyText)
}

/** 答错入错题本；答对且之前错过 → 移出错题本。 */
private fun recordResult(context: android.content.Context, note: LearnNote, quiz: LearnQuiz, videoTitle: String) {
    kotlinx.coroutines.MainScope().launch(Dispatchers.IO) {
        if (quiz.correct == false) LearnStore.addWrong(context, note.bvid, videoTitle, quiz)
        else if (quiz.correct == true) LearnStore.removeWrong(context, note.bvid, quiz.stem)
    }
}

@Composable
private fun QuizCard(
    quiz: LearnQuiz, userAnswer: String, feedback: String, variant: LearnQuiz?,
    enabled: Boolean, onSeek: (Long) -> Unit,
    onSubmit: (String) -> Unit, onVariant: () -> Unit,
) {
    var draft by remember(quiz.no, quiz.stem) { mutableStateOf(userAnswer) }
    Surface(shape = RoundedCornerShape(16.dp), color = C.card,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = C.brand.copy(alpha = 0.14f)) {
                    Text(quiz.tierLabel, color = C.brand, fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
                Spacer(Modifier.width(6.dp))
                Surface(shape = CircleShape, color = C.soft) {
                    Text(quiz.typeLabel, color = C.t2, fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
                if (quiz.timeStamp.isNotBlank()) {
                    Spacer(Modifier.weight(1f))
                    Text(quiz.timeStamp, color = C.brand, fontSize = 11.sp,
                        modifier = Modifier.teakClickable { if (quiz.timeSec > 0) onSeek(quiz.timeSec) })
                }
            }
            Spacer(Modifier.height(10.dp))
            // 题干走 KaTeX 渲染（公式/表格/代码都吃）
            LearnMarkdownView(quiz.stem, modifier = Modifier.fillMaxWidth(), autoHeight = true,
                onSeek = onSeek)
            Spacer(Modifier.height(10.dp))
            when (quiz.type) {
                "single" -> quiz.options.forEachIndexed { i, opt ->
                    val label = ('A' + i)
                    val chosen = draft.equals(label.toString(), true)
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().teakClickable(enabled = enabled) { draft = label.toString() }
                            .padding(vertical = 5.dp)) {
                        RadioButton(selected = chosen, onClick = { if (enabled) draft = label.toString() },
                            colors = RadioButtonDefaults.colors(selectedColor = C.brand))
                        Text("${label}. ", color = C.t2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        LearnMarkdownView(opt, modifier = Modifier.weight(1f))
                    }
                }
                else -> TeakTextField(
                    value = draft, onValueChange = { draft = it },
                    enabled = enabled,
                    placeholder = { Text(if (quiz.type == "fill") "填空（多空用 | 分隔）" else "输入你的答案") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = C.brand, unfocusedBorderColor = C.line))
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (enabled) {
                    Button(onClick = { onSubmit(draft) },
                        colors = ButtonDefaults.buttonColors(containerColor = C.brand, contentColor = C.onBrand),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                        Text("提交", fontSize = 13.sp)
                    }
                }
                TextButton(onClick = onVariant) {
                    Text("同类变式题", fontSize = 12.sp, color = C.brand)
                }
            }
            if (feedback.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(12.dp), color = C.soft) {
                    LearnMarkdownView(feedback, modifier = Modifier.fillMaxWidth().padding(10.dp))
                }
            }
            variant?.let { v ->
                Spacer(Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(12.dp), color = C.brand.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, C.brand.copy(alpha = 0.3f))) {
                    Column(Modifier.padding(10.dp)) {
                        Text("变式题", color = C.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        LearnMarkdownView(v.stem, modifier = Modifier.fillMaxWidth())
                        Text(v.answer, color = C.t2, fontSize = 12.sp)
                        if (v.explanation.isNotBlank()) Text(v.explanation, color = C.t2, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun BusyOverlay(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(16.dp), color = Color(0xE6222226)) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(text, color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- 脑图 Tab
@Composable
internal fun MindmapTab(note: LearnNote, onSeek: (Long) -> Unit) {
    if (note.mindmap.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("笔记生成时未产出脑图", color = C.t2, fontSize = 14.sp)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Text("点击知识点节点 → 跳转视频对应进度", color = C.t2, fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        LearnMindMapView(note.mindmap, Modifier.fillMaxSize().padding(horizontal = 8.dp), onSeek)
    }
}

// ---------------------------------------------------------------- 复盘 Tab
@Composable
internal fun ReviewTab(
    note: LearnNote, wrongBook: List<LearnWrongRecord>,
    onSeek: (Long) -> Unit,
    client: com.bililite.ainotes.AiClient,
    videoTitle: String,
    onUpdate: (LearnNote) -> Unit,
    onBusy: (Boolean, String) -> Unit,
    busy: Boolean, busyText: String,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val wrong = wrongBook.filter { it.bvid == note.bvid }
    val correct = note.quiz.count { it.correct == true }
    val answered = note.quiz.count { it.correct != null }

    LazyColumn(Modifier.fillMaxSize()) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = C.card,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("掌握情况", color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(LearnGenerator.tierNote(answered, correct), color = C.t1, fontSize = 14.sp)
                }
            }
        }
        // 错题本
        if (wrong.isNotEmpty()) {
            item {
                Text("错题本 · ${wrong.size} 题", color = C.t2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            items(wrong.size, key = { "w:$it" }) { i ->
                val rec = wrong[i]
                Surface(shape = RoundedCornerShape(14.dp), color = C.card,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        LearnMarkdownView(rec.quiz.stem, Modifier.fillMaxWidth(), onSeek = onSeek)
                        Spacer(Modifier.height(6.dp))
                        Text("我的答案：${rec.quiz.userAnswer.ifBlank { "—" }} · 正确：${rec.quiz.answer}",
                            color = C.t2, fontSize = 12.sp)
                        if (rec.quiz.timeStamp.isNotBlank()) {
                            Text("回看 ${rec.quiz.timeStamp}", color = C.brand, fontSize = 12.sp,
                                modifier = Modifier.teakClickable { if (rec.quiz.timeSec > 0) onSeek(rec.quiz.timeSec) })
                        }
                    }
                }
            }
        }
        // 复盘结果（薄弱点 + 复习时间点）
        note.review?.let { review ->
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = C.card,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("学习复盘", color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(review.summary, color = C.t1, fontSize = 13.sp, lineHeight = 20.sp)
                        review.weakPoints.forEach { wp ->
                            Spacer(Modifier.height(10.dp))
                            val prColor = when (wp.priority) {
                                "high" -> Color(0xFFE5484D); "medium" -> Color(0xFFF5A524); else -> C.t2
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = CircleShape, color = prColor.copy(alpha = 0.15f)) {
                                    Text(wp.priority, color = prColor, fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(wp.point, color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(wp.reason, color = C.t2, fontSize = 12.sp, lineHeight = 18.sp,
                                modifier = Modifier.padding(top = 4.dp))
                            Text(wp.suggestion, color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 6.dp)) {
                                wp.replayTimestamps.forEach { ts ->
                                    Surface(shape = CircleShape, color = C.brand.copy(alpha = 0.14f),
                                        modifier = Modifier.teakClickable { val s = parseHms(ts); if (s > 0) onSeek(s) }) {
                                        Text("回看 $ts", color = C.brand, fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // 艾宾浩斯计划
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = C.card,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("艾宾浩斯复习计划", color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(LearnPrompts.ebbinghausPlan(wrongBook), color = C.t1, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
        item {
            Button(
                onClick = {
                    onBusy(true, "复盘分析中…")
                    scope.launch {
                        try {
                            val all = LearnStore.wrongAll(context)
                            val r = LearnGenerator.review(client, note, all.filter { it.bvid == note.bvid })
                            onUpdate(note.copy(review = r, updatedAtMs = System.currentTimeMillis()))
                        } catch (_: Exception) { } finally { onBusy(false, "") }
                    }
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = C.brand, contentColor = C.onBrand),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            ) { Text(if (note.review == null) "生成复盘（基于错题）" else "重新复盘", fontSize = 14.sp) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (busy && busyText.isNotBlank() && busyText.contains("复盘")) BusyOverlay(busyText)
}

// ---------------------------------------------------------------- 答疑 Tab
@Composable
internal fun ChatTab(note: LearnNote, client: com.bililite.ainotes.AiClient, onSeek: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    data class Msg(val role: String, val text: String)
    var messages by remember { mutableStateOf(listOf<Msg>()) }
    var draft by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), state = listState,
            contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (messages.isEmpty()) item {
                Text("基于整份笔记答疑。可直接问「这一章的推导没看懂」「考点 xx 怎么理解」。",
                    color = C.t2, fontSize = 13.sp)
            }
            items(messages.size, key = { it }) { i ->
                val m = messages[i]
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (m.role == "user") Spacer(Modifier.weight(0.15f))
                    Column(Modifier.weight(0.85f)) {
                        Surface(shape = RoundedCornerShape(14.dp),
                            color = if (m.role == "user") C.brand.copy(alpha = 0.16f) else C.card) {
                            LearnMarkdownView(m.text, Modifier.fillMaxWidth().padding(10.dp), onSeek = onSeek)
                        }
                        // v3.3.0：问答本身不自动入档，问完由用户决定存不存进 LaTeX
                        if (m.role != "user" && m.text.isNotBlank() && i == messages.lastIndex && !thinking) {
                            val ctx = LocalContext.current
                            Row(
                                Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50))
                                    .teakClickable {
                                        val q = messages.getOrNull(i - 1)?.takeIf { it.role == "user" }?.text.orEmpty()
                                        LearnExport.shareQa(ctx, note.title, listOf(q to m.text))
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Description, contentDescription = null,
                                    tint = C.brand, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("存入 LaTeX 笔记", color = C.brand, fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    if (m.role != "user") Spacer(Modifier.weight(0.15f))
                }
            }
            if (thinking) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = C.brand, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("助教思考中…", color = C.t2, fontSize = 12.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.Bottom) {
            TeakTextField(
                value = draft, onValueChange = { draft = it },
                placeholder = { Text("问点什么…", fontSize = 13.sp) },
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = C.brand, unfocusedBorderColor = C.line))
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = {
                    val q = draft.trim()
                    if (q.isEmpty() || thinking) return@FilledIconButton
                    draft = ""
                    val history = messages.takeLast(4).joinToString("\n") { "${it.role}: ${it.text.take(400)}" }
                    messages = messages + Msg("user", q) + Msg("assistant", "")
                    thinking = true
                    scope.launch {
                        try {
                            val reply = LearnGenerator.chat(client, note, q, history) { delta ->
                                val cur = messages.toMutableList()
                                cur[cur.size - 1] = Msg("assistant", cur.last().text + delta)
                                messages = cur
                            }
                            val cur = messages.toMutableList()
                            cur[cur.size - 1] = Msg("assistant", reply.ifBlank { cur.last().text })
                            messages = cur
                        } catch (e: Exception) {
                            val cur = messages.toMutableList()
                            cur[cur.size - 1] = Msg("assistant", "出错了：${e.message}")
                            messages = cur
                        } finally { thinking = false }
                    }
                },
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = C.brand, contentColor = C.onBrand)
            ) { Icon(Icons.AutoMirrored.Filled.Send, "发送") }
        }
    }
    LaunchedEffect(messages.size, thinking) { runCatching { listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0)) } }
}

// ---------------------------------------------------------------- 英语专项 Tab
@Composable
internal fun EnglishTab(
    note: LearnNote,
    onSeek: (Long) -> Unit,
    transcript: String = "",
    client: com.bililite.ainotes.AiClient? = null,
    onUpdate: ((LearnNote) -> Unit)? = null,
    onBusy: (Boolean, String) -> Unit = { _, _ -> },
    busy: Boolean = false,
    busyText: String = "",
) {
    var dictationAnswers by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    val scope = rememberCoroutineScope()
    fun generateExtras() {
        val c = client ?: return
        if (transcript.isBlank()) return
        onBusy(true, "生成英语专项…")
        scope.launch {
            try {
                var enriched = LearnGenerator.englishExtras(c, note, transcript)
                val dict = LearnGenerator.dictation(c, enriched, transcript)
                if (dict.isNotEmpty()) enriched = enriched.copy(dictation = dict)
                onUpdate?.invoke(enriched.copy(updatedAtMs = System.currentTimeMillis()))
            } catch (_: Exception) {
            } finally {
                onBusy(false, "")
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { Spacer(Modifier.height(8.dp)) }
        if (note.words.isNotEmpty()) {
            item { Text("核心词汇 · ${note.words.size}", color = C.t2, fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            items(note.words.size, key = { "word:$it" }) { i ->
                val w = note.words[i]
                Surface(shape = RoundedCornerShape(12.dp), color = C.card,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(w.word, color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (w.phonetic.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                Text("/${w.phonetic}/", color = C.t2, fontSize = 12.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            if (w.timeStamp.isNotBlank()) Text(w.timeStamp, color = C.brand, fontSize = 11.sp,
                                modifier = Modifier.teakClickable { if (w.timeSec > 0) onSeek(w.timeSec) })
                        }
                        Text(w.meaning, color = C.t1, fontSize = 13.sp)
                        if (w.sentence.isNotBlank()) Text(w.sentence, color = C.t2, fontSize = 12.sp,
                            lineHeight = 17.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                    }
                }
            }
        }
        if (note.pronunciations.isNotEmpty()) {
            item { Text("语音现象", color = C.t2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            items(note.pronunciations.size, key = { "pron:$it" }) { i ->
                Text("· ${note.pronunciations[i]}", color = C.t1, fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            }
        }
        // 精听听写（cloze）
        if (note.dictation.isNotEmpty()) {
            item { Text("精听听写 · ${note.dictation.size} 句", color = C.t2, fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            items(note.dictation.size, key = { "dict:$it" }) { i ->
                val d = note.dictation[i]
                var answer = dictationAnswers[i] ?: ""
                Surface(shape = RoundedCornerShape(14.dp), color = C.card,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        // cloze：句子挖空显示
                        val clozeText = buildString {
                            var cursor = 0
                            d.blanks.forEachIndexed { bi, b ->
                                val pos = d.sentence.indexOf(b, cursor)
                                if (pos >= 0) {
                                    append(d.sentence.substring(cursor, pos)).append("____")
                                    cursor = pos + b.length
                                }
                            }
                            append(d.sentence.substring(cursor))
                        }
                        Text(clozeText, color = C.t1, fontSize = 14.sp, lineHeight = 21.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TeakTextField(
                                value = answer, onValueChange = {
                                    answer = it
                                    dictationAnswers = dictationAnswers + (i to it)
                                },
                                placeholder = { Text("按空顺序填，多空用 | 分隔", fontSize = 12.sp) },
                                enabled = answer != "@done@",
                                modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp),
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = C.t1),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = C.brand, unfocusedBorderColor = C.line))
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = {
                                val got = answer.split("|").map { it.trim().lowercase() }
                                val ok = d.answers.indices.all { ai ->
                                    d.answers[ai].split("/").map { it.trim().lowercase() }
                                        .any { got.getOrNull(ai) == it }
                                }
                                dictationAnswers = dictationAnswers + (i to if (ok) "@done@✓" else "@done@✗")
                            }, colors = ButtonDefaults.buttonColors(containerColor = C.brand, contentColor = C.onBrand),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                                Text("检查", fontSize = 12.sp)
                            }
                        }
                        if (answer.startsWith("@done@")) {
                            val ok = answer.contains("✓")
                            Text((if (ok) "✓ 正确 " else "✗ ") + "答案：${d.answers.joinToString(" | ")}",
                                color = if (ok) Color(0xFF17B26A) else Color(0xFFE5484D),
                                fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                            if (d.translation.isNotBlank()) Text("译：${d.translation}", color = C.t2, fontSize = 12.sp)
                            if (d.hint.isNotBlank()) Text("提示：${d.hint}", color = C.t2, fontSize = 12.sp)
                            if (d.timeStamp.isNotBlank()) Text("原句 ${d.timeStamp}", color = C.brand, fontSize = 11.sp,
                                modifier = Modifier.teakClickable { if (d.timeSec > 0) onSeek(d.timeSec) })
                        }
                    }
                }
            }
        }
        if (note.words.isEmpty() && note.dictation.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("英语专项还没有生成", color = C.t1, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("提取核心词汇、语音现象与精听听写（cloze）", color = C.t2, fontSize = 12.sp)
                    if (transcript.isNotBlank() && client != null && onUpdate != null) {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { generateExtras() },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = C.brand, contentColor = C.onBrand),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("生成英语专项", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (busy && busyText.isNotBlank()) BusyOverlay(busyText)
    }
}
