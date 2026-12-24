package es.soutullo.blitter.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import es.soutullo.blitter.model.Bill
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Names already used, to pick them again. */
@Serializable
data class Recents(val last: List<String> = emptyList(), val all: List<String> = emptyList()) {

    /** [names] become the group of the last time. */
    fun used(names: List<String>) = if (names.isEmpty()) this else
        Recents(names, (names + all).distinctBy { it.lowercase() }.take(MAX))

    fun without(name: String) = Recents(last - name, all - name)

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
        db.prepare("INSERT OR REPLACE INTO bill (id, date, content) VALUES (?, ?, ?)").use { q ->
            for (b in bills) {
                q.bindLong(1, b.id); q.bindLong(2, b.date); q.bindText(3, json.encodeToString(b))
                q.step(); q.reset()
            }
        }
        db.prepare("DELETE FROM bill WHERE id = ?").use { q -> for (id in deleted) { q.bindLong(1, id); q.step(); q.reset() } }
        if (recents != null) put(RECENTS, json.encodeToString(recents))
    }

    val imported get() = value(IMPORTED) != null

    /** Saves the data of versions 1 and 2 and remembers it, so it is not imported again. */
    fun import(bills: List<Bill>, recents: Recents) = transaction {
        saveAll(bills)
        put(RECENTS, json.encodeToString(recents))
        put(IMPORTED, bills.size.toString())
    }

    private fun saveAll(bills: List<Bill>) = db.prepare("INSERT OR IGNORE INTO bill (id, date, content) VALUES (?, ?, ?)").use { q ->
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
