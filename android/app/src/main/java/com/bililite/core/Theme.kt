// ============================================================================
// NeoBiliLite — 主题(v2.6.0 多套配色重构)
// ----------------------------------------------------------------------------
// 旧版只有「经典黑白 / 液态玻璃青绿」两套，AI 面板又自带一层深蓝紫，
// 于是同一个界面里会同时出现白、绿、紫三种基调，看起来像三个 App 拼起来的。
//
// 现在收敛成一套语义色板：6 套配色 × 深浅，所有界面（含 AI 浮岛、播放器面板、
// 笔记渲染）统一从 C.* 取色，不再有模块自带的配色。
// 液态玻璃只影响「背景光效 + 卡片透明度」，不再改变语义色相。
// ============================================================================
package com.bililite.core

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// 语义色板
// ---------------------------------------------------------------------------
data class NeoPalette(
    val bg: Color,
    val card: Color,
    val soft: Color,
    val t1: Color,
    val t2: Color,
    val t3: Color,
    val line: Color,
    val block: Color,
    val onBlock: Color,
    val inputBg: Color,
    val watchedBg: Color,
    val watchedFg: Color,
    val brand: Color,
    val brand2: Color,
    val onBrand: Color,
    val brandSoft: Color,
    val brandLine: Color,
)

private fun paletteOf(
    bg: Color, card: Color, soft: Color, line: Color,
    t1: Color, t2: Color, t3: Color,
    block: Color, onBlock: Color,
    brand: Color, brand2: Color, onBrand: Color,
) = NeoPalette(
    bg = bg, card = card, soft = soft, line = line,
    t1 = t1, t2 = t2, t3 = t3, block = block, onBlock = onBlock,
    // 下面这些由骨架色派生，保证每套主题内部自洽，不用手填 17 个值
    inputBg = soft, watchedBg = line, watchedFg = t2,
    brand = brand, brand2 = brand2, onBrand = onBrand,
    brandSoft = brand.copy(alpha = 0.14f), brandLine = brand.copy(alpha = 0.26f),
)

/** v3.0.0: 7 套内置主题。TEAK（bdFun/TeakUI 同款 HyperOS 色板）为默认。 */
enum class NeoTheme(val id: String, val label: String, val hint: String) {
    TEAK("teak", "Teak 粉", "bdFun 同款"),
    TEAK_BLUE("teak_blue", "Teak 蓝", "bdFun HyperBlue"),
    OBSIDIAN("obsidian", "曜石黑", "纯黑高对比"),
    CLOUD("cloud", "云雾白", "干净留白"),
    INDIGO("indigo", "靛青", "品牌紫青"),
    MOSS("moss", "苔绿", "低饱和护眼"),
    AMBER("amber", "琥珀", "暖色纸感"),
    SAKURA("sakura", "樱粉", "柔粉点缀");

