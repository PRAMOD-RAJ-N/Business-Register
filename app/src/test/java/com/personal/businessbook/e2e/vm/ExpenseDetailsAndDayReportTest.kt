package com.personal.businessbook.e2e.vm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.PayType
import com.personal.businessbook.data.pays
import com.personal.businessbook.ui.day.DayReportViewModel
import com.personal.businessbook.ui.entry.EntryViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExpenseDetailsAndDayReportTest : VmTestBase() {

    private val d8: LocalDate get() = YearMonth.now().minusMonths(1).atDay(8)
    private val d9: LocalDate get() = YearMonth.now().minusMonths(1).atDay(9)
    private val upi get() = accounts(AccountKind.UPI)
    private val other get() = accounts(AccountKind.OTHER)

    private fun entry(date: LocalDate): EntryViewModel {
        val v = vm(EntryViewModel::class) { EntryViewModel(c, saved("date" to date.toEpochDay())) }
        v.state.await(what = "entry loaded") { !it.loading }
        return v
    }

    private fun EntryViewModel.saveAndWait() {
        save()
        state.await(what = "saved") { it.finished }
    }

    @Test
    fun noDetailsUntilAddInDetailIsTapped() {
        val v = entry(d8)
        v.onBusiness("70000")
        v.onExpense("5125")
        assertTrue(v.state.value.expenseLines.isEmpty())
        v.saveAndWait()
        assertTrue(runBlocking { c.repository.getDay(d8)!!.expenseItems }.isEmpty())
        assertEquals(5_125L, runBlocking { c.repository.getDay(d8)!!.entry.expense })
    }

    @Test
    fun detailsFillTheExpenseTotalAndCashFollows() {
        val v = entry(d8)
        v.onBusiness("70000")
        v.onExpense("5125")
        v.onAmount(upi[0].id, "20000")
        v.addExpenseLine()
        var s = v.state.value
        assertEquals(1, s.expenseLines.size)
        assertEquals(5_125L, s.expenseBeforeDetails)
        assertEquals("", s.expense) // details (still empty) now drive the total
        val k1 = s.expenseLines[0].key
        v.onExpenseLineName(k1, "Ration")
        v.onExpenseLineAmount(k1, "5000")
        v.addExpenseLine()
        val k2 = v.state.value.expenseLines[1].key
        v.onExpenseLineName(k2, "Water")
        v.onExpenseLineAmount(k2, "100+25") // calculator input works in details too
        s = v.state.value
        assertEquals(5_125L, s.detailsTotal)
        assertEquals("5125", s.expense)
        assertEquals(70_000L - 5_125L, s.result.balance)
        assertEquals("44875", s.cash) // 64875 - 20000 online, auto
        assertTrue(s.result.isMatched)
        assertTrue(s.canSave)
        v.saveAndWait()

        val saved = runBlocking { c.repository.getDay(d8)!! }
        assertEquals(5_125L, saved.entry.expense)
        assertEquals(listOf("Ration" to 5_000L, "Water" to 125L), saved.expenseItems.sortedBy { it.sortOrder }.map { it.name to it.amount })

        // Reopen: details come back in order, total locked to them.
        val r = entry(d8).state.value
        assertEquals(listOf("Ration", "Water"), r.expenseLines.map { it.name })
        assertEquals(listOf("5000", "125"), r.expenseLines.map { it.amount })
        assertTrue(r.hasExpenseDetails)
        assertEquals("5125", r.expense)
    }

    @Test
    fun incompleteOrNegativeDetailBlocksSaveAndBlankLinesAreDropped() {
        val v = entry(d8)
        v.onBusiness("1000")
        v.addExpenseLine()
        val k = v.state.value.expenseLines[0].key
        v.onExpenseLineAmount(k, "200") // amount without a name
        assertTrue(v.state.value.hasIncompleteDetail)
        assertFalse(v.state.value.canSave)
        v.save() // must do nothing
        Thread.sleep(200)
        assertNull(runBlocking { c.repository.getDay(d8) })

        v.onExpenseLineName(k, "Tea")
        v.onExpenseLineAmount(k, "-200")
        assertTrue(v.state.value.hasNegativeAmount)
        assertFalse(v.state.value.canSave)

        v.onExpenseLineAmount(k, "200")
        v.addExpenseLine() // a completely blank extra line is ignored
        assertTrue(v.state.value.canSave)
        v.saveAndWait()
        val saved = runBlocking { c.repository.getDay(d8)!! }
        assertEquals(listOf("Tea" to 200L), saved.expenseItems.map { it.name to it.amount })
        assertEquals(200L, saved.entry.expense)
    }

    @Test
    fun removingAllDetailsRestoresTypedTotalAndEditingReplacesDetails() {
        val v = entry(d8)
        v.onBusiness("9000")
        v.onExpense("700")
        v.addExpenseLine()
        val k = v.state.value.expenseLines[0].key
        v.onExpenseLineName(k, "Gas")
        v.onExpenseLineAmount(k, "300")
        assertEquals("300", v.state.value.expense)
        v.removeExpenseLine(k)
        assertFalse(v.state.value.hasExpenseDetails)
        assertEquals("700", v.state.value.expense)

        // Save with details, then reopen and remove them: saved day keeps no details.
        v.addExpenseLine()
        val k2 = v.state.value.expenseLines[0].key
        v.onExpenseLineName(k2, "Gas")
        v.onExpenseLineAmount(k2, "700")
        v.saveAndWait()
        val e = entry(d8)
        val line = e.state.value.expenseLines.single()
        e.removeExpenseLine(line.key)
        assertEquals("700", e.state.value.expense)
        e.onExpense("650")
        e.saveAndWait()
        val saved = runBlocking { c.repository.getDay(d8)!! }
        assertTrue(saved.expenseItems.isEmpty())
        assertEquals(650L, saved.entry.expense)
    }

    @Test
    fun detailsDoNotLeakToAnotherDateAndDeleteRemovesThem() {
        val v = entry(d8)
        v.onBusiness("1000")
        v.addExpenseLine()
        val k = v.state.value.expenseLines[0].key
        v.onExpenseLineName(k, "Milk")
        v.onExpenseLineAmount(k, "50")
        v.saveAndWait()

        val e = entry(d8)
        e.onDateSelected(d9)
        e.state.await(what = "moved to 9th") { it.date == d9 }
        assertTrue(e.state.value.expenseLines.isEmpty())
        assertEquals("", e.state.value.expense)

        val again = entry(d8)
        again.delete()
        again.state.await(what = "deleted") { it.finished }
        assertNull(runBlocking { c.repository.getDay(d8) })
        // A new day on the same date starts without the old details.
        assertTrue(entry(d8).state.value.expenseLines.isEmpty())
    }

    @Test
    fun dayReportShowsEverythingForTheDay() {
        val v = entry(d8)
        v.onBusiness("70000")
        v.onAmount(upi[0].id, "15000")
        v.onAmount(other[0].id, "300")
        v.addExpenseLine()
        val k1 = v.state.value.expenseLines[0].key
        v.onExpenseLineName(k1, "Ration")
        v.onExpenseLineAmount(k1, "5000")
        v.addExpenseLine()
        val k2 = v.state.value.expenseLines[1].key
        v.onExpenseLineName(k2, "Water")
        v.onExpenseLineAmount(k2, "125")
        v.saveAndWait()
        runBlocking {
            c.repository.savePayment(0, d8, 2_000, upi[0].id, "supplier")
            c.repository.savePayment(0, d8, 500, null, "")
            c.repository.saveExpense(0, d8, null, "Tea", c.repository.pays(PayType.CASH to 60L, PayType.UPI to 40L), "staff")
            c.repository.savePayment(0, d9, 999, null, "other day")
        }

        val r = vm(DayReportViewModel::class) { DayReportViewModel(c) }
        val job = kotlinx.coroutines.GlobalScope.launchCollect(r)
        try {
            r.select(d8)
            val s = r.state.await(what = "day report for 8th") { !it.loading && it.date == d8 && it.registerExpenses.isNotEmpty() && it.payments.size == 2 }
            val e = s.entry!!
            assertEquals(70_000L, e.input.business)
            assertEquals(5_125L, e.input.expense)
            assertEquals(listOf("Ration" to 5_000L, "Water" to 125L), e.expenseItems.map { it.name to it.amount })
            assertEquals(64_875L, e.result.balance)
            assertEquals(15_000L, e.result.upiTotal)
            assertEquals(49_875L, e.input.cash)
            assertTrue(e.result.isMatched)
            assertEquals(listOf(upi[0].name to 15_000L), e.online.map { it.name to it.amount })
            assertEquals(listOf(other[0].name to 300L), e.other.map { it.name to it.amount })
            assertEquals(2_500L, s.paymentsTotal)
            assertTrue(s.payments.any { it.name == "Paid from ${upi[0].name}" && it.detail == "supplier" })
            assertTrue(s.payments.any { it.name == "Paid from Cash" })
            assertEquals("Tea", s.registerExpenses.single().name)
            assertEquals(100L, s.registerTotal)
            assertEquals("Cash ₹60 + UPI ₹40 · staff", s.registerExpenses.single().detail)

            // A day with an entry but no details, and the 9th has only a payment.
            r.select(d9)
            val s9 = r.state.await(what = "day report for 9th") { it.date == d9 }
            assertNull(s9.entry)
            assertEquals(listOf(999L), s9.payments.map { it.amount })
            assertFalse(s9.isEmpty)

            // Future dates are ignored.
            r.select(LocalDate.now().plusDays(1))
            assertEquals(d9, r.date.value)
        } finally {
            job.cancel()
        }
    }

    @Test
    fun advanceTickIsSavedReopenedAndReported() {
        val v = entry(d8)
        v.onBusiness("10000")
        v.addExpenseLine()
        val k1 = v.state.value.expenseLines[0].key
        v.onExpenseLineName(k1, "Salary advance")
        v.onExpenseLineAmount(k1, "2000")
        v.onExpenseLineAdvance(k1, true)
        v.addExpenseLine()
        val k2 = v.state.value.expenseLines[1].key
        v.onExpenseLineName(k2, "Tea")
        v.onExpenseLineAmount(k2, "50")
        assertEquals(2_000L, v.state.value.advanceTotal)
        assertEquals(2_050L, v.state.value.detailsTotal) // advance still counts in the day's expenses
        v.onExpenseLineAdvance(k2, true)
        v.onExpenseLineAdvance(k2, false) // untick works
        assertEquals(2_000L, v.state.value.advanceTotal)
        v.saveAndWait()

        val r = entry(d8).state.value
        assertEquals(listOf(true, false), r.expenseLines.map { it.isAdvance })
        assertEquals(2_000L, r.advanceTotal)

        val report = vm(DayReportViewModel::class) { DayReportViewModel(c) }
        val job = kotlinx.coroutines.GlobalScope.launchCollect(report)
        try {
            report.select(d8)
            val s = report.state.await(what = "report with details") { it.date == d8 && it.entry != null }
            assertEquals(listOf("Salary advance" to true, "Tea" to false), s.entry!!.expenseItems.map { it.name to it.isAdvance })
            assertEquals(2_050L, s.entry!!.input.expense)
        } finally {
            job.cancel()
        }
    }

    @Test
    fun dayWithoutDetailsReportsEmptyDetails() {
        val v = entry(d9)
        v.onBusiness("1000")
        v.onExpense("100")
        v.saveAndWait()
        val r = vm(DayReportViewModel::class) { DayReportViewModel(c) }
        val job = kotlinx.coroutines.GlobalScope.launchCollect(r)
        try {
            r.select(d9)
            val s = r.state.await(what = "9th loaded") { it.date == d9 && it.entry != null }
            assertEquals(100L, s.entry!!.input.expense)
            assertTrue(s.entry!!.expenseItems.isEmpty())
            assertTrue(s.payments.isEmpty() && s.registerExpenses.isEmpty())
        } finally {
            job.cancel()
        }
    }
}

/** Keeps the WhileSubscribed state flow active like a visible screen. */
@OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
private fun kotlinx.coroutines.GlobalScope.launchCollect(vm: DayReportViewModel) =
    launch(kotlinx.coroutines.Dispatchers.Default) { vm.state.collect {} }
