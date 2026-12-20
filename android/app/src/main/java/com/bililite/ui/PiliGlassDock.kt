// ============================================================================
// NeoBiliLite v3.4.0 — PiliGlass 液态玻璃底栏（逐项对齐 Flutter 原版）
// ----------------------------------------------------------------------------
// 原版：PiliGlass/lib/common/widgets/liquid_glass/liquid_glass_navigation_bar.dart
// 与 shaders/liquid_glass_lens.frag（上游 SukiSU-Ultra FloatingBottomBar、
// compose-miuix IosLiquidGlassNavigationBar，Apache-2.0）。
//
// 与上一版的差别（也是这次「玻璃不对劲」的根因）：
//   1. 打开真采样（sampling = true）。上一版关掉采样后退回一块 0.78 白的兜底，
//      看起来就是半透明白塑料，且采样层的平移方向写反了，玻璃里透出的不是脚下的
//      内容——所以「覆盖的位置和实际显示的对不上」。
//   2. 尺寸回到原版：栏高 64、内边距 4、选中胶囊 56、栏圆角 32、胶囊半径 28，
//      条宽 82（放不下时按屏宽收缩）。
//   3. 材质回到原版「极致」：底色 alpha 0.30、模糊 3、饱和 1.5、折射 24、
//      按压时胶囊单独一层透镜（折射 10/14 + 深度 + 色散 0.5）。
//   4. 弹簧按原版：落位 400ms/bounce 0.15、跟手 1024 临界、水波 100/0.4、
//      橡胶回弹 120ms；越过两端按 LensMotion.rubberBand 拉出。
// ============================================================================
package com.bililite.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.BiliTheme
import com.bililite.core.C
import com.bililite.core.Teak
import com.bililite.core.glass.GlassStyle
import com.bililite.core.glass.LiquidGlass
import com.bililite.core.glass.LiquidGlassPanel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign

/** PiliGlass 底栏的几何常量（单位 dp，取值与原版 Dart 一一对应）。 */
private object DockSpec {
    const val BAR_HEIGHT = 64f
    const val PADDING = 4f
    const val PILL_HEIGHT = 56f
    const val TAB_WIDTH = 82f
    const val PRESSED_SCALE = 78f / 56f
    const val PULL_LIMIT = 7f / 32f
    const val PULL_STRETCH = 0.5f
    const val OVERDRAG = 0.35f
}

/** LensMotion.rubberBand：越拉越沉，永远拉不到 limit。 */
private fun rubberBand(overshoot: Float, limit: Float): Float {
    if (limit <= 0f || overshoot == 0f) return 0f
    val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
    return limit * pull * sign(overshoot)
}

private fun banded(position: Float, lastIndex: Int): Float = when {
    position < 0f -> rubberBand(position, DockSpec.OVERDRAG)
    position > lastIndex -> lastIndex + rubberBand(position - lastIndex, DockSpec.OVERDRAG)
    else -> position
}

/** LensMotion.flung：甩出去最多再走一格。 */
private fun flingTarget(target: Float, velocity: Float, pressed: Int, lastIndex: Int): Int =
    (target + velocity * 0.1f).roundToInt()
        .coerceIn(pressed - 1, pressed + 1)
        .coerceIn(0, lastIndex)

private fun saturate01(value: Float): Float = 1f - 2f / (exp(2f * value) + 1f)

/** 从 [start] 弹到 [target]，每帧回调当前值。 */
private suspend fun springTo(
    start: Float,
    target: Float,
    spec: androidx.compose.animation.core.AnimationSpec<Float>,
    onChange: (Float) -> Unit,
) {
    val anim = androidx.compose.animation.core.Animatable(start)
    anim.animateTo(target, spec) { onChange(value) }
}

/**
 * PiliGlass 的玻璃底栏。
 *
 * 手指按下 → 选中胶囊抬高、放大成透镜；横向拖动 → 透镜跟手、按速度拉成水波，
 * 越过两端整条栏被橡胶拉出；松手 → 落到最近的 tab，弹簧带一点回弹。
 */
