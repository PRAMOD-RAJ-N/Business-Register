package com.personal.businessbook.report

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.personal.businessbook.domain.Money
import com.personal.businessbook.ui.month.MonthUiState
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Builds an A4 landscape PDF of one month, using Android's built-in PDF support (no extra libraries). */
object PdfExporter {

    private const val PAGE_W = 842
    private const val PAGE_H = 595
    private const val MARGIN = 28f
    private const val ROW_H = 16f
    private const val DATE_W = 52f
    private val MonthName = DateTimeFormatter.ofPattern("MMMM yyyy")
    private val DayName = DateTimeFormatter.ofPattern("dd EEE")
    private val Today = DateTimeFormatter.ofPattern("dd MMM yyyy")

    fun write(context: Context, state: MonthUiState): File {
        val columns = reportColumns(state)
        val rows = state.days.sortedBy { it.date }
        val colW = (PAGE_W - 2 * MARGIN - DATE_W) / columns.size
        val fontSize = (colW / 6.5f).coerceIn(6f, 9f)

        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = fontSize; color = Color.BLACK }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        val title = Paint(bold).apply { textSize = 16f }
        val small = Paint(text).apply { textSize = 9f; color = Color.DKGRAY }
        val fill = Paint().apply { style = Paint.Style.FILL }
        val line = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.5f }

        val tableTop = MARGIN + 52f
        val rowsPerPage = ((PAGE_H - tableTop - MARGIN - 2 * ROW_H) / ROW_H).toInt()
        val pages = rows.chunked(rowsPerPage).ifEmpty { listOf(emptyList()) }

        val doc = PdfDocument()
        pages.forEachIndexed { pageIndex, pageRows ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageIndex + 1).create())
            val c = page.canvas
            val t = state.totals
            c.drawText("Business Book — ${state.month.format(MonthName)}", MARGIN, MARGIN + 12f, title)
            c.drawText(
                "Business ${Money.format(t.business)}   Expenses ${Money.format(t.expense)}   " +
                    "Balance ${Money.format(t.balance)}   UPI + Cash ${Money.format(t.received)}   " +
                    "Difference ${Money.formatSigned(t.difference)}   Other payments ${Money.format(t.otherTotal)}",
                MARGIN, MARGIN + 30f, small,
            )

            var y = tableTop
            fun rowBg(color: Int) {
                fill.color = color
                c.drawRect(MARGIN, y, PAGE_W - MARGIN, y + ROW_H, fill)
            }
            fun cells(first: String, values: List<String>, paint: Paint, colors: List<Int>? = null) {
                val base = y + ROW_H - 4.5f
                c.drawText(first, MARGIN + 3f, base, paint)
                values.forEachIndexed { i, v ->
                    val right = MARGIN + DATE_W + colW * (i + 1) - 3f
                    val p = if (colors != null) Paint(paint).apply { color = colors[i] } else paint
                    c.drawText(fit(v, p, colW - 6f), right - p.measureText(fit(v, p, colW - 6f)), base, p)
                }
                c.drawLine(MARGIN, y + ROW_H, PAGE_W - MARGIN, y + ROW_H, line)
                y += ROW_H
            }

            rowBg(Color.rgb(222, 224, 255))
            cells("Date", columns.map { it.title }, bold)
            pageRows.forEachIndexed { i, r ->
                if (i % 2 == 1) rowBg(Color.rgb(245, 245, 250))
                val values = columns.map { col ->
                    val v = col.value(r)
                    if (col.isDifference) Money.formatSigned(v, symbol = false) else Money.format(v, symbol = false)
                }
                val colors = columns.map { col -> if (col.isDifference) diffColor(col.value(r)) else Color.BLACK }
                cells(r.date.format(DayName), values, text, colors)
            }
            if (pageIndex == pages.lastIndex) {
                rowBg(Color.rgb(224, 224, 249))
                cells(
                    "TOTAL",
                    columns.map { col -> if (col.isDifference) Money.formatSigned(col.total, false) else Money.format(col.total, false) },
                    bold,
                    columns.map { col -> if (col.isDifference) diffColor(col.total) else Color.BLACK },
                )
            }
            drawFooter(c, "Generated ${LocalDate.now().format(Today)} · Page ${pageIndex + 1} of ${pages.size}", small)
            doc.finishPage(page)
        }

        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "BusinessBook-${state.month}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun share(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share report"))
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

    private fun drawFooter(c: Canvas, s: String, p: Paint) {
        c.drawText(s, MARGIN, PAGE_H - MARGIN / 2, p)
    }
}
