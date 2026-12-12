package com.personal.businessbook.e2e.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.BookRepository
import com.personal.businessbook.data.DB_VERSION
import com.personal.businessbook.data.DetailLine
import com.personal.businessbook.data.PayType
import com.personal.businessbook.data.byType
import com.personal.businessbook.data.payId
import com.personal.businessbook.data.pays
import com.personal.businessbook.e2e.data.DataTestSupport.accountsOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/**
 * Builds old-version database files by hand (schema taken from the generated createAllTables of
 * that era = current tables minus the ones each migration adds) and opens them with the app's
 * [com.personal.businessbook.data.AppDatabase.build]. Room validates the migrated schema against
 * the entities on open, so a successful open + query proves the migration result is exact.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {
    private val day = LocalDate.of(2026, 11, 20)

    private val v1Tables = listOf(
        "CREATE TABLE IF NOT EXISTS `account` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `isActive` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `day_entry` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` INTEGER NOT NULL, `business` INTEGER NOT NULL, `expense` INTEGER NOT NULL, `cash` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_day_entry_date` ON `day_entry` (`date`)",
        "CREATE TABLE IF NOT EXISTS `day_amount` (`entryId` INTEGER NOT NULL, `accountId` INTEGER NOT NULL, `amount` INTEGER NOT NULL, PRIMARY KEY(`entryId`, `accountId`), FOREIGN KEY(`entryId`) REFERENCES `day_entry`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`accountId`) REFERENCES `account`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        "CREATE INDEX IF NOT EXISTS `index_day_amount_accountId` ON `day_amount` (`accountId`)",
    )
    private val v2Tables = listOf(
        "CREATE TABLE IF NOT EXISTS `payment` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` INTEGER NOT NULL, `amount` INTEGER NOT NULL, `accountId` INTEGER, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`accountId`) REFERENCES `account`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        "CREATE INDEX IF NOT EXISTS `index_payment_date` ON `payment` (`date`)",
        "CREATE INDEX IF NOT EXISTS `index_payment_accountId` ON `payment` (`accountId`)",
    )
    private val v3Tables = listOf(
        "CREATE TABLE IF NOT EXISTS `expense` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` INTEGER NOT NULL, `headId` INTEGER, `name` TEXT NOT NULL, `payCash` INTEGER NOT NULL, `payUpi` INTEGER NOT NULL, `payCard` INTEGER NOT NULL, `payOther` INTEGER NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`headId`) REFERENCES `account`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        "CREATE INDEX IF NOT EXISTS `index_expense_date` ON `expense` (`date`)",
        "CREATE INDEX IF NOT EXISTS `index_expense_headId` ON `expense` (`headId`)",
    )

    private val v5Tables = listOf(
        "CREATE TABLE IF NOT EXISTS `expense_item` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `entryId` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, FOREIGN KEY(`entryId`) REFERENCES `day_entry`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_expense_item_entryId` ON `expense_item` (`entryId`)",
    )

    /** Writes an old-version database with one UPI account, one other type, one day and (when present) a payment / expense. */
    private fun createOldDb(name: String, version: Int) {
        val file = DataTestSupport.context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            (v1Tables + (if (version >= 2) v2Tables else emptyList()) + (if (version >= 3) v3Tables else emptyList()) +
                (if (version >= 4) listOf("CREATE TABLE IF NOT EXISTS `business_setting` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))") else emptyList()) +
                (if (version >= 5) v5Tables else emptyList()) +
                (if (version >= 6) listOf("ALTER TABLE `expense` ADD COLUMN `payCheque` INTEGER NOT NULL DEFAULT 0") else emptyList()) +
                (if (version >= 7) listOf("ALTER TABLE `expense_item` ADD COLUMN `isAdvance` INTEGER NOT NULL DEFAULT 0") else emptyList()))
                .forEach(db::execSQL)
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'old-version-$version')")
            db.execSQL("INSERT INTO account (id, kind, name, sortOrder, isActive) VALUES (1, 'UPI', 'GPay Ravi', 0, 1)")
            db.execSQL("INSERT INTO account (id, kind, name, sortOrder, isActive) VALUES (2, 'UPI', 'Old PhonePe', 1, 0)")
            db.execSQL("INSERT INTO account (id, kind, name, sortOrder, isActive) VALUES (3, 'OTHER', 'Party amount', 0, 1)")
            if (version >= 3) {
                db.execSQL("INSERT INTO account (id, kind, name, sortOrder, isActive) VALUES (4, 'EXPENSE', 'Milk', 0, 1)")
            }
            db.execSQL(
                "INSERT INTO day_entry (id, date, business, expense, cash, updatedAt) VALUES (1, ?, 12000, 2000, -5, 1)",
                arrayOf(day.toEpochDay()),
            )
            db.execSQL("INSERT INTO day_amount (entryId, accountId, amount) VALUES (1, 1, 7000)")
            db.execSQL("INSERT INTO day_amount (entryId, accountId, amount) VALUES (1, 2, 3005)")
            db.execSQL("INSERT INTO day_amount (entryId, accountId, amount) VALUES (1, 3, 450)")
            if (version >= 2) {
                db.execSQL("INSERT INTO payment (date, amount, accountId, note, createdAt) VALUES (?, 1500, 1, 'supplier', 1)", arrayOf(day.toEpochDay()))
            }
            if (version >= 3) {
                db.execSQL(
                    "INSERT INTO expense (date, headId, name, payCash, payUpi, payCard, payOther, note, createdAt) VALUES (?, 4, '', 60, 40, 0, 0, '', 1)",
                    arrayOf(day.toEpochDay()),
                )
            }
            if (version >= 5) db.execSQL("INSERT INTO expense_item (entryId, name, amount, sortOrder) VALUES (1, 'Old milk', 30, 0)")
            db.version = version
        } finally {
            db.close()
        }
    }

    private fun openAndVerifyCommon(name: String, fromVersion: Int) = runBlocking {
        val db = DataTestSupport.open(name)
        try {
            val repo = BookRepository(db)
            // Old data intact.
            val entry = repo.getDay(day)!!
            assertEquals(12_000L, entry.entry.business)
            assertEquals(2_000L, entry.entry.expense)
            assertEquals(-5L, entry.entry.cash)
            assertEquals(mapOf(1L to 7_000L, 2L to 3_005L, 3L to 450L), entry.amounts.associate { it.accountId to it.amount })
            // v9: old other amounts have no source (= Cash) and old days start unticked.
            assertTrue(entry.otherSources.isEmpty())
            assertTrue(!entry.entry.checked)
            val upi = repo.accountsOf(AccountKind.UPI)
            assertEquals(listOf("GPay Ravi", "Old PhonePe"), upi.map { it.name })
            assertEquals(listOf(true, false), upi.map { it.isActive })

            // Migrated DB is at the current version and the new tables are usable.
            assertEquals(DB_VERSION, db.openHelper.readableDatabase.version)
            val month = YearMonth.from(day)
            repo.savePayment(0, day, 10, null, "after migration")
            repo.saveExpense(0, day, null, "Tea", repo.pays(PayType.CASH to 15), "")
            assertEquals(2, repo.keepMonths()) // no setting yet => default
            repo.setKeepMonths(3)
            assertEquals(3, repo.keepMonths())
            // Expense names: v1/v2 get the three starter names from 2->3; v3 keeps its own.
            val expenseNames = repo.accountsOf(AccountKind.EXPENSE).map { it.name }
            if (fromVersion < 3) assertEquals(listOf("Vegetable", "Gas", "Ration"), expenseNames)
            else assertEquals(listOf("Milk"), expenseNames)
            val payments = repo.observePayments(month).first()
            if (fromVersion >= 2) assertTrue(payments.any { it.note == "supplier" && it.amount == 1_500L && it.accountId == 1L })
            assertEquals(if (fromVersion >= 2) 2 else 1, payments.size)
            val expenses = repo.observeExpenses(month).first()
            assertEquals(if (fromVersion >= 3) 2 else 1, expenses.size)
            // v8: the old fixed columns became payment option rows (Cash 60 + UPI 40 kept exactly).
            if (fromVersion >= 3) assertEquals(mapOf(PayType.CASH to 60L, PayType.UPI to 40L), repo.byType(expenses.first { it.expense.headId == 4L }))
            val options = repo.accountsOf(AccountKind.PAYMETHOD)
            assertEquals(listOf("Cash", "UPI", "Online transfer", "Card", "Cheque", "Other"), options.map { it.name })
            assertTrue("no old setting => all on", options.all { it.isActive })
            repo.saveExpense(0, day, null, "Rent", repo.pays(PayType.CHEQUE to 5_000, PayType.CASH to 10, PayType.ONLINE to 1), "")
            val rent = repo.observeExpenses(month).first().first { it.expense.name == "Rent" }
            assertEquals(mapOf(PayType.CASH to 10L, PayType.ONLINE to 1L, PayType.CHEQUE to 5_000L), repo.byType(rent))
            assertEquals(5_011L, rent.total)
            // Payments: old ones have no "Paid by"; a new one can have it.
            if (fromVersion >= 2) assertNull(payments.first { it.note == "supplier" }.payMethodId)
            repo.savePayment(0, day, 20, 1L, "by cheque", repo.payId(PayType.CHEQUE))
            assertEquals(repo.payId(PayType.CHEQUE), repo.observePayments(month).first().first { it.note == "by cheque" }.payMethodId)
            // Old expense details became Cash.
            if (fromVersion >= 5) assertEquals(repo.payId(PayType.CASH), repo.getDay(day)!!.expenseItems.single { it.name == "Old milk" }.methodId)
            // New data can also be written into old-era tables, including amounts for old accounts.
            repo.saveDay(0, day.plusDays(1), 100, 0, 0, mapOf(1L to 100L))
            assertEquals(2, repo.observeMonth(month).first().size)
            // v5: old days have no expense details; details can be added and are replaced on re-save.
            if (fromVersion < 5) assertTrue(entry.expenseItems.isEmpty()) else assertEquals(listOf("Old milk"), entry.expenseItems.map { it.name })
            repo.saveDay(entry.entry.id, day, 12_000, 2_000, -5, mapOf(1L to 7_000L), listOf(DetailLine("Ration", 1_875L), DetailLine("Water", 125L, isAdvance = true)))
            assertEquals(listOf("Ration" to 1_875L, "Water" to 125L), repo.getDay(day)!!.expenseItems.sortedBy { it.sortOrder }.map { it.name to it.amount })
            // v7: the Advance tick is saved per detail.
            assertEquals(listOf(false, true), repo.getDay(day)!!.expenseItems.sortedBy { it.sortOrder }.map { it.isAdvance })
        } finally {
            db.close()
        }
        // A second open (no migration this time) passes Room's identity check.
        val again = DataTestSupport.open(name)
        try {
            runBlocking { assertEquals(3, BookRepository(again).keepMonths()) }
        } finally {
            again.close()
        }
    }

    @Test
    fun migrateFrom1To4() {
        createOldDb("v1.db", 1)
        openAndVerifyCommon("v1.db", 1)
    }

    @Test
    fun migrateFrom2To4() {
        createOldDb("v2.db", 2)
        openAndVerifyCommon("v2.db", 2)
    }

    @Test
    fun migrateFrom4To5() {
        createOldDb("v4.db", 4)
        openAndVerifyCommon("v4.db", 4)
    }

    @Test
    fun migrateFrom5To6() {
        createOldDb("v5.db", 5)
        openAndVerifyCommon("v5.db", 5)
    }

    @Test
    fun migrateFrom6To7KeepsOldDetailsAsNotAdvance() = runBlocking {
        createOldDb("v6.db", 6)
        val db = DataTestSupport.open("v6.db")
        try {
            db.openHelper.readableDatabase.query("SELECT amount, isAdvance FROM expense_item WHERE name = 'Old milk'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(30L, c.getLong(0))
                assertEquals(0, c.getInt(1))
            }
        } finally {
            db.close()
        }
        openAndVerifyCommon("v6.db", 6)
    }

    @Test
    fun migrateFrom7To8() {
        createOldDb("v7.db", 7)
        openAndVerifyCommon("v7.db", 7)
    }

    @Test
    fun migrateFrom7To8HonoursTickedPayTypesAndMovesEveryColumn() = runBlocking {
        createOldDb("v7b.db", 7)
        val raw = android.database.sqlite.SQLiteDatabase.openDatabase(
            DataTestSupport.context.getDatabasePath("v7b.db").path, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE,
        )
        raw.execSQL("INSERT INTO business_setting (`key`, value) VALUES ('expense_pay_types', 'CASH,CHEQUE')")
        raw.execSQL(
            "INSERT INTO expense (date, headId, name, payCash, payUpi, payCard, payCheque, payOther, note, createdAt) " +
                "VALUES (?, NULL, 'All five', 1, 2, 3, 4, 5, 'n', 1)",
            arrayOf(day.toEpochDay()),
        )
        raw.close()
        val db = DataTestSupport.open("v7b.db")
        try {
            val repo = BookRepository(db)
            val options = repo.accountsOf(AccountKind.PAYMETHOD).associate { it.name to it.isActive }
            assertEquals(
                mapOf("Cash" to true, "UPI" to false, "Online transfer" to true, "Card" to false, "Cheque" to true, "Other" to false),
                options,
            )
            val all = repo.observeExpenses(YearMonth.from(day)).first().first { it.expense.name == "All five" }
            assertEquals(
                mapOf(PayType.CASH to 1L, PayType.UPI to 2L, PayType.CARD to 3L, PayType.CHEQUE to 4L, PayType.OTHER to 5L),
                repo.byType(all),
            )
            assertEquals("n", all.expense.note)
            // The old setting is gone; deleting an expense removes its split rows too.
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM business_setting WHERE `key` = 'expense_pay_types'").use { c ->
                c.moveToFirst(); assertEquals(0, c.getInt(0))
            }
            repo.deleteExpense(all.expense.id)
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM expense_pay WHERE expenseId = ${all.expense.id}").use { c ->
                c.moveToFirst(); assertEquals(0, c.getInt(0))
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun migrateFrom3To4() {
        createOldDb("v3.db", 3)
        openAndVerifyCommon("v3.db", 3)
    }

    @Test
    fun migrateFrom1KeepsUserCreatedExpenseNamesSeparate() = runBlocking {
        createOldDb("v1b.db", 1)
        val db = DataTestSupport.open("v1b.db")
        try {
            // Starter names are added in order 0,1,2 and no default UPI/OTHER seeding happens on upgrade.
            val repo = BookRepository(db)
            assertEquals(listOf(0, 1, 2), repo.accountsOf(AccountKind.EXPENSE).map { it.sortOrder })
            assertEquals(12, repo.allAccounts().size) // 3 old + 3 expense names + 6 payment options
            repo.addAccount(AccountKind.EXPENSE, "Rent")
            assertEquals(3, repo.accountsOf(AccountKind.EXPENSE).last().sortOrder)
        } finally {
            db.close()
        }
    }
}
