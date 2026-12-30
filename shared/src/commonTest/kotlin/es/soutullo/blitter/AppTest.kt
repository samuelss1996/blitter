package es.soutullo.blitter

import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Focus
import es.soutullo.blitter.app.Message
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Photo
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Sight
import es.soutullo.blitter.app.State
import es.soutullo.blitter.app.Words
import es.soutullo.blitter.data.Known
import es.soutullo.blitter.data.Recents
import es.soutullo.blitter.receipt.Scan
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.Own
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.model.PersonKind
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.model.Step
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppTest {
    private val saved = mutableMapOf<Long, Bill>()
    private var recents = Recents(known("Yo", "Brais"), known("Yo", "Brais", "Carme", "Elena"))
    private fun known(vararg names: String) = names.map { if (it == "Yo") Known.ME else Known(it) }
    private var noAds = true
    private var time = 1_000L
    private var erased = false
    private var reviews = 0

    private val monies = listOf(euro, euro.copy(code = "JPY", symbol = "¥", digits = 0), euro.copy(code = "KWD", symbol = "KWD", digits = 3), euro.copy(code = "GBP", symbol = "£"))
    private fun app() = App({ time++ }, { code -> monies.first { it.code == code } }, { euro }, { "24/12/2026" }, { noAds }, { bills, gone, names ->
        bills.forEach { saved[it.id] = it }
        saved.keys -= gone.toSet()
        if (names != null) recents = names
    }, erased = { erased = true }, askForReview = { reviews++ }).apply {
        load(emptyList(), recents, state.settings)
        words = Words("Yo", "Persona %s", "Producto", "Descuento", "Servicio", "Impuestos", "Cuenta del %s", "Copia de %s", "%s %")
    }

    private val App.bill get() = assertNotNull(state.bill)
    private val App.line get() = { name: String -> bill.lines.first { productOf(it) == name }.id }
    private val App.people get() = bill.people.map { nameOf(it) }

    private val receipt = arrayOf("CASA PEPA", "2 Pulpo | 33,00", "Pan | 4,50", "Vino | 12,00", "TOTAL | 49,50")
    private fun App.photo(vararg lines: String = receipt) = apply { newBill(); photoTaken(Photo("a.jpg", page(*lines))) }
    private fun App.named(vararg names: String = arrayOf("Ana", "Brais", "Carme")) = apply { photo(); reviewDone(); removePerson(bill.people.single().id); names.forEach { typePerson(bill.nextId, it) } }
    private fun App.picking(vararg names: String = arrayOf("Ana", "Brais", "Carme")) = apply { named(*names); startPicking() }

    /** Pulpo for Ana and Brais, bread for nobody and wine for Carme. */
    private fun App.finishLater() { while (state.screen != Screen.Home) back() }
    private fun App.picked() = apply { picking(); toggle(line("Pulpo")); pickDone(); toggle(line("Pulpo")); pickDone(); toggle(line("Vino")); pickDone() }
    private fun App.finished() = apply { picked(); shareRest() }

    @Test
    fun fromThePhotoToTheBill() = with(app()) {
        photo()
        assertEquals(Screen.Review(fresh = true), state.screen)
        assertEquals("CASA PEPA", bill.name)
        assertTrue(bill.balanced)
        reviewDone()
        assertEquals(Screen.Names, state.screen)
        removePerson(bill.people.single().id)
        listOf("Ana", "Brais", "Carme").forEach { typePerson(bill.nextId, it) }
        startPicking()
        assertEquals(known("Ana", "Brais", "Carme"), state.recents.last)
        toggle(line("Pulpo")); moreShares(line("Pulpo"), 1); pickDone()
        toggle(line("Pulpo")); pickDone()
        toggle(line("Vino")); pickDone()
        assertEquals(Screen.Rest(), state.screen)
        shareRest()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(listOf(2_350L, 1_250, 1_350), Split(bill).pays.values.toList())
        finish()
        assertEquals(Step.DONE, saved.values.single().step)
        assertEquals(Screen.Home, state.screen)
    }

    @Test
    fun askingAboutTheTotal() = with(app()) {
        photo("Uno | 1,00", "Dos | 2,00")
        assertEquals(Overlay.NoTotal, state.overlay)
        photoOfTheRest()
        photoTaken(Photo("b.jpg", page("Dos | 2,00", "Tres | 3,00", "Total | 6,00")))
        assertEquals(3, bill.lines.size)
        assertEquals(listOf("a.jpg", "b.jpg"), bill.photos)
        assertTrue(bill.balanced)
        photo("Hola")
        assertEquals(Overlay.NoProducts, state.overlay)
        back()
        photo("Uno | 1,00")
        photoIsComplete()
        assertNull(bill.readTotal)
    }

    @Test
    fun theCameraWaitsForTwoEqualReadings() = with(app()) {
        newBill()
        assertEquals(Scan.KEEP, read(page(*receipt)))
        assertEquals(Scan.TAKE, read(page(*receipt)))
        assertEquals(Sight.GOT_IT, sight)
    }

    @Test
    fun theBestOfTwoPhotos() = with(app()) {
        newBill()
        fun photo(vararg lines: String) = Photo("a", page(*lines))
        val right = photo(*receipt)
        val wrong = photo("Pan | 4,50", "Vino | 12,00", "TOTAL | 49,50")
        val worse = photo("Pan | 4,50", "TOTAL | 49,50")
        val noTotal = photo("2 Pulpo | 33,00", "Pan | 4,50", "Vino | 12,00")
        assertTrue(addsUp(right) && !addsUp(wrong) && !addsUp(noTotal) && !addsUp(null))
        assertEquals(right, best(wrong, right))
        assertEquals(right, best(right, wrong))
        assertEquals(wrong, best(worse, wrong))
        assertEquals(wrong, best(noTotal, wrong))
        assertEquals(noTotal, best(photo("Pan | 4,50", "Vino | 12,00"), noTotal))
        // The sharp one could not be taken, or is the same.
        assertEquals(wrong, best(wrong, null))
        assertEquals(wrong, best(wrong, photo("Pan | 4,50", "Vino | 12,00", "TOTAL | 49,50")))
        assertNull(best(null, null))
    }

    @Test
    fun theCameraSaysWhatItSees() = with(app()) {
        newBill()
        val part = page("Pan | 1,00", "Vino | 2,00")
        repeat(3) { read(page("Hola")) }
        assertEquals(Sight.NOTHING, sight)
        // The same letters in a much bigger image.
        val far = page("Hola, esto es un cartel con muchas palabras seguidas").let { p -> p.copy(words = p.words.map { it.copy(bottom = it.top + 0.01f / p.ratio) }) }
        read(far)
        assertEquals(Sight.FAR, sight)
        repeat(2) { read(part) }
        assertEquals(Sight.RECEIPT, sight)
        // Once is not enough to say that the reader does not work.
        read(null)
        assertEquals(Sight.RECEIPT, sight)
        repeat(3) { read(null) }
        assertEquals(Sight.NO_READER, sight)
        read(part)
        assertEquals(Sight.RECEIPT, sight)
        while (read(part) != Scan.TAKE) assertEquals(Sight.RECEIPT, sight)
        photoTaken(Photo("a.jpg", part))
        assertEquals(Overlay.NoTotal, state.overlay)
        // Behind the question nothing is read, and afterwards it starts again.
        assertEquals(Scan.NOTHING, read(page(*receipt)))
        photoOfTheRest()
        assertEquals(Sight.NOTHING, sight)
        repeat(30) { assertEquals(Scan.NOTHING, read(part)) }
        val total = page("Total | 3,00")
        read(total)
        assertEquals(Scan.TAKE, read(total))
        photoTaken(Photo("b.jpg", total))
        assertTrue(bill.balanced && bill.photos.size == 2)
        back()
        assertEquals(Sight.NOTHING, sight)
        finish()
        assertEquals(Scan.NOTHING, read(page(*receipt)))
    }

    @Test
    fun backKeepsEverything() = with(app()) {
        finished()
        val done = bill
        back()
        assertEquals(Screen.Rest(), state.screen)
        giveTo(line("Pan"), bill.people[2].id)
        back()
        assertEquals(Screen.Pick(2), state.screen)
        back(); back(); back()
        assertEquals(Screen.Names, state.screen)
        typePerson(bill.nextId, "Diego")
        back()
        assertEquals(Screen.Review(), state.screen)
        amountLine(line("Vino"), "15")
        reviewDone(); startPicking()
        repeat(4) { pickDone() }
        shareRest()
        assertEquals(done.lines.map { it.shares }.take(1), bill.lines.map { it.shares }.take(1))
        assertEquals(4_500 + 450 + 300 - 0L, Split(bill).total)
        assertEquals(listOf(1_650L, 1_650, 1_950, 0), Split(bill).pays.values.toList())
        back()
        assertEquals(listOf(bill.people[2].id), bill.line(line("Pan"))?.rest)
    }

    @Test
    fun leavingAndResuming() = with(app()) {
        picking(); toggle(line("Pulpo")); pickDone()
        val id = bill.id
        val other = app().apply { load(saved.values.toList(), this@AppTest.recents, state.settings); open(id) }
        assertEquals(Screen.Pick(1), other.state.screen)
        assertTrue(other.has(other.bill.lines[0], other.bill.people[0].id))
        other.back()
        assertEquals(Screen.Home, other.state.screen)
        other.open(id); other.pickDone(); other.back()
        assertEquals(Screen.Pick(1), other.state.screen)
    }

    @Test
    fun aFinishedBillGoesBackHome() = with(app()) {
        finished(); finish(); open(saved.keys.single())
        assertTrue(state.opened)
        correct(bill.people[0].id); back()
        assertEquals(Screen.Summary, state.screen)
        back()
        assertEquals(Screen.Home, state.screen)
    }

    @Test
    fun severalReadingsTogether() = with(app()) {
        newBill()
        val a = page("BAR", "Uno | 1,10", "Dos | 2,20", "Tres", "Cuatro | 4,70", "Total | 11,50")
        val b = page("BAR", "Uno | 1,10", "Dos", "Tres | 3,50", "Cuatro | 4,70", "Total | 11,50")
        assertEquals(Scan.KEEP, read(a))
        assertEquals(Scan.TAKE, read(b))
        assertEquals(Sight.GOT_IT, sight)
        // No need of another photo, although this one on its own does not add up.
        assertTrue(addsUp(Photo("b.jpg", b)))
        assertFalse(addsUp(Photo("a.jpg", a)))
        photoTaken(Photo("b.jpg", b))
        assertEquals(listOf("Uno", "Dos", "Tres", "Cuatro"), state.bill!!.lines.map { it.name })
        assertEquals(1_150L, state.bill!!.readTotal)
    }

    @Test
    fun retakingThePhoto() = with(app()) {
        photo(); back()
        assertEquals(Screen.Camera(), state.screen)
        back()
        assertTrue(saved.isEmpty())
        photo(); back()
        photoTaken(Photo("b.jpg", page(*receipt)))
        assertEquals("b.jpg", saved.values.single().photos.single())
        // The camera takes photos on its own: what was corrected cannot be lost because of it.
        nameLine(bill.lines[0].id, "Polbo"); back()
        photoTaken(Photo("c.jpg", page(*receipt)))
        assertEquals("2 Pulpo", bill.lines[0].name)
        back(); back()
        assertEquals("Polbo", saved.values.single().lines[0].name)
    }

    @Test
    fun writingByHand() = with(app()) {
        newBill(); byHand()
        assertEquals(Focus.Name(1), state.focus)
        assertTrue(saved.isEmpty())
        nameLine(bill.nextId, "Pan"); amountLine(bill.lines[0].id, "1.50")
        nameLine(bill.nextId, "Vale"); amountLine(bill.lines[1].id, "-10")
        amountLine(bill.nextId, "20")
        reviewDone()
        assertEquals(listOf("Pan", null), bill.lines.map { it.name })
        assertEquals(listOf("Pan", "Producto"), bill.lines.map { nameOf(it) })
        assertEquals("Vale" to -1_000L, bill.charges.single().let { it.name to it.amount })
        assertEquals("Cuenta del 24/12/2026", nameOf(bill))
        back(); back()
        assertEquals(Screen.Camera(), state.screen)
        byHand()
        assertEquals(2, bill.lines.size)
        back()
        photoTaken(Photo("a.jpg", page(*receipt)))
        assertEquals(2, saved.size)
        back(); back()
        assertEquals(Screen.Home, state.screen)
        assertEquals(1, saved.size)
    }

    @Test
    fun charges() = with(app()) {
        photo(); addCharge(ChargeKind.DISCOUNT)
        val id = bill.charges.single().id
        assertEquals(Focus.Amount(id), state.focus)
        amountCharge(id, "4")
        assertEquals(-400, bill.charges.single().amount)
        chargeAsPercent(id, true); amountCharge(id, "10")
        assertEquals("Descuento 10 %" to -495L, bill.charges.single().let { label(it) to it.amount })
        nameCharge(id, "Descuento 10 %")
        assertEquals("Descuento", nameOf(bill.charges.single()))
        nameCharge(id, "Club 5%")
        assertEquals("Club 5% 10 %", label(bill.charges.single()))
        nameCharge(id, "Descuento")
        amountLine(line("Pan"), "14,50")
        assertEquals(-595, bill.charges.single().amount)
        chargeAsPercent(id, false)
        assertEquals("Descuento", nameOf(bill.charges.single()))
        tidyReview()
        assertTrue(bill.charges.isEmpty())
    }

    @Test
    fun theMessageLeavesOnItsOwn() = with(app()) {
        picking(); toggle(line("Pulpo")); toggleAll()
        val first = state.undo!!
        toggleAll()
        // The time of the first one does not take the second one away.
        forgetUndo(first)
        assertNotNull(state.undo)
        val now = bill
        forgetUndo(state.undo!!)
        assertNull(state.undo)
        assertEquals(now, bill)
    }

    @Test
    fun aProductThatIsACharge() = with(app()) {
        photo()
        val id = line("Pan"); val before = bill
        notAProduct(id)
        assertEquals(before.total, bill.total)
        assertNull(bill.line(id))
        assertEquals(before.line(id)!!.run { listOf(name, amount, area) }, bill.charges.single().run { listOf(name, amount, area) })
        assertEquals(ChargeKind.SERVICE, bill.charges.single().kind)
        // Taking the photo again would lose what the user said.
        assertFalse(bill.isUntouched)
        // It can be changed back in the line itself, so there is no message.
        assertNull(state.undo)
        isAProduct(id)
        assertNull(state.undo)
        assertEquals(before.total, bill.total)
        assertTrue(bill.charges.isEmpty())
        assertEquals(before.line(id)!!.copy(kindByHand = true), bill.line(id))
        // What looked like a discount was a product.
        addCharge(ChargeKind.DISCOUNT); val offer = bill.charges.single().id
        nameCharge(offer, "Promo burger"); amountCharge(offer, "4"); isAProduct(offer)
        assertEquals("Promo burger" to 400L, bill.line(offer)!!.let { it.name to it.amount })
        nameLine(id, "IVA"); notAProduct(id)
        assertEquals(ChargeKind.TAX, bill.charges.single().kind)
    }

    /** What a charge is does not depend on its name: only with service the usual tip is not added. */
    @Test
    fun usualTipWithCharges() = with(app()) {
        fun tipWith(kind: ChargeKind, name: String? = null): Int {
            picked()
            val before = bill.charges.size
            addCharge(kind)
            val id = bill.charges.last().id
            assertEquals(before + 1, bill.charges.size)
            amountCharge(id, "3")
            if (name != null) nameCharge(id, name)
            reviewDone()
            return bill.tip.percent
        }
        defaultTip("10")
        assertEquals(1_000, tipWith(ChargeKind.TAX))
        assertEquals("Impuestos", nameOf(bill.charges.single()))
        assertEquals(1_000, tipWith(ChargeKind.TAX, "Servicio de mesa"))
        assertEquals(0, tipWith(ChargeKind.SERVICE))
        assertEquals(0, tipWith(ChargeKind.SERVICE, "Bedienung"))
    }

    @Test
    fun correctingWhatWasRead() = with(app()) {
        photo("Uno | 1,00", "Dos | 2,00", "Total | 5,00")
        goToDoubt()
        assertEquals(Focus.ReadTotal, state.focus)
        amountLine(line("Dos"), "4")
        assertTrue(bill.balanced && bill.lines[1].amountByHand && !bill.lines[0].amountByHand)
        deleteLine(line("Uno"))
        assertFalse(bill.balanced)
        undo()
        assertTrue(bill.balanced)
    }

    @Test
    fun names() = with(app()) {
        photo(); reviewDone()
        val first = bill.nextId
        typePerson(first, "A"); typePerson(first, ""); tidyPeople()
        assertEquals(listOf("Yo"), people)
        toggleLastTime()
        assertEquals(listOf("Yo", "Brais"), people)
        togglePerson(Known("Brais")); togglePerson(Known("Elena")); addUnnamed()
        assertEquals(listOf("Yo", "Elena", "Persona 3"), people)
        typePerson(bill.nextId, "elena "); tidyPeople()
        assertEquals("elena 2", people.last())
        completePerson(bill.nextId, Known("Carme"))
        assertEquals(5, people.size)
        forget(Known("Carme"))
        assertFalse(Known("Carme") in state.recents.all)
        undo()
        assertTrue(Known("Carme") in state.recents.all)
        startPicking()
        assertFalse(Known("Persona 3") in state.recents.all)
    }

    @Test
    fun everythingSaysItOnlyWhenSomethingIsLost() = with(app()) {
        picking()
        val nothing = bill
        // Nothing was marked, or one share of each: the same box takes it back.
        toggleAll(); assertNull(state.undo)
        toggleAll(); assertNull(state.undo)
        assertEquals(nothing, bill)
        // Some were marked.
        toggle(line("Pulpo"))
        val some = bill
        toggleAll(); assertEquals(Message.AllMarked, state.undo?.message)
        undo(); assertEquals(some, bill)
        // Also after trying to fix it with the box.
        toggleAll(); toggleAll(); assertEquals(Message.AllUnmarked, state.undo?.message)
        undo(); assertEquals(some, bill)
        // More than one share.
        toggleAll(); moreShares(line("Pulpo"), 1)
        val more = bill
        toggleAll(); assertEquals(Message.AllUnmarked, state.undo?.message)
        undo(); assertEquals(more, bill)
        // It is not mixed with the next person.
        toggleAll(); pickDone(); toggleAll()
        assertNull(state.undo)
    }

    @Test
    fun removingSomeoneWithProducts() = with(app()) {
        picking(); toggleAll(); back()
        val before = bill.people
        typePerson(bill.people[0].id, ""); tidyPeople()
        assertEquals(listOf("Brais", "Carme"), people)
        undo()
        assertEquals(before, bill.people)
        assertTrue(bill.lines.all { it.taken })
    }

    @Test
    fun quickMarks() = with(app()) {
        picking()
        assertTrue(examples.isEmpty())
        toggle(line("Pulpo")); moreShares(line("Pulpo"), 1); pickDone()
        assertEquals(listOf("Ana"), examples.map { it.name })
        toggle(line("Vino")); copy(examples[0])
        assertTrue(isSameAs(examples[0]))
        assertEquals(mapOf(1 to 2, 2 to 2).values.toList(), bill.lines[0].shares.values.toList())
        assertTrue(bill.lines[2].shares.isEmpty())
        undo()
        assertEquals(1, bill.lines[2].shares.size)
        toggleAll()
        assertTrue(hasAll(bill.people[1].id))
        toggleAll()
        assertTrue(bill.lines.none { bill.people[1].id in it.shares })
    }

    @Test
    fun theSameAsAnyone() = with(app()) {
        picking(); toggle(line("Pulpo")); pickDone(); toggle(line("Vino")); pickDone()
        assertEquals(listOf("Brais", "Ana"), examples.map { it.name })
        show(Overlay.SameAs); copy(examples[1])
        assertNull(state.overlay)
        assertEquals(listOf(true, false, false), bill.lines.map { bill.people[2].id in it.shares })
        copy(examples[0])
        assertEquals(listOf(false, false, true), bill.lines.map { bill.people[2].id in it.shares })
        // The same again takes it away.
        copy(examples[0])
        assertTrue(bill.lines.none { bill.people[2].id in it.shares })
        undo()
        assertTrue(isSameAs(examples[0]))
        pickDone(); shareRest(); correct(bill.people[0].id)
        assertEquals(listOf("Brais", "Carme"), examples.map { it.name })
    }

    @Test
    fun theCameraSaysHowMuchIsLeft() = with(app()) {
        newBill()
        assertEquals(0f, progress)
        // The same, but it does not add up.
        val wrong = page("Pan | 4,50", "Vino | 12,00", "TOTAL | 49,50")
        val steps = mutableListOf<Float>()
        while (read(wrong) != Scan.TAKE) steps += progress
        assertEquals(listOf(0.2f, 0.4f, 0.6f, 0.8f), steps)
        assertEquals(0.9f, progress)

        back(); newBill()
        repeat(4) { read(wrong) }
        read(page("Hola")); assertTrue(progress > 0.5f && progress < 0.8f)
        repeat(3) { read(page("Hola")) }
        assertEquals(0f, progress)
        assertFalse(hasTotal)
        read(page(*receipt))
        assertTrue(hasTotal)
        read(page(*receipt))
        assertEquals(1f, progress)
        newBill()
        assertEquals(0f, progress)
        assertFalse(hasTotal)
    }

    @Test
    fun theCameraRemembersTheTotal() = with(app()) {
        newBill()
        val wrong = page("Pan | 4,50", "Vino | 12,00", "TOTAL | 49,50")
        repeat(2) { read(wrong) }
        // The total is lost for a moment, and then the receipt.
        read(page("Pan | 4,50", "Vino | 12,00"))
        assertTrue(hasTotal)
        read(page("Hola"))
        assertTrue(hasTotal)
    }

    @Test
    fun whatIsLeft() = with(app()) {
        picked()
        assertEquals(Screen.Rest(), state.screen)
        giveTo(line("Pan"), bill.people[2].id); giveTo(line("Pan"), bill.people[0].id)
        assertEquals(listOf(bill.people[0].id, bill.people[2].id), bill.line(line("Pan"))?.rest)
        shareRest()
        assertEquals(listOf(1_875L, 1_650, 1_425), Split(bill).pays.values.toList())
        // Whoever comes later also shares what belongs to everyone, but not this.
        addLate("Yo")
        assertEquals(0, Split(bill).pays.values.last())
        toggle(line("Pan"))
        assertEquals(150, Split(bill).pays.values.last())
        pickDone()
        assertEquals(Screen.Summary, state.screen)
    }

    @Test
    fun changingWhatWasForEveryone() = with(app()) {
        finished()
        addLate("Diego")
        assertEquals(112, Split(bill).pays.values.last())
        assertTrue(has(bill.lines[1], bill.people.last().id))
        toggle(line("Pan")); pickDone()
        assertEquals(3, bill.lines[1].shares.size)
        assertEquals(0, Split(bill).pending)
        val carme = bill.people[2]
        correct(carme.id); toggle(line("Pan")); pickDone()
        val before = bill
        expand(carme.id); removeFromBill(carme.id)
        // She only had the wine, and nobody else did.
        assertEquals(carme, (state.screen as Screen.Rest).leaving?.person)
        assertEquals(1_200, Split(bill).pending)
        assertEquals(4_950, Split(bill).whole.total)
        // Going back, it is as if nothing had been touched.
        val preview = beforeThis()
        back()
        assertEquals(preview, state)
        assertEquals(Screen.Summary, state.screen)
        assertEquals(before, bill)
        assertEquals(carme.id, state.expanded)
        assertNull(state.undo)
        removeFromBill(carme.id); shareRest()
        assertEquals(0, Split(bill).pending)
        assertEquals(4_950, Split(bill).total)
        assertEquals(Screen.Summary, state.screen)
        undo()
        assertEquals(before, bill)
        // Nothing was only his.
        val diego = bill.people.last()
        removeFromBill(diego.id)
        assertEquals(Screen.Summary, state.screen)
        assertTrue(diego !in bill.people)
        undo()
        assertEquals(before, bill)
    }

    /** Pulpo for the three, bread for Brais and Carme, and wine only for Carme. */
    private fun App.shared() = apply {
        picking()
        toggle(line("Pulpo")); pickDone(); toggle(line("Pulpo")); toggle(line("Pan")); pickDone(); toggleAll(); pickDone()
        assertEquals(listOf(1_100L, 1_325, 2_525), Split(bill).pays.values.toList())
    }

    @Test
    fun removingSomeoneWhoShared() = with(app()) {
        shared()
        val (ana, brais, carme) = bill.people
        val before = bill
        removeFromBill(carme.id)
        assertEquals(Overlay.Remove(carme.id), state.overlay)
        assertEquals(before, bill)
        val left = leftBy(carme.id)
        assertEquals(listOf(1_325L, 1_200, 2_525), listOf(left.shared, left.alone, left.all))
        assertTrue(left.anyAlone)
        // What they shared, for those who shared it.
        removeSharing(carme.id)
        assertEquals(Screen.Summary, state.screen)
        assertNull(state.overlay)
        assertEquals(listOf(1_650L, 2_100), Split(bill).pays.values.toList())
        assertEquals(1_200, Split(bill).missing)
        undo()
        assertEquals(before, bill)
        // Everything pending, until someone pays for it.
        removeChoosing(carme.id)
        assertEquals(Overlay.WhoPays(carme.id), state.overlay)
        assertEquals(listOf(1_100L, 1_325), Split(bill).pays.values.toList())
        assertEquals(2_525, Split(bill).missing)
        assertEquals(4_950, Split(bill).whole.total)
        paysFor(carme.id, brais.id); paysFor(carme.id, ana.id)
        back()
        assertTrue(state.screen is Screen.Rest)
        // Going back before sharing it, she is still in the bill.
        back()
        assertEquals(Screen.Summary, state.screen)
        assertEquals(before, bill)
        removeChoosing(carme.id); paysFor(carme.id, brais.id); paysFor(carme.id, ana.id); back(); shareRest()
        assertEquals(listOf(2_363L, 2_587), Split(bill).pays.values.toList())
        assertEquals(Own.Left(carme, 2, 1_262), Split(bill).own(brais.id).last())
        assertTrue(Split(bill).isComplete)
        // If one of them leaves too, the other one pays for it.
        removeFromBill(ana.id)
        assertEquals(listOf(brais), bill.people)
        assertEquals(4_950, Split(bill).pays.getValue(brais.id))
        assertTrue(Split(bill).isComplete)
    }

    @Test
    fun whatSomeoneLeftForTheOthers() = with(app()) {
        shared()
        val (_, _, carme) = bill.people
        removeChoosing(carme.id); shareRest()
        // The same as if she had never been here, and the wine for everyone.
        assertEquals(listOf(2_250L, 2_700), Split(bill).pays.values.toList())
        assertTrue(bill.gone.isEmpty())
        assertEquals(Message.PersonGone(carme), state.undo?.message)
        undo()
        assertEquals(carme, bill.people.last())
    }

    /** When the one who pays for someone who left leaves too, it is pending again. */
    @Test
    fun removingWhoPaysForSomeone() = with(app()) {
        shared()
        val (ana, brais, carme) = bill.people
        addLate("Diego"); pickDone()
        removeChoosing(carme.id); paysFor(carme.id, bill.people.last().id); shareRest()
        assertEquals(listOf(1_100L, 1_325, 2_525), Split(bill).pays.values.toList())
        removeFromBill(bill.people.last().id)
        assertEquals(carme, Split(bill).pendingGone.single().person)
        assertEquals(2_525, Split(bill).missing)
        paysFor(carme.id, ana.id); shareRest()
        assertEquals(mapOf(ana.id to 3_625L, brais.id to 1_325L), Split(bill).pays)
        // Going back in a bill that was just made, it can be chosen again.
        back()
        assertEquals(Screen.Rest(), state.screen)
        assertEquals(listOf(ana.id), Split(bill).pendingGone.single().payers)
        shareRest()
        assertEquals(3_625, Split(bill).pays.getValue(ana.id))
    }

    /** With only another person there is nothing to ask, and nothing either for someone who took nothing. */
    @Test
    fun removingWithoutQuestions() = with(app()) {
        picking("Ana", "Brais", "Carme")
        toggleAll(); pickDone(); toggle(line("Pulpo")); pickDone(); pickDone()
        val before = bill
        val (ana, brais, carme) = bill.people
        removeFromBill(carme.id)
        assertEquals(Message.PersonGone(carme), state.undo?.message)
        assertEquals(listOf(ana, brais), bill.people)
        removeFromBill(ana.id)
        assertEquals(Screen.Summary, state.screen)
        assertEquals(mapOf(brais.id to 4_950L), Split(bill).pays)
        assertTrue(Split(bill).isComplete)
        undo(); undo()
        assertEquals(before.people - carme, bill.people)
    }

    @Test
    fun tips() = with(app()) {
        finished()
        tipPercent("12,5")
        assertEquals(619, Split(bill).tip)
        tipAmount("5")
        assertEquals(5_450, Split(bill).total)
        tipRoundUp()
        assertEquals(5_500, Split(bill).total)
        tipTotal("20")
        assertEquals(4_950, Split(bill).total)
        defaultTip("10")
        photo("Uno | 10,00", "Total | 10,00"); reviewDone()
        assertEquals(1_000, bill.tip.percent)
        photo("Uno | 10,00", "Service charge | 1,00", "Total | 11,00"); reviewDone()
        assertEquals(0, bill.tip.percent)
    }

    /** Going back to correct something and forward again keeps the tip that was chosen. */
    @Test
    fun theChosenTipStays() = with(app()) {
        finished(); tipPercent("15")
        while (state.screen !is Screen.Review) back()
        reviewDone()
        assertEquals(1_500, bill.tip.percent)
    }

    /** The user is already written, but only the first time and without making it something that has to be kept. */
    @Test
    fun theUserIsAlreadyThere() = with(app()) {
        photo(); reviewDone()
        assertTrue(bill.people.single().isMe && bill.isUntouched)
        typePerson(bill.nextId, "Ana"); back(); reviewDone()
        assertEquals(listOf("Yo", "Ana"), people)
        assertFalse(bill.isUntouched)
        removePerson(bill.people[0].id); back(); reviewDone()
        assertEquals(listOf("Ana"), people)

        photo(); reviewDone(); startPicking()
        assertTrue(bill.isUntouched)
        toggle(line("Pan"))
        assertFalse(bill.isUntouched)
    }

    @Test
    fun selectingMany() = with(app()) {
        for (name in listOf("Uno", "Dos", "Tres", "Cuatro", "Cinco")) { photo("$name | 1,00", "Total | 1,00"); renameBill(name); reviewDone(); togglePerson(Known("Ana")); finishLater() }
        val ids = state.bills.map { it.id }
        fun chosen() = ids.indices.filter { ids[it] in state.selected.orEmpty() }
        select(ids[1])
        selectBetween(ids[1], ids[3], emptySet()); assertEquals(listOf(1, 2, 3), chosen())
        selectBetween(ids[1], ids[2], emptySet()); assertEquals(listOf(1, 2), chosen())
        selectBetween(ids[1], ids[0], emptySet()); assertEquals(listOf(0, 1), chosen())
        // From one that was already chosen, they are left out.
        val before = ids.toSet()
        selectBetween(ids[4], ids[3], before); assertEquals(listOf(0, 1, 2), chosen())
        assertFalse(allSelected)
        selectAll(); assertTrue(allSelected)
        selectAll(); assertEquals(emptySet(), state.selected)
        closeTop()
        search("tre"); select(foundBills.single().id)
        assertTrue(allSelected)
        search("o"); selectAll()
        assertEquals(setOf("Uno", "Dos", "Cuatro", "Cinco", "Tres"), state.bills.filter { it.id in state.selected!! }.map { it.name }.toSet())
    }

    /** Leaving the selection, with its cross or with back, keeps what was searched. Back again leaves the search. */
    @Test
    fun leavingTheSelectionKeepsTheSearch() = with(app()) {
        for (name in listOf("Uno", "Dos", "Tres")) { photo("$name | 1,00", "Total | 1,00"); renameBill(name); reviewDone(); togglePerson(Known("Ana")); finishLater() }
        search(); search("tres")
        val found = foundBills
        select(found.single().id); leaveSelection()
        assertNull(state.selected); assertEquals("tres", state.query); assertEquals(found, foundBills)
        select(found.single().id); back()
        assertNull(state.selected); assertEquals("tres", state.query); assertEquals(found, foundBills)
        back()
        assertNull(state.query); assertEquals(3, foundBills.size)
        // By someone in it, the same.
        search("ana"); select(state.bills.first().id); back()
        assertEquals("ana", state.query); assertEquals(3, foundBills.size)
        closeTop(); assertNull(state.query)
        // Without a search, nothing changes.
        select(state.bills.first().id); back()
        assertNull(state.selected); assertNull(state.query); assertEquals(Screen.Home, state.screen)
    }

    @Test
    fun theTrash() = with(app()) {
        finished(); finish()
        val first = state.bills.single()
        open(first.id); delete()
        assertEquals(first.id, state.trash.single().id)
        assertEquals(1, saved.size)
        // Another one made at the same time is a different one.
        time = first.id
        photo("Uno | 1,00", "Total | 1,00"); reviewDone(); togglePerson(Known("Ana")); finishLater()
        assertTrue(state.bills.single().id != first.id)
        settings(); trash()
        restore(first.id)
        assertEquals(setOf(first.id, first.id + 1), state.bills.mapTo(mutableSetOf()) { it.id })
        assertEquals(first, saved[first.id])
        undo(); assertEquals(1, state.trash.size)
        assertEquals(App.DAYS_IN_TRASH, daysLeft(state.trash.single()))

        val day = 24 * 60 * 60 * 1000L
        time += 29 * day
        val later = app().apply { load(saved.values.toList(), recents, state.settings) }
        assertEquals(1, later.state.trash.size)
        assertEquals(1, later.daysLeft(later.state.trash.single()))
        time += day
        app().load(saved.values.toList(), recents, state.settings)
        assertEquals(listOf(first.id + 1), saved.keys.toList())
    }

    @Test
    fun severalInTheTrash() = with(app()) {
        for (name in listOf("Uno", "Dos", "Tres", "Cuatro")) { finished(); renameBill(name); finish() }
        val kept = state.bills.first { it.name == "Uno" }.id
        state.bills.filter { it.id != kept }.forEach { select(it.id) }
        deleteSelected()
        assertEquals(Message.BillsGone(3), state.undo?.message)
        settings(); trash()
        val (first, second, third) = state.trash.map { it.id }
        // Not the ones out of the trash.
        select(first); selectAll()
        assertEquals(setOf(first, second, third), state.selected)
        assertTrue(allSelected)
        selectBetween(first, second, emptySet())
        restoreSelected()
        assertEquals(Message.Restored(2), state.undo?.message)
        assertEquals(setOf(kept, first, second), state.bills.mapTo(mutableSetOf()) { it.id })
        undo()
        assertEquals(3, state.trash.size)
        assertEquals(null, state.selected)
        // Back leaves the selection first, and then the trash.
        select(third); back()
        assertEquals(Screen.Trash, state.screen)
        select(third); show(Overlay.DeleteChosen); back()
        assertEquals(setOf(third), state.selected)
        deleteSelectedForEver()
        assertEquals(listOf(first, second), state.trash.map { it.id })
        assertEquals(setOf(kept, first, second), saved.keys.toSet())
        assertEquals(null, state.selected)
    }

    /** Who the user is does not depend on the language, and it is not saved in any. */
    @Test
    fun peopleInAnotherLanguage() = with(app()) {
        photo(); reviewDone(); removePerson(bill.people.single().id); typePerson(bill.nextId, "yo "); addUnnamed()
        assertEquals(listOf(PersonKind.ME, PersonKind.UNNAMED), bill.people.map { it.kind })
        assertEquals(listOf(null, null), bill.people.map { it.name })
        words = words.copy(me = "Me", person = "Person %s")
        assertEquals(listOf("Me", "Person 2"), people)
        startPicking()
        assertEquals(listOf(Known.ME), state.recents.last)
        assertEquals(known("Yo", "Brais", "Carme", "Elena"), recents.all)
        back()
        // Choosing it again removes it, and does not add someone else.
        togglePerson(Known.ME)
        assertEquals(listOf("Person 2"), people)
        togglePerson(Known.ME); typePerson(bill.people[0].id, "Ana"); startPicking()
        assertEquals(known("Ana", "Yo"), state.recents.last)
        val again = app().apply { load(saved.values.toList(), this@AppTest.recents, state.settings); words = words.copy(me = "Eu"); open(saved.keys.single()) }
        assertEquals(listOf("Ana", "Eu"), again.people)
    }

    /** The names that the app gives are not saved in any language either. */
    @Test
    fun namesInAnotherLanguage() = with(app()) {
        newBill(); byHand()
        amountLine(bill.nextId, "10"); amountLine(bill.nextId, "5")
        nameLine(bill.lines[1].id, "Producto"); addCharge(ChargeKind.TAX); amountCharge(bill.charges[0].id, "2"); tidyReview()
        assertEquals("Cuenta del 24/12/2026", nameOf(bill))
        words = words.copy(product = "Product", tax = "Tax", service = "Service", billFrom = "Bill from %s", copyOf = "Copy of %s")
        // The one written by hand is a name like any other.
        assertEquals(listOf("Product", "Producto"), bill.lines.map { nameOf(it) })
        assertEquals("Tax", label(bill.charges[0]))
        assertEquals("Bill from 24/12/2026", nameOf(bill))
        // Leaving a field as it was, or empty, is not giving a name.
        nameLine(bill.lines[0].id, "Product"); nameCharge(bill.charges[0].id, "Tax"); renameBill("Bill from 24/12/2026")
        assertEquals(listOf(null, null, null), listOf(bill.lines[0].name, bill.charges[0].name, bill.name))
        nameLine(bill.lines[1].id, ""); nameCharge(bill.charges[0].id, ""); renameBill("")
        assertEquals(listOf("", "", ""), listOf(nameOf(bill.lines[1]), nameOf(bill.charges[0]), nameOf(bill)))
        tidyReview()
        assertEquals(listOf("Product", "Tax", "Bill from 24/12/2026"), listOf(nameOf(bill.lines[1]), nameOf(bill.charges[0]), nameOf(bill)))
        reviewDone(); finishLater(); search("bill from")
        assertEquals(1, foundBills.size)
    }

    /** Until 3.0.0 was tried, the name was saved too. */
    @Test
    fun theUserWithASavedName() = with(app()) {
        finished()
        val old = bill.copy(people = listOf(Person(bill.people[0].id, "Eu", PersonKind.ME)) + bill.people.drop(1))
        load(listOf(old), recents, state.settings); open(old.id)
        assertEquals(listOf("Yo", "Brais", "Carme"), people)
    }

    @Test
    fun erasingANameLetterByLetter() = with(app()) {
        picked()
        while (state.screen != Screen.Names) back()
        val ana = bill.people[0]
        listOf("An", "A", "").forEach { typePerson(ana.id, it) }
        tidyPeople()
        assertEquals(Message.PersonGone(ana), state.undo?.message)
        undo()
        assertEquals(listOf("Ana", "Brais", "Carme"), people)
    }

    @Test
    fun allOfWhatIsForEveryone() = with(app()) {
        picking(); repeat(3) { pickDone() }; shareRest()
        correct(bill.people[0].id)
        assertTrue(hasAll(bill.people[0].id))
        toggleAll()
        assertFalse(bill.lines.any { has(it, bill.people[0].id) })
        assertTrue(bill.lines.all { has(it, bill.people[1].id) })
    }

    @Test
    fun emptyBillsAreNotKept() = with(app()) {
        newBill(); byHand(); nameLine(bill.nextId, "Pan")
        assertEquals(1, saved.size)
        deleteLine(bill.lines[0].id); back(); back()
        assertTrue(saved.isEmpty())
    }

    @Test
    fun theAd() = with(app()) {
        noAds = false
        picked(); shareRest()
        assertEquals(Screen.Ad(Screen.Rest(), 5), state.screen)
        adDone()
        assertTrue(state.screen is Screen.Ad)
        back()
        assertEquals(Screen.Rest(), state.screen)
        shareRest(); repeat(9) { adSecond() }; adDone()
        assertEquals(Screen.Summary, state.screen)
        back(); shareRest()
        assertEquals(Screen.Summary, state.screen)
        val other = app().picked()
        other.shareRest(); noAds = true; other.adsGone()
        assertEquals(Screen.Summary, other.state.screen)
    }

    @Test
    fun billsAtHome() = with(app()) {
        finished(); duplicate()
        assertEquals(listOf("Copia de CASA PEPA", "CASA PEPA"), state.bills.map { it.name })
        undo()
        assertEquals(1, saved.values.count { it.deleted == null })
        assertEquals(Screen.Summary, state.screen)
        delete()
        assertTrue(saved.values.all { it.deleted != null })
        undo()
        assertEquals(1, saved.values.count { it.deleted == null })
        finish(); photo("Uno | 1,00", "Total | 1,00"); reviewDone(); back(); back(); back()
        search(); search("casa")
        assertEquals(1, foundBills.size)
        closeTop()
        state.bills.forEach { select(it.id) }
        deleteSelected()
        assertTrue(saved.values.all { it.deleted != null })
        undo()
        eraseAll()
        assertTrue(saved.isEmpty() && erased)
        assertEquals(Recents(all = listOf(Known.ME)), recents)
    }

    @Test
    fun theCurrencyOfOneBill() = with(app()) {
        photo()
        deleteLine(line("Pan"))
        addCharge(ChargeKind.DISCOUNT); val id = bill.charges.last().id; amountCharge(id, "1,25")
        val before = bill
        chooseCurrency()
        back()
        assertEquals(before, bill)
        assertEquals(Screen.Review(), state.screen)
        chooseCurrency()
        currency("GBP")
        assertEquals(before.copy(currency = "GBP"), bill)
        assertEquals(null, state.undo)
        // Without decimals it is rounded, and can be undone.
        chooseCurrency()
        currency("JPY")
        assertEquals(listOf(33L, 12), bill.lines.map { it.amount })
        assertEquals(-1L, bill.charges.single().amount)
        assertEquals(50L, bill.readTotal)
        assertEquals(Message.Rounded, state.undo?.message)
        assertEquals(bill, saved[bill.id])
        undo()
        assertEquals(before.copy(currency = "GBP"), bill)
        chooseCurrency()
        currency("KWD")
        assertEquals(listOf(33_000L, 12_000), bill.lines.map { it.amount })
        assertEquals(null, state.undo)
        chooseCurrency()
        currency("EUR")
        assertEquals(before, bill)
        // The next bill has the usual one.
        chooseCurrency(); currency("GBP"); back(); back()
        photo()
        assertEquals("EUR", bill.currency)
    }

    @Test
    fun theUsualCurrency() = with(app()) {
        settings(); chooseCurrency(); currency("JPY")
        assertEquals(Screen.Settings, state.screen)
        assertEquals("JPY", state.settings.currency)
        back()
        photo("Ramen | 980", "Gyoza | 450", "TOTAL | 1430")
        assertEquals("JPY" to 1430L, bill.currency to bill.total)
        // Taking the photo again keeps the one that was chosen.
        chooseCurrency(); currency("KWD")
        back()
        photoTaken(Photo("b.jpg", page(*receipt)))
        assertEquals("KWD", bill.currency)
        assertEquals(49_500L, bill.total)
        assertEquals(listOf("JPY", "EUR", "KWD"), likelyCurrencies)
        back(); back()
        settings(); chooseCurrency(); currency(null)
        assertNull(state.settings.currency)
        assertEquals("EUR", usualMoney.code)
    }

    /** What a screen that is leaving shows does not change, whatever is touched in it. */
    @Test
    fun howItWas() = with(app()) {
        finished()
        val before = state
        val old = stillAt(before)
        delete()
        val now = state
        with(old) { expand(1); duplicate(); delete(); back(); settings(); focusOn(Focus.BillName) }
        assertEquals(before, old.state)
        assertEquals(now, state)
        assertEquals((state.bills + state.trash).associateBy { it.id }, saved.toMap())
    }

    /** Another app shares a photo while a bill is half done. */
    @Test
    fun aPhotoFromAnotherApp() = with(app()) {
        newBill(); byHand(); nameLine(1, "Pan"); amountLine(1, "2")
        photoComing()
        assertEquals(Screen.Camera(given = true), state.screen)
        assertEquals(listOf("Pan"), state.bills.single().lines.map { it.name })
        photoGiven(Photo("a", page(*receipt)))
        assertTrue(state.screen is Screen.Review)
        assertEquals(2, state.bills.size)

        // The camera is there if it cannot be read, and only then.
        photoComing(); photoGiven(null)
        assertEquals(Screen.Camera(), state.screen)
        assertEquals(Overlay.NotRead, state.overlay)

        // Leaving before it is read.
        photoComing(); back(); photoGiven(Photo("a", page(*receipt)))
        assertEquals(Screen.Home, state.screen)
        newBill(); photoGiven(Photo("a", page(*receipt)))
        assertEquals(Screen.Camera(), state.screen)
    }

    @Test
    fun oneReview() = with(app()) {
        repeat(5) { finished(); assertEquals(minOf(it, App.BILLS_TO_REVIEW), state.settings.finished); finish(); assertEquals(if (it < 2) 0 else 1, reviews) }
    }

    /** Looking at where back leads does not go there. */
    @Test
    fun lookingBack() = with(app()) {
        finished()
        val now = state
        val kept = saved.toMap()
        val there = beforeThis()
        assertEquals(now, state)
        assertEquals(kept, saved.toMap())
        back()
        assertEquals(there, state)
    }

    /** Touches everything at random: it must not crash, and the amounts must always add up. */
    @Test
    fun anythingInAnyOrder() {
        val texts = listOf("", "5", "-3", "Pan", "2 Vino", "12,50", "Ana", "Yo", " ")
        repeat(300) { seed ->
            val r = Random(seed)
            val app = app().apply { if (seed % 3 == 0) noAds = false }
            fun <T> List<T>.any() = if (isEmpty()) null else this[r.nextInt(size)]
            repeat(300) {
                // A screen that is leaving does not answer.
                val old = app.state
                val still = app.stillAt(old)
                val other = Random(seed + it)
                still.step(other, texts.random(other)) { ids -> if (ids.isEmpty()) null else ids.random(other) }
                assertTrue(still.state === old && app.state === old)
                app.step(r, texts.any()!!) { it.any() }
                app.state.bill?.let { b ->
                    val split = Split(b)
                    if (b.lines.all { it.amount >= 0 }) assertEquals(split.total, split.pays.values.sum() + split.pendingGone.sumOf { split.owes(it) }, "seed $seed")
                    assertEquals(b.productsTotal, split.subtotal + split.pendingLines.sumOf { it.amount })
                    if (b.people.isNotEmpty()) assertTrue(split.whole.pendingLines.isEmpty())
                    val ids = b.lines.map { it.id } + b.charges.map { it.id } + b.sharers.map { it.id }
                    assertEquals(ids.distinct(), ids)
                    assertTrue(ids.all { it < b.nextId })
                }
                assertEquals((app.state.bills + app.state.trash).associateBy { it.id }, saved.toMap(), "seed $seed")
                if (app.state.screen == Screen.Home) assertTrue(app.state.bills.none { it.isEmpty }, "seed $seed")
            }
            saved.clear(); noAds = true
        }
    }

    private fun App.step(r: Random, text: String, any: (List<Int>) -> Int?) {
        if (r.nextInt(12) == 0) return beforeThis().let { there -> back(); if (!still) { assertEquals(there.copy(undo = null), state.copy(undo = null)); assertEquals(there.undo?.message, state.undo?.message) } }
        if (r.nextInt(12) == 0) return undo()
        if (r.nextInt(60) == 0) { photoComing(); return if (r.nextBoolean()) photoGiven(listOf(null, Photo("a", page(*receipt)), Photo("a", page("Hola")))[r.nextInt(3)]) else Unit }
        when (val o = state.overlay) {
            Overlay.NoTotal -> return if (r.nextBoolean()) photoOfTheRest() else photoIsComplete()
            is Overlay.WhoTook -> { giveTo(o.line, any(bill.people.map { it.id } + -1).takeIf { it != -1 }); if (r.nextBoolean()) show(null); return }
            null -> {}
            else -> return show(null)
        }
        when (state.screen) {
            Screen.Home -> when (r.nextInt(10)) {
                0 -> search(text); 1 -> state.bills.firstOrNull()?.let { select(it.id) }; 2 -> deleteSelected(); 3 -> settings(); 4 -> newBill()
                5 -> selectAll(); 6 -> selectBetween(state.bills.firstOrNull()?.id ?: 0, state.bills.lastOrNull()?.id ?: 0, state.selected.orEmpty())
                else -> state.bills.getOrNull(r.nextInt(3))?.let { if (state.selected == null) open(it.id) }
            }
            is Screen.Camera -> if (r.nextInt(4) == 0) byHand() else if (r.nextBoolean()) read(listOf(null, page(*receipt), page("Hola"))[r.nextInt(3)]) else photoTaken(listOf(null, Photo("a", page(*receipt)), Photo("a", page("Hola")), Photo("a", page("Uno | 1,00", "Vale | -0,50"))).let { it[r.nextInt(it.size)] })
            is Screen.Review -> {
                val line = any(bill.lines.map { it.id } + bill.nextId)!!
                val charge = any(bill.charges.map { it.id })
                when (r.nextInt(14)) {
                    13 -> if (r.nextBoolean()) notAProduct(line) else charge?.let { isAProduct(it) }; 12 -> chooseCurrency(); 0, 1 -> nameLine(line, text); 2, 3 -> amountLine(line, text); 4 -> deleteLine(line); 5 -> addCharge(ChargeKind.entries.random(r)); 6 -> readTotal(text); 7 -> tidyReview(); 8 -> renameBill(text)
                    9 -> if (charge != null) when (r.nextInt(4)) { 0 -> amountCharge(charge, text); 1 -> nameCharge(charge, text); 2 -> chargeAsPercent(charge, r.nextBoolean()); else -> deleteCharge(charge) }
                    else -> reviewDone()
                }
            }
            Screen.Names -> when (r.nextInt(9)) {
                0, 1 -> typePerson(any(bill.people.map { it.id } + bill.nextId)!!, text); 2 -> tidyPeople(); 3 -> toggleLastTime(); 4 -> togglePerson(any(listOf(0, 1)).let { if (it == 0) Known.ME else Known("Elena") }); 5 -> addUnnamed()
                6 -> any(bill.people.map { it.id })?.let { removePerson(it) }; 7 -> completePerson(bill.nextId, Known("Carme")); else -> startPicking()
            }
            is Screen.Pick -> {
                val line = any(bill.lines.map { it.id })
                when (r.nextInt(9)) {
                    0, 1, 2 -> line?.let { toggle(it) }; 3 -> line?.let { id -> if (has(bill.line(id)!!, bill.people[(state.screen as Screen.Pick).index].id)) moreShares(id, if (r.nextBoolean()) 1 else -1) }
                    4 -> toggleAll(); 5 -> any(examples.map { it.id })?.let { id -> copy(examples.first { it.id == id }) }; else -> pickDone()
                }
            }
            is Screen.Rest -> when (r.nextInt(4)) {
                0 -> Split(bill).pendingLines.firstOrNull()?.let { show(Overlay.WhoTook(it.id)) }
                1, 2 -> Split(bill).pendingGone.randomOrNull(r)?.let { paysFor(it.person.id, any(bill.people.map { it.id })) }
                else -> shareRest()
            }
            is Screen.Ad -> { adSecond(); adDone() }
            Screen.Summary -> when (r.nextInt(12)) {
                0 -> any(bill.people.map { it.id })?.let { correct(it) }; 1 -> sharePending(); 2 -> addPerson(); 3 -> amend(); 4 -> duplicate(); 5 -> delete(); 6 -> tipAmount(text); 7 -> tipTotal(text)
                8 -> tipPercent(text); 9 -> tipRoundUp(); 10 -> any(bill.people.map { it.id })?.let { expand(it); if (r.nextBoolean()) { removeFromBill(it); (state.overlay as? Overlay.Remove)?.let { o -> if (r.nextInt(3) == 0) removeSharing(o.person) else removeChoosing(o.person) } } }; else -> finish()
            }
            Screen.AddPerson -> addLate(text)
            Screen.Settings -> when (r.nextInt(20)) { 0 -> eraseAll(); in 1..5 -> chooseCurrency(); in 6..9 -> trash(); else -> defaultTip(text) }
            Screen.Trash -> any(state.trash.map { it.id.toInt() }).let { id -> when (r.nextInt(12)) {
                0 -> emptyTrash(); 1, 2 -> deleteForEver(id?.toLong() ?: 0); 3, 4 -> restore(id?.toLong() ?: 0)
                5, 6 -> id?.let { select(it.toLong()) }; 7 -> restoreSelected(); 8 -> deleteSelectedForEver(); 9 -> selectAll(); else -> back()
            } }
            is Screen.Currency -> currency(monies.random(r).code)
        }
    }

    @Test
    fun theStateStartsAtHome() = assertEquals(Screen.Home, State().screen)
}
