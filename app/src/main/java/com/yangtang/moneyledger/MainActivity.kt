package com.yangtang.moneyledger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.yangtang.moneyledger.ui.AccountsScreen
import com.yangtang.moneyledger.ui.CardWhite
import com.yangtang.moneyledger.ui.Graphite
import com.yangtang.moneyledger.ui.Lcd
import com.yangtang.moneyledger.ui.MoneyTheme
import com.yangtang.moneyledger.ui.Muted
import com.yangtang.moneyledger.ui.SettingsScreen
import com.yangtang.moneyledger.ui.StatsScreen
import com.yangtang.moneyledger.ui.TxnsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MoneyTheme { MainScreen() }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun MainScreen() {
    val nav = rememberNavController()
    val tabs = listOf(
        Tab("accounts", "账户", Icons.Default.Home),
        Tab("txns", "流水", Icons.Default.List),
        Tab("stats", "统计", Icons.Default.DateRange),
        Tab("settings", "设置", Icons.Default.Settings)
    )
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    Scaffold(
        containerColor = com.yangtang.moneyledger.ui.Porcelain,
        bottomBar = {
            NavigationBar(containerColor = CardWhite) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo("accounts") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Lcd,
                            selectedTextColor = Lcd,
                            unselectedIconColor = Muted,
                            unselectedTextColor = Muted,
                            indicatorColor = com.yangtang.moneyledger.ui.Porcelain
                        )
                    )
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = "accounts", modifier = Modifier.padding(padding)) {
            composable("accounts") { AccountsScreen() }
            composable("txns") { TxnsScreen() }
            composable("stats") { StatsScreen() }
            composable("settings") { SettingsScreen() }
        }
    }
}