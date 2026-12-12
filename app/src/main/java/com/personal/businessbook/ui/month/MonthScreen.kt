package com.personal.businessbook.ui.month

import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import com.personal.businessbook.ui.components.ColumnPickerDialog
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.TextButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.personal.businessbook.ui.components.PdfActions
import com.personal.businessbook.ui.components.pdfFileName
import com.personal.businessbook.ui.LocalBusinessName
import com.personal.businessbook.ui.components.StatCard
import com.personal.businessbook.ui.theme.AmountStyle
import com.personal.businessbook.ui.theme.BoldAmount
import com.personal.businessbook.ui.theme.differenceColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val RowDate = DateTimeFormatter.ofPattern("dd EEE")
private val CardDate = DateTimeFormatter.ofPattern("dd MMM, EEEE")
private val CellHeight = 40.dp
private val DateWidth = 64.dp
private val TickWidth = 40.dp
private val CellWidth = 96.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthScreen(onOpenDay: (LocalDate) -> Unit, onDayReport: () -> Unit, vm: MonthViewModel = viewModel(factory = AppViewModelFactory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val hidden by vm.hiddenColumns.collectAsStateWithLifecycle()
    val tickEnabled by vm.tickEnabled.collectAsStateWithLifecycle()
    // null = ticks are off for this business (Settings), so no tick column / tick boxes are shown.
    val onChecked: ((LocalDate, Boolean) -> Unit)? = if (tickEnabled) vm::setChecked else null
    var tableView by rememberSaveable { mutableStateOf(true) }
    var pickColumns by remember { mutableStateOf(false) }
    val allColumns = reportColumns(state)
    // Columns chosen for viewing (all by default); at least one always stays.
    val shown = allColumns.filter { it.title !in hidden }.ifEmpty { allColumns }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Monthly report") },
                actions = {
                    val businessName = LocalBusinessName.current
                    PdfActions(
                        fileName = pdfFileName(businessName, "${state.month}"),
                        enabled = !state.loading && state.days.isNotEmpty(),
                        columns = PdfExporter.columnTitles(state),
                    ) { out, selected -> PdfExporter.render(state, out, businessName, selected) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            MonthSelector(state.month, state.available, vm::selectMonth, Modifier.padding(horizontal = 16.dp))
            OutlinedButton(onClick = onDayReport, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Icon(Icons.Filled.DateRange, contentDescription = null)
                Text("Day-wise report", modifier = Modifier.padding(start = 8.dp))
            }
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
            if (!state.loading && state.days.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val checked = state.days.count { it.checked }
                    Text(
                        if (tickEnabled) "✓ $checked of ${state.days.size} days checked" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (checked == state.days.size) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { pickColumns = true }) {
                        Text(if (shown.size == allColumns.size) "Columns" else "Columns (${shown.size}/${allColumns.size})")
                    }
                }
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.days.isEmpty() -> EmptyState(
                    "No entries for ${state.month.format(MonthTitle)}",
                    "Entries you add will appear here as a register.",
                )
                tableView -> RegisterTable(state, shown, onOpenDay, onChecked)
                else -> DayCards(state, shown, onOpenDay, onChecked)
            }
        }
    }

    if (pickColumns) {
        val titles = allColumns.map { it.title }
        ColumnPickerDialog(
            columns = titles,
            title = "Columns to show",
            confirmLabel = "Show",
            initial = titles.indices.filter { titles[it] in shown.map(ReportColumn::title) }.toSet(),
            onDismiss = { pickColumns = false },
            onConfirm = { selected ->
                pickColumns = false
                // Keep hidden titles of columns not in this month (e.g. an account turned off), replace the rest.
                vm.setHiddenColumns((hidden - titles.toSet()) + titles.filterIndexed { i, _ -> i !in selected })
            },
        )
    }
}

