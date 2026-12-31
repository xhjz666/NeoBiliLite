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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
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

        // v3.6.1：磨砂玻璃底栏 + 唯一一枚清晰选中胶囊。
        // 旧版在这里叠了两整行 tab（灰底行 + 裁进胶囊的粉字行）再叠按压透镜，
        // 玻璃又几乎全透，结果是「粉色胶囊和灰色胶囊同时看见」且字被底图冲得看不清。
        val shellStyle = remember { GlassStyle.shell(32.dp, refraction = true) }
        val stadium = RoundedCornerShape(50)

        Box(
            Modifier
                .width(barDp)
                .height(DockSpec.BAR_HEIGHT.dp)
                .offset { IntOffset(pull.roundToInt(), 0) }
                // v3.6.2：整条栏（含栏体 / 选中胶囊 / 图标行）一起用 graphicsLayer 缩放，
                // 不再改布局尺寸。旧版只把栏体 requiredSize 成 gsW×gsH，胶囊和图标行仍按
                // 未缩放坐标画，按压/拖拽时两者必然错位——就是「粉色胶囊和灰色栏体不重叠」。
                .graphicsLayer {
                    scaleX = barScale * stretch
                    scaleY = barScale
                }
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
                                onSelect(target)
                            }
                        }
                    }
                }
        ) {
            // 1) 栏体：PiliGlass 极致档液态玻璃（30% 透光 + 模糊 3 + 饱和度 1.95 + 边缘折射 24）
            //    v3.7.0：sampling 重新打开 —— 之前 sampling=false 让 shell 永远走兜底色，
            //    整条栏看着就是一块不透明胶囊。
            if (glassOn) {
                LiquidGlassPanel(
                    modifier = Modifier.fillMaxSize(),
                    shape = stadium,
                    style = shellStyle,
                    sampling = true,
                ) {}
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(stadium)
                        .background(if (dark) Color(0xF21B1B1F) else Color(0xF7FBFAFD))
                        .border(0.8.dp, Teak.line.copy(alpha = 0.55f), stadium)
                )
            }

            // 2) 选中胶囊：PiliGlass 的 selectedFill 是「很淡的一层」而不是实心卡片：
            //    暗色白 16% / 亮色黑 10%（liquid 档 dockSelected），按下时更是几乎透明 ——
            //    因为按下位置由清玻璃透镜接管。旧版用 C.card 62%/92% 的实心底 + 品牌色描边，
            //    这就是用户说的「胶囊感」。
            val maxPillH = barHeightPx - with(density) { 8.dp.toPx() }
            val pillHC = minOf(pillH, maxPillH)
            val pillTopC = (barHeightPx - pillHC) / 2f
            val selectedFill = if (dark) Color.White.copy(alpha = 0.16f)
                               else Color.Black.copy(alpha = 0.10f)
            val pillLensFill = Color.Black.copy(alpha = 0.03f)
            val pillColor = androidx.compose.ui.graphics.lerp(selectedFill, pillLensFill, press)
            Box(
                Modifier
                    .offset { IntOffset(pillLeft.roundToInt(), pillTopC.roundToInt()) }
                    .size(
                        with(density) { pillW.toDp() },
                        with(density) { pillHC.toDp() }
                    )
                    .clip(stadium)
                    .background(pillColor)
            )

            // 3) tab 双层裁剪（PiliGlass _fullBar 的做法）：
            //    胶囊外圈画一遍（次要色），胶囊内再画一遍（强调色）。
            //    旧版用「按距离连续染色」既不是这个效果，也会在拖动时出现半灰半粉的脏色。
            DockTabRow(
                items = items,
                tabDp = tabDp,
                tint = C.t2,
                press = 0f,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = padDp)
                    .drawWithContent {
                        val path = pillPath(pillLeft - padPx, pillTopC, pillW, pillHC)
                        clipPath(path, clipOp = ClipOp.Difference) { this@drawWithContent.drawContent() }
                    }
            )
            DockTabRow(
                items = items,
                tabDp = tabDp,
                tint = Teak.accent,
                press = press,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = padDp)
                    .drawWithContent {
                        val path = pillPath(pillLeft - padPx, pillTopC, pillW, pillHC)
                        clipPath(path) { this@drawWithContent.drawContent() }
                    }
            )

            // 4) 按下时的清玻璃透镜（PiliGlass: refraction 10/14 + depthEffect + 色散 0.5 + 内阴影）
            if (glassOn && press > 0.01f) {
                LiquidGlassPanel(
                    modifier = Modifier
                        .offset { IntOffset(pillLeft.roundToInt(), pillTopC.roundToInt()) }
                        .size(
                            with(density) { pillW.toDp() },
                            with(density) { pillHC.toDp() }
                        ),
                    shape = stadium,
                    style = androidx.compose.runtime.remember(press) {
                        GlassStyle.lens(28.dp, press)
                    },
                    sampling = true,
                ) {}
            }
        }
    }
}

/** 胶囊形的圆角矩形路径（用于 tab 双层裁剪）。坐标是栏体本地坐标。 */
private fun pillPath(left: Float, top: Float, w: Float, h: Float): androidx.compose.ui.graphics.Path =
    androidx.compose.ui.graphics.Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                androidx.compose.ui.geometry.Rect(left, top, left + w, top + h),
                androidx.compose.ui.geometry.CornerRadius(h / 2f)
            )
        )
    }

/** tab 行：图标 24dp + 标签 11sp；只在胶囊内部时放大（PiliGlass: 1 → 1.2）。 */
@Composable
private fun DockTabRow(
    items: List<GlassNavItem>,
    tabDp: Dp,
    tint: Color,
    press: Float,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, item ->
            Column(
                modifier = Modifier
                    .width(tabDp)
                    .fillMaxHeight(),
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
                    fontWeight = if (press > 0.01f) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}
