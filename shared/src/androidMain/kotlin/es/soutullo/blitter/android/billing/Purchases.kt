package es.soutullo.blitter.android.billing

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import es.soutullo.blitter.app.Offer
import es.soutullo.blitter.app.Shop
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How a request to the shop ended. After [LATER] the same request can work in a while. */
enum class Answer { DONE, CANCELLED, ALREADY_OWNED, LATER, REFUSED }

/** If it is not [paid], the payment is pending: in cash, for example, or waiting for a parent. */
class Purchase(val token: String, val products: List<String>, val paid: Boolean, val acknowledged: Boolean)

class PurchaseUpdate(val answer: Answer, val purchases: List<Purchase>)

/** What is asked to Google Play. */
interface Billing {
    /** How each purchase ends, and the payments that were pending. */
    val updates: Flow<PurchaseUpdate>
    /** From the cheapest, or null if it did not answer. */
    suspend fun offers(): List<Offer>?
    /** What the account owns now, or null if it did not answer. */
    suspend fun purchases(): List<Purchase>?
    /** Opens the window of Google Play. If it is [Answer.DONE], the end of the purchase comes in [updates]. */
    suspend fun open(product: String): Answer
    suspend fun acknowledge(token: String): Answer
    suspend fun consume(token: String): Answer
}

enum class ShopNews { ADS_REMOVED, THANKS, PENDING, FAILED }

/** What to do with what Google Play answers. Everything happens in the thread of [scope]. */
class Purchases(
    private val billing: Billing, private val scope: CoroutineScope, adsRemoved: Boolean,
    private val remember: (adsRemoved: Boolean) -> Unit, private val tell: (ShopNews) -> Unit,
) : Shop {
    override var adsRemoved by mutableStateOf(adsRemoved)
        private set
    private var all by mutableStateOf(emptyList<Offer>())
    override val offers get() = all.filter { it.id in if (adsRemoved) Products.support else Products.removingAds }

    private var buying: String? = null
    /** Goes up with each piece of news, so an answer that comes late does not undo a newer one. */
    private var latest = 0
    /** Tokens being acknowledged or consumed, or already done. */
    private val closed = mutableSetOf<String>()
    private val tryNow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init { scope.launch { billing.updates.collect(::updated) } }

    /** Also finds out about refunds, pending payments that ended and purchases made on another phone. */
    override fun refresh() {
        scope.launch { billing.offers()?.let { all = it } }
        scope.launch { check() }
    }

    override fun buy(offer: Offer) {
        buying = offer.id
        scope.launch {
            val answer = billing.open(offer.id)
            if (answer != Answer.DONE) updated(PurchaseUpdate(answer, emptyList()))
        }
    }

    /** A purchase that could not be opened may be told twice: only the first one counts. */
    private fun updated(update: PurchaseUpdate) {
        val wanted = buying
        buying = null
        when (update.answer) {
            Answer.CANCELLED -> {}
            Answer.DONE -> {
                latest++
                if (update.purchases.any { it.paid && it.removesAds }) own(true)
                close(update.purchases)
                tellAbout(update.purchases)
            }
            // Google Play may have charged it even so, or it was bought before.
            else -> if (wanted != null) scope.launch {
                val bought = check().orEmpty().filter { wanted in it.products }
                if (bought.isEmpty()) tell(ShopNews.FAILED) else tellAbout(bought)
            }
        }
    }

    private suspend fun check(): List<Purchase>? {
        val mine = ++latest
        val purchases = billing.purchases() ?: return null
        if (mine == latest) own(purchases.any { it.paid && it.removesAds })
        close(purchases)
        return purchases
    }

    private fun own(removed: Boolean) {
        if (adsRemoved == removed) return
        adsRemoved = removed
        remember(removed)
    }

    /** The thanks for the support come when it is consumed. */
    private fun tellAbout(purchases: List<Purchase>) {
        if (purchases.any { it.paid && it.removesAds }) tell(ShopNews.ADS_REMOVED) else if (purchases.any { !it.paid }) tell(ShopNews.PENDING)
    }

    /** Google Play gives the money back for what nobody acknowledges or consumes in three days. */
    private fun close(purchases: List<Purchase>) {
        for (purchase in purchases) if (purchase.paid) {
            if (purchase.removesAds) { if (!purchase.acknowledged) insist(purchase.token) { billing.acknowledge(purchase.token) } }
            else if (purchase.products.any { it in Products.support }) insist(purchase.token, { tell(ShopNews.THANKS) }) { billing.consume(purchase.token) }
        }
        tryNow.tryEmit(Unit)
    }

    /** Waits twice as long each time, as Google asks, or until the purchases are looked at again. */
    private fun insist(token: String, done: () -> Unit = {}, request: suspend () -> Answer) {
        if (!closed.add(token)) return
        scope.launch {
            var wait = 1.seconds
            var answer = request()
            while (answer == Answer.LATER) {
                withTimeoutOrNull(wait) { tryNow.first() }
                wait *= 2
                answer = request()
            }
            if (answer == Answer.DONE) done() else closed -= token
        }
    }

    private val Purchase.removesAds get() = products.any { it in Products.removingAds }
}
