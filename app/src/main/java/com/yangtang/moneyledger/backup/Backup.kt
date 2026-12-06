package com.yangtang.moneyledger.backup

import com.yangtang.moneyledger.data.Account
import com.yangtang.moneyledger.data.AppDatabase
import com.yangtang.moneyledger.data.Category
import com.yangtang.moneyledger.data.KeywordRule
import com.yangtang.moneyledger.data.MerchantRule
import com.yangtang.moneyledger.data.Txn
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Backup {

    suspend fun exportJson(db: AppDatabase): String {
        val root = JSONObject()
        root.put("app", "money-ledger")
        root.put("version", 2)
        root.put("exportedAt", System.currentTimeMillis())

        val accounts = JSONArray()
        for (a in db.accountDao().allOnce()) {
            accounts.put(JSONObject().apply {
                put("id", a.id); put("name", a.name); put("type", a.type)
                put("currency", a.currency); put("bankKey", a.bankKey ?: JSONObject.NULL)
                put("cardTail", a.cardTail ?: JSONObject.NULL); put("balance", a.balance)
                put("sortOrder", a.sortOrder); put("archived", a.archived)
            })
        }
        root.put("accounts", accounts)

        val txns = JSONArray()
        for (t in db.txnDao().allOnce()) {
            txns.put(JSONObject().apply {
                put("id", t.id); put("accountId", t.accountId); put("type", t.type)
                put("amount", t.amount); put("merchant", t.merchant)
                put("categoryId", t.categoryId ?: JSONObject.NULL); put("note", t.note)
                put("time", t.time); put("source", t.source); put("raw", t.raw)
                put("toAccountId", t.toAccountId ?: JSONObject.NULL)
                put("needsReview", t.needsReview)
                put("currency", t.currency)
                put("toAmount", t.toAmount ?: JSONObject.NULL)
            })
        }
        root.put("txns", txns)

        val cats = JSONArray()
        for (c in db.categoryDao().allOnce()) {
            cats.put(JSONObject().apply {
                put("id", c.id); put("name", c.name); put("sortOrder", c.sortOrder)
            })
        }
        root.put("categories", cats)

        val rules = JSONArray()
        for (r in db.ruleDao().allOnce()) {
            rules.put(JSONObject().apply {
                put("merchant", r.merchant); put("categoryId", r.categoryId)
            })
        }
        root.put("rules", rules)

        val keywords = JSONArray()
        for (k in db.keywordRuleDao().allOnce()) {
            keywords.put(JSONObject().apply {
                put("keyword", k.keyword); put("categoryId", k.categoryId)
            })
        }
        root.put("keywordRules", keywords)
        return root.toString(2)
    }

    suspend fun importJson(db: AppDatabase, text: String) {
        val root = JSONObject(text)
        require(root.optString("app") == "money-ledger") { "不是资金账本的备份文件" }

        val accounts = mutableListOf<Account>()
        val accArr = root.getJSONArray("accounts")
        for (i in 0 until accArr.length()) {
            val o = accArr.getJSONObject(i)
            accounts.add(
                Account(
                    id = o.getLong("id"), name = o.getString("name"), type = o.getString("type"),
                    currency = o.optString("currency", "CNY"),
                    bankKey = o.optString("bankKey", "").ifBlank { null },
                    cardTail = o.optString("cardTail", "").ifBlank { null },
                    balance = o.optDouble("balance", 0.0),
                    sortOrder = o.optInt("sortOrder", 0),
                    archived = o.optBoolean("archived", false)
                )
            )
        }
        val cats = mutableListOf<Category>()
        val catArr = root.getJSONArray("categories")
        for (i in 0 until catArr.length()) {
            val o = catArr.getJSONObject(i)
            cats.add(Category(id = o.getLong("id"), name = o.getString("name"), sortOrder = o.optInt("sortOrder", 0)))
        }
        val txns = mutableListOf<Txn>()
        val txnArr = root.getJSONArray("txns")
        for (i in 0 until txnArr.length()) {
            val o = txnArr.getJSONObject(i)
            txns.add(
                Txn(
                    id = o.getLong("id"), accountId = o.getLong("accountId"), type = o.getString("type"),
                    amount = o.getDouble("amount"), merchant = o.optString("merchant", ""),
                    categoryId = if (o.isNull("categoryId")) null else o.optLong("categoryId"),
                    note = o.optString("note", ""), time = o.getLong("time"),
                    source = o.optString("source", "IMPORT"), raw = o.optString("raw", ""),
                    toAccountId = if (o.isNull("toAccountId")) null else o.optLong("toAccountId"),
                    needsReview = o.optBoolean("needsReview", false),
                    currency = o.optString("currency", "CNY"),
                    toAmount = if (o.isNull("toAmount")) null else o.optDouble("toAmount")
                )
            )
        }
        val rules = mutableListOf<MerchantRule>()
        val ruleArr = root.optJSONArray("rules") ?: JSONArray()
        for (i in 0 until ruleArr.length()) {
            val o = ruleArr.getJSONObject(i)
            rules.add(MerchantRule(o.getString("merchant"), o.getLong("categoryId")))
        }
        // v1 备份没有 keywordRules，按空处理
        val keywords = mutableListOf<KeywordRule>()
        val kwArr = root.optJSONArray("keywordRules") ?: JSONArray()
        for (i in 0 until kwArr.length()) {
            val o = kwArr.getJSONObject(i)
            keywords.add(KeywordRule(o.getString("keyword"), o.getLong("categoryId")))
        }

        db.txnDao().clear()
        db.accountDao().clear()
        db.categoryDao().clear()
        db.ruleDao().clear()
        db.keywordRuleDao().clear()
        cats.forEach { db.categoryDao().insert(it) }
        accounts.forEach { db.accountDao().insert(it) }
        txns.forEach { db.txnDao().insert(it) }
        rules.forEach { db.ruleDao().upsert(it) }
        keywords.forEach { db.keywordRuleDao().upsert(it) }
    }

    suspend fun exportCsv(db: AppDatabase): String {
        val accounts = db.accountDao().allOnce().associateBy { it.id }
        val cats = db.categoryDao().allOnce().associateBy { it.id }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val sb = StringBuilder()
        sb.appendLine("时间,类型,账户,币种,金额,商家,分类,备注,来源")
        val typeNames = mapOf("EXPENSE" to "支出", "INCOME" to "收入", "TRANSFER" to "转账")
        for (t in db.txnDao().allOnce().sortedByDescending { it.time }) {
            val acc = accounts[t.accountId]
            val row = listOf(
                fmt.format(Date(t.time)),
                typeNames[t.type] ?: t.type,
                acc?.name ?: "",
                t.currency,
                String.format(Locale.US, "%.2f", t.amount),
                t.merchant,
                t.categoryId?.let { cats[it]?.name } ?: "",
                t.note,
                t.source
            )
            sb.appendLine(row.joinToString(",") { csvEscape(it) })
        }
        return sb.toString()
    }

    private fun csvEscape(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n')) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s
}