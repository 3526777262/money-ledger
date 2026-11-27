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
        val parsed = SmsParser.parse(sender, body) ?: return

        val pending = goAsync()
        App.repo.scope.launch {
            try {
                val candidates = App.repo.accountsByBank(parsed.bankKey)
                val account = candidates.firstOrNull {
                    it.cardTail != null && it.cardTail == parsed.cardTail
                } ?: candidates.singleOrNull()
                if (account != null) {
                    App.repo.record(
                        Txn(
                            accountId = account.id,
                            type = parsed.type,
                            amount = parsed.amount,
                            merchant = parsed.merchant,
                            time = System.currentTimeMillis(),
                            source = "SMS",
                            raw = body
                        )
                    )
                    if (parsed.balance != null && account.currency == "CNY") {
                        App.repo.setBalance(account.id, parsed.balance)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}