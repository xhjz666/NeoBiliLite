package com.bililite.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.BiliDarkScheme
import com.bililite.core.BiliLightScheme
import com.bililite.core.BiliTheme
import com.bililite.core.C
import com.bililite.core.glass.GlassStyle
import com.bililite.core.glass.LiquidGlassPanel
import com.bililite.core.glass.glassJellyPress
import com.bililite.core.glassBlobBlur
import com.bililite.core.glassTopHighlight
import com.bililite.core.liquidGlassPalette
import com.bililite.core.liquidGlassSurface
import com.bililite.core.refractionGlass
import com.bililite.core.useTrueLiquid
import com.bililite.core.teakClickable

/**
 * Liquid Glass 背景层。
 * iOS Liquid Glass 的精髓不是"半透明"，而是【背景模糊 + 透镜高光 + 动态染色】。
 * 这里用模糊的彩色光斑模拟被玻璃折射的环境色，让玻璃面板浮在其上时产生层次。
 */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier) {
    if (!BiliTheme.liquidGlass) return
    val palette = liquidGlassPalette(BiliTheme.dark)
    val bg = BiliTheme.colorOverrides["bg"]
    val quality = com.bililite.core.effectiveQuality()

    // v0.6.8: 三团彩色光晕各自以不同周期连续流动（类 iOS 26 / AMI 的 26s 流动光晕）。
    // 用 Canvas 径向渐变绘制，只让绘制层重组，不带动子树；省电档(0)静止、均衡(1)慢速、极致(2)明显。
    val transition = rememberInfiniteTransition(label = "glassFlow")
    val speed = when (quality) { 0 -> 0f; 1 -> 1f; else -> 1.6f }
    val t1 = transition.animateFloat(0f, 1f,
        infiniteRepeatable(tween((26000 / speed.coerceAtLeast(1f)).toInt(), easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "flow1")
    val t2 = transition.animateFloat(0f, 1f,
        infiniteRepeatable(tween((19000 / speed.coerceAtLeast(1f)).toInt(), easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "flow2")
    val t3 = transition.animateFloat(0f, 1f,
        infiniteRepeatable(tween((31000 / speed.coerceAtLeast(1f)).toInt(), easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "flow3")

    val c0 = palette.backdrop[0]
    val c1 = palette.backdrop[1]
    val c2 = palette.backdrop[2]
    val isDark = BiliTheme.dark
    val flowAlpha = if (quality == 0) 0.55f else 0.85f

    Box(modifier.fillMaxSize().background(bg ?: palette.scheme.background)) {
        if (quality >= 1) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                fun blob(cx: Float, cy: Float, r: Float, color: Color) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(color.copy(alpha = flowAlpha), Color.Transparent),
                            center = Offset(cx, cy), radius = r
                        ),
                        center = Offset(cx, cy), radius = r
                    )
                }
                // 三团光晕沿不同方向缓慢漂移
                blob(w * (0.10f + 0.16f * t1.value), h * (0.06f + 0.10f * t2.value), w * 0.72f, c0)
                blob(w * (0.92f - 0.14f * t2.value), h * (0.10f + 0.14f * t3.value), w * 0.66f, c2)
                blob(w * (0.50f + 0.10f * (t3.value - 0.5f)), h * (0.98f - 0.12f * t1.value), w * 0.80f, c1)
            }
        }
    }
}

data class GlassNavItem(val label: String, val icon: ImageVector)

/**
 * v3.2.0：可拖动的悬浮底栏容器（bdFun 的 HyperOS Dock 手感）。
 *
 *  - 长按底栏后拖动：沿底边平移（两端夹住，不会拖出屏幕），向上最多抬起 160dp；
 *  - 松手停在原地，位置随配置变化保存（rememberSaveable）；
 *  - 双击回到居中贴底。
 *
 * 普通点按、横向滑动切页仍然交给里面的 Dock 处理——长按手势和它们不冲突。
 */
@Composable
fun DraggableDockHost(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var offsetX by rememberSaveable { mutableFloatStateOf(0f) }
    var offsetY by rememberSaveable { mutableFloatStateOf(0f) }
    var dockWidth by remember { mutableFloatStateOf(0f) }
    var lifted by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(modifier.fillMaxWidth().navigationBarsPadding()) {
        val density = LocalDensity.current
        val maxShift = with(density) { ((maxWidth.toPx() - dockWidth) / 2f).coerceAtLeast(0f) }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .onSizeChanged { dockWidth = it.width.toFloat() }
                // v3.4.0：这里原来有一个 1.03 的 graphicsLayer 缩放。缩放不会改变
                // positionInWindow()，玻璃就会按未缩放的位置去采样背景，看起来「玻璃
                // 盖的地方和栏本身错开」——所以抬起只保留阴影变化，不再缩放整条栏。
                .pointerInput(maxShift) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            lifted = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragEnd = { lifted = false },
                        onDragCancel = { lifted = false },
                        onDrag = { change, drag ->
                            change.consume()
                            offsetX = (offsetX + drag.x).coerceIn(-maxShift, maxShift)
                            offsetY = (offsetY + drag.y).coerceIn(-160.dp.toPx(), 0f)
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { offsetX = 0f; offsetY = 0f })
                },
            content = content,
        )
    }
}

