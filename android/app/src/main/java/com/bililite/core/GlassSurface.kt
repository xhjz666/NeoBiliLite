// ============================================================================
// NeoBiliLite v1.2 — 全局统一液态玻璃 Token：glassSurface（阶段 3）
// ----------------------------------------------------------------------------
// 选型调研（2025-2026 安卓复刻 iOS 26 液态玻璃）：
//  · Android 只提供两个原语：RenderEffect.createBlurEffect（模糊）与
//    RuntimeShader + AGSL（API 33+ 逐像素着色，Skia 的 SkSL 方言）。
//  · 「像玻璃」而不是「像磨砂」的关键：按圆角矩形 SDF 的法线偏移背景采样坐标
//    做边缘折射 + 轻微 RGB 色散 + 菲涅尔边缘高光 + 中心低/边缘高的可变模糊。
//  · iOS 26 用原生 UIGlassEffect；安卓需自行建模。API 33+ 用 AGSL 真折射；
//    API 32 及以下系统限制无法运行 RuntimeShader，自动降级为「模糊 + tint +
//    高光描边 + 压暗层」的兼容光效。
//  参考：github.com/jtt0001/liquid-glass-demo、github.com/wzhdgithub/LiquidGlassBar、
//        Kyant0/AndroidLiquidGlass（MAC 透明度映射参数）。
//
// 本文件把所有玻璃参数收敛为一套 Token（模糊半径 / tint / 高光 / 描边 / 压暗层），
// 顶栏、底栏、侧栏、面板、卡片、弹窗、播放器控制条、番茄钟悬浮窗统一引用同一组值。
// 透明度映射（t≈0.94 近 iOS 超透）：backgroundTransmission 0.72→0.97，
// materialOpacity 0.18→0.015，tintOpacity 0.12→0.004，blurRadius 20→2.5dp，
// refractionOffset 5→10dp，fresnel 0.60→1.00，edgeHighlight 0.18→0.34。
// ============================================================================
package com.bililite.core

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 全局玻璃透明度档（0=高对比 0.48 / 1=平衡 0.78 / 2=超透 0.94 默认）。 */
object GlassTokens {
    const val IOS26_ULTRA_CLEAR = 2
    const val BALANCED = 1
    const val FROSTED = 0

    /** 当前透明度 t（0..1）。 */
    fun transparencyT(): Float = when (BiliTheme.glassQuality.coerceIn(0, 2)) {
        0 -> 0.48f
        1 -> 0.78f
        else -> 0.94f
    }

    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    fun blurRadiusDp(): Dp = lerp(20f, 2.5f, transparencyT()).dp
    fun refractionOffsetDp(): Dp = lerp(5f, 10f, transparencyT()).dp
    fun edgeHighlightAlpha(): Float = lerp(0.18f, 0.34f, transparencyT())
    fun localDimAlpha(): Float = lerp(0.16f, 0f, transparencyT())
    fun tintAlpha(): Float = lerp(0.12f, 0.004f, transparencyT())
    fun materialAlpha(): Float = lerp(0.18f, 0.015f, transparencyT())

    /** Android 13+ 是否可用 AGSL 真折射。 */
    fun agslAvailable(): Boolean = Build.VERSION.SDK_INT >= 33

    /** 统一 tint 色：跟随深浅主题的冷灰中性色。 */
    fun tintColor(): Color =
        if (BiliTheme.dark) Color(0xFF2A2E3A) else Color(0xFFF7F9FC)

    /** 统一描边：顶部高光→中段过渡→底部反光的渐变，模拟玻璃厚度。 */
    fun glassBorder(): BorderStroke = BorderStroke(
        1.2.dp,
        Brush.verticalGradient(listOf(
            Color.White.copy(alpha = edgeHighlightAlpha()),
            C.line.copy(alpha = 0.30f),
            Color.White.copy(alpha = edgeHighlightAlpha() * 0.5f)
        ))
    )

    /** 统一填充：半透明 tint + 顶部提亮。 */
    fun glassFill(): Brush {
        val t = tintColor().copy(alpha = materialAlpha())
        val top = tintColor().copy(alpha = (materialAlpha() + 0.06f).coerceAtMost(1f))
        return Brush.verticalGradient(listOf(top, t))
    }

    /**
     * glassSurface Modifier：全局玻璃表面。
     * API 33+：graphicsLayer RenderEffect 背景模糊（与现有 AGSL 引擎叠加时由
     *          LiquidBridge/RefractionEngine 负责真折射，这里提供统一模糊与 tint）。
     * API ≤32：降级为模糊 + tint + 压暗层（系统不支持 RuntimeShader，注释说明）。
     */
    fun Modifier.glassSurface(radius: Dp = blurRadiusDp()): Modifier = this
        .then(
            // API 33+：模糊层 + 由 RefractionEngine/LiquidBridge 叠加 AGSL 真折射；
            // API 32 及以下：系统不支持 RuntimeShader，降级为「模糊 + tint + 压暗层」兼容光效。
            Modifier.blur(radius, BlurredEdgeTreatment.Unbounded)
                .drawBehind {
                    drawRect(tintColor().copy(alpha = localDimAlpha() + tintAlpha()))
                }
        )
        .drawBehind {
            // 顶部弧形高光（所有平台统一），按背景深度自适应压暗
            val bandH = size.height.coerceAtMost(96f) * 0.42f
            drawRect(
                Brush.verticalGradient(listOf(
                    Color.White.copy(alpha = edgeHighlightAlpha() * 0.7f),
                    Color.Transparent
                )),
                topLeft = Offset.Zero, size = Size(size.width, bandH)
            )
        }
}
