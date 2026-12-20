package com.bililite.pomodoro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 前台服务驱动计时和完成记录。页面和同进程气泡订阅最近一次状态。 */
class PomodoroService : Service() {
    companion object {
        const val CHANNEL_ID = "bililite_pomodoro"
        const val NOTIF_ID = 30465
        private const val COMPLETED_NOTIF_ID = 30467 // 30466 留给悬浮窗服务
        const val ACTION_START = "pomodoro.start"
        const val ACTION_PAUSE = "pomodoro.pause"
        const val ACTION_STOP = "pomodoro.stop"
        const val ACTION_EXTEND = "pomodoro.extend"
        internal const val ACTION_REFRESH_SETTINGS = "pomodoro.refresh_settings"
        const val EXTRA_SECONDS = "seconds"
        const val EXTRA_IS_BREAK = "is_break"
        private const val EXTRA_MODE = "mode"

        private val timer = PomodoroTimer()
        private val current = MutableStateFlow(timer.snapshot(0))
        internal val state = current.asStateFlow()
        private var initialized = false

        internal fun initialize(context: Context) {
            if (initialized) return
            PomodoroStore.load(context)
            timer.reset(TimerMode.FOCUS, configuredSeconds(TimerMode.FOCUS))
            current.value = timer.snapshot(SystemClock.elapsedRealtime())
            initialized = true
        }

        private fun configuredSeconds(mode: TimerMode): Int = when (mode) {
            TimerMode.FOCUS -> PomodoroStore.focusMinutes * 60
            TimerMode.BREAK -> PomodoroStore.breakMinutes * 60
            TimerMode.FUN -> timer.baseSec
        }

        /** 暂停、重置等控制命令无需从后台提升一个新的前台服务。 */
        internal fun send(context: Context, action: String, mode: TimerMode? = null, seconds: Int? = null): Boolean {
            val intent = Intent(context, PomodoroService::class.java).setAction(action)
            mode?.let { intent.putExtra(EXTRA_MODE, it.name) }
            seconds?.let { intent.putExtra(EXTRA_SECONDS, it) }
            return try {
                if (action == ACTION_START || action == ACTION_EXTEND) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (e: IllegalStateException) {
                Log.w("PomodoroService", "Cannot deliver $action", e)
                false
            } catch (e: SecurityException) {
                Log.w("PomodoroService", "Cannot deliver $action", e)
                false
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var lastStartId = 0
    private val ticker = Runnable { updateTimer() }

    override fun onCreate() {
        super.onCreate()
        initialize(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "番茄钟", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val now = SystemClock.elapsedRealtime()
        finishIfDue(now)
        val action = intent?.action
        val requestedMode = intent?.getStringExtra(EXTRA_MODE)
        val mode = TimerMode.entries.firstOrNull { it.name == requestedMode }
        when (action) {
            ACTION_START -> {
                if (intent.hasExtra(EXTRA_SECONDS)) {
                    val selected = mode ?: if (intent.getBooleanExtra(EXTRA_IS_BREAK, false)) TimerMode.BREAK else TimerMode.FOCUS
                    timer.reset(selected, intent.getIntExtra(EXTRA_SECONDS, configuredSeconds(selected)))
                } else if (timer.phase == TimerPhase.IDLE || timer.phase == TimerPhase.COMPLETED) {
                    val selected = mode ?: timer.mode
                    timer.reset(selected, configuredSeconds(selected))
                }
                notifications.cancel(COMPLETED_NOTIF_ID)
                timer.start(now, System.currentTimeMillis())
            }
            ACTION_PAUSE -> timer.pause(now)
            ACTION_STOP -> {
                val selected = mode ?: TimerMode.FOCUS
                timer.reset(selected, configuredSeconds(selected))
                notifications.cancel(COMPLETED_NOTIF_ID)
            }
            ACTION_EXTEND -> {
                timer.extend(now, intent?.getIntExtra(EXTRA_SECONDS, 0) ?: 0)
                if (timer.phase == TimerPhase.RUNNING) notifications.cancel(COMPLETED_NOTIF_ID)
            }
            ACTION_REFRESH_SETTINGS -> if (timer.phase == TimerPhase.IDLE) {
                timer.reset(timer.mode, configuredSeconds(timer.mode))
            }
        }
        updateTimer(action == ACTION_START || action == ACTION_EXTEND)
        // 运行中的截止点为本进程状态，系统回收后不重启一个空计时器。
        return START_NOT_STICKY
    }

    private fun updateTimer(promote: Boolean = false) {
        handler.removeCallbacks(ticker)
        val now = SystemClock.elapsedRealtime()
        finishIfDue(now)
        val snapshot = timer.snapshot(now)
        current.value = snapshot
        if (promote) {
            val notification = buildNotification(snapshot)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notification)
            }
        } else if (snapshot.running || snapshot.phase == TimerPhase.PAUSED) {
            notifications.notify(NOTIF_ID, buildNotification(snapshot))
        }
        when (snapshot.phase) {
            TimerPhase.RUNNING -> handler.postDelayed(ticker, timer.nextTickDelayMs(now))
            TimerPhase.PAUSED -> Unit
            TimerPhase.IDLE, TimerPhase.COMPLETED -> {
                // 有新命令已入队时保留前台服务，由下一条命令决定是否停止。
                if (stopSelfResult(lastStartId)) stopForeground(STOP_FOREGROUND_REMOVE)
            }
        }
    }

    private fun finishIfDue(now: Long) {
        if (!timer.finishIfDue(now)) return
        val minutes = timer.baseSec / 60
        if (timer.mode == TimerMode.FOCUS) {
            val startMs = timer.startedAtWallMs
            PomodoroStore.addSession(this, FocusSession(startMs, System.currentTimeMillis().coerceAtLeast(startMs), minutes, true))
        }
        val title = when (timer.mode) {
            TimerMode.FOCUS -> "专注完成"
            TimerMode.BREAK -> "休息结束"
            TimerMode.FUN -> "娱乐时间到"
        }
        val text = when (timer.mode) {
            TimerMode.FOCUS -> "完成了 $minutes 分钟专注"
            TimerMode.BREAK -> "继续保持专注吧"
            TimerMode.FUN -> if (timer.snapshot(now).extensionSec > 0) "可返回番茄钟申请一次加时" else "本次娱乐计时已结束"
        }
        notifications.notify(COMPLETED_NOTIF_ID, NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.bililite.app.R.mipmap.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build())
    }

    private fun openApp(): PendingIntent? = packageManager.getLaunchIntentForPackage(packageName)?.let {
        PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun buildNotification(snapshot: TimerSnapshot): Notification = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(com.bililite.app.R.mipmap.ic_launcher_monochrome)
        .setContentTitle("${snapshot.mode.label} · ${snapshot.timeText}")
        .setContentText(snapshot.phase.label)
        .setContentIntent(openApp())
        .setOngoing(snapshot.running)
        .setOnlyAlertOnce(true)
        .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        if (timer.phase == TimerPhase.RUNNING || timer.phase == TimerPhase.PAUSED) {
            timer.reset(timer.mode, configuredSeconds(timer.mode))
            current.value = timer.snapshot(SystemClock.elapsedRealtime())
        }
        super.onDestroy()
    }
}
