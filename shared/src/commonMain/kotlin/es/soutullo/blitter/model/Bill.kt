package es.soutullo.blitter.model

import kotlinx.serialization.Serializable

// Amounts are integers in the minor unit of the currency. Percentages are integers in hundredths: 12.5 % is 1250.

enum class Source { PHOTO, HAND }

/** Last step reached, to resume the bill where it was left. */
enum class Step { REVIEW, NAMES, PICK, REST, DONE }

/** A piece of a photo, as fractions of its width and height. */
@Serializable
data class Area(val photo: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

enum class PersonKind { NAMED, ME, UNNAMED }

// The names here are only the ones that someone wrote or that were on the receipt. The ones that the app gives are null: they are in
// the language of the phone, so they are not saved. `App.nameOf` says how to call each thing.

/** The user, and "Person 4", have no name. [number] is that 4. */
@Serializable
data class Person(val id: Int, val name: String? = null, val kind: PersonKind = PersonKind.NAMED, val number: Int = 0) {
    val isMe get() = kind == PersonKind.ME
}

/** Someone removed from the bill, when who pays for what they took is chosen apart. What they took still has their shares. */
@Serializable
data class Gone(
    val person: Person,
    /** Nobody: the rest of the people. */
    val payers: List<Int> = emptyList(),
    /** If not, it is still pending. */
    val settled: Boolean = false,
)

@Serializable
data class Line(
    val id: Int,
    val name: String? = null,
    val amount: Long = 0,
    /** Shares by person id. */
    val shares: Map<Int, Int> = emptyMap(),
    /** Split between all the people in the bill, including those added later. */
    val everyone: Boolean = false,
    /** Who got it in the last step: null if it was not decided there, empty if everyone. */
    val rest: List<Int>? = null,
    val nameByHand: Boolean = false,
    val amountByHand: Boolean = false,
    /** The price may have been read wrong. It only matters if the bill does not add up. */
    val amountDoubt: Boolean = false,
    val area: Area? = null,
    /** The user said that it is, or is not, a product. */
    val kindByHand: Boolean = false,
) {
    val isBlank get() = name.isNullOrBlank() && amount == 0L
    /** What stays a product when the review is tidied: not empty, and not a discount. */
    val isProduct get() = !isBlank && amount >= 0
    val taken get() = everyone || shares.isNotEmpty()
}

enum class ChargeKind { TAX, SERVICE, DISCOUNT }

/** Something on the receipt that is not a product. It is shared in proportion to what each person took. */
@Serializable
data class Charge(
    val id: Int,
    val name: String? = null,
    val amount: Long = 0,
    /** Over all the products. When set, [amount] follows it. */
    val percent: Int? = null,
    /** The name is only what is shown: it can be in any language and be changed. */
    val kind: ChargeKind = ChargeKind.TAX,
    val nameByHand: Boolean = false,
    val amountByHand: Boolean = false,
    val area: Area? = null,
    /** The user said that it is, or is not, a product. */
    val kindByHand: Boolean = false,
) {
    val isDiscount get() = kind == ChargeKind.DISCOUNT
}

@Serializable
data class Tip(
    val percent: Int = 0, val fixed: Long? = null,
    /** If not, it is the usual one and can still change. */
    val chosen: Boolean = false,
)

@Serializable
data class Bill(
    val id: Long,
    val name: String? = null,
    /** Epoch milliseconds. */
    val date: Long,
    val currency: String,
    val source: Source,
    val lines: List<Line> = emptyList(),
    val charges: List<Charge> = emptyList(),
    val people: List<Person> = emptyList(),
    val gone: List<Gone> = emptyList(),
    val tip: Tip = Tip(),
    /** The total printed on the receipt. */
    val readTotal: Long? = null,
    val photos: List<String> = emptyList(),
    val step: Step = Step.REVIEW,
    /** Index of the person choosing products when [step] is PICK. */
    val turn: Int = 0,
    val adSeen: Boolean = false,
    val nextId: Int = 1,
    /** When it was put in the trash. */
    val deleted: Long? = null,
) {
    val productsTotal get() = lines.sumOf { it.amount }
    val isEmpty get() = lines.isEmpty() && charges.isEmpty()
    /** Something would still be a product after tidying the review. */
    val hasProducts get() = lines.any { it.isProduct }
    /** Some product has a price: not only one being written. */
    val hasPrices get() = lines.any { it.amount > 0 }

    /** Nothing in it, or only what was read: nothing of what the user did would be lost with it. */
    val isUntouched get() = isEmpty || source == Source.PHOTO && people.all { it.isMe } && lines.none { it.everyone || it.shares.isNotEmpty() } && lines.none { it.nameByHand || it.amountByHand || it.kindByHand } && charges.none { it.nameByHand || it.amountByHand || it.kindByHand }
    val chargesTotal get() = charges.sumOf { it.amount }
    val total get() = productsTotal + chargesTotal
    val hasService get() = charges.any { it.kind == ChargeKind.SERVICE && it.amount > 0 }
    val balanced get() = readTotal != null && readTotal == total

    /** Those in the bill and those who left something that others pay. */
    val sharers get() = if (gone.isEmpty()) people else people + gone.map { it.person }

    fun sharesOf(line: Line): Map<Int, Int> = when {
        line.everyone -> people.associate { it.id to 1 }
        else -> sharers.mapNotNull { p -> line.shares[p.id]?.takeIf { it > 0 }?.let { p.id to it } }.toMap()
    }

    fun line(id: Int) = lines.firstOrNull { it.id == id }
    fun edit(id: Int, change: (Line) -> Line) = copy(lines = lines.map { if (it.id == id) change(it) else it })
    fun editCharge(id: Int, change: (Charge) -> Charge) = copy(charges = charges.map { if (it.id == id) change(it) else it })

    /** Percentage charges follow the products. */
    fun recalculated(): Bill = productsTotal.let { products ->
        copy(charges = charges.map { c ->
            if (c.percent == null) c else c.copy(amount = percentOf(products, c.percent).let { if (c.isDiscount) -it else it })
        })
    }

    /** The same numbers in another currency: nothing is converted. [change] adapts them to its decimals. */
    fun inCurrency(code: String, change: (Long) -> Long) = copy(
        currency = code, readTotal = readTotal?.let(change), tip = tip.copy(fixed = tip.fixed?.let(change)),
        lines = lines.map { it.copy(amount = change(it.amount)) }, charges = charges.map { it.copy(amount = change(it.amount)) },
    ).recalculated()

    /** As if [person] had never been here: what they shared is for those who shared it. */
    fun without(person: Int) = copy(
        people = people.filter { it.id != person },
        gone = gone.filter { it.person.id != person }.map { it.copy(payers = it.payers - person) },
        lines = lines.map { l ->
            val rest = l.rest?.filter { it != person }
            l.copy(shares = l.shares - person, rest = if (rest?.isEmpty() == true && !l.rest.isEmpty()) null else rest)
        },
    )

    /** [person] leaves, but what they took is not shared again: someone will pay for it. */
    fun leaving(person: Int): Bill {
        val who = people.firstOrNull { it.id == person } ?: return this
        return copy(
            people = people - who,
            gone = gone.map { it.copy(payers = it.payers - person) } + Gone(who),
            lines = lines.map { l -> sharesOf(l).let { if (person in it) l.copy(shares = it, everyone = false, rest = null) else l } },
        )
    }
}
