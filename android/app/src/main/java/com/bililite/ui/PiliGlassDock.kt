// ============================================================================
// NeoBiliLite v3.5.1 — PiliGlass 液态玻璃底栏（1:1 移植原版交互与动效）
// ----------------------------------------------------------------------------
// 直接照搬的上游实现：
//   · PiliGlass/lib/common/widgets/liquid_glass/liquid_glass_navigation_bar.dart
//   · PiliGlass/lib/common/widgets/liquid_glass/lens_motion.dart
//   · PiliGlass/lib/common/widgets/liquid_glass/glass_painters.dart
//   · PiliGlass/lib/common/widgets/liquid_glass/liquid_glass.dart
//   · PiliGlass/shaders/liquid_glass_lens.frag
//   （PiliGlass © Xstars3279，GPL-3.0；其底栏又源自 SukiSU-Ultra FloatingBottomBar
//    与 compose-miuix IosLiquidGlassNavigationBar (Apache-2.0)、prism_ui NavigationDock）
//
// 与上一版的本质区别（旧版为何「一点都不像」）：
//   1. 真·物理弹簧：位置 / 按压 / 横向拉伸 / 纵向压缩 / 橡胶拖拽各自一条
//      阻尼弹簧（stiffness / ratio 与 Dart 完全一致），逐帧积分而不是直接赋值或
//      单个 animateFloatAsState —— 按下时会有真实回弹和果冻抖动。
//   2. 按下整条玻璃放大：barScale = 1 + 16/barWidth，同时高度同比放大；
//      选中胶囊从 56 放大到 78（宽 tabWidth × 78/56），会冲出栏体上下沿。
//   3. 胶囊是「移动的透镜」：按下后胶囊内是高光清玻璃（折射 10 / 14 + 深度折射
//      + 三通道色散 0.5 + 内阴影 + 满 rim），不再是固定色块；胶囊外的图标用
//      次要色、胶囊内的图标用主题强调色并随按压放大 1 → 1.2 倍。
//   4. 拖动跟手：位置由 drag 弹簧跟随（1024 / 0.9），速度驱动水波拉伸
//      （jelly = 0.2·sat(v/3) − 0.15·sat(brake/25)，弹性 100 / 0.4），
//      拖出两端整条被橡胶拉出并横向拉伸，松手按甩动速度多滑一格。
//   5. 玻璃材质逐项对齐 PiliGlass「极致」档：shell alpha 0.30 / blur 3 /
//      saturation 1.5 / 折射 24+24 / rim 0.75 / 左上→右下高光描边 / 形状外投影；
//      手指下有跟随胶囊的白色径向光晕（亮 0.15、暗 0.08 × press）。
// ============================================================================
package com.bililite.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import kotlin.math.sqrt

/** PiliGlass 底栏几何常量（dp / tab，数值与 Dart 原版一一对应）。 */
private object DockSpec {
    const val BAR_HEIGHT = 64f
    const val PADDING = 4f
    const val TAB_WIDTH = 82f
    const val PILL_HEIGHT = 56f
    const val PRESSED_SCALE = 78f / 56f
    const val PRESS_BAR_GROW = 16f
    const val PULL_LIMIT = 7f / 32f
    const val PULL_STRETCH = 0.5f
    const val OVERDRAG = 0.35f
    const val JELLY_ASPECT = 1.4f

    // 弹簧（PiliGlass springs.dart / lens_motion.dart / liquid_press.dart）
    const val FOLLOW_K = 1000f
    const val FOLLOW_R = 1f
    const val PRESS_K = 1000f
    const val PRESS_R = 1f
    const val SCALE_X_K = 150f
    const val SCALE_X_R = 0.6f
    const val SCALE_Y_K = 150f
    const val SCALE_Y_R = 0.7f
    const val DRAG_K = 1024f
    const val DRAG_R = 0.9f
    const val JELLY_K = 100f
    const val JELLY_R = 0.4f
    // SpringDescription.withDurationAndBounce(400ms, 0.15)
    const val TRAVEL_K = 886f
    const val TRAVEL_R = 0.85f
    // SpringDescription.withDurationAndBounce(120ms, 0)
    const val PULL_K = 2400f
    const val PULL_R = 1f
}

