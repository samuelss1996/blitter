package es.soutullo.blitter.model

/** Writes and reads amounts of one currency. */
data class Money(
    val code: String,
    val symbol: String,
    val digits: Int,
    val decimal: Char,
    val group: Char,
    val symbolFirst: Boolean,
    val spaced: Boolean,
) {
    private val unit = pow10(digits)

    fun text(amount: Long): String {
        val gap = if (spaced) NBSP else ""
        val number = grouped(amount)
        return (if (amount < 0) "-" else "") + if (symbolFirst) "$symbol$gap$number" else "$number$gap$symbol"
    }

    /** Without symbol or groups, to edit it. */
    fun plain(amount: Long): String {
        val a = if (amount < 0) -amount else amount
        return (if (amount < 0) "-" else "") + a / unit + if (digits > 0) decimal + (a % unit).toString().padStart(digits, '0') else ""
    }

    private fun grouped(amount: Long): String {
        val (whole, rest) = plain(if (amount < 0) -amount else amount).let { it.substringBefore(decimal) to it.substringAfter(decimal, "") }
        return whole.reversed().chunked(3).joinToString(group.toString()).reversed() + if (digits > 0) "$decimal$rest" else ""
    }

    /**
     * Comma and dot are both accepted. The last one is the decimal mark if it is followed by one or two digits
     * (or three, in currencies that have them); if not, it separates thousands.
     */
    fun parse(text: String): Long {
        val clean = text.filter { it.isDigit() || it == ',' || it == '.' || it == '-' }
        val mark = clean.lastIndexOfAny(charArrayOf(',', '.'))
        val after = if (mark < 0) 0 else clean.length - mark - 1
        val isDecimal = mark >= 0 && after <= maxOf(2, digits)
        val whole = (if (isDecimal) clean.take(mark) else clean).filter { it.isDigit() }.trimStart('0').take(MAX_DIGITS)
        val cents = if (isDecimal) clean.drop(mark + 1).filter { it.isDigit() } else ""
        // One more digit than needed, to round.
        val fraction = cents.padEnd(digits + 1, '0').take(digits + 1).toLong()
        val value = ((whole.ifEmpty { "0" }).toLong() * unit + (fraction + 5) / 10).coerceAtMost(MAX)
        return if (clean.startsWith('-')) -value else value
    }

    /** The next amount without cents. In currencies without them, the next multiple of ten. */
    fun roundedUp(amount: Long): Long {
        val step = if (digits == 0) 10 else unit
        return (amount + step - 1).floorDiv(step) * step
    }

    /** How an amount of this one is written in [other]: 12.50 is 13 if it has no decimals. */
    fun changedTo(other: Money): (Long) -> Long {
        if (other.digits >= digits) return { (it * pow10(other.digits - digits)).coerceIn(-MAX, MAX) }
        val less = pow10(digits - other.digits)
        return { (if (it < 0) it - less / 2 else it + less / 2) / less }
    }

    companion object {
        const val NBSP = "\u00a0"
        private const val MAX_DIGITS = 9
        const val MAX = 999_999_999_999L
    }
}

/**
 * How to write a currency that is not the one of the phone. The [short] symbol is the one in its receipts: "$" and not "US$".
 * But where the [local] currency is written the same, it has to be told apart.
 */
fun foreignSymbol(code: String, long: String, short: String, local: Set<String>) = listOf(short, long).firstOrNull { it !in local } ?: code

fun pow10(n: Int): Long { var v = 1L; repeat(n) { v *= 10 }; return v }

/** 1250 is "12,5". */
fun percentText(hundredths: Int, decimal: Char): String {
    val rest = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
    return "${hundredths / 100}" + if (rest.isEmpty()) "" else "$decimal$rest"
}

/** From 0 to 100 %, in hundredths. */
fun parsePercent(text: String): Int {
    val clean = text.replace(',', '.').filter { it.isDigit() || it == '.' }
    val whole = clean.substringBefore('.').trimStart('0').take(4).ifEmpty { "0" }.toInt()
    val rest = clean.substringAfter('.', "").filter { it.isDigit() }.padEnd(2, '0').take(2).toInt()
    return (whole * 100 + rest).coerceAtMost(10_000)
}
