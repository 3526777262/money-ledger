package com.yangtang.moneyledger.data

import com.yangtang.moneyledger.App

object Routing {
    data class Route(val accountId: Long?, val toAccountId: Long?)

    fun tailOf(s: String?): String? = s?.let {
        Regex("""\((\d{4})\)""").find(it)?.groupValues?.get(1)
            ?: Regex("""尾号\s*(\d{4})""").find(it)?.groupValues?.get(1)
    }

    suspend fun defaultAccount(type: String): Account? {
        val saved = App.prefs.getLong("default_${type.lowercase()}_account", 0L)
        val all = App.repo.allAccountsOnce().filter { !it.archived }
        return all.firstOrNull { it.id == saved } ?: all.firstOrNull { it.type == type }
    }

    suspend fun bankByTail(tail: String?): Account? {
        if (tail == null) return null
        return App.repo.allAccountsOnce().firstOrNull {
            !it.archived && it.type == "BANK" && it.cardTail == tail
        }
    }

    /**
     * channel: WECHAT / ALIPAY；kind: WITHDRAW（零钱→银行卡）/ RECHARGE（银行卡→零钱）/ null。
     * strict=true 时，尾号匹配不到银行卡就不路由（导入用）。
     */
    suspend fun resolve(payMethod: String?, channel: String, kind: String? = null, strict: Boolean = false): Route {
        val tail = tailOf(payMethod)
        val bank = bankByTail(tail)
        val channelAcc = defaultAccount(channel)
        if (kind == "WITHDRAW") return Route(channelAcc?.id, bank?.id)
        if (kind == "RECHARGE") return if (bank == null) Route(null, null) else Route(bank.id, channelAcc?.id)
        val pm = payMethod ?: ""
        val acc = when {
            pm.contains("零钱") -> defaultAccount("WECHAT")
            pm.contains("余额") || pm.contains("花呗") || (pm.contains("信用卡") && channel == "ALIPAY") ->
                defaultAccount("ALIPAY")
            bank != null -> bank
            tail != null && strict -> null
            else -> channelAcc
        }
        return Route(acc?.id, null)
    }
}