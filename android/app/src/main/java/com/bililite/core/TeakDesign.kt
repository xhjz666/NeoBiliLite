// ============================================================================
// NeoBiliLite v3.1.0 — Teak 设计系统（全局）
// ----------------------------------------------------------------------------
// 逐项对照 QxTeak/bdFun（HyperOS 4 / TeakUI）落地：
//   · 页面底色 #F3F3F3，深色纯黑；卡片纯白 / #242424，大圆角、极轻阴影
//   · 主色 AcPink #FB7299（HyperBlue #3482FF 可选），只在品牌时刻出现
//   · 标题大而黑（28sp / -0.02em），正文 15sp，说明 12sp；大量留白
//   · 顶部胶囊分段控件、悬浮白色底栏、圆角图标底、分区大标题 + 「查看更多」
// 动效遵循 emilkowalski/skills：按下 scale 0.97、ease-out、<300ms、绝不从 0 出场。
// ============================================================================
package com.bililite.core

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.ui.NeoMotion
import androidx.compose.ui.text.TextStyle

/** bdFun / HyperOS 4 设计令牌。颜色全部走主题语义色，插件主题也能覆盖。 */
object Teak {
    // 圆角：卡片 22 / 分组 16 / 胶囊 999 / 弹层 30
    val rCard: Dp = 22.dp
    val rGroup: Dp = 16.dp
    val rSheet: Dp = 30.dp
    val rPill: Dp = 999.dp

    val cardShape: Shape get() = RoundedCornerShape(rCard)
    val groupShape: Shape get() = RoundedCornerShape(rGroup)
    val sheetShape: Shape get() = RoundedCornerShape(rSheet)
    val pillShape: Shape get() = RoundedCornerShape(rPill)

    // 间距刻度（4 的倍数，bdFun 的呼吸感来自这里）
    val s1: Dp = 4.dp
    val s2: Dp = 8.dp
    val s3: Dp = 12.dp
    val s4: Dp = 16.dp
    val s5: Dp = 20.dp
    val s6: Dp = 24.dp
    val s8: Dp = 32.dp

    val page: Color get() = C.bg
    val card: Color get() = C.card
    val soft: Color get() = C.soft
    val line: Color get() = C.line
    val ink: Color get() = C.t1
    val sub: Color get() = C.t2
    val faint: Color get() = C.t3
    val accent: Color get() = C.brand
    val accentSoft: Color get() = C.brandSoft

    /** 卡片阴影：浅色下很轻（bdFun 几乎看不到硬阴影），深色下直接不用。 */
    fun cardShadow(dark: Boolean): Dp = if (dark) 0.dp else 10.dp
    fun cardShadowColor(dark: Boolean): Color =
        Color.Black.copy(alpha = if (dark) 0f else 0.05f)

    /** 页面左右安全边距。 */
    val gutter: Dp = 16.dp
}

