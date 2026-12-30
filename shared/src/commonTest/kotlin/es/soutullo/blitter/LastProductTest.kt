package es.soutullo.blitter

import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Message
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Photo
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Words
import es.soutullo.blitter.data.Recents
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.model.PersonKind
import es.soutullo.blitter.model.Source
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.model.Step
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Correcting a finished bill and taking away its products, and making a shared product a charge. */
class LastProductTest {
    private val saved = mutableMapOf<Long, Bill>()
    private var time = 1_000L
    private val monies = listOf(euro, euro.copy(code = "JPY", symbol = "¥", digits = 0), euro.copy(code = "GBP", symbol = "£"))

    private fun app(bills: List<Bill> = emptyList()) = App({ time++ }, { code -> monies.first { it.code == code } }, { euro }, { "24/12/2026" }, { true }, { bills, gone, _ ->
        bills.forEach { saved[it.id] = it }
        saved.keys -= gone.toSet()
    }).apply {
        load(bills, Recents(), state.settings)
        words = Words("Yo", "Persona %s", "Producto", "Descuento", "Servicio", "Impuestos", "Cuenta del %s", "Copia de %s", "%s %")
    }

    /** What is open, and what is in the list and on the disk. */
    private val App.bill get() = assertNotNull(state.bill)
    private val App.kept get() = state.bills.single { it.id == bill.id }
    private fun App.line(name: String) = bill.lines.first { it.name == name }.id
    private fun App.assertSaved() = assertEquals((state.bills + state.trash).associateBy { it.id }, saved.toMap())

    /** The pizza is 2 parts for me and 1 for Ana. The rest is only mine. */
    private fun App.finished(vararg lines: String = arrayOf("Pizza | 12,00", "Total | 12,00")) = apply {
        newBill(); photoTaken(Photo("a.jpg", page(*lines)))
        reviewDone(); typePerson(bill.nextId, "Ana"); startPicking()
        toggleAll(); moreShares(line("Pizza"), 1); pickDone()
        toggle(line("Pizza")); pickDone()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(Step.DONE, bill.step)
        assertEquals(mapOf(bill.people[0].id to 2, bill.people[1].id to 1), bill.lines.first { it.name == "Pizza" }.shares)
    }

    private fun App.amendAndEmpty(): Bill {
        val done = bill
        amend()
        for (l in bill.lines.toList()) deleteLine(l.id)
        assertTrue(bill.lines.isEmpty())
        return done
    }

    @Test
    fun theLastProductIsKeptUntilGoingBack() = with(app()) {
        finished()
        val done = bill
        amend()
        deleteLine(line("Pizza"))
        assertEquals(Message.ProductDeleted, state.undo?.message)
        assertTrue(bill.lines.isEmpty())
        // The empty one is only on the screen.
        assertEquals(done, kept)
        assertEquals(done, saved[done.id])
        // «Done» does nothing without products.
        reviewDone()
        assertEquals(Screen.Review(amending = true), state.screen)
        assertTrue(bill.lines.isEmpty())
        // The message can still undo it, and then everything is as it was.
        val gone = state
        undo()
        assertEquals(done, bill)
        assertEquals(gone.undo!!.state, state)
        deleteLine(line("Pizza"))
        // After the message is gone, going back asks.
        forgetUndo(state.undo!!)
        back()
        assertEquals(Overlay.RecoverLastProduct, state.overlay)
        assertEquals(Screen.Review(amending = true), state.screen)
        // Going back again or cancelling goes on correcting it.
        back()
        assertNull(state.overlay)
        assertEquals(Screen.Review(amending = true), state.screen)
        assertTrue(bill.lines.isEmpty())
        back(); show(null)
        assertNull(state.overlay)
        assertTrue(bill.lines.isEmpty())
        assertEquals(done, saved[done.id])
        // Where back leads is the same question.
        assertEquals(Overlay.RecoverLastProduct, beforeThis().overlay)
        back()
        recoverLastProduct()
        assertEquals(Screen.Summary, state.screen)
        assertNull(state.overlay)
        assertNull(state.undo)
        assertEquals(done, bill)
        assertEquals(done, kept)
        assertSaved()
    }

