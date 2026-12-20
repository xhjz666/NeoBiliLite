// ============================================================================
// NeoBiliLite v3.5 — UP 主主页
// ----------------------------------------------------------------------------
// 从视频播放页点击 UP 头像/名字进入；展示 PiliGlass 风格的个人头部（玻璃顶栏 +
// 无卡片头像 + 统计卡）、UP 的公开资料与投稿视频，点视频直接播放。
// 接口：
//   · /x/space/acc/info（失败回退 /x/web-interface/card）
//   · /x/relation/stat（粉丝/关注）
//   · /x/space/wbi/arc/search（失败回退 /x/space/arc/list）
// PiliGlass 没覆盖的自定义能力（本应用订阅体系）保持 BDFun 组件不变。
// ============================================================================
package com.bililite.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.bililite.core.BiliApi
import com.bililite.core.BiliTheme
import com.bililite.core.C
import com.bililite.core.glass.GlassStyle
import com.bililite.core.glass.LiquidGlassHost
import com.bililite.core.glass.LiquidGlassPanel
import com.bililite.core.teakClickable
import com.bililite.data.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 进入 UP 主主页时的最小身份信息（播放页已有）。 */
data class UpTarget(val mid: String, val name: String = "", val face: String = "")

/** UP 主主页（独立全屏页，内部自带玻璃宿主，顶栏是浮动玻璃返回钮）。 */
@Composable
fun UpProfileScreen(
    api: BiliApi,
    target: UpTarget,
    onBack: () -> Unit,
    onPlay: (Video, List<Video>) -> Unit,
) {
    val ctx = LocalContext.current
    BackHandler { onBack() }
    var name by remember(target.mid) { mutableStateOf(target.name) }
    var face by remember(target.mid) { mutableStateOf(target.face) }
    var sign by remember(target.mid) { mutableStateOf("") }
    var fans by remember(target.mid) { mutableStateOf(-1L) }
    var following by remember(target.mid) { mutableStateOf(-1L) }
    var videos by remember(target.mid) { mutableStateOf<List<Video>>(emptyList()) }
    var loading by remember(target.mid) { mutableStateOf(true) }
    var error by remember(target.mid) { mutableStateOf("") }
    var reload by remember(target.mid) { mutableIntStateOf(0) }

    LaunchedEffect(api, target.mid, reload) {
        loading = true
        error = ""
        try {
            val mid = target.mid.toLongOrNull()
            if (mid == null || mid <= 0L) {
                error = "UID 无效"
                loading = false
                return@LaunchedEffect
            }
            withContext(Dispatchers.IO) {
                // 资料：acc/info 优先，风控时回退 card
                runCatching { api.spaceAccInfo(mid) }.getOrNull()?.optJSONObject("data")?.let { d ->
                    d.optString("name").takeIf { it.isNotBlank() }?.let { name = it }
                    d.optString("face").takeIf { it.isNotBlank() }?.let { face = it }
                    d.optString("sign").let { sign = it }
                }
                if (name.isBlank() || face.isBlank() || sign.isBlank()) {
                    runCatching { api.userCard(mid) }.getOrNull()
                        ?.optJSONObject("data")?.optJSONObject("card")?.let { card ->
                            card.optString("name").takeIf { it.isNotBlank() && name.isBlank() }?.let { name = it }
                            card.optString("face").takeIf { it.isNotBlank() && face.isBlank() }?.let { face = it }
                            card.optString("sign").takeIf { it.isNotBlank() && sign.isBlank() }?.let { sign = it }
                            val f = card.optLong("fans", -1L)
                            if (f >= 0L) fans = f
                        }
                }
                runCatching { api.relationStat(mid) }.getOrNull()
                    ?.optJSONObject("data")?.let { stat ->
                        val f = stat.optLong("follower", -1L)
                        val a = stat.optLong("following", -1L)
                        if (f >= 0L) fans = f
                        if (a >= 0L) following = a
                    }
            }
            // 投稿视频：WBI arc/search 优先，失败回退 arc/list
            val list = withContext(Dispatchers.IO) {
                val j = runCatching { api.userVideos(mid, 1) }.getOrNull()
                    ?.takeIf { it.optInt("code", -1) == 0 }
                    ?: runCatching { api.userVideosNoWbi(mid, 1) }.getOrNull()
                parseUpVideos(j, target.mid)
            }
            videos = list
            if (list.isEmpty() && error.isBlank()) error = "暂时没有读取到投稿视频（可能被 B 站风控，点右上角刷新重试）"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "加载 UP 主主页失败：${e.message ?: "请检查网络"}"
        } finally {
            loading = false
        }
    }

    val dark = BiliTheme.dark
    LiquidGlassHost(
        modifier = Modifier.fillMaxSize(),
        active = BiliTheme.liquidGlass,
        overlay = {
            // PiliGlass 顶栏：浮动玻璃圆钮 + 玻璃胶囊标题
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassRoundButton(onClick = onBack) {
                    Icon(
                        Icons.Filled.ArrowBack, contentDescription = "返回",
                        tint = C.t1, modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                LiquidGlassPanel(
                    shape = RoundedCornerShape(50),
                    style = GlassStyle.capsule(22.dp, refraction = true),
                    modifier = Modifier.height(40.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp).height(40.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            name.ifBlank { "UP 主主页" },
                            color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                GlassRoundButton(onClick = { reload++ }) {
                    Icon(
                        Icons.Filled.Refresh, contentDescription = "刷新",
                        tint = C.t1, modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    ) {
        Box(Modifier.fillMaxSize().background(C.bg)) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(168.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 14.dp, end = 14.dp,
                    top = 78.dp + 26.dp, bottom = 32.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "profile", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        // PiliGlass 我的页：头像+名字直接放在页面上（无卡片）
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (face.isNotBlank()) {
                                AsyncImage(
                                    model = face, contentDescription = "UP 主头像",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(64.dp).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                )
                            } else {
                                Box(
                                    Modifier.size(64.dp).clip(CircleShape)
                                        .background(Brush.linearGradient(listOf(C.brand, C.brand2))),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        name.take(1).ifBlank { "U" }, color = Color.White,
                                        fontSize = 26.sp, fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    name.ifBlank { "UP 主" },
                                    color = C.t1, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "UID ${target.mid}" + if (sign.isNotBlank()) " · ${sign}" else "",
                                    color = C.t2, fontSize = 12.sp, lineHeight = 17.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        // 统计卡（surfaceContainerLow，24dp 圆角，无阴影）
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UpStat("投稿", videos.size.toString(), Modifier.weight(1f))
                            Box(Modifier.width(1.dp).height(26.dp).background(C.line.copy(alpha = 0.6f)))
                            UpStat("粉丝", fmtCount(fans), Modifier.weight(1f))
                            Box(Modifier.width(1.dp).height(26.dp).background(C.line.copy(alpha = 0.6f)))
                            UpStat("关注", fmtCount(following), Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(20.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "投稿",
                                color = C.t1, fontSize = 17.sp, fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("${videos.size}", color = C.t2, fontSize = 13.sp)
                        }
                    }
                }
                if (loading && videos.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(26.dp), color = C.t2, strokeWidth = 2.dp)
                        }
                    }
                } else if (videos.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(18.dp)
                        ) {
                            Text(
                                error.ifBlank { "这位 UP 主还没有公开投稿" },
                                color = C.t2, fontSize = 13.sp, lineHeight = 19.sp
                            )
                        }
                    }
                } else {
                    items(videos, key = { it.bvid.ifBlank { it.id.toString() } }) { video ->
                        UpVideoCard(video) { onPlay(video, videos) }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassRoundButton(
    onClick: () -> Unit,
    size: Int = 40,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).teakClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassPanel(
            modifier = Modifier.matchParentSize(),
            shape = CircleShape,
            style = GlassStyle.round((size / 2).dp)
        ) {}
        content()
    }
}

@Composable
private fun UpStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = C.t1, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(label, color = C.t2, fontSize = 11.sp)
    }
}

@Composable
private fun UpVideoCard(video: Video, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().teakClickable(onClick = onClick)
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            if (video.pic.isNotBlank()) {
                AsyncImage(
                    model = video.pic, contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (video.durationSec > 0) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        formatDuration(video.durationSec), color = Color.White, fontSize = 10.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            video.title, color = C.t1, fontSize = 13.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            "${formatCount(video.playCount)}播放",
            color = C.t2, fontSize = 11.sp
        )
    }
}

private fun fmtCount(v: Long): String = when {
    v < 0 -> "—"
    v >= 100_000_000 -> "%.1f亿".format(v / 100_000_000.0)
    v >= 10_000 -> "%.1f万".format(v / 10_000.0)
    else -> v.toString()
}

private fun formatCount(v: Long): String = fmtCount(v)

private fun formatDuration(sec: Int): String =
    if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, (sec % 3600) / 60, sec % 60)
    else "%d:%02d".format(sec / 60, sec % 60)

/** 解析 arc/search 的 data.list.vlist 或 arc/list 的 data.list.arc（结构略有差异）。 */
internal fun parseUpVideos(json: org.json.JSONObject?, upMid: String): List<Video> {
    if (json == null) return emptyList()
    val data = json.optJSONObject("data") ?: return emptyList()
    val listObj = data.optJSONObject("list")
    val arr = listObj?.optJSONArray("vlist")
        ?: data.optJSONArray("vlist")
        ?: listObj?.optJSONArray("arc")
        ?: data.optJSONArray("arc")
        ?: return emptyList()
    val out = ArrayList<Video>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val bvid = o.optString("bvid", "")
        if (bvid.isBlank()) continue
        val aid = o.optLong("aid", o.optLong("id", 0L))
        val pic = normalizePic(o.optString("pic", "").let {
            if (it.startsWith("//")) "https:$it" else it
        })
        val length = o.optString("length", "")
        out.add(
            Video(
                id = if (aid > 0L) aid else bvid.hashCode().toLong(),
                bvid = bvid,
                cid = o.optLong("cid", 0L),
                upId = upMid,
                title = o.optString("title", ""),
                durationSec = parseDuration(length),
                pages = 1,
                pic = pic,
                playCount = o.optLong("play", 0L),
                pubdate = o.optLong("created", o.optLong("pubdate", 0L)),
            )
        )
    }
    return out
}

private fun normalizePic(url: String): String =
    if (url.startsWith("http://") || url.startsWith("https://")) url else if (url.startsWith("//")) "https:$url" else url

internal fun parseDuration(s: String): Int {
    val parts = s.trim().split(":").mapNotNull { it.toIntOrNull() }
    return when (parts.size) {
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        2 -> parts[0] * 60 + parts[1]
        1 -> parts[0]
        else -> 0
    }
}
