package com.bililite.ainotes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bililite.core.C
import com.bililite.ui.liquidGlassCardBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.bililite.core.TeakTextField
import com.bililite.core.TeakTopBar
import com.bililite.core.teakClickable

/**
 * 独立的 AI 笔记库界面 —— 按视频分组，Markdown + LaTeX 阅读。
 * 仿现代 Markdown 笔记 App 的双栏结构：平板左列表右正文，手机列表→详情导航。
 * 核心 AI 逻辑（存储/计费/对话）完全复用，不改一行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiNotesLibraryScreen(
    onDismiss: () -> Unit,
    // v3.5.3: 从 AI 笔记回到原视频（bvid, cid, 标题, 毫秒位置）
    onOpenVideo: ((String, Long, String, Long?) -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { AiNotesStore(context) }
    val scope = rememberCoroutineScope()
    var threads by remember { mutableStateOf<List<AiThread>?>(null) }
    var query by remember { mutableStateOf("") }
    var selectedBvid by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showThreadConversation by remember { mutableStateOf<AiThread?>(null) }
    var feedback by remember { mutableStateOf<AiFeedback?>(null) }
    val export = rememberAiExport(store) { feedback = it }
    val isTablet = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600

    fun reload() {
        scope.launch {
            try {
                threads = withContext(Dispatchers.IO) {
                    store.listThreads().sortedByDescending { it.updatedAtMs }
                }
            } catch (_: CancellationException) {
            } catch (_: Exception) {
                threads = emptyList()
                feedback = AiFeedback("读取本地笔记失败", true)
            }
        }
    }
    LaunchedEffect(store) { reload() }

    // v2.5：LaTeX 笔记 ZIP 导入。能导出就该能导回，换机/重装不至于把笔记留在旧手机上。
    var importing by remember { mutableStateOf(false) }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                importing = true
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } ?: throw AiNotesException("无法读取所选文件")
                    val note = withContext(Dispatchers.IO) { AiNotesZipImport.parse(bytes) }
                    val (sections, images) = withContext(Dispatchers.IO) {
                        AiNotesZipImport.importInto(store, note)
                    }
                    feedback = AiFeedback(
                        "已导入「${note.title}」：$sections 节正文、$images 张配图" +
                            if (note.texOnly) "（仅含 LaTeX 源文件）" else ""
                    )
                    reload()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    feedback = AiFeedback("导入失败：${e.message ?: "文件无法解析"}", true)
                } finally {
                    importing = false
                }
            }
        }
    }

    // 按 bvid 分组
    val groups = remember(threads) {
        threads.orEmpty().groupBy { it.bvid }.map { (bvid, list) ->
            NoteGroup(
                bvid = bvid,
                title = list.firstOrNull()?.title?.ifBlank { bvid } ?: bvid,
                cover = list.firstNotNullOfOrNull { it.frames.lastOrNull() },
                notes = list.sortedByDescending { it.updatedAtMs },
                updatedAt = list.maxOf { it.updatedAtMs }
            )
        }.sortedByDescending { it.updatedAt }
    }
    val filtered = remember(groups, query) {
        val q = query.trim()
        if (q.isBlank()) groups else groups.filter { g ->
            g.title.contains(q, true) || g.bvid.contains(q, true) ||
                g.notes.any { n -> n.messages.any { it.content.contains(q, true) } }
        }
    }

    if (showSettings) {
        AiNotesSettingsDialog { showSettings = false; reload() }
        return
    }

    val selectedGroup = filtered.find { it.bvid == selectedBvid }
    if (selectedGroup != null) {
        NoteDetailScreen(
            group = selectedGroup,
            isTablet = isTablet,
            onBack = { selectedBvid = null },
            onExport = { export.launch(it) },
            exportBusy = export.busy,
            onOpenThread = { thread ->
                // 复用现有对话界面继续追问
                showThreadConversation = thread
            },
            onOpenVideo = onOpenVideo,
        )
        showThreadConversation?.let { thread ->
            AiConversationDialog(store, AiNotesLaunch(thread.bvid, thread.cid, thread.title), thread,
                onDismiss = { showThreadConversation = null },
                onSeek = onOpenVideo?.let { open ->
                    { ms -> open(thread.bvid, thread.cid ?: 0L, thread.title, ms) }
                })
        }
        return
    }

    Scaffold(
        topBar = {
            TeakTopBar(
                title = {
                    Column {
                        Text("AI 笔记库", fontWeight = FontWeight.Bold)
                        Text("${groups.size} 个视频 · ${threads?.size ?: 0} 篇笔记",
                            style = MaterialTheme.typography.labelSmall, color = C.t2)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = C.t1)
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (!importing) importLauncher.launch(arrayOf(
                                "application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        }
                    ) {
                        if (importing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = C.t1)
                        } else {
                            Icon(Icons.Default.FileUpload, contentDescription = "导入笔记 ZIP", tint = C.t1)
                        }
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "AI 设置", tint = C.t1)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = C.bg, titleContentColor = C.t1
                )
            )
        },
        containerColor = C.bg
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TeakTextField(
                value = query, onValueChange = { query = it.take(150) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("搜索视频标题、BV 号或笔记内容") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = C.t2) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            feedback?.let { fb ->
                Text(fb.message, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (filtered.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (threads == null) CircularProgressIndicator(color = C.block)
                    else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Description, contentDescription = null,
                            modifier = Modifier.size(52.dp), tint = C.line)
                        Spacer(Modifier.height(12.dp))
                        Text(if (query.isBlank()) "还没有笔记" else "没有匹配的笔记", color = C.t2)
                        Text("在播放器点「AI 总结」即可生成第一篇笔记",
                            style = MaterialTheme.typography.bodySmall, color = C.t2)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filtered, key = { it.bvid }) { group ->
                        VideoGroupCard(
                            group,
                            onClick = { selectedBvid = group.bvid },
                            onOpenVideo = onOpenVideo?.let { open ->
                                {
                                    val latest = group.notes.firstOrNull()
                                    open(group.bvid, latest?.cid ?: 0L, group.title,
                                        latest?.messages?.lastOrNull { it.timestampMs != null }?.timestampMs)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}


private data class NoteGroup(
    val bvid: String,
    val title: String,
    val cover: AiFrame?,
    val notes: List<AiThread>,
    val updatedAt: Long
)

@Composable
private fun VideoGroupCard(group: NoteGroup, onClick: () -> Unit, onOpenVideo: (() -> Unit)? = null) {
    // v3.1.0：换成 Teak 卡片（22dp 圆角、无描边、几乎无阴影）
    com.bililite.core.TeakCard(
        modifier = Modifier.fillMaxWidth().teakClickable(onClick = onClick),
        shape = com.bililite.core.Teak.cardShape,
        color = C.card,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        onClick = null,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 封面缩略（本地加密帧经 store 解密后读取较复杂，这里占位显示图标；详情里展示正文配图）
            Box(
                Modifier.size(72.dp, 54.dp).clip(RoundedCornerShape(10.dp)).background(C.soft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayCircle, contentDescription = null, tint = C.t2, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(group.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = C.t1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                val summary = group.notes.firstOrNull()
                    ?.messages?.firstOrNull {
                        it.kind == AiMessageKind.SUMMARY && it.role == AiRole.ASSISTANT
                    }?.content?.lineSequence()?.firstOrNull().orEmpty()
                if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall,
                    color = C.t2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text("${group.notes.size} 篇 · ${aiDate(group.updatedAt)}",
                    style = MaterialTheme.typography.labelSmall, color = C.t2)
            }
            if (onOpenVideo != null) {
                IconButton(onClick = onOpenVideo) {
                    Icon(Icons.Default.PlayCircleOutline, contentDescription = "回到原视频", tint = C.brand)
                }
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = C.t2)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteDetailScreen(
    group: NoteGroup,
    isTablet: Boolean,
    onBack: () -> Unit,
    onExport: (AiThread) -> Unit,
    exportBusy: Boolean,
    onOpenThread: (AiThread) -> Unit,
    onOpenVideo: ((String, Long, String, Long?) -> Unit)? = null
) {
    var currentIndex by remember(group.bvid) { mutableStateOf(0) }
    val note = group.notes.getOrNull(currentIndex)
    val scroll = rememberScrollState()

    if (isTablet && group.notes.size > 1) {
        Row(Modifier.fillMaxSize().background(C.bg)) {
            // 左侧笔记列表
            NavigationRail(containerColor = C.bg) {
                group.notes.forEachIndexed { i, n ->
                    NavigationRailItem(
                        selected = i == currentIndex,
                        onClick = { currentIndex = i },
                        icon = { Icon(Icons.Default.Description, contentDescription = null) },
                        label = { Text(aiDate(n.updatedAtMs), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                NoteDetailContent(note, group, currentIndex, onBack, onExport, exportBusy, onOpenThread, scroll, onOpenVideo)
            }
        }
    } else {
        NoteDetailContent(note, group, currentIndex, onBack, onExport, exportBusy, onOpenThread, scroll, onOpenVideo)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteDetailContent(
    note: AiThread?,
    group: NoteGroup,
    index: Int,
    onBack: () -> Unit,
    onExport: (AiThread) -> Unit,
    exportBusy: Boolean,
    onOpenThread: (AiThread) -> Unit,
    scroll: androidx.compose.foundation.ScrollState,
    onOpenVideo: ((String, Long, String, Long?) -> Unit)? = null
) {
    Scaffold(
        topBar = {
            TeakTopBar(
                title = {
                    Column {
                        Text(group.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (group.notes.size > 1)
                            Text("笔记 ${index + 1}/${group.notes.size}",
                                style = MaterialTheme.typography.labelSmall, color = C.t2)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = C.t1)
                    }
                },
                actions = {
                    if (note != null) {
                        if (onOpenVideo != null) {
                            IconButton(onClick = {
                                onOpenVideo(
                                    note.bvid, note.cid ?: 0L, group.title,
                                    note.messages.lastOrNull { it.timestampMs != null }?.timestampMs
                                )
                            }) {
                                Icon(Icons.Default.PlayCircleOutline, contentDescription = "回到原视频", tint = C.brand)
                            }
                        }
                        IconButton(onClick = { onOpenThread(note) }) {
                            Icon(Icons.Default.Chat, contentDescription = "继续追问", tint = C.t1)
                        }
                        IconButton(onClick = { onExport(note) }, enabled = !exportBusy) {
                            Icon(Icons.Default.FileDownload, contentDescription = "导出 Markdown", tint = C.t1)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = C.bg, titleContentColor = C.t1)
            )
        },
        containerColor = C.bg
    ) { padding ->
        if (note == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无笔记内容", color = C.t2)
            }
            return@Scaffold
        }
        // 把整篇对话整理成一份 Markdown：总结 + 问答，交给 MarkdownView 渲染（含 LaTeX）
        val markdown = remember(note) { threadToMarkdown(note) }
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(scroll)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = C.card),
            ) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    MarkdownView(markdown, Modifier.fillMaxWidth().wrapContentHeight())
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 把 AiThread 的结构化对话拼成一份可读 Markdown（自实现，不依赖笔记APP代码）。 */
private fun threadToMarkdown(thread: AiThread): String = buildString {
    append("# ").append(thread.title.ifBlank { thread.bvid }).append("\n\n")
    append("> BV：").append(thread.bvid)
    thread.cid?.let { append(" · CID：").append(it) }
    append(" · 更新：").append(plainDate(thread.updatedAtMs)).append("\n\n")
    // 请求消息与 AI 回复都标记为 SUMMARY，必须取 ASSISTANT 的那条才是真正的总结正文
    val summary = thread.messages.firstOrNull {
        it.kind == AiMessageKind.SUMMARY && it.role == AiRole.ASSISTANT
    }
    if (summary != null) {
        append("## 视频总结\n\n").append(summary.content.trim()).append("\n\n")
    }
    val qa = thread.messages.filter { it.kind != AiMessageKind.SUMMARY }
    if (qa.isNotEmpty()) {
        append("## 问答笔记\n\n")
        var qIndex = 1
        var i = 0
        while (i < qa.size) {
            val msg = qa[i]
            if (msg.role == AiRole.USER) {
                val stamp = msg.timestampMs?.let { "\n\n*视频时间 ${plainTime(it)}*" } ?: ""
                append("### Q${qIndex++}. ").append(msg.content.trim()).append(stamp).append("\n\n")
                // 紧随其后的 AI 回复
                if (i + 1 < qa.size && qa[i + 1].role == AiRole.ASSISTANT) {
                    append(qa[i + 1].content.trim()).append("\n\n")
                    i++
                }
            } else {
                append(msg.content.trim()).append("\n\n")
            }
            i++
        }
    }
    if (thread.frames.isNotEmpty()) {
        append("---\n\n*含 ").append(thread.frames.size).append(" 张本地画面截图（可在原对话中查看）*\n")
    }
}

private fun plainTime(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0L) / 1000L
    val m = (seconds / 60L) % 60L
    val sec = seconds % 60L
    return "%02d:%02d".format(m, sec)
}

private fun plainDate(timeMs: Long): String {
    val d = java.util.Date(timeMs)
    return java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(d)
}
