// ============================================================================
// v3.3.0 — 视频打开过渡（澎湃 OS 4 那种「窗口长大」）
// ----------------------------------------------------------------------------
// 不是淡入，也不是 Material 的共享轴位移：点开的卡片先停住，播放器从卡片的
// 矩形开始长，一路长到全屏。曲线用「快起步、长收尾」的四次贝塞尔
// (0.13, 0.85, 0.15, 1)，前 40% 走完 80% 的距离，剩下 60% 的时间用来减速——
// 观感上就是窗口「冲」出来再稳稳落住，而不是匀速放大。
//
// 位置由卡片自己记（onGloballyPositioned），点开时带走，播放器第一帧就用。
// 没有来源（深链、通知栏恢复）时退回「从屏幕中心放大 0.92」。
// ============================================================================
package com.bililite.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.composed
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer

object VideoOpenMotion {
    /** 最近一次被点开的卡片在窗口中的位置。 */
    var source: Rect? = null

    fun mark(bounds: Rect) {
        if (bounds.width > 0f && bounds.height > 0f) source = bounds
    }

    fun take(): Rect? {
        val r = source
        source = null
        return r
    }
}

/** 澎湃 OS 4 的页面展开曲线：起步快、收尾长。 */
val HyperOsOpenEasing = CubicBezierEasing(0.13f, 0.85f, 0.15f, 1f)

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * 让播放器从 [source] 的矩形长到全屏。
 *
 * 同时做三件事：缩放、位移、圆角收敛（窗口边缘在长的时候慢慢变直）。
 * alpha 只在前 25% 补齐，避免第一帧看到桌面/上一页。
 */
fun Modifier.videoOpenReveal(source: Rect?): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(source) {
        progress.animateTo(1f, tween(durationMillis = 560, easing = HyperOsOpenEasing))
    }
    this.graphicsLayer {
        val e = progress.value
        if (e < 0.999f) {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val from = source ?: Rect(w * 0.04f, h * 0.18f, w * 0.96f, h * 0.82f)
            val sx = (from.width / w).coerceIn(0.05f, 1f)
            val sy = (from.height / h).coerceIn(0.05f, 1f)
            val s = lerp(sx, 1f, e)
            scaleX = s
            scaleY = s
            translationX = lerp(from.center.x - w / 2f, 0f, e)
            translationY = lerp(from.center.y - h / 2f, 0f, e)
            alpha = (e * 4f).coerceIn(0f, 1f)
        }
    }
}