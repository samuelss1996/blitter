package es.soutullo.blitter.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import es.soutullo.blitter.model.Bill
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Someone who was in a bill. Without a name, the user. */
@Serializable
data class Known(val name: String? = null) {
    val isMe get() = name == null

    companion object { val ME = Known() }
}

/** People already used, to pick them again. */
@Serializable
data class Recents(val last: List<Known> = emptyList(), val all: List<Known> = emptyList()) {

    /** [people] become the group of the last time. */
    fun used(people: List<Known>) = if (people.isEmpty()) this else copy(last = people, all = joined(people, all))

    fun without(who: Known) = copy(last = last - who, all = all - who)

    /** Adds what there was before these. */
    fun after(older: Recents) = Recents(last.ifEmpty { older.last }, joined(all, older.all))

    private fun joined(first: List<Known>, then: List<Known>) = (first + then).distinctBy { it.name?.lowercase() }.take(MAX)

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

    fun recents(): Recents = read<Recents>(RECENTS) ?: read<NamesOnly>(NAMES_ONLY)?.recents() ?: Recents()

    private inline fun <reified T> read(name: String): T? = value(name)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    /** How the trial versions of 3.0.0 saved the recents until the 28th of December of 2026, with the user as one more name. */
    @Serializable
    private class NamesOnly(val last: List<String> = emptyList(), val all: List<String> = emptyList(), val me: String? = null) {
        fun recents() = Recents(last.known(), all.known())
        private fun List<String>.known() = map { if (it.equals(me, ignoreCase = true)) Known.ME else Known(it) }
    }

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

    private companion object { const val RECENTS = "known"; const val NAMES_ONLY = "recents"; const val IMPORTED = "imported" }
}
