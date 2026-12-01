package com.yangtang.moneyledger.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.backup.Backup
import com.yangtang.moneyledger.backup.WeChatBill
import com.yangtang.moneyledger.data.Category
import com.yangtang.moneyledger.data.DefaultRules
import com.yangtang.moneyledger.data.Rates
import com.yangtang.moneyledger.service.DiagLog
import com.yangtang.moneyledger.service.Guard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = App.repo
    val categories by repo.categories.collectAsState(initial = emptyList())
    val accounts by repo.accounts.collectAsState(initial = emptyList())
    val keywordRules by repo.keywordRules.collectAsState(initial = emptyList())
    val lastUpdated by Rates.lastUpdated.collectAsState()
    val refreshing by Rates.refreshing.collectAsState()

    val preciseGranted by Guard.preciseGranted.collectAsState()
    val preciseActive by Guard.accessibilityWanted.collectAsState()
    val preciseBroken by Guard.preciseBroken.collectAsState()
    val usageAccess by Guard.usageAccess.collectAsState()
    val secureSettings by Guard.secureSettings.collectAsState()
    val listenerEnabled by Guard.listenerEnabled.collectAsState()
    val listenerConnected by Guard.listenerConnected.collectAsState()
    val running by Guard.serviceRunning.collectAsState()
    val smsGranted by Guard.smsGranted.collectAsState()
    val notifGranted by Guard.notificationsGranted.collectAsState()
    val batteryOk by Guard.batteryOk.collectAsState()
    var guardEnabled by remember { mutableStateOf(Guard.enabled(context)) }
    var showPrecise by remember { mutableStateOf(false) }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()
    fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

    var billPlan by remember { mutableStateOf<WeChatBill.Plan?>(null) }
    var confirmImport by remember { mutableStateOf(false) }
    var newCat by remember { mutableStateOf("") }
    var editingCat by remember { mutableStateOf<Category?>(null) }
    var ruleCat by remember { mutableStateOf<Category?>(null) }
    var showDiag by remember { mutableStateOf(false) }
    var diagLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var picker by remember { mutableStateOf<String?>(null) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            try {
                val json = withContext(Dispatchers.IO) { Backup.exportJson(App.db) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }
                toast("备份已导出")
            } catch (e: Exception) {
                toast("导出失败：${e.message}")
            }
        }
    }
    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) scope.launch {
            try {
                val csv = withContext(Dispatchers.IO) { Backup.exportCsv(App.db) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
                }
                toast("流水 CSV 已导出")
            } catch (e: Exception) {
                toast("导出失败：${e.message}")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } ?: throw IllegalStateException("无法读取文件")
                withContext(Dispatchers.IO) { Backup.importJson(App.db, text) }
                toast("导入成功")
            } catch (e: Exception) {
                toast("导入失败：${e.message}")
            }
        }
    }
    val billLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val plan = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("无法读取文件")
                    WeChatBill.plan(App.db, WeChatBill.rows(WeChatBill.decode(bytes)))
                }
                billPlan = plan
            } catch (e: Exception) {
                toast("账单读取失败：${e.message}")
            }
        }
    }
    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> toast(if (granted) "短信权限已开启" else "未授权，银行短信将无法自动记账") }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (!granted) toast("未授权，记账反馈和守护通知不会显示") }

    val wechatAccounts = accounts.filter { it.type == "WECHAT" && !it.archived }
    val alipayAccounts = accounts.filter { it.type == "ALIPAY" && !it.archived }
    val defaultWechat = App.prefs.getLong("default_wechat_account", 0L)
    val defaultAlipay = App.prefs.getLong("default_alipay_account", 0L)
    val wechatName = wechatAccounts.firstOrNull { it.id == defaultWechat }?.name
        ?: wechatAccounts.firstOrNull()?.let { "（自动）${it.name}" } ?: "未添加微信账户"
    val alipayName = alipayAccounts.firstOrNull { it.id == defaultAlipay }?.name
        ?: alipayAccounts.firstOrNull()?.let { "（自动）${it.name}" } ?: "未添加支付宝账户"

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Text("自动记账状态", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("精准模式（微信 / 支付宝在前台时才临时开启无障碍，离开立即关闭）", fontSize = 14.sp, color = Graphite)
                        Text(
                            when {
                                !preciseGranted -> "未授权 · 现在只靠通知和短信记账，微信前台付款可能漏记"
                                preciseBroken -> "已授权但系统没放开无障碍，点此查看"
                                preciseActive -> "运行中 · 无障碍临时开启中"
                                else -> "已就绪 · 银行等 App 不受影响"
                            },
                            fontSize = 11.sp,
                            color = when {
                                !preciseGranted -> Muted
                                preciseBroken -> Danger
                                else -> Lcd
                            }
                        )
                    }
                    TextButton(onClick = { showPrecise = true }) { Text(if (preciseGranted) "详情" else "去授权") }
                }
                Text(
                    "常驻无障碍会被银行 App 当成录屏风险拒绝登录，所以改成用时才开。不授权也能用，" +
                        "只是微信前台付款不弹通知时会漏记，可事后用下面的账单导入补。",
                    fontSize = 11.sp, color = Muted, lineHeight = 16.sp,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                StatusRow("读取微信/支付宝支付通知", listenerEnabled, listenerConnected, "去开启") {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                StatusRow("允许发送通知", notifGranted, true, "去开启") {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                }
                StatusRow("接收银行短信（可选）", smsGranted, true, "授权") {
                    smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                }
                StatusRow("忽略电池优化", batteryOk, true, "去设置") {
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    } catch (_: Exception) {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("后台守护服务", fontSize = 14.sp, color = Graphite)
                        Text(
                            if (running) "运行中 · 通知藏在通知栏静音区，减少被系统清理" else "未运行 · 开启后自动拉起",
                            fontSize = 11.sp, color = if (running) Lcd else Muted
                        )
                    }
                    Switch(
                        checked = guardEnabled,
                        onCheckedChange = {
                            guardEnabled = it
                            Guard.setEnabled(context, it)
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text("iQOO / OriginOS 额外设置（必做）", fontWeight = FontWeight.SemiBold, color = Graphite, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "1. i管家 → 实用工具 → 支付保险箱：关闭微信、支付宝的支付保险箱，否则支付页面会被隔离，无障碍读不到\n" +
                        "2. 设置 → 应用与权限 → 权限管理 → 自启动：允许「资金账本」\n" +
                        "3. 设置 → 电池 → 后台高耗电：允许「资金账本」\n" +
                        "4. 本 App 不在最近任务里显示卡片，划不到也就杀不掉；守护通知藏在通知栏静音区\n" +
                        "5. 若系统仍把它清理掉，打开一次 App 即自动恢复；无障碍只在微信 / 支付宝前台时临时开启，不再常驻，银行 App 不会提示录屏",
                    fontSize = 12.sp, color = Muted, lineHeight = 18.sp
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("默认账户", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    "微信零钱 / 支付宝余额、花呗的默认记账账户；用银行卡支付时按卡号后四位自动匹配",
                    fontSize = 11.sp, color = Muted
                )
                PickerRow("微信默认账户", wechatName) { if (wechatAccounts.isNotEmpty()) picker = "wechat" }
                PickerRow("支付宝默认账户", alipayName) { if (alipayAccounts.isNotEmpty()) picker = "alipay" }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("导入微信账单（补漏）", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "微信 → 我 → 服务 → 钱包 → 账单 → 右上角「常见问题」→ 下载账单 → 用于个人对账。" +
                        "邮箱收到压缩包后解压出 CSV，传到手机再在这里选择。\n" +
                        "已记过的按单号和时间金额自动去重，不会重复；只补流水，不改动余额。",
                    fontSize = 12.sp, color = Muted, lineHeight = 18.sp
                )
                TextButton(onClick = {
                    billLauncher.launch(arrayOf("text/*", "text/csv", "application/csv", "application/vnd.ms-excel", "*/*"))
                }) { Text("选择账单 CSV 文件") }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("排查工具", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text("自动记账没反应时，先看这里收到过什么页面/通知/短信", fontSize = 12.sp, color = Muted)
                TextButton(onClick = {
                    scope.launch {
                        diagLines = withContext(Dispatchers.IO) { DiagLog.read(context) }
                        showDiag = true
                    }
                }) { Text("查看诊断日志") }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("汇率与币价", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (lastUpdated > 0L) "更新于 ${fmtDay(lastUpdated)} ${fmtTime(lastUpdated)}" else "尚未获取",
                    fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { scope.launch { Rates.refresh(App.prefs) } },
                    enabled = !refreshing
                ) { Text(if (refreshing) "更新中…" else "刷新") }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("备份与恢复", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text("数据只存在本机，请定期导出备份", fontSize = 12.sp, color = Muted)
                TextButton(onClick = { exportJsonLauncher.launch("money-ledger-backup-${stamp()}.json") }) {
                    Text("导出完整备份（JSON）")
                }
                TextButton(onClick = { exportCsvLauncher.launch("money-ledger-txns-${stamp()}.csv") }) {
                    Text("导出流水表格（CSV）")
                }
                TextButton(onClick = { confirmImport = true }) { Text("导入备份（覆盖当前数据）", color = Danger) }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("分类与归类规则", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "支出按 商家/备注 里的关键词自动归类：我的关键词 > 手动改过的商家 > 内置关键词。点「规则」查看或添加",
                    fontSize = 11.sp, color = Muted, lineHeight = 16.sp
                )
                Spacer(Modifier.height(4.dp))
                categories.forEach { c ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(categoryColor(categories, c.id), CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, fontSize = 14.sp, color = Graphite)
                            val n = keywordRules.count { it.categoryId == c.id }
                            if (n > 0) Text("$n 条自定义关键词", fontSize = 11.sp, color = Lcd)
                        }
                        TextButton(onClick = { ruleCat = c }) { Text("规则") }
                        TextButton(onClick = { editingCat = c }) { Text("编辑") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newCat, onValueChange = { newCat = it },
                        label = { Text("新分类名") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        if (newCat.isNotBlank()) {
                            scope.launch {
                                repo.insertCategory(newCat.trim())
                                newCat = ""
                            }
                        }
                    }) { Text("添加") }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text("资金账本 v0.6.0 · 数据仅存本机", fontSize = 11.sp, color = Muted)
        Spacer(Modifier.height(24.dp))
    }

    if (showPrecise) {
        val adb = "adb shell pm grant com.yangtang.moneyledger android.permission.WRITE_SECURE_SETTINGS"
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { showPrecise = false },
            title = { Text("精准模式授权") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "两项都完成后，App 只在微信 / 支付宝处于前台时临时开启无障碍，一离开立刻关闭，银行 App 不再提示录屏。",
                        fontSize = 13.sp, color = Muted, lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("1. 使用情况访问", fontSize = 14.sp, color = Graphite)
                            Text("只用来判断当前前台应用是不是微信 / 支付宝", fontSize = 11.sp, color = Muted)
                        }
                        if (usageAccess) Text("已允许", fontSize = 12.sp, color = Lcd)
                        else TextButton(onClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            } catch (_: Exception) {
                                toast("请在系统设置里搜索「使用情况访问」并允许资金账本")
                            }
                        }) { Text("去开启") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("2. 修改系统设置", fontSize = 14.sp, color = Graphite)
                            Text("用来按需开关自己的无障碍，只能电脑授权一次", fontSize = 11.sp, color = Muted)
                        }
                        Text(if (secureSettings) "已授权" else "未授权", fontSize = 12.sp, color = if (secureSettings) Lcd else Danger)
                    }
                    if (!secureSettings) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "手机：设置 → 关于手机 → 连点「软件版本号」打开开发者选项 → 打开「USB 调试」，" +
                                "用数据线连电脑，手机上允许这台电脑调试。电脑装好 adb 后在命令行执行：",
                            fontSize = 12.sp, color = Muted, lineHeight = 17.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(adb, fontSize = 11.sp, color = Graphite, fontFamily = FontFamily.Monospace, lineHeight = 15.sp)
                        Row {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(adb)); toast("命令已复制") }) { Text("复制命令") }
                            TextButton(onClick = {
                                Guard.refresh(context)
                                toast(if (Guard.preciseAvailable(context)) "授权成功，精准模式已启用" else "还没检测到授权，执行完命令再点一次")
                            }) { Text("我已执行，重新检测") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPrecise = false }) { Text("关闭") } }
        )
    }

    ruleCat?.let { c -> CategoryRuleDialog(c) { ruleCat = null } }

    when (picker) {
        "wechat" -> PickerDialog("微信默认账户", wechatAccounts.map { it.name }, { i ->
            App.prefs.edit().putLong("default_wechat_account", wechatAccounts[i].id).apply()
            picker = null
        }, { picker = null })
        "alipay" -> PickerDialog("支付宝默认账户", alipayAccounts.map { it.name }, { i ->
            App.prefs.edit().putLong("default_alipay_account", alipayAccounts[i].id).apply()
            picker = null
        }, { picker = null })
    }

    billPlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { billPlan = null },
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
                            toast("已导入 $n 笔")
                            billPlan = null
                        }
                    }
                ) { Text("导入", color = Lcd) }
            },
            dismissButton = { TextButton(onClick = { billPlan = null }) { Text("取消") } }
        )
    }

    if (showDiag) {
        AlertDialog(
            onDismissRequest = { showDiag = false },
            title = { Text("诊断日志（最新在前）") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (diagLines.isEmpty()) {
                        Text("暂无日志。付一笔钱后再回来看；若始终为空，说明监听服务没在运行。", fontSize = 13.sp, color = Muted)
                    } else {
                        diagLines.forEach { line ->
                            Text(line, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Graphite, lineHeight = 15.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDiag = false }) { Text("关闭") } },
            dismissButton = {
                TextButton(onClick = {
                    DiagLog.clear(context)
                    diagLines = emptyList()
                }) { Text("清空", color = Danger) }
            }
        )
    }

    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text("导入备份") },
            text = { Text("导入会清空并覆盖当前所有账户、流水和分类。确定继续？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = false
                    importLauncher.launch(arrayOf("*/*"))
                }) { Text("继续", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("取消") } }
        )
    }

    editingCat?.let { c ->
        var catName by remember(c.id) { mutableStateOf(c.name) }
        AlertDialog(
            onDismissRequest = { editingCat = null },
            title = { Text("编辑分类") },
            text = {
                Column {
                    OutlinedTextField(value = catName, onValueChange = { catName = it }, singleLine = true)
                    TextButton(onClick = {
                        scope.launch {
                            repo.deleteCategory(c)
                            editingCat = null
                        }
                    }) { Text("删除分类（已记流水变为未分类）", color = Danger) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (catName.isNotBlank()) {
                        scope.launch {
                            App.db.categoryDao().update(c.copy(name = catName.trim()))
                            editingCat = null
                        }
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingCat = null }) { Text("取消") } }
        )
    }
}

