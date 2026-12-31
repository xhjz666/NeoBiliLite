// ============================================================================
// v3.7.0 — 学习日历 + 火花
// ----------------------------------------------------------------------------
// 签到之后给用户一个「看得见」的反馈：本月签到 / 学习过的日子点成一枚火花，
// 点一下火花会炸开一团光，满足「提高学习动力」的诉求。
// 数据来源：/api/credits 的 ledger（src=checkin 的 ts）+ 本机观看记录的日期。
// 全部本地渲染，不额外请求接口。
// ============================================================================
package com.bililite.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.core.TeakDialog
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private val shanghai: TimeZone get() = TimeZone.getTimeZone("Asia/Shanghai")

private fun dayKey(tsMs: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = shanghai }.format(java.util.Date(tsMs))

/** 把 ledger 里的签到记录转成 "yyyy-MM-dd" 集合。 */
internal fun checkinDaysOf(ledger: org.json.JSONArray?): Set<String> {
    val out = HashSet<String>()
    if (ledger == null) return out
    for (i in 0 until ledger.length()) {
        val o = ledger.optJSONObject(i) ?: continue
        if (o.optString("src") != "checkin") continue
        val ts = o.optLong("ts", 0L)
        if (ts > 0) out += dayKey(ts * 1000L)
    }
    return out
}

/**
 * 学习日历弹窗。
 *
 * @param days 本月要点亮的日子（"yyyy-MM-dd"）
 * @param streak 当前连签天数
 * @param today 今天（可选，默认取系统时间）
 */
@Composable
fun StudyCalendarDialog(
    days: Set<String>,
    streak: Int,
    onDismiss: () -> Unit,
    today: Calendar = Calendar.getInstance(shanghai),
) {
    val year = today.get(Calendar.YEAR)
    val month = today.get(Calendar.MONTH) // 0-based
    val todayDay = today.get(Calendar.DAY_OF_MONTH)
    val firstDay = (today.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, 1)
    }
    // 周日=0 的偏移，日历从周一开始排
    val leading = (firstDay.get(Calendar.DAY_OF_WEEK) + 6) % 7
    val total = today.getActualMaximum(Calendar.DAY_OF_MONTH)

    var popped by remember { mutableStateOf(-1) }
    val burst = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    TeakDialog(
        onDismissRequest = onDismiss,
        title = { Text("学习日历") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${year} 年 ${month + 1} 月",
                        color = C.t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.weight(1f))
                    Text("连签 $streak 天", color = C.t2, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                // 星期表头
                Row(Modifier.fillMaxWidth()) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                        Text(
                            it, color = C.t3, fontSize = 11.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                // 日期网格
                val rows = (leading + total + 6) / 7
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (c in 0 until 7) {
                            val idx = r * 7 + c - leading
                            val day = idx + 1
                            if (idx < 0 || day > total) {
                                Box(Modifier.weight(1f).aspectRatio(1f))
                            } else {
                                val key = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day)
                                val lit = key in days
                                val isToday = day == todayDay
                                val clicked = popped == day
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            when {
                                                lit && isToday -> Color(0xFFFF7A45).copy(alpha = 0.18f)
                                                lit -> Color(0xFFFF9F0A).copy(alpha = 0.12f)
                                                isToday -> C.t1.copy(alpha = 0.06f)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .clickable(enabled = lit) {
                                            popped = day
                                            scope.launch {
                                                burst.snapTo(0f)
                                                burst.animateTo(1f, animationSpec = tween(420))
                                                burst.animateTo(0f, animationSpec = tween(220))
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (lit) {
                                        Text(
                                            if (clicked && burst.value > 0.05f) "🔥" else "🔥",
                                            fontSize = (15 + 5 * burst.value).sp,
                                            modifier = Modifier.graphicsLayer {
                                                val s = 1f + 0.25f * burst.value
                                                scaleX = s
                                                scaleY = s
                                                alpha = 0.75f + 0.25f * (1f - burst.value * 0.3f)
                                            }
                                        )
                                    } else {
                                        Text(
                                            "$day", color = if (isToday) C.t1 else C.t3,
                                            fontSize = 12.sp,
                                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "点一下火花试试 · 每天签到或看一段视频都会点亮",
                    color = C.t3, fontSize = 11.sp
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = C.t1) } },
        containerColor = C.card
    )
}
