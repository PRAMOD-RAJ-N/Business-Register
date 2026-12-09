package com.personal.businessbook.domain

/**
 * Calculator-style amount input: whole rupees joined with + and −, e.g. "2000+3000-500" = 4500.
 * Only addition and subtraction; no decimals. A trailing operator is ignored while typing.
 */
object AmountExpression {
    const val MAX_LENGTH = 40

    /** Keeps digits, + and -; drops a leading '+', replaces repeated operators with the last one, trims leading zeros. */
    fun sanitize(input: String): String {
        val out = StringBuilder()
        var digitsInNumber = 0
        for (raw in input) {
            val c = if (raw == '−' || raw == '–') '-' else raw
            when {
                c in '0'..'9' -> {
                    if (digitsInNumber >= Money.MAX_DIGITS) continue
                    // "0" followed by another digit: drop the leading zero.
                    if (digitsInNumber == 1 && out.last() == '0') {
                        out.setLength(out.length - 1)
                        digitsInNumber = 0
                    }
                    out.append(c)
                    digitsInNumber++
                }
                c == '+' || c == '-' -> {
                    if (out.isNotEmpty() && (out.last() == '+' || out.last() == '-')) out.setLength(out.length - 1)
                    if (out.isEmpty() && c == '+') continue
                    out.append(c)
                    digitsInNumber = 0
                }
            }
            if (out.length >= MAX_LENGTH) break
        }
        return out.toString()
    }

    /** True when the text is a sum (contains an operator after the first character). */
    fun isExpression(text: String): Boolean = text.drop(1).any { it == '+' || it == '-' }

    /** Result of the expression; empty or "-" alone = 0. */
    fun evaluate(text: String): Long {
        val s = sanitize(text)
        var total = 0L
        var sign = 1L
        var number = 0L
        var hasNumber = false
        for (c in s) {
            if (c in '0'..'9') {
                number = number * 10 + (c - '0')
                hasNumber = true
            } else {
                if (hasNumber) total += sign * number
                number = 0L
                hasNumber = false
                sign = if (c == '-') -1L else 1L
            }
        }
        if (hasNumber) total += sign * number
        return total
    }
}
