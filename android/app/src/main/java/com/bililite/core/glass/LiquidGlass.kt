// ============================================================================
// NeoBiliLite v3.5 — PiliGlass 液态玻璃引擎（逐行移植 PiliGlass 官方实现）
// ----------------------------------------------------------------------------
// 对齐来源：
//   · PiliGlass/shaders/liquid_glass_lens.frag（SukiSU-Ultra Lens.kt →
//     Kyant0/AndroidLiquidGlass，Apache-2.0）
//   · PiliGlass/lib/common/widgets/liquid_glass/liquid_glass.dart（渲染顺序：
//     先模糊、再透镜着色；tint 画在着色之后、内容之前；圆角裁剪）
//   · PiliGlass/lib/common/widgets/liquid_glass/glass_painters.dart
//     （GlassShadowPainter 只画形状外阴影、GlassRimPainter 左上→右下高光描边）
//   · PiliGlass/lib/common/ui_tokens.dart（UiGlass 各档位的 alpha / blur /
//     refraction / saturation / rim 数值）
//
// 与旧实现的关键差异（也是「按下出现黑色物块」的根因）：
//   1. 旧版把 RenderEffect 挂在「空内容」的 Canvas 图层上：按下时才挂载的按压
//      透镜面板第一帧图层为空，AGSL vibrancy 又把 alpha 写成 1.0，空图层被输出成
//      不透明黑块。现在先铺一层兜底不透明底色再画采样背景，且着色器原样保留
//      预乘 alpha，任何时刻都不会出现黑色方块。
//   2. 旧版用 Modifier.shadow 给玻璃加阴影：阴影画在玻璃下方，会透过半透明玻璃
//      显成黑色（按下时阴影加大更明显）。现在逐字照搬 GlassShadowPainter：用
//      evenOdd 区域把形状内部挖空，只画形状外阴影。
//   3. 旧版着色器把 vibrancy 的 alpha 强制设为 1，tint 是 rgab(255,255,255,0.08)；
//      现在着色器逐字对齐 PiliGlass（含预乘 alpha 限幅、圆角 SDF、circleMap 斜边、
//      depthEffect、三通道色散），tint 改成 surfaceContainerLow + PiliGlass 各档
//      alpha（dock 0.30 / 面板 0.66 / 按钮 0.66）。
//   4. 旧版渐变高光是自定义的径向大片白光；现在照搬 GlassRimPainter：左上→右下
//      线性渐变描边（peak = (dark ? 0.35 : 0.6) * opacity，stops 0/0.35/0.65/1）
//      再叠一圈 outlineVariant 细边。
// ============================================================================
package com.bililite.core.glass

import android.graphics.BlurMaskFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.composed
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bililite.core.BiliTheme
import com.bililite.core.C
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// 能力探测
// ---------------------------------------------------------------------------
object LiquidGlass {
    /** RenderEffect 从 API 31 起可用。 */
    val gpuAvailable: Boolean get() = Build.VERSION.SDK_INT >= 31

    /** AGSL 逐像素着色从 API 33 起可用（折射、色散需要它）。 */
    val lensAvailable: Boolean get() = Build.VERSION.SDK_INT >= 33

    /** 当前是否真正走玻璃渲染。 */
    val enabled: Boolean get() = BiliTheme.liquidGlass && gpuAvailable && BiliTheme.glassQuality > 0

    /** 档位：0 省电（纯色） 1 均衡（模糊） 2 极致（PiliGlass 极致：模糊 + 折射）。 */
    val quality: Int get() = BiliTheme.glassQuality.coerceIn(0, 2)
}

// ---------------------------------------------------------------------------
// 背景图层状态：由 LiquidGlassHost 创建，玻璃面板通过 CompositionLocal 取用
// ---------------------------------------------------------------------------
class LiquidGlassState internal constructor() {
    internal var layer: GraphicsLayer? = null
    internal var sourceOffset = Offset.Zero
    internal var sourceSize = IntSize.Zero
    internal var active: Boolean = false
    internal var frame by mutableIntStateOf(0)
}

val LocalLiquidGlass = compositionLocalOf<LiquidGlassState?> { null }

