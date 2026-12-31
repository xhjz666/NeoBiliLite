package com.bililite.ainotes

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.bililite.core.C
import com.bililite.ui.NeoSourceBadge
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.bililite.core.TeakDialog
import com.bililite.core.TeakTextField
import com.bililite.core.teakClickable

/** One player invocation. positionMs is the frozen playback position, not wall time. */
data class AiNotesLaunch(
    val bvid: String,
    val cid: Long?,
    val title: String,
    val positionMs: Long? = null,
    val subtitleText: String = "",
    val frame: Bitmap? = null,
    val startWithSummary: Boolean = false,
    val summarySubtitleText: String? = null,
    // v0.9.0: 总结时的画面批次（每批 <=4 张 JPEG 字节），按时间分段，不落盘、不展示给用户
    val summaryFrameBatches: List<List<ByteArray>> = emptyList(),
    // v0.9.0: 总结依据来源，用于界面标注（官方字幕 / 官方AI字幕 / MiMo 语音识别）
    val sourceNote: String? = null,
    // v2.1.1 fix: 多分P后缀（如 "-P2"），单分P为空串——云端总结记忆按分P隔离，防止串台
    val partLabel: String = "",
)

@Composable
fun AiNotesDialog(
    launch: AiNotesLaunch,
    onDismiss: () -> Unit,
    onSeek: ((Long) -> Unit)? = null,
    // v2.6.0: true 时不再建独立 Dialog 窗口，而是直接铺在当前页面最上层的 Box 里。
    // 这样岛外的播放器依然可点（Dialog 窗口会吞掉所有触摸），岛也能随手拖动、滑出。
    inline: Boolean = false,
) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { AiNotesStore(context) }
    AiConversationDialog(store, launch, null, onDismiss, onSeek, inline)
}

