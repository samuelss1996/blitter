package es.soutullo.blitter

import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.receipt.Page
import es.soutullo.blitter.receipt.Receipt
import es.soutullo.blitter.receipt.ReceiptParser
import es.soutullo.blitter.receipt.Word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Places the words like a printer would. [tilt] turns the paper. */
fun page(vararg lines: String, tilt: Float = 0f): Page {
    val columns = 40
    val height = lines.size * 2f
    val ratio = height / columns
    val words = lines.flatMapIndexed { row, line ->
        val text = if ("|" in line) line.substringBefore("|").trimEnd().let { it + line.substringAfter("|").trim().padStart(columns - it.length) } else line
        Regex("""\S+""").findAll(text).map { m ->
            val left = m.range.first.toFloat() / columns
            val right = (m.range.last + 1f) / columns
            val shift = tilt * (left + right) / 2 / ratio
            Word(m.value, left, row * 2 / height + shift, right, (row * 2 + 1.4f) / height + shift)
        }.toList()
    }
    return Page(words, ratio)
}

class ReceiptTest {
    private fun read(vararg lines: String, digits: Int = 2, tilt: Float = 0f): Receipt = ReceiptParser(digits).parse(page(*lines, tilt = tilt))

    @Test
    fun simple() {
        val r = read("CASA PEPA", "24/12/2026 21:12", "Mesa 5", "Ensalada mixta | 8,50", "2 Pulpo a feira | 33,00", "TOTAL | 41,50")
        assertEquals(listOf("Ensalada mixta" to 850L, "2 Pulpo a feira" to 3_300L), r.items.map { it.name to it.amount })
        assertEquals("CASA PEPA", r.name)
        assertTrue(r.balanced)
    }

    @Test
    fun taxServiceAndSubtotal() {
        val r = read("Burger | 12.50", "Tea | $3.25", "Subtotal | 15.75", "Service 10% | 1.58", "Tax | 1.30", "TOTAL | $18.63")
        assertEquals(listOf(ChargeKind.SERVICE to 158L, ChargeKind.TAX to 130L), r.charges.map { it.kind to it.item.amount })
        assertTrue(r.balanced)
    }

    @Test
    fun chargesAfterAFirstTotal() {
        val r = read("Pizza | 9,50", "Agua | 2,00", "Subtotal | 11,50", "Total de comida y bebida | 11,50", "Coste de gestión (Imp. incl.) | 0,75", "Gastos de envío | 1,50", "Total | 13,75", "Tarjeta | 13,75")
        assertEquals(1_375L, r.total)
        assertEquals(listOf(ChargeKind.SERVICE to 75L, ChargeKind.SERVICE to 150L), r.charges.map { it.kind to it.item.amount })
        assertEquals(listOf("Pizza", "Agua"), r.items.map { it.name })
        assertTrue(r.balanced && !r.moreAfter)
        // Something is missing in the middle: it may not be the real total.
        assertTrue(read("Pizza | 9,50", "Agua | 2,00", "Total de comida | 11,50", "Gastos de envío", "Total | 13,75").moreAfter)
    }

    @Test
    fun whatComesAfterTheTotalIsNotMore() {
        val cash = read("Pan | 10,00", "Vino | 12,00", "TOTAL | 22,00", "Efectivo | 50,00", "Cambio | 28,00")
        assertEquals(2_200L, cash.total)
        assertTrue(cash.balanced && cash.charges.isEmpty())
        // What it would be if they left that.
        val tip = read("Burger | 10.00", "Beer | 12.00", "TOTAL | 22.00", "Suggested tip 10% | 2.20", "Total with tip | 24.20")
        assertEquals(2_200L, tip.total)
        assertTrue(tip.balanced && tip.charges.isEmpty())
    }

