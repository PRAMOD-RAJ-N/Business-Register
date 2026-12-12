package com.personal.businessbook.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.concurrent.Executor

/** Schema version of each business database. Backups record it so a newer backup is never restored into an older app. */
const val DB_VERSION = 10

@Database(entities = [Account::class, DayEntry::class, DayAmount::class, DayOtherSource::class, ExpenseItem::class, Payment::class, Expense::class, ExpensePay::class, BusinessSetting::class], version = DB_VERSION, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun entryDao(): EntryDao
    abstract fun paymentDao(): PaymentDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun businessSettingDao(): BusinessSettingDao
    abstract fun retentionDao(): RetentionDao

    companion object {
        /** Opens one business's database file ([dbName] from the business registry). */
        fun build(context: Context, dbName: String, executor: Executor? = null): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(SeedDefaults)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                .apply { if (executor != null) setQueryExecutor(executor).setTransactionExecutor(executor) }
                .build()
    }

    /** Starter accounts on first install. All can be renamed or turned off in Settings. */
    private object SeedDefaults : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            val defaults = listOf(
                "UPI" to "Online Account 1",
                "UPI" to "Online Account 2",
                "UPI" to "Online Account 3",
                "OTHER" to "Party amount",
                "OTHER" to "Scale coin",
                "OTHER" to "Other",
                "EXPENSE" to "Vegetable",
                "EXPENSE" to "Gas",
                "EXPENSE" to "Ration",
            ) + DEFAULT_PAY_METHODS.map { "PAYMETHOD" to it }
            val order = mutableMapOf<String, Int>()
            defaults.forEach { (kind, name) ->
                val sort = order.getOrDefault(kind, 0).also { order[kind] = it + 1 }
                db.execSQL(
                    "INSERT INTO account (kind, name, sortOrder, isActive) VALUES (?, ?, ?, 1)",
                    arrayOf(kind, name, sort),
                )
            }
        }
    }
}

/** v2 adds the Payments table. Existing daily entries are untouched. */
private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `payment` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`date` INTEGER NOT NULL, `amount` INTEGER NOT NULL, `accountId` INTEGER, " +
                "`note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`accountId`) REFERENCES `account`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_payment_date` ON `payment` (`date`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_payment_accountId` ON `payment` (`accountId`)")
    }
}

/** v3 adds the Expense Register table and three starter expense names. Existing data is untouched. */
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `expense` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`date` INTEGER NOT NULL, `headId` INTEGER, `name` TEXT NOT NULL, " +
                "`payCash` INTEGER NOT NULL, `payUpi` INTEGER NOT NULL, `payCard` INTEGER NOT NULL, " +
                "`payOther` INTEGER NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`headId`) REFERENCES `account`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_date` ON `expense` (`date`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_headId` ON `expense` (`headId`)")
        listOf("Vegetable", "Gas", "Ration").forEachIndexed { i, name ->
            db.execSQL("INSERT INTO account (kind, name, sortOrder, isActive) VALUES ('EXPENSE', ?, ?, 1)", arrayOf(name, i))
        }
    }
}

/** v5 adds the optional expense breakdown of a day (Ration 5000, Water 125…). Existing data is untouched. */
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `expense_item` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`entryId` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, " +
                "FOREIGN KEY(`entryId`) REFERENCES `day_entry`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_item_entryId` ON `expense_item` (`entryId`)")
    }
}

/** v4 adds per-business settings (how many months to keep). Existing data is untouched. */
private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `business_setting` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))"
        )
    }
}

/** Starter payment options; all can be renamed, turned off or reordered in Settings, and more added. */
internal val DEFAULT_PAY_METHODS = listOf("Cash", "UPI", "Online transfer", "Card", "Cheque", "Other")

/**
 * v8: payment options become configurable (PAYMETHOD accounts) instead of fixed columns.
 * - Creates the starter options; ones unticked in the old "Expense payment types" setting start turned off.
 * - Moves each expense's Cash/UPI/Card/Cheque/Other amounts into expense_pay rows (nothing is lost).
 * - Payments get an optional "Paid by" option; existing expense details become Cash.
 */
