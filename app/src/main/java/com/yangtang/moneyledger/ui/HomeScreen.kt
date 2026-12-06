package com.yangtang.moneyledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.Rates
import com.yangtang.moneyledger.data.Txn
import kotlinx.coroutines.launch

/** 总览首页：总资产 + 本月/今日/待补全 + （仅异常时的）守护提示 + 最近流水 + 账户入口。 */
@Composable
fun HomeScreen(
    onOpenPending: () -> Unit,
    onOpenAll: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val repo = App.repo
    val scope = rememberCoroutineScope()
    val accounts by repo.accounts.collectAsState(initial = emptyList())
    val categories by repo.categories.collectAsState(initial = emptyList())
    val recent by repo.recentTxns(5).collectAsState(initial = emptyList())
    val pending by repo.pendingCount.collectAsState(initial = 0)
    Rates.fx.collectAsState()
    Rates.coin.collectAsState()
    val lastUpdated by Rates.lastUpdated.collectAsState()
    val refreshing by Rates.refreshing.collectAsState()
    var editing by remember { mutableStateOf<Txn?>(null) }

    val now = System.currentTimeMillis()
    val monthStart = periodStart("month", now)
    val monthTxns by remember(monthStart) { repo.txnsBetween(monthStart, Long.MAX_VALUE) }
        .collectAsState(initial = emptyList())
    val todayStart = periodStart("day", now)

    val total = accounts.sumOf { Rates.cnyValue(it) ?: 0.0 }
    val missing = accounts.count { Rates.cnyValue(it) == null }
    val monthExpense = monthTxns.filter { it.type == "EXPENSE" }.sumOf { Rates.cnyOf(it.amount, it.currency) ?: 0.0 }
    val todayExpense = monthTxns.filter { it.type == "EXPENSE" && it.time >= todayStart }.sumOf { Rates.cnyOf(it.amount, it.currency) ?: 0.0 }
    val accMap = accounts.associateBy { it.id }
    val catMap = categories.associateBy { it.id }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(20.dp)) {
                Text("总资产（折合人民币）", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text("¥ ${fmtMoney(total)}", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Graphite, style = NumStyle)
                if (missing > 0) {
                    Text("$missing 个账户缺汇率，未计入", color = Danger, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (lastUpdated > 0L) "汇率/币价更新于 ${fmtTime(lastUpdated)}" else "汇率尚未获取",
                        fontSize = 12.sp, color = Muted
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { scope.launch { Rates.refresh(App.prefs) } }, enabled = !refreshing) {
                        Text(if (refreshing) "更新中…" else "刷新")
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Kpi("本月支出", "¥${fmtMoney(monthExpense)}", Graphite, Modifier.weight(1f))
                Divider()
                Kpi("今日支出", "¥${fmtMoney(todayExpense)}", Graphite, Modifier.weight(1f))
                Divider()
                Column(
                    Modifier.weight(1f).clickable(onClick = onOpenPending),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("待补全", fontSize = 12.sp, color = Muted)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (pending > 0) "$pending 笔" else "无",
                        fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = if (pending > 0) Danger else Graphite, style = NumStyle
                    )
                }
            }
        }

        GuardStatusCard(onClick = onOpenSettings)

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("最近流水", fontWeight = FontWeight.SemiBold, color = Graphite, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenAll) { Text("查看全部", color = Lcd) }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                if (recent.isEmpty()) {
                    Text(
                        "还没有流水。开启权限后支付会自动记录，也可点右下角记一笔。",
                        color = Muted, fontSize = 13.sp, modifier = Modifier.padding(16.dp)
                    )
                }
                recent.forEachIndexed { i, t ->
                    TxnRow(
                        t, accMap[t.accountId]?.name, t.toAccountId?.let { accMap[it] }?.name,
                        t.categoryId?.let { catMap[it] }?.name, categoryColor(categories, t.categoryId),
                        onClick = { editing = t }
                    )
                    if (i < recent.lastIndex) HorizontalDivider(Modifier.padding(start = 60.dp), color = Porcelain, thickness = 1.dp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAccounts),
            colors = CardDefaults.cardColors(containerColor = CardWhite)
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("账户管理", fontWeight = FontWeight.SemiBold, color = Graphite)
                    Text("${accounts.size} 个账户 · 添加 / 校准余额", fontSize = 12.sp, color = Muted)
                }
                Text("›", color = Muted, fontSize = 22.sp)
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    editing?.let { t ->
        TxnEditDialog(t, onDelete = { t2 -> scope.launch { repo.deleteTxn(t2) }; editing = null }) { editing = null }
    }
}

@Composable
private fun Kpi(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color, style = NumStyle, maxLines = 1)
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier.width(1.dp).height(28.dp).background(Porcelain, RoundedCornerShape(1.dp))
    )
}
