package com.personal.businessbook.ui.home

import com.personal.businessbook.ui.components.AppIcons
import com.personal.businessbook.ui.LocalKeepMonths
import com.personal.businessbook.domain.Retention
import com.personal.businessbook.data.Account
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ListItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
    onAddPayment: () -> Unit = {},
    /** null = one-off "Other expense". */
    onAddExpense: (Long?) -> Unit = {},
    vm: MonthViewModel = viewModel(factory = AppViewModelFactory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val expenseNames by vm.expenseNames.collectAsStateWithLifecycle()
    val markedDates by vm.markedDates.collectAsStateWithLifecycle()
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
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
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add") },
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
                        "Tap \"+ Add\" to add today's figures, a payment or an expense.",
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

    if (showAdd) {
        QuickAddSheet(
            todaySaved = state.days.any { it.date == LocalDate.now() },
            expenseNames = expenseNames,
            onDismiss = { showAdd = false },
            onToday = { showAdd = false; onOpenDay(LocalDate.now()) },
            onAnotherDay = { showAdd = false; pickDate = true },
            onPayment = { showAdd = false; onAddPayment() },
            onExpense = { head -> showAdd = false; onAddExpense(head) },
        )
    }
    if (pickDate) {
        AnyDayPicker(initial = LocalDate.now(), marked = markedDates, onDismiss = { pickDate = false }, onPicked = { pickDate = false; onOpenDay(it) })
    }
}

/** "+ Add" menu: everything that can be added, one tap from Home. Expense first lists the expense names. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickAddSheet(
    todaySaved: Boolean,
    expenseNames: List<Account>,
    onDismiss: () -> Unit,
    onToday: () -> Unit,
    onAnotherDay: () -> Unit,
    onPayment: () -> Unit,
    onExpense: (Long?) -> Unit,
) {
    var choosingExpense by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Short menu: open fully, never half-way.
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            if (!choosingExpense) {
                Text("Add", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                QuickAddItem(Icons.Filled.Edit, "Today's entry", if (todaySaved) "Already saved — opens it to edit" else "Business, expenses, online, cash", onToday)
                QuickAddItem(Icons.Filled.DateRange, "Entry for another day", "Pick a date", onAnotherDay)
                QuickAddItem(AppIcons.Payments, "Payment", "Money paid from an online account or Cash", onPayment)
                QuickAddItem(AppIcons.Receipt, "Expense", "Vegetable, Gas, Ration… or another expense", { choosingExpense = true })
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                    IconButton(onClick = { choosingExpense = false }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to add menu")
                    }
                    Text("Which expense?", style = MaterialTheme.typography.titleLarge)
                }
                expenseNames.forEach { head ->
                    QuickAddItem(AppIcons.Receipt, head.name, null) { onExpense(head.id) }
                }
                QuickAddItem(Icons.Filled.Add, OTHER_EXPENSE_LABEL, "One-off: type its own name", { onExpense(null) })
            }
        }
    }
}

private const val OTHER_EXPENSE_LABEL = "Other expense"

@Composable
private fun QuickAddItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Date picker for "Entry for another day": only dates inside the kept months, never the future. */
/** Date picker for "Entry for another day": days with a saved entry show a dot. */
@Composable
private fun AnyDayPicker(initial: LocalDate, marked: Set<LocalDate>, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    com.personal.businessbook.ui.components.MarkedDatePickerDialog(
        initial = initial,
        marked = marked,
        markLabel = "Entry saved",
        keepMonths = LocalKeepMonths.current,
        onDismiss = onDismiss,
        onPicked = onPicked,
        confirmLabel = "Open",
    )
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
