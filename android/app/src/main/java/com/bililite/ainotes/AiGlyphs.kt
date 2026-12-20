// ============================================================================
// v3.3.0 — 模型品牌矢量图标
// ----------------------------------------------------------------------------
// 上一版徽标是「品牌色 + 两三个字母」，认得出是第几行，认不出是谁家。
// 这里改成每个品牌一枚手绘矢量符号（Canvas 路径，无图片、无授权风险）：
//   DeepSeek 鲸尾 / 智谱 GLM 的 Z 折线 / 通义千问六边花 / Kimi 月牙 /
//   豆包圆角方 + 三点 / OpenAI 六瓣结 / Claude 放射星 / Gemini 四角星 /
//   Llama 双峰 / Mistral 阶梯 / MiniMax 声波 / 混元同心环 ……
// 识别仍然走 AiBrands.detect（大小写不敏感、关键词最长优先），
// 名字里带 GLM / glm-4 / 智谱 任何一个都会落到智谱的图标上。
// ============================================================================
package com.bililite.ainotes

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.sin

/** 在 [size] 见方的画布里画一枚品牌符号，白色描边，居中。 */
@Composable
internal fun AiModelGlyph(
    brandId: String?,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val s = size.minDimension
        val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        when (brandId) {
            "deepseek" -> drawDeepSeek(color, stroke, s)
            "glm" -> drawGlm(color, stroke, s)
            "qwen" -> drawQwen(color, stroke, s)
            "kimi" -> drawKimi(color, s)
            "doubao" -> drawDoubao(color, s)
            "openai" -> drawOpenAi(color, stroke, s)
            "claude" -> drawClaude(color, stroke, s)
            "gemini" -> drawGemini(color, s)
            "llama" -> drawLlama(color, stroke, s)
            "mistral" -> drawMistral(color, stroke, s)
            "minimax" -> drawMinimax(color, stroke, s)
            "hunyuan" -> drawHunyuan(color, stroke, s)
            "ernie" -> drawErnie(color, stroke, s)
            else -> drawOrbit(color, stroke, s)
        }
    }
}

private fun DrawScope.center() = Offset(size.width / 2f, size.height / 2f)

// 鲸：背弧 + 尾鳍，DeepSeek 的眼睛放在头部
private fun DrawScope.drawDeepSeek(c: Color, st: Stroke, s: Float) {
    val o = center()
    val p = Path().apply {
        moveTo(o.x - s * 0.30f, o.y + s * 0.06f)
        cubicTo(o.x - s * 0.34f, o.y - s * 0.18f, o.x - s * 0.02f, o.y - s * 0.30f, o.x + s * 0.14f, o.y - s * 0.14f)
        cubicTo(o.x + s * 0.24f, o.y - s * 0.04f, o.x + s * 0.26f, o.y + s * 0.12f, o.x + s * 0.34f, o.y + s * 0.16f)
        moveTo(o.x + s * 0.34f, o.y + s * 0.16f)
        lineTo(o.x + s * 0.20f, o.y + s * 0.24f)
        moveTo(o.x - s * 0.30f, o.y + s * 0.06f)
        cubicTo(o.x - s * 0.16f, o.y + s * 0.26f, o.x + s * 0.04f, o.y + s * 0.26f, o.x + s * 0.14f, o.y + s * 0.16f)
    }
    drawPath(p, c, style = st)
    drawCircle(c, radius = s * 0.045f, center = Offset(o.x - s * 0.14f, o.y - s * 0.02f))
}

// 智谱：GLM 的 Z 折线 + 上下两道横线
private fun DrawScope.drawGlm(c: Color, st: Stroke, s: Float) {
    val o = center()
    val p = Path().apply {
        moveTo(o.x - s * 0.22f, o.y - s * 0.22f)
        lineTo(o.x + s * 0.22f, o.y - s * 0.22f)
        lineTo(o.x - s * 0.22f, o.y + s * 0.22f)
        lineTo(o.x + s * 0.22f, o.y + s * 0.22f)
    }
    drawPath(p, c, style = st)
    drawLine(c, Offset(o.x - s * 0.30f, o.y - s * 0.08f), Offset(o.x - s * 0.30f, o.y + s * 0.08f), s * 0.08f, StrokeCap.Round)
}

