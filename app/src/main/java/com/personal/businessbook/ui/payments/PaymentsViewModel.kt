package com.personal.businessbook.ui.payments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.domain.PaymentCalculator
import com.personal.businessbook.domain.PaymentInput
import com.personal.businessbook.domain.PaymentTotals
import com.personal.businessbook.domain.Retention
import com.personal.businessbook.ui.month.buildMonthState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

/** One card on the Payments tab: a UPI account or Cash. */
data class SourceBalance(
    /** null = Cash. */
    val accountId: Long?,
    val name: String,
    val collected: Long,
    val paid: Long,
    /** Part of [collected] from other payments (Party amount, Scale coin…) that came through this source. */
    val fromOther: Long = 0,
) {
    val remaining: Long get() = collected - paid
}

data class PaymentRow(
    val id: Long,
    val date: LocalDate,
    val amount: Long,
    /** null = Cash. */
    val accountId: Long?,
    /** "Cash" or the UPI account name. */
    val sourceName: String,
    val note: String,
    /** Optional "Paid by" payment option name (Cheque, Online transfer…); null = not given. */
    val payMethodName: String? = null,
) {
    /** "MNG" or "MNG · by Cheque". */
    val sourceLabel: String get() = if (payMethodName == null) sourceName else "$sourceName · by $payMethodName"
}

data class PaymentsUiState(
    val loading: Boolean,
    val month: YearMonth,
    val available: List<YearMonth>,
    /** UPI accounts first (settings order), Cash last. */
    val sources: List<SourceBalance>,
    val total: PaymentTotals,
    /** Latest first. */
    val payments: List<PaymentRow>,
)

const val CASH_NAME = "Cash"

@OptIn(ExperimentalCoroutinesApi::class)
class PaymentsViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository

    val state: StateFlow<PaymentsUiState> = container.monthAndKeep
        .flatMapLatest { (month, keep) ->
            combine(repository.observeMonth(month), repository.observePayments(month), repository.accounts) { entries, payments, accounts ->
                val monthState = buildMonthState(month, entries, accounts, container.availableMonths(keep))
                val names = accounts.associate { it.id to it.name }
                val paidIds = payments.mapNotNull { it.accountId }.toSet()
                // Other payment types (Party amount, Scale coin…) per source they came through (null = Cash);
                // one amount can be split, e.g. 5000 UPI1 + 5000 UPI2 + 5000 Cash.
                val kindOf = accounts.associate { it.id to it.kind }
                val otherCollected: Map<Long?, Long> = entries
                    .flatMap { e -> e.otherSplit().filterKeys { kindOf[it] == AccountKind.OTHER }.values.flatMap { it.entries } }
                    .groupBy({ it.key }, { it.value })
                    .mapValues { (_, list) -> list.sum() }
                val upiIds = accounts
                    .filter { it.kind == AccountKind.UPI && (it.isActive || it.id in paidIds || (monthState.totals.upiByAccount[it.id] ?: 0L) != 0L) }
                    .map { it.id }
                val rows = PaymentCalculator.bySource(
                    upiAccountIds = upiIds,
                    upiCollected = monthState.totals.upiByAccount,
                    cashCollected = monthState.totals.cash,
                    payments = payments.map { PaymentInput(it.accountId, it.amount) },
                    otherCollected = otherCollected,
                )
                fun nameOf(id: Long?) = if (id == null) CASH_NAME else names[id] ?: "Account $id"
                PaymentsUiState(
                    loading = false,
                    month = month,
                    available = container.availableMonths(keep),
                    sources = rows.map { SourceBalance(it.accountId, nameOf(it.accountId), it.collected, it.paid, it.fromOther) },
                    total = PaymentCalculator.total(rows),
                    payments = payments.map {
                        PaymentRow(
                            it.id, LocalDate.ofEpochDay(it.date), it.amount, it.accountId, nameOf(it.accountId), it.note,
                            payMethodName = it.payMethodId?.let { m -> names[m] ?: "Payment" },
                        )
                    },
                )
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PaymentsUiState(
                loading = true,
                month = container.selectedMonth.value,
                available = container.availableMonths(),
                sources = emptyList(),
                total = PaymentTotals(0, 0),
                payments = emptyList(),
            ),
        )

    fun selectMonth(month: YearMonth) {
        container.selectedMonth.value = month
    }
}