private val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. Payment options, honouring the old ticked set (missing setting = all ticked; new "Online transfer" on).
        val ticked: Set<String>? = db.query("SELECT value FROM business_setting WHERE `key` = 'expense_pay_types'").use { c ->
            if (c.moveToFirst()) c.getString(0).split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet().ifEmpty { null } else null
        }
        val oldCode = mapOf("Cash" to "CASH", "UPI" to "UPI", "Card" to "CARD", "Cheque" to "CHEQUE", "Other" to "OTHER")
        DEFAULT_PAY_METHODS.forEachIndexed { i, name ->
            val code = oldCode[name]
            val active = ticked == null || code == null || code in ticked
            db.execSQL(
                "INSERT INTO account (kind, name, sortOrder, isActive) VALUES ('PAYMETHOD', ?, ?, ?)",
                arrayOf<Any>(name, i, if (active) 1 else 0),
            )
        }
        db.execSQL("DELETE FROM business_setting WHERE `key` = 'expense_pay_types'")
        fun methodId(name: String): Long = db.query(
            "SELECT id FROM account WHERE kind = 'PAYMETHOD' AND name = ? ORDER BY id DESC LIMIT 1", arrayOf<Any>(name),
        ).use { c -> c.moveToFirst(); c.getLong(0) }

        // 2. Copy each old fixed-column amount aside (plain temp table: no foreign keys to trip over).
        db.execSQL("CREATE TEMP TABLE pay_stage (expenseId INTEGER NOT NULL, methodId INTEGER NOT NULL, amount INTEGER NOT NULL)")
        listOf("payCash" to "Cash", "payUpi" to "UPI", "payCard" to "Card", "payCheque" to "Cheque", "payOther" to "Other").forEach { (col, name) ->
            db.execSQL(
                "INSERT INTO pay_stage (expenseId, methodId, amount) SELECT id, ?, `$col` FROM expense WHERE `$col` != 0",
                arrayOf<Any>(methodId(name)),
            )
        }

        // 3. Rebuild expense without the fixed columns (same ids).
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `expense_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` INTEGER NOT NULL, " +
                "`headId` INTEGER, `name` TEXT NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`headId`) REFERENCES `account`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )"
        )
        db.execSQL("INSERT INTO expense_new (id, date, headId, name, note, createdAt) SELECT id, date, headId, name, note, createdAt FROM expense")
        db.execSQL("DROP TABLE expense")
        db.execSQL("ALTER TABLE expense_new RENAME TO expense")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_date` ON `expense` (`date`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_headId` ON `expense` (`headId`)")

        // 3b. The split per payment option.
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `expense_pay` (`expenseId` INTEGER NOT NULL, `methodId` INTEGER NOT NULL, `amount` INTEGER NOT NULL, " +
                "PRIMARY KEY(`expenseId`, `methodId`), " +
                "FOREIGN KEY(`expenseId`) REFERENCES `expense`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`methodId`) REFERENCES `account`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_pay_methodId` ON `expense_pay` (`methodId`)")
        db.execSQL("INSERT INTO expense_pay (expenseId, methodId, amount) SELECT expenseId, methodId, amount FROM pay_stage")
        db.execSQL("DROP TABLE pay_stage")

        // 4. Optional "Paid by" on payments; existing expense details were cash.
        db.execSQL("ALTER TABLE `payment` ADD COLUMN `payMethodId` INTEGER")
        db.execSQL("ALTER TABLE `expense_item` ADD COLUMN `methodId` INTEGER")
        db.execSQL("UPDATE expense_item SET methodId = ?", arrayOf<Any>(methodId("Cash")))
    }
}

/** v7 adds the "Advance" tick on expense details. Existing details are not advances. */
private val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `expense_item` ADD COLUMN `isAdvance` INTEGER NOT NULL DEFAULT 0")
    }
}

/** v6 adds the Cheque amount to Expense Register entries. Existing expenses get 0. */
private val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `expense` ADD COLUMN `payCheque` INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * v9: a "checked" tick per day (Month tab), and the source (UPI account or Cash) of each Party amount /
 * Scale coin… amount. Existing days start unticked; existing other amounts have no source = Cash.
 */
private val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `day_entry` ADD COLUMN `checked` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `day_other_source` (`entryId` INTEGER NOT NULL, `accountId` INTEGER NOT NULL, " +
                "`sourceId` INTEGER NOT NULL, `amount` INTEGER NOT NULL, PRIMARY KEY(`entryId`, `accountId`, `sourceId`), " +
                "FOREIGN KEY(`entryId`) REFERENCES `day_entry`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

/** v10: an expense's UPI part remembers the online account it was paid from (for the Payments tab). */
private val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `expense_pay` ADD COLUMN `sourceId` INTEGER")
    }
}
