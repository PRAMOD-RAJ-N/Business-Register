package com.personal.businessbook.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.personal.businessbook.domain.Money
import com.personal.businessbook.ui.payments.PaymentsUiState
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Builds an A4 portrait PDF of one month's Payments tab, using Android's built-in PDF support. */
object PaymentsPdfExporter {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 28f
    private const val ROW_H = 16f
    private const val TITLE_H = 30f
    private const val SECTION_H = 24f
    private const val NOTE_H = 18f
    private const val GAP_H = 10f
    private val MonthName = DateTimeFormatter.ofPattern("MMMM yyyy")
    private val DayMonth = DateTimeFormatter.ofPattern("dd MMM")
    private val Today = DateTimeFormatter.ofPattern("dd MMM yyyy")

    private val HEADER_BG = Color.rgb(222, 224, 255)
    private val STRIPE_BG = Color.rgb(245, 245, 250)
    private val TOTAL_BG = Color.rgb(224, 224, 249)
    private val NEGATIVE = Color.rgb(198, 40, 40)

    private class Column(val title: String, val width: Float, val rightAlign: Boolean)

    private class Table(val columns: List<Column>)

    /** One laid-out line of the report. */
    private sealed class Item(val height: Float) {
        class Title(val text: String) : Item(TITLE_H)
        class Section(val text: String) : Item(SECTION_H)
        class Note(val text: String) : Item(NOTE_H)
        object Gap : Item(GAP_H)
        class Header(val table: Table) : Item(ROW_H)
        class Row(
            val table: Table,
            val cells: List<String>,
            val colors: List<Int>,
            val background: Int?,
            val bold: Boolean,
        ) : Item(ROW_H)
    }

