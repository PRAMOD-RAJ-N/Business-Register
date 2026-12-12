package com.personal.businessbook.ui.expenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.linkedAccounts
import com.personal.businessbook.domain.AmountExpression
import com.personal.businessbook.domain.Money
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

const val EXPENSE_NAME_MAX = 40
const val EXPENSE_NOTE_MAX = 60

data class ExpenseEditUiState(
    val loading: Boolean = true,
    /** 0 = new expense. */
    val id: Long = 0,
    /** null = one-off "Other expense". */
    val headId: Long? = null,
    /** Section name for display; null for one-off. */
    val headName: String? = null,
    /** One-off expense name (only used when [headId] is null). */
    val name: String = "",
    val date: LocalDate = LocalDate.now(),
    /** Typed amount per payment option id (kept even when unticked, so re-ticking restores it). */
    val amounts: Map<Long, String> = emptyMap(),
    /** Payment options shown (Settings order): active ones, plus any this expense already uses. */
    val payMethods: List<Account> = emptyList(),
    /** Payment option ids used. New expenses start with Cash ticked. */
    val selected: Set<Long> = emptySet(),
    val note: String = "",
    /**
     * Payment option id -> online accounts it can be paid from (Settings > Payment options; all by default).
     * Empty / missing = no "from" choice (Cash, or every account unticked). Includes accounts this expense already uses.
     */
    val linked: Map<Long, List<Account>> = emptyMap(),
    /** Payment option id -> online account chosen. Missing = None (optional; not taken from any account). */
    val sources: Map<Long, Long> = emptyMap(),
    val finished: Boolean = false,
) {
    /** Account a payment option was paid from, or null = None (the default; choosing one is optional). */
    fun sourceOf(methodId: Long): Account? =
        sources[methodId]?.let { id -> linked[methodId].orEmpty().firstOrNull { it.id == id } }

    /** What is saved: for each ticked option with linked accounts, the account it was paid from. */
    val sourceIds: Map<Long, Long>
        get() = split.keys.mapNotNull { m -> sourceOf(m)?.let { m to it.id } }.toMap()

    val isExisting: Boolean get() = id != 0L
    val isOneOff: Boolean get() = headId == null

    fun amountOf(methodId: Long): Long = Money.parse(amounts[methodId].orEmpty())

    val total: Long get() = selected.sumOf { amountOf(it) }

    /** Amount per ticked payment option, in Settings order. */
    val split: Map<Long, Long>
        get() = payMethods.map { it.id }.filter { it in selected }.associateWith { amountOf(it) }.filterValues { it > 0L }

    val canSave: Boolean
        get() = total > 0L && selected.isNotEmpty() && selected.all { amountOf(it) > 0L } &&
            (headId != null || name.isNotBlank())
}

class ExpenseEditViewModel(private val container: AppContainer, savedState: SavedStateHandle) : ViewModel() {

    private val repository = container.repository

    /** Days that get a dot on the date picker. */
    val markedDates: StateFlow<Set<java.time.LocalDate>> =
        repository.expenseDates.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptySet())
    private val _state = MutableStateFlow(ExpenseEditUiState())
    val state: StateFlow<ExpenseEditUiState> = _state.asStateFlow()

    init {
        val id = savedState.get<Long>("id") ?: 0L
        val headArg = savedState.get<Long>("head") ?: -1L
        viewModelScope.launch {
            val today = LocalDate.now()
            val accounts = repository.allAccounts()
            val methods = accounts.filter { it.kind == AccountKind.PAYMETHOD }
            val unlinked = repository.payMethodUnlinkedNow()
            /** Active linked accounts, plus the one [used] (an older choice) even if now off or unticked. */
            fun linkedFor(used: Map<Long, Long>) = methods.associate { m ->
                val all = linkedAccounts(m, accounts, emptyMap())
                m.id to all.filter { (it.isActive && it in linkedAccounts(m, accounts, unlinked)) || it.id == used[m.id] }
            }
            val existing = if (id != 0L) repository.getExpense(id) else null
            val headId = if (existing != null) existing.expense.headId else headArg.takeIf { it >= 0L }
            val headName = headId?.let { h ->
                val account = accounts.firstOrNull { it.id == h }
                when {
                    account == null -> "Expense $h"
                    account.isActive -> account.name
                    else -> "${account.name} (off)"
                }
            }
            _state.value = if (existing != null) {
                val saved = LocalDate.ofEpochDay(existing.expense.date)
                val split = existing.split
                val sources = existing.sources
                ExpenseEditUiState(
                    loading = false,
                    id = existing.expense.id,
                    headId = headId,
                    headName = headName,
                    name = if (headId == null) existing.expense.name.take(EXPENSE_NAME_MAX) else "",
                    date = if (Retention.isDateAllowed(saved, today, container.keepMonths.value)) saved else today,
                    amounts = split.mapValues { it.value.toString() },
                    selected = split.keys,
                    payMethods = methods.filter { it.isActive || it.id in split.keys },
                    note = existing.expense.note.take(EXPENSE_NOTE_MAX),
                    linked = linkedFor(sources),
                    sources = sources,
                )
            } else {
                val active = methods.filter { it.isActive }
                ExpenseEditUiState(
                    loading = false, headId = headId, headName = headName, date = container.defaultNewDate(today), payMethods = active,
                    // Nothing is ticked to start with: the user picks how this expense was paid.
                    selected = emptySet(),
                    linked = linkedFor(emptyMap()),
                )
            }
        }
    }

    fun onName(v: String) = _state.update { it.copy(name = v.replace('\n', ' ').take(EXPENSE_NAME_MAX)) }
    fun onNote(v: String) = _state.update { it.copy(note = v.replace('\n', ' ').take(EXPENSE_NOTE_MAX)) }

    fun onAmount(methodId: Long, v: String) =
        _state.update { it.copy(amounts = it.amounts + (methodId to AmountExpression.sanitize(v))) }

    fun onToggle(methodId: Long, checked: Boolean) =
        _state.update { it.copy(selected = if (checked) it.selected + methodId else it.selected - methodId) }

    /** Which online account a payment option (UPI, Card…) was paid from. */
    fun onSource(methodId: Long, accountId: Long?) = _state.update {
        it.copy(sources = if (accountId == null) it.sources - methodId else it.sources + (methodId to accountId))
    }

    fun onDateSelected(date: LocalDate) {
        if (!Retention.isDateAllowed(date, LocalDate.now(), container.keepMonths.value)) return
        _state.update { it.copy(date = date) }
    }

    fun save() {
        val s = _state.value
        if (!s.canSave || s.finished) return
        viewModelScope.launch {
            repository.saveExpense(
                id = s.id,
                date = s.date,
                headId = s.headId,
                name = if (s.headId == null) s.name.trim() else "",
                split = s.split,
                note = s.note.trim(),
                sources = s.sourceIds,
            )
            _state.update { it.copy(finished = true) }
        }
    }

    fun delete() {
        val id = _state.value.id
        if (id == 0L) return
        viewModelScope.launch {
            repository.deleteExpense(id)
            _state.update { it.copy(finished = true) }
        }
    }
}
