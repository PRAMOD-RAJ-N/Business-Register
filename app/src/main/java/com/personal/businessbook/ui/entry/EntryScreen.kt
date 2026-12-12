package com.personal.businessbook.ui.entry

import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import com.personal.businessbook.ui.components.AdvanceColors
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import com.personal.businessbook.data.Account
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
        val markedDates by vm.markedDates.collectAsStateWithLifecycle()
        EntryDatePicker(
            initial = state.date,
            marked = markedDates,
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
        if (state.hasExpenseDetails) {
            AmountRow("Expenses (total of details)", Money.format(state.detailsTotal), bold = true)
        } else {
            AmountField("Expenses", state.expense, vm::onExpense)
        }
        ExpenseDetails(state, vm)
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
            Text(
                "Not part of the daily match. Each is added to the account it came through in the Payments tab. " +
                    "Paid in parts? Pick \"Split\" under the amount.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.otherAccounts.forEachIndexed { i, acc ->
                AmountField(
                    acc.name, state.amounts[acc.id].orEmpty(), { vm.onAmount(acc.id, it) },
                    imeAction = if (i == state.otherAccounts.lastIndex) ImeAction.Done else ImeAction.Next,
                )
                OtherSourcePicker(acc, state, onPick = { vm.onSource(acc.id, it) }, onSplit = { vm.onSplit(acc.id) })
                if (acc.id in state.splits) OtherSplitFields(acc, state, onPart = { upi, v -> vm.onSplitPart(acc.id, upi, v) })
            }
            AmountRow("Other total", Money.format(result.otherTotal), bold = true)
        }
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * Optional breakdown of the day's expenses. Lines appear only after tapping "Add in detail".
 * Shown as a collapsible section: tap the header to open or close it.
 */
