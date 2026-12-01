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
        if (!Guard.preciseAvailable(context) && !Guard.listenerOn(context)) {
            Notify.alert(
                context,
                "自动记账已暂停",
                "通知读取未开启，精准模式也未授权，点此前往设置。"
            )
        }
    }
}
