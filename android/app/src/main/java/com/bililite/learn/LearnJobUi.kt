// ============================================================================
// NeoBiliLite v3.5.3 — BiliLearn 后台生成进度条
// ----------------------------------------------------------------------------
// 生成期间浮在页面底栏上方 / 播放器顶部：显示进度百分比与当前阶段，
// 点击可回到 BiliLearn 分栏。退出学习页或切到后台都不会消失。
// ============================================================================
package com.bililite.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.core.teakClickable

@Composable
fun LearnJobBanner(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val jobs by LearnJobManager.jobs.collectAsState()
    val job = jobs.firstOrNull { it.running } ?: return
    val pct = (job.progress * 100).toInt().coerceIn(0, 100)
    Column(
        modifier
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(C.card.copy(alpha = 0.96f))
            .then(if (onClick != null) Modifier.teakClickable { onClick() } else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "BiliLearn 生成中",
                color = C.t1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Text("$pct%", color = C.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            "${job.title.take(22)} · ${job.stage.ifBlank { "正在整理…" }}",
            color = C.t2, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { job.progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
            color = C.brand,
            trackColor = C.line.copy(alpha = 0.6f),
        )
    }
}