/** 某个分类的归类规则：内置关键词只读；自定义关键词可删、可加（可选回填）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryRuleDialog(c: Category, onDismiss: () -> Unit) {
    val repo = App.repo
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val rules by repo.keywordRules.collectAsState(initial = emptyList())
    val mine = rules.filter { it.categoryId == c.id }
    val builtin = DefaultRules.RULES[c.name] ?: emptyList()
    var keyword by remember { mutableStateOf("") }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("「${c.name}」的归类规则") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("内置关键词（只读）", fontSize = 12.sp, color = Muted)
                Text(builtin.ifEmpty { listOf("无") }.joinToString("、"), fontSize = 12.sp, color = Graphite, lineHeight = 17.sp)
                Spacer(Modifier.height(10.dp))
                Text("我的关键词（优先级最高，点一下删除）", fontSize = 12.sp, color = Muted)
                if (mine.isEmpty()) Text("还没有", fontSize = 12.sp, color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    mine.forEach { r ->
                        InputChip(
                            selected = false,
                            onClick = { scope.launch { repo.deleteKeyword(r.keyword) } },
                            label = { Text(r.keyword, fontSize = 12.sp) },
                            trailingIcon = { Icon(Icons.Default.Close, "删除", Modifier.size(16.dp)) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = keyword, onValueChange = { keyword = it },
                    label = { Text("新关键词，如 星巴克 / 地铁") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "「添加并回填」会把已有的、商家或备注包含该词的未分类支出一起归到「${c.name}」",
                    fontSize = 11.sp, color = Muted, lineHeight = 16.sp
                )
                Spacer(Modifier.height(4.dp))
                Row {
                    TextButton(
                        enabled = keyword.isNotBlank(),
                        onClick = {
                            val k = keyword.trim()
                            scope.launch {
                                repo.applyKeyword(k, c.id, backfill = false)
                                keyword = ""
                                toast("已添加规则")
                            }
                        }
                    ) { Text("仅添加") }
                    TextButton(
                        enabled = keyword.isNotBlank(),
                        onClick = {
                            val k = keyword.trim()
                            scope.launch {
                                val n = repo.applyKeyword(k, c.id, backfill = true)
                                keyword = ""
                                toast(if (n > 0) "已添加规则，回填 $n 笔" else "已添加规则")
                            }
                        }
                    ) { Text("添加并回填", color = Lcd) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun StatusRow(title: String, ok: Boolean, connected: Boolean, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, color = Graphite)
            Text(
                when {
                    ok && connected -> "已开启"
                    ok -> "已授权，等待系统连接…"
                    else -> "未开启"
                },
                fontSize = 11.sp, color = if (ok && connected) Lcd else if (ok) Muted else Danger
            )
        }
        if (!ok) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun PickerRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 14.sp, color = Graphite, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.sp, color = Lcd)
    }
}
