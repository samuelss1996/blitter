package es.soutullo.blitter.receipt

import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.pow10
import kotlin.math.abs

/** Finds the products, the charges and the total. [digits] are the decimals of the currency. */
class ReceiptParser(private val digits: Int) {

    fun parse(page: Page): Receipt {
        if (page.words.isEmpty()) return Receipt(null, emptyList(), emptyList(), null)
        // Straight first, and then more and more tilted to both sides, until the products add up to the total.
        val tilts = sequence { yield(0f); for (i in 1..20) { yield(i * STEP); yield(-i * STEP) } }
        val read = mutableListOf<Receipt>()
        for (tilt in tilts) {
            val receipt = parse(page, tilt)
            if (receipt.balanced) return receipt
            read += receipt
        }
        return read.maxBy { it.items.size * 2 + if (it.total != null) 1 else 0 }
    }

    private fun parse(page: Page, tilt: Float): Receipt {
        // Heights in the same unit as widths, so the tilt is an angle.
        val lines = rows(page.words.map { w ->
            val shift = tilt * (w.left + w.right) / 2
            Placed(w, w.top * page.ratio - shift, w.bottom * page.ratio - shift)
        })
        val right = page.words.maxOf { it.right }
        val left = page.words.minOf { it.left }
        val limit = left + (right - left) * 0.75f
        val prices = lines.map { priced(it, limit) }
        // With "12,50" around, a lonely "5" is a table or an address, not a price.
        val decimals = prices.count { it?.hasDecimals == true }
        val whole = prices.count { it?.hasDecimals == false }
        val valid = prices.map { it?.takeIf { p -> p.hasDecimals || decimals <= whole } }

        val items = mutableListOf<ReadItem>()
        val charges = mutableListOf<ReadCharge>()
        var total: Long? = null
        for (line in valid) {
            if (line == null) continue
            val item = line.item
            if (item.name.has(TOTAL) && !item.name.has(SUBTOTAL)) { total = item.amount; break }
            when {
                item.amount == 0L || item.name.has(SUBTOTAL) -> {}
                item.amount < 0 || item.name.has(DISCOUNT) ->
                    charges += ReadCharge(ChargeKind.DISCOUNT, item.copy(amount = -abs(item.amount)))
                item.name.has(SERVICE) -> charges += ReadCharge(ChargeKind.SERVICE, item)
                item.name.has(TAX) -> charges += ReadCharge(ChargeKind.TAX, item)
                else -> items += item
            }
        }
        return Receipt(title(lines, valid), items, charges, total).withoutIncludedTaxes()
    }

    private class Placed(val word: Word, val top: Float, val bottom: Float) {
        val middle get() = (top + bottom) / 2
        val height get() = bottom - top
    }

    private fun rows(words: List<Placed>): List<List<Placed>> {
        val rows = mutableListOf<MutableList<Placed>>()
        for (w in words.sortedBy { it.middle }) {
            val row = rows.lastOrNull()?.takeIf { r ->
                abs(r.map { it.middle }.average() - w.middle) < r.map { it.height }.average() * 0.5
            }
            if (row != null) row += w else rows += mutableListOf(w)
        }
        return rows.map { r -> r.sortedBy { it.word.left } }
    }

    private class Priced(val item: ReadItem, val hasDecimals: Boolean)

    /** The rightmost price of the row and the text before it. */
    private fun priced(row: List<Placed>, limit: Float): Priced? {
        // Some receipts print a tax letter or the currency after the price.
        val end = row.indexOfLast { it.word.text.trim().let { t -> !(t.length == 1 && (t[0].isLetter() || t[0] == '€')) && t.uppercase() !in CURRENCIES } }
        if (end < 1 || row[end].word.right < limit) return null
        val price = amount(row[end].word.text) ?: return null
        var words = row.take(end).map { it.word }
        var negative = price.negative
        if (words.last().text in MINUS) { negative = true; words = words.dropLast(1) }
        if (words.lastOrNull()?.text in SYMBOLS) words = words.dropLast(1)
        if (words.isEmpty()) return null
        val used = row.take(end + 1).map { it.word }
        val name = withQuantityFirst(withoutZeros(words.map { it.text }))
        if (name.none { it.isLetter() }) return null
        return Priced(
            ReadItem(
                name, if (negative) -price.value else price.value,
                used.minOf { it.left }, used.minOf { it.top }, used.maxOf { it.right }, used.maxOf { it.bottom },
                nameDoubt = words.any { it.confidence < NAME_CONFIDENCE },
                amountDoubt = row[end].word.confidence < PRICE_CONFIDENCE,
            ),
            price.decimals,
        )
    }

    /** A zero inside a word, or alone between words in capitals, is an O. */
    private fun withoutZeros(words: List<String>) = words.mapIndexed { i, word ->
        fun capitals(at: Int) = words.getOrNull(at)?.let { w -> w.any { it.isLetter() } && w.none { it.isLowerCase() || it.isDigit() } } == true
        when {
            word == "0" -> if (capitals(i - 1) && capitals(i + 1)) "O" else word
            '0' in word && word.any { it.isLetter() } && word.all { it.isLetter() || it == '0' } ->
                word.mapIndexed { at, c -> if (c != '0') c else if (at > 0 && word.any { it.isLowerCase() }) 'o' else 'O' }.joinToString("")
            else -> word
        }
    }

