package com.bililite.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.style.TextAlign
import com.bililite.core.Teak
import com.bililite.core.TeakCard
import com.bililite.core.TeakIconBubble
import com.bililite.core.TeakPageHeader
import com.bililite.core.TeakPrimaryButton
import com.bililite.core.TeakSectionTitle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.data.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import com.bililite.core.teakClickable
import com.bililite.core.TeakChip

/**
 * v2.5：娱乐区块。
 *
 * 从番茄钟的「设置弹窗里一行小字」独立出来，成为底部导航的独立分区：
 *  - 计时机制完全沿用番茄钟：25/45/60 分钟、到点提醒、只能加时一次且最多 50%；
 *  - 新增可看内容：B 站个性化推荐、每周必看、站内搜索；
 *  - 从这里进入的视频标记为 funMode，播放器才会开放**全部弹幕**。
 *
 * 计时状态由 PomodoroService 统一承担，所以这里启动的娱乐计时，
 * 番茄钟页与桌面悬浮气泡看到的是同一个倒计时，不会出现两套时间。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FunZoneScreen(
    vm: BiliViewModel,
    isTablet: Boolean = false,
    onPlay: (Video, List<Video>) -> Unit
) {
    val ctx = LocalContext.current
    val api = vm.api
    val focus = LocalFocusManager.current
    val timer by com.bililite.pomodoro.PomodoroService.state.collectAsState()

    // v3.2.0：默认不预选时长——没设置时长就不该开始刷，避免「点开就是 25 分钟」的默认放行
    var minutes by rememberSaveable { mutableIntStateOf(0) }
    var recommend by remember { mutableStateOf<List<Video>>(emptyList()) }
    var recommendLoading by remember { mutableStateOf(true) }
    var recommendErr by remember { mutableStateOf("") }
    var recTick by remember { mutableIntStateOf(0) }

    var weekly by remember { mutableStateOf<List<Video>>(emptyList()) }
    var weeklyTitle by remember { mutableStateOf("") }
    var weeklyLoading by remember { mutableStateOf(true) }
    var weeklyErr by remember { mutableStateOf("") }

    var keyword by rememberSaveable { mutableStateOf("") }
    var searchLoading by remember { mutableStateOf(false) }
    var searchResult by remember { mutableStateOf<List<Video>>(emptyList()) }
    var searchErr by remember { mutableStateOf("") }
    var searchTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(ctx) { com.bililite.pomodoro.PomodoroService.initialize(ctx) }

    // 个性化推荐：每次刷新换一个 fresh_idx，B 站才会给新一批（不然永远是同一页）
    LaunchedEffect(recTick) {
        recommendLoading = true
        recommendErr = ""
        try {
            val arr = withContext(Dispatchers.IO) { api.recommendFeed(12, recTick + 1) }
            val list = (0 until arr.length()).mapNotNull { i -> feedVideo(arr.optJSONObject(i)) }
            if (list.isEmpty()) recommendErr = "这次没有拿到推荐，稍后重试"
            recommend = list
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            recommendErr = "推荐加载失败，请检查网络后重试"
        } finally {
            recommendLoading = false
        }
    }

    // 每周必看：先取期号列表，再取该期视频
    LaunchedEffect(Unit) {
        weeklyLoading = true
        weeklyErr = ""
        try {
            val series = withContext(Dispatchers.IO) { api.weeklySeriesList() }
            val first = series.optJSONObject(0)
            val number = first?.optInt("number", 0) ?: 0
            weeklyTitle = first?.optString("subject", "").orEmpty()
            if (number > 0) {
                val arr = withContext(Dispatchers.IO) { api.weeklySeriesOne(number) }
                weekly = (0 until arr.length()).mapNotNull { i -> feedVideo(arr.optJSONObject(i)) }
            }
            if (weekly.isEmpty()) weeklyErr = "本周合辑暂时取不到"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            weeklyErr = "每周必看加载失败"
        } finally {
            weeklyLoading = false
        }
    }

    LaunchedEffect(searchTick) {
        if (searchTick == 0) return@LaunchedEffect
        val kw = keyword.trim()
        if (kw.isEmpty()) return@LaunchedEffect
        searchLoading = true
        searchErr = ""
        try {
            val arr = withContext(Dispatchers.IO) { api.searchVideo(kw) }
            searchResult = (0 until arr.length()).mapNotNull { i -> searchVideo(arr.optJSONObject(i)) }
            if (searchResult.isEmpty()) searchErr = "没有搜到「$kw」相关视频"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            searchErr = "搜索失败，请检查网络后重试"
        } finally {
            searchLoading = false
        }
    }

    fun cmd(action: String, mode: com.bililite.pomodoro.TimerMode? = null, seconds: Int? = null) {
        if (!com.bililite.pomodoro.PomodoroService.send(ctx, action, mode, seconds)) {
            Toast.makeText(ctx, "暂时无法控制计时器", Toast.LENGTH_SHORT).show()
        }
    }

    val columns = if (isTablet) 3 else 2
    val funActive = timer.mode.name == "FUN" &&
        (timer.phase.name == "RUNNING" || timer.phase.name == "PAUSED")

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 12.dp, bottom = 96.dp)
    ) {
        item("title") {
            TeakPageHeader(
                title = "娱乐",
                subtitle = "定好时长再开刷，时间到了会提醒你",
            ) {
                TeakIconBubble(Icons.Filled.Refresh, "换一批") { if (!recommendLoading) recTick++ }
            }
        }

        item("timer") { FunTimerCard(timer, minutes, onMinutes = { minutes = it }, onCommand = ::cmd) }

        if (!funActive) {
            // v3.2.0：没有在跑的娱乐计时 = 内容锁住。设置时长并开始后才出现推荐/搜索/每周必看。
            item("locked") { FunLockedCard(minutes) }
        } else {
        item("search") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    placeholder = { Text("搜点什么看", color = C.t2, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = C.soft,
                        unfocusedContainerColor = C.soft,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = C.t1
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focus.clearFocus()
                        searchTick++
                    }),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                TeakPrimaryButton(
                    if (searchLoading) "搜索中" else "搜索",
                    enabled = keyword.isNotBlank() && !searchLoading,
                    onClick = { focus.clearFocus(); searchTick++ },
                )
            }
        }

        if (searchLoading || searchResult.isNotEmpty() || searchErr.isNotBlank()) {
            item("search-head") {
                SectionHeader("搜索结果", if (searchLoading) "搜索中…" else "${searchResult.size} 个视频", C.brand)
            }
            if (searchResult.isNotEmpty()) {
                item("search-list") {
                    VideoGrid(searchResult, columns) { v -> onPlay(v, searchResult) }
                }
            } else {
                item("search-hint") {
                    Hint(searchErr.ifBlank { "搜索中…" })
                }
            }
        }

        item("rec-head") {
            SectionHeader(
                "为你推荐",
                if (recommendLoading) "加载中…" else "根据你的观看习惯",
                C.brand,
                action = "换一批",
                onAction = { if (!recommendLoading) recTick++ }
            )
        }
        if (recommend.isNotEmpty()) {
            item("rec-list") { VideoGrid(recommend, columns) { v -> onPlay(v, recommend) } }
        } else {
            item("rec-hint") { Hint(recommendErr.ifBlank { "加载中…" }) }
        }

        item("weekly-head") {
            SectionHeader(
                "每周必看",
                weeklyTitle.ifBlank { "B 站编辑精选" },
                C.brand
            )
        }
        if (weekly.isNotEmpty()) {
            item("weekly-list") { VideoGrid(weekly, columns) { v -> onPlay(v, weekly) } }
        } else {
            item("weekly-hint") { Hint(weeklyErr.ifBlank { "加载中…" }) }
        }

            item("fun-note") {
                Hint("计时进行中：这一屏的视频都按娱乐模式播放，可以看到全部弹幕和评论。")
            }
        }
    }
}

/** 未开始娱乐计时时的锁定卡：说明规则 + 指回上面的时长选择。 */
@Composable
private fun FunLockedCard(minutes: Int) {
    TeakCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(19.dp)).background(Teak.accentSoft),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Lock, contentDescription = null,
                    tint = Teak.accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(if (minutes > 0) "还差一步：开始计时" else "先设置时长才能用",
                color = C.t1, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (minutes > 0) "时长已选好（$minutes 分钟），点上面的「开始娱乐」解锁推荐流。"
                else "推荐、搜索、每周必看都在计时开始后出现，到点提醒你回去学习。",
                color = C.t2, fontSize = 12.sp, lineHeight = 18.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** 自定义时长的加减按钮（bdFun 的圆形微调钮）。 */
@Composable
private fun MinusPlusButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
            .background(Teak.soft).teakClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = C.t1, fontSize = 17.sp, fontWeight = FontWeight.Medium) }
}

