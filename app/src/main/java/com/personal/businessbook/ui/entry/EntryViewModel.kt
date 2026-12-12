package com.personal.businessbook.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.DayWithAmounts
import com.personal.businessbook.data.DetailLine
import com.personal.businessbook.data.defaultPayMethod
import com.personal.businessbook.domain.Calculator
import com.personal.businessbook.domain.DayInput
import com.personal.businessbook.domain.DayResult
import com.personal.businessbook.domain.Money
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** One line of the optional expense breakdown. [key] only identifies the row on screen. */
data class ExpenseLine(
    val key: Long,
    val name: String = "",
    val amount: String = "",
    val isAdvance: Boolean = false,
    /** Payment option id; new lines start with Cash. */
    val methodId: Long? = null,
) {
    val isBlank: Boolean get() = name.isBlank() && amount.isBlank()
    val isIncomplete: Boolean get() = !isBlank && (name.isBlank() || Money.parse(amount) == 0L)
}

data class EntryUiState(
    val loading: Boolean = true,
    val date: LocalDate = LocalDate.now(),
    /** 0 = new record. */
    val entryId: Long = 0,
    val business: String = "",
    val expense: String = "",
    val cash: String = "",
    /** false = Cash follows Balance - UPI automatically; true = user typed their own cash. */
    val cashEdited: Boolean = false,
    /** accountId -> typed digits. */
    val amounts: Map<Long, String> = emptyMap(),
    /** Expense details; added only when the user taps "Add in detail". When present, Expenses = their sum. */
    val expenseLines: List<ExpenseLine> = emptyList(),
    /** The Expenses value typed before details were added, shown as a guide ("still to add"). */
    val expenseBeforeDetails: Long = 0,
    /** Payment options for expense details: active ones plus any a saved line uses. */
    val payMethods: List<Account> = emptyList(),
    /** Option new detail lines start with (Cash). */
    val defaultMethodId: Long? = null,
    val upiAccounts: List<Account> = emptyList(),
    val otherAccounts: List<Account> = emptyList(),
    /** Other type id -> the one UPI account the whole amount came through; missing = Cash (the default). */
    val sources: Map<Long, Long> = emptyMap(),
    /**
     * Other types paid in parts: other type id -> (UPI account id -> typed digits). The rest of the amount is Cash.
     * E.g. Party amount 15000 = 5000 UPI1 + 5000 UPI2, Cash 5000 (the rest). Present = split mode.
     */
    val splits: Map<Long, Map<Long, String>> = emptyMap(),
    /** Choices for "via …": active UPI accounts plus any a saved amount came through. Cash is always offered too. */
    val sourceAccounts: List<Account> = emptyList(),
    val message: String? = null,
    val finished: Boolean = false,
) {
    val isExisting: Boolean get() = entryId != 0L

    fun input(): DayInput = DayInput(
        business = Money.parse(business),
        expense = Money.parse(expense),
        cash = Money.parse(cash),
        upi = upiAccounts.associate { it.id to Money.parse(amounts[it.id].orEmpty()) },
        other = otherAccounts.associate { it.id to Money.parse(amounts[it.id].orEmpty()) },
    )

    val result: DayResult get() = Calculator.day(input())

    /** Online total: sum of all UPI accounts. */
    val upiTotal: Long get() = upiAccounts.sumOf { Money.parse(amounts[it.id].orEmpty()) }

    /** Balance - all UPI (can be negative). */
    val expectedCash: Long get() = Calculator.expectedCash(Money.parse(business), Money.parse(expense), upiTotal)

    /** What the Cash field shows when it is automatic. */
    val autoCash: Long get() = Calculator.autoCash(Money.parse(business), Money.parse(expense), upiTotal)

    /** Re-fills Cash from the other fields unless the user typed their own value. */
    fun withAutoCash(): EntryUiState = if (cashEdited) this else copy(cash = autoCash.takeIf { it != 0L }?.toString().orEmpty())

    /** Only Cash may be negative; any other negative amount blocks saving (never auto-corrected). */
    val hasNegativeAmount: Boolean
        get() = Money.parse(business) < 0 || Money.parse(expense) < 0 ||
            (upiAccounts + otherAccounts).any { Money.parse(amounts[it.id].orEmpty()) < 0 } ||
            expenseLines.any { Money.parse(it.amount) < 0 }

    val hasExpenseDetails: Boolean get() = expenseLines.isNotEmpty()

    /** Part of the details marked as Advance. */
    val advanceTotal: Long get() = expenseLines.filter { it.isAdvance }.sumOf { Money.parse(it.amount) }

    /** Sum of the expense details. */
    val detailsTotal: Long get() = expenseLines.sumOf { Money.parse(it.amount) }

    /** A detail line with a name but no amount, or an amount but no name, blocks saving. */
    val hasIncompleteDetail: Boolean get() = expenseLines.any { it.isIncomplete }

    /** Cash part of a split other payment: amount minus its UPI parts (negative = parts are too much). */
    fun splitCash(otherId: Long): Long =
        Money.parse(amounts[otherId].orEmpty()) - splits[otherId].orEmpty().values.sumOf { Money.parse(it) }

    /** A split whose UPI parts are more than the amount (or negative) blocks saving. */
    val hasBadSplit: Boolean
        get() = splits.any { (id, parts) -> splitCash(id) < 0 || parts.values.any { Money.parse(it) < 0 } }

    /** What is saved: other type id -> (UPI account id -> amount). Cash parts are not stored (they are the rest). */
    fun sourceParts(): Map<Long, Map<Long, Long>> = otherAccounts.mapNotNull { acc ->
        val amount = Money.parse(amounts[acc.id].orEmpty())
        val parts = when {
            amount == 0L -> emptyMap()
            acc.id in splits -> splits.getValue(acc.id).mapValues { Money.parse(it.value) }.filterValues { it != 0L }
            else -> sources[acc.id]?.let { mapOf(it to amount) }.orEmpty()
        }
        parts.takeIf { it.isNotEmpty() }?.let { acc.id to it }
    }.toMap()

    val canSave: Boolean get() = !hasNegativeAmount && !hasIncompleteDetail && !hasBadSplit

    /** Keeps Expenses equal to the details total while details exist, then refreshes auto Cash. */
    fun withDetailsTotal(): EntryUiState =
        (if (hasExpenseDetails) copy(expense = detailsTotal.takeIf { it != 0L }?.toString().orEmpty()) else this).withAutoCash()
}

