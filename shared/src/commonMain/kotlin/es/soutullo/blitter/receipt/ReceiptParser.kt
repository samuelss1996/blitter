package es.soutullo.blitter.receipt

import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.pow10
import kotlin.math.abs

/** Finds the products, the charges and the total. [digits] are the decimals of the currency, and [before] what other photos of the same receipt had. */
class ReceiptParser(private val digits: Int, private val before: Receipt? = null) {
    /** With what is before. Many tilts read the same. */
    private val wholes = mutableMapOf<List<Pair<String, Long>>, Receipt>()
    private val Receipt.whole get() = if (before == null) this else wholes.getOrPut((lines + listOfNotNull(totalAt)).map { it.name to it.amount }) { before.plus(this, 1, ::receipt) }
    private val Receipt.isRight get() = total != null && whole.balanced

    fun parse(page: Page): Receipt {
        if (page.words.isEmpty()) return Receipt(null, emptyList(), emptyList(), null)
        // Straight first, and then more and more tilted to both sides, until the products add up to the total.
        val tilts = sequence { yield(0f); for (i in 1..20) { yield(i * STEP); yield(-i * STEP) } }
        val read = mutableListOf<Pair<Float, Receipt>>()
        rightOne(page, tilts.map { it to parse(page, it) }, read)?.let { return it }
        withoutWhatIsBeside(page)?.let { part -> rightOne(part, tilts.map { it to parse(part, it) }, read)?.let { return it } }
        return withTotalOfOther(read.map { it.second }) ?: closest(read, page)
    }

    /** The first one that adds up. If its total may be only of a part, it looks for the whole one with the other tilts. All go to [read]. */
    private fun rightOne(page: Page, all: Sequence<Pair<Float, Receipt>>, read: MutableList<Pair<Float, Receipt>>): Receipt? {
        val top = page.words.mapNotNull { w -> amount(w.text)?.takeIf { it.decimals }?.value }.maxOrNull() ?: 0
        val seen = mutableListOf<Pair<Float, Receipt>>()
        for ((tilt, receipt) in all) {
            seen += tilt to receipt
            read += tilt to receipt
            if (receipt.isRight && (!receipt.mayBePart || receipt.total!! >= top) && seen.none { it.second !== receipt && it.second.isRight }) return receipt
        }
        val (tilt, first) = seen.firstOrNull { it.second.isRight } ?: return null
        // The same products, but with more charges. A tip that was not there is only a suggestion.
        val right = seen.map { it.second }.filter { r -> r.isRight && r.items.map { it.amount } == first.items.map { it.amount } && (!r.hasTip || first.hasTip) }.maxBy { it.total!! }
        // The paper may be bent, and what is after have another tilt.
        for ((_, r) in seen) withWhatIsAfter(right, r.lines).let { if (it.total!! > right.total!!) return it }
        val more = right.moreAfter || right.mayBePart && seen.any { (other, r) -> abs(other - tilt) < STEP * 3.5f && r.totalAt?.name?.isOnlyTotal() == true && r.total!! > right.total!! }
        return if (more) right.copy(moreAfter = true) else right
    }

    /** With one tilt the products are right and with another one the total is. What comes after it, like the cash, looks like products. */
    private fun withTotalOfOther(read: List<Receipt>): Receipt? {
        val totals = read.filter { it.total != null }.distinctBy { it.total }
        // With less products than others, each name may have the price of the next line and add up by chance.
        val least = maxOf(2, read.filter { it.total != null }.maxOfOrNull { it.items.size } ?: 0)
        for (receipt in read) if (receipt.total == null) for (total in totals) for (size in receipt.items.size downTo (if (before == null) least else receipt.items.size)) {
            receipt.copy(items = receipt.items.take(size), total = total.total, totalAt = total.totalAt, mayBePart = total.mayBePart).let { if (it.isRight) return it }
        }
        return null
    }