    /** The others changed before the last one stay changed. */
    @Test
    fun onlyTheLastOneComesBack() = with(app()) {
        finished("Pizza | 12,00", "Agua | 2,00", "Total | 14,00")
        amend()
        amountLine(line("Pizza"), "15")
        deleteLine(line("Agua"))
        val before = bill
        assertEquals(before, saved[before.id])
        deleteLine(line("Pizza"))
        back(); recoverLastProduct()
        assertEquals(before, bill)
        assertEquals(listOf("Pizza" to 1_500L), bill.lines.map { it.name to it.amount })
        assertSaved()
    }

    /** Only the last one comes back, as it was before emptying it: not the ones deleted before, even if the disk still has them. */
    @Test
    fun deletedBeforeDoNotComeBack() = with(app()) {
        finished("Pizza | 12,00", "Agua | 2,00", "Total | 14,00")
        val done = bill
        amend()
        val pizza = line("Pizza")
        amountLine(pizza, "0")
        deleteLine(line("Agua"))
        for (name in listOf("Pizz", "Piz", "Pi", "P", "")) nameLine(pizza, name)
        tidyReview()
        assertTrue(bill.lines.isEmpty())
        // If the app were closed now, the last version with prices is there.
        assertEquals(listOf("Pizza" to 0L, "Agua" to 200L), saved.getValue(done.id).lines.map { it.name to it.amount })
        back()
        assertEquals(Overlay.RecoverLastProduct, state.overlay)
        recoverLastProduct()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(listOf("Pizza" to 0L), bill.lines.map { it.name to it.amount })
        assertEquals(done.line(pizza)!!.copy(amount = 0, amountByHand = true), bill.line(pizza))
        assertEquals(listOf("Pizza"), saved.getValue(done.id).lines.map { it.name })
        assertSaved()
    }

    /** Erasing the name and then the price, letter by letter, takes back the whole line. */
    @Test
    fun erasedLetterByLetter() = with(app()) {
        finished()
        val done = bill
        amend()
        val id = line("Pizza")
        for (name in listOf("Pizz", "Piz", "Pi", "P", "")) nameLine(id, name)
        for (amount in listOf("12,0", "12", "1", "")) amountLine(id, amount)
        assertTrue(bill.lines.single().isBlank)
        back(); recoverLastProduct()
        assertEquals(done, bill)
        assertSaved()
    }

    /** What was finished before emptying it stays, also a shorter name. */
    @Test
    fun renamedBeforeEmptyingIt() {
        for (name in listOf("Pasta", "Piz")) with(app()) {
            saved.clear()
            finished()
            val done = bill
            amend()
            val id = line("Pizza")
            nameLine(id, name)
            // Leaving the field.
            tidyReview()
            for (end in name.indices.reversed()) nameLine(id, name.take(end))
            amountLine(id, "")
            back(); recoverLastProduct()
            assertEquals(done.line(id)!!.copy(name = name, nameByHand = true), bill.line(id))
            assertSaved()
        }
    }

    /** One written meanwhile and deleted without a price does not take its place. */
    @Test
    fun aHalfWrittenOneDeleted() = with(app()) {
        finished()
        val done = amendAndEmpty()
        val id = bill.nextId
        nameLine(id, "Ensalada")
        deleteLine(id)
        back(); recoverLastProduct()
        assertEquals(done.copy(nextId = id + 1), bill)
        assertSaved()
    }

    /** Changing to a currency without decimals while it has no products also says that the one to take back is rounded. */
    @Test
    fun roundedMeanwhile() = with(app()) {
        finished("Pizza | 12,34", "Total | 12,34")
        val done = amendAndEmpty()
        chooseCurrency(); currency("JPY")
        assertEquals(Message.Rounded, state.undo?.message)
        undo()
        assertEquals("EUR", bill.currency)
        back(); recoverLastProduct()
        assertEquals(done, bill)
        amendAndEmpty()
        chooseCurrency(); currency("JPY")
        back(); recoverLastProduct()
        assertEquals(listOf(12L), bill.lines.map { it.amount })
        assertSaved()
        // Without decimals lost, nothing is said.
        amendAndEmpty()
        chooseCurrency(); currency("GBP")
        assertNull(state.undo)
    }

