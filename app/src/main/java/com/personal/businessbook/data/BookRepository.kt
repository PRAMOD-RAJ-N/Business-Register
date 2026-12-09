package com.personal.businessbook.data

import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth

class BookRepository(db: AppDatabase) {
    private val accountDao = db.accountDao()
    private val entryDao = db.entryDao()

    val accounts: Flow<List<Account>> = accountDao.observeAll()

    suspend fun allAccounts(): List<Account> = accountDao.getAll()

    fun observeMonth(month: YearMonth): Flow<List<DayWithAmounts>> =
        entryDao.observeRange(month.atDay(1).toEpochDay(), month.atEndOfMonth().toEpochDay())

    suspend fun getDay(date: LocalDate): DayWithAmounts? = entryDao.getByDate(date.toEpochDay())

    suspend fun saveDay(
        entryId: Long,
        date: LocalDate,
        business: Long,
        expense: Long,
        cash: Long,
        amounts: Map<Long, Long>,
    ): Long = entryDao.saveDay(
        DayEntry(
            id = entryId,
            date = date.toEpochDay(),
            business = business,
            expense = expense,
            cash = cash,
            updatedAt = System.currentTimeMillis(),
        ),
        amounts,
    )

    suspend fun deleteDay(entryId: Long) = entryDao.deleteDay(entryId)

    /** Removes everything older than the previous calendar month. */
    suspend fun purgeOld(today: LocalDate = LocalDate.now()): Int =
        entryDao.deleteBefore(Retention.cutoffDate(today).toEpochDay())

    suspend fun addAccount(kind: AccountKind, name: String) {
        accountDao.insert(Account(kind = kind, name = name.trim(), sortOrder = accountDao.maxSortOrder(kind) + 1))
    }

    suspend fun updateAccount(account: Account) = accountDao.update(listOf(account))

    /** Moves an account up (-1) or down (+1) within its own kind. */
    suspend fun moveAccount(account: Account, delta: Int) {
        val list = accountDao.getAll().filter { it.kind == account.kind }.toMutableList()
        val from = list.indexOfFirst { it.id == account.id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        accountDao.update(list.mapIndexed { i, a -> a.copy(sortOrder = i) })
    }
}