    /** Two readings are enough: a higher amount after a plain "Total" does not mean that something is missing. */
    @Test
    fun aPlainTotalIsTheEnd() {
        for (after in listOf(
            listOf("Cambio | 28,00", "Total entregado | 50,00"), listOf("Total entregado | 50,00", "Cambio | 28,00"), listOf("Entregado | 50,00", "Efectivo | 50,00"),
            listOf("Saldo anterior | 61,00", "Saldo total | 63,20"), listOf("10% | 2,20", "Total | 24,20"), listOf("IVA 10% | 2,00", "Total | 22,00"),
        )) for (total in listOf("TOTAL", "Total a pagar", "TOTAL EUR")) {
            val r = read("Pan de molde | 10,00", "Vino tinto | 12,00", "$total | 22,00", *after.toTypedArray())
            assertEquals(2_200L, r.total, "$total $after")
            assertTrue(r.balanced && !r.moreAfter && r.charges.isEmpty(), "$total $after")
        }
    }

    @Test
    fun signsThatAreNotThere() {
        // The end of a name that was cut, not a discount.
        assertEquals(listOf(349L, 200L), read("YOGUR NATURAL -  | 3,49", "PAN | 2,00", "TOTAL | 5,49").items.map { it.amount })
        // A seven that looks like a bar.
        assertEquals(1_970L, read("Pulpo | 19,/0", "Pan | 1,00", "TOTAL | 20,70").items.first().amount)
        // A letter of the total that was misread.
        assertEquals(549L, read("Yogur | 3,49", "Pan | 2,00", "Tota1 | 5,49").total)
    }

    @Test
    fun totalOfTheTaxesBeforeTheTotal() {
        val r = read("Pan | 10,00", "Vino | 12,00", "Total IVA | 2,00", "TOTAL | 22,00", "Efectivo | 50,00", "Total entregado | 50,00")
        assertEquals(2_200L, r.total)
        assertTrue(r.balanced)
        // Also when the sum is not right.
        val wrong = read("Pan | 10,00", "Vino | 19,00", "Total IVA | 2,00", "TOTAL | 22,00", "Total entregado | 50,00")
        assertEquals(2_200L to 2, wrong.total to wrong.items.size)
        assertEquals(2_200L, read("Pan | 10,00", "Vino | 19,00", "Total IVA incluido | 22,00").total)
    }

    @Test
    fun offersCanBeProductsOrDiscounts() {
        val product = read("Promo burger | 9,90", "Agua | 2,00", "Total | 11,90")
        assertEquals(2, product.items.size)
        assertTrue(product.balanced && product.charges.isEmpty())
        val discount = read("Burger | 9,90", "Agua | 2,00", "Promo | 2,00", "Total | 9,90")
        assertEquals(ChargeKind.DISCOUNT to -200L, discount.charges.single().let { it.kind to it.item.amount })
        assertTrue(discount.balanced)
    }

    @Test
    fun longReceiptWithTaxesIncluded() {
        val start = read("Pan | 10,00", "Vino | 12,00")
        val same = read("Pan | 10,00", "Vino | 12,00")
        val end = read("Vino | 12,00", "Queso | 8,00", "IVA | 3,00", "Total | 30,00")
        val all = start.plus(same, 1).plus(end, 2)
        assertTrue(all.balanced && all.charges.isEmpty())
        // Each product keeps the number of its photo, even if one of them did not add anything.
        assertEquals(listOf(0, 0, 2), all.items.map { it.photo })
    }

    @Test
    fun threeDecimals() = assertEquals(listOf(12_500L, 1_250), read("Mechoui | 12,500", "Thé | 1,250", "Total | 13,750", digits = 3).items.map { it.amount })

    @Test
    fun printedTipIsService() {
        val r = read("Tacos | 100.00", "IVA | 16.00", "Propina 10% | 10.00", "Total | 126.00")
        assertEquals(listOf(ChargeKind.TAX, ChargeKind.SERVICE), r.charges.map { it.kind })
        assertTrue(r.balanced)
    }

    @Test
    fun taxesAlreadyIncluded() {
        val r = read("Café | 1,50", "Tostada | 2,50", "Base imponible | 3,64", "IVA 10% | 0,36", "TOTAL | 4,00")
        assertTrue(r.charges.isEmpty())
        assertTrue(r.balanced)
    }

