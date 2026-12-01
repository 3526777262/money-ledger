package com.yangtang.moneyledger.service

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow

object Guard {
    const val PREF_ENABLED = "guard_enabled"
    const val PREF_ACCESS_EVER = "access_ever_connected"

    val listenerConnected = MutableStateFlow(false)
    val accessibilityConnected = MutableStateFlow(false)
    val serviceRunning = MutableStateFlow(false)
    val listenerEnabled = MutableStateFlow(false)
    val accessibilityEnabled = MutableStateFlow(false)
    val smsGranted = MutableStateFlow(false)
    val notificationsGranted = MutableStateFlow(false)
    val batteryOk = MutableStateFlow(false)

    private var lastHealAt = 0L

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences("money-ledger", Context.MODE_PRIVATE)
            .getBoolean(PREF_ENABLED, true)

    /** 无障碍服务是否曾经连接成功过；用来区分「从没开过」和「开了又被系统关掉」。 */
    fun accessEverConnected(context: Context): Boolean =
        context.getSharedPreferences("money-ledger", Context.MODE_PRIVATE)
            .getBoolean(PREF_ACCESS_EVER, false)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences("money-ledger", Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, on).apply()
        if (on) GuardService.start(context) else GuardService.stop(context)
    }

    fun refresh(context: Context) {
        listenerEnabled.value = listenerOn(context)
        accessibilityEnabled.value = accessibilityOn(context)
        smsGranted.value = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
        notificationsGranted.value = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        batteryOk.value = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }

    fun listenerOn(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun accessibilityOn(context: Context): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        val expected = ComponentName(context, PaymentAccessibilityService::class.java)
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any { info ->
            val si = info.resolveInfo?.serviceInfo
            if (si != null && ComponentName(si.packageName, si.name) == expected) return@any true
            val byId = ComponentName.unflattenFromString(info.id.toString())
            byId == expected
        }
    }

    /** 通知监听已授权但未连接时，重新绑定组件；并按开关拉起守护服务。 */
    fun selfHeal(context: Context) {
        refresh(context)
        val now = System.currentTimeMillis()
        if (now - lastHealAt < 30_000) return
        lastHealAt = now
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (listenerOn(context) && !listenerConnected.value) {
                    val pm = context.packageManager
                    val cn = ComponentName(context, PaymentNotificationListener::class.java)
                    pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                    pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
                    DiagLog.append(context, "自愈: 通知监听未连接，已重新绑定")
                }
            } catch (e: Exception) {
                DiagLog.append(context, "自愈失败: ${e.message}")
            }
            if (enabled(context)) GuardService.start(context)
        }, 3_000)
    }
}
