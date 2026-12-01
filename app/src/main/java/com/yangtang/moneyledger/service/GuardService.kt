package com.yangtang.moneyledger.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class GuardService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Guard.serviceRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val n = Notify.guard(this)
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(this, Notify.ID_GUARD, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notify.ID_GUARD, n)
            }
        } catch (e: Exception) {
            DiagLog.append(this, "守护服务无法进入前台: ${e.javaClass.simpleName}")
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        Guard.serviceRunning.value = false
        super.onDestroy()
    }

    companion object {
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
    }
}
