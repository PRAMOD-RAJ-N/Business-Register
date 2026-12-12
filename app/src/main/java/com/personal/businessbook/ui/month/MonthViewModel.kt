package com.personal.businessbook.ui.month

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.DayWithAmounts
import com.personal.businessbook.domain.Calculator
import com.personal.businessbook.domain.DayInput
import com.personal.businessbook.domain.DayResult
import com.personal.businessbook.domain.MonthResult
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class DayRow(
    val date: LocalDate,
    val input: DayInput,
    val result: DayResult,
    /** Ticked by the owner after checking this day. */
    val checked: Boolean = false,
)

data class MonthUiState(
    val loading: Boolean,
    val month: YearMonth,
    val available: List<YearMonth>,
    /** UPI accounts to show: active ones plus inactive ones used this month. */
    val upiColumns: List<Account>,
    /** Other payment types to show, same rule. */
    val otherColumns: List<Account>,
    /** Latest date first. */
    val days: List<DayRow>,
    val totals: MonthResult,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MonthViewModel(private val container: AppContainer) : ViewModel() {

    private val repository = container.repository

    /** Days that get a dot on the date picker. */
    val markedDates: StateFlow<Set<java.time.LocalDate>> =
        repository.entryDates.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptySet())

    val state: StateFlow<MonthUiState> = container.monthAndKeep
        .flatMapLatest { (month, keep) -> repository.observeMonth(month).map { Triple(month, keep, it) } }
        .combine(repository.accounts) { (month, keep, entries), accounts -> buildMonthState(month, entries, accounts, container.availableMonths(keep)) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            MonthUiState(
                loading = true,
                month = container.selectedMonth.value,
                available = container.availableMonths(),
                upiColumns = emptyList(),
                otherColumns = emptyList(),
                days = emptyList(),
                totals = MonthResult.EMPTY,
            ),
        )

    /** Active monthly expense names (Settings order), for "+ Add → Expense" on Home. */
    val expenseNames: StateFlow<List<Account>> = repository.accounts
        .map { list -> list.filter { it.kind == AccountKind.EXPENSE && it.isActive } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectMonth(month: YearMonth) {
        container.selectedMonth.value = month
    }

    /** Tick / untick a day after checking it. Table and cards both show the same tick. */
    fun setChecked(date: LocalDate, checked: Boolean) {
        viewModelScope.launch { repository.setDayChecked(date, checked) }
    }

    /** Column titles hidden in the table and cards (saved per business). Empty = show all. */
    /** Tick boxes for checking days; turned on per business in Settings (off by default). */
    val tickEnabled: StateFlow<Boolean> =
        repository.monthTickEnabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val hiddenColumns: StateFlow<Set<String>> =
        repository.monthHiddenColumns.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun setHiddenColumns(titles: Set<String>) {
        viewModelScope.launch { repository.setMonthHiddenColumns(titles) }
    }
}

/** Turns raw month records into calculated rows and totals. Shared with the Payments tab. */
fun buildMonthState(
    month: YearMonth,
    entries: List<DayWithAmounts>,
    accounts: List<Account>,
    available: List<YearMonth> = Retention.availableMonths(LocalDate.now()),
): MonthUiState {
    val kindOf = accounts.associate { it.id to it.kind }
    val days = entries.map { e ->
        val upi = e.amounts.filter { kindOf[it.accountId] == AccountKind.UPI }.associate { it.accountId to it.amount }
        val other = e.amounts.filter { kindOf[it.accountId] == AccountKind.OTHER }.associate { it.accountId to it.amount }
        val input = DayInput(e.entry.business, e.entry.expense, e.entry.cash, upi, other)
        DayRow(LocalDate.ofEpochDay(e.entry.date), input, Calculator.day(input), e.entry.checked)
    }
    val usedIds = entries.flatMap { e -> e.amounts.filter { it.amount != 0L }.map { it.accountId } }.toSet()
    fun columns(kind: AccountKind) = accounts.filter { it.kind == kind && (it.isActive || it.id in usedIds) }
    return MonthUiState(
        loading = false,
        month = month,
        available = available,
        upiColumns = columns(AccountKind.UPI),
        otherColumns = columns(AccountKind.OTHER),
        days = days,
        totals = Calculator.month(days.map { it.input }),
    )
}
