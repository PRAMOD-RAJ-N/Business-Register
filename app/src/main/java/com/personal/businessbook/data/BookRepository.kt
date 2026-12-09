package com.personal.businessbook.data

import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth

class BookRepository(db: AppDatabase) {
    private val accountDao = db.accountDao()
    private val entryDao = db.entryDao()
    private val paymentDao = db.paymentDao()
    private val expenseDao = db.expenseDao()
    private val settingDao = db.businessSettingDao()
    private val retentionDao = db.retentionDao()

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
        expenseItems: List<DetailLine> = emptyList(),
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
        expenseItems,
    )

    /** One day as it changes: the entry (with expense details), its payments and Expense Register entries. */
    fun observeDay(date: LocalDate): Flow<DayRecord> {
        val d = date.toEpochDay()
        return combine(entryDao.observeRange(d, d), paymentDao.observeRange(d, d), expenseDao.observeRange(d, d), accounts) { e, p, x, a ->
            DayRecord(date, e.firstOrNull(), p, x, a)
        }
    }

    suspend fun deleteDay(entryId: Long) = entryDao.deleteDay(entryId)

    /** Removes everything older than the previous calendar month. */
    suspend fun purgeOld(today: LocalDate = LocalDate.now(), keepMonths: Int = Retention.DEFAULT_MONTHS): Int {
        val cutoff = Retention.cutoffDate(today, keepMonths).toEpochDay()
        paymentDao.deleteBefore(cutoff)
        expenseDao.deleteBefore(cutoff)
        return entryDao.deleteBefore(cutoff)
    }

    /** How many months this business keeps (default 2). */
    suspend fun keepMonths(): Int =
        Retention.clamp(settingDao.get(KEY_KEEP_MONTHS)?.toIntOrNull() ?: Retention.DEFAULT_MONTHS)

    suspend fun setKeepMonths(months: Int) =
        settingDao.put(BusinessSetting(KEY_KEEP_MONTHS, Retention.clamp(months).toString()))

    /** Payment types offered when adding an expense (Settings → Expense payment types). Default: all. */
    val expensePayTypes: Flow<Set<PayType>> = settingDao.observe(KEY_EXPENSE_PAY_TYPES).map(PayType::decode)

    suspend fun expensePayTypes(): Set<PayType> = PayType.decode(settingDao.get(KEY_EXPENSE_PAY_TYPES))

    /** Ignored if [types] is empty: at least one type must stay available. */
    suspend fun setExpensePayTypes(types: Set<PayType>) {
        if (types.isEmpty()) return
        settingDao.put(BusinessSetting(KEY_EXPENSE_PAY_TYPES, PayType.encode(types)))
    }

    /** What would be deleted if only [keepMonths] were kept. */
    suspend fun deletionPreview(keepMonths: Int, today: LocalDate = LocalDate.now()): DeletionPreview {
        val cutoff = Retention.cutoffDate(today, keepMonths)
        val c = cutoff.toEpochDay()
        return DeletionPreview(
            entries = retentionDao.entriesBefore(c),
            payments = retentionDao.paymentsBefore(c),
            expenses = retentionDao.expensesBefore(c),
            oldest = retentionDao.oldestDate()?.let(LocalDate::ofEpochDay),
            lastDeletedDay = cutoff.minusDays(1),
        )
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
            payCheque = split[PayType.CHEQUE] ?: 0L,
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

    private companion object {
        const val KEY_KEEP_MONTHS = "keep_months"
        const val KEY_EXPENSE_PAY_TYPES = "expense_pay_types"
    }
}

/** Everything recorded on one date (Day-wise report). */
data class DayRecord(
    val date: LocalDate,
    val entry: DayWithAmounts?,
    val payments: List<Payment>,
    val expenses: List<Expense>,
    val accounts: List<Account>,
)

data class DeletionPreview(
    val entries: Int,
    val payments: Int,
    val expenses: Int,
    /** Oldest date currently stored, if any. */
    val oldest: LocalDate?,
    val lastDeletedDay: LocalDate,
) {
    val total: Int get() = entries + payments + expenses
}
