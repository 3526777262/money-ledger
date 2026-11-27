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
import androidx.compose.ui.unit.dp
import com.yangtang.moneyledger.data.Account
import com.yangtang.moneyledger.data.BANKS
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun fmtMoney(v: Double): String = DecimalFormat("#,##0.00").format(v)

fun fmtTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

fun fmtDay(millis: Long): String =
    SimpleDateFormat("M月d日 EEEE", Locale.CHINESE).format(Date(millis))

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