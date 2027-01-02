package com.bililite.study

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.bililite.core.C
import com.bililite.data.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// ============================================================================
// NeoBiliLite v3.7.3 — 原生 Compose「学习」工作台（替代 BiliLearn / 内嵌 CoursePilot）
// 与主 App 共用主题、账号、积分与 AI 后端，无第二套 UI、无 WebView 壳。
// ============================================================================

private sealed interface StudyDest {
    data object Home : StudyDest
    data class Course(val id: Long) : StudyDest
    data class Lecture(val id: Long, val courseId: Long) : StudyDest
    data object Review : StudyDest
    data object WrongBook : StudyDest
}

@Composable
fun StudyTabScreen(
    modifier: Modifier = Modifier,
    isTablet: Boolean = false,
    onPlayBili: (Video, Long, Long) -> Unit = { _, _, _ -> },
) {
    val ctx = LocalContext.current
    var dest by remember { mutableStateOf<StudyDest>(StudyDest.Home) }
    Box(modifier.fillMaxSize()) {
        when (val d = dest) {
            StudyDest.Home -> StudyHomeScreen(
                ctx = ctx, isTablet = isTablet,
                onOpenCourse = { dest = StudyDest.Course(it) },
                onOpenReview = { dest = StudyDest.Review },
                onOpenWrong = { dest = StudyDest.WrongBook },
            )
            is StudyDest.Course -> StudyCourseScreen(
                ctx = ctx, courseId = d.id,
                onBack = { dest = StudyDest.Home },
                onOpenLecture = { dest = StudyDest.Lecture(it, d.id) },
            )
            is StudyDest.Lecture -> StudyLectureScreen(
                ctx = ctx, lectureId = d.id,
                onBack = { dest = StudyDest.Course(d.courseId) },
                onPlayBili = onPlayBili,
            )
            StudyDest.Review -> StudyReviewScreen(
                ctx = ctx, onBack = { dest = StudyDest.Home },
            )
            StudyDest.WrongBook -> StudyWrongScreen(
                ctx = ctx, onBack = { dest = StudyDest.Home },
            )
        }
    }
}

