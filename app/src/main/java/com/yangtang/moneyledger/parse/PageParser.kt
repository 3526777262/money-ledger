package com.yangtang.moneyledger.parse

import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

/**
 * 从支付成功/账单详情页面的可见文本序列里提取金额、商家、支付方式。
 * 只认带触发词的页面；页面文本用完即丢，不落库。
 */
object PageParser {

    data class Parsed(
        val type: String,
        val amount: Double,
        val merchant: String,
        val payMethod: String?,
        val kind: String?,
        val channel: String,
        val time: Long
    )

    private val EXPENSE_TRIGGERS = listOf(
        "支付成功", "付款成功", "已支付", "已付款", "交易成功", "成功付款", "扣款成功", "支付完成", "转账成功"
    )
    private val INCOME_TRIGGERS = listOf(
        "收款成功", "已收款", "收到转账", "转账给你", "已到账", "二维码收款", "收款到账", "已收钱", "已存入零钱"
    )
    private val WITHDRAW_TRIGGERS = listOf("提现成功", "提现已到账", "提现完成")
    private val RECHARGE_TRIGGERS = listOf("充值成功", "充值完成", "已充值")
    private val BLOCKERS = listOf(
        "支付密码", "输入密码", "确认支付", "立即支付", "退款",
        "待付款", "待支付", "待发货", "提交订单", "立即购买", "加入购物车", "拼单"
    )

    private val AMOUNT_RE = Regex("""[-−]?\s*[¥￥]\s*(\d[\d,]*(?:\.\d{1,2})?)""")
    private val PLAIN_AMOUNT_RE = Regex("""^[-−]?\s*(\d[\d,]*\.\d{2})\s*元?$""")
    private val TAIL_RE = Regex("""\((\d{4})\)|尾号\s*(\d{4})""")
    private val TIME_LIKE_RE = Regex("""\d{1,2}月\d{1,2}日|\d{2}:\d{2}|单号|\d{15,}""")

    private val MERCHANT_LABELS = listOf(
        "收款方", "商户全称", "商户", "商家", "付款给", "付款对象", "对方", "商品名称", "商品", "收款账户", "对方账户", "转账给"
    )
    private val PAYER_LABELS = listOf("付款方", "付款人", "付款账户", "转账方")
    private val PAY_LABELS = listOf("支付方式", "付款方式", "支付渠道", "支付账户", "付款账户", "扣款方式")
    private val DEST_LABELS = listOf("到账账户", "到账银行卡", "提现至", "提现到", "到账", "收款银行卡")
    private val TIME_LABELS = listOf("支付时间", "交易时间", "转账时间", "付款时间", "收款时间", "创建时间")

    private val GENERIC = setOf(
        "微信支付", "支付宝", "微信", "WeChat", "支付成功", "付款成功", "账单详情", "当前状态", "支付方式",
        "支付时间", "交易单号", "商户单号", "订单号", "返回", "完成", "查看详情", "详情", "钱包", "零钱",
        "已支付", "已收钱", "已存入零钱", "已存入零钱通", "交易成功", "成功付款", "收款成功", "提现成功",
        "充值成功", "转账成功", "收款", "付款", "支付", "转账", "全部", "查看账单", "返回微信", "返回首页",
        "知道了", "已完成", "交易详情", "转账详情", "账单", "收钱", "付款成功，", "已转入零钱"
    )
    private val ALL_LABELS = MERCHANT_LABELS + PAYER_LABELS + PAY_LABELS + DEST_LABELS + TIME_LABELS

    private fun toAmount(s: String): Double? = s.replace(",", "").toDoubleOrNull()

    private fun isValue(s: String): Boolean =
        s.isNotBlank() && s !in GENERIC && s !in ALL_LABELS && s.length <= 40 &&
            !TIME_LIKE_RE.containsMatchIn(s) && AMOUNT_RE.find(s) == null && !PLAIN_AMOUNT_RE.matches(s)

    private fun looksLikePayMethod(s: String): Boolean =
        s.contains("零钱") || s.contains("余额") || s.contains("花呗") || s.contains("信用卡") ||
            s.contains("银行") || TAIL_RE.containsMatchIn(s)

