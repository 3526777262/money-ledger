package com.yangtang.moneyledger.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.backup.WeChatBill
import com.yangtang.moneyledger.service.DiagLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 账单文件（CSV 或加密 zip）进来后的统一流程：解压 → 预览 → 导入。 */
@Composable
fun BillImportOverlay(bytes: ByteArray, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var plan by remember(bytes) { mutableStateOf<WeChatBill.Plan?>(null) }
    var needPassword by remember(bytes) { mutableStateOf(false) }
    var password by remember(bytes) { mutableStateOf(WeChatBill.savedPassword()) }
    var pwError by remember(bytes) { mutableStateOf<String?>(null) }
    var error by remember(bytes) { mutableStateOf<String?>(null) }
    var busy by remember(bytes) { mutableStateOf(true) }

    fun attempt(pw: String?) {
        scope.launch {
            busy = true
            try {
                plan = withContext(Dispatchers.IO) {
                    WeChatBill.plan(App.db, WeChatBill.rows(WeChatBill.extractCsv(bytes, pw)))
                }
            } catch (_: WeChatBill.BadPassword) {
                pwError = if (pw != null) "密码不对，核对一下微信「微信支付」消息里发的那串数字" else null
                needPassword = true
            } catch (e: Exception) {
                error = e.message ?: "未知错误"
            }
            busy = false
        }
    }

    LaunchedEffect(bytes) { attempt(password.ifBlank { null }) }

    val p = plan
    when {
        p != null -> BillPlanDialog(p, onDone)
        needPassword -> AlertDialog(
            onDismissRequest = onDone,
            title = { Text("输入解压密码") },
            text = {
                Column {
                    Text(
                        "账单压缩包是加密的。解压密码在微信「微信支付」发你的消息里（一串数字）；开了通知读取的话一般会自动填好。",
                        fontSize = 13.sp, color = Muted, lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; pwError = null },
                        singleLine = true,
                        label = { Text("解压密码") },
                        isError = pwError != null
                    )
                    if (pwError != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(pwError!!, fontSize = 12.sp, color = Danger)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = password.isNotBlank(),
                    onClick = {
                        WeChatBill.savePassword(password.trim())
                        attempt(password.trim())
                    }
                ) { Text("解压并预览", color = Lcd) }
            },
            dismissButton = { TextButton(onClick = onDone) { Text("取消") } }
        )
        error != null -> AlertDialog(
            onDismissRequest = onDone,
            title = { Text("读不了这个文件") },
            text = { Text(error!!, fontSize = 13.sp, color = Graphite) },
            confirmButton = { TextButton(onClick = onDone) { Text("关闭") } }
        )
        busy -> AlertDialog(
            onDismissRequest = {},
            title = { Text("正在读取账单…") },
            text = { Text("在本机解析和去重，稍等。", fontSize = 13.sp, color = Muted) },
            confirmButton = {}
        )
    }
}

@Composable
fun BillPlanDialog(plan: WeChatBill.Plan, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("导入微信账单") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (plan.inserts.isEmpty()) {
                    Text("没有需要导入的新记录，账单里的交易都已经记过了。", fontSize = 13.sp, color = Graphite)
                } else {
                    val range = if (plan.from > 0L) "${fmtDay(plan.from)} 至 ${fmtDay(plan.to)}" else ""
                    Text(range, fontSize = 12.sp, color = Muted)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "将导入 ${plan.inserts.size} 笔：支出 ¥${fmtMoney(plan.expense)}，收入 ¥${fmtMoney(plan.income)}，转账 ${plan.transfers} 笔",
                        fontWeight = FontWeight.SemiBold, color = Graphite, fontSize = 14.sp
                    )
                    Text("只补流水，不改动账户余额", fontSize = 12.sp, color = Muted)
                    Spacer(Modifier.height(8.dp))
                    plan.inserts.take(5).forEach {
                        Text(
                            "${fmtDay(it.time)} ${typeName(it.type)} ¥${fmtMoney(it.amount)} ${it.merchant.ifBlank { it.payMethod }}",
                            fontSize = 12.sp, color = Graphite, lineHeight = 17.sp
                        )
                    }
                    if (plan.inserts.size > 5) Text("…共 ${plan.inserts.size} 笔", fontSize = 12.sp, color = Muted)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "跳过：已记过 ${plan.dupExact} 笔 · 相似记录已存在 ${plan.dupSimilar} 笔 · 状态不计 ${plan.skipped} 笔",
                    fontSize = 12.sp, color = Muted
                )
                if (plan.noAccount.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("有 ${plan.noAccount.size} 笔找不到对应账户，未导入：", color = Danger, fontSize = 13.sp)
                    plan.noAccount.groupingBy { it.reason }.eachCount()
                        .entries.sortedByDescending { it.value }.take(5)
                        .forEach { (r, n) -> Text("· $r（$n 笔）", fontSize = 12.sp, color = Danger) }
                    Text(
                        "到「账户」页添加对应银行卡并填写卡号后四位后，再导入一次即可只补这几笔。",
                        fontSize = 12.sp, color = Muted
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = plan.inserts.isNotEmpty(),
                onClick = {
                    scope.launch {
                        val n = plan.inserts.size
                        withContext(Dispatchers.IO) { WeChatBill.commit(App.db, plan) }
                        DiagLog.append(
                            context,
                            "微信账单导入 $n 笔（跳过 已记${plan.dupExact} 相似${plan.dupSimilar} 无账户${plan.noAccount.size} 状态${plan.skipped}）"
                        )
                        Toast.makeText(context, "已导入 $n 笔", Toast.LENGTH_SHORT).show()
                        onDone()
                    }
                }
            ) { Text("导入", color = Lcd) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("取消") } }
    )
}