/** collectAsState 已由 androidx.compose.runtime 提供，这里不再自建包装。 */

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String,
    accent: Color,
    action: String? = null,
    onAction: (() -> Unit)? = null
) {
    // v3.1.0：统一成 Teak 分区标题（16sp 粗标题 + 右侧「查看更多」）
    Column(Modifier.fillMaxWidth()) {
        TeakSectionTitle(title = title, action = action, onAction = onAction)
        if (subtitle.isNotBlank()) {
            Text(subtitle, color = Teak.sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = C.t2, fontSize = 12.sp, lineHeight = 18.sp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
}

/** 计时卡：机制与番茄钟一致，只换了一套更紧凑的呈现。 */
@Composable
private fun FunTimerCard(
    timer: com.bililite.pomodoro.TimerSnapshot,
    minutes: Int,
    onMinutes: (Int) -> Unit,
    onCommand: (String, com.bililite.pomodoro.TimerMode?, Int?) -> Unit
) {
    val active = timer.mode.name == "FUN" && timer.phase.name != "IDLE"
    val completed = timer.phase.name == "COMPLETED"
    TeakCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("娱乐计时", color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (active) "到点会提醒，可申请一次最多 50% 的加时"
                        else "选个时长，到点提醒你回去学习",
                        color = C.t2, fontSize = 11.sp
                    )
                }
                Text(
                    if (active) timer.timeText else "未开始",
                    color = if (active) C.brand else C.t2,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (!active) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 25, 45, 60).forEach { m ->
                        com.bililite.core.TeakChip("$m 分钟", minutes == m) { onMinutes(m) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("自定义", color = C.t2, fontSize = 11.sp)
                    MinusPlusButton("−") {
                        onMinutes((if (minutes <= 0) 25 else minutes - 5).coerceIn(5, 180))
                    }
                    Text(
                        if (minutes <= 0) "未设置" else "$minutes 分钟",
                        color = if (minutes > 0) C.t1 else C.t3,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(78.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    MinusPlusButton("+") {
                        onMinutes((if (minutes <= 0) 25 else minutes + 5).coerceIn(5, 180))
                    }
                }
                if (minutes <= 0) {
                    Spacer(Modifier.height(6.dp))
                    Text("先选一个时长，娱乐内容才会解锁。", color = C.t2, fontSize = 11.sp)
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    !active -> TeakPrimaryButton(
                        text = if (minutes > 0) "开始娱乐" else "先设置时长",
                        enabled = minutes in 1..180,
                        onClick = {
                            onCommand(
                                com.bililite.pomodoro.PomodoroService.ACTION_START,
                                com.bililite.pomodoro.TimerMode.FUN,
                                minutes * 60
                            )
                        },
                    )

                    completed -> {
                        if (timer.extensionSec > 0) {
                            Button(
                                onClick = {
                                    onCommand(
                                        com.bililite.pomodoro.PomodoroService.ACTION_EXTEND,
                                        null,
                                        timer.extensionSec
                                    )
                                },
                                shape = RoundedCornerShape(20.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = C.block)
                            ) { Text("加时 ${timer.timeTextRemaining()}（仅一次）", color = C.onBlock) }
                        }
                        OutlinedButton(onClick = {
                            onCommand(com.bililite.pomodoro.PomodoroService.ACTION_STOP,
                                com.bililite.pomodoro.TimerMode.FUN, null)
                        }) { Text("结束", color = C.t1) }
                    }

                    timer.running -> Button(
                        onClick = { onCommand(com.bililite.pomodoro.PomodoroService.ACTION_PAUSE, null, null) },
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = C.block)
                    ) { Text("暂停", color = C.onBlock) }

                    else -> Button(
                        onClick = { onCommand(com.bililite.pomodoro.PomodoroService.ACTION_START, null, null) },
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = C.block)
                    ) { Text("继续", color = C.onBlock) }
                }

                if (active && !completed) {
                    OutlinedButton(onClick = {
                        onCommand(com.bililite.pomodoro.PomodoroService.ACTION_STOP,
                            com.bililite.pomodoro.TimerMode.FUN, null)
                    }) { Text("停止", color = C.t1) }
                }
            }
        }
    }
}

