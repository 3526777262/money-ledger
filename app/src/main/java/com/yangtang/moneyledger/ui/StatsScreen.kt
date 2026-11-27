package com.yangtang.moneyledger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.App
import java.util.Calendar

private fun periodStart(kind: String): Long {
    val cal = Calendar.getInstance()
    cal.firstDayOfWeek = Calendar.MONDAY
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

@Composable
fun StatsScreen() {
    val repo = App.repo
    var period by remember { mutableStateOf("month") }
    val start = remember(period) { periodStart(period) }
    val txns by repo.txnsBetween(start, System.currentTimeMillis()).collectAsState(initial = emptyList())
    val categories by repo.categories.collectAsState(initial = emptyList())
    val catMap = categories.associateBy { it.id }

    val expenses = txns.filter { it.type == "EXPENSE" }
    val total = expenses.sumOf { it.amount }

    data class Slice(val name: String, val amount: Double, val color: androidx.compose.ui.graphics.Color)

    val slices = expenses.groupBy { it.categoryId }
        .map { (catId, list) -> (catMap[catId]?.name ?: "未分类") to list.sumOf { it.amount } }
        .sortedByDescending { it.second }
        .mapIndexed { i, (name, amt) -> Slice(name, amt, PIE_COLORS[i % PIE_COLORS.size]) }

    data class Rank(val merchant: String, val amount: Double, val count: Int)

    val ranking = expenses.groupBy { it.merchant.ifBlank { "未知商家" } }
        .map { (m, list) -> Rank(m, list.sumOf { it.amount }, list.size) }
        .sortedByDescending { it.amount }
        .take(10)
    val maxRank = ranking.firstOrNull()?.amount ?: 1.0

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("week" to "本周", "month" to "本月", "year" to "本年").forEach { (k, label) ->
                FilterChip(selected = period == k, onClick = { period = k }, label = { Text(label) })
            }
        }
        Spacer(Modifier.height(12.dp))

        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text("分类占比", fontWeight = FontWeight.SemiBold, color = Graphite)
                Spacer(Modifier.height(12.dp))
                if (expenses.isEmpty()) {
                    Text("这个周期还没有支出记录", color = Muted, fontSize = 13.sp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(contentAlignment = Alignment.Center) {
                            Canvas(Modifier.size(160.dp)) {
                                var startAngle = -90f
                                slices.forEach { s ->
                                    val sweep = (s.amount / total * 360).toFloat()
                                    drawArc(color = s.color, startAngle = startAngle, sweepAngle = sweep, useCenter = true)
                                    startAngle += sweep
                                }
                                drawCircle(color = CardWhite, radius = size.minDimension * 0.30f)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("总支出", fontSize = 11.sp, color = Muted)
                                Text("¥${fmtMoney(total)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Graphite)
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            slices.forEach { s ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(10.dp).background(s.color, CircleShape))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.name, fontSize = 12.sp, color = Graphite, modifier = Modifier.weight(1f))
                                    Text(
                                        "¥${fmtMoney(s.amount)} · ${String.format(java.util.Locale.US, "%.0f", s.amount / total * 100)}%",
                                        fontSize = 11.sp, color = Muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text("商家排行榜", fontWeight = FontWeight.SemiBold, color = Graphite)
                Spacer(Modifier.height(8.dp))
                if (ranking.isEmpty()) {
                    Text("暂无数据", color = Muted, fontSize = 13.sp)
                }
                ranking.forEachIndexed { i, r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${i + 1}",
                            fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = if (i < 3) Lcd else Muted,
                            modifier = Modifier.width(24.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Row {
                                Text(r.merchant, fontSize = 13.sp, color = Graphite, modifier = Modifier.weight(1f), maxLines = 1)
                                Text("¥${fmtMoney(r.amount)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Graphite)
                            }
                            Spacer(Modifier.height(3.dp))
                            LinearProgressIndicator(
                                progress = { (r.amount / maxRank).toFloat() },
                                modifier = Modifier.fillMaxWidth().height(4.dp),
                                color = Lcd,
                                trackColor = Porcelain
                            )
                            Text("${r.count} 笔", fontSize = 10.sp, color = Muted)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}