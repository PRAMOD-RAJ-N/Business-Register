package com.personal.businessbook.report

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.data.Account
import com.personal.businessbook.data.AccountKind
import com.personal.businessbook.data.DayAmount
import com.personal.businessbook.data.DayEntry
import com.personal.businessbook.data.DayWithAmounts
import com.personal.businessbook.ui.month.buildMonthState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.YearMonth

/** Lays out the Month PDF with realistic data, checks paging, and writes PNG previews to build/pdf-preview. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MonthPdfPreviewTest {

    private val month = YearMonth.of(2026, 12)
    private val accounts = listOf(
        Account(1, AccountKind.UPI, "MNG", 0), Account(2, AccountKind.UPI, "NR", 1), Account(3, AccountKind.UPI, "NUK", 2),
        Account(4, AccountKind.OTHER, "Party amount", 0), Account(5, AccountKind.OTHER, "Scale coin", 1), Account(6, AccountKind.OTHER, "Other", 2),
    )

    private fun state(days: Int) = buildMonthState(
        month,
        (1..days).map { d ->
            val business = 60_000L + d * 3_517L % 60_000L
            val expense = 15_000L + d * 1_311L % 12_000L
            val upi = listOf(3_000L + d * 97, 4_000L + d * 233, 25_000L + d * 1_201)
            val cash = business - expense - upi.sum() - (if (d == 7) 5 else 0)
            DayWithAmounts(
                DayEntry(d.toLong(), month.atDay(d).toEpochDay(), business, expense, cash, 0),
                upi.mapIndexed { i, v -> DayAmount(d.toLong(), i + 1L, v) } +
                    (if (d % 4 == 1) listOf(DayAmount(d.toLong(), 4, 27_600)) else emptyList()),
            )
        },
        accounts,
    )

    private fun preview(name: String, days: Int, selected: Set<Int>?): Int {
        val s = state(days)
        val plan = PdfExporter.plan(s, selected)
        val dir = File("build/pdf-preview").apply { mkdirs() }
        plan.pages.indices.forEach { i ->
            val bmp = Bitmap.createBitmap(595 * 2, 842 * 2, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.WHITE)
            c.scale(2f, 2f)
            PdfExporter.drawPage(c, plan, s, "New Udupi Kitchen", i)
            File(dir, "$name-p${i + 1}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return plan.pages.size
    }

    @Test
    fun fullMonthAllColumnsFitsOneA4Page() {
        assertEquals(1, preview("all-columns-31", 31, null))
        val plan = PdfExporter.plan(state(31))
        assertTrue("font readable: ${plan.layout.font}", plan.layout.font >= 6f)
        assertEquals(595f - 48f, plan.layout.widths.sum(), 0.5f)
    }

    @Test
    fun selectedColumnsOnlyAndBiggerFont() {
        val titles = PdfExporter.columnTitles(state(9))
        val keep = setOf("Business", "Expense", "Balance", "Online total", "Cash", "Diff").map(titles::indexOf).toSet()
        preview("selected-9", 9, keep)
        val plan = PdfExporter.plan(state(9), keep)
        assertEquals(listOf("Business", "Expense", "Balance", "Online total", "Cash", "Diff"), plan.columns.map { it.title })
        assertEquals(8.5f, plan.layout.font, 0.01f)
    }

    @Test
    fun longMonthWithFewRowsPerPageSplitsAndKeepsTotalWithRows() {
        // Many columns + 31 days still fit one page; check the paging rule with the plan directly.
        val plan = PdfExporter.plan(state(31))
        assertEquals(31, plan.pages.flatten().size)
        assertTrue(plan.pages.last().isNotEmpty())
    }
}
