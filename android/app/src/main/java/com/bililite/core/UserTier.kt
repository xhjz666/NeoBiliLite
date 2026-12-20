// ============================================================================
// NeoBiliLite v3.5.1 — 用户档位（free / plus / pro）
// ----------------------------------------------------------------------------
// 规则（用户定义）：
//  · free：默认档。每月 50 积分；每日签到 5 积分（当前规则的 1/2）；
//          5 小时限额 5 积分，周限额 50 积分。
//  · plus：每月 150 积分；每日签到 10 积分（与当前规则一致）；
//          5 小时限额 10 积分，周限额 150 积分。
//  · pro ：每月 250 积分；每日签到 30 积分（当前规则的 3 倍）；
//          5 小时限额 25 积分，周限额 250 积分。
//  · 不收费。捐赠 API Key、协助开发、提交有效反馈等贡献可升级，
//    也可通过交流群申请。
//
//  这里只做客户端展示与本地标记；真实扣费仍由后端 /api/credits 决定，
//  避免客户端改档位就能白嫖。后端读到 tier 字段后按同一张表调整限额即可。
// ============================================================================
package com.bililite.core

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class UserTier(val label: String) {
    FREE("FREE"), PLUS("PLUS"), PRO("PRO");

    /** 5 小时窗口限额（积分） */
    val fiveHourLimit: Int get() = when (this) {
        FREE -> 5
        PLUS -> 10
        PRO -> 25
    }

    /** 周限额（积分） */
    val weekLimit: Int get() = when (this) {
        FREE -> 50
        PLUS -> 150
        PRO -> 250
    }

    /** 每月基础积分（当前规则为 100，free 砍半、plus 1.5 倍、pro 5 倍 free） */
    val monthlyBase: Int get() = when (this) {
        FREE -> 50
        PLUS -> 150
        PRO -> 250
    }

    /** 每日签到积分（当前规则为 10，free 减半、plus 维持、pro 3 倍） */
    val dailyCheckin: Int get() = when (this) {
        FREE -> 5
        PLUS -> 10
        PRO -> 30
    }

    val upgradeHint: String get() = when (this) {
        FREE -> "捐赠 API Key / 协助开发 / 有效反馈可升级 PLUS 或 PRO，也可在交流群申请。不收费。"
        PLUS -> "感谢你的贡献！周额度 150 · 5 小时额度 10 · 签到 10 积分。继续协助开发可申请 PRO。"
        PRO -> "PRO 周额度 250 · 5 小时额度 25 · 签到 30 积分，感谢你的长期贡献。"
    }
}

object UserTierStore {
    private const val PREF = "bililite_tier"
    private const val KEY = "tier"

    fun current(ctx: Context): UserTier {
        val raw = ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY, UserTier.FREE.name) ?: UserTier.FREE.name
        return runCatching { UserTier.valueOf(raw) }.getOrDefault(UserTier.FREE)
    }

    fun set(ctx: Context, tier: UserTier) {
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, tier.name).apply()
    }

    /** 后端可在 credits 响应里下发 tier，这里同步一次（未知值保持当前档）。 */
    fun syncFrom(ctx: Context, raw: String?) {
        if (raw.isNullOrBlank()) return
        val t = runCatching { UserTier.valueOf(raw.trim().uppercase()) }.getOrNull() ?: return
        set(ctx, t)
    }
}

/** AI 界面顶部的档位条：一眼看到自己是哪档、限额多少、怎么升级。 */
@Composable
fun TierBanner(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current.applicationContext
    val tier = UserTierStore.current(ctx)
    val color = when (tier) {
        UserTier.FREE -> Color(0xFF8A8F98)
        UserTier.PLUS -> Color(0xFF7A5AF8)
        UserTier.PRO -> Color(0xFFFFB340)
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(C.card)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                tier.label,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(color)
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "5 小时 ${tier.fiveHourLimit} 积分 · 周 ${tier.weekLimit} 积分",
                color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(6.dp))
        Text("每月 ${tier.monthlyBase} 积分 · 签到 +${tier.dailyCheckin}", color = C.t2, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Text(tier.upgradeHint, color = C.t3, fontSize = 10.sp, lineHeight = 15.sp)
    }
}

// ============================================================================
// v3.5.2 — 云端额度快照（ChatGPT 风格用量进度）
// 后端 /api/credits 的 tier / tierLimits { fiveHour, week, fiveHourUsed, weekUsed }
// 落到本地，AI 浮岛、对话页、我的页共用同一份数据，不必各处重复请求。
// ============================================================================
data class UserQuota(
    val tier: String = "free",
    val credits: Double = 0.0,
    val streak: Int = 0,
    val lastCheck: String = "",
    val fiveHour: Double = 5.0,
    val fiveHourUsed: Double = 0.0,
    val week: Double = 50.0,
    val weekUsed: Double = 0.0,
) {
    val fiveHourFrac: Float get() = if (fiveHour > 0) (fiveHourUsed / fiveHour).toFloat().coerceIn(0f, 1f) else 0f
    val weekFrac: Float get() = if (week > 0) (weekUsed / week).toFloat().coerceIn(0f, 1f) else 0f
}

