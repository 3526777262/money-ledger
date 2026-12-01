package com.yangtang.moneyledger.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Account::class, Txn::class, Category::class, MerchantRule::class, KeywordRule::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun txnDao(): TxnDao
    abstract fun categoryDao(): CategoryDao
    abstract fun ruleDao(): RuleDao
    abstract fun keywordRuleDao(): KeywordRuleDao

    companion object {
        /** v1 → v2：新增用户自定义关键词规则表。老数据原样保留。 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `keyword_rules` (" +
                        "`keyword` TEXT NOT NULL, `categoryId` INTEGER NOT NULL, PRIMARY KEY(`keyword`))"
                )
            }
        }
    }
}