    /** 标签后面紧跟的值；标签自身带值（"收款方:美团"）也可以。 */
    private fun valueAfter(texts: List<String>, labels: List<String>, accept: (String) -> Boolean = ::isValue): String? {
        for (i in texts.indices) {
            val t = texts[i]
            for (l in labels) {
                if (t.startsWith(l) && t.length > l.length && (t[l.length] == ':' || t[l.length] == '：')) {
                    val v = t.substring(l.length + 1).trim()
                    if (v.isNotBlank()) return v
                }
                if (t == l) {
                    val next = texts.getOrNull(i + 1) ?: continue
                    if (accept(next)) return next.trim()
                }
            }
        }
        return null
    }

    private fun fallbackName(texts: List<String>, amountIdx: Int): String {
        if (amountIdx > 0) {
            val prev = texts[amountIdx - 1]
            if (isValue(prev) && !looksLikePayMethod(prev)) return prev.trim()
        }
        return texts.firstOrNull { isValue(it) && it.length in 2..30 && !looksLikePayMethod(it) }?.trim() ?: ""
    }

    private fun findAmount(texts: List<String>): Pair<Double, Int>? {
        texts.forEachIndexed { i, t ->
            AMOUNT_RE.find(t)?.let { m -> toAmount(m.groupValues[1])?.let { return abs(it) to i } }
        }
        texts.forEachIndexed { i, t ->
            if (PLAIN_AMOUNT_RE.matches(t)) toAmount(t.replace("元", "").replace("−", "-").replace(" ", ""))
                ?.let { return abs(it) to i }
        }
        return null
    }

    private fun pageTime(texts: List<String>, now: Long): Long? {
        val raw = valueAfter(texts, TIME_LABELS) { it.isNotBlank() } ?: return null
        val s = raw.trim()
        val fmts = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy年M月d日 HH:mm", "yyyy年M月d日 HH:mm:ss")
        for (f in fmts) {
            val d = try { SimpleDateFormat(f, Locale.CHINESE).parse(s) } catch (_: Exception) { null }
            if (d != null && d.time <= now + 60_000) return d.time
        }
        return null
    }

    fun parse(texts: List<String>, pkg: String, now: Long = System.currentTimeMillis()): Parsed? {
        val channel = if (pkg == "com.tencent.mm") "WECHAT" else "ALIPAY"
        val joined = texts.joinToString(" ")
        if (BLOCKERS.any { it in joined }) return null
        val found = findAmount(texts) ?: return null
        val amount = found.first
        val amountIdx = found.second

        val isWithdraw = WITHDRAW_TRIGGERS.any { it in joined }
        val isRecharge = RECHARGE_TRIGGERS.any { it in joined }
        val isIncome = INCOME_TRIGGERS.any { it in joined }
        val isExpense = EXPENSE_TRIGGERS.any { it in joined }
        if (!isWithdraw && !isRecharge && !isIncome && !isExpense) return null
        // 触发词可能来自商家名等无关文本（如「0转账成功」），须另有支付页结构佐证
        val hasPayStructure = PAY_LABELS.any { it in joined } || MERCHANT_LABELS.any { it in joined } ||
            DEST_LABELS.any { it in joined } || "微信支付" in joined || "支付宝" in joined ||
            "零钱" in joined || "余额" in joined
        if (!hasPayStructure) return null

        val time = pageTime(texts, now)
        // 用户在翻看历史账单详情，不是刚发生的支付
        if (time != null && now - time > 10 * 60_000L) return null

        val payMethod = valueAfter(texts, PAY_LABELS) ?: texts.firstOrNull { looksLikePayMethod(it) }

        if (isWithdraw) {
            val dest = valueAfter(texts, DEST_LABELS) ?: payMethod
            return Parsed("TRANSFER", amount, "", dest, "WITHDRAW", channel, time ?: now)
        }
        if (isRecharge) {
            return Parsed("TRANSFER", amount, "", payMethod, "RECHARGE", channel, time ?: now)
        }
        if (isIncome) {
            val payer = valueAfter(texts, PAYER_LABELS) ?: valueAfter(texts, listOf("对方")) ?: fallbackName(texts, amountIdx)
            return Parsed("INCOME", amount, payer, payMethod, null, channel, time ?: now)
        }
        val merchant = valueAfter(texts, MERCHANT_LABELS) ?: fallbackName(texts, amountIdx)
        return Parsed("EXPENSE", amount, merchant, payMethod, null, channel, time ?: now)
    }
}