    /** Some product was misread. More lines are not better if they are the ones after a total that was lost. */
    private fun closest(tilts: List<Pair<Float, Receipt>>, page: Page): Receipt {
        val read = tilts.map { it.second }
        // Without a total, a wrong tilt gives each name the price of the next line and nothing tells.
        if (read.all { it.total == null }) tiltOfNames(page)?.let { tilt -> return tilts.maxWith(compareBy({ it.second.items.size }, { -abs(it.first - tilt) })).second }
        val most = read.maxOf { it.items.size }
        val found = read.filter { (it.total ?: 0L) > 0 && it.items.size >= maxOf(most - LINES_AFTER_TOTAL, (most + 1) / 2) }.ifEmpty { read }
        return found.maxWith(compareBy<Receipt> { it.items.size }.thenByDescending { it.whole.error ?: 0L })
    }

    /** How tilted the words that are together are. */
    private fun tiltOfNames(page: Page): Float? {
        val words = page.words.sortedBy { it.left }
        return words.mapNotNull { a ->
            val height = a.bottom - a.top
            val middle = (a.top + a.bottom) / 2
            words.filter { b -> b.left >= a.right - height * page.ratio / 2 && b.left - a.right < height * page.ratio && abs((b.top + b.bottom) / 2 - middle) < height / 2 }
                .minByOrNull { it.left }?.let { b -> ((b.top + b.bottom) / 2 - middle) * page.ratio / ((b.left + b.right - a.left - a.right) / 2) }
        }.sorted().let { it.getOrNull(it.size / 2) }
    }

    /** Without other papers, or columns after the prices. Null if there is nothing there. */
    private fun withoutWhatIsBeside(page: Page): Page? {
        val end = page.words.filter { amount(it.text)?.decimals == true }.ifEmpty { page.words.filter { amount(it.text) != null } }.maxOfOrNull { it.right } ?: return null
        val words = page.words.filter { it.left < end }
        return if (words.size < page.words.size) page.copy(words = words) else null
    }

    private fun parse(page: Page, tilt: Float): Receipt {
        // Heights in the same unit as widths, so the tilt is an angle.
        val lines = rows(page.words.map { w ->
            val shift = tilt * (w.left + w.right) / 2
            Placed(w, w.top * page.ratio - shift, w.bottom * page.ratio - shift)
        }).map(::withSplitPrice)
        val right = page.words.maxOf { it.right }
        val left = page.words.minOf { it.left }
        val limit = left + (right - left) * 0.75f
        val receipt = parse(lines, limit)
        if (receipt.isRight) return receipt
        // "3 500" may be three of something at 500, or three thousand five hundred. The sum tells.
        val joined = lines.map { withThousands(it) }
        return if (joined == lines) receipt else parse(joined, limit).takeIf { it.isRight } ?: receipt
    }

    private fun parse(lines: List<List<Placed>>, limit: Float): Receipt {
        val prices = lines.map { priced(it, limit) }
        // With "12,50" around, a lonely "5" is a table or an address, not a price.
        val decimals = prices.count { it?.hasDecimals == true }
        val whole = prices.count { it?.hasDecimals == false }
        val valid = prices.map { it?.takeIf { p -> p.hasDecimals || decimals <= whole } }

        return receipt(title(lines, valid), valid.mapNotNull { it?.item })
    }

    /** What the [lines] with a price are. */
    fun receipt(title: String?, lines: List<ReadItem>): Receipt {
        val receipt = receipt(title, lines, offersAreProducts = false)
        // "Promo burger 9,90" is a product, but "Promo 9,90" may be what is taken off. The sum tells.
        return (if (receipt.balanced || lines.none { it.amount > 0 && it.name.has(DISCOUNT) }) receipt else receipt(title, lines, offersAreProducts = true).takeIf { it.balanced } ?: receipt).copy(lines = lines)
    }