/** Tick box for one day; the same tick shows in the table and the cards. */
@Composable
private fun DayTick(day: DayRow, onChecked: (LocalDate, Boolean) -> Unit) {
    // The whole 40dp cell is the touch target, so it is easy to tap on a phone.
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .toggleable(value = day.checked, role = Role.Checkbox) { onChecked(day.date, it) }
            .semantics { contentDescription = "Checked ${day.date.format(RowDate)}" },
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Checkbox(checked = day.checked, onCheckedChange = null)
        }
    }
}

/** Register-style table: tick + dates fixed on the left, amounts scroll sideways, TOTAL row at the bottom. */
@Composable
private fun RegisterTable(
    state: MonthUiState,
    columns: List<ReportColumn>,
    onOpenDay: (LocalDate) -> Unit,
    onChecked: ((LocalDate, Boolean) -> Unit)?,
) {
    val rows = state.days.sortedBy { it.date }
    val checkedBg = MaterialTheme.colorScheme.tertiaryContainer
    val hScroll = rememberScrollState()
    val headerBg = MaterialTheme.colorScheme.primaryContainer
    val totalBg = MaterialTheme.colorScheme.secondaryContainer
    val stripe = MaterialTheme.colorScheme.surfaceContainerLow

    fun rowBg(i: Int, r: DayRow) = when {
        onChecked != null && r.checked -> checkedBg
        i % 2 == 1 -> stripe
        else -> Color.Transparent
    }

    Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        if (onChecked != null) {
            Column(Modifier.width(TickWidth)) {
                Cell("✓", TickWidth, headerBg, bold = true, start = true)
                rows.forEachIndexed { i, r ->
                    Box(Modifier.width(TickWidth).height(CellHeight).background(rowBg(i, r)), contentAlignment = Alignment.Center) {
                        DayTick(r, onChecked)
                    }
                }
                Cell("", TickWidth, totalBg)
            }
        }
        Column(Modifier.width(DateWidth)) {
            Cell("Date", DateWidth, headerBg, bold = true, start = true)
            rows.forEachIndexed { i, r ->
                Cell(
                    r.date.format(RowDate), DateWidth, rowBg(i, r),
                    start = true, modifier = Modifier.clickable { onOpenDay(r.date) },
                )
            }
            Cell("TOTAL", DateWidth, totalBg, bold = true, start = true)
        }
        Column(Modifier.horizontalScroll(hScroll)) {
            Row { columns.forEach { Cell(it.title, CellWidth, headerBg, bold = true) } }
            rows.forEachIndexed { i, r ->
                Row(Modifier.clickable { onOpenDay(r.date) }) {
                    columns.forEach { c -> ValueCell(c, c.value(r), rowBg(i, r)) }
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

/** One card per day with the chosen columns; a tick at the top marks the day as checked. */
@Composable
private fun DayCards(
    state: MonthUiState,
    columns: List<ReportColumn>,
    onOpenDay: (LocalDate) -> Unit,
    onChecked: ((LocalDate, Boolean) -> Unit)?,
) {
    val showDiff = columns.any { it.isDifference }
    val body = columns.filterNot { it.isDifference }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.days, key = { it.date.toEpochDay() }) { day ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpenDay(day.date) },
                colors = CardDefaults.cardColors(
                    containerColor = if (onChecked != null && day.checked) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(Modifier.padding(start = if (onChecked != null) 8.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = TickWidth)) {
                        if (onChecked != null) {
                            Box(Modifier.width(TickWidth), contentAlignment = Alignment.Center) { DayTick(day, onChecked) }
                        }
                        Text(
                            day.date.format(CardDate),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (showDiff) DifferenceLabel(day.result.difference)
                    }
                    Column(Modifier.padding(start = 8.dp)) {
                        body.forEachIndexed { i, c ->
                            if (i > 0 && c.group != body[i - 1].group) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            AmountRow(c.title, Money.format(c.value(day)), bold = c.isKey)
                        }
                    }
                }
            }
        }
    }
}
