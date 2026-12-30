package es.soutullo.blitter

import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Photo
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Settings
import es.soutullo.blitter.app.Words
import es.soutullo.blitter.app.finds
import es.soutullo.blitter.data.Known
import es.soutullo.blitter.data.Recents
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.Line
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.model.PersonKind
import es.soutullo.blitter.model.Source
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.model.Step
import es.soutullo.blitter.model.toSplit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The search by person, the list of people that grows and what is left to split before sharing. */
class PeopleAndPendingTest {
    private var time = 1_000L

    private fun app(bills: List<Bill> = emptyList()) = App({ time++ }, { euro }, { euro }, { "24/12/2026" }, { true }, { _, _, _ -> }).apply {
        load(bills, Recents(listOf(Known.ME, Known("Brais")), listOf(Known.ME, Known("Brais"), Known("Carme"))), Settings())
        words = Words("Yo", "Persona %s", "Producto", "Descuento", "Servicio", "Impuestos", "Cuenta del %s", "Copia de %s", "%s %")
    }

    private val App.bill get() = assertNotNull(state.bill)
    private val App.people get() = bill.people.map { nameOf(it) }
    private val App.line get() = { name: String -> bill.lines.first { productOf(it) == name }.id }

    private fun bill(id: Long, name: String?, vararg people: Person) =
        Bill(id = id, name = name, date = id, currency = "EUR", source = Source.HAND, lines = listOf(Line(1, "Pan", 100)), people = people.toList(), step = Step.DONE, nextId = 10)

    /** Pulpo for Ana and Brais, bread for nobody and wine for Carme. */
    private fun App.picked() = apply {
        newBill(); photoTaken(Photo("a.jpg", page("CASA PEPA", "2 Pulpo | 33,00", "Pan | 4,50", "Vino | 12,00", "TOTAL | 49,50")))
        reviewDone(); removePerson(bill.people.single().id)
        listOf("Ana", "Brais", "Carme").forEach { typePerson(bill.nextId, it) }
        startPicking()
        toggle(line("Pulpo")); pickDone(); toggle(line("Pulpo")); pickDone(); toggle(line("Vino")); pickDone()
    }

    @Test
    fun searchingByPerson() {
        val pepa = bill(1, "Casa Pepa", Person(1, "Ánxela"), Person(2, kind = PersonKind.ME))
        val peirao = bill(2, "O Peirao", Person(1, "Brais"), Person(2, kind = PersonKind.UNNAMED, number = 2))
        val nameless = bill(3, null, Person(1, "Carme"))
        with(app(listOf(pepa, peirao, nameless))) {
            fun found(text: String) = run { search(text); foundBills.map { it.id } }
            // By the name of the bill, as before.
            assertEquals(listOf(2L), found("peirao"))
            // By someone in it, without accents or capitals, and with the names in the language of the phone.
            assertEquals(listOf(1L), found("ANXELA"))
            assertEquals(listOf(1L), found("yo"))
            assertEquals(listOf(2L), found("persona 2"))
            assertEquals(listOf(3L), found("carm"))
            assertEquals(listOf(3L), found("cuenta del"))
            assertEquals(emptyList(), found("diego"))
            assertEquals(listOf(1L, 2L, 3L), found("  "))
            closeTop()
            assertEquals(listOf(1L, 2L, 3L), foundBills.map { it.id })
            assertTrue(finds(pepa, "") && !finds(pepa, "brais"))
        }
    }

