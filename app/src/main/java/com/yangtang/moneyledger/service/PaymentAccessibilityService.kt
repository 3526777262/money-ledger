package com.yangtang.moneyledger.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.Routing
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.parse.PageParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 读微信 / 支付宝支付结果页。无障碍不再常驻：由 GuardService 在微信、支付宝进入前台时临时开启、离开即关闭，
 * 否则银行 App 会把它当成录屏风险拒绝登录。
 */
class PaymentAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanTask = Runnable { scan() }
    private var lastKey: String? = null
    private var lastKeyAt = 0L
    private var lastEmptyLogAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!Guard.enabled(this) || !Guard.preciseAvailable(this)) {
            DiagLog.append(this, "无障碍不是精准模式开的，自动关闭，避免银行 App 当成录屏拒绝登录")
            if (Build.VERSION.SDK_INT >= 33) disableSelf()
            return
        }
        Guard.accessibilityConnected.value = true
        handler.removeCallbacks(guardCheck)
        handler.postDelayed(guardCheck, 60_000L)
        handler.postDelayed(scanTask, 700)
    }

    private val guardCheck = object : Runnable {
        override fun run() {
            if (Guard.enabled(this@PaymentAccessibilityService) && !Guard.serviceRunning.value) {
                GuardService.start(this@PaymentAccessibilityService)
            }
            handler.postDelayed(this, GUARD_CHECK_MS)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg != WECHAT && pkg != ALIPAY) return
        handler.removeCallbacks(scanTask)
        handler.postDelayed(scanTask, 400)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        Guard.accessibilityConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(scanTask)
        handler.removeCallbacks(guardCheck)
        scope.cancel()
        super.onDestroy()
    }

    private fun scan() {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: ""
        if (pkg != WECHAT && pkg != ALIPAY) return
        val channel = if (pkg == WECHAT) "WECHAT" else "ALIPAY"

        val texts = ArrayList<String>()
        try {
            collect(root, texts)
        } catch (_: Exception) {
        }
        if (texts.isEmpty()) {
            val now = System.currentTimeMillis()
            if (now - lastEmptyLogAt > 60_000) {
                lastEmptyLogAt = now
                DiagLog.append(this, "无障碍: 窗口读不到任何文本（pkg=$pkg），若一直如此说明系统限制了无障碍读取")
            }
            return
        }

        val parsed = PageParser.parse(texts, pkg) ?: return
        val key = "${parsed.type}|${parsed.kind ?: ""}|${parsed.amount}|${parsed.merchant}"
        val now = System.currentTimeMillis()
        if (key == lastKey && now - lastKeyAt < 90_000) return
        lastKey = key
        lastKeyAt = now
        scope.launch { handle(parsed, channel, key) }
    }

    private fun collect(root: AccessibilityNodeInfo, out: MutableList<String>) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val n = queue.removeFirst()
            visited++
            if (!n.isPassword) {
                n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 80 }?.let { out.add(it) }
                n.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 80 }?.let { out.add(it) }
            }
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { queue.add(it) }
            }
        }
    }

    private suspend fun handle(p: PageParser.Parsed, channel: String, key: String) {
        val repo = App.repo
        val route = Routing.resolve(p.payMethod, channel, p.kind)
        if (route.accountId == null) {
            DiagLog.append(
                this,
                "无障碍[$channel] 找不到对应账户 type=${p.type} ¥${p.amount} 支付方式=${p.payMethod}"
            )
            return
        }
        val catId = if (p.type == "EXPENSE") repo.resolveCategory(p.merchant) else null
        val id = repo.record(
            Txn(
                accountId = route.accountId,
                type = p.type,
                amount = p.amount,
                merchant = p.merchant,
                categoryId = catId,
                note = "",
                time = p.time,
                source = "ACCESS",
                raw = "ACC|$key|${p.time}",
                toAccountId = route.toAccountId
            )
        )
        if (id == null) {
            DiagLog.append(this, "无障碍 疑似重复，跳过 ${p.type} ¥${p.amount} ${p.merchant}")
            return
        }
        val catName = catId?.let { repo.categoryById(it)?.name }
        DiagLog.append(
            this,
            "无障碍 已入账 ${p.type} ¥${p.amount} ${p.merchant}" +
                (if (catName != null) " [$catName]" else "") + " 支付方式=${p.payMethod}"
        )
        Notify.captured(this, p.type, p.amount, p.merchant, catName)
    }

    companion object {
        const val WECHAT = "com.tencent.mm"
        const val ALIPAY = "com.eg.android.AlipayGphone"
        private const val MAX_NODES = 1500
        private const val GUARD_CHECK_MS = 15 * 60_000L
    }
}
