package com.yangtang.moneyledger.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.parse.NotificationParser
import kotlinx.coroutines.launch

class PaymentNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg != "com.tencent.mm" && pkg != "com.eg.android.AlipayGphone") return
        val extras = sbn.notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE) ?: ""
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
        if (text.isBlank() && title.isBlank()) return

        val parsed = if (pkg == "com.tencent.mm") {
            NotificationParser.parseWechat(title, text)
        } else {
            NotificationParser.parseAlipay(title, text)
        } ?: return

        val accountType = if (pkg == "com.tencent.mm") "WECHAT" else "ALIPAY"
        App.repo.scope.launch {
            val acc = App.repo.firstAccountOfType(accountType) ?: return@launch
            App.repo.record(
                Txn(
                    accountId = acc.id,
                    type = parsed.type,
                    amount = parsed.amount,
                    merchant = parsed.merchant,
                    time = System.currentTimeMillis(),
                    source = "NOTIFY",
                    raw = "$title|$text"
                )
            )
        }
    }
}