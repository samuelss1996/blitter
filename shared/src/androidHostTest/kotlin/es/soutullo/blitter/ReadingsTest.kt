package es.soutullo.blitter

import es.soutullo.blitter.receipt.Page
import es.soutullo.blitter.receipt.Receipt
import es.soutullo.blitter.receipt.ReceiptParser
import es.soutullo.blitter.receipt.Scan
import es.soutullo.blitter.receipt.Scanner
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.zip.GZIPInputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * What the text reader of Google really gave for invented receipts, tilted, blurred, dark and partly covered. An "h" in
 * the name is for the hard ones, that sometimes nobody could read.
 */
class ReadingsTest {
    @Serializable
    private class Reading(val name: String, val page: Page)

    /** The amounts of the products and charges, the total and how many have to be right: easy, hard. */
    private class Expected(val amounts: List<Long>, val total: Long?, val easy: Int, val hard: Int)

    private val expected = mapOf(
        "01-basico-es" to Expected(listOf(850, 900, 1650, 180, 260, 550), 4390, 12, 5),
        "02-us-tax" to Expected(listOf(1250, 1075, 325, 750, 281), 3681, 10, 3),
        "03-uk-servicio" to Expected(listOf(1450, 1700, 650, 580, 580, 620), 5580, 12, 6),
        "04-descuentos-es" to Expected(listOf(1150, 1200, 250, -300, -250), 2050, 12, 7),
        "05-cantidades-es" to Expected(listOf(1750, 800, 1200), 3750, 12, 6),
        "06-punto-final" to Expected(listOf(320, 275, 850, 410), 1855, 11, 5),
        "08-centimos" to Expected(listOf(100, 900), 1000, 12, 4),
        "10-sin-decimales" to Expected(listOf(98000, 45000, 32000, 20000), 195000, 12, 6),
        "11-foto-es" to Expected(listOf(850, 900, 1650, 180, 260, 550), 4390, 8, 1),
        "12-miles-con-espacio" to Expected(listOf(245000, 320000, 159000, 65000), 789000, 10, 5),
        "13-iva-detras" to Expected(listOf(280, 170, 340, 210), 1000, 12, 4),
        "14-papel-al-lado" to Expected(listOf(450, 1180, 520), 2150, 11, 2),
        "15-carta" to Expected(listOf(850, 1050, 900, 1800, 2600, 400), null, 11, 4),
    )

    private val readings: Map<String, List<Receipt>> = assertNotNull(javaClass.getResourceAsStream("/readings.jsonl.gz")).let { GZIPInputStream(it) }.bufferedReader().useLines { lines ->
        lines.map { Json.decodeFromString<Reading>(it) }.groupBy({ it.name.dropLast(2) }) { ReceiptParser(2).parse(it.page) }
    }

    private fun Expected.isRight(r: Receipt) = r.total == total && (r.items.map { it.amount } + r.charges.map { it.item.amount }).sorted() == amounts.sorted()

    @Test
    fun asManyRightAsBefore() {
        val worse = expected.flatMap { (name, e) ->
            listOf(name + "_" to e.easy, name + "_h" to e.hard).mapNotNull { (key, least) ->
                val right = readings.getValue(key).count { e.isRight(it) }
                "$key: $right, at least $least".takeIf { right < least }
            }
        }
        assertEquals(emptyList(), worse)
        assertTrue(readings.getValue("07-largo-super_").count { it.items.size == 24 && it.balanced } >= 10)
        assertTrue(readings.getValue("07-largo-super_h").count { it.items.size == 24 && it.balanced } >= 3)
    }

    /** From one image to another at random, as with a hand that shakes. */
    @Test
    fun theCameraAlwaysEnds() {
        val random = Random(1)
        for ((name, e) in expected) repeat(50) {
            val scanner = Scanner()
            var readings = 0
            do { val scan = scanner.see(this.readings.getValue(name + "_").random(random)); readings++ } while (scan != Scan.TAKE && scan != Scan.TAKE_KEPT && readings < 100)
            assertTrue(e.isRight(assertNotNull(scanner.taken, name)), name)
            assertTrue(readings <= Scanner.MANY, "$name: $readings")
        }
    }
}
