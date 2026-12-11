package com.yangtang.moneyledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.Account
import com.yangtang.moneyledger.data.Category
import com.yangtang.moneyledger.data.COIN_SYMBOLS
import com.yangtang.moneyledger.data.FIAT_CURRENCIES
import com.yangtang.moneyledger.data.Rates
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.data.currencySymbol
import kotlinx.coroutines.launch

/** filterRequest：(筛选键, 时间戳)，首页「待补全」「查看全部」跳转时带入。 */
@Composable
fun TxnsScreen(filterRequest: Pair<String, Long>? = null) {
    val repo = App.repo
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val txns by repo.recentTxns(1000).collectAsState(initial = emptyList())
    val accounts by repo.accounts.collectAsState(initial = emptyList())
    val categories by repo.categories.collectAsState(initial = emptyList())
    val pending by repo.pendingCount.collectAsState(initial = 0)
    var filter by remember { mutableStateOf("ALL") }
    var editing by remember { mutableStateOf<Txn?>(null) }
    var creating by remember { mutableStateOf(false) }

    LaunchedEffect(filterRequest) { if (filterRequest != null) filter = filterRequest.first }

    val accMap = accounts.associateBy { it.id }
    val catMap = categories.associateBy { it.id }
    val filtered = txns.filter {
        when (filter) {
            "EXPENSE", "INCOME", "TRANSFER" -> it.type == filter
            "REVIEW" -> it.isPending()
            else -> true
        }
    }
    val grouped = filtered.groupBy { fmtDay(it.time) }

    fun delete(t: Txn) {
        scope.launch {
            repo.deleteTxn(t)
            val r = snackbar.showSnackbar(
                "已删除「${t.displayName()}」", actionLabel = "撤销", duration = SnackbarDuration.Short
            )
            if (r == SnackbarResult.ActionPerformed) repo.restore(t)
        }
    }

    Scaffold(
        containerColor = Porcelain,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }, containerColor = Lcd) {
                Icon(Icons.Default.Add, "记一笔", tint = CardWhite)
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = filter == "ALL", onClick = { filter = "ALL" }, label = { Text("全部", fontSize = 12.sp) })
                FilterChip(selected = filter == "EXPENSE", onClick = { filter = "EXPENSE" }, label = { Text("支出", fontSize = 12.sp) })
                FilterChip(selected = filter == "INCOME", onClick = { filter = "INCOME" }, label = { Text("收入", fontSize = 12.sp) })
                FilterChip(selected = filter == "TRANSFER", onClick = { filter = "TRANSFER" }, label = { Text("转账", fontSize = 12.sp) })
                FilterChip(
                    selected = filter == "REVIEW", onClick = { filter = "REVIEW" },
                    label = { Text(if (pending > 0) "待补全 $pending" else "待补全", fontSize = 12.sp) }
                )
            }
            if (filtered.isEmpty()) {
                Text(
                    when (filter) {
                        "ALL" -> "还没有流水。开启权限后自动记录，或点右下角记一笔。"
                        "REVIEW" -> "没有待补全的记录"
                        else -> "这个筛选下没有记录"
                    },
                    color = Muted, fontSize = 13.sp,
                    modifier = Modifier.padding(24.dp)
                )
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                grouped.forEach { (day, list) ->
                    item(key = "day-$day") { DayHeader(day, list) }
                    items(list, key = { it.id }) { t ->
                        val acc = accMap[t.accountId]
                        val to = t.toAccountId?.let { accMap[it] }
                        SwipeToDelete(onDelete = { delete(t) }) {
                            Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
                                Column {
                                    TxnRow(
                                        t, acc?.name, to?.name, t.categoryId?.let { catMap[it] }?.name,
                                        categoryColor(categories, t.categoryId),
                                        onClick = { editing = t }
                                    )
                                    if (filter == "REVIEW" && t.isPending()) {
                                        PendingActions(
                                            t, categories, accounts,
                                            onAssign = { cid ->
                                                scope.launch {
                                                    val n = repo.assignCategory(t, cid)
                                                    snackbar.showSnackbar(if (n > 0) "已归类，并按商家回填 $n 笔" else "已归类")
                                                }
                                            },
                                            onTo = { aid ->
                                                scope.launch {
                                                    repo.updateTxn(t.copy(toAccountId = aid))
                                                    snackbar.showSnackbar("已补全转入账户，余额已更新")
                                                }
                                            },
                                            onDone = {
                                                scope.launch {
                                                    repo.updateTxn(t.copy(needsReview = false))
                                                    snackbar.showSnackbar("已标记为已处理")
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }

    if (creating) QuickAddSheet { creating = false }
    editing?.let { t ->
        TxnEditDialog(t, onDelete = { delete(t); editing = null }) { editing = null }
    }
}

@Composable
private fun DayHeader(day: String, list: List<Txn>) {
    Rates.fx.collectAsState()
    Rates.coin.collectAsState()
    val expense = list.filter { it.type == "EXPENSE" }.sumOf { Rates.cnyOf(it.amount, it.currency) ?: 0.0 }
    val income = list.filter { it.type == "INCOME" }.sumOf { Rates.cnyOf(it.amount, it.currency) ?: 0.0 }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(day, color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        if (expense > 0) Text("支出 ¥${fmtMoney(expense)}", fontSize = 11.sp, color = Graphite, style = NumStyle)
        if (expense > 0 && income > 0) Spacer(Modifier.width(10.dp))
        if (income > 0) Text("收入 ¥${fmtMoney(income)}", fontSize = 11.sp, color = Lcd, style = NumStyle)
    }
}

/** 左滑删除：松手确认后回调 onDelete，列表等数据库更新后自动刷新。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        if (v == SwipeToDismissBoxValue.EndToStart) {
            scope.launch { onDelete() }
            true
        } else false
    })
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(Danger, RoundedCornerShape(12.dp)).padding(end = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) { Text("删除", color = CardWhite, fontWeight = FontWeight.SemiBold) }
        }
    ) { content() }
}

/** 待补全行内直接处理：支出选分类；转账选转入账户；其他只标记已处理。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingActions(
    t: Txn,
    categories: List<Category>,
    accounts: List<Account>,
    onAssign: (Long) -> Unit,
    onTo: (Long) -> Unit,
    onDone: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
        when {
            t.type == "EXPENSE" -> {
                Text("归类到（同时记住该商家）", fontSize = 11.sp, color = Muted)
                Spacer(Modifier.height(4.dp))
                CategoryChips(categories, selected = t.categoryId, onSelect = { if (it != null) onAssign(it) }, compact = true)
            }
            t.type == "TRANSFER" && t.toAccountId == null -> {
                Text("转入账户", fontSize = 11.sp, color = Muted)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    accounts.filter { it.id != t.accountId }.forEach { a ->
                        FilterChip(selected = false, onClick = { onTo(a.id) }, label = { Text(a.name, fontSize = 12.sp) })
                    }
                }
            }
            else -> TextButton(onClick = onDone) { Text("标记为已处理") }
        }
    }
}

/** 编辑已有流水（删除走页面的撤销逻辑）。 */
@Composable
fun TxnEditDialog(existing: Txn, onDelete: (Txn) -> Unit, onDismiss: () -> Unit) {
    val repo = App.repo
    val scope = rememberCoroutineScope()
    val accounts by repo.accounts.collectAsState(initial = emptyList())
    val categories by repo.categories.collectAsState(initial = emptyList())
    val merchants by repo.merchants.collectAsState(initial = emptyList())

    var amount by remember { mutableStateOf(existing.amount.toString()) }
    var type by remember { mutableStateOf(existing.type) }
    var accountId by remember { mutableStateOf(existing.accountId) }
    var currency by remember { mutableStateOf(existing.currency) }
    var merchant by remember { mutableStateOf(existing.merchant) }
    var categoryId by remember { mutableStateOf<Long?>(existing.categoryId) }
    var note by remember { mutableStateOf(existing.note) }
    var toAccountId by remember { mutableStateOf<Long?>(existing.toAccountId) }
    var picker by remember { mutableStateOf<String?>(null) }
    Rates.fx.collectAsState()
    Rates.coin.collectAsState()

    val suggestions = if (merchant.isNotBlank()) {
        merchants.filter { it.contains(merchant.trim()) && it != merchant.trim() }.take(4)
    } else emptyList()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑流水") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "来源：" + sourceName(existing.source) +
                        if (existing.source == "SHOT") "（${existing.raw.substringAfter('|')}）" else "",
                    fontSize = 11.sp, color = Muted
                )
                if (existing.source == "NOTIFY" && existing.merchant.isBlank()) {
                    Text("支付通知常不带商家名；导入微信账单可自动补全并归类", fontSize = 11.sp, color = Muted)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EXPENSE" to "支出", "INCOME" to "收入", "TRANSFER" to "转账").forEach { (k, label) ->
                        FilterChip(selected = type == k, onClick = { type = k }, label = { Text(label) })
                    }
                }
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it },
                    label = { Text("金额") },
                    prefix = { Text(currencySymbol(currency).ifEmpty { "$currency " }, color = Muted) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                if (currency != "CNY") {
                    amount.toDoubleOrNull()?.let { amt ->
                        Rates.cnyOf(amt, currency)?.let {
                            Text("≈ ¥${fmtMoney(it)}（按当前汇率）", fontSize = 12.sp, color = Muted)
                        }
                    }
                }
                Row {
                    TextButton(onClick = { picker = "account" }) {
                        Text("账户：" + (accounts.find { it.id == accountId }?.name ?: "选择账户"))
                    }
                    TextButton(onClick = { picker = "currency" }) { Text("币种：$currency") }
                }
                if (type == "TRANSFER") {
                    TextButton(onClick = { picker = "to" }) {
                        Text("转入账户：" + (accounts.find { it.id == toAccountId }?.name ?: "未知（可后补）"))
                    }
                    val toAcc = accounts.find { it.id == toAccountId }
                    val amt = amount.toDoubleOrNull()
                    if (toAcc != null && amt != null && toAcc.currency != currency) {
                        Rates.convert(amt, currency, toAcc.currency)?.let {
                            Text("转入 ≈ ${fmtAmount(it, toAcc.currency)}（按当前汇率）", fontSize = 12.sp, color = Muted)
                        }
                    }
                }
                OutlinedTextField(
                    value = merchant, onValueChange = { merchant = it },
                    label = { Text("商家") }, singleLine = true
                )
                if (suggestions.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        suggestions.forEach { s ->
                            AssistChip(onClick = { merchant = s }, label = { Text(s, fontSize = 12.sp, maxLines = 1) })
                        }
                    }
                }
                if (type == "EXPENSE") {
                    Text("分类", fontSize = 12.sp, color = Muted)
                    CategoryChips(categories, selected = categoryId, onSelect = { categoryId = it }, compact = true)
                }
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("备注") }, singleLine = true
                )
                TextButton(onClick = { onDelete(existing) }) { Text("删除这笔（余额自动回退）", color = Danger) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amt = amount.toDoubleOrNull() ?: return@TextButton
                if (accountId == 0L) return@TextButton
                scope.launch {
                    val toAcc = if (type == "TRANSFER") accounts.find { it.id == toAccountId } else null
                    val toAmount = if (toAcc != null && toAcc.currency != currency)
                        Rates.convert(amt, currency, toAcc.currency) else null
                    repo.updateTxn(
                        existing.copy(
                            accountId = accountId, type = type, amount = amt,
                            merchant = merchant.trim(),
                            categoryId = if (type == "EXPENSE") categoryId else null,
                            note = note,
                            toAccountId = if (type == "TRANSFER") toAccountId else null,
                            currency = currency, toAmount = toAmount
                        )
                    )
                    onDismiss()
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )

    when (picker) {
        "account" -> PickerDialog("选择账户", accounts.map { it.name }, { i ->
            accountId = accounts[i].id; picker = null
        }, { picker = null })
        "to" -> PickerDialog("转入账户", listOf("未知（可后补）") + accounts.map { it.name }, { i ->
            toAccountId = if (i == 0) null else accounts[i - 1].id; picker = null
        }, { picker = null })
        "currency" -> {
            val options = FIAT_CURRENCIES + COIN_SYMBOLS
            PickerDialog("选择币种", options.map { currencyLabel(it) }, { i ->
                currency = options[i]; picker = null
            }, { picker = null })
        }
    }
}
