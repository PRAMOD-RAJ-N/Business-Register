package com.personal.businessbook.e2e.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.BookRepository
import com.personal.businessbook.data.BusinessRegistry
import com.personal.businessbook.data.PasswordCheck
import com.personal.businessbook.data.SecurityStore
import com.personal.businessbook.domain.PasswordRules
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SecurityAndRegistryTest {
    private val ctx = DataTestSupport.context
    private val t0 = 1_800_000_000_000L

    // ---------- SecurityStore ----------

    @Test
    fun passwordRulesAndSetVerify() {
        assertNotNull(PasswordRules.validateNew("12345", "12345"))
        assertNotNull(PasswordRules.validateNew("123456", "123457"))
        assertNotNull(PasswordRules.validateNew("      ", "      "))
        assertNull(PasswordRules.validateNew("123456", "123456"))

        val store = SecurityStore(ctx)
        assertFalse(store.enabled.value)
        assertEquals(PasswordCheck.Correct, store.check("anything", t0)) // no password set
        store.setPassword("shop123")
        assertTrue(store.enabled.value)
        assertTrue(SecurityStore(ctx).enabled.value) // persisted
        assertEquals(PasswordCheck.Correct, store.check("shop123", t0))
        assertEquals(PasswordCheck.Wrong(4, 0), store.check("Shop123", t0))
        store.disable()
        assertFalse(SecurityStore(ctx).enabled.value)
    }

    @Test
    fun lockoutAfterFiveWrongTriesDoublesUpToOneHourAndPersists() {
        val store = SecurityStore(ctx)
        store.setPassword("secret1")
        for (i in 1..4) assertEquals(PasswordCheck.Wrong(5 - i, 0), store.check("bad", t0))
        assertEquals(PasswordCheck.Wrong(0, 60), store.check("bad", t0))
        // Locked: even the right password is refused.
        assertEquals(PasswordCheck.Locked(60), store.check("secret1", t0))
        assertEquals(PasswordCheck.Locked(30), store.check("secret1", t0 + 30_000))
        // Survives an app restart (new store instance).
        assertEquals(30L, SecurityStore(ctx).lockedSecondsLeft(t0 + 30_000))

        var now = t0 + 60_000
        val waits = mutableListOf<Long>()
        repeat(7) {
            val r = store.check("bad", now) as PasswordCheck.Wrong
            waits += r.waitSeconds
            now += r.waitSeconds * 1000
        }
        assertEquals(listOf(120L, 240L, 480L, 960L, 1920L, 3600L, 3600L), waits)

        // After the wait, the right password works and resets the counter.
        assertEquals(PasswordCheck.Correct, store.check("secret1", now))
        assertEquals(PasswordCheck.Wrong(4, 0), store.check("bad", now))
    }

    @Test
    fun clockMovedBackNeverExtendsTheWaitBeyondPolicy() {
        val store = SecurityStore(ctx)
        store.setPassword("secret1")
        repeat(5) { store.check("bad", t0) } // 60 s wait from t0
        val rolledBack = t0 - 24L * 3600 * 1000 // phone clock moved back a day
        assertEquals(60L, store.lockedSecondsLeft(rolledBack))
        // After waiting the full 60 s on the (rolled-back) clock the user must be able to try again.
        assertEquals(0L, store.lockedSecondsLeft(rolledBack + 61_000))
        assertEquals(PasswordCheck.Correct, store.check("secret1", rolledBack + 61_000))
    }

    // ---------- BusinessRegistry ----------

    private fun freshRegistry(): BusinessRegistry {
        ctx.getSharedPreferences("businesses", Context.MODE_PRIVATE).edit().clear().commit()
        return BusinessRegistry(ctx)
    }

    @Test
    fun firstRunWithoutLegacyDataCreatesMyBusiness() {
        val r = freshRegistry()
        assertEquals(listOf("My Business"), r.businesses.value.map { it.name })
        assertEquals("business_1.db", r.businesses.value.single().dbName)
    }

    @Test
    fun legacyDatabaseIsAdoptedAsBusinessOneAndKeepsItsData() = runBlocking {
        // Simulate the single-business app's database.
        DataTestSupport.open("business_book.db").also {
            BookRepository(it).saveDay(0, LocalDate.of(2026, 12, 1), 777, 0, 777, emptyMap())
        }.close()
        val r = freshRegistry()
        val first = r.businesses.value.single()
        assertEquals(1L, first.id)
        assertEquals("My Business", first.name)
        assertEquals("business_book.db", first.dbName)
        val db = DataTestSupport.open(first.dbName)
        try {
            assertEquals(777L, BookRepository(db).getDay(LocalDate.of(2026, 12, 1))!!.entry.business)
        } finally {
            db.close()
        }
        // Later businesses use the new file naming.
        assertEquals("business_2.db", r.add("Second").dbName)
    }

    @Test
    fun addRenameDeleteValidateAndPersist() = runBlocking {
        val r = freshRegistry()
        assertEquals("Enter a business name", r.validateName("   "))
        assertNotNull(r.validateName("x".repeat(41)))
        assertNull(r.validateName("x".repeat(40)))
        assertEquals("This business already exists", r.validateName(" my business "))
        assertNull(r.validateName("My Business", excludingId = 1))

        val tea = r.add("  Tea Stall ")
        assertEquals("Tea Stall", tea.name)
        val juice = r.add("Juice")
        assertEquals(listOf(1L, 2L, 3L), r.businesses.value.map { it.id })
        r.rename(tea.id, " Tea & Snacks ")
        assertEquals("Tea & Snacks", r.get(tea.id)!!.name)

        // Persisted across a new registry instance (app restart).
        val reloaded = BusinessRegistry(ctx)
        assertEquals(listOf("My Business", "Tea & Snacks", "Juice"), reloaded.businesses.value.map { it.name })

        // Delete removes the database file.
        DataTestSupport.open(juice.dbName).also {
            BookRepository(it).saveDay(0, LocalDate.of(2026, 12, 2), 5, 0, 5, emptyMap())
        }.close()
        assertTrue(ctx.getDatabasePath(juice.dbName).exists())
        r.delete(juice.id)
        assertFalse(ctx.getDatabasePath(juice.dbName).exists())
        assertNull(r.get(juice.id))
        assertEquals(2, BusinessRegistry(ctx).businesses.value.size)

        // Id reused for the next business: it must start empty, never showing the deleted business's data.
        val next = r.add("Fresh")
        assertEquals(juice.dbName, next.dbName)
        val db = DataTestSupport.open(next.dbName)
        try {
            assertNull(BookRepository(db).getDay(LocalDate.of(2026, 12, 2)))
        } finally {
            db.close()
        }
    }

    @Test
    fun renameOpenBusinessUpdatesSessionAndRegistry() {
        val c = DataTestSupport.app.container
        val b = c.registry.businesses.value.first()
        c.openBusiness(b)
        c.renameOpenBusiness("  Main Shop ")
        assertEquals("Main Shop", c.session!!.business.name)
        assertEquals("Main Shop", c.registry.get(b.id)!!.name)
        c.closeBusiness()
        assertNull(c.session)
    }
}