/**
 * v3.3.0：底栏按 PiliGlass 的液态玻璃 Dock 移植（其上游为 SukiSU-Ultra 的 FloatingBottomBar
 * 与 compose-miuix 的 IosLiquidGlassNavigationBar，Apache-2.0）。
 *
 * 与上一版 bdFun 风格的区别：
 *  · 选中态不再是固定颜色的胶囊，而是一块**会跟着手指滑动的玻璃透镜**；
 *  · 按住任意位置，透镜抬高、放大（56 → 78 的 1.39 倍），边缘把背后内容折射变形；
 *  · 横向拖动时透镜跟着手指走、被速度拉成水波，松手落到最近的 tab；
 *  · 撞到两端继续拖，整条底栏会像橡胶一样被拉出去一点，松手弹回（rubber pull）；
 *  · 松手用各自不同的弹簧：位置 critical damping，按压 0.72 带一点回弹。
 */
@Composable
fun GlassNavigationBar(
    selectedIndex: Int,
    items: List<GlassNavItem>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = com.bililite.core.BiliTheme.dark
    val glass = com.bililite.core.BiliTheme.liquidGlass
    val count = items.size.coerceAtLeast(1)
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density

    var barW by remember { mutableIntStateOf(0) }
    val itemW = if (barW > 0) barW.toFloat() / count else 1f

    // 透镜位置，单位为「第几个 tab」，与 PiliGlass 的 _position 一致。
    // v3.3.0: 手势里不直接改 Animatable —— awaitEachGesture 是受限挂起作用域，
    // 只能调它自己的成员。位置/水波/橡胶都先写成普通状态，松手后再统一做弹簧。
    var pos by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var pressing by remember { mutableStateOf(false) }
    var liveIndex by remember { mutableIntStateOf(selectedIndex) }
    var jellyV by remember { mutableFloatStateOf(0f) }
    var pullV by remember { mutableFloatStateOf(0f) }

    // 松手 / 选中变化后的落位：位置临界阻尼，水波带回弹，橡胶拉伸回 0
    LaunchedEffect(selectedIndex, dragging) {
        if (dragging) return@LaunchedEffect
        liveIndex = selectedIndex
        androidx.compose.animation.core.animate(
            initialValue = pos,
            targetValue = selectedIndex.toFloat(),
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 720f)
        ) { value, _ -> pos = value }
    }
    LaunchedEffect(dragging) {
        if (dragging) return@LaunchedEffect
        androidx.compose.animation.core.animate(
            initialValue = jellyV, targetValue = 0f,
            animationSpec = androidx.compose.animation.core.spring(0.42f, 360f)
        ) { value, _ -> jellyV = value }
        androidx.compose.animation.core.animate(
            initialValue = pullV, targetValue = 0f,
            animationSpec = androidx.compose.animation.core.spring(0.9f, 260f)
        ) { value, _ -> pullV = value }
    }

    // 0 → 1：抬起进度（按压或拖动时）
    val lift by animateFloatAsState(
        targetValue = if (pressing || dragging) 1f else 0f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "dockLift"
    )
    val barShape = RoundedCornerShape(34.dp)

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier
                .padding(horizontal = 16.dp, vertical = 7.dp)
                .fillMaxWidth()
                .height(68.dp)
                .graphicsLayer {
                    // 橡胶拉伸：撞到两端继续拖，整条被拉宽一点
                    val t = pullV
                    translationX = t * 6f
                    scaleX = 1f + kotlin.math.abs(t) * 0.012f
                }
                .shadow(
                    elevation = if (dark) 16.dp else 20.dp,
                    shape = barShape,
                    ambientColor = Color.Black.copy(alpha = if (dark) 0.55f else 0.12f),
                    spotColor = Color.Black.copy(alpha = if (dark) 0.55f else 0.12f)
                )
        ) {
            if (glass) {
                LiquidGlassPanel(
                    modifier = Modifier.matchParentSize(),
                    shape = barShape,
                    style = GlassStyle.capsule(34.dp),
                    sampling = false
                ) {}
            } else {
                Box(
                    Modifier.matchParentSize()
                        .clip(barShape)
                        .background(com.bililite.core.Teak.card)
                        .border(0.6.dp, com.bililite.core.Teak.line.copy(alpha = 0.65f), barShape)
                )
            }

            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .onSizeChanged {
                        barW = it.width
                    }
                    .selectableGroup()
                    .pointerInput(count) {
                        // 整条底栏一个手势层：按下去透镜就抬起，横向拖动跟着手指，松手落位。
                        // 只消费横向位移，点击仍然交给每个 tab 的 selectable。
                        var startX = 0f
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            pressing = true
                            var slopHit = false
                            startX = down.position.x
                            val startPos = pos
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.first()
                                val dx = ch.position.x - startX
                                if (!slopHit && kotlin.math.abs(dx) > 12f) {
                                    slopHit = true
                                    dragging = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                if (slopHit) {
                                    ch.consume()
                                    // 直接按「手指绝对位移」算位置，避免累加漂移
                                    val raw = startPos + dx / itemW
                                    val clamped = raw.coerceIn(0f, (count - 1).toFloat())
                                    pos = clamped
                                    // 越过两端：整条底栏橡胶外拉
                                    val over = raw - clamped
                                    pullV = over.coerceIn(-0.9f, 0.9f)
                                    jellyV = (dx / itemW).coerceIn(-0.25f, 0.25f)
                                    val idx = raw.roundToInt().coerceIn(0, count - 1)
                                    if (idx != liveIndex) {
                                        liveIndex = idx
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                if (!ch.pressed) break
                            }
                            pressing = false
                            if (dragging) {
                                // 先落位再通知：让选中态的弹簧从手指停下的地方接着走
                                onSelect(liveIndex)
                                dragging = false
                            } else {
                                dragging = false
                            }
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 透镜：画在图标下面、底栏上面
                val pillW = (itemW - 8f * density).coerceAtLeast(48f)
                val pillX = pos * itemW + itemW / 2f - pillW / 2f
                Box(
                    Modifier
                        .offset { IntOffset(pillX.roundToInt(), 0) }
                        .width((pillW / density).dp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val s = 1f + 0.30f * lift
                            scaleX = s + jellyV * 0.10f
                            scaleY = s * (1f - kotlin.math.abs(jellyV) * 0.05f)
                        }
                ) {
                    val pillShape = RoundedCornerShape(30.dp)
                    if (glass) {
                        LiquidGlassPanel(
                            modifier = Modifier.matchParentSize(),
                            shape = pillShape,
                            style = GlassStyle.capsule(30.dp),
                            sampling = false
                        ) {}
                        Box(
                            Modifier.matchParentSize().clip(pillShape)
                                .background(Color.White.copy(alpha = if (dark) 0.10f else 0.34f))
                        )
                    } else {
                        Box(
                            Modifier.matchParentSize().clip(pillShape)
                                .background(if (dark) Color.White.copy(alpha = 0.10f)
                                else com.bililite.core.Teak.accentSoft)
                        )
                    }
                }
                items.forEachIndexed { index, item ->
                    val selected = liveIndex == index
                    val tint by animateColorAsState(
                        targetValue = if (selected) com.bililite.core.Teak.accent else C.t2,
                        animationSpec = tween(NeoMotion.DUR_MENU, easing = NeoMotion.easeOut),
                        label = "dockTint$index"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) })
                            .padding(top = 6.dp, bottom = 5.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            item.icon, contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier
                                .size(21.dp)
                                .graphicsLayer {
                                    val s = if (selected) 1f + 0.10f * lift else 0.94f
                                    scaleX = s; scaleY = s
                                    translationY = -3.dp.toPx() * lift
                                }
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.label,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            color = tint,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 平板端左侧"可拖动玻璃栏" — 一块白色液态玻璃竖条，可左右拖动改变宽度。
 * 拖动手柄在右边缘，符合 iOS 侧栏可调整的手感。
 */
@Composable
fun GlassNavigationRail(
    selectedIndex: Int,
    items: List<GlassNavItem>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    railWidth: Dp = 92.dp,
    onRailWidthChange: ((Dp) -> Unit)? = null
) {
    var width by remember { mutableStateOf(railWidth) }
    LaunchedEffect(railWidth) { width = railWidth }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.TopStart
    ) {
        LiquidGlassPanel(
            modifier = Modifier.width(width).fillMaxHeight(),
            shape = RoundedCornerShape(30.dp),
            style = com.bililite.core.glass.GlassStyle.capsule(30.dp),
            sampling = false
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(vertical = 10.dp).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items.forEachIndexed { index, item ->
                    GlassNavTile(item, selectedIndex == index, { onSelect(index) }, Modifier.fillMaxWidth())
                }
            }
        }
        // 右边缘拖动条：按住横向拖动改变栏宽
        if (onRailWidthChange != null) {
            val handleGlow = Color.White.copy(alpha = 0.55f)
            Box(
                Modifier
                    .offset(x = width - 3.dp)
                    .width(20.dp)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            val nextPx = width.value + dragAmount
                            width = nextPx.coerceIn(72f, 180f).dp
                            onRailWidthChange(width)
                        }
                    }
                    .drawBehind {
                        // 细高光指示条
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(Color.Transparent, handleGlow, Color.Transparent)
                            ),
                            topLeft = Offset(size.width / 2 - 1f, 24f),
                            size = androidx.compose.ui.geometry.Size(2f, size.height - 48f)
                        )
                    },
                contentAlignment = Alignment.Center
            ) {}
        }
    }
}

