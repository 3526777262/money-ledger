package com.yangtang.moneyledger.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [Account::class, Txn::class, Category::class, MerchantRule::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun txnDao(): TxnDao
    abstract fun categoryDao(): CategoryDao
    abstract fun ruleDao(): RuleDao
}