// ---------------------------------------------------------------------------
// 交互：按下 0.97（emil/skills：Buttons must feel responsive）
// ---------------------------------------------------------------------------
@Composable
fun Modifier.teakClickable(
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = this.teakPressable(enabled) {
    clickable(
        interactionSource = it,
        // v3.5.1：系统 ripple 按矩形 bounds 画，胶囊/圆钮上会闪出「小灰方块」。
        // 按压反馈由 teakPressable 的 0.97 缩放承担，这里不再叠 ripple。
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick,
    )
}

@Composable
fun Modifier.teakLongClickable(
    enabled: Boolean = true,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
): Modifier = this.teakPressable(enabled) {
    combinedClickable(
        interactionSource = it,
        indication = null,
        enabled = enabled,
        onLongClick = onLongClick,
        onClick = onClick,
    )
}

@Composable
private fun Modifier.teakPressable(
    enabled: Boolean,
    gesture: (MutableInteractionSource) -> Modifier,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = tween(NeoMotion.DUR_PRESS, easing = NeoMotion.easeOut),
        label = "teakPress",
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .then(gesture(interaction))
}

// ---------------------------------------------------------------------------
// 卡片
// ---------------------------------------------------------------------------
@Composable
fun TeakCard(
    modifier: Modifier = Modifier,
    shape: Shape = Teak.cardShape,
    color: Color = Teak.card,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(Teak.s4),
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = BiliTheme.dark
    // v3.2.0：液态玻璃开启时，卡片跟着变半透明并带透镜边，全应用都统一到这套材质；
    // 关掉就是普通的实心白卡。这里不做逐卡背景采样（几十张卡一起采样会掉帧），
    // 只有底栏、浮岛这类少量大面板才用真折射。
    val glass = BiliTheme.liquidGlass
    val fill = if (glass) color.copy(alpha = if (dark) 0.64f else 0.74f) else color
    var m = modifier
        .shadow(
            elevation = Teak.cardShadow(dark),
            shape = shape,
            clip = false,
            ambientColor = Teak.cardShadowColor(dark),
            spotColor = Teak.cardShadowColor(dark),
        )
        .clip(shape)
        .background(fill)
    if (glass) {
        m = m.border(lensBorderStroke(0.9.dp), shape)
    }
    m = when {
        onLongClick != null -> m.teakLongClickable(onLongClick = onLongClick, onClick = onClick ?: {})
        onClick != null -> m.teakClickable(onClick = onClick)
        else -> m
    }
    Column(m.padding(contentPadding), content = content)
}

// ---------------------------------------------------------------------------
// 标题 / 分区
// ---------------------------------------------------------------------------
@Composable
fun TeakPageHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = Teak.gutter, vertical = Teak.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = Teak.ink,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = Teak.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

@Composable
fun TeakSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = Teak.gutter, vertical = Teak.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = Teak.ink,
            fontSize = 19.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onAction != null) {
            Text(
                action,
                color = Teak.sub,
                fontSize = 13.sp,
                modifier = Modifier.clip(Teak.pillShape).teakClickable(onClick = onAction).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 胶囊分段控件（bdFun 顶部「推荐 / 直播 / 热门」）
// ---------------------------------------------------------------------------
@Composable
fun TeakSegmented(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier
            .clip(Teak.pillShape)
            .background(Teak.soft)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            val bg by animateColorAsState(
                if (active) Teak.accent else Color.Transparent,
                tween(NeoMotion.DUR_MENU, easing = NeoMotion.easeOut), label = "segBg",
            )
            val fg by animateColorAsState(
                if (active) C.onBrand else Teak.sub,
                tween(NeoMotion.DUR_MENU, easing = NeoMotion.easeOut), label = "segFg",
            )
            Box(
                Modifier
                    .weight(1f, fill = false)
                    .clip(Teak.pillShape)
                    .background(bg)
                    .teakClickable { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = fg, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 按钮
// ---------------------------------------------------------------------------
@Composable
fun TeakPrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .height(46.dp)
            .clip(Teak.pillShape)
            .background(if (enabled) Teak.accent else Teak.soft)
            .teakClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = C.onBrand, modifier = Modifier.size(18.dp))
        Text(text, color = C.onBrand, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun TeakGhostButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .height(44.dp)
            .clip(Teak.pillShape)
            .background(Teak.soft)
            .teakClickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = Teak.ink, modifier = Modifier.size(18.dp))
        Text(text, color = Teak.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** 圆形图标按钮（顶栏头像位、消息位）。 */
@Composable
fun TeakIconBubble(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Teak.ink,
    background: Color = Teak.card,
    size: Dp = 42.dp,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(size)
            .shadow(if (BiliTheme.dark) 0.dp else 8.dp, CircleShape, ambientColor = Teak.cardShadowColor(BiliTheme.dark), spotColor = Teak.cardShadowColor(BiliTheme.dark))
            .clip(CircleShape)
            .background(background)
            .teakClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(size * 0.46f))
    }
}

// ---------------------------------------------------------------------------
// 列表项 / 分组
// ---------------------------------------------------------------------------
@Composable
fun TeakGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    TeakCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp), content = content)
}