    fun render(state: PaymentsUiState, out: OutputStream, businessName: String = "Business Book") {
        val pages = paginate(buildItems(state, businessName))

        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = Color.BLACK }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        val title = Paint(bold).apply { textSize = 16f }
        val section = Paint(bold).apply { textSize = 12f }
        val small = Paint(text).apply { textSize = 9f; color = Color.DKGRAY }
        val fill = Paint().apply { style = Paint.Style.FILL }
        val line = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.5f }
        val generated = LocalDate.now().format(Today)

        val doc = PdfDocument()
        pages.forEachIndexed { pageIndex, items ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageIndex + 1).create())
            val c = page.canvas
            var y = MARGIN
            items.forEach { item ->
                when (item) {
                    is Item.Title -> c.drawText(fit(item.text, title, PAGE_W - 2 * MARGIN), MARGIN, y + 16f, title)
                    is Item.Section -> c.drawText(fit(item.text, section, PAGE_W - 2 * MARGIN), MARGIN, y + 17f, section)
                    is Item.Note -> c.drawText(item.text, MARGIN + 3f, y + 12f, small)
                    is Item.Gap -> Unit
                    is Item.Header -> drawRow(
                        c, y, item.table, item.table.columns.map { it.title },
                        item.table.columns.map { Color.BLACK }, HEADER_BG, bold, fill, line,
                    )
                    is Item.Row -> drawRow(
                        c, y, item.table, item.cells, item.colors, item.background,
                        if (item.bold) bold else text, fill, line,
                    )
                }
                y += item.height
            }
            c.drawText("Generated $generated · Page ${pageIndex + 1} of ${pages.size}", MARGIN, PAGE_H - MARGIN / 2, small)
            doc.finishPage(page)
        }

        doc.writeTo(out)
        doc.close()
    }

    private fun buildItems(state: PaymentsUiState, businessName: String): List<Item> {
        val items = mutableListOf<Item>()
        items += Item.Title("$businessName — Payments — ${state.month.format(MonthName)}")

        // Balance by account
        val balance = Table(
            listOf(
                Column("Account", 239f, rightAlign = false),
                Column("Collected", 100f, rightAlign = true),
                Column("Paid", 100f, rightAlign = true),
                Column("Remaining", 100f, rightAlign = true),
            ),
        )
        items += Item.Section("Balance by account")
        items += Item.Header(balance)
        state.sources.forEachIndexed { i, s ->
            items += Item.Row(
                balance,
                listOf(s.name, amount(s.collected), amount(s.paid), signed(s.remaining)),
                listOf(Color.BLACK, Color.BLACK, Color.BLACK, remainingColor(s.remaining)),
                if (i % 2 == 1) STRIPE_BG else null,
                bold = false,
            )
        }
        val t = state.total
        items += Item.Row(
            balance,
            listOf("TOTAL", amount(t.collected), amount(t.paid), signed(t.remaining)),
            listOf(Color.BLACK, Color.BLACK, Color.BLACK, remainingColor(t.remaining)),
            TOTAL_BG,
            bold = true,
        )
        items += Item.Gap

        // Payments
        items += Item.Section("Payments")
        val rows = state.payments.sortedWith(compareBy({ it.date }, { it.id }))
        if (rows.isEmpty()) {
            items += Item.Note("No payments this month.")
        } else {
            val payments = Table(
                listOf(
                    Column("Date", 50f, rightAlign = false),
                    Column("Paid from", 110f, rightAlign = false),
                    Column("Paid to / note", 289f, rightAlign = false),
                    Column("Amount", 90f, rightAlign = true),
                ),
            )
            items += Item.Header(payments)
            rows.forEachIndexed { i, p ->
                items += Item.Row(
                    payments,
                    listOf(p.date.format(DayMonth), p.sourceName, p.note.replace(Regex("\\s+"), " ").trim(), amount(p.amount)),
                    List(4) { Color.BLACK },
                    if (i % 2 == 1) STRIPE_BG else null,
                    bold = false,
                )
            }
            items += Item.Row(
                payments,
                listOf("TOTAL", "", "", amount(rows.sumOf { it.amount })),
                List(4) { Color.BLACK },
                TOTAL_BG,
                bold = true,
            )
        }
        return items
    }

    /**
     * Splits items into pages. A table row that would cross the bottom margin moves to a new page,
     * which starts with that table's header row again. A section heading is kept with at least
     * its first two lines; a gap at the top of a page is dropped.
     */
    private fun paginate(items: List<Item>): List<List<Item>> {
        val bottom = PAGE_H - MARGIN - 2 * ROW_H // leave room for the footer
        val pages = mutableListOf<MutableList<Item>>()
        var current = mutableListOf<Item>()
        var y = MARGIN

        fun newPage() {
            pages += current
            current = mutableListOf()
            y = MARGIN
        }

        items.forEachIndexed { index, item ->
            val needed = when (item) {
                is Item.Section -> item.height + items.drop(index + 1).take(2).sumOf { it.height.toDouble() }.toFloat()
                else -> item.height
            }
            if (y + needed > bottom && current.isNotEmpty()) {
                newPage()
                if (item is Item.Gap) return@forEachIndexed
                if (item is Item.Row) {
                    current += Item.Header(item.table)
                    y += ROW_H
                }
            }
            current += item
            y += item.height
        }
        pages += current
        return pages
    }

    private fun drawRow(
        c: Canvas,
        y: Float,
        table: Table,
        cells: List<String>,
        colors: List<Int>,
        background: Int?,
        paint: Paint,
        fill: Paint,
        line: Paint,
    ) {
        val left = MARGIN
        val right = PAGE_W - MARGIN
        if (background != null) {
            fill.color = background
            c.drawRect(left, y, right, y + ROW_H, fill)
        }
        val base = y + ROW_H - 4.5f
        var x = left
        table.columns.forEachIndexed { i, col ->
            val p = if (colors[i] != paint.color) Paint(paint).apply { color = colors[i] } else paint
            val s = fit(cells[i], p, col.width - 6f)
            if (col.rightAlign) c.drawText(s, x + col.width - 3f - p.measureText(s), base, p)
            else c.drawText(s, x + 3f, base, p)
            x += col.width
        }
        c.drawLine(left, y + ROW_H, right, y + ROW_H, line)
    }

    private fun amount(v: Long): String = Money.format(v, symbol = false)

    private fun signed(v: Long): String = Money.formatSigned(v, symbol = false)

    private fun remainingColor(v: Long): Int = if (v < 0L) NEGATIVE else Color.BLACK

    private fun fit(s: String, p: Paint, width: Float): String {
        if (p.measureText(s) <= width) return s
        var out = s
        while (out.length > 1 && p.measureText("$out…") > width) out = out.dropLast(1)
        return "$out…"
    }
}
