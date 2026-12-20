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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v3.2.0：真正的滚动弹幕层。
 *
 * 此前播放器只有「弹幕列表面板」，画面上一行弹幕都没有——这就是「B 站弹幕不工作」。
 * 这一层按播放进度把弹幕滚过画面：
 *  - 位置直接读播放器（不依赖 500ms 的进度状态），滚动是连续的；
 *  - 以「视频时间」推进，暂停就停在原地，拖进度条按新位置重铺；
 *  - 分轨道避让：同一轨道等上一条尾巴出屏才放新的；
 *  - 每条只在出现时量一次字宽，之后每帧只画；
 *  - 黑色描边 + 原色填充，浅色画面上也读得清。
 */
@Composable
fun DanmakuOverlay(
    items: List<DanmakuItem>,
    positionProvider: () -> Long,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    alpha: Float = 0.95f,
    speedDpPerSec: Float = 132f,
    laneHeight: Dp = 26.dp,
    fontSize: Float = 15f,
    areaRatio: Float = 0.6f,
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

    LaunchedEffect(items) {
        flying.clear(); laneFreeAt.clear(); lastSec = -1; lastPos = -1L
    }

    val speed = with(density) { speedDpPerSec.dp.toPx() }
    val laneH = with(density) { laneHeight.toPx() }

    LaunchedEffect(items, enabled) {
        while (true) {
            withFrameMillis {
                val pos = positionProvider()
                val sec = (pos / 1000L).toInt()
                // 往回拖或跳转：清空重铺，避免整屏弹幕乱飞
                if (lastPos >= 0 && pos < lastPos - 1200L) {
                    flying.clear(); laneFreeAt.clear(); lastSec = sec - 1
                }
                lastPos = pos
                if (lastSec < 0) lastSec = sec - 1
                // 大幅前跳（拖进度条）不补发中间的几百秒，否则一帧内要塞进上千条
                if (sec - lastSec > 6) lastSec = sec - 1
                if (sec > lastSec) {
                    val lanes = if (canvasH > 0f) {
                        ((canvasH * areaRatio) / laneH).toInt().coerceIn(1, 24)
                    } else 8
                    var s = lastSec + 1
                    val until = sec.coerceAtMost(maxSec)
                    while (s <= until) {
                        buckets[s]?.forEach { d ->
                            val pair = measure(measurer, d, fontSize)
                            val w = pair.first.size.width.toFloat()
                            val gap = 18f * density.density
                            val duration = ((canvasW + w) / speed * 1000f).toLong().coerceAtLeast(1200L)
                            var lane = (0 until lanes).firstOrNull { (laneFreeAt[it] ?: -1L) <= pos }
                            if (lane == null) lane = (0 until lanes).minByOrNull { laneFreeAt[it] ?: -1L } ?: 0
                            val tailFrac = ((w + gap) / (canvasW + w)).coerceIn(0.15f, 0.95f)
                            laneFreeAt[lane] = pos + (duration * tailFrac).toLong()
                            flying.add(Flying(pair.first, pair.second, w, lane, pos, duration))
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
        flying.forEach { f ->
            val t = ((now - f.bornAt).toFloat() / f.duration.toFloat()).coerceIn(-0.02f, 1.05f)
            val x = size.width - t * (size.width + f.w)
            val y = f.lane * laneH + (laneH - f.fill.size.height) / 2f
            if (x > size.width || x + f.w < 0f) return@forEach
            drawText(f.stroke, topLeft = Offset(x, y), alpha = alpha)
            drawText(f.fill, topLeft = Offset(x, y), alpha = alpha)
        }
    }
}

/** 一条飞在画面上的弹幕：填充层与描边层都已量好，绘制时不再测量。 */
private class Flying(
    val fill: TextLayoutResult,
    val stroke: TextLayoutResult,
    val w: Float,
    val lane: Int,
    val bornAt: Long,
    val duration: Long,
)

/** 量一次文字：返回（填充, 描边）两份布局。TextMeasurer 自带缓存。 */
private fun measure(measurer: TextMeasurer, d: DanmakuItem, fontSize: Float): Pair<TextLayoutResult, TextLayoutResult> {
    val color = when (d.color) {
        0, 0xFFFFFF -> Color.White
        else -> Color(0xFF000000.toInt() or d.color)
    }
    val base = TextStyle(
        fontSize = fontSize.sp,
        fontWeight = if (d.isUp) FontWeight.Bold else FontWeight.Medium,
        color = color,
    )
    val fill = measurer.measure(AnnotatedString(d.text), style = base, maxLines = 1)
    val stroke = measurer.measure(
        AnnotatedString(d.text),
        style = base.copy(color = Color(0xB3000000), drawStyle = Stroke(width = 3.2f)),
        maxLines = 1,
    )
    return fill to stroke
}
