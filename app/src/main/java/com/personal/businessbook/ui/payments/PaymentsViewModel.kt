package com.personal.businessbook.ui.payments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.isCashPayMethod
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
    /** [fromOther] by type, in settings order: "Party amount" 10000, "Scale coin" 2000… */
    val otherByType: List<Pair<String, Long>> = emptyList(),
    /** Part of [paid] from the Expense tab (expenses paid from this source). */
    val paidExpenses: Long = 0,
) {
    val remaining: Long get() = collected - paid

    /** Collected from daily entries (Online / Cash), without other payments. */
    val daily: Long get() = collected - fromOther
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
    /** All other payments of the month by type (for the TOTAL card). */
    val otherByType: List<Pair<String, Long>> = emptyList(),
    /** Expense tab amounts taken from the sources this month (included in their and the TOTAL Paid). */
    val paidExpenses: Long = 0,
    /** Latest first. */
    val payments: List<PaymentRow>,
)

const val CASH_NAME = "Cash"

@OptIn(ExperimentalCoroutinesApi::class)
class PaymentsViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository

    val state: StateFlow<PaymentsUiState> = container.monthAndKeep
        .flatMapLatest { (month, keep) ->
            combine(
                repository.observeMonth(month),
                repository.observePayments(month),
                repository.accounts,
                repository.observeExpenses(month),
            ) { entries, payments, accounts, expenses ->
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
                // Same, by type: source (null = Cash) -> other type id -> amount.
                val otherBySourceAndType: Map<Long?, Map<Long, Long>> = entries
                    .flatMap { e ->
                        e.otherSplit().filterKeys { kindOf[it] == AccountKind.OTHER }
                            .flatMap { (otherId, parts) -> parts.map { (src, amount) -> Triple(src, otherId, amount) } }
                    }
                    .groupBy { it.first }
                    .mapValues { (_, list) -> list.groupBy({ it.second }, { it.third }).mapValues { it.value.sum() } }
                val otherOrder = accounts.filter { it.kind == AccountKind.OTHER }.sortedBy { it.sortOrder }.map { it.id }
                fun typed(byType: Map<Long, Long>) =
                    otherOrder.mapNotNull { id -> byType[id]?.takeIf { it != 0L }?.let { (names[id] ?: "Other") to it } }
                // Expense tab: the "Cash" option comes out of Cash; a UPI part comes out of the account it was paid from.
                val cashMethodIds = accounts.filter(::isCashPayMethod).map { it.id }.toSet()
                val expensesPaid: Map<Long?, Long> = expenses.flatMap { it.pays }
                    .mapNotNull { p ->
                        when {
                            p.sourceId != null -> p.sourceId to p.amount
                            p.methodId in cashMethodIds -> null to p.amount
                            else -> null
                        }
                    }
                    .groupBy({ it.first }, { it.second })
                    .mapValues { it.value.sum() }
                val upiIds = accounts
                    .filter { it.kind == AccountKind.UPI && (it.isActive || it.id in paidIds || (monthState.totals.upiByAccount[it.id] ?: 0L) != 0L) }
                    .map { it.id }
                val rows = PaymentCalculator.bySource(
                    upiAccountIds = upiIds,
                    upiCollected = monthState.totals.upiByAccount,
                    cashCollected = monthState.totals.cash,
                    payments = payments.map { PaymentInput(it.accountId, it.amount) },
                    otherCollected = otherCollected,
                    expensesPaid = expensesPaid,
                )
                fun nameOf(id: Long?) = if (id == null) CASH_NAME else names[id] ?: "Account $id"
                PaymentsUiState(
                    loading = false,
                    month = month,
                    available = container.availableMonths(keep),
                    sources = rows.map {
                        SourceBalance(
                            it.accountId, nameOf(it.accountId), it.collected, it.paid, it.fromOther,
                            otherByType = typed(otherBySourceAndType[it.accountId].orEmpty()),
                            paidExpenses = it.paidExpenses,
                        )
                    },
                    total = PaymentCalculator.total(rows),
                    paidExpenses = expensesPaid.values.sum(),
                    otherByType = typed(
                        otherBySourceAndType.values.flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() },
                    ),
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
