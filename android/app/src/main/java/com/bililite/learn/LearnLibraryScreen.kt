// ============================================================================
// NeoBiliLite v3.0.0 — BiliLearn 笔记库（已生成笔记的本地列表）
// ----------------------------------------------------------------------------
// 对应原仓库的 History/Collections 页：本地笔记按更新时间倒序，
// 支持打开（无 seek 环境）、删除。入口在「我的 → 学习工具」。
// ============================================================================
package com.bililite.learn

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LearnLibraryScreen(
    onBack: () -> Unit,
    onOpenNote: (LearnNote) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf<List<LearnNote>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    BackHandler { onBack() }

    val revision by LearnStore.revision.collectAsState()
    LaunchedEffect(revision) {
        notes = withContext(Dispatchers.IO) { LearnStore.list(context) }
        loaded = true
    }

    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding()) {
        // v3.1.0：bdFun 大标题头部（副标题带份数），替换原来的 18sp 小标题行
        com.bililite.core.TeakPageHeader(
            title = "学习笔记",
            subtitle = if (loaded) "${notes.size} 份 · LaTeX 可导出" else "正在读取…",
            actions = {
                com.bililite.core.TeakIconBubble(
                    androidx.compose.material.icons.Icons.Filled.ArrowBack, "返回") { onBack() }
            },
        )
        com.bililite.core.TeakTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            placeholder = { Text("搜索笔记标题、摘要或内容", fontSize = 13.sp) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )
        val shown = remember(notes, query) {
            val q = query.trim()
            if (q.isBlank()) notes else notes.filter { n ->
                n.title.contains(q, true) || n.summary.contains(q, true) ||
                    n.examPoints.any { it.contains(q, true) } ||
                    n.chapters.any { ch -> ch.title.contains(q, true) }
            }
        }
        if (loaded && notes.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有学习笔记\n播放任意视频 → AI 菜单 → 学习笔记（教材精编）",
                    color = C.t2, fontSize = 14.sp, lineHeight = 22.sp)
            }
        } else if (loaded && shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有匹配的笔记", color = C.t2, fontSize = 14.sp)
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(shown, key = { _, n -> n.bvid }) { _, n ->
                com.bililite.core.TeakCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                    onClick = { onOpenNote(n) },
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(n.title, color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${LearnSubjects.label(n.subject)} · ${n.chapters.size} 章" +
                                    (if (n.quiz.isNotEmpty()) " · ${n.quiz.size} 题" else "") +
                                    " · " + when (n.status) { "done" -> "已学完"; "learning" -> "学习中"; else -> "未学" },
                                color = C.t2, fontSize = 12.sp)
                        }
                        IconButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { LearnStore.delete(context, n.bvid) }
                                notes = withContext(Dispatchers.IO) { LearnStore.list(context) }
                            }
                        }) { Icon(Icons.Filled.DeleteOutline, "删除", tint = C.t2) }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** 从笔记库打开：没有播放器 seek 环境，时间戳点击为空操作。 */
@Composable
fun LearnNoteViewer(note: LearnNote, onBack: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler { onBack() }
    val client = remember(ctx) {
        com.bililite.ainotes.AiClient(
            com.bililite.ainotes.AiNotesStore(ctx.applicationContext))
    }
    LearnDetailShell(note = note, client = client, onSeek = null, onClose = onBack)
}

/** 无 seek 环境的笔记详情壳（时间戳点击为空操作）。 */
@Composable
fun LearnDetailShell(
    note: LearnNote,
    client: com.bililite.ainotes.AiClient,
    onSeek: ((Long) -> Unit)?,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    var tab by remember { mutableStateOf(LearnTab.NOTE) }
    var busy by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf("") }
    var wrongBook by remember { mutableStateOf<List<LearnWrongRecord>>(emptyList()) }
    var noteState by remember { mutableStateOf(note) }
    LaunchedEffect(Unit) { wrongBook = withContext(Dispatchers.IO) { LearnStore.wrongAll(context) } }

    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.ArrowBack, "返回", tint = C.t1) }
            Column(Modifier.weight(1f)) {
                Text(noteState.title, color = C.t1, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${LearnSubjects.label(noteState.subject)} · BiliLearn 教材精编",
                    color = C.t2, fontSize = 11.sp)
            }
            // v3.1.0: 导出成可直接 xelatex 编译的 .tex（对齐 BiliLearn-AI 的 LaTeX 笔记）
            IconButton(onClick = {
                runCatching { LearnExport.shareLatex(context, noteState) }
            }) {
                Icon(Icons.Filled.Share, "导出 LaTeX", tint = C.t1)
            }
        }
        TabBar(tab, { tab = it }, noteState)
        HorizontalDivider(color = C.line, thickness = 1.dp)
        when (tab) {
            LearnTab.NOTE -> NoteTab(noteState, onSeek ?: {}, client, { flag, text -> busy = flag; busyText = text })
            LearnTab.QUIZ -> QuizTab(noteState, noteState.title, client, onSeek ?: {},
                { updated ->
                    noteState = updated
                    scope.launch(Dispatchers.IO) { LearnStore.save(context, updated) }
                }, { flag, text -> busy = flag; busyText = text }, busy, busyText,
                { wrongBook = LearnStore.wrongAll(context) })
            LearnTab.MINDMAP -> MindmapTab(noteState, onSeek ?: {})
            LearnTab.REVIEW -> ReviewTab(noteState, wrongBook, onSeek ?: {}, client, noteState.title,
                { updated ->
                    noteState = updated
                    scope.launch(Dispatchers.IO) { LearnStore.save(context, updated) }
                }, { flag, text -> busy = flag; busyText = text }, busy, busyText)
            LearnTab.CHAT -> ChatTab(noteState, client, onSeek ?: {})
            LearnTab.ENGLISH -> EnglishTab(noteState, onSeek ?: {}, "", client,
                { updated ->
                    noteState = updated
                    scope.launch(Dispatchers.IO) { LearnStore.save(context, updated) }
                },
                { flag, text -> busy = flag; busyText = text }, busy, busyText)
        }
    }
}
