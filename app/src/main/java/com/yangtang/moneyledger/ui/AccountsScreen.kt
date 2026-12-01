package com.yangtang.moneyledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.yangtang.moneyledger.data.Account
import com.yangtang.moneyledger.data.BANKS
import com.yangtang.moneyledger.data.COIN_SYMBOLS
import com.yangtang.moneyledger.data.FIAT_CURRENCIES
import com.yangtang.moneyledger.data.Rates
import com.yangtang.moneyledger.data.currencySymbol
import kotlinx.coroutines.launch

@Composable
fun AccountsScreen() {
    val repo = App.repo
    val scope = rememberCoroutineScope()
    val accounts by repo.accounts.collectAsState(initial = emptyList())
    Rates.fx.collectAsState()
    Rates.coin.collectAsState()
    val lastUpdated by Rates.lastUpdated.collectAsState()
    val refreshing by Rates.refreshing.collectAsState()
    var editing by remember { mutableStateOf<Account?>(null) }
    var creating by remember { mutableStateOf(false) }

    val total = accounts.sumOf { Rates.cnyValue(it) ?: 0.0 }
    val missing = accounts.count { Rates.cnyValue(it) == null }

    Scaffold(
        containerColor = Porcelain,
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }, containerColor = Lcd) {
                Icon(Icons.Default.Add, "添加账户", tint = CardWhite)
            }
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
                Column(Modifier.padding(20.dp)) {
                    Text("总资产（折合人民币）", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "¥ ${fmtMoney(total)}",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = Graphite
                    )
                    if (missing > 0) {
                        Text("$missing 个账户缺汇率，未计入", color = Danger, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (lastUpdated > 0L) "汇率/币价更新于 ${fmtTime(lastUpdated)}" else "汇率尚未获取",
                            fontSize = 12.sp,
                            color = Muted
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { scope.launch { Rates.refresh(App.prefs) } },
                            enabled = !refreshing
                        ) { Text(if (refreshing) "更新中…" else "刷新") }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            GuardStatusCard()
            Spacer(Modifier.height(12.dp))
            accounts.forEach { acc ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editing = acc },
                    colors = CardDefaults.cardColors(containerColor = CardWhite)
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(acc.name, fontWeight = FontWeight.SemiBold, color = Graphite)
                            Text(accountTypeLabel(acc), fontSize = 12.sp, color = Muted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val main = if (acc.type == "CRYPTO") {
                                "${fmtMoney(acc.balance)} ${acc.currency}"
                            } else {
                                "${currencySymbol(acc.currency)}${fmtMoney(acc.balance)}"
                            }
                            Text(main, fontWeight = FontWeight.SemiBold, color = Graphite)
                            if (acc.currency != "CNY") {
                                val cny = Rates.cnyValue(acc)
                                Text(
                                    if (cny != null) "≈ ¥${fmtMoney(cny)}" else "汇率缺失",
                                    fontSize = 12.sp,
                                    color = if (cny != null) Lcd else Danger
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(80.dp))
        }
    }

    if (creating) AccountEditDialog(null) { creating = false }
    editing?.let { a -> AccountEditDialog(a) { editing = null } }
}

@Composable
fun AccountEditDialog(existing: Account?, onDismiss: () -> Unit) {
    val repo = App.repo
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: "BANK") }
    var currency by remember { mutableStateOf(existing?.currency ?: "CNY") }
    var bankKey by remember { mutableStateOf(existing?.bankKey ?: "CMB") }
    var cardTail by remember { mutableStateOf(existing?.cardTail ?: "") }
    var balance by remember { mutableStateOf(existing?.balance?.toString() ?: "") }
    var picker by remember { mutableStateOf<String?>(null) }

    val typeOptions = listOf("BANK" to "银行卡", "WECHAT" to "微信", "ALIPAY" to "支付宝", "CASH" to "现金", "CRYPTO" to "虚拟币")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "添加账户" else "编辑 / 校准账户") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (existing == null) {
                    TextButton(onClick = { picker = "type" }) {
                        Text("类型：" + (typeOptions.find { it.first == type }?.second ?: type))
                    }
                }
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("账户名称") }, singleLine = true
                )
                TextButton(onClick = { picker = "currency" }) { Text("币种：$currency") }
                if (type == "BANK") {
                    TextButton(onClick = { picker = "bank" }) {
                        Text("银行：" + (BANKS[bankKey] ?: bankKey))
                    }
                    OutlinedTextField(
                        value = cardTail, onValueChange = { cardTail = it },
                        label = { Text("卡号后四位（用于匹配短信）") }, singleLine = true
                    )
                }
                OutlinedTextField(
                    value = balance, onValueChange = { balance = it },
                    label = { Text(if (type == "CRYPTO") "持有数量" else "当前余额") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                if (existing != null) {
                    Text("修改余额即校准，不产生流水", fontSize = 12.sp, color = Muted)
                    TextButton(onClick = {
                        scope.launch {
                            repo.deleteAccount(existing)
                            onDismiss()
                        }
                    }) { Text("删除账户（流水会保留）", color = Danger) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) return@TextButton
                val bal = balance.toDoubleOrNull() ?: 0.0
                scope.launch {
                    if (existing == null) {
                        repo.insertAccount(
                            Account(
                                name = name.trim(), type = type, currency = currency,
                                bankKey = if (type == "BANK") bankKey else null,
                                cardTail = cardTail.trim().ifBlank { null },
                                balance = bal, sortOrder = 99
                            )
                        )
                    } else {
                        repo.updateAccount(
                            existing.copy(
                                name = name.trim(), currency = currency,
                                bankKey = if (type == "BANK") bankKey else null,
                                cardTail = cardTail.trim().ifBlank { null },
                                balance = bal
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
        "type" -> PickerDialog("账户类型", typeOptions.map { it.second }, { i ->
            type = typeOptions[i].first
            currency = if (type == "CRYPTO") "USDT" else "CNY"
            picker = null
        }, { picker = null })
        "currency" -> {
            val options = if (type == "CRYPTO") COIN_SYMBOLS else FIAT_CURRENCIES
            PickerDialog("币种", options, { i -> currency = options[i]; picker = null }, { picker = null })
        }
        "bank" -> {
            val keys = BANKS.keys.toList()
            PickerDialog("银行", BANKS.values.toList(), { i -> bankKey = keys[i]; picker = null }, { picker = null })
        }
    }
}