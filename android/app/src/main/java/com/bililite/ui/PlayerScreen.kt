package com.bililite.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.Build
import android.view.TextureView
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.bililite.core.BiliApi
import com.bililite.core.C
import com.bililite.data.Bookmark
import com.bililite.data.Screenshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue
import com.bililite.core.TeakDialog
import com.bililite.core.teakClickable

/** 分P信息 */
data class PageInfo(val cid: Long, val part: String)

/** 沉浸式:隐藏状态栏+导航栏(API30+ 用 WindowInsetsController) */
private fun setImmersive(activity: Activity?, on: Boolean) {
    val a = activity ?: return
    try {
        val hideBars = on || a.resources.configuration.smallestScreenWidthDp < 600
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
            a.window.setDecorFitsSystemWindows(!hideBars)
            a.window.insetsController?.apply {
                if (hideBars) {
                    hide(bars)
                    systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    show(bars)
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val immersiveFlags = android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            @Suppress("DEPRECATION")
            val currentFlags = a.window.decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            a.window.decorView.systemUiVisibility = if (hideBars) currentFlags or immersiveFlags
            else currentFlags and immersiveFlags.inv()
        }
        a.requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_FULL_USER
    } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
}

private data class PageSelection(val cid: Long, val startMs: Long)
private data class PageSeek(val cid: Long, val positionMs: Long)

@Composable
fun PlayerScreen(
    ctx: Context, api: BiliApi,
    bvid: String, cid: Long, title: String,
    onBack: () -> Unit,
    resolveCid: (suspend (String) -> Long)? = null,
    upName: String = "",
    upFace: String = "",
    durationSec: Int = 0,
    playCount: Long = 0,
    pubdate: Long = 0,
    initialSec: Long = 0,
    onProgress: (Long, Long, Int) -> Unit = { _, _, _ -> },
    onFlush: (Long, Long, Int) -> Unit = { _, _, _ -> },
    bookmarks: List<Bookmark> = emptyList(),
    onAddBookmark: (String, String, Long, Int, String, Long) -> Unit = { _, _, _, _, _, _ -> },
    onRenameBookmark: (Long, String) -> Unit = { _, _ -> },
    onDeleteBookmark: (Long) -> Unit = {},
    relatedVideos: List<com.bililite.data.Video> = emptyList(),
    onPlayOther: (com.bililite.data.Video) -> Unit = {},
    playlist: List<com.bililite.data.Video> = emptyList(),
    onEnded: () -> Unit = {},
    localPath: String? = null,
    cachedPathResolver: ((Long) -> String?)? = null,
    onCache: ((Int, Long) -> Unit)? = null,
    caching: Boolean = false,
    cacheMsg: String = "",
    seasonName: String = "",
    seasonVideos: List<com.bililite.data.Video> = emptyList(),
    seasonSections: List<BiliViewModel.SeasonSection> = emptyList(),
    // v2.5：只有娱乐区块进入的视频才开放「全部弹幕」。
    // 学习视频只放 UP 主发的弹幕——教学视频里 UP 常用弹幕做补充说明，
    // 其余滚动弹幕对看课的人是干扰；评论仍然全量可看。
    funMode: Boolean = false,
    // v3.5.0: 视频页 UP 主主页入口 + AI 岛
    upId: String = "",
    onOpenUp: (String, String, String) -> Unit = { _, _, _ -> },
    islandState: AgentIslandState? = null,
    onIslandOpen: () -> Boolean = { true },
    // v2.8.0: 截图。screenshots 为当前视频的截图记录（截图分栏展示），
    // onAddScreenshot 在截图落盘后由播放器回调（外层负责入库），
    // onDeleteScreenshot 删除一条记录（外层负责删文件 + 数据库）。
    screenshots: List<Screenshot> = emptyList(),
    onAddScreenshot: suspend (Screenshot) -> Unit = {},
    onDeleteScreenshot: (Screenshot) -> Unit = {}
) {
    var pages by remember(bvid) { mutableStateOf(emptyList<PageInfo>()) }
    var selection by remember(bvid, cid, initialSec) { mutableStateOf(PageSelection(cid, initialSec * 1000)) }
    var seekRequest by remember(bvid) { mutableStateOf<PageSeek?>(null) }
    val curCid = selection.cid
    val explicitPath = localPath?.takeIf { curCid == cid }
    val effectivePath = explicitPath ?: cachedPathResolver?.invoke(curCid)
    var retryCid by remember(bvid) { mutableIntStateOf(0) }
    var cidError by remember(bvid) { mutableStateOf("") }
    var desc by remember(bvid) { mutableStateOf("") }
    var fullscreen by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var resetZoomTrigger by remember { mutableIntStateOf(0) }
    var toast by remember(bvid) { mutableStateOf("") }
    var aiDialogLaunch by remember(bvid) { mutableStateOf<com.bililite.ainotes.AiNotesLaunch?>(null) }
    // v3.0.0: BiliLearn 学习页（教材精编笔记 / 自测 / 脑图 / 复盘 / 答疑）
    var learnOpen by remember(bvid) { mutableStateOf(false) }
    // v3.5.2: AI 岛点击 → 一键总结当前视频（不再跳 Agent 找课）
    var learnSummaryReq by remember(bvid) { mutableIntStateOf(0) }
    var learnTranscript by remember(bvid) { mutableStateOf("") }
    val pref = remember(ctx) { ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE) }
    var autoNext by remember { mutableStateOf(pref.getBoolean("auto_next", true)) }
    var panelTab by remember(bvid) { mutableStateOf<PlayerPanelTab?>(null) }
    var activeSection by remember(bvid) { mutableIntStateOf(-1) }
    val curBookmarks = remember(bvid, bookmarks) { bookmarks.filter { it.bvid == bvid } }
    // v2.8.0: 当前视频的截图（新截图落库后由 VM 刷新列表）
    val curScreenshots = remember(bvid, screenshots) { screenshots.filter { it.bvid == bvid } }
    val activity = LocalContext.current as? Activity

    fun selectPage(nextCid: Long, timeMs: Long? = null) {
        if (nextCid != curCid) {
            seekRequest = null
            selection = PageSelection(nextCid, timeMs ?: 0L)
        } else if (timeMs != null) {
            seekRequest = PageSeek(nextCid, timeMs)
        }
    }

    LaunchedEffect(toast) {
        if (toast.isNotEmpty()) { delay(1500); toast = "" }
    }
    // v2.5: 评论按 aid、UP 主弹幕按 mid 匹配，打开视频时一次请求拿全（详情页本来就要请求一次）
    var videoAid by remember(bvid) { mutableLongStateOf(0L) }
    var upMid by remember(bvid) { mutableStateOf(upId) }
    val ownerMid = upMid.ifBlank { upId }
    LaunchedEffect(api, bvid) {
        try {
            val data = withContext(Dispatchers.IO) { api.videoView(bvid) }.optJSONObject("data")
            desc = data?.optString("desc").orEmpty()
            videoAid = data?.optLong("aid", 0L) ?: 0L
            upMid = data?.optJSONObject("owner")?.optString("mid", "").orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { }
    }
    LaunchedEffect(api, bvid, retryCid) {
        cidError = ""
        try {
            val arr = withContext(Dispatchers.IO) { api.pagelist(bvid) }
            pages = (0 until arr.length()).mapNotNull { i ->
                val page = arr.optJSONObject(i) ?: return@mapNotNull null
                val pageCid = page.optLong("cid", 0L)
                if (pageCid > 0L) PageInfo(pageCid, page.optString("part", "P${i + 1}")) else null
            }.distinctBy { it.cid }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            com.bililite.core.BiliLog.w("Player", "解析分P失败 bvid=$bvid: ${e.message}")
        }
        if (selection.cid == 0L && localPath == null) {
            val resolved = pages.firstOrNull()?.cid ?: try {
                resolveCid?.invoke(bvid) ?: 0L
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { 0L }
            if (resolved > 0L) selection = selection.copy(cid = resolved)
            else cidError = "无法解析视频分集编号（CID）\n请检查网络后重试"
        }
    }

    // v2.5: 视频页进出场动画。
    // 参考澎湃 OS 的视频小窗→全屏：不是线性缩放，而是「起步快、收尾慢」的缓动，
    // 同时带圆角由 26dp 收到 0——观感上是卡片"展开"成页面，而不是新页面硬切上来。
    var closing by remember { mutableStateOf(false) }
    val openAnim = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        // v3.1.0：进场时长/曲线收敛到 NeoMotion（skills：页面进场 ease-out、≤500ms）
        openAnim.animateTo(1f, androidx.compose.animation.core.tween(
            durationMillis = NeoMotion.DUR_PAGE,
            easing = NeoMotion.easeOut
        ))
    }
    LaunchedEffect(closing) {
        if (closing) {
            openAnim.animateTo(0f, androidx.compose.animation.core.tween(
                durationMillis = NeoMotion.DUR_EXIT,
                easing = NeoMotion.easeOut
            ))
            onBack()
        }
    }

    fun handleBack() {
        when {
            zoomed -> { resetZoomTrigger++; zoomed = false }
            fullscreen -> fullscreen = false
            else -> if (!closing) closing = true
        }
    }
    BackHandler { handleBack() }
    if (fullscreen) {
        DisposableEffect(activity) {
            setImmersive(activity, true)
            onDispose { setImmersive(activity, false) }
        }
    }

    // movableContent 只绑定播放器实例，读取更新后的 CID、回调、全屏状态与操作参数。
    val playerContent = rememberUpdatedState<@Composable () -> Unit>({
        Player(api, bvid, curCid, title,
            activity = activity,
            onOpenAi = { aiDialogLaunch = it },
            onToggleFullscreen = { if (fullscreen) handleBack() else fullscreen = true },
            fullscreen = fullscreen,
            modifier = Modifier.fillMaxSize(),
            startMs = selection.startMs,
            videoDurSec = durationSec,
            onProgress = onProgress,
            onFlush = onFlush,
            onEndedSignal = { endedCid ->
                if (autoNext && endedCid == curCid) {
                    val index = pages.indexOfFirst { it.cid == endedCid }
                    val next = if (index >= 0) pages.getOrNull(index + 1) else null
                    if (next != null) selectPage(next.cid) else onEnded()
                }
            },
            onAddBookmark = { atMs, actualCid ->
                val index = pages.indexOfFirst { it.cid == actualCid }.coerceAtLeast(0)
                onAddBookmark(bvid, title, actualCid, index, pages.getOrNull(index)?.part.orEmpty(), atMs / 1000)
                toast = "已记录书签时间点"
            },
            seekRequest = seekRequest,
            onSeekConsumed = { seekRequest = null },
            onZoomChanged = { zoomed = it },
            resetZoomTrigger = resetZoomTrigger,
            localPath = effectivePath,
            requireLocalFile = explicitPath != null,
            onCache = onCache,
            caching = caching,
            cacheMsg = cacheMsg,
            cidError = cidError,
            onRetryCid = { retryCid++ },
            // v2.8.0: 截图——图片落盘与入库在 Player 内完成后回调（外层 toast 反馈）
            onCapture = { bmp, actualCid, timeSec ->
                val idx = pages.indexOfFirst { it.cid == actualCid }
                val rec = withContext(Dispatchers.IO) {
                    ScreenshotStore.save(ctx, bmp, bvid, title, actualCid,
                        idx.coerceAtLeast(0), pages.getOrNull(idx)?.part.orEmpty(), timeSec)
                }
                onAddScreenshot(rec)
                rec.albumSaved
            },
            // v3.0.0: 打开 BiliLearn 学习页
            onOpenLearn = { transcript -> learnTranscript = transcript; learnOpen = true },
            upMid = upMid,
            funMode = funMode,
            summaryTrigger = learnSummaryReq)
    })
    val movablePlayer = remember(bvid) { movableContentOf { playerContent.value() } }
    val seasons = seasonVideos.ifEmpty { playlist }
    val selectedPage = pages.indexOfFirst { it.cid == curCid }
    val sourceLabel = when {
        effectivePath != null && pages.size > 1 && selectedPage >= 0 -> "离线 · P${selectedPage + 1}/${pages.size}"
        effectivePath != null -> "离线播放"
        pages.size > 1 && selectedPage >= 0 -> "P${selectedPage + 1}/${pages.size}"
        else -> null
    }
    val details: @Composable (Modifier) -> Unit = { panelModifier ->
        InfoPanel(modifier = panelModifier, title = title, desc = desc, upName = upName, upFace = upFace,
            pubdate = pubdate, playCount = playCount, pages = pages, curCid = curCid,
            bookmarks = curBookmarks, relatedVideos = relatedVideos, seasonName = seasonName,
            seasonVideos = seasons, seasonSections = seasonSections, bvid = bvid,
            selectedTab = panelTab, onSelectTab = { panelTab = it },
            activeSection = activeSection, onSelectSection = { activeSection = it },
            autoNext = autoNext, onAutoNext = {
                autoNext = it
                pref.edit().putBoolean("auto_next", it).apply()
            },
            onCopyLink = { link ->
                val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("BiliLite", link))
                toast = "链接已复制"
            },
            onShare = { text ->
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                }
                try { activity?.startActivity(android.content.Intent.createChooser(send, "分享视频")) }
                catch (_: Exception) { toast = "没有可分享的应用" }
            },
            onSelectPage = { selectPage(it) },
            onBookmarkClick = { bookmark ->
                val targetCid = bookmark.cid.takeIf { it > 0L }
                    ?: pages.getOrNull(bookmark.pageIndex)?.cid ?: curCid
                selectPage(targetCid, bookmark.timeSec * 1000L)
            },
            onRename = onRenameBookmark, onDelete = onDeleteBookmark, onPlayOther = onPlayOther,
            // v2.8.0: 截图分栏（删除走外层回调，由 VM 统一处理文件与数据库）
            screenshots = curScreenshots,
            onDeleteScreenshot = onDeleteScreenshot,
            onScreenshotSeek = { shot ->
                val target = shot.cid.takeIf { it > 0L } ?: pages.getOrNull(shot.pageIndex)?.cid
                if (target != null) selectPage(target, shot.timeSec * 1000L)
            },
            // v2.5: 弹幕 / 评论
            api = api, videoAid = videoAid, danmakuCid = curCid, upMid = upMid,
            funMode = funMode, durationSec = durationSec,
            onOpenUp = { if (ownerMid.isNotBlank()) onOpenUp(ownerMid, upName, upFace) },
            onSeekTo = { sec -> if (curCid > 0L) selectPage(curCid, sec * 1000L) })
    }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                val p = openAnim.value
                scaleX = 0.94f + 0.06f * p
                scaleY = 0.94f + 0.06f * p
                alpha = p
                shape = RoundedCornerShape(((1f - p) * 26f).dp)
                clip = p < 0.999f
            }
            .background(C.bg)
    ) {
        // v3.5.0: 视频区包在玻璃宿主里；AI 岛与 AiNotes 面板放进 overlay，
        // 与采样层是兄弟节点，既能拿到真实背景（TextureView 可被 RenderNode 捕获），
        // 又不会把玻璃面板自己录进背景层造成黑块/递归。
        com.bililite.core.glass.LiquidGlassHost(
            Modifier.fillMaxSize(),
            active = com.bililite.core.BiliTheme.liquidGlass &&
                (islandState != null || aiDialogLaunch != null),
            overlay = {
                if (islandState != null && !learnOpen) {
                    AgentIslandOverlay(
                        state = islandState,
                        onOpenAgent = { if (onIslandOpen()) learnSummaryReq++ },
                    )
                }
                aiDialogLaunch?.let { launch ->
                    // v2.6.0: 内联浮岛——不再用 Dialog 独占窗口，岛外还能正常点播放/暂停。
                    com.bililite.ainotes.AiNotesDialog(launch = launch,
                        onDismiss = { aiDialogLaunch = null },
                        onSeek = { seekRequest = PageSeek(curCid, it) },
                        inline = true)
                }
                if (learnOpen) {
                    com.bililite.learn.LearnStudyScreen(
                        bvid = bvid, cid = curCid, title = title,
                        transcript = learnTranscript,
                        onSeek = { sec -> if (curCid > 0L) selectPage(curCid, sec * 1000L) },
                        onClose = { learnOpen = false })
                }
                // v3.5.3：BiliLearn 后台生成进度（退出学习页后仍可见）
                com.bililite.learn.LearnJobBanner(
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 44.dp),
                )
                if (toast.isNotEmpty()) {
                    Surface(color = Color(0xE61C1C1E), shape = CircleShape,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp)) {
                        Text(toast, color = Color.White, fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
            }
        ) {
        if (fullscreen) {
            movablePlayer()
        } else {
            Column(Modifier.fillMaxSize().then(
                if (ctx.resources.configuration.smallestScreenWidthDp >= 600) Modifier.statusBarsPadding()
                else Modifier
            )) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { handleBack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = C.t1)
                    }
                    Text(title, color = C.t1, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    // 视频页 UP 主入口：点阿头像/名字进 UP 主主页
                    if (ownerMid.isNotBlank()) {
                        Row(
                            Modifier
                                .padding(start = 6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(C.soft)
                                .teakClickable { onOpenUp(ownerMid, upName, upFace) }
                                .padding(start = 3.dp, end = 9.dp, top = 3.dp, bottom = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (upFace.isNotBlank()) {
                                coil.compose.AsyncImage(
                                    model = upFace, contentDescription = "UP 主头像",
                                    modifier = Modifier.size(24.dp).clip(CircleShape).background(C.line)
                                )
                            }
                            if (upName.isNotBlank()) {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    upName, color = C.t1, fontSize = 11.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 84.dp)
                                )
                            }
                        }
                    }
                    if (sourceLabel != null) {
                        Spacer(Modifier.width(6.dp))
                        Surface(shape = CircleShape, color = C.soft) {
                            Text(sourceLabel, color = C.t2, style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    if (maxWidth >= 600.dp && maxHeight >= 230.dp) {
                        val panelWidth = (maxWidth * 0.35f).coerceIn(278.dp, 408.dp)
                        Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(Modifier.weight(1f).fillMaxHeight(), color = Color.Black,
                                shape = RoundedCornerShape(18.dp)) { movablePlayer() }
                            details(Modifier.width(panelWidth).fillMaxHeight())
                        }
                    } else {
                        val playerHeight = (maxWidth * (9f / 16f) + 90.dp).coerceAtMost(maxHeight * 0.72f)
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxWidth().height(playerHeight)) { movablePlayer() }
                            details(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp))
                        }
                    }
                }
            }
        }
        }
    }
}

