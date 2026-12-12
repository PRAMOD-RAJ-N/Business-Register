package com.personal.businessbook.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM account ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT * FROM account ORDER BY sortOrder, id")
    suspend fun getAll(): List<Account>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM account WHERE kind = :kind")
    suspend fun maxSortOrder(kind: AccountKind): Int

    @Insert
    suspend fun insert(account: Account): Long

    @Update
    suspend fun update(accounts: List<Account>)
}

@Dao
abstract class EntryDao {
    /** Dates (epoch days) that have a saved daily entry: calendar dots. */
    @Query("SELECT date FROM day_entry")
    abstract fun observeDates(): Flow<List<Long>>

    @Transaction
    @Query("SELECT * FROM day_entry WHERE date BETWEEN :start AND :end ORDER BY date DESC")
    abstract fun observeRange(start: Long, end: Long): Flow<List<DayWithAmounts>>

    @Transaction
    @Query("SELECT * FROM day_entry WHERE date = :date LIMIT 1")
    abstract suspend fun getByDate(date: Long): DayWithAmounts?

    @Query("SELECT id FROM day_entry WHERE date = :date LIMIT 1")
    protected abstract suspend fun idForDate(date: Long): Long?

    @Query("SELECT checked FROM day_entry WHERE id = :id")
    protected abstract suspend fun isChecked(id: Long): Boolean?

    /** Month tab tick. */
    @Query("UPDATE day_entry SET checked = :checked WHERE date = :date")
    abstract suspend fun setChecked(date: Long, checked: Boolean)

    @Insert
    protected abstract suspend fun insertEntry(entry: DayEntry): Long

    @Update
    protected abstract suspend fun updateEntry(entry: DayEntry)

    @Insert
    protected abstract suspend fun insertAmounts(rows: List<DayAmount>)

    @Insert
    protected abstract suspend fun insertOtherSources(rows: List<DayOtherSource>)

    @Query("DELETE FROM day_other_source WHERE entryId = :entryId")
    protected abstract suspend fun clearOtherSources(entryId: Long)

    @Query("DELETE FROM day_amount WHERE entryId = :entryId")
    protected abstract suspend fun clearAmounts(entryId: Long)

    @Insert
    protected abstract suspend fun insertItems(rows: List<ExpenseItem>)

    @Query("DELETE FROM expense_item WHERE entryId = :entryId")
    protected abstract suspend fun clearItems(entryId: Long)

    @Query("DELETE FROM expense_item WHERE entryId IN (SELECT id FROM day_entry WHERE date < :cutoff)")
    protected abstract suspend fun deleteItemsBefore(cutoff: Long)

    @Query("DELETE FROM day_entry WHERE id = :entryId")
    protected abstract suspend fun deleteEntryRow(entryId: Long)

    @Query("DELETE FROM day_amount WHERE entryId IN (SELECT id FROM day_entry WHERE date < :cutoff)")
    protected abstract suspend fun deleteAmountsBefore(cutoff: Long)

    @Query("DELETE FROM day_entry WHERE date < :cutoff")
    protected abstract suspend fun deleteEntriesBefore(cutoff: Long): Int

    /**
     * Saves one day. If [entry] has no id but the date already exists, that record is updated,
     * so there can never be two records for the same date. The Month tab tick of an existing day is kept.
     * [sources] = other type id -> (UPI account id -> part that came through it); the rest of the amount is Cash.
     */
    @Transaction
    open suspend fun saveDay(
        entry: DayEntry,
        amounts: Map<Long, Long>,
        items: List<DetailLine> = emptyList(),
        sources: Map<Long, Map<Long, Long>> = emptyMap(),
    ): Long {
        suspend fun update(id: Long) = updateEntry(entry.copy(id = id, checked = isChecked(id) ?: false))
        val id = when {
            entry.id != 0L -> entry.id.also { update(it) }
            else -> {
                val existing = idForDate(entry.date)
                if (existing != null) existing.also { update(it) }
                else insertEntry(entry)
            }
        }
        clearAmounts(id)
        insertAmounts(amounts.filterValues { it != 0L }.map { (accountId, amount) -> DayAmount(id, accountId, amount) })
        clearOtherSources(id)
        insertOtherSources(
            sources.filterKeys { (amounts[it] ?: 0L) != 0L }.flatMap { (otherId, parts) ->
                parts.filterValues { it != 0L }.map { (sourceId, amount) -> DayOtherSource(id, otherId, sourceId, amount) }
            },
        )
        clearItems(id)
        insertItems(items.mapIndexed { i, d -> ExpenseItem(entryId = id, name = d.name, amount = d.amount, sortOrder = i, isAdvance = d.isAdvance, methodId = d.methodId) })
        return id
    }