// 通义千问：六边形花瓣
private fun DrawScope.drawQwen(c: Color, st: Stroke, s: Float) {
    val o = center()
    val r = s * 0.28f
    val p = Path()
    for (i in 0 until 6) {
        val a = Math.toRadians((60 * i - 90).toDouble())
        val x = o.x + (r * cos(a)).toFloat()
        val y = o.y + (r * sin(a)).toFloat()
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    drawPath(p, c, style = st)
    drawCircle(c, radius = s * 0.06f, center = o)
}

// Kimi：月牙（粗弧 + 一点）
private fun DrawScope.drawKimi(c: Color, s: Float) {
    val o = center()
    drawArc(
        color = c,
        startAngle = 55f,
        sweepAngle = 250f,
        useCenter = false,
        topLeft = Offset(o.x - s * 0.24f, o.y - s * 0.24f),
        size = Size(s * 0.48f, s * 0.48f),
        style = Stroke(width = s * 0.12f, cap = StrokeCap.Round)
    )
    drawCircle(c, radius = s * 0.05f, center = Offset(o.x + s * 0.22f, o.y - s * 0.06f))
}

// 豆包：圆角方 + 三个点
private fun DrawScope.drawDoubao(c: Color, s: Float) {
    val o = center()
    drawRoundRect(
        color = c, topLeft = Offset(o.x - s * 0.26f, o.y - s * 0.26f),
        size = Size(s * 0.52f, s * 0.52f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.16f, s * 0.16f),
        style = Stroke(width = s * 0.075f)
    )
    for (i in -1..1) {
        drawCircle(c, radius = s * 0.045f, center = Offset(o.x + i * s * 0.12f, o.y))
    }
}

// OpenAI：六瓣结（三个椭圆交叠旋转）
private fun DrawScope.drawOpenAi(c: Color, st: Stroke, s: Float) {
    val o = center()
    for (i in 0 until 3) {
        rotate(degrees = i * 60f, pivot = o) {
            drawOval(
                color = c,
                topLeft = Offset(o.x - s * 0.30f, o.y - s * 0.13f),
                size = Size(s * 0.60f, s * 0.26f),
                style = st
            )
        }
    }
}

// Claude：八道放射线，长短交替
private fun DrawScope.drawClaude(c: Color, st: Stroke, s: Float) {
    val o = center()
    for (i in 0 until 8) {
        val a = Math.toRadians((45 * i - 90).toDouble())
        val inner = if (i % 2 == 0) s * 0.10f else s * 0.16f
        val outer = if (i % 2 == 0) s * 0.30f else s * 0.24f
        drawLine(
            c,
            Offset(o.x + (inner * cos(a)).toFloat(), o.y + (inner * sin(a)).toFloat()),
            Offset(o.x + (outer * cos(a)).toFloat(), o.y + (outer * sin(a)).toFloat()),
            strokeWidth = s * 0.075f, cap = StrokeCap.Round
        )
    }
}

// Gemini：四角星
private fun DrawScope.drawGemini(c: Color, s: Float) {
    val o = center()
    val p = Path().apply {
        moveTo(o.x, o.y - s * 0.32f)
        cubicTo(o.x + s * 0.06f, o.y - s * 0.10f, o.x + s * 0.10f, o.y - s * 0.06f, o.x + s * 0.32f, o.y)
        cubicTo(o.x + s * 0.10f, o.y + s * 0.06f, o.x + s * 0.06f, o.y + s * 0.10f, o.x, o.y + s * 0.32f)
        cubicTo(o.x - s * 0.06f, o.y + s * 0.10f, o.x - s * 0.10f, o.y + s * 0.06f, o.x - s * 0.32f, o.y)
        cubicTo(o.x - s * 0.10f, o.y - s * 0.06f, o.x - s * 0.06f, o.y - s * 0.10f, o.x, o.y - s * 0.32f)
        close()
    }
    drawPath(p, c)
}

// Llama：双峰（山形）
private fun DrawScope.drawLlama(c: Color, st: Stroke, s: Float) {
    val o = center()
    val p = Path().apply {
        moveTo(o.x - s * 0.30f, o.y + s * 0.20f)
        lineTo(o.x - s * 0.14f, o.y - s * 0.22f)
        lineTo(o.x, o.y + s * 0.04f)
        lineTo(o.x + s * 0.14f, o.y - s * 0.22f)
        lineTo(o.x + s * 0.30f, o.y + s * 0.20f)
    }
    drawPath(p, c, style = st)
}

// Mistral：阶梯
private fun DrawScope.drawMistral(c: Color, st: Stroke, s: Float) {
    val o = center()
    val p = Path().apply {
        moveTo(o.x - s * 0.28f, o.y + s * 0.24f)
        lineTo(o.x - s * 0.28f, o.y - s * 0.04f)
        lineTo(o.x - s * 0.10f, o.y - s * 0.04f)
        lineTo(o.x - s * 0.10f, o.y - s * 0.24f)
        lineTo(o.x + s * 0.10f, o.y - s * 0.24f)
        lineTo(o.x + s * 0.10f, o.y + s * 0.04f)
        lineTo(o.x + s * 0.28f, o.y + s * 0.04f)
        lineTo(o.x + s * 0.28f, o.y + s * 0.24f)
    }
    drawPath(p, c, style = st)
}

// MiniMax：声波
private fun DrawScope.drawMinimax(c: Color, st: Stroke, s: Float) {
    val o = center()
    val hs = floatArrayOf(0.12f, 0.26f, 0.34f, 0.18f, 0.28f)
    for (i in hs.indices) {
        val x = o.x + (i - 2) * s * 0.13f
        drawLine(c, Offset(x, o.y - s * hs[i] / 2f), Offset(x, o.y + s * hs[i] / 2f), s * 0.075f, StrokeCap.Round)
    }
}

// 混元：同心环 + 轨道点
private fun DrawScope.drawHunyuan(c: Color, st: Stroke, s: Float) {
    val o = center()
    drawCircle(c, radius = s * 0.28f, center = o, style = st)
    drawCircle(c, radius = s * 0.12f, center = o)
    for (i in 0 until 4) {
        val a = Math.toRadians((90 * i - 45).toDouble())
        drawCircle(c, radius = s * 0.035f, center = Offset(o.x + (s * 0.28f * cos(a)).toFloat(), o.y + (s * 0.28f * sin(a)).toFloat()))
    }
}

// 文心：无限环
private fun DrawScope.drawErnie(c: Color, st: Stroke, s: Float) {
    val o = center()
    drawOval(c, topLeft = Offset(o.x - s * 0.32f, o.y - s * 0.14f), size = Size(s * 0.36f, s * 0.28f), style = st)
    drawOval(c, topLeft = Offset(o.x - s * 0.04f, o.y - s * 0.14f), size = Size(s * 0.36f, s * 0.28f), style = st)
}

// 兜底：一圈轨道 + 中心点
private fun DrawScope.drawOrbit(c: Color, st: Stroke, s: Float) {
    val o = center()
    drawCircle(c, radius = s * 0.27f, center = o, style = st)
    drawCircle(c, radius = s * 0.07f, center = o)
}