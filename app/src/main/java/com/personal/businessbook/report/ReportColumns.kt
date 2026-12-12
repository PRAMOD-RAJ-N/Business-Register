package com.personal.businessbook.report

import com.personal.businessbook.ui.month.DayRow
import com.personal.businessbook.ui.month.MonthUiState

/** One column of the register table; shared by the on-screen table and the PDF. */
data class ReportColumn(
    val title: String,
    val value: (DayRow) -> Long,
    val total: Long,
    val isDifference: Boolean = false,
    val isKey: Boolean = false,
    /** 0 = business/expense/balance, 1 = online + cash, 2 = other payments (cards draw a line between groups). */
    val group: Int = 0,
)

fun reportColumns(state: MonthUiState): List<ReportColumn> {
    val t = state.totals
    val cols = mutableListOf(
        ReportColumn("Business", { it.input.business }, t.business, isKey = true),
        ReportColumn("Expense", { it.input.expense }, t.expense),
        ReportColumn("Balance", { it.result.balance }, t.balance, isKey = true),
    )
    state.upiColumns.forEach { acc ->
        cols += ReportColumn(acc.name, { it.input.upi[acc.id] ?: 0L }, t.upiByAccount[acc.id] ?: 0L, group = 1)
    }
    cols += ReportColumn("Online total", { it.result.upiTotal }, t.upiTotal, isKey = true, group = 1)
    cols += ReportColumn("Cash", { it.input.cash }, t.cash, group = 1)
    cols += ReportColumn("Online + Cash", { it.result.received }, t.received, isKey = true, group = 1)
    cols += ReportColumn("Diff", { it.result.difference }, t.difference, isDifference = true, group = 1)
    state.otherColumns.forEach { acc ->
        cols += ReportColumn(acc.name, { it.input.other[acc.id] ?: 0L }, t.otherByAccount[acc.id] ?: 0L, group = 2)
    }
    if (state.otherColumns.isNotEmpty()) {
        cols += ReportColumn("Other total", { it.result.otherTotal }, t.otherTotal, isKey = true, group = 2)
    }
    return cols
}
