// ============================================================================
// NeoBiliLite v3.1.0 — 「截图」分栏（独立一级 Tab）
// ----------------------------------------------------------------------------
// 播放器里点一下相机即截图，三件事同时发生：本地留档、写入系统相册、入库。
// 这一页按【视频】分组展示全部截图：
//   · 每组的头图取最新一张，点「回到最近」直接续播
//   · 单张截图点按跳回该时刻；角标显示 hh:mm:ss 与是否已入相册
//   · 长按弹出操作条：存相册 / 删除
// 视觉按 bdFun HyperOS 4：灰底白卡、22dp 大圆角、粉色只做强调。
// ============================================================================
package com.bililite.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.core.Teak
import com.bililite.core.TeakCard
import com.bililite.core.TeakChip
import com.bililite.core.TeakEmptyState
import com.bililite.core.TeakIconBubble
import com.bililite.core.TeakPageHeader
import com.bililite.core.teakClickable
import com.bililite.core.teakLongClickable
import com.bililite.data.Screenshot
import com.bililite.data.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.bililite.core.TeakDialog

private fun fmtShotTime(sec: Long): String =
    if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, (sec % 3600) / 60, sec % 60)
    else "%02d:%02d".format(sec / 60, sec % 60)

private data class ShotGroup(
    val bvid: String,
    val title: String,
    val shots: List<Screenshot>,
) {
    val latest: Screenshot get() = shots.maxByOrNull { it.createdAt } ?: shots.last()
}

