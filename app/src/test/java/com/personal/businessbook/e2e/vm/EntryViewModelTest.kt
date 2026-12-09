package com.personal.businessbook.e2e.vm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.domain.Calculator
import com.personal.businessbook.ui.entry.EntryUiState
import com.personal.businessbook.ui.entry.EntryViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EntryViewModelTest : VmTestBase() {

    private val today: LocalDate get() = LocalDate.now()
    /** 8th and 9th of the previous month: always inside the default 2-month window and never in the future. */
    private val d8: LocalDate get() = YearMonth.now().minusMonths(1).atDay(8)
    private val d9: LocalDate get() = YearMonth.now().minusMonths(1).atDay(9)

    private fun open(date: LocalDate? = null): EntryViewModel {
        val v = vm(EntryViewModel::class) {
            EntryViewModel(c, if (date == null) saved() else saved("date" to date.toEpochDay()))
        }
        v.state.await(what = "entry loaded") { !it.loading }
        return v
    }

    private fun EntryViewModel.awaitState(what: String, pred: (EntryUiState) -> Boolean) = state.await(what = what, pred = pred)

    private fun EntryViewModel.saveAndWait() {
        save()
        awaitState("saved") { it.finished }
    }

    private val upi get() = accounts(AccountKind.UPI)
    private val other get() = accounts(AccountKind.OTHER)

    /** Opens [date], types business/expense/UPI1/cash (null = leave cash auto) and saves. */
    private fun saveDay(date: LocalDate, business: String, expense: String, upi1: String, cash: String? = null) {
        val v = open(date)
        assertEquals(date, v.state.value.date)
        v.onBusiness(business)
        v.onExpense(expense)
        v.onAmount(upi[0].id, upi1)
        if (cash != null) v.onCash(cash)
        v.saveAndWait()
    }

    @Test
    fun newEntryOpensBlankForToday() {
        val s = open().state.value
        assertEquals(today, s.date)
        assertFalse(s.isExisting)
        assertEquals("", s.business)
        assertEquals("", s.expense)
        assertEquals("", s.cash)
        assertFalse(s.cashEdited)
        assertTrue(s.amounts.isEmpty())
        assertEquals(listOf("Online Account 1", "Online Account 2", "Online Account 3"), s.upiAccounts.map { it.name })
        assertEquals(listOf("Party amount", "Scale coin", "Other"), s.otherAccounts.map { it.name })
        assertTrue(s.result.isMatched)
    }

    @Test
    fun balanceOnlineTotalAndAutoCash() {
        val v = open()
        v.onBusiness("10000")
        v.onExpense("1500")
        v.onAmount(upi[0].id, "3000")
        v.onAmount(upi[1].id, "1200")
        val s = v.state.value
        assertEquals(8500, s.result.balance)
        assertEquals(4200, s.upiTotal)
        assertEquals(4300, s.expectedCash)
        assertEquals("4300", s.cash)
        assertFalse(s.cashEdited)
        assertEquals(8500, s.result.received)
        assertEquals(0, s.result.difference)
        assertTrue(s.result.isMatched)
        assertEquals(Calculator.day(s.input()), s.result)
    }

    @Test
    fun cashStaysAutoUntilUserEditsThenKeepsUserValue() {
        val v = open()
        v.onBusiness("1000")
        assertEquals("1000", v.state.value.cash)
        v.onAmount(upi[0].id, "300")
        assertEquals("700", v.state.value.cash)
        v.onExpense("100")
        assertEquals("600", v.state.value.cash)

        v.onCash("550")
        assertTrue(v.state.value.cashEdited)
        // Other fields change; Cash keeps what the user typed.
        v.onBusiness("2000")
        v.onAmount(upi[1].id, "50")
        val s = v.state.value
        assertEquals("550", s.cash)
        assertEquals(1900, s.result.balance)
        assertEquals(1550, s.expectedCash)
        assertEquals(-1000, s.result.difference)

        v.useAutoCash()
        assertFalse(v.state.value.cashEdited)
        assertEquals("1550", v.state.value.cash)
        assertTrue(v.state.value.result.isMatched)
    }

    @Test
    fun autoCashClearsWhenBalanceMinusOnlineIsZero() {
        val v = open()
        v.onBusiness("500")
        v.onAmount(upi[0].id, "500")
        assertEquals("", v.state.value.cash)
        assertTrue(v.state.value.result.isMatched)
    }

    @Test
    fun negativeCashIsAllowedAndMatched() {
        val v = open()
        v.onBusiness("100")
        v.onAmount(upi[0].id, "105")
        var s = v.state.value
        assertEquals("-5", s.cash)
        assertEquals(-5, s.expectedCash)
        assertTrue(s.result.isMatched)
        assertFalse("negative cash must not block saving", s.hasNegativeAmount)

        // Typed negative cash is allowed too.
        v.onCash("-5")
        s = v.state.value
        assertTrue(s.cashEdited)
        assertTrue(s.result.isMatched)
        assertFalse(s.hasNegativeAmount)

        v.saveAndWait()
        val saved = runBlocking { c.repository.getDay(today) }!!
        assertEquals(-5, saved.entry.cash)
    }

    @Test
    fun shortAndExcessDifferenceSign() {
        val v = open()
        v.onBusiness("1000")
        v.onAmount(upi[0].id, "400")
        v.onCash("550") // expected 600
        assertEquals(-50, v.state.value.result.difference)
        assertFalse(v.state.value.result.isMatched)
        v.onCash("675")
        assertEquals(75, v.state.value.result.difference)
        v.onCash("600")
        assertEquals(0, v.state.value.result.difference)
    }

    @Test
    fun calculatorExpressionsInAmountFields() {
        val v = open()
        v.onBusiness("500+200-50")
        v.onExpense("20+30")
        v.onAmount(upi[0].id, "100+50")
        v.onAmount(other[0].id, "10+5")
        var s = v.state.value
        assertEquals(650, s.input().business)
        assertEquals(600, s.result.balance)
        assertEquals(150, s.upiTotal)
        assertEquals("450", s.cash)
        assertEquals(15, s.result.otherTotal)
        // Trailing operator while typing is ignored.
        v.onBusiness("500+200-")
        s = v.state.value
        assertEquals(700, s.input().business)

        v.onBusiness("500+200-50")
        v.saveAndWait()
        val saved = runBlocking { c.repository.getDay(today) }!!
        assertEquals(650, saved.entry.business)
        assertEquals(50, saved.entry.expense)
        assertEquals(450, saved.entry.cash)
        assertEquals(150L, saved.amounts.first { it.accountId == upi[0].id }.amount)
        assertEquals(15L, saved.amounts.first { it.accountId == other[0].id }.amount)
    }

    @Test
    fun otherPaymentTypesAreSeparateFromTheMatch() {
        val v = open()
        v.onBusiness("1000")
        v.onAmount(upi[0].id, "400")
        val before = v.state.value.result
        v.onAmount(other[0].id, "250")
        v.onAmount(other[1].id, "30")
        v.onAmount(other[2].id, "20")
        val s = v.state.value
        assertEquals(300, s.result.otherTotal)
        assertEquals("600", s.cash)
        assertEquals(before.balance, s.result.balance)
        assertEquals(before.received, s.result.received)
        assertEquals(before.difference, s.result.difference)
        assertTrue(s.result.isMatched)
    }

    @Test
    fun saveThenReopenShowsSavedData() {
        val v = open(d8)
        v.onBusiness("12000")
        v.onExpense("2000")
        v.onAmount(upi[0].id, "3000")
        v.onAmount(upi[2].id, "1000")
        v.onAmount(other[1].id, "40")
        v.saveAndWait()

        val r = open(d8).state.value
        assertEquals(d8, r.date)
        assertTrue(r.isExisting)
        assertEquals("12000", r.business)
        assertEquals("2000", r.expense)
        assertEquals("6000", r.cash)
        assertFalse("saved auto cash stays automatic", r.cashEdited)
        assertEquals("3000", r.amounts[upi[0].id])
        assertEquals(null, r.amounts[upi[1].id])
        assertEquals("1000", r.amounts[upi[2].id])
        assertEquals("40", r.amounts[other[1].id])
        assertTrue(r.result.isMatched)
        assertEquals(40, r.result.otherTotal)
    }

    @Test
    fun savedUserCashReopensAsUserEdited() {
        saveDay(d8, "1000", "0", "400", cash = "580")
        val r = open(d8).state.value
        assertEquals("580", r.cash)
        assertTrue(r.cashEdited)
        assertEquals(-20, r.result.difference)
    }

    @Test
    fun editingSavedEntryUpdatesSameRecord() {
        saveDay(d8, "1000", "100", "200")
        val id = runBlocking { c.repository.getDay(d8) }!!.entry.id
        val v = open(d8)
        assertEquals(id, v.state.value.entryId)
        v.onBusiness("1500")
        assertEquals("1200", v.state.value.cash)
        v.saveAndWait()
        val month = runBlocking { c.repository.getDay(d8) }!!
        assertEquals(id, month.entry.id)
        assertEquals(1500, month.entry.business)
        assertEquals(1200, month.entry.cash)
        assertEquals(1, entriesIn(YearMonth.from(d8)))
    }

    @Test
    fun clearingAnAmountRemovesItOnSave() {
        val v = open(d8)
        v.onBusiness("1000")
        v.onAmount(upi[0].id, "300")
        v.onAmount(upi[1].id, "200")
        v.saveAndWait()
        val e = open(d8)
        e.onAmount(upi[1].id, "")
        assertEquals("700", e.state.value.cash)
        e.saveAndWait()
        val saved = runBlocking { c.repository.getDay(d8) }!!
        assertEquals(listOf(upi[0].id), saved.amounts.map { it.accountId })
        assertEquals(700, saved.entry.cash)
    }

    @Test
    fun futureDatesAreBlocked() {
        // Asking to open a future date opens today instead.
        val v = open(today.plusDays(1))
        assertEquals(today, v.state.value.date)
        v.onBusiness("100")
        v.onDateSelected(today.plusDays(1))
        v.onDateSelected(today.plusYears(1))
        Thread.sleep(300)
        assertEquals(today, v.state.value.date)
        assertEquals("100", v.state.value.business)
    }

    @Test
    fun datesOutsideKeptMonthsAreBlocked() {
        val tooOld = YearMonth.now().minusMonths(2).atEndOfMonth()
        val v = open(tooOld)
        assertEquals(today, v.state.value.date)
        v.onDateSelected(tooOld)
        Thread.sleep(300)
        assertEquals(today, v.state.value.date)
    }

    /** REGRESSION: open saved 8th, switch to 9th (no entry) -> blank; save creates a 9th record, 8th untouched. */
    @Test
    fun switchingFromSavedDayToFreeDayStartsBlankAndDoesNotMoveSavedRecord() {
        saveDay(d8, "5000", "500", "1500")
        val before = runBlocking { c.repository.getDay(d8) }!!

        val v = open(d8)
        assertTrue(v.state.value.isExisting)
        v.onDateSelected(d9)
        val s = v.awaitState("switched to 9th") { it.date == d9 }
        assertEquals(0L, s.entryId)
        assertFalse(s.isExisting)
        assertEquals("", s.business)
        assertEquals("", s.expense)
        assertEquals("", s.cash)
        assertFalse(s.cashEdited)
        assertTrue(s.amounts.values.all { it.isEmpty() })
        assertNotNull(s.message)

        v.onBusiness("700")
        v.onAmount(upi[1].id, "200")
        v.saveAndWait()

        val day8 = runBlocking { c.repository.getDay(d8) }!!
        val day9 = runBlocking { c.repository.getDay(d9) }!!
        assertEquals(before.entry.copy(updatedAt = 0), day8.entry.copy(updatedAt = 0))
        assertEquals(before.amounts.toSet(), day8.amounts.toSet())
        assertNotEquals(day8.entry.id, day9.entry.id)
        assertEquals(700, day9.entry.business)
        assertEquals(500, day9.entry.cash)
        assertEquals(listOf(upi[1].id), day9.amounts.map { it.accountId })
        assertEquals(2, entriesIn(YearMonth.from(d8)))
    }

    @Test
    fun switchingBetweenTwoSavedDates() {
        saveDay(d8, "1000", "100", "300")
        saveDay(d9, "2000", "200", "600", cash = "1150")
        val id8 = runBlocking { c.repository.getDay(d8) }!!.entry.id
        val id9 = runBlocking { c.repository.getDay(d9) }!!.entry.id

        val v = open(d8)
        v.onDateSelected(d9)
        var s = v.awaitState("opened 9th") { it.date == d9 }
        assertEquals(id9, s.entryId)
        assertEquals("2000", s.business)
        assertEquals("1150", s.cash)
        assertTrue(s.cashEdited)
        assertEquals(-50, s.result.difference)

        v.onDateSelected(d8)
        s = v.awaitState("opened 8th") { it.date == d8 }
        assertEquals(id8, s.entryId)
        assertEquals("1000", s.business)
        assertEquals("600", s.cash)
        assertFalse(s.cashEdited)

        // Edit 8th after switching around and save: only 8th changes.
        v.onExpense("50")
        v.saveAndWait()
        assertEquals(50, runBlocking { c.repository.getDay(d8) }!!.entry.expense)
        val day9 = runBlocking { c.repository.getDay(d9) }!!
        assertEquals(2000, day9.entry.business)
        assertEquals(1150, day9.entry.cash)
        assertEquals(2, entriesIn(YearMonth.from(d8)))
    }

    @Test
    fun unsavedNewEntryKeepsTypedValuesWhenMovedToFreeDate() {
        val v = open(d9)
        v.onBusiness("800")
        v.onAmount(upi[0].id, "300")
        v.onDateSelected(d8)
        val s = v.awaitState("moved to 8th") { it.date == d8 }
        assertEquals("800", s.business)
        assertEquals("500", s.cash)
        assertFalse(s.isExisting)
        v.saveAndWait()
        assertNull(runBlocking { c.repository.getDay(d9) })
        assertEquals(800, runBlocking { c.repository.getDay(d8) }!!.entry.business)
    }

    @Test
    fun unsavedNewEntryMovedToSavedDateOpensSavedRecordWithoutDuplicate() {
        saveDay(d8, "1000", "0", "100")
        val v = open(d9)
        v.onBusiness("99")
        v.onDateSelected(d8)
        val s = v.awaitState("opened saved 8th") { it.date == d8 }
        assertTrue(s.isExisting)
        assertEquals("1000", s.business)
        v.saveAndWait()
        assertEquals(1, entriesIn(YearMonth.from(d8)))
        assertEquals(1000, runBlocking { c.repository.getDay(d8) }!!.entry.business)
    }

    @Test
    fun deleteEntry() {
        saveDay(d8, "1000", "0", "100")
        saveDay(d9, "2000", "0", "100")
        val v = open(d8)
        assertTrue(v.state.value.isExisting)
        v.delete()
        v.awaitState("deleted") { it.finished }
        assertNull(runBlocking { c.repository.getDay(d8) })
        assertNotNull(runBlocking { c.repository.getDay(d9) })
        // Reopening the date gives a blank new entry.
        val r = open(d8).state.value
        assertFalse(r.isExisting)
        assertEquals("", r.business)
    }

    @Test
    fun deleteOnNewEntryDoesNothing() {
        val v = open()
        v.onBusiness("10")
        v.delete()
        Thread.sleep(200)
        assertFalse(v.state.value.finished)
    }

    @Test
    fun negativeAmountsOtherThanCashBlockSave() {
        val v = open()
        v.onBusiness("100")
        assertFalse(v.state.value.hasNegativeAmount)
        v.onBusiness("100-200")
        assertTrue("negative business", v.state.value.hasNegativeAmount)
        v.onBusiness("100")
        v.onExpense("-5")
        assertTrue("negative expense", v.state.value.hasNegativeAmount)
        v.onExpense("")
        v.onAmount(upi[0].id, "10-20")
        assertTrue("negative online", v.state.value.hasNegativeAmount)
        v.onAmount(upi[0].id, "")
        v.onAmount(other[0].id, "-1")
        assertTrue("negative other payment", v.state.value.hasNegativeAmount)
        v.onAmount(other[0].id, "1")
        v.onCash("-50")
        assertFalse("negative cash is allowed", v.state.value.hasNegativeAmount)
    }

    @Test
    fun turnedOffAccountStillShowsOnSavedDayWithValue() {
        saveDay(d8, "1000", "0", "400")
        runBlocking { c.repository.updateAccount(upi[0].copy(isActive = false)) }
        val s = open(d8).state.value
        assertTrue(s.upiAccounts.any { it.id == upi[0].id })
        assertEquals(400, s.upiTotal)
        assertTrue(s.result.isMatched)
        assertFalse(s.cashEdited)
        // New day: turned-off account is hidden.
        val n = open(d9).state.value
        assertFalse(n.upiAccounts.any { it.id == upi[0].id })
    }

    private fun entriesIn(month: YearMonth): Int = runBlocking { c.repository.observeMonth(month).first() }.size
}
