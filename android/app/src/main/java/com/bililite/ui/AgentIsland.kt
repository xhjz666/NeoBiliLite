// ============================================================================
// NeoBiliLite v3.5 — AI 悬浮岛（可拖动 / 可缩放 / 线性透明度 / 视频页常驻）
// ----------------------------------------------------------------------------
// 形态一（展开）：PiliGlass 液态玻璃胶囊，一句「不知道上哪节网课？让 Agent 帮你找视频」；
//                顶栏拖动位置、右下角拖动缩放、右上角齿轮展开透明度滑块。
// 形态二（收起）：54dp PiliGlass 玻璃圆钮，拖动可移动、点击展开。
//
// 透明度：滑块 15%..85% 线性对应 tintAlpha 系数 0.85..0.15（alpha = 1 - 透明度），
// 底色只线性变淡/变浓，玻璃折射与高光始终保留；最低透明度（最高不透明度 0.85）
// 仍保留 15% 的透光，永远不会变成实心块。
// ============================================================================
package com.bililite.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.BiliTheme
import com.bililite.core.C
import com.bililite.core.Neo
import com.bililite.core.glass.GlassStyle
import com.bililite.core.glass.LiquidGlassPanel
import com.bililite.core.teakClickable
import kotlin.math.abs
import kotlin.math.roundToInt

/** AI 岛所有可调参数。线性透明度 + 位置 + 大小，落 SharedPreferences。 */
class AgentIslandState(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("agent_island", Context.MODE_PRIVATE)

    /** 透明度滑块值：15..85（%），越大越透明。线性。 */
    var transparency by mutableFloatStateOf(
        prefs.getFloat("transparency", 45f).coerceIn(MIN_TRANSPARENCY, MAX_TRANSPARENCY)
    )
        private set

    /** 玻璃底色不透明度系数 = 1 - 透明度；最低 0.15，最高 0.85，绝不实心。 */
    val alpha: Float get() = (1f - transparency / 100f).coerceIn(MIN_ALPHA, MAX_ALPHA)

    /** 岛左上角在容器内的位置（dp）。NaN 表示用默认右下角。 */
    var xDp by mutableFloatStateOf(prefs.getFloat("x", Float.NaN))
    var yDp by mutableFloatStateOf(prefs.getFloat("y", Float.NaN))
    var widthDp by mutableFloatStateOf(prefs.getFloat("width", 316f).coerceIn(MIN_WIDTH, MAX_WIDTH))
    var heightDp by mutableFloatStateOf(prefs.getFloat("height", 84f).coerceIn(MIN_HEIGHT, MAX_HEIGHT))
    var expanded by mutableStateOf(prefs.getBoolean("expanded", true))
    var showTune by mutableStateOf(false)
    /** 首次展开时提示「拖右下角缩放」，看过一次就不再打扰。 */
    var resizeHintSeen by mutableStateOf(prefs.getBoolean("resize_hint_seen", false))
        private set

    fun markResizeHintSeen() {
        resizeHintSeen = true
        prefs.edit().putBoolean("resize_hint_seen", true).apply()
    }

    fun changeTransparency(v: Float) {
        transparency = v.coerceIn(MIN_TRANSPARENCY, MAX_TRANSPARENCY)
        prefs.edit().putFloat("transparency", transparency).apply()
    }

    fun moveTo(x: Float, y: Float) {
        xDp = x.coerceIn(0f, 4000f)
        yDp = y.coerceIn(0f, 4000f)
        prefs.edit().putFloat("x", xDp).putFloat("y", yDp).apply()
    }

    fun resize(width: Float, height: Float) {
        widthDp = width.coerceIn(MIN_WIDTH, MAX_WIDTH)
        heightDp = height.coerceIn(MIN_HEIGHT, MAX_HEIGHT)
        prefs.edit().putFloat("width", widthDp).putFloat("height", heightDp).apply()
    }

    fun changeExpanded(v: Boolean) {
        expanded = v
        if (!v) showTune = false
        prefs.edit().putBoolean("expanded", v).apply()
    }

    fun resetPosition() {
        xDp = Float.NaN
        yDp = Float.NaN
        prefs.edit().remove("x").remove("y").apply()
    }

    companion object {
        const val MIN_TRANSPARENCY = 15f
        const val MAX_TRANSPARENCY = 85f
        const val MIN_ALPHA = 0.15f
        const val MAX_ALPHA = 0.85f
        const val MIN_WIDTH = 190f
        const val MAX_WIDTH = 460f
        const val MIN_HEIGHT = 84f
        const val MAX_HEIGHT = 210f
        /** 打开透明度/大小设置时的最小高度，避免滑块被固定高度裁掉。 */
        const val MIN_TUNE_HEIGHT = 138f
    }
}

