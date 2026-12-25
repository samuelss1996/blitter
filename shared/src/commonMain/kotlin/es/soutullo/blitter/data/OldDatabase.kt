package es.soutullo.blitter.data

import androidx.sqlite.SQLiteConnection
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.Charge
import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.Line
import es.soutullo.blitter.model.Money
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.model.Source
import es.soutullo.blitter.model.Step
import es.soutullo.blitter.model.Tip
import es.soutullo.blitter.model.pow10
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Reads `Bills.db`, the database of versions 1 and 2. It never writes to it. */
class OldDatabase(private val db: SQLiteConnection, private val money: Money, private val taxName: String) {

    fun bills(): List<Bill> {
        val people = rows("SELECT _id, name FROM person", 2).associate { it[0].toLong() to it[1] }
        val peopleOfLine = rows("SELECT bill_line_id, person_id FROM bill_line_person ORDER BY _id", 2)
            .groupBy({ it[0].toLong() }, { it[1].toLong() })
        val linesOfBill = rows("SELECT _id, bill_id, name, price FROM bill_line ORDER BY line_number, _id", 4).groupBy { it[1].toLong() }
        return rows("SELECT _id, name, tax, tip_percent, date, source, status FROM bill", 7).map { b ->
            val lines = linesOfBill[b[0].toLong()].orEmpty()
            val ids = lines.flatMap { peopleOfLine[it[0].toLong()].orEmpty() }.distinct().filter { it in people }
            val number = ids.withIndex().associate { (i, id) -> id to i + 1 }
            var next = ids.size + 1
            val done = b[6].toInt() == COMPLETED
            val all = lines.map { l ->
                val who = peopleOfLine[l[0].toLong()].orEmpty().mapNotNull { number[it] }
                Line(next++, l[2], minor(l[3]), who.associateWith { 1 }, nameByHand = b[5].toInt() == MANUAL, amountByHand = b[5].toInt() == MANUAL)
            }
            val (products, negative) = all.partition { it.amount >= 0 }
            val tax = minor(b[2])
            val charges = negative.map { Charge(it.id, it.name, it.amount, kind = ChargeKind.DISCOUNT) } +
                if (tax != 0L) listOf(Charge(next++, taxName, tax, kind = ChargeKind.TAX)) else emptyList()
            val tip = b[3].toDouble().coerceAtLeast(0.0)
            Bill(
                id = b[0].toLong(), name = b[1], date = b[4].toLong(), currency = money.code,
                source = if (b[5].toInt() == MANUAL) Source.HAND else Source.PHOTO,
                lines = products, charges = charges, people = ids.map { Person(number.getValue(it), people.getValue(it)) },
                // Versions 1 and 2 also counted the tax. A finished bill keeps the tip it had.
                tip = if (done && tax != 0L) Tip(fixed = ((products.sumOf { it.amount } + tax) * tip).roundToLong())
                else Tip((tip * 10_000).roundToInt().coerceAtMost(10_000)),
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
        val hasVisible = rows("PRAGMA table_info(person)", 2).any { it[1].equals("visible", ignoreCase = true) }
        val names = rows("SELECT name FROM person ${if (hasVisible) "WHERE visible = 1" else ""} ORDER BY last_date DESC, _id", 1).map { it[0] }
        val last = rows(
            "SELECT DISTINCT person.name, person._id FROM person JOIN bill_line_person ON person_id = person._id " +
                "JOIN bill_line ON bill_line_id = bill_line._id WHERE bill_id = (SELECT bill_id FROM bill_line JOIN bill_line_person " +
                "ON bill_line_id = bill_line._id JOIN bill ON bill_id = bill._id ORDER BY date DESC, bill._id DESC LIMIT 1) ORDER BY person._id", 1,
        ).map { it[0] }.filter { it in names }
        return Recents(last, names.take(Recents.MAX))
    }

    private fun minor(price: String) = (price.toDouble() * pow10(money.digits)).roundToLong()

    private fun rows(sql: String, columns: Int): List<List<String>> = db.prepare(sql).use { q ->
        buildList { while (q.step()) add(List(columns) { if (q.isNull(it)) "0" else q.getText(it) }) }
    }

    private companion object { const val MANUAL = 3; const val COMPLETED = 4 }
}