@Composable
internal fun AiConversationDialog(
    store: AiNotesStore,
    launch: AiNotesLaunch,
    savedThread: AiThread?,
    onDismiss: () -> Unit,
    onSeek: ((Long) -> Unit)?,
    inline: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val client = remember(store) { AiClient(store) }
    val list = rememberLazyListState()
    val draftFocus = remember { FocusRequester() }
    var thread by remember(launch.bvid, launch.cid) { mutableStateOf(savedThread) }
    var loaded by remember(launch.bvid, launch.cid) { mutableStateOf(savedThread != null) }
    var failedLoad by remember(launch.bvid, launch.cid) { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var manualContext by remember { mutableStateOf("") }
    var showContext by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    // v2.6.0: 浮岛形态菜单（透明度 / 归位）
    var showIslandMenu by remember { mutableStateOf(false) }
    // v1.2.0 feat: 对话页模型选择（数据来自 /api/config/scenes）
    var showModelPicker by remember { mutableStateOf(false) }
    var modelConfig by remember { mutableStateOf<com.bililite.core.ModelChoice.Config?>(null) }
    var modelRevision by remember { mutableIntStateOf(0) }
    var builtInProvider by remember(store) { mutableStateOf(false) }
    // v3.5.2: ChatGPT 同款用量进度（5 小时 / 每周限额）
    val quotaCtx = LocalContext.current.applicationContext
    var quotaSnapshot by remember { mutableStateOf(com.bililite.core.QuotaStore.load(quotaCtx)) }
    val ctxCompat = LocalContext.current.applicationContext
    LaunchedEffect(store, showSettings) {
        if (showSettings) return@LaunchedEffect
        builtInProvider = withContext(Dispatchers.IO) { store.settings().builtIn }
        if (builtInProvider && com.bililite.core.BackendApi.isAuthed(ctxCompat)) {
            val cfg = com.bililite.core.ModelChoice.load(ctxCompat)
            modelConfig = cfg
            if (cfg.models.length() > 0) {
                com.bililite.core.ModelChoice.reconcile(ctxCompat, "ask", cfg)
                com.bililite.core.ModelChoice.reconcile(ctxCompat, "summary", cfg)
                modelRevision++
            }
        }
    }
    var sending by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("") }   // v0.9.0: 总结阶段（分析画面 2/3）
    // v1.0.0: 流式正文。模型吐一段就更新一次，界面直接长出来，不再只是转圈。
    var streamingText by remember { mutableStateOf("") }
    // v2.9.0: 思考过程。推理模型的 reasoning 像正文一样逐字长出来；
    // 正文一出现就自动折叠，用户点标题可再展开。
    var streamingThinking by remember { mutableStateOf("") }
    var thinkingCollapsed by remember { mutableStateOf(false) }
    // 本轮结束后保留思考，挂在最后一条回答上方（默认折叠）。
    var lastThinking by remember { mutableStateOf("") }
    var lastThinkingMessageId by remember { mutableStateOf<String?>(null) }
    // v2.6.0: 生成中途失败时，已经流出来的内容不再被一刀清空——用户至少能看见模型写到了哪。
    var partialText by remember { mutableStateOf("") }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var feedback by remember { mutableStateOf<AiFeedback?>(null) }
    var image by remember { mutableStateOf<AiImagePreview?>(null) }
    var captureId by remember(launch.frame, launch.bvid, launch.cid, launch.positionMs) { mutableStateOf<String?>(null) }
    var sendCapture by remember(launch.bvid, launch.cid, launch.positionMs, captureId) { mutableStateOf(false) }
    var mode by remember(launch.bvid, launch.cid, launch.positionMs, launch.startWithSummary) {
        mutableStateOf(when {
            launch.startWithSummary -> AiRequestMode.SUMMARY
            launch.positionMs != null -> AiRequestMode.ASK
            else -> AiRequestMode.FOLLOW_UP
        })
    }
    var followPosition by remember(launch.positionMs) { mutableStateOf<Long?>(null) }
    val messages = thread?.messages.orEmpty()
    val hasReply = messages.any { it.role == AiRole.ASSISTANT }
    val savedSubtitles = thread?.subtitleText.orEmpty()
    val supportsSummary = launch.startWithSummary || launch.summarySubtitleText != null
    val subtitles = when (mode) {
        AiRequestMode.SUMMARY -> launch.summarySubtitleText ?: launch.subtitleText
        AiRequestMode.ASK -> launch.subtitleText.ifBlank { savedSubtitles }
        // LEARN 只在 BiliLearn 生成管线里用，对话页永远不会进入这个分支；
        // 这里给个与追问一致的兜底，保证 when 穷尽。
        AiRequestMode.FOLLOW_UP, AiRequestMode.LEARN ->
            if (hasReply) "" else savedSubtitles.ifBlank { launch.subtitleText }
    }
    val textContext = subtitles.isNotBlank() || manualContext.isNotBlank()
    val currentPosition = when (mode) {
        AiRequestMode.SUMMARY -> null
        AiRequestMode.ASK -> launch.positionMs
        AiRequestMode.FOLLOW_UP, AiRequestMode.LEARN -> followPosition
    }
    val hasCapture = launch.frame?.isRecycled == false
    // 内存中有画面且处于非总结模式时，才提供「发送截图」开关。
    // 注意：这里不依赖 captureId —— 截图默认不落盘，只有用户勾选发送时才保存。
    val frameAvailable = hasCapture && loaded && mode != AiRequestMode.SUMMARY &&
        currentPosition != null && currentPosition == launch.positionMs
    val export = rememberAiExport(store) { feedback = it }

    LaunchedEffect(store, launch.bvid, launch.cid, launch.positionMs, launch.frame, refresh) {
        try {
            if (savedThread == null || refresh > 0) {
                thread = withContext(Dispatchers.IO) { store.loadThread(launch.bvid, launch.cid) }
            }
            // 截图不再随对话打开而偷偷落盘：只有用户在下方明确勾选
            // 「发送本次截图给 AI」时，才会保存并发送（见 send()）。
            loaded = true
            failedLoad = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failedLoad = true
        }
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) list.scrollToItem(messages.lastIndex)
    }
    LaunchedEffect(loaded, sending, refresh) {
        if (loaded) quotaSnapshot = com.bililite.core.QuotaStore.load(quotaCtx)
    }

    fun setMode(newMode: AiRequestMode) {
        mode = newMode
        followPosition = null
        sendCapture = false
        feedback = null
    }

    fun send() {
        if (!loaded || failedLoad || sending) return
        val selectedMode = mode
        val position = currentPosition
        val attachRequested = sendCapture && frameAvailable
        val prompt = draft.trim().ifEmpty {
            // v2.8.0: 默认总结提示词升级（参照 BiliLearn-AI 的结构化笔记模板）——
            // 不再是"总结主旨"一句话，而是明确产出章节结构、时间戳锚点与复习清单，
            // 公式要求 LaTeX（渲染层已内置 KaTeX，模型只要输出标准 $...$ 即可）。
            if (selectedMode == AiRequestMode.SUMMARY)
                "请把本视频整理成结构化学习笔记：1) 开头给出视频主旨与章节目录；" +
                "2) 每章按「定义 → 推导/过程 → 例题 → 结论」组织，避免按字幕顺序堆砌；" +
                "3) 数学公式一律用 LaTeX（行内 \$...\$，独立公式 \$\$...\$\$）；" +
                "4) 每个知识点标注其出现的视频时间 [mm:ss]；5) 文末附复习要点清单。只输出笔记正文。"
            else return
        }
        // v0.7.1: 总结有静默抽帧画面时，即使无字幕也允许发送（agnes 可读画面）
        val hasSummaryFrames = selectedMode == AiRequestMode.SUMMARY && launch.summaryFrameBatches.any { it.isNotEmpty() }
        if (!textContext && !attachRequested && !hasSummaryFrames && (selectedMode != AiRequestMode.FOLLOW_UP || !hasReply)) {
            val help = if (frameAvailable) "请补充字幕或文字，或明确开启发送本次截图。" else "缺少可供分析的字幕或文字。请补充讲稿或画面描述后重试。"
            if (!frameAvailable) showContext = true
            feedback = AiFeedback(help, true)
            return
        }
        val payloadText = listOfNotNull(
            subtitles.takeIf { it.isNotBlank() },
            manualContext.trim().takeIf { it.isNotBlank() }?.let { "用户补充材料：\n$it" },
        ).joinToString("\n\n").ifBlank { null }
        sending = true
        sendCapture = false
        feedback = null
        streamingText = ""
        partialText = ""
        streamingThinking = ""
        thinkingCollapsed = false
        lastThinking = ""
        lastThinkingMessageId = null
        val streamBuffer = StringBuilder()
        // 思考缓冲放在 try 外：finally 里要用它决定失败后是否保留思考区块。
        val thinkingBuffer = StringBuilder()
        var succeeded = false
        scope.launch {
            try {
                val settings = withContext(Dispatchers.IO) { store.settings() }
                if (settings.builtIn && !com.bililite.core.BackendApi.isAuthed(ctxCompat)) {
                    showSettings = true
                    feedback = AiFeedback("内置 AI 暂无服务授权，可改用自定义 API。", true)
                    return@launch
                }
                if (!settings.builtIn && settings.apiKey.isBlank()) {
                    showSettings = true
                    feedback = AiFeedback("请先设置你的 API Key。", true)
                    return@launch
                }
                // 截图只在明确选择发送时保存与关联；未勾选时绝不复用历史 captureId。
                var resolvedFrameId: String? = if (attachRequested) captureId else null
                if (attachRequested && resolvedFrameId == null) {
                    val source = launch.frame
                    if (source != null && !source.isRecycled) {
                        resolvedFrameId = withContext(Dispatchers.IO) {
                            store.saveFrame(launch.bvid, launch.cid, launch.title, launch.positionMs, source).id
                        }
                        captureId = resolvedFrameId
                        thread = withContext(Dispatchers.IO) { store.loadThread(launch.bvid, launch.cid) }
                    }
                }
                val attachImage = attachRequested && resolvedFrameId != null
                // v0.9.0: 总结画面分批直传——不落盘、不展示给用户
                val summaryBatches = if (selectedMode == AiRequestMode.SUMMARY) launch.summaryFrameBatches else emptyList()
                var lastPush = 0L
                var lastThinkingPush = 0L
                var contentStarted = false
                val result = client.send(
                    launch.bvid, launch.cid, launch.title, prompt, selectedMode,
                    partLabel = launch.partLabel,
                    positionMs = position, subtitleText = payloadText, frameId = resolvedFrameId, sendFrame = attachImage,
                    extraFrameBytes = emptyList(),
                    frameBatches = summaryBatches,
                    onStage = { text -> mainHandler.post { stage = text } },
                    // 思考增量同样跑在 IO 线程：攒 ~80ms 推一次，逐字感有了，重组也不会过密。
                    onThinking = { delta ->
                        thinkingBuffer.append(delta)
                        val now = SystemClock.uptimeMillis()
                        if (now - lastThinkingPush >= 80L) {
                            lastThinkingPush = now
                            val snapshot = thinkingBuffer.toString()
                            mainHandler.post { streamingThinking = snapshot }
                        }
                    },
                    // onDelta 跑在 IO 线程：攒一点再推主线程，既保住逐字感，也不让每个 token 都触发重组。
                    onDelta = { delta ->
                        // 正文出现的第一时间折叠思考——用户仍可手动展开。
                        if (!contentStarted) {
                            contentStarted = true
                            mainHandler.post { thinkingCollapsed = true }
                        }
                        streamBuffer.append(delta)
                        val now = SystemClock.uptimeMillis()
                        if (now - lastPush >= 60L) {
                            lastPush = now
                            val snapshot = streamBuffer.toString()
                            mainHandler.post { streamingText = snapshot }
                        }
                    },
                )
                thread = result.thread
                succeeded = true
                // 成功：把思考挂到刚生成的回答上，默认折叠（点标题展开）。
                if (thinkingBuffer.isNotBlank()) {
                    lastThinking = thinkingBuffer.toString()
                    lastThinkingMessageId = result.thread.messages.lastOrNull { it.role == AiRole.ASSISTANT }?.id
                }
                draft = ""
                manualContext = ""
                showContext = false
                mode = AiRequestMode.FOLLOW_UP
                followPosition = position
                feedback = if (result.truncated) {
                    AiFeedback("网络中断，笔记只写到一半；已保存当前内容，可重试补齐。", true)
                } else {
                    AiFeedback("笔记已加密保存，可导出 Markdown / LaTeX。")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: com.bililite.core.BackendApi.CreditsRequired) {
                feedback = AiFeedback("内置 AI 积分不足，请查看积分或使用自定义 API。", true)
            } catch (e: com.bililite.core.BackendApi.HttpError) {
                // v2.6.0: 502/503/504 是上游模型池繁忙（已自动重试过一次），提示要能指导下一步动作。
                feedback = AiFeedback(when (e.status) {
                    401, 403 -> "内置 AI 服务授权不可用，可在设置中改用自定义 API。"
                    502, 503, 504 -> "模型服务暂时繁忙（${e.status}），已自动重试仍失败。等几秒再发，或在「模型」里换一个。"
                    429 -> "请求太频繁，稍等几秒再试。"
                    else -> "内置 AI 请求失败（${e.status}），请稍后重试。"
                }, true)
            } catch (e: com.bililite.core.BackendApi.ThinkingOnly) {
                // 只有思考过程、没有正文。思考已经流式展示过，这里绝不把它当笔记保存。
                feedback = AiFeedback(
                    "模型只写了 ${e.reasoningChars} 字的思考过程，正文没有生成。" +
                        "可以点开上面的「思考过程」看看它想到哪，或直接重试、换一个模型。", true)
            } catch (e: AiNotesException) {
                feedback = AiFeedback(e.message ?: "请求失败，请重试。", true)
            } catch (_: Exception) {
                feedback = AiFeedback("请求或本地保存失败，请重试。", true)
            } finally {
                sending = false
                stage = ""
                // 失败但已经写出一部分：保留在 partialText 里，别让用户眼看着内容消失。
                if (!succeeded && streamBuffer.isNotEmpty()) {
                    partialText = streamBuffer.toString()
                }
                // 失败时思考也保留下来（没有新消息可挂，就单独显示在末尾），
                // 让用户能看清模型到底想到哪一步。
                if (!succeeded && thinkingBuffer.isNotBlank()) {
                    lastThinking = thinkingBuffer.toString()
                    lastThinkingMessageId = null
                }
                streamingText = ""
                streamingThinking = ""
            }
        }
    }

    val writingCapture = hasCapture && !loaded && !failedLoad
    AiPanel(onDismiss, blockDismiss = sending || export.busy || writingCapture, inline = inline) { isle ->
        AiHeader(if (mode == AiRequestMode.SUMMARY) "视频总结" else "AI 视频笔记", onDismiss,
            !sending && !export.busy && !writingCapture) {
            // v3.7.0: 模型选择已移到发送框右下角（ZCode 样式），标题栏只留功能按钮。
            Box {
                IconButton(onClick = { showActions = true }, enabled = !sending && !export.busy) {
                    Icon(Icons.Default.Description, contentDescription = "笔记操作", tint = C.t1)
                }
                DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                    DropdownMenuItem(text = { Text("补充文字材料") }, onClick = {
                        showContext = !showContext
                        showActions = false
                    })
                    if (supportsSummary) {
                        DropdownMenuItem(text = { Text("视频总结") }, onClick = {
                            setMode(AiRequestMode.SUMMARY)
                            showActions = false
                        })
                    }
                    if (launch.positionMs != null) {
                        DropdownMenuItem(text = { Text("询问 ${aiTimestamp(launch.positionMs)}") }, onClick = {
                            setMode(AiRequestMode.ASK)
                            showActions = false
                        })
                    }
                    if (hasReply) {
                        DropdownMenuItem(text = { Text("继续追问") }, onClick = {
                            setMode(AiRequestMode.FOLLOW_UP)
                            showActions = false
                        })
                    }
                    thread?.let { value ->
                        DropdownMenuItem(text = { Text("导出笔记 ZIP") }, leadingIcon = {
                            Icon(Icons.Default.Archive, contentDescription = null)
                        }, onClick = {
                            showActions = false
                            export.launch(value)
                        })
                    }
                }
            }
            IconButton(onClick = { sendCapture = false; showSettings = true }, enabled = !sending) {
                Icon(Icons.Default.Settings, contentDescription = "AI 设置", tint = C.t1)
            }
            // v2.6.0: 浮岛本体调节。透明度分三档，够用且不用滑块。
            Box {
                IconButton(onClick = { showIslandMenu = true }, enabled = !sending) {
                    Icon(Icons.Default.MoreVert, contentDescription = "浮岛外观", tint = C.t1)
                }
                DropdownMenu(expanded = showIslandMenu, onDismissRequest = { showIslandMenu = false }) {
                    Text("浮岛透明度", modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium, color = C.t2)
                    listOf(1f to "实心", 0.86f to "半透明", 0.68f to "更透").forEach { (value, name) ->
                        DropdownMenuItem(
                            text = { Text(if (kotlin.math.abs(isle.alpha - value) < 0.01f) "✓ $name" else name) },
                            onClick = { isle.setAlpha(value); showIslandMenu = false }
                        )
                    }
                    Text("浮岛大小", modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium, color = C.t2)
                    listOf(0.9f to "紧凑", 1f to "标准", 1.12f to "宽大").forEach { (value, name) ->
                        DropdownMenuItem(
                            text = { Text(if (kotlin.math.abs(isle.scale - value) < 0.01f) "✓ $name" else name) },
                            onClick = { isle.setScale(value); showIslandMenu = false }
                        )
                    }
                    HorizontalDivider(color = C.line)
                    DropdownMenuItem(text = { Text("回到屏幕中间") }, onClick = {
                        isle.resetPosition(); showIslandMenu = false
                    })
                }
            }
            // 收起：明确告诉用户「岛可以侧滑收进去」，收进去不影响正在生成的内容
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(AiBlue.copy(alpha = 0.10f))
                    .teakClickable { isle.collapse() }
                    .padding(start = 8.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("收起", color = AiBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Filled.ChevronRight, contentDescription = "侧滑收起", tint = AiBlue,
                    modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(2.dp))
        }
        val heading = thread?.title ?: launch.title
        Text(heading.ifBlank { launch.bvid }, modifier = Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.titleMedium, color = C.t1,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        val baseContext = when {
            subtitles.isNotBlank() -> "已附文字材料"
            hasReply -> "沿用历史对话"
            else -> "暂无字幕"
        }
        val contextLabel = listOfNotNull(
            currentPosition?.let(::aiTimestamp),
            if (mode == AiRequestMode.SUMMARY) "本分集" else null,
            baseContext,
            if (sendCapture && frameAvailable) "将附带本次截图" else null,
        ).joinToString(" · ")
        Text(contextLabel, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
            style = MaterialTheme.typography.bodySmall, color = C.t2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        // v3.7.0: 常驻额度面板已移除——它挤掉了对话区，导致 AI 回答显示不出来（图2 的 bug）。
        // 额度改在发送框右下角的模型选择器里显示。
        HorizontalDivider(color = C.line)

        if (!loaded) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (failedLoad) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("无法读取本地笔记", color = C.t2)
                    TextButton(onClick = { failedLoad = false; refresh++ }) { Text("重试") }
                } else CircularProgressIndicator(Modifier.size(28.dp), color = C.block)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
                items(messages, key = { it.id }) { message ->
                    Column(Modifier.fillMaxWidth()) {
                        // v2.9.0: 思考默认折叠挂在对应回答上方，点标题可展开。
                        if (!sending && message.id == lastThinkingMessageId && lastThinking.isNotBlank()) {
                            ThinkingBlock(lastThinking, live = false)
                        }
                        ConversationMessage(message, thread?.frames.orEmpty(), store, onSeek,
                            onImage = { image = it }, onFollowUp = {
                                setMode(AiRequestMode.FOLLOW_UP)
                                followPosition = message.timestampMs
                                draftFocus.requestFocus()
                            }, enabled = !sending)
                    }
                }
                // v3.5.3 fix: 不再展示未关联到任何消息的「已保存画面」，
                // 未勾选「发送本次截图」时对话里不出现任何截图，避免误以为截图已发送。
                // v2.9.0: 思考逐字上屏；正文一开始就自动折叠（用户仍可点开）。
                if (sending && streamingThinking.isNotEmpty()) item(key = "thinking") {
                    ThinkingBlock(streamingThinking, live = true, collapseSignal = thinkingCollapsed)
                }
                // v1.0.0: 流式回复先以纯文本上屏，结束后整段 Markdown（含公式）再正式渲染。
                if (sending && streamingText.isNotEmpty()) item(key = "streaming") {
                    StreamingBubble(streamingText, mode == AiRequestMode.SUMMARY)
                }
                // 失败时没有新消息可挂思考：单独显示在末尾（默认折叠）。
                if (!sending && lastThinking.isNotBlank() && lastThinkingMessageId == null) item(key = "thinking-done") {
                    ThinkingBlock(lastThinking, live = false)
                }
                // v2.6.0: 上一轮生成中断时保留的半成品
                if (!sending && partialText.isNotEmpty()) item(key = "partial") {
                    PartialBubble(partialText)
                }
                if (messages.isEmpty() && !showContext) item {
                    Text(if (textContext) "开始一条视频笔记" else "缺少字幕；可补充文字材料。",
                        modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = C.t2)
                }
                if (showContext) item {
                    TeakTextField(value = manualContext, onValueChange = { manualContext = it.take(16_000) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        label = { Text("补充材料（会发送给 AI）") }, placeholder = { Text("字幕、讲稿或相关画面描述") },
                        minLines = 2, maxLines = 4, enabled = !sending)
                }
            }
        }
        LaunchedEffect(showContext, loaded) {
            if (showContext && loaded && list.layoutInfo.totalItemsCount > 0) {
                // Wait for the newly inserted editor to be measured before revealing it.
                androidx.compose.runtime.withFrameNanos { }
                val count = list.layoutInfo.totalItemsCount
                if (count > 0) list.scrollToItem(count - 1)
            }
        }
        // 流式输出时让内容始终跟到底部。scrollToItem 只对齐 item 顶部，
        // 所以这里补一个 offset，把超出一屏的部分推上去，看到的才是最新写出的那几行。
        LaunchedEffect(streamingText.length / 120, streamingThinking.length / 160) {
            if (streamingText.isEmpty() && streamingThinking.isEmpty()) return@LaunchedEffect
            val info = list.layoutInfo
            val lastIndex = info.totalItemsCount - 1
            if (lastIndex < 0) return@LaunchedEffect
            val visible = info.visibleItemsInfo.lastOrNull()
            val offset = if (visible?.index == lastIndex) {
                (visible.size - info.viewportSize.height).coerceAtLeast(0)
            } else 0
            list.scrollToItem(lastIndex, offset)
        }
        HorizontalDivider(color = C.line)
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // v0.9.0: 总结阶段进度（分析画面 2/3）+ 依据来源，让过程可见
            // v1.0.0: 没有阶段时也给出「正在思考 / 正在输出 N 字」，不留空转的圈
            if (sending) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.6.dp, color = C.brand)
                    val label = when {
                        streamingText.isNotEmpty() -> "正在输出 · ${streamingText.length} 字"
                        streamingThinking.isNotEmpty() -> "正在思考 · ${streamingThinking.length} 字"
                        stage.isNotEmpty() -> stage
                        mode == AiRequestMode.SUMMARY -> "正在阅读讲稿与画面记录…"
                        else -> "正在思考…"
                    }
                    Text(label, color = C.brand, style = MaterialTheme.typography.bodySmall)
                }
            }
            val note = launch.sourceNote
            if (note != null && mode == AiRequestMode.SUMMARY) NeoSourceBadge(note)
            AiStatus(feedback)
            if (frameAvailable) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("发送本次截图给 AI", color = C.t1, style = MaterialTheme.typography.bodyMedium)
                        Text("开启后，截图随本次请求发往设置中的 AI 接口。",
                            color = C.t2, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = sendCapture, onCheckedChange = { sendCapture = it },
                        enabled = !sending && !export.busy,
                        modifier = Modifier.semantics { contentDescription = "发送本次截图给 AI" })
                }
            }
            if (!textContext && !sendCapture && !showContext && !hasReply && loaded) {
                TextButton(onClick = { showContext = true }, enabled = !sending) { Text("补充文字材料") }
            }
            // v3.3.0: 输入区照 workbuddy 的样子——一整块大圆角输入卡：
            // 上面写正文，下面一行左边「+」（补材料），中间模型胶囊，右边圆形发送键。
            val hint = when (mode) {
                AiRequestMode.SUMMARY -> "总结要求（选填），直接生成也可以"
                AiRequestMode.ASK -> "今天想了解些什么"
                AiRequestMode.FOLLOW_UP, AiRequestMode.LEARN -> "继续追问"
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (com.bililite.core.BiliTheme.dark) C.soft else Color.White,
                border = BorderStroke(1.dp, C.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 8.dp)) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it.take(8_000) },
                        enabled = loaded && !sending,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = C.t1, fontSize = 14.sp, lineHeight = 20.sp
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(AiBlue),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).focusRequester(draftFocus),
                        decorationBox = { inner ->
                            if (draft.isEmpty()) {
                                Text(hint, color = C.t3, fontSize = 14.sp)
                            }
                            inner()
                        }
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        // 「+」：补充文字材料（workbuddy 的加号位置）
                        Box(
                            Modifier.size(30.dp).clip(CircleShape)
                                .background(C.t1.copy(alpha = 0.06f))
                                .teakClickable(enabled = !sending) { showContext = !showContext },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "补充文字材料", tint = C.t2,
                                modifier = Modifier.size(17.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        // v3.7.0: ZCode 样式——模型名就在发送键左边，点开是「额度 + 模型列表」。
                        if (builtInProvider && com.bililite.core.BackendApi.isAuthed(ctxCompat)) {
                            val modelFeatureKey = if (mode == AiRequestMode.SUMMARY) "summary" else "ask"
                            val selected = remember(modelFeatureKey, modelRevision) {
                                com.bililite.core.ModelChoice.selected(ctxCompat, modelFeatureKey)
                            }
                            val selName = selected?.let { id ->
                                (0 until (modelConfig?.models?.length() ?: 0)).firstNotNullOfOrNull { i ->
                                    modelConfig?.models?.optJSONObject(i)?.takeIf { it.optString("id") == id }
                                        ?.optString("name")
                                } ?: id
                            } ?: "默认模型"
                            val selBrand = com.bililite.ainotes.AiBrands.detect(selected, selName)
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(C.t1.copy(alpha = 0.05f))
                                    .teakClickable(enabled = !sending) { showModelPicker = true }
                                    .padding(start = 5.dp, end = 7.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AiBrandBadge(brand = selBrand, name = selName, size = 18.dp)
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    selName, fontSize = 12.sp, color = C.t2,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 120.dp)
                                )
                                Icon(Icons.Filled.ExpandMore, contentDescription = "选择模型",
                                    tint = C.t3, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            if (showModelPicker) {
                                ModelPickerDialog(
                                    models = modelConfig?.models,
                                    currentId = selected,
                                    quota = quotaSnapshot,
                                    onPick = { id ->
                                        com.bililite.core.ModelChoice.save(ctxCompat, modelFeatureKey, id)
                                        modelRevision++
                                        showModelPicker = false
                                    },
                                    onDismiss = { showModelPicker = false }
                                )
                            }
                        }
                        if (sending || export.busy) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = AiBlue)
                            Spacer(Modifier.width(6.dp))
                            Text(if (sending) "生成中" else "导出中", color = C.t2, fontSize = 11.sp)
                        } else if (mode == AiRequestMode.FOLLOW_UP && currentPosition != null) {
                            TextButton(onClick = { setMode(AiRequestMode.FOLLOW_UP) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                                Text("取消时间点", fontSize = 11.sp, color = C.t2)
                            }
                        }
                        val canSend = loaded && !failedLoad && !sending && !export.busy &&
                            (draft.isNotBlank() || mode == AiRequestMode.SUMMARY)
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .background(if (canSend) AiBlue else C.t1.copy(alpha = 0.10f))
                                .teakClickable(enabled = canSend, onClick = ::send),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (mode == AiRequestMode.SUMMARY) Icons.Filled.AutoAwesome
                                else Icons.Filled.ArrowUpward,
                                contentDescription = if (mode == AiRequestMode.SUMMARY) "生成总结" else "发送",
                                tint = if (canSend) Color.White else C.t3,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
    if (showSettings) SettingsContent(store) { showSettings = false }
    image?.let { AiImageDialog(it) { image = null } }
}

