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
import com.personal.businessbook.data.LicenseStore
import com.personal.businessbook.data.SecurityStore
import com.personal.businessbook.data.SettingsStore
import com.personal.businessbook.data.backup.BackupManager
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.time.YearMonth

open class BusinessBookApp : Application() {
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
class BusinessSession(
    initial: Business,
    /** This business's own database threads, so closing can wait for queries still running. */
    private val executor: ThreadPoolExecutor,
    val database: AppDatabase,
) : ViewModelStoreOwner {
    constructor(initial: Business, context: Context) : this(initial, newDbExecutor(), context)
    private constructor(initial: Business, executor: ThreadPoolExecutor, context: Context) :
        this(initial, executor, AppDatabase.build(context, initial.dbName, executor))

    /** Observable so a rename shows up immediately. */
    var business by mutableStateOf(initial)
        internal set
    val repository = BookRepository(database)
    override val viewModelStore = ViewModelStore()

    /**
     * Stops the screens' work, lets queries already running finish (they would fail on a closed
     * database and crash the app), then closes the database. Work arriving later is dropped.
     */
    fun close() {
        viewModelStore.clear()
        executor.shutdown()
        executor.awaitTermination(5, TimeUnit.SECONDS)
        database.close()
    }
}

private fun newDbExecutor(): ThreadPoolExecutor {
    val count = AtomicInteger()
    return ThreadPoolExecutor(
        4, 4, 30, TimeUnit.SECONDS, LinkedBlockingQueue(),
        { r -> Thread(r, "business-db-${count.incrementAndGet()}").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardPolicy(),
    ).apply { allowCoreThreadTimeOut(true) }
}

/** Simple manual dependency container. */
class AppContainer(private val context: Context) {
    val settings = SettingsStore(context)
    val security = SecurityStore(context)
    val license = LicenseStore(context)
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

    /** Months kept by the open business (Settings → Keep data for). */
    val keepMonths = MutableStateFlow(Retention.DEFAULT_MONTHS)

    /** Oldest stored record of the open business; with Keep all, month lists go back to it. */
    val oldestDate = MutableStateFlow<LocalDate?>(null)
    private var oldestJob: Job? = null

    /** Selected month together with the keep setting, so month lists update when either (or the oldest record) changes. */
    val monthAndKeep: Flow<Pair<YearMonth, Int>> = combine(selectedMonth, keepMonths, oldestDate) { m, k, _ -> m to k }

    /** Months to choose from in the month lists, newest first. */
    fun availableMonths(keep: Int = keepMonths.value, today: LocalDate = LocalDate.now()): List<YearMonth> =
        Retention.availableMonths(today, keep, oldestDate.value)

    /** Phone lock passed for this app process; survives screen rotation. */
    var unlocked by mutableStateOf(false)

    /** Business password entered for this app process. */
    var passwordUnlocked by mutableStateOf(false)

    fun openBusiness(business: Business) {
        closeBusiness()
        val opened = BusinessSession(business, context)
        selectedMonth.value = YearMonth.now()
        keepMonths.value = Retention.DEFAULT_MONTHS
        oldestDate.value = null
        session = opened
        oldestJob = scope.launch {
            runCatching { opened.repository.oldestDate.collect { if (session === opened) oldestDate.value = it } }
        }
        scope.launch {
            runCatching {
                val keep = opened.repository.keepMonths()
                if (session === opened) {
                    keepMonths.value = keep
                    ensureValidMonth()
                }
                opened.repository.purgeOld(keepMonths = keep)
            }
        }
    }

    /** Back to the business list. Closes the database. */
    fun closeBusiness() {
        oldestJob?.cancel()
        oldestJob = null
        session?.close()
        session = null
    }

    /** Saves a new keep setting for the open business and deletes anything older. */
    suspend fun changeKeepMonths(months: Int) {
        val repo = session?.repository ?: return
        val keep = Retention.clamp(months)
        repo.setKeepMonths(keep)
        keepMonths.value = keep
        repo.purgeOld(keepMonths = keep)
        ensureValidMonth()
    }

    fun renameOpenBusiness(name: String) {
        val current = session ?: return
        registry.rename(current.business.id, name)
        registry.get(current.business.id)?.let { current.business = it }
    }

    /**
     * Starting date for a new expense / payment: today when the selected month is the current one,
     * otherwise the last day of the selected month, so the new record lands in the month being viewed.
     */
    fun defaultNewDate(today: LocalDate = LocalDate.now()): LocalDate {
        val month = selectedMonth.value
        if (month == YearMonth.from(today)) return today
        val date = month.atEndOfMonth()
        return if (Retention.isDateAllowed(date, today, keepMonths.value)) date else today
    }

    /** Called on app start: if the month list rolled over, jump back to the current month. */
    fun ensureValidMonth(today: LocalDate = LocalDate.now()) {
        if (selectedMonth.value !in availableMonths(today = today)) {
            selectedMonth.value = YearMonth.from(today)
        }
    }
}