class EntryViewModel(private val container: AppContainer, savedState: SavedStateHandle) : ViewModel() {

    private val repository = container.repository

    /** Days that get a dot on the date picker. */
    val markedDates: StateFlow<Set<java.time.LocalDate>> =
        repository.entryDates.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptySet())
    private val _state = MutableStateFlow(EntryUiState())
    val state: StateFlow<EntryUiState> = _state.asStateFlow()

    init {
        val requested = savedState.get<Long>("date")?.let(LocalDate::ofEpochDay) ?: LocalDate.now()
        val today = LocalDate.now()
        val date = if (Retention.isDateAllowed(requested, today, container.keepMonths.value)) requested else today
        viewModelScope.launch {
            val existing = repository.getDay(date)
            _state.value = fromRecord(date, existing, repository.allAccounts(), repository.savedDefaultPayMethodId())
        }
    }

    fun onBusiness(v: String) = _state.update { it.copy(business = v).withAutoCash() }
    fun onExpense(v: String) = _state.update { it.copy(expense = v).withAutoCash() }
    /** Adds one empty detail line. Only this button creates details. */
    fun addExpenseLine() = _state.update {
        val key = (it.expenseLines.maxOfOrNull(ExpenseLine::key) ?: 0L) + 1
        val before = if (it.hasExpenseDetails) it.expenseBeforeDetails else Money.parse(it.expense)
        it.copy(expenseLines = it.expenseLines + ExpenseLine(key, methodId = it.defaultMethodId), expenseBeforeDetails = before).withDetailsTotal()
    }

    fun onExpenseLineName(key: Long, v: String) = _state.update {
        it.copy(expenseLines = it.expenseLines.map { l -> if (l.key == key) l.copy(name = v) else l })
    }

    fun onExpenseLineMethod(key: Long, methodId: Long) = _state.update {
        it.copy(expenseLines = it.expenseLines.map { l -> if (l.key == key) l.copy(methodId = methodId) else l })
    }

    fun onExpenseLineAdvance(key: Long, advance: Boolean) = _state.update {
        it.copy(expenseLines = it.expenseLines.map { l -> if (l.key == key) l.copy(isAdvance = advance) else l })
    }

    fun onExpenseLineAmount(key: Long, v: String) = _state.update {
        it.copy(expenseLines = it.expenseLines.map { l -> if (l.key == key) l.copy(amount = v) else l }).withDetailsTotal()
    }

    /** Removing the last line makes Expenses typeable again, starting from the value typed before details. */
    fun removeExpenseLine(key: Long) = _state.update {
        val left = it.expenseLines.filterNot { l -> l.key == key }
        if (left.isEmpty()) {
            it.copy(expenseLines = left, expense = it.expenseBeforeDetails.takeIf { v -> v != 0L }?.toString().orEmpty(), expenseBeforeDetails = 0).withAutoCash()
        } else {
            it.copy(expenseLines = left).withDetailsTotal()
        }
    }

    /** The whole other payment came from one place: a UPI account id, or null = Cash. Ends a split. */
    fun onSource(otherId: Long, sourceId: Long?) = _state.update {
        it.copy(
            sources = if (sourceId == null) it.sources - otherId else it.sources + (otherId to sourceId),
            splits = it.splits - otherId,
        )
    }

    /** Pay an other payment in parts (UPI accounts + Cash for the rest). Starts from the current single choice. */
    fun onSplit(otherId: Long) = _state.update {
        val single = it.sources[otherId]
        val start = single?.let { id -> mapOf(id to it.amounts[otherId].orEmpty()) }.orEmpty()
        it.copy(splits = it.splits + (otherId to start), sources = it.sources - otherId)
    }

    fun onSplitPart(otherId: Long, upiId: Long, v: String) = _state.update {
        val parts = it.splits[otherId].orEmpty()
        it.copy(splits = it.splits + (otherId to parts + (upiId to v)))
    }

    fun onAmount(accountId: Long, v: String) = _state.update { it.copy(amounts = it.amounts + (accountId to v)).withAutoCash() }

    /** Typing in Cash switches off auto-fill for this entry. */
    fun onCash(v: String) = _state.update { it.copy(cash = v, cashEdited = true) }

    /** Go back to the automatic Cash value. */
    fun useAutoCash() = _state.update { it.copy(cashEdited = false).withAutoCash() }
    fun messageShown() = _state.update { it.copy(message = null) }

    /**
     * Picking a date that already has a record opens that record (no duplicates).
     * Picking a free date: from a saved day -> blank new entry; from an unsaved new entry -> keep typed values.
     */
    fun onDateSelected(date: LocalDate) {
        if (!Retention.isDateAllowed(date, LocalDate.now(), container.keepMonths.value) || date == _state.value.date) return
        viewModelScope.launch {
            val existing = repository.getDay(date)
            when {
                existing != null ->
                    _state.value = fromRecord(date, existing, repository.allAccounts(), repository.savedDefaultPayMethodId())
                        .copy(message = "Opened the saved entry for ${date.format(MESSAGE_DATE)}")
                // Moving away from a SAVED day: never carry its numbers (or its record) to another date.
                _state.value.isExisting ->
                    _state.value = fromRecord(date, null, repository.allAccounts(), repository.savedDefaultPayMethodId())
                        .copy(message = "No entry for ${date.format(MESSAGE_DATE)} — starting a new one")
                // A new, unsaved entry: keep what was typed and just correct its date.
                else -> _state.update { it.copy(date = date) }
            }
        }
    }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        val input = s.input()
        viewModelScope.launch {
            repository.saveDay(
                entryId = s.entryId,
                date = s.date,
                business = input.business,
                expense = input.expense,
                cash = input.cash,
                amounts = input.upi + input.other,
                expenseItems = s.expenseLines.filterNot { it.isBlank }.map { DetailLine(it.name.trim(), Money.parse(it.amount), it.isAdvance, it.methodId) },
                sources = s.sourceParts(),
            )
            _state.update { it.copy(finished = true) }
        }
    }

    fun delete() {
        val id = _state.value.entryId
        if (id == 0L) return
        viewModelScope.launch {
            repository.deleteDay(id)
            _state.update { it.copy(finished = true) }
        }
    }

    private fun fromRecord(date: LocalDate, record: DayWithAmounts?, accounts: List<Account>, defaultId: Long?): EntryUiState {
        val saved = record?.amounts?.associate { it.accountId to it.amount }.orEmpty()
        // Where each saved other amount came from: all from one UPI account = single choice; otherwise a split.
        val savedSplit = record?.otherSplit().orEmpty().filterValues { parts -> parts.keys.any { it != null } }
        val savedSources = savedSplit.filterValues { it.size == 1 }.mapValues { (_, parts) -> parts.keys.single()!! }
        val savedSplits = savedSplit.filterValues { it.size > 1 }
            .mapValues { (_, parts) -> parts.filterKeys { it != null }.entries.associate { it.key!! to it.value.toString() } }
        val usedSources = savedSplit.values.flatMap { it.keys }.filterNotNull().toSet()
        // Show active accounts, plus turned-off ones that hold a value in this record.
        fun visible(kind: AccountKind) = accounts.filter { it.kind == kind && (it.isActive || (saved[it.id] ?: 0L) != 0L) }
        fun text(v: Long?) = v?.toString().orEmpty()
        val loaded = EntryUiState(
            loading = false,
            date = date,
            entryId = record?.entry?.id ?: 0L,
            business = text(record?.entry?.business),
            expense = text(record?.entry?.expense),
            cash = text(record?.entry?.cash),
            amounts = saved.mapValues { (_, v) -> v.toString() },
            expenseLines = record?.expenseItems.orEmpty().sortedBy { it.sortOrder }
                .mapIndexed { i, item -> ExpenseLine(key = i + 1L, name = item.name, amount = item.amount.toString(), isAdvance = item.isAdvance, methodId = item.methodId) },
            expenseBeforeDetails = record?.entry?.expense ?: 0L,
            payMethods = accounts.filter { a ->
                a.kind == AccountKind.PAYMETHOD && (a.isActive || record?.expenseItems.orEmpty().any { it.methodId == a.id })
            },
            defaultMethodId = defaultPayMethod(accounts, defaultId)?.id,
            upiAccounts = visible(AccountKind.UPI),
            otherAccounts = visible(AccountKind.OTHER),
            sources = savedSources,
            splits = savedSplits,
            sourceAccounts = accounts.filter { it.kind == AccountKind.UPI && (it.isActive || it.id in usedSources) },
        )
        if (record == null) return loaded
        // Saved days keep the cash that was saved. If it equals Balance - UPI, keep it automatic.
        val savedCash = record.entry.cash
        return loaded.copy(cashEdited = savedCash != loaded.autoCash)
    }

    private companion object {
        val MESSAGE_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy")
    }
}
