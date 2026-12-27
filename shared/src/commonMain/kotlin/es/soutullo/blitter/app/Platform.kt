package es.soutullo.blitter.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import es.soutullo.blitter.model.Money
import es.soutullo.blitter.receipt.Page
import es.soutullo.blitter.receipt.Scan

/** What each system does in its own way. */
interface Platform {
    val version: String
    val localMoney: Money
    fun money(code: String): Money

    /** The ones in use today, by name in the language of the phone. */
    fun currencies(): List<Currency>
    fun now(): Long

    /** "24/12/2026", as written in the country of the phone. */
    fun shortDate(date: Long): String

    /** "22 Dec", with the year if it is not the current one. */
    fun dayAndMonth(date: Long): String
    fun time(date: Long): String
    fun isToday(date: Long): Boolean

    fun loadSettings(): Settings
    fun saveSettings(settings: Settings)

    suspend fun share(image: ImageBitmap, title: String)
    /** False if there is no mail app. */
    fun writeToDeveloper(): Boolean
    val developerMail: String
    fun copy(text: String)
    fun openPrivacyPolicy()
    val hasPrivacyPolicy: Boolean

    val photos: Photos
    val camera: CameraDevice
    val shop: Shop

    /** The space for the ad, 300 × 250. Empty if there is nothing to show. */
    @Composable fun Ad(modifier: Modifier)

    /**
     * Going back with the button or the gesture of the system. While the finger moves, [onMove] gets how far it is, from
     * 0 to 1, and whether it came from the right edge. In the end, either [action] or [onCancel].
     */
    @Composable fun OnBack(enabled: Boolean, onMove: (Float, Boolean) -> Unit, onCancel: () -> Unit, action: () -> Unit)

    /** Going back while the keyboard is open, before it closes by itself. Only where Android allows it. */
    @Composable fun OnBackWriting(action: () -> Unit)

    /** Whether the keyboard is open or opening. False as soon as it starts to close. */
    @Composable fun keyboardStays(): Boolean

    /** The same, but only if it takes room from the page. */
    @Composable fun keyboardTakesRoom(): Boolean

    /** While it is on the screen, the clock, the battery and the buttons of the system are white. */
    @Composable fun WhiteBars()

    val canVibrate: Boolean
    /** False if this is not one of the vibrations of the app. */
    fun vibrate(type: HapticFeedbackType): Boolean

    /** Whether the system asks for fewer animations. */
    @Composable fun reducedMotion(): Boolean
}

class Currency(val code: String, val name: String, val symbol: String)

/** A photo already saved, with what was read in it. */
class Photo(val name: String, val page: Page)

interface Photos {
    /** Null if it is not there any more. */
    suspend fun load(name: String): ImageBitmap?
    fun deleteAllBut(names: Set<String>)
}

interface CameraDevice {
    /**
     * Shows what the camera sees and reads it all the time. [onRead] gets what was read, or null if the reader does not
     * work, and says what to do with that image. A change in [shots] takes a sharper one.
     */
    @Composable fun Preview(modifier: Modifier, torch: Boolean, shots: Int, onRead: (Page?) -> Scan, onPhoto: (Photo?) -> Unit)

    @Composable fun permission(ask: Boolean): Permission

    /** Returns what opens the gallery. */
    @Composable fun gallery(onPhoto: (Photo?) -> Unit, onStart: () -> Unit): () -> Unit
}

class Permission(val granted: Boolean, val ask: () -> Unit)

class Offer(val id: String, val name: String, val price: String)

interface Shop {
    /** Read inside a composition: it changes when a purchase finishes. */
    val adsRemoved: Boolean
    val offers: List<Offer>
    fun refresh()
    fun buy(offer: Offer)
}
