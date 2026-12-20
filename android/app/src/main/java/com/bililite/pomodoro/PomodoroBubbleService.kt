package com.bililite.pomodoro

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class PomodoroBubbleService : Service() {
    companion object {
        const val CHANNEL_ID = "bililite_bubble"
        const val NOTIF_ID = 30466
        const val ACTION_SHOW = "bubble.show"
        const val ACTION_HIDE = "bubble.hide"
        const val PREFS = "pomodoro_v1"
        const val PREF_BUBBLE_ON = "bubble_on"

        fun start(ctx: Context): Boolean {
            val intent = Intent(ctx, PomodoroBubbleService::class.java).setAction(ACTION_SHOW)
            return try {
                ContextCompat.startForegroundService(ctx, intent)
                true
            } catch (e: IllegalStateException) {
                Log.w("PomodoroBubbleService", "Cannot start overlay", e)
                false
            } catch (e: SecurityException) {
                Log.w("PomodoroBubbleService", "Cannot start overlay", e)
                false
            }
        }

        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, PomodoroBubbleService::class.java).setAction(ACTION_HIDE))
        fun enabled(ctx: Context): Boolean =
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PREF_BUBBLE_ON, false)
        fun setEnabled(ctx: Context, on: Boolean) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(PREF_BUBBLE_ON, on).apply()
        }
    }

    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private var bubble: TextView? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "番茄钟悬浮窗", NotificationManager.IMPORTANCE_LOW)
            )
        }
        PomodoroService.initialize(this)
        scope.launch { PomodoroService.state.collect(::updateBubble) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotify()
        val shown = intent?.action != ACTION_HIDE && enabled(this) && Settings.canDrawOverlays(this) && addBubble()
        if (!shown) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startForegroundNotify() {
        val pi = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.bililite.app.R.mipmap.ic_launcher_monochrome)
            .setContentTitle("番茄钟悬浮窗已开启")
            .setContentText("点击返回 App 控制")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun addBubble(): Boolean {
        if (bubble != null) return true
        val view = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(224, 40, 42, 54))
                setStroke(dp(1), Color.argb(120, 255, 255, 255))
            }
            elevation = dp(6).toFloat()
            setPadding(dp(6), 0, dp(6), 0)
            setOnClickListener {
                if (PomodoroService.state.value.running) {
                    PomodoroService.send(this@PomodoroBubbleService, PomodoroService.ACTION_PAUSE)
                }
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            dp(88), dp(88), type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            // LayoutParams 的 x 与 rawX 共用物理方向。
            gravity = Gravity.TOP or Gravity.LEFT
            x = dp(16)
            y = dp(200)
        }
        attachDrag(view, params)
        return try {
            wm.addView(view, params)
            bubble = view
            updateBubble(PomodoroService.state.value)
            true
        } catch (e: WindowManager.BadTokenException) {
            Log.w("PomodoroBubbleService", "Cannot attach overlay", e)
            false
        } catch (e: WindowManager.InvalidDisplayException) {
            Log.w("PomodoroBubbleService", "Cannot attach overlay", e)
            false
        } catch (e: SecurityException) {
            Log.w("PomodoroBubbleService", "Overlay permission unavailable", e)
            false
        }
    }

    private fun attachDrag(view: TextView, params: WindowManager.LayoutParams) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        var downX = 0f
        var downY = 0f
        var originX = 0
        var originY = 0
        var tracking = false
        var dragging = false

        fun move(event: MotionEvent) {
            val dx = event.rawX - downX
            val dy = event.rawY - downY
            if (!dragging && dx * dx + dy * dy > slop * slop) dragging = true
            if (dragging) {
                val x = originX + dx.roundToInt()
                val y = originY + dy.roundToInt()
                if (x != params.x || y != params.y) {
                    params.x = x
                    params.y = y
                    wm.updateViewLayout(view, params)
                }
            }
        }

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    originX = params.x
                    originY = params.y
                    dragging = false
                    tracking = true
                }
                MotionEvent.ACTION_MOVE -> if (tracking) move(event)
                MotionEvent.ACTION_UP -> {
                    if (tracking) {
                        move(event)
                        if (!dragging) view.performClick()
                    }
                    tracking = false
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> tracking = false
            }
            true
        }
    }

    private fun updateBubble(snapshot: TimerSnapshot) {
        bubble?.apply {
            text = "${snapshot.timeText}\n${snapshot.phase.label}"
            contentDescription = "${snapshot.mode.label} ${snapshot.timeText} ${snapshot.phase.label}"
        }
    }

    override fun onDestroy() {
        scope.cancel()
        bubble?.let { if (it.isAttachedToWindow) wm.removeViewImmediate(it) }
        bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
