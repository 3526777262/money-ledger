package com.yangtang.moneyledger.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.COIN_SYMBOLS
import com.yangtang.moneyledger.data.FIAT_CURRENCIES
import com.yangtang.moneyledger.data.Rates
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.data.currencySymbol
import kotlinx.coroutines.launch

/** 记一笔：金额 + 商家 + 分类按钮组（输入商家时预选规则建议的分类）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repo = App.repo
    val scope = rememberCoroutineScope()
    val accounts by repo.accounts.collectAsState(initial = emptyList())
    val categories by repo.categories.collectAsState(initial = emptyList())
    val merchants by repo.merchants.collectAsState(initial = emptyList())

    var type by remember { mutableStateOf("EXPENSE") }
    var amount by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(0L) }
    var currency by remember { mutableStateOf("CNY") }
    var merchant by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<Long?>(null) }
    var catChosen by remember { mutableStateOf(false) }
    var suggested by remember { mutableStateOf<Long?>(null) }
    var note by remember { mutableStateOf("") }
    var toAccountId by remember { mutableStateOf<Long?>(null) }
    var picker by remember { mutableStateOf<String?>(null) }

    if (accountId == 0L) accountId = accounts.firstOrNull()?.id ?: 0L

    LaunchedEffect(accountId) {
        accounts.find { it.id == accountId }?.let { currency = it.currency }
    }
    Rates.fx.collectAsState()
    Rates.coin.collectAsState()

    LaunchedEffect(merchant, note, type, catChosen) {
        suggested = if (type == "EXPENSE" && !catChosen && merchant.isNotBlank()) {
            repo.resolveCategory(merchant, note)
        } else null
    }

    val suggestions = if (merchant.isNotBlank()) {
        merchants.filter { it.contains(merchant.trim()) && it != merchant.trim() }.take(4)
    } else emptyList()

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CardWhite) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("EXPENSE" to "支出", "INCOME" to "收入", "TRANSFER" to "转账").forEach { (k, label) ->
                    FilterChip(selected = type == k, onClick = { type = k }, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = amount, onValueChange = { amount = it },
                label = { Text("金额") },
                prefix = { Text(currencySymbol(currency).ifEmpty { "$currency " }, color = Muted) },
                textStyle = NumStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Graphite),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (currency != "CNY") {
                amount.toDoubleOrNull()?.let { amt ->
                    Rates.cnyOf(amt, currency)?.let {
                        Text("≈ ¥${fmtMoney(it)}（按当前汇率）", fontSize = 12.sp, color = Muted)
                    } ?: Text("缺汇率，暂无法折算人民币", fontSize = 12.sp, color = Danger)
                }
            }
            if (type == "TRANSFER") {
                val toAcc = accounts.find { it.id == toAccountId }
                val amt = amount.toDoubleOrNull()
                if (toAcc != null && amt != null && toAcc.currency != currency) {
                    val converted = Rates.convert(amt, currency, toAcc.currency)
                    Text(
                        if (converted != null) "转入 ${toAcc.name} ≈ ${fmtAmount(converted, toAcc.currency)}（按当前汇率）"
                        else "缺汇率，转入金额暂无法折算",
                        fontSize = 12.sp, color = if (converted != null) Muted else Danger
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = merchant, onValueChange = { merchant = it },
                label = { Text(if (type == "INCOME") "付款方 / 对方" else "商家 / 对方") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (suggestions.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    suggestions.forEach { s ->
                        AssistChip(onClick = { merchant = s }, label = { Text(s, fontSize = 12.sp, maxLines = 1) })
                    }
                }
            }
            if (type == "EXPENSE") {
                Spacer(Modifier.height(8.dp))
                Text("分类" + (suggested?.let { id -> categories.firstOrNull { it.id == id }?.let { "（按规则建议：${it.name}）" } } ?: ""),
                    fontSize = 12.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                CategoryChips(
                    categories,
                    selected = if (catChosen) categoryId else suggested,
                    onSelect = { categoryId = it; catChosen = true },
                    compact = true
                )
            }
            Spacer(Modifier.height(4.dp))
            Row {
                TextButton(onClick = { picker = "account" }) {
                    Text("账户：" + (accounts.find { it.id == accountId }?.name ?: "选择账户"))
                }
                TextButton(onClick = { picker = "currency" }) { Text("币种：$currency") }
                if (type == "TRANSFER") {
                    TextButton(onClick = { picker = "to" }) {
                        Text("转入：" + (accounts.find { it.id == toAccountId }?.name ?: "未知（可后补）"))
                    }
                }
            }
            OutlinedTextField(
                value = note, onValueChange = { note = it },
                label = { Text("备注") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val amt = amount.toDoubleOrNull()
                    if (amt == null || amt <= 0.0) {
                        Toast.makeText(context, "请输入金额", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    if (accountId == 0L) {
                        Toast.makeText(context, "请先添加账户", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    scope.launch {
                        val m = merchant.trim()
                        val cat = if (type != "EXPENSE") null else if (catChosen) categoryId else suggested
                        val toAcc = if (type == "TRANSFER") accounts.find { it.id == toAccountId } else null
                        val toAmount = if (toAcc != null && toAcc.currency != currency)
                            Rates.convert(amt, currency, toAcc.currency) else null
                        val id = repo.record(
                            Txn(
                                accountId = accountId, type = type, amount = amt,
                                merchant = m, categoryId = cat,
                                note = note, time = System.currentTimeMillis(), source = "MANUAL",
                                toAccountId = if (type == "TRANSFER") toAccountId else null,
                                currency = currency, toAmount = toAmount
                            )
                        )
                        if (id != null && m.isNotBlank() && cat != null) {
                            repo.learnRule(m, cat)
                        }
                        Toast.makeText(context, "已记一笔", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Lcd, contentColor = CardWhite)
            ) { Text("保存") }
        }
    }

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
