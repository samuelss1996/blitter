package es.soutullo.blitter.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import es.soutullo.blitter.data.Known
import es.soutullo.blitter.data.Recents
import es.soutullo.blitter.model.Area
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.Charge
import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.Line
import es.soutullo.blitter.model.Money
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.model.PersonKind
import es.soutullo.blitter.model.Source
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.model.Step
import es.soutullo.blitter.model.Tip
import es.soutullo.blitter.model.parsePercent
import es.soutullo.blitter.model.percentText
import es.soutullo.blitter.receipt.Page
import es.soutullo.blitter.receipt.ReadItem
import es.soutullo.blitter.receipt.Receipt
import es.soutullo.blitter.receipt.ReceiptParser
import es.soutullo.blitter.receipt.Scan
import es.soutullo.blitter.receipt.Scanner

/** Writes the changes, in order and outside the main thread. */
fun interface Saver {
    fun save(bills: List<Bill>, deleted: Collection<Long>, recents: Recents?)
}

/** Everything the app can do. The screens only read [state] and call these functions. */
class App(
    private val clock: () -> Long,
    private val moneyOf: (String) -> Money,
    private val localMoneyOf: () -> Money,
    private val dateText: (Long) -> String,
    private val adsRemoved: () -> Boolean,
    private val saver: Saver,
    private val saveSettings: (Settings) -> Unit = {},
    /** Everything was erased: also what is not in the [State]. */
    private val erased: () -> Unit = {},
    private val askForReview: () -> Unit = {},
    initial: State = State(),
    /** Only to look at: nothing changes it. */
    val still: Boolean = false,
) {
    private var current by mutableStateOf(initial)
    var state: State
        get() = current
        private set(next) { if (!still) current = next }

    /** The screens set them before anything else. */
    var words by mutableStateOf(Words("Me", "Person %s", "Product", "Discount", "Service", "Tax", "Bill from %s", "Copy of %s", "%s%"))

    private val bill get() = checkNotNull(state.bill)
    /** The one for new bills. */
    val usualMoney: Money get() = state.settings.currency?.let(moneyOf) ?: localMoneyOf()
    val money: Money get() = state.bill?.let { moneyOf(it.currency) } ?: usualMoney

    /** This app as it is in another [state]: for a screen that is leaving or may come. */
    fun stillAt(state: State, sight: Sight = this.sight) = copyAt(state, still = true).also { it.sight = sight; if (sight == this.sight) { it.progress = progress; it.hasTotal = hasTotal } }

    /** Where [back] leads, without going. */
    fun beforeThis(): State = copyAt(state, still = false).apply { back() }.state

    /** Nothing done in it is saved. */
    private fun copyAt(state: State, still: Boolean) = App(clock, moneyOf, localMoneyOf, dateText, adsRemoved, { _, _, _ -> }, initial = state, still = still).also { it.words = words }

    /** Every change goes through here, so it is saved. */
    private fun set(next: State) {
        if (still) return
        val old = state
        state = next
        if (next.screen is Screen.Camera && (next.screen !== old.screen || next.overlay != old.overlay)) startReading()
        if (old.bills !== next.bills || old.trash !== next.trash || old.recents !== next.recents) {
            val before = (old.bills + old.trash).associateBy { it.id }
            val now = next.bills + next.trash
            val changed = now.filter { before[it.id] !== it }
            val gone = before.keys - now.mapTo(mutableSetOf()) { it.id }
            if (changed.isNotEmpty() || gone.isNotEmpty() || old.recents != next.recents)
                saver.save(changed, gone, next.recents.takeIf { it != old.recents })
        }
    }

    fun load(bills: List<Bill>, recents: Recents, settings: Settings, openBill: Long? = null) {
        val (trash, live) = bills.partition { it.deleted != null }
        state = state.copy(bills = live, trash = trash.sortedByDescending { it.deleted }, recents = recents, settings = settings)
        if (trash.any { daysLeft(it) <= 0 }) set(state.copy(trash = state.trash.filter { daysLeft(it) > 0 }))
        if (openBill != null && state.bill == null) open(openBill)
    }

    fun nameOf(person: Person) = if (person.isMe) words.me else person.name ?: words.person.fill("${person.number}")
    fun nameOf(who: Known) = who.name ?: words.me
    fun nameOf(bill: Bill) = bill.name ?: words.billFrom.fill(dateText(bill.date))
    fun nameOf(line: Line) = line.name ?: words.product
    /** The same without the quantity printed before it. */
    fun productOf(line: Line) = nameOf(line).replace(QUANTITY, "")
    fun nameOf(charge: Charge) = charge.name ?: words.of(charge.kind)

    /** Puts [bill] as the open one, and in the list once it has something. [erasing]: as in [State.erasing], only while writing. */
    private fun State.with(bill: Bill, erasing: Line? = null): State {
        val listed = bills.firstOrNull { it.id == bill.id }
        return copy(
            bill = bill,
            bills = when {
                listed != null -> if (keepsLast(listed, bill)) bills else bills.map { if (it.id == bill.id) bill else it }
                bill.isEmpty -> bills
                else -> (bills + bill).sortedByDescending { it.date }
            },
            lastProduct = lastProductIn(bill, erasing),
            erasing = erasing,
        )
    }

    /** What [State.lastProduct] is once the open bill becomes [next]. Only one: what was taken away before does not come back. */
    private fun State.lastProductIn(next: Bill, erasing: Line?): Line? {
        val old = bill?.takeIf { it.id == next.id && (screen as? Screen.Review)?.amending == true } ?: return null
        val saved = bills.firstOrNull { it.id == old.id }?.lines.orEmpty()
        // One written meanwhile, and never saved, does not take the place of the one that was.
        val gone = old.lines.lastOrNull { l -> l.isProduct && next.line(l.id)?.isProduct != true && saved.any { it.id == l.id } } ?: return lastProduct
        return erasing?.takeIf { it.id == gone.id && it.isProduct } ?: gone
    }

    /**
     * Correcting a finished bill, its products can be taken away for a moment to write others: while there is less than [listed] had,
     * that is what is kept, also on the disk. Leaving the review puts the open one again with [backToBill].
     */
    private fun State.keepsLast(listed: Bill, bill: Bill) = (screen as? Screen.Review)?.amending == true && bill.worth < listed.worth

    /** Products with a price, then products being written, then nothing. */
    private val Bill.worth get() = if (hasPrices) 2 else if (hasProducts) 1 else 0

    /** From correcting a finished bill to the bill, that is kept as it is now. */
    private fun State.backToBill() = at(Screen.Summary).let { it.with(checkNotNull(it.bill)) }

    /** What [recoverLastProduct] would take back. */
    private fun State.toRecover(): Line? = lastProduct?.takeIf { (screen as? Screen.Review)?.amending == true && bill?.hasProducts == false }

    private fun State.at(screen: Screen) = copy(screen = screen, overlay = null, resumed = false, focus = null, undo = null, lastProduct = null, erasing = null)
    private fun State.saying(message: Message, before: State = state) = copy(undo = Undo(message, before.copy(undo = null, focus = null)))

    /** Changes the open bill without moving. */
    private fun edit(change: (Bill) -> Bill) = set(state.with(change(bill)).copy(undo = null, focus = null))

    fun undo() { state.undo?.let { set(it.state) } }
    /** The message leaves, if it is still that one. */
    fun forgetUndo(undo: Undo) { if (state.undo === undo) state = state.copy(undo = null) }
    fun focusOn(focus: Focus) { state = state.copy(focus = focus) }
    fun focused() { if (state.focus != null) state = state.copy(focus = null) }

    // Home

    fun search() = set(state.copy(query = "", undo = null))
    fun search(text: String) = set(state.copy(query = text))
    fun closeTop() = set(state.copy(query = null, selected = null, undo = null))
    /** Only the selection goes: what was being searched stays, and so does what it found. */
    fun leaveSelection() = set(state.copy(selected = null, undo = null))

    /** The bills found by the search of the home screen, by their name or by someone in them, or all of them when not searching. */
    val foundBills: List<Bill>
        get() = state.query?.takeIf { it.isNotBlank() }?.let { q -> state.bills.filter { finds(it, q) } } ?: state.bills

    /** The bills that can be chosen in this screen. */
    val listed get() = if (state.screen == Screen.Trash) state.trash else foundBills

    fun select(id: Long) {
        val now = state.selected.orEmpty()
        set(state.copy(selected = if (id in now) now - id else now + id, undo = null))
    }

    /** The finger holds the bill [from] and moves to another one. All those between them go like the first, over what was chosen [before]. */
    fun selectBetween(from: Long, to: Long, before: Set<Long>) {
        val ids = listed.map { it.id }
        val (start, end) = listOf(ids.indexOf(from), ids.indexOf(to)).sorted()
        if (start < 0) return
        val between = ids.subList(start, end + 1).toSet()
        val next = if (from in before) before - between else before + between
        if (next != state.selected) set(state.copy(selected = next, undo = null))
    }

    /** All the ones in the list: with a search, only what was found. */
    val allSelected get() = state.selected?.containsAll(listed.map { it.id }) == true

    fun selectAll() {
        val ids = listed.mapTo(mutableSetOf()) { it.id }
        val now = state.selected.orEmpty()
        set(state.copy(selected = if (allSelected) now - ids else now + ids, undo = null))
    }

    fun deleteSelected() {
        val ids = state.selected.orEmpty()
        if (ids.isEmpty()) return
        set(state.throwing(ids).copy(selected = null, query = null).saying(Message.BillsGone(ids.size), state.copy(selected = null)))
    }

    private fun State.throwing(ids: Set<Long>): State {
        val now = clock()
        val (gone, left) = bills.partition { it.id in ids }
        return copy(bills = left, trash = gone.map { it.copy(deleted = now) } + trash)
    }

    fun open(id: Long) {
        val b = state.bills.firstOrNull { it.id == id } ?: return
        val screen = when (b.step) {
            Step.DONE -> Screen.Summary
            Step.REVIEW -> Screen.Review()
            Step.NAMES -> Screen.Names
            Step.PICK -> if (b.people.isEmpty()) Screen.Names else Screen.Pick(b.turn.coerceIn(b.people.indices))
            Step.REST -> if (b.people.isEmpty()) Screen.Names else Screen.Rest()
        }
        set(state.at(screen).copy(bill = b, opened = b.step == Step.DONE, resumed = b.step != Step.DONE, query = null, selected = null, expanded = null))
    }

    /** A bill left without anything is not kept. */
    private fun home(from: State = state) = set(from.at(Screen.Home).copy(bills = from.bills.filter { it.id != from.bill?.id || !it.isEmpty }, bill = null, opened = false, expanded = null, waiting = null, waitingPhotos = emptyList()))

    /** After a few bills, and only once, asks for a review. */
    fun finish() {
        home()
        if (state.settings.finished >= BILLS_TO_REVIEW) return
        settings(state.settings.copy(finished = state.settings.finished + 1))
        if (state.settings.finished == BILLS_TO_REVIEW) askForReview()
    }

    fun settings() = set(state.at(Screen.Settings))
    fun show(overlay: Overlay?) = set(state.copy(overlay = overlay, undo = null))

    // Photo

    fun newBill() = set(state.at(Screen.Camera()).copy(bill = null, opened = false, query = null, selected = null))

    /** Another app is giving a photo. What was open stays in the list, to go on later. */
    fun photoComing() {
        home(tidied(tidiedPeople(state)))
        set(state.at(Screen.Camera(given = true)).copy(query = null, selected = null))
    }

    /** Nothing happens if the user already left. */
    fun photoGiven(photo: Photo?) {
        if ((state.screen as? Screen.Camera)?.given != true) return
        photoTaken(photo)
        // If it did not work, the camera is there to take another one.
        if (state.screen is Screen.Camera) state = state.copy(screen = Screen.Camera())
    }

    private var scanner = Scanner()
    /** What several readings of the camera say together, with the last one of them, that is the photo. */
    private var agreed: Pair<Page, Receipt>? = null
    private var failures = 0
    /** Not in [state] because it changes outside the main thread. */
    var sight by mutableStateOf(Sight.NOTHING)
        private set

    /** How close the camera is to have what it needs, from 0 to 1. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** The camera has already read the total. */
    var hasTotal by mutableStateOf(false)
        private set

    /** What the other photos of the same receipt had. */
    private val before get() = state.waiting.takeIf { (state.screen as? Screen.Camera)?.rest == true }

    private fun startReading() {
        scanner = Scanner(before, ReceiptParser(money.digits)::receipt)
        agreed = null
        sight = Sight.NOTHING
        progress = 0f
        hasTotal = false
    }

    /** Called for each image of the camera, with what was read in it or null if the reader does not work. */
    fun read(page: Page?): Scan {
        if (still || (state.screen as? Screen.Camera)?.given != false || state.overlay != null) return Scan.NOTHING
        if (page == null) {
            if (++failures >= MAX_FAILURES) sight = Sight.NO_READER
            return Scan.NOTHING
        }
        failures = 0
        val now = scanner
        val scan = now.see(ReceiptParser(money.digits, before).parse(page))
        now.agreed?.let { agreed = page to it }
        progress = now.progress
        hasTotal = now.hasTotal
        sight = if (now.taken?.balanced == true) Sight.GOT_IT else if (now.hasReceipt) Sight.RECEIPT else if (page.isFar) Sight.FAR else Sight.NOTHING
        return scan
    }

    private fun parsed(photo: Photo) = agreed?.takeIf { it.first === photo.page }?.second ?: ReceiptParser(money.digits, before).parse(photo.page)

    private fun understood(photo: Photo) = withTheOthers(parsed(photo))

    fun addsUp(photo: Photo?) = photo != null && understood(photo).balanced

    /** The one whose products are closest to the total. */
    fun best(first: Photo?, second: Photo?): Photo? {
        if (first == null || second == null) return first ?: second
        val (a, b) = understood(first) to understood(second)
        return if (compareValuesBy(b, a, { it.total != null }, { -(it.error ?: 0) }, { it.items.size }) > 0) second else first
    }

    private fun withTheOthers(read: Receipt) = before?.plus(read, state.waitingPhotos.size, ReceiptParser(money.digits)::receipt) ?: read

    fun photoTaken(photo: Photo?) {
        val screen = state.screen as? Screen.Camera ?: return
        if (photo == null) return set(state.copy(overlay = Overlay.NotRead))
        val read = parsed(photo)
        val all = withTheOthers(read)
        val photos = (if (screen.rest) state.waitingPhotos else emptyList()) + photo.name
        when {
            // The last part may only have the total.
            read.items.isEmpty() && !(screen.rest && read.total != null) -> set(state.copy(overlay = Overlay.NoProducts))
            all.total == null -> set(state.copy(waiting = all, waitingPhotos = photos, overlay = Overlay.NoTotal))
            else -> review(all, photos)
        }
    }

    fun photoOfTheRest() = set(state.at(Screen.Camera(rest = true)))
    fun photoIsComplete() { state.waiting?.let { review(it, state.waitingPhotos) } }

    private fun review(read: Receipt, photos: List<String>) {
        var next = 1
        fun area(i: ReadItem) = Area(i.photo, i.left, i.top, i.right, i.bottom)
        val new = blank(Source.PHOTO).let { b ->
            b.copy(
                name = read.name,
                lines = read.items.map { Line(next++, it.name, it.amount, amountDoubt = it.amountDoubt, area = area(it)) },
                charges = read.charges.map { (kind, i) -> Charge(next++, i.name, i.amount, kind = kind, area = area(i)) },
                readTotal = read.total, photos = photos, nextId = next,
            )
        }
        set(state.with(new).at(Screen.Review(fresh = true)).copy(waiting = null, waitingPhotos = emptyList()))
    }

    private fun blank(source: Source): Bill {
        val now = clock()
        // Coming back to take the photo again replaces what was read, but not what was done by hand.
        val id = state.bill?.takeIf { it.isUntouched }?.id ?: newId(now)
        return Bill(id, date = now, currency = money.code, source = source)
    }

    private fun newId(now: Long) = maxOf(now, ((state.bills + state.trash).maxOfOrNull { it.id } ?: 0) + 1)

    fun byHand() {
        val before = state.bill
        if (before?.source == Source.HAND) return set(state.at(Screen.Review()).copy(waiting = null, waitingPhotos = emptyList(), focus = Focus.Name(before.nextId)))
        val new = blank(Source.HAND)
        // What was read and not touched goes away.
        val clean = state.copy(bills = state.bills.filter { it.id != new.id })
        set(clean.with(new).at(Screen.Review()).copy(waiting = null, waitingPhotos = emptyList(), focus = Focus.Name(new.nextId)))
    }

    // Review

    fun renameBill(name: String) = if (name == nameOf(bill)) Unit else edit { it.copy(name = name.take(60)) }

    /** [erases]: the change only takes away from what the line says. */
    private fun editLine(id: Int, erases: (Line) -> Boolean, change: (Line) -> Line) {
        val b = bill
        val old = b.line(id)
        // Until something else is done, it is still the line from before starting to erase it.
        val erasing = old?.takeIf(erases)?.let { o -> state.erasing?.takeIf { it.id == id } ?: o }
        // The empty line at the end becomes a product with the first letter.
        val with = if (old == null) b.copy(lines = b.lines + Line(id, "", nameByHand = true, amountByHand = true), nextId = maxOf(b.nextId, id + 1)) else b
        set(state.with(with.edit(id, change).recalculated(), erasing).copy(undo = null, focus = null))
    }

    fun nameLine(id: Int, name: String) {
        if (bill.line(id)?.let(::nameOf) == name || bill.line(id) == null && name.isBlank()) return
        editLine(id, { nameOf(it).let { was -> name.length < was.length && was.startsWith(name) } }) { it.copy(name = name.take(80), nameByHand = true) }
    }

    fun amountLine(id: Int, text: String) {
        val amount = money.parse(text)
        if (bill.line(id)?.amount == amount || bill.line(id) == null && text.isBlank()) return
        editLine(id, { amount in 0 until it.amount }) { it.copy(amount = amount, amountByHand = true, amountDoubt = false) }
    }

    fun deleteLine(id: Int) {
        val line = bill.line(id) ?: return
        set(tidied(state.with(bill.copy(lines = bill.lines - line).recalculated())).copy(focus = null).saying(Message.ProductDeleted))
    }

    fun addCharge(kind: ChargeKind) {
        val tidy = tidied(state)
        val b = checkNotNull(tidy.bill)
        val new = Charge(b.nextId, kind = kind, nameByHand = true, amountByHand = true)
        // Not listed until it has an amount.
        set(tidy.copy(bill = b.copy(charges = b.charges + new, nextId = b.nextId + 1), focus = Focus.Amount(new.id), undo = null))
    }

    fun nameCharge(id: Int, name: String) = edit { b -> b.editCharge(id) { if (name == label(it) || name == nameOf(it)) it else it.copy(name = name.take(80), nameByHand = true) } }

    fun amountCharge(id: Int, text: String) = edit { b ->
        b.editCharge(id) { c ->
            if (c.percent != null) c.copy(percent = parsePercent(text), amountByHand = true)
            else money.parse(text).let { c.copy(amount = if (c.isDiscount) -kotlin.math.abs(it) else it, amountByHand = true) }
        }.recalculated()
    }

    fun chargeAsPercent(id: Int, percent: Boolean) {
        edit { b -> b.editCharge(id) { c -> if (percent == (c.percent != null)) c else c.copy(percent = if (percent) 0 else null, amount = 0) }.recalculated() }
        state = state.copy(focus = Focus.Amount(id))
    }

    /** "Discount 10%". The percentage is not part of the name, so it is always right. */
    fun label(c: Charge) = if ((c.percent ?: 0) == 0) nameOf(c) else "${nameOf(c)} ${percent(c.percent!!)}"
    fun percent(hundredths: Int) = words.percent.fill(percentText(hundredths, money.decimal))

    fun deleteCharge(id: Int) {
        val charge = bill.charges.firstOrNull { it.id == id } ?: return
        set(tidied(state.with(bill.copy(charges = bill.charges - charge))).copy(focus = null).saying(Message.ChargeDeleted))
    }

    /**
     * Something that nobody takes, like the delivery: it is shared in proportion. It keeps its place in the photo, and what was marked
     * is lost. Only then it can be undone: if not, it is changed back in the line itself.
     */
    fun notAProduct(id: Int) {
        val line = bill.line(id) ?: return
        val kind = ReceiptParser(money.digits).kindOf(nameOf(line), line.amount)
        val charge = Charge(id, line.name, line.amount, kind = kind, nameByHand = line.nameByHand, amountByHand = line.amountByHand, area = line.area, kindByHand = true)
        val next = tidied(state.with(bill.copy(lines = bill.lines - line, charges = bill.charges + charge).recalculated())).copy(focus = null, undo = null)
        set(if (line.taken || line.rest != null) next.saying(Message.ProductToCharge) else next)
    }

    /** A product that looked like something else, or something to share in another way. */
    fun isAProduct(id: Int) {
        val charge = bill.charges.firstOrNull { it.id == id } ?: return
        val line = Line(id, charge.name?.let { label(charge) }, kotlin.math.abs(charge.amount), nameByHand = charge.nameByHand, amountByHand = charge.amountByHand, area = charge.area, kindByHand = true)
        set(tidied(state.with(bill.copy(lines = bill.lines + line, charges = bill.charges - charge).recalculated())).copy(focus = null, undo = null))
    }

    fun readTotal(text: String) = edit { it.copy(readTotal = money.parse(text)) }

    /** Removes what is empty, gives what was left without a name the usual one and turns negative products into discounts. */
    private fun tidied(from: State): State {
        val b = from.bill ?: return from
        val (discounts, products) = b.lines.filter { !it.isBlank }.partition { it.amount < 0 }
        val tidy = b.copy(
            name = b.name?.trim()?.ifEmpty { null },
            lines = products.map { l -> l.name?.trim()?.ifEmpty { null }.let { if (it == l.name) l else l.copy(name = it) } },
            charges = b.charges.filter { it.amount != 0L || (it.percent ?: 0) > 0 }.map {
                if (it.name?.isBlank() == true) it.copy(name = null) else it
            } + discounts.map { Charge(it.id, it.name?.ifBlank { null }, it.amount, kind = ChargeKind.DISCOUNT, nameByHand = it.nameByHand, amountByHand = it.amountByHand, area = it.area) },
        ).recalculated()
        return if (tidy == b) from else from.with(tidy)
    }

    fun chooseCurrency() = set(state.copy(screen = Screen.Currency(state.screen.let { if (it is Screen.Review) it.copy(fresh = false) else it }), overlay = null, focus = null, undo = null))

    /** First the ones that are more likely. */
    val likelyCurrencies get() = (listOf(usualMoney.code, localMoneyOf().code) + state.bills.map { it.currency }).distinct()

    /** Null is the one of the phone, only for the usual one. */
    fun currency(code: String?) {
        val from = (state.screen as? Screen.Currency)?.from ?: return
        val back = state.copy(screen = from)
        if (from == Screen.Settings) return settings(state.settings.copy(currency = code), back)
        if (code == null || code == bill.currency) return set(back)
        val (old, new) = money to moneyOf(code)
        val (change, changeBack) = old.changedTo(new) to new.changedTo(old)
        val next = bill.inCurrency(code, change)
        val last = state.lastProduct
        // Without products, it is also said if the one that can be taken back is rounded.
        val lost = next.inCurrency(bill.currency, changeBack) != bill || last != null && !bill.hasProducts && changeBack(change(last.amount)) != last.amount
        set(back.with(next).copy(lastProduct = last?.let { it.copy(amount = change(it.amount)) }).let { if (lost) it.saying(Message.Rounded, back) else it })
    }

    /** When no field has the cursor. */
    fun tidyReview() { if (state.screen is Screen.Review || state.screen == Screen.Summary) set(tidied(state).copy(erasing = null)) }

    /** The price to look at when the sum is not right: the doubtful one or, if there is none, the total read. */
    fun goToDoubt() {
        val doubt = bill.lines.firstOrNull { it.amountDoubt }
        state = state.copy(focus = doubt?.let { Focus.Amount(it.id) } ?: Focus.ReadTotal, undo = null)
    }

    /**
     * Correcting a finished bill that was left without products: takes back only the last one, as it was before taking it away, with
     * how it was shared, and goes to the bill. What was changed meanwhile, like the charges or the currency, stays.
     */
    fun recoverLastProduct() {
        if ((state.screen as? Screen.Review)?.amending != true) return
        val now = tidied(state.copy(overlay = null, focus = null, undo = null))
        val b = checkNotNull(now.bill)
        val line = now.toRecover() ?: return set(now.backToBill())
        // If it became a discount or a charge, it is that product again.
        val next = b.copy(lines = b.lines + line, charges = b.charges.filter { it.id != line.id }, nextId = maxOf(b.nextId, line.id + 1)).recalculated()
        set(tidied(now.with(next)).backToBill())
    }

    fun goToLine(id: Int) { state = state.copy(overlay = null, focus = Focus.Amount(id)) }

    fun reviewDone() {
        val tidy = tidied(state)
        val b = checkNotNull(tidy.bill)
        if (b.lines.isEmpty()) return set(tidy)
        if ((state.screen as? Screen.Review)?.amending == true) return set(tidy.backToBill())
        val tip = if (b.tip.chosen) b.tip else if (b.hasService) Tip() else Tip(state.settings.defaultTip)
        // The user is almost always one of them.
        val named = if (b.people.isEmpty()) b.adding(Known.ME) else b
        set(tidy.with(named.copy(step = Step.NAMES, tip = tip)).at(Screen.Names))
    }

    // People

    private fun person(id: Int, who: Known) = who.name?.let { Person(id, it) } ?: Person(id, kind = PersonKind.ME)

    /** Who is meant by a name written by hand. */
    private fun known(name: String) = if (name.equals(words.me, ignoreCase = true)) Known.ME else Known(name)

    private fun hasProducts(person: Int) = bill.lines.any { person in it.shares }

    /** Writing on line [id] of the list. Who it is, is not known until leaving the line. */
    fun typePerson(id: Int, text: String) {
        val name = text.take(24)
        val old = bill.people.firstOrNull { it.id == id }
        if (old == null) {
            if (name.isBlank()) return
            edit { it.copy(people = it.people + Person(id, name), nextId = maxOf(it.nextId, id + 1)) }
        } else if (nameOf(old) != name) {
            // Letter by letter, the last one before erasing it all is not the name.
            state = state.copy(renaming = mapOf(id to old) + state.renaming)
            edit { b -> b.copy(people = b.people.map { if (it.id == id) Person(id, name) else it }) }
        }
    }

    /** Removes the empty lines and tells apart the repeated names. */
    private fun tidiedPeople(from: State): State {
        val b = from.bill ?: return from
        var out = b
        var message: Message? = null
        for (p in b.people) if (nameOf(p).isBlank()) {
            if (b.lines.any { p.id in it.shares }) message = Message.PersonGone(from.renaming[p.id] ?: p)
            out = out.without(p.id)
        }
        val seen = mutableSetOf<String>()
        out = out.copy(people = out.people.map { p ->
            val name = nameOf(p).trim()
            var unique = name
            var n = 2
            while (!seen.add(unique.lowercase())) unique = "$name ${n++}"
            if (unique == name && p.kind == PersonKind.UNNAMED) p else person(p.id, known(unique))
        })
        val clean = from.copy(renaming = emptyMap())
        if (out == b) return clean
        val before = clean.with(b.copy(people = b.people.map { p -> if (nameOf(p).isBlank()) from.renaming[p.id] ?: p else p }))
        return clean.with(out).let { if (message != null) it.saying(message, before) else it }
    }

    fun tidyPeople() { if (state.screen == Screen.Names) set(tidiedPeople(state)) }

    /** By the name, as it is seen. */
    fun find(name: String, b: Bill? = state.bill) = b?.people?.firstOrNull { nameOf(it).trim().equals(name, ignoreCase = true) }
    private fun hasPerson(name: String, b: Bill? = state.bill) = find(name, b) != null
    private fun Bill.adding(who: Known) = copy(people = people + person(nextId, who), nextId = nextId + 1)

    /** "Person 4". */
    private fun Bill.addingUnnamed(): Bill {
        var n = people.size + 1
        while (hasPerson(words.person.fill("$n"), this)) n++
        return copy(people = people + Person(nextId, kind = PersonKind.UNNAMED, number = n), nextId = nextId + 1)
    }

    private fun people(change: (State) -> State) {
        val tidy = tidiedPeople(state.copy(undo = null))
        val next = change(tidy)
        set(if (next.undo == null && tidy.undo != null) next.copy(undo = tidy.undo) else next)
    }

    private fun State.withoutPeople(ids: List<Int>): State {
        val b = checkNotNull(bill)
        val named = ids.firstOrNull { id -> b.lines.any { id in it.shares } }?.let { id -> b.people.first { it.id == id } }
        val next = with(ids.fold(b) { acc, id -> acc.without(id) })
        return if (named != null) next.saying(Message.PersonGone(named), this) else next
    }

    fun togglePerson(who: Known) = people { s ->
        val old = find(nameOf(who), s.bill!!)
        if (old != null) s.withoutPeople(listOf(old.id)) else s.with(s.bill.adding(who))
    }

    fun removePerson(id: Int) = people { s -> if (s.bill!!.people.any { it.id == id }) s.withoutPeople(listOf(id)) else s }

    val allFromLastTime get() = state.recents.last.all { hasPerson(nameOf(it)) }

    fun toggleLastTime() {
        val all = allFromLastTime
        people { s ->
            val b = s.bill!!
            if (all) s.withoutPeople(s.recents.last.mapNotNull { find(nameOf(it), b)?.id })
            else s.with(s.recents.last.fold(b) { acc, n -> if (hasPerson(nameOf(n), acc)) acc else acc.adding(n) })
        }
    }

    fun addUnnamed() = people { s -> s.with(s.bill!!.addingUnnamed()) }

    /** Completes what was being written on line [id] with a recent name. */
    fun completePerson(id: Int, who: Known) {
        typePerson(id, nameOf(who))
        set(tidiedPeople(state).copy(focus = Focus.NextPerson))
    }

    fun forget(who: Known) = set(state.copy(recents = state.recents.without(who)).saying(Message.RecentGone(who)))

    private fun Recents.with(b: Bill) = used(b.people.filter { it.kind != PersonKind.UNNAMED }.map { if (it.isMe) Known.ME else Known(nameOf(it)) })

    fun startPicking() {
        val tidy = tidiedPeople(state)
        val b = checkNotNull(tidy.bill)
        if (b.people.isEmpty()) return set(tidy)
        set(tidy.with(b.copy(step = Step.PICK, turn = 0)).copy(recents = tidy.recents.with(b)).at(Screen.Pick(0)))
    }

    /** Adds someone to a finished bill. */
    fun addLate(name: String) {
        val b = bill
        val clean = name.trim().take(24)
        var n = 2
        var unique = clean
        while (unique.isNotEmpty() && hasPerson(unique)) unique = "$clean ${n++}"
        val next = if (unique.isEmpty()) b.addingUnnamed() else b.adding(known(unique))
        set(state.with(next).copy(recents = state.recents.with(next)).at(Screen.Pick(next.people.lastIndex, amending = true)))
    }

    // What each one took

    private val picking get() = state.screen as Screen.Pick
    private val picker get() = bill.people[picking.index].id

    fun has(line: Line, person: Int) = person in bill.sharesOf(line)
    fun hasAll(person: Int) = bill.lines.all { has(it, person) }

    /** What belonged to everyone becomes one share each, to be able to change one. */
    private fun Line.opened() = if (everyone) copy(everyone = false, rest = null, shares = bill.people.associate { it.id to 1 }) else copy(rest = null)

    fun toggle(line: Int) = picker.let { me ->
        edit { b -> b.edit(line) { l -> l.opened().let { it.copy(shares = if (me in it.shares) it.shares - me else it.shares + (me to 1)) } } }
    }

    fun moreShares(line: Int, more: Int) = picker.let { me ->
        edit { b -> b.edit(line) { l -> l.opened().let { it.copy(shares = it.shares + (me to ((it.shares[me] ?: 1) + more).coerceIn(1, 99))) } } }
    }

    /** Doing it again takes it back, so there is only a message when that would lose what was marked one by one. */
    fun toggleAll() {
        val me = picker
        val all = hasAll(me)
        val usual = if (all) 1 else 0
        val lost = bill.lines.any { (bill.sharesOf(it)[me] ?: 0) != usual }
        // Twice in a row: what was there before the first time is still the one to go back to.
        val first = state.undo?.takeIf { (it.message == Message.AllMarked || it.message == Message.AllUnmarked) && it.state.screen == state.screen }?.state
        val next = bill.copy(lines = bill.lines.map { l ->
            when {
                all -> l.opened().let { it.copy(shares = it.shares - me) }
                l.everyone -> l
                me in l.shares -> l
                else -> l.copy(shares = l.shares + (me to 1), rest = null)
            }
        })
        val done = state.with(next)
        set(if (lost || first != null) done.saying(if (all) Message.AllUnmarked else Message.AllMarked, first ?: state) else done.copy(undo = null))
    }

    /** The ones with something marked to copy, first the closest ones before this one. */
    val examples: List<Person>
        get() = (bill.people.take(picking.index).asReversed() + bill.people.drop(picking.index + 1)).filter { hasProducts(it.id) }

    fun isSameAs(other: Person) = hasProducts(picker) && bill.lines.all { it.shares[other.id] == it.shares[picker] }

    /** Takes the same as [from] instead of what was marked. If it was already the same, nothing. */
    fun copy(from: Person) {
        val me = picker
        val same = isSameAs(from)
        val next = bill.copy(lines = bill.lines.map { l ->
            val shares = l.shares - me + if (same) emptyMap() else l.shares[from.id]?.let { mapOf(me to it) }.orEmpty()
            if (shares == l.shares) l else l.copy(shares = shares, rest = null)
        })
        set(state.with(next).copy(overlay = null).saying(if (same) Message.CopyRemoved else Message.Copied(from), state.copy(overlay = null)))
    }

    fun pickDone() {
        val (index, amending) = picking
        when {
            amending -> set(state.at(Screen.Summary))
            index < bill.people.lastIndex -> set(state.with(bill.copy(turn = index + 1)).at(Screen.Pick(index + 1)))
            !Split(bill).isComplete -> set(state.with(bill.copy(step = Step.REST)).at(Screen.Rest()))
            else -> toSummary()
        }
    }

    // What is left

    fun giveTo(line: Int, person: Int?) = edit { b -> b.edit(line) { it.copy(rest = b.toggled(it.rest.orEmpty(), person)) } }

    /** Who pays for what [gone] took. */
    fun paysFor(gone: Int, person: Int?) = edit { b -> b.copy(gone = b.gone.map { if (it.person.id == gone) it.copy(payers = b.toggled(it.payers, person)) else it }) }

    private fun Bill.toggled(now: List<Int>, person: Int?) = if (person == null) emptyList() else if (person in now) now - person else people.map { it.id }.filter { it in now || it == person }

    fun shareRest() = toSummary()

    private fun toSummary() {
        val screen = state.screen
        val again = screen is Screen.Rest && screen.fromBill
        if (!again && !bill.adSeen && !adsRemoved()) set(state.at(Screen.Ad(screen, AD_SECONDS))) else showBill()
    }

    fun adSecond() {
        val ad = state.screen as? Screen.Ad ?: return
        if (ad.seconds > 0) state = state.copy(screen = ad.copy(seconds = ad.seconds - 1))
    }

    fun adDone() {
        if ((state.screen as? Screen.Ad)?.seconds == 0 || adsRemoved()) showBill()
    }

    private fun showBill() {
        val seen = bill.adSeen || state.screen is Screen.Ad
        val left = Split(bill).pendingGone.map { it.person.id }
        val shared = bill.copy(gone = bill.gone.map { it.copy(settled = true) }).let { b -> b.gone.filter { it.person.id in left && it.payers.isEmpty() }.fold(b) { acc, g -> acc.without(g.person.id) } }
        val pending = Split(shared).pendingLines.mapTo(mutableSetOf()) { it.id }
        val next = shared.copy(
            step = Step.DONE, adSeen = seen,
            lines = shared.lines.map { l ->
                val rest = l.rest.orEmpty()
                if (l.id !in pending) l else if (rest.isEmpty()) l.copy(everyone = true, rest = rest) else l.copy(shares = rest.associateWith { 1 }, rest = rest)
            },
        )
        set(state.with(next).summaryAfterRest())
    }

    /** From what was left. If it was because someone was removed, that can still be undone. */
    private fun State.summaryAfterRest(): State {
        val leaving = (screen as? Screen.Rest)?.leaving ?: return at(Screen.Summary)
        return at(Screen.Summary).copy(expanded = null).saying(Message.PersonGone(leaving.person), with(leaving.before).at(Screen.Summary))
    }

    // The bill

    fun expand(person: Int) = set(state.copy(expanded = person.takeIf { it != state.expanded }, undo = null))

    /** Someone is not in the bill any more. What to do with what they took is only asked when there is more than one answer. */
    fun removeFromBill(id: Int) {
        if (bill.people.size == 1 || bill.people.none { it.id == id }) return
        val left = leftBy(id)
        when {
            bill.people.size == 2 -> gone(id, bill.withOnly(bill.people.first { it.id != id }.id, id))
            left.anyShared && left.all != 0L -> show(Overlay.Remove(id))
            left.anyAlone -> shareWhatLeft(id, bill.without(id))
            else -> gone(id, bill.without(id))
        }
    }

    /** What someone who is going to be removed pays, for what they share and for what is only theirs. */
    class LeftBy(val shared: Long, val alone: Long, val anyShared: Boolean, val anyAlone: Boolean) { val all get() = shared + alone }

    fun leftBy(id: Int): LeftBy {
        val now = Split(bill)
        val then = Split(bill.without(id))
        val any = then.pendingLines.size > now.pendingLines.size || then.pendingGone.size > now.pendingGone.size
        val alone = if (any) then.missing - now.missing else 0
        return LeftBy(now.pays.getValue(id) - alone, alone, bill.lines.any { l -> bill.sharesOf(l).let { id in it && it.size > 1 } }, any)
    }

    private fun gone(id: Int, next: Bill) {
        val before = state.copy(overlay = null)
        set(before.with(next).copy(expanded = null, focus = null).saying(Message.PersonGone(bill.people.first { it.id == id }), before))
    }

    /** There is nobody else to share it with: what [id] had is for [other]. */
    private fun Bill.withOnly(other: Int, id: Int): Bill {
        val pending = Split(this).pendingLines.mapTo(mutableSetOf()) { it.id }
        val next = without(id).let { b -> b.copy(gone = b.gone.zip(gone) { now, old -> if (id in old.payers) now.copy(payers = listOf(other)) else now }) }
        val alone = Split(next).pendingLines.mapTo(mutableSetOf()) { it.id } - pending
        return next.copy(lines = next.lines.map { if (it.id in alone) it.copy(everyone = true, rest = null) else it })
    }

    /** What they shared stays between those who shared it, and what was only theirs, pending. */
    fun removeSharing(id: Int) = gone(id, bill.without(id))

    /** Everything they took is pending, together. */
    fun removeChoosing(id: Int) {
        shareWhatLeft(id, bill.leaving(id))
        set(state.copy(overlay = Overlay.WhoPays(id)))
    }

    private fun shareWhatLeft(id: Int, next: Bill) = set(state.with(next).at(Screen.Rest(fromBill = true, Leaving(bill.people.first { it.id == id }, bill))))

    fun correct(person: Int) = set(state.at(Screen.Pick(bill.people.indexOfFirst { it.id == person }, amending = true)))
    fun sharePending() = set(state.at(Screen.Rest(fromBill = true)))
    fun addPerson() = set(state.at(Screen.AddPerson))
    fun rename() { state = state.copy(overlay = null, focus = Focus.BillName, undo = null) }
    fun amend() = set(state.at(Screen.Review(amending = true)))

    fun duplicate() {
        val before = state.copy(overlay = null)
        val now = clock()
        val copy = bill.copy(id = newId(now), name = words.copyOf.fill(nameOf(bill)), date = now)
        val next = state.copy(bills = listOf(copy) + state.bills)
        set(next.at(Screen.Home).copy(bill = null, opened = false, expanded = null).saying(Message.Duplicated, before))
    }

    fun delete() {
        val before = state.copy(overlay = null)
        val next = state.throwing(setOf(bill.id))
        set(next.at(Screen.Home).copy(bill = null, opened = false, expanded = null).saying(Message.BillsGone(1), before))
    }

    fun tipPercent(hundredths: Int) = edit { it.copy(tip = Tip(hundredths, chosen = true)) }
    fun tipPercent(text: String) = tipPercent(parsePercent(text))
    fun tipAmount(text: String) = edit { it.copy(tip = Tip(fixed = maxOf(0, money.parse(text)), chosen = true)) }
    fun tipTotal(text: String) = tipTotal(money.parse(text))
    private fun tipTotal(total: Long) = edit { it.copy(tip = Tip(fixed = Split(it).whole.tipFor(total), chosen = true)) }
    fun tipRoundUp() = tipTotal(money.roundedUp(Split(bill).whole.total))

    // Settings

    private fun settings(new: Settings, from: State = state) { set(from.copy(settings = new, undo = null)); saveSettings(new) }
    fun defaultTip(text: String) = settings(state.settings.copy(defaultTip = parsePercent(text)))
    fun theme(theme: Theme) { settings(state.settings.copy(theme = theme)); show(null) }
    fun vibration(on: Boolean) = settings(state.settings.copy(vibration = on))
    val hasData get() = state.bills.isNotEmpty() || state.trash.isNotEmpty() || (state.recents.all + state.recents.last).any { !it.isMe }
    fun eraseAll() {
        home(state.copy(bills = emptyList(), trash = emptyList(), recents = Recents(all = listOf(Known.ME))))
        erased()
    }

    // Trash

    fun trash() = set(state.at(Screen.Trash).copy(selected = null, query = null))

    /** Until it is deleted for ever, counting today. */
    fun daysLeft(b: Bill) = ((b.deleted ?: clock()) + DAYS_IN_TRASH * DAY - clock() + DAY - 1).floorDiv(DAY).toInt()

    fun restore(id: Long) = restore(setOf(id))
    fun restoreSelected() = restore(state.selected.orEmpty())
    private fun restore(ids: Set<Long>) {
        val (back, left) = state.trash.partition { it.id in ids }
        if (back.isEmpty()) return
        val before = state.copy(overlay = null, selected = null)
        set(before.copy(bills = (state.bills + back.map { it.copy(deleted = null) }).sortedByDescending { it.date }, trash = left).saying(Message.Restored(back.size), before))
    }

    fun deleteForEver(id: Long) = deleteForEver(setOf(id))
    fun deleteSelectedForEver() = deleteForEver(state.selected.orEmpty())
    private fun deleteForEver(ids: Set<Long>) = set(state.copy(trash = state.trash.filter { it.id !in ids }, selected = null, overlay = null, undo = null))
    fun emptyTrash() = set(state.copy(trash = emptyList(), overlay = null, undo = null))

    /** Ads were just removed: nothing to wait for. */
    fun adsGone() { if (state.screen is Screen.Ad) showBill() else if (state.overlay == Overlay.RemoveAds) show(null) }

    // Back

    val canGoBack get() = state.overlay != null || state.selected != null || state.query != null || state.screen != Screen.Home

    /** To the previous step, keeping everything. */
    fun back() {
        val s = state
        when {
            s.overlay is Overlay.NoTotal -> set(s.copy(overlay = null, waiting = null, waitingPhotos = emptyList()))
            s.overlay != null -> show(null)
            s.selected != null -> leaveSelection()
            s.query != null -> closeTop()
            else -> when (val screen = s.screen) {
                Screen.Home -> {}
                Screen.Settings -> home()
                Screen.Trash -> settings()
                is Screen.Currency -> set(s.copy(screen = screen.from))
                is Screen.Camera -> if (screen.rest) set(s.at(Screen.Camera()).copy(overlay = Overlay.NoTotal)) else leaveCamera()
                is Screen.Review -> tidied(s).let { t ->
                    if (screen.amending) when {
                        t.bill!!.lines.isNotEmpty() -> set(t.backToBill())
                        // Asked even if the message to undo is gone.
                        t.toRecover() != null -> set(t.copy(overlay = Overlay.RecoverLastProduct, focus = null, undo = null))
                        // Already without products before correcting it: nothing would be lost.
                        else -> set(t.backToBill())
                    }
                    else if (s.resumed) home(t)
                    else set(t.at(Screen.Camera()))
                }
                Screen.Names -> tidiedPeople(s).let { t -> if (s.resumed) home(t) else set(t.with(t.bill!!.copy(step = Step.REVIEW)).at(Screen.Review())) }
                is Screen.Pick -> when {
                    screen.amending -> set(s.at(Screen.Summary))
                    s.resumed -> home()
                    screen.index > 0 -> set(s.with(bill.copy(turn = screen.index - 1)).at(Screen.Pick(screen.index - 1)))
                    else -> set(s.with(bill.copy(step = Step.NAMES)).at(Screen.Names))
                }
                is Screen.Rest -> when {
                    // Removing someone is only done when what they left is shared: before that, it is as if «Remove» had not been touched.
                    screen.leaving != null -> set(s.with(screen.leaving.before).at(Screen.Summary).copy(expanded = screen.leaving.person.id))
                    // What is left stays pending.
                    screen.fromBill -> set(s.summaryAfterRest())
                    s.resumed -> home()
                    else -> lastPerson(bill)
                }
                is Screen.Ad -> set(s.at(screen.from))
                Screen.AddPerson -> set(s.at(Screen.Summary))
                Screen.Summary -> tidied(s).let { t -> if (s.opened) home(t) else beforeSummary(t) }
            }
        }
    }

    private fun lastPerson(b: Bill) = set(state.with(b.copy(step = Step.PICK, turn = b.people.lastIndex)).at(Screen.Pick(b.people.lastIndex)).copy(expanded = null))

    /** Back to what was left, remembering what was chosen there, or to the last person. */
    private fun beforeSummary(from: State) {
        val b = from.bill!!
        val reopened = b.copy(
            lines = b.lines.map { l -> if (l.rest == null) l else l.copy(everyone = false, shares = emptyMap()) }, gone = b.gone.map { it.copy(settled = false) },
        )
        if (Split(reopened).isComplete) return lastPerson(reopened)
        set(from.with(reopened.copy(step = Step.REST)).at(Screen.Rest()).copy(expanded = null))
    }

    /** What was read is only kept if something was done with it. */
    private fun leaveCamera() {
        val b = state.bill
        home(if (b?.isUntouched == true) state.copy(bills = state.bills.filter { it.id != b.id }) else state)
    }

    companion object {
        const val AD_SECONDS = 5
        const val BILLS_TO_REVIEW = 3
        const val DAYS_IN_TRASH = 30
        private val QUANTITY = Regex("""^\s*\d{1,2}\s*[x×]?\s+(?=\S)""")
        private const val DAY = 24 * 60 * 60 * 1000L
        /** One reading may fail for other reasons. */
        private const val MAX_FAILURES = 3
    }
}

internal fun String.fill(value: String) = replace("%s", value)

/** Without accents or capitals, to compare. */
fun plain(text: String): String = buildString {
    for (c in text.lowercase()) append(when (c) {
        'á', 'à', 'â', 'ä', 'ã', 'å' -> 'a'
        'é', 'è', 'ê', 'ë' -> 'e'
        'í', 'ì', 'î', 'ï' -> 'i'
        'ó', 'ò', 'ô', 'ö', 'õ' -> 'o'
        'ú', 'ù', 'û', 'ü' -> 'u'
        'ñ' -> 'n'
        'ç' -> 'c'
        else -> c
    })
}
