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

    /** Days with a saved daily entry / payment / Expense Register entry (dots on the calendars). */
    val entryDates: Flow<Set<LocalDate>> = entryDao.observeDates().map { it.toDates() }
    val paymentDates: Flow<Set<LocalDate>> = paymentDao.observeDates().map { it.toDates() }
    val expenseDates: Flow<Set<LocalDate>> = expenseDao.observeDates().map { it.toDates() }

    /** Days with anything recorded (Day-wise report). */
    val recordedDates: Flow<Set<LocalDate>> = combine(entryDates, paymentDates, expenseDates) { a, b, c -> a + b + c }

    private fun List<Long>.toDates(): Set<LocalDate> = mapTo(HashSet()) { LocalDate.ofEpochDay(it) }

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
        /** Other type id -> (UPI account id -> part that came through it); the rest is Cash. */
        sources: Map<Long, Map<Long, Long>> = emptyMap(),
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
        sources,
    )

    /** Month tab: tick (or untick) a day as checked. */
    suspend fun setDayChecked(date: LocalDate, checked: Boolean) = entryDao.setChecked(date.toEpochDay(), checked)

    /**
     * Payment option id -> online accounts it can NOT be paid from (set in Settings > Payment options).
     * By default every non-Cash option can be paid from every online account, including ones added later.
     */
    val payMethodUnlinked: Flow<Map<Long, Set<Long>>> = settingDao.observe(KEY_PAYMETHOD_UNLINKED).map(::parseUnlinked)

    suspend fun payMethodUnlinkedNow(): Map<Long, Set<Long>> = parseUnlinked(settingDao.get(KEY_PAYMETHOD_UNLINKED))

    /** Online accounts [methodId] can NOT be paid from (empty = all of them). */
    suspend fun setPayMethodUnlinked(methodId: Long, unlinked: Set<Long>) {
        val all = payMethodUnlinkedNow() - methodId + (if (unlinked.isEmpty()) emptyMap() else mapOf(methodId to unlinked))
        val text = all.entries.sortedBy { it.key }.joinToString(";") { (m, ids) -> "$m=" + ids.sorted().joinToString(",") }
        settingDao.put(BusinessSetting(KEY_PAYMETHOD_UNLINKED, text))
    }

    private fun parseUnlinked(v: String?): Map<Long, Set<Long>> = v.orEmpty().split(';').mapNotNull { part ->
        val (m, ids) = part.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
        m.toLongOrNull()?.let { it to ids.split(',').mapNotNull(String::toLongOrNull).toSet() }
    }.toMap()

    /** Month tab "checked" ticks, turned on per business in Settings. Off by default. */
    val monthTickEnabled: Flow<Boolean> = settingDao.observe(KEY_MONTH_TICK).map { it == "1" }

    suspend fun setMonthTickEnabled(on: Boolean) = settingDao.put(BusinessSetting(KEY_MONTH_TICK, if (on) "1" else "0"))

    /** Month tab columns the owner has hidden (by title). Empty = all shown. */
    val monthHiddenColumns: Flow<Set<String>> =
        settingDao.observe(KEY_MONTH_HIDDEN_COLUMNS).map { v -> v.orEmpty().split('\n').filter { it.isNotEmpty() }.toSet() }

    suspend fun setMonthHiddenColumns(titles: Set<String>) =
        settingDao.put(BusinessSetting(KEY_MONTH_HIDDEN_COLUMNS, titles.sorted().joinToString("\n")))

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
        if (Retention.isKeepAll(keepMonths)) return 0
        val cutoff = Retention.cutoffDate(today, keepMonths).toEpochDay()
        paymentDao.deleteBefore(cutoff)
        expenseDao.deleteBefore(cutoff)
        return entryDao.deleteBefore(cutoff)
    }

    /** Date of the oldest stored entry, payment or expense (null = nothing stored). */
    val oldestDate: Flow<LocalDate?> = retentionDao.observeOldestDate().map { it?.let(LocalDate::ofEpochDay) }

    /** How many months this business keeps (default 2; [Retention.KEEP_ALL] = never delete). */
    suspend fun keepMonths(): Int =
        Retention.clamp(settingDao.get(KEY_KEEP_MONTHS)?.toIntOrNull() ?: Retention.DEFAULT_MONTHS)

    suspend fun setKeepMonths(months: Int) =
        settingDao.put(BusinessSetting(KEY_KEEP_MONTHS, Retention.clamp(months).toString()))

    /** The payment option chosen in Settings as the default for daily expense details (null = not chosen). */
    val defaultPayMethodSetting: Flow<Long?> =
        settingDao.observe(KEY_DEFAULT_PAY_METHOD).map { it?.toLongOrNull() }

    suspend fun savedDefaultPayMethodId(): Long? = settingDao.get(KEY_DEFAULT_PAY_METHOD)?.toLongOrNull()

    suspend fun setDefaultPayMethod(id: Long) = settingDao.put(BusinessSetting(KEY_DEFAULT_PAY_METHOD, id.toString()))

    /**
     * The payment option new daily expense details start with: the one chosen in Settings if it is on,
     * otherwise the active one named "Cash", otherwise the first active payment option.
     */
    suspend fun defaultPayMethodId(): Long? = defaultPayMethod(accountDao.getAll(), savedDefaultPayMethodId())?.id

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
    suspend fun savePayment(id: Long, date: LocalDate, amount: Long, accountId: Long?, note: String, payMethodId: Long? = null) {
        val payment = Payment(
            id = id, date = date.toEpochDay(), amount = amount, accountId = accountId,
            note = note.trim(), createdAt = System.currentTimeMillis(), payMethodId = payMethodId,
        )
        if (id == 0L) paymentDao.insert(payment) else paymentDao.update(payment)
    }

    suspend fun deletePayment(id: Long) = paymentDao.delete(id)

    fun observeExpenses(month: YearMonth): Flow<List<ExpenseWithPays>> =
        expenseDao.observeRange(month.atDay(1).toEpochDay(), month.atEndOfMonth().toEpochDay())

    suspend fun getExpense(id: Long): ExpenseWithPays? = expenseDao.getById(id)

    /**
     * [headId] null = one-off "Other expense" named [name].
     * [split] = amount per payment option id (one option, or several for a combined payment).
     */
    suspend fun saveExpense(
        id: Long, date: LocalDate, headId: Long?, name: String, split: Map<Long, Long>, note: String,
        /** Payment option id -> online account it was paid from (the "UPI" option). */
        sources: Map<Long, Long> = emptyMap(),
    ): Long = expenseDao.save(
        Expense(
            id = id, date = date.toEpochDay(), headId = headId,
            name = if (headId == null) name.trim() else "",
            note = note.trim(),
            createdAt = System.currentTimeMillis(),
        ),
        split,
        sources,
    )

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
        const val KEY_MONTH_HIDDEN_COLUMNS = "month_hidden_columns"
        const val KEY_MONTH_TICK = "month_tick"
        const val KEY_PAYMETHOD_UNLINKED = "paymethod_unlinked"
        const val KEY_KEEP_MONTHS = "keep_months"
        const val KEY_DEFAULT_PAY_METHOD = "default_pay_method"
    }
}

