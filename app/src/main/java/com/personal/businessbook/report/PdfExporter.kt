package com.personal.businessbook.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.personal.businessbook.domain.Money
import com.personal.businessbook.ui.month.DayRow
import com.personal.businessbook.ui.month.MonthUiState
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Builds the monthly register as an A4 portrait PDF in a "bank statement" style: header block,
 * summary box, then one fully bordered table (wrapped column titles, numbers right-aligned).
 * Font size and column widths are chosen so every selected column fits the page width.
 * Uses Android's built-in PDF support (no extra libraries).
 */
object PdfExporter {

    private const val PAGE_W = 595f
    private const val PAGE_H = 842f
    private const val MARGIN = 24f
    private const val CONTENT_W = PAGE_W - 2 * MARGIN
    private const val PAD = 3.5f
    private const val MAX_FONT = 8.5f
    private const val MIN_FONT = 5.5f
    private const val FOOTER_H = 26f

    private val ACCENT = Color.rgb(57, 73, 171) // app indigo
    private val HEADER_BG = Color.rgb(232, 234, 246)
    private val TOTAL_BG = Color.rgb(232, 234, 246)
    private val GRID = Color.rgb(140, 140, 150)
    private val MUTED = Color.rgb(90, 90, 100)

    private val MonthName = DateTimeFormatter.ofPattern("MMMM yyyy")
    private val DayName = DateTimeFormatter.ofPattern("dd EEE")
    private val Today = DateTimeFormatter.ofPattern("dd MMM yyyy")

    /** Column titles offered in the "Columns in PDF" picker, in table order (Date is always included). */
    fun columnTitles(state: MonthUiState): List<String> = reportColumns(state).map { it.title }

