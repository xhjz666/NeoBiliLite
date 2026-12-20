// ============================================================================
// BiliLite — AGSL 真折射引擎（第二套 / 顶级性能档，Android 13+ API 33）
// ----------------------------------------------------------------------------
// 原理与 Kyant Backdrop / fletchmckee Liquid 同源思路，纯手写零依赖，不升级工具链：
//   • 圆角矩形 SDF + 距离梯度法线
//   • 按法线偏移采样：中心折射弱、边缘折射强（透镜曲线）
//   • R/G/B 三通道不同偏移 → 克制色散
//   • 菲涅尔式边缘高光
// 通过 android.graphics.RuntimeShader + RenderEffect 作用于图形层，
// 对节点下方已绘制的背景进行真实折射采样，而非高斯模糊。
// minSdk24 上本引擎自动禁用，回退到方案 A（HIG 光效版）。
// ----------------------------------------------------------------------------
package com.bililite.core

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/** 是否支持 AGSL 真折射（需 Android 13 / API 33）。 */
val supportsRefraction: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** 当前是否启用真折射引擎（用户选了引擎1且机型支持）。 */
fun isRefractionActive(): Boolean =
    BiliTheme.liquidGlass && BiliTheme.glassEngine == 1 && supportsRefraction

// AGSL：对输入背景做圆角矩形透镜折射。inputShader 由 RenderEffect 注入节点下方内容。
private const val REFRACTION_AGSL = """
    uniform shader inputShader;
    uniform float2 size;
    uniform float corner;
    uniform float refraction;
    uniform float dispersion;

    float sdRoundRect(float2 p, float2 halfSize, float r) {
        float2 q = abs(p) - halfSize + r;
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    half4 main(float2 xy) {
        float2 halfSize = size * 0.5;
        float2 p = xy - halfSize;
        float d = sdRoundRect(p, halfSize, corner);
        if (d > 0.0) {
            return inputShader.eval(xy);
        }
        float e = 1.0;
        float2 n = normalize(float2(
            sdRoundRect(p + float2(e, 0.0), halfSize, corner) - d,
            sdRoundRect(p + float2(0.0, e), halfSize, corner) - d
        ) + float2(0.0001));
        float edge = clamp(-d / max(corner, 1.0), 0.0, 1.0);
        float lens = refraction * (1.0 - edge * edge) * 26.0;
        float2 offset = n * lens;
        float r = inputShader.eval(xy + offset * (1.0 + dispersion)).r;
        float g = inputShader.eval(xy + offset).g;
        float b = inputShader.eval(xy + offset * (1.0 - dispersion)).b;
        float fresnel = pow(edge, 3.0) * 0.35;
        return half4(
            saturate(r + fresnel),
            saturate(g + fresnel),
            saturate(b + fresnel),
            1.0
        );
    }
"""

/**
 * 给玻璃面板施加真折射 RenderEffect。低版本/未启用时原样返回，零开销。
 * uniform 在 graphicsLayer 的绘制阶段按当前尺寸设置，避免作用域问题。
 *
 * v2.8.0 fix（关键）: 原来用 RenderEffect.createShaderEffect(shader)——
 * 那只是「裸跑一个 shader」，声明的 inputShader uniform 根本没有绑定图层内容，
 * eval 拿不到输入，引擎 1 在 API 33+ 上从未真正渲染出折射。
 * 正确 API 是 createRuntimeShaderEffect(shader, "inputShader")：
 * 它把节点下方已绘制的内容作为 inputShader 注入 AGSL。
 */
@Composable
fun Modifier.refractionGlass(
    cornerPx: Float = 28f,
    refraction: Float = 0.16f,
    dispersion: Float = 0.12f
): Modifier {
    if (!isRefractionActive()) return this
    val shader = remember { RuntimeShader(REFRACTION_AGSL) }
    return this.graphicsLayer {
        shader.setFloatUniform("corner", cornerPx)
        shader.setFloatUniform("refraction", refraction)
        shader.setFloatUniform("dispersion", dispersion)
        shader.setFloatUniform("size", size.width, size.height)
        renderEffect = try {
            RenderEffect.createRuntimeShaderEffect(shader, "inputShader").asComposeRenderEffect()
        } catch (_: Throwable) {
            // 个别 ROM 的 Skia 版本不支持时静默回退，不让玻璃面板整体失效
            null
        }
    }
}
