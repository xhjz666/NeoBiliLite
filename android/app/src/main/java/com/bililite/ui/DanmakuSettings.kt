// ============================================================================
// v3.5.2 — 弹幕设置（移植自 PiliGlass 的 弹幕设置 面板与默认值）
// ----------------------------------------------------------------------------
// PiliGlass 默认值：显示区域 50%、不透明度 100%、字体粗细 6（index 5）、
// 描边 1.5、字号 100%、滚动时长 7s、静态时长 4s、行高 1.6、屏蔽类型为空。
// 屏蔽语义与 PiliGlass 一致：2=滚动 4=底部 5=顶部 6=彩色 7=高级。
// ============================================================================
package com.bililite.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.core.TeakDialog
import com.bililite.core.teakClickable
import java.util.Locale

data class DanmakuConfig(
    val opacity: Float = 1.0f,
    val showArea: Float = 0.5f,
    val fontScale: Float = 1.0f,
    // v3.7.0: 默认字重从 600 降到 400（B 站网页端就是 normal）。粗体加描边会糊成一坨。
    val fontWeight: Int = 3,          // 0..8，对应字重 100..900
    /** 描边宽度，单位为「字号的百分比」（0 = 关闭描边）。默认 3% ≈ B 站网页端那圈细黑边。 */
    val strokeWidth: Float = 3.0f,
    /** 描边颜色：0 黑 / 1 白 / 2 深灰。 */
    val strokeColor: Int = 0,
    /** 描边不透明度。 */
    val strokeAlpha: Float = 0.9f,
    val scrollDuration: Float = 7.0f,
    val staticDuration: Float = 4.0f,
    val lineHeight: Float = 1.6f,
    val blockTypes: Set<Int> = emptySet(),
    val massiveMode: Boolean = false,
    val static2Scroll: Boolean = false,
    val fixedVelocity: Boolean = false,
) {
    /** 是否真的画描边。 */
    val strokeOn: Boolean get() = strokeWidth > 0.05f && strokeAlpha > 0.01f
}

object DanmakuConfigStore {
    private const val PREF = "bililite_dm_settings"
    private const val K_BLOCK = "block_types"
    private const val K_MASSIVE = "massive_mode"
    private const val K_STATIC2SCROLL = "static2scroll"
    private const val K_FIXED_V = "fixed_velocity"
    private const val K_STROKE_COLOR = "stroke_color"
    private const val K_STROKE_ALPHA = "stroke_alpha"

    fun load(ctx: Context): DanmakuConfig {
        val p = ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val block = (p.getString(K_BLOCK, "") ?: "").split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
        return DanmakuConfig(
            opacity = p.getFloat("opacity", 1.0f).coerceIn(0f, 1f),
            showArea = p.getFloat("show_area", 0.5f).coerceIn(0.1f, 1f),
            fontScale = p.getFloat("font_scale", 1.0f).coerceIn(0.5f, 2.5f),
            fontWeight = p.getInt("font_weight", 3).coerceIn(0, 8),
            // 旧版存的是 dp 值（0..5），这里统一迁移成「字号百分比」：1.5dp ≈ 6%。
            strokeWidth = p.getFloat("stroke_width", 3.0f).coerceIn(0f, 16f),
            strokeColor = p.getInt(K_STROKE_COLOR, 0).coerceIn(0, 2),
            strokeAlpha = p.getFloat(K_STROKE_ALPHA, 0.9f).coerceIn(0f, 1f),
            scrollDuration = p.getFloat("scroll_duration", 7.0f).coerceIn(1f, 50f),
            staticDuration = p.getFloat("static_duration", 4.0f).coerceIn(1f, 50f),
            lineHeight = p.getFloat("line_height", 1.6f).coerceIn(1f, 3f),
            blockTypes = block,
            massiveMode = p.getBoolean(K_MASSIVE, false),
            static2Scroll = p.getBoolean(K_STATIC2SCROLL, false),
            fixedVelocity = p.getBoolean(K_FIXED_V, false),
        )
    }