    val light: NeoPalette get() = when (this) {
        // v3.0.0: bdFun TeakUI 色板逐值移植（BdFunPalette.kt → hyperLightColors）
        TEAK -> paletteOf(
            bg = Color(0xFFF3F3F3), card = Color.White, soft = Color(0xFFECECEC), line = Color(0xFFE0E0E0),
            t1 = Color(0xFF191919), t2 = Color(0xFF6F6F6F), t3 = Color(0xFF191919),
            block = Color(0xFF191919), onBlock = Color.White,
            brand = Color(0xFFFB7299), brand2 = Color(0xFFE45C82), onBrand = Color.White
        )
        TEAK_BLUE -> paletteOf(
            bg = Color(0xFFF3F3F3), card = Color.White, soft = Color(0xFFECECEC), line = Color(0xFFE0E0E0),
            t1 = Color(0xFF191919), t2 = Color(0xFF6F6F6F), t3 = Color(0xFF191919),
            block = Color(0xFF191919), onBlock = Color.White,
            brand = Color(0xFF3482FF), brand2 = Color(0xFF1D63D8), onBrand = Color.White
        )
        OBSIDIAN -> paletteOf(
            bg = Color(0xFFF6F6F8), card = Color.White, soft = Color(0xFFEFEFF3), line = Color(0xFFE3E4E9),
            t1 = Color(0xFF0C0D10), t2 = Color(0xFF5A5F6B), t3 = Color(0xFF33363D),
            block = Color(0xFF0C0D10), onBlock = Color.White,
            brand = Color(0xFF7C5CFF), brand2 = Color(0xFF22D3EE), onBrand = Color.White
        )
        CLOUD -> paletteOf(
            bg = Color(0xFFFBFCFE), card = Color.White, soft = Color(0xFFF2F4F8), line = Color(0xFFE6E9EF),
            t1 = Color(0xFF131720), t2 = Color(0xFF5C6472), t3 = Color(0xFF39404D),
            block = Color(0xFF16181D), onBlock = Color.White,
            brand = Color(0xFF6D5CF6), brand2 = Color(0xFF0FB8D4), onBrand = Color.White
        )
        INDIGO -> paletteOf(
            bg = Color(0xFFF4F6FF), card = Color.White, soft = Color(0xFFE9EDFF), line = Color(0xFFDCE2F5),
            t1 = Color(0xFF101A33), t2 = Color(0xFF55617F), t3 = Color(0xFF33405F),
            block = Color(0xFF1A2340), onBlock = Color.White,
            brand = Color(0xFF4C6FFF), brand2 = Color(0xFF7C5CFF), onBrand = Color.White
        )
        MOSS -> paletteOf(
            bg = Color(0xFFF5F8F3), card = Color.White, soft = Color(0xFFEAF0E6), line = Color(0xFFDDE6D8),
            t1 = Color(0xFF16201A), t2 = Color(0xFF5A6A5E), t3 = Color(0xFF36443A),
            block = Color(0xFF1E2B22), onBlock = Color.White,
            brand = Color(0xFF4F8A5B), brand2 = Color(0xFF8FBF6A), onBrand = Color.White
        )
        AMBER -> paletteOf(
            bg = Color(0xFFFDF9F2), card = Color.White, soft = Color(0xFFF6EEE0), line = Color(0xFFE9DECB),
            t1 = Color(0xFF241A0F), t2 = Color(0xFF6B5B47), t3 = Color(0xFF453626),
            block = Color(0xFF2A1F14), onBlock = Color.White,
            brand = Color(0xFFC2761F), brand2 = Color(0xFFE0A33C), onBrand = Color.White
        )
        SAKURA -> paletteOf(
            bg = Color(0xFFFFF7F9), card = Color.White, soft = Color(0xFFFDECF1), line = Color(0xFFF3DCE4),
            t1 = Color(0xFF2A141B), t2 = Color(0xFF7A5561), t3 = Color(0xFF4E3038),
            block = Color(0xFF3A1C25), onBlock = Color.White,
            brand = Color(0xFFD6437A), brand2 = Color(0xFFF08FB0), onBrand = Color.White
        )
    }

