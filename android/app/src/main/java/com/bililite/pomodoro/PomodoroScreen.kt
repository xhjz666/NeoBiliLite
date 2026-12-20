package com.bililite.pomodoro

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.ui.NeoMotion
import com.bililite.ui.liquidGlassCardBorder
import com.bililite.core.TeakDialog
import com.bililite.core.TeakTextField
import com.bililite.core.teakClickable

/**
 * 番茄钟界面 —— 学习专注计时 + 学习统计。
 * 从闭源 v0.6.25 逆向确认了功能范围（前台服务/专注会话/连续天数），这里用 Kotlin 重新实现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PomodoroScreen(onDismiss: () -> Unit, onOpenFunZone: (() -> Unit)? = null) {
    val context = LocalContext.current
    val timer by PomodoroService.state.collectAsState()
    val running = timer.running
    val isBreak = timer.mode == TimerMode.BREAK
    var focusMin by remember { mutableStateOf(PomodoroStore.focusMinutes) }
    var breakMin by remember { mutableStateOf(PomodoroStore.breakMinutes) }
    var stats by remember { mutableStateOf(Triple(0, 0, 0)) }
    var showConfig by remember { mutableStateOf(false) }
    // v0.6.6: 每日目标（分钟 / 番茄双口径）
    var goalMin by remember { mutableStateOf(PomodoroStore.dailyGoalMinutes) }
    var goalCount by remember { mutableStateOf(PomodoroStore.dailyGoalCount) }
    // v2.5: 娱乐模式已独立成底部导航的「娱乐」分区，这里只保留跳转入口。
    var bubbleOn by remember { mutableStateOf(PomodoroBubbleService.enabled(context)) }

    LaunchedEffect(context) {
        PomodoroService.initialize(context)
        focusMin = PomodoroStore.focusMinutes
        breakMin = PomodoroStore.breakMinutes
        goalMin = PomodoroStore.dailyGoalMinutes
        goalCount = PomodoroStore.dailyGoalCount
    }
    LaunchedEffect(context, timer.phase) {
        stats = PomodoroStore.stats(context)
    }

    fun command(action: String, mode: TimerMode? = null, seconds: Int? = null): Boolean {
        val sent = PomodoroService.send(context, action, mode, seconds)
        if (!sent) Toast.makeText(context, "暂时无法控制番茄钟", Toast.LENGTH_SHORT).show()
        return sent
    }

    fun enableBubble() {
        PomodoroBubbleService.setEnabled(context, true)
        bubbleOn = PomodoroBubbleService.start(context)
        if (!bubbleOn) {
            PomodoroBubbleService.setEnabled(context, false)
            Toast.makeText(context, "暂时无法开启悬浮窗", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            // v3.1.0：bdFun 大标题头部，圆形图标按钮替代 IconButton 工具条
            com.bililite.core.TeakPageHeader(
                title = "番茄钟",
                subtitle = "专注 ${focusMin} 分钟 · 休息 ${breakMin} 分钟",
                actions = {
                    com.bililite.core.TeakIconBubble(Icons.Default.Tune, "时长设置") { showConfig = true }
                    Spacer(Modifier.width(8.dp))
                    com.bililite.core.TeakIconBubble(Icons.AutoMirrored.Filled.ArrowBack, "返回") { onDismiss() }
                },
            )
        },
        containerColor = C.bg
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(12.dp))
            // 模式切换
            Row(
                Modifier.fillMaxWidth().background(C.soft, RoundedCornerShape(14.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ModeTab("专注", timer.mode == TimerMode.FOCUS, Modifier.weight(1f)) {
                    command(PomodoroService.ACTION_STOP, TimerMode.FOCUS)
                }
                ModeTab("休息", isBreak, Modifier.weight(1f)) {
                    command(PomodoroService.ACTION_STOP, TimerMode.BREAK)
                }
            }
            Spacer(Modifier.height(32.dp))
            // 倒计时圆环
            val progress by animateFloatAsState(
                targetValue = timer.remainingSec.toFloat() / timer.totalSec,
                animationSpec = tween(NeoMotion.DUR_PAGE, easing = NeoMotion.easeOut), label = "ring"
            )
            Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 12.dp.toPx()
                    val inset = stroke / 2
                    // v0.9.0: 品牌渐变环，与图标同一条色带
                    val arcBrush = com.bililite.core.Neo.brandGradient
                    val trackColor = C.line
                    drawArc(trackColor, 0f, 360f, false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke))
                    drawArc(arcBrush, -90f, 360f * progress, false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(timer.timeText, fontSize = 56.sp,
                        fontWeight = FontWeight.Light, color = C.t1, letterSpacing = 2.sp)
                    Text("${timer.mode.label} · ${timer.phase.label}",
                        style = MaterialTheme.typography.bodyMedium, color = C.t2)
                }
            }
            Spacer(Modifier.height(32.dp))
            // 控制按钮
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onClick = { command(PomodoroService.ACTION_STOP, TimerMode.FOCUS) }, modifier = Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = C.soft, contentColor = C.t1)) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "重置")
                }
                Button(onClick = {
                    val runningNow = PomodoroService.state.value.running
                    command(if (runningNow) PomodoroService.ACTION_PAUSE else PomodoroService.ACTION_START)
                }, modifier = Modifier.size(width = 140.dp, height = 56.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = C.block, contentColor = C.onBlock)) {
                    Icon(if (running) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(when (timer.phase) {
                        TimerPhase.RUNNING -> "暂停"
                        TimerPhase.PAUSED -> "继续"
                        TimerPhase.IDLE, TimerPhase.COMPLETED -> "开始"
                    })
                }
                FilledIconButton(onClick = {
                    command(PomodoroService.ACTION_STOP, if (isBreak) TimerMode.FOCUS else TimerMode.BREAK)
                }, modifier = Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = C.soft, contentColor = C.t1)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "跳过")
                }
            }
            if (timer.extensionSec > 0) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    command(PomodoroService.ACTION_EXTEND, seconds = timer.extensionSec)
                }) { Text("加时 ${formatTimer(timer.extensionSec)}（仅一次）", color = C.t1) }
            }
            Spacer(Modifier.height(36.dp))
            // 学习统计
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = C.card),) {
                Column(Modifier.padding(20.dp)) {
                    Text("今日学习", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, color = C.t1)
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth()) {
                        StatCell("${stats.first}", "专注次数", Modifier.weight(1f))
                        StatCell("${stats.second}", "专注分钟", Modifier.weight(1f))
                        StatCell("${stats.third}", "连续天数", Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // v0.6.6: 每日目标进度（分钟 / 番茄双口径）
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = C.card),) {
                Column(Modifier.padding(20.dp)) {
                    Text("每日目标", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, color = C.t1)
                    Spacer(Modifier.height(14.dp))
                    GoalBar("专注分钟", stats.second, goalMin, C.primary)
                    Spacer(Modifier.height(12.dp))
                    GoalBar("完成番茄", stats.first, goalCount, C.primary)
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("专注时段会记录在开机本地，可配合插件系统读取学习数据。",
                style = MaterialTheme.typography.bodySmall, color = C.t2, textAlign = TextAlign.Center)
        }
    }

    if (showConfig) {
        TeakDialog(
            onDismissRequest = { showConfig = false },
            title = { Text("时长与专注设置") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // v1.2.0 feat: 悬浮窗气泡开关（SYSTEM_ALERT_WINDOW 权限引导）
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("计时悬浮窗气泡", color = C.t1, fontSize = 14.sp)
                            Text("退到桌面也能看到剩余时间，可拖动", color = C.t2, fontSize = 11.sp)
                        }
                        Switch(checked = bubbleOn, onCheckedChange = { on ->
                            if (!on) {
                                bubbleOn = false
                                PomodoroBubbleService.setEnabled(context, false)
                                PomodoroBubbleService.stop(context)
                            } else if (Settings.canDrawOverlays(context)) {
                                enableBubble()
                            } else {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:" + context.packageName))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                } catch (_: android.content.ActivityNotFoundException) {
                                    Toast.makeText(context, "无法打开悬浮窗权限设置", Toast.LENGTH_SHORT).show()
                                }
                            }
                        })
                    }
                    TextButton(onClick = { showConfig = false; onOpenFunZone?.invoke() }) {
                        Text("娱乐模式 · 前往娱乐区（可看推荐与全部弹幕）", color = C.t1, fontSize = 13.sp)
                    }
                    HorizontalDivider()
                    var f by remember { mutableStateOf(focusMin.toString()) }
                    var b by remember { mutableStateOf(breakMin.toString()) }
                    var gm by remember { mutableStateOf(goalMin.toString()) }
                    var gc by remember { mutableStateOf(goalCount.toString()) }
                    TeakTextField(value = f, onValueChange = { f = it }, label = { Text("专注（分钟）") }, singleLine = true)
                    TeakTextField(value = b, onValueChange = { b = it }, label = { Text("休息（分钟）") }, singleLine = true)
                    Text("每日目标", color = C.t2, fontSize = 13.sp)
                    TeakTextField(value = gm, onValueChange = { gm = it }, label = { Text("目标专注（分钟）") }, singleLine = true)
                    TeakTextField(value = gc, onValueChange = { gc = it }, label = { Text("目标番茄（个）") }, singleLine = true)
                    Row {
                        Button(onClick = {
                            val fv = f.toIntOrNull()?.coerceIn(1, 180) ?: 25
                            val bv = b.toIntOrNull()?.coerceIn(1, 60) ?: 5
                            PomodoroStore.saveDurations(context, fv, bv)
                            val gmv = gm.toIntOrNull()?.coerceIn(1, 1440) ?: 120
                            val gcv = gc.toIntOrNull()?.coerceIn(1, 50) ?: 4
                            PomodoroStore.saveGoals(context, gmv, gcv)
                            focusMin = fv; breakMin = bv
                            goalMin = gmv; goalCount = gcv
                            if (PomodoroService.state.value.phase == TimerPhase.IDLE) {
                                command(PomodoroService.ACTION_REFRESH_SETTINGS)
                            }
                            showConfig = false
                        }) { Text("保存") }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { showConfig = false }) { Text("取消") }
                    }
                }
            },
            confirmButton = {}
        )
    }

}

@Composable
private fun ModeTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(40.dp).clip(RoundedCornerShape(10.dp))
        .background(if (selected) C.card else androidx.compose.ui.graphics.Color.Transparent)
        .teakClickable { onClick() }, contentAlignment = Alignment.Center) {
        Text(label, color = if (selected) C.t1 else C.t2, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = C.t1)
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = C.t2)
    }
}

/** v0.6.6: 目标进度条（当前值 / 目标值） */
@Composable
private fun GoalBar(label: String, current: Int, goal: Int, color: androidx.compose.ui.graphics.Color) {
    val fraction = if (goal > 0) (current.toFloat() / goal).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = C.t2, fontSize = 13.sp)
            Text("$current / $goal", color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
            .background(C.line)) {
            Box(Modifier.fillMaxWidth(fraction).height(8.dp).clip(RoundedCornerShape(4.dp))
                .background(if (fraction >= 1f) C.block else color))
        }
    }
}
