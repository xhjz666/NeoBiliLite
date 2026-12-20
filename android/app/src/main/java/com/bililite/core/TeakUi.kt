// ============================================================================
// NeoBiliLite v3.0.0 — TeakUI 适配层（逐文件移植自 QxTeak/bdFun 的 TeakUI 设计库）
// ----------------------------------------------------------------------------
// 来源：bdFun/TeakUI/src/main/kotlin/com/aritxonly/bdfun/design/
//   · BdFunPalette.kt —— 品牌色唯一宿主（AcPink / HyperBlue 双品牌、页面底色、深浅板）
//   · LevelGlyph.kt  —— 亮度/音量手势的连续变化图标（逐字移植绘制逻辑）
//   · VideoActionMenu.kt —— 玻璃锚定菜单（TeakAnchoredGlassMenu 等价实现：
//     minWidth 168dp / maxWidth 236dp / maxHeight 420dp，danger 红 #E5484D）
// ============================================================================
package com.bililite.core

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

/** bdFun 品牌色数据（BdFunPalette 逐值移植），不持有设置或进程状态。 */
object TeakPalette {
    val AcPink = Color(0xFFFB7299)
    val AcPinkDeep = Color(0xFFE45C82)
    val HyperBlue = Color(0xFF3482FF)
    val HyperBlueDeep = Color(0xFF1D63D8)

    /** bdFun 通用危险色（TeakVideoActionMenu 的 danger 项）。 */
    val Danger = Color(0xFFE5484D)

    fun brand(style: Int): Color = if (style == 1) HyperBlue else AcPink
    fun brandDeep(style: Int): Color = if (style == 1) HyperBlueDeep else AcPinkDeep
    fun pageBackground(dark: Boolean): Color = if (dark) Color.Black else Color(0xFFF3F3F3)
}

/** 兼容旧调用；实现来自 bdFun TeakUI。 */
@Composable
fun LevelGlyph(brightness: Boolean, value: Float, modifier: Modifier = Modifier) =
    com.aritxonly.bdfun.design.LevelGlyph(brightness, value, modifier)

/** 视频卡片长按 / 省略号共用的下拉菜单项（TeakVideoMenuItem 移植）。 */
data class TeakMenuItemData(
    val label: String,
    val enabled: Boolean = true,
    val danger: Boolean = false,
    val onClick: () -> Unit,
)
