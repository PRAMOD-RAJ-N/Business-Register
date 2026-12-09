package com.personal.businessbook.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.DayWithAmounts
import com.personal.businessbook.domain.Calculator
import com.personal.businessbook.domain.DayInput
import com.personal.businessbook.domain.DayResult
import com.personal.businessbook.domain.Money
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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
    val upiAccounts: List<Account> = emptyList(),
    val otherAccounts: List<Account> = emptyList(),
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
            (upiAccounts + otherAccounts).any { Money.parse(amounts[it.id].orEmpty()) < 0 }
}

class EntryViewModel(private val container: AppContainer, savedState: SavedStateHandle) : ViewModel() {

    private val repository = container.repository
    private val _state = MutableStateFlow(EntryUiState())
    val state: StateFlow<EntryUiState> = _state.asStateFlow()

    init {
        val requested = savedState.get<Long>("date")?.let(LocalDate::ofEpochDay) ?: LocalDate.now()
        val today = LocalDate.now()
        val date = if (Retention.isDateAllowed(requested, today, container.keepMonths.value)) requested else today
        viewModelScope.launch {
            val existing = repository.getDay(date)
            _state.value = fromRecord(date, existing, repository.allAccounts())
        }
    }

    fun onBusiness(v: String) = _state.update { it.copy(business = v).withAutoCash() }
    fun onExpense(v: String) = _state.update { it.copy(expense = v).withAutoCash() }
    fun onAmount(accountId: Long, v: String) = _state.update { it.copy(amounts = it.amounts + (accountId to v)).withAutoCash() }

    /** Typing in Cash switches off auto-fill for this entry. */
    fun onCash(v: String) = _state.update { it.copy(cash = v, cashEdited = true) }

    /** Go back to the automatic Cash value. */
    fun useAutoCash() = _state.update { it.copy(cashEdited = false).withAutoCash() }
    fun messageShown() = _state.update { it.copy(message = null) }

    /**
     * Picking a date that already has a record opens that record (no duplicates).
     * Picking a free date keeps what was typed and moves this entry to the new date.
     */
    fun onDateSelected(date: LocalDate) {
        if (!Retention.isDateAllowed(date, LocalDate.now(), container.keepMonths.value) || date == _state.value.date) return
        viewModelScope.launch {
            val existing = repository.getDay(date)
            if (existing != null) {
                _state.value = fromRecord(date, existing, repository.allAccounts())
                    .copy(message = "Opened the saved entry for ${date.format(MESSAGE_DATE)}")
            } else {
                _state.update { it.copy(date = date) }
            }
        }
    }

    fun save() {
        val s = _state.value
        val input = s.input()
        viewModelScope.launch {
            repository.saveDay(
                entryId = s.entryId,
                date = s.date,
                business = input.business,
                expense = input.expense,
                cash = input.cash,
                amounts = input.upi + input.other,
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

    private fun fromRecord(date: LocalDate, record: DayWithAmounts?, accounts: List<Account>): EntryUiState {
        val saved = record?.amounts?.associate { it.accountId to it.amount }.orEmpty()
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
            upiAccounts = visible(AccountKind.UPI),
            otherAccounts = visible(AccountKind.OTHER),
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
