package com.personal.businessbook.ui.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.DayRecord
import com.personal.businessbook.data.ExpenseItem
import com.personal.businessbook.domain.Calculator
import com.personal.businessbook.domain.DayInput
import com.personal.businessbook.domain.DayResult
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/** A named amount line (an online account, a payment, an Expense Register entry…). */
data class NamedAmount(val name: String, val amount: Long, val detail: String = "", val isAdvance: Boolean = false)

/** The daily entry of the selected date, calculated. */
data class DayEntryView(
    val input: DayInput,
    val result: DayResult,
    val online: List<NamedAmount>,
    val other: List<NamedAmount>,
    /** Empty = expense details were not added for this day. */
    val expenseItems: List<NamedAmount>,
)

data class DayReportUiState(
    val loading: Boolean = true,
    val date: LocalDate = LocalDate.now(),
    /** Null = no daily entry saved for this date. */
    val entry: DayEntryView? = null,
    val payments: List<NamedAmount> = emptyList(),
    val registerExpenses: List<NamedAmount> = emptyList(),
) {
    val paymentsTotal: Long get() = payments.sumOf { it.amount }
    val registerTotal: Long get() = registerExpenses.sumOf { it.amount }
    val isEmpty: Boolean get() = entry == null && payments.isEmpty() && registerExpenses.isEmpty()
}

/** Day-wise report: everything recorded on one chosen date. View only. */
@OptIn(ExperimentalCoroutinesApi::class)
class DayReportViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository

    /** Days that get a dot on the date picker. */
    val markedDates: StateFlow<Set<java.time.LocalDate>> =
        repository.recordedDates.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptySet())

    private val selected = MutableStateFlow(LocalDate.now())
    val date: StateFlow<LocalDate> = selected.asStateFlow()

    val state: StateFlow<DayReportUiState> = selected
        .flatMapLatest { container.repository.observeDay(it) }
        .map(::buildDayReport)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DayReportUiState())

    fun select(date: LocalDate) {
        if (Retention.isDateAllowed(date, LocalDate.now(), container.keepMonths.value)) selected.value = date
    }
}

/** Turns one date's raw records into what the Day-wise report shows. */
fun buildDayReport(r: DayRecord): DayReportUiState {
    val byId = r.accounts.associateBy { it.id }
    val entry = r.entry?.let { e ->
        val amounts = e.amounts.filter { it.amount != 0L }
        fun of(kind: AccountKind) = amounts.filter { byId[it.accountId]?.kind == kind }
            .sortedBy { byId[it.accountId]?.sortOrder ?: Int.MAX_VALUE }
        val upi = of(AccountKind.UPI)
        val other = of(AccountKind.OTHER)
        val input = DayInput(
            e.entry.business, e.entry.expense, e.entry.cash,
            upi.associate { it.accountId to it.amount }, other.associate { it.accountId to it.amount },
        )
        DayEntryView(
            input = input,
            result = Calculator.day(input),
            online = upi.map { NamedAmount(byId[it.accountId]?.name.orEmpty(), it.amount) },
            other = other.map { NamedAmount(byId[it.accountId]?.name.orEmpty(), it.amount) },
            expenseItems = e.expenseItems.sortedBy(ExpenseItem::sortOrder).map { NamedAmount(it.name, it.amount, detail = it.methodId?.let { m -> byId[m]?.name }.orEmpty(), isAdvance = it.isAdvance) },
        )
    }
    return DayReportUiState(
        loading = false,
        date = r.date,
        entry = entry,
        payments = r.payments.map { p ->
            NamedAmount(
                name = "Paid from " + (p.accountId?.let { byId[it]?.name } ?: "Cash"),
                amount = p.amount,
                detail = p.note,
            )
        },
        registerExpenses = r.expenses.map { x ->
            val split = com.personal.businessbook.ui.expenses.payMethodSplit(x.split, r.accounts)
            val how = if (split.size == 1) split.first().first
            else split.joinToString(" + ") { (n, v) -> "$n ${com.personal.businessbook.domain.Money.format(v)}" }
            NamedAmount(
                name = x.expense.headId?.let { byId[it]?.name } ?: x.expense.name,
                amount = x.total,
                detail = listOf(how, x.expense.note).filter(String::isNotBlank).joinToString(" · "),
            )
        },
    )
}

