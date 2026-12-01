package com.yangtang.moneyledger.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Guard.enabled(context)) return
        DiagLog.append(context, "定时触发：重新拉起守护服务")
        GuardService.start(context)
    }
}
