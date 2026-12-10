package com.personal.businessbook.ui.components

import androidx.compose.ui.graphics.luminance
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.personal.businessbook.domain.AmountExpression
import com.personal.businessbook.ui.theme.LocalStatusColors
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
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

/** Shows 18500 as 18,500 (and each number in a sum) while the field keeps plain digits. */
object IndianGroupingTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        // Group each number separately: 200000+3000 -> 2,00,000+3,000
        val grouped = Regex("\\d+").replace(raw) { Money.groupIndian(it.value) }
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

/**
 * Rupee amount field that works like a calculator: digits with + and − ("2000+3000-500" = ₹4,500).
 * Small + / − buttons appear while the field is focused, so any keyboard works.
 * Negative results are shown in red; when [allowNegative] is false they are flagged as an error.
 */
@Composable
fun AmountField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
    allowNegative: Boolean = false,
    /** Smaller single-line look for list rows: [label] becomes the placeholder, smaller text and +/− buttons. */
    compact: Boolean = false,
) {
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    val result = AmountExpression.evaluate(value)
    val negative = result < 0
    val error = negative && !allowNegative

    fun update(newValue: TextFieldValue) {
        val clean = AmountExpression.sanitize(newValue.text)
        val cursor = if (clean == newValue.text) newValue.selection else TextRange(clean.length)
        field = TextFieldValue(clean, cursor)
        if (clean != value) onValueChange(clean)
    }

    fun insertOperator(op: Char) {
        val sel = field.selection
        update(TextFieldValue(field.text.substring(0, sel.min) + op + field.text.substring(sel.max), TextRange(sel.min + 1)))
    }

    OutlinedTextField(
        value = field,
        onValueChange = ::update,
        label = if (compact) null else ({ Text(label) }),
        prefix = { Text("₹ ", style = if (compact) MaterialTheme.typography.bodyMedium else LocalTextStyle.current) },
        placeholder = { Text(if (compact) label else "0", style = if (compact) MaterialTheme.typography.bodyMedium else LocalTextStyle.current) },
        singleLine = true,
        isError = error,
        textStyle = (if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge).merge(AmountStyle).let {
            if (negative) it.copy(color = LocalStatusColors.current.short) else it
        },
        supportingText = when {
            error -> ({ Text("Can't be negative (= ${Money.format(result)})") })
            AmountExpression.isExpression(value) -> ({ Text("= ${Money.format(result)}", style = BoldAmount) })
            else -> null
        },
        trailingIcon = if (focused) ({
            val w = if (compact) 30.dp else 40.dp
            val style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge
            Row {
                TextButton(onClick = { insertOperator('+') }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(w)) {
                    Text("+", style = style)
                }
                TextButton(onClick = { insertOperator('-') }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(w)) {
                    Text("−", style = style)
                }
            }
        }) else null,
        visualTransformation = IndianGroupingTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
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

/** Background and text colour used to highlight Advance expense details (amber, readable in light and dark). */
object AdvanceColors {
    val background: Color
        @Composable get() = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFF4A3B00) else Color(0xFFFFF0C2)
    val content: Color
        @Composable get() = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFFFFD15C) else Color(0xFF8A5200)
}

/** Small "ADVANCE" tag. */
@Composable
fun AdvanceTag(modifier: Modifier = Modifier) {
    Text(
        "ADVANCE",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = AdvanceColors.content,
        modifier = modifier,
    )
}

/** Single-choice chips for payment options (Cash, Online transfer, Cheque…). Turned-off options show "(off)". */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PayMethodChips(
    methods: List<com.personal.businessbook.data.Account>,
    selectedId: Long?,
    onClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        methods.forEach { m ->
            androidx.compose.material3.FilterChip(
                selected = m.id == selectedId,
                onClick = { onClick(m.id) },
                label = { Text(if (m.isActive) m.name else "${m.name} (off)") },
            )
        }
    }
}
