package com.bililite.core

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp

val LiquidGlassShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

internal class LiquidGlassPalette(
    val scheme: ColorScheme,
    val backdrop: List<Color>,
    card: Color,
    line: Color,
    input: Color,
    body: Color
) {
    val tokens = mapOf(
        "bg" to scheme.background,
        "card" to card,
        "t1" to scheme.onSurface,
        "t2" to scheme.onSurfaceVariant,
        "t3" to body,
        "line" to line,
        "block" to scheme.primary,
        "soft" to scheme.surfaceVariant,
        "onBlock" to scheme.onPrimary,
        "inputBg" to input,
        "watchedBg" to scheme.secondaryContainer,
        "watchedFg" to scheme.onSecondaryContainer,
        "primary" to scheme.primary
    )
}

/**
 * v2.6.0: 玻璃色板从当前主题派生。
 *
 * 旧版玻璃固定一套青绿，开了玻璃就整屏变绿，和品牌紫、AI 面板的深蓝撞在一起。
 * 现在玻璃只负责「透光感」，色相完全跟着用户选的配色走。
 */
internal fun liquidGlassPalette(dark: Boolean): LiquidGlassPalette {
    val p = BiliTheme.palette
    val wash = p.brand.copy(alpha = if (dark) 0.18f else 0.10f).compositeOver(p.bg)
    return LiquidGlassPalette(
        scheme = BiliTheme.colorScheme,
        backdrop = listOf(wash, p.bg, p.brand2.copy(alpha = if (dark) 0.14f else 0.08f).compositeOver(p.bg)),
        card = p.card.copy(alpha = if (dark) 0.84f else 0.88f),
        line = p.line,
        input = p.soft,
        body = p.t3
    )
}
