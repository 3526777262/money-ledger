package com.yangtang.moneyledger.parse

object NotificationParser {

    data class Parsed(val type: String, val amount: Double, val merchant: String)

    private val GENERIC_WECHAT = setOf("微信支付", "微信", "WeChat", "微信团队")
    private val GENERIC_ALIPAY = setOf("支付宝", "支付宝通知", "Alipay", "支付宝消息")

    private fun toAmount(s: String): Double? = s.replace(",", "").toDoubleOrNull()

    private fun cleanMerchant(s: String): String =
        s.trim().trimEnd('。', '，', ',', '；', ';').take(40)

    fun parseWechat(title: String, text: String): Parsed? {
        val all = "$title $text"
        if (all.contains("提现") || all.contains("零钱充值")) {
            val m = Regex("""[¥￥]\s*(\d[\d,]*(?:\.\d{1,2})?)""").find(all)
                ?: Regex("""(\d[\d,]*(?:\.\d{1,2})?)\s*元""").find(all)
            val amt = m?.groupValues?.get(1)?.let { toAmount(it) } ?: return null
            val kind = if (all.contains("提现")) "零钱提现" else "零钱充值"
            return Parsed("TRANSFER", amt, kind)
        }
        Regex("""(?:已收款|收款成功|收到转账|二维码收款)[^\d]{0,8}[¥￥]?\s*(\d[\d,]*(?:\.\d{1,2})?)""")
            .find(all)?.let { m ->
                val amt = toAmount(m.groupValues[1]) ?: return null
                val payer = Regex("""付款方[:：]\s*([^\s,，。]+)""").find(all)?.groupValues?.get(1) ?: ""
                return Parsed("INCOME", amt, cleanMerchant(payer))
            }
        Regex("""(?:已支付|支付成功|付款成功|已付款)[^\d]{0,8}[¥￥]?\s*(\d[\d,]*(?:\.\d{1,2})?)""")
            .find(all)?.let { m ->
                val amt = toAmount(m.groupValues[1]) ?: return null
                var merchant = Regex("""收款方[:：]\s*([^\s,，。]+)""").find(all)?.groupValues?.get(1) ?: ""
                if (merchant.isBlank() && title.isNotBlank() && title !in GENERIC_WECHAT) {
                    merchant = title
                }
                return Parsed("EXPENSE", amt, cleanMerchant(merchant))
            }
        return null
    }

    fun parseAlipay(title: String, text: String): Parsed? {
        val all = "$title $text"
        if (all.contains("提现") || all.contains("余额充值")) {
            val m = Regex("""(\d[\d,]*(?:\.\d{1,2})?)\s*元""").find(all)
            val amt = m?.groupValues?.get(1)?.let { toAmount(it) } ?: return null
            return Parsed("TRANSFER", amt, if (all.contains("提现")) "余额提现" else "余额充值")
        }
        Regex("""(?:成功收款|收款成功|收到一笔转账|已收款)[^\d]{0,8}(\d[\d,]*(?:\.\d{1,2})?)\s*元?""")
            .find(all)?.let { m ->
                val amt = toAmount(m.groupValues[1]) ?: return null
                val payer = Regex("""付款方[:：]\s*([^\s,，。]+)""").find(all)?.groupValues?.get(1) ?: ""
                return Parsed("INCOME", amt, cleanMerchant(payer))
            }
        Regex("""(?:成功付款|付款成功|已付款|支付成功|成功支付)[^\d]{0,8}(\d[\d,]*(?:\.\d{1,2})?)\s*元?""")
            .find(all)?.let { m ->
                val amt = toAmount(m.groupValues[1]) ?: return null
                var merchant = Regex("""收款方[:：]\s*([^\s,，。]+)""").find(all)?.groupValues?.get(1) ?: ""
                if (merchant.isBlank() && title.isNotBlank() && title !in GENERIC_ALIPAY) {
                    merchant = title
                }
                return Parsed("EXPENSE", amt, cleanMerchant(merchant))
            }
        return null
    }
}