/** LensMotion.rubberBand：越拉越沉，永远拉不到 limit。 */
private fun rubberBand(overshoot: Float, limit: Float): Float {
    if (limit <= 0f || overshoot == 0f) return 0f
    val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
    return limit * pull * sign(overshoot)
}

private fun rubberBandSigned(value: Float, limit: Float): Float =
    if (value == 0f) 0f else sign(value) * rubberBand(abs(value), limit)

/** LensMotion.banded：超出两端时按橡胶带拉回。 */
private fun banded(position: Float, lastIndex: Int): Float = when {
    position < 0f -> rubberBand(position, DockSpec.OVERDRAG)
    position > lastIndex -> lastIndex + rubberBand(position - lastIndex, DockSpec.OVERDRAG)
    else -> position
}

/** LensMotion.flung：松手甩动最多再走一格。 */
private fun flingIndex(target: Float, velocityTabs: Float, pressed: Int, lastIndex: Int): Int =
    (target + velocityTabs * 0.1f).roundToInt()
        .coerceIn(pressed - 1, pressed + 1)
        .coerceIn(0, lastIndex)

/** LensMotion._saturate：0→0，约 2 起≈1。 */
private fun saturate(value: Float): Float = 1f - 2f / (exp(2f * value) + 1f)

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * 与 Flutter SpringFollower 同构的阻尼弹簧：显式积分
 *   a = k·(target − x) − 2·r·√k·v
 * 每条动画都有各自独立的速度与过冲。
 */
private class SpringFollower(initial: Float, stiffness: Float, ratio: Float) {
    var value by mutableFloatStateOf(initial)
        private set
    var target: Float = initial
        private set
    var velocity: Float = 0f
        private set
    var stiffness: Float = stiffness
        private set
    var ratio: Float = ratio
        private set
    var active: Boolean = false
        private set

    private val damping: Float get() = 2f * ratio * sqrt(stiffness)

    fun animateTo(to: Float, k: Float = stiffness, r: Float = ratio) {
        stiffness = k
        ratio = r
        target = to
        active = true
    }

    fun jumpTo(to: Float) {
        value = to
        target = to
        velocity = 0f
        active = false
    }

    /** 当前弹簧加速度（jellyTarget 需要用它求「刹车」）。 */
    val acceleration: Float get() = stiffness * (target - value) - damping * velocity

    fun step(dt: Float) {
        if (!active) return
        val h = dt / 4f
        var x = value
        var v = velocity
        val k = stiffness
        val c = damping
        repeat(4) {
            val a = k * (target - x) - c * v
            v += a * h
            x += v * h
        }
        if (abs(x - target) < 0.0006f && abs(v) < 0.0008f) {
            x = target
            v = 0f
            active = false
        }
        value = x
        velocity = v
    }
}

/** 一组底栏弹簧 + 逐帧积分循环。 */
private class DockPhysics(selected: Float) {
    val position = SpringFollower(selected, DockSpec.FOLLOW_K, DockSpec.FOLLOW_R)
    val press = SpringFollower(0f, DockSpec.PRESS_K, DockSpec.PRESS_R)
    val scaleX = SpringFollower(1f, DockSpec.SCALE_X_K, DockSpec.SCALE_X_R)
    val scaleY = SpringFollower(1f, DockSpec.SCALE_Y_K, DockSpec.SCALE_Y_R)
    val pull = SpringFollower(0f, DockSpec.PULL_K, DockSpec.PULL_R)
    val jelly = SpringFollower(0f, DockSpec.JELLY_K, DockSpec.JELLY_R)

    private val all = listOf(position, press, scaleX, scaleY, pull, jelly)
    val running: Boolean get() = all.any { it.active }

