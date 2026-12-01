package com.yangtang.moneyledger

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.yangtang.moneyledger.service.Guard
import com.yangtang.moneyledger.ui.AccountsScreen
import com.yangtang.moneyledger.ui.CardWhite
import com.yangtang.moneyledger.ui.Graphite
import com.yangtang.moneyledger.ui.HomeScreen
import com.yangtang.moneyledger.ui.Lcd
import com.yangtang.moneyledger.ui.MoneyTheme
import com.yangtang.moneyledger.ui.Muted
import com.yangtang.moneyledger.ui.QuickAddSheet
import com.yangtang.moneyledger.ui.SettingsScreen
import com.yangtang.moneyledger.ui.StatsScreen
import com.yangtang.moneyledger.ui.TxnsScreen

class MainActivity : ComponentActivity() {
    private val startTab = mutableStateOf<String?>(null)
    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { Guard.refresh(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startTab.value = intent?.getStringExtra("tab")
        setContent {
            MoneyTheme {
                MainScreen(startTab.value) { startTab.value = null }
            }
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        startTab.value = intent.getStringExtra("tab")
    }

    override fun onStart() {
        super.onStart()
        Guard.selfHeal(this)
    }

    override fun onResume() {
        super.onResume()
        Guard.refresh(this)
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun MainScreen(startTab: String? = null, onTabHandled: () -> Unit = {}) {
    val nav = rememberNavController()
    val tabs = listOf(
        Tab("home", "总览", Icons.Default.Home),
        Tab("txns", "流水", Icons.Default.List),
        Tab("stats", "统计", Icons.Default.DateRange),
        Tab("settings", "设置", Icons.Default.Settings)
    )
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    var filterRequest by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var showAdd by remember { mutableStateOf(false) }

    fun openTab(route: String) {
        nav.navigate(route) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(startTab) {
        if (startTab != null && tabs.any { it.route == startTab }) {
            openTab(startTab)
            onTabHandled()
        }
    }

    Scaffold(
        containerColor = com.yangtang.moneyledger.ui.Porcelain,
        bottomBar = {
            NavigationBar(containerColor = CardWhite) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = { openTab(tab.route) },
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
        },
        floatingActionButton = {
            if (current == "home") {
                FloatingActionButton(onClick = { showAdd = true }, containerColor = Lcd) {
                    Icon(Icons.Default.Add, "记一笔", tint = CardWhite)
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") {
                HomeScreen(
                    onOpenPending = {
                        filterRequest = "REVIEW" to System.currentTimeMillis()
                        openTab("txns")
                    },
                    onOpenAll = {
                        filterRequest = "ALL" to System.currentTimeMillis()
                        openTab("txns")
                    },
                    onOpenAccounts = { nav.navigate("accounts") },
                    onOpenSettings = { openTab("settings") }
                )
            }
            composable("accounts") { AccountsScreen(onBack = { nav.popBackStack() }) }
            composable("txns") { TxnsScreen(filterRequest) }
            composable("stats") { StatsScreen() }
            composable("settings") { SettingsScreen() }
        }
    }

    if (showAdd) QuickAddSheet { showAdd = false }
}
