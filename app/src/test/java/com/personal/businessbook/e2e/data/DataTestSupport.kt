package com.personal.businessbook.e2e.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.personal.businessbook.BusinessBookApp
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.AppDatabase
import com.personal.businessbook.data.BookRepository
import kotlinx.coroutines.flow.first

/** Shared helpers for the data-layer scenario tests. */
internal object DataTestSupport {
    val app: BusinessBookApp get() = ApplicationProvider.getApplicationContext()
    val context: Context get() = app

    /** Opens (creating if needed) a business database exactly as the app does. */
    fun open(dbName: String): AppDatabase = AppDatabase.build(context, dbName)

    suspend fun BookRepository.accountsOf(kind: AccountKind): List<Account> =
        accounts.first().filter { it.kind == kind }

    suspend fun BookRepository.accountNamed(name: String): Account =
        allAccounts().first { it.name == name }

    /** Polls [condition] until true (for work the app launches on its own background scope). */
    fun waitUntil(timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("Condition not met within $timeoutMs ms")
    }
}