@Composable
fun AiNotesLibraryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { AiNotesStore(context) }
    var threads by remember { mutableStateOf<List<AiThread>?>(null) }
    var selected by remember { mutableStateOf<AiThread?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    var feedback by remember { mutableStateOf<AiFeedback?>(null) }
    var image by remember { mutableStateOf<AiImagePreview?>(null) }
    val export = rememberAiExport(store) { feedback = it }
    LaunchedEffect(store, refresh, selected) {
        if (selected == null) try {
            threads = withContext(Dispatchers.IO) { store.listThreads().sortedByDescending { it.updatedAtMs } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            threads = emptyList()
            feedback = AiFeedback("读取本地笔记失败。", true)
        }
    }
    val open = selected
    if (open != null) {
        AiConversationDialog(store, AiNotesLaunch(open.bvid, open.cid, open.title), open,
            onDismiss = { selected = null }, onSeek = null)
        return
    }
    AiPanel(onDismiss, blockDismiss = export.busy) {
        AiHeader("AI 笔记库", onDismiss, !export.busy) {
            IconButton(onClick = { showSettings = true }) {
                Icon(Icons.Default.Settings, contentDescription = "AI 设置", tint = C.t1)
            }
        }
        TeakTextField(value = query, onValueChange = { query = it.take(150) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            label = { Text("搜索标题或笔记内容") }, singleLine = true)
        Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) { AiStatus(feedback) }
        if (export.busy) Text("正在导出 ZIP…", modifier = Modifier.padding(horizontal = 14.dp), color = C.t2)
        val visibleThreads = threads.orEmpty().filter { note ->
            query.isBlank() || note.title.contains(query.trim(), ignoreCase = true) ||
                note.bvid.contains(query.trim(), ignoreCase = true) ||
                note.messages.any { it.content.contains(query.trim(), ignoreCase = true) }
        }
        if (visibleThreads.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (threads == null) CircularProgressIndicator(Modifier.size(28.dp), color = C.block)
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(when {
                        feedback?.error == true -> "未能载入笔记"
                        threads.isNullOrEmpty() -> "暂无已保存的 AI 笔记"
                        else -> "没有匹配的笔记"
                    }, color = C.t2)
                    if (feedback?.error == true) TextButton(onClick = {
                        feedback = null; threads = null; refresh++
                    }) { Text("重试") }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp)) {
                items(visibleThreads, key = { it.threadId }) { note ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val cover = note.frames.lastOrNull()
                        if (cover != null) SavedFrame(store, cover, Modifier.size(70.dp, 52.dp)) { image = it }
                        Column(Modifier.weight(1f).teakClickable(enabled = !export.busy) { selected = note }.padding(vertical = 4.dp)) {
                            Text(note.title.ifBlank { note.bvid }, style = MaterialTheme.typography.titleSmall,
                                color = C.t1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val excerpt = note.messages.lastOrNull { it.role == AiRole.ASSISTANT }?.content
                            if (!excerpt.isNullOrBlank()) Text(excerpt, style = MaterialTheme.typography.bodySmall, color = C.t2,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${aiDate(note.updatedAtMs)} · ${note.messages.size} 条 · ${note.frames.size} 张图",
                                style = MaterialTheme.typography.labelSmall, color = C.t2)
                        }
                        IconButton(onClick = { export.launch(note) }, enabled = !export.busy) {
                            Icon(Icons.Default.Archive, contentDescription = "导出这篇笔记 ZIP", tint = C.t1)
                        }
                    }
                    HorizontalDivider(color = C.line)
                }
            }
        }
    }
    if (showSettings) SettingsContent(store) { showSettings = false }
    image?.let { AiImageDialog(it) { image = null } }
}

