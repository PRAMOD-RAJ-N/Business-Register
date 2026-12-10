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
)

fun reportColumns(state: MonthUiState): List<ReportColumn> {
    val t = state.totals
    val cols = mutableListOf(
        ReportColumn("Business", { it.input.business }, t.business, isKey = true),
        ReportColumn("Expense", { it.input.expense }, t.expense),
        ReportColumn("Balance", { it.result.balance }, t.balance, isKey = true),
    )
    state.upiColumns.forEach { acc ->
        cols += ReportColumn(acc.name, { it.input.upi[acc.id] ?: 0L }, t.upiByAccount[acc.id] ?: 0L)
    }
    cols += ReportColumn("Online total", { it.result.upiTotal }, t.upiTotal, isKey = true)
    cols += ReportColumn("Cash", { it.input.cash }, t.cash)
    cols += ReportColumn("Online + Cash", { it.result.received }, t.received, isKey = true)
    cols += ReportColumn("Diff", { it.result.difference }, t.difference, isDifference = true)
    state.otherColumns.forEach { acc ->
        cols += ReportColumn(acc.name, { it.input.other[acc.id] ?: 0L }, t.otherByAccount[acc.id] ?: 0L)
    }
    if (state.otherColumns.isNotEmpty()) {
        cols += ReportColumn("Other total", { it.result.otherTotal }, t.otherTotal, isKey = true)
    }
    return cols
}
