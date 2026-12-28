package es.soutullo.blitter

import es.soutullo.blitter.android.billing.Answer
import es.soutullo.blitter.android.billing.Billing
import es.soutullo.blitter.android.billing.Products
import es.soutullo.blitter.android.billing.Purchase
import es.soutullo.blitter.android.billing.PurchaseUpdate
import es.soutullo.blitter.android.billing.Purchases
import es.soutullo.blitter.android.billing.ShopNews
import es.soutullo.blitter.android.billing.shortName
import es.soutullo.blitter.app.Offer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private val NO_ADS = Products.removingAds.first()
private val SUPPORT = Products.support.first()

/** Google Play, with an account in [owned]. */
private class FakePlay : Billing {
    val channel = Channel<PurchaseUpdate>(Channel.UNLIMITED)
    override val updates = channel.receiveAsFlow()
    var offers: List<Offer>? = listOf(Offer(NO_ADS, "A coffee", "1 €"), Offer(SUPPORT, "A soda", "2 €"))
    var owned: List<Purchase>? = emptyList()
    var slowness = 0.seconds
    var opens = Answer.DONE
    /** What it answers to the next acknowledges and consumes. After them, done. */
    val answers = ArrayDeque<Answer>()
    val acknowledged = mutableListOf<String>()
    val consumed = mutableListOf<String>()