@Composable
fun TeakRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = Teak.accent,
    trailing: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.teakClickable(onClick = onClick) else Modifier)
            .padding(horizontal = Teak.s4, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Teak.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(subtitle, color = Teak.sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) Text(trailing, color = Teak.faint, fontSize = 12.sp)
    }
}

@Composable
fun TeakDivider(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Box(
        modifier.fillMaxWidth().padding(start = inset).height(0.6.dp).background(Teak.line.copy(alpha = 0.7f)),
    )
}

@Composable
fun TeakEmptyState(
    icon: ImageVector,
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 56.dp, horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(Teak.soft),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Teak.sub, modifier = Modifier.size(28.dp)) }
        Spacer(Modifier.height(14.dp))
        Text(title, color = Teak.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(hint, color = Teak.sub, fontSize = 12.sp, lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** 数字用等宽字形，避免计时/播放量跳动（ui-cheatsheet）。 */
val TeakMono = androidx.compose.ui.text.font.FontFamily.Monospace

@Composable
fun TeakChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Teak.ink else Teak.soft, tween(NeoMotion.DUR_MENU), label = "chipBg")
    val fg by animateColorAsState(if (selected) C.onBlock else Teak.sub, tween(NeoMotion.DUR_MENU), label = "chipFg")
    Box(
        Modifier.clip(Teak.pillShape).background(bg).teakClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) { Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

// ---------------------------------------------------------------------------
// 底部悬浮 Dock（bdFun：白色浮起胶囊 + 粉色选中胶囊，不是 M3 的贴边导航栏）
// ---------------------------------------------------------------------------
@Composable
fun TeakDock(
    selectedIndex: Int,
    items: List<Pair<ImageVector, String>>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = BiliTheme.dark
    Row(
        modifier
            .fillMaxWidth()
            // v3.2.0：导航栏内边距交给外层的 DraggableDockHost 统一处理，避免重复留白
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .height(62.dp)
            .shadow(
                elevation = if (dark) 0.dp else 18.dp,
                shape = RoundedCornerShape(23.dp),
                clip = false,
                ambientColor = Teak.cardShadowColor(dark),
                spotColor = Teak.cardShadowColor(dark),
            )
            .clip(RoundedCornerShape(23.dp))
            .background(Teak.card)
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val active = index == selectedIndex
            val bg by animateColorAsState(
                if (active) Teak.accent else Color.Transparent,
                tween(NeoMotion.DUR_MENU, easing = NeoMotion.easeOut),
                label = "dockBg",
            )
            val fg by animateColorAsState(
                if (active) C.onBrand else Teak.sub,
                tween(NeoMotion.DUR_MENU, easing = NeoMotion.easeOut),
                label = "dockFg",
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .teakClickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier
                        .clip(Teak.pillShape)
                        .background(bg)
                        .height(42.dp)
                        .padding(horizontal = if (active) 14.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(item.first, item.second, tint = fg, modifier = Modifier.size(20.dp))
                    if (active) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            item.second,
                            color = fg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 次级页面头部：圆形返回键 + 大标题（bdFun 二级页版式）
// ---------------------------------------------------------------------------
@Composable
fun TeakBackChip(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(38.dp).clip(CircleShape).background(Teak.card).teakClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "返回",
            tint = Teak.ink,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 二级页标题字：20sp 粗体（TeakPageHeader 之下的层级）。 */
@Composable
fun TeakHeadTitle(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) {
    Text(
        text,
        modifier = modifier,
        color = Teak.ink,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * 二级页整套头部：圆形返回 + 标题 + 说明 + 右侧动作。
 * 版式来源 bdFun：返回键永远是独立圆形，标题左对齐贴住，说明压到 12sp 灰字。
 */
@Composable
fun TeakSubHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = Teak.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            TeakBackChip(onClick = onBack)
            Spacer(Modifier.width(Teak.s3))
        }
        Column(Modifier.weight(1f)) {
            TeakHeadTitle(title)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = Teak.sub, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = actions,
        )
    }
}

// ---------------------------------------------------------------------------
// 顶栏：替换掉全工程的 M3 TopAppBar
// ---------------------------------------------------------------------------
/**
 * 与 M3 TopAppBar 同参数名的替身，方便整工程替换。
 * 外观换成 bdFun：透明底 + 圆形返回 + 19sp 粗体标题，去掉 surfaceTint 的紫色蒙层。
 */
@Composable
fun TeakTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    @Suppress("UNUSED_PARAMETER") colors: Any? = null,
    @Suppress("UNUSED_PARAMETER") windowInsets: Any? = null,
    @Suppress("UNUSED_PARAMETER") scrollBehavior: Any? = null,
    @Suppress("UNUSED_PARAMETER") expandedHeight: Any? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .padding(horizontal = Teak.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides Teak.ink) { navigationIcon() }
        Box(Modifier.weight(1f).padding(horizontal = Teak.s2)) {
            CompositionLocalProvider(
                LocalContentColor provides Teak.ink,
                LocalTextStyle provides LocalTextStyle.current.copy(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = Teak.ink,
                ),
            ) { title() }
        }
        CompositionLocalProvider(LocalContentColor provides Teak.ink) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = actions,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 输入框：bdFun 的灰色胶囊输入（不是 M3 的下划线 OutlinedTextField）
// ---------------------------------------------------------------------------
@Composable
fun TeakTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation =
        androidx.compose.ui.text.input.VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    shape: Shape = Teak.groupShape,
    textStyle: TextStyle? = null,
    @Suppress("UNUSED_PARAMETER") colors: Any? = null,
) {
    val labelColor = if (isError) Color(0xFFE5484D) else Teak.sub
    Column(modifier.fillMaxWidth()) {
        if (label != null) {
            CompositionLocalProvider(
                LocalContentColor provides labelColor,
                LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 12.sp, color = labelColor),
            ) { label() }
            Spacer(Modifier.height(6.dp))
        }
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            readOnly = readOnly,
            textStyle = (textStyle ?: LocalTextStyle.current).copy(fontSize = 14.sp, color = Teak.ink),
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            shape = if (singleLine) Teak.pillShape else shape,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            placeholder = placeholder,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            isError = isError,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Teak.soft,
                unfocusedContainerColor = Teak.soft,
                disabledContainerColor = Teak.soft.copy(alpha = 0.6f),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
                errorContainerColor = Teak.soft,
                cursorColor = Teak.accent,
                focusedTextColor = Teak.ink,
                unfocusedTextColor = Teak.ink,
                disabledTextColor = Teak.sub,
            ),
        )
        if (supportingText != null) {
            Spacer(Modifier.height(4.dp))
            CompositionLocalProvider(
                LocalContentColor provides Teak.sub,
                LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 11.sp, color = Teak.sub),
            ) { supportingText() }
        }
    }
}

// ---------------------------------------------------------------------------
// 对话框：替换掉全工程的 M3 AlertDialog
// ---------------------------------------------------------------------------
/**
 * 与 M3 AlertDialog 同名参数的替身，方便整工程替换：
 * `TeakDialog(...)` → `TeakDialog(...)`，其余参数原样保留。
 * 外观换成 bdFun：30dp 大圆角白卡、无描边、标题 17sp 粗体、正文 13sp 灰。
 */
@Composable
fun TeakDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = Teak.card,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        Column(
            modifier
                .widthIn(max = 340.dp)
                .shadow(
                    elevation = if (BiliTheme.dark) 0.dp else 26.dp,
                    shape = Teak.sheetShape,
                    clip = false,
                    ambientColor = Teak.cardShadowColor(false),
                    spotColor = Teak.cardShadowColor(false),
                )
                .clip(Teak.sheetShape)
                .background(if (BiliTheme.liquidGlass) containerColor.copy(alpha = 0.94f) else containerColor)
                .then(if (BiliTheme.liquidGlass) Modifier.border(lensBorderStroke(1.dp), Teak.sheetShape) else Modifier)
                .padding(horizontal = 22.dp, vertical = 20.dp),
        ) {
            if (title != null) {
                CompositionLocalProvider(
                    LocalContentColor provides Teak.ink,
                    LocalTextStyle provides LocalTextStyle.current.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Teak.ink,
                    ),
                ) { title() }
                Spacer(Modifier.height(10.dp))
            }
            if (text != null) {
                CompositionLocalProvider(
                    LocalContentColor provides Teak.sub,
                    LocalTextStyle provides LocalTextStyle.current.copy(
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = Teak.sub,
                    ),
                ) { text() }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 加载 / 提示条
// ---------------------------------------------------------------------------
@Composable
fun TeakLoading(text: String = "加载中", modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = Teak.accent, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(10.dp))
        Text(text, color = Teak.sub, fontSize = 12.sp)
    }
}

