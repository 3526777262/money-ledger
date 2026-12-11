package com.yangtang.moneyledger.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.PKG_ALIPAY
import com.yangtang.moneyledger.data.PKG_WECHAT
import com.yangtang.moneyledger.data.Routing
import com.yangtang.moneyledger.data.Txn
import com.yangtang.moneyledger.parse.PageParser
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 截图补漏：监听截图目录，新截图在本机做文字识别，认出支付结果页就入账。
 * 不读屏、不录屏、不上传； bitmap 与识别文本用完即丢，只留流水字段。
 */
object ShotCapture {
    const val PREF_ENABLED = "shot_enabled"

    private val observers = mutableListOf<FileObserver>()
    private val done = HashSet<String>()

    // 账本自身界面截图绝不能入账：否则会把日小计/KPI 当成新付款，自我循环
    private val SELF_UI_MARKERS = listOf(
        "资金账本", "总资产", "最近流水", "账户管理", "待补全", "本月支出", "今日支出",
        "分类占比", "商家排行榜", "备份与恢复", "应用更新", "诊断日志", "汇率/币价更新于"
    )
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences("money-ledger", Context.MODE_PRIVATE)
            .getBoolean(PREF_ENABLED, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences("money-ledger", Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, on).apply()
        sync(context)
    }

    fun granted(context: Context): Boolean = ContextCompat.checkSelfPermission(
        context,
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
    ) == PackageManager.PERMISSION_GRANTED

    fun sync(context: Context) {
        stop()
        if (!enabled(context) || !granted(context)) return
        val dirs = listOf(
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Screenshots"),
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Screenshots")
        )
        for (d in dirs) {
            if (!d.isDirectory) continue
            @Suppress("DEPRECATION")
            val o = object : FileObserver(d.absolutePath, CLOSE_WRITE or MOVED_TO) {
                override fun onEvent(event: Int, path: String?) {
                    if (path == null) return
                    val f = File(d, path)
                    if (!f.isFile) return
                    synchronized(done) { if (!done.add(f.absolutePath)) return }
                    App.repo.scope.launch { handle(context.applicationContext, f) }
                }
            }
            o.startWatching()
            observers.add(o)
        }
        DiagLog.append(context, "截图识别: 监听 ${observers.size} 个截图目录")
    }

    fun stop() {
        observers.forEach { it.stopWatching() }
        observers.clear()
    }

    private suspend fun handle(context: Context, f: File) {
        try {
            if (System.currentTimeMillis() - f.lastModified() > 60_000L) return
            val bmp = decode(f) ?: return
            val text = try {
                Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), 15, TimeUnit.SECONDS).text
            } catch (e: Exception) {
                DiagLog.append(context, "[截图] 识别失败 ${e.javaClass.simpleName}")
                return
            } finally {
                bmp.recycle()
            }
            val lines = text.split("\n").map { it.trim() }.filter { it.isNotBlank() }
            val joined = lines.joinToString(" ")
            if (SELF_UI_MARKERS.any { it in joined }) {
                DiagLog.append(context, "[截图] ${f.name} 是账本自身界面，忽略")
                return
            }
            val pkg = if ("支付宝" in joined || "Alipay" in joined) PKG_ALIPAY else PKG_WECHAT
            val p = PageParser.parse(lines, pkg)
            if (p == null) {
                DiagLog.append(context, "[截图] ${f.name} 不是支付结果页，忽略")
                return
            }
            val repo = App.repo
            val route = Routing.resolve(p.payMethod, p.channel, p.kind)
            val acc = route.accountId?.let { repo.accountById(it) }
            if (acc == null) {
                DiagLog.append(context, "[截图] 找不到对应账户，未入账 ${p.type} ¥${p.amount} 支付方式=${p.payMethod}")
                return
            }
            val catId = if (p.type == "EXPENSE") repo.resolveCategory(p.merchant) else null
            val id = repo.record(
                Txn(
                    accountId = acc.id,
                    type = p.type,
                    amount = p.amount,
                    merchant = p.merchant,
                    categoryId = catId,
                    time = p.time,
                    source = "SHOT",
                    raw = "SHOT|${f.name}",
                    toAccountId = route.toAccountId
                )
            )
            if (id == null) {
                DiagLog.append(context, "[截图] 疑似重复，跳过 ${p.type} ¥${p.amount}")
                return
            }
            val catName = catId?.let { repo.categoryById(it)?.name }
            DiagLog.append(context, "[截图] 已入账 id=$id ${p.type} ¥${p.amount} ${p.merchant}")
            Notify.captured(context, p.type, p.amount, p.merchant, catName)
        } catch (e: Exception) {
            DiagLog.append(context, "[截图] 处理失败 ${e.javaClass.simpleName}")
        }
    }

    private fun decode(f: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
        return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}