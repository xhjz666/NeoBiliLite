// ============================================================================
// BiliLite — 真·液态玻璃桥接层
// ----------------------------------------------------------------------------
// 基于 fletchmckee/liquid (AGSL RuntimeShader)：先用 .liquefiable(state) 标记
// 背景源，再让玻璃控件 .liquid(state) 采样并折射它——采样的是真实背景像素，
// 而不是本项目早期自造的半透明毛玻璃。
// Android 13(API33)+ 完整透镜折射；低版本自动降级为 frost 模糊 + tint。
// ============================================================================
package com.bililite.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.liquid
import io.github.fletchmckee.liquid.rememberLiquidState

/** 当前是否使用真折射引擎（液态玻璃开启 + 用户选了 AGSL 引擎 + 系统支持）。 */
val useTrueLiquid: Boolean
    @Composable get() = BiliTheme.liquidGlass && BiliTheme.glassEngine == 1 && supportsRefraction

/** 在液态玻璃子树中共享 LiquidState；非玻璃模式下为 null。 */
val LocalLiquidState = compositionLocalOf<LiquidState?> { null }

/**
 * 提供 LiquidState 给子树。放在主内容 Box 外层，背景源与玻璃控件共享同一 state。
 */
@Composable
fun ProvideLiquidState(content: @Composable () -> Unit) {
    val state = rememberLiquidState()
    CompositionLocalProvider(LocalLiquidState provides state) { content() }
}

/** 把某个节点标记为真折射的背景源（玻璃栏会采样它下方的像素）。 */
@Composable
fun Modifier.liquidSource(): Modifier {
    val state = LocalLiquidState.current
    return if (state != null && useTrueLiquid) this.liquefiable(state) else this
}

/**
 * 真·液态玻璃 modifier：采样背景源做 AGSL 透镜折射 + 色散 + 边缘高光。
 * 未启用真引擎时原样返回（由调用方叠加传统 glassIsland 兜底）。
 */
@Composable
fun Modifier.liquidGlassSurface(shape: Shape): Modifier {
    val state = LocalLiquidState.current
    if (state == null || !useTrueLiquid) return this
    return this.liquid(state) {
        frost = 8.dp
        this.shape = shape
        refraction = 0.55f
        curve = 0.7f
        edge = 1.2f
        tint = Color.White.copy(alpha = 0.16f)
        saturation = 1.35f
        dispersion = 0.20f
        contrast = 1.05f
    }
}
