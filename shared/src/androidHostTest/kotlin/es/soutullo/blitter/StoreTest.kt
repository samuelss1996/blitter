package es.soutullo.blitter

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import es.soutullo.blitter.data.Known
import es.soutullo.blitter.data.OldDatabase
import es.soutullo.blitter.data.Recents
import es.soutullo.blitter.data.Store
import es.soutullo.blitter.model.Source
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.model.Step
import es.soutullo.blitter.model.Tip
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StoreTest {
    private fun db() = BundledSQLiteDriver().open(":memory:")

    /** Tables as version 2.3.0 creates them. */
    private fun old(visible: Boolean = true): SQLiteConnection = db().apply {
        execSQL("CREATE TABLE bill ( _id INTEGER PRIMARY KEY,name TEXT NOT NULL,tax REAL NOT NULL,tip_percent REAL NOT NULL,date INTEGER NOT NULL,source INTEGER NOT NULL,status INTEGER NOT NULL)")
        execSQL("CREATE TABLE bill_line ( _id INTEGER PRIMARY KEY,bill_id INTEGER NOT NULL,line_number INTEGER NOT NULL,name TEXT NOT NULL,price REAL NOT NULL,FOREIGN KEY (bill_id) REFERENCES bill(_id) ON DELETE CASCADE)")
        execSQL("CREATE TABLE person ( _id INTEGER PRIMARY KEY,name TEXT NOT NULL UNIQUE,last_date INTEGER NOT NULL${if (visible) ",visible INTEGER NOT NULL DEFAULT 1" else ""})")
        execSQL("CREATE TABLE bill_line_person ( _id INTEGER PRIMARY KEY,bill_line_id INTEGER NOT NULL,person_id INTEGER NOT NULL)")
        execSQL("INSERT INTO bill VALUES (1,'Cena',2.81,0.10,1000,1,4),(2,'Sin acabar',0,-1.0,2000,3,3),(3,'Solo leída',0,-1.0,3000,1,2),(4,'Propina',0,0.15,1782000000000,2,4)")
        execSQL("INSERT INTO bill_line VALUES (1,1,0,'Burger',12.5),(2,1,1,'Salad',10.75),(3,1,2,'Tea',3.25),(4,1,3,'Cake',7.5),(5,2,0,'Pan',0.1),(6,2,1,'Vino',0.2),(7,3,0,'Agua',1.8),(8,4,0,'Pizza',19.99)")
        execSQL("INSERT INTO person (_id,name,last_date) VALUES (5,'Ana',10),(6,'Brais',20),(7,'Carme',30)")
        if (visible) execSQL("UPDATE person SET visible = 0 WHERE _id = 7")
        execSQL("INSERT INTO bill_line_person VALUES (1,1,5),(2,2,6),(3,3,5),(4,3,6),(5,4,6),(6,5,7),(7,8,5),(8,8,6)")
    }

    @Test
    fun oldBills() {
        val bills = OldDatabase(old(), euro, "Impuestos", "ana").bills().associateBy { it.id }
        val dinner = bills.getValue(1)
        assertEquals("Cena", dinner.name)
        assertEquals(Step.DONE, dinner.step)
        assertEquals(listOf(1_250L, 1_075, 325, 750), dinner.lines.map { it.amount })
        assertEquals(listOf("" to true, "Brais" to false), dinner.people.map { it.name to it.isMe })
        val split = Split(dinner)
        // (34.00 + 2.81) * 1.10, like in version 2.
        assertEquals(4_049, split.total)
        assertEquals(0, split.pending)
        assertEquals(split.total, split.pays.values.sum())

        assertEquals(Step.PICK, bills.getValue(2).step)
        assertEquals(Source.HAND, bills.getValue(2).source)
        assertEquals(listOf(10L, 20), bills.getValue(2).lines.map { it.amount })
        assertEquals(20, Split(bills.getValue(2)).pending)
        assertEquals(Step.REVIEW, bills.getValue(3).step)
        assertEquals(Tip(1_500, chosen = true), bills.getValue(4).tip)
        assertEquals(1_782_000_000_000, bills.getValue(4).date)
        // The number of the next line or person is free.
        assertTrue(bills.values.all { b -> (b.lines.map { it.id } + b.people.map { it.id } + b.charges.map { it.id }).let { ids -> ids.distinct() == ids && ids.all { it < b.nextId } } })
    }

    @Test
    fun oldRecents() {
        assertEquals(Recents(listOf(Known.ME, Known("Brais")), listOf(Known("Brais"), Known.ME)), OldDatabase(old(), euro, "", "ana").recents())
        assertEquals(listOf(Known("Carme"), Known("Brais"), Known.ME), OldDatabase(old(visible = false), euro, "", "ana").recents().all)
    }

    /** The old app told apart capitals: "Yo" and "yo" could be two people. */
    @Test
    fun onlyOneIsTheUser() {
        val db = old().apply { execSQL("INSERT INTO person (_id,name,last_date) VALUES (8,'ANA',40)"); execSQL("INSERT INTO bill_line_person VALUES (9,1,8)") }
        val old = OldDatabase(db, euro, "", "Ana")
        assertEquals(setOf("" to true, "ANA" to false, "Brais" to false), old.bills().first { it.id == 1L }.people.map { it.name to it.isMe }.toSet())
        assertEquals(listOf(Known("ANA"), Known("Brais"), Known.ME), old.recents().all)
    }

    @Test
    fun savesAndReads() {
        val db = db()
        val store = Store(db)
        assertFalse(store.imported)
        val bills = OldDatabase(old(), euro, "Tax", "ana").bills()
        store.import(bills, Recents(all = listOf(Known("Ana"))))
        assertTrue(store.imported)
        assertEquals(bills.sortedByDescending { it.date }, Store(db).bills())
        val changed = bills[0].copy(name = "Otra")
        store.save(listOf(changed), listOf(2L, 3L), Recents(listOf(Known("Eva")), listOf(Known("Eva"), Known.ME)))
        assertEquals(setOf(1L, 4L), store.bills().map { it.id }.toSet())
        assertEquals("Otra", store.bills().first { it.id == 1L }.name)
        assertEquals(Recents(listOf(Known("Eva")), listOf(Known("Eva"), Known.ME)), Store(db).recents())
    }

    /** As the trial versions of 3.0.0 saved them. */
    @Test
    fun recentsWithOnlyNames() {
        val db = db()
        Store(db)
        db.execSQL("""INSERT INTO value VALUES ('recents', '{"last":["Yo","Eva"],"all":["Yo","Eva","Ana"],"me":"Yo"}')""")
        assertEquals(Recents(listOf(Known.ME, Known("Eva")), listOf(Known.ME, Known("Eva"), Known("Ana"))), Store(db).recents())
    }

    /** If the import failed the first time, what was made since then is not lost. */
    @Test
    fun aLateImportKeepsWhatIsNew() {
        val store = Store(db())
        val old = OldDatabase(old(), euro, "Tax", "ana")
        val new = old.bills()[0].copy(id = 5_000, name = "Nueva", date = 5_000)
        store.save(listOf(new), recents = Recents(listOf(Known("Eva")), listOf(Known("Eva"))))
        store.import(old.bills(), old.recents())
        assertEquals(5, store.bills().size)
        assertEquals(Recents(listOf(Known("Eva")), listOf(Known("Eva"), Known("Brais"), Known.ME)), store.recents())
    }

    /** All or nothing. */
    @Test
    fun aFailedImportLeavesNothing() {
        val db = db()
        val store = Store(db)
        db.execSQL("CREATE TRIGGER fail BEFORE INSERT ON value WHEN NEW.name = 'imported' BEGIN SELECT RAISE(ABORT, 'no'); END")
        assertFails { store.import(OldDatabase(old(), euro, "Tax", "ana").bills(), Recents(all = listOf(Known("Ana")))) }
        assertFalse(store.imported)
        assertEquals(emptyList(), store.bills())
        assertEquals(Recents(), store.recents())
        db.execSQL("DROP TRIGGER fail")
        store.import(OldDatabase(old(), euro, "Tax", "ana").bills(), Recents(all = listOf(Known("Ana"))))
        assertEquals(4, store.bills().size)
    }

    @Test
    fun oneDamagedBillDoesNotHideTheOthers() {
        val db = db()
        val store = Store(db)
        store.import(OldDatabase(old(), euro, "Tax", "ana").bills(), Recents())
        db.execSQL("UPDATE bill SET content = '{' WHERE id = 1")
        assertEquals(3, store.bills().size)
    }
}
