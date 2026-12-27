package es.soutullo.blitter.model

/** One row of what a person pays. */
sealed interface Own {
    val amount: Long

    data class Product(val line: Line, val shares: Int, val of: Int, override val amount: Long) : Own
    data class Extra(val charge: Charge, override val amount: Long) : Own
    data class TipPart(override val amount: Long) : Own

    /** What [person], who is not in the bill any more, took. It is paid between [of]. */
    data class Left(val person: Person, val of: Int, override val amount: Long) : Own
}

/**
 * How much each person pays. Works with exact fractions and only rounds at the end.
 * Negative products become discounts when leaving the review; until then they count as nothing.
 */
class Split(private val bill: Bill) {
    private val shares = bill.lines.associate { it.id to bill.sharesOf(it) }
    private val taken = bill.lines.filter { shares.getValue(it.id).isNotEmpty() }

    /** Products nobody has. They are not in what is here, only in the [whole]. */
    val pendingLines = bill.lines.filter { shares.getValue(it.id).isEmpty() }
    val subtotal = taken.sumOf { it.amount }

    /** Each charge, only for the part of the products already split. */
    val charges = bill.charges.map { it to scale(it.amount, subtotal, bill.productsTotal) }
    private val beforeTip = subtotal + charges.sumOf { it.second }
    val tip = if (subtotal <= 0) 0 else bill.tip.fixed?.let { scale(it, subtotal, bill.productsTotal) } ?: percentOf(subtotal, bill.tip.percent)
    val total = if (subtotal <= 0) 0 else beforeTip + tip

    /** The bill once nothing is pending: what there is to pay, whoever does it. */
    val whole: Split by lazy { if (pendingLines.isEmpty()) this else Split(pendingLines.fold(bill) { b, l -> b.edit(l.id) { it.copy(everyone = true) } }) }

    /** What is pending with its part of the charges and the tip. What each one pays and this add up to the [whole]. */
    val missing get() = whole.total - total + pendingGone.sumOf { owes(it) }

    /** The fixed tip that makes the total be [wanted]. */
    fun tipFor(wanted: Long) = maxOf(0, wanted - beforeTip)

    // What each person took, as a fraction with a common denominator.
    private var denominator = Natural.ONE
    private val took: Map<Int, Natural>

    init {
        val sums = bill.sharers.associateTo(mutableMapOf()) { it.id to Natural.ZERO }
        for (line in taken) {
            val parts = shares.getValue(line.id)
            val all = parts.values.sum()
            val factor = Natural.of((all / gcd(denominator % all, all)).toLong())
            denominator *= factor
            for (id in sums.keys.toList()) sums[id] = sums.getValue(id) * factor
            for ((id, n) in parts) sums[id] = sums.getValue(id) + Natural.of(maxOf(0, line.amount)) * Natural.of(n.toLong()) * (denominator / all)
        }
        took = sums
    }

    /** What the things of each one cost, by person id, also of those who left. Adds up to [total]. */
    private val costs: Map<Int, Long> = run {
        val people = bill.sharers.map { it.id }
        if (total == 0L) return@run people.associateWith { 0L }
        val size = Natural.of(if (total < 0) -total else total)
        val amounts = share(people.map { Fraction(took.getValue(it) * size, false) }, denominator * Natural.of(subtotal), if (total < 0) -total else total)
        people.zip(amounts.map { if (total < 0) -it else it }).toMap()
    }

    private val present = bill.people.mapTo(mutableSetOf()) { it.id }
    private fun Gone.paying() = if (settled) payers.filter { it in present } else emptyList()

    /** What the things of someone who left cost. */
    fun owes(gone: Gone) = costs[gone.person.id] ?: 0

    /** Those who left something that nobody pays yet. */
    val pendingGone = bill.gone.filter { g -> g.paying().isEmpty() && taken.any { g.person.id in shares.getValue(it.id) } }
    val pending = pendingLines.sumOf { it.amount } + pendingGone.sumOf { owes(it) }
    val isComplete get() = pendingLines.isEmpty() && pendingGone.isEmpty()

    /** What each one pays for those who left. */
    private val forGone: Map<Int, List<Own.Left>> = buildMap<Int, MutableList<Own.Left>> {
        for (g in bill.gone) {
            val payers = g.paying()
            val amount = owes(g)
            if (amount != 0L) payers.forEachIndexed { i, p ->
                getOrPut(p) { mutableListOf() } += Own.Left(g.person, payers.size, amount.floorDiv(payers.size) + if (i < amount.mod(payers.size)) 1 else 0)
            }
        }
    }

    /** By person id. With what is [missing], adds up to the [whole]. */
    val pays: Map<Int, Long> = bill.people.associate { p -> p.id to costs.getValue(p.id) + forGone[p.id].orEmpty().sumOf { it.amount } }

    /** What [person] pays, row by row. Adds up to what [pays] says. */
    fun own(person: Int): List<Own> = if (person in present) things(person) + forGone[person].orEmpty() else emptyList()

    private fun things(person: Int): List<Own> {
        val mine = took[person] ?: return emptyList()
        if (mine.isZero) return emptyList()
        val rows = mutableListOf<Own>()
        val exact = mutableListOf<Fraction>()
        for (line in taken) {
            val parts = shares.getValue(line.id)
            val n = parts[person] ?: continue
            val all = parts.values.sum()
            rows += Own.Product(line, n, all, 0)
            exact += Fraction(Natural.of(maxOf(0, line.amount)) * Natural.of(n.toLong()) * (denominator / all) * Natural.of(subtotal), false)
        }
        for ((charge, amount) in charges) {
            rows += Own.Extra(charge, 0)
            exact += Fraction(mine * Natural.of(if (amount < 0) -amount else amount), amount < 0)
        }
        if (tip > 0) { rows += Own.TipPart(0); exact += Fraction(mine * Natural.of(tip), false) }
        val amounts = share(exact, denominator * Natural.of(subtotal), costs.getValue(person))
        return rows.zip(amounts) { row, amount ->
            when (row) {
                is Own.Product -> row.copy(amount = amount)
                is Own.Extra -> row.copy(amount = amount)
                is Own.TipPart -> row.copy(amount = amount)
                is Own.Left -> row
            }
        }
    }

    private class Fraction(val top: Natural, val negative: Boolean)

    /** Rounds down and gives what is missing to the largest remainders. On a tie, by order. */
    private fun share(parts: List<Fraction>, bottom: Natural, total: Long): List<Long> {
        val divided = parts.map { p ->
            val d = p.top.dividedBy(bottom)
            when {
                !p.negative -> d
                d.rest.isZero -> Natural.Division(-d.quotient, d.rest)
                else -> Natural.Division(-d.quotient - 1, bottom - d.rest)
            }
        }
        val out = divided.map { it.quotient }.toLongArray()
        val missing = (total - out.sum()).toInt().coerceIn(0, out.size)
        divided.indices.sortedWith { a, b -> divided[b].rest.compareTo(divided[a].rest) }.take(missing).forEach { out[it]++ }
        return out.toList()
    }

    private fun gcd(a: Int, b: Int): Int = if (a == 0) b else gcd(b % a, a)
}
