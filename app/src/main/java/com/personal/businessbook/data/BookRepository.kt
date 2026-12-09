package com.personal.businessbook.data

import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth

class BookRepository(db: AppDatabase) {
    private val accountDao = db.accountDao()
    private val entryDao = db.entryDao()
    private val paymentDao = db.paymentDao()
    private val expenseDao = db.expenseDao()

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
    suspend fun purgeOld(today: LocalDate = LocalDate.now()): Int {
        val cutoff = Retention.cutoffDate(today).toEpochDay()
        paymentDao.deleteBefore(cutoff)
        expenseDao.deleteBefore(cutoff)
        return entryDao.deleteBefore(cutoff)
    }

    fun observePayments(month: YearMonth): Flow<List<Payment>> =
        paymentDao.observeRange(month.atDay(1).toEpochDay(), month.atEndOfMonth().toEpochDay())

    suspend fun getPayment(id: Long): Payment? = paymentDao.getById(id)

    /** [accountId] null = Cash. */
    suspend fun savePayment(id: Long, date: LocalDate, amount: Long, accountId: Long?, note: String) {
        val payment = Payment(
            id = id, date = date.toEpochDay(), amount = amount, accountId = accountId,
            note = note.trim(), createdAt = System.currentTimeMillis(),
        )
        if (id == 0L) paymentDao.insert(payment) else paymentDao.update(payment)
    }

    suspend fun deletePayment(id: Long) = paymentDao.delete(id)

    fun observeExpenses(month: YearMonth): Flow<List<Expense>> =
        expenseDao.observeRange(month.atDay(1).toEpochDay(), month.atEndOfMonth().toEpochDay())

    suspend fun getExpense(id: Long): Expense? = expenseDao.getById(id)

    /**
     * [headId] null = one-off "Other expense" named [name].
     * [split] = amount per payment type (one type, or several for a combined payment).
     */
    suspend fun saveExpense(
        id: Long, date: LocalDate, headId: Long?, name: String, split: Map<PayType, Long>, note: String,
    ) {
        val expense = Expense(
            id = id, date = date.toEpochDay(), headId = headId,
            name = if (headId == null) name.trim() else "",
            payCash = split[PayType.CASH] ?: 0L,
            payUpi = split[PayType.UPI] ?: 0L,
            payCard = split[PayType.CARD] ?: 0L,
            payOther = split[PayType.OTHER] ?: 0L,
            note = note.trim(),
            createdAt = System.currentTimeMillis(),
        )
        if (id == 0L) expenseDao.insert(expense) else expenseDao.update(expense)
    }

    suspend fun deleteExpense(id: Long) = expenseDao.delete(id)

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