    val dark: NeoPalette get() = when (this) {
        // v3.0.0: bdFun TeakUI 深色板（hyperDarkColors）
        TEAK, TEAK_BLUE -> paletteOf(
            bg = Color.Black, card = Color(0xFF242424), soft = Color(0xFF333333), line = Color(0xFF393939),
            t1 = Color(0xFFF2F2F2), t2 = Color(0xFFA6A6A6), t3 = Color(0xFFF2F2F2),
            block = Color(0xFFF2F2F2), onBlock = Color.Black,
            brand = if (this == TEAK) Color(0xFFFB7299) else Color(0xFF3482FF),
            brand2 = if (this == TEAK) Color(0xFFE45C82) else Color(0xFF1D63D8),
            onBrand = Color.White
        )
        OBSIDIAN -> paletteOf(
            bg = Color(0xFF0A0A0C), card = Color(0xFF141519), soft = Color(0xFF1C1D23), line = Color(0xFF24262E),
            t1 = Color(0xFFF2F3F7), t2 = Color(0xFFA3A9B6), t3 = Color(0xFFC9CED8),
            block = Color(0xFFF2F3F7), onBlock = Color(0xFF0A0A0C),
            brand = Color(0xFF9D8CFF), brand2 = Color(0xFF4FE3F5), onBrand = Color(0xFF0A0A0C)
        )
        CLOUD -> paletteOf(
            bg = Color(0xFF101319), card = Color(0xFF181C24), soft = Color(0xFF1F242E), line = Color(0xFF262C38),
            t1 = Color(0xFFEDF0F6), t2 = Color(0xFFA6AEC0), t3 = Color(0xFFCBD3E0),
            block = Color(0xFFEDF0F6), onBlock = Color(0xFF101319),
            brand = Color(0xFF8878FF), brand2 = Color(0xFF4FE3F5), onBrand = Color(0xFF101319)
        )
        INDIGO -> paletteOf(
            bg = Color(0xFF0C1222), card = Color(0xFF141C31), soft = Color(0xFF1B2440), line = Color(0xFF232D49),
            t1 = Color(0xFFEAF0FF), t2 = Color(0xFF9FADCB), t3 = Color(0xFFC4D0E8),
            block = Color(0xFFEAF0FF), onBlock = Color(0xFF0C1222),
            brand = Color(0xFF6E8CFF), brand2 = Color(0xFFA78BFF), onBrand = Color(0xFF0C1222)
        )
        MOSS -> paletteOf(
            bg = Color(0xFF0D1410), card = Color(0xFF151E18), soft = Color(0xFF1D2A21), line = Color(0xFF24332A),
            t1 = Color(0xFFECF3EE), t2 = Color(0xFFA2B3A7), t3 = Color(0xFFC7D6CB),
            block = Color(0xFFECF3EE), onBlock = Color(0xFF0D1410),
            brand = Color(0xFF7CC08A), brand2 = Color(0xFFB7DE8B), onBrand = Color(0xFF0D1410)
        )
        AMBER -> paletteOf(
            bg = Color(0xFF15100A), card = Color(0xFF1E1710), soft = Color(0xFF2A2016), line = Color(0xFF33271A),
            t1 = Color(0xFFF7EFE2), t2 = Color(0xFFBFAE97), t3 = Color(0xFFDCCBB2),
            block = Color(0xFFF7EFE2), onBlock = Color(0xFF15100A),
            brand = Color(0xFFE8A54A), brand2 = Color(0xFFF0C878), onBrand = Color(0xFF15100A)
        )
        SAKURA -> paletteOf(
            bg = Color(0xFF170C11), card = Color(0xFF201217), soft = Color(0xFF2C1A20), line = Color(0xFF37202A),
            t1 = Color(0xFFFDEDF2), t2 = Color(0xFFC6A3AF), t3 = Color(0xFFE4C4D0),
            block = Color(0xFFFDEDF2), onBlock = Color(0xFF170C11),
            brand = Color(0xFFF06C9B), brand2 = Color(0xFFFFB0C8), onBrand = Color(0xFF170C11)
        )
    }

    companion object {
        /** v3.0.0: 默认主题 = TEAK（bdFun 同款）。老用户保留自己已保存的选择。 */
        fun of(id: String?): NeoTheme = entries.firstOrNull { it.id == id } ?: TEAK
    }
}

/** 由语义色板生成 Material3 ColorScheme，保证下拉菜单/输入框/对话框自动跟随。 */
private fun schemeOf(p: NeoPalette, dark: Boolean): ColorScheme {
    // v3.5：补齐 PiliGlass（Material 3）的 surface 容器梯度：
    // surface=页面底色、surfaceContainerLow=页面上的白卡片（PiliGlass 的 group/glass 底色）、
    // surfaceContainer/High=卡片内嵌块。玻璃 tint 用 surfaceContainerLow，所以这里必须对齐。
    return if (dark) darkColorScheme(
        primary = p.brand, onPrimary = p.onBrand,
        primaryContainer = p.brand.copy(alpha = 0.22f), onPrimaryContainer = p.t1,
        secondary = p.brand2, onSecondary = p.onBrand,
        secondaryContainer = p.soft, onSecondaryContainer = p.t2,
        surface = p.bg, background = p.bg,
        surfaceContainerLowest = p.bg,
        surfaceContainerLow = p.card,
        surfaceContainer = p.card,
        surfaceContainerHigh = p.soft,
        surfaceContainerHighest = p.soft,
        surfaceDim = p.bg, surfaceBright = p.card,
        onSurface = p.t1, onSurfaceVariant = p.t2,
        surfaceVariant = p.soft, outline = p.line, outlineVariant = p.line,
        onBackground = p.t1, error = Color(0xFFFF6B60), surfaceTint = Color.Transparent
    ) else lightColorScheme(
        primary = p.brand, onPrimary = p.onBrand,
        primaryContainer = p.brand.copy(alpha = 0.12f), onPrimaryContainer = p.brand,
        secondary = p.brand2, onSecondary = p.onBrand,
        secondaryContainer = p.soft, onSecondaryContainer = p.t2,
        surface = p.bg, background = p.bg,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = p.card,
        surfaceContainer = p.card,
        surfaceContainerHigh = p.soft,
        surfaceContainerHighest = p.soft,
        surfaceDim = p.bg, surfaceBright = Color.White,
        onSurface = p.t1, onSurfaceVariant = p.t2,
        surfaceVariant = p.soft, outline = p.line, outlineVariant = p.line,
        onBackground = p.t1, error = Color(0xFFF04438), surfaceTint = Color.Transparent
    )
}