@Composable
fun AiNotesSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { AiNotesStore(context) }
    SettingsContent(store, onDismiss)
}

private data class AiSettingsDisplay(val builtIn: Boolean, val endpoint: String, val hasKey: Boolean)

@Composable
private fun SettingsContent(store: AiNotesStore, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var original by remember { mutableStateOf<AiSettingsDisplay?>(null) }
    var builtIn by remember { mutableStateOf(true) }
    var endpoint by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    // Never put credentials into a saveable Bundle or show a previously stored key.
    var key by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf<AiUsageStatus?>(null) }
    var working by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<AiFeedback?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(store, refresh) {
        try {
            val (settings, quota) = withContext(Dispatchers.IO) { store.settings() to store.usageStatus() }
            builtIn = settings.builtIn
            original = AiSettingsDisplay(settings.builtIn, settings.endpoint, settings.apiKey.isNotBlank())
            endpoint = settings.endpoint
            model = settings.model
            usage = quota
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            feedback = AiFeedback("读取 AI 设置失败。", true)
        }
    }

    fun save() {
        if (original == null) return
        if (builtIn) {
            // 切回内置 AI 后使用服务授权。
            working = true
            feedback = null
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { store.saveSettings(AiModelSettings(builtIn = true)) }
                    key = ""
                    onDismiss()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    feedback = AiFeedback("无法保存设置，请重试。", true)
                } finally {
                    working = false
                }
            }
            return
        }
        val previous = original ?: return
        val destination = endpoint.trim().trimEnd('/')
        val chosenModel = model.trim()
        val replacement = key.trim()
        if (destination.isBlank() || chosenModel.isBlank()) {
            feedback = AiFeedback("请填写接口地址和模型 ID。", true)
            return
        }
        if (!previous.builtIn && destination != previous.endpoint.trimEnd('/') && previous.hasKey && replacement.isBlank()) {
            feedback = AiFeedback("更换接口时，请重新输入该服务的 Key，或先清除旧配置。", true)
            return
        }
        working = true
        feedback = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val apiKey = replacement.ifBlank {
                        val current = store.settings()
                        if (current.builtIn) throw AiNotesException("请填写你自己的 API Key。")
                        if (current.endpoint.trimEnd('/') != destination && current.apiKey.isNotBlank()) {
                            throw AiNotesException("保存位置已更改，请重新输入该服务的 Key。")
                        }
                        current.apiKey
                    }
                    store.saveSettings(AiModelSettings(destination, chosenModel, apiKey, builtIn = false))
                }
                key = ""
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiNotesException) {
                feedback = AiFeedback(e.message ?: "保存失败。", true)
            } catch (_: Exception) {
                feedback = AiFeedback("无法安全保存设置，请重试。", true)
            } finally {
                working = false
            }
        }
    }

    AiPanel(onDismiss, blockDismiss = working, secure = true) {
        AiHeader("AI 连接设置", onDismiss, !working)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("AI 服务", style = MaterialTheme.typography.titleSmall, color = C.t1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { builtIn = true }, enabled = original != null && !working,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (builtIn) C.block else C.line,
                        contentColor = if (builtIn) C.onBlock else C.t1)) {
                    Text("内置 AI")
                }
                Button(onClick = { builtIn = false }, enabled = original != null && !working,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (!builtIn) C.block else C.line,
                        contentColor = if (!builtIn) C.onBlock else C.t1)) {
                    Text("自定义")
                }
            }
            if (builtIn) {
                Text(if (com.bililite.core.BackendApi.isAuthed(ctx)) "已配置服务授权" else "当前没有服务授权",
                    style = MaterialTheme.typography.bodyMedium, color = C.t1)
                Text("内置 AI 使用服务授权及积分。字幕、对话和所选画面会随请求发送；可在上方切换至自定义服务。",
                    style = MaterialTheme.typography.bodySmall, color = C.t2)
            } else {
                TeakTextField(value = endpoint, onValueChange = { endpoint = it.take(500) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("API 地址（HTTPS）") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), enabled = original != null && !working)
                TeakTextField(value = model, onValueChange = { model = it.take(200) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("模型 ID") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii), enabled = original != null && !working)
                TeakTextField(value = key, onValueChange = { key = it.take(500) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("API Key") }, singleLine = true,
                    placeholder = { Text(if (original?.hasKey == true) "已配置，留空保持不变" else "请输入自己的 Key") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    enabled = original != null && !working, trailingIcon = {
                        IconButton(onClick = { visible = !visible }, enabled = key.isNotBlank() && !working) {
                            Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (visible) "隐藏新密钥" else "显示新密钥", tint = C.t2)
                        }
                    })
                Text("密钥加密保存在本机，仅发往你设置的地址。字幕、对话和所选画面会随请求发送。分析画面时请选择支持图片的模型。",
                    style = MaterialTheme.typography.bodySmall, color = C.t2)
            }
            HorizontalDivider(color = C.line)
            usage?.let { quota ->
                // v2.2: 旧 300,000 token 月度上限已废除，计费改由云端积分体系接管
                Text("${quota.month} · 用量统计", style = MaterialTheme.typography.titleSmall, color = C.t1)
                Text("本月已用 ${quota.usedTokens} token · 计费以云端 AI 积分为准（详见「我的 → AI 积分」）",
                    style = MaterialTheme.typography.bodyMedium, color = C.t2)
            }
            AiStatus(feedback)
            if (original == null && feedback?.error == true) TextButton(onClick = { feedback = null; refresh++ }) { Text("重试") }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { confirmClear = true }, enabled = original != null && !working) { Text("清除连接配置") }
            Spacer(Modifier.weight(1f))
            Button(onClick = ::save, enabled = original != null && !working,
                colors = ButtonDefaults.buttonColors(containerColor = C.block, contentColor = C.onBlock)) {
                Text(if (working) "正在处理…" else "保存")
            }
        }
    }
    if (confirmClear) TeakDialog(onDismissRequest = { confirmClear = false }, title = { Text("清除 AI 连接设置？") },
        text = { Text("将删除本机自定义密钥并切换到内置 AI。已有笔记和本月用量会保留。") },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                working = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { store.clearSettings() }
                        key = ""
                        visible = false
                        original = null
                        refresh++
                        feedback = AiFeedback("已清除 AI 连接设置。")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        feedback = AiFeedback("清除失败，请重试。", true)
                    } finally {
                        working = false
                    }
                }
            }) { Text("清除") }
        })
}

