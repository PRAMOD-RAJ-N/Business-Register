package com.personal.businessbook.ui.businesses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.data.Business
import com.personal.businessbook.data.BusinessRegistry
import com.personal.businessbook.data.PasswordCheck
import com.personal.businessbook.domain.PasswordRules
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.components.EmptyState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessListScreen(
    onOpenAppSettings: () -> Unit,
    vm: BusinessListViewModel = viewModel(factory = AppViewModelFactory),
) {
    val businesses by vm.businesses.collectAsStateWithLifecycle()
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My businesses") },
                actions = {
                    IconButton(onClick = onOpenAppSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "App settings")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add business") },
            )
        },
    ) { padding ->
        if (businesses.isEmpty()) {
            EmptyState(
                title = "No businesses yet",
                message = "Tap \"Add business\" to start.",
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            ) {
                items(businesses, key = { it.id }) { business ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clickable { vm.open(business) },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                business.name,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { deleteId = business.id }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete business")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddBusinessDialog(
            validate = vm::validateName,
            onSave = { vm.add(it); showAdd = false },
            onDismiss = { showAdd = false },
        )
    }

    val toDelete = deleteId?.let { id -> businesses.firstOrNull { it.id == id } }
    if (toDelete != null) {
        DeleteBusinessDialog(
            business = toDelete,
            vm = vm,
            onDeleted = { vm.delete(toDelete.id); deleteId = null },
            onDismiss = { deleteId = null },
        )
    }
}

@Composable
private fun AddBusinessDialog(validate: (String) -> String?, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var touched by rememberSaveable { mutableStateOf(false) }
    val error = validate(name)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add business") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(BusinessRegistry.MAX_NAME); touched = true },
                label = { Text("Business name") },
                singleLine = true,
                isError = touched && error != null,
                supportingText = { if (touched && error != null) Text(error) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim()) }, enabled = error == null) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun DeleteBusinessDialog(
    business: Business,
    vm: BusinessListViewModel,
    onDeleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val passwordRequired by vm.passwordRequired.collectAsStateWithLifecycle()
    var typedName by rememberSaveable { mutableStateOf("") }
    // The password is kept only in memory, never in saved state.
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val nameMatches = typedName.trim() == business.name
    val canDelete = !busy && nameMatches && (!passwordRequired || password.isNotEmpty())

    fun describe(result: PasswordCheck): String? = when (result) {
        PasswordCheck.Correct -> null
        is PasswordCheck.Wrong -> if (result.waitSeconds > 0) "Wrong password. Wait ${result.waitSeconds} s before trying again."
        else "Wrong password. ${result.attemptsLeft} tries left before a wait."
        is PasswordCheck.Locked -> "Too many wrong tries. Try again in ${result.seconds} s."
    }

    fun delete() {
        busy = true
        scope.launch {
            if (passwordRequired) {
                val problem = describe(vm.checkPassword(password))
                if (problem != null) {
                    error = problem; password = ""; busy = false
                    return@launch
                }
            }
            password = ""
            busy = false
            onDeleted()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Delete ${business.name}?") },
        text = {
            Column {
                Text(
                    "This permanently deletes ALL data of this business: daily entries, payments, expenses and settings. " +
                        "This cannot be undone.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = typedName,
                    onValueChange = { typedName = it.take(BusinessRegistry.MAX_NAME + 10) },
                    label = { Text("Type the business name to confirm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                if (passwordRequired) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it.take(PasswordRules.MAX_LENGTH); error = null },
                        label = { Text("Business password") },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            TextButton(onClick = { passwordVisible = !passwordVisible }) {
                                Text(if (passwordVisible) "Hide" else "Show")
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = ::delete,
                enabled = canDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}