    @Test
    fun discounts() {
        val r = read("Menú | 15,00", "Vino | 8,00", "Descuento socio | -2,50", "Vale | 1,00-", "Dto. | 0,50", "Total | 19,00")
        assertEquals(listOf(-250L, -100L, -50L), r.charges.map { it.item.amount })
        assertTrue(r.charges.all { it.kind == ChargeKind.DISCOUNT })
        assertTrue(r.balanced)
    }

    @Test
    fun oddPrices() {
        assertTrue(read("Queso | 8.45.", "Pan | 10.10.", "Total | 18.55.").balanced)
        assertTrue(read("Ramen | 1,200", "Té | 750", "Total | 1,950", digits = 0).balanced)
        assertTrue(read("Boda | 1.234,50", "Pan | 1,00", "Total | 1.235,50").balanced)
        assertTrue(read("Leche | 1,00 A", "Pan | 2,00 B", "Total | 3,00 EUR").balanced)
    }

    @Test
    fun whatComesAfterThePrice() {
        val taxes = read("Tostada | 2,80 10%", "Vino | 3,00 21%", "Pan | 1,00 5,5%", "Total | 6,80")
        assertEquals(listOf("Tostada" to 280L, "Vino" to 300L, "Pan" to 100L), taxes.items.map { it.name to it.amount })
        assertTrue(taxes.balanced)
        assertTrue(read("Sör | 900 Ft", "Leves | 1500 Ft", "Összesen | 2400 Ft").balanced)
        // A percentage without a price is not a price.
        assertTrue(read("Pan | 1,00", "Vino | 3,00", "Descuento | 10%", "Total | 4,00").balanced)
        assertEquals(listOf(-40L), read("Pan | 1,00", "Vino | 3,00", "Descuento 10% | -0,40", "Total | 3,60").charges.map { it.item.amount })
    }

    @Test
    fun thousandsWithASpace() {
        val r = read("Gulyás | 2 450 Ft", "Sör | 900 Ft", "Összesen | 3 350 Ft")
        assertEquals(listOf("Gulyás" to 245_000L, "Sör" to 90_000L), r.items.map { it.name to it.amount })
        assertTrue(r.balanced)
        assertTrue(read("Boda | 1 234,50", "Pan | 1,00", "Total | 1 235,50").balanced)
        // The sum tells if it is a quantity.
        val quantity = read("Ramen | 2 900", "Té | 1 300", "Total | 1200", digits = 0)
        assertEquals(listOf(900L, 300L), quantity.items.map { it.amount })
        assertTrue(quantity.balanced)
    }

    @Test
    fun badlyReadPrices() {
        val r = read("Pizza | 11,50", "Lacón | 1l,80", "Caldo | O,5O", "Dto. pizza | -3, 00", "Total | 20,80")
        assertEquals(listOf(1_150L, 1_180, 50), r.items.map { it.amount })
        assertEquals(-300L, r.charges.single().item.amount)
        assertTrue(r.balanced)
        // Words are not prices.
        assertTrue(read("Pan | 1,00", "Vino | 3,00", "Solo | lo", "Mesa 4, 12 | Oo", "Total | 4,00").balanced)
    }

    @Test
    fun anotherPaperBeside() {
        val receipt = page("Caldo | 4,50", "Lacón | 11,80", "Total | 16,30")
        fun beside(vararg words: Word) = ReceiptParser(2).parse(Page(receipt.words.map { it.copy(left = it.left * 0.6f, right = it.right * 0.6f) } + words, receipt.ratio))
        assertTrue(beside(Word("La", 0.8f, 0.05f, 0.85f, 0.2f), Word("cocina", 0.86f, 0.05f, 0.99f, 0.2f), Word("cierra", 0.8f, 0.4f, 0.95f, 0.55f)).balanced)
        assertTrue(beside(Word("Wifi", 0.8f, 0.9f, 0.95f, 1f)).balanced)
    }

    @Test
    fun quantityAfterTheName() {
        val r = read("Cerveza 3 2,50 | 7,50", "Agua x2 1,00 | 2,00", "7 Up | 1,50", "Total | 11,00")
        assertEquals(listOf("3 Cerveza", "2 Agua", "7 Up"), r.items.map { it.name })
        assertTrue(r.balanced)
    }

