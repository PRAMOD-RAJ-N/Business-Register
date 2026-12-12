package com.personal.businessbook.ui.settings

import com.personal.businessbook.data.linkedAccounts
import com.personal.businessbook.data.isCashPayMethod
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import com.personal.businessbook.domain.Retention
import com.personal.businessbook.data.DeletionPreview
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.BuildConfigInfo
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.ThemeMode
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.components.SectionTitle
import com.personal.businessbook.ui.LocalBusinessName

/** Add (account == null) or rename (account != null) dialog target. */
private data class NameDialog(val kind: AccountKind, val account: Account?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel(factory = AppViewModelFactory)) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<NameDialog?>(null) }
    val businessName = LocalBusinessName.current
    var renameBusiness by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Settings") }) },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            item { SectionTitle("Business") }
            item {
                SettingsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Business name", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(businessName, style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = { renameBusiness = true }) { Icon(Icons.Filled.Edit, contentDescription = "Rename business") }
                    }
                }
            }
            item { SectionTitle("Month tab") }
            item { SettingsCard { MonthTickSetting(vm) } }
            item { SectionTitle("Keep data for") }
            item { SettingsCard { KeepMonthsSetting(vm) } }
            accountSection(
                title = "Online accounts",
                hint = "Everything except Cash: UPI, card, bank transfer… Online + Cash must equal the day's Balance.",
                addLabel = "Add online account",
                list = accounts.orEmpty().filter { it.kind == AccountKind.UPI },
                vm = vm,
                onAdd = { dialog = NameDialog(AccountKind.UPI, null) },
                onRename = { dialog = NameDialog(AccountKind.UPI, it) },
            )
            accountSection(
                title = "Other payment types",
                hint = "Recorded separately with their own totals (e.g. Party amount, Scale coin).",
                addLabel = "Add payment type",
                list = accounts.orEmpty().filter { it.kind == AccountKind.OTHER },
                vm = vm,
                onAdd = { dialog = NameDialog(AccountKind.OTHER, null) },
                onRename = { dialog = NameDialog(AccountKind.OTHER, it) },
            )

            accountSection(
                title = "Monthly expense names",
                hint = "Sections in the Expenses tab (e.g. Vegetable, Gas, Ration). Separate from everything else.",
                addLabel = "Add expense name",
                list = accounts.orEmpty().filter { it.kind == AccountKind.EXPENSE },
                vm = vm,
                onAdd = { dialog = NameDialog(AccountKind.EXPENSE, null) },
                onRename = { dialog = NameDialog(AccountKind.EXPENSE, it) },
            )

            accountSection(
                title = "Payment options",
                hint = "How money is paid: offered for expenses, expense details and payments (e.g. Cash, Online transfer, Cheque). Add your own.",
                addLabel = "Add payment option",
                list = accounts.orEmpty().filter { it.kind == AccountKind.PAYMETHOD },
                vm = vm,
                onAdd = { dialog = NameDialog(AccountKind.PAYMETHOD, null) },
                onRename = { dialog = NameDialog(AccountKind.PAYMETHOD, it) },
                below = { method -> PaidFromSetting(method, accounts.orEmpty(), vm) },
            )
            item {
                val defaultId by vm.defaultPayMethodId.collectAsStateWithLifecycle()
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text("Default for daily expense details", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "New lines under \"Add in detail\" start with this; each line can still be changed. The Expenses tab has no default.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        com.personal.businessbook.ui.components.PayMethodChips(
                            methods = accounts.orEmpty().filter { it.kind == AccountKind.PAYMETHOD && it.isActive },
                            selectedId = defaultId,
                            onClick = { vm.setDefaultPayMethod(it) },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }

            item { SectionTitle("App settings") }
            item {
                Text(
                    "Theme, phone lock, business password and backup apply to all businesses. " +
                        "Open them from the business list (switch business, then the gear icon).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (renameBusiness) {
        NameDialogView(
            title = "Rename business",
            initial = businessName,
            validate = vm::validateBusinessName,
            onDismiss = { renameBusiness = false },
            onConfirm = { name -> vm.renameBusiness(name); renameBusiness = false },
        )
    }

    dialog?.let { d ->
        NameDialogView(
            title = when {
                d.account != null -> "Rename"
                d.kind == AccountKind.UPI -> "Add online account"
                d.kind == AccountKind.EXPENSE -> "Add expense name"
                d.kind == AccountKind.PAYMETHOD -> "Add payment option"
                else -> "Add payment type"
            },
            initial = d.account?.name.orEmpty(),
            validate = { vm.validateName(d.kind, it, d.account?.id) },
            onDismiss = { dialog = null },
            onConfirm = { name ->
                if (d.account == null) vm.add(d.kind, name) else vm.rename(d.account, name)
                dialog = null
            },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.accountSection(
    title: String,
    hint: String,
    addLabel: String,
    list: List<Account>,
    vm: SettingsViewModel,
    onAdd: () -> Unit,
    onRename: (Account) -> Unit,
    /** Optional extra line under each account (Payment options: "Paid from …"). */
    below: (@Composable (Account) -> Unit)? = null,
) {
    item { SectionTitle(title) }
    item {
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    items(list, key = { it.id }) { acc ->
        val index = list.indexOf(acc)
        Card(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(acc.name, color = if (acc.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                    if (!acc.isActive) Text("Off — hidden from new entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
                IconButton(onClick = { vm.move(acc, -1) }, enabled = index > 0) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
                }
                IconButton(onClick = { vm.move(acc, 1) }, enabled = index < list.lastIndex) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
                }
                IconButton(onClick = { onRename(acc) }) { Icon(Icons.Filled.Edit, contentDescription = "Rename") }
                Switch(checked = acc.isActive, onCheckedChange = { vm.setActive(acc, it) })
            }
            below?.invoke(acc)
        }
    }
    item {
        OutlinedButton(onClick = onAdd, modifier = Modifier.padding(top = 8.dp)) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text(addLabel, Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun NameDialogView(
    title: String,
    initial: String,
    validate: (String) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    var touched by remember { mutableStateOf(false) }
    val error = validate(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(SettingsViewModel.MAX_NAME); touched = true },
                label = { Text("Name") },
                singleLine = true,
                isError = touched && error != null,
                supportingText = { if (touched && error != null) Text(error) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = error == null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * "Paid from: All online accounts ▾" under a payment option (not Cash). Opens a tick list of online accounts;
 * the ticked ones are offered as "from …" when an expense is paid with this option.
 */
@Composable
private fun PaidFromSetting(method: Account, accounts: List<Account>, vm: SettingsViewModel) {
    if (isCashPayMethod(method)) {
        Text(
            "Taken from Cash in the Payments tab",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        return
    }
    val unlinked by vm.payMethodUnlinked.collectAsStateWithLifecycle()
    val online = accounts.filter { it.kind == AccountKind.UPI && it.isActive }.sortedBy { it.sortOrder }
    val linked = linkedAccounts(method, online, unlinked)
    var open by remember { mutableStateOf(false) }
    val label = when {
        online.isEmpty() -> "no online accounts"
        linked.size == online.size -> "All online accounts"
        linked.isEmpty() -> "None (not taken from any account)"
        else -> linked.joinToString(", ") { it.name }
    }
    Text(
        "Paid from: $label ▾",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 2,
        modifier = Modifier
            .padding(start = 10.dp, bottom = 6.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = online.isNotEmpty()) { open = true }
            .semantics { contentDescription = "${method.name} paid from" }
            .padding(horizontal = 6.dp, vertical = 4.dp),
    )
    if (open) {
        var picked by remember { mutableStateOf(linked.map { it.id }.toSet()) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("${method.name} paid from") },
            text = {
                Column {
                    Text(
                        "When an expense is paid by ${method.name}, you can pick one of these (optional, None by default); " +
                            "it is then taken from that account in the Payments tab. Untick all to hide the choice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    online.forEach { a ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .toggleable(value = a.id in picked, role = Role.Checkbox) {
                                    picked = if (it) picked + a.id else picked - a.id
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = a.id in picked, onCheckedChange = null)
                            Text(a.name, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    vm.setPayMethodAccounts(method, picked, online.map { it.id }.toSet())
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        )
    }
}

/** Switch for the Month tab tick boxes used while checking a month day by day. */
@Composable
private fun MonthTickSetting(vm: SettingsViewModel) {
    val on by vm.monthTick.collectAsStateWithLifecycle()
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = vm::setMonthTick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Tick days as checked", style = MaterialTheme.typography.titleMedium)
            Text(
                "Shows a tick box for each day in the Month tab, so you know which days you have already checked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

/** "Keep data for [−] 2 months [+]" or "Keep all data", with a warning before anything is deleted. */
@Composable
private fun KeepMonthsSetting(vm: SettingsViewModel) {
    val saved by vm.keepMonths.collectAsStateWithLifecycle()
    // Count shown on the stepper; kept while Keep all is on so switching it off returns to it.
    var months by remember(saved) { mutableStateOf(if (Retention.isKeepAll(saved)) Retention.DEFAULT_MONTHS else saved) }
    var keepAll by remember(saved) { mutableStateOf(Retention.isKeepAll(saved)) }
    val target = if (keepAll) Retention.KEEP_ALL else months
    var preview by remember { mutableStateOf<DeletionPreview?>(null) }
    var previewTarget by remember { mutableStateOf(Retention.DEFAULT_MONTHS) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = keepAll, enabled = !busy, role = Role.Switch, onValueChange = { keepAll = it }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Keep all data", style = MaterialTheme.typography.titleMedium)
            Text(
                "Never delete anything automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = keepAll, onCheckedChange = null, enabled = !busy)
    }

    if (!keepAll) {
        Text(
            "Months kept, including the current month (at least ${Retention.MIN_MONTHS}). " +
                "Older daily entries, payments and expenses are deleted automatically.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = { months-- }, enabled = !busy && months > Retention.MIN_MONTHS) { Text("−") }
            Text(
                "$months months",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            OutlinedButton(onClick = { months++ }, enabled = !busy) { Text("+") }
        }
    }
    if (target != saved) {
        Row(Modifier.padding(top = 4.dp)) {
            TextButton(
                onClick = {
                    keepAll = Retention.isKeepAll(saved)
                    months = if (Retention.isKeepAll(saved)) Retention.DEFAULT_MONTHS else saved
                },
                enabled = !busy,
            ) { Text("Cancel") }
            Button(
                enabled = !busy,
                onClick = {
                    val chosen = target
                    busy = true
                    scope.launch {
                        // Warn before anything is deleted: fewer months than before, or leaving Keep all.
                        val p = vm.deletionPreview(chosen)
                        val shrinking = !Retention.isKeepAll(chosen) && (Retention.isKeepAll(saved) || chosen < saved)
                        if (shrinking && p.total > 0) {
                            previewTarget = chosen
                            preview = p
                        } else {
                            vm.applyKeepMonths(chosen)
                        }
                        busy = false
                    }
                },
            ) { Text("Apply") }
        }
    }

    preview?.let { p ->
        val fmt = java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy")
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Delete older data?") },
            text = {
                Column {
                    Text(
                        "Keeping only $previewTarget months will permanently delete " +
                            "${p.entries} daily entries, ${p.payments} payments and ${p.expenses} expenses" +
                            (p.oldest?.let { " from ${it.format(fmt)}" } ?: "") + " to ${p.lastDeletedDay.format(fmt)}.",
                    )
                    Text(
                        "This cannot be undone. Take a backup first (App settings → Back up now) if you may need it.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = previewTarget
                    preview = null
                    busy = true
                    scope.launch { vm.applyKeepMonths(target); busy = false }
                }) { Text("Delete and apply", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } },
        )
    }
}

