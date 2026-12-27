package es.soutullo.blitter.receipt

import kotlin.math.abs

/**
 * What several readings of the same receipt say together. In a long one, each reading loses some line, but not always the
 * same one. The lines are followed from one image to the next by their name, their price and their place.
 */
class Agreement {
    private class Line(var y: Float) {
        /** How many times it was seen, and how many it should have been. */
        var seen = 0
        var chances = 0
        val amounts = mutableMapOf<Long, Int>()
        val names = mutableMapOf<String, Int>()
        /** The last time, with its place in that image. */
        lateinit var last: ReadItem
        var isNow = false
        val amount get() = amounts.mostSeen()
        val name get() = names.mostSeen()
        /** Not the same number of times as another one. */
        val isClear get() = amounts.size == 1 || amounts.values.sortedDescending().let { it[0] > it[1] }
    }

    private class New(val item: ReadItem) { val y = item.price!!.run { (top + bottom) / 2 } }

    private var lines = listOf<Line>()
    private val titles = mutableMapOf<String?, Int>()

    fun add(receipt: Receipt) {
        val new = receipt.lines.map { New(it) }.sortedBy { it.y }
        if (new.isEmpty()) return
        val pairs = if (lines.isEmpty()) emptyMap() else follow(new) ?: return
        titles.count(receipt.name)
        for (line in lines) line.isNow = false
        for (n in new) {
            val line = pairs[n] ?: Line(n.y).also { lines = lines + it }
            line.y = n.y
            line.seen++
            line.isNow = true
            line.last = n.item
            line.amounts.count(n.item.amount)
            line.names.count(n.item.name)
        }
        // The ones that are out of the image could not be seen.
        for (line in lines) if (line.isNow || line.y in 0f..1f) line.chances++
        lines = lines.sortedBy { it.y }
    }

    /** Which line is each one of the [new], or null if it looks like another thing. The others move with them. */
    private fun follow(new: List<New>): Map<New, Line>? {
        val gap = new.zipWithNext { a, b -> b.y - a.y }.filter { it > 0 }.sorted().let { it.getOrNull(it.size / 2) } ?: return null
        val alike = lines.map { l -> new.map { n -> alike(l, n) } }
        var pairs = align(new) { l, n -> alike[l][n] }
        if (pairs.size < 2) return null
        repeat(2) {
            val place = moved(pairs, new)
            pairs = align(new) { l, n -> (abs(place[l] - new[n].y) / gap).let { if (it > 0.6f) -9f else alike[l][n] + 2 - 4 * it } }
            if (pairs.size < 2) return null
        }
        val place = moved(pairs, new)
        lines.forEachIndexed { i, line -> line.y = place[i] }
        return pairs.entries.associate { (n, l) -> new[n] to lines[l] }
    }

    private fun alike(line: Line, new: New): Float {
        val name = line.name
        val same = if (name == new.item.name) 1f else lettersInCommon(name.lowercase(), new.item.name.lowercase()).toFloat() / maxOf(name.length, new.item.name.length, 1)
        return (if (new.item.amount in line.amounts) 2f else 0f) + 2 * same - 1.6f
    }

    /** The pairs that are more alike, without changing the order: position in the new ones to position in [lines]. */
    private fun align(new: List<New>, score: (Int, Int) -> Float): Map<Int, Int> {
        val best = Array(lines.size + 1) { FloatArray(new.size + 1) }
        for (l in lines.indices.reversed()) for (n in new.indices.reversed())
            best[l][n] = maxOf(best[l + 1][n], best[l][n + 1], best[l + 1][n + 1] + score(l, n))
        val pairs = mutableMapOf<Int, Int>()
        var l = 0
        var n = 0
        while (l < lines.size && n < new.size) when (best[l][n]) {
            best[l + 1][n] -> l++
            best[l][n + 1] -> n++
            else -> pairs[n++] = l++
        }
        return pairs
    }

    /** Where each line is now, by the closest ones that are seen. */
    private fun moved(pairs: Map<Int, Int>, new: List<New>): List<Float> {
        val known = pairs.map { (n, l) -> lines[l].y to new[n].y }.sortedBy { it.first }
        // The size may change too. The median of all the pairs does not mind some wrong ones.
        val sizes = known.flatMapIndexed { i, a -> known.drop(i + 1).filter { it.first - a.first > 0.01f }.map { b -> (b.second - a.second) / (b.first - a.first) } }.sorted()
        val size = sizes.getOrNull(sizes.size / 2) ?: 1f
        return lines.map { line ->
            val near = known.sortedBy { abs(it.first - line.y) }.take(5).map { (from, to) -> to - from * size }.sorted()
            line.y * size + near[near.size / 2]
        }
    }

    /** What [understand] gives for the lines that are seen often enough, in the place of the last reading, if it adds up. */
    fun receipt(understand: (String?, List<ReadItem>) -> Receipt): Receipt? {
        val seen = lines.filter { it.seen * 10 >= it.chances * 3 }.map { it to it.now() }
        if (seen.isEmpty()) return null
        val receipt = understand(titles.mostSeen(), seen.map { it.second })
        val total = seen.firstOrNull { it.second === receipt.totalAt }?.first
        val sure = total != null && total.amounts.getValue(total.amount) >= 2 && seen.all { (line, _) -> line.isClear || line.y > total.y }
        return receipt.takeIf { it.balanced && !it.moreAfter && it.items.size + it.charges.size > 1 && sure }
    }

    private fun Line.now(): ReadItem {
        val move = if (isNow) 0f else y - last.price!!.run { (top + bottom) / 2 }
        return last.copy(name = name, amount = amount, top = last.top + move, bottom = last.bottom + move, amountDoubt = false, price = last.price?.takeIf { isNow })
    }

    private companion object {
        fun <T> MutableMap<T, Int>.count(it: T) { this[it] = (this[it] ?: 0) + 1 }
        fun <T> Map<T, Int>.mostSeen() = entries.maxBy { it.value }.key
    }
}