    @Transaction
    open suspend fun deleteDay(entryId: Long) {
        clearAmounts(entryId)
        clearItems(entryId)
        deleteEntryRow(entryId)
    }

    @Transaction
    open suspend fun deleteBefore(cutoff: Long): Int {
        deleteAmountsBefore(cutoff)
        deleteItemsBefore(cutoff)
        return deleteEntriesBefore(cutoff)
    }
}

@Dao
interface PaymentDao {
    @Query("SELECT DISTINCT date FROM payment")
    fun observeDates(): Flow<List<Long>>

    @Query("SELECT * FROM payment WHERE date BETWEEN :start AND :end ORDER BY date DESC, id DESC")
    fun observeRange(start: Long, end: Long): Flow<List<Payment>>

    @Query("SELECT * FROM payment WHERE id = :id")
    suspend fun getById(id: Long): Payment?

    @Insert
    suspend fun insert(payment: Payment): Long

    @Update
    suspend fun update(payment: Payment)

    @Query("DELETE FROM payment WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM payment WHERE date < :cutoff")
    suspend fun deleteBefore(cutoff: Long): Int
}

@Dao
abstract class ExpenseDao {
    @Query("SELECT DISTINCT date FROM expense")
    abstract fun observeDates(): Flow<List<Long>>

    @Transaction
    @Query("SELECT * FROM expense WHERE date BETWEEN :start AND :end ORDER BY date, id")
    abstract fun observeRange(start: Long, end: Long): Flow<List<ExpenseWithPays>>

    @Transaction
    @Query("SELECT * FROM expense WHERE id = :id")
    abstract suspend fun getById(id: Long): ExpenseWithPays?

    @Insert
    protected abstract suspend fun insert(expense: Expense): Long

    @Update
    protected abstract suspend fun update(expense: Expense)

    @Insert
    protected abstract suspend fun insertPays(rows: List<ExpensePay>)

    @Query("DELETE FROM expense_pay WHERE expenseId = :expenseId")
    protected abstract suspend fun clearPays(expenseId: Long)

    @Query("DELETE FROM expense WHERE id = :id")
    protected abstract suspend fun deleteRow(id: Long)

    @Query("DELETE FROM expense_pay WHERE expenseId IN (SELECT id FROM expense WHERE date < :cutoff)")
    protected abstract suspend fun deletePaysBefore(cutoff: Long)

    @Query("DELETE FROM expense WHERE date < :cutoff")
    protected abstract suspend fun deleteRowsBefore(cutoff: Long): Int

    /**
     * Saves an expense and its split ([split] = payment option id -> amount; zero amounts are dropped).
     * [sources] = payment option id -> online account it was paid from.
     */
    @Transaction
    open suspend fun save(expense: Expense, split: Map<Long, Long>, sources: Map<Long, Long> = emptyMap()): Long {
        val id = if (expense.id == 0L) insert(expense) else expense.id.also { update(expense) }
        clearPays(id)
        insertPays(split.filterValues { it != 0L }.map { (method, amount) -> ExpensePay(id, method, amount, sources[method]) })
        return id
    }

    @Transaction
    open suspend fun delete(id: Long) {
        clearPays(id)
        deleteRow(id)
    }

    @Transaction
    open suspend fun deleteBefore(cutoff: Long): Int {
        deletePaysBefore(cutoff)
        return deleteRowsBefore(cutoff)
    }
}

@Dao
interface BusinessSettingDao {
    @Query("SELECT value FROM business_setting WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM business_setting WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun put(setting: BusinessSetting)
}

/** How much data would be deleted before [cutoff] (epoch day). */
@Dao
interface RetentionDao {
    @Query("SELECT COUNT(*) FROM day_entry WHERE date < :cutoff")
    suspend fun entriesBefore(cutoff: Long): Int

    @Query("SELECT COUNT(*) FROM payment WHERE date < :cutoff")
    suspend fun paymentsBefore(cutoff: Long): Int

    @Query("SELECT COUNT(*) FROM expense WHERE date < :cutoff")
    suspend fun expensesBefore(cutoff: Long): Int

    @Query("SELECT MIN(d) FROM (SELECT MIN(date) AS d FROM day_entry UNION ALL SELECT MIN(date) FROM payment UNION ALL SELECT MIN(date) FROM expense)")
    suspend fun oldestDate(): Long?

    /** Same as [oldestDate], updated whenever entries, payments or expenses change. */
    @Query("SELECT MIN(d) FROM (SELECT MIN(date) AS d FROM day_entry UNION ALL SELECT MIN(date) FROM payment UNION ALL SELECT MIN(date) FROM expense)")
    fun observeOldestDate(): Flow<Long?>
}
