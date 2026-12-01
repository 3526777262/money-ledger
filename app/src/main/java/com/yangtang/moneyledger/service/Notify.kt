package com.yangtang.moneyledger.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.yangtang.moneyledger.MainActivity
import com.yangtang.moneyledger.R
import com.yangtang.moneyledger.ui.fmtMoney
import com.yangtang.moneyledger.ui.typeName

object Notify {
    const val CH_GUARD = "guard_quiet"
    const val CH_GUARD_OLD = "guard"
    const val CH_CAPTURE = "capture"
    const val CH_ALERT = "alert"
    const val ID_GUARD = 1
    const val ID_ALERT = 2

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.deleteNotificationChannel(CH_GUARD_OLD)
        nm.createNotificationChannel(
            NotificationChannel(CH_GUARD, "后台守护", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_CAPTURE, "自动记账反馈", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "需要处理", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    fun guard(context: Context): Notification =
        NotificationCompat.Builder(context, CH_GUARD)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("资金账本守护运行中")
            .setContentText("微信 / 支付宝 / 短信自动记账已就绪，点此查看状态")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context, "settings"))
            .build()

    @SuppressLint("MissingPermission")
    fun captured(context: Context, type: String, amount: Double, merchant: String, category: String?) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val detail = listOf(typeName(type), merchant.ifBlank { "未识别商户" }, category ?: "")
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        val n = NotificationCompat.Builder(context, CH_CAPTURE)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("已记 ¥${fmtMoney(amount)}")
            .setContentText(detail)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, "txns"))
            .build()
        val id = 1000 + (System.currentTimeMillis() % 100_000).toInt()
        NotificationManagerCompat.from(context).notify(id, n)
    }

    @SuppressLint("MissingPermission")
    fun alert(context: Context, title: String, text: String) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(context, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, "settings"))
            .build()
        NotificationManagerCompat.from(context).notify(ID_ALERT, n)
    }

    private fun openApp(context: Context, tab: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("tab", tab)
        }
        return PendingIntent.getActivity(
            context, tab.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
