package com.yangtang.moneyledger.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val currency: String = "CNY",
    val bankKey: String? = null,
    val cardTail: String? = null,
    val balance: Double = 0.0,
    val sortOrder: Int = 0,
    val archived: Boolean = false
)

@Entity(tableName = "txns")
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val type: String,
    val amount: Double,
    val merchant: String = "",
    val categoryId: Long? = null,
    val note: String = "",
    val time: Long,
    val source: String,
    val raw: String = "",
    val toAccountId: Long? = null,
    val needsReview: Boolean = false,
    val currency: String = "CNY",
    /** 跨币种转账时转入账户实际收到的金额（转入账户币种）；null 表示同额或按汇率折算。 */
    val toAmount: Double? = null
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0
)

@Entity(tableName = "merchant_rules", primaryKeys = ["merchant"])
data class MerchantRule(
    val merchant: String,
    val categoryId: Long
)

@Entity(tableName = "keyword_rules", primaryKeys = ["keyword"])
data class KeywordRule(
    val keyword: String,
    val categoryId: Long
)