    fun save(ctx: Context, c: DanmakuConfig) {
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putFloat("opacity", c.opacity)
            .putFloat("show_area", c.showArea)
            .putFloat("font_scale", c.fontScale)
            .putInt("font_weight", c.fontWeight)
            .putFloat("stroke_width", c.strokeWidth)
            .putInt(K_STROKE_COLOR, c.strokeColor)
            .putFloat(K_STROKE_ALPHA, c.strokeAlpha)
            .putFloat("scroll_duration", c.scrollDuration)
            .putFloat("static_duration", c.staticDuration)
            .putFloat("line_height", c.lineHeight)
            .putString(K_BLOCK, c.blockTypes.sorted().joinToString(","))
            .putBoolean(K_MASSIVE, c.massiveMode)
            .putBoolean(K_STATIC2SCROLL, c.static2Scroll)
            .putBoolean(K_FIXED_V, c.fixedVelocity)
            .apply()
    }
}

private val BLOCK_TYPE_ITEMS = listOf(
    2 to "滚动", 5 to "顶部", 4 to "底部", 6 to "彩色", 7 to "高级"
)

private fun f1(v: Float): String = String.format(Locale.US, "%.1f", v)
private fun f2(v: Float): String = String.format(Locale.US, "%.2f", v)

/** PiliGlass「弹幕设置」同款面板：所有滑块实时生效并落盘。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DanmakuSettingsDialog(
    initial: DanmakuConfig,
    onChange: (DanmakuConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    var cfg by remember(initial) { mutableStateOf(initial) }
    fun apply(next: DanmakuConfig) {
        cfg = next
        onChange(next)
    }
    TeakDialog(
        onDismissRequest = onDismiss,
        title = { Text("弹幕设置") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("按类型屏蔽", color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BLOCK_TYPE_ITEMS.forEach { (v, label) ->
                        val blocked = cfg.blockTypes.contains(v)
                        val bg = if (blocked) C.brand else C.soft
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(bg)
                                .teakClickable {
                                    val next = if (blocked) cfg.blockTypes - v else cfg.blockTypes + v
                                    apply(cfg.copy(blockTypes = next))
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(label, color = if (blocked) Color.White else C.t2, fontSize = 12.sp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple("海量弹幕", cfg.massiveMode, { v: Boolean -> cfg.copy(massiveMode = v) }),
                        Triple("固定转滚动", cfg.static2Scroll, { v: Boolean -> cfg.copy(static2Scroll = v) }),
                        Triple("固定速度", cfg.fixedVelocity, { v: Boolean -> cfg.copy(fixedVelocity = v) }),
                    ).forEach { (label, on, make) ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) C.brand else C.soft)
                                .teakClickable { apply(make(!on)) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(label, color = if (on) Color.White else C.t2, fontSize = 11.sp)
                        }
                    }
                }
                DmSliderRow("显示区域 ${f1(cfg.showArea * 100)}%", cfg.showArea, 0.1f, 1f, 0.5f, "50.0%") {
                    apply(cfg.copy(showArea = it))
                }
                DmSliderRow("不透明度 ${f1(cfg.opacity * 100)}%", cfg.opacity, 0f, 1f, 1.0f, "100.0%") {
                    apply(cfg.copy(opacity = it))
                }
                DmSliderRow("字体粗细 ${cfg.fontWeight + 1}", cfg.fontWeight.toFloat(), 0f, 8f, 3f, "4") {
                    apply(cfg.copy(fontWeight = it.toInt()))
                }
                DmSliderRow(
                    if (cfg.strokeOn) "描边粗细 ${f1(cfg.strokeWidth)}% 字号" else "描边 · 已关闭",
                    cfg.strokeWidth, 0f, 16f, 3.0f, "3.0%"
                ) {
                    apply(cfg.copy(strokeWidth = it))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "黑描边", 1 to "白描边", 2 to "深灰").forEach { (v, label) ->
                        val on = cfg.strokeColor == v
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) C.brand else C.soft)
                                .teakClickable { apply(cfg.copy(strokeColor = v)) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(label, color = if (on) Color.White else C.t2, fontSize = 11.sp)
                        }
                    }
                }
                DmSliderRow("描边不透明度 ${f1(cfg.strokeAlpha * 100)}%", cfg.strokeAlpha, 0f, 1f, 0.9f, "90.0%") {
                    apply(cfg.copy(strokeAlpha = it))
                }
                DanmakuPreview(cfg)
                DmSliderRow("字体大小 ${f1(cfg.fontScale * 100)}%", cfg.fontScale, 0.5f, 2.5f, 1.0f, "100.0%") {
                    apply(cfg.copy(fontScale = it.coerceIn(0.5f, 2.5f)))
                }
                DmSliderRow("滚动弹幕时长 ${f1(cfg.scrollDuration)} 秒", cfg.scrollDuration, 1f, 50f, 7.0f, "7.0") {
                    apply(cfg.copy(scrollDuration = it))
                }
                DmSliderRow("静态弹幕时长 ${f1(cfg.staticDuration)} 秒", cfg.staticDuration, 1f, 50f, 4.0f, "4.0") {
                    apply(cfg.copy(staticDuration = it))
                }
                DmSliderRow("弹幕行高 ${f1(cfg.lineHeight)}", cfg.lineHeight, 1f, 3f, 1.6f, "1.6") {
                    apply(cfg.copy(lineHeight = it))
                }
                Text(
                    "设置实时生效并自动保存。描边按字号百分比计算，字越大描边越粗；" +
                        "嫌糊就把「描边粗细」调小或直接拉到 0 关闭。",
                    color = C.t3, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成", color = C.brand) }
        }
    )
}

@Composable
private fun DmSliderRow(
    title: String,
    value: Float,
    min: Float,
    max: Float,
    resetValue: Float,
    resetLabel: String,
    onValue: (Float) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = C.t1, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(
                onClick = { onValue(resetValue) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                modifier = Modifier.height(24.dp)
            ) { Text("重置 $resetLabel", color = C.t2, fontSize = 10.sp) }
        }
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onValue,
            valueRange = min..max,
            colors = SliderDefaults.colors(
                thumbColor = C.brand,
                activeTrackColor = C.brand,
                inactiveTrackColor = C.line.copy(alpha = 0.6f)
            ),
            modifier = Modifier.fillMaxWidth().height(26.dp)
        )
        Spacer(Modifier.height(2.dp))
    }
}

/**
 * 设置面板里的实时预览：一条白字、一条彩色字，样式与播放器完全一致
 * （同一个 [DanmakuTextRenderer]，避免「面板里好看、播放时又糊」）。
 */
@Composable
private fun DanmakuPreview(cfg: DanmakuConfig) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 16)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fontSp = 15f * cfg.fontScale
    val samples = remember {
        listOf(
            Triple("前方高能预警，这条是白字", 0xFFFFFF, false),
            Triple("彩色弹幕 · 描边是否清晰", 0xFFB030, false),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF20222A))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("预览", color = Color(0x99FFFFFF), fontSize = 10.sp)
        samples.forEach { (text, color, isUp) ->
            val pair = DanmakuTextRenderer.measure(
                measurer = measurer,
                text = text,
                color = color,
                isUp = isUp,
                fontSizeSp = fontSp,
                fontWeight = cfg.fontWeight,
                config = cfg,
                density = density,
            )
            androidx.compose.foundation.Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(with(density) { (pair.first.size.height + 6).toDp() })
            ) {
                val a = cfg.opacity.coerceIn(0f, 1f)
                val y = (size.height - pair.first.size.height) / 2f
                if (pair.second != null) {
                    drawText(pair.second!!, topLeft = Offset(0f, y), alpha = a)
                }
                drawText(pair.first, topLeft = Offset(0f, y), alpha = a)
            }
        }
    }
}
