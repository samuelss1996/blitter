package es.soutullo.blitter

import es.soutullo.blitter.receipt.Page
import es.soutullo.blitter.receipt.Receipt
import es.soutullo.blitter.receipt.ReceiptParser
import es.soutullo.blitter.receipt.Scan
import es.soutullo.blitter.receipt.Scanner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScannerTest {
    private fun read(vararg lines: String): Receipt = ReceiptParser(2).parse(if (lines.isEmpty()) Page(emptyList(), 1f) else page(*lines))

    private val right = read("Pan | 1,00", "Vino | 12,00", "Queso | 7,00", "Total | 20,00")
    private val wrong = read("Pan | 1,00", "Vino | 12,00", "Total | 20,00")
    private val noTotal = read("Pan | 1,00", "Vino | 12,00", "Queso | 7,00")
    private val menu = read("Sopa | 5,00", "Flan | 4,00", "Lubina | 18,00", "Agua | 1,50")
    private val nothing = read()

    /** How many of these are needed until there is a photo, or null. */
    private fun Scanner.until(readings: Sequence<Receipt>) = readings.take(500).indexOfFirst { see(it).isPhoto }.takeIf { it >= 0 }?.plus(1)
    private val Scan.isPhoto get() = this == Scan.TAKE || this == Scan.TAKE_KEPT
    private fun always(vararg readings: Receipt) = generateSequence(0) { it + 1 }.map { readings[it % readings.size] }

    @Test
    fun twoThatAddUp() {
        val s = Scanner()
        assertEquals(listOf(Scan.KEEP, Scan.TAKE), List(2) { s.see(right) })
        assertEquals(right, s.taken)
        // They do not need to be together.
        assertEquals(4, Scanner().until(sequenceOf(noTotal, right, nothing, right)))
    }

    @Test
    fun theSameSeveralTimes() {
        assertEquals(Scanner.SAME, Scanner().until(always(wrong)))
        assertEquals(Scanner.SAME_WITHOUT_TOTAL, Scanner().until(always(noTotal)))
        // Not one after another either.
        assertEquals(9, Scanner().until(always(wrong, noTotal)))
        // One product with the price of the total could be the same price read twice.
        assertEquals(Scanner.SAME, Scanner().until(always(read("Menú | 12,00", "Total | 12,00"))))
    }

    @Test
    fun oneThatAddsUpIsBetterThanSeveralThatDoNot() {
        val s = Scanner()
        s.see(right)
        assertTrue(s.until(always(wrong))!! < Scanner.SAME)
        assertEquals(right.items.map { it.name to it.amount }, s.taken?.items?.map { it.name to it.amount })
    }

    private val long = List(12) { "Producto ${'A' + it}${'a' + it * 2} | ${it + 1},${10 + it * 7}" }
    private val sum = List(12) { (it + 1) * 100L + 10 + it * 7 }.sum()
    private fun total(cents: Long = sum) = "TOTAL | ${cents / 100},${"${cents % 100}".padStart(2, '0')}"
    /** The receipt without the price of some lines. */
    private fun without(vararg lost: Int) = read("CASA PEPA", *long.mapIndexed { i, line -> if (i in lost) line.substringBefore(" |") else line }.toTypedArray(), total())

    @Test
    fun eachReadingLosesALine() {
        val s = Scanner()
        val readings = listOf(without(1, 6), without(3), without(8, 9), without(0, 11), without(5))
        assertTrue(readings.none { it.balanced })
        val needed = assertNotNull(s.until(readings.asSequence()))
        assertTrue(needed <= 3, "$needed")
        val taken = assertNotNull(s.taken)
        assertTrue(taken.balanced)
        assertEquals("CASA PEPA", taken.name)
        assertEquals(12, taken.items.size)
        assertEquals(taken, s.agreed)
        // In the order of the paper, and inside of it.
        assertEquals(taken.items.sortedBy { it.top }, taken.items)
        assertTrue(taken.items.all { it.top in 0f..1f && it.bottom > it.top })
    }

    /** If the total and a price are misread in the same way, it adds up too. */
    @Test
    fun twoReadingsThatSayDifferentThings() {
        fun wrong(lost: Int) = read(*long.mapIndexed { i, line -> if (i == 6) line.replace("| 7", "| 1") else if (i == lost) line.substringBefore(" |") else line }.toTypedArray(), total(sum - 600))
        val s = Scanner()
        listOf(wrong(2), without(4), without(9), without(1)).forEach { s.see(it) }
        assertEquals(sum, s.taken?.total)
        assertEquals(752L, s.taken?.items?.get(6)?.amount)
    }

    @Test
    fun theTotalOfAPartIsNotEnough() {
        val lines = arrayOf("Pizza | 9,50", "Agua | 2,00", "Total de comida | 11,50")
        // Sometimes what is below is not read.
        val part = read(*lines)
        val all = read(*lines, "Gastos de envío | 1,50", "Total | 13,00")
        val s = Scanner()
        assertEquals(3, s.until(sequenceOf(all, part, all)))
        assertEquals(1_300L, s.taken?.total)
    }

    @Test
    fun theRestIsAlsoReadByParts() {
        val s = Scanner(read("Pan | 1,00", "Vino | 12,00", "Queso | 7,00"))
        val readings = sequenceOf(
            read("Queso | 7,00", "Tarta | 5,00", "Café", "Helado | 4,00", "Total | 30,50"),
            read("Queso | 7,00", "Tarta", "Café | 1,50", "Helado | 4,00", "Total | 30,50"),
        )
        assertEquals(2, s.until(readings))
        assertEquals(listOf("Pan", "Vino", "Queso", "Tarta", "Café", "Helado"), s.taken?.items?.map { it.name })
        assertEquals(listOf("Queso", "Tarta", "Café", "Helado"), s.agreed?.items?.map { it.name })
    }

    /** The second photo of three has a lot of the first one and no total. */
    @Test
    fun someNewLinesAreEnough() {
        val before = read(*long.take(8).toTypedArray())
        assertNull(Scanner(before).until(always(read(*long.take(8).toTypedArray()))))
        assertNull(Scanner(before).until(always(read(*long.take(9).toTypedArray()))))
        val s = Scanner(before)
        assertEquals(Scanner.SAME_WITHOUT_TOTAL, s.until(always(read(*long.take(11).toTypedArray()))))
        assertEquals(11, s.taken?.items?.size)
    }

    @Test
    fun neverTheSame() {
        val s = Scanner()
        val seen = (1..Scanner.MANY).map { i ->
            val receipt = read("Pan | 1,00", "Vino | 12,00", "Queso | $i,07", "Total | 25,07")
            receipt to s.see(receipt)
        }
        assertEquals(Scanner.MANY - 1, seen.indexOfFirst { it.second.isPhoto })
        // The closest to the total was number 12, that adds up.
        assertEquals(Scan.TAKE_KEPT, seen.last().second)
        assertEquals(seen[11].first, s.taken)
        // The image that was kept is that one.
        assertEquals(11, seen.indexOfLast { it.second == Scan.KEEP })
    }

    @Test
    fun somethingByChanceIsForgotten() {
        val s = Scanner()
        s.see(menu)
        assertFalse(s.hasReceipt)
        assertEquals(Scan.NOTHING, s.see(nothing))
        assertEquals(2, s.until(always(right)))
        // From time to time, for as long as it takes.
        assertNull(Scanner().until(always(menu, nothing, nothing)))
        assertNull(Scanner().until(always(nothing)))
        assertNull(Scanner().until(always(read("Hola", "Mesa 4"))))
    }

    @Test
    fun aHandOverTheReceiptDoesNotStartOver() {
        val s = Scanner()
        repeat(4) { assertFalse(s.see(wrong).isPhoto) }
        repeat(3) { assertEquals(Scan.NOTHING, s.see(nothing)) }
        assertTrue(s.see(wrong).isPhoto)
    }

    @Test
    fun theMenuAndThenTheReceipt() {
        val s = Scanner()
        repeat(6) { assertFalse(s.see(menu).isPhoto) }
        val readings = s.until(always(wrong))!!
        assertTrue(readings in Scanner.SAME..Scanner.SAME + 6, "$readings")
        assertEquals(wrong, s.taken)
    }

    @Test
    fun theRestOfTheReceipt() {
        val first = read("Pan | 1,00", "Vino | 12,00", "Queso | 7,00")
        // Still looking at the first part, whole or not.
        assertNull(Scanner(first).until(always(first, read("Vino | 12,00", "Queso | 7,00"))))
        val s = Scanner(first)
        repeat(30) { s.see(first) }
        assertFalse(s.hasReceipt)
        assertEquals(2, s.until(always(read("Queso | 7,00", "Tarta | 5,00", "Total | 25,00"))))
        assertEquals(listOf("Pan", "Vino", "Queso", "Tarta"), s.taken?.items?.map { it.name })
        // Only the total was missing.
        assertEquals(2, Scanner(first).until(always(read("Total | 20,00"))))
        // It goes on, but there is still more.
        assertEquals(Scanner.SAME_WITHOUT_TOTAL, Scanner(first).until(always(read("Queso | 7,00", "Tarta | 5,00", "Café | 1,50"))))
    }
}
