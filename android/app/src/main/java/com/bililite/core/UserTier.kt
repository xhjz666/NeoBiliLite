// ============================================================================
// NeoBiliLite v3.5.1 — 用户档位（free / plus / pro）
// ----------------------------------------------------------------------------
// 规则（用户定义）：
//  · free：默认档。每月基础积分与每日签到积分在当前规则上砍半；
//          5 小时限额 5 积分，周限额 45 积分。
//  · plus：每月基础积分为当前规则的 1.5 倍；5 小时 / 周限额为 free 的 2 倍。
//  · pro ：所有额度为 free 的 5 倍。
//  · 不收费。捐赠 API Key、协助开发、提交有效反馈等贡献可升级，
//    也可通过交流群申请。
//
//  这里只做客户端展示与本地标记；真实扣费仍由后端 /api/credits 决定，
//  避免客户端改档位就能白嫖。后端读到 tier 字段后按同一张表调整限额即可。
// ============================================================================
package com.bililite.core

import android.content.Context
import androidx.compose.foundation.background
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
        FREE -> 45
        PLUS -> 90
        PRO -> 225
    }

    /** 每月基础积分（当前规则为 100，free 砍半、plus 1.5 倍、pro 5 倍 free） */
    val monthlyBase: Int get() = when (this) {
        FREE -> 50
        PLUS -> 150
        PRO -> 250
    }

    /** 每日签到积分（当前规则为 10，free 砍半、plus 维持、pro 5 倍 free） */
    val dailyCheckin: Int get() = when (this) {
        FREE -> 5
        PLUS -> 10
        PRO -> 25
    }

    val upgradeHint: String get() = when (this) {
        FREE -> "捐赠 API Key / 协助开发 / 有效反馈可升级 PLUS 或 PRO，也可在交流群申请。不收费。"
        PLUS -> "感谢你的贡献！额度已提升到 free 的 2 倍。继续协助开发可申请 PRO。"
        PRO -> "PRO 额度全开，感谢你的长期贡献。"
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