    /** A new product starts without what the old one had, and it is saved as soon as it has a price. */
    @Test
    fun anotherOneInstead() = with(app()) {
        finished()
        val done = amendAndEmpty()
        val id = bill.nextId
        nameLine(id, "Ensalada")
        // Only a name: it could still be left without anything.
        assertEquals(done, saved[done.id])
        amountLine(id, "8,50")
        assertEquals(bill, kept)
        assertEquals(listOf(Triple("Ensalada", 850L, emptyMap<Int, Int>())), saved.getValue(done.id).lines.map { Triple(it.name, it.amount, it.shares) })
        back()
        assertEquals(Screen.Summary, state.screen)
        assertNull(state.overlay)
        assertEquals(850, Split(bill).pending)
        // The pizza is not there to take back any more.
        amend(); deleteLine(id); back(); recoverLastProduct()
        assertEquals(listOf("Ensalada"), bill.lines.map { it.name })
        assertSaved()
    }

    @Test
    fun anotherOneLeftHalfWritten() = with(app()) {
        finished()
        val done = amendAndEmpty()
        val id = bill.nextId
        nameLine(id, "E")
        // Closed now, the pizza is still there.
        val reopened = app(saved.values.toList()).apply { open(done.id) }
        assertEquals(done, reopened.bill)
        nameLine(id, "")
        tidyReview()
        assertTrue(bill.lines.isEmpty())
        back()
        assertEquals(Overlay.RecoverLastProduct, state.overlay)
        recoverLastProduct()
        // Only the number for the next line changed.
        assertEquals(done.copy(nextId = id + 1), bill)
        assertSaved()
    }

    @Test
    fun aProductWithoutPriceIsSavedWhenLeaving() = with(app()) {
        finished()
        val done = bill
        amend()
        amountLine(line("Pizza"), "")
        assertEquals(0L, bill.lines.single().amount)
        assertEquals(done, saved[done.id])
        // It is wanted like that.
        reviewDone()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(0L, saved.getValue(done.id).lines.single().amount)
        assertEquals(done.lines.single().shares, bill.lines.single().shares)
        assertSaved()
        amend(); amountLine(line("Pizza"), "13"); back()
        assertEquals(1_300L, saved.getValue(done.id).lines.single().amount)
    }

    /** Erasing what it says, without deleting the line. */
    @Test
    fun writtenUntilBlank() = with(app()) {
        finished()
        val done = bill
        amend()
        val id = line("Pizza")
        amountLine(id, ""); nameLine(id, "")
        assertTrue(bill.lines.single().isBlank)
        assertEquals(done, saved[done.id])
        back()
        assertTrue(bill.lines.isEmpty())
        assertEquals(Overlay.RecoverLastProduct, state.overlay)
        recoverLastProduct()
        assertEquals(done, bill)
        assertSaved()
    }

    /** A negative price makes it a discount, with the same id. */
    @Test
    fun becomingADiscount() = with(app()) {
        finished()
        val done = bill
        amend()
        val id = line("Pizza")
        amountLine(id, "-5")
        tidyReview()
        assertTrue(bill.lines.isEmpty())
        assertEquals(listOf(id to ChargeKind.DISCOUNT), bill.charges.map { it.id to it.kind })
        assertEquals(done, saved[done.id])
        back(); recoverLastProduct()
        assertEquals(done, bill)
        assertTrue(bill.charges.isEmpty())
        assertSaved()
    }

    /** The app does not offer it with only one product, but it works the same. */
    @Test
    fun theLastOneBecomingACharge() = with(app()) {
        finished()
        val done = bill
        amend()
        notAProduct(line("Pizza"))
        assertEquals(Message.ProductToCharge, state.undo?.message)
        assertEquals(done, saved[done.id])
        forgetUndo(state.undo!!)
        back(); recoverLastProduct()
        assertEquals(done, bill)
        val ids = bill.lines.map { it.id } + bill.charges.map { it.id }
        assertEquals(ids.distinct(), ids)
        assertSaved()
    }