@Composable
fun rememberAgentIslandState(): AgentIslandState {
    val ctx = LocalContext.current.applicationContext
    return remember(ctx) { AgentIslandState(ctx) }
}

/**
 * 叠在页面最上层、可拖动/缩放的 AI 岛。调用方给一个铺满父容器的 BoxScope。
 * 只有岛自身区域接收触摸，空白处不会拦截底下页面手势。
 */
@Composable
fun BoxScope.AgentIslandOverlay(
    state: AgentIslandState,
    onOpenAgent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { state.widthDp.dp.toPx() }
        val heightPx = with(density) { state.heightDp.dp.toPx() }
        val circlePx = with(density) { 54.dp.toPx() }
        val marginPx = with(density) { 16.dp.toPx() }
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()

        // v3.5.1 fix：打开设置面板时自动给足高度，否则滑块会被固定高度裁掉，
        // 看起来像「AI 岛显示 bug」。收起设置后恢复用户自己拖出来的高度。
        val effectiveHeightDp = if (state.showTune)
            maxOf(state.heightDp, AgentIslandState.MIN_TUNE_HEIGHT)
        else state.heightDp
        val effectiveHeightPx = with(density) { effectiveHeightDp.dp.toPx() }
        val wPx = if (state.expanded) widthPx.coerceAtMost((maxW - marginPx * 2).coerceAtLeast(circlePx)) else circlePx
        val hPx = if (state.expanded) effectiveHeightPx.coerceAtMost((maxH - marginPx * 2).coerceAtLeast(60f)) else circlePx

        val defaultX = (maxW - wPx - marginPx).coerceAtLeast(marginPx)
        val defaultY = (maxH - hPx - with(density) { 136.dp.toPx() }).coerceAtLeast(marginPx)
        val rawX = if (state.xDp.isNaN()) defaultX else with(density) { state.xDp.dp.toPx() }
        val rawY = if (state.yDp.isNaN()) defaultY else with(density) { state.yDp.dp.toPx() }
        val x = rawX.coerceIn(marginPx, (maxW - wPx - marginPx).coerceAtLeast(marginPx))
        val y = rawY.coerceIn(marginPx, (maxH - hPx - marginPx).coerceAtLeast(marginPx))

        fun moveBy(dxPx: Float, dyPx: Float) {
            // 每次从 state 读当前位置，避免长按拖动闭包捕获旧坐标导致跳动
            val curX = (if (state.xDp.isNaN()) defaultX else with(density) { state.xDp.dp.toPx() })
                .coerceIn(marginPx, (maxW - wPx - marginPx).coerceAtLeast(marginPx))
            val curY = (if (state.yDp.isNaN()) defaultY else with(density) { state.yDp.dp.toPx() })
                .coerceIn(marginPx, (maxH - hPx - marginPx).coerceAtLeast(marginPx))
            val nx = (curX + dxPx).coerceIn(marginPx, (maxW - wPx - marginPx).coerceAtLeast(marginPx))
            val ny = (curY + dyPx).coerceIn(marginPx, (maxH - hPx - marginPx).coerceAtLeast(marginPx))
            state.moveTo(with(density) { nx.toDp().value }, with(density) { ny.toDp().value })
        }

        if (state.expanded) {
            AgentIslandExpanded(
                state = state,
                onOpenAgent = onOpenAgent,
                onCollapse = { state.changeExpanded(false) },
                onDrag = { dx, dy -> moveBy(dx, dy) },
                effectiveHeightDp = effectiveHeightDp,
                modifier = Modifier
                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                    .width(with(density) { wPx.toDp() })
                    .height(with(density) { hPx.toDp() })
            )
        } else {
            // 收起态：玻璃圆钮；拖动移动、点击展开
            var moved by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                    .size(54.dp)
                    .pointerInput(state) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            moved = false
                            val slop = viewConfiguration.touchSlop
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) break
                                val delta = ch.position - down.position
                                if (!moved && delta.getDistance() > slop) moved = true
                                if (moved) {
                                    ch.consume()
                                    moveBy(ch.positionChange().x, ch.positionChange().y)
                                }
                            }
                            if (!moved) state.changeExpanded(true)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                LiquidGlassPanel(
                    modifier = Modifier.matchParentSize(),
                    shape = CircleShape,
                    style = GlassStyle.round(27.dp),
                    alpha = state.alpha,
                ) {}
                Box(
                    Modifier.size(42.dp).clip(CircleShape)
                        .background(Brush.linearGradient(Neo.brandStops)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = "展开 AI 悬浮岛",
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentIslandExpanded(
    state: AgentIslandState,
    onOpenAgent: () -> Unit,
    onCollapse: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    effectiveHeightDp: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    // pointerInput 的键固定时，捕获的是首次组合的 lambda；用 rememberUpdatedState
    // 让拖动始终调用最新的 moveBy（屏幕旋转/分屏后约束变了也不会跳回旧位置）。
    val currentDrag by rememberUpdatedState(onDrag)
    var showResizeHint by remember { mutableStateOf(!state.resizeHintSeen) }
    LaunchedEffect(showResizeHint) {
        if (showResizeHint) {
            kotlinx.coroutines.delay(3200)
            showResizeHint = false
            state.markResizeHintSeen()
        }
    }
    val shape = RoundedCornerShape(28.dp)
    LiquidGlassPanel(
        modifier = modifier,
        shape = shape,
        style = GlassStyle.capsule(28.dp),
        alpha = state.alpha,
    ) {
        Box(Modifier.matchParentSize()) {
            Column(Modifier.fillMaxWidth()) {
                // 顶部拖动条：像小窗标题栏一样拖到任意位置
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                currentDrag(drag.x, drag.y)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .width(28.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(C.t2.copy(alpha = 0.35f))
                    )
                }
                // 主体行：点击进 Agent（游客由调用方弹登录提示）
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(start = 10.dp, end = 4.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier
                            .weight(1f)
                            .clickable { onOpenAgent() },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(Neo.brandStops)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "不知道上哪节网课？",
                                color = C.t1,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "让 Agent 帮你找视频",
                                    color = C.t2,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(6.dp))
                                BetaMiniTag()
                            }
                        }
                    }
                    // 透明度 / 大小设置
                    Box(
                        Modifier.size(30.dp).clip(CircleShape)
                            .teakClickable { state.showTune = !state.showTune },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = "AI 岛透明度与大小设置",
                            tint = if (state.showTune) C.brand else C.t2,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    // 收起
                    Box(
                        Modifier.size(30.dp).clip(CircleShape)
                            .teakClickable { onCollapse() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "收起 AI 岛",
                            tint = C.t2,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = C.t2,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                }
                if (state.showTune) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("透明度", color = C.t2, fontSize = 11.sp)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${state.transparency.roundToInt()}%",
                                color = C.t1, fontSize = 11.sp, fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                "最低 15% 仍透光",
                                color = C.t3, fontSize = 10.sp
                            )
                        }
                        Slider(
                            value = state.transparency,
                            onValueChange = { state.changeTransparency(it) },
                            valueRange = AgentIslandState.MIN_TRANSPARENCY..AgentIslandState.MAX_TRANSPARENCY,
                            steps = 0,
                            colors = SliderDefaults.colors(
                                thumbColor = C.brand,
                                activeTrackColor = C.brand,
                                inactiveTrackColor = C.line.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.fillMaxWidth().height(30.dp)
                        )
                    }
                }
            }
            // 右下角缩放手柄（类似小窗）
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(26.dp)
                    .pointerInput(state) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            val dW = with(density) { drag.x.toDp().value }
                            val dH = with(density) { drag.y.toDp().value }
                            // 设置面板打开时从实际显示高度开始算，避免拖不动/突然跳变
                            state.resize(state.widthDp + dW, effectiveHeightDp + dH)
                        }
                    },
                contentAlignment = Alignment.BottomEnd
            ) {
                // 两条斜线提示可缩放
                Box(
                    Modifier
                        .padding(6.dp)
                        .size(10.dp)
                        .drawBehind {
                            val stroke = C.t2.copy(alpha = 0.55f)
                            val w = size.width
                            val h = size.height
                            drawLine(stroke, Offset(w - 2f, h * 0.15f), Offset(w - 2f, h - 2f), strokeWidth = 1.5f)
                            drawLine(stroke, Offset(w * 0.15f, h - 2f), Offset(w - 2f, h - 2f), strokeWidth = 1.5f)
                            drawLine(stroke, Offset(w * 0.35f, h * 0.65f), Offset(w * 0.65f, h * 0.35f), strokeWidth = 1.2f)
                        }
                )
            }
            // 首次使用提示：告诉用户这是个可以像小窗一样自由缩放的岛
            if (showResizeHint) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 8.dp, end = 30.dp)
                ) {
                    Text(
                        "拖右下角可缩放 · 齿轮调透明度",
                        color = C.t3,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun BetaMiniTag() {
    Box(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Neo.brandWash(BiliTheme.dark))
            .padding(horizontal = 4.dp, vertical = 1.dp)
    ) {
        Text("Beta", color = Neo.Violet, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}