@Composable
fun PiliGlassNavigationBar(
    selectedIndex: Int,
    items: List<GlassNavItem>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = BiliTheme.dark
    val glassOn = BiliTheme.liquidGlass && LiquidGlass.enabled
    val count = items.size.coerceAtLeast(2)
    val last = count - 1
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current

    var pos by remember { mutableFloatStateOf(selectedIndex.coerceIn(0, last).toFloat()) }
    var pull by remember { mutableFloatStateOf(0f) }
    var jelly by remember { mutableFloatStateOf(0f) }
    var pressing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var landedIndex by remember { mutableIntStateOf(selectedIndex.coerceIn(0, last)) }
    var settle by remember { mutableIntStateOf(0) }

    // 外部切 tab（返回键、番茄钟跳娱乐等）：让透镜自己走过去
    LaunchedEffect(selectedIndex) {
        val target = selectedIndex.coerceIn(0, last)
        if (target != landedIndex) {
            landedIndex = target
            settle++
        }
    }

    LaunchedEffect(settle) {
        if (settle == 0) return@LaunchedEffect
        val target = landedIndex.toFloat()
        // v3.4.0：用 Animatable 做弹簧落位。animation-core 的顶层 animate(Float, Float…)
        // 在 Compose 1.10 已不再公开，直接调用会解析到内部重载而编译失败。
        if (abs(pos - target) > 0.0001f) {
            springTo(pos, target, spring(dampingRatio = 0.72f, stiffness = 260f)) { pos = it }
        }
        if (abs(pull) > 0.0001f) {
            springTo(pull, 0f, spring(dampingRatio = 0.7f, stiffness = 600f)) { pull = it }
        }
        if (abs(jelly) > 0.0001f) {
            springTo(jelly, 0f, spring(dampingRatio = 0.4f, stiffness = 100f)) { jelly = it }
        }
    }

    val lift by animateFloatAsState(
        targetValue = if (pressing || dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "dockLift"
    )

    BoxWithConstraints(
        modifier.fillMaxWidth().height(DockSpec.BAR_HEIGHT.dp),
        contentAlignment = Alignment.Center
    ) {
        // 条宽：桌面原版固定 82dp/tab；手机塞不下时按屏宽收缩（PiliGlass 同样逻辑）。
        val edge = 12.dp
        val fitted = (maxWidth - edge * 2 - DockSpec.PADDING.dp * 2) / count.toFloat()
        val tabW = minOf(DockSpec.TAB_WIDTH.dp, fitted).coerceAtLeast(48.dp)
        val barW = tabW * count + DockSpec.PADDING.dp * 2

        val padPx = with(density) { DockSpec.PADDING.dp.toPx() }
        val tabPx = with(density) { tabW.toPx() }
        val barPx = with(density) { barW.toPx() }
        val barH = DockSpec.BAR_HEIGHT.dp
        val barShape = RoundedCornerShape(32.dp)
        val pillShape = CircleShape

        // PiliGlass 极致档（UiGlass / GlassCapsule）：
        // 底色 surfaceContainerLow @0.30、模糊 3、饱和 1.5、折射 24+24、rim 0.75。
        val shellStyle = remember(dark) { GlassStyle.shell(32.dp, refraction = true) }
        // 按压时选中胶囊上的清玻璃透镜（无 tint，深度 + 色散 0.5，rim 全亮）
        val lensStyle = remember { GlassStyle.lens(28.dp, 1f) }

        Box(
            Modifier
                .width(barW)
                .height(barH)
                .offset { IntOffset(pull.roundToInt(), 0) }
                // 注意：不在这里对整条玻璃做 graphicsLayer 缩放。
                // 离屏采样的玻璃图层一旦被缩放，采样坐标与渲染结果会错位，
                // 按下时会闪出黑块。橡胶拖拽只做位偏移 + 高光层拉伸。
                .pointerInput(count, tabPx, barPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        pressing = true
                        dragging = false
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        val startX = down.position.x
                        val pressed = (((startX - padPx) / tabPx - 0.5f).roundToInt())
                            .coerceIn(0, last)
                        landedIndex = pressed
                        pos = pressed.toFloat()
                        var slopHit = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                                ?: ev.changes.first()
                            tracker.addPosition(ch.uptimeMillis, ch.position)
                            val dx = ch.position.x - startX
                            if (!slopHit && abs(dx) > viewConfiguration.touchSlop) {
                                slopHit = true
                                dragging = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            if (slopHit) {
                                ch.consume()
                                val raw = (ch.position.x - padPx) / tabPx - 0.5f
                                pos = banded(raw, last)
                                // 越过左右边界：整条被拉出去（rubber band）
                                val overshoot = ch.position.x -
                                    ch.position.x.coerceIn(0f, barPx)
                                pull = rubberBand(
                                    overshoot,
                                    with(density) { DockSpec.BAR_HEIGHT.dp.toPx() } * DockSpec.PULL_LIMIT
                                )
                                val vTabs = tracker.calculateVelocity().x / tabPx
                                jelly = (0.2f * saturate01(abs(vTabs) / 3f))
                                    .coerceIn(-0.25f, 0.25f)
                                val idx = banded(raw, last).roundToInt().coerceIn(0, last)
                                if (idx != landedIndex) {
                                    landedIndex = idx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            if (!ch.pressed) break
                        }
                        pressing = false
                        if (dragging) {
                            val v = tracker.calculateVelocity().x / tabPx
                            landedIndex = flingTarget(pos, v, landedIndex, last)
                        }
                        dragging = false
                        settle++
                        if (slopHit) onSelect(landedIndex)
                    }
                }
        ) {
            // 栏体玻璃：真采样脚下的内容
            if (glassOn) {
                LiquidGlassPanel(
                    modifier = Modifier.matchParentSize(),
                    shape = barShape,
                    style = shellStyle,
                    sampling = true,
                ) {}
            } else {
                Box(
                    Modifier.matchParentSize().clip(barShape)
                        .background(if (dark) Color(0xEE1B1B1F) else Color(0xF2F7F5FA))
                        .border(0.6.dp, Teak.line.copy(alpha = 0.55f), barShape)
                )
            }

            // 选中胶囊（原版 dockSelected：亮色黑 12%，暗色白 16%）
            val pillW = tabW
            val pillH = DockSpec.PILL_HEIGHT.dp
            val centerX = padPx + (pos + 0.5f) * tabPx
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (centerX - tabPx / 2f).roundToInt(),
                            with(density) { ((DockSpec.BAR_HEIGHT - DockSpec.PILL_HEIGHT) / 2f).dp.roundToPx() }
                        )
                    }
                    .width(pillW)
                    .height(pillH)
                    .graphicsLayer {
                        // 高光层做水波缩放；真实玻璃透镜在下方独立绘制，不参与缩放
                        scaleX = 1f + (DockSpec.PRESSED_SCALE - 1f) * lift + jelly
                        scaleY = 1f + (DockSpec.PRESSED_SCALE - 1f) * lift -
                            (jelly * 1.4f).coerceIn(-0.5f, 0.5f)
                    }
            ) {
                Box(
                    Modifier.matchParentSize().clip(pillShape)
                        .background(
                            if (dark) Color.White.copy(alpha = 0.16f)
                            else Color.Black.copy(alpha = 0.12f)
                        )
                )
            }
            // 按下的清玻璃透镜：原版只在按压时叠一层（10/14 折射 + 深度 + 色散 0.5）。
            // 作为胶囊的兄弟节点固定尺寸绘制，不跟随缩放，避免采样层变形产生黑块。
            if (glassOn && lift > 0.01f) {
                LiquidGlassPanel(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (centerX - tabPx * DockSpec.PRESSED_SCALE / 2f).roundToInt(),
                                with(density) { ((DockSpec.BAR_HEIGHT - DockSpec.PILL_HEIGHT * DockSpec.PRESSED_SCALE) / 2f).dp.roundToPx() }
                            )
                        }
                        .width(tabW * DockSpec.PRESSED_SCALE)
                        .height(DockSpec.PILL_HEIGHT.dp * DockSpec.PRESSED_SCALE)
                        .graphicsLayer { alpha = lift },
                    shape = pillShape,
                    style = lensStyle,
                    sampling = true,
                ) {}
            }
            // 按下时手指下的柔和白色光晕（GlassRimPainter glow，0.15 * press）
            if (lift > 0.01f) {
                Box(
                    Modifier.matchParentSize().clip(barShape).drawBehind {
                        drawRect(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.15f * lift),
                                    Color.Transparent
                                ),
                                center = Offset(centerX, barPx * 0f + size.height / 2f),
                                radius = size.height
                            )
                        )
                    }
                )
            }

            // tab
            Row(
                Modifier.fillMaxSize().padding(horizontal = DockSpec.PADDING.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val selected = abs(pos - index) < 0.5f
                    val tint = if (selected) Teak.accent else C.t2
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            // v3.5.1 fix：默认 ripple 会把整块 tab 矩形染成小灰块，
                            // 与胶囊外观冲突。按压反馈由上面的玻璃透镜 + 光晕承担，
                            // 这里关掉系统 indication，彻底消除长方形灰块。
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab
                            ) {
                                pos = index.toFloat()
                                landedIndex = index
                                settle++
                                onSelect(index)
                            }
                            .padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            item.icon, contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(23.dp).graphicsLayer {
                                val s = 1f + 0.20f * lift * if (selected) 1f else 0f
                                scaleX = s; scaleY = s
                            }
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            item.label,
                            fontSize = if (item.label.length > 6) 9.sp else 10.sp,
                            lineHeight = 11.sp,
                            color = tint,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
