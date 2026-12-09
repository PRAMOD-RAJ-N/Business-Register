package com.personal.businessbook.domain

import kotlin.math.abs

/**
 * Amounts are whole rupees stored as [Long]. No floating point anywhere.
 */
object Money {
    /** Max digits accepted in an amount field: up to ₹99,99,99,999 (99 crore). */
    const val MAX_DIGITS = 10

    /** Groups a plain digit string the Indian way: 1234567 -> 12,34,567. */
    fun groupIndian(digits: String): String {
        if (digits.length <= 3) return digits
        val last3 = digits.takeLast(3)
        var rest = digits.dropLast(3)
        val parts = ArrayDeque<String>()
        while (rest.length > 2) {
            parts.addFirst(rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) parts.addFirst(rest)
        return parts.joinToString(",") + "," + last3
    }

    /** ₹1,23,456 or -₹1,225. */
    fun format(amount: Long, symbol: Boolean = true): String {
        val sign = if (amount < 0) "-" else ""
        val rupee = if (symbol) "₹" else ""
        return sign + rupee + groupIndian(abs(amount).toString())
    }

    /** Like [format] but positive values get a leading '+'. Used for differences. */
    fun formatSigned(amount: Long, symbol: Boolean = true): String =
        if (amount > 0) "+" + format(amount, symbol) else format(amount, symbol)

    /** Keeps only digits, limits length and drops leading zeros (a single "0" is kept). */
    fun sanitizeInput(text: String): String {
        val digits = text.filter { it in '0'..'9' }.take(MAX_DIGITS)
        if (digits.isEmpty()) return ""
        return digits.trimStart('0').ifEmpty { "0" }
    }

    /** Value of an amount field: plain number or a +/− sum ("2000+3000-500"). Empty counts as 0. */
    fun parse(text: String): Long = AmountExpression.evaluate(text)
}
