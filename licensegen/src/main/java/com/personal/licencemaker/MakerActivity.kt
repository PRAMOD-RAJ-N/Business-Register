package com.personal.licencemaker

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.personal.license.License
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.PrivateKey
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** The seller's app: phone lock -> passphrase (first time only) -> make activation codes. */
class MakerActivity : FragmentActivity() {
    private var unlocked by mutableStateOf(false)
    private var authInProgress = false
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots and a blank preview in Recent apps.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val vault = KeyVault(this)
        val issued = IssuedCodes(this)
        setContent {
            val dark = isSystemInDarkTheme()
            val colors = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    var key by remember { mutableStateOf<PrivateKey?>(null) }
                    when {
                        !unlocked -> LockedScreen(onUnlock = ::authenticate)
                        key == null -> {
                            // Already set up on this phone: load silently; otherwise ask the passphrase.
                            val stored = remember { vault.privateKey() }
                            if (stored != null) key = stored
                            else PassphraseScreen(vault, onReady = { key = it })
                        }
                        else -> MakerScreen(key!!, issued, onForget = { vault.forget(); key = null })
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (stoppedAt > 0 && !authInProgress && SystemClock.elapsedRealtime() - stoppedAt > RELOCK_AFTER_MS) unlocked = false
        stoppedAt = 0L
    }

    override fun onResume() {
        super.onResume()
        if (!unlocked && !authInProgress) authenticate()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) stoppedAt = SystemClock.elapsedRealtime()
    }

    private fun authenticate() {
        val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            unlocked = true // phone has no screen lock; the passphrase still protects a copied APK
            return
        }
        authInProgress = true
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authInProgress = false
                unlocked = true
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authInProgress = false
            }
        }).authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Licence Maker")
                .setSubtitle("Use fingerprint or phone screen lock")
                .setAllowedAuthenticators(authenticators)
                .build(),
        )
    }

    private companion object {
        const val RELOCK_AFTER_MS = 60_000L
    }
}

@Composable
private fun LockedScreen(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Licence Maker is locked", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock) { Text("Unlock") }
    }
}

@Composable
private fun PassphraseScreen(vault: KeyVault, onReady: (PrivateKey) -> Unit) {
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Set up Licence Maker", style = MaterialTheme.typography.titleLarge)
        Text(
            "Enter the passphrase from license-key.properties on your PC. Needed only once on this phone.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        OutlinedTextField(
            value = pass,
            onValueChange = { pass = it; error = null },
            label = { Text("Passphrase") },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth(),
        )
        if (busy) CircularProgressIndicator()
        else Button(enabled = pass.isNotBlank(), onClick = {
            busy = true
            scope.launch {
                val key = withContext(Dispatchers.Default) { if (vault.unlock(pass)) vault.privateKey() else null }
                busy = false
                if (key != null) onReady(key) else error = "Wrong passphrase"
            }
        }) { Text("Continue") }
    }
}

/** Quick choices, plus any number of months ([CUSTOM]) or an exact end date ([DATE]). */
private enum class Validity(val label: String, val months: Long?) {
    LIFETIME("Lifetime", null), M1("1 month", 1), M3("3 months", 3), M6("6 months", 6), Y1("1 year", 12), Y2("2 years", 24),
    CUSTOM("Custom months", null), DATE("Till a date", null),
}

