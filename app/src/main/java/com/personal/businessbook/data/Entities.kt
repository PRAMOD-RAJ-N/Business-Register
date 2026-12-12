package com.personal.businessbook.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * UPI accounts count toward the Balance match; OTHER types (Party amount, Scale coin…) are separate.
 * EXPENSE = monthly expense names for the Expense Register (Vegetable, Gas, Ration…).
 * PAYMETHOD = payment options for expenses and payments (Cash, UPI, Online transfer, Card, Cheque, Other, or the user's own).
 */
enum class AccountKind { UPI, OTHER, EXPENSE, PAYMETHOD }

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
    /** Ticked in the Month tab after the owner has checked this day (kept when the day is edited). */
    @ColumnInfo(defaultValue = "0") val checked: Boolean = false,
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

/**
 * For OTHER types (Party amount, Scale coin…): the part of a day's amount that came through a UPI account
 * ([sourceId]). Whatever is not covered by these rows came as Cash, so an amount with no rows is all Cash.
 * Added to that source in the Payments tab, never to the daily match.
 * E.g. Party amount 15000 = 5000 UPI1 + 5000 UPI2 (rows) + 5000 Cash (the rest).
 */
@Entity(
    tableName = "day_other_source",
    primaryKeys = ["entryId", "accountId", "sourceId"],
    foreignKeys = [
        ForeignKey(
            entity = DayEntry::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DayOtherSource(
    val entryId: Long,
    /** The OTHER type (Party amount…). */
    val accountId: Long,
    /** The UPI account this part came through. */
    val sourceId: Long,
    val amount: Long,
)

data class DayWithAmounts(
    @Embedded val entry: DayEntry,
    @Relation(parentColumn = "id", entityColumn = "entryId")
    val amounts: List<DayAmount>,
    /** Optional breakdown of the day's expenses (Ration 5000, Water 125…). Empty = not added. */
    @Relation(parentColumn = "id", entityColumn = "entryId")
    val expenseItems: List<ExpenseItem> = emptyList(),
    /** UPI parts of the day's other payments; the rest of each came as Cash. */
    @Relation(parentColumn = "id", entityColumn = "entryId")
    val otherSources: List<DayOtherSource> = emptyList(),
) {
    /** Other type id -> (UPI account id or null = Cash) -> amount. Every other amount is fully covered. */
    fun otherSplit(): Map<Long, Map<Long?, Long>> = amounts.associate { a ->
        val parts: Map<Long?, Long> = otherSources.filter { it.accountId == a.accountId }.associate { it.sourceId to it.amount }
        val cash = a.amount - parts.values.sum()
        a.accountId to (if (cash != 0L) parts + (null to cash) else parts)
    }
}

/** One line of a day's expense breakdown. When a day has lines, its expense total is their sum. */
@Entity(
    tableName = "expense_item",
    foreignKeys = [
        ForeignKey(
            entity = DayEntry::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("entryId")],
)
data class ExpenseItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val name: String,
    val amount: Long,
    val sortOrder: Int,
    /** Paid as an advance; highlighted in the Day-wise report. */
    @ColumnInfo(defaultValue = "0") val isAdvance: Boolean = false,
    /** Payment option (a PAYMETHOD account) used for this detail; Cash by default. */
    val methodId: Long? = null,
)

/** One expense detail as typed on the entry screen. */
data class DetailLine(val name: String, val amount: Long, val isAdvance: Boolean = false, val methodId: Long? = null)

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
    /** Optional "Paid by" payment option (a PAYMETHOD account): Cheque, Online transfer… null = not given. */
    val payMethodId: Long? = null,
)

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
    val note: String,
    val createdAt: Long,
)

/** Amount paid with one payment option for one Expense Register entry (a payment can be split). */
@Entity(
    tableName = "expense_pay",
    primaryKeys = ["expenseId", "methodId"],
    foreignKeys = [
        ForeignKey(entity = Expense::class, parentColumns = ["id"], childColumns = ["expenseId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["methodId"]),
    ],
    indices = [Index("methodId")],
)
data class ExpensePay(
    val expenseId: Long,
    val methodId: Long,
    val amount: Long,
    /**
     * The online account (a UPI account) this part was paid from, for any payment option except Cash (UPI, Card,
     * Online transfer…); it is taken from that account in the Payments tab. null = not linked (Cash, or older expenses).
     */
    val sourceId: Long? = null,
)

data class ExpenseWithPays(
    @Embedded val expense: Expense,
    @Relation(parentColumn = "id", entityColumn = "expenseId")
    val pays: List<ExpensePay>,
) {
    /** Amount per payment option id (non-zero only). */
    val split: Map<Long, Long> get() = pays.filter { it.amount != 0L }.associate { it.methodId to it.amount }

    /** Online account each payment option was paid from (only linked ones). */
    val sources: Map<Long, Long> get() = pays.mapNotNull { p -> p.sourceId?.let { p.methodId to it } }.toMap()

    /** Total of the expense across all payment options. */
    val total: Long get() = pays.sumOf { it.amount }
}

/** Small per-business key/value settings (e.g. how many months to keep). Travels with backups. */
@Entity(tableName = "business_setting")
data class BusinessSetting(
    @PrimaryKey val key: String,
    val value: String,
)