    override suspend fun offers() = offers
    override suspend fun purchases(): List<Purchase>? { val now = owned; delay(slowness); return now }
    override suspend fun open(product: String) = opens
    override suspend fun acknowledge(token: String): Answer { acknowledged += token; return answers.removeFirstOrNull() ?: Answer.DONE }
    override suspend fun consume(token: String): Answer {
        consumed += token
        return (answers.removeFirstOrNull() ?: Answer.DONE).also { if (it == Answer.DONE) owned = owned?.filter { it.token != token } }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PurchasesTest {
    private val play = FakePlay()
    private val news = mutableListOf<ShopNews>()
    private val remembered = mutableListOf<Boolean>()

    private fun bought(product: String, token: String = "t", paid: Boolean = true, acknowledged: Boolean = false) = Purchase(token, listOf(product), paid, acknowledged)
    private fun TestScope.shop(adsRemoved: Boolean = false) = Purchases(play, backgroundScope, adsRemoved, { remembered += it }, { news += it }).also { runCurrent() }
    private fun TestScope.look(shop: Purchases) { shop.refresh(); runCurrent() }
    private fun TestScope.buy(shop: Purchases, product: String) { shop.buy(Offer(product, "", "")); runCurrent() }
    private fun TestScope.told(answer: Answer, vararg purchases: Purchase) { play.channel.trySend(PurchaseUpdate(answer, purchases.toList())); runCurrent() }

    @Test fun removingTheAds() = runTest {
        val shop = shop()
        look(shop)
        assertEquals(listOf(NO_ADS), shop.offers.map { it.id })
        buy(shop, NO_ADS)
        assertEquals(emptyList(), news)
        told(Answer.DONE, bought(NO_ADS))
        assertTrue(shop.adsRemoved)
        assertEquals(listOf(true), remembered)
        assertEquals(listOf(ShopNews.ADS_REMOVED), news)
        assertEquals(listOf("t"), play.acknowledged)
        assertEquals(listOf(SUPPORT), shop.offers.map { it.id })
    }

    @Test fun boughtBeforeOrGivenBack() = runTest {
        val shop = shop()
        play.owned = listOf(bought(NO_ADS, acknowledged = true))
        look(shop)
        assertTrue(shop.adsRemoved)
        play.owned = null
        look(shop)
        assertTrue(shop.adsRemoved, "Without an answer nothing changes")
        play.owned = emptyList()
        look(shop)
        assertFalse(shop.adsRemoved)
        assertEquals(listOf(true, false), remembered)
        assertEquals(emptyList(), news)
        assertEquals(emptyList(), play.acknowledged)
    }

    @Test fun supportIsThankedOnceAndCanBeRepeated() = runTest {
        val shop = shop(adsRemoved = true)
        val first = bought(SUPPORT)
        play.owned = listOf(first)
        buy(shop, SUPPORT)
        told(Answer.DONE, first)
        play.owned = listOf(first)
        look(shop)
        assertEquals(listOf("t"), play.consumed)
        assertEquals(listOf(ShopNews.THANKS), news)
        told(Answer.DONE, bought(SUPPORT, "other"))
        assertEquals(listOf(ShopNews.THANKS, ShopNews.THANKS), news)
    }

    @Test fun supportPaidWithTheAppClosed() = runTest {
        val shop = shop()
        play.owned = listOf(bought(SUPPORT))
        look(shop)
        assertEquals(listOf(ShopNews.THANKS), news)
        assertFalse(shop.adsRemoved)
    }

    @Test fun pendingPayment() = runTest {
        val shop = shop()
        buy(shop, NO_ADS)
        play.owned = listOf(bought(NO_ADS, paid = false))
        told(Answer.DONE, bought(NO_ADS, paid = false))
        look(shop)
        assertFalse(shop.adsRemoved)
        assertEquals(emptyList(), play.acknowledged)
        assertEquals(listOf(ShopNews.PENDING), news)
        told(Answer.DONE, bought(NO_ADS))
        assertTrue(shop.adsRemoved)
        assertEquals(listOf(ShopNews.PENDING, ShopNews.ADS_REMOVED), news)
    }

    @Test fun cancelledOrFailed() = runTest {
        val shop = shop()
        buy(shop, NO_ADS)
        told(Answer.CANCELLED)
        assertEquals(emptyList(), news)
        buy(shop, NO_ADS)
        told(Answer.LATER)
        assertEquals(listOf(ShopNews.FAILED), news)
        play.opens = Answer.REFUSED
        buy(shop, NO_ADS)
        told(Answer.REFUSED)
        assertEquals(listOf(ShopNews.FAILED, ShopNews.FAILED), news, "Told twice, but it is the same purchase")
    }

    @Test fun chargedEvenIfItSaysItFailed() = runTest {
        val shop = shop()
        buy(shop, NO_ADS)
        play.owned = listOf(bought(NO_ADS))
        told(Answer.LATER)
        assertTrue(shop.adsRemoved)
        assertEquals(listOf(ShopNews.ADS_REMOVED), news)
        assertEquals(listOf("t"), play.acknowledged)
    }

    @Test fun supportThatWasNotConsumed() = runTest {
        val shop = shop(adsRemoved = true)
        play.owned = listOf(bought(NO_ADS, "ads", acknowledged = true), bought(SUPPORT))
        play.opens = Answer.ALREADY_OWNED
        buy(shop, SUPPORT)
        assertEquals(listOf("t"), play.consumed)
        assertEquals(listOf(ShopNews.THANKS), news)
        assertTrue(shop.adsRemoved)
    }

    @Test fun insistsWaitingMoreEachTime() = runTest {
        shop()
        play.answers += List(4) { Answer.LATER }
        told(Answer.DONE, bought(SUPPORT))
        assertEquals(1, play.consumed.size)
        advanceTimeBy(1.seconds); runCurrent()
        assertEquals(2, play.consumed.size)
        advanceTimeBy(1.seconds); runCurrent()
        assertEquals(2, play.consumed.size)
        advanceTimeBy(1.minutes)
        assertEquals(5, play.consumed.size)
        assertEquals(listOf(ShopNews.THANKS), news)
    }

    @Test fun insistsAtOnceWhenItLooksAgain() = runTest {
        val shop = shop()
        play.answers += Answer.LATER
        play.owned = listOf(bought(NO_ADS))
        look(shop)
        assertEquals(1, play.acknowledged.size)
        look(shop)
        assertEquals(2, play.acknowledged.size)
        look(shop)
        assertEquals(2, play.acknowledged.size)
    }

    @Test fun refusedIsTriedTheNextTime() = runTest {
        val shop = shop()
        play.answers += Answer.REFUSED
        play.owned = listOf(bought(NO_ADS))
        look(shop)
        advanceTimeBy(10.minutes)
        assertEquals(1, play.acknowledged.size)
        look(shop)
        assertEquals(2, play.acknowledged.size)
    }

    @Test fun anOldAnswerDoesNotUndoAPurchase() = runTest {
        val shop = shop()
        play.slowness = 5.seconds
        look(shop)
        told(Answer.DONE, bought(NO_ADS))
        advanceTimeBy(6.seconds)
        assertTrue(shop.adsRemoved)
        assertEquals(listOf(true), remembered)
    }

    @Test fun offersAreKeptWithoutAnAnswer() = runTest {
        val shop = shop()
        look(shop)
        play.offers = null
        look(shop)
        assertEquals(listOf(NO_ADS), shop.offers.map { it.id })
    }

    @Test fun nameOfAnOffer() {
        assertEquals("Un café", shortName("Quitar los anuncios (Un café)"))
        assertEquals("Un café", shortName("Un café"))
    }
}