    @Test
    fun zerosThatAreLetters() {
        val r = read("BAR 0 PEIRAO", "B0cadillo | 4,00", "CAFE D0BLE | 1,50", "Coca Cola 0 | 2,00", "Tax 8. 25% | 0,00", "T0TAL | 7,50")
        assertEquals("BAR O PEIRAO", r.name)
        assertEquals(listOf("Bocadillo", "CAFE DOBLE", "Coca Cola 0"), r.items.map { it.name })
        assertTrue(r.balanced)
    }

    @Test
    fun tilted() = listOf(-0.08f, -0.03f, 0.04f, 0.09f).forEach { tilt ->
        assertTrue(read("Uno | 1,00", "Dos | 2,00", "Tres | 3,00", "Cuatro | 4,00", "Total | 10,00", tilt = tilt).balanced, "$tilt")
    }

    /** With another tilt each name goes with the price of the next line, and a total between blank lines with none. */
    @Test
    fun keepsTheTotalWhenAProductIsMisread() {
        val r = read(
            "Pan | 1,00", "Vino | 12,00", "Pulpo | 19,00", "Queso | 7,00", "", "TOTAL | 38,00", "",
            "V. comercio | 38,00", "Efectivo | 50,00", "Entregado | 50,00", "Cambio | 12,00",
        )
        assertEquals(3_800L, r.total)
        assertEquals(listOf("Pan", "Vino", "Pulpo", "Queso"), r.items.map { it.name })
        assertFalse(r.balanced)
    }

    @Test
    fun doesNotHideWhatIsWrong() {
        assertFalse(read("Uno | 1,00", "Dos | 2,00", "Total | 5,00").balanced)
        assertNull(read("Uno | 1,00", "Dos | 2,00").total)
        assertTrue(read("Hola", "mundo").items.isEmpty())
        assertTrue(ReceiptParser(2).parse(Page(emptyList(), 1f)).items.isEmpty())
    }

    @Test
    fun twoPhotos() {
        val top = read("Uno | 1,00", "Dos | 2,00", "Tres | 3,00")
        val bottom = read("D0s | 2,00", "Tres | 3,00", "Cuatro | 4,00", "Total | 10,00")
        val all = top.plus(bottom, 1)
        assertEquals(listOf("Uno", "Dos", "Tres", "Cuatro"), all.items.map { it.name })
        assertEquals(listOf(0, 0, 0, 1), all.items.map { it.photo })
        assertTrue(all.balanced)
        // Without anything in common, all of it is kept.
        assertEquals(5, top.plus(read("Dos | 2,00", "Seis | 6,00", "Total | 14,00"), 1).items.size)
    }

    private fun joined(vararg photos: Array<String>) = photos.drop(1).foldIndexed(read(*photos[0])) { i, all, photo -> all.plus(ReceiptParser(2, all).parse(page(*photo)), i + 1) }
    private fun Receipt.has(vararg amounts: Long) { assertEquals(amounts.toList(), items.map { it.amount }); assertTrue(balanced) }

    @Test
    fun aLineReadInTwoWays() {
        // The price is wrong in the first one, and then in the second one. The sum tells.
        joined(arrayOf("Pan | 1,00", "Vino | 72,00", "Queso | 7,00"), arrayOf("Pan | 1,00", "Vino | 12,00", "Queso | 7,00", "Tarta | 5,00", "Total | 25,00")).has(100, 1_200, 700, 500)
        joined(arrayOf("Pan | 1,00", "Vino | 12,00", "Queso | 7,00"), arrayOf("Pan | 1,00", "Vino | 72,00", "Queso | 7,00", "Tarta | 5,00", "Total | 25,00")).has(100, 1_200, 700, 500)
    }

