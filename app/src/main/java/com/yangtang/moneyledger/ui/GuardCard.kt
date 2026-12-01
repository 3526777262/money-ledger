package com.yangtang.moneyledger.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.service.Guard

/** 只在通道出问题时显示：无障碍被关 / 通知读取未开 / 守护未运行；全部正常则整张不出现。 */
@Composable
fun GuardStatusCard(onClick: () -> Unit) {
    val context = LocalContext.current
    val accEnabled by Guard.accessibilityEnabled.collectAsState()
    val accConnected by Guard.accessibilityConnected.collectAsState()
    val listenerEnabled by Guard.listenerEnabled.collectAsState()
    val listenerConnected by Guard.listenerConnected.collectAsState()
    val running by Guard.serviceRunning.collectAsState()
    val sms by Guard.smsGranted.collectAsState()

    val guardWanted = Guard.enabled(context)
    val problems = listOfNotNull(
        if (!accEnabled) "无障碍读取未开启" else null,
        if (!listenerEnabled) "通知读取未开启" else null,
        if (guardWanted && !running) "后台守护未运行" else null
    )
    if (problems.isEmpty()) return

    val accOff = !accEnabled
    val accKilled = accOff && Guard.accessEverConnected(context)
    val open: () -> Unit = {
        if (accOff) {
            try {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
                onClick()
            }
        } else onClick()
    }

    Spacer(Modifier.height(12.dp))
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = open),
        colors = CardDefaults.cardColors(containerColor = CardWhite)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("自动记账", fontSize = 12.sp, color = Muted)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        when {
                            accKilled -> "无障碍读取已被系统关闭，点此恢复"
                            problems.size == 1 -> problems.first()
                            else -> problems.joinToString("，")
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Danger
                    )
                }
                Text(
                    when {
                        accKilled -> "去恢复"
                        accOff -> "去开启"
                        else -> "去处理"
                    },
                    color = if (accOff) Danger else Lcd, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Dot("无障碍", state(accEnabled, accConnected))
                Dot("通知", state(listenerEnabled, listenerConnected))
                Dot("守护", if (running) 2 else 0)
                Dot("短信", if (sms) 2 else 1)
            }
        }
    }
}

private fun state(enabled: Boolean, connected: Boolean): Int = when {
    enabled && connected -> 2
    enabled -> 1
    else -> 0
}

@Composable
private fun Dot(label: String, state: Int) {
    val (color, text) = when (state) {
        2 -> Lcd to "已开启"
        1 -> Color(0xFFE0A458) to "待连接"
        else -> Danger to "未开启"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(8.dp)) { drawCircle(color) }
        Spacer(Modifier.size(5.dp))
        Text(label, fontSize = 12.sp, color = Graphite)
        Spacer(Modifier.size(3.dp))
        Text(text, fontSize = 11.sp, color = color)
    }
}