@Composable
private fun GlassNavTile(item: GlassNavItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    // bdFun 的 Dock 项：选中是「淡粉胶囊 + 粉色图标/文字」，未选中是灰色图标。
    // 图标用 spring 轻微放大，标签 10sp 保持 HyperOS 的紧凑感。
    val tint by animateColorAsState(
        targetValue = if (selected) com.bililite.core.Teak.accent else C.t2,
        animationSpec = tween(NeoMotion.DUR_MENU, easing = NeoMotion.easeOut),
        label = "navTint"
    )
    val pill by animateColorAsState(
        targetValue = if (selected) com.bililite.core.Teak.accentSoft else Color.Transparent,
        animationSpec = tween(NeoMotion.DUR_MENU, easing = NeoMotion.easeOut),
        label = "navPill"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "navIcon"
    )
    Column(
        modifier = modifier
            .glassJellyPress()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(pill)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            item.icon, contentDescription = null,
            modifier = Modifier.size(21.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
            tint = tint
        )
        Spacer(Modifier.height(2.dp))
        Text(
            item.label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            color = tint,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun highlightColor(alpha: Float): Color = Color.White.copy(alpha = alpha)

@Composable
internal fun liquidGlassCardBorder(): BorderStroke? =
    if (BiliTheme.liquidGlass) com.bililite.core.lensBorderStroke(1.dp) else null

@Composable
private fun ThemeSwatch(theme: com.bililite.core.NeoTheme, modifier: Modifier, onClick: () -> Unit) {
    val dark = BiliTheme.dark
    val p = if (dark) theme.dark else theme.light
    val selected = BiliTheme.themeId == theme.id
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) C.soft else Color.Transparent)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) C.brand else Color.Transparent, RoundedCornerShape(12.dp))
            .teakClickable(onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(9.dp))
                .background(p.bg).border(1.dp, p.line, RoundedCornerShape(9.dp))
        ) {
            Box(Modifier.align(Alignment.TopStart).padding(6.dp)
                .fillMaxWidth(0.62f).height(12.dp)
                .clip(RoundedCornerShape(4.dp)).background(p.card))
            Box(Modifier.align(Alignment.BottomStart).padding(6.dp)
                .fillMaxWidth(0.34f).height(6.dp)
                .clip(RoundedCornerShape(3.dp)).background(p.line))
            Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(10.dp)
                .clip(CircleShape).background(Brush.linearGradient(listOf(p.brand, p.brand2))))
        }
        Spacer(Modifier.height(5.dp))
        Text(theme.label, fontSize = 11.sp, maxLines = 1,
            color = if (selected) C.t1 else C.t2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/**
 * v2.6.0: 主题即插件。
 *
 * 配色、深浅、玻璃开关、主题包导入全部收在这一处——设置页不再有第二个「外观」入口，
 * 也不再出现「装一个主题插件，再去外观页开启」这种两套并存的说法。
 */
@Composable
internal fun ThemeSection() {
    val context = LocalContext.current
    var pluginName by remember { mutableStateOf(com.bililite.core.ThemePluginImporter.currentName(context)) }
    var pluginMsg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pluginMsg = "正在导入…"
            scope.launch {
                val r = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.bililite.core.ThemePluginImporter.import(context, uri)
                }
                pluginMsg = r.message
                pluginName = com.bililite.core.ThemePluginImporter.currentName(context)
                try {
                    android.widget.Toast.makeText(context, r.message, android.widget.Toast.LENGTH_LONG).show()
                } catch (_: Throwable) {}
            }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("外观主题", color = C.t1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text("配色", color = C.t2, fontSize = 11.sp)
        com.bililite.core.NeoTheme.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { theme ->
                    ThemeSwatch(theme, Modifier.weight(1f)) { BiliTheme.setThemeId(context, theme.id) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Text("深浅", color = C.t2, fontSize = 11.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                BiliTheme.THEME_FOLLOW_SYSTEM to "跟随系统",
                BiliTheme.THEME_LIGHT to "浅色",
                BiliTheme.THEME_DARK to "深色"
            ).forEach { (mode, label) ->
                val selected = BiliTheme.themeMode == mode
                OutlinedButton(
                    onClick = { BiliTheme.setThemeMode(context, mode) },
                    modifier = Modifier.weight(1f),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = if (selected) C.soft else Color.Transparent
                    )
                ) { Text(label, color = if (selected) C.t1 else C.t2, fontSize = 12.sp) }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = C.line)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("液态玻璃", color = C.t1, fontSize = 13.sp)
                Text(
                    when {
                        !com.bililite.core.glass.LiquidGlass.gpuAvailable -> "当前系统版本不支持（需 Android 12+）"
                        com.bililite.core.glass.LiquidGlass.lensAvailable -> "真实采样背景 · 边缘折射 + 色散"
                        else -> "真实采样背景 · 模糊（折射需 Android 13+）"
                    },
                    color = C.t2, fontSize = 11.sp
                )
            }
            androidx.compose.material3.Switch(
                checked = BiliTheme.liquidGlass,
                enabled = com.bililite.core.glass.LiquidGlass.gpuAvailable,
                onCheckedChange = { BiliTheme.setLiquidGlass(context, it) }
            )
        }
        var previewGlass by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        OutlinedButton(onClick = { previewGlass = true }) { Text("液态玻璃原版交互预览") }
        if (previewGlass) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { previewGlass = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Column(Modifier.fillMaxSize().background(C.bg)) {
                    androidx.compose.material3.TextButton(onClick = { previewGlass = false }) { Text("关闭预览") }
                    androidx.compose.ui.viewinterop.AndroidView(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        factory = { ctx -> android.webkit.WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.blockNetworkLoads = true
                            loadUrl("file:///android_asset/liquid-glass-web/showcase.html")
                        } },
                        onRelease = { it.destroy() },
                        update = {}
                    )
                }
            }
        }
        if (BiliTheme.liquidGlass) {
            Text("画质", color = C.t2, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("省电", "均衡", "极致").forEachIndexed { q, name ->
                    val selected = BiliTheme.glassQuality == q
                    OutlinedButton(
                        onClick = { BiliTheme.setGlassQuality(context, q) },
                        modifier = Modifier.weight(1f),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = if (selected) C.soft else Color.Transparent
                        )
                    ) { Text(name, color = if (selected) C.t1 else C.t2, fontSize = 11.sp) }
                }
            }
            Text(
                when (BiliTheme.glassQuality) {
                    0 -> "省电：玻璃退回纯色面板，不模糊不折射"
                    1 -> "均衡：只做背景模糊，最省 GPU"
                    else -> "极致：模糊 + 边缘折射 + 色散，最接近 iOS 26"
                },
                color = C.t2, fontSize = 10.sp
            )
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = C.line)
        Text("主题包", color = C.t2, fontSize = 11.sp)
        Text(
            if (pluginName.isBlank()) "未启用 · 支持官方 .zip 主题包" else "已启用：$pluginName",
            color = if (pluginName.isBlank()) C.t2 else C.brand, fontSize = 12.sp
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { launcher.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                Text("导入 .zip", color = C.t1, fontSize = 12.sp)
            }
            if (pluginName.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        com.bililite.core.ThemePluginImporter.disable(context)
                        pluginName = ""
                        pluginMsg = "已恢复内置外观"
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("停用", color = C.t1, fontSize = 12.sp) }
            }
        }
        if (pluginMsg.isNotEmpty()) Text(pluginMsg, color = C.t2, fontSize = 11.sp, lineHeight = 15.sp)
    }
}