    /** "Cerveza 3 2,50" (quantity and unit price before the total of the line) is "3 Cerveza". */
    private fun withQuantityFirst(words: List<String>): String {
        val text = words.toMutableList()
        while (text.size > 1 && (amount(text.last())?.decimals == true || text.last() in SYMBOLS)) text.removeAt(text.lastIndex)
        val hadUnitPrice = text.size < words.size
        val last = text.last().trim('x', 'X', '×')
        if (hadUnitPrice && text.size > 1 && last.toIntOrNull() in 1..99 && text.first().toIntOrNull() == null) {
            text.removeAt(text.lastIndex)
            while (text.size > 1 && text.last().lowercase() in listOf("x", "×")) text.removeAt(text.lastIndex)
            text.add(0, last)
        }
        return text.joinToString(" ").replace(BROKEN_NUMBER, "$1$2").trim(' ', '.', ':', '-', '_', '*')
    }

    private class Amount(val value: Long, val negative: Boolean, val decimals: Boolean)

    private fun amount(text: String): Amount? {
        val m = PRICE.matchEntire(text.trim()) ?: return null
        val whole = (m.groupValues[2].ifEmpty { m.groupValues[4] }).filter { it.isDigit() }
        val cents = m.groupValues[3].ifEmpty { m.groupValues[5] }
        val value = whole.toLong() * pow10(digits) + if (digits == 0) 0 else cents.padEnd(digits, '0').take(digits).ifEmpty { "0" }.toLong()
        return Amount(value, m.groupValues[1].isNotEmpty() || m.groupValues[6].isNotEmpty(), cents.isNotEmpty())
    }

    /** Where prices include taxes, the receipt also prints how much they are. They do not add to the total. */
    private fun Receipt.withoutIncludedTaxes(): Receipt {
        if (total == null || balanced || charges.none { it.kind != ChargeKind.DISCOUNT } || charges.size > 8) return this
        val extra = charges.filter { it.kind != ChargeKind.DISCOUNT }
        // The combination that keeps the most charges.
        val sets = (0 until (1 shl extra.size) - 1).sortedByDescending { it.countOneBits() }
        for (set in sets) {
            val keep = copy(charges = charges.filter { c -> val i = extra.indexOf(c); i < 0 || set and (1 shl i) != 0 })
            if (keep.balanced) return keep
        }
        return this
    }

    /** The name of the place: the first line with letters and almost no digits, above the products. */
    private fun title(rows: List<List<Placed>>, prices: List<Priced?>): String? {
        val first = prices.indexOfFirst { it != null }.let { if (it < 0) rows.size else it }
        return rows.take(minOf(first, 4)).map { r -> withoutZeros(r.map { it.word.text }).joinToString(" ").trim() }
            .firstOrNull { t -> t.count { it.isLetter() } >= 3 && t.count { it.isDigit() } <= 2 && t.length <= 40 }
    }

    private fun String.has(words: Regex) = words.containsMatchIn(lowercase())

    private companion object {
        const val STEP = 0.005f
        const val NAME_CONFIDENCE = 0.45f
        const val PRICE_CONFIDENCE = 0.55f
        val MINUS = listOf("-", "−", "–", "—")
        val SYMBOLS = listOf("€", "$", "£", "¥", "R$", "-", "−", "–")
        val CURRENCIES = setOf("EUR", "USD", "GBP", "JPY", "BRL", "MXN", "PLN", "ZŁ", "KR", "CHF")
        val PRICE = Regex("""([-−–—]?)\s*(?:R?[€$£¥])?\s*(?:(\d{1,3}(?:[.,'’]\d{3})+)(?:[.,](\d{2}))?|(\d{1,7})(?:[.,](\d{1,2}))?)[.,]?\s*[€$£¥]?([-−–—]?)""")

        /** "8. 25%" */
        val BROKEN_NUMBER = Regex("""(\d[.,]) (\d)""")

        /** Whole words, in the languages with this alphabet that are most likely. */
        fun words(vararg words: String) = Regex("(^|[^\\p{L}])(${words.joinToString("|")})($|[^\\p{L}])")
        val SUBTOTAL = words("sub[- ]?total\\p{L}*", "sous[- ]?total", "zwischensumme", "subtotale", "net total", "total net", "base imp\\p{L}*\\.?", "total items", "total art[ií]culos", "suma parcial")
        val TOTAL = words("total", "totale", "totaal", "totalt", "gesamt", "gesamtbetrag", "summe", "suma", "razem", "összesen", "amount due", "balance due", "importe total", "a pagar", "a pagare", "zu zahlen")
        val TAX = words("tax", "taxes", "impuestos?", "impostos?", "iva", "i\\.v\\.a\\.?", "vat", "tva", "mwst", "ust", "gst", "hst", "pst", "cgst", "sgst", "igic", "btw", "moms", "icms", "ptu", "áfa")
        val SERVICE = words("service", "servicio", "servizo", "serviço", "servizio", "coperto", "cubierto", "couvert", "gratuity", "tip", "propina", "gorjeta", "svc", "obsługa", "taxa de serviço")
        val DISCOUNT = words("discount", "descuento", "desconto", "dto\\.?", "dcto\\.?", "sconto", "remise", "rabatt?", "coupon", "cup[oó]n", "vale", "promo\\p{L}*", "zniżka")
    }
}