val BiliLightScheme: ColorScheme get() = schemeOf(BiliTheme.palette, false)
val BiliDarkScheme: ColorScheme get() = schemeOf(BiliTheme.palette, true)

// ---------------------------------------------------------------------------
// 主题状态
// ---------------------------------------------------------------------------
object BiliTheme {
    @Volatile
    private var appCtx: Context? = null

    const val THEME_FOLLOW_SYSTEM = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    var themeMode by mutableStateOf(THEME_FOLLOW_SYSTEM)
        private set
    private var systemDark = false

    var dark by mutableStateOf(false)
        private set

    /** v2.6.0: 当前配色（6 选 1）。 */
    var themeId by mutableStateOf(NeoTheme.TEAK.id)
        private set
    val currentTheme: NeoTheme get() = NeoTheme.of(themeId)
    val palette: NeoPalette get() = if (dark) currentTheme.dark else currentTheme.light

    var liquidGlass by mutableStateOf(false)
        private set

    var glassEngine by mutableStateOf(0)
        private set
    var glassQuality by mutableStateOf(1)
        private set

    val colorScheme: ColorScheme
        get() = schemeOf(palette, dark)

    // ---- 插件主题覆盖 ----
    var colorOverrides by mutableStateOf<Map<String, Color>>(emptyMap())
        private set
    var radiusOverride by mutableStateOf<Float?>(null)
        private set
    var backgroundImagePath by mutableStateOf<String?>(null)
        private set
    var backgroundImagePathTablet by mutableStateOf<String?>(null)
        private set

    @Volatile var safeMode: Boolean = false
        private set
    fun setSafeMode(v: Boolean) { safeMode = v }

    fun init(ctx: Context) {
        if (appCtx == null) {
            appCtx = ctx.applicationContext
            val prefs = ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
            themeMode = prefs.getInt("theme_mode", THEME_FOLLOW_SYSTEM).coerceIn(0, 2)
            if (!prefs.contains("theme_mode") && prefs.getBoolean("dark", false)) {
                themeMode = THEME_DARK
            }
            // v2.6.0: 老版本没有 theme_id，统一落到「云雾白」，保证升级后视觉不突变
            themeId = NeoTheme.of(prefs.getString("theme_id", NeoTheme.TEAK.id)).id
            systemDark = isSystemDark(ctx)
            dark = resolveDark()
            // v2.7.0: 真人采样玻璃默认开启。Android 12 以下没有 RenderEffect，
            // 强行开只会得到一块半透明塑料，所以在源头就判定为关。
            liquidGlass = if (safeMode || android.os.Build.VERSION.SDK_INT < 31) false
                          else prefs.getBoolean("liquid_glass", true)
            glassQuality = if (prefs.contains("glass_quality")) prefs.getInt("glass_quality", 2).coerceIn(0, 2) else 2
            glassEngine = if (safeMode) 0 else prefs.getInt("glass_engine", 0).coerceIn(0, 1)
            clearPluginTheme()
            try { ThemePluginImporter.restore(ctx) } catch (_: Throwable) {}
        }
    }

