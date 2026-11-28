package com.yangtang.moneyledger.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.parse.NotificationParser
import kotlinx.coroutines.launch

class PaymentNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        DiagLog.append(this, "通知监听服务已连接")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg != "com.tencent.mm" && pkg != "com.eg.android.AlipayGphone") return
        val extras = sbn.notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE) ?: ""
        var text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
        // 微信消息类通知是 MessagingStyle，正文可能只在 EXTRA_MESSAGES 里
        val msgText = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.mapNotNull { (it as? Notification.MessagingStyle.Message)?.text?.toString() }
            ?.joinToString(" / ") ?: ""
        if (msgText.length > text.length) text = msgText

        val tag = if (pkg == "com.tencent.mm") "微信" else "支付宝"
        DiagLog.append(this, "[$tag] 标题=$title 内容=$text")
        if (text.isBlank() && title.isBlank()) return

        val parsed = if (pkg == "com.tencent.mm") {
            NotificationParser.parseWechat(title, text)
        } else {
            NotificationParser.parseAlipay(title, text)
        }
        if (parsed == null) {
            DiagLog.append(this, "[$tag] 未匹配到收付款金额，忽略")
            return
        }
        DiagLog.append(this, "[$tag] 解析 ${parsed.type} ${parsed.amount} 商家=${parsed.merchant}")

        val accountType = if (pkg == "com.tencent.mm") "WECHAT" else "ALIPAY"
        App.repo.scope.launch {
            val acc = App.repo.firstAccountOfType(accountType)
            if (acc == null) {
                DiagLog.append(this@PaymentNotificationListener, "[$tag] 找不到对应账户，未入账")
                return@launch
            }
            val id = App.repo.record(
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
            DiagLog.append(
                this@PaymentNotificationListener,
                if (id != null) "[$tag] 已入账 id=$id" else "[$tag] 10分钟内重复通知，跳过"
            )
        }
    }
}
