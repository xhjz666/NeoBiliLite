// ============================================================================
// NeoBiliLite — Neo Design Language（NDL）
// ----------------------------------------------------------------------------
// 一套面向「学习型视频客户端」的视觉语言，不是照搬 Material 默认值。
//
// 三条原则：
//   1. 内容优先：界面是纸，视频与文字是墨。大面积中性色，彩色只出现在
//      「品牌时刻」——品牌标识、主操作、AI 能力、当前选中态。
//   2. 光而不透：不做拟物玻璃，用极淡的渐变、1dp 描边和柔和内发光表达层次。
//   3. 手感一致：圆角、间距、动效共用一套刻度，任何新界面都能直接组合。
//
// 品牌色取自应用图标（紫 → 青的连续渐变），因此图标、启动页、按钮、
// AI 相关界面共享同一条色带，形成可识别的视觉签名。
// ============================================================================
package com.bililite.core

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object Neo {
    // ---- 品牌色带（取自图标） ----
    val Violet = Color(0xFF6D5CF6)        // 起点：紫
    val Indigo = Color(0xFF5B7CF8)        // 中段：蓝
    val Cyan = Color(0xFF2BD9F0)          // 终点：青
    val Mint = Color(0xFF3DE0C8)          // 辅助：薄荷

    /** 品牌色带（浅色背景） */
    val brandStops: List<Color> get() = listOf(Violet, Indigo, Cyan)

    /** 品牌渐变，135° 从左下到右上，与图标走向一致 */
    val brandGradient: Brush
        get() = Brush.linearGradient(listOf(Violet, Indigo, Cyan))

    /** 用于文字/图标的横向渐变（较克制，避免大面积高饱和） */
    val brandTextGradient: Brush
        get() = Brush.linearGradient(listOf(Violet, Color(0xFF4F8BF7), Color(0xFF17C3DE)))

    /** 品牌色的极淡底（选中态、标签、AI 卡片） */
    fun brandWash(dark: Boolean): Color =
        if (dark) Color(0x2E6D5CF6) else Color(0xFFF1EEFF)

    // ---- 中性色（冷灰，比纯黑更透气） ----
    val Ink = Color(0xFF0F1014)           // 最深，播放器/启动页底色
    val InkRaised = Color(0xFF17191F)     // 深色卡片
    val Paper = Color(0xFFFBFBFD)         // 浅色页面
    val PaperRaised = Color(0xFFFFFFFF)

    // ---- 功能色 ----
    val Success = Color(0xFF17B26A)
    val Warning = Color(0xFFF5A524)
    val Danger = Color(0xFFF04438)

    // ---- 圆角刻度 ----
    val rXs: Dp = 8.dp
    val rSm: Dp = 12.dp
    val rMd: Dp = 16.dp
    val rLg: Dp = 20.dp
    val rXl: Dp = 28.dp

    fun shapeSm() = RoundedCornerShape(rSm)
    fun shapeMd() = RoundedCornerShape(rMd)
    fun shapeLg() = RoundedCornerShape(rLg)

    // ---- 间距刻度（4 的倍数） ----
    val s1: Dp = 4.dp
    val s2: Dp = 8.dp
    val s3: Dp = 12.dp
    val s4: Dp = 16.dp
    val s6: Dp = 24.dp
    val s8: Dp = 32.dp

    // ---- 动效时长 ----
    const val DUR_FAST = 140
    const val DUR_BASE = 220
    const val DUR_SLOW = 360

    /** 把品牌色按透明度淡化，用于分隔线、描边、光环 */
    fun alpha(color: Color, a: Float) = color.copy(alpha = a.coerceIn(0f, 1f))

    // ---- v1.2.0 新增：字阶（Typography Scale）----
    // 目标"像 2026 年的现代 App"：更大的标题层级、更克制的正文、明确的字重对比。
    val display: Dp = 30.dp   // 大标题（欢迎语/总结标题）
    val titleL: Dp = 22.dp    // 页面标题
    val titleM: Dp = 18.dp    // 分区标题
    val bodyL: Dp = 15.dp     // 正文强调
    val body: Dp = 14.dp      // 正文
    val caption: Dp = 12.dp   // 次级信息
    val micro: Dp = 11.dp     // 辅助提示

    // ---- v1.2.0 新增：阴影 Token（按背景深度双套）----
    data class Elevation(val color: Color, val blur: Dp, val offsetY: Dp)
    fun elevation(level: Int, dark: Boolean): Elevation = when (level.coerceIn(0, 3)) {
        0 -> Elevation(Color.Transparent, 0.dp, 0.dp)
        1 -> Elevation(Color.Black.copy(alpha = if (dark) 0.32f else 0.08f), 8.dp, 2.dp)
        2 -> Elevation(Color.Black.copy(alpha = if (dark) 0.42f else 0.14f), 16.dp, 6.dp)
        else -> Elevation(Color.Black.copy(alpha = if (dark) 0.55f else 0.22f), 28.dp, 12.dp)
    }

    // ---- v1.2.0 新增：深浅双套语义色 ----
    fun surface(dark: Boolean): Color = if (dark) InkRaised else PaperRaised
    fun page(dark: Boolean): Color = if (dark) Ink else Paper
    fun onSurface(dark: Boolean): Color = if (dark) Color(0xFFEDEEF2) else Color(0xFF1C1C1E)
    fun onSurfaceMuted(dark: Boolean): Color = if (dark) Color(0xFF9AA0AE) else Color(0xFF8E8E93)
    fun outline(dark: Boolean): Color = if (dark) Color(0xFF2E313B) else Color(0xFFE5E5EA)
}

/** 设计语言版本，写入「关于」与设计说明，便于后续演进时对照 */
const val NEO_DESIGN_VERSION = "NDL 1.2"
