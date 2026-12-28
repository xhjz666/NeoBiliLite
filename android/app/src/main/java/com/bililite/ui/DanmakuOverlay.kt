package com.bililite.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v3.5.2 — 按 PiliGlass 弹幕引擎重写的滚动/固定弹幕层。
 *
 * 支持：滚动（右→左）、顶部固定、底部固定、逆向滚动（左→右，mode 6）；
 * 读取 [DanmakuConfig]（不透明度 / 显示区域 / 字号 / 字重 / 描边 / 时长 / 行高 / 类型屏蔽），
 * 与 PiliGlass 的 `DanmakuOption` 语义一致。
 */
/**
 * v3.6.3 — 弹幕文字渲染（描边 + 填充），播放器与设置预览共用。
 *
 * 旧版为什么「糊得要死」：
 *   1. 描边宽度写死 1.5dp，在 3x 屏上约 4.5px，比 15sp 字的笔画还粗，
 *      白字被一圈半透明黑边包住，笔画之间的空隙全被填平；
 *   2. 描边色固定 0xB3（70%）黑，叠在亮色画面上就是一团灰雾；
 *   3. 描边和填充各量一次，但描边用 Stroke(width*2) 画的是**整字轮廓**，
 *      实际视觉上比预期粗一倍。
 * 现在描边宽度按「字号的百分比」算（默认 6%），颜色/不透明度可调，
 * 拉到 0 就完全关闭描边。
 */
internal object DanmakuTextRenderer {

    fun weightOf(index: Int): FontWeight = when (index.coerceIn(0, 8)) {
        0 -> FontWeight.W100
        1 -> FontWeight.W200
        2 -> FontWeight.W300
        3 -> FontWeight.W400
        4 -> FontWeight.W500
        5 -> FontWeight.W600
        6 -> FontWeight.W700
        7 -> FontWeight.W800
        else -> FontWeight.W900
    }

    /** 描边颜色：0 黑 / 1 白 / 2 深灰。 */
    fun strokeColorOf(config: DanmakuConfig): Color {
        val a = config.strokeAlpha.coerceIn(0f, 1f)
        return when (config.strokeColor) {
            1 -> Color.White.copy(alpha = a)
            2 -> Color(0xFF2B2D33).copy(alpha = a)
            else -> Color.Black.copy(alpha = a)
        }
    }

    /** 量一次文字：返回（填充, 描边或 null）。描边关闭时第二项为 null。 */
    fun measure(
        measurer: TextMeasurer,
        text: String,
        color: Int,
        isUp: Boolean,
        fontSizeSp: Float,
        fontWeight: Int,
        config: DanmakuConfig,
        density: androidx.compose.ui.unit.Density,
    ): Pair<TextLayoutResult, TextLayoutResult?> {
        val fillColor = when (color) {
            0, 0xFFFFFF -> Color.White
            else -> Color(0xFF000000.toInt() or color)
        }
        val base = TextStyle(
            fontSize = fontSizeSp.sp,
            fontWeight = if (isUp) FontWeight.Bold else weightOf(fontWeight),
            color = fillColor,
        )
        val fill = measurer.measure(AnnotatedString(text), style = base, maxLines = 1)
        if (!config.strokeOn) return fill to null
        // 描边宽度 = 字号(sp) × 百分比，再按密度换成像素；上限 20% 字号，防止把字糊平。
        val strokeSp = (fontSizeSp * config.strokeWidth / 100f).coerceIn(0f, fontSizeSp * 0.2f)
        val strokePx = with(density) { strokeSp.sp.toPx() }.coerceAtLeast(0.6f)
        val stroke = measurer.measure(
            AnnotatedString(text),
            style = base.copy(color = strokeColorOf(config), drawStyle = Stroke(width = strokePx)),
            maxLines = 1,
        )
        return fill to stroke
    }
}

