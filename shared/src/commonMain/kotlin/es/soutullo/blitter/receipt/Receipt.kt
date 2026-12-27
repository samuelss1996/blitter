package es.soutullo.blitter.receipt

import es.soutullo.blitter.model.ChargeKind
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** One word read in a photo. Coordinates are fractions of the width and the height. */
@Serializable
data class Word(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val confidence: Float = 1f)

/** What was read in a photo. [ratio] is its height divided by its width. */
@Serializable
data class Page(val words: List<Word>, val ratio: Float) {
    /** The letters are smaller than in any receipt that was ever read well. */
    val isFar get() = words.size >= 8 && words.map { it.bottom - it.top }.sorted().let { it[it.size / 2] } * ratio < 0.011f
}

data class ReadItem(
    val name: String,
    val amount: Long,
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val photo: Int = 0,
    val nameDoubt: Boolean = false,
    val amountDoubt: Boolean = false,
    /** The price as it was read, to know where it is. */
    val price: Word? = null,
)

data class ReadCharge(val kind: ChargeKind, val item: ReadItem)

/**
 * [totalAt] is the line of the total, if it is in the same photo. When [moreAfter], there is a higher total later, that the
 * lines do not explain: this one may be only of a part. [mayBePart] when its name says so, like "Total food". [lines] are all the
 * ones with a price, whatever they are.
 */
data class Receipt(
    val name: String?, val items: List<ReadItem>, val charges: List<ReadCharge>, val total: Long?, val totalAt: ReadItem? = null, val moreAfter: Boolean = false,
    val lines: List<ReadItem> = emptyList(), val mayBePart: Boolean = false,
) {
    val sum get() = items.sumOf { it.amount } + charges.sumOf { it.item.amount }
    /** What the sum lacks or exceeds. */
    val error get() = total?.let { abs(it - sum) }
    val balanced get() = items.isNotEmpty() && total != null && total == sum

    /** Where prices include taxes, the receipt also prints how much they are. They do not add to the total. */
    fun withoutIncludedTaxes(): Receipt {
        val extra = charges.filter { it.kind != ChargeKind.DISCOUNT }
        if (total == null || balanced || extra.isEmpty() || extra.size > 8) return this
        // The combination that keeps the most charges.
        val sets = (0 until (1 shl extra.size) - 1).sortedByDescending { it.countOneBits() }
        for (set in sets) {
            val out = extra.filterIndexed { i, _ -> set and (1 shl i) == 0 }
            val keep = copy(charges = charges.filter { c -> out.none { it === c } })
            if (keep.balanced) return keep
        }
        return this
    }

    /** Adds the rest of a long receipt, read in photo number [photo], skipping the products that are in both. */
    fun plus(next: Receipt, photo: Int): Receipt {
        val repeated = (minOf(items.size, next.items.size) downTo 1).firstOrNull { n ->
            items.takeLast(n).zip(next.items.take(n)).all { (a, b) -> a.amount == b.amount && similar(a.name, b.name) }
        } ?: 0
        return Receipt(
            name ?: next.name,
            items + next.items.drop(repeated).map { it.copy(photo = photo) },
            charges.filter { c -> next.charges.none { it.item.amount == c.item.amount && it.kind == c.kind } } +
                next.charges.map { it.copy(item = it.item.copy(photo = photo)) },
            next.total ?: total, next.totalAt, next.moreAfter, mayBePart = next.mayBePart,
        ).withoutIncludedTaxes()
    }
}

/** At least two thirds of the letters match, to accept small reading errors. */
internal fun similar(a: String, b: String): Boolean {
    val x = a.lowercase().filter { it.isLetterOrDigit() }
    val y = b.lowercase().filter { it.isLetterOrDigit() }
    if (x.isEmpty() || y.isEmpty()) return x == y
    return lettersInCommon(x, y) * 3 >= maxOf(x.length, y.length) * 2
}

/** The most that are in both in the same order. */
internal fun lettersInCommon(x: String, y: String): Int {
    var row = IntArray(y.length + 1)
    for (i in x.indices) {
        val next = IntArray(y.length + 1)
        for (j in y.indices) next[j + 1] = if (x[i] == y[j]) row[j] + 1 else maxOf(row[j + 1], next[j])
        row = next
    }
    return row[y.length]
}