    /** What is changed while it has no products stays, but it is only saved when there are again. */
    @Test
    fun chargesAndCurrencyChangedMeanwhile() = with(app()) {
        finished()
        amend()
        addCharge(ChargeKind.DISCOUNT); val discount = bill.charges.last().id
        chargeAsPercent(discount, true); amountCharge(discount, "10")
        reviewDone()
        val done = bill
        assertEquals(-120L, done.charges.single().amount)
        amend(); deleteLine(line("Pizza"))
        assertEquals(0L, bill.charges.single().amount)
        addCharge(ChargeKind.SERVICE); val service = bill.charges.last().id
        amountCharge(service, "1")
        readTotal("20")
        chooseCurrency(); currency("GBP")
        assertEquals("GBP", bill.currency)
        assertEquals(Screen.Review(amending = true), state.screen)
        assertEquals(done, saved[done.id])
        back(); recoverLastProduct()
        assertEquals(done.copy(currency = "GBP", readTotal = 2_000, charges = done.charges + bill.charges.last(), nextId = bill.nextId), bill)
        assertEquals(listOf(-120L, 100L), bill.charges.map { it.amount })
        assertSaved()
    }

    @Test
    fun aCurrencyWithoutDecimalsMeanwhile() = with(app()) {
        finished()
        val done = amendAndEmpty()
        chooseCurrency(); currency("JPY")
        back(); recoverLastProduct()
        assertEquals("JPY", bill.currency)
        assertEquals(12L, bill.lines.single().amount)
        assertEquals(done.lines.single().shares, bill.lines.single().shares)
        assertEquals(12L, Split(bill).total)
        assertSaved()
    }

    /** Closing the app, or another one giving a photo, while it has no products. */
    @Test
    fun leavingMeanwhile() = with(app()) {
        finished()
        val done = amendAndEmpty()
        addCharge(ChargeKind.TAX); amountCharge(bill.charges.last().id, "2")
        val reopened = app(saved.values.toList()).apply { open(done.id) }
        assertEquals(Screen.Summary, reopened.state.screen)
        assertEquals(done, reopened.bill)
        photoComing()
        assertEquals(listOf(done), state.bills)
        assertSaved()
    }

    /** Bills saved without products by the versions that allowed it. */
    @Test
    fun alreadyWithoutProducts() = with(app(listOf(Bill(7, date = 7, currency = "EUR", source = Source.HAND, people = listOf(Person(1, kind = PersonKind.ME)), step = Step.DONE, nextId = 2)))) {
        open(7); amend()
        recoverLastProduct()
        assertEquals(Screen.Summary, state.screen)
        amend(); back()
        assertEquals(Screen.Summary, state.screen)
        assertNull(state.overlay)
        // Not in another screen.
        recoverLastProduct()
        assertEquals(Screen.Summary, state.screen)
        assertTrue(saved.isEmpty())
    }

    /** Only when correcting a finished bill. */
    @Test
    fun newBillsAsBefore() = with(app()) {
        newBill(); photoTaken(Photo("a.jpg", page("Pizza | 12,00", "Total | 12,00")))
        deleteLine(line("Pizza"))
        assertTrue(kept.lines.isEmpty())
        back()
        assertNull(state.overlay)
        assertEquals(Screen.Camera(), state.screen)
        recoverLastProduct()
        assertEquals(Screen.Camera(), state.screen)
        assertSaved()
    }

    /** Even if it does not add up. */
    @Test
    fun doneWithADifference() = with(app()) {
        finished()
        amend(); amountLine(line("Pizza"), "11")
        assertTrue(!bill.balanced)
        reviewDone()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(1_100L, saved.getValue(bill.id).lines.single().amount)
    }

    @Test
    fun messagesWithoutNames() = with(app()) {
        newBill(); photoTaken(Photo("a.jpg", page("Pizza | 12,00", "Total | 13,00")))
        addCharge(ChargeKind.TAX); amountCharge(bill.charges.single().id, "1")
        deleteCharge(bill.charges.single().id)
        assertEquals(Message.ChargeDeleted, state.undo?.message)
        deleteLine(bill.lines.single().id)
        assertEquals(Message.ProductDeleted, state.undo?.message)
    }

    /** Undoing is only offered when how it was shared would be lost. */
    @Test
    fun aSharedProductBecomingACharge() = with(app()) {
        finished("Pizza | 12,00", "Agua | 2,00", "Pan | 1,50", "Total | 15,50")
        amend()
        val before = state
        val id = line("Agua")
        notAProduct(id)
        assertEquals(Message.ProductToCharge, state.undo?.message)
        assertEquals(listOf("Pizza", "Pan"), bill.lines.map { it.name })
        undo()
        assertEquals(before.copy(undo = null, focus = null), state)
        assertEquals(listOf("Pizza", "Agua", "Pan"), bill.lines.map { it.name })
        assertEquals(before.bill!!.line(id), bill.line(id))
        assertSaved()
        // Back without a message: there is no history.
        notAProduct(id); isAProduct(id)
        assertNull(state.undo)
        assertTrue(bill.line(id)!!.shares.isEmpty())
        assertSaved()
    }

