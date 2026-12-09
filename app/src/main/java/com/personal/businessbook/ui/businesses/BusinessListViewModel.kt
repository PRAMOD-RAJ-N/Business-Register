package com.personal.businessbook.ui.businesses

import androidx.lifecycle.ViewModel
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.Business
import com.personal.businessbook.data.PasswordCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

class BusinessListViewModel(private val container: AppContainer) : ViewModel() {
    private val registry = container.registry

    val businesses: StateFlow<List<Business>> = registry.businesses
    val passwordRequired: StateFlow<Boolean> = container.security.enabled

    /** Checks the business password (counts toward the wrong-attempt wait). */
    suspend fun checkPassword(password: String): PasswordCheck =
        withContext(Dispatchers.Default) { container.security.check(password) }

    /** Returns an error message, or null if [name] can be used. */
    fun validateName(name: String): String? = registry.validateName(name)

    fun add(name: String) {
        if (registry.validateName(name) == null) registry.add(name)
    }

    fun delete(id: Long) {
        // The list is shown with no business open, but never delete an open database.
        if (container.session?.business?.id == id) container.closeBusiness()
        registry.delete(id)
    }

    fun open(business: Business) = container.openBusiness(business)
}