/**
 * v2.9.0: 思考过程区块。
 *
 * 现代推理模型的使用习惯：思考时逐字显示给用户看；正文一出现立刻折叠成一行
 * 「思考过程 · N 字」，想看的人点一下再展开。失败时同样保留，方便判断模型卡在哪。
 */
@Composable
private fun ThinkingBlock(
    text: String,
    live: Boolean,
    collapseSignal: Boolean = false,
) {
    // manual == null 时跟随自动状态：思考中展开，正文开始/结束后折叠。
    var manual by remember { mutableStateOf<Boolean?>(null) }
    val expanded = manual ?: (live && !collapseSignal)
    val scroll = rememberScrollState()
    LaunchedEffect(text.length, expanded) {
        if (live && expanded) scroll.scrollTo(scroll.maxValue)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            color = C.card.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, C.line),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(
                    Modifier.fillMaxWidth().teakClickable { manual = !expanded },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (live && !collapseSignal) "正在思考…" else "思考过程",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (live && !collapseSignal) C.brand else C.t2,
                    )
                    Text("· ${text.length} 字", style = MaterialTheme.typography.labelSmall, color = C.t3)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (expanded) "收起" else "展开",
                        style = MaterialTheme.typography.labelSmall,
                        color = C.brand,
                    )
                }
                if (expanded) {
                    Text(
                        text,
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(max = if (live) 168.dp else 320.dp)
                            .verticalScroll(scroll)
                            .padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = C.t2,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}

/**
 * v1.0.0: 流式输出气泡。
 *
 * 生成过程中用纯文本渲染：每来一段就重排一次 Markdown / 重建 WebView 会闪白、丢滚动位置，
 * 纯文本既流畅又能让人看清"文字正在长出来"。结束后整段交给 [ConversationMessage] 正式排版。
 */
@Composable
private fun StreamingBubble(text: String, summary: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (summary) "AI 总结" else "AI 回答",
                style = MaterialTheme.typography.labelMedium, color = C.t2)
            Text("· 正在生成", style = MaterialTheme.typography.labelMedium, color = C.brand)
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = C.card,
            border = BorderStroke(1.dp, C.brandLine)) {
            Text(
                plainStreamText(text) + "▍",
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = C.t1,
                lineHeight = 24.sp,
            )
        }
    }
}

