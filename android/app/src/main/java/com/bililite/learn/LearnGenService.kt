// ============================================================================
// NeoBiliLite v3.5.3 — BiliLearn 后台生成前台服务
// ----------------------------------------------------------------------------
// 生成期间常驻一条低优先级通知展示进度，切到后台/锁屏也不中断；
// 完成后通知留在通知栏，点一下回到应用里的 BiliLearn 查看笔记。
// ============================================================================
package com.bililite.learn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class LearnGenService : Service() {

    companion object {
        private const val CHANNEL_ID = "bililite_learn"
        private const val NOTIF_ID = 30480
        private const val DONE_NOTIF_ID = 30481

        fun start(context: Context) {
            val intent = Intent(context, LearnGenService::class.java)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, LearnGenService::class.java)) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var foregroundStarted = false
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "BiliLearn 生成进度", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground("准备生成…", "正在准备学习笔记")
        if (collectJob == null) {
            collectJob = scope.launch {
                LearnJobManager.jobs.collectLatest { jobs ->
                    val running = jobs.firstOrNull { it.running }
                    if (running != null) {
                        ensureForeground(running.stage, running.title, running.progress)
                    } else {
                        val last = LearnJobManager.finished.value
                        if (last != null) postFinished(last)
                        stopForegroundCompat()
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureForeground(stage: String, title: String, progress: Float = 0f) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.bililite.app.R.mipmap.ic_launcher_monochrome)
            .setContentTitle("BiliLearn · 正在生成学习笔记")
            .setContentText("${title.take(28)} · $stage")
            .setContentIntent(openApp())
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, (progress * 100).toInt().coerceIn(0, 100), progress <= 0f)
            .build()
        if (!foregroundStarted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notification)
            }
            foregroundStarted = true
        } else {
            notifications.notify(NOTIF_ID, notification)
        }
    }

    private fun postFinished(job: LearnJobInfo) {
        val ok = job.status == "done"
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.bililite.app.R.mipmap.ic_launcher_monochrome)
            .setContentTitle(if (ok) "学习笔记已生成" else "学习笔记生成失败")
            .setContentText(if (ok) job.title else "${job.title.take(20)} · ${job.error.ifBlank { "请重试" }}")
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        runCatching { notifications.notify(DONE_NOTIF_ID, notification) }
        LearnJobManager.clearFinished()
    }

    private fun stopForegroundCompat() {
        if (!foregroundStarted) return
        foregroundStarted = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun openApp(): PendingIntent? = packageManager.getLaunchIntentForPackage(packageName)?.let {
        PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        collectJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