    /** Choosing all, or dragging over them, with a search by person takes only the bills where that person is. */
    @Test
    fun choosingWhatWasFoundByPerson() {
        val bills = listOf(
            bill(4, "Ana's", Person(1, "Carme")), bill(3, "Mercado", Person(1, "Brais"), Person(2, "Ána")),
            bill(2, "O Peirao", Person(1, "Brais")), bill(1, "Casa Pepa", Person(1, "Ana")),
        )
        with(app(bills)) {
            search("ana")
            // The newest first: by the name of a person, and by the name of the bill.
            assertEquals(listOf(4L, 3L, 1L), listed.map { it.id })
            select(4); selectAll()
            assertTrue(allSelected)
            assertEquals(setOf(1L, 3L, 4L), state.selected)
            selectAll()
            assertEquals(emptySet(), state.selected)
            // Dragging from the first found to the last one leaves out the bill in between that was not found.
            selectBetween(4, 1, emptySet())
            assertEquals(setOf(1L, 3L, 4L), state.selected)
            deleteSelected()
            assertEquals(listOf(2L), state.bills.map { it.id })
        }
    }

    /** What the line to add does: what is written counts at once, and the next name is written in a new line. */
    @Test
    fun theListGrowsFromItsLastLine() = with(app()) {
        newBill(); byHand()
        val pizza = bill.nextId
        nameLine(pizza, "Pizza"); amountLine(pizza, "12"); reviewDone()
        assertEquals(Screen.Names, state.screen)
        assertEquals(listOf("Yo"), people)
        val ana = bill.nextId
        typePerson(ana, "A"); typePerson(ana, "Ana")
        assertEquals(listOf("Yo", "Ana"), people)
        typePerson(bill.nextId, "Brais")
        // Without a name, while the line is empty.
        addUnnamed()
        assertEquals(listOf("Yo", "Ana", "Brais", "Persona 4"), people)
        // A long name is cut, and a repeated one told apart on leaving.
        typePerson(bill.nextId, "Bartolomé Esteban Murillo de la Fuente")
        typePerson(bill.nextId, "ana")
        tidyPeople()
        assertEquals(listOf("Yo", "Ana", "Brais", "Persona 4", "Bartolomé Esteban Murillo de la Fuente".take(24), "ana 2"), people)
        // Recents, as a group or one by one.
        togglePerson(Known("Carme"))
        assertTrue("Carme" in people)
        togglePerson(Known("Carme"))
        assertFalse("Carme" in people)
        startPicking()
        assertEquals(Screen.Pick(0), state.screen)
    }

    /** Writing over a name that already has products keeps them. */
    @Test
    fun renamingKeepsWhatWasPicked() = with(app()) {
        picked()
        val ana = bill.people.first().id
        repeat(5) { if (state.screen != Screen.Names) back() }
        assertEquals(Screen.Names, state.screen)
        val before = bill.lines.map { it.shares }
        typePerson(ana, ""); typePerson(ana, "Anxo")
        tidyPeople()
        assertEquals(listOf("Anxo", "Brais", "Carme"), people)
        assertEquals(before, bill.lines.map { it.shares })
    }

    @Test
    fun whatIsLeftToSplit() = with(app()) {
        picked()
        assertTrue(state.screen is Screen.Rest)
        // The bread, with nothing else on it.
        assertEquals(450, Split(bill).toSplit)
        tipPercent("10")
        val split = Split(bill)
        // With its part of the tip: with what each one pays, the whole bill.
        assertEquals(split.whole.total, split.toSplit!! + split.pays.values.sum())
        assertEquals(split.missing, split.toSplit)
        shareRest()
        assertNull(Split(bill).toSplit)
    }

    /** Someone's part is not shared while something is still to be split. */
    @Test
    fun amendingLeavesSomethingToSplit() = with(app()) {
        picked(); shareRest()
        val id = bill.id
        finish(); open(id)
        assertNull(Split(bill).toSplit)
        amend()
        val bread = bill.nextId
        nameLine(bread, "Pan"); amountLine(bread, "6")
        reviewDone()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(600, Split(bill).toSplit)
        sharePending(); shareRest()
        assertNull(Split(bill).toSplit)
    }

    @Test
    fun whatSomeoneLeftIsToSplit() = with(app()) {
        picked(); shareRest()
        val carme = bill.people.last()
        removeChoosing(carme.id)
        // The wine and her part of the bread.
        assertEquals(1_350, Split(bill).toSplit)
        shareRest()
        assertNull(Split(bill).toSplit)
    }
}
