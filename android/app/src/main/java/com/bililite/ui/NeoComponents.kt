// ============================================================================
// Neo Design Language — 通用组件（v3.1.0：整体改挂 Teak 设计系统）
// ----------------------------------------------------------------------------
// 这里原来是 NDL 自造的一套「渐变 + 高饱和」组件，和 bdFun/Teak 的克制观感冲突。
// v3.1.0 起对外签名不变，内部全部换成 Teak 令牌：
//   NeoWordmark       品牌字标（唯一允许渐变的地方）
//   NeoGradientButton 主操作 —— 改成 AcPink 实心胶囊 + 按压缩放 0.97
//   NeoSourceBadge    来源标签 —— 品牌淡底胶囊
//   NeoGroupLabel     分组小标题 —— 13sp 粗体 + 前置小圆点
//   NeoHairline       分隔线 —— Teak.line 细线，不再用品牌渐变色带
//   NeoBadgeRow       横向标签组
// ============================================================================
package com.bililite.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.core.Neo
import com.bililite.core.Teak
import com.bililite.core.teakClickable

/** 品牌字标：整屏唯一允许使用高饱和渐变的地方 */
@Composable
fun NeoWordmark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 26.sp,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        "NeoBiliLite",
        modifier = modifier,
        textAlign = align,
        style = TextStyle(
            brush = Neo.brandTextGradient,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
        ),
    )
}

/** 主操作按钮：AcPink 实心胶囊（bdFun 只有实心主按钮，没有渐变主按钮） */
@Composable
fun NeoGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Int = 46,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(Teak.pillShape)
            .background(if (enabled) Teak.accent else Teak.soft)
            .teakClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = C.onBrand,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp,
        )
    }
}

/** 来源/状态标签：品牌淡底 + 品牌文字，用于「依据：官方字幕」这类说明 */
@Composable
fun NeoSourceBadge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(Teak.pillShape)
            .background(C.brandSoft)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(text, color = C.brand, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp)
    }
}

/** 分组小标题：13sp 粗体 + 前置粉点（bdFun 分组标题的写法） */
@Composable
fun NeoGroupLabel(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Teak.accent))
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            color = Teak.ink,
            fontSize = 13.sp,
            letterSpacing = 0.2.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** 细分隔线：改用中性线，不再用品牌渐变色带（bdFun 的线几乎看不见） */
@Composable
fun NeoHairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(Teak.line.copy(alpha = 0.7f))
    )
}

/** 横向排列的一组标签 */
@Composable
fun NeoBadgeRow(items: List<String>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { NeoSourceBadge(it) }
    }
}
