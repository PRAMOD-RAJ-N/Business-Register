package com.personal.businessbook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.DeletionPreview
import com.personal.businessbook.data.PayType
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
    fun setActive(account: Account, active: Boolean) = viewModelScope.launch { repository.updateAccount(account.copy(isActive = active)) }
    fun move(account: Account, delta: Int) = viewModelScope.launch { repository.moveAccount(account, delta) }

    /** Payment types offered in the Expenses tab; null while loading. */
    val expensePayTypes: StateFlow<Set<PayType>?> =
        repository.expensePayTypes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Ticks or unticks a type; the last ticked type cannot be unticked. */
    fun setExpensePayType(type: PayType, enabled: Boolean) = viewModelScope.launch {
        val current = repository.expensePayTypes()
        repository.setExpensePayTypes(if (enabled) current + type else current - type)
    }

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
