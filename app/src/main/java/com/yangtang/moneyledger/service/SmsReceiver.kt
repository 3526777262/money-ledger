package com.yangtang.moneyledger.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.parse.SmsParser
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val sender = msgs.firstOrNull()?.originatingAddress ?: return
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        DiagLog.append(context, "[短信] $sender: $body")
        val parsed = SmsParser.parse(sender, body)
        if (parsed == null) {
            DiagLog.append(context, "[短信] 未识别为账单短信")
            return
        }
        DiagLog.append(context, "[短信] 解析 ${parsed.bankKey} 尾号${parsed.cardTail} ${parsed.type} ${parsed.amount}")

        val pending = goAsync()
        App.repo.scope.launch {
            try {
                val candidates = App.repo.accountsByBank(parsed.bankKey)
                val account = candidates.firstOrNull {
                    it.cardTail != null && it.cardTail == parsed.cardTail
                } ?: candidates.singleOrNull()
                if (account != null) {
                    val catId = if (parsed.type == "EXPENSE") App.repo.resolveCategory(parsed.merchant) else null
                    val id = App.repo.record(
                        Txn(
                            accountId = account.id,
                            type = parsed.type,
                            amount = parsed.amount,
                            merchant = parsed.merchant,
                            categoryId = catId,
                            time = System.currentTimeMillis(),
                            source = "SMS",
                            raw = body
                        )
                    )
                    DiagLog.append(
                        context,
                        if (id != null) "[短信] 已入账 id=$id" else "[短信] 疑似重复短信，跳过"
                    )
                    if (id != null) {
                        Notify.captured(context, parsed.type, parsed.amount, parsed.merchant, catId?.let { c -> App.repo.categoryById(c)?.name })
                    }
                    if (parsed.balance != null && account.currency == "CNY") {
                        App.repo.setBalance(account.id, parsed.balance)
                    }
                } else {
                    DiagLog.append(context, "[短信] 找不到匹配的银行卡账户（银行=${parsed.bankKey} 尾号=${parsed.cardTail}），未入账")
                }
            } finally {
                pending.finish()
            }
        }
    }
}