    private fun receipt(title: String?, lines: List<ReadItem>, offersAreProducts: Boolean): Receipt {
        val items = mutableListOf<ReadItem>()
        val charges = mutableListOf<ReadCharge>()
        /** With what there is above each one. */
        val totals = mutableListOf<Receipt>()
        for (item in lines) when {
            item.name.isSubtotal() -> {}
            item.name.isTotal() -> totals += Receipt(title, items.toList(), charges.toList(), item.amount, item, mayBePart = item.name.isTotalOfAPart()).withoutIncludedTaxes()
            item.amount == 0L -> {}
            item.amount < 0 || item.name.has(DISCOUNT) && !offersAreProducts -> charges += ReadCharge(ChargeKind.DISCOUNT, item.copy(amount = -abs(item.amount)))
            item.name.has(SERVICE) -> charges += ReadCharge(ChargeKind.SERVICE, item)
            item.name.has(TAX) -> charges += ReadCharge(ChargeKind.TAX, item)
            else -> items += item
        }
        // "Total IVA" can come before the real one, so the first that is right wins.
        val first = totals.firstOrNull { it.balanced } ?: totals.firstOrNull { it.totalAt!!.name.isOnlyTotal() } ?: totals.firstOrNull() ?: return Receipt(title, items, charges, null)
        return withWhatIsAfter(first, lines)
    }

    /** "Total food 29,73", "Delivery 1,49", "Total 31,22": the real one is the last. */
    private fun withWhatIsAfter(first: Receipt, lines: List<ReadItem>): Receipt {
        if (!first.mayBePart) return first
        var receipt = first
        val between = mutableListOf<ReadItem>()
        for (line in lines.dropWhile { !it.name.isTotal() || it.amount != first.total }.drop(1)) when {
            line.name.isSubtotal() || line.amount == 0L -> {}
            // How it was paid, or how much they suggest to leave: there is nothing else to pay.
            line.name.has(TIP) || line.name.has(PAID) -> return receipt
            !line.name.isTotal() -> between += line
            !line.name.isOnlyTotal() || line.amount == receipt.total -> {}
            between.isNotEmpty() && receipt.total!! + between.sumOf { it.amount } == line.amount -> {
                val more = between.map { ReadCharge(kindOf(it.name, it.amount), it) }
                receipt = receipt.copy(charges = receipt.charges + more, total = line.amount, totalAt = line, moreAfter = false, mayBePart = line.name.isTotalOfAPart())
                between.clear()
            }
            line.amount > receipt.total!! -> receipt = receipt.copy(moreAfter = true)
        }
        return receipt
    }

    /** "Total food" may have more after it, but just "Total" is the end: what comes later is the cash, the points... */
    private fun String.isTotalOfAPart() = lowercase().replace(TOTAL, " ").split(NOT_LETTERS).any { it.length > 2 && it !in PLAIN }

    /** What a line is when it is known that it is not a product. */
    fun kindOf(name: String, amount: Long) = if (amount < 0) ChargeKind.DISCOUNT else if (name.has(TAX) && !name.has(SERVICE)) ChargeKind.TAX else ChargeKind.SERVICE

    private val Receipt.hasTip get() = charges.any { it.item.name.has(TIP) }

    private fun String.isSubtotal() = has(SUBTOTAL) || substringBefore(' ').let { it.length in 6..10 && lettersInCommon(it.lowercase(), "subtotal") >= 6 }

    /** Also with a letter that was misread, if there is not much more. */
    private fun String.isTotal() = has(TOTAL) || length <= 12 && substringBefore(' ').let { it.length in 4..6 && lettersInCommon(it.lowercase(), "total") >= 4 }

    private fun String.isOnlyTotal() = !has(TAX) && !has(DISCOUNT) && !has(SERVICE)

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

    /** "3 500" at the end is 3500. */
    private fun withThousands(row: List<Placed>) = joined(row, THOUSANDS, AFTER_THOUSANDS)

    /** The reader may split "12,50" in "12," and "50". */
    private fun withSplitPrice(row: List<Placed>) = joined(row, BEFORE_CENTS, CENTS)

    /** Joins the last two words, if they are like that and close enough. */
    private fun joined(row: List<Placed>, first: Regex, second: Regex): List<Placed> {
        val end = lastOfPrice(row)
        if (end < 1) return row
        val (a, b) = row[end - 1].word to row[end].word
        val letter = (b.right - b.left) / b.text.length
        if (!first.matches(a.text) || !second.matches(b.text) || b.left - a.right > letter * 2.2f) return row
        val both = Word(a.text + b.text, a.left, minOf(a.top, b.top), b.right, maxOf(a.bottom, b.bottom), minOf(a.confidence, b.confidence))
        return row.take(end - 1) + Placed(both, minOf(row[end - 1].top, row[end].top), maxOf(row[end - 1].bottom, row[end].bottom)) + row.drop(end + 1)
    }

