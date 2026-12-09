package com.personal.businessbook.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Account::class, DayEntry::class, DayAmount::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun entryDao(): EntryDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "business_book.db")
                .addCallback(SeedDefaults)
                .build()
    }

    /** Starter accounts on first install. All can be renamed or turned off in Settings. */
    private object SeedDefaults : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            val defaults = listOf(
                "UPI" to "UPI Account 1",
                "UPI" to "UPI Account 2",
                "UPI" to "UPI Account 3",
                "OTHER" to "Party amount",
                "OTHER" to "Scale coin",
                "OTHER" to "Other",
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