@Composable
fun TeakNotice(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color = Teak.accent,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(Teak.groupShape)
            .background(tone.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tone))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Teak.ink, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

// ---------------------------------------------------------------------------
// 进场动画：所有页面/列表共用（emil/skills：ease-out、0.95 起步、不进 0、交错 30–80ms）
// ---------------------------------------------------------------------------
@Composable
fun Modifier.teakEnter(index: Int = 0, rise: Dp = 14.dp): Modifier {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(NeoMotion.staggerDelay(index).toLong())
        shown = true
    }
    val p by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(NeoMotion.DUR_ENTER, easing = NeoMotion.easeOut),
        label = "teakEnter",
    )
    val dist = with(androidx.compose.ui.platform.LocalDensity.current) { rise.toPx() }
    return this.graphicsLayer {
        alpha = p
        translationY = (1f - p) * dist
        val s = NeoMotion.ENTER_SCALE + (1f - NeoMotion.ENTER_SCALE) * p
        scaleX = s
        scaleY = s
    }
}

// ---------------------------------------------------------------------------
// 全局主题：把 Material3 的默认紫色体系换掉
// ---------------------------------------------------------------------------
// v3.1.0 之前的根节点从来没有套 MaterialTheme，于是所有 Material3 组件（对话框、
// TextField、TextButton、Divider…）都还在用 M3 默认的紫罗兰配色，和 NDL/Teak
// 的粉色体系完全脱节——这是全局观感最刺眼的一处。现在统一在这里接管。
@Composable
fun TeakTheme(content: @Composable () -> Unit) {
    val base = BiliTheme.colorScheme
    val scheme = base.copy(
        primary = C.brand,
        onPrimary = C.onBrand,
        primaryContainer = C.brandSoft,
        onPrimaryContainer = C.brand,
        secondary = C.brand2,
        onSecondary = C.onBrand,
        background = C.bg,
        onBackground = C.t1,
        surface = C.card,
        onSurface = C.t1,
        surfaceVariant = C.soft,
        onSurfaceVariant = C.t2,
        outline = C.line,
        outlineVariant = C.line,
        error = Color(0xFFE5484D),
        onError = Color.White,
    )
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
            extraLarge = RoundedCornerShape(30.dp),
        ),
        typography = Typography(
            titleLarge = Typography().titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
            titleMedium = Typography().titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            titleSmall = Typography().titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
            bodyLarge = Typography().bodyLarge.copy(fontSize = 15.sp),
            bodyMedium = Typography().bodyMedium.copy(fontSize = 14.sp),
            bodySmall = Typography().bodySmall.copy(fontSize = 12.sp),
            labelLarge = Typography().labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            labelMedium = Typography().labelMedium.copy(fontSize = 12.sp),
            labelSmall = Typography().labelSmall.copy(fontSize = 11.sp),
        ),
        content = content,
    )
}