/**
 * v2.6.0: 生成中断后的半成品。
 * 以前失败会把 streamingText 清空，用户只看到一句红色报错，像是什么都没发生；
 * 现在把已经写出来的部分留在对话里，并明确标注「没有保存」。
 */
@Composable
private fun PartialBubble(text: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("AI 回答", style = MaterialTheme.typography.labelMedium, color = C.t2)
            Text("· 未完成", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = C.card,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))) {
            Text(
                plainStreamText(text),
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = C.t1,
                lineHeight = 24.sp,
            )
        }
        Text("生成中断，这段内容没有保存。重新发送可继续。",
            style = MaterialTheme.typography.labelSmall, color = C.t2,
            modifier = Modifier.padding(start = 2.dp, top = 4.dp))
    }
}

/** 流式阶段只做最小清理，避免把 `##`、`**` 这类标记原样露出来；正式渲染仍走 Markdown。 */private fun plainStreamText(raw: String): String {
    if (raw.isEmpty()) return ""
    return raw.split('\n').joinToString("\n") { line ->
        val trimmed = line.trimStart()
        val cleaned = when {
            trimmed.startsWith("```") -> ""
            trimmed.startsWith("#") -> trimmed.trimStart('#').trimStart()
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") ->
                "· " + trimmed.substring(2)
            trimmed.startsWith("> ") -> trimmed.substring(2)
            else -> line
        }
        cleaned.replace("**", "").replace("__", "").replace("`", "")
    }.trimStart('\n')
}

@Composable
private fun ConversationMessage(
    message: AiChatMessage,
    frames: List<AiFrame>,
    store: AiNotesStore,
    onSeek: ((Long) -> Unit)?,
    onImage: (AiImagePreview) -> Unit,
    onFollowUp: () -> Unit,
    enabled: Boolean,
) {
    val assistant = message.role == AiRole.ASSISTANT
    // v3.5.2: ChatGPT 同款气泡——用户消息右侧浅色圆角气泡，助手回复无边框直接排版
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = if (assistant) 8.dp else 6.dp),
        horizontalAlignment = if (assistant) Alignment.Start else Alignment.End) {
        if (assistant) {
            val tag = when (message.kind) {
                AiMessageKind.SUMMARY -> "AI 总结"
                else -> "AI 助手"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tag, style = MaterialTheme.typography.labelMedium, color = C.t2)
                message.timestampMs?.let { position ->
                    if (onSeek != null) {
                        TextButton(onClick = { onSeek(position) }, enabled = enabled) { Text(aiTimestamp(position)) }
                    } else Text(aiTimestamp(position), style = MaterialTheme.typography.labelMedium, color = C.t2)
                }
            }
        } else {
            message.timestampMs?.let { position ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("你", style = MaterialTheme.typography.labelMedium, color = C.t2)
                    if (onSeek != null) {
                        TextButton(onClick = { onSeek(position) }, enabled = enabled) { Text(aiTimestamp(position)) }
                    } else Text(aiTimestamp(position), style = MaterialTheme.typography.labelMedium, color = C.t2)
                }
            }
        }
        if (assistant) {
            Column(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // v0.6.1: 对话内容走 MarkdownView 渲染（标题/列表/LaTeX 公式），不再显示原始源码。
                MarkdownView(message.content, Modifier.fillMaxWidth(), autoHeight = true, onSeek = onSeek)
                if (message.kind != AiMessageKind.SUMMARY) {
                    message.frameIds.distinct().forEach { frameId ->
                        frames.firstOrNull { it.id == frameId }?.let { frame ->
                            SavedFrame(store, frame, Modifier.fillMaxWidth().height(128.dp), onImage)
                        }
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(.86f),
                shape = RoundedCornerShape(18.dp),
                color = C.brand.copy(alpha = 0.14f),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MarkdownView(message.content, Modifier.fillMaxWidth(), autoHeight = true, onSeek = onSeek)
                    if (message.kind != AiMessageKind.SUMMARY) {
                        message.frameIds.distinct().forEach { frameId ->
                            frames.firstOrNull { it.id == frameId }?.let { frame ->
                                SavedFrame(store, frame, Modifier.fillMaxWidth().height(128.dp), onImage)
                            }
                        }
                    }
                }
            }
        }
        if (assistant) TextButton(onClick = onFollowUp, enabled = enabled) { Text("继续追问") }
    }
}

private data class AiImagePreview(val bitmap: Bitmap, val label: String)

@Composable
private fun SavedFrame(store: AiNotesStore, frame: AiFrame, modifier: Modifier, onImage: (AiImagePreview) -> Unit) {
    val bitmap by produceState<Bitmap?>(null, store, frame.id) {
        value = withContext(Dispatchers.IO) {
            try {
                store.loadFrameBitmap(frame.id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
    val label = frame.timestampMs?.let { "${aiTimestamp(it)} 的已保存画面" } ?: "已保存画面"
    val value = bitmap
    // v1.2.0 fix: 加载失败/已回收时整块不渲染（原来渲染灰块占位，造成大块空白）
    if (value != null && !value.isRecycled) {
        FrameImage(value, label, modifier) { onImage(AiImagePreview(value, label)) }
    }
}

@Composable
private fun FrameImage(bitmap: Bitmap, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(8.dp), color = C.soft, modifier = modifier) {
        if (!bitmap.isRecycled) Image(remember(bitmap) { bitmap.asImageBitmap() }, label,
            Modifier.fillMaxSize().clickable(onClickLabel = "查看配图", onClick = onClick), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun AiImageDialog(image: AiImagePreview, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(14.dp), color = C.card,
            modifier = Modifier.padding(12.dp).widthIn(max = 900.dp).fillMaxWidth()) {
            Column {
                AiHeader(image.label, onDismiss, true)
                if (!image.bitmap.isRecycled) Image(remember(image.bitmap) { image.bitmap.asImageBitmap() },
                    contentDescription = image.label, modifier = Modifier.fillMaxWidth().fillMaxHeight(.75f),
                    contentScale = ContentScale.Fit)
            }
        }
    }
}

internal data class AiExportAction(val busy: Boolean, val launch: (AiThread) -> Unit)
internal data class AiFeedback(val message: String, val error: Boolean = false)

@Composable
internal fun rememberAiExport(store: AiNotesStore, feedback: (AiFeedback) -> Unit): AiExportAction {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    // Only identifiers enter saveable state, so Android can restore an interrupted document picker.
    var threadId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = threadId
        threadId = null
        if (uri != null && id != null) {
            writing = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val note = store.export(id)
                        val out = context.contentResolver.openOutputStream(uri, "wt")
                            ?: error("Document provider did not open the ZIP")
                        out.use { raw ->
                            ZipOutputStream(raw).use { zip ->
                                fun add(path: String, bytes: ByteArray) {
                                    zip.putNextEntry(ZipEntry(path))
                                    zip.write(bytes)
                                    zip.closeEntry()
                                }
                                add("note.md", note.markdown.toByteArray(Charsets.UTF_8))
                                add("note.tex", note.latex.toByteArray(Charsets.UTF_8))
                                note.images.forEach { file ->
                                    require(file.name.matches(Regex("frames/[A-Za-z0-9_.-]+\\.jpg")))
                                    add(file.name, file.bytes)
                                }
                            }
                        }
                    }
                    feedback(AiFeedback("已导出 Markdown、LaTeX 和配图。"))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    feedback(AiFeedback("ZIP 导出失败。若已创建不完整文件，请删除后重试。", true))
                } finally {
                    writing = false
                }
            }
        }
    }
    return AiExportAction(writing || threadId != null) { thread ->
        if (!writing && threadId == null) {
            threadId = thread.threadId
            val title = thread.title.replace(Regex("[\\p{Cntrl}\\\\/:*?\"<>|]"), "_").trim().take(55)
            try {
                launcher.launch("${title.ifBlank { "BiliLite-AI-note" }}.zip")
            } catch (_: Exception) {
                threadId = null
                feedback(AiFeedback("无法打开 Android 文件选择器。", true))
            }
        }
    }
}

