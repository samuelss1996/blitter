package es.soutullo.blitter

import es.soutullo.blitter.model.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SplitTest {
    /** Lines are an amount and the shares of each person, or null for everyone. */
    private class Case(
        val name: String, val people: Int, val lines: List<Pair<Long, List<Int>?>>, val charges: List<Long>, val tip: Tip,
        val pending: Long, val pays: List<Long>, val total: Long,
    ) {
        val bill = bill(people, lines, charges, tip)
    }

    // Results worked out apart with exact fractions.
    private val cases = listOf(
        Case("ten between three", 3, listOf(1000L to null), listOf(), Tip(0), pending = 0, pays = listOf(334, 333, 333), total = 1000),
        Case("shares 1 and 3", 2, listOf(2340L to listOf(1, 3)), listOf(), Tip(0), pending = 0, pays = listOf(585, 1755), total = 2340),
        Case("a pending line is not in the total", 2, listOf(1000L to listOf(1, 1), 700L to listOf(0, 0)), listOf(), Tip(0), pending = 700, pays = listOf(500, 500), total = 1000),
        Case("discount in proportion", 2, listOf(3000L to listOf(1, 0), 1000L to listOf(0, 1)), listOf(-500L), Tip(0), pending = 0, pays = listOf(2625, 875), total = 3500),
        Case("service and discount", 3, listOf(1250L to listOf(1, 1, 0), 999L to listOf(0, 1, 2), 450L to null), listOf(270L, -100L), Tip(0), pending = 0, pays = listOf(824, 1178, 867), total = 2869),
        Case("the tip does not count taxes or discounts", 3, listOf(1250L to listOf(1, 1, 0), 999L to listOf(0, 1, 2), 450L to null), listOf(189L, -100L), Tip(1000), pending = 0, pays = listOf(878, 1255, 925), total = 3058),
        Case("tip with decimals", 3, listOf(1250L to listOf(1, 1, 0), 999L to listOf(0, 1, 2), 450L to null), listOf(), Tip(1250), pending = 0, pays = listOf(872, 1246, 918), total = 3036),
        Case("fixed tip, to round to 30.00", 3, listOf(1250L to listOf(1, 1, 0), 999L to listOf(0, 1, 2), 450L to null), listOf(), Tip(fixed = 301), pending = 0, pays = listOf(861, 1232, 907), total = 3000),
        Case("charge and tip with a pending line", 2, listOf(1000L to listOf(1, 1), 700L to listOf(0, 0)), listOf(170L), Tip(1000), pending = 700, pays = listOf(600, 600), total = 1200),
        Case("ten people with a tip", 10, listOf(24490L to null), listOf(), Tip(500), pending = 0, pays = listOf(2572, 2572, 2572, 2572, 2572, 2571, 2571, 2571, 2571, 2571), total = 25715),
        Case("ten people, one cent per line", 10, listOf(1L to null, 1L to null, 1L to null), listOf(), Tip(0), pending = 0, pays = listOf(1, 1, 1, 0, 0, 0, 0, 0, 0, 0), total = 3),
    )

    @Test
    fun knownResults() = cases.forEach { c ->
        val split = Split(c.bill)
        assertEquals(c.pays, c.bill.people.map { split.pays.getValue(it.id) }, c.name)
        assertEquals(c.total, split.total, c.name)
        assertEquals(c.pending, split.pending, c.name)
    }

    @Test
    fun alwaysAddsUp() {
        val random = Random(7)
        repeat(3000) {
            val people = random.nextInt(1, 13)
            val lines = List(random.nextInt(1, 30)) {
                random.nextLong(0, 20_000) to if (random.nextInt(4) == 0) null else List(people) { if (random.nextInt(3) == 0) random.nextInt(1, 100) else 0 }
            }
            val charges = List(random.nextInt(4)) { random.nextLong(-3_000, 3_000) }
            val tip = if (random.nextBoolean()) Tip(random.nextInt(10_001)) else Tip(fixed = random.nextLong(5_000))
            val full = bill(people, lines, charges, tip)
            // Some leave, and what they took may be pending or paid by others.
            val bill = full.people.shuffled(random).take(random.nextInt(people)).fold(full) { b, p -> if (random.nextInt(3) == 0) b.leaving(p.id) else b }
                .let { b -> b.copy(gone = b.gone.map { g -> g.copy(payers = b.people.map { it.id }.filter { random.nextBoolean() }, settled = random.nextBoolean()) }) }
            val split = Split(bill)
            assertEquals(split.whole.total, split.pays.values.sum() + split.missing)
            assertEquals(split.total, split.pays.values.sum() + split.pendingGone.sumOf { split.owes(it) })
            assertEquals(full.total, bill.total)
            assertEquals(split.total, if (split.subtotal > 0) split.subtotal + split.charges.sumOf { it.second } + split.tip else 0)
            assertEquals(bill.productsTotal, split.subtotal + split.pendingLines.sumOf { it.amount })
            // It costs the same whoever has each thing.
            val all = Split(bill.copy(lines = bill.lines.map { it.copy(everyone = true) }))
            assertEquals(all.total, split.whole.total)
            assertEquals(all.tip, split.whole.tip)
            for (p in bill.people) {
                val own = split.own(p.id)
                assertEquals(split.pays.getValue(p.id), own.sumOf { it.amount })
                if (charges.all { it >= 0 }) assertTrue(own.all { it.amount >= 0 })
            }
        }
    }

    @Test
    fun tipToReachATotal() {
        val bill = bill(2, listOf(2_990L to null), emptyList(), Tip())
        assertEquals(10, Split(bill).tipFor(3_000))
        assertEquals(0, Split(bill).tipFor(1_000))
    }

    @Test
    fun percentageCharges() {
        val bill = bill(1, listOf(24_490L to null), emptyList(), Tip()).copy(charges = listOf(Charge(99, "Discount", percent = 1_000, kind = ChargeKind.DISCOUNT))).recalculated()
        assertEquals(-2_449, bill.charges.single().amount)
    }

    @Test
    fun roundsHalfUp() {
        assertEquals(1, scale(1, 1, 2))
        assertEquals(0, scale(-1, 1, 2))
        assertEquals(-1, scale(-2, 3, 5))
        assertEquals(123_456_789_012, scale(123_456_789_012, 987_654_321_987, 987_654_321_987))
    }
}

fun bill(people: Int, lines: List<Pair<Long, List<Int>?>>, charges: List<Long>, tip: Tip) = Bill(
    id = 1, name = "Test", date = 0, currency = "EUR", source = Source.HAND, tip = tip,
    people = List(people) { Person(it + 1, "P$it") },
    lines = lines.mapIndexed { i, (amount, shares) ->
        Line(100 + i, "L$i", amount, shares.orEmpty().withIndex().filter { it.value > 0 }.associate { it.index + 1 to it.value }, everyone = shares == null)
    },
    charges = charges.mapIndexed { i, c -> Charge(200 + i, "C$i", c) },
)
