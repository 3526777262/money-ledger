package com.yangtang.moneyledger.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class GuardService : Service() {

    private var startFailed = false
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler

    private val watch = object : Runnable {
        override fun run() {
            try {
                Guard.selfHeal(this@GuardService)
            } catch (_: Exception) {
            }
            handler.postDelayed(this, 15_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Guard.serviceRunning.value = true
        thread = HandlerThread("guard-watch").also { it.start() }
        handler = Handler(thread.looper)
        handler.post(watch)
    }

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        try {
            val n = Notify.guard(this)
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(this, Notify.ID_GUARD, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notify.ID_GUARD, n)
            }
        } catch (e: Exception) {
            startFailed = true
            val now = System.currentTimeMillis()
            if (now - lastFailLogAt > 30 * 60_000L) {
                lastFailLogAt = now
                DiagLog.append(this, "守护服务无法进入前台: ${e.javaClass.simpleName}")
            }
            stopSelf()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        DiagLog.append(this, "任务被移除，稍后自动重启守护服务")
        scheduleRestart(this, 2_000)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
        Guard.serviceRunning.value = false
        if (!startFailed && Guard.enabled(this)) scheduleRestart(this, 3_000)
        super.onDestroy()
    }

    companion object {
        private const val REQ_RESTART = 1001
        private var lastFailLogAt = 0L

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, GuardService::class.java))
            } catch (e: Exception) {
                DiagLog.append(context, "守护服务启动被系统拒绝: ${e.javaClass.simpleName}")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GuardService::class.java))
        }

        fun scheduleRestart(context: Context, delayMs: Long) {
            try {
                val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val pi = PendingIntent.getBroadcast(
                    context, REQ_RESTART, Intent(context, RestartReceiver::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                am.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delayMs, pi
                )
            } catch (e: Exception) {
                DiagLog.append(context, "定时重启设置失败: ${e.javaClass.simpleName}")
            }
        }
    }
}