@Composable
// ============================================================================
// v2.1.2: 现代化模型选择列表（圆形渐变图标 + 名称 + 标签徽章 + 倍率）
// 模型数据全部来自后端 /api/config/scenes，代码内不写死任何厂商/模型名称
// ============================================================================

/** 按名称散列一组渐变色作圆形图标底色，任何模型名都有一致的现代感图标 */
internal fun modelIconBrush(name: String): Brush {
    val hues = floatArrayOf(258f, 220f, 330f, 20f, 170f, 280f, 140f, 30f)
    val h = hues[(name.hashCode() and 0x7fffffff) % hues.size]
    val c1 = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, 0.52f, 0.92f)))
    val c2 = Color(android.graphics.Color.HSVToColor(floatArrayOf((h + 35f) % 360f, 0.62f, 0.72f)))
    return Brush.linearGradient(listOf(c1, c2))
}

@Composable
internal fun ModelPickerDialog(
    models: org.json.JSONArray?,
    currentId: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
    /** v3.7.0: 额度快照。传了就显示额度区（ZCode 样式：选择器顶部先看额度，再选模型）。 */
    quota: com.bililite.core.UserQuota? = null,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp), color = C.card,
            border = BorderStroke(1.dp, C.line),
            modifier = Modifier.widthIn(min = 300.dp, max = 420.dp).fillMaxWidth()
        ) {
            // v2.4.1: 模型多时列表会超出屏幕，这里限高并允许滚动
            Column(
                Modifier.padding(vertical = 14.dp)
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (quota != null) {
                    QuotaHeader(quota)
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = C.line.copy(alpha = 0.6f))
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    "模型", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = C.t3,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                ModelRow(
                    title = "默认模型", subtitle = "跟随后端配置", label = null, multiplierText = null,
                    selected = currentId == null, isDefault = true, onClick = { onPick(null) }
                )
                models?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("id")
                        if (id.isBlank()) continue
                        val name = o.optString("name", id)
                        val label = o.optString("label", "").takeIf { it.isNotBlank() }
                        val mult = o.optDouble("multiplier", 1.0)
                        ModelRow(
                            title = name, subtitle = null, label = label,
                            multiplierText = String.format(java.util.Locale.US, "%.2fx", mult),
                            selected = currentId == id, isDefault = false,
                            onClick = { onPick(id) },
                            brandHint = id
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/**
 * v3.7.0: 模型选择器顶部的额度区。
 *
 * 重新设计的理由：旧版是「两行文字 + 两根进度条」，信息密度低且占掉整块对话区。
 * 现在改成 ZCode 那种「先看还剩多少，再选模型」的紧凑卡片：
 *   · 左上：剩余积分大数字（用户真正关心的是「我还能用多少」，不是「已用多少」）
 *   · 右上：档位胶囊
 *   · 下方：两条细进度条，条上直接标窗口名，条尾标「已用/总额」
 */
@Composable
private fun QuotaHeader(quota: com.bililite.core.UserQuota) {
    val remain5 = (quota.fiveHour - quota.fiveHourUsed).coerceAtLeast(0.0)
    val remainW = (quota.week - quota.weekUsed).coerceAtLeast(0.0)
    // 剩余占比低的用红/橙提醒，够用时用品牌色
    val low5 = quota.fiveHour > 0 && remain5 / quota.fiveHour < 0.12
    val lowW = quota.week > 0 && remainW / quota.week < 0.12
    val warn = Color(0xFFE5484D)
    val tierColor = when (quota.tier.trim().lowercase()) {
        "pro" -> Color(0xFFFFB340)
        "plus" -> Color(0xFF7A5AF8)
        else -> Color(0xFF8A8F98)
    }
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("剩余积分", fontSize = 11.sp, color = C.t3)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "%.1f".format(remainW),
                        fontSize = 26.sp, fontWeight = FontWeight.Bold, color = C.t1,
                        lineHeight = 28.sp
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("本周可用", fontSize = 11.sp, color = C.t3,
                        modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            Text(
                when (quota.tier.trim().lowercase()) {
                    "pro" -> "Pro"; "plus" -> "Plus"; else -> "Free"
                },
                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(tierColor)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        QuotaMeter(
            label = "5 小时窗口",
            used = quota.fiveHourUsed, limit = quota.fiveHour,
            frac = quota.fiveHourFrac, color = if (low5) warn else AiBlue
        )
        Spacer(Modifier.height(9.dp))
        QuotaMeter(
            label = "本周",
            used = quota.weekUsed, limit = quota.week,
            frac = quota.weekFrac, color = if (lowW) warn else AiBlue
        )
    }
}

/** 一条额度进度：左标窗口名，右标「已用 / 总额」，下压一根 5dp 圆角条。 */
@Composable
private fun QuotaMeter(label: String, used: Double, limit: Double, frac: Float, color: Color) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 11.sp, color = C.t2, modifier = Modifier.weight(1f))
            Text(
                "%.2f / %.0f".format(used, limit),
                fontSize = 11.sp, color = C.t3, fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier.fillMaxWidth().height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(C.line.copy(alpha = 0.7f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac.coerceAtLeast(if (frac > 0f) 0.02f else 0f))
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
    }
}

@Composable
internal fun ModelRow(
    title: String,
    subtitle: String?,
    label: String?,
    multiplierText: String?,
    selected: Boolean,
    isDefault: Boolean,
    onClick: () -> Unit,
    /** v2.4.1: 模型 id —— 名称看不出来时（如 "glm-4-plus"），靠 id 一起参与品牌识别 */
    brandHint: String? = null,
) {
    // 品牌识别：id / 名称 / 副标题任一处命中关键词即可，不区分大小写
    val brand = if (isDefault) null else AiBrands.detect(brandHint, title, subtitle)
    Row(
        Modifier.fillMaxWidth().teakClickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // v2.4.1: 默认项=浅底星标；模型项=品牌徽标（认不出才回落「首字母 + 散列渐变」）
        if (isDefault) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(C.t1.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Star, contentDescription = null, tint = C.t2, modifier = Modifier.size(20.dp))
            }
        } else {
            AiBrandBadge(brand = brand, name = title, size = 40.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.t1,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                if (label != null) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF5A9CFF).copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(label, fontSize = 11.sp, color = Color(0xFF5A9CFF), maxLines = 1)
                    }
                }
            }
            // 有厂商信息时显示厂商（比单看模型名更容易分辨是哪家）；否则退回后端给的副标题
            val sub = subtitle ?: brand?.vendor
            if (sub != null) {
                Text(sub, fontSize = 12.sp, color = C.t2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (multiplierText != null) {
            Spacer(Modifier.width(10.dp))
            Text(multiplierText, fontSize = 13.sp, color = C.t2)
        }
        if (selected) {
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Default.Check, contentDescription = "已选", tint = C.t1)
        }
    }
}

/** v2.6.0: 浮岛可调外观，交给内容区（标题栏菜单）使用。 */
internal class AiIslandState(
    val alpha: Float,
    val setAlpha: (Float) -> Unit,
    /** v3.3.0: 岛体整体缩放，0.85 紧凑 ~ 1.20 宽大 */
    val scale: Float,
    val setScale: (Float) -> Unit,
    /** 侧滑收起（不是关闭）——生成过程继续，点边缘拉手回来 */
    val collapse: () -> Unit,
    val resetPosition: () -> Unit,
)

// v3.3.0: AI 岛的「现代蓝」。只用在 AI 相关的强调上，不污染品牌粉。
internal val AiBlue = Color(0xFF2F6BFF)
internal val AiBlueSoft = Color(0xFF4D7CFE)
internal val AiViolet = Color(0xFF7C6BFF)
internal val AiBlueGradient = Brush.linearGradient(listOf(AiBlue, AiViolet))

