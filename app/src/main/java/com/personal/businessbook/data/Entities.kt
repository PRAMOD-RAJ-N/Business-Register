package com.personal.businessbook.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * UPI accounts count toward the Balance match; OTHER types (Party amount, Scale coin…) are separate.
 * EXPENSE = monthly expense names for the Expense Register (Vegetable, Gas, Ration…).
 */
enum class AccountKind { UPI, OTHER, EXPENSE }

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

/** How an Expense Register payment was made. Stored by name. */
enum class PayType(val label: String) { CASH("Cash"), UPI("UPI"), CARD("Card"), OTHER("Other") }

/**
 * Expense Register entry, independent of daily entries and payments.
 * [headId] = the monthly expense name (an EXPENSE account); null = one-off "Other expense" with its own [name].
 */
@Entity(
    tableName = "expense",
    foreignKeys = [
        ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["headId"]),
    ],
    indices = [Index("date"), Index("headId")],
)
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val headId: Long?,
    /** Only used when [headId] is null. */
    val name: String,
    /** Amount paid by each payment type; a payment can be split (e.g. part Cash, part UPI). */
    val payCash: Long,
    val payUpi: Long,
    val payCard: Long,
    val payOther: Long,
    val note: String,
    val createdAt: Long,
)

/** Amount per payment type, only the non-zero ones, in PayType order. */
fun Expense.split(): Map<PayType, Long> = linkedMapOf(
    PayType.CASH to payCash, PayType.UPI to payUpi, PayType.CARD to payCard, PayType.OTHER to payOther,
).filterValues { it != 0L }

/** Total of the expense across all payment types. */
fun Expense.total(): Long = payCash + payUpi + payCard + payOther

/** Small per-business key/value settings (e.g. how many months to keep). Travels with backups. */
@Entity(tableName = "business_setting")
data class BusinessSetting(
    @PrimaryKey val key: String,
    val value: String,
)
