package com.personal.businessbook.ui.backup

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.data.PasswordCheck
import com.personal.businessbook.data.backup.BackupContents
import com.personal.businessbook.data.backup.BackupManager
import com.personal.businessbook.domain.PasswordRules
import com.personal.businessbook.ui.AppViewModelFactory
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val BackupTime: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a")

private fun formatTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(BackupTime)

private fun describe(result: PasswordCheck): String? = when (result) {
    PasswordCheck.Correct -> null
    is PasswordCheck.Wrong -> if (result.waitSeconds > 0) "Wrong password. Wait ${result.waitSeconds} s before trying again."
    else "Wrong password. ${result.attemptsLeft} tries left before a wait."
    is PasswordCheck.Locked -> "Too many wrong tries. Try again in ${result.seconds} s."
}

/** Backup / restore body for a Card in App settings (no outer Card). */
@Composable
fun BackupSection(vm: BackupViewModel = viewModel(factory = AppViewModelFactory)) {
    val context = LocalContext.current
    val passwordEnabled by vm.passwordEnabled.collectAsStateWithLifecycle()
    val lastBackupAt by vm.lastBackupAt.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val restoreUri by vm.restoreUri.collectAsStateWithLifecycle()
    val restoreError by vm.restoreError.collectAsStateWithLifecycle()
    val pendingContents by vm.pendingContents.collectAsStateWithLifecycle()

    var showNeedPassword by remember { mutableStateOf(false) }
    var showBackupPassword by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.messageShown()
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BackupManager.MIME_TYPE)
    ) { uri -> vm.writeBackup(context.contentResolver, uri) }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.restoreFilePicked(uri)
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            "Saves all businesses into one encrypted file. Keep it on Google Drive, a pen drive or send it to yourself. " +
                "It is protected with your business password.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (lastBackupAt > 0L) "Last backup: ${formatTime(lastBackupAt)}" else "Last backup: never",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { if (passwordEnabled) showBackupPassword = true else showNeedPassword = true },
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text("Back up now") }
            OutlinedButton(
                onClick = { openLauncher.launch(arrayOf("*/*")) },
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text("Restore backup") }
        }
    }

    if (showNeedPassword) {
        AlertDialog(
            onDismissRequest = { showNeedPassword = false },
            title = { Text("Set a business password first") },
            text = {
                Text(
                    "The backup file is encrypted with your business password, so it is safe wherever you keep it. " +
                        "Turn on the business password in the Security section above, then come back here."
                )
            },
            confirmButton = { TextButton(onClick = { showNeedPassword = false }) { Text("OK") } },
        )
    }

    if (showBackupPassword) {
        BackupPasswordDialog(
            vm = vm,
            onVerified = { password ->
                showBackupPassword = false
                vm.holdBackupPassword(password)
                saveLauncher.launch(BackupManager.suggestedFileName(LocalDate.now()))
            },
            onDismiss = { showBackupPassword = false },
        )
    }

    if (restoreUri != null) {
        RestorePasswordDialog(
            busy = busy,
            error = restoreError,
            onPasswordChange = vm::clearRestoreError,
            onSubmit = { vm.readBackup(context.contentResolver, it) },
            onDismiss = vm::clearPending,
        )
    }

    pendingContents?.let { contents ->
        ConfirmRestoreDialog(
            contents = contents,
            busy = busy,
            onReplace = vm::confirmRestore,
            onDismiss = vm::clearPending,
        )
    }
}

@Composable
private fun BackupPasswordDialog(vm: BackupViewModel, onVerified: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    // In memory only: never saved to instance state.
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    fun verify() {
        checking = true
        scope.launch {
            val problem = describe(vm.checkPassword(password))
            checking = false
            if (problem != null) {
                error = problem; password = ""
            } else {
                val verified = password
                password = ""
                onVerified(verified)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!checking) onDismiss() },
        title = { Text("Back up now") },
        text = {
            Column {
                Text(
                    "Enter your business password. The backup file is encrypted with it.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                PasswordField("Business password", password, enabled = !checking) { password = it; error = null }
                error?.let { ErrorText(it) }
                if (checking) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = ::verify, enabled = !checking && password.isNotEmpty()) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !checking) { Text("Cancel") } },
    )
}

@Composable
private fun RestorePasswordDialog(
    busy: Boolean,
    error: String?,
    onPasswordChange: () -> Unit,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Restore backup") },
        text = {
            Column {
                Text(
                    "Enter the business password that was used when this backup was made.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                PasswordField("Backup password", password, enabled = !busy) { password = it; onPasswordChange() }
                error?.let { ErrorText(it) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(password) }, enabled = !busy && password.isNotEmpty()) { Text("Open") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun ConfirmRestoreDialog(contents: BackupContents, busy: Boolean, onReplace: () -> Unit, onDismiss: () -> Unit) {
    val count = contents.businessNames.size
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Replace all data?") },
        text = {
            Column {
                Text(
                    "Backup from ${formatTime(contents.createdAt)} with $count ${if (count == 1) "business" else "businesses"}: " +
                        "${contents.businessNames.joinToString(", ")}. Everything currently on this phone (all businesses) " +
                        "will be replaced. This cannot be undone."
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        },
        confirmButton = {
            TextButton(
                onClick = onReplace,
                enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Replace") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun ErrorText(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun PasswordField(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(PasswordRules.MAX_LENGTH)) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show") } },
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
}
