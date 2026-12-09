package com.personal.businessbook.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.personal.businessbook.data.PasswordCheck
import com.personal.businessbook.data.SecurityStore
import com.personal.businessbook.domain.PasswordRules
import com.personal.businessbook.ui.components.DeveloperCredit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Second lock: the business password. Shown after the phone lock, before any data. */
@Composable
fun PasswordLockScreen(security: SecurityStore, onUnlocked: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var waitLeft by remember { mutableLongStateOf(security.lockedSecondsLeft()) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }

    // Count down an active wait.
    LaunchedEffect(waitLeft > 0) {
        while (waitLeft > 0) {
            delay(1_000)
            waitLeft = security.lockedSecondsLeft()
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun submit() {
        if (checking || waitLeft > 0 || password.isEmpty()) return
        checking = true
        scope.launch {
            val result = withContext(Dispatchers.Default) { security.check(password) }
            checking = false
            when (result) {
                PasswordCheck.Correct -> onUnlocked()
                is PasswordCheck.Wrong -> {
                    password = ""
                    error = if (result.waitSeconds > 0) "Wrong password." else
                        "Wrong password. ${result.attemptsLeft} ${if (result.attemptsLeft == 1) "try" else "tries"} left before a wait."
                    waitLeft = security.lockedSecondsLeft()
                }
                is PasswordCheck.Locked -> waitLeft = result.seconds
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      Box(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(
            Modifier.fillMaxSize().imePadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("Enter password", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it.take(PasswordRules.MAX_LENGTH); error = null },
                label = { Text("Password") },
                singleLine = true,
                enabled = waitLeft == 0L,
                isError = error != null,
                supportingText = {
                    when {
                        waitLeft > 0 -> Text("Too many wrong tries. Try again in ${formatWait(waitLeft)}.")
                        error != null -> Text(error!!)
                    }
                },
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show") } },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = ::submit,
                enabled = !checking && waitLeft == 0L && password.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (checking) "Checking…" else "Unlock") }
        }
        DeveloperCredit(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
      }
    }
}

private fun formatWait(seconds: Long): String =
    if (seconds < 60) "$seconds s" else "${seconds / 60} min ${seconds % 60} s"
