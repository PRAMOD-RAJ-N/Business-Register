package com.personal.businessbook.ui.entry

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.domain.Money
import com.personal.businessbook.domain.Retention
import com.personal.businessbook.ui.LocalKeepMonths
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.components.AmountField
import com.personal.businessbook.ui.components.AmountRow
import com.personal.businessbook.ui.components.DifferenceLabel
import com.personal.businessbook.ui.components.SectionTitle
import com.personal.businessbook.ui.theme.AmountStyle
import com.personal.businessbook.ui.theme.LocalStatusColors
import androidx.compose.ui.graphics.Color
import com.personal.businessbook.ui.theme.BoldAmount
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DateTitle = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy")
private const val DAY_MS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(onBack: () -> Unit, vm: EntryViewModel = viewModel(factory = AppViewModelFactory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isExisting) "Edit entry" else "New entry") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (state.isExisting) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete entry")
                        }
                    }
                },
            )
        },
        bottomBar = { if (!state.loading) TotalsBar(state, onSave = vm::save) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        EntryForm(state, vm, onPickDate = { showDatePicker = true }, modifier = Modifier.padding(padding))
    }

    if (showDatePicker) {
        EntryDatePicker(
            initial = state.date,
            onDismiss = { showDatePicker = false },
            onPicked = { showDatePicker = false; vm.onDateSelected(it) },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete entry?") },
            text = { Text("The entry for ${state.date.format(DateTitle)} will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun EntryForm(state: EntryUiState, vm: EntryViewModel, onPickDate: () -> Unit, modifier: Modifier) {
    val businessFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!state.isExisting) businessFocus.requestFocus() }
    val result = state.result
    val lastIsOther = state.otherAccounts.isNotEmpty()

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onPickDate),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.DateRange, contentDescription = null)
                Text(
                    state.date.format(DateTitle),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                )
                Text("Change", style = MaterialTheme.typography.labelLarge)
            }
        }

        AmountField("Business", state.business, vm::onBusiness, Modifier.focusRequester(businessFocus))
        AmountField("Expenses", state.expense, vm::onExpense)
        AmountRow("Balance (Business − Expenses)", Money.format(result.balance), bold = true)

        SectionTitle("Online accounts")
        if (state.upiAccounts.isEmpty()) {
            Text(
                "No online accounts. Add them in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.upiAccounts.forEach { acc ->
            AmountField(acc.name, state.amounts[acc.id].orEmpty(), { vm.onAmount(acc.id, it) })
        }
        AmountRow("Online total", Money.format(state.upiTotal), bold = true)
        AmountRow(
            "Cash should be (Balance − Online)",
            Money.format(state.expectedCash),
            bold = true,
            color = if (state.expectedCash < 0) LocalStatusColors.current.short else Color.Unspecified,
        )
        AmountField(
            if (state.cashEdited) "Cash (entered by you)" else "Cash (auto-filled)",
            state.cash,
            vm::onCash,
            imeAction = if (lastIsOther) ImeAction.Next else ImeAction.Done,
            allowNegative = true,
        )
        if (state.cashEdited && Money.parse(state.cash) != state.autoCash) {
            TextButton(onClick = vm::useAutoCash) { Text("Use ${Money.format(state.autoCash)} (auto)") }
        }
        AmountRow("Online + Cash", Money.format(result.received), bold = true)

        if (state.otherAccounts.isNotEmpty()) {
            SectionTitle("Other payments (separate)")
            state.otherAccounts.forEachIndexed { i, acc ->
                AmountField(
                    acc.name, state.amounts[acc.id].orEmpty(), { vm.onAmount(acc.id, it) },
                    imeAction = if (i == state.otherAccounts.lastIndex) ImeAction.Done else ImeAction.Next,
                )
            }
            AmountRow("Other total", Money.format(result.otherTotal), bold = true)
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Always-visible live totals and the Save button; sits above the keyboard. */
@Composable
private fun TotalsBar(state: EntryUiState, onSave: () -> Unit) {
    val r = state.result
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("Balance ${Money.format(r.balance)}", style = MaterialTheme.typography.bodyMedium.merge(AmountStyle))
                Text("Received ${Money.format(r.received)}", style = MaterialTheme.typography.bodyMedium.merge(AmountStyle))
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (state.hasNegativeAmount) {
                        Text(
                            "Only Cash can be negative. Fix the red amount.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text("Difference", style = MaterialTheme.typography.labelSmall)
                        DifferenceLabel(r.difference)
                    }
                }
                Button(onClick = onSave, enabled = !state.hasNegativeAmount) { Text("Save", style = MaterialTheme.typography.labelLarge.merge(BoldAmount)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryDatePicker(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val keepMonths = LocalKeepMonths.current
    val today = LocalDate.now()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initial.toEpochDay() * DAY_MS,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                Retention.isDateAllowed(LocalDate.ofEpochDay(Math.floorDiv(utcTimeMillis, DAY_MS)), today, keepMonths)

            override fun isSelectableYear(year: Int) = year in (today.year - 2)..today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { onPicked(LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS))) } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = pickerState)
    }
}

