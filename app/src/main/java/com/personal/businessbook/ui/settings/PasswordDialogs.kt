package com.personal.businessbook.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.personal.businessbook.data.PasswordCheck
import com.personal.businessbook.domain.PasswordRules
import kotlinx.coroutines.launch

enum class PasswordDialog { Enable, Change, Disable }

@Composable
fun PasswordDialogs(kind: PasswordDialog, vm: AppSettingsViewModel, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var understood by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val needsCurrent = kind != PasswordDialog.Enable
    val needsNew = kind != PasswordDialog.Disable
    val newError = if (needsNew && (new.isNotEmpty() || confirm.isNotEmpty())) PasswordRules.validateNew(new, confirm) else null
    val canSave = !busy &&
        (!needsCurrent || current.isNotEmpty()) &&
        (!needsNew || (new.isNotEmpty() && newError == null)) &&
        (kind != PasswordDialog.Enable || understood)

    fun describe(result: PasswordCheck): String? = when (result) {
        PasswordCheck.Correct -> null
        is PasswordCheck.Wrong -> if (result.waitSeconds > 0) "Wrong password. Wait ${result.waitSeconds} s before trying again."
        else "Current password is wrong. ${result.attemptsLeft} tries left before a wait."
        is PasswordCheck.Locked -> "Too many wrong tries. Try again in ${result.seconds} s."
    }

    fun save() {
        busy = true
        scope.launch {
            if (needsCurrent) {
                val problem = describe(vm.checkPassword(current))
                if (problem != null) {
                    error = problem; current = ""; busy = false
                    return@launch
                }
            }
            when (kind) {
                PasswordDialog.Enable, PasswordDialog.Change -> vm.savePassword(new)
                PasswordDialog.Disable -> vm.disablePassword()
            }
            busy = false
            onClose()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = {
            Text(
                when (kind) {
                    PasswordDialog.Enable -> "Set business password"
                    PasswordDialog.Change -> "Change business password"
                    PasswordDialog.Disable -> "Turn off business password"
                }
            )
        },
        text = {
            Column {
                if (needsCurrent) PasswordField("Current password", current) { current = it; error = null }
                if (needsNew) {
                    PasswordField("New password", new) { new = it }
                    PasswordField("Confirm new password", confirm) { confirm = it }
                    Text(
                        newError ?: "At least ${PasswordRules.MIN_LENGTH} characters. Letters, numbers and symbols allowed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (newError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (kind == PasswordDialog.Enable) {
                    Text(
                        "There is NO way to reset this password. If you forget it, the only option is to uninstall " +
                            "the app, and ALL business data will be lost.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.toggleable(value = understood, role = Role.Checkbox, onValueChange = { understood = it }),
                    ) {
                        Checkbox(checked = understood, onCheckedChange = null)
                        Text("I understand", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::save, enabled = canSave) {
                Text(if (kind == PasswordDialog.Disable) "Turn off" else "Save")
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun PasswordField(label: String, value: String, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(PasswordRules.MAX_LENGTH)) },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show") } },
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
    )
}
