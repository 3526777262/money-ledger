package com.yangtang.moneyledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.data.Rates
import com.yangtang.moneyledger.data.Txn

fun txnAmountText(t: Txn): String {
    val sign = when (t.type) { "EXPENSE" -> "-"; "INCOME" -> "+"; else -> "" }
    return "$sign${fmtAmount(t.amount, t.currency)}"
}

fun txnAmountColor(t: Txn): Color = when (t.type) {
    "INCOME" -> Lcd
    "TRANSFER" -> Muted
    else -> Graphite
}

/**
 * 流水行：左圆形头像（商家首字，分类色）+ 商家 + 「分类 · 账户 · 时间」+ 右侧金额。
 */
@Composable
fun TxnRow(
    t: Txn,
    accountName: String?,
    toAccountName: String?,
    categoryName: String?,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pending = t.isPending()
    Rates.fx.collectAsState()
    Rates.coin.collectAsState()
    val subtitle = when (t.type) {
        "TRANSFER" -> listOfNotNull(
            "转账",
            accountName ?: "已删除账户",
            toAccountName?.let { "→ $it" } ?: if (t.needsReview) "→ 待补全转入账户" else null,
            fmtTime(t.time)
        )
        else -> listOfNotNull(categoryName ?: "未分类", accountName ?: "已删除账户", fmtTime(t.time))
    }.joinToString(" · ")

    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp).background(color.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(t.avatarChar(), color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                t.displayName(),
                fontWeight = FontWeight.SemiBold,
                color = if (pending) Danger else Graphite,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(subtitle, fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(txnAmountText(t), fontWeight = FontWeight.SemiBold, color = txnAmountColor(t), style = NumStyle)
            if (t.currency != "CNY") {
                Rates.cnyOf(t.amount, t.currency)?.let {
                    Text("≈¥${fmtMoney(it)}", fontSize = 10.sp, color = Muted, style = NumStyle)
                }
            }
        }
    }
}
