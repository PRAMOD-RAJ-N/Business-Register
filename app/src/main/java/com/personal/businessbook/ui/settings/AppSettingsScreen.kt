package com.personal.businessbook.ui.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.AppContainer
import com.personal.businessbook.R
import com.personal.businessbook.BusinessBookApp
import com.personal.businessbook.ui.licenceSummary
import com.personal.license.License
import com.personal.businessbook.ui.components.AboutDeveloper
import androidx.compose.ui.res.stringResource
import com.personal.businessbook.data.PasswordCheck
import com.personal.businessbook.data.ThemeMode
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.backup.BackupSection
import com.personal.businessbook.ui.components.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Settings that apply to the whole app (all businesses). Opened from the business list. */
class AppSettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val settings = container.settings
    val theme: StateFlow<ThemeMode> = settings.theme
    val appLock: StateFlow<Boolean> = settings.appLock
    val passwordEnabled: StateFlow<Boolean> = container.security.enabled

    fun setTheme(mode: ThemeMode) = settings.setTheme(mode)
    fun setAppLock(enabled: Boolean) = settings.setAppLock(enabled)

    /** Checks the current business password (counts toward the wrong-attempt wait). */
    suspend fun checkPassword(password: String): PasswordCheck =
        withContext(Dispatchers.Default) { container.security.check(password) }

    /** Turns the business password on, or changes it. The user stays unlocked for this session. */
    suspend fun savePassword(password: String) {
        withContext(Dispatchers.Default) { container.security.setPassword(password) }
        container.passwordUnlocked = true
    }

    fun disablePassword() = container.security.disable()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsScreen(onBack: () -> Unit, vm: AppSettingsViewModel = viewModel(factory = AppViewModelFactory)) {
    BackHandler(onBack = onBack)
    val theme by vm.theme.collectAsStateWithLifecycle()
    val appLock by vm.appLock.collectAsStateWithLifecycle()
    val passwordEnabled by vm.passwordEnabled.collectAsStateWithLifecycle()
    var passwordDialog by remember { mutableStateOf<PasswordDialog?>(null) }
    val context = LocalContext.current
    val lockAvailable = remember {
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("App settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            item { SectionTitle("Theme") }
            item {
                AppSettingsCard {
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
                AppSettingsCard {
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

            item { SectionTitle("Backup") }
            item { AppSettingsCard { BackupSection() } }

            item { SectionTitle("Data") }
            item {
                AppSettingsCard {
                    Text(
                        "All data is stored only on this phone. The app has no internet access and no cloud backup.\n\n" +
                            "By default each business keeps the current and previous month; older entries are deleted automatically. " +
                            "Change this per business in Settings → Keep data for (or choose Keep all data). " +
                            "Use Back up below to keep a copy of all businesses.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            item { SectionTitle("Licence") }
            item {
                AppSettingsCard {
                    val license = (LocalContext.current.applicationContext as BusinessBookApp).container.license
                    Text(licenceSummary(license.status), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Device ID ${License.formatDeviceId(license.deviceId)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { SectionTitle("About") }
            item { AppSettingsCard { AboutDeveloper(appName = stringResource(R.string.app_name)) } }
        }
    }

    passwordDialog?.let { PasswordDialogs(it, vm, onClose = { passwordDialog = null }) }
}

@Composable
private fun AppSettingsCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}
