package com.yangtang.moneyledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.Txn
import kotlinx.coroutines.launch

@Composable
fun TxnsScreen() {
    val repo = App.repo
    val txns by repo.recentTxns(1000).collectAsState(initial = emptyList())
    val accounts by repo.accounts.collectAsState(initial = emptyList())
    val categories by repo.categories.collectAsState(initial = emptyList())
    var filter by remember { mutableStateOf("ALL") }
    var editing by remember { mutableStateOf<Txn?>(null) }
    var creating by remember { mutableStateOf(false) }

    val accMap = accounts.associateBy { it.id }
    val catMap = categories.associateBy { it.id }
    val filtered = txns.filter {
        when (filter) {
            "EXPENSE", "INCOME", "TRANSFER" -> it.type == filter
            "REVIEW" -> it.needsReview
            else -> true
        }
    }
    val grouped = filtered.groupBy { fmtDay(it.time) }

    Scaffold(
        containerColor = Porcelain,
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }, containerColor = Lcd) {
                Icon(Icons.Default.Add, "记一笔", tint = CardWhite)
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL" to "全部", "EXPENSE" to "支出", "INCOME" to "收入", "TRANSFER" to "转账", "REVIEW" to "待补全").forEach { (k, label) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(label, fontSize = 12.sp) })
                }
            }
            if (filtered.isEmpty()) {
                Text(
                    "还没有流水。开启通知/短信权限后自动记录，或点右下角手动记一笔。",
                    color = Muted, fontSize = 13.sp,
                    modifier = Modifier.padding(24.dp)
                )
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                grouped.forEach { (day, list) ->
                    item {
                        Text(day, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    items(list) { t ->
                        val acc = accMap[t.accountId]
                        val cat = t.categoryId?.let { catMap[it] }
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { editing = t },
                            colors = CardDefaults.cardColors(containerColor = CardWhite)
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        t.merchant.ifBlank { if (t.type == "EXPENSE") "待补全商家" else typeName(t.type) },
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (t.needsReview) Danger else Graphite,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        listOfNotNull(cat?.name ?: if (t.type == "EXPENSE") "未分类" else null, acc?.name ?: "已删除账户", fmtTime(t.time))
                                            .joinToString(" · "),
                                        fontSize = 11.sp, color = Muted
                                    )
                                }
                                val sign = when (t.type) {
                                    "EXPENSE" -> "-"
                                    "INCOME" -> "+"
                                    else -> ""
                                }
                                Text(
                                    "$sign¥${fmtMoney(t.amount)}",
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (t.type) {
                                        "INCOME" -> Lcd
                                        "TRANSFER" -> Muted
                                        else -> Graphite
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }

    if (creating) TxnEditDialog(null) { creating = false }
    editing?.let { t -> TxnEditDialog(t) { editing = null } }
}

@Composable
fun TxnEditDialog(existing: Txn?, onDismiss: () -> Unit) {
    val repo = App.repo
    val scope = rememberCoroutineScope()
    val accounts by repo.accounts.collectAsState(initial = emptyList())
    val categories by repo.categories.collectAsState(initial = emptyList())
    val merchants by repo.merchants.collectAsState(initial = emptyList())

    var amount by remember { mutableStateOf(existing?.amount?.toString() ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: "EXPENSE") }
    var accountId by remember { mutableStateOf(existing?.accountId ?: 0L) }
    var merchant by remember { mutableStateOf(existing?.merchant ?: "") }
    var categoryId by remember { mutableStateOf(existing?.categoryId) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var toAccountId by remember { mutableStateOf(existing?.toAccountId) }
    var picker by remember { mutableStateOf<String?>(null) }

    if (accountId == 0L && accounts.isNotEmpty()) accountId = accounts.first().id

    val suggestions = if (merchant.isNotBlank()) {
        merchants.filter { it.contains(merchant.trim()) && it != merchant.trim() }.take(4)
    } else emptyList()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "记一笔" else "编辑流水") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EXPENSE" to "支出", "INCOME" to "收入", "TRANSFER" to "转账").forEach { (k, label) ->
                        FilterChip(selected = type == k, onClick = { type = k }, label = { Text(label) })
                    }
                }
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it },
                    label = { Text("金额") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                TextButton(onClick = { picker = "account" }) {
                    Text("账户：" + (accounts.find { it.id == accountId }?.name ?: "选择账户"))
                }
                if (type == "TRANSFER") {
                    TextButton(onClick = { picker = "to" }) {
                        Text("转入账户：" + (accounts.find { it.id == toAccountId }?.name ?: "未知（可后补）"))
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
                TextButton(onClick = { picker = "category" }) {
                    Text("分类：" + (categories.find { it.id == categoryId }?.name ?: "未分类"))
                }
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("备注") }, singleLine = true
                )
                if (existing != null) {
                    TextButton(onClick = {
                        scope.launch {
                            repo.deleteTxn(existing)
                            onDismiss()
                        }
                    }) { Text("删除这笔（余额自动回退）", color = Danger) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amt = amount.toDoubleOrNull() ?: return@TextButton
                if (accountId == 0L) return@TextButton
                scope.launch {
                    if (existing == null) {
                        repo.record(
                            Txn(
                                accountId = accountId, type = type, amount = amt,
                                merchant = merchant.trim(), categoryId = categoryId, note = note,
                                time = System.currentTimeMillis(), source = "MANUAL",
                                toAccountId = toAccountId
                            )
                        )
                        if (merchant.isNotBlank() && categoryId != null) {
                            repo.learnRule(merchant, categoryId!!)
                        }
                    } else {
                        repo.updateTxn(
                            existing.copy(
                                accountId = accountId, type = type, amount = amt,
                                merchant = merchant.trim(), categoryId = categoryId, note = note,
                                toAccountId = toAccountId,
                                needsReview = type == "EXPENSE" && merchant.isBlank()
                            )
                        )
                    }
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
        "to" -> PickerDialog("转入账户", listOf("未知") + accounts.map { it.name }, { i ->
            toAccountId = if (i == 0) null else accounts[i - 1].id; picker = null
        }, { picker = null })
        "category" -> PickerDialog("分类", listOf("未分类") + categories.map { it.name }, { i ->
            categoryId = if (i == 0) null else categories[i - 1].id; picker = null
        }, { picker = null })
    }
}