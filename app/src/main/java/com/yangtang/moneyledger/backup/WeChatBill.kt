package com.yangtang.moneyledger.backup

import androidx.room.withTransaction
import com.yangtang.moneyledger.App
import com.yangtang.moneyledger.data.AppDatabase
import com.yangtang.moneyledger.data.Routing
import com.yangtang.moneyledger.data.Txn
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

/** 微信「账单明细」CSV（我 → 服务 → 钱包 → 账单 → 下载账单 → 用于个人对账）。 */
object WeChatBill {

    class NotWeChatBill(message: String) : Exception(message)

    class BadPassword : Exception("需要解压密码")

    enum class Verdict { INSERT, DUP_EXACT, DUP_SIMILAR, NO_ACCOUNT, SKIP }

    data class Item(
        val verdict: Verdict,
        val txn: Txn? = null,
        val old: Txn? = null,
        val time: Long = 0L,
        val type: String = "",
        val amount: Double = 0.0,
        val merchant: String = "",
        val payMethod: String = "",
        val reason: String = ""
    )

    class Plan(val items: List<Item>) {
        val inserts get() = items.filter { it.verdict == Verdict.INSERT }
        val dupExact get() = items.count { it.verdict == Verdict.DUP_EXACT }
        val dupSimilar get() = items.count { it.verdict == Verdict.DUP_SIMILAR }
        val noAccount get() = items.filter { it.verdict == Verdict.NO_ACCOUNT }
        val skipped get() = items.count { it.verdict == Verdict.SKIP }
        val backfills get() = items.filter {
            it.verdict == Verdict.DUP_SIMILAR && it.old != null && it.old.merchant.isBlank() && it.merchant.isNotBlank()
        }
        val routeFills get() = items.count {
            it.verdict == Verdict.DUP_SIMILAR && it.old != null && it.old.type == "TRANSFER" &&
                it.old.toAccountId == null && it.txn?.toAccountId != null
        }
        val expense get() = inserts.filter { it.type == "EXPENSE" }.sumOf { it.amount }
        val income get() = inserts.filter { it.type == "INCOME" }.sumOf { it.amount }
        val transfers get() = inserts.count { it.type == "TRANSFER" }
        val from get() = inserts.minOfOrNull { it.time } ?: 0L
        val to get() = inserts.maxOfOrNull { it.time } ?: 0L
    }

    data class Row(val cells: Map<String, String>) {
        operator fun get(k: String): String = cells[k]?.trim() ?: ""
    }

    private val SKIP_STATUS = listOf("已关闭", "支付失败", "已全额退款", "已退款", "待支付", "待付款", "处理中", "提现中", "未支付", "未收钱", "已驳回")

    fun savedPassword(): String = App.prefs.getString("bill_zip_password", "") ?: ""

    fun savePassword(pw: String) {
        App.prefs.edit()
            .putString("bill_zip_password", pw)
            .putLong("bill_zip_password_at", System.currentTimeMillis())
            .apply()
    }

    fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    /** 邮箱发来的账单是加密 zip，直接解开取里面的 CSV，不需要用户手动解压。 */
    fun extractCsv(bytes: ByteArray, password: String?): String =
        decode(if (isZip(bytes)) unzip(bytes, password) else bytes)

    private fun unzip(bytes: ByteArray, password: String?): ByteArray {
        val tmp = File.createTempFile("bill", ".zip", App.ctx.cacheDir)
        try {
            tmp.writeBytes(bytes)
            val zip = if (password.isNullOrEmpty()) ZipFile(tmp) else ZipFile(tmp, password.toCharArray())
            val header = zip.fileHeaders.firstOrNull { !it.isDirectory && it.fileName.endsWith(".csv", ignoreCase = true) }
                ?: zip.fileHeaders.firstOrNull { !it.isDirectory }
                ?: throw NotWeChatBill("压缩包里没有找到账单文件")
            return zip.getInputStream(header).use { it.readBytes() }
        } catch (_: ZipException) {
            throw BadPassword()
        } finally {
            tmp.delete()
        }
    }

    fun decode(bytes: ByteArray): String {
        val bom = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
        val utf8 = String(bytes, bom, bytes.size - bom, Charsets.UTF_8)
        if (utf8.contains("交易时间")) return utf8
        val gbk = String(bytes, bom, bytes.size - bom, charset("GBK"))
        if (gbk.contains("交易时间")) return gbk
        throw NotWeChatBill("没找到「交易时间」表头，不是微信账单明细文件")
    }

    fun rows(text: String): List<Row> {
        val recs = records(text)
        val hi = recs.indexOfFirst { it.isNotEmpty() && it[0].trim() == "交易时间" }
        if (hi < 0) throw NotWeChatBill("没找到「交易时间」表头，不是微信账单明细文件")
        val header = recs[hi]
        val cols = header.map { h ->
            when {
                h.startsWith("交易时间") -> "time"
                h.startsWith("交易类型") -> "type"
                h.startsWith("交易对方") -> "cp"
                h.startsWith("商品") -> "product"
                h.startsWith("收/支") || h.startsWith("收支") -> "dir"
                h.startsWith("金额") -> "amount"
                h.startsWith("支付方式") -> "pay"
                h.startsWith("当前状态") || h.startsWith("状态") -> "status"
                h.startsWith("交易单号") -> "order"
                h.startsWith("备注") -> "remark"
                else -> null
            }
        }
        if ("time" !in cols || "amount" !in cols) throw NotWeChatBill("表头缺少「交易时间」或「金额」列")
        return recs.drop(hi + 1)
            .filter { it.size >= 3 && it[0].length >= 10 && it[0][0].isDigit() }
            .map { r ->
                Row(cols.indices.filter { cols[it] != null }.associate { cols[it]!! to r.getOrElse(it) { "" } })
            }
    }

