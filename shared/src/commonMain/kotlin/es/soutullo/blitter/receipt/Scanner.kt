package es.soutullo.blitter.receipt

/** What to do with the image that was just read. */
enum class Scan {
    NOTHING,
    /** It is the best one so far: it may be the photo in the end. */
    KEEP,
    /** It is the photo. */
    TAKE,
    /** The photo is the last one that was kept. */
    TAKE_KEPT,
}

/**
 * Decides when what the camera reads is good enough. There is a candidate with points: each reading that looks like it adds
 * one, and each one that does not, or without a receipt, takes one away. Without points, another one takes its place. So
 * something read by chance is soon forgotten and a hand over the receipt does not start all over.
 *
 * In a long receipt there may never be a good reading, but several ones together are (see [Agreement]).
 *
 * [before] is what other photos of the same receipt had, and [understand] is what gives a meaning to the lines.
 */
class Scanner(private val before: Receipt? = null, private val understand: (String?, List<ReadItem>) -> Receipt = ReceiptParser(2)::receipt) {
    private class Candidate {
        var points = 0
            set(value) { field = value; most = maxOf(most, value) }
        var most = 0
        /** How close it has been to being enough. */
        var near = 0f
        var last: Reading? = null
        var best: Reading? = null
        var hasTotal = false
        /** How many times the same was read. */
        val times = mutableMapOf<List<Long?>, Int>()
        val balanced = mutableMapOf<Long, Int>()
        /** The highest total of the readings that add up. One like "Total food" that is lower is only of a part. */
        var highest = 0L
        val agreement = Agreement()
        fun times(reading: Reading) = times[reading.prices] ?: 0
    }

    private class Reading(val shot: Receipt, val whole: Receipt) {
        /** Names change more from one reading to another, and matter less. */
        val prices: List<Long?> = shot.items.map { it.amount } + shot.charges.map { it.item.amount } + shot.total
        /** At least half of the prices, of the one that has fewer. */
        fun looksLike(other: Reading): Boolean {
            val mine = prices.filterNotNull()
            val rest = other.prices.filterNotNull().toMutableList()
            val size = minOf(mine.size, rest.size)
            return mine.count { rest.remove(it) } * 2 >= size
        }
    }

    private var candidate: Candidate? = null

    /** There is a receipt, and not only for a moment. */
    val hasReceipt get() = (candidate?.points ?: 0) > 1

    /** The best that was read of what is in front, with what the other photos had. */
    val best: Receipt? get() = taken ?: candidate?.best?.whole

    /** What was read in the last image, or null if it did not look like the others. */
    var last: Receipt? = null
        private set

    /** How much there is of what is needed, from 0 to 1. It goes back when the receipt is not seen. It only gets to the end if everything adds up. */
    val progress: Float get() {
        taken?.let { return if (it.balanced) 1f else ALMOST }
        val c = candidate ?: return 0f
        return minOf(c.near, ALMOST) * c.points / c.most
    }

    /** What was read in the photo, with the other ones. Only after [Scan.TAKE] or [Scan.TAKE_KEPT]. */
    var taken: Receipt? = null
        private set

    /** What the photo has, when no reading had it all and several of them together did. The page of the photo does not say this. */
    var agreed: Receipt? = null
        private set

    fun see(shot: Receipt): Scan {
        last = null
        val reading = if (shot.isReceipt()) Reading(shot, before?.plus(shot, 1) ?: shot) else null
        candidate?.let { c ->
            if (reading != null && reading.looksLike(c.last!!)) return@let
            if (--c.points > 0) return Scan.NOTHING
            candidate = null
        }
        if (reading == null) return Scan.NOTHING
        val c = candidate ?: Candidate().also { candidate = it }
        c.points++
        c.last = reading
        last = shot
        c.times[reading.prices] = c.times(reading) + 1
        reading.whole.total?.let { c.hasTotal = true; if (reading.whole.balanced) c.highest = maxOf(c.highest, it) }
        c.agreement.add(shot)
        var part: Receipt? = null
        val all = c.agreement.receipt { title, lines -> understand(title, lines).let { part = it; before?.plus(it, 1) ?: it } }
        if (all != null && !(all.mayBePart && all.total!! < c.highest)) { taken = all; agreed = part; return Scan.TAKE }
        val better = c.best.let { it == null || c.isBetter(reading, it) }
        if (better) c.best = reading
        val best = c.best!!
        val enough = c.isEnough(reading)
        c.near = maxOf(c.near, c.points.toFloat() / MANY, c.times(reading).toFloat() / c.needed(reading), (c.balanced.values.maxOrNull() ?: 0).toFloat() / SURE)
        return when {
            enough -> take(if (best.whole.balanced && !reading.whole.balanced) best else reading, reading)
            c.points >= MANY -> take(best, reading)
            better -> Scan.KEEP
            else -> Scan.NOTHING
        }
    }

    private fun take(photo: Reading, now: Reading): Scan {
        val same = photo.prices == now.prices
        taken = (if (same) now else photo).whole
        return if (same) Scan.TAKE else Scan.TAKE_KEPT
    }

    private fun Candidate.isEnough(now: Reading): Boolean {
        // With one product, the same price in two places is not much of a sum.
        if (now.whole.balanced && !now.whole.moreAfter && now.whole.items.size + now.whole.charges.size > 1) {
            val total = now.whole.total!!
            balanced[total] = (balanced[total] ?: 0) + 1
            if (balanced[total]!! >= SURE && !(now.whole.mayBePart && total < highest)) return true
        }
        return times(now) >= needed(now)
    }

    /** A menu has products and prices too, but no total. */
    private fun Candidate.needed(now: Reading) = if (now.whole.total != null) SAME else if (!hasTotal) SAME_WITHOUT_TOTAL else Int.MAX_VALUE

    /** The closest to its total. If they are the same, or have no total, the most repeated and then the longest. */
    private fun Candidate.isBetter(a: Reading, b: Reading): Boolean {
        val byTotal = (b.whole.error ?: Long.MAX_VALUE).compareTo(a.whole.error ?: Long.MAX_VALUE)
        val byTimes = times(a).compareTo(times(b))
        return when { byTotal != 0 -> byTotal; byTimes != 0 -> byTimes; else -> a.prices.size.compareTo(b.prices.size) } > 0
    }

    private fun Receipt.isReceipt(): Boolean {
        if (before == null) return items.size > 1 || items.isNotEmpty() && total != null
        // Until the paper moves, the camera still sees what is already in the other photo.
        return total != null || items.isNotEmpty() && items.count { i -> before.items.none { it.amount == i.amount && similar(it.name, i.name) } } * 2 >= items.size
    }

    companion object {
        /** Readings needed when the products add up to the total. */
        const val SURE = 2
        /** The same prices, but they do not add up. */
        const val SAME = 5
        const val SAME_WITHOUT_TOTAL = 10
        /** Points of a candidate that is never read twice in the same way. */
        const val MANY = 20
        /** The progress before the last step. */
        const val ALMOST = 0.9f
        /** More than this in a second would be the same image. */
        const val PER_SECOND = 5
    }
}
