package com.personal.businessbook

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.personal.businessbook.data.AppDatabase
import com.personal.businessbook.data.BookRepository
import com.personal.businessbook.data.Business
import com.personal.businessbook.data.BusinessRegistry
import com.personal.businessbook.data.SecurityStore
import com.personal.businessbook.data.SettingsStore
import com.personal.businessbook.data.backup.BackupManager
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

class BusinessBookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/**
 * The open business: its database, repository, and a ViewModel store so every screen's
 * ViewModel is thrown away when the business is closed or switched.
 */
class BusinessSession(initial: Business, val database: AppDatabase) : ViewModelStoreOwner {
    /** Observable so a rename shows up immediately. */
    var business by mutableStateOf(initial)
        internal set
    val repository = BookRepository(database)
    override val viewModelStore = ViewModelStore()

    fun close() {
        viewModelStore.clear()
        database.close()
    }
}

/** Simple manual dependency container. */
class AppContainer(private val context: Context) {
    val settings = SettingsStore(context)
    val security = SecurityStore(context)
    val registry = BusinessRegistry(context)
    val backup = BackupManager(context, registry)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Currently open business, or null while the business list is shown. */
    var session by mutableStateOf<BusinessSession?>(null)
        private set

    /** Repository of the open business. Only used by screens inside a business. */
    val repository: BookRepository
        get() = session?.repository ?: error("No business is open")

    /** Month shown on Home / Month / Payments / Expenses (shared so they stay in sync). */
    val selectedMonth = MutableStateFlow(YearMonth.now())

    /** Phone lock passed for this app process; survives screen rotation. */
    var unlocked by mutableStateOf(false)

    /** Business password entered for this app process. */
    var passwordUnlocked by mutableStateOf(false)

    fun openBusiness(business: Business) {
        closeBusiness()
        val opened = BusinessSession(business, AppDatabase.build(context, business.dbName))
        selectedMonth.value = YearMonth.now()
        session = opened
        scope.launch { runCatching { opened.repository.purgeOld() } }
    }

    /** Back to the business list. Closes the database. */
    fun closeBusiness() {
        session?.close()
        session = null
    }

    fun renameOpenBusiness(name: String) {
        val current = session ?: return
        registry.rename(current.business.id, name)
        registry.get(current.business.id)?.let { current.business = it }
    }

    /** Called on app start: if the month list rolled over, jump back to the current month. */
    fun ensureValidMonth(today: LocalDate = LocalDate.now()) {
        if (selectedMonth.value !in Retention.availableMonths(today)) {
            selectedMonth.value = YearMonth.from(today)
        }
    }
}
