package com.personal.businessbook.e2e.data

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.BookRepository
import com.personal.businessbook.data.PayType
import com.personal.businessbook.data.pays
import com.personal.businessbook.data.backup.BackupContents
import com.personal.businessbook.data.backup.BackupCrypto
import com.personal.businessbook.data.backup.BackupException
import com.personal.businessbook.e2e.data.DataTestSupport.accountNamed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupScenarioTest {
    private val ctx = DataTestSupport.context
    private val c = DataTestSupport.app.container
    private val day = LocalDate.now().withDayOfMonth(1)
    private val pw = "backup-pass"

    private suspend fun write(dbName: String, block: suspend (BookRepository) -> Unit) {
        val db = DataTestSupport.open(dbName)
        try { block(BookRepository(db)) } finally { db.close() }
    }

    private suspend fun <T> read(dbName: String, block: suspend (BookRepository) -> T): T {
        val db = DataTestSupport.open(dbName)
        try { return block(BookRepository(db)) } finally { db.close() }
    }

    /** Two businesses with entries, payments, expenses and settings; returns the backup file. */
    private suspend fun makeBackupFile(): File {
        val first = c.registry.businesses.value.first()
        val second = c.registry.add("Tea Stall")
        c.registry.add("Never opened") // listed only, no database file
        write(first.dbName) { r ->
            val upi = r.accountNamed("Online Account 1").id
            r.saveDay(0, day, 10_000, 1_000, -5, mapOf(upi to 9_005))
            r.savePayment(0, day, 500, upi, "rent")
            r.saveExpense(0, day, null, "Plumber", r.pays(PayType.CASH to 100, PayType.UPI to 50), "")
            r.setKeepMonths(5)
        }
        write(second.dbName) { r -> r.saveDay(0, day, 222, 0, 222, emptyMap()) }

        val file = File(ctx.cacheDir, "backup.bbk")
        val uri = Uri.fromFile(file)
        ctx.contentResolver.openOutputStream(uri)!!.use { c.backup.writeBackup(it, pw) }
        assertTrue(file.length() > 0)
        assertEquals("BBK1", String(file.readBytes().copyOfRange(0, 4), Charsets.US_ASCII))
        return file
    }

    private suspend fun readFile(file: File, password: String): BackupContents =
        ctx.contentResolver.openInputStream(Uri.fromFile(file))!!.use { c.backup.readBackup(it, password) }

    private suspend fun assertCurrentStateIsModified() {
        // State after makeBackupFile + modifications in each test.
        assertEquals(listOf("My Business", "Tea Stall", "Never opened", "Added later"), c.registry.businesses.value.map { it.name })
        assertEquals(1L, read(c.registry.businesses.value.first().dbName) { it.observeMonth(YearMonth.from(day)).first().size }.toLong())
        assertEquals(999L, read(c.registry.businesses.value.first().dbName) { it.getDay(day.plusDays(1))!!.entry.business })
    }

    /** After backing up: change everything so a restore is observable. */
    private suspend fun modifyAfterBackup() {
        val first = c.registry.businesses.value.first()
        write(first.dbName) { r ->
            r.deleteDay(r.getDay(day)!!.entry.id)
            r.saveDay(0, day.plusDays(1), 999, 0, 999, emptyMap())
            r.setKeepMonths(1)
        }
        c.registry.rename(2, "Renamed")
        c.registry.rename(2, "Tea Stall")
        val added = c.registry.add("Added later")
        write(added.dbName) { r -> r.saveDay(0, day, 1, 0, 1, emptyMap()) }
    }

    @Test
    fun backupAndRestoreReplacesAllBusinessesAndData() = runBlocking {
        val file = makeBackupFile()
        modifyAfterBackup()
        val addedDb = c.registry.businesses.value.last().dbName

        val contents = readFile(file, pw)
        assertEquals(listOf("My Business", "Tea Stall", "Never opened"), contents.businessNames)
        c.backup.restore(contents)

        val list = c.registry.businesses.value
        assertEquals(listOf("My Business", "Tea Stall", "Never opened"), list.map { it.name })
        assertFalse("business added after backup must be removed", ctx.getDatabasePath(addedDb).exists())
        // Registry persisted.
        assertEquals(list, com.personal.businessbook.data.BusinessRegistry(ctx).businesses.value)

        read(list[0].dbName) { r ->
            val d = r.getDay(day)!!
            assertEquals(10_000L, d.entry.business)
            assertEquals(-5L, d.entry.cash)
            assertEquals(9_005L, d.amounts.single().amount)
            assertNull(r.getDay(day.plusDays(1)))
            assertEquals("rent", r.observePayments(YearMonth.from(day)).first().single().note)
            val e = r.observeExpenses(YearMonth.from(day)).first().single()
            assertEquals("Plumber", e.expense.name)
            assertEquals(150L, e.total)
            assertEquals(5, r.keepMonths())
        }
        read(list[1].dbName) { r -> assertEquals(222L, r.getDay(day)!!.entry.business) }
        // Never-opened business: opens empty with seeded accounts.
        read(list[2].dbName) { r ->
            assertNull(r.getDay(day))
            assertEquals(15, r.allAccounts().size)
        }
        // No temp files left behind.
        assertTrue(ctx.getDatabasePath("x").parentFile!!.listFiles()!!.none { it.name.endsWith(".restore-tmp") })

        // Opening via the container works after restore.
        c.openBusiness(list[1])
        assertEquals(222L, c.repository.getDay(day)!!.entry.business)
        c.closeBusiness()
    }

    private suspend fun assertRejected(expectedMessage: String?, block: suspend () -> Unit) {
        try {
            block()
            fail("Expected BackupException")
        } catch (e: BackupException) {
            if (expectedMessage != null) assertEquals(expectedMessage, e.message)
        }
    }

    @Test
    fun wrongPasswordCorruptedTruncatedAndForeignFilesFailWithoutTouchingData() = runBlocking {
        val file = makeBackupFile()
        modifyAfterBackup()
        val bytes = file.readBytes()

        assertRejected(BackupCrypto.WRONG_PASSWORD) { readFile(file, "wrong-pass") }

        val corrupted = bytes.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 0x01).toByte() }
        assertRejected(BackupCrypto.WRONG_PASSWORD) { c.backup.readBackup(ByteArrayInputStream(corrupted), pw) }

        val truncated = bytes.copyOfRange(0, bytes.size - 100)
        assertRejected(BackupCrypto.WRONG_PASSWORD) { c.backup.readBackup(ByteArrayInputStream(truncated), pw) }
        assertRejected(BackupCrypto.WRONG_PASSWORD) { c.backup.readBackup(ByteArrayInputStream(bytes.copyOfRange(0, 10)), pw) }
        assertRejected(BackupCrypto.WRONG_PASSWORD) { c.backup.readBackup(ByteArrayInputStream(ByteArray(0)), pw) }

        // A SQLite database / text file picked by mistake.
        val dbFile = ctx.getDatabasePath(c.registry.businesses.value.first().dbName)
        assertRejected(BackupCrypto.WRONG_PASSWORD) { c.backup.readBackup(dbFile.inputStream(), pw) }
        assertRejected(BackupCrypto.WRONG_PASSWORD) {
            c.backup.readBackup(ByteArrayInputStream("hello, this is not a backup at all".toByteArray()), pw)
        }

        assertCurrentStateIsModified()
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
        }
        return out.toByteArray()
    }

    private fun manifest(dbVersion: Int = 4, dbs: String = """{"id":1,"name":"A","db":"business_1.db"}""") =
        """{"format":1,"createdAt":1,"appVersionName":"x","dbVersion":$dbVersion,"businesses":[$dbs]}""".toByteArray()

    @Test
    fun correctlyEncryptedButInvalidContentsAreRejected() = runBlocking {
        suspend fun read(zip: ByteArray) = c.backup.readBackup(ByteArrayInputStream(BackupCrypto.encrypt(zip, pw)), pw)
        val damaged = "This backup file is damaged."

        assertRejected(damaged) { read("not a zip".toByteArray()) }
        assertRejected(damaged) { read(zipOf("db/business_1.db" to ByteArray(10))) } // no manifest
        assertRejected(damaged) { read(zipOf("manifest.json" to "{oops".toByteArray())) }
        assertRejected(damaged) { read(zipOf("manifest.json" to manifest(), "db/../../shared_prefs/x.db" to ByteArray(1))) }
        assertRejected(damaged) { read(zipOf("manifest.json" to manifest(), "db/unlisted.db" to ByteArray(1))) }
        assertRejected(damaged) { read(zipOf("manifest.json" to manifest(dbs = """{"id":1,"name":"A","db":"../evil.db"}"""))) }
        assertRejected(damaged) {
            read(zipOf("manifest.json" to manifest(dbs = """{"id":1,"name":"A","db":"a.db"},{"id":1,"name":"B","db":"b.db"}""")))
        }
        assertRejected("This backup was made by a newer version of the app. Update the app first.") {
            read(zipOf("manifest.json" to manifest(dbVersion = 99)))
        }
        // Valid but empty business list cannot be restored.
        val empty = read(zipOf("manifest.json" to manifest(dbs = "")))
        val before = c.registry.businesses.value
        assertRejected("This backup has no businesses.") { c.backup.restore(empty) }
        assertEquals(before, c.registry.businesses.value)
    }

    @Test
    fun restoredOldVersionDatabaseIsMigratedOnOpen() = runBlocking {
        // A backup whose business file is a v3 database (made by an older app) still restores and opens.
        val old = File(ctx.cacheDir, "old.db")
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(old, null).apply {
            execSQL("CREATE TABLE `account` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `isActive` INTEGER NOT NULL)")
            execSQL("CREATE TABLE `day_entry` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` INTEGER NOT NULL, `business` INTEGER NOT NULL, `expense` INTEGER NOT NULL, `cash` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
            execSQL("CREATE UNIQUE INDEX `index_day_entry_date` ON `day_entry` (`date`)")
            execSQL("CREATE TABLE `day_amount` (`entryId` INTEGER NOT NULL, `accountId` INTEGER NOT NULL, `amount` INTEGER NOT NULL, PRIMARY KEY(`entryId`, `accountId`), FOREIGN KEY(`entryId`) REFERENCES `day_entry`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`accountId`) REFERENCES `account`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )")
            execSQL("CREATE INDEX `index_day_amount_accountId` ON `day_amount` (`accountId`)")
            execSQL("INSERT INTO day_entry VALUES (1, ${day.toEpochDay()}, 4321, 0, 4321, 0)")
            version = 1
            close()
        }
        val zip = zipOf("manifest.json" to manifest(dbVersion = 1, dbs = """{"id":7,"name":"Old","db":"business_7.db"}"""), "db/business_7.db" to old.readBytes())
        val contents = c.backup.readBackup(ByteArrayInputStream(BackupCrypto.encrypt(zip, pw)), pw)
        c.backup.restore(contents)
        assertEquals(listOf("Old"), c.registry.businesses.value.map { it.name })
        read("business_7.db") { r ->
            assertEquals(4321L, r.getDay(day)!!.entry.business)
            assertEquals(9, r.allAccounts().size) // starter expense names (2->3) + 6 payment options (7->8)
        }
    }
}