/** 时间戳(秒) → yyyy-MM-dd */
private fun fmtDate(sec: Long): String =
    if (sec <= 0) "" else try {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date(sec * 1000))
    } catch (_: Exception) { "" }

private fun fmtPlayCount(c: Long): String = when {
    c >= 100000000 -> "%.1f亿".format(c / 100000000.0)
    c >= 10000 -> "%.1f万".format(c / 10000.0)
    else -> c.toString()
}

private fun fmtTime(sec: Long): String =
    "%02d:%02d".format(sec / 60, sec % 60)

/** qn 数值 → 清晰度名称 */
private fun qnName(qn: Int): String = when (qn) {
    127 -> "8K超高清"
    126 -> "杜比视界"
    125 -> "HDR真彩"
    120 -> "4K超清"
    116 -> "1080P60帧"
    112 -> "1080P高码率"
    100 -> "智能修复"
    80 -> "1080P"
    74 -> "720P60帧"
    64 -> "720P"
    32 -> "480P"
    16 -> "360P"
    6 -> "240P"
    else -> "清晰度$qn"
}

private enum class PlayerPanelTab { EPISODES, BOOKMARKS, SCREENSHOTS, DANMAKU, COMMENTS, DETAILS, RELATED }

/** 宽屏作为独立侧栏，窄屏沿用同一组选集、书签和资料入口。 */
@Composable
private fun InfoPanel(
    modifier: Modifier, title: String, desc: String, upName: String, upFace: String,
    pubdate: Long, playCount: Long, pages: List<PageInfo>, curCid: Long,
    bookmarks: List<Bookmark>, relatedVideos: List<com.bililite.data.Video>,
    seasonName: String, seasonVideos: List<com.bililite.data.Video>,
    seasonSections: List<BiliViewModel.SeasonSection>, bvid: String,
    selectedTab: PlayerPanelTab?, onSelectTab: (PlayerPanelTab) -> Unit,
    activeSection: Int, onSelectSection: (Int) -> Unit,
    autoNext: Boolean, onAutoNext: (Boolean) -> Unit,
    onCopyLink: (String) -> Unit, onShare: (String) -> Unit,
    onSelectPage: (Long) -> Unit, onBookmarkClick: (Bookmark) -> Unit,
    onRename: (Long, String) -> Unit, onDelete: (Long) -> Unit,
    onPlayOther: (com.bililite.data.Video) -> Unit,
    // v2.8.0: 截图分栏。screenshots 已按 bvid 过滤；onSeekTo 由弹幕/截图共用。
    screenshots: List<Screenshot> = emptyList(),
    onDeleteScreenshot: (Screenshot) -> Unit = {},
    // v2.5：弹幕 / 评论。danmakuCid 为空表示还没解析出分P，面板会提示等待。
    api: BiliApi, videoAid: Long, danmakuCid: Long, upMid: String,
    funMode: Boolean, durationSec: Int = 0,
    onScreenshotSeek: (Screenshot) -> Unit,
    onSeekTo: (Int) -> Unit,
    onOpenUp: () -> Unit = {},
) {
    val hasEpisodes = pages.size > 1 || seasonVideos.size > 1
    val tab = selectedTab ?: if (hasEpisodes) PlayerPanelTab.EPISODES else PlayerPanelTab.DETAILS
    // v2.8.0: 截图分栏的提示消息与上下文（须在 LazyListScope 外组合，才能用 remember）
    val shotCtx = androidx.compose.ui.platform.LocalContext.current
    var shotMsg by remember { mutableStateOf("") }
    LaunchedEffect(shotMsg) { if (shotMsg.isNotEmpty()) { delay(1600); shotMsg = "" } }
    val stateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val sections = seasonSections.filter { it.videos.isNotEmpty() }
    val currentSectionIndex = sections.indexOfFirst { section -> section.videos.any { it.bvid == bvid } }
    val sectionIndex = (if (activeSection >= 0) activeSection else currentSectionIndex)
        .coerceIn(0, sections.lastIndex.coerceAtLeast(0))

    // —— 弹幕 ——
    var danmaku by remember(danmakuCid) { mutableStateOf<List<DanmakuItem>?>(null) }
    var danmakuLoading by remember(danmakuCid) { mutableStateOf(false) }
    var danmakuErr by remember(danmakuCid) { mutableStateOf("") }
    var upOnly by remember(danmakuCid) { mutableStateOf(false) }
    var danmakuReload by remember(danmakuCid) { mutableIntStateOf(0) }
    LaunchedEffect(danmakuCid, danmakuReload) {
        if (danmakuCid <= 0L || danmaku != null) return@LaunchedEffect
        danmakuLoading = true
        danmakuErr = ""
        try {
            danmaku = withContext(kotlinx.coroutines.Dispatchers.IO) {
                api.danmakuItems(danmakuCid, upMid, durationSec)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            com.bililite.core.BiliLog.w("Danmaku", "加载失败 cid=$danmakuCid: ${e.message}")
            danmakuErr = "弹幕加载失败：${e.message ?: "请检查网络后重试"}"
        } finally {
            danmakuLoading = false
        }
    }

    // —— 评论 ——
    var comments by remember(videoAid) { mutableStateOf<List<CommentItem>>(emptyList()) }
    var commentTotal by remember(videoAid) { mutableIntStateOf(0) }
    var commentErr by remember(videoAid) { mutableStateOf("") }
    var commentLoading by remember(videoAid) { mutableStateOf(false) }
    var wantPage by remember(videoAid) { mutableIntStateOf(0) }
    var commentReload by remember(videoAid) { mutableIntStateOf(0) }
    LaunchedEffect(tab) {
        if (tab == PlayerPanelTab.COMMENTS && wantPage == 0 && videoAid > 0L) wantPage = 1
    }
    LaunchedEffect(wantPage, videoAid, commentReload) {
        if (wantPage <= 0 || videoAid <= 0L) return@LaunchedEffect
        commentLoading = true
        commentErr = ""
        try {
            val data = withContext(kotlinx.coroutines.Dispatchers.IO) { api.videoReplies(videoAid, wantPage) }
                .optJSONObject("data")
            val page = parseComments(data, upMid)
            commentTotal = commentCount(data)
            comments = if (wantPage == 1) page else (comments + page).distinctBy { it.id }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            commentErr = "评论加载失败，请检查网络后重试"
        } finally {
            commentLoading = false
        }
    }
    // v3.1.0：底部面板换成 bdFun 的 22dp 大圆角卡片
    Surface(modifier, color = C.card, shape = com.bililite.core.Teak.cardShape) {
        Column {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    PlayerPanelTab.EPISODES to "选集",
                    PlayerPanelTab.BOOKMARKS to "书签 ${bookmarks.size}",
                    PlayerPanelTab.SCREENSHOTS to "截图 ${screenshots.size}",
                    PlayerPanelTab.DANMAKU to "弹幕",
                    PlayerPanelTab.COMMENTS to "评论",
                    PlayerPanelTab.DETAILS to "详情",
                    PlayerPanelTab.RELATED to "相关"
                ).forEach { (item, label) ->
                    com.bililite.core.TeakChip(label, tab == item) { onSelectTab(item) }
                }
            }
            HorizontalDivider(color = C.line)
            stateHolder.SaveableStateProvider(tab.name) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (tab) {
                        PlayerPanelTab.EPISODES -> {
                            item("autoplay") {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("自动连播", color = C.t1, style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.weight(1f))
                                    Switch(checked = autoNext, onCheckedChange = onAutoNext)
                                }
                            }
                            if (pages.size > 1) {
                                item("parts") { Text("分 P · ${pages.size} 集", color = C.t2, fontSize = 12.sp) }
                                items(pages.size, key = { "part:${pages[it].cid}" }) { index ->
                                    val page = pages[index]
                                    val selected = page.cid == curCid
                                    // v3.1.0：分 P 选择改成胶囊行（bdFun 的列表选中态）
                                    Surface(color = if (selected) C.block else C.soft, shape = com.bililite.core.Teak.pillShape,
                                        modifier = Modifier.fillMaxWidth().teakClickable { onSelectPage(page.cid) }) {
                                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Text("P${index + 1}", color = if (selected) C.onBlock else C.t2, fontSize = 11.sp,
                                                modifier = Modifier.width(36.dp))
                                            Text(page.part, color = if (selected) C.onBlock else C.t1, fontSize = 13.sp,
                                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                            if (seasonVideos.size > 1 || sections.isNotEmpty()) {
                                item("season") {
                                    Text(if (seasonName.isBlank()) "连播列表" else "合集 · $seasonName", color = C.t2,
                                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (sections.size > 1) {
                                    item("sections") {
                                        Row(Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            sections.forEachIndexed { index, section ->
                                                com.bililite.core.TeakChip(section.name, index == sectionIndex) { onSelectSection(index) }
                                            }
                                        }
                                    }
                                }
                                val videos = sections.getOrNull(sectionIndex)?.videos ?: seasonVideos
                                items(videos.distinctBy { it.bvid }, key = { "season:${it.bvid}" }) { video ->
                                    PlayerVideoRow(video, selected = video.bvid == bvid,
                                        onClick = { onPlayOther(video) })
                                }
                            }
                            if (!hasEpisodes && sections.isEmpty()) item {
                                Text("没有其他分集", color = C.t2, fontSize = 13.sp)
                            }
                        }
                        PlayerPanelTab.BOOKMARKS -> {
                            if (bookmarks.isEmpty()) item {
                                Text("点击播放器的书签按钮，记录当前时间。", color = C.t2, fontSize = 13.sp)
                            }
                            items(bookmarks, key = { it.id }) { bookmark ->
                                BookmarkRow(bookmark, onClick = { onBookmarkClick(bookmark) },
                                    onRename = { onRename(bookmark.id, it) }, onDelete = { onDelete(bookmark.id) })
                            }
                        }
                        PlayerPanelTab.SCREENSHOTS -> {
                            if (shotMsg.isNotEmpty()) item("shot-msg") { SocialHint(shotMsg) }
                            if (screenshots.isEmpty()) item {
                                Text("点播放器控制条上的相机按钮即可截图；截图会按视频归档，并可一键存入系统相册。",
                                    color = C.t2, fontSize = 13.sp)
                            }
                            items(screenshots.size, key = { "shot:${screenshots[it].id}" }) { index ->
                                val shot = screenshots[index]
                                ScreenshotPanelRow(shot,
                                    onSeek = { onScreenshotSeek(shot) },
                                    onAlbum = {
                                        val ok = ScreenshotStore.saveToAlbum(shotCtx, shot.filePath)
                                        shotMsg = if (ok) "已保存到系统相册" else "保存失败（存储不可用）"
                                    },
                                    onDelete = { onDeleteScreenshot(shot) })
                            }
                        }
                        PlayerPanelTab.DANMAKU -> {
                            val all = danmaku
                            // v2.5：学习视频只放 UP 主弹幕；全部弹幕仅娱乐区块开放
                            val visible = when {
                                all == null -> emptyList()
                                funMode -> if (upOnly) all.filter { it.isUp } else all
                                else -> all.filter { it.isUp }
                            }
                            item("dm-head") {
                                Column(Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                when {
                                                    danmakuLoading -> "正在加载弹幕…"
                                                    all != null && funMode ->
                                                        "${all.size} 条弹幕 · 点击跳转到该时间"
                                                    all != null && visible.isNotEmpty() ->
                                                        "UP 主发了 ${visible.size} 条弹幕 · 点击跳转"
                                                    all != null -> "UP 主没有发弹幕"
                                                    danmakuCid <= 0L -> "正在解析分P…"
                                                    else -> "弹幕"
                                                },
                                                color = C.t2, fontSize = 12.sp
                                            )
                                            Text(
                                                if (funMode) "娱乐模式 · 可查看全部弹幕"
                                                else "学习模式仅显示 UP 主弹幕，全部弹幕请到娱乐区观看",
                                                color = if (funMode) C.brand else C.t2, fontSize = 11.sp
                                            )
                                        }
                                        if (funMode) {
                                            Text("只看 UP 主", color = C.t2, fontSize = 12.sp)
                                            Spacer(Modifier.width(4.dp))
                                            Switch(checked = upOnly, onCheckedChange = { upOnly = it })
                                        }
                                    }
                                }
                            }
                            when {
                                all == null && danmakuErr.isNotBlank() -> item("dm-err") {
                                    Column {
                                        SocialHint(danmakuErr)
                                        TextButton(onClick = { danmakuErr = ""; danmakuReload++ }) {
                                            Text("重试", color = C.t1)
                                        }
                                    }
                                }
                                all == null -> item("dm-loading") { SocialHint("正在加载弹幕…") }
                                else -> {
                                    if (visible.isEmpty()) {
                                        item("dm-empty") {
                                            SocialHint(
                                                if (!funMode) "UP 主这条视频没有发弹幕（教材类视频很常见）"
                                                else if (upOnly) "UP 主这条视频没有发弹幕"
                                                else "这条视频还没有弹幕"
                                            )
                                        }
                                    }
                                    items(visible.size, key = { "dm:$it:${visible[it].timeSec}" }) { index ->
                                        DanmakuRow(visible[index]) { onSeekTo(visible[index].timeSec) }
                                    }
                                }
                            }
                        }
                        PlayerPanelTab.COMMENTS -> {
                            item("cm-head") {
                                Text(
                                    if (commentTotal > 0) "共 $commentTotal 条评论 · 按热度排序" else "评论",
                                    color = C.t2, fontSize = 12.sp
                                )
                            }
                            if (videoAid <= 0L) item("cm-wait") { SocialHint("正在获取视频信息…") }
                            if (commentErr.isNotBlank()) item("cm-err") {
                                Column {
                                    SocialHint(commentErr)
                                    TextButton(onClick = { commentErr = ""; commentReload++ }) {
                                        Text("重试", color = C.t1)
                                    }
                                }
                            }
                            if (comments.isEmpty() && commentLoading) item("cm-loading") {
                                SocialHint("正在加载评论…")
                            }
                            items(comments.size, key = { "cm:${comments[it].id}:$it" }) { index ->
                                Column {
                                    CommentRow(comments[index])
                                    if (index < comments.lastIndex) HorizontalDivider(color = C.line)
                                }
                            }
                            if (comments.isEmpty() && !commentLoading && commentErr.isBlank() &&
                                videoAid > 0L && wantPage > 0) {
                                item("cm-empty") { SocialHint("这条视频还没有评论") }
                            }
                            if (comments.isNotEmpty() && comments.size < commentTotal) item("cm-more") {
                                TextButton(onClick = { wantPage++ }, enabled = !commentLoading) {
                                    Text(if (commentLoading) "加载中…" else "加载更多评论", color = C.t1)
                                }
                            }
                        }
                        PlayerPanelTab.DETAILS -> {
                            item("details") {
                                Text(title, color = C.t1, style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold)
                                val info = listOfNotNull(upName.takeIf { it.isNotBlank() },
                                    fmtDate(pubdate).takeIf { it.isNotBlank() },
                                    playCount.takeIf { it > 0 }?.let { "${fmtPlayCount(it)}播放" })
                                if (info.isNotEmpty()) {
                                    Row(
                                        Modifier.padding(top = 8.dp)
                                            .clip(RoundedCornerShape(50))
                                            .teakClickable(onClick = onOpenUp)
                                            .padding(end = 8.dp, top = 2.dp, bottom = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (upFace.isNotBlank()) {
                                            coil.compose.AsyncImage(model = upFace, contentDescription = null,
                                                modifier = Modifier.size(28.dp).clip(CircleShape).background(C.line))
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(info.joinToString(" · "), color = C.t2, fontSize = 12.sp)
                                        Spacer(Modifier.width(4.dp))
                                        Text("›", color = C.t2, fontSize = 14.sp)
                                    }
                                }
                            }
                            item("actions") {
                                val link = "https://www.bilibili.com/video/$bvid"
                                Row(Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { onCopyLink(link) }) { Text("复制链接") }
                                    OutlinedButton(onClick = { onCopyLink("$title\n$link") }) { Text("复制标题和链接") }
                                    OutlinedButton(onClick = { onShare("$title\n$link") }) { Text("分享") }
                                }
                            }
                            if (desc.isNotBlank()) item("description") {
                                Text(desc, color = C.t2, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        PlayerPanelTab.RELATED -> {
                            if (relatedVideos.isEmpty()) item { Text("暂无相关视频", color = C.t2, fontSize = 13.sp) }
                            items(relatedVideos.distinctBy { it.bvid }, key = { it.bvid }) { video ->
                                PlayerVideoRow(video, selected = false, onClick = { onPlayOther(video) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerVideoRow(video: com.bililite.data.Video, selected: Boolean, onClick: () -> Unit) {
    Surface(color = if (selected) C.block else C.soft, shape = com.bililite.core.Teak.pillShape,
        modifier = Modifier.fillMaxWidth().teakClickable(enabled = !selected, onClick = onClick)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (video.pic.isNotBlank()) {
                coil.compose.AsyncImage(model = video.pic, contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.width(76.dp).height(44.dp).clip(RoundedCornerShape(6.dp)).background(C.line))
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(video.title, color = if (selected) C.onBlock else C.t1, fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (selected || video.durationSec > 0) {
                    Text(if (selected) "正在播放" else fmtTime(video.durationSec.toLong()),
                        color = if (selected) C.onBlock else C.t2, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun BookmarkRow(b: Bookmark, onClick: () -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var note by remember(b.id, b.note) { mutableStateOf(b.note) }
    Row(Modifier.fillMaxWidth().teakClickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Bookmark, contentDescription = "书签", tint = C.t1, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(fmtTime(b.timeSec), color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        val label = listOf(b.pageTitle, b.note).filter { it.isNotBlank() }.joinToString(" · ")
        if (label.isNotEmpty()) Text(label, color = C.t2, fontSize = 11.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(2f))
    }
    if (renaming) {
        TextField(value = note, onValueChange = { note = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { onRename(note); renaming = false }) { Text("确定", color = C.t1) }
            TextButton(onClick = { renaming = false }) { Text("取消", color = C.t2) }
        }
    } else {
        var confirmDelete by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { renaming = true }) { Text("重命名", color = C.t2, fontSize = 11.sp) }
            TextButton(onClick = { confirmDelete = true }) { Text("删除", color = C.t2, fontSize = 11.sp) }
        }
        if (confirmDelete) {
            TeakDialog(onDismissRequest = { confirmDelete = false }, title = { Text("删除这条书签？") },
                confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("删除") } },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } })
        }
    }
}

/** v0.9.0: 字幕来源——决定总结用官方字幕还是 MiMo 识别稿 */
private enum class SubtitleOrigin { NONE, OFFICIAL_MANUAL, OFFICIAL_AI, LOCAL_ASR }

/** v2.8.0: 截图分栏的单行。点击整行跳回截图时刻；「存相册」写入系统相册。 */
@Composable
private fun ScreenshotPanelRow(
    shot: Screenshot,
    onSeek: () -> Unit,
    onAlbum: () -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.soft)
        .teakClickable(onClick = onSeek).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        coil.compose.AsyncImage(
            model = java.io.File(shot.filePath),
            contentDescription = "截图 ${fmtTime(shot.timeSec)}",
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.width(84.dp).height(48.dp).clip(RoundedCornerShape(6.dp)).background(C.line))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(fmtTime(shot.timeSec), color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(
                buildString {
                    append(java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date(shot.createdAt)))
                    if (shot.albumSaved) append(" · 已入相册")
                    append(" · 点击回到该进度")
                },
                color = C.t2, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = onAlbum, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.SaveAlt, contentDescription = "存相册",
                    tint = if (shot.albumSaved) C.t3 else C.t1, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.Delete, contentDescription = "删除截图",
                    tint = C.t3, modifier = Modifier.size(16.dp))
            }
        }
    }
    if (confirmDelete) {
        TeakDialog(onDismissRequest = { confirmDelete = false },
            title = { Text("删除这张截图？") },
            text = { Text("本地留档会被删除；已存进相册的那份不受影响。") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } })
    }
}

/** Player 组件：TextureView + 手势 + 自定义控制条 + 缩放 */
@Composable
private fun Player(
    api: BiliApi, bvid: String, cid: Long, title: String,
    activity: Activity?,
    onOpenAi: (com.bililite.ainotes.AiNotesLaunch) -> Unit,
    onToggleFullscreen: () -> Unit,
    fullscreen: Boolean = false,
    modifier: Modifier = Modifier,
    startMs: Long = 0,
    videoDurSec: Int = 0,
    onProgress: (Long, Long, Int) -> Unit = { _, _, _ -> },
    onFlush: (Long, Long, Int) -> Unit = { _, _, _ -> },
    onEndedSignal: (Long) -> Unit = {},
    onAddBookmark: (Long, Long) -> Unit = { _, _ -> },
    seekRequest: PageSeek? = null,
    onSeekConsumed: () -> Unit = {},
    onZoomChanged: (Boolean) -> Unit = {},
    resetZoomTrigger: Int = 0,
    localPath: String? = null,
    requireLocalFile: Boolean = false,
    onCache: ((Int, Long) -> Unit)? = null,
    caching: Boolean = false,
    cacheMsg: String = "",
    cidError: String = "",
    onRetryCid: () -> Unit = {},
    // v2.8.0: 截图。onCapture 在位图抓取成功后回调（外层负责补齐分P信息并落盘入库）。
    onCapture: suspend (android.graphics.Bitmap, Long, Long) -> Boolean = { _, _, _ -> false },
    // v3.0.0: BiliLearn 学习页。参数为带时间戳的字幕全文。
    onOpenLearn: (String) -> Unit = {},
    // v3.2.0: 画面弹幕要判断「是不是 UP 主发的」，所以要拿到 UP 的 mid
    upMid: String = "",
    // v3.4.0：娱乐模式下整块 AI 关闭（总结 / 答疑 / 字幕识别都不给）
    funMode: Boolean = false,
    // v3.5.2：外部（AI 岛）请求触发一键学习总结
    summaryTrigger: Int = 0
) {
    val ctx = LocalContext.current
    val latestCid by rememberUpdatedState(cid)
    val reportProgress by rememberUpdatedState(onProgress)
    val flushProgress by rememberUpdatedState(onFlush)
    val reportEnded by rememberUpdatedState(onEndedSignal)
    // v1.1.2: 备用 CDN 地址（durl.backup_url）。主地址连不上时自动换源，避免停在 00:00。
    var backupUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var backupIdx by remember { mutableStateOf(0) }
    // 每个分 P 独立进行换线重试；同一分 P 自动重试一次。
    var stallRetried by remember { mutableStateOf(false) }
    // v1.1.3: durl 的 moov 索引过大时（实测 6.7MB / 108933 条 stts）起播要几十秒，
    // 这时切到 DASH 分片流（init 仅 ~900 字节）能立刻出画面。dashFallback 即该快速线路。
    var dashFallback by remember { mutableStateOf("") }
    var usingDash by remember { mutableStateOf(false) }
    var slowStartNote by remember { mutableStateOf("") }
    // 起播超过 6 秒仍未出画面 → 显示"正在加载"，避免用户以为卡死
    var slowStart by remember { mutableStateOf(false) }
    // 已等待秒数（仅用于提示文案，不参与任何中断判断）
    var waitedSec by remember { mutableStateOf(0) }
    // 起播兜底计时器：stallToken 自增即重启计时（换源后重新计），不触发重新取流
    var stallToken by remember { mutableStateOf(0) }
    var stallLimit by remember { mutableStateOf(30) }
    // v0.6.7: Player 层自己的协程作用域 + AI 提示（抽帧/字幕生成用）
    val playerScope = rememberCoroutineScope()
    var aiHint by remember { mutableStateOf("") }
    LaunchedEffect(aiHint) { if (aiHint.isNotEmpty()) { delay(1800); aiHint = "" } }
    // v0.4.4: 自定义缓冲策略——1.5s 快速开播 + 更大缓冲上限,减少高码率下的反复卡顿
    val exo = remember {
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs */ 15000,
                /* maxBufferMs */ 30000,
                /* bufferForPlaybackMs */ 1500,
                /* bufferForPlaybackAfterRebufferMs */ 3000)
            .build()
        ExoPlayer.Builder(ctx).setLoadControl(loadControl).build().apply {
            playWhenReady = true
            // v0.4.4: 优先选中文字幕轨道(与 subConfig 的 language=zh + SELECTION_FLAG_DEFAULT 配合,
            // 否则 DefaultTrackSelector 可能不自动选中字幕,导致 onCues 不触发、字幕不显示)
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setPreferredTextLanguage("zh")
                .setPreferredTextRoleFlags(androidx.media3.common.C.ROLE_FLAG_SUBTITLE)
                .build()
        }
    }
    // v1.0.0 fix: 释放标志。退出播放页/切换视频时，所有异步回调先看它，
    // 避免在已 release 的 ExoPlayer 上继续调用（这是"看到一半退出直接闪退"的主要来源）。
    val playerReleased = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    fun exoSafe(block: (ExoPlayer) -> Unit) {
        if (playerReleased.get()) return
        try {
            block(exo)
        } catch (e: Throwable) {
            com.bililite.core.BiliLog.e("Player", "ExoPlayer 调用被忽略: ${e.message}", e)
        }
    }
    var url by remember { mutableStateOf("") }
    var audioUrlForAsr by remember { mutableStateOf("") }  // v0.6.8: DASH 分离音频流，供真 ASR 字幕使用
    // v0.7.1: 视频总结抽帧档位 0=Fast(2帧) / 1=准确(4帧)，持久化
    var summaryPrecision by remember {
        mutableStateOf(ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).getInt("summary_precision", 1))
    }
    var err by remember { mutableStateOf("") }
    var isPlaying by remember { mutableStateOf(false) }
    var posMs by remember { mutableStateOf(0L) }
    var durMs by remember { mutableStateOf(0L) }
    var showControls by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var showAiMenu by remember(bvid, cid) { mutableStateOf(false) }
    // v3.4.0：学习总结的首次提醒（可勾选不再显示）
    var showLearnNotice by remember(bvid, cid) { mutableStateOf(false) }
    // v2.0 fix: 游客模式禁用全部 AI 功能（AI 问答/总结/字幕）
    val aiGuestBlocked = remember {
        com.bililite.core.LoginSession.isGuest(ctx) && !com.bililite.core.LoginSession.isLoggedIn(ctx)
    }
    var loadedCid by remember { mutableStateOf<Long?>(null) }
    var mediaReady by remember { mutableStateOf(false) }
    var playingLocal by remember { mutableStateOf(false) }
    var requestedPage by remember { mutableStateOf<PageSelection?>(null) }
    var resumePositionMs by remember { mutableLongStateOf(0L) }
    var resumePlaying by remember { mutableStateOf(true) }
    var pendingPageSeek by remember { mutableStateOf<PageSeek?>(null) }

    fun saveLoadedProgress(force: Boolean) {
        val actualCid = loadedCid?.takeIf { it > 0L } ?: return
        if (!mediaReady || playerReleased.get()) return
        val duration = (exo.duration / 1000).takeIf { it > 0 }?.toInt() ?: videoDurSec
        val seconds = exo.currentPosition.coerceAtLeast(0L) / 1000
        if (force) flushProgress(seconds, actualCid, duration)
        else reportProgress(seconds, actualCid, duration)
    }
    // v0.9.0: 当前字幕来源——决定总结用官方字幕还是 MiMo 识别稿，也决定界面标注
    var subtitleOrigin by remember { mutableStateOf(SubtitleOrigin.NONE) }
    var frameReady by remember { mutableStateOf(false) }
    var videoAspect by remember { mutableFloatStateOf(0f) }
    // v0.4.19: 缓存清晰度选择菜单
    var showCacheQuality by remember { mutableStateOf(false) }

    val bridge = com.bililite.plugin.PlayerBridge
    var bridgeCid by remember { mutableStateOf<Long?>(null) }
    // v0.4.4: 全屏锁定(锁定当前横屏方向,防止误旋转)
    var screenLocked by remember { mutableStateOf(false) }
    // 进度条拖动状态：拖动时用本地值，避免 posMs 500ms 更新打断拖动
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPos by remember { mutableStateOf(0f) }
    // 倍速（用户手动设置，长按临时 2x 不覆盖此值）。v0.3.1: 记住用户倍速
    var speed by remember {
        mutableStateOf(ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).getFloat("speed", 1.0f))
    }
    var longPressBoost by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    // v0.6.6: 快进快退步长(官方 3/5/10 秒可选)，持久化到 bililite_pref，默认 5 秒
    var seekStepSec by remember {
        mutableStateOf(ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).getInt("seek_step_sec", 5))
    }
    var showSeekStepMenu by remember { mutableStateOf(false) }
    // 快进/快退点按提示（显示在画面中央，短暂后消失）
    var seekHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(seekHint) {
        if (seekHint != null) { delay(700); seekHint = null }
    }
    // 亮度/音量指示
    var indicator by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // 缩放
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var zoomed by remember { mutableStateOf(false) }
    // v0.3: 上次上报进度的秒数(节流:≥4s 才回调一次,避免高频写库卡顿)
    var lastReportedSec by remember { mutableStateOf(-1L) }
    // v0.3.1: 缓冲进度(毫秒) + 重试触发 + 清晰度
    var bufferedMs by remember { mutableStateOf(0L) }
    var retryToken by remember { mutableStateOf(0) }
    // 所有备用 CDN 都失败后，重新请求一次 playurl（旧地址过期/403 时能换到新地址）
    var errRefetched by remember(bvid, cid) { mutableStateOf(false) }
    var qualityList by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) } // qn -> 描述
    // v0.4.4: 清晰度全局统一——从 SharedPreferences 读取上次选择,而非每次重置为 64
    var currentQn by remember {
        // v0.4.19: 默认清晰度 1080P(qn=80);用户手动切换后仍持久化到 SharedPreferences
        mutableStateOf(ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).getInt("quality", 80))
    }
    var showQualityMenu by remember { mutableStateOf(false) }
    // v0.4.1: 字幕状态。v0.4.4 改为手动渲染:解析字幕 json 成 cue 列表,
    // 按播放进度直接取当前字幕文本显示(放弃 Media3 字幕管线,onCues 不稳定、不触发)。
    // v0.4.8 关键修复:这些状态曾被 remember(bvid,cid) 键控——cid 从 0 解析为真实值时
    // 会创建新的 State 对象,而 200ms 渲染循环挂在 LaunchedEffect(exo) 上仍读旧 State,
    // 导致"字幕已解析却不显示"(字幕自 v0.4.4 起从未真正显示过的根因)。
    // 改为无键控 remember,切换 bvid/cid 时在加载 Effect 中显式重置。
    var subtitleCues by remember { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var hasSubtitle by remember { mutableStateOf(false) }
    var subtitleOn by remember { mutableStateOf(true) }
    // v3.2.0：画面弹幕。开关持久化，默认开；列表来自弹幕接口，按播放位置滚动。
    var danmakuOn by remember {
        mutableStateOf(ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).getBoolean("danmaku_on", true))
    }
    var danmakuAll by remember { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    // 弹幕范围：默认全放（学习模式也放，否则画面上基本是空的，等于没修好）。
    // 想安静看课的可以在播放器设置里切「仅 UP 主」。
    var danmakuEveryone by remember {
        mutableStateOf(ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).getBoolean("danmaku_everyone", true))
    }
    // v3.5.2：PiliGlass 同款弹幕设置（显示区域/透明度/字号/字重/描边/时长/行高/屏蔽类型）
    var dmConfig by remember { mutableStateOf(DanmakuConfigStore.load(ctx)) }
    var showDmSettings by remember { mutableStateOf(false) }
    LaunchedEffect(cid, danmakuOn) {
        if (!danmakuOn || cid <= 0L) return@LaunchedEffect
        danmakuAll = runCatching {
            withContext(Dispatchers.IO) { api.danmakuItems(cid, upMid, videoDurSec) }
        }.getOrElse { e ->
            com.bililite.core.BiliLog.w("Danmaku", "画面弹幕加载失败 cid=$cid: ${e.message}")
            emptyList()
        }
    }
    if (showDmSettings) {
        DanmakuSettingsDialog(
            initial = dmConfig,
            onChange = { c ->
                dmConfig = c
                DanmakuConfigStore.save(ctx, c)
            },
            onDismiss = { showDmSettings = false },
        )
    }
    var currentSubtitle by remember { mutableStateOf("") }
    // v0.4.13: 上次合法播放位置(毫秒),currentPosition 异常时沿用,避免字幕乱跳
    var lastSubPos by remember { mutableStateOf(0L) }
    // v0.4.9: 字幕字号/位置可调(持久化)。subSize: 0小 1中 2大;subPos: 0底 1中 2上
    var subSize by remember {
        mutableStateOf(ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).getInt("sub_size", 1))
    }
    var subPos by remember {
        mutableStateOf(ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).getInt("sub_pos", 0))
    }
    var showSubMenu by remember { mutableStateOf(false) }
    // v0.6.7: AI 生成字幕（无 B 站字幕时，抽帧让 AI 读画面文字）
    var aiSubtitleGenerating by remember { mutableStateOf(false) }
    var hasAiSubtitle by remember { mutableStateOf(false) }
    // v0.8.1: ASR 生成进度常显 + 已生成条数（边识别边显示）
    var asrProgress by remember { mutableIntStateOf(0) }
    var asrCueCount by remember { mutableIntStateOf(0) }
    var asrStage by remember { mutableStateOf("") }
    // v0.8.2: 生成任务句柄——切换视频/分P 时要取消，否则旧视频的字幕会写到新视频上
    var aiSubJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var aiSummaryJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // AspectRatioFrameLayout 引用（用于按视频宽高比设置，避免拉伸）
    val arflRef = remember { mutableStateOf<androidx.media3.ui.AspectRatioFrameLayout?>(null) }

    // 当前清晰度显示名
    fun currentQnName(): String {
        if (currentQn == 0) return "自动"
        val q = qualityList.firstOrNull { it.first == currentQn }?.second
        if (q != null && q.isNotBlank()) return q
        // currentQn 不在可选列表(被 B 站按可用档降级) → 显示实际最高可用档
        val first = qualityList.firstOrNull()
        return if (first != null) first.second.ifBlank { qnName(first.first) } else qnName(currentQn)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    // 拉取字幕(带本地缓存)。返回 cue 列表,无字幕返回空列表。
    // v0.4.5 修复:轨道选择按 人工中文(zh*且非 ai-zh)→AI中文(ai-zh)→任意 的优先级,
    // 并加日志记录每一步失败原因(可在「数据同步与日志」查看)。
    // v0.4.6: cid=0(尚未解析)时跳过;协程取消不记错误。
    suspend fun fetchSubtitleCues(): List<SubtitleCue> {
        if (cid == 0L) return emptyList()
        return try {
            val tracks = withContext(Dispatchers.IO) { api.subtitleTracks(bvid, cid) }
            if (tracks.isEmpty()) {
                // v0.7.1: B 站无字幕 → 兜底读取本地已缓存的 AI 字幕（下次自动显示）
                val cached = com.bililite.ainotes.AiSubtitleCache.load(ctx, bvid, cid)
                if (cached.isNotEmpty()) {
                    hasAiSubtitle = true
                    subtitleOrigin = SubtitleOrigin.LOCAL_ASR
                    com.bililite.core.BiliLog.i("Player", "加载本地缓存 AI 字幕 ${cached.size} 条 bvid=$bvid")
                    return cached.map { SubtitleCue(it.fromMs, it.toMs, it.text) }
                }
                com.bililite.core.BiliLog.i("Player", "无字幕轨道 bvid=$bvid cid=$cid(视频可能无 CC/AI 字幕)")
                return emptyList()
            }
            val track = tracks.firstOrNull { it.lan.contains("zh", ignoreCase = true) && it.aiType == 0 }
                ?: tracks.firstOrNull { it.lan.contains("zh", ignoreCase = true) }
                ?: tracks.first()
            // v0.9.0: 记录来源。B 站 AI 字幕的 lan 形如 ai-zh，或 aiType != 0
            subtitleOrigin = if (track.lan.startsWith("ai-", ignoreCase = true) || track.aiType != 0)
                SubtitleOrigin.OFFICIAL_AI else SubtitleOrigin.OFFICIAL_MANUAL
            com.bililite.core.BiliLog.i("Player", "选中字幕: ${track.lanDoc}(${track.lan}) aiType=${track.aiType} url=${track.subtitleUrl.take(80)}")
            val subUrl = track.subtitleUrl
            if (subUrl.isEmpty()) {
                com.bililite.core.BiliLog.e("Player", "字幕 url 为空 bvid=$bvid")
                return emptyList()
            }
            val json = withContext(Dispatchers.IO) { api.downloadText(subUrl) }
            // v0.4.16: 传入视频时长(秒)做单位判定,修复长视频字幕误判毫秒导致的"字幕加速"
            val cues = biliSubtitleToCues(json, videoDurSec)
            com.bililite.core.BiliLog.i("Player", "字幕解析: ${cues.size} 条 bvid=$bvid cid=$cid")
            cues
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            com.bililite.core.BiliLog.e("Player", "字幕获取失败 bvid=$bvid cid=$cid: ${e.message}", e)
            emptyList()
        }
    }

    // 拉取播放流(带重试)。返回 (StreamInfo?, 最后一次错误详情)
    suspend fun fetchStream(): Pair<BiliApi.StreamInfo?, String> {
        var lastErr = ""
        for (attempt in 1..3) {
            try {
                val s = withContext(Dispatchers.IO) { api.playStream(bvid, cid, currentQn) }
                if (s.videoUrl.isNotEmpty()) return s to ""
                lastErr = api.lastApiError.ifBlank { "接口返回空地址" }
            }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { lastErr = (e.message ?: e.javaClass.simpleName).take(80) }
            kotlinx.coroutines.delay(800L * attempt)
        }
        return null to lastErr
    }

    // 仅同一分 P 的重载继承当前位置。切换前用旧媒体的 CID 落库，再清空媒体。
    LaunchedEffect(bvid, cid, startMs, retryToken, currentQn) {
        if ((cid == 0L && localPath == null) || playerReleased.get()) return@LaunchedEffect
        val nextPage = PageSelection(cid, startMs)
        val samePage = requestedPage == nextPage
        if (samePage) {
            if (loadedCid == cid && mediaReady) {
                resumePositionMs = exo.currentPosition.coerceAtLeast(0L)
                resumePlaying = exo.playWhenReady
            }
        } else {
            requestedPage = nextPage
            resumePositionMs = startMs
            resumePlaying = true
            stallRetried = false
            qualityList = emptyList()
            lastReportedSec = -1L
            if (pendingPageSeek?.cid != cid) pendingPageSeek = null
        }
        saveLoadedProgress(force = true)
        errRefetched = false
        err = ""
        playingLocal = false
        url = ""
        audioUrlForAsr = ""
        backupUrls = emptyList()
        backupIdx = 0
        dashFallback = ""
        usingDash = false
        slowStart = false
        slowStartNote = ""
        waitedSec = 0
        stallLimit = 30
        frameReady = false
        videoAspect = 0f
        loadedCid = null
        mediaReady = false
        durMs = 0
        posMs = 0
        bufferedMs = 0
        scrubbing = false
        exoSafe { it.stop(); it.clearMediaItems() }
        // v0.4.8: 无键控后手动重置字幕状态(切换 bvid/cid/重试时清掉旧字幕)
        subtitleCues = emptyList(); hasSubtitle = false; currentSubtitle = ""; lastSubPos = 0; hasAiSubtitle = false
        subtitleOrigin = SubtitleOrigin.NONE
        // v0.8.2: 切换视频/分P 时取消正在进行的 AI 字幕任务，避免串到新视频
        aiSubJob?.cancel(); aiSubJob = null
        aiSummaryJob?.cancel(); aiSummaryJob = null
        aiSubtitleGenerating = false; asrProgress = 0; asrCueCount = 0; asrStage = ""; aiHint = ""

        fun prepareSource(source: String) {
            applySource(ctx, exo, source, onError = { err = it }, referer = videoReferer(bvid))
            loadedCid = cid
            if (bridgeCid != cid) {
                bridgeCid = cid
                bridge.attach(exo, mapOf("bvid" to bvid, "cid" to cid, "title" to title,
                    "duration" to videoDurSec.toDouble()))
            }
            val target = pendingPageSeek?.takeIf { it.cid == cid }?.positionMs ?: resumePositionMs
            pendingPageSeek = null
            resumePositionMs = target
            if (target > 0L) exo.seekTo(target)
            exo.playWhenReady = resumePlaying
            exo.prepare()
        }

        val file = localPath?.let { java.io.File(it) }
        if (file?.isFile == true) {
            playingLocal = true
            url = android.net.Uri.fromFile(file).toString()
            audioUrlForAsr = url
            prepareSource(url)
            stallToken++
            subtitleCues = fetchSubtitleCues()
            hasSubtitle = subtitleCues.isNotEmpty()
            return@LaunchedEffect
        }
        if (requireLocalFile) {
            err = "离线文件不存在或不可读"
            return@LaunchedEffect
        }

        // 并发:拉流 + 拉字幕(互不阻塞,视频不因字幕变慢)
        val (streamResult, subCues) = coroutineScope {
            val stream = async(Dispatchers.IO) { fetchStream() }
            val sub = async(Dispatchers.IO) { fetchSubtitleCues() }
            stream.await() to sub.await()
        }
        val st = streamResult.first
        val streamErr = streamResult.second
        subtitleCues = subCues
        hasSubtitle = subCues.isNotEmpty()
        currentSubtitle = ""

        if (st == null || st.videoUrl.isEmpty()) {
            err = "无法获取播放地址\n原因: ${streamErr.ifBlank { "会员专享/登录失效/网络问题" }}"
            com.bililite.core.BiliLog.e("Player", "播放失败 bvid=$bvid cid=$cid qn=$currentQn err=$streamErr")
        } else {
            // 构建清晰度列表:优先 acceptQuality/acceptDesc,为空则退回 support_formats。
            // v0.4.4:顶部加"自动"(qn=0,由 B 站按账号权限选最佳清晰度)。
            val ql = if (st.acceptQuality.isNotEmpty()) {
                st.acceptQuality.mapIndexed { i, qn ->
                    qn to st.acceptDesc.getOrNull(i).orEmpty()
                }.filter { it.second.isNotEmpty() || it.first > 0 }
            } else if (st.qualities.isNotEmpty()) {
                st.qualities.map { qn -> qn to qnName(qn) }
            } else emptyList()
            // v0.7.1: 强制补齐常用清晰度到 1080P——B 站未登录时 acceptQuality 常缺 80，
            // 导致用户看不到 1080P 选项。补上后由 playStream 尝试请求（无权限时 B 站会降级/提示）。
            val base = listOf(80, 64, 32) + ql.map { it.first }
            val merged = (listOf(0 to "自动") + ql).toMutableList()
            base.forEach { qn ->
                if (merged.none { it.first == qn }) merged += qn to qnName(qn)
            }
            qualityList = merged.distinctBy { it.first }.sortedWith(
                compareByDescending<Pair<Int, String>> { it.first == 0 }.thenByDescending { it.first }
            )
            val u = if (st.audioUrl.isNotEmpty()) "dash:${st.videoUrl}|${st.audioUrl}" else st.videoUrl
            url = u
            // v1.1.2:记下 durl 的备用 CDN；主地址连不上时用它换源
            backupUrls = st.videoBackups
            backupIdx = 0
            // v1.1.3: 记下快速线路（DASH 分片流）。durl 走渐进式时这是「起播加速备选」，
            // 本身已经是 DASH 时就不再需要。
            dashFallback = if (st.audioUrl.isEmpty()) st.dashSrc else ""
            usingDash = st.audioUrl.isNotEmpty()
            slowStart = false; slowStartNote = ""; waitedSec = 0
            stallLimit = 30
            // v0.6.8 fix: DASH 分离流用 audioUrl；渐进式(音视频合一)流 audioUrl 为空，
            // 音频轨就在 videoUrl 里——兜底用它，MediaExtractor 能从中提取 audio track。
            audioUrlForAsr = st.audioUrl.ifBlank { st.videoUrl }
            prepareSource(u)
            stallToken++
        }
    }

    // v1.1.3: 起播兜底（重写 v1.1.2 的「固定 20 秒就重来」）。
    //
    // 为什么必须重写：部分视频被 B 站转码成可变帧率，durl 的 moov 索引能到 6.7MB
    // （实测 90 分钟教学片：163398 个 sample、108933 条 stts）。播放器必须先下完整份索引
    // 才能算出第一帧时间轴，弱网下要 30~60 秒。v1.1.2 的「20 秒没画面就重新取流」会把这
    // 段正在进行的下载打断、从 0 重来，于是这类视频永远起不来——正是「别的长视频都能放、
    // 就这几个不行」的原因。索引大小与时长无关，只跟帧率策略有关。
    //
    // 现在的策略：只按「有没有出画面」判断，不打断仍在推进的加载。
    //   0~6s   静默加载
    //   6s+    显示「正在加载 · 已等待 N 秒」
    //   25s+   追加说明「该视频索引较大，首次起播较慢」
    //   30s    仍未起播 → 备用 CDN → DASH 快速线路 → 重新取流，逐级兜底
    LaunchedEffect(cid, retryToken, currentQn, url, stallToken) {
        if (url.isEmpty() || playingLocal || loadedCid != cid) return@LaunchedEffect
        var tick = 0
        while (tick < stallLimit) {
            kotlinx.coroutines.delay(1_000)
            tick++
            waitedSec = tick
            if (playerReleased.get() || loadedCid != cid || latestCid != cid || frameReady) { slowStart = false; return@LaunchedEffect }
            if (exo.playbackState == Player.STATE_READY) {
                slowStart = false; waitedSec = 0; slowStartNote = ""; return@LaunchedEffect
            }
            if (tick >= 6) slowStart = true
        }
        if (playerReleased.get() || loadedCid != cid || latestCid != cid || frameReady ||
            exo.playbackState == Player.STATE_READY) return@LaunchedEffect

        val pos = if (mediaReady) exo.currentPosition else resumePositionMs
        val playing = exo.playWhenReady
        val nextBackup = backupUrls.getOrNull(backupIdx)
        if (nextBackup != null) {
            com.bililite.core.BiliLog.w("Player", "${stallLimit}s 未出画面，切换备用 CDN ${backupIdx + 1}/${backupUrls.size}")
            backupIdx += 1
            applySource(ctx, exo, nextBackup, referer = videoReferer(bvid))
            if (pos > 0) exo.seekTo(pos)
            exo.playWhenReady = playing
            exo.prepare()
            err = ""; slowStartNote = "已切换备用线路，正在加载…"
        } else if (dashFallback.isNotEmpty() && !usingDash &&
                   kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dashReachable(dashFallback, videoReferer(bvid)) }) {
            if (playerReleased.get() || loadedCid != cid || latestCid != cid) return@LaunchedEffect
            com.bililite.core.BiliLog.w("Player", "${stallLimit}s 未出画面，切换 DASH 快速线路（分片流起播快）")
            usingDash = true
            applySource(ctx, exo, dashFallback, referer = videoReferer(bvid))
            if (pos > 0) exo.seekTo(pos)
            exo.playWhenReady = playing
            exo.prepare()
            err = ""; slowStartNote = "已切换到快速线路（分片流，起播更快）"
        } else if (!stallRetried) {
            stallRetried = true
            com.bililite.core.BiliLog.w("Player", "${stallLimit}s 未出画面，重新获取播放地址")
            retryToken++
        } else {
            err = "视频加载超时\n多为网络到 B 站 CDN 不通；可点重试或切换清晰度"
            return@LaunchedEffect
        }
        // 换源后重新计时（后续每次只给 30 秒，避免无限等待）
        stallLimit = 30
        waitedSec = 0
        stallToken++
    }

    // 只有真正就绪的媒体才可写入历史，避免加载失败或转场时写入 0。
    LaunchedEffect(exo) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(pl: Boolean) {
                isPlaying = pl
                if (bridge.getPlayer() != exo) return
                bridge.notifyState(exo.playbackState, pl)
                if (pl) bridge.notifyPlay() else bridge.notifyPause()
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && loadedCid != null) {
                    mediaReady = true
                    durMs = exo.duration.coerceAtLeast(0)
                }
                if (state == Player.STATE_ENDED) {
                    val actualCid = loadedCid ?: return
                    if (actualCid != latestCid) return
                    bridge.notifyComplete()
                    reportEnded(actualCid)
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // v1.0.0 fix: 解码/网络错误不再静默黑屏，记录并给出可读提示
                com.bililite.core.BiliLog.e("Player",
                    "播放错误 ${error.errorCodeName}: ${error.message}", error)
                if (playerReleased.get() || loadedCid != latestCid) return
                // v1.1.2:先尝试换备用 CDN（同一集、不同节点），成功就不打扰用户
                val next = backupUrls.getOrNull(backupIdx)
                if (next != null) {
                    backupIdx += 1
                    val pos = if (mediaReady) exo.currentPosition else resumePositionMs
                    val playing = exo.playWhenReady
                    com.bililite.core.BiliLog.w("Player",
                        "切换备用源 ${backupIdx}/${backupUrls.size} 重试（${error.errorCodeName}）")
                    applySource(ctx, exo, next, referer = videoReferer(bvid))
                    if (pos > 0) exo.seekTo(pos)
                    exo.playWhenReady = playing
                    exo.prepare()
                    err = ""
                    return
                }
                if (!errRefetched) {
                    errRefetched = true
                    err = "播放地址失效，正在重新获取…"
                    frameReady = false
                    retryToken++
                    return
                }
                err = "播放中断：${error.errorCodeName}\n可点重试或切换清晰度"
                frameReady = false
            }
            override fun onRenderedFirstFrame() { frameReady = true }
            override fun onVideoSizeChanged(vs: androidx.media3.common.VideoSize) {
                val w = vs.width; val h = vs.height
                if (w > 0 && h > 0) {
                    videoAspect = w * vs.pixelWidthHeightRatio / h
                    arflRef.value?.setAspectRatio(videoAspect)
                }
            }
        }
        exo.addListener(l)
        // v0.4.9 流畅度优化:拆分循环——进度 500ms(原来 200ms 全量),字幕匹配独立 150ms,
        // 降低主线程状态写入频率与重组压力
        try {
            while (true) {
                delay(500)
                if (playerReleased.get()) break
                posMs = exo.currentPosition
                bufferedMs = exo.bufferedPosition   // v0.3.1: 缓冲进度(灰色条)
                if (loadedCid != null && bridge.getPlayer() == exo) bridge.notifyProgress(posMs, durMs)
                // v0.3 性能修复:进度上报节流(≥4s 或跳跃≥5s 才回调)。
                if (loadedCid == latestCid && mediaReady && exo.isPlaying) {
                    val sec = exo.currentPosition / 1000
                    if (lastReportedSec < 0 || sec - lastReportedSec >= 4 || sec < lastReportedSec) {
                        lastReportedSec = sec
                        saveLoadedProgress(force = false)
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            // v1.0.0 fix: 释放竞态下不再把异常抛到主线程（原来会直接闪退）
            com.bililite.core.BiliLog.e("Player", "进度循环异常，已停止", e)
        } finally {
            try { exo.removeListener(l) } catch (_: Throwable) {}
        }
    }

    // v0.4.13: 二分查找字幕——返回最后一个 toMs < p 的索引(无状态,任意 p 都精确,不受历史游标影响)
    fun findSubtitleIndex(cues: List<SubtitleCue>, p: Long): Int {
        var lo = 0
        var hi = cues.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].toMs < p) lo = mid + 1 else hi = mid
        }
        var i = lo
        while (i > 0 && cues[i - 1].fromMs > p) i--
        return i
    }

    // v0.4.9: 字幕匹配独立循环(150ms,只在有字幕时做匹配,不影响进度 UI 刷新)
    LaunchedEffect(exo) {
        while (true) {
            delay(150)
            if (playerReleased.get()) break
            try {
            if (subtitleOn && subtitleCues.isNotEmpty()) {
                val cues = subtitleCues
                val dur = durMs
                var p = exo.currentPosition
                // v0.4.13 修复"开头把所有字幕过一遍 / 后面没字幕":
                //  ① p 非法(负数/超出视频时长+2s 容差)时沿用上次合法位置,避免 currentPosition 异常时字幕乱跳
                //  ② 改为无状态二分查找,去掉 subIdx 游标——游标在位置大幅跳变(seek/续播/播放器时钟错乱)时
                //     会被推到末尾残留,导致后续字幕永远不匹配("后面应该有字幕的地方没有字幕")
                if (p < 0 || (dur > 0 && p > dur + 2000)) {
                    p = lastSubPos
                } else {
                    lastSubPos = p
                }
                val i = findSubtitleIndex(cues, p)
                val cue = cues.getOrNull(i)?.takeIf { p >= it.fromMs && p < it.toMs }
                val txt = cue?.text ?: ""
                if (txt != currentSubtitle) {
                    // v0.4.8: 首次匹配到字幕时记录诊断日志(验证渲染循环工作)
                    if (txt.isNotEmpty() && currentSubtitle.isEmpty()) {
                        com.bililite.core.BiliLog.i("Player", "字幕开始显示 @${p}ms: ${txt.take(30)}")
                    }
                    currentSubtitle = txt
                }
            } else if (currentSubtitle.isNotEmpty()) {
                currentSubtitle = ""
            }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                com.bililite.core.BiliLog.e("Player", "字幕循环异常，已停止", e)
                break
            }
        }
    }

    // 书签与 AI 时间点绑定 CID。媒体还在取流时，由 prepareSource 一次性消费。
    LaunchedEffect(seekRequest, cid) {
        val target = seekRequest ?: return@LaunchedEffect
        if (target.cid != cid || playerReleased.get()) return@LaunchedEffect
        if (loadedCid == cid) {
            resumePositionMs = target.positionMs
            exoSafe { it.seekTo(target.positionMs) }
        } else {
            pendingPageSeek = target
        }
        onSeekConsumed()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                saveLoadedProgress(force = true)
                val background = ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
                    .getBoolean("background_play", false)
                if (!background) {
                    resumePlaying = false
                    exoSafe { it.pause() }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(exo) {
        onDispose {
            try { saveLoadedProgress(force = true) } catch (_: Throwable) {}
            playerReleased.set(true)
            if (bridge.getPlayer() == exo) {
                bridge.detach()
                com.bililite.plugin.EventBus.post("videoChanged", mapOf("bvid" to "", "cid" to 0L))
            }
            try {
                val view = arflRef.value?.getChildAt(0) as? TextureView
                if (view != null) exo.clearVideoTextureView(view)
                exo.clearVideoSurface()
            } catch (_: Throwable) {}
            try { exo.stop() } catch (_: Throwable) {}
            try { exo.release() } catch (_: Throwable) {}
        }
    }

    // v0.4.4: 播放时屏幕常亮(退出播放页自动清除)
    DisposableEffect(activity) {
        if (activity != null) {
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (activity != null) {
                activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    // v0.4.4: 退出全屏时自动解除屏幕锁定(避免方向被卡在横屏)
    LaunchedEffect(fullscreen) {
        showControls = true
        showSettings = false
        if (!fullscreen) screenLocked = false
    }

    // 单击/双击/三击仲裁
    fun togglePlay() {
        if (loadedCid == latestCid) {
            resumePlaying = !exo.playWhenReady
            exo.playWhenReady = resumePlaying
        }
    }
    fun doBookmark() {
        val actualCid = loadedCid?.takeIf { it > 0L && it == latestCid } ?: return
        if (!mediaReady) return
        onAddBookmark(exo.currentPosition, actualCid)
        showControls = false
    }

    // v2.8.0: 一键截图——抓当前帧 → 落盘 → 入库（外层）→ 顺手写入系统相册。
    fun doScreenshot() {
        val actualCid = loadedCid?.takeIf { it > 0L && it == latestCid } ?: return
        if (!mediaReady || !frameReady) { aiHint = "画面尚未就绪，稍后再试"; return }
        val view = arflRef.value?.getChildAt(0) as? TextureView
        val bmp = try { view?.bitmap } catch (_: Exception) { null }
        if (bmp == null || bmp.width <= 0) {
            bmp?.recycle()
            aiHint = "截图失败：拿不到当前画面"
            return
        }
        val atSec = exo.currentPosition.coerceAtLeast(0L) / 1000
        aiHint = "正在保存截图…"
        playerScope.launch {
            try {
                val albumSaved = onCapture(bmp, actualCid, atSec)
                aiHint = if (albumSaved) "截图已归档并存入相册" else "截图已归档，相册写入失败"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                aiHint = "截图保存失败：${e.message ?: "未知错误"}"
            } finally {
                bmp.recycle()
            }
        }
    }

    // v0.6.6: 按固定步长快进/快退(官方 3/5/10 秒)，到头/到尾钳制在有效范围内
    fun seekByStep(deltaSec: Int) {
        val dur = exo.duration
        val target = if (dur > 0) {
            (exo.currentPosition + deltaSec * 1000L).coerceIn(0L, dur)
        } else {
            (exo.currentPosition + deltaSec * 1000L).coerceAtLeast(0L)
        }
        exo.seekTo(target)
        seekHint = if (deltaSec > 0) "快进 +${deltaSec}s" else "快退 ${deltaSec}s"
    }

    fun sourceNoteText(): String = when (subtitleOrigin) {
        SubtitleOrigin.OFFICIAL_MANUAL -> "依据：B站字幕（人工）"
        SubtitleOrigin.OFFICIAL_AI -> "依据：B站AI字幕"
        SubtitleOrigin.LOCAL_ASR -> "依据：MiMo 语音识别稿"
        SubtitleOrigin.NONE -> "依据：仅画面"
    }

    fun buildAiLaunch(summary: Boolean): com.bililite.ainotes.AiNotesLaunch {
        val at = exo.currentPosition.coerceAtLeast(0L)
        val fullTranscript = subtitleCues.joinToString("\n") { cue ->
            "[${fmtTime(cue.fromMs.coerceAtLeast(0L) / 1000)}] ${cue.text}"
        }
        // v2.8.0: 长讲稿覆盖策略重写（参照 BiliLearn-AI 的分段思路）。
        // 旧实现把讲稿粗分成 6 桶、每桶只取 4000 字符——90 分钟的课有一大半内容根本没进模型。
        // 现在先按 6000 字符切块（行边界断开），每块内部均匀采样到配额：
        // 覆盖依旧均摊到全片，但任何一块都不会整块丢失；总量 80k（后端上限）以内时全量直传。
        val summaryTranscript = if (fullTranscript.length <= 78_000) fullTranscript else {
            val blocks = com.bililite.ainotes.chunkTranscriptForCoverage(fullTranscript, 6_000)
            val perBlockQuota = (74_000 / blocks.size).coerceAtLeast(2_000)
            blocks.mapIndexed { index, block ->
                if (block.length <= perBlockQuota) block
                else com.bililite.ainotes.sampleBlockUniformly(block, perBlockQuota)
            }.joinToString("\n[段间省略，时间戳保持连续]\n")
        }
        val localContext = subtitleCues.asSequence()
            .filter { it.fromMs <= at + 15_000 && it.toMs >= at - 60_000 }
            .joinToString("\n") { cue -> "[${fmtTime(cue.fromMs.coerceAtLeast(0L) / 1000)}] ${cue.text}" }
        // 视频总结只依据字幕，不需要画面：不截图、不落盘，避免无谓开销与隐私风险。
        val bitmap = if (summary) null else try {
            val view = if (frameReady && loadedCid == cid) arflRef.value?.getChildAt(0) as? TextureView else null
            val source = view?.bitmap
            if (source == null) null else {
                val longest = maxOf(source.width, source.height)
                if (longest <= 960) source else {
                    val ratio = 960.0 / longest.toDouble()
                    val scaled = android.graphics.Bitmap.createScaledBitmap(
                        source,
                        (source.width * ratio).toInt().coerceAtLeast(1),
                        (source.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== source) source.recycle()
                    scaled
                }
            }
        } catch (_: Exception) { null }
        // v2.1.1 fix: 必须用当前分P cid，切分P后笔记线程与总结缓存才不会串台。
        // 本层 Player 只持有当前分P的 cid（外层若有多分P会在切换时重建本层），
        // 因此这里直接以 cid 为当前分P；partLabel 由外层在跨分P场景追加。
        val activeCid = cid
        val partLabel = ""
        return com.bililite.ainotes.AiNotesLaunch(
            bvid = bvid,
            cid = activeCid,
            title = title,
            positionMs = at,
            subtitleText = if (summary) summaryTranscript else localContext,
            summarySubtitleText = summaryTranscript,
            frame = bitmap,
            startWithSummary = summary,
            // v0.9.0: 标注总结依据，让用户知道这份笔记建立在什么材料上
            sourceNote = if (summary) sourceNoteText() else null,
            partLabel = partLabel
        )
    }

    // v0.9.0: 静默抽帧改为「分批」——agnes 单请求最多 4 张图，只抽 4 帧会漏掉大半内容。
    // 准确档：3 批 × 4 帧 = 12 帧，均匀覆盖前/中/后段；快速档：1 批 4 帧。
    // 不落盘、不展示给用户；512px + JPEG 70 足够看清板书与字幕。
    suspend fun extractSummaryFrames(): List<List<ByteArray>> = withContext(Dispatchers.IO) {
        val source = url.removePrefix("dash:").substringBefore('|')
        if (source.isBlank()) return@withContext emptyList()
        val retriever = android.media.MediaMetadataRetriever()
        val batches = mutableListOf<List<ByteArray>>()
        try {
            // B 站在线流需要 Referer/UA 鉴权，否则 403 抽帧失败
            val headers = java.util.HashMap<String, String>()
            if (!source.startsWith("file://")) {
                headers["Referer"] = "https://www.bilibili.com/"
                headers["User-Agent"] = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"
                try {
                    val cookie = com.bililite.core.LoginSession.cookieString(ctx)
                    if (cookie.isNotBlank()) headers["Cookie"] = cookie
                } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
            }
            if (source.startsWith("file://")) {
                retriever.setDataSource(ctx, android.net.Uri.parse(source))
            } else {
                retriever.setDataSource(source, headers)
            }
            val durMs = (retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L)
            if (durMs <= 0) return@withContext emptyList()
            val batchCount = if (summaryPrecision == 1) 3 else 1
            val perBatch = 4
            val total = batchCount * perBatch
            for (b in 0 until batchCount) {
                val batch = mutableListOf<ByteArray>()
                for (i in 1..perBatch) {
                    val k = b * perBatch + i
                    val atMs = durMs * k / (total + 1)
                    val frame = try {
                        retriever.getFrameAtTime(atMs * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } catch (_: Exception) { null } ?: continue
                    val longest = maxOf(frame.width, frame.height)
                    val thumb = if (longest <= 512) frame else {
                        val ratio = 512.0 / longest
                        val scaled = android.graphics.Bitmap.createScaledBitmap(frame,
                            (frame.width * ratio).toInt().coerceAtLeast(1),
                            (frame.height * ratio).toInt().coerceAtLeast(1), true)
                        frame.recycle()
                        scaled
                    }
                    val bytes = java.io.ByteArrayOutputStream().use { out ->
                        thumb.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, out)
                        out.toByteArray()
                    }
                    if (!thumb.isRecycled) thumb.recycle()
                    batch += bytes
                }
                if (batch.isNotEmpty()) batches += batch
            }
        } catch (_: Exception) {
        } finally {
            try { retriever.release() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
        }
        batches
    }

    // v0.9.0: ASR 主体抽成 suspend——「生成字幕」和「总结前补讲稿」共用同一套逻辑
    suspend fun runAsrGeneration(announce: Boolean = true) {
        // 边识别边收集：每出一句就上屏并保存，不用等全部完成
        val liveCues = mutableListOf<com.bililite.ainotes.AudioAsrSubtitles.Cue>()
        var savedAt = 0
        // v0.8.2: 上屏每句都做；落盘节流（每 8 条或结束时），避免每句都写文件拖慢识别
        fun flushLive(saveNow: Boolean = false) {
            if (liveCues.isEmpty()) return
            if (latestCid == cid && loadedCid == cid && !playerReleased.get()) {
                subtitleCues = liveCues.map { SubtitleCue(it.fromMs, it.toMs, it.text) }
                hasSubtitle = true
                hasAiSubtitle = true
                subtitleOrigin = SubtitleOrigin.LOCAL_ASR
            }
            if (saveNow || liveCues.size - savedAt >= 8) {
                savedAt = liveCues.size
                com.bililite.ainotes.AiSubtitleCache.save(ctx, bvid, cid,
                    liveCues.map { com.bililite.ainotes.AiSubtitleCache.Cue(it.fromMs, it.toMs, it.text) })
            }
        }
        try {
            // v2.1 feat: 云端记忆 —— 先查 Workers 有没有本视频(按 BV号:分Pcid)的现成 ASR 字幕，有就直接显示
            val asrCacheKey = bvid + ":" + cid
            val cachedAsr = com.bililite.core.BackendApi.cacheGet(ctx, "asr", asrCacheKey)
            if (!cachedAsr.isNullOrBlank()) {
                try {
                    val arr = org.json.JSONArray(cachedAsr)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val cue = com.bililite.ainotes.AudioAsrSubtitles.Cue(
                            o.optLong("fromMs"), o.optLong("toMs"), o.optString("text"))
                        liveCues += cue
                        asrCueCount = liveCues.size
                        flushLive()
                    }
                } catch (_: Exception) {
                }
                if (liveCues.isNotEmpty()) {
                    flushLive(saveNow = true)
                    subtitleOn = true
                    if (announce) aiHint = "已载入云端记忆字幕 ${subtitleCues.size} 条（免生成）"
                    return
                }
            }
            val result = com.bililite.ainotes.AudioAsrSubtitles.generate(
                ctx = ctx,
                localPath = localPath,
                audioUrl = audioUrlForAsr.ifBlank { null },
                onProgress = { p ->
                    asrProgress = p
                    asrStage = when {
                        p < 20 -> "下载音频"
                        p < 45 -> "解码音频"
                        p < 55 -> "切分语句"
                        else -> "识别语音"
                    }
                },
                onCue = { cue ->
                    liveCues += cue
                    asrCueCount = liveCues.size
                    flushLive()          // 生成多少显示多少
                }
            )
            flushLive(saveNow = true)
            // v2.1 feat: 生成成功后写入云端记忆（key=BV号:cid，180 天内所有用户共享）
            if (liveCues.isNotEmpty()) {
                try {
                    val arr = org.json.JSONArray()
                    liveCues.forEach {
                        arr.put(org.json.JSONObject()
                            .put("fromMs", it.fromMs).put("toMs", it.toMs).put("text", it.text))
                    }
                    com.bililite.core.BackendApi.cachePut(ctx, "asr", asrCacheKey, arr.toString())
                } catch (_: Exception) {
                }
            }
            subtitleOn = true
            if (announce) aiHint = "已生成 ${subtitleCues.size} 条 AI 字幕（实验性，已本地保存）"
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: com.bililite.ainotes.AiNotesException) {
            // 透传真实错误（如 401 Invalid Key），让用户一眼看到原因
            aiHint = e.message ?: "字幕生成失败"
            flushLive(saveNow = true)
        } catch (_: Exception) {
            aiHint = "字幕生成失败，请重试"
            flushLive(saveNow = true)
        } finally {
            // 中途退出/取消时，把最后几条还没落盘的字幕补存，避免白识别
            if (liveCues.size > savedAt) flushLive(saveNow = true)
            aiSubtitleGenerating = false
            asrStage = ""
        }
    }

    // v0.8.1: 为无字幕视频生成 AI 字幕（读音频 ASR，边识别边显示）
    fun hasOfficialSubtitle(): Boolean =
        subtitleOrigin == SubtitleOrigin.OFFICIAL_MANUAL || subtitleOrigin == SubtitleOrigin.OFFICIAL_AI

    fun generateAiSubtitle() {
        if (aiSubtitleGenerating || !mediaReady || loadedCid != latestCid) return
        // v0.9.0: 官方字幕（人工 / 官方 AI 字幕）优先，绝不用 MiMo 识别稿覆盖
        if (hasOfficialSubtitle()) {
            aiHint = "该视频已有 B 站字幕，无需语音识别"
            return
        }
        aiSubtitleGenerating = true
        asrProgress = 0; asrCueCount = 0; asrStage = "准备音频"
        aiHint = ""
        aiSubJob = playerScope.launch { runAsrGeneration() }
    }

    /**
     * v0.9.0: 总结前确保有可用的讲稿。
     * 规则：B 站官方字幕（人工 / 官方 AI 字幕）优先，存在就直接用，绝不覆盖；
     * 只有官方完全没有字幕轨时，才调 MiMo 语音识别，并把识别稿作为总结依据。
     */
    suspend fun ensureTranscriptForSummary(): Boolean {
        if (subtitleCues.isNotEmpty()) return true
        if (aiSubtitleGenerating) {
            // 已有识别任务在跑，等它结束（最多等 3 分钟，避免异常时卡死）
            var waited = 0
            while (aiSubtitleGenerating && waited < 180_000) {
                kotlinx.coroutines.delay(200); waited += 200
            }
            if (subtitleCues.isNotEmpty()) return true
        }
        aiSubtitleGenerating = true
        asrProgress = 0; asrCueCount = 0; asrStage = "准备音频"
        try {
            runAsrGeneration(announce = false)
        } finally {
            aiSubtitleGenerating = false
            asrStage = ""
        }
        return subtitleCues.isNotEmpty()
    }

    // v3.5.2：一键学习总结（AI 岛 / BiliLearn 统一入口）
    fun triggerLearnSummary() {
        if (funMode) { aiHint = "娱乐模式下不提供 AI 功能，切回首页看视频即可使用"; return }
        exo.pause()
        aiHint = "正在准备字幕…"
        aiSummaryJob?.cancel()
        aiSummaryJob = playerScope.launch {
            try {
                if (subtitleCues.isEmpty()) {
                    aiHint = "无字幕，正在识别语音…"
                    ensureTranscriptForSummary()
                }
                aiHint = ""
                if (subtitleCues.isEmpty()) {
                    aiHint = "没有可用字幕，无法生成学习笔记"
                    return@launch
                }
                val transcript = subtitleCues.joinToString("\n") { cue ->
                    val sec = cue.fromMs.coerceAtLeast(0L) / 1000
                    val stamp = String.format(java.util.Locale.ROOT, "%02d:%02d:%02d",
                        sec / 3600, sec / 60 % 60, sec % 60)
                    "[$stamp] ${cue.text}"
                }
                onOpenLearn(transcript)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                aiHint = "学习笔记打开失败：${e.message ?: "未知错误"}"
            }
        }
    }
    var lastSummaryTrigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(summaryTrigger, mediaReady, loadedCid) {
        if (summaryTrigger > 0 && summaryTrigger != lastSummaryTrigger && mediaReady && loadedCid != null) {
            lastSummaryTrigger = summaryTrigger
            triggerLearnSummary()
        }
    }

    // v0.4.4: 全屏屏幕锁定——锁定时固定横屏方向,防止误旋转
    // v2.8.0 fix: 解锁分支原来写的是同一个值（SENSOR_LANDSCAPE），解锁永远不生效；
    // 改回 FULL_USER 才能真正恢复自由旋转。
    fun toggleScreenLock() {
        screenLocked = !screenLocked
        activity?.requestedOrientation = if (screenLocked) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
    }

    // 倍速生效：长按 2x 优先，否则用用户设置的速度
    LaunchedEffect(speed, longPressBoost) {
        exoSafe { it.setPlaybackSpeed(if (longPressBoost) 2.0f else speed) }
        // v0.3.1: 记住倍速(变速不变调,media3 setPlaybackSpeed 本身保持音调)
        if (!longPressBoost) {
            ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).edit()
                .putFloat("speed", speed).apply()
        }
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(0.5f, 4f)
        val base = if (scale >= 1f) {
            Offset((offset.x + panChange.x).coerceIn(
                -ctx.resources.displayMetrics.widthPixels * (scale - 1f) / 2f,
                ctx.resources.displayMetrics.widthPixels * (scale - 1f) / 2f),
                (offset.y + panChange.y).coerceIn(
                    -ctx.resources.displayMetrics.heightPixels * (scale - 1f) / 2f,
                    ctx.resources.displayMetrics.heightPixels * (scale - 1f) / 2f))
        } else {
            // 缩小时仍允许平移，范围限制在缩放余量内
            Offset((offset.x + panChange.x).coerceIn(-200f, 200f),
                   (offset.y + panChange.y).coerceIn(-200f, 200f))
        }
        offset = base
        val isZoomed = (scale - 1f).absoluteValue > 0.01f
        if (isZoomed != zoomed) { zoomed = isZoomed; onZoomChanged(isZoomed) }
    }

    // 外部触发撤销缩放（返回手势）
    LaunchedEffect(resetZoomTrigger) {
        if (resetZoomTrigger > 0) {
            scale = 1f
            offset = Offset.Zero
            zoomed = false
            onZoomChanged(false)
        }
    }

    val playerError = cidError.ifBlank { err }
    BoxWithConstraints(modifier.background(Color.Black)) {
        val actionSize = ((maxWidth - 16.dp) / 7f).coerceIn(28.dp, 48.dp)
        val controlsHeight = actionSize + 42.dp
        // v1.1.3: 原来只有 url 为空（还没拿到地址）时才渲染错误态，导致「起播超时」
        // 「播放中断」这类 url 非空的失败完全看不到提示，用户只能对着黑屏。
        // 现在未出画面时的错误也在这里显示。
        // 统一 transform 容器：TextureView + 手势层都在其内，避免双重缩放
        // v0.4.20: 仅全屏允许缩放;且缩放/平移统一由 transformable 处理(支持连续多次缩放)
        Box(Modifier.fillMaxSize().padding(bottom = if (fullscreen) 0.dp else controlsHeight)
            .graphicsLayer {
                scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
            }
            .transformable(transformState, enabled = fullscreen && !screenLocked)
        ) {
            // 视频容器：AspectRatioFrameLayout(FIT) 保持原比例，TextureView 不被拉伸
            // v0.3: keepScreenOn——学习播放中屏幕保持常亮不息屏
            AndroidView(
                factory = { c ->
                    androidx.media3.ui.AspectRatioFrameLayout(c).apply {
                        resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        addView(TextureView(c).apply {
                            layoutParams = android.widget.FrameLayout.LayoutParams(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                        }, 0)
                        setBackgroundColor(android.graphics.Color.BLACK)
                        arflRef.value = this
                    }
                },
                update = { arfl ->
                    arfl.setAspectRatio(videoAspect)
                    val tv = arfl.getChildAt(0) as? TextureView
                    if (tv != null) {
                        try { exo.setVideoTextureView(tv) } catch (_: Throwable) {}
                    }
                },
                // v1.0.0 fix: 视图销毁前主动解绑，避免 ExoPlayer 向已释放的 SurfaceTexture 渲染
                onRelease = { arfl ->
                    try {
                        (arfl.getChildAt(0) as? TextureView)?.let { exo.clearVideoTextureView(it) }
                        if (arflRef.value === arfl) arflRef.value = null
                        arfl.removeAllViews()
                    } catch (_: Throwable) {}
                },
                modifier = Modifier.fillMaxSize()
            )
            // v0.4.4: 字幕显示层——手动渲染,底部白字黑边
            // v0.4.9: 字号三档 + 位置(底/中/上)可调
            // v3.2.0：画面弹幕层（学习视频只放 UP 主弹幕，娱乐模式全放）
            if (danmakuOn) {
                val shown = remember(danmakuAll, danmakuEveryone) {
                    if (danmakuEveryone) danmakuAll else danmakuAll.filter { it.isUp }
                }
                DanmakuOverlay(
                    items = shown,
                    positionProvider = { exo.currentPosition },
                    enabled = mediaReady && !playerReleased.get() && !screenLocked,
                    modifier = Modifier.fillMaxSize().padding(top = if (fullscreen) 0.dp else 8.dp),
                    config = dmConfig,
                    speedProvider = { speed },
                )
            }
            if (subtitleOn && hasSubtitle && currentSubtitle.isNotEmpty()) {
                // v0.4.20: 平板字幕放大 3 倍,手机保持原大小(按设备区分)
                val isTabletDevice = ctx.resources.configuration.smallestScreenWidthDp >= 600
                val subScale = if (isTabletDevice) 3 else 1
                val subFontSize = when (subSize) {
                    0 -> (13 * subScale).sp
                    2 -> (19 * subScale).sp
                    else -> (15 * subScale).sp
                }
                val subAlign = when (subPos) { 1 -> Alignment.Center; 2 -> Alignment.TopCenter; else -> Alignment.BottomCenter }
                val subPadding = when (subPos) { 1 -> 48.dp; 2 -> 36.dp; else -> 12.dp }
                Box(
                    Modifier.fillMaxWidth().align(subAlign)
                        .padding(horizontal = 16.dp, vertical = subPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        currentSubtitle,
                        color = Color.White,
                        fontSize = subFontSize,
                        modifier = Modifier
                            .background(Color(0x99000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            // v1.1.3: 起播进度覆盖层。
            // 有些视频的索引（moov）有好几 MB，弱网下要几十秒才能出第一帧。原来这段时间
            // 就是纯黑屏，用户会以为卡死然后退出。现在明确告诉用户「在加载、等了多久」，
            // 超过 25 秒再补一句原因，避免误判。
            if (playerError.isBlank() && !frameReady) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            color = Color.White, strokeWidth = 2.dp,
                            modifier = Modifier.size(30.dp))
                        if (slowStart) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (waitedSec >= 25)
                                    "正在加载 · 已等待 $waitedSec 秒\n该视频索引较大，首次起播较慢"
                                else "正在加载 · 已等待 $waitedSec 秒",
                                color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp,
                                lineHeight = 18.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        if (slowStartNote.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(slowStartNote, color = Color(0xFF8FD4FF), fontSize = 12.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
            // 手势捕获层（覆盖在视频上，捕获 tap / drag）
            Box(Modifier.fillMaxSize()
                .pointerInput(zoomed, screenLocked) {
                    if (screenLocked || zoomed) {
                        // v0.4.20: 缩放状态下，平移/缩放统一交给 transformable 处理，
                        // 这里不再用 detectDragGestures 抢手势，避免与 transformable 冲突导致
                        // "缩放后无法继续缩放"。此处只做空实现(手势由上层 transformable 接管)。
                    } else {
                        // 非缩放状态:上/下滑 = 左亮度/右音量;左/右滑 = 进度 seek(全屏)。
                        // v0.4.4:改用 detectDragGestures 判定主轴,新增全屏左右拖动进度。
                        var dragSide: Int? = null   // 0 亮度 1 音量 2 进度
                        var startBrightness = 0f
                        var startVolLevel = 0f
                        var lastVolIndex = -1
                        var startSeekMs = 0L
                        var horizAccum = 0f
                        var vertAccum = 0f
                        var brightAccum = 0f
                        var volAccum = 0f
                        var startX = 0f
                        detectDragGestures(
                            onDragStart = { start ->
                                dragSide = null
                                startX = start.x
                                startBrightness = activity?.window?.attributes?.screenBrightness ?: 0f
                                startVolLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
                                lastVolIndex = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                startSeekMs = exo.currentPosition
                                brightAccum = 0f; volAccum = 0f
                                horizAccum = 0f; vertAccum = 0f
                            },
                            onDrag = { change, dragAmount ->
                                horizAccum += dragAmount.x
                                vertAccum += dragAmount.y
                                if (dragSide == null) {
                                    dragSide = when {
                                        kotlin.math.abs(horizAccum) > kotlin.math.abs(vertAccum) -> 2  // 左右滑 = 调进度(手机/平板/全屏均生效)
                                        kotlin.math.abs(vertAccum) > kotlin.math.abs(horizAccum) ->
                                            if (startX < size.width / 2f) 0 else 1
                                        else -> null
                                    }
                                }
                                change.consume()
                                when (dragSide) {
                                    2 -> {
                                        // v0.6.5:改为官方式"按秒数增减"精准调进度。
                                        // 旧逻辑(horizAccum/size.width*durMs)划一屏=跳过整个视频时长,
                                        // 10分钟视频划半屏就跳5分钟,精度极差。现改为固定秒数/屏,
                                        // 与视频总时长无关:小距离滑动只调几秒,便于精准定位。
                                        if (durMs > 0) {
                                            val secondsPerScreen = 60f   // 划过整屏宽度 ≈ ±60秒
                                            val deltaSec = (horizAccum / size.width * secondsPerScreen).toLong()
                                            val target = (startSeekMs + deltaSec * 1000L).coerceIn(0L, durMs)
                                            exo.seekTo(target)
                                            posMs = target
                                            indicator = "秒数" to deltaSec.toInt()
                                        }
                                    }
                                    0 -> {
                                        brightAccum += -dragAmount.y
                                        val frac = (brightAccum / size.height).coerceIn(-1f, 1f)
                                        val eased = frac * (1f - 0.25f * frac.absoluteValue)
                                        val target = (startBrightness + eased * 0.75f).coerceIn(0.01f, 1f)
                                        activity?.window?.apply { val lp = attributes; lp.screenBrightness = target; attributes = lp }
                                        indicator = "亮度" to (target * 100).toInt()
                                    }
                                    1 -> {
                                        volAccum += -dragAmount.y
                                        val frac = (volAccum / size.height).coerceIn(-1f, 1f)
                                        val eased = if (frac >= 0) frac * frac else -(frac * frac)
                                        val level = (startVolLevel + eased).coerceIn(0f, 1f)
                                        val idx = (level * maxVol).toInt().coerceIn(0, maxVol)
                                        if (idx != lastVolIndex) {
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                                            lastVolIndex = idx
                                        }
                                        indicator = "音量" to (level * 100).toInt()
                                    }
                                }
                            },
                            onDragEnd = { dragSide = null; indicator = null },
                            onDragCancel = { dragSide = null; indicator = null }
                        )
                    }
                }
                .pointerInput(fullscreen, screenLocked) {
                    // v0.4.4: 单击仅显隐控制条(避免误触暂停) + 双击播放/暂停 + 长按临时2倍速
                    detectTapGestures(
                        onTap = {
                            if (fullscreen) showControls = !showControls
                        },
                        onDoubleTap = { if (!screenLocked) togglePlay() },
                        onLongPress = {
                            if (!screenLocked) {
                                longPressBoost = true
                                indicator = "倍速" to 200
                            }
                        },
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                if (longPressBoost) {
                                    longPressBoost = false
                                    indicator = null
                                }
                            }
                        }
                    )
                }
            )
        }

        if (playerError.isNotBlank() && !frameReady) {
            Box(Modifier.fillMaxSize().padding(bottom = if (fullscreen) 0.dp else controlsHeight),
                contentAlignment = Alignment.Center) {
                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(playerError, color = Color.White, fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    TextButton(onClick = {
                        if (cidError.isNotBlank()) onRetryCid()
                        else { stallRetried = false; retryToken++ }
                    }) { Text("重试", color = Color.White) }
                }
            }
        }

        // 亮度/音量/倍速/进度指示器。倍速提示显示在顶部,其余(亮度/音量/进度)居中。
        indicator?.let { (label, pct) ->
            Surface(color = Color(0xAA000000), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(if (label == "倍速") Alignment.TopCenter else Alignment.Center)
                    .then(if (label == "倍速") Modifier.padding(top = 16.dp) else Modifier)) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (label == "倍速") {
                        Text("2x", color = Color.White, fontSize = 28.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    } else if (label == "秒数") {
                        // v0.6.5:左右滑动按秒数精准调进度,显示 ±N秒 + 目标时间点
                        val sign = if (pct >= 0) "+" else "−"
                        Text("${sign}${kotlin.math.abs(pct)} 秒", color = Color.White, fontSize = 26.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        val curSec = posMs / 1000
                        val mm = (curSec / 60).toString().padStart(2, '0')
                        val ss = (curSec % 60).toString().padStart(2, '0')
                        Text("→ $mm:$ss", color = Color(0xCCFFFFFF), fontSize = 14.sp)
                    } else if (label == "进度") {
                        // 兼容旧分支(进度条百分比),保留不删
                        Text("进度", color = Color.White, fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.width(120.dp).height(4.dp).background(Color(0x40FFFFFF), RoundedCornerShape(2.dp))) {
                            Box(Modifier.fillMaxWidth((pct / 100f).coerceIn(0f, 1f)).height(4.dp)
                                .background(Color.White, RoundedCornerShape(2.dp)))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("$pct%", color = Color.White, fontSize = 14.sp)
                    } else {
                        // v3.0.0: bdFun TeakUI 的 LevelGlyph——亮度/音量连续变化图标
                        com.bililite.core.LevelGlyph(
                            brightness = label == "亮度",
                            value = pct / 100f,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("$pct%", color = Color.White, fontSize = 14.sp)
                    }
                }
            }
        }

        // v0.6.6: 快进/快退点按提示（居中，短暂显示）
        seekHint?.let { hint ->
            Surface(color = Color(0xAA000000), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center)) {
                Text(hint, color = Color.White, fontSize = 22.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp))
            }
        }
        // v0.8.1: AI 字幕生成进度——常驻显示，百分比 + 阶段 + 已生成条数（不再 1.8s 消失）
        if (aiSubtitleGenerating) {
            Surface(color = Color(0xE6000000), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center)) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("AI 字幕生成中 · 实验性", color = Color.White, fontSize = 16.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("$asrStage · $asrProgress%", color = Color(0xFFBBBBBB), fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { asrProgress / 100f },
                        modifier = Modifier.width(200.dp).height(6.dp),
                        color = Color(0xFF00A1D6), trackColor = Color(0x44FFFFFF))
                    Spacer(Modifier.height(10.dp))
                    Text("已生成 $asrCueCount 条字幕", color = Color.White, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("实验性功能：识别可能有错漏，可随时退出", color = Color(0xFF888888), fontSize = 11.sp)
                }
            }
        }
        // v0.6.7: AI 抽帧/字幕生成结果提示（居中偏上，短暂显示）
        if (aiHint.isNotEmpty()) {
            Surface(color = Color(0xDD000000), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center)) {
                Text(aiHint, color = Color.White, fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }

        // v0.4.4: 全屏顶部控制栏——左上角退出全屏 + 屏幕锁定(仅全屏且控制条可见时显示)
        if (fullscreen && showControls) {
            Row(Modifier.align(Alignment.TopStart).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleFullscreen) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "退出全屏",
                        tint = Color.White, modifier = Modifier.size(26.dp))
                }
                IconButton(onClick = { toggleScreenLock() }) {
                    Icon(if (screenLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = if (screenLocked) "解除锁定" else "锁定屏幕",
                        tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }

        // 撤销缩放按钮
        if (zoomed) {
            TextButton(onClick = { scale = 1f; offset = Offset.Zero; zoomed = false; onZoomChanged(false) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp)) {
                Text("撤销缩放", color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.background(Color(0xAA000000), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }

        // 自定义控制条（还原 Media3 官方观感：底部渐变 + 时间分置 + 进度条居中）
        if (!fullscreen || showControls) {
            val pct = if (durMs > 0) (if (scrubbing) scrubPos else posMs.toFloat() / durMs.toFloat()) else 0f
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .then(if (fullscreen) Modifier.background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xCC000000), Color(0xE6000000))
                    )
                ) else Modifier.background(Color(0xFF111318)))
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    // 时间行：当前时间 左 / 总时长 右（官方样式）
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtTime((if (scrubbing) (scrubPos * durMs).toLong() else posMs) / 1000),
                            color = Color.White, fontSize = 12.sp)
                        Spacer(Modifier.weight(1f))
                        Text(fmtTime(durMs / 1000), color = Color.White, fontSize = 12.sp)
                    }
                    // 进度条：细线样式（非粗杠），点击/拖动指哪打哪，松手精确 seek
                    // v0.3.1: 灰色缓冲进度 + 已看进度
                    SlimProgressBar(
                        progress = pct,
                        buffered = if (durMs > 0) (bufferedMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        onSeek = { v ->
                            scrubbing = true
                            scrubPos = v
                            if (durMs > 0) exo.seekTo((v * durMs).toLong())
                        },
                        onSeekFinished = {
                            if (durMs > 0) exo.seekTo((scrubPos * durMs).toLong())
                            scrubbing = false
                        },
                        modifier = Modifier.fillMaxWidth().height(24.dp)
                    )
                    // 按钮行：播放/暂停 + 书签 + 倍速 + 画质 .. 全屏
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { togglePlay() }, modifier = Modifier.size(actionSize), enabled = loadedCid == cid) {
                            if (isPlaying) {
                                Row(modifier = Modifier.semantics { contentDescription = "暂停" },
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    repeat(2) {
                                        Box(Modifier.size(width = 6.dp, height = 22.dp)
                                            .clip(androidx.compose.foundation.shape.CircleShape).background(Color.White))
                                    }
                                }
                            } else {
                                Icon(androidx.compose.ui.res.painterResource(com.bililite.app.R.drawable.bdfun_fs_play),
                                    contentDescription = "播放", tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                        // v0.6.6: 快退 / 快进（步长可调，点步长文字弹菜单 3/5/10 秒）
                        IconButton(onClick = { seekByStep(-seekStepSec) }, modifier = Modifier.size(actionSize), enabled = mediaReady) {
                            Text("−${seekStepSec}s", color = Color.White, fontSize = 12.sp)
                        }
                        IconButton(onClick = { seekByStep(seekStepSec) }, modifier = Modifier.size(actionSize), enabled = mediaReady) {
                            Text("+${seekStepSec}s", color = Color.White, fontSize = 12.sp)
                        }
                        IconButton(onClick = { doBookmark() }, modifier = Modifier.size(actionSize), enabled = mediaReady && cid > 0L) {
                            Icon(Icons.Filled.BookmarkBorder, contentDescription = "标记",
                                tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        // v2.8.0: 一键截图——抓当前帧存档并写入系统相册
                        IconButton(onClick = { doScreenshot() }, modifier = Modifier.size(actionSize), enabled = mediaReady) {
                            Icon(Icons.Filled.PhotoCamera, contentDescription = "截图",
                                tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        // v3.4.0：学习总结唯一入口。菜单项与提醒弹窗都调它，避免两条路径分叉。
                        val startLearnSummary: () -> Unit = { triggerLearnSummary() }
                        Box {
                            TextButton(onClick = {
                                // v2.0 fix: 游客点 AI 只给提示，不打开菜单
                                // v3.4.0：娱乐模式下整块 AI 关闭——没有总结、没有答疑、没有字幕识别。
                                if (funMode) aiHint = "娱乐模式下不提供 AI 功能，切回首页看视频即可使用"
                                else if (aiGuestBlocked) aiHint = "游客模式无法使用 AI 功能，请先登录"
                                else showAiMenu = true
                            }, enabled = !funMode && cid > 0 && bvid.isNotBlank() && mediaReady && loadedCid == cid,
                                modifier = Modifier.size(actionSize), contentPadding = PaddingValues(0.dp)) {
                                Text("AI", color = when {
                                    funMode -> Color.LightGray
                                    cid > 0 -> com.bililite.core.C.brand2
                                    else -> Color.LightGray
                                },
                                    fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                            }
                            DropdownMenu(expanded = showAiMenu, onDismissRequest = { showAiMenu = false }) {
                                DropdownMenuItem(text = { Text("问此刻") }, enabled = loadedCid == cid,
                                    onClick = {
                                        showAiMenu = false
                                        exo.pause()
                                        onOpenAi(buildAiLaunch(false))
                                    })
                                // v3.3.0: 「视频总结」不再开旧的那套 AI 线程——
                                // 统一走 BiliLearn：结构化章节 + 时间戳跳转 + 自测 + 答疑，
                                // 生成完用户再决定要不要存成 LaTeX。
                                // v2.8.0: 深度笔记（分段 Map-Reduce，参照 BiliLearn-AI）
                                // 长视频讲稿按 6000 字符切块逐段成笔记，再汇总成结构化总笔记。
                                DropdownMenuItem(text = { Text("深度笔记（分段学习）") },
                                    enabled = aiSummaryJob?.isActive != true, onClick = {
                                    showAiMenu = false
                                    exo.pause()
                                    aiHint = "正在准备深度笔记…"
                                    aiSummaryJob = playerScope.launch {
                                        try {
                                            if (subtitleCues.isEmpty()) {
                                                aiHint = "无字幕，正在识别语音…"
                                                ensureTranscriptForSummary()
                                            }
                                            if (subtitleCues.isEmpty()) {
                                                aiHint = "没有可用讲稿，无法生成深度笔记"
                                                return@launch
                                            }
                                            val fullTranscript = subtitleCues.joinToString("\n") { cue ->
                                                "[${fmtTime(cue.fromMs.coerceAtLeast(0L) / 1000)}] ${cue.text}"
                                            }
                                            val base = buildAiLaunch(true)
                                            val store = com.bililite.ainotes.AiNotesStore(ctx)
                                            val client = com.bililite.ainotes.AiClient(store)
                                            com.bililite.ainotes.generateDeepNotes(
                                                client, base, fullTranscript
                                            ) { stage -> aiHint = stage }
                                            aiHint = ""
                                            // generateDeepNotes 的每一步都已落库（分节笔记 + 汇总），
                                            // 这里直接以非总结模式打开线程，用户看到完整过程与最终笔记。
                                            onOpenAi(base.copy(
                                                startWithSummary = false,
                                                frame = null,
                                                summaryFrameBatches = emptyList()))
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (e: com.bililite.ainotes.AiNotesException) {
                                            aiHint = e.message ?: "深度笔记生成失败"
                                        } catch (e: Exception) {
                                            aiHint = "深度笔记生成失败：${e.message ?: "未知错误"}"
                                        }
                                    }
                                })
                                // v3.0.0: BiliLearn 学习笔记（教材精编：章节/自测/脑图/复盘/答疑）
                                DropdownMenuItem(text = { Text("视频总结 · BiliLearn 学习笔记") },
                                    enabled = aiSummaryJob?.isActive != true, onClick = {
                                    showAiMenu = false
                                    // v3.4.0：首次先说明「笔记在 BiliLearn 里，也会抄一份进 LaTeX」。
                                    if (com.bililite.learn.LearnGate.muted(ctx)) startLearnSummary()
                                    else showLearnNotice = true
                                })
                                // v0.7.1: 总结抽帧档位——准确(4帧)/快速(2帧)
                                DropdownMenuItem(text = {
                                    Text("总结画质：${if (summaryPrecision == 1) "准确(12帧)" else "快速(4帧)"}")
                                }, onClick = {
                                    summaryPrecision = if (summaryPrecision == 1) 0 else 1
                                    ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
                                        .edit().putInt("summary_precision", summaryPrecision).apply()
                                    showAiMenu = false
                                })
                                // v2.0 feat: AI 字幕标注为实验性功能（识别可能有错漏）
                                DropdownMenuItem(text = {
                                    Text(when {
                                        aiSubtitleGenerating -> "生成AI字幕…（实验性）"
                                        hasOfficialSubtitle() -> "已有B站字幕，无需识别"
                                        hasAiSubtitle -> "重新生成AI字幕（实验性）"
                                        else -> "生成AI字幕（实验性）"
                                    })
                                }, enabled = !aiSubtitleGenerating && !hasOfficialSubtitle(), onClick = {
                                    showAiMenu = false
                                    generateAiSubtitle()
                                })
                            }
                            if (showLearnNotice) {
                                com.bililite.learn.LearnSummaryNoticeDialog(
                                    onDismiss = { showLearnNotice = false },
                                    onConfirm = { mute ->
                                        if (mute) com.bililite.learn.LearnGate.setMuted(ctx, true)
                                        showLearnNotice = false
                                        startLearnSummary()
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Box {
                            IconButton(onClick = { showSettings = true }, modifier = Modifier.size(actionSize)) {
                                Icon(Icons.Filled.Settings, contentDescription = "播放设置", tint = Color.White)
                            }
                            DropdownMenu(expanded = showSettings, onDismissRequest = { showSettings = false }) {
                                DropdownMenuItem(text = { Text("倍速 · ${speed}x") }, onClick = {
                                    showSettings = false; showSpeedMenu = true
                                })
                                DropdownMenuItem(text = { Text("快进快退 · $seekStepSec 秒") }, onClick = {
                                    showSettings = false; showSeekStepMenu = true
                                })
                                if (qualityList.isNotEmpty() && !playingLocal) {
                                    DropdownMenuItem(text = { Text("画质 · ${currentQnName()}") }, onClick = {
                                        showSettings = false; showQualityMenu = true
                                    })
                                }
                                DropdownMenuItem(
                                    text = { Text(if (danmakuOn) "弹幕 · 已开启" else "弹幕 · 已关闭") },
                                    onClick = {
                                        danmakuOn = !danmakuOn
                                        ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
                                            .edit().putBoolean("danmaku_on", danmakuOn).apply()
                                    })
                                if (danmakuOn) {
                                    DropdownMenuItem(
                                        text = { Text("弹幕范围 · " + if (danmakuEveryone) "全部" else "仅 UP 主") },
                                        onClick = {
                                            danmakuEveryone = !danmakuEveryone
                                            ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
                                                .edit().putBoolean("danmaku_everyone", danmakuEveryone).apply()
                                        })
                                    DropdownMenuItem(
                                        text = { Text("弹幕设置 · 样式与屏蔽") },
                                        onClick = { showSettings = false; showDmSettings = true })
                                }
                                if (hasSubtitle) {
                                    DropdownMenuItem(text = { Text(if (subtitleOn) "字幕 · 已开启" else "字幕 · 已关闭") },
                                        onClick = { showSettings = false; showSubMenu = true })
                                }
                                if (onCache != null && cid > 0L) {
                                    val label = when {
                                        caching -> "缓存中"
                                        localPath != null -> "已缓存 · 选择清晰度"
                                        else -> "离线缓存"
                                    }
                                    DropdownMenuItem(text = { Text(label) }, enabled = !caching,
                                        onClick = { showSettings = false; showCacheQuality = true })
                                }
                            }
                            DropdownMenu(expanded = showSeekStepMenu, onDismissRequest = { showSeekStepMenu = false }) {
                                listOf(3, 5, 10).forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text("${s} 秒", color = if (s == seekStepSec) C.t1 else C.t2) },
                                        onClick = {
                                            seekStepSec = s
                                            ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).edit()
                                                .putInt("seek_step_sec", s).apply()
                                            showSeekStepMenu = false
                                        })
                                }
                            }
                            DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f).forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text("${s}x", color = if (s == speed) com.bililite.core.C.t1 else com.bililite.core.C.t2) },
                                        onClick = { speed = s; showSpeedMenu = false })
                                }
                            }
                            DropdownMenu(expanded = showQualityMenu, onDismissRequest = { showQualityMenu = false }) {
                                qualityList.forEach { (qn, desc) ->
                                    DropdownMenuItem(
                                        text = { Text(desc.ifBlank { qnName(qn) },
                                            color = if (qn == currentQn) com.bililite.core.C.t1 else com.bililite.core.C.t2) },
                                        onClick = {
                                            currentQn = qn
                                            showQualityMenu = false
                                            ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).edit()
                                                .putInt("quality", qn).apply()
                                        })
                                }
                            }
                            DropdownMenu(expanded = showSubMenu, onDismissRequest = { showSubMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(if (subtitleOn) "关闭字幕" else "开启字幕", color = C.t3) },
                                    onClick = { subtitleOn = !subtitleOn })
                                DropdownMenuItem(
                                    text = { Text("字号: ${listOf("小", "中", "大")[subSize]}", color = C.t3) },
                                    onClick = {
                                        subSize = (subSize + 1) % 3
                                        ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).edit()
                                            .putInt("sub_size", subSize).apply()
                                    })
                                DropdownMenuItem(
                                    text = { Text("位置: ${listOf("底部", "中部", "顶部")[subPos]}", color = C.t3) },
                                    onClick = {
                                        subPos = (subPos + 1) % 3
                                        ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE).edit()
                                            .putInt("sub_pos", subPos).apply()
                                    })
                            }
                            DropdownMenu(expanded = showCacheQuality, onDismissRequest = { showCacheQuality = false }) {
                                listOf(
                                    16 to "360P", 32 to "480P", 64 to "720P", 80 to "1080P", 0 to "自动(最高)"
                                ).forEach { (qn, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label, color = com.bililite.core.C.t1, fontSize = 13.sp) },
                                        onClick = { showCacheQuality = false; onCache?.invoke(qn, cid) })
                                }
                            }
                        }
                        IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(actionSize)) {
                            Icon(Icons.Filled.Fullscreen, contentDescription = if (fullscreen) "退出全屏" else "全屏",
                                tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }

        // v0.4.3: 缓存状态/进度提示(顶部小胶囊,缓存完成后自动消失)
        if (cacheMsg.isNotEmpty()) {
            Surface(color = Color(0xCC000000), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)) {
                Text(cacheMsg, color = Color.White, fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }
    }
}

// v0.4.6: OkHttp 客户端单例(原来每次加载/切清晰度都新建,浪费线程池与连接)
private val sharedOkHttp by lazy {
    okhttp3.OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        // v1.1.3: 30s → 45s。部分视频的 mp4 索引(moov)有数 MB，CDN 在传输中偶发停顿，
        // 30 秒读超时会把正常但慢的下载判死，表现为「播放中断 / 一直黑屏」。
        .readTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

/** v1.1.3: 切快速线路前的轻量连通性探测（只取 1KB，2 秒内出结果）。
 *  避免从一个不可达节点跳到另一个不可达节点、白白多等一个超时周期。 */
private fun videoReferer(bvid: String): String =
    if (bvid.isBlank()) "https://www.bilibili.com/" else "https://www.bilibili.com/video/$bvid"

private fun dashReachable(src: String, referer: String = "https://www.bilibili.com/"): Boolean = try {
    // v1.2.0 fix: 原来只探测视频轨；音频轨不可达时切换 DASH 仍会黑屏/无声。
    // 现在视频轨与音频轨都必须在 2 秒内可连通（各取 1KB）。
    val body = src.removePrefix("dash:")
    val parts = body.split("|")
    val urls = listOfNotNull(parts.getOrNull(0), parts.getOrNull(1)).filter { it.isNotBlank() }
    if (urls.isEmpty()) false else urls.all { u ->
        val req = okhttp3.Request.Builder().url(if (u.startsWith("http://")) "https://" + u.substringAfter("http://") else u)
            .header("Referer", referer)
            .header("Range", "bytes=0-1023")
            .build()
        val call = sharedOkHttp.newCall(req)
        call.execute().use { it.isSuccessful || it.code == 206 }
    }
} catch (_: Throwable) { false }

private fun applySource(ctx: android.content.Context, e: ExoPlayer, url: String,
                        onError: (String) -> Unit = {},
                        referer: String = "https://www.bilibili.com/") {
    fun https(u: String): String = if (u.startsWith("http://")) "https://" + u.substringAfter("http://") else u

    // v0.4.4 关键修复:统一用 DefaultDataSource(http/https→OkHttp,file://→FileDataSource)。
    val okhttp = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(sharedOkHttp).apply {
        setUserAgent("Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36")
        // 部分 CDN 会校验 Referer 里的视频路径与请求的 BV 号是否一致，只给首页会返回 403
        setDefaultRequestProperties(mapOf("Referer" to referer))
    }
    val ds = androidx.media3.datasource.DefaultDataSource.Factory(ctx, okhttp)

    // v0.4.1: 本地文件(离线缓存)
    if (url.startsWith("file://")) {
        e.setMediaSource(ProgressiveMediaSource.Factory(ds).createMediaSource(MediaItem.fromUri(url)))
        return
    }
    if (url.startsWith("dash:")) {
        val body = url.removePrefix("dash:"); val parts = body.split("|")
        val vUrl = https(parts.getOrNull(0) ?: "")
        val aUrl = https(parts.getOrNull(1) ?: "")
        // video + audio 两个独立 fMP4 流合并（设置 mimeType 帮助识别）
        val videoItem = MediaItem.Builder().setUri(vUrl).setMimeType("video/mp4").build()
        val audioItem = MediaItem.Builder().setUri(aUrl).setMimeType("audio/mp4").build()
        val videoSource = ProgressiveMediaSource.Factory(ds).createMediaSource(videoItem)
        // v1.2.0 fix: MergingMediaSource 遇不可达音轨会失败并黑屏；这里降级为纯视频流，
        // 并通过 onError 让 UI 显示可读提示，而不是停在空白画面。
        val audioSource = try {
            ProgressiveMediaSource.Factory(ds).createMediaSource(audioItem)
        } catch (ex: Exception) {
            com.bililite.core.BiliLog.w("Player", "音轨源创建失败，降级纯视频: ${ex.message}")
            onError("音轨加载失败，已切换为无声播放")
            null
        }
        if (audioSource != null) {
            try {
                e.setMediaSource(androidx.media3.exoplayer.source.MergingMediaSource(videoSource, audioSource))
            } catch (ex: Exception) {
                com.bililite.core.BiliLog.w("Player", "音视频合并失败，降级纯视频: ${ex.message}")
                onError("音视频合并失败，已切换为无声播放")
                e.setMediaSource(videoSource)
            }
        } else {
            e.setMediaSource(videoSource)
        }
    } else {
        e.setMediaSource(ProgressiveMediaSource.Factory(ds).createMediaSource(MediaItem.fromUri(https(url))))
    }
}

/** 一条字幕:起止时间(毫秒)+文本 */
data class SubtitleCue(val fromMs: Long, val toMs: Long, val text: String)

/** B 站 CC 字幕 json → cue 列表(手动渲染用)。
 *  v0.4.5:兼容 from/to 的两种单位——标准为秒(float),个别接口返回毫秒(int)。
 *  v0.4.16 修复"字幕加速":原判定(数值>5000 视为毫秒)对超过 83 分钟的长课程视频失效——
 *  秒字幕 to 超过 5000 被误判毫秒 → 时间轴压缩 1000 倍 → 字幕狂奔。
 *  现按视频时长量级判定:最大 to 超过时长(秒)2 倍才视为毫秒;无时长时退回原逻辑。 */
private fun biliSubtitleToCues(json: String, videoDurSec: Int = 0): List<SubtitleCue> {
    return try {
        val obj = org.json.JSONObject(json)
        val body = obj.optJSONArray("body") ?: return emptyList()
        val raw = (0 until body.length()).mapNotNull { i ->
            val o = body.optJSONObject(i) ?: return@mapNotNull null
            Triple(o.optDouble("from", 0.0), o.optDouble("to", 0.0), o.optString("content", "").trim())
        }.filter { it.third.isNotEmpty() }
        val maxTo = raw.maxOfOrNull { it.second } ?: 0.0
        val inMillis = if (videoDurSec > 0) maxTo > videoDurSec * 2L
                       else maxTo > 5000
        if (inMillis) {
            com.bililite.core.BiliLog.i("Player", "字幕按毫秒解析(maxTo=$maxTo, durSec=$videoDurSec)")
        }
        raw.map { (from, to, content) ->
            SubtitleCue(
                if (inMillis) from.toLong() else (from * 1000).toLong(),
                if (inMillis) to.toLong() else (to * 1000).toLong(),
                content)
        }
    } catch (e: Exception) {
        com.bililite.core.BiliLog.e("Player", "字幕 JSON 解析失败: ${e.message}", e)
        emptyList()
    }
}

/**
 * 细线进度条（非粗杠 Slider）：3dp 细线，点击/拖动定位，带极小指示点。
 * progress ∈ 0..1；buffered ∈ 0..1 为灰色缓冲进度。
 */
@Composable
private fun SlimProgressBar(
    progress: Float,
    buffered: Float = 0f,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    BoxWithConstraints(
        // v0.4.4:改用 detectDragGestures(不限轴向、更易触发),修复全屏下进度条难拖拽。
        // 之前 detectHorizontalDragGestures 要求首段位移严格水平,轻微斜拉即失效。
        modifier = modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { pos ->
                    dragging = true
                    val w = size.width.toFloat()
                    if (w > 0) onSeek((pos.x / w).coerceIn(0f, 1f))
                },
                onDrag = { change, _ ->
                    val w = size.width.toFloat()
                    if (w > 0) onSeek((change.position.x / w).coerceIn(0f, 1f))
                },
                onDragEnd = { dragging = false; onSeekFinished() },
                onDragCancel = { dragging = false; onSeekFinished() }
            )
        }
        .pointerInput(Unit) {
            detectTapGestures { pos ->
                val w = size.width.toFloat()
                if (w > 0) {
                    onSeek((pos.x / w).coerceIn(0f, 1f))
                    onSeekFinished()
                }
            }
        },
        contentAlignment = Alignment.CenterStart
    ) {
        val w = maxWidth
        val dotSize = if (dragging) 10.dp else 6.dp
        // 背景细线
        Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x40FFFFFF), RoundedCornerShape(2.dp)))
        // v0.3.1: 缓冲进度细线(灰色)
        Box(Modifier.fillMaxWidth(buffered.coerceIn(0f, 1f)).height(3.dp)
            .background(Color(0x80FFFFFF), RoundedCornerShape(2.dp)))
        // 已播放细线
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp)
            .background(Color.White, RoundedCornerShape(2.dp)))
        // 指示点（极小白点，跟在进度末端）
        Box(Modifier
            .offset(x = w * progress.coerceIn(0f, 1f) - dotSize / 2)
            .size(dotSize)
            .background(Color.White, CircleShape))
    }
}
