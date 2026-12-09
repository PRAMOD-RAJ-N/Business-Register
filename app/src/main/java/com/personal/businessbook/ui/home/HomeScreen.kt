package com.personal.businessbook.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import com.personal.businessbook.ui.LocalBusinessName
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.domain.Money
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.components.AmountRow
import com.personal.businessbook.ui.components.DifferenceLabel
import com.personal.businessbook.ui.components.EmptyState
import com.personal.businessbook.ui.components.MonthSelector
import com.personal.businessbook.ui.components.MonthTitle
import com.personal.businessbook.ui.components.SectionTitle
import com.personal.businessbook.ui.components.StatCard
import com.personal.businessbook.ui.month.DayRow
import com.personal.businessbook.ui.month.MonthUiState
import com.personal.businessbook.ui.month.MonthViewModel
import com.personal.businessbook.ui.theme.AmountStyle
import com.personal.businessbook.ui.theme.differenceColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DayFormat = DateTimeFormatter.ofPattern("dd EEE")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenDay: (LocalDate) -> Unit,
    onSwitchBusiness: () -> Unit,
    vm: MonthViewModel = viewModel(factory = AppViewModelFactory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(LocalBusinessName.current, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    TextButton(onClick = onSwitchBusiness) { Text("Switch business") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onOpenDay(LocalDate.now()) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Today") },
            )
        },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        ) {
            item { MonthSelector(state.month, state.available, vm::selectMonth) }
            item { SummaryGrid(state) }
            item { PaymentTotals(state) }
            item { SectionTitle("Daily entries") }
            if (state.days.isEmpty()) {
                item {
                    EmptyState(
                        "No entries for ${state.month.format(MonthTitle)}",
                        "Tap \"Today\" to add today's figures.",
                    )
                }
            } else {
                items(state.days, key = { it.date.toEpochDay() }) { day ->
                    DayCard(day, onClick = { onOpenDay(day.date) })
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun SummaryGrid(state: MonthUiState) {
    val t = state.totals
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Business", Money.format(t.business), Modifier.weight(1f))
            StatCard("Expenses", Money.format(t.expense), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Balance", Money.format(t.balance), Modifier.weight(1f))
            StatCard(
                if (t.mismatchDays > 0) "Difference (${t.mismatchDays} days)" else "Difference",
                Money.formatSigned(t.difference),
                Modifier.weight(1f),
                valueColor = differenceColor(t.difference),
            )
        }
    }
}

@Composable
private fun PaymentTotals(state: MonthUiState) {
    val t = state.totals
    SectionTitle("Payments this month")
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            state.upiColumns.forEach { acc ->
                AmountRow(acc.name + if (acc.isActive) "" else " (off)", Money.format(t.upiByAccount[acc.id] ?: 0L))
            }
            AmountRow("Cash", Money.format(t.cash))
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            AmountRow("Online + Cash", Money.format(t.received), bold = true)
        }
    }
    if (state.otherColumns.isNotEmpty()) {
        SectionTitle("Other payments (separate)")
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                state.otherColumns.forEach { acc ->
                    AmountRow(acc.name + if (acc.isActive) "" else " (off)", Money.format(t.otherByAccount[acc.id] ?: 0L))
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                AmountRow("Total", Money.format(t.otherTotal), bold = true)
            }
        }
    }
}

@Composable
private fun DayCard(day: DayRow, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    day.date.format(DayFormat),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(64.dp),
                )
                Text(
                    "Biz ${Money.format(day.input.business)}   Exp ${Money.format(day.input.expense)}",
                    style = MaterialTheme.typography.bodyMedium.merge(AmountStyle),
                )
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(64.dp))
                Text(
                    "Bal ${Money.format(day.result.balance)}",
                    style = MaterialTheme.typography.bodyMedium.merge(AmountStyle),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                DifferenceLabel(day.result.difference)
            }
            val summary = buildString {
                append("Online ${Money.format(day.result.upiTotal)} · Cash ${Money.format(day.input.cash)}")
                if (day.result.otherTotal != 0L) append(" · Other ${Money.format(day.result.otherTotal)}")
            }
            Row(Modifier.padding(top = 2.dp)) {
                Spacer(Modifier.width(64.dp))
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall.merge(AmountStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
