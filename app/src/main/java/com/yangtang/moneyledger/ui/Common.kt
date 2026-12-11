package com.yangtang.moneyledger.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.yangtang.moneyledger.data.Account
import com.yangtang.moneyledger.data.BANKS
import com.yangtang.moneyledger.data.COIN_SYMBOLS
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.data.currencySymbol
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun fmtMoney(v: Double): String = DecimalFormat("#,##0.00").format(v)

/** 按币种格式化金额：法币用符号，虚拟币保留 8 位小数并带代码。 */
fun fmtAmount(amount: Double, currency: String): String {
    val sym = currencySymbol(currency)
    return when {
        sym.isNotEmpty() -> "$sym${fmtMoney(amount)}"
        currency in COIN_SYMBOLS -> "${DecimalFormat("#,##0.########").format(amount)} $currency"
        else -> "${fmtMoney(amount)} $currency"
    }
}

private val CURRENCY_LABELS = mapOf(
    "CNY" to "CNY 人民币", "USD" to "USD 美元", "JPY" to "JPY 日元", "EUR" to "EUR 欧元",
    "HKD" to "HKD 港币", "GBP" to "GBP 英镑", "AUD" to "AUD 澳元", "CAD" to "CAD 加元",
    "SGD" to "SGD 新加坡元", "KRW" to "KRW 韩元"
)

fun currencyLabel(c: String): String = CURRENCY_LABELS[c] ?: c

fun sourceName(source: String): String = when (source) {
    "NOTIFY" -> "支付通知"
    "SMS" -> "银行短信"
    "SHOT" -> "截图识别"
    "MANUAL" -> "手动记账"
    "IMPORT" -> "账单导入"
    else -> source
}

fun fmtTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

fun fmtDay(millis: Long): String =
    SimpleDateFormat("M月d日 EEEE", Locale.CHINESE).format(Date(millis))

fun fmtMonth(millis: Long): String =
    SimpleDateFormat("M月", Locale.CHINESE).format(Date(millis))

/** day / week（周一起）/ month / year 的 0 点。 */
fun periodStart(kind: String, now: Long = System.currentTimeMillis()): Long {
    val cal = Calendar.getInstance()
    cal.firstDayOfWeek = Calendar.MONDAY
    cal.timeInMillis = now
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    when (kind) {
        "week" -> cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        "month" -> cal.set(Calendar.DAY_OF_MONTH, 1)
        "year" -> cal.set(Calendar.DAY_OF_YEAR, 1)
    }
    return cal.timeInMillis
}

/** 截止到 now 所在月、往前共 count 个月的 1 号 0 点，升序。 */
fun monthStarts(now: Long, count: Int): List<Long> {
    val cal = Calendar.getInstance()
    cal.timeInMillis = now
    cal.set(Calendar.DAY_OF_MONTH, 1)
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    cal.add(Calendar.MONTH, -(count - 1))
    return List(count) {
        val ms = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        ms
    }
}

fun nextMonthStart(monthStart: Long): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = monthStart
    cal.add(Calendar.MONTH, 1)
    return cal.timeInMillis
}

/** 等宽数字：金额列对齐用。 */
val NumStyle = TextStyle(fontFeatureSettings = "tnum")

/** 待补全：商家为空的支出 / 缺转入账户的转账 / 未分类的支出。 */
fun Txn.isPending(): Boolean = needsReview || (type == "EXPENSE" && categoryId == null)

fun Txn.displayName(): String = merchant.ifBlank {
    when (type) { "EXPENSE" -> "待补全商家"; "TRANSFER" -> "转账"; else -> "收入" }
}

fun Txn.avatarChar(): String {
    val m = merchant.trim()
    return if (m.isEmpty()) typeName(type).take(1) else m.take(1)
}

fun typeName(type: String): String = when (type) {
    "EXPENSE" -> "支出"
    "INCOME" -> "收入"
    "TRANSFER" -> "转账"
    else -> type
}

fun accountTypeLabel(acc: Account): String {
    val base = when (acc.type) {
        "BANK" -> BANKS[acc.bankKey] ?: "银行卡"
        "WECHAT" -> "微信"
        "ALIPAY" -> "支付宝"
        "CASH" -> "现金"
        "CRYPTO" -> "虚拟币"
        else -> acc.type
    }
    return if (acc.type == "BANK" && !acc.cardTail.isNullOrBlank()) "$base · 尾号${acc.cardTail}" else base
}

val PIE_COLORS = listOf(
    Color(0xFF0E9E96), Color(0xFF23282D), Color(0xFF17C3B9), Color(0xFF5B8DEF),
    Color(0xFFE0A458), Color(0xFF8E7CC3), Color(0xFFC0504D), Color(0xFF6BBF59),
    Color(0xFF9AA5B1), Color(0xFFD98CB3)
)

@Composable
fun PickerDialog(title: String, options: List<String>, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                options.forEachIndexed { i, s ->
                    TextButton(onClick = { onPick(i) }, modifier = Modifier.fillMaxWidth()) {
                        Text(s, Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}