/**
 * 玻璃背景宿主。
 *
 * 把 [content] 录进一张离屏图层供玻璃采样；[overlay] 是玻璃面板/浮岛/底栏，
 * 它们与采样层是兄弟节点（不会自我采样），但仍在同一个 LocalLiquidGlass 下，
 * 因此能拿到真实背景。旧版把面板写在宿主外面，Local 为 null，面板只能走兜底
 * 纯色——这既造成「假玻璃」，也让部分面板在特定帧变成黑块。
 */
@Composable
fun LiquidGlassHost(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val state = remember { LiquidGlassState() }
    val layer = rememberGraphicsLayer()
    SideEffect { state.layer = layer }
    val on = LiquidGlass.enabled && active
    state.active = on

    CompositionLocalProvider(LocalLiquidGlass provides state) {
        Box(
            modifier
                .onGloballyPositioned {
                    state.sourceOffset = it.positionInWindow()
                    state.sourceSize = it.size
                }
        ) {
            if (on) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            val w = size.width.roundToInt().coerceAtLeast(1)
                            val h = size.height.roundToInt().coerceAtLeast(1)
                            layer.record(this, layoutDirection, IntSize(w, h)) {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(layer)
                            state.frame++
                        }
                ) { content() }
            } else {
                Box(Modifier.fillMaxSize()) { content() }
            }
            // 玻璃面板：不录进背景层，避免自我引用
            Box(Modifier.fillMaxSize()) { overlay() }
        }
    }
}

// ---------------------------------------------------------------------------
// PiliGlass 材质参数（逐项对应 UiGlass / GlassCapsule / GlassBox / GlassIconButton）
// ---------------------------------------------------------------------------
/** PiliGlass GlassShadowPainter.of 的投影参数。 */
data class GlassShadow(
    val color: Color = Color(0x14000000),
    val offsetY: Dp = 2.dp,
    val blurSigma: Dp = 8.dp,
)

/**
 * 玻璃材质。
 *
 * @param blurSigma         高斯模糊 sigma（dp），对应 LiquidGlass.blurSigma
 * @param refractionHeight  边缘折射带宽（dp），对应 uRefractionHeight
 * @param refractionAmount  最外缘取样偏移（dp），对应 uRefractionAmount
 * @param depthEffect       是否叠朝中心的深度折射
 * @param chromaticAberration 色散强度
 * @param saturation        vibrancy 饱和度（PiliGlass 1.5）
 * @param tint              底色；null 时用 surfaceContainerLow
 * @param tintAlpha         底色不透明度（PiliGlass 极致：shell 0.30 / panel 0.66）
 * @param cornerRadius      圆角半径
 * @param shadow            形状外投影；深色主题下 PiliGlass 不画阴影
 * @param rimOpacity        高光描边强度（PiliGlass rim 0.75 / 按钮 0.7×0.75）
 * @param innerShadow       按压内阴影（0..1）
 */
