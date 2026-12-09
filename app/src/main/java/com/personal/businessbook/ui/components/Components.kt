package com.personal.businessbook.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.businessbook.domain.Money
import com.personal.businessbook.ui.theme.AmountStyle
import com.personal.businessbook.ui.theme.BoldAmount
import com.personal.businessbook.ui.theme.differenceColor
import java.time.YearMonth
import java.time.format.DateTimeFormatter

val MonthTitle: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")

/** ◀ December 2026 ▶ — only the kept months can be reached. */
@Composable
fun MonthSelector(
    month: YearMonth,
    available: List<YearMonth>,
    onSelect: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
) {
    val older = month.minusMonths(1).takeIf { it in available }
    val newer = month.plusMonths(1).takeIf { it in available }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { older?.let(onSelect) }, enabled = older != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
        }
        // Tap the month name to jump to any kept month.
        var open by remember { mutableStateOf(false) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            TextButton(onClick = { open = true }, enabled = available.size > 1) {
                Text(
                    month.format(MonthTitle) + if (available.size > 1) "  ▾" else "",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                available.forEach { m ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                m.format(MonthTitle),
                                fontWeight = if (m == month) FontWeight.Bold else null,
                            )
                        },
                        onClick = { open = false; onSelect(m) },
                    )
                }
            }
        }
        IconButton(onClick = { newer?.let(onSelect) }, enabled = newer != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
        }
    }
}

/** Small labelled number card used in summaries. */
@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.titleMedium.merge(BoldAmount),
                color = valueColor,
                maxLines = 1,
            )
        }
    }
}

/** Label on the left, amount on the right. */
@Composable
fun AmountRow(label: String, amount: String, modifier: Modifier = Modifier, bold: Boolean = false, color: Color = Color.Unspecified) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.SemiBold else null,
            modifier = Modifier.weight(1f),
        )
        Text(
            amount,
            style = MaterialTheme.typography.bodyMedium.merge(if (bold) BoldAmount else AmountStyle),
            color = color,
        )
    }
}

/** "✓ Matched", "Short -₹500" or "Excess +₹300" in the right colour. */
@Composable
fun DifferenceLabel(diff: Long, modifier: Modifier = Modifier) {
    val text = when {
        diff == 0L -> "✓ Matched"
        diff < 0L -> "Short ${Money.formatSigned(diff)}"
        else -> "Excess ${Money.formatSigned(diff)}"
    }
    Text(
        text,
        modifier = modifier,
        color = differenceColor(diff),
        style = MaterialTheme.typography.labelLarge.merge(BoldAmount),
    )
}

/** Shows 18500 as 18,500 while the field keeps plain digits. */
object IndianGroupingTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val grouped = Money.groupIndian(raw)
        val origToTrans = IntArray(raw.length + 1)
        val transToOrig = IntArray(grouped.length + 1)
        var o = 0
        grouped.forEachIndexed { t, c ->
            transToOrig[t] = o
            if (c != ',') {
                origToTrans[o] = t
                o++
            }
        }
        origToTrans[raw.length] = grouped.length
        transToOrig[grouped.length] = raw.length
        return TransformedText(AnnotatedString(grouped), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = origToTrans[offset.coerceIn(0, raw.length)]
            override fun transformedToOriginal(offset: Int) = transToOrig[offset.coerceIn(0, grouped.length)]
        })
    }
}

/** Rupee amount field: digits only, number keypad, Indian grouping. Empty = 0. */
@Composable
fun AmountField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(Money.sanitizeInput(it)) },
        label = { Text(label) },
        prefix = { Text("₹ ") },
        placeholder = { Text("0") },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.merge(AmountStyle),
        visualTransformation = IndianGroupingTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 16.dp, bottom = 6.dp),
    )
}

@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
