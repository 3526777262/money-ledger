package com.yangtang.moneyledger.data

import android.content.SharedPreferences
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow

class Repo(private val db: AppDatabase, private val prefs: SharedPreferences) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val accounts: Flow<List<Account>> = db.accountDao().all()
    val categories: Flow<List<Category>> = db.categoryDao().all()
    val merchants: Flow<List<String>> = db.txnDao().merchants()
    val keywordRules: Flow<List<KeywordRule>> = db.keywordRuleDao().all()

    fun recentTxns(limit: Int = 500): Flow<List<Txn>> = db.txnDao().recent(limit)
    fun txnsBetween(start: Long, end: Long): Flow<List<Txn>> = db.txnDao().between(start, end)
    val pendingCount: Flow<Int> = db.txnDao().pendingCount()

    suspend fun seed() {
        if (db.accountDao().count() == 0) {
            db.accountDao().insert(Account(name = "微信钱包", type = "WECHAT", currency = "CNY", sortOrder = 0))
            db.accountDao().insert(Account(name = "支付宝", type = "ALIPAY", currency = "CNY", sortOrder = 1))
        }
        if (db.categoryDao().count() == 0) {
            val presets = listOf("餐饮", "交通", "购物", "娱乐", "居住", "医疗", "学习", "人情", "其他")
            presets.forEachIndexed { i, name ->
                db.categoryDao().insert(Category(name = name, sortOrder = i))
            }
        }
    }

    private val similarWindow = 3 * 60_000L
    private val transferWindow = 5 * 60_000L

    /**
     * 返回 null 表示没插入（重复或已并入已有记录）。
     */
    suspend fun record(t: Txn): Long? {
        if (t.raw.isNotBlank() &&
            db.txnDao().countRaw(t.raw, t.time - 10 * 60_000L, t.time + 10 * 60_000L) > 0
        ) return null

        if (t.source != "MANUAL") {
            val similar = db.txnDao().findSimilar(t.type, t.amount, t.time - similarWindow, t.time + similarWindow)
                .filter { it.currency == t.currency }
            if (similar.firstOrNull()?.let { reconcile(t, it) } == true) return null

            if (t.type == "INCOME" || t.type == "EXPENSE") {
                val tr = db.txnDao().findSimilar("TRANSFER", t.amount, t.time - transferWindow, t.time + transferWindow)
                    .filter { it.currency == t.currency }
                if (tr.firstOrNull()?.let { linkIntoTransfer(t, it) } == true) return null
            }
            if (t.type == "TRANSFER") {
                val near = (db.txnDao().findSimilar("EXPENSE", t.amount, t.time - transferWindow, t.time + transferWindow) +
                    db.txnDao().findSimilar("INCOME", t.amount, t.time - transferWindow, t.time + transferWindow))
                    .filter { it.currency == t.currency }
                if (near.firstOrNull()?.let { absorbIntoTransfer(t, it) } == true) return null
            }
        }

        var txn = t
        if (txn.type == "EXPENSE" && txn.categoryId == null) {
            txn = txn.copy(categoryId = resolveCategory(txn.merchant, txn.note))
        }
        if (txn.type == "EXPENSE" && txn.merchant.isBlank()) txn = txn.copy(needsReview = true)
        if (txn.type == "TRANSFER" && txn.toAccountId == null) txn = txn.copy(needsReview = true)

        return db.withTransaction {
            val id = db.txnDao().insert(txn)
            applyBalance(txn, 1)
            id
        }
    }

    /** 同类型相似：补全旧记录的商家/转入账户，新记录不再插入。 */
    private suspend fun reconcile(n: Txn, old: Txn): Boolean {
        var updated = old
        if (old.merchant.isBlank() && n.merchant.isNotBlank()) {
            updated = updated.copy(merchant = n.merchant.trim())
            if (updated.type == "EXPENSE" && updated.categoryId == null) {
                updated = updated.copy(categoryId = resolveCategory(updated.merchant, updated.note))
            }
            if (updated.type == "EXPENSE" && updated.needsReview) updated = updated.copy(needsReview = false)
        }
        if (old.type == "TRANSFER" && old.toAccountId == null && n.toAccountId != null) {
            updated = updated.copy(toAccountId = n.toAccountId, needsReview = false)
            credit(n.toAccountId, n.amount, n.currency)
        }
        if (updated != old) db.txnDao().update(updated)
        return true
    }

    /** 新来的 INCOME/EXPENSE 其实是已有转账的一条腿。 */
    private suspend fun linkIntoTransfer(n: Txn, tr: Txn): Boolean {
        if (n.type == "INCOME" && tr.toAccountId == null) {
            db.txnDao().update(tr.copy(toAccountId = n.accountId, needsReview = false))
            credit(n.accountId, n.amount, n.currency)
            return true
        }
        if (n.type == "INCOME" && tr.toAccountId == n.accountId) return true
        if (n.type == "EXPENSE" && tr.accountId == n.accountId) return true
        return false
    }

    /** 新来的转账，其实已有短信记录了其中一条腿：把旧记录改写成转账并补齐另一端余额。 */
    private suspend fun absorbIntoTransfer(n: Txn, old: Txn): Boolean {
        if (old.type == "EXPENSE" && old.accountId == n.accountId) {
            val to = n.toAccountId
            db.txnDao().update(
                old.copy(
                    type = "TRANSFER", toAccountId = to,
                    merchant = old.merchant.ifBlank { n.merchant },
                    needsReview = to == null
                )
            )
            if (to != null) credit(to, n.amount, n.currency)
            return true
        }
        if (old.type == "INCOME" && old.accountId == n.toAccountId) {
            db.txnDao().update(
                old.copy(type = "TRANSFER", accountId = n.accountId, toAccountId = old.accountId, needsReview = false)
            )
            credit(n.accountId, -n.amount, n.currency)
            return true
        }
        return false
    }

    private suspend fun credit(accountId: Long, delta: Double, currency: String = "CNY") {
        val acc = db.accountDao().byId(accountId) ?: return
        val inAcc = Rates.convert(delta, currency, acc.currency) ?: return
        db.accountDao().update(acc.copy(balance = acc.balance + inAcc))
    }

    /** 分类优先级：用户自定义关键词 > 用户改过的商家 > 内置关键词；都不中则 null（「其他」只给用户明确选择）。 */
    suspend fun resolveCategory(merchant: String, note: String = ""): Long? {
        val m = merchant.trim()
        val text = "$m ${note.trim()}".lowercase()
        val custom = db.keywordRuleDao().allOnce()
        var bestCustom: Long? = null
        var bestCustomLen = 0
        for (r in custom) {
            val k = r.keyword.trim().lowercase()
            if (k.isNotEmpty() && k.length > bestCustomLen && k in text) {
                bestCustom = r.categoryId
                bestCustomLen = k.length
            }
        }
        if (bestCustom != null) return bestCustom
        if (m.isBlank()) return null
        db.ruleDao().get(m)?.let { return it.categoryId }
        val categories = db.categoryDao().allOnce()
        if (categories.isEmpty()) return null
        val idByName = categories.associateBy { it.name }
        var bestId: Long? = null
        var bestLen = 0
        for ((cat, keywords) in DefaultRules.RULES) {
            val id = idByName[cat]?.id ?: continue
            for (kw in keywords) {
                val k = kw.lowercase()
                if (k.length > bestLen && k in text) {
                    bestId = id
                    bestLen = k.length
                }
            }
        }
        return bestId
    }

    /** 待补全行一键归类：记这一笔 + 同商家其他未分类流水一起归；返回回填笔数。 */
    suspend fun assignCategory(txn: Txn, categoryId: Long): Int {
        var backfilled = 0
        db.withTransaction {
            db.txnDao().update(txn.copy(categoryId = categoryId, needsReview = txn.merchant.isBlank()))
            if (txn.merchant.isNotBlank()) {
                db.ruleDao().upsert(MerchantRule(txn.merchant.trim(), categoryId))
                backfilled = backfillByMerchant(txn.merchant.trim(), categoryId)
            }
        }
        return backfilled
    }

    private suspend fun backfillByMerchant(merchant: String, categoryId: Long): Int {
        val pending = db.txnDao().uncategorizedExpenses().filter { it.merchant.trim() == merchant }
        pending.forEach { db.txnDao().update(it.copy(categoryId = categoryId)) }
        return pending.size
    }

    /** 新增自定义关键词；backfill 时把商家/备注包含该词的未分类支出一起归。返回回填笔数。 */
    suspend fun applyKeyword(keyword: String, categoryId: Long, backfill: Boolean): Int {
        val k = keyword.trim()
        require(k.isNotEmpty()) { "关键词不能为空" }
        db.keywordRuleDao().upsert(KeywordRule(k, categoryId))
        if (!backfill) return 0
        val lower = k.lowercase()
        val pending = db.txnDao().uncategorizedExpenses()
            .filter { it.merchant.lowercase().contains(lower) || it.note.lowercase().contains(lower) }
        db.withTransaction { pending.forEach { db.txnDao().update(it.copy(categoryId = categoryId)) } }
        return pending.size
    }

    suspend fun deleteKeyword(keyword: String) = db.keywordRuleDao().delete(keyword)

    suspend fun updateTxn(new: Txn) {
        var n = new
        if (n.type == "EXPENSE" && n.categoryId == null) {
            n = n.copy(categoryId = resolveCategory(n.merchant, n.note))
        }
        if (n.type == "EXPENSE" && n.merchant.isBlank()) n = n.copy(needsReview = true)
        if (n.type == "TRANSFER" && n.toAccountId == null) n = n.copy(needsReview = true)
        val old = db.txnDao().byId(n.id) ?: return
        db.withTransaction {
            applyBalance(old, -1)
            db.txnDao().update(n)
            applyBalance(n, 1)
        }
        if (n.merchant.isNotBlank() && n.categoryId != null) {
            learnRule(n.merchant, n.categoryId!!)
        }
    }

    suspend fun deleteTxn(t: Txn) {
        db.withTransaction {
            applyBalance(t, -1)
            db.txnDao().delete(t)
        }
    }

    /** 撤销删除：原样放回并恢复余额，不走 record() 的去重。 */
    suspend fun restore(t: Txn) {
        db.withTransaction {
            db.txnDao().insert(t.copy(id = 0))
            applyBalance(t, 1)
        }
    }

    private suspend fun applyBalance(t: Txn, sign: Int) {
        val acc = db.accountDao().byId(t.accountId) ?: return
        val delta = when (t.type) {
            "EXPENSE" -> -t.amount
            "INCOME" -> t.amount
            "TRANSFER" -> -t.amount
            else -> 0.0
        }
        // 流水币种与账户币种不同时按当前汇率折算；缺价则不动余额，避免错记
        Rates.convert(delta, t.currency, acc.currency)?.let {
            db.accountDao().update(acc.copy(balance = acc.balance + sign * it))
        }
        if (t.type == "TRANSFER" && t.toAccountId != null) {
            val to = db.accountDao().byId(t.toAccountId) ?: return
            val received = t.toAmount ?: Rates.convert(t.amount, t.currency, to.currency)
            if (received != null) {
                db.accountDao().update(to.copy(balance = to.balance + sign * received))
            }
        }
    }

    suspend fun learnRule(merchant: String, categoryId: Long) {
        val key = merchant.trim()
        if (key.isNotEmpty()) db.ruleDao().upsert(MerchantRule(key, categoryId))
    }

    suspend fun setBalance(accountId: Long, balance: Double) {
        val acc = db.accountDao().byId(accountId) ?: return
        db.accountDao().update(acc.copy(balance = balance))
    }

    suspend fun accountById(id: Long): Account? = db.accountDao().byId(id)
    suspend fun categoryById(id: Long): Category? = db.categoryDao().allOnce().firstOrNull { it.id == id }
    suspend fun accountsByBank(bank: String): List<Account> = db.accountDao().byBank(bank)
    suspend fun firstAccountOfType(type: String): Account? = db.accountDao().firstOfType(type)
    suspend fun insertAccount(a: Account): Long = db.accountDao().insert(a)
    suspend fun updateAccount(a: Account) = db.accountDao().update(a)
    suspend fun deleteAccount(a: Account) = db.accountDao().delete(a)

    suspend fun insertCategory(name: String): Long =
        db.categoryDao().insert(Category(name = name, sortOrder = 99))

    suspend fun deleteCategory(c: Category) = db.categoryDao().delete(c)

    suspend fun allAccountsOnce() = db.accountDao().allOnce()
    suspend fun allTxnsOnce() = db.txnDao().allOnce()
    suspend fun allCategoriesOnce() = db.categoryDao().allOnce()
    suspend fun allRulesOnce() = db.ruleDao().allOnce()

    suspend fun clearAll() {
        db.withTransaction {
            db.txnDao().clear()
            db.accountDao().clear()
            db.categoryDao().clear()
            db.ruleDao().clear()
            db.keywordRuleDao().clear()
        }
    }
}