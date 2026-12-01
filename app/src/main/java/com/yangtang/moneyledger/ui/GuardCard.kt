package com.yangtang.moneyledger.ui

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

/** 只在通道出问题时显示：精准模式被系统卡住 / 通知读取未开 / 守护未运行；全部正常则整张不出现。 */
@Composable
fun GuardStatusCard(onClick: () -> Unit) {
    val context = LocalContext.current
    val listenerEnabled by Guard.listenerEnabled.collectAsState()
    val listenerConnected by Guard.listenerConnected.collectAsState()
    val running by Guard.serviceRunning.collectAsState()
    val sms by Guard.smsGranted.collectAsState()
    val granted by Guard.preciseGranted.collectAsState()
    val active by Guard.accessibilityWanted.collectAsState()
    val broken by Guard.preciseBroken.collectAsState()

    val guardWanted = Guard.enabled(context)
    val problems = listOfNotNull(
        if (broken) "精准模式开不了无障碍" else null,
        if (!listenerEnabled) "通知读取未开启" else null,
        if (guardWanted && !running) "后台守护未运行" else null
    )
    if (problems.isEmpty()) return

    Spacer(Modifier.height(12.dp))
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = CardWhite)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("自动记账", fontSize = 12.sp, color = Muted)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        problems.joinToString("，"),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Danger
                    )
                }
                Text("去处理", color = Lcd, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Dot(
                    "精准",
                    when {
                        !granted -> "未授权"
                        active -> "运行中"
                        else -> "待命"
                    },
                    if (granted) Lcd else Muted
                )
                Dot("通知", listenerText(listenerEnabled, listenerConnected), listenerColor(listenerEnabled, listenerConnected))
                Dot("守护", if (running) "已开启" else "未开启", if (running) Lcd else Danger)
                Dot("短信", if (sms) "已开启" else "可选", if (sms) Lcd else Muted)
            }
        }
    }
}

private fun listenerText(enabled: Boolean, connected: Boolean): String = when {
    enabled && connected -> "已开启"
    enabled -> "待连接"
    else -> "未开启"
}

private fun listenerColor(enabled: Boolean, connected: Boolean): Color = when {
    enabled && connected -> Lcd
    enabled -> Muted
    else -> Danger
}

@Composable
private fun Dot(label: String, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(8.dp)) { drawCircle(color) }
        Spacer(Modifier.size(5.dp))
        Text(label, fontSize = 12.sp, color = Graphite)
        Spacer(Modifier.size(3.dp))
        Text(text, fontSize = 11.sp, color = color)
    }
}
