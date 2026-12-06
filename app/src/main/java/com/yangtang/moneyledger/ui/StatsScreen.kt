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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.Rates
import java.util.Locale

@Composable
fun StatsScreen() {
    val repo = App.repo
    var period by remember { mutableStateOf("month") }
    val now = System.currentTimeMillis()
    val start = periodStart(period, now)
    val months = monthStarts(now, 6)
    val windowStart = minOf(start, months.first())
    val txns by remember(windowStart) { repo.txnsBetween(windowStart, Long.MAX_VALUE) }
        .collectAsState(initial = emptyList())
    val categories by repo.categories.collectAsState(initial = emptyList())
    val catMap = categories.associateBy { it.id }
    Rates.fx.collectAsState()
    Rates.coin.collectAsState()

    val expenses = txns.filter { it.type == "EXPENSE" && it.time >= start }
    val total = expenses.sumOf { Rates.cnyOf(it.amount, it.currency) ?: 0.0 }

    data class Slice(val name: String, val amount: Double, val color: Color)

    val slices = expenses.groupBy { it.categoryId }
        .map { (catId, list) ->
            val cat = catId?.let { catMap[it] }
            Slice(
                cat?.name ?: "未分类",
                list.sumOf { Rates.cnyOf(it.amount, it.currency) ?: 0.0 },
                cat?.let { categoryColor(categories, it.id) } ?: UncategorizedColor
            )
        }
        .sortedByDescending { it.amount }

    data class Rank(val merchant: String, val amount: Double, val count: Int)

    val ranking = expenses.groupBy { it.merchant.ifBlank { "未知商家" } }
        .map { (m, list) -> Rank(m, list.sumOf { Rates.cnyOf(it.amount, it.currency) ?: 0.0 }, list.size) }
        .sortedByDescending { it.amount }
        .take(10)
    val maxRank = ranking.firstOrNull()?.amount ?: 1.0

    val monthly = months.map { ms ->
        val next = nextMonthStart(ms)
        ms to txns.filter { it.type == "EXPENSE" && it.time >= ms && it.time < next }
            .sumOf { Rates.cnyOf(it.amount, it.currency) ?: 0.0 }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("week" to "本周", "month" to "本月", "year" to "本年").forEach { (k, label) ->
                FilterChip(selected = period == k, onClick = { period = k }, label = { Text(label) })
            }
        }
        if (txns.any { it.currency != "CNY" }) {
            Spacer(Modifier.height(6.dp))
            Text("外币 / 虚拟币按当前汇率折算人民币", fontSize = 11.sp, color = Muted)
        }
        Spacer(Modifier.height(12.dp))

        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("近 6 个月支出", fontWeight = FontWeight.SemiBold, color = Graphite, modifier = Modifier.weight(1f))
                    Text(fmtMonth(months.last()) + " ¥${fmtMoney(monthly.last().second)}", fontSize = 12.sp, color = Muted, style = NumStyle)
                }
                Spacer(Modifier.height(12.dp))
                MonthBars(monthly)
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
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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
                            Text("¥${fmtMoney(total)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Graphite, style = NumStyle)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    slices.forEach { s ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(10.dp).background(s.color, CircleShape))
                            Spacer(Modifier.width(8.dp))
                            Text(s.name, fontSize = 13.sp, color = Graphite, modifier = Modifier.weight(1f))
                            Text("¥${fmtMoney(s.amount)}", fontSize = 12.sp, color = Graphite, style = NumStyle)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "${String.format(Locale.US, "%.0f", s.amount / total * 100)}%",
                                fontSize = 12.sp, color = Muted, style = NumStyle,
                                textAlign = TextAlign.End, modifier = Modifier.width(36.dp)
                            )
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
                                Text("¥${fmtMoney(r.amount)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Graphite, style = NumStyle)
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

private fun compactMoney(v: Double): String =
    if (v >= 10000) String.format(Locale.US, "%.1f万", v / 10000) else String.format(Locale.US, "%.0f", v)

/** 近 N 个月支出柱状图：当月用主题色，其余浅一档；有值的柱子上方标金额。 */
@Composable
private fun MonthBars(months: List<Pair<Long, Double>>) {
    val max = months.maxOf { it.second }.coerceAtLeast(1.0)
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 9.sp, color = Muted)

    Column {
        Canvas(Modifier.fillMaxWidth().height(130.dp)) {
            val slot = size.width / months.size
            val barW = slot * 0.45f
            val chartH = size.height - 30f
            months.forEachIndexed { i, (_, v) ->
                val h = if (v > 0) (v / max * chartH).toFloat().coerceAtLeast(4f) else 2f
                val x = slot * i + (slot - barW) / 2
                val top = size.height - h
                drawRoundRect(
                    color = if (i == months.lastIndex) Lcd else LcdBright,
                    topLeft = Offset(x, top),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                if (v > 0) {
                    val label = measurer.measure(compactMoney(v), labelStyle, maxLines = 1)
                    drawText(
                        label,
                        topLeft = Offset(slot * i + (slot - label.size.width) / 2f, top - label.size.height - 2f)
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            months.forEach { (ms, _) ->
                Text(
                    fmtMonth(ms), fontSize = 11.sp,
                    color = if (ms == months.last().first) Graphite else Muted,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
