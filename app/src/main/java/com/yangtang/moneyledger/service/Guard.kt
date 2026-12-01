package com.yangtang.moneyledger.service

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow

object Guard {
    const val PREF_ENABLED = "guard_enabled"
    private const val PERM_SECURE_SETTINGS = "android.permission.WRITE_SECURE_SETTINGS"
    private const val ENABLED_ACCESSIBILITY_SERVICES = "enabled_accessibility_services"

    val listenerConnected = MutableStateFlow(false)
    val accessibilityConnected = MutableStateFlow(false)
    /** 守护服务按前台应用决定的无障碍意图：只有微信 / 支付宝在前台时为 true。 */
    val accessibilityWanted = MutableStateFlow(false)
    /** 精准模式已授权却拉不起无障碍（被系统限制），首页红字提示用。 */
    val preciseBroken = MutableStateFlow(false)
    val usageAccess = MutableStateFlow(false)
    val secureSettings = MutableStateFlow(false)
    val preciseGranted = MutableStateFlow(false)
    val listenerEnabled = MutableStateFlow(false)
    val smsGranted = MutableStateFlow(false)
    val notificationsGranted = MutableStateFlow(false)
    val batteryOk = MutableStateFlow(false)
    val serviceRunning = MutableStateFlow(false)

    private var lastHealAt = 0L
    private val visibleApps = HashMap<String, Boolean>()

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences("money-ledger", Context.MODE_PRIVATE)
            .getBoolean(PREF_ENABLED, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences("money-ledger", Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, on).apply()
        if (on) {
            GuardService.start(context)
        } else {
            accessibilityWanted.value = false
            if (preciseAvailable(context)) setAccessibility(context, false)
            GuardService.stop(context)
        }
    }

    fun refresh(context: Context) {
        listenerEnabled.value = listenerOn(context)
        usageAccess.value = usageAccessGranted(context)
        secureSettings.value = secureSettingsGranted(context)
        preciseGranted.value = usageAccess.value && secureSettings.value
        if (!preciseGranted.value) preciseBroken.value = false
        smsGranted.value = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
        notificationsGranted.value = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        batteryOk.value = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }

    /** 精准模式 = 使用情况访问 + 修改系统设置，两者齐了才能自己按需开关无障碍。 */
    fun preciseAvailable(context: Context): Boolean =
        usageAccessGranted(context) && secureSettingsGranted(context)

    fun usageAccessGranted(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.PACKAGE_USAGE_STATS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun secureSettingsGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERM_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun listenerOn(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** 只增删自己这一项，用户开着的其他无障碍服务原样保留。 */
    fun setAccessibility(context: Context, on: Boolean) {
        val cr = context.contentResolver
        val me = ComponentName(context, PaymentAccessibilityService::class.java).flattenToString()
        val list = Settings.Secure.getString(cr, ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').filter { it.isNotBlank() }.toMutableList()
        if (list.contains(me) == on) return
        if (on) list.add(0, me) else list.remove(me)
        Settings.Secure.putString(cr, ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
        Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, if (list.isEmpty()) 0 else 1)
    }

    /** 最近 5 秒内最后一个进入前台、且在桌面上有图标的应用；系统弹窗、输入法、指纹框不算「离开」。 */
    @Suppress("DEPRECATION")
    fun foregroundApp(context: Context): String? {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val now = System.currentTimeMillis()
        val events = try { usm.queryEvents(now - 5_000, now) } catch (_: Exception) { return null }
        val resumed = if (Build.VERSION.SDK_INT >= 29) UsageEvents.Event.ACTIVITY_RESUMED else UsageEvents.Event.MOVE_TO_FOREGROUND
        var last: String? = null
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType != resumed) continue
            val pkg = e.packageName?.toString() ?: continue
            if (!isUserVisible(context, pkg)) continue
            last = pkg
        }
        return last
    }

    private fun isUserVisible(context: Context, pkg: String): Boolean = visibleApps.getOrPut(pkg) {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg)
        try {
            pm.queryIntentActivities(launcher, 0).isNotEmpty() || pm.queryIntentActivities(home, 0).isNotEmpty()
        } catch (_: Exception) {
            false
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
