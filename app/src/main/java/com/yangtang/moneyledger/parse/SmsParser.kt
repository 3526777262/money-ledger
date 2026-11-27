package com.yangtang.moneyledger.parse

object SmsParser {

    data class Parsed(
        val bankKey: String,
        val type: String,
        val amount: Double,
        val cardTail: String?,
        val balance: Double?,
        val merchant: String
    )

    private val SENDERS = mapOf(
        "95555" to "CMB",
        "95588" to "ICBC",
        "95566" to "BOC",
        "95558" to "CITIC",
        "95559" to "BOCOM"
    )

    fun bankOf(sender: String): String? =
        SENDERS.entries.firstOrNull { sender.contains(it.key) }?.value

    private fun toAmount(s: String): Double? = s.replace(",", "").toDoubleOrNull()

    fun parse(sender: String, body: String): Parsed? {
        val bank = bankOf(sender) ?: return null
        if (body.contains("验证码") || body.contains("校验码") || body.contains("动态密码")) return null

        val tail = Regex("""(?:尾号|账户|账号|卡号?)[^\d]{0,6}(\d{4})""")
            .find(body)?.groupValues?.get(1)

        val expenseRe = Regex("""(消费|支出|支付|扣款|转出|汇出|取款)[^\d]{0,10}(\d[\d,]*(?:\.\d{1,2})?)\s*元""")
        val incomeRe = Regex("""(收入|存入|转入|退款|汇入|工资)[^\d]{0,10}(\d[\d,]*(?:\.\d{1,2})?)\s*元""")

        val em = expenseRe.find(body)
        val im = incomeRe.find(body)

        val type: String
        val amount: Double
        when {
            em != null && (im == null || em.range.first <= im.range.first) -> {
                amount = toAmount(em.groupValues[2]) ?: return null
                type = if (em.groupValues[1] in setOf("转出", "汇出")) "TRANSFER" else "EXPENSE"
            }
            im != null -> {
                amount = toAmount(im.groupValues[2]) ?: return null
                type = "INCOME"
            }
            else -> return null
        }

        val balance = Regex("""(?:可用余额|余额)[^\d]{0,8}(\d[\d,]*(?:\.\d{1,2})?)""")
            .find(body)?.groupValues?.get(1)?.let { toAmount(it) }

        val merchant = Regex("""(?:商户名称|商户|收款方|对方户名)[:：]?\s*([^\s,，。;；]+)""")
            .find(body)?.groupValues?.get(1)?.trim() ?: ""

        return Parsed(bank, type, amount, tail, balance, merchant.take(40))
    }
}