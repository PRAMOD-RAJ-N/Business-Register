package com.personal.businessbook.e2e.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.AppDatabase
import com.personal.businessbook.data.BookRepository
import com.personal.businessbook.data.PayType
import com.personal.businessbook.data.byType
import com.personal.businessbook.data.pays
import com.personal.businessbook.domain.ExpenseCalculator
import com.personal.businessbook.domain.ExpenseInput
import com.personal.businessbook.domain.PaymentCalculator
import com.personal.businessbook.domain.PaymentInput
import com.personal.businessbook.e2e.data.DataTestSupport.accountNamed
import com.personal.businessbook.e2e.data.DataTestSupport.accountsOf
import com.personal.businessbook.ui.month.buildMonthState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositoryScenarioTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: BookRepository
    private val month = YearMonth.of(2026, 11)
    private val d1 = month.atDay(3)
    private val d2 = month.atDay(4)

    @Before
    fun setUp() {
        db = DataTestSupport.open("repo_test.db")
        repo = BookRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun count(table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun freshDatabaseIsSeededWithDefaultAccountsInOrder() = runBlocking {
        assertEquals(listOf("Online Account 1", "Online Account 2", "Online Account 3"), repo.accountsOf(AccountKind.UPI).map { it.name })
        assertEquals(listOf("Party amount", "Scale coin", "Other"), repo.accountsOf(AccountKind.OTHER).map { it.name })
        assertEquals(listOf("Vegetable", "Gas", "Ration"), repo.accountsOf(AccountKind.EXPENSE).map { it.name })
        assertTrue(repo.allAccounts().all { it.isActive })
        assertEquals(listOf(0, 1, 2), repo.accountsOf(AccountKind.UPI).map { it.sortOrder })
    }

    @Test
    fun dayEntriesWithOnlineOtherAndNegativeCashMatchMonthCalculator() = runBlocking {
        val upi1 = repo.accountNamed("Online Account 1").id
        val upi2 = repo.accountNamed("Online Account 2").id
        val party = repo.accountNamed("Party amount").id

        // Day 1: Business 10000, Expense 1500 => Balance 8500 = UPI 5000 + Cash 3500. Party amount 700 separate.
        repo.saveDay(0, d1, business = 10_000, expense = 1_500, cash = 3_500, amounts = mapOf(upi1 to 3_000, upi2 to 2_000, party to 700))
        // Day 2: Business 1000, more came online than balance => cash -5.
        repo.saveDay(0, d2, business = 1_000, expense = 0, cash = -5, amounts = mapOf(upi1 to 1_005))

        val day2 = repo.getDay(d2)!!
        assertEquals(-5L, day2.entry.cash)

        val state = buildMonthState(month, repo.observeMonth(month).first(), repo.allAccounts())
        assertEquals(listOf(d2, d1), state.days.map { it.date }) // latest first
        val t = state.totals
        assertEquals(2, t.dayCount)
        assertEquals(11_000L, t.business)
        assertEquals(1_500L, t.expense)
        assertEquals(9_500L, t.balance)
        assertEquals(3_495L, t.cash) // negative cash is counted
        assertEquals(6_005L, t.upiTotal)
        assertEquals(9_500L, t.received)
        assertEquals(0L, t.difference)
        assertEquals(700L, t.otherTotal) // other types never affect the match
        assertEquals(mapOf(upi1 to 4_005L, upi2 to 2_000L), t.upiByAccount)
        assertEquals(mapOf(party to 700L), t.otherByAccount)
        assertEquals(0, t.mismatchDays)
        assertTrue(state.days.all { it.result.isMatched })

        // Another month is not included.
        assertTrue(repo.observeMonth(month.plusMonths(1)).first().isEmpty())
    }

    @Test
    fun savingSameDateAgainUpdatesTheSingleRecordAndReplacesAmounts() = runBlocking {
        val upi1 = repo.accountNamed("Online Account 1").id
        val upi2 = repo.accountNamed("Online Account 2").id
        val firstId = repo.saveDay(0, d1, 5_000, 0, 1_000, mapOf(upi1 to 2_000, upi2 to 2_000))

        // A "new" entry (id 0) for an existing date must update, not duplicate.
        val secondId = repo.saveDay(0, d1, 6_000, 500, 2_500, mapOf(upi1 to 3_000, upi2 to 0))
        assertEquals(firstId, secondId)
        assertEquals(1, count("day_entry"))
        val day = repo.getDay(d1)!!
        assertEquals(6_000L, day.entry.business)
        assertEquals(500L, day.entry.expense)
        assertEquals(2_500L, day.entry.cash)
        assertEquals(mapOf(upi1 to 3_000L), day.amounts.associate { it.accountId to it.amount }) // zero not stored

        // Editing by id.
        repo.saveDay(firstId, d1, 7_000, 0, 7_000, emptyMap())
        val edited = repo.getDay(d1)!!
        assertEquals(7_000L, edited.entry.business)
        assertTrue(edited.amounts.isEmpty())
        assertEquals(0, count("day_amount"))
    }

    @Test
    fun deletingADayRemovesItAndItsAmountsOnly() = runBlocking {
        val upi1 = repo.accountNamed("Online Account 1").id
        val id1 = repo.saveDay(0, d1, 100, 0, 50, mapOf(upi1 to 50))
        repo.saveDay(0, d2, 200, 0, 100, mapOf(upi1 to 100))
        repo.deleteDay(id1)
        assertNull(repo.getDay(d1))
        assertNotNull(repo.getDay(d2))
        assertEquals(1, count("day_entry"))
        assertEquals(1, count("day_amount"))
        // The date can be entered again afterwards.
        repo.saveDay(0, d1, 300, 0, 300, emptyMap())
        assertEquals(300L, repo.getDay(d1)!!.entry.business)
    }

    @Test
    fun paymentsCrudAndRemainingPerSource() = runBlocking {
        val upi1 = repo.accountNamed("Online Account 1").id
        val upi2 = repo.accountNamed("Online Account 2").id
        repo.saveDay(0, d1, 10_000, 0, 4_000, mapOf(upi1 to 6_000))

        repo.savePayment(0, d1, 500, null, "  milk  ")
        repo.savePayment(0, d2, 1_200, upi1, "rent")
        repo.savePayment(0, d2, 300, upi2, "")
        repo.savePayment(0, month.plusMonths(1).atDay(1), 999, null, "next month")

        var list = repo.observePayments(month).first()
        assertEquals(3, list.size)
        assertEquals(listOf(d2.toEpochDay(), d2.toEpochDay(), d1.toEpochDay()), list.map { it.date }) // newest first
        val milk = list.first { it.accountId == null }
        assertEquals("milk", milk.note)

        // Edit cash payment amount and move it to UPI 1.
        repo.savePayment(milk.id, d1, 800, upi1, "milk")
        assertEquals(800L, repo.getPayment(milk.id)!!.amount)
        assertEquals(upi1, repo.getPayment(milk.id)!!.accountId)
        // Delete UPI 2 payment.
        repo.deletePayment(list.first { it.accountId == upi2 }.id)
        list = repo.observePayments(month).first()
        assertEquals(2, list.size)

        val monthState = buildMonthState(month, repo.observeMonth(month).first(), repo.allAccounts())
        val rows = PaymentCalculator.bySource(
            upiAccountIds = repo.accountsOf(AccountKind.UPI).map { it.id },
            upiCollected = monthState.totals.upiByAccount,
            cashCollected = monthState.totals.cash,
            payments = list.map { PaymentInput(it.accountId, it.amount) },
        )
        val upi1Row = rows.first { it.accountId == upi1 }
        assertEquals(6_000L, upi1Row.collected)
        assertEquals(2_000L, upi1Row.paid)
        assertEquals(4_000L, upi1Row.remaining)
        val cashRow = rows.last()
        assertNull(cashRow.accountId)
        assertEquals(4_000L, cashRow.collected)
        assertEquals(0L, cashRow.paid)
        assertEquals(8_000L, PaymentCalculator.total(rows).remaining)
    }

    @Test
    fun expensesWithSplitPaymentsAndOneOffNames() = runBlocking {
        val veg = repo.accountNamed("Vegetable").id
        val gas = repo.accountNamed("Gas").id

        repo.saveExpense(0, d1, veg, "ignored for heads", repo.pays(PayType.CASH to 200, PayType.UPI to 100), "  weekly ")
        repo.saveExpense(0, d2, gas, "", repo.pays(PayType.CARD to 900), "")
        repo.saveExpense(0, d2, null, "  Plumber  ", repo.pays(PayType.OTHER to 350), "")
        repo.saveExpense(0, d1, veg, "", repo.pays(PayType.CASH to 50, PayType.UPI to 25, PayType.CARD to 15, PayType.OTHER to 10), "")

        val list = repo.observeExpenses(month).first()
        assertEquals(4, list.size)
        assertEquals(list.sortedWith(compareBy({ it.expense.date }, { it.expense.id })), list) // oldest first
        val first = list.first()
        assertEquals("", first.expense.name) // name only kept for one-off expenses
        assertEquals("weekly", first.expense.note)
        assertEquals(mapOf(PayType.CASH to 200L, PayType.UPI to 100L), repo.byType(first))
        assertEquals(300L, first.total)
        val plumber = list.first { it.expense.headId == null }.expense
        assertEquals("Plumber", plumber.name)
        assertEquals(100L, list.last { it.expense.headId == veg }.total)

        var totals = ExpenseCalculator.totals(list.map { ExpenseInput(it.expense.headId, it.total) })
        assertEquals(mapOf(veg to 400L, gas to 900L), totals.byHead)
        assertEquals(350L, totals.otherTotal)
        assertEquals(1_650L, totals.monthTotal)

        // Edit: Gas now paid part cash, part card.
        val gasExpense = list.first { it.expense.headId == gas }.expense
        repo.saveExpense(gasExpense.id, d2, gas, "", repo.pays(PayType.CASH to 400, PayType.CARD to 600), "split")
        val edited = repo.getExpense(gasExpense.id)!!
        assertEquals(mapOf(PayType.CASH to 400L, PayType.CARD to 600L), repo.byType(edited))
        assertEquals(1_000L, edited.total)

        repo.deleteExpense(plumber.id)
        assertNull(repo.getExpense(plumber.id))
        totals = ExpenseCalculator.totals(repo.observeExpenses(month).first().map { ExpenseInput(it.expense.headId, it.total) })
        assertEquals(0L, totals.otherTotal)
        assertEquals(1_400L, totals.monthTotal)
    }

    @Test
    fun accountsAddRenameReorderAndHideKeepHistory() = runBlocking {
        repo.addAccount(AccountKind.UPI, "  Shop QR ")
        repo.addAccount(AccountKind.EXPENSE, "Milk")
        val shop = repo.accountNamed("Shop QR")
        assertEquals(3, shop.sortOrder) // after the 3 seeded UPI accounts
        assertEquals(3, repo.accountNamed("Milk").sortOrder)
        assertEquals("Shop QR", repo.accountsOf(AccountKind.UPI).last().name)

        repo.saveDay(0, d1, 1_000, 0, 0, mapOf(shop.id to 1_000))

        // Rename.
        repo.updateAccount(shop.copy(name = "Counter QR"))
        assertEquals("Counter QR", repo.allAccounts().first { it.id == shop.id }.name)

        // Move up one place within UPI.
        repo.moveAccount(repo.allAccounts().first { it.id == shop.id }, -1)
        assertEquals(listOf("Online Account 1", "Online Account 2", "Counter QR", "Online Account 3"), repo.accountsOf(AccountKind.UPI).map { it.name })
        // Moving past the edge does nothing.
        repo.moveAccount(repo.accountsOf(AccountKind.UPI).first(), -1)
        assertEquals("Online Account 1", repo.accountsOf(AccountKind.UPI).first().name)
        // Other kinds are untouched by a UPI move.
        assertEquals(listOf("Party amount", "Scale coin", "Other"), repo.accountsOf(AccountKind.OTHER).map { it.name })

        // Hide (accounts are never deleted, only turned off): history keeps its amount and column.
        val hidden = repo.allAccounts().first { it.id == shop.id }.copy(isActive = false)
        repo.updateAccount(hidden)
        assertFalse(repo.allAccounts().first { it.id == shop.id }.isActive)
        assertEquals(1_000L, repo.getDay(d1)!!.amounts.single().amount)
        val state = buildMonthState(month, repo.observeMonth(month).first(), repo.allAccounts())
        assertTrue(state.upiColumns.any { it.id == shop.id }) // used this month => still shown
        assertEquals(1_000L, state.totals.upiTotal)
        // In a month where it is unused, the hidden account is not shown.
        val empty = buildMonthState(month.plusMonths(1), emptyList(), repo.allAccounts())
        assertFalse(empty.upiColumns.any { it.id == shop.id })

        // Turn it back on.
        repo.updateAccount(hidden.copy(isActive = true))
        assertTrue(repo.allAccounts().first { it.id == shop.id }.isActive)
    }

    @Test
    fun dataSurvivesClosingAndReopeningTheDatabase() = runBlocking {
        val upi1 = repo.accountNamed("Online Account 1").id
        repo.saveDay(0, d1, 900, 100, 300, mapOf(upi1 to 500))
        repo.savePayment(0, d1, 50, null, "x")
        repo.saveExpense(0, d1, null, "Tea", repo.pays(PayType.CASH to 20), "")
        repo.setKeepMonths(6)
        db.close()

        db = DataTestSupport.open("repo_test.db")
        repo = BookRepository(db)
        assertEquals(500L, repo.getDay(d1)!!.amounts.single().amount)
        assertEquals(1, repo.observePayments(month).first().size)
        assertEquals("Tea", repo.observeExpenses(month).first().single().expense.name)
        assertEquals(6, repo.keepMonths())
        assertEquals(15, repo.allAccounts().size) // not seeded twice (9 + 6 payment options)
    }
}
