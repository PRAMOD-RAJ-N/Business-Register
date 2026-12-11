package com.personal.businessbook.e2e.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.AppDatabase
import com.personal.businessbook.data.BookRepository
import com.personal.businessbook.data.BusinessSetting
import com.personal.businessbook.data.PayType
import com.personal.businessbook.data.pays
import com.personal.businessbook.domain.Retention
import com.personal.businessbook.e2e.data.DataTestSupport.accountNamed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RetentionScenarioTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: BookRepository
    private val today = LocalDate.of(2026, 12, 10)

    @Before
    fun setUp() {
        db = DataTestSupport.open("retention.db")
        repo = BookRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
        DataTestSupport.app.container.closeBusiness()
    }

    private fun count(table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    /** One entry, payment and expense on each of these dates. */
    private suspend fun seed(repo: BookRepository, dates: List<LocalDate>) {
        val upi = repo.accountNamed("Online Account 1").id
        val veg = repo.accountNamed("Vegetable").id
        dates.forEach { d ->
            repo.saveDay(0, d, 1_000, 100, 400, mapOf(upi to 500))
            repo.savePayment(0, d, 50, upi, "p $d")
            repo.saveExpense(0, d, veg, "", repo.pays(PayType.CASH to 20), "")
        }
    }

    @Test
    fun keepMonthsDefaultsToTwo_atLeastTwo_noUpperLimit_orKeepAll() = runBlocking {
        assertEquals(2, repo.keepMonths())
        repo.setKeepMonths(1)
        assertEquals(2, repo.keepMonths())
        repo.setKeepMonths(-7)
        assertEquals(2, repo.keepMonths())
        repo.setKeepMonths(60)
        assertEquals(60, repo.keepMonths())
        repo.setKeepMonths(Retention.KEEP_ALL)
        assertEquals(Retention.KEEP_ALL, repo.keepMonths())
        repo.setKeepMonths(12)
        assertEquals(12, repo.keepMonths())
        // Bad values written by anything else fall back safely.
        db.businessSettingDao().put(BusinessSetting("keep_months", "abc"))
        assertEquals(2, repo.keepMonths())
        db.businessSettingDao().put(BusinessSetting("keep_months", "1")) // saved by an older version
        assertEquals(2, repo.keepMonths())
    }

    @Test
    fun keepAll_neverDeletes_andOldestDateFollowsData() = runBlocking {
        val old = LocalDate.of(2024, 3, 15)
        seed(repo, listOf(old, LocalDate.of(2026, 12, 10)))
        assertEquals(0, repo.deletionPreview(Retention.KEEP_ALL, today).total)
        assertEquals(0, repo.purgeOld(today, keepMonths = Retention.KEEP_ALL))
        assertEquals(2, count("day_entry"))
        assertEquals(old, repo.oldestDate.first())
        // An older payment moves the oldest date back.
        repo.savePayment(0, LocalDate.of(2023, 7, 1), 5, null, "")
        assertEquals(LocalDate.of(2023, 7, 1), repo.oldestDate.first())
    }

    @Test
    fun previewAndPurgeDeleteOnlyOlderMonthsAcrossAllTables() = runBlocking {
        val oldest = LocalDate.of(2026, 9, 15)
        seed(repo, listOf(oldest, LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 10)))
        // An extra payment only (no entry) in October still counts.
        repo.savePayment(0, LocalDate.of(2026, 10, 1), 1, null, "")

        val p2 = repo.deletionPreview(2, today)
        assertEquals(2, p2.entries)
        assertEquals(3, p2.payments)
        assertEquals(2, p2.expenses)
        assertEquals(7, p2.total)
        assertEquals(oldest, p2.oldest)
        assertEquals(LocalDate.of(2026, 10, 31), p2.lastDeletedDay)

        // 1 month is not allowed any more: treated as the minimum 2.
        assertEquals(p2, repo.deletionPreview(1, today))
        assertEquals(0, repo.deletionPreview(24, today).total)

        // Preview changed nothing.
        assertEquals(4, count("day_entry"))

        val deleted = repo.purgeOld(today, keepMonths = 2)
        assertEquals(2, deleted) // day entries
        assertNull(repo.getDay(LocalDate.of(2026, 10, 31)))
        assertNotNull(repo.getDay(LocalDate.of(2026, 11, 1))) // first day of the kept range stays
        assertNotNull(repo.getDay(today))
        assertEquals(2, count("day_entry"))
        assertEquals(2, count("day_amount")) // amounts of deleted days removed too
        assertEquals(2, count("payment"))
        assertEquals(2, count("expense"))
        assertEquals(15, count("account")) // accounts are never purged
        assertEquals(LocalDate.of(2026, 11, 1), repo.deletionPreview(2, today).oldest)
        assertEquals(0, repo.deletionPreview(2, today).total)

        // Purge again: nothing more.
        assertEquals(0, repo.purgeOld(today, keepMonths = 2))
        // Asking for 1 month keeps the minimum 2: November stays.
        assertEquals(0, repo.purgeOld(today, keepMonths = 1))
        assertEquals(2, count("payment"))
        assertEquals(2, count("expense"))
    }

    @Test
    fun yearBoundaryCutoff() = runBlocking {
        val jan = LocalDate.of(2027, 1, 5)
        seed(repo, listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 1)))
        assertEquals(LocalDate.of(2026, 12, 1), Retention.cutoffDate(jan, 2))
        assertEquals(1, repo.deletionPreview(2, jan).entries)
        repo.purgeOld(jan, 2)
        assertNotNull(repo.getDay(LocalDate.of(2026, 12, 1)))
        assertNull(repo.getDay(LocalDate.of(2026, 11, 30)))
    }

    @Test
    fun keepSettingIsPerBusiness() = runBlocking {
        val other = DataTestSupport.open("retention_other.db")
        try {
            repo.setKeepMonths(6)
            assertEquals(2, BookRepository(other).keepMonths())
            BookRepository(other).setKeepMonths(1)
            assertEquals(6, repo.keepMonths())
        } finally {
            other.close()
        }
        db.close()
        db = DataTestSupport.open("retention.db")
        repo = BookRepository(db)
        assertEquals(6, repo.keepMonths())
    }

    @Test
    fun containerChangeKeepMonthsPersistsAndPurgesAndOpenAppliesStoredSetting() = runBlocking {
        val c = DataTestSupport.app.container
        val now = LocalDate.now()
        val a = c.registry.businesses.value.first()
        val b = c.registry.add("Second shop")

        // Business A: data in each of the last 4 months.
        val dates = (0L..3L).map { YearMonth.from(now).minusMonths(it).atDay(1) }
        // Store keep = 6 before opening so the purge launched by openBusiness cannot race the seeding.
        DataTestSupport.open(a.dbName).also { BookRepository(it).setKeepMonths(6); seed(BookRepository(it), dates) }.close()
        c.openBusiness(a)
        DataTestSupport.waitUntil { c.keepMonths.value == 6 }
        c.changeKeepMonths(30) // no upper limit
        assertEquals(30, c.keepMonths.value)
        assertEquals(30, c.repository.keepMonths())
        c.changeKeepMonths(3)
        assertEquals(3, c.keepMonths.value)
        assertNull(c.repository.getDay(dates[3]))
        assertNotNull(c.repository.getDay(dates[2]))
        c.closeBusiness()

        // Business B keeps its own default.
        c.openBusiness(b)
        DataTestSupport.waitUntil { c.keepMonths.value == 2 }
        assertEquals(2, c.repository.keepMonths())
        c.closeBusiness()

        // Reopening A restores keep = 3 into the container.
        c.openBusiness(a)
        DataTestSupport.waitUntil { c.keepMonths.value == 3 }
        assertEquals(3, c.repository.keepMonths())
        c.closeBusiness()
    }

    @Test
    fun openingABusinessPurgesDataOlderThanItsSetting() {
        val c = DataTestSupport.app.container
        val business = c.registry.businesses.value.first()
        val now = LocalDate.now()
        val old = YearMonth.from(now).minusMonths(5).atDay(10)
        val kept = YearMonth.from(now).minusMonths(1).atDay(10)
        val direct = DataTestSupport.open(business.dbName)
        runBlocking {
            val r = BookRepository(direct)
            seed(r, listOf(old, kept))
        }
        direct.close()

        c.openBusiness(business)
        DataTestSupport.waitUntil { runBlocking { c.repository.getDay(old) } == null }
        runBlocking {
            assertNotNull(c.repository.getDay(kept))
            assertEquals(0, c.repository.deletionPreview(2).total)
        }
        c.closeBusiness()
    }
}
