package com.personal.businessbook.e2e.vm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.PayType
import com.personal.businessbook.data.payIds
import com.personal.businessbook.domain.Calculator
import com.personal.businessbook.domain.DayInput
import com.personal.businessbook.domain.Retention
import com.personal.businessbook.ui.businesses.BusinessListViewModel
import com.personal.businessbook.ui.expenses.ExpenseEditViewModel
import com.personal.businessbook.ui.expenses.ExpenseRegisterViewModel
import com.personal.businessbook.ui.month.MonthViewModel
import com.personal.businessbook.ui.payments.CASH_NAME
import com.personal.businessbook.ui.payments.PaymentEditViewModel
import com.personal.businessbook.ui.payments.PaymentsViewModel
import com.personal.businessbook.ui.settings.SettingsViewModel
import com.personal.businessbook.e2e.data.DataTestSupport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class OtherViewModelsTest : VmTestBase() {

    private val prevMonth: YearMonth get() = YearMonth.now().minusMonths(1)
    private val d8: LocalDate get() = prevMonth.atDay(8)
    private val d9: LocalDate get() = prevMonth.atDay(9)

    private fun day(date: LocalDate, business: Long, expense: Long, cash: Long, amounts: Map<Long, Long>) =
        runBlocking { c.repository.saveDay(0, date, business, expense, cash, amounts) }

    // ---------- Month ----------

    @Test
    fun monthTotalsMatchCalculatorAndMonthSelection() {
        val upi = accounts(AccountKind.UPI)
        val other = accounts(AccountKind.OTHER)
        day(d8, 1000, 100, 600, mapOf(upi[0].id to 300L, other[0].id to 50L))
        day(d9, 2000, 0, 1450, mapOf(upi[0].id to 400L, upi[1].id to 100L)) // short by 50
        val v = vm(MonthViewModel::class) { MonthViewModel(c) }
        assertEquals(YearMonth.now(), v.state.await { !it.loading }.month)
        assertEquals(Retention.availableMonths(LocalDate.now(), 2), v.state.value.available)

        v.selectMonth(prevMonth)
        val s = v.state.await(what = "prev month rows") { !it.loading && it.month == prevMonth && it.days.size == 2 }
        assertEquals(listOf(d9, d8), s.days.map { it.date })
        val expected = Calculator.month(
            listOf(
                DayInput(2000, 0, 1450, mapOf(upi[0].id to 400L, upi[1].id to 100L), emptyMap()),
                DayInput(1000, 100, 600, mapOf(upi[0].id to 300L), mapOf(other[0].id to 50L)),
            ),
        )
        assertEquals(expected, s.totals)
        assertEquals(2900, s.totals.balance)
        assertEquals(800, s.totals.upiTotal)
        assertEquals(-50, s.totals.difference)
        assertEquals(1, s.totals.mismatchDays)
        assertEquals(50, s.totals.otherTotal)
        assertEquals(700L, s.totals.upiByAccount[upi[0].id])
        // Selection is shared via the container.
        assertEquals(prevMonth, c.selectedMonth.value)
    }

    @Test
    fun monthDropdownFollowsKeepMonths() {
        val v = vm(MonthViewModel::class) { MonthViewModel(c) }
        v.state.await { !it.loading && it.available.size == 2 }
        runBlocking { c.changeKeepMonths(5) }
        val s = v.state.await(what = "5 months") { it.available.size == 5 }
        assertEquals(Retention.availableMonths(LocalDate.now(), 5), s.available)
        assertEquals(YearMonth.now(), s.available.first())
    }

    // ---------- Payments ----------

    private fun newPayment(): PaymentEditViewModel =
        vm(PaymentEditViewModel::class) { PaymentEditViewModel(c, saved()) }.also { it.state.await { s -> !s.loading } }

    @Test
    fun paymentsAddEditDeleteAndRemainingPerSource() {
        val upi = accounts(AccountKind.UPI)
        val today = LocalDate.now()
        day(today, 5000, 0, 3000, mapOf(upi[0].id to 1500L, upi[1].id to 500L))
        val list = vm(PaymentsViewModel::class) { PaymentsViewModel(c) }
        list.state.await { !it.loading && it.sources.any { s -> s.collected > 0 } }

        // New payment: needs amount and a chosen source.
        val p = newPayment()
        assertEquals(listOf("Online Account 1", "Online Account 2", "Online Account 3", CASH_NAME), p.state.value.sources.map { it.name })
        p.onAmount("1000+200")
        assertFalse("no source chosen", p.state.value.canSave)
        p.onSource(p.state.value.sources[0])
        p.onNote("rent")
        assertTrue(p.state.value.canSave)
        p.save()
        p.state.await { it.finished }

        // Cash payment larger than collected: negative remaining allowed.
        val cash = newPayment()
        cash.onAmount("3500")
        cash.onSource(cash.state.value.sources.last())
        cash.save()
        cash.state.await { it.finished }

        var s = list.state.await(what = "2 payments") { it.payments.size == 2 }
        val acc1 = s.sources.first { it.accountId == upi[0].id }
        assertEquals(1500, acc1.collected); assertEquals(1200, acc1.paid); assertEquals(300, acc1.remaining)
        val acc2 = s.sources.first { it.accountId == upi[1].id }
        assertEquals(500, acc2.remaining)
        val cashRow = s.sources.last()
        assertNull(cashRow.accountId)
        assertEquals(3000, cashRow.collected); assertEquals(3500, cashRow.paid); assertEquals(-500, cashRow.remaining)
        assertEquals(5000, s.total.collected); assertEquals(4700, s.total.paid); assertEquals(300, s.total.remaining)

        // Edit: move the UPI payment to account 2 with a new amount.
        val upiRow = s.payments.first { it.accountId == upi[0].id }
        assertEquals("rent", upiRow.note)
        val e = vm(PaymentEditViewModel::class) { PaymentEditViewModel(c, saved("id" to upiRow.id)) }
        val es = e.state.await { !it.loading }
        assertTrue(es.isExisting); assertEquals("1200", es.amount); assertEquals(upi[0].id, es.accountId)
        e.onAmount("700")
        e.onSource(es.sources[1])
        e.save()
        e.state.await { it.finished }
        s = list.state.await(what = "edited") { st -> st.sources.first { it.accountId == upi[1].id }.paid == 700L }
        assertEquals(0, s.sources.first { it.accountId == upi[0].id }.paid)
        assertEquals(-200, s.sources.first { it.accountId == upi[1].id }.remaining)
        assertEquals(2, s.payments.size)

        // Delete the cash payment.
        val cashId = s.payments.first { it.accountId == null }.id
        val d = vm(PaymentEditViewModel::class) { PaymentEditViewModel(c, saved("id" to cashId)) }
        d.state.await { !it.loading }
        d.delete()
        d.state.await { it.finished }
        s = list.state.await(what = "deleted") { it.payments.size == 1 }
        assertEquals(3000, s.sources.last().remaining)
    }

    @Test
    fun paymentAmountMustBePositive() {
        val p = newPayment()
        p.onSource(p.state.value.sources.last())
        p.onAmount("100-100")
        assertFalse(p.state.value.canSave)
        p.onAmount("100-200")
        assertFalse(p.state.value.canSave)
        p.save()
        Thread.sleep(200)
        assertFalse(p.state.value.finished)
    }

    // ---------- Expenses ----------

    @Test
    fun expensesConfiguredAndOneOffWithSplitEditDeleteAndTotals() {
        val heads = accounts(AccountKind.EXPENSE)
        val reg = vm(ExpenseRegisterViewModel::class) { ExpenseRegisterViewModel(c) }
        var r = reg.state.await { !it.loading }
        assertEquals(listOf("Vegetable", "Gas", "Ration"), r.sections.map { it.name })
        assertTrue(r.isEmpty)

        // Configured name, split Cash + UPI, note optional.
        val ids = runBlocking { c.repository.payIds() }
        val veg = vm(ExpenseEditViewModel::class) { ExpenseEditViewModel(c, saved("head" to heads[0].id)) }
        assertEquals("Vegetable", veg.state.await { !it.loading }.headName)
        // Payment options come from Settings (Online transfer included); nothing is ticked to start with.
        assertEquals(listOf("Cash", "UPI", "Online transfer", "Card", "Cheque", "Other"), veg.state.value.payMethods.map { it.name })
        assertEquals(emptySet<Long>(), veg.state.value.selected)
        assertFalse("amount required", veg.state.value.canSave)
        veg.onAmount(ids.getValue(PayType.CASH), "500")
        veg.onAmount(ids.getValue(PayType.UPI), "200+100")
        assertFalse("nothing ticked", veg.state.value.canSave)
        veg.onToggle(ids.getValue(PayType.CASH), true)
        veg.onToggle(ids.getValue(PayType.UPI), true)
        assertEquals(800, veg.state.value.total)
        veg.onToggle(ids.getValue(PayType.CARD), true)
        assertFalse("ticked type without amount", veg.state.value.canSave)
        veg.onToggle(ids.getValue(PayType.CARD), false)
        assertTrue(veg.state.value.canSave)
        veg.save()
        veg.state.await { it.finished }

        // One-off: name required.
        val one = vm(ExpenseEditViewModel::class) { ExpenseEditViewModel(c, saved()) }
        assertTrue(one.state.await { !it.loading }.isOneOff)
        one.onToggle(ids.getValue(PayType.CASH), false)
        one.onToggle(ids.getValue(PayType.OTHER), true)
        one.onAmount(ids.getValue(PayType.OTHER), "150")
        assertFalse("name required", one.state.value.canSave)
        one.onName("  Plumber  ")
        one.onNote("tap fix")
        one.save()
        one.state.await { it.finished }

        r = reg.state.await(what = "2 expenses") { it.monthTotal == 950L }
        val vegSection = r.sections.first { it.headId == heads[0].id }
        assertEquals(800, vegSection.total)
        val item = vegSection.items.single()
        assertEquals(listOf("Cash" to 500L, "UPI" to 300L), item.split)
        assertEquals("Cash 500 + UPI 300", item.payLabel)
        assertEquals("", item.note)
        assertEquals(150, r.other.total)
        assertEquals("Plumber", r.other.items.single().name)
        assertEquals("tap fix", r.other.items.single().note)

        // Edit: reopen shows split, change to Card only.
        val e = vm(ExpenseEditViewModel::class) { ExpenseEditViewModel(c, saved("id" to item.id)) }
        val es = e.state.await { !it.loading }
        assertEquals(setOf(ids.getValue(PayType.CASH), ids.getValue(PayType.UPI)), es.selected)
        assertEquals(800, es.total)
        e.onToggle(ids.getValue(PayType.CASH), false); e.onToggle(ids.getValue(PayType.UPI), false)
        e.onToggle(ids.getValue(PayType.CARD), true); e.onAmount(ids.getValue(PayType.CARD), "650")
        e.save()
        e.state.await { it.finished }
        r = reg.state.await(what = "edited") { it.monthTotal == 800L }
        assertEquals(listOf("Card" to 650L), r.sections.first { it.headId == heads[0].id }.items.single().split)

        // Delete the one-off.
        val d = vm(ExpenseEditViewModel::class) { ExpenseEditViewModel(c, saved("id" to r.other.items.single().id)) }
        d.state.await { !it.loading }
        d.delete()
        d.state.await { it.finished }
        r = reg.state.await(what = "deleted") { it.monthTotal == 650L }
        assertTrue(r.other.items.isEmpty())
    }

    // ---------- Settings ----------

    @Test
    fun settingsRenameBusinessAndManageAccounts() {
        val v = vm(SettingsViewModel::class) { SettingsViewModel(c) }
        v.accounts.await { it != null }
        assertNull(v.validateBusinessName("Shop One"))
        v.renameBusiness("Shop One")
        assertEquals("Shop One", c.session!!.business.name)
        assertEquals("Shop One", c.registry.businesses.value.first().name)

        assertEquals("This name already exists", v.validateName(AccountKind.UPI, "online account 1", null))
        assertNull("same name allowed in another kind", v.validateName(AccountKind.EXPENSE, "Online Account 1", null))
        assertEquals("Enter a name", v.validateName(AccountKind.UPI, "  ", null))
        v.add(AccountKind.UPI, " GPay ")
        v.add(AccountKind.OTHER, "Coupon")
        v.add(AccountKind.EXPENSE, "Milk")
        v.add(AccountKind.PAYMETHOD, "NEFT")
        var list = v.accounts.await(what = "added") { a -> a!!.size == 19 }!!
        val gpay = list.first { it.name == "GPay" }
        assertEquals(AccountKind.UPI, gpay.kind)
        v.rename(gpay, "PhonePe")
        list = v.accounts.await(what = "renamed") { a -> a!!.any { it.name == "PhonePe" } }!!
        v.setActive(list.first { it.name == "Online Account 2" }, false)
        list = v.accounts.await(what = "off") { a -> a!!.first { it.name == "Online Account 2" }.isActive.not() }!!

        // New entry shows the new UPI account and hides the turned-off one.
        val entry = vm(com.personal.businessbook.ui.entry.EntryViewModel::class) {
            com.personal.businessbook.ui.entry.EntryViewModel(c, saved())
        }
        val s = entry.state.await { !it.loading }
        assertEquals(listOf("Online Account 1", "Online Account 3", "PhonePe"), s.upiAccounts.map { it.name })
        assertTrue(s.otherAccounts.any { it.name == "Coupon" })

        // Payment options: a new one is offered for expenses and payments; the last active one can't be turned off.
        val methods = list.filter { it.kind == AccountKind.PAYMETHOD }
        assertEquals(listOf("Cash", "UPI", "Online transfer", "Card", "Cheque", "Other", "NEFT"), methods.map { it.name })
        methods.drop(1).forEach { v.setActive(it, false) }
        list = v.accounts.await(what = "only cash on") { a -> a!!.count { it.kind == AccountKind.PAYMETHOD && it.isActive } == 1 }!!
        v.setActive(list.first { it.kind == AccountKind.PAYMETHOD && it.name == "Cash" }, false)
        assertEquals("Keep at least one payment option on", v.message.await { it != null })
        assertTrue(runBlocking { c.repository.allAccounts() }.first { it.name == "Cash" && it.kind == AccountKind.PAYMETHOD }.isActive)
        v.setActive(list.first { it.name == "NEFT" }, true)
        v.accounts.await(what = "NEFT on") { a -> a!!.any { it.name == "NEFT" && it.isActive } }
        val pay = vm(com.personal.businessbook.ui.payments.PaymentEditViewModel::class) {
            com.personal.businessbook.ui.payments.PaymentEditViewModel(c, saved())
        }
        assertEquals(listOf("Cash", "NEFT"), pay.state.await { !it.loading }.payMethods.map { it.name })
    }

    @Test
    fun defaultPayMethodSetting_usedByDailyDetails_fallsBackToCash() {
        val v = vm(SettingsViewModel::class) { SettingsViewModel(c) }
        val ids = runBlocking { c.repository.payIds() }
        val cash = ids.getValue(PayType.CASH)
        val upi = ids.getValue(PayType.UPI)
        assertEquals("Cash until something is chosen", cash, v.defaultPayMethodId.await { it != null })

        v.setDefaultPayMethod(upi)
        assertEquals(upi, v.defaultPayMethodId.await { it == upi })
        fun entryDefault(): Long? {
            val e = vm(com.personal.businessbook.ui.entry.EntryViewModel::class) { com.personal.businessbook.ui.entry.EntryViewModel(c, saved()) }
            return e.state.await { !it.loading }.defaultMethodId
        }
        assertEquals("daily details start with the Settings choice", upi, entryDefault())

        // Turning the chosen option off falls back to Cash.
        val upiAccount = runBlocking { c.repository.allAccounts() }.first { it.id == upi }
        v.setActive(upiAccount, false)
        assertEquals(cash, v.defaultPayMethodId.await { it == cash })
        assertEquals(cash, entryDefault())
    }

    @Test
    fun settingsKeepMonthsPreviewAndApply() {
        val v = vm(SettingsViewModel::class) { SettingsViewModel(c) }
        assertEquals(2, v.keepMonths.value)
        val old = YearMonth.now().minusMonths(2).atDay(8)
        day(old, 100, 0, 100, emptyMap())
        runBlocking { c.repository.savePayment(0, old, 10, null, "") }
        day(LocalDate.now(), 100, 0, 100, emptyMap())

        // Keep all: nothing would be deleted, and the month list reaches the old month.
        assertEquals(0, runBlocking { v.deletionPreview(Retention.KEEP_ALL) }.total)
        runBlocking { v.applyKeepMonths(Retention.KEEP_ALL) }
        assertEquals(Retention.KEEP_ALL, v.keepMonths.value)
        assertNotNull(runBlocking { c.repository.getDay(old) })
        DataTestSupport.waitUntil { c.availableMonths().last() == YearMonth.from(old) }
        assertEquals(3, c.availableMonths().size)

        // Back to the minimum 2 months: the old month is previewed, then deleted.
        val p = runBlocking { v.deletionPreview(2) }
        assertEquals(1, p.entries); assertEquals(1, p.payments); assertEquals(0, p.expenses)
        assertEquals(old, p.oldest)
        assertEquals(YearMonth.now().minusMonths(1).atDay(1).minusDays(1), p.lastDeletedDay)
        assertEquals(p, runBlocking { v.deletionPreview(1) }) // below the minimum = 2

        c.selectedMonth.value = YearMonth.from(old)
        runBlocking { v.applyKeepMonths(2) }
        assertEquals(2, v.keepMonths.value)
        assertNull(runBlocking { c.repository.getDay(old) })
        assertNotNull(runBlocking { c.repository.getDay(LocalDate.now()) })
        assertEquals(YearMonth.now(), c.selectedMonth.value)
        assertEquals(2, runBlocking { c.repository.keepMonths() })
    }

    // ---------- Businesses ----------

    @Test
    fun businessListAddSwitchDelete() {
        val v = BusinessListViewModel(c)
        assertEquals("This business already exists", v.validateName("my business"))
        v.add("Second Shop")
        v.add("second shop") // duplicate ignored
        assertEquals(listOf("My Business", "Second Shop"), v.businesses.value.map { it.name })
        val first = v.businesses.value[0]
        val second = v.businesses.value[1]
        day(LocalDate.now(), 999, 0, 999, emptyMap())

        v.open(second)
        assertEquals(second.id, c.session!!.business.id)
        assertNull("businesses never share data", runBlocking { c.repository.getDay(LocalDate.now()) })

        // Deleting the open business closes it first.
        v.delete(second.id)
        assertNull(c.session)
        assertEquals(listOf("My Business"), v.businesses.value.map { it.name })

        v.open(first)
        assertEquals(999, runBlocking { c.repository.getDay(LocalDate.now()) }!!.entry.business)
    }
}
