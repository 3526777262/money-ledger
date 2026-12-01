package com.yangtang.moneyledger.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY sortOrder, id")
    fun all(): Flow<List<Account>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun byId(id: Long): Account?

    @Query("SELECT * FROM accounts WHERE type = :type AND archived = 0 ORDER BY id LIMIT 1")
    suspend fun firstOfType(type: String): Account?

    @Query("SELECT * FROM accounts WHERE bankKey = :bank AND archived = 0 ORDER BY id")
    suspend fun byBank(bank: String): List<Account>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int

    @Query("SELECT * FROM accounts")
    suspend fun allOnce(): List<Account>

    @Insert
    suspend fun insert(a: Account): Long

    @Update
    suspend fun update(a: Account)

    @Delete
    suspend fun delete(a: Account)

    @Query("DELETE FROM accounts")
    suspend fun clear()
}

@Dao
interface TxnDao {
    @Query("SELECT * FROM txns ORDER BY time DESC, id DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE time BETWEEN :start AND :end ORDER BY time DESC, id DESC")
    fun between(start: Long, end: Long): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE id = :id")
    suspend fun byId(id: Long): Txn?

    @Query("SELECT COUNT(*) FROM txns WHERE raw = :raw AND time BETWEEN :from AND :to")
    suspend fun countRaw(raw: String, from: Long, to: Long): Int

    @Query("SELECT COUNT(*) FROM txns WHERE raw = :raw")
    suspend fun countRawExact(raw: String): Int

    @Query("SELECT * FROM txns WHERE type = :type AND ABS(amount - :amount) < 0.005 AND time BETWEEN :from AND :to ORDER BY time DESC")
    suspend fun findSimilar(type: String, amount: Double, from: Long, to: Long): List<Txn>

    @Query("SELECT DISTINCT merchant FROM txns WHERE merchant != '' ORDER BY merchant")
    fun merchants(): Flow<List<String>>

    @Query("SELECT * FROM txns WHERE type = 'EXPENSE' AND categoryId IS NULL")
    suspend fun uncategorizedExpenses(): List<Txn>

    @Query("SELECT COUNT(*) FROM txns WHERE needsReview = 1 OR (type = 'EXPENSE' AND categoryId IS NULL)")
    fun pendingCount(): Flow<Int>

    @Query("UPDATE txns SET categoryId = :categoryId WHERE type = 'EXPENSE' AND categoryId IS NULL AND merchant = :merchant")
    suspend fun categorizeByMerchant(merchant: String, categoryId: Long)

    @Query("SELECT * FROM txns")
    suspend fun allOnce(): List<Txn>

    @Insert
    suspend fun insert(t: Txn): Long

    @Update
    suspend fun update(t: Txn)

    @Delete
    suspend fun delete(t: Txn)

    @Query("DELETE FROM txns")
    suspend fun clear()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    fun all(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    suspend fun allOnce(): List<Category>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert
    suspend fun insert(c: Category): Long

    @Update
    suspend fun update(c: Category)

    @Delete
    suspend fun delete(c: Category)

    @Query("DELETE FROM categories")
    suspend fun clear()
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM merchant_rules WHERE merchant = :merchant")
    suspend fun get(merchant: String): MerchantRule?

    @Query("SELECT * FROM merchant_rules")
    suspend fun allOnce(): List<MerchantRule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(r: MerchantRule)

    @Query("DELETE FROM merchant_rules")
    suspend fun clear()
}

@Dao
interface KeywordRuleDao {
    @Query("SELECT * FROM keyword_rules ORDER BY keyword")
    fun all(): Flow<List<KeywordRule>>

    @Query("SELECT * FROM keyword_rules ORDER BY keyword")
    suspend fun allOnce(): List<KeywordRule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(r: KeywordRule)

    @Query("DELETE FROM keyword_rules WHERE keyword = :keyword")
    suspend fun delete(keyword: String)

    @Query("DELETE FROM keyword_rules")
    suspend fun clear()
}