package com.personal.businessbook.ui.month

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.domain.Money
import com.personal.businessbook.report.PdfExporter
import com.personal.businessbook.report.ReportColumn
import com.personal.businessbook.report.reportColumns
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.components.AmountRow
import com.personal.businessbook.ui.components.DifferenceLabel
import com.personal.businessbook.ui.components.EmptyState
import com.personal.businessbook.ui.components.MonthSelector
import com.personal.businessbook.ui.components.MonthTitle
import com.personal.businessbook.ui.components.StatCard
import com.personal.businessbook.ui.theme.AmountStyle
import com.personal.businessbook.ui.theme.BoldAmount
import com.personal.businessbook.ui.theme.differenceColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val RowDate = DateTimeFormatter.ofPattern("dd EEE")
private val CardDate = DateTimeFormatter.ofPattern("dd MMM, EEEE")
private val CellHeight = 40.dp
private val DateWidth = 64.dp
private val CellWidth = 96.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthScreen(onOpenDay: (LocalDate) -> Unit, vm: MonthViewModel = viewModel(factory = AppViewModelFactory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tableView by rememberSaveable { mutableStateOf(true) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Monthly report") },
                actions = {
                    IconButton(
                        enabled = !state.loading && state.days.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                runCatching {
                                    val file = withContext(Dispatchers.IO) { PdfExporter.write(context, state) }
                                    PdfExporter.share(context, file)
                                }.onFailure {
                                    Toast.makeText(context, "Could not create PDF", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    ) { Icon(Icons.Filled.Share, contentDescription = "Share PDF") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            MonthSelector(state.month, state.available, vm::selectMonth, Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val t = state.totals
                StatCard("Business", Money.format(t.business), Modifier.weight(1f))
                StatCard("Balance", Money.format(t.balance), Modifier.weight(1f))
                StatCard("Diff", Money.formatSigned(t.difference), Modifier.weight(1f), differenceColor(t.difference))
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp, 12.dp)) {
                SegmentedButton(
                    selected = tableView, onClick = { tableView = true },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text("Table") }
                SegmentedButton(
                    selected = !tableView, onClick = { tableView = false },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("Cards") }
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.days.isEmpty() -> EmptyState(
                    "No entries for ${state.month.format(MonthTitle)}",
                    "Entries you add will appear here as a register.",
                )
                tableView -> RegisterTable(state, onOpenDay)
                else -> DayCards(state, onOpenDay)
            }
        }
    }
}

/** Register-style table: dates fixed on the left, amounts scroll sideways, TOTAL row at the bottom. */
@Composable
private fun RegisterTable(state: MonthUiState, onOpenDay: (LocalDate) -> Unit) {
    val columns = reportColumns(state)
    val rows = state.days.sortedBy { it.date }
    val hScroll = rememberScrollState()
    val headerBg = MaterialTheme.colorScheme.primaryContainer
    val totalBg = MaterialTheme.colorScheme.secondaryContainer
    val stripe = MaterialTheme.colorScheme.surfaceContainerLow

    Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Column(Modifier.width(DateWidth)) {
            Cell("Date", DateWidth, headerBg, bold = true, start = true)
            rows.forEachIndexed { i, r ->
                Cell(
                    r.date.format(RowDate), DateWidth, if (i % 2 == 1) stripe else Color.Transparent,
                    start = true, modifier = Modifier.clickable { onOpenDay(r.date) },
                )
            }
            Cell("TOTAL", DateWidth, totalBg, bold = true, start = true)
        }
        Column(Modifier.horizontalScroll(hScroll)) {
            Row { columns.forEach { Cell(it.title, CellWidth, headerBg, bold = true) } }
            rows.forEachIndexed { i, r ->
                Row(Modifier.clickable { onOpenDay(r.date) }) {
                    columns.forEach { c -> ValueCell(c, c.value(r), if (i % 2 == 1) stripe else Color.Transparent) }
                }
            }
            Row { columns.forEach { c -> ValueCell(c, c.total, totalBg, bold = true) } }
        }
    }
}

@Composable
private fun ValueCell(column: ReportColumn, value: Long, bg: Color, bold: Boolean = false) {
    val text = if (column.isDifference) (if (value == 0L) "✓" else Money.formatSigned(value, symbol = false))
    else Money.format(value, symbol = false)
    Cell(
        text, CellWidth, bg,
        bold = bold || column.isKey,
        color = if (column.isDifference) differenceColor(value) else Color.Unspecified,
    )
}

@Composable
private fun Cell(
    text: String,
    width: Dp,
    bg: Color,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    start: Boolean = false,
    color: Color = Color.Unspecified,
) {
    Box(
        modifier.width(width).height(CellHeight).background(bg).padding(horizontal = 8.dp),
        contentAlignment = if (start) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall.merge(if (bold) BoldAmount else AmountStyle),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (start) TextAlign.Start else TextAlign.End,
        )
    }
}

/** One card per day with every amount. */
@Composable
private fun DayCards(state: MonthUiState, onOpenDay: (LocalDate) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.days, key = { it.date.toEpochDay() }) { day ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpenDay(day.date) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            day.date.format(CardDate),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        DifferenceLabel(day.result.difference)
                    }
                    AmountRow("Business", Money.format(day.input.business))
                    AmountRow("Expenses", Money.format(day.input.expense))
                    AmountRow("Balance", Money.format(day.result.balance), bold = true)
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    state.upiColumns.forEach { acc -> AmountRow(acc.name, Money.format(day.input.upi[acc.id] ?: 0L)) }
                    AmountRow("Cash", Money.format(day.input.cash))
                    AmountRow("UPI + Cash", Money.format(day.result.received), bold = true)
                    if (state.otherColumns.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        state.otherColumns.forEach { acc -> AmountRow(acc.name, Money.format(day.input.other[acc.id] ?: 0L)) }
                        AmountRow("Other total", Money.format(day.result.otherTotal), bold = true)
                    }
                }
            }
        }
    }
}