data class GlassStyle(
    val blurSigma: Float = 0f,
    val refractionHeight: Float = 0f,
    val refractionAmount: Float = 0f,
    val depthEffect: Boolean = false,
    val chromaticAberration: Float = 0f,
    val saturation: Float = 1.5f,
    val tint: Color? = null,
    val tintAlpha: Float = 1f,
    val cornerRadius: Dp = 24.dp,
    val shadow: GlassShadow? = null,
    val rimOpacity: Float = 0.75f,
    val innerShadow: Float = 0f,
) {
    companion object {
        private val shellShadow = GlassShadow(Color(0x14000000), 2.dp, 8.dp)
        private val panelShadow = GlassShadow(Color(0x1F000000), 8.dp, 24.dp)

        /** PiliGlass 极致档：shell alpha 0.30 / blur 3 / saturation 1.5 / 折射 24。 */
        fun shell(radius: Dp = 32.dp, refraction: Boolean = true): GlassStyle {
            val q = LiquidGlass.quality
            return when {
                q <= 0 -> GlassStyle(
                    blurSigma = 0f, saturation = 1f, tintAlpha = 0.96f,
                    cornerRadius = radius, rimOpacity = 0f,
                )
                q == 1 -> GlassStyle(
                    blurSigma = 6f, saturation = 1.5f, tintAlpha = 0.75f,
                    cornerRadius = radius, shadow = shellShadow,
                    refractionHeight = if (refraction) 24f else 0f,
                    refractionAmount = if (refraction) 24f else 0f,
                    rimOpacity = if (refraction) 0.75f else 0f,
                )
                else -> GlassStyle(
                    blurSigma = 3f, saturation = 1.5f, tintAlpha = 0.30f,
                    cornerRadius = radius, shadow = shellShadow,
                    refractionHeight = if (refraction) 24f else 0f,
                    refractionAmount = if (refraction) 24f else 0f,
                    rimOpacity = 0.75f,
                )
            }
        }

        /** 小玻璃胶囊（GlassCapsule）：折射 16 / 18，其余与 shell 一致。 */
        fun capsule(radius: Dp = 32.dp, refraction: Boolean = true): GlassStyle {
            val base = shell(radius, refraction)
            return if (refraction && LiquidGlass.quality >= 1) base.copy(
                refractionHeight = if (LiquidGlass.quality >= 2) 16f else 24f,
                refractionAmount = if (LiquidGlass.quality >= 2) 18f else 24f,
            ) else base
        }

        /** PiliGlass GlassBox（面板）：alpha 0.66 / blur 16 / 折射 16+18 / rim 0.75。 */
        fun panel(radius: Dp = 24.dp): GlassStyle {
            val q = LiquidGlass.quality
            return when {
                q <= 0 -> GlassStyle(
                    blurSigma = 0f, saturation = 1f, tintAlpha = 0.96f,
                    cornerRadius = radius, rimOpacity = 0f,
                )
                q == 1 -> GlassStyle(
                    blurSigma = 4f, saturation = 1.5f, tintAlpha = 0.75f,
                    cornerRadius = radius, shadow = panelShadow,
                    rimOpacity = 0f,
                )
                else -> GlassStyle(
                    blurSigma = 16f, saturation = 1.5f, tintAlpha = 0.66f,
                    cornerRadius = radius, shadow = panelShadow,
                    refractionHeight = 16f, refractionAmount = 18f,
                    rimOpacity = 0.75f,
                )
            }
        }

        /** PiliGlass 弹层/菜单（UiGlass.menu）：alpha 0.54 / 折射可开。 */
        fun sheet(radius: Dp = 24.dp): GlassStyle {
            val base = panel(radius)
            if (LiquidGlass.quality >= 2) return base.copy(tintAlpha = 0.54f)
            return base
        }

        /** 圆形按钮（GlassIconButton，liquid=true）：blur 3 / 折射 12+14 / rim 0.7。 */
        fun round(radius: Dp = 18.dp): GlassStyle {
            val q = LiquidGlass.quality
            return when {
                q <= 0 -> GlassStyle(
                    blurSigma = 0f, saturation = 1f, tintAlpha = 0.96f,
                    cornerRadius = radius, rimOpacity = 0f,
                )
                q == 1 -> GlassStyle(
                    blurSigma = 6f, saturation = 1.5f, tintAlpha = 0.75f,
                    cornerRadius = radius, shadow = shellShadow,
                    refractionHeight = 12f, refractionAmount = 14f,
                    rimOpacity = 0.525f,
                )
                else -> GlassStyle(
                    blurSigma = 3f, saturation = 1.5f, tintAlpha = 0.66f,
                    cornerRadius = radius, shadow = shellShadow,
                    refractionHeight = 12f, refractionAmount = 14f,
                    rimOpacity = 0.525f,
                )
            }
        }

        /** 底栏按压时选中胶囊上的清玻璃透镜（无模糊、无 tint、深度 + 色散 0.5）。 */
        fun lens(radius: Dp = 28.dp, pressed: Float = 1f): GlassStyle = GlassStyle(
            blurSigma = 0f,
            refractionHeight = 10f * pressed,
            refractionAmount = 14f * pressed,
            depthEffect = true,
            chromaticAberration = 0.5f,
            saturation = 1.5f,
            tint = Color.Transparent,
            tintAlpha = 0f,
            cornerRadius = radius,
            shadow = null,
            rimOpacity = 1f,
            innerShadow = 1f,
        )
    }
}