@Composable
fun DanmakuOverlay(
    items: List<DanmakuItem>,
    positionProvider: () -> Long,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    config: DanmakuConfig = DanmakuConfig(),
    speedProvider: () -> Float = { 1f },
) {
    if (!enabled || items.isEmpty()) return

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 512)
    val buckets = remember(items) { items.groupBy { it.timeSec.coerceAtLeast(0) } }
    val maxSec = remember(buckets) { buckets.keys.maxOrNull() ?: 0 }

    val flying = remember { ArrayList<Flying>() }
    val laneFreeAt = remember { HashMap<Int, Long>() }
    var lastSec by remember { mutableIntStateOf(-1) }
    var lastPos by remember { mutableStateOf(-1L) }
    var frameTick by remember { mutableIntStateOf(0) }
    var canvasW by remember { mutableFloatStateOf(0f) }
    var canvasH by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(items, config) {
        flying.clear(); laneFreeAt.clear(); lastSec = -1; lastPos = -1L
    }

    val fontSp = 15f * config.fontScale
    val baseFontPx = with(density) { fontSp.sp.toPx() }
    val laneH = baseFontPx * config.lineHeight

    LaunchedEffect(items, enabled, config) {
        while (true) {
            withFrameMillis {
                val pos = positionProvider()
                val sec = (pos / 1000L).toInt()
                if (lastPos >= 0 && pos < lastPos - 1200L) {
                    flying.clear(); laneFreeAt.clear(); lastSec = sec - 1
                }
                lastPos = pos
                if (lastSec < 0) lastSec = sec - 1
                if (sec - lastSec > 6) lastSec = sec - 1
                if (sec > lastSec) {
                    val lanes = if (canvasH > 0f) {
                        ((canvasH * config.showArea) / laneH).toInt().coerceIn(1, 32)
                    } else 8
                    val speedMul = speedProvider().coerceAtLeast(0.1f)
                    val scrollDur = ((config.scrollDuration / speedMul) * 1000f).toLong().coerceAtLeast(600L)
                    val staticDur = ((config.staticDuration / speedMul) * 1000f).toLong().coerceAtLeast(500L)
                    var s = lastSec + 1
                    val until = sec.coerceAtMost(maxSec)
                    while (s <= until) {
                        buckets[s]?.forEach { d ->
                            if (!shouldShow(d, config)) return@forEach
                            val mode = effectiveMode(d.mode, config)
                            val kind = when (mode) {
                                4 -> 2
                                5 -> 1
                                else -> 0
                            }
                            val pair = DanmakuTextRenderer.measure(
                                measurer = measurer,
                                text = d.text,
                                color = d.color,
                                isUp = d.isUp,
                                fontSizeSp = fontSp,
                                fontWeight = config.fontWeight,
                                config = config,
                                density = density,
                            )
                            val w = pair.first.size.width.toFloat()
                            val h = pair.first.size.height.toFloat()
                            val gap = 18f * density.density
                            if (kind == 0) {
                                val duration = scrollDur
                                var lane = (0 until lanes).firstOrNull { (laneFreeAt[it] ?: -1L) <= pos }
                                if (lane == null) lane = (0 until lanes).minByOrNull { laneFreeAt[it] ?: -1L } ?: 0
                                val tailFrac = ((w + gap) / (canvasW + w)).coerceIn(0.15f, 0.95f)
                                laneFreeAt[lane] = pos + (duration * tailFrac).toLong()
                                flying.add(Flying(pair.first, pair.second, w, h, lane, pos, duration, 0, mode == 6))
                            } else {
                                val keyBase = if (kind == 1) 1000 else 2000
                                val laneOffset = (0 until lanes).firstOrNull { (laneFreeAt[keyBase + it] ?: -1L) <= pos }
                                    ?: (0 until lanes).minByOrNull { laneFreeAt[keyBase + it] ?: -1L } ?: 0
                                laneFreeAt[keyBase + laneOffset] = pos + staticDur
                                flying.add(Flying(pair.first, pair.second, w, h, laneOffset, pos, staticDur, kind, false))
                            }
                        }
                        s++
                    }
                    lastSec = sec
                }
                flying.removeAll { pos - it.bornAt > it.duration || pos < it.bornAt - 1500L }
                frameTick++
            }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        @Suppress("UNUSED_EXPRESSION") frameTick
        if (size.width != canvasW) canvasW = size.width
        if (size.height != canvasH) canvasH = size.height
        if (size.width <= 0f) return@Canvas
        val now = lastPos
        val alpha = config.opacity.coerceIn(0f, 1f)
        flying.forEach { f ->
            if (f.kind == 0) {
                val t = ((now - f.bornAt).toFloat() / f.duration.toFloat()).coerceIn(-0.02f, 1.05f)
                val x = if (f.reverse) -f.w + t * (size.width + f.w) else size.width - t * (size.width + f.w)
                if (x > size.width || x + f.w < 0f) return@forEach
                val y = f.lane * laneH + (laneH - f.h) / 2f
                f.stroke?.let { drawText(it, topLeft = Offset(x, y), alpha = alpha) }
                drawText(f.fill, topLeft = Offset(x, y), alpha = alpha)
            } else {
                // PiliGlass 静态弹幕：淡入 120ms / 停留 / 淡出 120ms
                val fadeMs = 120f
                val elapsed = (now - f.bornAt).toFloat()
                val a = when {
                    elapsed < fadeMs -> (elapsed / fadeMs).coerceIn(0f, 1f)
                    elapsed > f.duration - fadeMs -> ((f.duration - elapsed) / fadeMs).coerceIn(0f, 1f)
                    else -> 1f
                } * alpha
                if (a <= 0.01f) return@forEach
                val x = (size.width - f.w) / 2f
                val y = if (f.kind == 1) f.lane * laneH + (laneH - f.h) / 2f
                        else size.height - (f.lane + 1) * laneH + (laneH - f.h) / 2f
                f.stroke?.let { drawText(it, topLeft = Offset(x, y), alpha = a) }
                drawText(f.fill, topLeft = Offset(x, y), alpha = a)
            }
        }
    }
}

private fun shouldShow(d: DanmakuItem, c: DanmakuConfig): Boolean {
    val mode = d.mode
    if (mode == 7 || mode == 8 || mode == 9) return !c.blockTypes.contains(7)
    if (mode == 4) return !c.blockTypes.contains(4)
    if (mode == 5) return !c.blockTypes.contains(5)
    if (c.blockTypes.contains(2)) return false
    if (c.blockTypes.contains(6) && d.color != 0 && d.color != 0xFFFFFF) return false
    return d.text.isNotBlank()
}

private fun effectiveMode(mode: Int, c: DanmakuConfig): Int =
    if (c.static2Scroll && (mode == 4 || mode == 5)) 1 else mode

private class Flying(
    val fill: TextLayoutResult,
    val stroke: TextLayoutResult?,
    val w: Float,
    val h: Float,
    val lane: Int,
    val bornAt: Long,
    val duration: Long,
    val kind: Int,
    val reverse: Boolean,
)