@Composable
fun ScreenshotGalleryScreen(
    vm: BiliViewModel,
    onBack: (() -> Unit)? = null,
    onPlayAt: (Video, Long, Long) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf<Screenshot?>(null) }
    var actionShot by remember { mutableStateOf<Screenshot?>(null) }
    var toast by remember { mutableStateOf("") }
    var filterSaved by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.loadScreenshots() }
    LaunchedEffect(toast) { if (toast.isNotEmpty()) { delay(1800); toast = "" } }

    val all = vm.screenshots
    val groups = remember(all, filterSaved) {
        val list = if (filterSaved) all.filter { !it.albumSaved } else all
        list.groupBy { it.bvid }
            .map { (bvid, shots) ->
                ShotGroup(
                    bvid = bvid,
                    title = shots.firstOrNull { it.videoTitle.isNotBlank() }?.videoTitle ?: bvid,
                    shots = shots.sortedByDescending { it.createdAt },
                )
            }
            .sortedByDescending { it.latest.createdAt }
    }

    fun play(rec: Screenshot) {
        val video = vm.findVideoByBvid(rec.bvid) ?: Video(
            id = rec.bvid.hashCode().toLong(),
            bvid = rec.bvid,
            cid = rec.cid,
            upId = "",
            title = rec.videoTitle.ifBlank { rec.bvid },
            durationSec = 0,
            pic = "",
        )
        onPlayAt(video.copy(cid = rec.cid), rec.cid, rec.timeSec)
    }

    fun saveAlbum(rec: Screenshot) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { ScreenshotStore.saveToAlbum(vm.appContext, rec.filePath) }
            if (ok) {
                vm.markScreenshotAlbum(rec.id)
                toast = "已保存到系统相册"
            } else {
                toast = "保存失败，请检查存储状态"
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Teak.page)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("header") {
                Column {
                    TeakPageHeader(
                        title = "截图",
                        subtitle = if (all.isEmpty()) "播放器里按一下相机就能留住这一帧"
                        else "${all.size} 张 · ${all.map { it.bvid }.distinct().size} 个视频 · ${all.count { it.albumSaved }} 张已入相册",
                    ) {
                        if (onBack != null) {
                            TeakIconBubble(Icons.AutoMirrored.Filled.ArrowBack, "返回", onClick = onBack)
                        }
                        TeakIconBubble(Icons.Filled.Refresh, "刷新", onClick = { vm.loadScreenshots() })
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Teak.gutter),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TeakChip("全部 ${all.size}", !filterSaved) { filterSaved = false }
                        TeakChip("未入相册 ${all.count { !it.albumSaved }}", filterSaved) { filterSaved = true }
                    }
                }
            }

            if (groups.isEmpty()) {
                item("empty") {
                    TeakEmptyState(
                        icon = Icons.Filled.PhotoCamera,
                        title = if (filterSaved) "都存进相册了" else "还没有截图",
                        hint = if (filterSaved) "切回「全部」可以按视频翻看。"
                        else "播放视频时点一下控制条上的相机按钮，截图会按视频归档，并自动存进系统相册。",
                    )
                }
            }

            items(groups, key = { "g:${it.bvid}" }) { group ->
                ShotGroupCard(
                    group = group,
                    onPlay = ::play,
                    onLongPress = { actionShot = it },
                    onJumpLatest = { play(group.latest) },
                )
            }
        }

        if (toast.isNotEmpty()) {
            Box(Modifier.fillMaxSize().padding(bottom = 110.dp), contentAlignment = Alignment.BottomCenter) {
                Box(
                    Modifier.clip(Teak.pillShape).background(Teak.ink).padding(horizontal = 18.dp, vertical = 10.dp),
                ) { Text(toast, color = C.onBlock, fontSize = 12.sp) }
            }
        }
    }

    actionShot?.let { shot ->
        TeakDialog(
            onDismissRequest = { actionShot = null },
            title = { Text("截图 ${fmtShotTime(shot.timeSec)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(shot.videoTitle, color = Teak.sub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (shot.pageTitle.isNotBlank()) Text(shot.pageTitle, color = Teak.faint, fontSize = 12.sp)
                    Text(
                        if (shot.albumSaved) "已在系统相册" else "尚未写入系统相册",
                        color = if (shot.albumSaved) Teak.accent else Teak.faint,
                        fontSize = 12.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !shot.albumSaved,
                    onClick = { saveAlbum(shot); actionShot = null },
                ) { Text(if (shot.albumSaved) "已存相册" else "存到相册") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmDelete = shot; actionShot = null }) {
                        Text("删除", color = Color(0xFFE5484D))
                    }
                    TextButton(onClick = { actionShot = null }) { Text("关闭") }
                }
            },
        )
    }

    confirmDelete?.let { shot ->
        TeakDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除这张截图？") },
            text = { Text("本地留档会被删除；已经存进系统相册的那份不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteScreenshot(shot)
                    confirmDelete = null
                    toast = "已删除"
                }) { Text("删除", color = Color(0xFFE5484D)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun ShotGroupCard(
    group: ShotGroup,
    onPlay: (Screenshot) -> Unit,
    onLongPress: (Screenshot) -> Unit,
    onJumpLatest: () -> Unit,
) {
    TeakCard(
        modifier = Modifier.padding(horizontal = Teak.gutter),
        contentPadding = PaddingValues(vertical = 14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    group.title,
                    color = Teak.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${group.shots.size} 张 · 最近 ${fmtShotTime(group.latest.timeSec)}",
                    color = Teak.sub,
                    fontSize = 11.sp,
                )
            }
            Row(
                Modifier.clip(Teak.pillShape).background(Teak.accentSoft).teakClickable(onClick = onJumpLatest)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Teak.accent, modifier = Modifier.size(15.dp))
                Text("回到最近", color = Teak.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(group.shots, key = { "s:${it.id}" }) { shot ->
                ShotTile(
                    shot = shot,
                    onClick = { onPlay(shot) },
                    onLongClick = { onLongPress(shot) },
                )
            }
        }
    }
}

@Composable
private fun ShotTile(shot: Screenshot, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(16.dp))
            .teakLongClickable(onLongClick = onLongClick, onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .background(Teak.soft),
        ) {
            val file = remember(shot.filePath) { java.io.File(shot.filePath) }
            coil.compose.AsyncImage(
                model = file,
                contentDescription = "截图 ${fmtShotTime(shot.timeSec)}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.58f),
                    )
                )
            )
            Row(
                Modifier.align(Alignment.BottomStart).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(13.dp))
                Text(
                    fmtShotTime(shot.timeSec),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = com.bililite.core.TeakMono,
                )
            }
            if (shot.albumSaved) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                        .padding(4.dp),
                ) {
                    Icon(Icons.Filled.SaveAlt, "已入相册", tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            shot.pageTitle.ifBlank { "第 ${shot.pageIndex + 1} P" },
            color = Teak.sub,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
