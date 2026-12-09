package com.personal.businessbook.ui.settings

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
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
            accountSection(
                title = "UPI accounts",
                hint = "UPI + Cash must equal the day's Balance.",
                addLabel = "Add UPI account",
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
                d.kind == AccountKind.UPI -> "Add UPI account"
                d.kind == AccountKind.EXPENSE -> "Add expense name"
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
