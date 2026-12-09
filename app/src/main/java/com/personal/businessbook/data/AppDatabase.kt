package com.personal.businessbook.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.concurrent.Executor

/** Schema version of each business database. Backups record it so a newer backup is never restored into an older app. */
const val DB_VERSION = 7

@Database(entities = [Account::class, DayEntry::class, DayAmount::class, ExpenseItem::class, Payment::class, Expense::class, BusinessSetting::class], version = DB_VERSION, exportSchema = false)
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
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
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
            )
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
