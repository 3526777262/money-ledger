package com.yangtang.moneyledger.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.backup.Backup
import com.yangtang.moneyledger.data.Category
import com.yangtang.moneyledger.data.Rates
import com.yangtang.moneyledger.service.DiagLog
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
    val lastUpdated by Rates.lastUpdated.collectAsState()
    val refreshing by Rates.refreshing.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val notifEnabled = remember(resumeTick) {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
    val smsGranted = remember(resumeTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    }
    val batteryOk = remember(resumeTick) {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .isIgnoringBatteryOptimizations(context.packageName)
    }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()
    fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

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
    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> toast(if (granted) "短信权限已开启" else "未授权，银行短信将无法自动记账") }

    var confirmImport by remember { mutableStateOf(false) }
    var newCat by remember { mutableStateOf("") }
    var editingCat by remember { mutableStateOf<Category?>(null) }
    var showDiag by remember { mutableStateOf(false) }
    var diagLines by remember { mutableStateOf<List<String>>(emptyList()) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Text("自动记账权限", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                PermissionRow("读取微信/支付宝支付通知", notifEnabled, "去开启") {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                PermissionRow("接收银行短信", smsGranted, "授权") {
                    smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                }
                PermissionRow("忽略电池优化", batteryOk, "去设置") {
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
            }
        }
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text("iQOO / OriginOS 额外保活（必做）", fontWeight = FontWeight.SemiBold, color = Graphite, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "1. 设置 → 应用与权限 → 权限管理 → 自启动：允许「资金账本」\n" +
                        "2. 设置 → 电池 → 后台高耗电：允许「资金账本」\n" +
                        "3. 最近任务界面下拉本 App 卡片，加锁防清理",
                    fontSize = 12.sp, color = Muted, lineHeight = 18.sp
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("排查工具", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                Text("自动记账没反应时，先看这里收到过什么通知/短信", fontSize = 12.sp, color = Muted)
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
        Text("分类管理", fontWeight = FontWeight.SemiBold, color = Graphite)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardWhite)) {
            Column(Modifier.padding(16.dp)) {
                categories.forEach { c ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name, fontSize = 14.sp, color = Graphite, modifier = Modifier.weight(1f))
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
        Text("资金账本 v0.2.0 · 数据仅存本机", fontSize = 11.sp, color = Muted)
        Spacer(Modifier.height(24.dp))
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

@Composable
private fun PermissionRow(title: String, ok: Boolean, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, color = Graphite)
            Text(if (ok) "已开启" else "未开启", fontSize = 11.sp, color = if (ok) Lcd else Danger)
        }
        if (!ok) TextButton(onClick = onAction) { Text(action) }
    }
}