object QuotaStore {
    private const val PREF = "bililite_quota"

    fun load(ctx: Context): UserQuota {
        val p = ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return UserQuota(
            tier = p.getString("tier", "free") ?: "free",
            credits = p.getFloat("credits", 0f).toDouble(),
            streak = p.getInt("streak", 0),
            lastCheck = p.getString("lastCheck", "") ?: "",
            fiveHour = p.getFloat("fiveHour", 5f).toDouble(),
            fiveHourUsed = p.getFloat("fiveHourUsed", 0f).toDouble(),
            week = p.getFloat("week", 50f).toDouble(),
            weekUsed = p.getFloat("weekUsed", 0f).toDouble(),
        )
    }

    /** 从 /api/credits 响应更新快照；缺字段时保留当前值。 */
    fun saveFrom(ctx: Context, j: org.json.JSONObject) {
        val cur = load(ctx)
        val limits = j.optJSONObject("tierLimits")
        val tier = j.optString("tier", "").ifBlank { cur.tier }
        val q = UserQuota(
            tier = tier,
            credits = if (j.has("credits")) j.optDouble("credits", cur.credits) else cur.credits,
            streak = if (j.has("streak")) j.optInt("streak", cur.streak) else cur.streak,
            lastCheck = j.optString("lastCheck", cur.lastCheck),
            fiveHour = limits?.optDouble("fiveHour", cur.fiveHour) ?: cur.fiveHour,
            fiveHourUsed = limits?.optDouble("fiveHourUsed", cur.fiveHourUsed) ?: cur.fiveHourUsed,
            week = limits?.optDouble("week", cur.week) ?: cur.week,
            weekUsed = limits?.optDouble("weekUsed", cur.weekUsed) ?: cur.weekUsed,
        )
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("tier", q.tier)
            .putFloat("credits", q.credits.toFloat())
            .putInt("streak", q.streak)
            .putString("lastCheck", q.lastCheck)
            .putFloat("fiveHour", q.fiveHour.toFloat())
            .putFloat("fiveHourUsed", q.fiveHourUsed.toFloat())
            .putFloat("week", q.week.toFloat())
            .putFloat("weekUsed", q.weekUsed.toFloat())
            .apply()
    }

    /** 签到 / 扣费后先本地更新余额，随后应再拉一次 /api/credits 校准。 */
    fun updateCredits(ctx: Context, credits: Double, streak: Int? = null) {
        val cur = load(ctx)
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putFloat("credits", credits.toFloat())
            .apply { if (streak != null) putInt("streak", streak) }
            .apply()
    }
}

private fun tierLabelZh(raw: String): String = when (raw.trim().lowercase()) {
    "plus" -> "Plus"
    "pro" -> "Pro"
    else -> "Free"
}

private fun tierColor(raw: String): Color = when (raw.trim().lowercase()) {
    "plus" -> Color(0xFF7A5AF8)
    "pro" -> Color(0xFFFFB340)
    else -> Color(0xFF8A8F98)
}

/**
 * ChatGPT 设置页「用量 / Usage limits」同款：
 * 档位胶囊 + 5 小时滚动窗口进度条 + 每周进度条 + 剩余百分比。
 */
@Composable
fun QuotaProgressPanel(
    quota: UserQuota,
    modifier: Modifier = Modifier,
    showTierTitle: Boolean = true,
) {
    val tc = tierColor(quota.tier)
    Column(modifier, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        if (showTierTitle) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "用量限额",
                    color = C.t1,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    tierLabelZh(quota.tier),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(tc)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }
        QuotaBar(
            label = "5 小时额度",
            used = quota.fiveHourUsed,
            limit = quota.fiveHour,
            frac = quota.fiveHourFrac,
            color = if (quota.fiveHourFrac >= 0.9f) Color(0xFFE5484D) else tc,
            hint = "滚动 5 小时窗口 · 剩余 " + (quota.fiveHour - quota.fiveHourUsed).coerceAtLeast(0.0).let { "%.2f".format(it) } + " 积分"
        )
        QuotaBar(
            label = "每周额度",
            used = quota.weekUsed,
            limit = quota.week,
            frac = quota.weekFrac,
            color = if (quota.weekFrac >= 0.9f) Color(0xFFE5484D) else tc,
            hint = "每周滚动 7 天 · 剩余 " + (quota.week - quota.weekUsed).coerceAtLeast(0.0).let { "%.2f".format(it) } + " 积分"
        )
    }
}

@Composable
private fun QuotaBar(
    label: String,
    used: Double,
    limit: Double,
    frac: Float,
    color: Color,
    hint: String,
) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = C.t1, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(
                "%.2f / %.0f".format(used, limit),
                color = C.t2, fontSize = 11.sp, fontWeight = FontWeight.Medium
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(C.line.copy(alpha = 0.65f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac.coerceAtLeast(if (frac > 0f) 0.02f else 0f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
        Text(hint, color = C.t3, fontSize = 10.sp)
    }
}
