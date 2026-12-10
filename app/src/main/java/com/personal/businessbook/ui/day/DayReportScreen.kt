package com.personal.businessbook.ui.day

import com.personal.businessbook.ui.theme.BoldAmount
import com.personal.businessbook.ui.components.AdvanceTag
import com.personal.businessbook.ui.components.AdvanceColors
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.domain.Money
import com.personal.businessbook.domain.Retention
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.LocalKeepMonths
import com.personal.businessbook.ui.components.AmountRow
import com.personal.businessbook.ui.components.DifferenceLabel
import com.personal.businessbook.ui.components.SectionTitle
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DateTitle = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy")
private const val DAY_MS = 86_400_000L

/** Day-wise report: pick a date on the calendar and see everything recorded that day. View only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayReportScreen(
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    vm: DayReportViewModel = viewModel(factory = AppViewModelFactory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val selected by vm.date.collectAsStateWithLifecycle()
    val keepMonths = LocalKeepMonths.current
    val today = LocalDate.now()
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = selected.toEpochDay() * DAY_MS,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                Retention.isDateAllowed(LocalDate.ofEpochDay(Math.floorDiv(utcTimeMillis, DAY_MS)), today, keepMonths)

            override fun isSelectableYear(year: Int) = year in (today.year - 2)..today.year
        },
    )
    LaunchedEffect(picker) {
        snapshotFlow { picker.selectedDateMillis }.collect { ms ->
            if (ms != null) vm.select(LocalDate.ofEpochDay(Math.floorDiv(ms, DAY_MS)))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Day-wise report") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
        ) {
            DatePicker(state = picker, title = null, headline = null, showModeToggle = false)
            HorizontalDivider()
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    state.date.format(DateTitle),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (!state.loading) DayDetails(state, onOpenDay)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun DayDetails(state: DayReportUiState, onOpenDay: (LocalDate) -> Unit) {
    val e = state.entry
    if (e == null) {
        Note(if (state.isEmpty) "Nothing recorded on this day." else "No daily entry saved for this day.")
    } else {
        val r = e.result
        SectionTitle("Daily entry")
        AmountRow("Business", Money.format(e.input.business), bold = true)
        AmountRow("Expenses", Money.format(e.input.expense), bold = true)
        DetailCard {
            if (e.expenseItems.isEmpty()) {
                Text(
                    "Expense details were not added for this day.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                e.expenseItems.forEach { item ->
                    val label = if (item.detail.isBlank()) item.name else "${item.name} · ${item.detail}"
                    if (item.isAdvance) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(AdvanceColors.background)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = AdvanceColors.content, modifier = Modifier.weight(1f))
                            AdvanceTag(Modifier.padding(horizontal = 8.dp))
                            Text(Money.format(item.amount), style = MaterialTheme.typography.bodyMedium.merge(BoldAmount), color = AdvanceColors.content)
                        }
                    } else {
                        AmountRow(label, Money.format(item.amount))
                    }
                }
                AmountRow("Total of details", Money.format(e.expenseItems.sumOf { it.amount }), bold = true)
                val advance = e.expenseItems.filter { it.isAdvance }.sumOf { it.amount }
                if (advance != 0L) AmountRow("Advance total", Money.format(advance), bold = true, color = AdvanceColors.content)
            }
        }
        AmountRow("Balance (Business − Expenses)", Money.format(r.balance), bold = true)
        if (e.online.isNotEmpty()) DetailCard { e.online.forEach { AmountRow(it.name, Money.format(it.amount)) } }
        AmountRow("Online total", Money.format(r.upiTotal), bold = true)
        AmountRow("Cash", Money.format(e.input.cash), bold = true)
        AmountRow("Online + Cash", Money.format(r.received), bold = true)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Difference", style = MaterialTheme.typography.bodyMedium)
            DifferenceLabel(r.difference)
        }
        if (e.other.isNotEmpty()) {
            SectionTitle("Other payments (separate)")
            e.other.forEach { AmountRow(it.name, Money.format(it.amount)) }
            AmountRow("Other total", Money.format(r.otherTotal), bold = true)
        }
    }
    TextButton(onClick = { onOpenDay(state.date) }) { Text(if (e == null) "Add entry for this day" else "Edit this day") }

    SectionTitle("Payments")
    if (state.payments.isEmpty()) Note("No payments on this day.") else {
        state.payments.forEach { Line(it) }
        AmountRow("Payments total", Money.format(state.paymentsTotal), bold = true)
    }

    SectionTitle("Expense Register")
    if (state.registerExpenses.isEmpty()) Note("No Expense Register entries on this day.") else {
        state.registerExpenses.forEach { Line(it) }
        AmountRow("Expense Register total", Money.format(state.registerTotal), bold = true)
    }
}

@Composable
private fun Line(item: NamedAmount) {
    Column {
        AmountRow(item.name, Money.format(item.amount))
        if (item.detail.isNotBlank()) {
            Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DetailCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { content() }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}
