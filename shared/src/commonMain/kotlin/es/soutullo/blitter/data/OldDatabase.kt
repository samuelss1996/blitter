package es.soutullo.blitter.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.Charge
import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.Line
import es.soutullo.blitter.model.Money
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.model.PersonKind
import es.soutullo.blitter.model.Source
import es.soutullo.blitter.model.Step
import es.soutullo.blitter.model.Tip
import es.soutullo.blitter.model.pow10
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Reads `Bills.db`, the database of versions 1 and 2. It never writes to it. [me] is how the app calls the user. */
class OldDatabase(private val db: SQLiteConnection, private val money: Money, private val me: String) {
    private class OldLine(val id: Long, val bill: Long, val name: String, val price: Double)

    fun bills(): List<Bill> {
        val people = rows("SELECT _id, name FROM person") { it.getLong(0) to it.getText(1) }.toMap()
        val peopleOfLine = rows("SELECT bill_line_id, person_id FROM bill_line_person ORDER BY _id") { it.getLong(0) to it.getLong(1) }.groupBy({ it.first }, { it.second })
        val linesOfBill = rows("SELECT _id, bill_id, name, price FROM bill_line ORDER BY line_number, _id") { OldLine(it.getLong(0), it.getLong(1), it.getText(2), it.getDouble(3)) }.groupBy { it.bill }
        return rows("SELECT _id, name, tax, tip_percent, date, source, status FROM bill") { b ->
            val id = b.getLong(0)
            val lines = linesOfBill[id].orEmpty()
            val ids = lines.flatMap { peopleOfLine[it.id].orEmpty() }.distinct().filter { it in people }
            val number = ids.withIndex().associate { (i, person) -> person to i + 1 }
            var next = ids.size + 1
            val byHand = b.getLong(5) == MANUAL
            val done = b.getLong(6) == COMPLETED
            val all = lines.map { l ->
                val who = peopleOfLine[l.id].orEmpty().mapNotNull { number[it] }
                Line(next++, l.name.ifBlank { null }, minor(l.price), who.associateWith { 1 }, nameByHand = byHand, amountByHand = byHand)
            }
            val (products, negative) = all.partition { it.amount >= 0 }
            val tax = minor(b.getDouble(2))
            val charges = negative.map { Charge(it.id, it.name, it.amount, kind = ChargeKind.DISCOUNT) } +
                if (tax != 0L) listOf(Charge(next++, amount = tax, kind = ChargeKind.TAX)) else emptyList()
            val tip = b.getDouble(3).coerceAtLeast(0.0)
            Bill(
                id = id, name = b.getText(1).ifBlank { null }, date = b.getLong(4), currency = money.code, source = if (byHand) Source.HAND else Source.PHOTO,
                lines = products, charges = charges,
                people = ids.map { person -> people.getValue(person).let { if (isMe(it)) Person(number.getValue(person), kind = PersonKind.ME) else Person(number.getValue(person), it) } },
                // Versions 1 and 2 also counted the tax. A finished bill keeps the tip it had.
                tip = if (done && tax != 0L) Tip(fixed = ((products.sumOf { it.amount } + tax) * tip).roundToLong(), chosen = true)
                else Tip((tip * 10_000).roundToInt().coerceAtMost(10_000), chosen = done || tip > 0),
                step = when {
                    done -> Step.DONE
                    ids.isNotEmpty() -> Step.PICK
                    else -> Step.REVIEW
                },
                adSeen = done, nextId = next,
            )
        }
    }

    fun recents(): Recents {
        // The column was added in version 3 of the database.
        val hasVisible = rows("PRAGMA table_info(person)") { it.getText(1) }.any { it.equals("visible", ignoreCase = true) }
        val names = rows("SELECT name FROM person ${if (hasVisible) "WHERE visible = 1" else ""} ORDER BY last_date DESC, _id") { it.getText(0) }
        val last = rows(
            "SELECT DISTINCT person.name, person._id FROM person JOIN bill_line_person ON person_id = person._id " +
                "JOIN bill_line ON bill_line_id = bill_line._id WHERE bill_id = (SELECT bill_id FROM bill_line JOIN bill_line_person " +
                "ON bill_line_id = bill_line._id JOIN bill ON bill_id = bill._id ORDER BY date DESC, bill._id DESC LIMIT 1) ORDER BY person._id",
        ) { it.getText(0) }.filter { it in names }
        fun List<String>.known() = map { if (isMe(it)) Known.ME else Known(it) }
        return Recents(last.known(), names.take(Recents.MAX).known())
    }

    /** The user was one more name, so this is the only way to know who it is. If there are "Me" and "me", only one of them. */
    private val myName by lazy { rows("SELECT name FROM person ORDER BY _id") { it.getText(0) }.filter { it.equals(me, ignoreCase = true) }.let { names -> names.firstOrNull { it == me } ?: names.firstOrNull() } }
    private fun isMe(name: String) = name == myName

    private fun minor(price: Double) = (price * pow10(money.digits)).roundToLong()

    /** Each number has to be read as what it is: as a text, Android only gives six figures. */
    private fun <T> rows(sql: String, read: (SQLiteStatement) -> T): List<T> = db.prepare(sql).use { q -> buildList { while (q.step()) add(read(q)) } }

    private companion object { const val MANUAL = 3L; const val COMPLETED = 4L }
}
