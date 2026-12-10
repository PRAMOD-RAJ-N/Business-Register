package com.personal.businessbook.ui.payments

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.AccountKind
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

/** Where the money was paid from. [accountId] null = Cash. */
data class PaymentSourceOption(val accountId: Long?, val name: String)

const val PAYMENT_NOTE_MAX = 60

data class PaymentEditUiState(
    val loading: Boolean = true,
    /** 0 = new payment. */
    val id: Long = 0,
    val date: LocalDate = LocalDate.now(),
    val amount: String = "",
    /** False until the user picks a source (new payments start with nothing chosen). */
    val sourceChosen: Boolean = false,
    /** Meaningful only when [sourceChosen]; null = Cash. */
    val accountId: Long? = null,
    val note: String = "",
    /** UPI accounts (settings order), Cash last. */
    val sources: List<PaymentSourceOption> = emptyList(),
    /** Optional "Paid by" payment option id (Cheque, Online transfer…); null = not given. */
    val payMethodId: Long? = null,
    /** Payment options offered for "Paid by": active ones, plus the saved one if turned off. */
    val payMethods: List<com.personal.businessbook.data.Account> = emptyList(),
    val finished: Boolean = false,
) {
    val isExisting: Boolean get() = id != 0L
    val amountValue: Long get() = Money.parse(amount)
    val canSave: Boolean get() = amountValue > 0L && sourceChosen

    fun isSelected(option: PaymentSourceOption): Boolean = sourceChosen && accountId == option.accountId
}

class PaymentEditViewModel(private val container: AppContainer, savedState: SavedStateHandle) : ViewModel() {

    private val repository = container.repository

    /** Days that get a dot on the date picker. */
    val markedDates: StateFlow<Set<java.time.LocalDate>> =
        repository.paymentDates.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptySet())
    private val _state = MutableStateFlow(PaymentEditUiState())
    val state: StateFlow<PaymentEditUiState> = _state.asStateFlow()

    init {
        val id = savedState.get<Long>("id") ?: 0L
        viewModelScope.launch {
            val today = LocalDate.now()
            val existing = if (id != 0L) repository.getPayment(id) else null
            val accounts = repository.allAccounts()
            val currentAccountId = existing?.accountId
            val upi = accounts
                .filter { it.kind == AccountKind.UPI && (it.isActive || it.id == currentAccountId) }
                .map { PaymentSourceOption(it.id, if (it.isActive) it.name else "${it.name} (off)") }
                .toMutableList()
            // The payment's account may no longer exist; still show it so the selection is visible.
            if (currentAccountId != null && upi.none { it.accountId == currentAccountId }) {
                upi += PaymentSourceOption(currentAccountId, "Account $currentAccountId")
            }
            val sources = upi + PaymentSourceOption(null, CASH_NAME)
            val payMethods = accounts.filter { it.kind == AccountKind.PAYMETHOD && (it.isActive || it.id == existing?.payMethodId) }

            _state.value = if (existing != null) {
                val saved = LocalDate.ofEpochDay(existing.date)
                PaymentEditUiState(
                    loading = false,
                    id = existing.id,
                    date = if (Retention.isDateAllowed(saved, today, container.keepMonths.value)) saved else today,
                    amount = existing.amount.toString(),
                    sourceChosen = true,
                    accountId = existing.accountId,
                    note = existing.note.take(PAYMENT_NOTE_MAX),
                    sources = sources,
                    payMethodId = existing.payMethodId,
                    payMethods = payMethods,
                )
            } else {
                PaymentEditUiState(loading = false, date = container.defaultNewDate(today), sources = sources, payMethods = payMethods)
            }
        }
    }

    fun onAmount(v: String) = _state.update { it.copy(amount = AmountExpression.sanitize(v)) }
    fun onNote(v: String) = _state.update { it.copy(note = v.replace('\n', ' ').take(PAYMENT_NOTE_MAX)) }
    fun onSource(option: PaymentSourceOption) = _state.update { it.copy(sourceChosen = true, accountId = option.accountId) }

    /** Picks the "Paid by" option; picking the chosen one again clears it (it is optional). */
    fun onPayMethod(id: Long) = _state.update { it.copy(payMethodId = if (it.payMethodId == id) null else id) }

    fun onDateSelected(date: LocalDate) {
        if (!Retention.isDateAllowed(date, LocalDate.now(), container.keepMonths.value)) return
        _state.update { it.copy(date = date) }
    }

    fun save() {
        val s = _state.value
        if (!s.canSave || s.finished) return
        viewModelScope.launch {
            repository.savePayment(
                id = s.id,
                date = s.date,
                amount = s.amountValue,
                accountId = s.accountId,
                note = s.note,
                payMethodId = s.payMethodId,
            )
            _state.update { it.copy(finished = true) }
        }
    }

    fun delete() {
        val id = _state.value.id
        if (id == 0L) return
        viewModelScope.launch {
            repository.deletePayment(id)
            _state.update { it.copy(finished = true) }
        }
    }
}