// ---------------------------------------------------------------------------
// AGSL 透镜：逐行移植 PiliGlass shaders/liquid_glass_lens.frag
// ---------------------------------------------------------------------------
// 与 Flutter 原版唯一的差别是入口与背景采样方式：Flutter 的 BackdropFilter
// 由引擎把屏幕画面作为 uTexture 传入；Android/Compose 没有 public backdrop
// shader，因此把同一张宿主背景层画进本图层，用 `content.eval(coord)` 采样，
// 坐标系就是面布局部物理像素，uRect=(0,0,w,h)，uRadii 四角同半径。
// uniform 名称、圆角 SDF、圆心方向梯度、circleMap 斜边曲线、depthEffect、
// 三通道色散、vibrancy 公式均与 PiliGlass 原文件一致。
private const val LENS_AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float4 uRect;
uniform float4 uRadii;
uniform float uRefractionHeight;
uniform float uRefractionAmount;
uniform float uDepthEffect;
uniform float uChromaticAberration;
uniform float uSaturation;

float radiusAt(float2 coord, float4 radii) {
  if (coord.x >= 0.0) {
    return coord.y <= 0.0 ? radii.y : radii.z;
  }
  return coord.y <= 0.0 ? radii.x : radii.w;
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
  float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
  float outside = length(max(cornerCoord, float2(0.0))) - radius;
  float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
  return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
  float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
  if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
    return sign(coord) * normalize(max(cornerCoord, float2(0.0)));
  }
  float gradX = step(cornerCoord.y, cornerCoord.x);
  return sign(coord) * float2(gradX, 1.0 - gradX);
}

float circleMap(float x) {
  return 1.0 - sqrt(1.0 - x * x);
}

float4 sampleBackdrop(float2 coord) {
  float2 clamped = clamp(coord, float2(0.0), max(uSize - float2(1.0, 1.0), float2(0.0)));
  return content.eval(clamped);
}

float4 vibrancy(float4 color) {
  float luminance = dot(color.rgb, float3(0.2126, 0.7152, 0.0722));
  color.rgb = clamp(mix(float3(luminance), color.rgb, uSaturation), 0.0, color.a);
  return color;
}

