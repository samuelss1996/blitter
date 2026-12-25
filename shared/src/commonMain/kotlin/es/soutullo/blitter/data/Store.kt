package es.soutullo.blitter.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import es.soutullo.blitter.model.Bill
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Names already used, to pick them again. [me] is the one of the user, that depends on the language. */
@Serializable
data class Recents(val last: List<String> = emptyList(), val all: List<String> = emptyList(), val me: String? = null) {

    /** [names] become the group of the last time. */
    fun used(names: List<String>) = if (names.isEmpty()) this else copy(last = names, all = joined(names, all))

    fun without(name: String) = copy(last = last - name, all = all - name)

    /** The user is now called [name]. */
    fun calling(name: String): Recents {
        fun List<String>.renamed() = map { if (it.equals(me, ignoreCase = true)) name else it }.distinctBy { it.lowercase() }
        return if (me == name) this else Recents(last.renamed(), all.renamed(), name)
    }

    /** Adds what there was before these. */
    fun after(older: Recents) = Recents(last.ifEmpty { older.last }, joined(all, older.all), me ?: older.me)

    private fun joined(first: List<String>, then: List<String>) = (first + then).distinctBy { it.lowercase() }.take(MAX)

    companion object { const val MAX = 200 }
}

/** The saved bills. Each one is a JSON document, so new fields do not need to change the database. */
class Store(private val db: SQLiteConnection) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    init {
        db.execSQL("CREATE TABLE IF NOT EXISTS bill (id INTEGER PRIMARY KEY, date INTEGER NOT NULL, content TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS value (name TEXT PRIMARY KEY, content TEXT NOT NULL)")
    }

    /** Newest first. */
    fun bills(): List<Bill> = db.prepare("SELECT content FROM bill ORDER BY date DESC, id DESC").use { q ->
        // A bill that cannot be read is skipped, but it is still in the database.
        buildList { while (q.step()) runCatching { json.decodeFromString<Bill>(q.getText(0)) }.onSuccess { add(it) } }
    }

    fun recents(): Recents = value(RECENTS)?.let { runCatching { json.decodeFromString<Recents>(it) }.getOrNull() } ?: Recents()

    fun save(bills: List<Bill>, deleted: Collection<Long> = emptyList(), recents: Recents? = null) = transaction {
        put(bills, "REPLACE")
        db.prepare("DELETE FROM bill WHERE id = ?").use { q -> for (id in deleted) { q.bindLong(1, id); q.step(); q.reset() } }
        if (recents != null) put(RECENTS, json.encodeToString(recents))
    }

    val imported get() = value(IMPORTED) != null

    /**
     * Saves the data of versions 1 and 2 and remembers it, so it is not imported again. All or nothing: if it fails, it is
     * done the next time, and what was made in between stays.
     */
    fun import(bills: List<Bill>, recents: Recents) = transaction {
        put(bills, "IGNORE")
        put(RECENTS, json.encodeToString(recents().after(recents)))
        put(IMPORTED, bills.size.toString())
    }

    private fun put(bills: List<Bill>, ifThere: String) = db.prepare("INSERT OR $ifThere INTO bill (id, date, content) VALUES (?, ?, ?)").use { q ->
        for (b in bills) { q.bindLong(1, b.id); q.bindLong(2, b.date); q.bindText(3, json.encodeToString(b)); q.step(); q.reset() }
    }

    private fun value(name: String): String? = db.prepare("SELECT content FROM value WHERE name = ?").use { q ->
        q.bindText(1, name); if (q.step()) q.getText(0) else null
    }

    private fun put(name: String, content: String) = db.prepare("INSERT OR REPLACE INTO value (name, content) VALUES (?, ?)").use { q ->
        q.bindText(1, name); q.bindText(2, content); q.step(); Unit
    }

    private fun transaction(work: () -> Unit) {
        db.execSQL("BEGIN IMMEDIATE")
        try { work(); db.execSQL("COMMIT") } catch (e: Throwable) { db.execSQL("ROLLBACK"); throw e }
    }

    private companion object { const val RECENTS = "recents"; const val IMPORTED = "imported" }
}
