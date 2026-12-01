package com.yangtang.moneyledger.parse

object NotificationParser {

    data class Parsed(val type: String, val amount: Double, val merchant: String, val kind: String? = null)

    private val GENERIC_WECHAT = setOf("微信支付", "微信", "WeChat", "微信团队", "微信支付收款助手")
    private val GENERIC_ALIPAY = setOf("支付宝", "支付宝通知", "Alipay", "支付宝消息", "支付宝收款")
    private val BLOCKERS = listOf("退款", "红包", "转账给你", "待支付", "需支付", "取消")
    private val EXPENSE_WORDS = Regex("""付款|支付|消费|扣款|成功""")

    private val AMOUNT_RE = Regex("""[¥￥]\s*(\d[\d,]*(?:\.\d{1,2})?)""")
    private val YUAN_RE = Regex("""(\d[\d,]*(?:\.\d{1,2})?)\s*元""")

    private fun toAmount(s: String): Double? = s.replace(",", "").toDoubleOrNull()

    private fun cleanMerchant(s: String): String =
        s.trim().trimEnd('。', '，', ',', '；', ';').take(40)

    private fun payerOf(all: String): String =
        Regex("""(?:付款方|付款人)[:：]\s*([^\s,，。]+)""").find(all)?.groupValues?.get(1)?.let { cleanMerchant(it) } ?: ""

    private fun merchantOf(all: String, title: String, generic: Set<String>): String {
        var merchant = Regex("""(?:收款方|商户|商家|收款人|商品)[:：]\s*([^\s,，。]+)""").find(all)?.groupValues?.get(1)
            ?.let { cleanMerchant(it) } ?: ""
        if (merchant.isBlank() && title.isNotBlank() && title !in generic && !title.contains("¥") && !title.contains("￥")) {
            merchant = cleanMerchant(title)
        }
        return merchant
    }

    private fun transfer(all: String, withdraw: Boolean): Parsed? {
        val m = AMOUNT_RE.find(all) ?: YUAN_RE.find(all)
        val amt = m?.groupValues?.get(1)?.let { toAmount(it) } ?: return null
        return if (withdraw) Parsed("TRANSFER", amt, "零钱提现", "WITHDRAW")
        else Parsed("TRANSFER", amt, "余额充值", "RECHARGE")
    }

    fun parseWechat(title: String, text: String): Parsed? {
        val all = "$title $text"
        if (BLOCKERS.any { all.contains(it) }) return null
        if (all.contains("提现")) return transfer(all, withdraw = true)
        if (all.contains("零钱充值")) return transfer(all, withdraw = false)
        Regex("""(?:已收款|收款成功|收到转账|二维码收款|已收钱)[^\d]{0,8}[¥￥]?\s*(\d[\d,]*(?:\.\d{1,2})?)""")
            .find(all)?.let { m ->
                val amt = toAmount(m.groupValues[1]) ?: return null
                return Parsed("INCOME", amt, payerOf(all))
            }
        Regex("""(?:已支付|支付成功|付款成功|已付款|扣款成功|消费成功|支付完成|交易成功|成功付款|付款完成)[^\d]{0,8}[¥￥]?\s*(\d[\d,]*(?:\.\d{1,2})?)""")
            .find(all)?.let { m ->
                val amt = toAmount(m.groupValues[1]) ?: return null
                return Parsed("EXPENSE", amt, merchantOf(all, title, GENERIC_WECHAT))
            }
        val fallback = AMOUNT_RE.find(all)
        if (fallback != null && EXPENSE_WORDS.containsMatchIn(all) && all.contains("成功")) {
            val amt = toAmount(fallback.groupValues[1]) ?: return null
            return Parsed("EXPENSE", amt, merchantOf(all, title, GENERIC_WECHAT))
        }
        return null
    }

    fun parseAlipay(title: String, text: String): Parsed? {
        val all = "$title $text"
        if (BLOCKERS.any { all.contains(it) }) return null
        if (all.contains("提现")) return transfer(all, withdraw = true)
        if (all.contains("充值")) return transfer(all, withdraw = false)
        Regex("""(?:成功收款|收款成功|收到一笔转账|已收款|已收钱)[^\d]{0,8}(\d[\d,]*(?:\.\d{1,2})?)\s*元?""")
            .find(all)?.let { m ->
                val amt = toAmount(m.groupValues[1]) ?: return null
                return Parsed("INCOME", amt, payerOf(all))
            }
        Regex("""(?:成功付款|付款成功|已付款|支付成功|成功支付|扣款成功|消费成功|支付完成|交易成功|付款完成)[^\d]{0,8}(\d[\d,]*(?:\.\d{1,2})?)\s*元?""")
            .find(all)?.let { m ->
                val amt = toAmount(m.groupValues[1]) ?: return null
                return Parsed("EXPENSE", amt, merchantOf(all, title, GENERIC_ALIPAY))
            }
        val fallback = AMOUNT_RE.find(all) ?: YUAN_RE.find(all)
        if (fallback != null && EXPENSE_WORDS.containsMatchIn(all) && all.contains("成功")) {
            val amt = toAmount(fallback.groupValues[1]) ?: return null
            return Parsed("EXPENSE", amt, merchantOf(all, title, GENERIC_ALIPAY))
        }
        return null
    }
}
