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

    fun recentTxns(limit: Int = 500): Flow<List<Txn>> = db.txnDao().recent(limit)
    fun txnsBetween(start: Long, end: Long): Flow<List<Txn>> = db.txnDao().between(start, end)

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

    suspend fun record(t: Txn): Long? {
        if (t.raw.isNotBlank() &&
            db.txnDao().countRaw(t.raw, t.time - 10 * 60_000L, t.time + 10 * 60_000L) > 0
        ) return null
        var txn = t
        if (txn.categoryId == null && txn.merchant.isNotBlank()) {
            val rule = db.ruleDao().get(txn.merchant.trim())
            if (rule != null) txn = txn.copy(categoryId = rule.categoryId)
        }
        if (txn.type == "EXPENSE" && txn.merchant.isBlank()) {
            txn = txn.copy(needsReview = true)
        }
        return db.withTransaction {
            val id = db.txnDao().insert(txn)
            applyBalance(txn, 1)
            id
        }
    }

    suspend fun updateTxn(new: Txn) {
        val old = db.txnDao().byId(new.id) ?: return
        db.withTransaction {
            applyBalance(old, -1)
            db.txnDao().update(new)
            applyBalance(new, 1)
        }
        if (new.merchant.isNotBlank() && new.categoryId != null) {
            learnRule(new.merchant, new.categoryId)
        }
    }

    suspend fun deleteTxn(t: Txn) {
        db.withTransaction {
            applyBalance(t, -1)
            db.txnDao().delete(t)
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
        db.accountDao().update(acc.copy(balance = acc.balance + sign * delta))
        if (t.type == "TRANSFER" && t.toAccountId != null) {
            val to = db.accountDao().byId(t.toAccountId) ?: return
            db.accountDao().update(to.copy(balance = to.balance + sign * t.amount))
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
        }
    }
}