    @Test
    fun aProductNotSharedBecomingACharge() = with(app()) {
        newBill(); photoTaken(Photo("a.jpg", page("Pizza | 12,00", "Agua | 2,00", "Total | 14,00")))
        notAProduct(line("Agua"))
        assertNull(state.undo)
    }

    /** For everyone, or chosen in what was left. */
    @Test
    fun sharedInOtherWaysBecomingACharge() = with(app()) {
        newBill(); photoTaken(Photo("a.jpg", page("Pizza | 12,00", "Agua | 2,00", "Pan | 1,50", "Total | 15,50")))
        reviewDone(); typePerson(bill.nextId, "Ana"); startPicking()
        toggle(line("Pizza")); pickDone(); pickDone()
        // Nobody took the rest: for everyone.
        shareRest()
        assertEquals(Screen.Summary, state.screen)
        assertTrue(bill.lines.first { it.name == "Agua" }.everyone)
        amend()
        notAProduct(line("Agua"))
        assertEquals(Message.ProductToCharge, state.undo?.message)
        undo()
        assertTrue(bill.lines.first { it.name == "Agua" }.everyone)
    }

    /** Whatever is done while correcting, the disk has the list, and the list a version with products. */
    @Test
    fun anythingWhileCorrecting() {
        val texts = listOf("", "5", "-3", "Pan", "0", "12,50", " ")
        repeat(200) { seed ->
            val r = Random(seed)
            saved.clear()
            with(app()) {
                finished("Pizza | 12,00", "Agua | 2,00", "Total | 14,00")
                val id = bill.id
                amend()
                repeat(60) {
                    if (state.screen == Screen.Summary) amend()
                    // The question covers the screen: it is answered first.
                    if (state.overlay == Overlay.RecoverLastProduct) when (r.nextInt(3)) { 0 -> { recoverLastProduct(); assertEquals(1, bill.lines.size, "seed $seed") }; 1 -> back(); else -> show(null) }
                    if (state.overlay != null || state.screen == Screen.Summary) return@repeat
                    val lines = bill.lines.map { it.id } + bill.nextId
                    val text = texts[r.nextInt(texts.size)]
                    when (r.nextInt(14)) {
                        0, 1 -> nameLine(lines.random(r), text)
                        2, 3 -> amountLine(lines.random(r), text)
                        4 -> bill.lines.randomOrNull(r)?.let { deleteLine(it.id) }
                        5 -> bill.lines.randomOrNull(r)?.let { notAProduct(it.id) }
                        6 -> bill.charges.randomOrNull(r)?.let { isAProduct(it.id) }
                        7 -> { addCharge(ChargeKind.entries.random(r)); amountCharge(bill.charges.last().id, text) }
                        8 -> tidyReview()
                        9 -> undo()
                        10 -> { chooseCurrency(); currency(monies.random(r).code) }
                        11 -> reviewDone()
                        12 -> recoverLastProduct()
                        else -> back()
                    }
                    assertSaved()
                    assertTrue(kept.hasProducts, "seed $seed")
                    assertEquals(id, bill.id)
                    if (state.screen == Screen.Summary) assertEquals(bill, kept, "seed $seed")
                    if (state.overlay == Overlay.RecoverLastProduct) assertTrue(bill.lines.isEmpty())
                    val ids = bill.lines.map { it.id } + bill.charges.map { it.id }
                    assertEquals(ids.distinct(), ids, "seed $seed")
                    assertTrue(ids.all { it < bill.nextId }, "seed $seed")
                }
                repeat(3) { if (state.screen != Screen.Summary) back(); if (state.overlay != null) recoverLastProduct() }
                assertEquals(Screen.Summary, state.screen, "seed $seed")
                assertTrue(bill.hasProducts, "seed $seed")
                assertEquals(bill, kept)
                assertSaved()
            }
        }
    }
}
