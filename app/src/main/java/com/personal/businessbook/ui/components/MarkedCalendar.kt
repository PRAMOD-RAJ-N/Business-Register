package com.personal.businessbook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personal.businessbook.domain.Retention
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Colour of the "has data" dot under a day. */
val MarkDotColor = Color(0xFF2E7D32)

private val DayDescription: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy")
private val WeekDays = listOf("S", "M", "T", "W", "T", "F", "S")

/**
 * Month calendar where days that already hold data show a green dot, so the user can see which days
 * are filled before opening them. Today has a ring; the selected day is filled; dates outside the
 * kept months (or in the future) are greyed out and cannot be picked.
 *
 * @param marked days that get a dot.
 * @param markLabel legend text for the dot, e.g. "Entry saved".
 */
@Composable
fun MarkedCalendar(
    selected: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    marked: Set<LocalDate>,
    markLabel: String,
    keepMonths: Int,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
) {
    fun allowed(d: LocalDate) = Retention.isDateAllowed(d, today, keepMonths)
    val start = YearMonth.from(selected ?: today)
    // Saved as epoch month so it survives rotation.
    var monthIndex by rememberSaveable { mutableLongStateOf(start.year * 12L + start.monthValue - 1) }
    val month = YearMonth.of((monthIndex / 12).toInt(), (monthIndex % 12).toInt() + 1)
    val canPrev = allowed(month.minusMonths(1).atEndOfMonth())
    val canNext = allowed(month.plusMonths(1).atDay(1))

    Column(modifier.padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { monthIndex-- }, enabled = canPrev) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
            }
            Text(
                month.format(MonthTitle),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = { monthIndex++ }, enabled = canNext) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
            }
        }
        Row(Modifier.fillMaxWidth()) {
            WeekDays.forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                )
            }
        }
        // Sunday-first grid; blank cells before the 1st and after the last day.
        val lead = month.atDay(1).dayOfWeek.let { if (it == DayOfWeek.SUNDAY) 0 else it.value }
        val cells = lead + month.lengthOfMonth()
        val rows = (cells + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val dayNo = r * 7 + c - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (dayNo in 1..month.lengthOfMonth()) {
                            val date = month.atDay(dayNo)
                            DayCell(
                                date = date,
                                isSelected = date == selected,
                                isToday = date == today,
                                hasMark = date in marked,
                                markLabel = markLabel,
                                enabled = allowed(date),
                                onClick = { onSelect(date) },
                            )
                        }
                    }
                }
            }
        }
        val count = marked.count { YearMonth.from(it) == month }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(MarkDotColor))
            Spacer(Modifier.width(6.dp))
            Text(
                "$markLabel · $count ${if (count == 1) "day" else "days"} this month",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    hasMark: Boolean,
    markLabel: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val description = buildString {
        append(date.format(DayDescription))
        if (isToday) append(", today")
        if (hasMark) append(", ").append(markLabel.lowercase())
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(2.dp)
            .size(40.dp)
            .clip(CircleShape)
            .then(if (isSelected) Modifier.background(scheme.primary) else Modifier)
            .then(if (isToday && !isSelected) Modifier.border(1.dp, scheme.primary, CircleShape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                selected = isSelected
            }
            .alpha(if (enabled) 1f else 0.38f),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (hasMark || isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isSelected) scheme.onPrimary else scheme.onSurface,
            )
            Box(
                Modifier.padding(top = 1.dp).size(5.dp).clip(CircleShape)
                    .background(if (!hasMark) Color.Transparent else if (isSelected) scheme.onPrimary else MarkDotColor),
            )
        }
    }
}

/** Date picker dialog built on [MarkedCalendar]: days with data show a dot. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkedDatePickerDialog(
    initial: LocalDate,
    marked: Set<LocalDate>,
    markLabel: String,
    keepMonths: Int,
    onDismiss: () -> Unit,
    onPicked: (LocalDate) -> Unit,
    confirmLabel: String = "OK",
) {
    var picked by rememberSaveable { mutableStateOf(initial.toEpochDay()) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPicked(LocalDate.ofEpochDay(picked)) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        Column(Modifier.padding(top = 16.dp, bottom = 4.dp)) {
            Text(
                LocalDate.ofEpochDay(picked).format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            MarkedCalendar(
                selected = LocalDate.ofEpochDay(picked),
                onSelect = { picked = it.toEpochDay() },
                marked = marked,
                markLabel = markLabel,
                keepMonths = keepMonths,
            )
        }
    }
}
