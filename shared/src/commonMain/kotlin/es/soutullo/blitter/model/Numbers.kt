package es.soutullo.blitter.model

/** Rounds half up. */
fun percentOf(amount: Long, hundredths: Int): Long = scale(amount, hundredths.toLong(), 10_000)

/** `amount × times / over`, rounded half up. Exact. */
fun scale(amount: Long, times: Long, over: Long): Long {
    if (over <= 0L) return 0
    val negative = (amount < 0) != (times < 0)
    val value = Natural.of(abs(amount)) * Natural.of(abs(times))
    val whole = value.dividedBy(Natural.of(over))
    val twice = whole.rest * Natural.of(2)
    val compared = twice.compareTo(Natural.of(over))
    // Half goes up, so a negative half goes towards zero.
    val up = if (negative) compared > 0 else compared >= 0
    val result = whole.quotient + if (up) 1 else 0
    return if (negative) -result else result
}

private fun abs(n: Long) = if (n < 0) -n else n

/** Natural number of any size, enough to split amounts without rounding errors. */
class Natural private constructor(private val limbs: LongArray) : Comparable<Natural> {
    class Division(val quotient: Long, val rest: Natural)

    val isZero get() = limbs.isEmpty()

    operator fun plus(other: Natural): Natural {
        val out = LongArray(maxOf(limbs.size, other.limbs.size) + 1)
        var carry = 0L
        for (i in out.indices) {
            val v = carry + limbs.getOrElse(i) { 0 } + other.limbs.getOrElse(i) { 0 }
            out[i] = v % BASE; carry = v / BASE
        }
        return trimmed(out)
    }

    /** [other] must not be greater. */
    operator fun minus(other: Natural): Natural {
        val out = limbs.copyOf()
        var borrow = 0L
        for (i in out.indices) {
            var v = out[i] - borrow - other.limbs.getOrElse(i) { 0 }
            borrow = if (v < 0) { v += BASE; 1 } else 0
            out[i] = v
        }
        require(borrow == 0L)
        return trimmed(out)
    }

    operator fun times(other: Natural): Natural {
        val out = LongArray(limbs.size + other.limbs.size + 1)
        for (i in limbs.indices) {
            var carry = 0L
            for (j in other.limbs.indices) {
                val v = out[i + j] + limbs[i] * other.limbs[j] + carry
                out[i + j] = v % BASE; carry = v / BASE
            }
            var k = i + other.limbs.size
            while (carry > 0) { val v = out[k] + carry; out[k++] = v % BASE; carry = v / BASE }
        }
        return trimmed(out)
    }

    operator fun rem(small: Int): Int {
        var r = 0L
        for (i in limbs.indices.reversed()) r = (r * BASE + limbs[i]) % small
        return r.toInt()
    }

    operator fun div(small: Int): Natural {
        val out = LongArray(limbs.size)
        var r = 0L
        for (i in limbs.indices.reversed()) { val v = r * BASE + limbs[i]; out[i] = v / small; r = v % small }
        return trimmed(out)
    }

    /** The quotient must fit in a Long. */
    fun dividedBy(by: Natural): Division {
        require(!by.isZero)
        var low = 0L
        var high = 1L
        while (by * of(high) <= this) { low = high; high = if (high > Long.MAX_VALUE / 2) Long.MAX_VALUE else high * 2 }
        while (high - low > 1) {
            val middle = low + (high - low) / 2
            if (by * of(middle) <= this) low = middle else high = middle
        }
        return Division(low, this - by * of(low))
    }

    override fun compareTo(other: Natural): Int {
        if (limbs.size != other.limbs.size) return limbs.size.compareTo(other.limbs.size)
        for (i in limbs.indices.reversed()) if (limbs[i] != other.limbs[i]) return limbs[i].compareTo(other.limbs[i])
        return 0
    }

    override fun equals(other: Any?) = other is Natural && limbs.contentEquals(other.limbs)
    override fun hashCode() = limbs.contentHashCode()

    companion object {
        private const val BASE = 1_000_000_000L
        val ZERO = Natural(LongArray(0))
        val ONE = of(1)

        fun of(n: Long): Natural {
            require(n >= 0)
            val out = LongArray(3)
            var v = n
            for (i in out.indices) { out[i] = v % BASE; v /= BASE }
            return trimmed(out)
        }

        private fun trimmed(limbs: LongArray): Natural {
            var size = limbs.size
            while (size > 0 && limbs[size - 1] == 0L) size--
            return Natural(if (size == limbs.size) limbs else limbs.copyOf(size))
        }
    }
}