/** Everything recorded on one date (Day-wise report). */
data class DayRecord(
    val date: LocalDate,
    val entry: DayWithAmounts?,
    val payments: List<Payment>,
    val expenses: List<ExpenseWithPays>,
    val accounts: List<Account>,
)

/**
 * The default payment option: [preferredId] (chosen in Settings) if it is still on, otherwise the active one
 * named "Cash", otherwise the first active payment option (null if none).
 */
/**
 * Online accounts a payment option can be paid from: none for Cash (it is Cash), otherwise every online account
 * except those unticked for it in Settings.
 */
fun linkedAccounts(method: Account, accounts: List<Account>, unlinked: Map<Long, Set<Long>>): List<Account> =
    if (isCashPayMethod(method)) emptyList()
    else accounts.filter { it.kind == AccountKind.UPI && it.id !in unlinked[method.id].orEmpty() }.sortedBy { it.sortOrder }

/** The payment option(s) named "Cash": expenses paid with them come out of Cash in the Payments tab. */
fun isCashPayMethod(account: Account): Boolean =
    account.kind == AccountKind.PAYMETHOD && account.name.trim().equals("Cash", ignoreCase = true)

fun defaultPayMethod(accounts: List<Account>, preferredId: Long? = null): Account? {
    val active = accounts.filter { it.kind == AccountKind.PAYMETHOD && it.isActive }.sortedWith(compareBy({ it.sortOrder }, { it.id }))
    return active.firstOrNull { it.id == preferredId }
        ?: active.firstOrNull { it.name.trim().equals("Cash", ignoreCase = true) } ?: active.firstOrNull()
}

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
