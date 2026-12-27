package es.soutullo.blitter.receipt

/**
 * Joins two photos of a long receipt: [top], with the lines of the first ones, and [bottom], with the ones of the next. Part of the
 * lines are in both, but not always read in the same way, and the ones at the edges may be cut.
 *
 * It tries every place where the bottom one may start. The one where the lines are more alike wins, unless with another one the
 * products add up to the total: two coffees in a row may be the same one twice or not.
 */
internal class Joining(private val top: List<ReadItem>, private val bottom: List<ReadItem>, private val understand: (List<ReadItem>) -> Receipt) {
    /** A line that can be in two ways, or not be there. The first way is the likely one. */
    private class Slot(val ways: List<ReadItem?>)

    private val alike = top.map { a -> bottom.map { b -> alike(a, b) } }
    /** How much the lines of the top from the first position are like the ones of the bottom from the second one. What the bottom has after them is new. */
    private val scores = Array(top.size + 1) { FloatArray(bottom.size + 1) }.also { best ->
        for (a in top.indices.reversed()) for (b in bottom.size downTo 0)
            best[a][b] = if (b == bottom.size) best[a + 1][b] - GAP else maxOf(best[a + 1][b + 1] + alike[a][b], best[a + 1][b] - GAP, best[a][b + 1] - GAP)
    }

    /** Where the bottom may start, the likely one first. The last position of all is to have nothing in common. */
    private val starts = run {
        val real = top.indices.filter { a -> bottom.isNotEmpty() && scores[a][0] >= 0 && scores[a][0] > scores[a + 1][0] - GAP } + top.size
        val best = real.maxOf { scores[it][0] }
        real.filter { scores[it][0] >= best - MARGIN }.sortedByDescending { scores[it][0].let { s -> if (s in 0f..FEW) -s else s } }
    }

    /** How many lines the bottom has after the ones that are in both. */
    val added get() = walk(starts.first()).second

    fun receipt(): Receipt {
        var first: Receipt? = null
        for (start in starts) {
            val (slots, added) = walk(start)
            val likely = slots.map { it.ways.first() }
            val rest = bottom.takeLast(added)
            fun with(common: List<ReadItem?>) = understand(top.take(start) + common.filterNotNull() + rest)
            val receipt = with(likely)
            if (receipt.balanced) return receipt
            if (first == null) first = receipt
            val lack = receipt.total?.let { it - receipt.sum } ?: continue
            // One or two lines that were the other way.
            val open = slots.indices.filter { slots[it].ways.size > 1 }
            val change = open.associateWith { (slots[it].ways[1]?.amount ?: 0) - (slots[it].ways[0]?.amount ?: 0) }
            val sets = open.map { listOf(it) } + open.flatMapIndexed { i, a -> open.drop(i + 1).map { listOf(a, it) } }
            for (set in sets) if (set.sumOf { change.getValue(it) } == lack) with(likely.mapIndexed { i, it -> if (i in set) slots[i].ways[1] else it }).let { if (it.balanced) return it }
        }
        return first!!
    }

    /** What is in both if the bottom starts at [start], and how many lines come after. */
    private fun walk(start: Int): Pair<List<Slot>, Int> {
        var a = start
        var b = 0
        val slots = mutableListOf<Slot>()
        while (a < top.size) when {
            b < bottom.size && scores[a][b] == scores[a + 1][b + 1] + alike[a][b] -> slots += same(a++, b++)
            // At the edge of a photo there is only half of the line.
            scores[a][b] == scores[a + 1][b] - GAP -> slots += Slot(top[a].let { if (a == top.lastIndex) listOf(null, it) else listOf(it, null) }).also { a++ }
            else -> slots += Slot(bottom[b].let { if (b == 0) listOf(null, it) else listOf(it, null) }).also { b++ }
        }
        return slots to bottom.size - b
    }

    private fun same(a: Int, b: Int): Slot {
        val (one, other) = top[a] to bottom[b]
        if (one.amount == other.amount) return Slot(listOf(if (other.name.length > one.name.length + 1) other else one))
        val isOther = when { a == top.lastIndex && b > 0 -> true; b == 0 && a < top.lastIndex -> false; else -> one.amountDoubt && !other.amountDoubt }
        return Slot(if (isOther) listOf(other, one) else listOf(one, other))
    }

    private fun alike(a: ReadItem, b: ReadItem): Float {
        val (x, y) = a.name.lowercase() to b.name.lowercase()
        val same = if (x == y) 1f else lettersInCommon(x, y).toFloat() / maxOf(x.length, y.length, 1)
        return if (a.amount == b.amount) 4 * same - 1.6f else 2 * same - 1.6f
    }

    private companion object {
        /** A line that is only in one of them. */
        const val GAP = 0.8f
        /** Less than this can be by chance: having nothing in common is more likely. */
        const val FEW = 1f
        /** Around two lines. */
        const val MARGIN = 5f
    }
}