    /** PiliGlass LensMotion.jellyTarget —— 速度拉长、刹车压扁。 */
    fun updateJelly() {
        val v = position.velocity
        val braking = maxOf(0f, -position.acceleration * sign(v))
        val target = 0.2f * saturate(abs(v) / 3f) - 0.15f * saturate(braking / 25f)
        if (abs(target - jelly.target) > 0.0001f) jelly.animateTo(target, DockSpec.JELLY_K, DockSpec.JELLY_R)
    }

    fun step(dt: Float) {
        updateJelly()
        for (f in all) f.step(dt)
    }
}

/**
 * PiliGlass 同款液态玻璃底栏。
 *
 * 按住任意位置：整条玻璃放大、选中胶囊鼓起成 78 高的清玻璃透镜、图标放大，
 * 胶囊弹簧滑到手指下；横向拖动：透镜跟手、速度拉出水波；撞到两端整条栏被
 * 橡胶拉出并横向拉伸；松手：落到最近的 tab，带一点回弹。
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

    val clampedSelected = selectedIndex.coerceIn(0, last)
    val physics = remember { DockPhysics(clampedSelected.toFloat()) }
    var currentIndex by remember { mutableIntStateOf(clampedSelected) }
    var pressedIndex by remember { mutableIntStateOf(clampedSelected) }
    // 唤醒逐帧积分循环（只在有弹簧在动时运行，静止时 0 开销）
    var wake by remember { mutableIntStateOf(0) }

    fun start(f: SpringFollower, to: Float, k: Float = f.stiffness, r: Float = f.ratio) {
        if (!physics.running) wake++
        f.animateTo(to, k, r)
    }

    LaunchedEffect(wake) {
        if (!physics.running) return@LaunchedEffect
        var lastFrame = withFrameNanos { it }
        while (physics.running) {
            val now = withFrameNanos { it }
            var dt = (now - lastFrame) / 1_000_000_000f
            lastFrame = now
            if (dt <= 0f) continue
            if (dt > 0.032f) dt = 0.032f
            physics.step(dt)
        }
    }

    // 外部切 tab（返回键 / 快捷入口）：让胶囊自己滑过去
    LaunchedEffect(clampedSelected) {
        if (clampedSelected != currentIndex) {
            currentIndex = clampedSelected
            start(physics.position, clampedSelected.toFloat(), DockSpec.TRAVEL_K, DockSpec.TRAVEL_R)
        }
    }

    BoxWithConstraints(
        modifier.fillMaxWidth().height(DockSpec.BAR_HEIGHT.dp),
        contentAlignment = Alignment.Center
    ) {
        val padDp = DockSpec.PADDING.dp
        val edge = 12.dp
        val fitted = (maxWidth - edge * 2 - padDp * 2) / count.toFloat()
        val tabDp = minOf(DockSpec.TAB_WIDTH.dp, fitted).coerceAtLeast(48.dp)
        val barDp = tabDp * count + padDp * 2

        val padPx = with(density) { padDp.toPx() }
        val tabPx = with(density) { tabDp.toPx() }
        val barPx = with(density) { barDp.toPx() }
        val barHeightPx = with(density) { DockSpec.BAR_HEIGHT.dp.toPx() }
        val pillHeightPx = with(density) { DockSpec.PILL_HEIGHT.dp.toPx() }

        val pos = physics.position.value
        val press = physics.press.value.coerceIn(0f, 1f)
        val jelly = physics.jelly.value
        val pull = physics.pull.value

        // 整条玻璃按压放大 + 橡胶横向拉伸（PiliGlass _fullBar / _pullStretch）
        val barScale = 1f + DockSpec.PRESS_BAR_GROW / barPx * press
        val stretch = 1f + abs(pull) / barPx * DockSpec.PULL_STRETCH

        val scaleXVal = physics.scaleX.value * (1f + jelly)
        val scaleYVal = physics.scaleY.value * (1f - jelly * DockSpec.JELLY_ASPECT).coerceIn(0.5f, 1.5f)

        val pillCenterX = padPx + (pos + 0.5f) * tabPx
        val pillW = tabPx * scaleXVal
        val pillH = pillHeightPx * scaleYVal
        val pillLeft = pillCenterX - pillW / 2f
        val pillTop = barHeightPx / 2f - pillH / 2f

        // PiliGlass 极致档玻璃材质：alpha 0.30 / blur 3 / 饱和 1.5 / 折射 24+24 / rim 0.75
        val shellStyle = remember { GlassStyle.shell(32.dp, refraction = true) }
        val lensStyle = remember { GlassStyle.lens(28.dp, 1f) }
        val stadium = RoundedCornerShape(50)

        Box(
            Modifier
                .width(barDp)
                .height(DockSpec.BAR_HEIGHT.dp)
                .offset { IntOffset(pull.roundToInt(), 0) }
                .pointerInput(count, tabPx, barPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downX = down.position.x
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var slopHit = false
                        var takenOver = false

                        val hitIndex = banded((downX - padPx) / tabPx - 0.5f, last)
                            .roundToInt().coerceIn(0, last)
                        pressedIndex = hitIndex
                        start(physics.press, 1f)
                        start(physics.scaleX, DockSpec.PRESSED_SCALE)
                        start(physics.scaleY, DockSpec.PRESSED_SCALE)
                        start(physics.position, hitIndex.toFloat(), DockSpec.TRAVEL_K, DockSpec.TRAVEL_R)

                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            // 外层 Dock 长按拖动接管（事件被消费）：本次不当 tab 拖动
                            if (ch.isConsumed) {
                                takenOver = true
                                break
                            }
                            tracker.addPosition(ch.uptimeMillis, ch.position)
                            val x = ch.position.x
                            if (!slopHit) {
                                if (abs(x - downX) > viewConfiguration.touchSlop) {
                                    slopHit = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                            if (slopHit) {
                                ch.consume()
                                val raw = (x - padPx) / tabPx - 0.5f
                                val band = banded(raw, last)
                                start(physics.position, band, DockSpec.DRAG_K, DockSpec.DRAG_R)
                                val overshoot = x - x.coerceIn(0f, barPx)
                                val limit = barHeightPx * DockSpec.PULL_LIMIT
                                start(
                                    physics.pull,
                                    rubberBandSigned(overshoot, limit),
                                    DockSpec.PULL_K, DockSpec.PULL_R
                                )
                                val idx = band.roundToInt().coerceIn(0, last)
                                if (idx != pressedIndex) {
                                    pressedIndex = idx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            if (!ch.pressed) break
                        }

                        val up = !takenOver
                        var target = currentIndex
                        if (up) {
                            target = if (slopHit) {
                                val vx = tracker.calculateVelocity().x / tabPx
                                flingIndex(physics.position.target, vx, pressedIndex, last)
                            } else {
                                pressedIndex
                            }
                        }
                        start(physics.position, target.toFloat())
                        start(physics.press, 0f)
                        start(physics.scaleX, 1f)
                        start(physics.scaleY, 1f)
                        start(physics.pull, 0f)
                        if (up) {
                            if (target != currentIndex) {
                                currentIndex = target
                                onSelect(target)
                            } else if (!slopHit) {
                                // 再点当前 tab：交给上层（回到顶部 / 刷新）
                                onSelect(target)
                            }
                        }
                    }
                }
        ) {
            // 1) 栏体玻璃：按压放大（布局尺寸变化，采样坐标不偏）+ 横向拉伸
            val gsW = barDp * barScale * stretch
            val gsH = DockSpec.BAR_HEIGHT.dp * barScale
            if (glassOn) {
                LiquidGlassPanel(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .requiredSize(gsW, gsH),
                    shape = stadium,
                    style = shellStyle,
                    sampling = true,
                ) {}
            } else {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .requiredSize(gsW, gsH)
                        .clip(stadium)
                        .background(if (dark) Color(0xF01B1B1F) else Color(0xF4F7F5FA))
                        .border(0.6.dp, Teak.line.copy(alpha = 0.55f), stadium)
                )
            }

            // 2) 胶囊底：dockSelected（亮：黑 12% / 暗：白 16%），按压时渐变为清玻璃透镜
            //    （PiliGlass: Color.lerp(selectedFill, black 3%, press)）
            val fill = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f)
            val pressedFill = Color.Black.copy(alpha = 0.03f)
            val pillColor = if (glassOn) androidx.compose.ui.graphics.lerp(fill, pressedFill, press) else fill
            Box(
                Modifier
                    .offset { IntOffset(pillLeft.roundToInt(), pillTop.roundToInt()) }
                    .size(
                        with(density) { pillW.toDp() },
                        with(density) { pillH.toDp() }
                    )
                    .clip(stadium)
                    .background(pillColor)
            )

            // 3) 基础 tab 行（胶囊外，次要色）
            DockTabRow(
                items = items,
                tabDp = tabDp,
                tint = C.t2,
                scale = 1f,
                modifier = Modifier.fillMaxSize().padding(horizontal = padDp)
            )

            // 4) 胶囊内的强调色 tab（裁进胶囊里，随按压 1 → 1.2 放大）
            val accentScale = lerpFloat(1f, 1.2f, press)
            Box(
                Modifier
                    .offset { IntOffset(pillLeft.roundToInt(), pillTop.roundToInt()) }
                    .size(
                        with(density) { pillW.toDp() },
                        with(density) { pillH.toDp() }
                    )
                    .clip(stadium)
            ) {
                DockTabRow(
                    items = items,
                    tabDp = tabDp,
                    tint = Teak.accent,
                    scale = accentScale,
                    modifier = Modifier
                        .offset {
                            IntOffset(-pillLeft.roundToInt(), -pillTop.roundToInt())
                        }
                        .width(barDp)
                        .height(DockSpec.BAR_HEIGHT.dp)
                        .padding(horizontal = padDp)
                )
            }

            // 5) 胶囊透镜（按下才出现，位于强调色 tab 之上，连图标一起折射）
            if (glassOn && press > 0.01f) {
                LiquidGlassPanel(
                    modifier = Modifier
                        .offset { IntOffset(pillLeft.roundToInt(), pillTop.roundToInt()) }
                        .size(
                            with(density) { pillW.toDp() },
                            with(density) { pillH.toDp() }
                        ),
                    shape = stadium,
                    style = lensStyle,
                    sampling = true
                ) {}
            } else if (!glassOn && press > 0.01f) {
                Box(
                    Modifier
                        .offset { IntOffset(pillLeft.roundToInt(), pillTop.roundToInt()) }
                        .size(
                            with(density) { pillW.toDp() },
                            with(density) { pillH.toDp() }
                        )
                        .clip(stadium)
                        .background(Color.Black.copy(alpha = 0.03f))
                )
            }

            // 6) 手指下的白色径向光晕（GlassRimPainter glow：亮 0.15 / 暗 0.08 × press）
            if (press > 0.01f) {
                Box(
                    Modifier.matchParentSize().clip(stadium).drawBehind {
                        val alpha = (if (dark) 0.08f else 0.15f) * press
                        drawRect(
                            Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = alpha), Color.Transparent),
                                center = Offset(pillCenterX, size.height / 2f),
                                radius = size.height
                            )
                        )
                    }
                )
            }
        }
    }
}

/** 一排 tab：图标 24dp + 标签 11sp；[scale] 用于 PiliGlass 胶囊内的 1→1.2 按压放大。 */
@Composable
private fun DockTabRow(
    items: List<GlassNavItem>,
    tabDp: Dp,
    tint: Color,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            Column(
                modifier = Modifier
                    .width(tabDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    item.icon,
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    item.label,
                    fontSize = if (item.label.length > 6) 9.sp else 11.sp,
                    lineHeight = 12.sp,
                    color = tint,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}