@Composable
private fun ExpenseDetails(state: EntryUiState, vm: EntryViewModel) {
    // Saved details start closed; adding a line opens the section.
    var expanded by rememberSaveable(state.date) { mutableStateOf(false) }
    if (!state.hasExpenseDetails) {
        TextButton(onClick = { vm.addExpenseLine(); expanded = true }) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text("Add in detail", modifier = Modifier.padding(start = 6.dp))
        }
        return
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Expense details", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            val n = state.expenseLines.size
            Text(
                "$n ${if (n == 1) "item" else "items"} · ${Money.format(state.detailsTotal)}",
                style = MaterialTheme.typography.bodyMedium.merge(AmountStyle),
            )
            if (state.advanceTotal != 0L) {
                Text(
                    " · Adv ${Money.format(state.advanceTotal)}",
                    style = MaterialTheme.typography.bodySmall.merge(AmountStyle),
                    color = AdvanceColors.content,
                )
            }
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = if (expanded) "Close expense details" else "Open expense details",
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        if (expanded) {
            Column(Modifier.padding(start = 8.dp, end = 0.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.expenseLines.forEachIndexed { i, line ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(if (line.isAdvance) AdvanceColors.background else Color.Transparent)
                            .padding(vertical = 2.dp),
                    ) {
                        OutlinedTextField(
                            value = line.name,
                            onValueChange = { vm.onExpenseLineName(line.key, it) },
                            placeholder = { Text("Name", style = MaterialTheme.typography.bodyMedium) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            isError = line.isIncomplete && line.name.isBlank(),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                            modifier = Modifier.weight(1f).semantics { contentDescription = "Expense ${i + 1} name" },
                        )
                        Spacer(Modifier.width(6.dp))
                        AmountField(
                            "Amount", line.amount, { vm.onExpenseLineAmount(line.key, it) },
                            Modifier.weight(1.15f).semantics { contentDescription = "Expense ${i + 1} amount" },
                            compact = true,
                        )
                        // Small "Adv" tick: marks this detail as an advance (highlighted in the Day-wise report).
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(36.dp)
                                .toggleable(value = line.isAdvance, role = Role.Checkbox) { vm.onExpenseLineAdvance(line.key, it) }
                                .semantics { contentDescription = "Expense ${i + 1} advance" },
                        ) {
                            Checkbox(checked = line.isAdvance, onCheckedChange = null, modifier = Modifier.size(24.dp))
                            Text(
                                "Adv",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (line.isAdvance) AdvanceColors.content else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { vm.removeExpenseLine(line.key) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove expense ${i + 1}", modifier = Modifier.size(18.dp))
                        }
                    }
                    if (state.payMethods.isNotEmpty()) {
                        LineMethodPicker(i, line, state, onPick = { vm.onExpenseLineMethod(line.key, it) })
                    }
                }
                TextButton(onClick = { vm.addExpenseLine(); expanded = true }) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Add another expense", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
    if (state.hasIncompleteDetail) {
        Text(
            "Each expense detail needs a name and an amount (or remove it).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    val typed = state.expenseBeforeDetails
    if (typed > 0 && typed != state.detailsTotal) {
        Text(
            "You had typed ${Money.format(typed)}. Details add up to ${Money.format(state.detailsTotal)} " +
                "(${if (typed > state.detailsTotal) "still to add ${Money.format(typed - state.detailsTotal)}" else "${Money.format(state.detailsTotal - typed)} more"}).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Small "via Cash ▾" under an other payment (Party amount…): where the money came from.
 * Added to that source's Collected in the Payments tab.
 */
@Composable
private fun OtherSourcePicker(account: Account, state: EntryUiState, onPick: (Long?) -> Unit, onSplit: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = state.sources[account.id]?.let { id -> state.sourceAccounts.firstOrNull { it.id == id } }
    val label = when {
        account.id in state.splits -> "Split (UPI + Cash)"
        else -> current?.name ?: "Cash"
    }
    Box(Modifier.padding(start = 4.dp)) {
        Text(
            "via $label ▾",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable { open = true }
                .semantics { contentDescription = "${account.name} came via" }
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Cash") }, onClick = { open = false; onPick(null) })
            state.sourceAccounts.forEach { a ->
                DropdownMenuItem(
                    text = { Text(if (a.isActive) a.name else "${a.name} (off)") },
                    onClick = { open = false; onPick(a.id) },
                )
            }
            if (state.sourceAccounts.isNotEmpty()) {
                DropdownMenuItem(text = { Text("Split (part UPI, part Cash)") }, onClick = { open = false; onSplit() })
            }
        }
    }
}

/** Parts of a split other payment: one small field per UPI account; Cash is whatever is left. */
@Composable
private fun OtherSplitFields(account: Account, state: EntryUiState, onPart: (Long, String) -> Unit) {
    val parts = state.splits[account.id].orEmpty()
    val cash = state.splitCash(account.id)
    Column(Modifier.padding(start = 16.dp, bottom = 4.dp)) {
        state.sourceAccounts.forEach { upi ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (upi.isActive) upi.name else "${upi.name} (off)",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                AmountField(
                    "${account.name} via ${upi.name}", parts[upi.id].orEmpty(), { onPart(upi.id, it) },
                    modifier = Modifier.weight(1.4f),
                    compact = true,
                )
            }
        }
        Text(
            if (cash < 0) "UPI parts are ${Money.format(-cash)} more than ${account.name}" else "Cash (the rest): ${Money.format(cash)}",
            style = MaterialTheme.typography.bodyMedium,
            color = if (cash < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Small "Paid by Cash ▾" under a detail line; opens a menu of payment options. */
@Composable
private fun LineMethodPicker(index: Int, line: ExpenseLine, state: EntryUiState, onPick: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = state.payMethods.firstOrNull { it.id == line.methodId }
    Box(Modifier.padding(start = 4.dp)) {
        Text(
            "Paid by ${current?.name ?: "—"} ▾",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable { open = true }
                .semantics { contentDescription = "Expense ${index + 1} paid by" }
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.payMethods.forEach { m ->
                DropdownMenuItem(
                    text = { Text(if (m.isActive) m.name else "${m.name} (off)") },
                    onClick = { open = false; onPick(m.id) },
                )
            }
        }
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
                    if (state.hasNegativeAmount || state.hasIncompleteDetail) {
                        Text(
                            if (state.hasNegativeAmount) "Only Cash can be negative. Fix the red amount."
                            else "Complete or remove the empty expense detail.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text("Difference", style = MaterialTheme.typography.labelSmall)
                        DifferenceLabel(r.difference)
                    }
                }
                Button(onClick = onSave, enabled = state.canSave) { Text("Save", style = MaterialTheme.typography.labelLarge.merge(BoldAmount)) }
            }
        }
    }
}

@Composable
private fun EntryDatePicker(initial: LocalDate, marked: Set<LocalDate>, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    com.personal.businessbook.ui.components.MarkedDatePickerDialog(
        initial = initial,
        marked = marked,
        markLabel = "Entry saved",
        keepMonths = LocalKeepMonths.current,
        onDismiss = onDismiss,
        onPicked = onPicked,
        confirmLabel = "OK",
    )
}

