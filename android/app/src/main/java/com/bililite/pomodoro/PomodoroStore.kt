package com.bililite.pomodoro

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 番茄钟状态与学习会话记录。
 * 使用 SharedPreferences 轻量持久化，避免改动 Room 数据库结构（核心数据层不变）。
 */
data class FocusSession(
    val startMs: Long,
    val endMs: Long,
    val minutes: Int,
    val completed: Boolean
)

data class PomodoroState(
    val running: Boolean = false,
    val remainingSec: Int = 25 * 60,
    val totalSec: Int = 25 * 60,
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val isBreak: Boolean = false,
    val sessionsToday: Int = 0,
    val minutesToday: Int = 0,
    val streakDays: Int = 0
)

object PomodoroStore {
    private const val PREF = "pomodoro_v1"
    private const val KEY_SESSIONS = "sessions"
    private const val KEY_FOCUS_MIN = "focus_min"
    private const val KEY_BREAK_MIN = "break_min"
    // v0.6.6: 每日目标（分钟 / 番茄双口径）
    private const val KEY_GOAL_MIN = "goal_min"
    private const val KEY_GOAL_COUNT = "goal_count"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    var focusMinutes: Int = 25
    var breakMinutes: Int = 5
    var dailyGoalMinutes: Int = 120
    var dailyGoalCount: Int = 4

    fun load(ctx: Context) {
        val p = prefs(ctx)
        focusMinutes = p.getInt(KEY_FOCUS_MIN, 25).coerceIn(1, 180)
        breakMinutes = p.getInt(KEY_BREAK_MIN, 5).coerceIn(1, 60)
        dailyGoalMinutes = p.getInt(KEY_GOAL_MIN, 120).coerceIn(1, 1440)
        dailyGoalCount = p.getInt(KEY_GOAL_COUNT, 4).coerceIn(1, 50)
    }

    /** v0.6.6: 保存每日目标（分钟 / 番茄数双口径） */
    fun saveGoals(ctx: Context, minutes: Int, count: Int) {
        dailyGoalMinutes = minutes.coerceIn(1, 1440)
        dailyGoalCount = count.coerceIn(1, 50)
        prefs(ctx).edit()
            .putInt(KEY_GOAL_MIN, dailyGoalMinutes)
            .putInt(KEY_GOAL_COUNT, dailyGoalCount).apply()
    }

    fun saveDurations(ctx: Context, focus: Int, rest: Int) {
        focusMinutes = focus.coerceIn(1, 180)
        breakMinutes = rest.coerceIn(1, 60)
        prefs(ctx).edit()
            .putInt(KEY_FOCUS_MIN, focusMinutes)
            .putInt(KEY_BREAK_MIN, breakMinutes)
            .apply()
    }

    fun addSession(ctx: Context, session: FocusSession) {
        val all = loadSessions(ctx).toMutableList()
        all.add(session)
        // 只保留最近 500 条
        val trimmed = all.takeLast(500)
        prefs(ctx).edit().putString(KEY_SESSIONS, serialize(trimmed)).apply()
    }

    fun loadSessions(ctx: Context): List<FocusSession> {
        val raw = prefs(ctx).getString(KEY_SESSIONS, null) ?: return emptyList()
        return try {
            raw.split("|").mapNotNull { part ->
                val f = part.split(",")
                if (f.size == 4) FocusSession(
                    f[0].toLong(), f[1].toLong(), f[2].toInt(), f[3] == "1"
                ) else null
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun serialize(list: List<FocusSession>): String = list.joinToString("|") {
        "${it.startMs},${it.endMs},${it.minutes},${if (it.completed) 1 else 0}"
    }

    fun stats(ctx: Context): Triple<Int, Int, Int> {
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60 * 60 * 1000
        val todayStart = now - (now % dayMs)
        val sessions = loadSessions(ctx)
        val today = sessions.filter { it.startMs >= todayStart && it.completed }
        val minutesToday = today.sumOf { it.minutes }
        // 连续天数：从今天往前数，每天至少有一条 completed 会话
        val days = mutableSetOf<Long>()
        sessions.filter { it.completed }.forEach { days.add(it.startMs - it.startMs % dayMs) }
        var streak = 0
        var cursor = todayStart
        while (days.contains(cursor)) {
            streak++
            cursor -= dayMs
        }
        return Triple(today.size, minutesToday, streak)
    }
}
