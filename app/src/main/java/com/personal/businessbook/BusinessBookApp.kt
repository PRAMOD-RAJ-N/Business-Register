package com.personal.businessbook

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.personal.businessbook.data.AppDatabase
import com.personal.businessbook.data.BookRepository
import com.personal.businessbook.data.SecurityStore
import com.personal.businessbook.data.SettingsStore
import com.personal.businessbook.domain.Retention
import kotlinx.coroutines.flow.MutableStateFlow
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

/** Simple manual dependency container: one database, one repository, one settings store. */
class AppContainer(context: Context) {
    val repository = BookRepository(AppDatabase.build(context))
    val settings = SettingsStore(context)
    val security = SecurityStore(context)

    /** Month shown on Home and Month screens (shared so both stay in sync). */
    val selectedMonth = MutableStateFlow(YearMonth.now())

    /** Unlocked for this app process; survives screen rotation. */
    var unlocked by mutableStateOf(false)

    /** Business password entered for this app process. */
    var passwordUnlocked by mutableStateOf(false)

    /** Called on app start: if the month list rolled over, jump back to the current month. */
    fun ensureValidMonth(today: LocalDate = LocalDate.now()) {
        if (selectedMonth.value !in Retention.availableMonths(today)) {
            selectedMonth.value = YearMonth.from(today)
        }
    }
}