// ----------------------------------------------------------------------------
// 首页
// ----------------------------------------------------------------------------
@Composable
private fun StudyHomeScreen(
    ctx: Context, isTablet: Boolean,
    onOpenCourse: (Long) -> Unit,
    onOpenReview: () -> Unit,
    onOpenWrong: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var courses by remember { mutableStateOf<List<StudyCourse>>(emptyList()) }
    var due by remember { mutableIntStateOf(0) }
    var wrong by remember { mutableIntStateOf(0) }
    var cards by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    var showBili by remember { mutableStateOf(false) }
    var showText by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<StudyCourse?>(null) }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true; msg = ""
                try {
                    StudyRepo.importLocalVideo(ctx, uri)
                    refresh++
                } catch (e: Exception) { msg = e.message ?: "导入失败" }
                busy = false
            }
        }
    }

    LaunchedEffect(refresh) {
        withContext(Dispatchers.IO) {
            val dao = StudyRepo.dao(ctx)
            val now = System.currentTimeMillis()
            val c = dao.courses()
            val d = dao.countDue(now)
            val w = dao.countWrong()
            val cardCount = dao.countCards()
            withContext(Dispatchers.Main) {
                courses = c; due = d; wrong = w; cards = cardCount
            }
        }
    }

    val pad = if (isTablet) 28.dp else 16.dp
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = pad).padding(top = 48.dp, bottom = 120.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = C.brand2.copy(alpha = 0.16f), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.School, contentDescription = null, tint = C.brand2,
                    modifier = Modifier.padding(10.dp).size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("学习工作台", color = C.t1, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("课程导入 · 笔记脑图 · 自测错题 · FSRS-6 复习", color = C.t2, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(16.dp))

        // 统计 + 复习入口
        Surface(color = C.card, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatBlock("待复习", "$due", Modifier.weight(1f))
                    StatBlock("记忆卡", "$cards", Modifier.weight(1f))
                    StatBlock("待清错题", "$wrong", Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onOpenReview, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = C.brand2, contentColor = Color.White)) {
                        Text(if (due > 0) "开始复习 $due 张" else "去复习")
                    }
                    OutlinedButton(onClick = onOpenWrong, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                        Text("错题本" + if (wrong > 0) " $wrong" else "", color = C.t1)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        // 导入按钮
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionBtn("B 站课程", Icons.Filled.VideoFile, Modifier.weight(1f)) { showBili = true }
            ActionBtn("本地视频", Icons.Filled.PlayCircle, Modifier.weight(1f)) {
                pickVideo.launch(arrayOf("video/*"))
            }
            ActionBtn("粘贴讲稿", Icons.Filled.Description, Modifier.weight(1f)) { showText = true }
        }
        if (busy) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.brand2)
        }
        if (msg.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(msg, color = Color(0xFFD93025), fontSize = 12.sp)
        }
        Spacer(Modifier.height(18.dp))

        Text("我的课程（${courses.size}）", color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        if (courses.isEmpty()) {
            Surface(color = C.card, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text("还没有课程", color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("从上方导入 B 站视频、本地视频，或直接粘贴一份讲稿开始。\n导入后可一键生成章节、摘要、笔记、脑图、自测题与记忆卡，并按 FSRS-6 排期复习。",
                        color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        } else {
            courses.forEach { c ->
                Surface(
                    color = C.card, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenCourse(c.id) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(color = C.brand2.copy(alpha = 0.14f), shape = RoundedCornerShape(12.dp)) {
                            Icon(
                                when (c.source) { "bilibili" -> Icons.Filled.PlayCircle; "local" -> Icons.Filled.VideoFile; else -> Icons.Filled.Description },
                                contentDescription = null, tint = C.brand2, modifier = Modifier.padding(8.dp).size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                buildString {
                                    append(when (c.source) { "bilibili" -> "B 站"; "local" -> "本地"; else -> "讲稿" })
                                    if (c.author.isNotBlank()) append(" · ").append(c.author)
                                    if (c.bvid.isNotBlank()) append(" · ").append(c.bvid)
                                },
                                color = C.t2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { deleteTarget = c }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除课程", tint = C.t3, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    if (showBili) {
        InputDialog(
            title = "导入 B 站课程",
            hint = "粘贴 BV 号、视频链接或分享文案，自动拆多 P 建课",
            onDismiss = { showBili = false },
            onConfirm = { input ->
                showBili = false
                scope.launch {
                    busy = true; msg = ""
                    try {
                        val id = StudyRepo.importBilibili(ctx, input)
                        refresh++; onOpenCourse(id)
                    } catch (e: Exception) { msg = e.message ?: "导入失败" }
                    busy = false
                }
            },
        )
    }
    if (showText) {
        var title by remember { mutableStateOf("") }
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showText = false },
            title = { Text("粘贴讲稿 / 字幕") },
            text = {
                Column {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("课程标题") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = text, onValueChange = { text = it },
                        label = { Text("讲稿正文（每行一句，可带 [mm:ss] 时间戳）") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 260.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showText = false
                    scope.launch {
                        busy = true; msg = ""
                        try {
                            val id = StudyRepo.createTextCourse(ctx, title, text)
                            refresh++; onOpenCourse(id)
                        } catch (e: Exception) { msg = e.message ?: "创建失败" }
                        busy = false
                    }
                }) { Text("创建课程") }
            },
            dismissButton = { TextButton(onClick = { showText = false }) { Text("取消") } },
        )
    }
    deleteTarget?.let { c ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除课程？") },
            text = { Text("将删除《${c.title}》的讲义、笔记、题目、记忆卡与错题记录，本地视频文件一并删除，不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        StudyRepo.deleteCourse(ctx, c.id)
                        refresh++
                    }
                }) { Text("删除", color = Color(0xFFD93025)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun StatBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = C.t1, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(label, color = C.t2, fontSize = 11.sp)
    }
}

@Composable
private fun ActionBtn(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(color = C.card, shape = RoundedCornerShape(14.dp), modifier = modifier.clickable(onClick = onClick)) {
        Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = C.brand2, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, color = C.t1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun InputDialog(title: String, hint: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text(hint) },
                modifier = Modifier.fillMaxWidth())
        },
        confirmButton = {
            TextButton(onClick = { if (value.isNotBlank()) onConfirm(value.trim()) }, enabled = value.isNotBlank()) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ----------------------------------------------------------------------------
// 课程详情：讲义列表
// ----------------------------------------------------------------------------
@Composable
private fun StudyCourseScreen(ctx: Context, courseId: Long, onBack: () -> Unit, onOpenLecture: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    var course by remember { mutableStateOf<StudyCourse?>(null) }
    var lectures by remember { mutableStateOf<List<StudyLecture>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(courseId, refresh) {
        withContext(Dispatchers.IO) {
            val dao = StudyRepo.dao(ctx)
            val c = dao.course(courseId)
            val l = dao.lectures(courseId)
            withContext(Dispatchers.Main) { course = c; lectures = l }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 44.dp, bottom = 110.dp)) {
        StudyTopBar(title = course?.title ?: "课程", onBack = onBack)
        Spacer(Modifier.height(10.dp))
        if (course != null) {
            Text(buildString {
                append(when (course!!.source) { "bilibili" -> "B 站课程"; "local" -> "本地视频"; else -> "文字讲稿" })
                if (course!!.author.isNotBlank()) append(" · ").append(course!!.author)
                append(" · ${lectures.size} 讲")
            }, color = C.t2, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(lectures, key = { it.id }) { l ->
                Surface(color = C.card, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().clickable {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            StudyRepo.dao(ctx).lecture(l.id)?.let { StudyRepo.dao(ctx).updateLecture(it.copy(courseId = l.courseId)) }
                        }
                        onOpenLecture(l.id)
                    }
                }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.title, color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                buildString {
                                    if (l.durationSec > 0) append(StudyPrompts.fmtTime(l.durationSec.toLong())).append(" · ")
                                    append(
                                        when {
                                            l.notesMd.isNotBlank() -> "已生成笔记"
                                            l.transcript.isNotBlank() -> "已有讲稿 · 待生成"
                                            else -> "待获取讲稿"
                                        }
                                    )
                                },
                                color = C.t2, fontSize = 12.sp,
                            )
                        }
                        Icon(Icons.Filled.MenuBook, contentDescription = null, tint = C.t3, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = C.t1)
        }
        Text(title, color = C.t1, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

// ----------------------------------------------------------------------------
// 讲义页：讲稿 / AI 生成 / 笔记 / 脑图 / 自测 / 记忆卡
// ----------------------------------------------------------------------------
@Composable
private fun StudyLectureScreen(
    ctx: Context, lectureId: Long, onBack: () -> Unit,
    onPlayBili: (Video, Long, Long) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var lec by remember { mutableStateOf<StudyLecture?>(null) }
    var course by remember { mutableStateOf<StudyCourse?>(null) }
    var questions by remember { mutableStateOf<List<StudyQuestion>>(emptyList()) }
    var cards by remember { mutableStateOf<List<StudyCard>>(emptyList()) }
    var tab by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var showPaste by remember { mutableStateOf(false) }
    var showQuizStyle by remember { mutableStateOf(false) }
    var confirmRegen by remember { mutableStateOf(false) }

    LaunchedEffect(lectureId, refresh) {
        withContext(Dispatchers.IO) {
            val dao = StudyRepo.dao(ctx)
            val l = dao.lecture(lectureId)
            val c = l?.let { dao.course(it.courseId) }
            val q = dao.questions(lectureId)
            val ca = dao.cardsOfLecture(lectureId)
            withContext(Dispatchers.Main) { lec = l; course = c; questions = q; cards = ca }
        }
    }

    fun runAi(refreshAll: Boolean) {
        scope.launch {
            busy = true; msg = ""; stage = "准备中…"
            try {
                StudyRepo.generateAll(ctx, lectureId, refresh = refreshAll) { p ->
                    withContext(Dispatchers.Main) { stage = "${p.stage} (${p.done}/${p.total})" }
                }
                stage = "已完成"
            } catch (e: StudyRepo.PartialAiException) {
                msg = "部分步骤失败：${e.message}"
            } catch (e: Exception) {
                msg = e.message ?: "生成失败"
            }
            stage = ""
            busy = false
            refresh++
        }
    }

    val l = lec
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).padding(top = 44.dp, bottom = 100.dp)) {
        StudyTopBar(title = l?.title ?: "讲义", onBack = onBack, actions = {
            if (l != null && l.aiAt > 0) {
                IconButton(onClick = { confirmRegen = true }, enabled = !busy) {
                    Icon(Icons.Filled.Refresh, contentDescription = "重新生成", tint = C.t1)
                }
            }
        })
        if (l == null) {
            Text("加载中…", color = C.t2, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            return@Column
        }

        // 播放区 / 讲稿区
        if (l.localPath.isNotBlank() && tab == 0) {
            StudyLocalPlayer(l.localPath)
            Spacer(Modifier.height(8.dp))
        }
        if (l.bvid.isNotBlank() && onPlayBili != null) {
            OutlinedButton(onClick = {
                val v = Video(
                    id = (course?.bvid ?: l.bvid).hashCode().toLong().let { if (it < 0) -it else it } + 1,
                    bvid = l.bvid, cid = l.cid, upId = "",
                    title = course?.title ?: l.title, durationSec = l.durationSec,
                    pic = course?.cover ?: "",
                )
                onPlayBili(v, l.cid, l.progressMs / 1000L)
            }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Filled.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("在 NeoBiliLite 播放器中打开这一讲")
            }
            Spacer(Modifier.height(8.dp))
        }

        // AI 工具行
        Surface(color = C.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = C.brand2, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            l.notesMd.isBlank() -> "还没有学习笔记"
                            else -> "已生成笔记 · ${questions.size} 题 · ${cards.size} 张记忆卡"
                        },
                        color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.brand2)
                    if (stage.isNotBlank()) Text(stage, color = C.t2, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { runAi(false) }, shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = C.brand2, contentColor = Color.White),
                            modifier = Modifier.weight(1f)) {
                            Text(if (l.notesMd.isBlank()) "一键生成笔记/题/卡" else "继续生成补充资料", fontSize = 12.sp)
                        }
                        if (l.notesMd.isNotBlank()) {
                            OutlinedButton(onClick = { showQuizStyle = true }, shape = RoundedCornerShape(12.dp)) {
                                Text("再出题", fontSize = 12.sp, color = C.t1)
                            }
                        }
                    }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(msg, color = Color(0xFFD93025), fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        // 讲稿状态
        if (l.transcript.isBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        busy = true; msg = ""
                        try {
                            StudyRepo.ensureTranscript(ctx, lectureId); stage = ""
                        } catch (e: Exception) { msg = e.message ?: "获取字幕失败" }
                        busy = false; refresh++
                    }
                }, modifier = Modifier.weight(1f), enabled = !busy, shape = RoundedCornerShape(12.dp)) {
                    Text(if (l.bvid.isNotBlank()) "抓取 B 站字幕" else "填入讲稿", color = C.t1)
                }
                OutlinedButton(onClick = { showPaste = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Text("粘贴讲稿", color = C.t1)
                }
            }
            Spacer(Modifier.height(8.dp))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("讲稿 ${l.transcript.length} 字", color = C.t2, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { showPaste = true }) { Text("编辑讲稿", fontSize = 12.sp) }
            }
        }

        // 内部标签
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val tabs = listOf("笔记", "脑图", "自测", "记忆卡")
            tabs.forEachIndexed { i, name ->
                Surface(
                    color = if (tab == i) C.brand2 else C.card,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).clickable { tab = i },
                ) {
                    Text(name, color = if (tab == i) Color.White else C.t1, fontSize = 12.sp,
                        fontWeight = FontWeight.Medium, modifier = Modifier.padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> NotesTab(l)
                1 -> MindmapTab(l)
                2 -> QuizTab(ctx, l, questions, onChanged = { refresh++ })
                3 -> CardsTab(ctx, l, cards, onChanged = { refresh++ }, onBusy = { busy = it })
            }
        }
    }

    if (showPaste) {
        var text by remember { mutableStateOf(l?.transcript ?: "") }
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("讲稿 / 字幕") },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it },
                    label = { Text("每行一句，可带 [mm:ss] 时间戳；没有时间戳会自动估算") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 300.dp))
            },
            confirmButton = {
                TextButton(onClick = {
                    showPaste = false
                    scope.launch {
                        try {
                            StudyRepo.saveTranscript(ctx, lectureId, text); msg = ""
                        } catch (e: Exception) { msg = e.message ?: "保存失败" }
                        refresh++
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showPaste = false }) { Text("取消") } },
        )
    }
    if (showQuizStyle) {
        AlertDialog(
            onDismissRequest = { showQuizStyle = false },
            title = { Text("再出一套题") },
            text = {
                Column {
                    listOf(
                        "recall" to "记忆巩固（默认）",
                        "apply" to "理解应用（新情境）",
                        "contrast" to "易混辨析",
                        "correct" to "找错改错",
                        "reason" to "考理解（推理）",
                    ).forEach { (key, label) ->
                        Text(label, color = C.t1, fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth().clickable {
                                showQuizStyle = false
                                scope.launch {
                                    busy = true; msg = ""; stage = "出题中…"
                                    try {
                                        val n = StudyRepo.generateQuiz(ctx, lectureId, key)
                                        msg = ""
                                        stage = "新增 $n 道题"
                                    } catch (e: Exception) { msg = e.message ?: "出题失败" }
                                    busy = false; stage = ""; refresh++
                                }
                            }.padding(vertical = 10.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showQuizStyle = false }) { Text("关闭") } },
        )
    }
    if (confirmRegen) {
        AlertDialog(
            onDismissRequest = { confirmRegen = false },
            title = { Text("重新生成全部资料？") },
            text = { Text("会覆盖当前摘要、笔记、脑图、自测题（记忆卡保留并补充新题转的卡）。") },
            confirmButton = {
                TextButton(onClick = { confirmRegen = false; runAi(true) }) { Text("重新生成") }
            },
            dismissButton = { TextButton(onClick = { confirmRegen = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun StudyLocalPlayer(path: String) {
    val ctx = LocalContext.current
    val player = remember(path) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(java.io.File(path).toURI().toString()))
            prepare()
            playWhenReady = false
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    Surface(color = Color.Black, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        AndroidView(
            factory = { c -> PlayerView(c).apply { this.player = player; useController = true } },
            modifier = Modifier.fillMaxWidth().height(210.dp),
        )
    }
}

// ----------------------------------------------------------------------------
// 笔记 / 脑图
// ----------------------------------------------------------------------------
private data class ChapterItem(val title: String, val summary: String, val startMs: Long, val endMs: Long)

private fun parseChapters(json: String): List<ChapterItem> = try {
    val arr = JSONArray(json)
    (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        ChapterItem(o.optString("title"), o.optString("summary"), o.optLong("start_ms"), o.optLong("end_ms"))
    }
} catch (_: Exception) { emptyList() }

@Composable
private fun NotesTab(l: StudyLecture) {
    val chapters = remember(l.chaptersJson) { parseChapters(l.chaptersJson) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (chapters.isNotEmpty()) {
            Text("章节导航", color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            chapters.forEach { ch ->
                Surface(color = C.card, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${StudyPrompts.fmtTime(ch.startMs / 1000)}–${StudyPrompts.fmtTime(ch.endMs / 1000)}",
                                color = C.brand2, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(ch.title, color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (ch.summary.isNotBlank()) {
                            Text(ch.summary, color = C.t2, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (l.summary.isNotBlank()) {
            Surface(color = C.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("课程摘要", color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    MarkdownLite(l.summary)
                }
            }
        }
        if (l.notesMd.isNotBlank()) {
            Surface(color = C.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("复习笔记", color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    MarkdownLite(l.notesMd)
                }
            }
        }
        if (l.summary.isBlank() && l.notesMd.isBlank() && chapters.isEmpty()) {
            EmptyHint("还没有生成笔记", "先确保有讲稿，再点上方「一键生成笔记/题/卡」。")
        }
    }
}

@Composable
private fun EmptyHint(title: String, body: String) {
    Surface(color = C.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(body, color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun MarkdownLite(md: String) {
    Column {
        md.lines().forEach { raw ->
            val line = raw.trimEnd()
            when {
                line.startsWith("### ") -> Text(line.removePrefix("### "), color = C.t1, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                line.startsWith("## ") -> Text(line.removePrefix("## "), color = C.t1, fontSize = 15.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 3.dp))
                line.startsWith("# ") -> Text(line.removePrefix("# "), color = C.t1, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                line.startsWith("|") -> Text(line, color = C.t2, fontSize = 11.sp, lineHeight = 16.sp)
                line.startsWith("- ") || line.startsWith("* ") -> Row(Modifier.padding(vertical = 2.dp)) {
                    Text("•", color = C.brand2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text(inlineClean(line.drop(2)), color = C.t1, fontSize = 13.sp, lineHeight = 19.sp)
                }
                line.isNotBlank() -> Text(inlineClean(line), color = C.t1, fontSize = 13.sp, lineHeight = 19.sp,
                    modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

private fun inlineClean(s: String): String =
    s.replace("**", "").replace("`", "").replace("\\(", "").replace("\\)", "").replace("\\[", "").replace("\\]", "")

@Composable
private fun MindmapTab(l: StudyLecture) {
    if (l.mindmapMd.isBlank()) {
        EmptyHint("还没有脑图", "生成笔记时会同步生成层级脑图（Markdown 大纲）。")
        return
    }
    val colors = listOf(C.brand2, Color(0xFF34C759), Color(0xFFFF9500), Color(0xFFAF52DE), Color(0xFF32ADE6))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        l.mindmapMd.lines().forEach { raw ->
            val line = raw.trimEnd()
            if (line.isBlank()) return@forEach
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("# ") -> Text(trimmed.removePrefix("# "), color = C.t1, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
                trimmed.startsWith("## ") -> Row(Modifier.padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(colors[1], RoundedCornerShape(4.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text(trimmed.removePrefix("## "), color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    val indent = (line.length - trimmed.length) / 2
                    val text = trimmed.drop(2)
                    Row(Modifier.padding(start = (14 + indent * 16).dp, top = 2.dp, bottom = 2.dp)) {
                        val c = colors[(indent + 2).coerceAtMost(colors.size - 1)]
                        Text("▸", color = c, fontSize = 11.sp)
                        Spacer(Modifier.width(6.dp))
                        Text(text, color = C.t1, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
                else -> Text(trimmed, color = C.t2, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp))
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 自测与错题
// ----------------------------------------------------------------------------
@Composable
private fun QuizTab(ctx: Context, lec: StudyLecture, questions: List<StudyQuestion>, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    if (questions.isEmpty()) {
        EmptyHint("还没有自测题", "有讲稿后点「一键生成」或右上「再出题」。题型含单选、多选、判断、填空、改错、简答。")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(questions, key = { it.id }) { q ->
            QuizQuestionCard(ctx, q) { onChanged() }
        }
    }
}

@Composable
private fun QuizQuestionCard(ctx: Context, q: StudyQuestion, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val options = remember(q.optionsJson) {
        try { JSONArray(q.optionsJson).let { a -> (0 until a.length()).map { a.optString(it) } } } catch (_: Exception) { emptyList() }
    }
    val correctDisplay = remember(q.answerJson, q.type) { StudyRepo.answerDisplay(q) }
    var selected by remember(q.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var textAnswer by remember(q.id) { mutableStateOf("") }
    var submitted by remember(q.id) { mutableStateOf(false) }
    var selfJudged by remember(q.id) { mutableStateOf<Boolean?>(null) }
    var autoCorrect by remember(q.id) { mutableStateOf<Boolean?>(null) }

    Surface(color = C.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (q.type) {
                        "multi" -> "多选"; "judge" -> "判断"; "fill" -> "填空"; "correct" -> "改错"; "short" -> "简答"; else -> "单选"
                    },
                    color = C.brand2, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                )
                if (q.refMs > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(StudyPrompts.fmtTime(q.refMs / 1000), color = C.t3, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(inlineClean(q.stem), color = C.t1, fontSize = 14.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(8.dp))

            when (q.type) {
                "single", "multi" -> options.forEachIndexed { idx, opt ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !submitted) {
                            selected = if (q.type == "single") setOf(idx)
                            else if (selected.contains(idx)) selected - idx else selected + idx
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (q.type == "single") RadioButton(selected = selected.contains(idx), onClick = {
                            if (!submitted) selected = setOf(idx)
                        }) else Checkbox(checked = selected.contains(idx), onCheckedChange = { checked ->
                            if (!submitted) selected = if (checked) selected + idx else selected - idx
                        })
                        Text(opt, color = C.t1, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
                "judge" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "正确", 1 to "错误").forEach { (idx, label) ->
                        OutlinedButton(onClick = { if (!submitted) selected = setOf(idx) }, modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)) {
                            Text(if (selected.contains(idx)) "✓ $label" else label, color = if (selected.contains(idx)) C.brand2 else C.t1)
                        }
                    }
                }
                else -> OutlinedTextField(
                    value = textAnswer, onValueChange = { if (!submitted) textAnswer = it },
                    label = { Text(if (q.type == "fill") "按空位填写答案" else "你的回答") },
                    modifier = Modifier.fillMaxWidth(), enabled = !submitted,
                )
            }
            Spacer(Modifier.height(8.dp))

            if (!submitted) {
                Button(
                    onClick = {
                        submitted = true
                        if (q.type in setOf("single", "multi", "judge")) {
                            val picked = when (q.type) {
                                "judge" -> if (selected.contains(0)) "正确" else if (selected.contains(1)) "错误" else ""
                                else -> selected.sorted().joinToString("、") { options.getOrElse(it) { "" } }
                            }
                            val ok = picked.isNotBlank() && picked == correctDisplay
                            autoCorrect = ok
                            if (!ok) scope.launch { StudyRepo.recordWrong(ctx, q, picked) }
                        }
                    },
                    enabled = when (q.type) {
                        "single", "multi", "judge" -> selected.isNotEmpty()
                        else -> textAnswer.isNotBlank()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = C.brand2, contentColor = Color.White),
                ) { Text("提交答案", fontSize = 12.sp) }
            } else {
                if (autoCorrect != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (autoCorrect == true) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (autoCorrect == true) Color(0xFF34C759) else Color(0xFFD93025),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (autoCorrect == true) "回答正确" else "回答错误（已记入错题本）",
                            color = if (autoCorrect == true) Color(0xFF34C759) else Color(0xFFD93025), fontSize = 12.sp)
                    }
                } else {
                    // 主观题：给参考答案，由用户自评（自评错则入错题本）
                    Text("参考答案：$correctDisplay", color = C.t1, fontSize = 13.sp, lineHeight = 18.sp)
                    if (q.explanation.isNotBlank()) {
                        Text("解析：${inlineClean(q.explanation)}", color = C.t2, fontSize = 12.sp, lineHeight = 17.sp,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                    if (selfJudged == null) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                selfJudged = true
                            }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("我答对了", color = C.t1) }
                            OutlinedButton(onClick = {
                                selfJudged = false
                                scope.launch { StudyRepo.recordWrong(ctx, q, textAnswer); onChanged() }
                            }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("我答错了", color = Color(0xFFD93025)) }
                        }
                    }
                }
                if (q.type in setOf("single", "multi", "judge")) {
                    Spacer(Modifier.height(4.dp))
                    Text("正确答案：$correctDisplay", color = C.t1, fontSize = 12.sp)
                    if (q.explanation.isNotBlank()) {
                        Text("解析：${inlineClean(q.explanation)}", color = C.t2, fontSize = 12.sp, lineHeight = 17.sp,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CardsTab(ctx: Context, lec: StudyLecture, cards: List<StudyCard>, onChanged: () -> Unit, onBusy: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("共 ${cards.size} 张", color = C.t2, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                scope.launch {
                    onBusy(true); msg = ""
                    try { StudyRepo.generateExtraCards(ctx, lec.id); onChanged() } catch (e: Exception) { msg = e.message ?: "生成失败" }
                    onBusy(false)
                }
            }) { Text("AI 再生成几张", fontSize = 12.sp) }
        }
        if (msg.isNotBlank()) Text(msg, color = Color(0xFFD93025), fontSize = 12.sp)
        if (cards.isEmpty()) {
            EmptyHint("还没有记忆卡", "生成自测题后会自动转成记忆卡；也可以点右上「AI 再生成几张」。")
            return
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cards, key = { it.id }) { card ->
                val due = card.dueAt <= System.currentTimeMillis()
                Surface(color = C.card, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(card.front, color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(card.back, color = C.t2, fontSize = 12.sp, lineHeight = 17.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (due) "现在到期" else "下次复习：${java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(card.dueAt))}",
                            color = if (due) C.brand2 else C.t3, fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyWrongScreen(ctx: Context, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<Pair<StudyWrong, StudyQuestion?>>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) {
        withContext(Dispatchers.IO) {
            val dao = StudyRepo.dao(ctx)
            val list = dao.wrongs().map { it to dao.question(it.questionId) }
            withContext(Dispatchers.Main) { items = list }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 44.dp, bottom = 100.dp)) {
        StudyTopBar(title = "错题本", onBack = onBack)
        if (items.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            EmptyHint("没有待清错题", "自测里答错的题会自动收进这里，复习重做或确认掌握后可移除。")
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { it.first.id }) { (w, q) ->
                    Surface(color = C.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            if (q != null) {
                                Text(inlineClean(q.stem), color = C.t1, fontSize = 14.sp, lineHeight = 20.sp)
                                Spacer(Modifier.height(6.dp))
                                Text("你的答案：${w.userAnswer.ifBlank { "（未作答）" }}", color = Color(0xFFD93025), fontSize = 12.sp)
                                Text("正确答案：${StudyRepo.answerDisplay(q)}", color = Color(0xFF34C759), fontSize = 12.sp)
                                if (q.explanation.isNotBlank()) {
                                    Text("解析：${inlineClean(q.explanation)}", color = C.t2, fontSize = 12.sp,
                                        lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                            } else {
                                Text("原题已不存在，错 ${w.wrongCount} 次", color = C.t2, fontSize = 12.sp)
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                                Text("错 ${w.wrongCount} 次", color = C.t3, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    scope.launch {
                                        StudyRepo.dao(ctx).let { d ->
                                            withContext(Dispatchers.IO) {
                                                val open = d.wrongs().firstOrNull { it.id == w.id }
                                                if (open != null) d.updateWrong(open.copy(resolved = true))
                                            }
                                        }
                                        refresh++
                                    }
                                }) { Text("已掌握，移除", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 复习（FSRS-6）
// ----------------------------------------------------------------------------
@Composable
private fun StudyReviewScreen(ctx: Context, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var queue by remember { mutableStateOf<List<StudyCard>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var showBack by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        queue = StudyRepo.dueCards(ctx, 100)
        loaded = true
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 44.dp, bottom = 100.dp)) {
        StudyTopBar(title = "复习", onBack = onBack)
        if (!loaded) return@Column
        if (index >= queue.size) {
            Spacer(Modifier.height(20.dp))
            Surface(color = C.card, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF34C759), modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(if (queue.isEmpty()) "今天没有到期卡片" else "本轮复习完成", color = C.t1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("FSRS-6 会按你的评分自动安排下次复习时间；答得稳，间隔就拉长。", color = C.t2, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
            return@Column
        }
        val card = queue[index]
        Text("${index + 1} / ${queue.size}", color = C.t2, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Surface(color = C.card, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState())) {
                Text("正面", color = C.t3, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Text(inlineClean(card.front), color = C.t1, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp)
                if (showBack) {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = C.line)
                    Spacer(Modifier.height(12.dp))
                    Text("背面", color = C.t3, fontSize = 11.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(inlineClean(card.back), color = C.t1, fontSize = 14.sp, lineHeight = 21.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (!showBack) {
            Button(onClick = { showBack = true }, modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = C.brand2, contentColor = Color.White)) {
                Text("显示答案", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            val preview = remember(card.id, card.dueAt) { Fsrs6.previewIntervalsMs(card, System.currentTimeMillis()) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val labels = listOf("重来", "困难", "良好", "容易")
                val colors = listOf(Color(0xFFD93025), Color(0xFFFF9500), Color(0xFF34C759), Color(0xFF32ADE6))
                labels.forEachIndexed { i, label ->
                    Surface(color = colors[i], shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).clickable {
                        scope.launch {
                            StudyRepo.reviewCard(ctx, card.id, i + 1)
                            showBack = false
                            index++
                        }
                    }) {
                        Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(Fsrs6.formatInterval(preview[i]), color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}
