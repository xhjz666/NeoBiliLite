// ============================================================================
// NeoBiliLite v3.0.0 — 统一动效 Token（完整移植 emilkowalski/skills 的动效体系）
// ----------------------------------------------------------------------------
// 逐条对应 skills 仓库（emil-design-eng / animate / choreograph / interrupt-ui）：
//   1. 三条自定义曲线（skills/emil-design-eng §3 原文）：
//        --ease-out     cubic-bezier(0.23, 1, 0.32, 1)     UI 交互
//        --ease-in-out  cubic-bezier(0.77, 0, 0.175, 1)    屏上移动/形变
//        --ease-drawer  cubic-bezier(0.32, 0.72, 0, 1)     抽屉类
//      绝不用 ease-in——「ease-in 让下拉框显得迟钝」。
//   2. 时长刻度（skills/emil-design-eng §4 表格原值）：
//        按压反馈 100–160ms / 提示气泡 125–200ms / 下拉菜单 150–250ms /
//        模态与抽屉 200–500ms；UI 动画一律 <300ms（模态/抽屉/toast 是文档豁免）。
//   3. 按压必须 scale(0.97)（§Component：Buttons must feel responsive，0.95–0.98）。
//   4. 永不从 scale(0) 出场——从 scale(0.95) + opacity 0 开始（§Never animate from 0）。
//   5. 退场比进场快（§Review Checklist：enter 250ms / exit 200ms 量级）。
//   6. 弹簧：Apple 记法 duration 0.5s + bounce 0.2（bounce 0.1–0.3，别的地方收着用）。
//   7. 列表进场交错 30–80ms（choreograph：非均匀延迟，进场可中断不阻塞交互）。
//   8. 可中断优先：动态 UI 用 Animatable/AnimatedContent（transition），不用一次性 keyframe。
//   9. ui-cheatsheet：数字用等宽数字、大标题 -0.02em 字距、渐变淡出加缓动中间档。
// ============================================================================
package com.bililite.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.CubicBezierEasing
import kotlin.math.exp
import kotlin.math.cos

object NeoMotion {
    // ---- 缓动曲线（skills/emil-design-eng 原值，禁止再手造曲线） ----

    /** ease-out：进场 / 交互反馈。cubic-bezier(0.23, 1, 0.32, 1)。 */
    val easeOut: Easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

    /** ease-in-out：屏上移动与形变。cubic-bezier(0.77, 0, 0.175, 1)。 */
    val easeInOut: Easing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

    /** 抽屉 / 底部弹层。cubic-bezier(0.32, 0.72, 0, 1)（Ionic 同款）。 */
    val easeDrawer: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    // 兼容别名（旧调用点保持语义）
    val enter: Easing get() = easeOut
    val exit: Easing get() = easeOut
    val emphasized: Easing get() = easeDrawer
    val snappy: Easing get() = easeOut

    // ---- 时长刻度（skills/emil-design-eng §4 表格） ----
    const val DUR_PRESS = 140        // 按压反馈 100–160ms
    const val DUR_TOOLTIP = 150      // tooltip / 小气泡 125–200ms
    const val DUR_MENU = 200         // 下拉菜单 150–250ms
    const val DUR_MODAL = 320        // 模态/抽屉 200–500ms
    const val DUR_EXIT = 200         // 退场比进场快
    const val DUR_MICRO = DUR_PRESS
    const val DUR_ENTER = 250
    const val DUR_PAGE = DUR_MODAL

    /** 列表交错间隔：30–80ms，choreograph 要求非均匀（见 staggerDelay）。 */
    const val STAGGER_MIN = 30
    const val STAGGER_MAX = 80

    /** 非均匀交错延迟（choreograph）：前几项间隔大、后面收窄，总和不超过 240ms。 */
    fun staggerDelay(index: Int): Int {
        val step = (STAGGER_MAX - index * 8).coerceAtLeast(STAGGER_MIN)
        return (index * step).coerceAtMost(240)
    }

    /** 按压位移（skills：scale(0.97)，区间 0.95–0.98）。 */
    const val PRESS_SCALE = 0.97f

    /** 出场初始 scale（skills：绝不从 0 出场，从 0.95 + opacity 0 开始）。 */
    const val ENTER_SCALE = 0.95f

    // ---- 弹簧（Apple 记法 duration 0.5s / bounce 0.2 的 Compose 等价） ----
    fun <T> press(): SpringSpec<T> = SpringSpec(
        dampingRatio = 0.8f,               // bounce 0.2 → 低弹
        stiffness = 380f,                  // ≈0.5s 收敛
        visibilityThreshold = null
    )

    fun <T> settle(): SpringSpec<T> = SpringSpec(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
        visibilityThreshold = null
    )

    /** 可拖拽手势的惯性弹簧（skills：drag with momentum 用 spring，bounce 收在 0.1）。 */
    fun <T> gesture(): SpringSpec<T> = SpringSpec(
        dampingRatio = 0.9f,
        stiffness = 300f,
        visibilityThreshold = null
    )

    /**
     * 果冻回弹曲线（liquid-glass-web：1 − e^(−5t)·cos(9t)，500ms 一个过冲周期），
     * 与玻璃引擎共用同一实现，见 com.bililite.core.glass.jellyReleaseEasing()。
     */
    val jellyRelease: Easing get() = com.bililite.core.glass.jellyReleaseEasing()

    /** 线性（进度类、恒定运动）。 */
    val linear: Easing = LinearEasing
}