/** 加时按钮文案：用可加时长，而不是已过时间。 */
private fun com.bililite.pomodoro.TimerSnapshot.timeTextRemaining(): String {
    val sec = extensionSec.coerceAtLeast(0)
    return String.format(Locale.US, "%d 分钟", (sec + 59) / 60)
}

@Composable
private fun VideoGrid(videos: List<Video>, columns: Int, onPlay: (Video) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        videos.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { v ->
                    FunVideoCard(v, Modifier.weight(1f)) { onPlay(v) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun FunVideoCard(v: Video, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).teakClickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp)).background(C.soft)
        ) {
            if (v.pic.isNotBlank()) {
                coil.compose.AsyncImage(
                    model = v.pic, contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
            }
            if (v.durationSec > 0) {
                Text(
                    fmtDur(v.durationSec), color = Color.White, fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            v.title, color = C.t1, fontSize = 12.sp, lineHeight = 17.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        if (v.playCount > 0) {
            Text(fmtCount(v.playCount) + "播放", color = C.t2, fontSize = 10.sp)
        }
    }
}

private fun fmtDur(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

private fun fmtCount(n: Long): String = when {
    n >= 100_000_000L -> String.format(Locale.US, "%.1f亿", n / 100_000_000.0)
    n >= 10_000L -> String.format(Locale.US, "%.1f万", n / 10_000.0)
    else -> n.toString()
}

private fun fixCover(u: String): String = when {
    u.isBlank() -> ""
    u.startsWith("//") -> "https:$u"
    else -> u
}

/** 推荐流 / 每周必看：id 是 aid，duration 是秒，owner.mid 是 UP 主。 */
private fun feedVideo(o: JSONObject?): Video? {
    if (o == null) return null
    val bvid = o.optString("bvid", "")
    val aid = o.optLong("id", 0L).takeIf { it > 0L } ?: o.optLong("aid", 0L)
    if (bvid.isBlank() || aid <= 0L) return null
    // 推荐流里混有直播/广告卡片，goto 不是 av 的直接丢掉
    val goto = o.optString("goto", "")
    if (goto.isNotBlank() && goto != "av") return null
    val owner = o.optJSONObject("owner")
    val stat = o.optJSONObject("stat")
    return Video(
        id = aid,
        bvid = bvid,
        cid = o.optLong("cid", 0L),
        upId = owner?.optString("mid", "").orEmpty(),
        title = o.optString("title", "").replace(Regex("<[^>]+>"), ""),
        durationSec = o.optInt("duration", 0),
        pic = fixCover(o.optString("pic", "")),
        playCount = stat?.optLong("view", 0L) ?: o.optLong("play", 0L),
        pubdate = o.optLong("pubdate", 0L)
    )
}

/** 搜索接口：duration 是 "mm:ss" 字符串，aid 单独给。 */
private fun searchVideo(o: JSONObject?): Video? {
    if (o == null) return null
    val bvid = o.optString("bvid", "")
    val aid = o.optLong("aid", 0L)
    if (bvid.isBlank() || aid <= 0L) return null
    val durText = o.optString("duration", "")
    val dur = if (durText.contains(":")) {
        durText.split(":").fold(0) { acc, part -> acc * 60 + (part.toIntOrNull() ?: 0) }
    } else o.optInt("duration", 0)
    return Video(
        id = aid,
        bvid = bvid,
        upId = o.optString("mid", ""),
        title = o.optString("title", "").replace(Regex("<[^>]+>"), ""),
        durationSec = dur,
        pic = fixCover(o.optString("pic", "")),
        playCount = o.optLong("play", 0L),
        pubdate = o.optLong("pubdate", 0L)
    )
}