    /** Some receipts print the currency, a letter or the percentage of the tax after the price. */
    private fun lastOfPrice(row: List<Placed>): Int {
        var end = row.lastIndex
        while (end >= 0) {
            val text = row[end].word.text.trim()
            val before = row.getOrNull(end - 1)?.word?.text
            val extra = text.length == 1 && (text[0].isLetter() || text[0] == '€') || text.uppercase() in CURRENCIES ||
                PERCENT.matches(text) && before != null && amount(before) != null
            if (!extra) break
            end--
        }
        return end
    }

    private class Priced(val item: ReadItem, val hasDecimals: Boolean)

    /** The rightmost price of the row and the text before it. */
    private fun priced(row: List<Placed>, limit: Float): Priced? {
        val end = lastOfPrice(row)
        if (end < 1 || row[end].word.right < limit) return null
        val price = amount(row[end].word.text) ?: return null
        var words = row.take(end).map { it.word }
        var negative = price.negative
        // A dash further away is from the name, or from the line below.
        words.last().let { if (it.text in MINUS) { negative = row[end].word.left - it.right < (row[end].word.right - row[end].word.left) * 0.6f; words = words.dropLast(1) } }
        if (words.lastOrNull()?.text in SYMBOLS) words = words.dropLast(1)
        if (words.isEmpty()) return null
        val used = row.take(end + 1).map { it.word }
        val name = withQuantityFirst(withoutZeros(words.map { it.text }))
        if (name.none { it.isLetter() }) return null
        return Priced(
            ReadItem(
                name, if (negative) -price.value else price.value,
                used.minOf { it.left }, used.minOf { it.top }, used.maxOf { it.right }, used.maxOf { it.bottom },
                amountDoubt = row[end].word.confidence < PRICE_CONFIDENCE,
                price = row[end].word,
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
        val m = PRICE.matchEntire(text.trim()) ?: PRICE.matchEntire(withDigits(text.trim()) ?: return null) ?: return null
        val whole = (m.groupValues[2].ifEmpty { m.groupValues[4] }).filter { it.isDigit() }
        val cents = m.groupValues[3].ifEmpty { m.groupValues[5] }
        // "1.250" is one thousand and something, unless the currency has three decimals.
        if (digits == 3 && cents.isEmpty() && m.groupValues[2].count { !it.isDigit() } == 1) return Amount(whole.toLong(), m.isNegative, true)
        val value = whole.toLong() * pow10(digits) + if (digits == 0) 0 else cents.padEnd(digits, '0').take(digits).ifEmpty { "0" }.toLong()
        return Amount(value, m.isNegative, cents.isNotEmpty())
    }

    /** "1l,8O" is 11,80. Only with a decimal part, which a word does not have. */
    private fun withDigits(text: String) = text.takeIf { LIKE_DIGITS.matches(it) && it.any { c -> c.isDigit() } }
        ?.map { when (it) { 'l', 'I', '|' -> '1'; 'O', 'o' -> '0'; '/' -> '7'; else -> it } }?.joinToString("")

    private val MatchResult.isNegative get() = groupValues[1].isNotEmpty() || groupValues[6].isNotEmpty()

    /** The name of the place: the first line with letters and almost no digits, above the products. */
    private fun title(rows: List<List<Placed>>, prices: List<Priced?>): String? {
        val first = prices.indexOfFirst { it != null }.let { if (it < 0) rows.size else it }
        return rows.take(minOf(first, 4)).map { r -> withoutZeros(r.map { it.word.text }).joinToString(" ").trim() }
            .firstOrNull { t -> t.count { it.isLetter() } >= 3 && t.count { it.isDigit() } <= 2 && t.length <= 40 }
    }

    private fun String.has(words: Regex) = words.containsMatchIn(lowercase())

    private companion object {
        const val STEP = 0.005f
        /** The cash, the change, the card... */
        const val LINES_AFTER_TOTAL = 4
        const val PRICE_CONFIDENCE = 0.55f
        val MINUS = listOf("-", "−", "–", "—")
        val SYMBOLS = listOf("€", "$", "£", "¥", "R$", "-", "−", "–")
        val CURRENCIES = setOf("EUR", "USD", "GBP", "JPY", "BRL", "MXN", "PLN", "ZŁ", "ZL", "KR", "CHF", "FT", "HUF", "KČ", "CZK", "LEI", "RON", "SEK", "NOK", "DKK", "TL", "TRY")
        val PERCENT = Regex("""\d{1,2}(?:[.,]\d{1,2})?%\p{L}?""")
        val THOUSANDS = Regex("""[-−–—]?(?:R?[€$£¥])?\d{1,3}""")
        val BEFORE_CENTS = Regex("""[-−–—]?(?:R?[€$£¥])?\d{1,4}[.,]""")
        val CENTS = Regex("""\d{2}[.,]?[-−–—]?""")
        val LIKE_DIGITS = Regex("""[-−–—]?(?:R?[€$£¥])?[\dlI|Oo]{1,4}[.,][\dlI|Oo/]{2}[.,]?[€$£¥]?""")
        val AFTER_THOUSANDS = Regex("""\d{3}(?:[.,]\d{2})?[.,]?""")
        val PRICE = Regex("""([-−–—]?)\s*(?:R?[€$£¥])?\s*(?:(\d{1,3}(?:[.,'’]\d{3})+)(?:[.,](\d{2}))?|(\d{1,7})(?:[.,](\d{1,2}))?)[.,]?\s*[€$£¥]?([-−–—]?)""")

        /** "8. 25%" */
        val BROKEN_NUMBER = Regex("""(\d[.,]) (\d)""")

        /** Whole words, in the languages with this alphabet that are most likely. */
        fun words(vararg words: String) = Regex("(^|[^\\p{L}])(${words.joinToString("|")})($|[^\\p{L}])")
        val SUBTOTAL = words("sub[- ]?total\\p{L}*", "sous[- ]?total", "zwischensumme", "subtotale", "net total", "total net", "base imp\\p{L}*\\.?", "total items", "total art[ií]culos", "suma parcial")
        val TOTAL = words("total", "totale", "totaal", "totalt", "gesamt", "gesamtbetrag", "summe", "suma", "razem", "összesen", "amount due", "balance due", "importe total", "a pagar", "a pagare", "zu zahlen")
        val TAX = words("tax", "taxes", "impuestos?", "impostos?", "iva", "i\\.v\\.a\\.?", "vat", "tva", "mwst", "ust", "gst", "hst", "pst", "cgst", "sgst", "igic", "btw", "moms", "icms", "ptu", "áfa")
        val SERVICE = words("service", "servicio", "servizo", "serviço", "servizio", "coperto", "cubierto", "couvert", "gratuity", "tip", "propina", "gorjeta", "svc", "obsługa", "taxa de serviço",
            "coste de gesti[oó]n", "custe de xesti[oó]n", "(?:gastos|coste|custo|gastos) d[eo] env[ií]o", "env[ií]o", "taxa de entrega", "delivery", "delivery fee", "shipping", "livraison", "liefergebühr", "consegna")
        val TIP = words("tip", "tips", "gratuity", "propina", "gorjeta", "trinkgeld", "pourboire", "mancia")
        val PAID = words("efectivo", "entregado", "recibido", "pagado", "cambio", "devoluci[oó]n", "tarjeta", "tarxeta", "cash", "change", "card", "paid", "tendered", "visa", "mastercard",
            "dinheiro", "numer[aá]rio", "troco", "cart[aã]o", "pago", "contanti", "resto", "carta", "esp[eè]ces", "rendu", "carte", "gegeben", "bar", "rückgeld", "karte")
        /** With "Total", they do not say that it is only of a part. */
        val PLAIN = setOf("eur", "euro", "euros", "usd", "gbp", "importe", "pagar", "factura", "ticket", "cuenta", "conta", "iva", "incl", "incluido", "incluído", "amount", "due", "bill", "general", "geral", "ttc")
        val NOT_LETTERS = Regex("[^\\p{L}]+")
        val DISCOUNT = words("discount", "descuento", "desconto", "dto\\.?", "dcto\\.?", "sconto", "remise", "rabatt?", "coupon", "cup[oó]n", "vale", "promo\\p{L}*", "zniżka")
    }
}