@Composable
private fun AiPanel(
    onDismiss: () -> Unit,
    blockDismiss: Boolean,
    secure: Boolean = false,
    inline: Boolean = false,
    content: @Composable ColumnScope.(AiIslandState) -> Unit,
) {
    if (inline) {
        // 内联浮层没有独立窗口，返回键要自己接。
        androidx.activity.compose.BackHandler(enabled = !blockDismiss) { onDismiss() }
        IslandBody(onDismiss, blockDismiss, content)
        return
    }
    Dialog(onDismissRequest = { if (!blockDismiss) onDismiss() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, dismissOnClickOutside = false,
        dismissOnBackPress = !blockDismiss,
        securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
    )) {
        val view = androidx.compose.ui.platform.LocalView.current
        LaunchedEffect(view) {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
        }
        IslandBody(onDismiss, blockDismiss, content)
    }
}

/**
 * v2.6.0: AI 浮岛本体。
 *
 * 交互全部做成「看得见的把手」，不需要说明文字：
 *  · 顶部横条 —— 按住拖动整个岛，松手记住位置；
 *  · 左右滑动岛体 —— 岛滑出屏幕只剩边缘一枚拉手，点一下或往回拨就回来（不会打断正在生成的内容）；
 *  · 底部横条 —— 往上推关闭；
 *  · 标题栏「⋮」—— 实心 / 半透明 / 更透，以及回到屏幕中间。
 */
@Composable
private fun IslandBody(
    onDismiss: () -> Unit,
    blockDismiss: Boolean,
    content: @Composable ColumnScope.(AiIslandState) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("bililite_pref", android.content.Context.MODE_PRIVATE)
    }
    var offsetX by remember { mutableFloatStateOf(prefs.getFloat(K_ISLE_X, 0f)) }
    var offsetY by remember { mutableFloatStateOf(prefs.getFloat(K_ISLE_Y, 0f)) }
    var alpha by remember { mutableFloatStateOf(prefs.getFloat(K_ISLE_ALPHA, 1f).coerceIn(0.6f, 1f)) }
    var scale by remember { mutableFloatStateOf(prefs.getFloat(K_ISLE_SCALE, 1f).coerceIn(0.85f, 1.2f)) }
    var side by remember { mutableIntStateOf(0) }   // 0 在屏内 / -1 收在左边 / 1 收在右边
    var dragging by remember { mutableStateOf(false) }
    val state = remember(alpha, scale, side) {
        AiIslandState(
            alpha = alpha,
            setAlpha = { v ->
                alpha = v.coerceIn(0.6f, 1f)
                prefs.edit().putFloat(K_ISLE_ALPHA, alpha).apply()
            },
            scale = scale,
            setScale = { v ->
                scale = v.coerceIn(0.85f, 1.2f)
                prefs.edit().putFloat(K_ISLE_SCALE, scale).apply()
            },
            collapse = { side = 1 },
            resetPosition = {
                offsetX = 0f; offsetY = 0f
                prefs.edit().putFloat(K_ISLE_X, 0f).putFloat(K_ISLE_Y, 0f).apply()
            }
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val isleWpx = (constraints.maxWidth * 0.95f).coerceAtMost(with(density) { 640.dp.toPx() })
        val isleHpx = (constraints.maxHeight * 0.82f).coerceAtMost(with(density) { 720.dp.toPx() })
        val gap = with(density) { 8.dp.toPx() }
        val isleWDp = with(density) { isleWpx.toDp() }
        val isleHDp = with(density) { isleHpx.toDp() }
        val maxX = ((constraints.maxWidth - isleWpx) / 2f - gap).coerceAtLeast(0f)
        val maxY = ((constraints.maxHeight - isleHpx) / 2f - gap).coerceAtLeast(0f)
        val settledX = if (side == 0) offsetX.coerceIn(-maxX, maxX) else side * (maxX + isleWpx)
        val animX by animateFloatAsState(settledX, tween(if (dragging) 0 else com.bililite.ui.NeoMotion.DUR_MENU, easing = com.bililite.ui.NeoMotion.easeOut), label = "isleX")
        val animY by animateFloatAsState(offsetY.coerceIn(-maxY, maxY), tween(if (dragging) 0 else com.bililite.ui.NeoMotion.DUR_MENU, easing = com.bililite.ui.NeoMotion.easeOut), label = "isleY")

        com.bililite.core.glass.LiquidGlassPanel(
            shape = RoundedCornerShape(20.dp),
            style = com.bililite.core.glass.GlassStyle.sheet(20.dp),
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(animX.roundToInt(), animY.roundToInt()) }
                .graphicsLayer { this.alpha = alpha }
                .width(isleWDp * scale)
                .height(isleHDp * scale)
                .pointerInput(maxX) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (total > 110.dp.toPx()) side = 1
                            else if (total < -110.dp.toPx()) side = -1
                            total = 0f
                        },
                        onDragCancel = { total = 0f }
                    ) { _, amount -> total += amount }
                }
        ) {
            // 现代 AI 蓝：顶部一层极淡的蓝紫光，既点明这是 AI，又不影响读正文
            Box(
                Modifier.matchParentSize().clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(AiBlue.copy(alpha = 0.10f), AiViolet.copy(alpha = 0.03f),
                                Color.Transparent),
                            endY = 220f
                        )
                    )
            )
            Column {
                // 顶部把手：拖动整个岛
                Box(
                    Modifier.fillMaxWidth().height(24.dp)
                        .pointerInput(maxX, maxY) {
                            detectDragGestures(
                                onDragStart = { dragging = true },
                                onDragEnd = {
                                    dragging = false
                                    prefs.edit().putFloat(K_ISLE_X, offsetX).putFloat(K_ISLE_Y, offsetY).apply()
                                },
                                onDragCancel = { dragging = false },
                            ) { change, amount ->
                                change.consume()
                                offsetX = (offsetX + amount.x).coerceIn(-maxX, maxX)
                                offsetY = (offsetY + amount.y).coerceIn(-maxY, maxY)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(width = 40.dp, height = 4.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                        .background(C.t2.copy(alpha = 0.35f)))
                }
                Column(Modifier.weight(1f)) { content(state) }
                // 底部把手：上推关闭
                Box(
                    Modifier.fillMaxWidth().height(22.dp)
                        .pointerInput(blockDismiss) {
                            var total = 0f
                            detectVerticalDragGestures(
                                onDragStart = { total = 0f },
                                onDragEnd = {
                                    if (!blockDismiss && total < -56.dp.toPx()) onDismiss()
                                    total = 0f
                                },
                                onDragCancel = { total = 0f }
                            ) { _, amount -> total += amount }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(width = 40.dp, height = 4.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                        .background(C.t2.copy(alpha = 0.28f)))
                }
            }
        }

        // 收起后停在屏幕边缘的拉手：点一下或往回拨就展开
        if (side != 0) {
            val edgeShape = if (side < 0) RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
                            else RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)
            Box(
                Modifier
                    .align(if (side < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .size(width = 18.dp, height = 96.dp)
                    .clip(edgeShape)
                    .background(Brush.verticalGradient(listOf(AiBlue, AiViolet)))
                    .teakClickable { side = 0 }
                    .pointerInput(side) {
                        detectHorizontalDragGestures { _, amount ->
                            if (side < 0 && amount > 10f) side = 0
                            if (side > 0 && amount < -10f) side = 0
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (side < 0) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
                    contentDescription = "展开 AI 浮岛",
                    tint = Color.White, modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

private const val K_ISLE_X = "ai_isle_x"
private const val K_ISLE_Y = "ai_isle_y"
private const val K_ISLE_ALPHA = "ai_isle_alpha"
private const val K_ISLE_SCALE = "ai_isle_scale"

@Composable
private fun AiHeader(label: String, onDismiss: () -> Unit, closeEnabled: Boolean, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onDismiss, enabled = closeEnabled) {
            Icon(Icons.Default.Close, contentDescription = "关闭", tint = C.t1)
        }
        // v0.9.0: 品牌竖条——AI 面板的品牌签名
        Box(
            Modifier.width(3.dp).height(15.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                .background(AiBlueGradient)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f).padding(end = 2.dp), style = MaterialTheme.typography.titleMedium,
            color = C.t1, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
private fun AiStatus(feedback: AiFeedback?) {
    if (feedback == null) return
    Text(feedback.message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall,
        color = if (feedback.error) MaterialTheme.colorScheme.error else C.t2)
}

internal fun aiTimestamp(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0L) / 1_000L
    val minutes = (seconds / 60L) % 60L
    val hours = seconds / 3_600L
    val clock = "${minutes.toString().padStart(2, '0')}:${(seconds % 60L).toString().padStart(2, '0')}"
    return if (hours > 0L) "$hours:$clock" else clock
}

@Composable
internal fun aiDate(timeMs: Long): String = remember(timeMs) {
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timeMs))
}