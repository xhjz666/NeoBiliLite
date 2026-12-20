// ============================================================================
// BiliLite — 液态玻璃引擎（按 Apple HIG 重做，minSdk24 全机型可用）
// ----------------------------------------------------------------------------
// Apple 的 Liquid Glass 是「动态材质」，三大支柱：
//   1) 背景提亮/半透明（regular 变体）—— 让下方内容透出但保持前景可读
//   2) 高光层随几何与动作变化 —— 边缘亮线、顶部弧形高光、光流动
//   3) 阴影感知背景 —— 在文字上加深、在纯色浅底上减淡
//
// 关于「真背景模糊」：Android 的 Compose 没有 backdrop-filter。对内容层直接加
// blur 会把内容本身糊掉（不可读），逐帧 PixelCopy 抓屏又极慢且耗电。因此本引擎
// 采用 HIG 更本质的做法——用半透明让内容透出 + 高光/阴影分层 + 【动态高光流动】
// 来营造「液态」感，而不是牺牲可读性换一个假的模糊。
//
// 性能三档（用户可调）：
//   0 省电：纯色 + 高光边，无任何模糊与动画
//   1 均衡：彩色模糊光斑模拟折射色散（静态）
//   2 极致：光斑 + 高光缓慢流动动画（真正的「动态材质」，开销略高）
// ----------------------------------------------------------------------------
package com.bililite.core

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 当前生效档位（0 省电 / 1 均衡 / 2 极致）。 */
internal fun effectiveQuality(): Int = BiliTheme.glassQuality.coerceIn(0, 2)

/**
 * 玻璃面板填充（regular 变体）：半透明 + 顶部提亮渐变。
 * 省电档用接近不透明底色保证可读；均衡/极致档更透明，让背景真正透出。
 */
internal fun glassFillBrush(): Brush {
    val quality = effectiveQuality()
    return when {
        quality == 0 -> {
            val base = if (BiliTheme.dark) Color(0xF2242933) else Color(0xF6FFFFFF)
            Brush.verticalGradient(listOf(base, base))
        }
        else -> {
            val top = if (BiliTheme.dark) Color(0x99262B35) else Color(0xCCFFFFFF)
            val bottom = if (BiliTheme.dark) Color(0x8020262E) else Color(0x99F2F6FA)
            Brush.verticalGradient(listOf(top, bottom))
        }
    }
}

/**
 * 透镜边框（高光层）：上缘亮、下缘暗，模拟玻璃厚度对光的折射。
 * 这是「液态玻璃」区别于普通毛玻璃的关键视觉信号之一。
 */
internal fun lensBorderStroke(width: Dp = 1.2.dp): BorderStroke = BorderStroke(
    width,
    Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (!BiliTheme.dark) 0.95f else 0.42f), // 顶部高光
            C.line.copy(alpha = 0.30f),                                        // 中段过渡
            Color.White.copy(alpha = if (!BiliTheme.dark) 0.45f else 0.12f)   // 底部反光
        )
    )
)

/** 背景感知阴影：浅色纯底更淡、深色底更明显（对应 HIG「shadow 感知下方内容」）。 */
internal fun glassShadowColor(): Color =
    Color.Black.copy(alpha = if (!BiliTheme.dark) 0.12f else 0.30f)

/** 顶部弧形高光：模拟光沿玻璃上缘流动；省电档省掉自定义绘制。 */
internal fun Modifier.glassTopHighlight(): Modifier {
    if (!BiliTheme.liquidGlass || effectiveQuality() == 0) return this
    return this.drawBehind {
        val bandHeight = size.height.coerceAtMost(64f) * 0.5f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (BiliTheme.dark) 0.14f else 0.30f),
                    Color.Transparent
                )
            ),
            topLeft = Offset.Zero,
            size = androidx.compose.ui.geometry.Size(size.width, bandHeight)
        )
    }
}

/** 光斑模糊：均衡/极致档用模糊的彩色光斑模拟玻璃下方透出的环境色。省电档不调用。 */
internal fun Modifier.glassBlobBlur(radius: Int): Modifier =
    this.blur(radius.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)

/** 档位名称与说明（供设置页展示）。 */
internal fun glassQualityLabel(q: Int): String = when (q) {
    0 -> "省电"
    1 -> "均衡"
    else -> "极致"
}

internal fun glassQualityDesc(q: Int): String = when (q) {
    0 -> "纯色底 + 高光边，最省电"
    1 -> "模糊光斑模拟折射，全机型流畅"
    else -> "光斑 + 高光流动，最接近 iOS（略耗电）"
}
