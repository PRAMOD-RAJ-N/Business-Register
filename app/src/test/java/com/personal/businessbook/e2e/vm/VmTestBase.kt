package com.personal.businessbook.e2e.vm

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.test.core.app.ApplicationProvider
import com.personal.businessbook.AppContainer
import com.personal.businessbook.BusinessBookApp
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.reflect.KClass

/**
 * Shared setup for ViewModel scenario tests.
 *
 * Main is a real single-thread dispatcher (like the Android main thread): ViewModel coroutines run
 * asynchronously and Room runs on its own executors, so tests always wait for state with a timeout.
 * ViewModels are stored in the open business session's ViewModelStore, exactly like the app does,
 * so closing the business clears them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class VmTestBase {
    protected lateinit var app: BusinessBookApp
    protected lateinit var c: AppContainer
    private lateinit var main: ExecutorCoroutineDispatcher
    private val keys = AtomicInteger()

    @Before
    fun baseSetUp() {
        main = Executors.newSingleThreadExecutor { r -> Thread(r, "test-main").apply { isDaemon = true } }
            .asCoroutineDispatcher()
        Dispatchers.setMain(main)
        app = ApplicationProvider.getApplicationContext()
        c = app.container
        c.openBusiness(c.registry.businesses.value.first())
        // Let the open-time keep/purge coroutine finish so it cannot overwrite settings changed by a test.
        runBlocking { c.repository.allAccounts() }
        Thread.sleep(150)
    }

    @After
    fun baseTearDown() {
        c.closeBusiness()
        Dispatchers.resetMain()
        main.close()
    }

    /** Creates a ViewModel inside the open business's store (cleared on close, like in the app). */
    protected fun <T : ViewModel> vm(cls: KClass<T>, create: () -> T): T {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <V : ViewModel> create(modelClass: Class<V>, extras: CreationExtras): V = create() as V
        }
        // ViewModel init may touch Main; create on the test thread like the app creates on main.
        return ViewModelProvider(c.session!!, factory)["vm-${keys.incrementAndGet()}", cls.java]
    }

    protected fun saved(vararg pairs: Pair<String, Any?>) = SavedStateHandle(mapOf(*pairs))

    protected fun <T> Flow<T>.await(timeoutMs: Long = 5_000, what: String = "condition", pred: (T) -> Boolean): T =
        runBlocking {
            try {
                withTimeout(timeoutMs) { first(pred) }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                throw AssertionError("Timed out waiting for $what", e)
            }
        }

    /** Polls a suspend query until it satisfies [pred]. */
    protected fun <T> eventually(timeoutMs: Long = 5_000, what: String = "condition", query: suspend () -> T, pred: (T) -> Boolean): T {
        val end = System.currentTimeMillis() + timeoutMs
        var last: T
        while (true) {
            last = runBlocking { query() }
            if (pred(last)) return last
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what; last = $last")
            Thread.sleep(20)
        }
    }

    protected fun accounts(kind: AccountKind): List<Account> =
        runBlocking { c.repository.allAccounts() }.filter { it.kind == kind }
}
