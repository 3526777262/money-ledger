package com.yangtang.moneyledger.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        DiagLog.append(context, "收到 ${action.substringAfterLast('.')}")
        Guard.selfHeal(context)
        if (!Guard.accessibilityOn(context) && !Guard.listenerOn(context)) {
            Notify.alert(
                context,
                "自动记账已暂停",
                "通知读取和无障碍读取都未开启，点此前往设置开启。"
            )
        }
    }
}
