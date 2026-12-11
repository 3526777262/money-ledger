package com.yangtang.moneyledger.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.backup.WeChatBill
import com.yangtang.moneyledger.data.PKG_ALIPAY
import com.yangtang.moneyledger.data.PKG_WECHAT
import com.yangtang.moneyledger.data.Routing
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.parse.NotificationParser
import kotlinx.coroutines.launch

class PaymentNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        Guard.listenerConnected.value = true
        DiagLog.append(this, "通知监听服务已连接")
    }

    override fun onListenerDisconnected() {
        Guard.listenerConnected.value = false
        DiagLog.append(this, "通知监听服务已断开")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg != PKG_WECHAT && pkg != PKG_ALIPAY) return
        val extras = sbn.notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE) ?: ""
        var text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
        // 微信消息类通知是 MessagingStyle，正文可能只在 EXTRA_MESSAGES 里
        val msgText = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.mapNotNull { (it as? Notification.MessagingStyle.Message)?.text?.toString() }
            ?.joinToString(" / ") ?: ""
        if (msgText.length > text.length) text = msgText

        val tag = if (pkg == PKG_WECHAT) "微信" else "支付宝"
        DiagLog.append(this, "[$tag] 标题=$title 内容=$text")
        if (text.isBlank() && title.isBlank()) return

        // 只认支付服务号通知；聊天消息/公众号推送里提到「支付成功+金额」不算付款
        val isPaymentSender = title.contains("微信支付") || title.contains("支付宝") ||
            title.contains("收款助手") || title.contains("收钱码") ||
            title.contains("支付成功") || title.contains("付款成功") ||
            title.contains("收款成功") || title.contains("扣款成功")
        if (!isPaymentSender) {
            DiagLog.append(this, "[$tag] 非支付服务号通知，忽略")
            return
        }

        if (pkg == PKG_WECHAT) {
            Regex("""解压密码[^\d]{0,8}(\d{4,8})""").find("$title $text")?.let {
                WeChatBill.savePassword(it.groupValues[1])
                DiagLog.append(this, "[微信] 已捕获账单解压密码，导入时自动填入")
            }
        }

        val parsed = if (pkg == PKG_WECHAT) {
            NotificationParser.parseWechat(title, text)
        } else {
            NotificationParser.parseAlipay(title, text)
        }
        if (parsed == null) {
            DiagLog.append(this, "[$tag] 未匹配到收付款金额，忽略")
            return
        }
        DiagLog.append(this, "[$tag] 解析 ${parsed.type} ${parsed.amount} 商家=${parsed.merchant}")

        val channel = if (pkg == PKG_WECHAT) "WECHAT" else "ALIPAY"
        App.repo.scope.launch {
            val repo = App.repo
            val route = Routing.resolve(payMethod = null, channel = channel, kind = parsed.kind)
            val acc = route.accountId?.let { repo.accountById(it) }
            if (acc == null) {
                DiagLog.append(this@PaymentNotificationListener, "[$tag] 找不到对应账户，未入账")
                return@launch
            }
            val catId = if (parsed.type == "EXPENSE") repo.resolveCategory(parsed.merchant) else null
            val id = repo.record(
                Txn(
                    accountId = acc.id,
                    type = parsed.type,
                    amount = parsed.amount,
                    merchant = parsed.merchant,
                    categoryId = catId,
                    time = System.currentTimeMillis(),
                    source = "NOTIFY",
                    raw = "NOTIFY|$title|$text",
                    toAccountId = route.toAccountId
                )
            )
            if (id == null) {
                DiagLog.append(this@PaymentNotificationListener, "[$tag] 疑似重复，跳过")
                return@launch
            }
            val catName = catId?.let { repo.categoryById(it)?.name }
            DiagLog.append(this@PaymentNotificationListener, "[$tag] 已入账 id=$id${if (catName != null) " [$catName]" else ""}")
            Notify.captured(this@PaymentNotificationListener, parsed.type, parsed.amount, parsed.merchant, catName)
        }
    }
}