    private fun isSystemDark(ctx: Context): Boolean {
        val uiMode = ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return uiMode == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private fun resolveDark(): Boolean = when (themeMode) {
        THEME_LIGHT -> false
        THEME_DARK -> true
        else -> systemDark
    }

    fun refreshSystemDark(ctx: Context) {
        val now = isSystemDark(ctx)
        if (now != systemDark) {
            systemDark = now
            dark = resolveDark()
        }
    }

    fun themeModeLabel(): String = when (themeMode) {
        THEME_FOLLOW_SYSTEM -> "跟随系统"
        THEME_LIGHT -> "浅色模式"
        THEME_DARK -> "深色模式"
        else -> "跟随系统"
    }

    fun setThemeMode(ctx: Context, mode: Int) {
        themeMode = mode.coerceIn(0, 2)
        dark = resolveDark()
        val prefs = ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
        prefs.edit().putInt("theme_mode", themeMode).putBoolean("dark", dark).apply()
        BiliLog.i("Theme", "主题模式 = ${themeModeLabel()}, dark = $dark")
    }

    fun cycleThemeMode(ctx: Context) {
        val next = when (themeMode) {
            THEME_FOLLOW_SYSTEM -> THEME_LIGHT
            THEME_LIGHT -> THEME_DARK
            else -> THEME_FOLLOW_SYSTEM
        }
        setThemeMode(ctx, next)
    }

    @Deprecated("用 setThemeMode / cycleThemeMode 代替", ReplaceWith("cycleThemeMode(ctx)"))
    fun toggle(ctx: Context) = cycleThemeMode(ctx)

    /** v2.6.0: 切换配色。所有界面立刻换色，不需要重启。 */
    fun setThemeId(ctx: Context, id: String) {
        themeId = NeoTheme.of(id).id
        ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
            .edit().putString("theme_id", themeId).apply()
        BiliLog.i("Theme", "配色 = ${currentTheme.label}")
    }

    fun setLiquidGlass(ctx: Context, enabled: Boolean) {
        liquidGlass = enabled
        if (ThemePluginImporter.currentName(ctx).isBlank()) clearPluginTheme()
        ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
            .edit().putBoolean("liquid_glass", enabled).apply()
    }

    fun setGlassQuality(ctx: Context, quality: Int) {
        glassQuality = quality.coerceIn(0, 2)
        ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
            .edit().putInt("glass_quality", glassQuality).apply()
    }

    fun setGlassEngine(ctx: Context, engine: Int) {
        glassEngine = engine.coerceIn(0, 1)
        ctx.getSharedPreferences("bililite_pref", Context.MODE_PRIVATE)
            .edit().putInt("glass_engine", glassEngine).apply()
    }

    fun applyDark(v: Boolean) { dark = v }

    fun applyPluginTheme(colors: Map<String, Color>, radius: Float?, backgroundImagePath: String?, backgroundImagePathTablet: String? = null) {
        colorOverrides = colors
        radiusOverride = radius
        this.backgroundImagePath = backgroundImagePath
        this.backgroundImagePathTablet = backgroundImagePathTablet
    }

    fun clearPluginTheme() {
        colorOverrides = emptyMap()
        radiusOverride = null
        backgroundImagePath = null
        backgroundImagePathTablet = null
    }

    fun parseColor(s: String): Color? = try {
        val hex = s.removePrefix("#")
        when (hex.length) {
            6 -> Color(0xFF000000L or hex.toLong(16))
            8 -> Color(hex.toLong(16))
            else -> null
        }
    } catch (_: Exception) { null }
}

// ---------------------------------------------------------------------------
// 语义化颜色（C.* 供 Compose 界面取色）
// ---------------------------------------------------------------------------
object C {
    private fun p(): NeoPalette = BiliTheme.palette

    /** 插件主题覆盖优先；未覆盖则跟随用户所选配色。 */
    private fun col(key: String, fallback: () -> Color): Color =
        BiliTheme.colorOverrides[key] ?: fallback()

    private fun bgAlpha(base: Color): Color =
        if (BiliTheme.backgroundImagePath != null || BiliTheme.backgroundImagePathTablet != null)
            base.copy(alpha = 0.58f) else base

    val bg: Color get() = bgAlpha(col("bg") { p().bg })
    val card: Color get() = col("card") { p().card }
    val t1: Color get() = col("t1") { p().t1 }
    val t2: Color get() = col("t2") { p().t2 }
    val t3: Color get() = col("t3") { p().t3 }
    val line: Color get() = col("line") { p().line }
    val block: Color get() = col("block") { p().block }
    val soft: Color get() = col("soft") { p().soft }
    val onBlock: Color get() = col("onBlock") { p().onBlock }
    val inputBg: Color get() = col("inputBg") { p().inputBg }
    val watchedBg: Color get() = col("watchedBg") { p().watchedBg }
    val watchedFg: Color get() = col("watchedFg") { p().watchedFg }
    val primary: Color get() = col("primary") { p().block }

    val brand: Color get() = col("brand") { p().brand }
    val brand2: Color get() = col("brand2") { p().brand2 }
    val onBrand: Color get() = col("onBrand") { p().onBrand }
    val brandSoft: Color get() = col("brandSoft") { p().brandSoft }
    val brandLine: Color get() = col("brandLine") { p().brandLine }
}