half4 main(float2 coord) {
  float2 halfSize = uRect.zw * 0.5;
  float2 centeredCoord = coord - uRect.xy - halfSize;
  float radius = radiusAt(centeredCoord, uRadii);

  float sd = sdRoundedRect(centeredCoord, halfSize, radius);
  if (uRefractionHeight <= 0.0 || -sd >= uRefractionHeight) {
    return half4(vibrancy(sampleBackdrop(coord)));
  }
  sd = min(sd, 0.0);

  float d = circleMap(1.0 - -sd / uRefractionHeight) * -uRefractionAmount;
  float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
  float2 centeredDir = centeredCoord;
  float centeredLen = length(centeredDir);
  centeredDir = centeredLen > 0.0001 ? centeredDir / centeredLen : float2(0.0);
  float2 grad = normalize(
    gradSdRoundedRect(centeredCoord, halfSize, gradRadius) +
    uDepthEffect * centeredDir
  );
  float2 refractedCoord = coord + d * grad;

  if (uChromaticAberration <= 0.0) {
    return half4(vibrancy(sampleBackdrop(refractedCoord)));
  }

  float dispersion = uChromaticAberration *
    ((centeredCoord.x * centeredCoord.y) / max(halfSize.x * halfSize.y, 1.0));
  float2 dispersedCoord = d * grad * dispersion;
  float4 red = sampleBackdrop(refractedCoord + dispersedCoord);
  float4 green = sampleBackdrop(refractedCoord);
  float4 blue = sampleBackdrop(refractedCoord - dispersedCoord);
  return half4(vibrancy(
    float4(red.r, green.g, blue.b, (red.a + green.a + blue.a) / 3.0)
  ));
}
"""

private class GlassRenderer(private val style: GlassStyle) {
    private var shader: RuntimeShader? = null
    private var shaderBroken = false
    private var effect: RenderEffect? = null
    private var builtW = -1
    private var builtH = -1
    private var builtRadius = -1f

    fun build(width: Int, height: Int, density: Float, radiusPx: Float): RenderEffect? {
        if (!LiquidGlass.gpuAvailable || width <= 0 || height <= 0) return null
        if (width == builtW && height == builtH && radiusPx == builtRadius) return effect
        val blurPx = style.blurSigma * density
        var base: RenderEffect? = if (blurPx > 0.01f) try {
            RenderEffect.createBlurEffect(
                blurPx.coerceIn(0.1f, 96f),
                blurPx.coerceIn(0.1f, 96f),
                Shader.TileMode.CLAMP
            )
        } catch (_: Throwable) { null } else null

        val wantLens = LiquidGlass.lensAvailable && LiquidGlass.quality >= 2 &&
            style.refractionHeight > 0f && style.refractionAmount > 0f
        if (wantLens && !shaderBroken) {
            val s = shader ?: try {
                RuntimeShader(LENS_AGSL).also { shader = it }
            } catch (_: Throwable) {
                shaderBroken = true
                null
            }
            if (s != null) {
                try {
                    val radius = radiusPx.coerceAtLeast(0f)
                    s.setFloatUniform("uSize", width.toFloat(), height.toFloat())
                    s.setFloatUniform("uRect", floatArrayOf(0f, 0f, width.toFloat(), height.toFloat()))
                    s.setFloatUniform("uRadii", floatArrayOf(radius, radius, radius, radius))
                    s.setFloatUniform("uRefractionHeight", style.refractionHeight * density)
                    s.setFloatUniform("uRefractionAmount", style.refractionAmount * density)
                    s.setFloatUniform("uDepthEffect", if (style.depthEffect) 1f else 0f)
                    s.setFloatUniform("uChromaticAberration", style.chromaticAberration)
                    s.setFloatUniform("uSaturation", style.saturation)
                    val lens = RenderEffect.createRuntimeShaderEffect(s, "content")
                    // PiliGlass: 先模糊，再透镜（chain 外是透镜、内是模糊）
                    base = if (base != null) RenderEffect.createChainEffect(lens, base) else lens
                } catch (_: Throwable) {
                    shaderBroken = true
                }
            }
        }
        effect = base
        builtW = width
        builtH = height
        builtRadius = radiusPx
        return base
    }
}

// ---------------------------------------------------------------------------
// 玻璃面板
// ---------------------------------------------------------------------------
/**
 * 一块 PiliGlass 液态玻璃。必须位于 [LiquidGlassHost] 的 `overlay` 中。
 *
 * @param alpha 透明度系数（0..1）。只线性调节底色不透明度，保留玻璃折射/高光，
 *              不会把玻璃变成实心；AI 岛滑杆用这个参数。
 */
@Composable
fun LiquidGlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    style: GlassStyle = GlassStyle.panel(),
    sampling: Boolean = true,
    alpha: Float = 1f,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val state = LocalLiquidGlass.current
    val on = LiquidGlass.enabled && state?.active == true && sampling
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var fallbackOrigin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val renderer = remember(style) { GlassRenderer(style) }
    val radiusPx = with(density) { style.cornerRadius.toPx().coerceAtMost(3000f) }
    val colorScheme = MaterialTheme.colorScheme
    val dark = BiliTheme.dark
    val tintBase = style.tint ?: colorScheme.surfaceContainerLow
    val tint = tintBase.copy(alpha = (style.tintAlpha * alpha).coerceIn(0f, 1f))
    val fallbackColor = tintBase.copy(alpha = (0.55f * alpha).coerceIn(0.12f, 0.8f))

    Box(
        modifier.onGloballyPositioned {
            coords = it
            fallbackOrigin = it.positionInWindow()
        }
    ) {
        // 1) 形状外阴影（GlassShadowPainter：evenOdd 挖空形状内部，绝不给玻璃内部压黑）
        val shadow = style.shadow
        if (!dark && shadow != null && shadow.color.alpha > 0f) {
            Box(Modifier.matchParentSize().drawBehind { drawGlassOuterShadow(shadow, shape) })
        }

        // 2) 背景采样 + 模糊 + AGSL 透镜
        if (on && state != null) {
            Canvas(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                        compositingStrategy = CompositingStrategy.Offscreen
                        val w = size.width.roundToInt()
                        val h = size.height.roundToInt()
                        // 只有有效尺寸与有效背景时才挂 RenderEffect——
                        // 绝不对空图层套着色器（旧版黑块根因）
                        renderEffect = if (w > 0 && h > 0 && state.sourceSize.width > 0) {
                            renderer.build(w, h, density.density, radiusPx)?.asComposeRenderEffect()
                        } else null
                    }
            ) {
                val frame = state.frame
                if (frame >= 0) {
                    // 先铺一层不透明的主题底色：即使宿主层还没录好或采样越界，
                    // 输出也是干净底色而不是黑色。
                    drawRect(C.bg)
                    val layer = state.layer
                    if (layer != null && state.sourceSize.width > 0) {
                        val origin = runCatching { coords?.positionInWindow() }.getOrNull() ?: fallbackOrigin
                        withTransform({
                            translate(state.sourceOffset.x - origin.x, state.sourceOffset.y - origin.y)
                        }) { drawLayer(layer) }
                    }
                }
            }
        } else {
            // 无宿主（独立弹窗/低版本）：PiliGlass 兼容兜底，保留透明观感而非实心
            Box(
                Modifier.matchParentSize().clip(shape).drawBehind {
                    drawRect(fallbackColor)
                }
            )
        }

        // 3) tint（PiliGlass 在着色之后、内容之前画 color）
        if (tint.alpha > 0.001f) {
            Box(Modifier.matchParentSize().clip(shape).background(tint))
        }

        // 4) 内容
        content()

        // 5) 高光描边 + 暗色细边（GlassRimPainter）
        Box(
            Modifier.matchParentSize().drawWithContent {
                drawContent()
                drawGlassRim(
                    shape = shape,
                    opacity = style.rimOpacity,
                    isDark = dark,
                    edge = if (dark) colorScheme.outlineVariant
                           else colorScheme.outlineVariant.copy(alpha = 0.75f),
                    innerShadow = style.innerShadow,
                )
            }
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.roundRectOf(
    shape: Shape,
): RoundRect? {
    val outline = shape.createOutline(size, LayoutDirection.Ltr, this)
    return when (outline) {
        is androidx.compose.ui.graphics.Outline.Rounded -> outline.roundRect
        else -> null
    }
}

/** PiliGlass GlassShadowPainter：clip evenOdd 只保留形状外，再画模糊投影。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlassOuterShadow(
    shadow: GlassShadow,
    shape: Shape,
) {
    val rrect = roundRectOf(shape) ?: return
    val blurPx = shadow.blurSigma.toPx().coerceIn(0f, 96f)
    val offsetYPx = shadow.offsetY.toPx()
    val pad = blurPx * 2f + 40f
    val path = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(-pad, -pad, size.width + pad, size.height + pad))
        addRoundRect(rrect)
    }
    clipPath(path) {
        val shifted = Rect(
            rrect.left,
            rrect.top + offsetYPx,
            rrect.right,
            rrect.bottom + offsetYPx,
        )
        val fp = android.graphics.Paint().apply {
            isAntiAlias = true
            color = shadow.color.toArgb()
            style = android.graphics.Paint.Style.FILL
            maskFilter = BlurMaskFilter(blurPx.coerceAtLeast(0.1f), BlurMaskFilter.Blur.NORMAL)
        }
        drawContext.canvas.nativeCanvas.drawRoundRect(
            shifted.left, shifted.top, shifted.right, shifted.bottom,
            rrect.topLeftCornerRadius.x, rrect.topLeftCornerRadius.y,
            fp
        )
    }
}

/** PiliGlass GlassRimPainter：edge 细边 + 左上→右下高光渐变 + 可选内阴影。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlassRim(
    shape: Shape,
    opacity: Float,
    isDark: Boolean,
    edge: Color,
    innerShadow: Float = 0f,
) {
    val rrect = roundRectOf(shape) ?: return
    val corner = CornerRadius(rrect.topLeftCornerRadius.x, rrect.topLeftCornerRadius.y)
    val inset = 0.5.dp.toPx()

    if (innerShadow > 0f) {
        // PiliGlass GlassRimPainter：clipRRect 后对 inflate(width/2) 的描边做模糊，
        // 只有落在圆角矩形内侧的那半圈会显示出来 —— 形成真正的内阴影，而不是整块压黑。
        val width = 8.dp.toPx() * innerShadow
        val fp = android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(
                (255f * 0.15f * innerShadow).toInt().coerceIn(0, 255), 0, 0, 0
            )
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = width
            maskFilter = BlurMaskFilter((width / 2f).coerceAtLeast(0.1f), BlurMaskFilter.Blur.NORMAL)
        }
        clipPath(Path().apply { addRoundRect(rrect) }) {
            drawContext.canvas.nativeCanvas.drawRoundRect(
                rrect.left - width / 2f,
                rrect.top - width / 2f,
                rrect.right + width / 2f,
                rrect.bottom + width / 2f,
                corner.x + width / 2f,
                corner.y + width / 2f,
                fp
            )
        }
    }

    // 暗色/亮色 outlineVariant 细边（PiliGlass 先画 edge）
    drawRoundRect(
        color = edge,
        topLeft = Offset(inset, inset),
        size = Size(size.width - inset * 2, size.height - inset * 2),
        cornerRadius = CornerRadius((corner.x - inset).coerceAtLeast(0f), (corner.y - inset).coerceAtLeast(0f)),
        style = Stroke(width = (if (isDark) 1.dp else 0.8.dp).toPx()),
    )

    if (opacity <= 0f) return
    val peak = (if (isDark) 0.35f else 0.6f) * opacity
    drawRoundRect(
        topLeft = Offset(inset, inset),
        size = Size(size.width - inset * 2, size.height - inset * 2),
        cornerRadius = CornerRadius((corner.x - inset).coerceAtLeast(0f), (corner.y - inset).coerceAtLeast(0f)),
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = peak),
                Color.White.copy(alpha = 0f),
                Color.White.copy(alpha = 0f),
                Color.White.copy(alpha = peak * 0.5f),
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        style = Stroke(width = 1.dp.toPx())
    )
}

@Composable
private fun BoxScope.GlassRim(shape: Shape) = Unit

/** 玻璃边缘高光 brush（旧调用点保留）。 */
@Composable
fun glassRimBrush(): Brush {
    val dark = BiliTheme.dark
    val peak = if (dark) 0.35f else 0.6f
    return Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = peak),
            Color.White.copy(alpha = 0f),
            Color.White.copy(alpha = 0f),
            Color.White.copy(alpha = peak * 0.5f)
        )
    )
}

// ---------------------------------------------------------------------------
// 按压回弹：照搬 PiliGlass LiquidPress 的弹簧参数（swell 最大 1/8，stiffness 311）
// ---------------------------------------------------------------------------
private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

fun Modifier.glassJellyPress(
    pressedScaleX: Float = 1.125f,
    pressedScaleY: Float = 1.125f,
    originShift: Float = 0.30f,
    enabled: Boolean = true
): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    var pressFraction by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(pressed) {
        if (pressed) {
            progress.animateTo(1f, androidx.compose.animation.core.spring(
                dampingRatio = 0.593f, stiffness = 311f))
        } else {
            progress.animateTo(0f, androidx.compose.animation.core.spring(
                dampingRatio = 0.593f, stiffness = 311f))
        }
    }
    this
        .graphicsLayer {
            val p = progress.value
            if (p > 0.001f) {
                scaleX = lerp(1f, pressedScaleX, p)
                scaleY = lerp(1f, pressedScaleY, p)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(
                    (pressFraction.x + (0.5f - pressFraction.x) * originShift).coerceIn(0f, 1f),
                    (pressFraction.y + (0.5f - pressFraction.y) * originShift).coerceIn(0f, 1f))
            }
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                pressFraction = Offset(
                    (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                    (down.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f))
                pressed = true
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.all { !it.pressed }) break
                    }
                } finally {
                    pressed = false
                }
            }
        }
}

/** 500ms 果冻回弹曲线：1 − e^(−5t)·cos(9t)。 */
fun jellyReleaseEasing(): androidx.compose.animation.core.Easing =
    androidx.compose.animation.core.Easing { t ->
        val e = kotlin.math.exp(-5f * t)
        1f - e * kotlin.math.cos(9f * t)
    }

/** 体积光外发光（保留旧 API）。 */
fun Modifier.glassGlow(color: Color = Color.White): Modifier = this.drawBehind {
    val inset = min(size.width, size.height) * 0.03f
    val radius = size.height / 2f
    val expand = inset
    for (i in 0..2) {
        val extra = expand * (i + 1) / 2f
        drawRoundRect(
            color = color.copy(alpha = 0.10f / (i + 1)),
            topLeft = Offset(-extra, -extra),
            size = Size(size.width + extra * 2, size.height + extra * 2),
            cornerRadius = CornerRadius(radius + extra)
        )
    }
}

/** 无背景图层时的兜底底色（保留旧 API）。 */
@Composable
fun glassFallbackColor(): Color {
    val solid = BiliTheme.glassQuality == 0 || !LiquidGlass.gpuAvailable
    return if (BiliTheme.dark) {
        if (solid) Color(0xF01A1C22) else Color(0xB31A1C22)
    } else {
        if (solid) Color(0xF4FBFCFE) else Color(0xC7FBFCFE)
    }
}
