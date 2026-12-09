package com.personal.businessbook.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** UPI accounts count toward the Balance match; OTHER types (Party amount, Scale coin…) are separate. */
enum class AccountKind { UPI, OTHER }

/** A configurable UPI account or other payment type. Never deleted, only turned off. */
@Entity(tableName = "account")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: AccountKind,
    val name: String,
    val sortOrder: Int,
    val isActive: Boolean = true,
)

/** One record per date. Amounts in whole rupees. [date] is LocalDate.toEpochDay(). */
@Entity(tableName = "day_entry", indices = [Index(value = ["date"], unique = true)])
data class DayEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val business: Long,
    val expense: Long,
    val cash: Long,
    val updatedAt: Long,
)

/** Amount for one account on one day. Missing row = 0. */
@Entity(
    tableName = "day_amount",
    primaryKeys = ["entryId", "accountId"],
    foreignKeys = [
        ForeignKey(
            entity = DayEntry::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
        ),
    ],
    indices = [Index("accountId")],
)
data class DayAmount(
    val entryId: Long,
    val accountId: Long,
    val amount: Long,
)

data class DayWithAmounts(
    @Embedded val entry: DayEntry,
    @Relation(parentColumn = "id", entityColumn = "entryId")
    val amounts: List<DayAmount>,
)

/**
 * Money paid out from a UPI account or Cash. Kept separate from daily entries.
 * [accountId] null = paid from Cash. [date] is LocalDate.toEpochDay().
 */
@Entity(
    tableName = "payment",
    foreignKeys = [
        ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["accountId"]),
    ],
    indices = [Index("date"), Index("accountId")],
)
data class Payment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val amount: Long,
    val accountId: Long?,
    val note: String,
    val createdAt: Long,
)
