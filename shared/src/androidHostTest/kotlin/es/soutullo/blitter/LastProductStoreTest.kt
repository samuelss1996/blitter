package es.soutullo.blitter

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Photo
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Words
import es.soutullo.blitter.data.Store
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What is in the database while a finished bill is corrected without products, as if the app were closed at each moment. */
class LastProductStoreTest {
    private val store = Store(BundledSQLiteDriver().open(":memory:"))
    private var time = 1_000L
    private val monies = listOf(euro, euro.copy(code = "JPY", symbol = "¥", digits = 0))

    private fun app() = App({ time++ }, { code -> monies.first { it.code == code } }, { euro }, { "24/12/2026" }, { true }, { bills, gone, recents ->
        store.save(bills, gone, recents)
    }).apply {
        load(store.bills(), store.recents(), state.settings)
        words = Words("Yo", "Persona %s", "Producto", "Descuento", "Servicio", "Impuestos", "Cuenta del %s", "Copia de %s", "%s %")
    }

    private val App.bill get() = assertNotNull(state.bill)
    private fun App.line(name: String) = bill.lines.first { it.name == name }.id

    /** Another start of the app, with what the database has. */
    private fun reopened(id: Long): Bill = app().run { open(id); assertEquals(Screen.Summary, state.screen); bill }

    private fun App.finished() = apply {
        newBill(); photoTaken(Photo("a.jpg", page("Pizza | 12,00", "Total | 12,00")))
        reviewDone(); typePerson(bill.nextId, "Ana"); startPicking()
        toggle(line("Pizza")); moreShares(line("Pizza"), 1); pickDone()
        toggle(line("Pizza")); pickDone()
        assertEquals(Step.DONE, bill.step)
    }

    @Test
    fun recoveringIt() = with(app()) {
        finished()
        val done = bill
        assertEquals(done, reopened(done.id))
        amend()
        amountLine(line("Pizza"), "15")
        val corrected = bill
        assertEquals(1_500L, reopened(done.id).lines.single().amount)
        deleteLine(line("Pizza"))
        forgetUndo(state.undo!!)
        // Also with what is written meanwhile.
        addCharge(ChargeKind.TAX); amountCharge(bill.charges.last().id, "2")
        chooseCurrency(); currency("JPY")
        assertEquals(corrected, reopened(done.id))
        back()
        assertEquals(Overlay.RecoverLastProduct, state.overlay)
        back()
        assertEquals(corrected, reopened(done.id))
        back(); recoverLastProduct()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(listOf(15L), bill.lines.map { it.amount })
        assertEquals(corrected.lines.single().shares, bill.lines.single().shares)
        assertEquals(listOf(2L), bill.charges.map { it.amount })
        assertEquals(bill, reopened(done.id))
        assertEquals(listOf(bill), store.bills())
    }

    @Test
    fun anotherOneInstead() = with(app()) {
        finished()
        val done = bill
        amend()
        val pizza = line("Pizza")
        amountLine(pizza, ""); nameLine(pizza, "")
        assertEquals(done, reopened(done.id))
        tidyReview()
        assertTrue(bill.lines.isEmpty())
        val id = bill.nextId
        nameLine(id, "Ensalada")
        assertEquals(done, reopened(done.id))
        amountLine(id, "8,50")
        val salad = reopened(done.id).lines.single()
        assertEquals(Triple("Ensalada", 850L, emptyMap<Int, Int>()), Triple(salad.name, salad.amount, salad.shares))
        reviewDone()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(bill, reopened(done.id))
    }

    @Test
    fun becomingADiscountAndBack() = with(app()) {
        finished()
        val done = bill
        amend()
        amountLine(line("Pizza"), "-3"); tidyReview()
        assertEquals(ChargeKind.DISCOUNT, bill.charges.single().kind)
        assertEquals(done, reopened(done.id))
        back(); recoverLastProduct()
        assertEquals(done, bill)
        assertEquals(done, reopened(done.id))
    }
}
