package com.personal.businessbook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.DeletionPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository

    val accounts: StateFlow<List<Account>?> =
        repository.accounts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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
    /** Turns an account on or off. The last active payment option cannot be turned off (expenses need one). */
    fun setActive(account: Account, active: Boolean) = viewModelScope.launch {
        if (!active && account.kind == AccountKind.PAYMETHOD &&
            repository.allAccounts().count { it.kind == AccountKind.PAYMETHOD && it.isActive && it.id != account.id } == 0
        ) {
            _message.value = "Keep at least one payment option on"
            return@launch
        }
        repository.updateAccount(account.copy(isActive = active))
    }

    /** Payment option that new daily expense details start with (Settings choice, else Cash). */
    val defaultPayMethodId: StateFlow<Long?> =
        kotlinx.coroutines.flow.combine(repository.accounts, repository.defaultPayMethodSetting) { list, chosen ->
            com.personal.businessbook.data.defaultPayMethod(list, chosen)?.id
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setDefaultPayMethod(id: Long) = viewModelScope.launch { repository.setDefaultPayMethod(id) }

    /** Payment option id -> online accounts unticked for it (all others can pay it). */
    val payMethodUnlinked: StateFlow<Map<Long, Set<Long>>> =
        repository.payMethodUnlinked.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setPayMethodAccounts(method: Account, linkedIds: Set<Long>, allIds: Set<Long>) =
        viewModelScope.launch { repository.setPayMethodUnlinked(method.id, allIds - linkedIds) }

    /** Month tab ticks for checking days; off by default. */
    val monthTick: StateFlow<Boolean> =
        repository.monthTickEnabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setMonthTick(on: Boolean) = viewModelScope.launch { repository.setMonthTickEnabled(on) }

    private val _message = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** One-off message for the Settings screen (shown as a snackbar), then cleared with [messageShown]. */
    val message: StateFlow<String?> = _message

    fun messageShown() { _message.value = null }
    fun move(account: Account, delta: Int) = viewModelScope.launch { repository.moveAccount(account, delta) }

    fun validateBusinessName(name: String): String? =
        container.registry.validateName(name, excludingId = container.session?.business?.id)

    fun renameBusiness(name: String) = container.renameOpenBusiness(name)

    val keepMonths: StateFlow<Int> = container.keepMonths

    suspend fun deletionPreview(months: Int): DeletionPreview = repository.deletionPreview(months)

    suspend fun applyKeepMonths(months: Int) = container.changeKeepMonths(months)

    companion object {
        const val MAX_NAME = 30
    }
}
