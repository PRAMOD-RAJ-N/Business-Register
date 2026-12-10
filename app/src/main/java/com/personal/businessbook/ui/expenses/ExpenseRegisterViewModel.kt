package com.personal.businessbook.ui.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.domain.Money
import com.personal.businessbook.domain.ExpenseCalculator
import com.personal.businessbook.domain.ExpenseInput
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

data class ExpenseItem(
    val id: Long,
    val date: LocalDate,
    val amount: Long,
    /** null = one-off "Other expense". */
    val headId: Long?,
    /** Expense name: the section name, or the one-off's own name. */
    val name: String,
    /** Amount per payment option name (non-zero only, Settings order). One entry normally; several for a combined payment. */
    val split: List<Pair<String, Long>>,
    val note: String,
) {
    /** "Cash" for a single type, or "Cash 500 + UPI 300" for a combined payment. */
    val payLabel: String
        get() = if (split.size <= 1) split.firstOrNull()?.first.orEmpty()
        else split.joinToString(" + ") { (name, amt) -> "$name ${Money.format(amt, symbol = false)}" }
}

data class ExpenseSection(
    /** null = the "Other expenses" section. */
    val headId: Long?,
    val name: String,
    val isActive: Boolean,
    val total: Long,
    /** Oldest first, like a register. */
    val items: List<ExpenseItem>,
)

data class ExpenseRegisterUiState(
    val loading: Boolean,
    val month: YearMonth,
    val available: List<YearMonth>,
    /** One per monthly expense name (Settings order): active ones, plus turned-off ones used this month. */
    val sections: List<ExpenseSection>,
    /** One-off expenses. */
    val other: ExpenseSection,
    val monthTotal: Long,
) {
    val isEmpty: Boolean get() = monthTotal == 0L && other.items.isEmpty() && sections.all { it.items.isEmpty() }
}

const val OTHER_EXPENSES_TITLE = "Other expenses"

/** Payment option id -> amount, as (name, amount) pairs in Settings order. Unknown ids show as "Payment". */
fun payMethodSplit(split: Map<Long, Long>, accounts: List<com.personal.businessbook.data.Account>): List<Pair<String, Long>> {
    val byId = accounts.associateBy { it.id }
    return split.entries
        .sortedWith(compareBy({ byId[it.key]?.sortOrder ?: Int.MAX_VALUE }, { it.key }))
        .map { (id, amount) -> (byId[id]?.name ?: "Payment") to amount }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseRegisterViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository

    val state: StateFlow<ExpenseRegisterUiState> = container.monthAndKeep
        .flatMapLatest { (month, keep) ->
            combine(repository.observeExpenses(month), repository.accounts) { expenses, accounts ->
                val heads = accounts.filter { it.kind == AccountKind.EXPENSE }
                val headName = heads.associate { it.id to it.name }
                val items = expenses.map { x ->
                    val it = x.expense
                    ExpenseItem(
                        id = it.id,
                        date = LocalDate.ofEpochDay(it.date),
                        amount = x.total,
                        headId = it.headId,
                        name = it.headId?.let { h -> headName[h] ?: "Expense $h" } ?: it.name,
                        split = payMethodSplit(x.split, accounts),
                        note = it.note,
                    )
                }
                val totals = ExpenseCalculator.totals(expenses.map { ExpenseInput(it.expense.headId, it.total) })
                val byHead = items.filter { it.headId != null }.groupBy { it.headId!! }
                val sections = heads
                    .filter { it.isActive || byHead.containsKey(it.id) }
                    .map { h -> ExpenseSection(h.id, h.name, h.isActive, totals.byHead[h.id] ?: 0L, byHead[h.id].orEmpty()) }
                ExpenseRegisterUiState(
                    loading = false,
                    month = month,
                    available = Retention.availableMonths(LocalDate.now(), keep),
                    sections = sections,
                    other = ExpenseSection(null, OTHER_EXPENSES_TITLE, true, totals.otherTotal, items.filter { it.headId == null }),
                    monthTotal = totals.monthTotal,
                )
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            ExpenseRegisterUiState(
                loading = true,
                month = container.selectedMonth.value,
                available = Retention.availableMonths(LocalDate.now(), container.keepMonths.value),
                sections = emptyList(),
                other = ExpenseSection(null, OTHER_EXPENSES_TITLE, true, 0L, emptyList()),
                monthTotal = 0L,
            ),
        )

    fun selectMonth(month: YearMonth) {
        container.selectedMonth.value = month
    }
}
