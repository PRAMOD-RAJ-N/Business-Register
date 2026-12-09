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

/** Add (account == null) or rename (account != null) dialog target. */
private data class NameDialog(val kind: AccountKind, val account: Account?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel(factory = AppViewModelFactory)) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val theme by vm.theme.collectAsStateWithLifecycle()
    val appLock by vm.appLock.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<NameDialog?>(null) }
    val passwordEnabled by vm.passwordEnabled.collectAsStateWithLifecycle()
    var passwordDialog by remember { mutableStateOf<PasswordDialog?>(null) }
    val context = LocalContext.current
    val lockAvailable = remember {
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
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

            item { SectionTitle("Theme") }
            item {
                SettingsCard {
                    listOf(
                        ThemeMode.SYSTEM to "Same as phone",
                        ThemeMode.LIGHT to "Light",
                        ThemeMode.DARK to "Dark",
                    ).forEach { (mode, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(theme == mode, role = Role.RadioButton) { vm.setTheme(mode) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = theme == mode, onClick = null)
                            Text(label, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }

            item { SectionTitle("Security") }
            item {
                SettingsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("App lock")
                            Text(
                                if (lockAvailable) "Ask for fingerprint or phone PIN when opening"
                                else "Set a screen lock on your phone first",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = appLock && lockAvailable, onCheckedChange = vm::setAppLock, enabled = lockAvailable)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Business password")
                            Text(
                                "Asked every time the app opens, after the phone lock",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = passwordEnabled,
                            onCheckedChange = { on -> passwordDialog = if (on) PasswordDialog.Enable else PasswordDialog.Disable },
                        )
                    }
                    if (passwordEnabled) {
                        TextButton(onClick = { passwordDialog = PasswordDialog.Change }) { Text("Change password") }
                    }
                }
            }

            item { SectionTitle("Data") }
            item {
                SettingsCard {
                    Text(
                        "All data is stored only on this phone. The app has no internet access and no cloud backup.\n\n" +
                            "Only the current and previous month are kept; older entries are deleted automatically. " +
                            "Use Share or Download PDF on the Month and Payments tabs to keep a copy.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Version ${BuildConfigInfo.versionName(context)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }

    passwordDialog?.let { PasswordDialogs(it, vm, onClose = { passwordDialog = null }) }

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
