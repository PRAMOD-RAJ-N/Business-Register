package com.personal.businessbook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.personal.businessbook.data.PasswordCheck

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository
    private val settings = container.settings

    val accounts: StateFlow<List<Account>?> =
        repository.accounts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val theme: StateFlow<ThemeMode> = settings.theme
    val appLock: StateFlow<Boolean> = settings.appLock

    /** Returns an error message, or null if the name is fine. */
    fun validateName(kind: AccountKind, name: String, editingId: Long?): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> "Enter a name"
            trimmed.length > MAX_NAME -> "Keep it under $MAX_NAME characters"
            accounts.value.orEmpty().any { it.kind == kind && it.id != editingId && it.name.equals(trimmed, ignoreCase = true) } ->
                "This name already exists"
            else -> null
        }
    }

    fun add(kind: AccountKind, name: String) = viewModelScope.launch { repository.addAccount(kind, name) }
    fun rename(account: Account, name: String) = viewModelScope.launch { repository.updateAccount(account.copy(name = name.trim())) }
    fun setActive(account: Account, active: Boolean) = viewModelScope.launch { repository.updateAccount(account.copy(isActive = active)) }
    fun move(account: Account, delta: Int) = viewModelScope.launch { repository.moveAccount(account, delta) }
    fun setTheme(mode: ThemeMode) = settings.setTheme(mode)
    fun setAppLock(enabled: Boolean) = settings.setAppLock(enabled)

    val passwordEnabled: StateFlow<Boolean> = container.security.enabled

    /** Checks the current business password (counts toward the wrong-attempt wait). */
    suspend fun checkPassword(password: String): PasswordCheck =
        withContext(Dispatchers.Default) { container.security.check(password) }

    /** Turns the business password on, or changes it. The user stays unlocked for this session. */
    suspend fun savePassword(password: String) {
        withContext(Dispatchers.Default) { container.security.setPassword(password) }
        container.passwordUnlocked = true
    }

    fun disablePassword() = container.security.disable()

    companion object {
        const val MAX_NAME = 30
    }
}
