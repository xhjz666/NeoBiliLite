package com.bililite.pomodoro

internal enum class TimerMode(val label: String) {
    FOCUS("专注"), BREAK("休息"), FUN("娱乐")
}

internal enum class TimerPhase(val label: String) {
    IDLE("待开始"), RUNNING("进行中"), PAUSED("已暂停"), COMPLETED("已结束")
}

internal data class TimerSnapshot(
    val mode: TimerMode,
    val phase: TimerPhase,
    val totalSec: Int,
    val remainingSec: Int,
    val extensionSec: Int
) {
    val running: Boolean get() = phase == TimerPhase.RUNNING
    val timeText: String get() = formatTimer(remainingSec)
}

internal fun formatTimer(seconds: Int): String = "%02d:%02d".format(seconds / 60, seconds % 60)

/** 由主线程驱动。计时只使用 elapsedRealtime，墙上时间只用于学习记录。 */
internal class PomodoroTimer {
    var mode = TimerMode.FOCUS
        private set
    var phase = TimerPhase.IDLE
        private set
    var baseSec = 25 * 60
        private set
    var startedAtWallMs = 0L
        private set

    private var addedSec = 0
    private var heldMs = baseSec * 1000L
    private var deadlineMs = 0L

    fun reset(mode: TimerMode, seconds: Int) {
        this.mode = mode
        baseSec = seconds.coerceIn(1, 180 * 60)
        phase = TimerPhase.IDLE
        addedSec = 0
        heldMs = baseSec * 1000L
        deadlineMs = 0
        startedAtWallMs = 0
    }

    fun start(now: Long, wallNow: Long) {
        when (phase) {
            TimerPhase.RUNNING -> return
            TimerPhase.COMPLETED -> reset(mode, baseSec)
            else -> Unit
        }
        if (phase == TimerPhase.IDLE) startedAtWallMs = wallNow
        deadlineMs = now + heldMs
        phase = TimerPhase.RUNNING
    }

    fun pause(now: Long) {
        if (phase != TimerPhase.RUNNING) return
        val left = remainingMs(now)
        // 到点由 finishIfDue 处理，避免把已经结束的会话变成暂停。
        if (left == 0L) return
        heldMs = left
        phase = TimerPhase.PAUSED
    }

    fun finishIfDue(now: Long): Boolean {
        if (phase != TimerPhase.RUNNING || remainingMs(now) > 0) return false
        heldMs = 0
        phase = TimerPhase.COMPLETED
        return true
    }

    fun extend(now: Long, requestedSec: Int) {
        val extra = requestedSec.coerceIn(0, availableExtensionSec())
        if (extra == 0) return
        addedSec = extra
        heldMs = extra * 1000L
        deadlineMs = now + heldMs
        phase = TimerPhase.RUNNING
    }

    fun snapshot(now: Long) = TimerSnapshot(
        mode, phase, baseSec + addedSec, ((remainingMs(now) + 999) / 1000).toInt(), availableExtensionSec()
    )

    fun nextTickDelayMs(now: Long): Long {
        val left = remainingMs(now)
        return if (left == 0L) 0L else (left - 1) % 1000 + 1
    }

    private fun remainingMs(now: Long): Long =
        if (phase == TimerPhase.RUNNING) (deadlineMs - now).coerceAtLeast(0L) else heldMs

    private fun availableExtensionSec(): Int =
        if (mode == TimerMode.FUN && phase == TimerPhase.COMPLETED && addedSec == 0) baseSec / 2 else 0
}
