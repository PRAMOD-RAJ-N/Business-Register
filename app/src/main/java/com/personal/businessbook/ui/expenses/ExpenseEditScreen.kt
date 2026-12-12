package com.personal.businessbook.ui.expenses

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import com.personal.businessbook.ui.components.SectionTitle
import com.personal.businessbook.ui.theme.BoldAmount
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DateTitle = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy")
private const val DAY_MS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditScreen(onBack: () -> Unit, vm: ExpenseEditViewModel = viewModel(factory = AppViewModelFactory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.finished) { if (state.finished) onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (state.isExisting) "Edit expense" else "Add expense")
                        if (!state.loading) {
                            Text(
                                state.headName ?: "Other expense",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (state.isExisting) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete expense")
                        }
                    }
                },
            )
        },
        bottomBar = { if (!state.loading) SaveBar(state, onSave = vm::save) },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        ExpenseForm(state, vm, onPickDate = { showDatePicker = true }, modifier = Modifier.padding(padding))
    }

    if (showDatePicker) {
        val markedDates by vm.markedDates.collectAsStateWithLifecycle()
        ExpenseDatePicker(
            initial = state.date,
            marked = markedDates,
            onDismiss = { showDatePicker = false },
            onPicked = { showDatePicker = false; vm.onDateSelected(it) },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete expense?") },
            text = {
                val what = state.headName ?: state.name.ifBlank { "Other expense" }
                Text(
                    "$what: ${Money.format(state.total)} on ${state.date.format(DateTitle)} " +
                        "will be permanently deleted.",
                )
            },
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
private fun ExpenseForm(state: ExpenseEditUiState, vm: ExpenseEditViewModel, onPickDate: () -> Unit, modifier: Modifier) {
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!state.isExisting && state.isOneOff) nameFocus.requestFocus() }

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

        if (state.isOneOff) {
            OutlinedTextField(
                value = state.name,
                onValueChange = vm::onName,
                label = { Text("Expense name") },
                singleLine = true,
                supportingText = { Text("${state.name.length}/$EXPENSE_NAME_MAX") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
            )
        }

        SectionTitle("Paid by")
        state.payMethods.forEach { method ->
            key(method.id) {
                val checked = method.id in state.selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = checked, onValueChange = { vm.onToggle(method.id, it) }, role = Role.Checkbox)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(
                        if (method.isActive) method.name else "${method.name} (off)",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
                if (checked) {
                    AmountTypeField(method, state.amounts[method.id].orEmpty(), onChange = { vm.onAmount(method.id, it) })
                    if (state.linked[method.id].orEmpty().isNotEmpty()) {
                        SourcePicker(method, state, onPick = { vm.onSource(method.id, it) })
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        AmountRow("Total", Money.format(state.total), bold = true)

        OutlinedTextField(
            value = state.note,
            onValueChange = vm::onNote,
            label = { Text("Note (optional)") },
            singleLine = true,
            supportingText = { Text("${state.note.length}/$EXPENSE_NOTE_MAX") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * Small "from None ▾" under an amount (UPI, Card…). Optional: pick an online account only if needed, and the
 * amount is taken from it in the Payments tab. None (the default) = not taken from any account.
 */
@Composable
private fun SourcePicker(method: Account, state: ExpenseEditUiState, onPick: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = state.sourceOf(method.id)
    Box(Modifier.padding(start = 40.dp)) {
        Text(
            "from ${current?.name ?: "None"} ▾",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable { open = true }
                .semantics { contentDescription = "${method.name} paid from" }
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("None (not from these accounts)") }, onClick = { open = false; onPick(null) })
            state.linked[method.id].orEmpty().forEach { a ->
                DropdownMenuItem(
                    text = { Text(if (a.isActive) a.name else "${a.name} (off)") },
                    onClick = { open = false; onPick(a.id) },
                )
            }
        }
    }
}

/** Amount for one ticked payment type; takes focus when it appears empty. */
@Composable
private fun AmountTypeField(method: Account, value: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (value.isEmpty()) focus.requestFocus() }
    AmountField(
        "${method.name} amount",
        value,
        onChange,
        Modifier.padding(start = 36.dp).focusRequester(focus),
        imeAction = ImeAction.Done,
    )
}

/** Fixed Save button above the keyboard. */
@Composable
private fun SaveBar(state: ExpenseEditUiState, onSave: () -> Unit) {
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (state.selected.isEmpty()) "Choose how you paid" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Button(onClick = onSave, enabled = state.canSave) {
                Text("Save", style = MaterialTheme.typography.labelLarge.merge(BoldAmount))
            }
        }
    }
}

@Composable
private fun ExpenseDatePicker(initial: LocalDate, marked: Set<LocalDate>, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    com.personal.businessbook.ui.components.MarkedDatePickerDialog(
        initial = initial,
        marked = marked,
        markLabel = "Has expenses",
        keepMonths = LocalKeepMonths.current,
        onDismiss = onDismiss,
        onPicked = onPicked,
        confirmLabel = "OK",
    )
}
