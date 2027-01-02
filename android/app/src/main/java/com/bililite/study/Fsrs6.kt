package com.bililite.study

import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * v3.7.3：FSRS-6 间隔复习算法（Kotlin 逐式移植）
 *
 * 算法、默认参数与边界常量均照搬 CoursePilot（MIT）所用的 fsrs 7.0.0 / FSRS-6
 * （open-spaced-repetition/fsrs-rs 的 inference/model_v6 公式），与上游排期行为保持一致：
 *  - 记忆状态 = 稳定度 stability（天）+ 难度 difficulty [1,10]；
 *  - 遗忘曲线 R(t,S) = (1 + factor·t/S)^decay，decay = -w[20]，factor = 0.9^(1/decay) - 1；
 *  - 目标保持率 0.9 反推间隔 I = S/factor·(0.9^(1/decay) - 1)，四舍五入且至少 1 天；
 *  - 评分 1=重来 2=困难 3=良好 4=容易；重来（含同日）保留「1 分钟后再来」，
 *    其余按 FSRS 间隔排期（上游 srs.rs::step_review 的同款策略）。
 */
object Fsrs6 {
    const val DAY_MS: Long = 86_400_000L
    const val DESIRED_RETENTION: Double = 0.9
    private const val S_MIN = 0.0001
    private const val S_MAX = 36500.0
    private const val D_MIN = 1.0
    private const val D_MAX = 10.0

    /** FSRS-6 官方默认参数（21 个，与 fsrs-rs FSRS6_DEFAULT_PARAMETERS 逐项一致）。 */
    private val W = doubleArrayOf(
        0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194,
        0.001, 1.8722, 0.1666, 0.796, 1.4835, 0.0614, 0.2629,
        1.6483, 0.6014, 1.8729, 0.5425, 0.0912, 0.0658, 0.1542
    )

    private val decay = -W[20]
    private val factor = 0.9.pow(1.0 / decay) - 1.0

    /** 当前可提取概率（记住的概率）。 */
    fun retrievability(elapsedDays: Double, stability: Double): Double {
        val s = stability.coerceAtLeast(S_MIN)
        val t = elapsedDays.coerceAtLeast(0.0).roundToLong().toDouble()
        return (1.0 + factor * t / s).pow(decay)
    }

    /** 目标保持率下由稳定度反推的下次间隔（天，≥1）。 */
    fun intervalDays(stability: Double): Int {
        val s = stability.coerceAtLeast(S_MIN).coerceAtMost(S_MAX)
        val raw = s / factor * (DESIRED_RETENTION.pow(1.0 / decay) - 1.0)
        if (!raw.isFinite()) return 1
        return raw.roundToInt().coerceAtLeast(1)
    }

    private fun initDifficulty(rating: Int): Double {
        val r = rating.coerceIn(1, 4)
        return (W[4] - exp(W[5] * (r - 1)) + 1.0).coerceIn(D_MIN, D_MAX)
    }

    private fun nextDifficulty(d: Double, rating: Int): Double {
        val deltaD = -W[6] * (rating.coerceIn(1, 4) - 3.0)
        val newD = d + ((10.0 - d) / 9.0) * deltaD
        val mean = W[7] * initDifficulty(4) + (1.0 - W[7]) * newD
        return mean.coerceIn(D_MIN, D_MAX)
    }

    private fun stabilitySuccess(s: Double, r: Double, d: Double, rating: Int): Double {
        val hardPenalty = if (rating == 2) W[15] else 1.0
        val easyBonus = if (rating == 4) W[16] else 1.0
        val next = s * (
            exp(W[8]) * (11.0 - d) * s.pow(-W[9]) *
                (exp((1.0 - r) * W[10]) - 1.0) * hardPenalty * easyBonus + 1.0
            )
        return next.coerceIn(S_MIN, S_MAX)
    }

    private fun stabilityFailure(s: Double, r: Double, d: Double): Double {
        val newSMin = s / exp(W[17] * W[18])
        val newS = W[11] * d.pow(-W[12]) * ((s + 1.0).pow(W[13]) - 1.0) * exp((1.0 - r) * W[14])
        return minOf(newS, newSMin).coerceIn(S_MIN, S_MAX)
    }

    private fun stabilityShortTerm(s: Double, rating: Int): Double {
        val sinc = exp(W[17] * (rating - 3.0 + W[18])) * s.pow(-W[19])
        val next = s * if (rating >= 2) maxOf(sinc, 1.0) else sinc
        return next.coerceIn(S_MIN, S_MAX)
    }

    /**
     * 一次复习后的新 (stability, difficulty, intervalDays)。
     * @param prevStability 0 或上次复习时间缺失视为首评
     * @param elapsedDays 距上次复习的整天数（向下取整，不看本地日历）
     */
    fun nextMemory(prevStability: Double, prevDifficulty: Double, rating: Int,
                   elapsedDays: Int): Triple<Double, Double, Int> {
        val r = rating.coerceIn(1, 4)
        val first = prevStability <= 0.0
        val s: Double
        val d: Double
        if (first) {
            s = W[r - 1].coerceIn(S_MIN, S_MAX)
            d = initDifficulty(r)
        } else {
            val baseS = prevStability.coerceIn(S_MIN, S_MAX)
            val baseD = prevDifficulty.coerceIn(D_MIN, D_MAX)
            val delta = elapsedDays.coerceAtLeast(0)
            val ret = retrievability(delta.toDouble(), baseS)
            s = when {
                delta == 0 -> stabilityShortTerm(baseS, r)
                r == 1 -> stabilityFailure(baseS, ret, baseD)
                else -> stabilitySuccess(baseS, ret, baseD, r)
            }
            d = nextDifficulty(baseD, r)
        }
        return Triple(s, d, intervalDays(s))
    }

    data class NextCard(
        val stability: Double,
        val difficulty: Double,
        val intervalDays: Int,
        val dueAt: Long,
        val reps: Int,
        val lapses: Int
    )

    /** 与上游 srs.rs::step_review 完全一致的落库状态递推。 */
    fun review(card: StudyCard, rating: Int, now: Long): NextCard {
        val elapsed = if (card.stability > 0.0 && card.lastReviewedAt > 0)
            ((now - card.lastReviewedAt).coerceAtLeast(0) / DAY_MS).toInt() else 0
        val (s, d, interval) = nextMemory(card.stability, card.difficulty, rating, elapsed)
        val dueAt = if (rating <= 1) now + 60_000L else now + interval * DAY_MS
        val reps = if (rating <= 1) 0 else card.reps + 1
        val lapses = if (rating <= 1) card.lapses + 1 else card.lapses
        return NextCard(s, d, interval, dueAt, reps, lapses)
    }

    /** 四个评分档各自的下次间隔（毫秒，下标对应 rating 1..4），用于按钮上预览。 */
    fun previewIntervalsMs(card: StudyCard, now: Long): LongArray =
        LongArray(4) { i -> (review(card, i + 1, now).dueAt - now).coerceAtLeast(0L) }

    /** 预览用的可读文案：小于 1 小时显示分钟，否则显示天。 */
    fun formatInterval(ms: Long): String = when {
        ms < 60_000L -> "<1分"
        ms < 3_600_000L -> "${ms / 60_000L}分"
        ms < DAY_MS -> "${ms / 3_600_000L}时"
        else -> "${ms / DAY_MS}天"
    }
}