    @Test
    fun aLineOnlyInOneOfThePhotos() {
        joined(arrayOf("Pan | 1,00", "Vino", "Queso | 7,00", "Agua | 2,00"), arrayOf("Pan | 1,00", "Vino | 12,00", "Queso | 7,00", "Agua | 2,00", "Tarta | 5,00", "Total | 27,00")).has(100, 1_200, 700, 200, 500)
        joined(arrayOf("Pan | 1,00", "Vino | 12,00", "Queso | 7,00", "Agua | 2,00"), arrayOf("Pan | 1,00", "Vino", "Queso | 7,00", "Agua | 2,00", "Tarta | 5,00", "Total | 27,00")).has(100, 1_200, 700, 200, 500)
    }

    @Test
    fun halfOfALineAtTheEdge() {
        // The last one of the first photo and the first one of the second are cut.
        joined(arrayOf("Pan | 1,00", "Vino tinto | 12,00", "Queso curado | 7,00", "larta | 6,00"), arrayOf("Vlno tlnlo | 42,00", "Queso curado | 7,00", "Tarta | 5,00", "Café | 1,50", "Total | 26,50"))
            .has(100, 1_200, 700, 500, 150)
    }

    @Test
    fun equalProductsInARow() {
        val top = arrayOf("Pan | 1,00", "Café | 1,50", "Café | 1,50")
        // They are the same two, or one more, or two more: the sum tells.
        joined(top, arrayOf("Café | 1,50", "Café | 1,50", "Tarta | 5,00", "Total | 9,00")).has(100, 150, 150, 500)
        joined(top, arrayOf("Café | 1,50", "Café | 1,50", "Tarta | 5,00", "Total | 10,50")).has(100, 150, 150, 150, 500)
        joined(top, arrayOf("Café | 1,50", "Café | 1,50", "Tarta | 5,00", "Total | 12,00")).has(100, 150, 150, 150, 150, 500)
    }

    @Test
    fun theWholeReceiptAgain() {
        joined(arrayOf("Pan | 1,00", "Vino | 12,00", "Queso | 7,00"), arrayOf("Pan | 1,00", "Vino | 12,00", "Queso | 7,00", "Tarta | 5,00", "Total | 25,00")).has(100, 1_200, 700, 500)
        // Also if the total was already there.
        joined(arrayOf("Pan | 1,00", "Vino | 12,00", "Total | 13,00"), arrayOf("Pan | 1,00", "Vino | 12,00", "Total | 13,00")).has(100, 1_200)
    }

    @Test
    fun threePhotos() {
        val all = joined(arrayOf("Pan | 1,00", "Vino | 12,00", "Queso | 7,00"), arrayOf("Vino | 12,00", "Queso | 7,00", "Tarta | 5,00", "Café | 1,50"), arrayOf("Tarta | 5,00", "Café | 1,50", "Té | 1,20", "Descuento | -2,00", "Total | 25,70"))
        assertEquals(listOf(0, 0, 0, 1, 1, 2), all.items.map { it.photo })
        assertEquals(listOf(-200L), all.charges.map { it.item.amount })
        assertTrue(all.balanced)
    }

    /** By itself, the names of the second photo could have the price of the line below. */
    @Test
    fun theTiltOfTheSecondPhoto() {
        val before = read("Pan de maíz | 1,00", "Vino tinto | 12,00", "Queso curado | 7,00", "Tarta casera | 5,00")
        for (tilt in listOf(-0.09f, -0.06f, -0.03f, 0.03f, 0.06f, 0.09f)) {
            val next = ReceiptParser(2, before).parse(page("Queso curado | 7,00", "Tarta casera | 5,00", "Café con leche | 1,50", "Flan de huevo | 4,20", "Total | 30,70", tilt = tilt))
            val all = before.plus(next, 1)
            assertTrue(all.balanced, "$tilt")
            assertEquals("Flan de huevo" to 420L, all.items.last().let { it.name to it.amount })
        }
    }

    /** Without a total, only the names tell. */
    @Test
    fun theTiltOfTheFirstPhoto() {
        val lines = List(10) { "${it + 1} Producto de la casa | ${it + 1},10" }.toTypedArray()
        for (tilt in listOf(-0.09f, -0.06f, -0.03f, 0f, 0.03f, 0.06f, 0.09f))
            assertEquals(List(10) { (it + 1) * 100L + 10 }, read(*lines, tilt = tilt).items.map { it.amount }, "$tilt")
    }
}
