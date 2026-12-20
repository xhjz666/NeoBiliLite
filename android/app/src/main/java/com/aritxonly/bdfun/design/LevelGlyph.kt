package com.aritxonly.bdfun.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** 视频和直播的亮度与音量手势提示共用的连续变化图标。 */
@Composable
fun LevelGlyph(brightness: Boolean, value: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.size(24.dp)) {
        val s = size.minDimension
        val level = value.coerceIn(0f, 1f)
        val stroke = s * 0.075f
        if (brightness) {
            val center = Offset(s * 0.5f, s * 0.5f)
            drawCircle(Color.White, radius = s * 0.20f, center = center, style = Stroke(stroke))
            repeat(8) { index ->
                val angle = index * kotlin.math.PI / 4.0
                val dx = cos(angle).toFloat(); val dy = sin(angle).toFloat()
                val inner = s * 0.32f
                val outer = inner + s * (0.04f + 0.12f * level)
                drawLine(Color.White, Offset(center.x + dx * inner, center.y + dy * inner),
                    Offset(center.x + dx * outer, center.y + dy * outer), stroke, cap = StrokeCap.Round)
            }
        } else {
            val speaker = Path().apply {
                moveTo(s * 0.16f, s * 0.39f); lineTo(s * 0.29f, s * 0.39f)
                lineTo(s * 0.47f, s * 0.25f); lineTo(s * 0.47f, s * 0.75f)
                lineTo(s * 0.29f, s * 0.61f); lineTo(s * 0.16f, s * 0.61f); close()
            }
            drawPath(speaker, Color.White, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            repeat(2) { index ->
                val amount = (level * 2f - index).coerceIn(0f, 1f)
                if (amount > 0f) {
                    val radius = s * (0.19f + index * 0.13f)
                    val center = Offset(s * 0.48f, s * 0.5f)
                    drawArc(Color.White.copy(alpha = amount), -48f * amount, 96f * amount, false,
                        Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2),
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
        }
    }
}
