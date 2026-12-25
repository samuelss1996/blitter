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
}