    private fun records(text: String): List<List<String>> {
        val out = ArrayList<List<String>>()
        val row = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else inQuotes = false
                } else cur.append(c)
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> { row.add(cur.toString()); cur.setLength(0) }
                    '\r' -> {}
                    '\n' -> {
                        row.add(cur.toString()); cur.setLength(0)
                        out.add(row.toList()); row.clear()
                    }
                    else -> cur.append(c)
                }
            }
            i++
        }
        if (cur.isNotEmpty() || row.isNotEmpty()) {
            row.add(cur.toString())
            out.add(row.toList())
        }
        return out
    }

    private fun toAmount(s: String): Double? =
        s.replace("¥", "").replace("￥", "").replace(",", "").replace(" ", "").toDoubleOrNull()

    /** 只读：算出哪些会插入、哪些跳过，不写库、不动余额。 */
    suspend fun plan(db: AppDatabase, rows: List<Row>): Plan {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val items = ArrayList<Item>()
        val seenOrders = HashSet<String>()
        for (r in rows) {
            val time = try { fmt.parse(r["time"])?.time } catch (_: Exception) { null } ?: continue
            val status = r["status"]
            val dir = r["dir"]
            val rawType = r["type"]
            val amount = toAmount(r["amount"]) ?: continue
            val order = r["order"]
            val cp = r["cp"].let { if (it == "/" || it == "-") "" else it }
            val product = r["product"]
            val pay = r["pay"]
            val base = Item(Verdict.SKIP, time = time, merchant = cp, payMethod = pay, amount = amount)

            if (SKIP_STATUS.any { status.contains(it) }) {
                items.add(base.copy(reason = "状态：$status"))
                continue
            }
            var kind: String? = null
            var routePay = pay
            val type: String = when (dir) {
                "支出" -> "EXPENSE"
                "收入" -> "INCOME"
                else -> when {
                    rawType.contains("提现") || rawType.contains("转出") || rawType.contains("还款") -> {
                        kind = "WITHDRAW"; routePay = cp; "TRANSFER"
                    }
                    rawType.contains("充值") || rawType.contains("转入") -> {
                        kind = "RECHARGE"; routePay = cp; "TRANSFER"
                    }
                    else -> { items.add(base.copy(reason = "不计收支：$rawType")); continue }
                }
            }
            if (amount <= 0.0) {
                items.add(base.copy(reason = "金额为 0"))
                continue
            }
            val raw = "WX|$order"

            val route = Routing.resolve(routePay, "WECHAT", kind, strict = true)
            if (route.accountId == null) {
                items.add(base.copy(verdict = Verdict.NO_ACCOUNT, type = type, reason = routePay.ifBlank { "（无支付方式）" }))
                continue
            }
            val merchant = (if (type == "TRANSFER") rawType else cp.ifBlank { rawType }).take(40)
            val catId = if (type == "EXPENSE") App.repo.resolveCategory(merchant, product) else null
            val txn = Txn(
                accountId = route.accountId,
                type = type,
                amount = amount,
                merchant = merchant,
                categoryId = catId,
                note = product.take(60),
                time = time,
                source = "IMPORT",
                raw = raw,
                toAccountId = route.toAccountId,
                needsReview = (type == "TRANSFER" && route.toAccountId == null) || (type == "EXPENSE" && merchant.isBlank())
            )
            val built = Item(Verdict.INSERT, txn = txn, time = time, type = type, amount = amount, merchant = merchant, payMethod = pay)

            if (order.isNotBlank() && (db.txnDao().countRawExact(raw) > 0 || !seenOrders.add(order))) {
                items.add(built.copy(verdict = Verdict.DUP_EXACT))
                continue
            }
            val window = 5 * 60_000L
            val similar = db.txnDao().findSimilar(type, amount, time - window, time + window)
                .filter { it.currency == "CNY" }
                .minByOrNull { abs(it.time - time) }
            if (similar != null) {
                items.add(built.copy(verdict = Verdict.DUP_SIMILAR, old = similar))
                continue
            }
            items.add(built)
        }
        return Plan(items)
    }

    /** 不改余额：导入的是已经发生过的历史，当前余额已经包含了它们。 */
    suspend fun commit(db: AppDatabase, plan: Plan) {
        db.withTransaction {
            for (it in plan.items) {
                if (it.verdict == Verdict.INSERT && it.txn != null) {
                    db.txnDao().insert(it.txn)
                } else if (it.verdict == Verdict.DUP_SIMILAR && it.old != null && it.txn != null) {
                    val old = it.old
                    var u = old
                    if (old.merchant.isBlank() && it.merchant.isNotBlank()) {
                        u = u.copy(
                            merchant = it.merchant,
                            categoryId = if (old.type == "EXPENSE" && old.categoryId == null)
                                App.repo.resolveCategory(it.merchant, it.txn.note) else old.categoryId
                        )
                    }
                    if (old.type == "TRANSFER" && old.toAccountId == null && it.txn.toAccountId != null) {
                        u = u.copy(toAccountId = it.txn.toAccountId)
                    }
                    if (u != old) {
                        val settled = (u.type != "EXPENSE" || u.merchant.isNotBlank()) &&
                            (u.type != "TRANSFER" || u.toAccountId != null)
                        db.txnDao().update(u.copy(needsReview = if (settled) false else u.needsReview))
                    }
                }
            }
        }
    }
}