/** Upper bound only so the date stays valid (100 years). */
private const val MAX_CUSTOM_MONTHS = 1200

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MakerScreen(key: PrivateKey, issued: IssuedCodes, onForget: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var customer by remember { mutableStateOf("") }
    var deviceInput by remember { mutableStateOf("") }
    var validity by remember { mutableStateOf(Validity.LIFETIME) }
    var customMonths by remember { mutableStateOf("18") }
    var tillDate by remember { mutableStateOf(LocalDate.now().plusYears(1)) }
    var pickDate by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val customCount = customMonths.toIntOrNull()?.takeIf { it in 1..MAX_CUSTOM_MONTHS }
    /** Last valid day for the current choice; null = lifetime. Unset when the choice is incomplete. */
    val lastDay: LocalDate? = when (validity) {
        Validity.LIFETIME -> null
        Validity.CUSTOM -> customCount?.let { today.plusMonths(it.toLong()) }
        Validity.DATE -> tillDate
        else -> today.plusMonths(validity.months!!)
    }
    val choiceReady = validity == Validity.LIFETIME || (lastDay != null && !lastDay.isBefore(today))
    var made by remember { mutableStateOf<IssuedCode?>(null) }
    var history by remember { mutableStateOf(issued.all()) }
    var confirmForget by remember { mutableStateOf(false) }
    val deviceId = License.parseDeviceId(deviceInput)

    fun share(item: IssuedCode) {
        val text = "Daily Notes activation code\n" +
            "Device ID: ${License.formatDeviceId(item.deviceId)}\n" +
            "Valid: ${validText(item.lastDay)}\n\n${item.code}\n\n" +
            "Open Daily Notes, tap Paste, then Activate."
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
        context.startActivity(Intent.createChooser(send, "Send activation code"))
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Licence Maker", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = customer,
            onValueChange = { customer = it.take(40) },
            label = { Text("Customer name (optional)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = deviceInput,
            onValueChange = { deviceInput = it; made = null },
            label = { Text("Device ID") },
            placeholder = { Text("ABCDE-FGHJK") },
            isError = deviceInput.isNotBlank() && deviceId == null,
            supportingText = {
                Text(
                    when {
                        deviceInput.isBlank() -> "Paste the customer's message or type the ID"
                        deviceId == null -> "Device ID looks wrong. Check it again."
                        else -> "OK: ${License.formatDeviceId(deviceId)}"
                    },
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(onClick = { clipboard.getText()?.text?.let { deviceInput = it; made = null } }) { Text("Paste Device ID") }

        Text("Valid for", style = MaterialTheme.typography.labelLarge)
        Validity.entries.forEach { v ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = v == validity, role = Role.RadioButton, onClick = { validity = v; made = null }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = v == validity, onClick = null)
                Text(v.label, Modifier.padding(start = 8.dp))
            }
        }
        when (validity) {
            Validity.CUSTOM -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 40.dp)) {
                OutlinedButton(
                    onClick = { customMonths = ((customCount ?: 2) - 1).coerceAtLeast(1).toString(); made = null },
                    enabled = (customCount ?: 2) > 1,
                ) { Text("−") }
                OutlinedTextField(
                    value = customMonths,
                    onValueChange = { v -> customMonths = v.filter(Char::isDigit).take(4); made = null },
                    singleLine = true,
                    suffix = { Text("months") },
                    isError = customCount == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.padding(horizontal = 8.dp).width(150.dp),
                )
                OutlinedButton(
                    onClick = { customMonths = ((customCount ?: 0) + 1).coerceAtMost(MAX_CUSTOM_MONTHS).toString(); made = null },
                    enabled = (customCount ?: 0) < MAX_CUSTOM_MONTHS,
                ) { Text("+") }
            }
            Validity.DATE -> OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.padding(start = 40.dp)) {
                Text("End date: ${tillDate.format(DateTimeFormatter.ofPattern("d MMM yyyy"))} · Change")
            }
            else -> {}
        }
        if (validity != Validity.LIFETIME) {
            Text(
                lastDay?.let { "Valid till ${it.format(DateTimeFormatter.ofPattern("d MMM yyyy"))} (last day included)" }
                    ?: "Enter a number of months",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (pickDate) {
            val utcStartToday = today.toEpochDay() * DAY_MS
            val state = rememberDatePickerState(
                initialSelectedDateMillis = tillDate.toEpochDay() * DAY_MS,
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= utcStartToday
                    override fun isSelectableYear(year: Int) = year in today.year..today.year + 100
                },
            )
            DatePickerDialog(
                onDismissRequest = { pickDate = false },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { tillDate = LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS)); made = null }
                        pickDate = false
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
            ) { DatePicker(state = state) }
        }

        Button(
            enabled = deviceId != null && choiceReady,
            onClick = {
                val id = deviceId ?: return@Button
                val day = lastDay?.toEpochDay()
                val item = IssuedCode(System.currentTimeMillis(), customer.trim(), id, day, License.createCode(id, day, key))
                history = issued.add(item)
                made = item
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Make code") }

        made?.let { item ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Code for ${License.formatDeviceId(item.deviceId)} · ${validText(item.lastDay)}", style = MaterialTheme.typography.labelLarge)
                    SelectionContainer { Text(item.code, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { share(item) }) { Text("Share") }
                        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(item.code)) }) { Text("Copy") }
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Codes made (tap to send again)", style = MaterialTheme.typography.labelLarge)
            history.forEach { item ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { share(item) }
                        .padding(vertical = 6.dp),
                ) {
                    Text(item.customer.ifBlank { "(no name)" }, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${License.formatDeviceId(item.deviceId)} · ${validText(item.lastDay)} · made ${madeText(item.madeAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        if (confirmForget) {
            Text("Remove the key from this phone? You will need the passphrase again.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { confirmForget = false }) { Text("Cancel") }
                TextButton(onClick = onForget) { Text("Remove key") }
            }
        } else {
            TextButton(onClick = { confirmForget = true }) { Text("Remove key from this phone") }
        }
    }
}

private const val DAY_MS = 24L * 60 * 60 * 1000

private fun validText(lastDay: Long?): String =
    lastDay?.let { "till " + LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofPattern("d MMM yyyy")) } ?: "Lifetime"

private fun madeText(millis: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))
