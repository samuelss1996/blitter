package es.soutullo.blitter.app

import es.soutullo.blitter.data.Recents
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.receipt.Receipt

sealed interface Screen {
    data object Home : Screen
    /** [given]: the photo comes from another app, so the camera stays closed. */
    data class Camera(val rest: Boolean = false, val given: Boolean = false) : Screen

    /** Checking or writing the products. [amending]: from a finished bill. */
    data class Review(val amending: Boolean = false, val fresh: Boolean = false) : Screen
    data object Names : Screen

    /** What [index] took. [amending]: from a finished bill. */
    data class Pick(val index: Int, val amending: Boolean = false) : Screen

    /** What nobody took. */
    data class Rest(val fromBill: Boolean = false, val leaving: Leaving? = null) : Screen
    data class Ad(val from: Screen, val seconds: Int) : Screen
    data object Summary : Screen
    data object AddPerson : Screen
    data object Settings : Screen
    data object Trash : Screen

    /** Choosing the currency of the open bill or, from the settings, the usual one. */
    data class Currency(val from: Screen) : Screen
}

/** Someone being removed from the bill, that left something without anyone, and the bill with them. */
data class Leaving(val person: Person, val before: Bill)

/** What the camera has in front. */
enum class Sight { NOTHING, RECEIPT, GOT_IT, NO_READER, /** There is text, but too small to read it. */ FAR }

/** What is on top of the screen. Going back closes it first. */
sealed interface Overlay {
    data object NoTotal : Overlay
    data object NoProducts : Overlay
    /** The text reader is not ready or the photo cannot be opened. */
    data object NotRead : Overlay
    data class Photo(val index: Int = 0) : Overlay
    data class WhoTook(val line: Int) : Overlay
    /** Choosing whose products to copy. */
    data object SameAs : Overlay
    data object Tip : Overlay
    data object Menu : Overlay
    data object RemoveAds : Overlay
    data object Theme : Overlay
    data object CameraStyle : Overlay
    data object EraseAll : Overlay
    /** What to do with a bill of the trash. */
    data class Deleted(val bill: Long) : Overlay
    data object EmptyTrash : Overlay
    /** Deleting for ever the chosen bills of the trash. */
    data object DeleteChosen : Overlay
    /** There is no mail app. */
    data object NoMail : Overlay
}

enum class Theme { SYSTEM, LIGHT, DARK }

/** How the camera shows that it is reading. All of them are here to choose one. */
enum class CameraStyle { FRAME, BAR, MISSING, TICKET, PEN }

/** Without [currency], the one of the country of the phone. [finished]: how many bills were made until the end. */
data class Settings(val defaultTip: Int = 0, val theme: Theme = Theme.SYSTEM, val currency: String? = null, val finished: Int = 0, val vibration: Boolean = true, val cameraStyle: CameraStyle = CameraStyle.MISSING)

/** The [best] reading of the receipt in front of the camera, and the one of the last image, [now], whose height divided by its width is [ratio]. */
class Seen(val best: Receipt, val now: Receipt?, val ratio: Float)

/** Messages that can be undone. */
sealed interface Message {
    data class LineGone(val name: String) : Message
    data class IsCharge(val name: String) : Message
    data class IsProduct(val name: String) : Message
    data class PersonGone(val person: Person) : Message
    data class Copied(val from: Person) : Message
    data object CopyRemoved : Message
    data object AllMarked : Message
    data object AllUnmarked : Message
    data object Duplicated : Message
    data class BillsGone(val count: Int) : Message
    data class Restored(val count: Int) : Message
    data class RecentGone(val name: String) : Message
    data object Rounded : Message
}

class Undo(val message: Message, val state: State)

/** Where to put the cursor when the screen appears. */
sealed interface Focus {
    data class Name(val id: Int) : Focus
    data class Amount(val id: Int) : Focus
    data object ReadTotal : Focus
    data object BillName : Focus
    data object NextPerson : Focus
}

/** Immutable, so undoing is going back to a previous one. */
data class State(
    val screen: Screen = Screen.Home,
    val overlay: Overlay? = null,
    val bills: List<Bill> = emptyList(),
    /** Deleted not long ago. Last ones first. */
    val trash: List<Bill> = emptyList(),
    val bill: Bill? = null,
    val recents: Recents = Recents(),
    val settings: Settings = Settings(),
    /** The open bill was already finished: going back leads to the home screen. */
    val opened: Boolean = false,
    /** This screen was opened from the home screen, to go on with an unfinished bill. */
    val resumed: Boolean = false,
    /** Search text, or null when not searching. */
    val query: String? = null,
    val selected: Set<Long>? = null,
    /** Person whose detail is open in the summary. */
    val expanded: Int? = null,
    /** Read, but waiting for an answer about the total. */
    val waiting: Receipt? = null,
    val waitingPhotos: List<String> = emptyList(),
    /** How people were before writing over their names, by id. */
    val renaming: Map<Int, Person> = emptyMap(),
    val focus: Focus? = null,
    val undo: Undo? = null,
)

/** Texts that end up inside a bill, in the language of the phone. Placeholders are `%s`. */
data class Words(
    val me: String, val person: String, val product: String, val discount: String, val service: String, val tax: String,
    val billFrom: String, val copyOf: String, val percent: String,
) {
    fun of(kind: ChargeKind) = when (kind) { ChargeKind.TAX -> tax; ChargeKind.SERVICE -> service; ChargeKind.DISCOUNT -> discount }
}