    /**
     * @param selected indexes into [columnTitles] to include; null = all columns.
     */
    fun render(state: MonthUiState, out: OutputStream, businessName: String = "Daily Notes", selected: Set<Int>? = null) {
        val plan = plan(state, selected)
        val doc = PdfDocument()
        plan.pages.indices.forEach { index ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W.toInt(), PAGE_H.toInt(), index + 1).create())
            drawPage(page.canvas, plan, state, businessName, index)
            doc.finishPage(page)
        }
        doc.writeTo(out)
        doc.close()
    }

    /** What goes on which page. */
    internal class Plan(val columns: List<ReportColumn>, val rows: List<DayRow>, val pages: List<List<DayRow>>, internal val layout: Layout)

    internal fun plan(state: MonthUiState, selected: Set<Int>? = null): Plan {
        val all = reportColumns(state)
        val columns = all.filterIndexed { i, _ -> selected == null || i in selected }
        val rows = state.days.sortedBy { it.date }
        val layout = Layout.of(columns, rows)

        // Paginate: the first page has the header block and summary box above the table.
        val firstTop = MARGIN + 6f + 44f + summaryHeight() + 14f
        val laterTop = MARGIN + 6f + 22f
        val bottom = PAGE_H - MARGIN - FOOTER_H
        val pages = mutableListOf<List<DayRow>>()
        var remaining = rows
        var top = firstTop
        while (true) {
            val fit = ((bottom - top - layout.headerH) / layout.rowH).toInt().coerceAtLeast(1)
            // The TOTAL row must sit on the last page together with at least one day.
            if (remaining.size + 1 <= fit) { pages += remaining; break }
            val take = minOf(fit, remaining.size - 1).coerceAtLeast(1)
            pages += remaining.take(take)
            remaining = remaining.drop(take)
            top = laterTop
        }
        return Plan(columns, rows, pages, layout)
    }

    /** Draws page [index] of [plan] on [c] (a PDF page, or a bitmap in previews/tests). Units are PDF points. */
    internal fun drawPage(c: Canvas, plan: Plan, state: MonthUiState, businessName: String, index: Int) {
        val layout = plan.layout
        val columns = plan.columns
        val rows = plan.rows
        val pages = plan.pages
        val pageRows = pages[index]
        val generated = LocalDate.now().format(Today)
        val monthText = state.month.format(MonthName)
        val laterTop = MARGIN + 6f + 22f
        run {
            val p = Paints(layout.font)
            c.drawRect(0f, 0f, PAGE_W, 6f, p.fill(ACCENT))

            var y: Float
            if (index == 0) {
                c.drawText(fit(businessName.uppercase(), p.title, CONTENT_W - 120f), MARGIN, MARGIN + 22f, p.title)
                c.drawText("Monthly register · $monthText", MARGIN, MARGIN + 38f, p.subtitle)
                p.small.textAlign = Paint.Align.RIGHT
                c.drawText("Generated $generated", PAGE_W - MARGIN, MARGIN + 22f, p.small)
                c.drawText("${rows.size} ${if (rows.size == 1) "day" else "days"} recorded", PAGE_W - MARGIN, MARGIN + 38f, p.small)
                p.small.textAlign = Paint.Align.LEFT
                y = MARGIN + 50f
                drawSummary(c, y, state, p)
                y += summaryHeight() + 14f
            } else {
                c.drawText(fit("${businessName.uppercase()} — $monthText (continued)", p.subtitleBold, CONTENT_W), MARGIN, MARGIN + 20f, p.subtitleBold)
                y = laterTop
            }

            // Table header
            drawRowBox(c, y, layout.headerH, layout, p, HEADER_BG)
            var x = MARGIN
            layout.titles.forEachIndexed { i, lines ->
                val w = layout.widths[i]
                lines.forEachIndexed { li, line ->
                    val baseline = y + PAD + p.bold.textSize * (li + 1) * 1.15f
                    if (i == 0) c.drawText(line, x + PAD, baseline, p.bold)
                    else c.drawText(line, x + w - PAD - p.bold.measureText(line), baseline, p.bold)
                }
                x += w
            }
            y += layout.headerH

            // Day rows
            pageRows.forEach { r ->
                drawRowBox(c, y, layout.rowH, layout, p, null)
                drawCells(c, y, layout, p.text, r.date.format(DayName), columns.map { col -> cellText(col, col.value(r)) },
                    columns.map { col -> if (col.isDifference) diffColor(col.value(r)) else Color.BLACK })
                y += layout.rowH
            }

            // Total on the last page
            if (index == pages.lastIndex) {
                drawRowBox(c, y, layout.rowH, layout, p, TOTAL_BG)
                drawCells(c, y, layout, p.bold, "TOTAL", columns.map { cellText(it, it.total) },
                    columns.map { col -> if (col.isDifference) diffColor(col.total) else Color.BLACK })
                y += layout.rowH
                if (rows.isEmpty()) c.drawText("No entries this month.", MARGIN, y + 16f, p.small)
            }

            // Footer
            val fy = PAGE_H - MARGIN
            c.drawLine(MARGIN, fy - 14f, PAGE_W - MARGIN, fy - 14f, p.line(GRID, 0.5f))
            c.drawText("Daily Notes · $businessName · $monthText", MARGIN, fy, p.small)
            p.small.textAlign = Paint.Align.RIGHT
            c.drawText("Page ${index + 1} of ${pages.size}", PAGE_W - MARGIN, fy, p.small)
            p.small.textAlign = Paint.Align.LEFT
        }
    }

    // ---------- summary box ----------

    private fun summaryHeight() = 2 * 30f

    private fun drawSummary(c: Canvas, top: Float, state: MonthUiState, p: Paints) {
        val t = state.totals
        val items = listOf(
            "Business" to Money.format(t.business),
            "Expenses" to Money.format(t.expense),
            "Balance" to Money.format(t.balance),
            "Online total" to Money.format(t.upiTotal),
            "Cash" to Money.format(t.cash),
            "Online + Cash" to Money.format(t.received),
            "Difference" to Money.formatSigned(t.difference),
            "Other payments" to Money.format(t.otherTotal),
        )
        val cellW = CONTENT_W / 4
        val cellH = 30f
        items.forEachIndexed { i, (label, value) ->
            val x = MARGIN + (i % 4) * cellW
            val y = top + (i / 4) * cellH
            c.drawRect(x, y, x + cellW, y + cellH, p.fill(if (i / 4 == 0) Color.rgb(246, 247, 252) else Color.WHITE))
            c.drawRect(x, y, x + cellW, y + cellH, p.stroke(GRID, 0.6f))
            c.drawText(label, x + 6f, y + 11f, p.summaryLabel)
            val vp = if (label == "Difference") Paint(p.summaryValue).apply { color = diffColor(t.difference) } else p.summaryValue
            c.drawText(fit(value, vp, cellW - 12f), x + 6f, y + 24f, vp)
        }
    }

    // ---------- table ----------

    internal class Layout(
        val font: Float,
        val widths: List<Float>,
        val titles: List<List<String>>,
        val headerH: Float,
        val rowH: Float,
    ) {
        companion object {
            /** Picks the largest font (≤ 8.5pt) at which every column fits the page width. */
            fun of(columns: List<ReportColumn>, rows: List<DayRow>): Layout {
                val probe = Paints(MAX_FONT)
                val dateTexts = rows.map { it.date.format(DayName) } + "TOTAL" + "Date" + "30 Wed"
                val needed = mutableListOf(dateTexts.maxOf { probe.bold.measureText(it) } + 2 * PAD)
                columns.forEach { col ->
                    val values = rows.map { cellText(col, col.value(it)) } + cellText(col, col.total)
                    val valueW = values.maxOf { probe.bold.measureText(it) }
                    val wordW = col.title.split(" ").maxOf { probe.bold.measureText(it) }
                    needed += maxOf(valueW, wordW, probe.bold.measureText("0,000")) + 2 * PAD
                }
                val sum = needed.sum()
                val font = (MAX_FONT * minOf(1f, CONTENT_W / sum)).coerceAtLeast(MIN_FONT)
                var widths = needed.map { it * font / MAX_FONT }
                val total = widths.sum()
                widths = if (total < CONTENT_W) {
                    // Spread spare width over the amount columns so the table spans the page.
                    val extra = (CONTENT_W - total) / maxOf(1, columns.size)
                    widths.mapIndexed { i, w -> if (i == 0 || columns.isEmpty()) w else w + extra }
                        .let { ws -> if (columns.isEmpty()) listOf(CONTENT_W) else ws }
                } else {
                    widths.map { it * CONTENT_W / total } // only when even the smallest font is too big
                }
                val paints = Paints(font)
                val titles = (listOf("Date") + columns.map { it.title }).mapIndexed { i, t ->
                    wrap(t, paints.bold, widths[i] - 2 * PAD)
                }
                val lines = titles.maxOf { it.size }.coerceAtMost(3)
                val clipped = titles.map { it.take(3) }
                return Layout(
                    font = font,
                    widths = widths,
                    titles = clipped,
                    headerH = lines * font * 1.15f + 2 * PAD + 1f,
                    rowH = font * 1.15f + 2 * PAD + 2f,
                )
            }
        }
    }

    private fun drawRowBox(c: Canvas, y: Float, h: Float, layout: Layout, p: Paints, background: Int?) {
        if (background != null) c.drawRect(MARGIN, y, MARGIN + layout.widths.sum(), y + h, p.fill(background))
        val stroke = p.stroke(GRID, 0.6f)
        var x = MARGIN
        c.drawRect(MARGIN, y, MARGIN + layout.widths.sum(), y + h, stroke)
        layout.widths.dropLast(1).forEach { w ->
            x += w
            c.drawLine(x, y, x, y + h, stroke)
        }
    }

    private fun drawCells(c: Canvas, y: Float, layout: Layout, paint: Paint, first: String, values: List<String>, colors: List<Int>) {
        val baseline = y + (layout.rowH + paint.textSize * 0.72f) / 2f
        c.drawText(fit(first, paint, layout.widths[0] - 2 * PAD), MARGIN + PAD, baseline, paint)
        var x = MARGIN + layout.widths[0]
        values.forEachIndexed { i, v ->
            val w = layout.widths[i + 1]
            val p = if (colors[i] != paint.color) Paint(paint).apply { color = colors[i] } else paint
            val s = fit(v, p, w - 2 * PAD)
            c.drawText(s, x + w - PAD - p.measureText(s), baseline, p)
            x += w
        }
    }

    private fun cellText(col: ReportColumn, v: Long): String =
        if (col.isDifference) Money.formatSigned(v, symbol = false) else Money.format(v, symbol = false)

    /** Word-wraps a column title into lines that fit [width]; a single long word is truncated. */
    private fun wrap(title: String, p: Paint, width: Float): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        title.split(" ").filter { it.isNotEmpty() }.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (p.measureText(candidate) <= width || current.isEmpty()) current = candidate
            else { lines += current; current = word }
        }
        if (current.isNotEmpty()) lines += current
        return lines.map { fit(it, p, width) }.ifEmpty { listOf("") }
    }

    private class Paints(font: Float) {
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = font; color = Color.BLACK }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
        val subtitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = MUTED }
        val subtitleBold = Paint(subtitle).apply { typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = MUTED }
        val summaryLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 7.5f; color = MUTED }
        val summaryValue = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
        fun fill(color: Int) = Paint().apply { style = Paint.Style.FILL; this.color = color }
        fun stroke(color: Int, width: Float) = Paint().apply { style = Paint.Style.STROKE; this.color = color; strokeWidth = width }
        fun line(color: Int, width: Float) = Paint().apply { this.color = color; strokeWidth = width }
    }

    private fun diffColor(v: Long): Int = when {
        v == 0L -> Color.rgb(46, 125, 50)
        v < 0L -> Color.rgb(198, 40, 40)
        else -> Color.rgb(178, 106, 0)
    }

    private fun fit(s: String, p: Paint, width: Float): String {
        if (p.measureText(s) <= width) return s
        var out = s
        while (out.length > 1 && p.measureText("$out…") > width) out = out.dropLast(1)
        return "$out…"
    }
}
