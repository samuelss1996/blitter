package es.soutullo.blitter.android.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import es.soutullo.blitter.app.Offer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/** The billing library, with functions that wait for the answer. It has to be used from the main thread. */
class GoogleBilling(context: Context, private val activity: () -> Activity?) : Billing {
    private val updated = Channel<PurchaseUpdate>(Channel.UNLIMITED)
    override val updates = updated.receiveAsFlow()

    private val client = BillingClient.newBuilder(context)
        .setListener { result, purchases -> updated.trySend(PurchaseUpdate(result.answer("purchase"), purchases.orEmpty().map { it.toPurchase() })) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()
    private var connection: CompletableDeferred<Boolean>? = null
    private var details = emptyMap<String, ProductDetails>()

    /** Only the first time: after that, the library connects again by itself with each request. */
    private suspend fun connect(): Boolean {
        connection?.let { if (!it.isCompleted || it.await()) return it.await() }
        val new = CompletableDeferred<Boolean>().also { connection = it }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) { new.complete(result.answer("connection") == Answer.DONE) }
            override fun onBillingServiceDisconnected() { new.complete(false) }
        })
        return new.await()
    }

    override suspend fun offers(): List<Offer>? {
        if (!connect()) return null
        val ids = Products.removingAds + Products.support
        val products = ids.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(ProductType.INAPP).build() }
        val answer = CompletableDeferred<List<ProductDetails>?>()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { result, found ->
            answer.complete(if (result.answer("products") == Answer.DONE) found.productDetailsList else null)
        }
        val found = answer.await() ?: return null
        details = found.associateBy { it.productId }
        return found.mapNotNull { product -> product.cheapest?.let { product to it } }
            .sortedWith(compareBy({ (_, price) -> price.priceAmountMicros }, { (product) -> ids.indexOf(product.productId) }))
            .map { (product, price) -> Offer(product.productId, shortName(product.name.ifBlank { product.title }), price.formattedPrice) }
    }

    override suspend fun purchases(): List<Purchase>? {
        if (!connect()) return null
        val answer = CompletableDeferred<List<Purchase>?>()
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()) { result, found ->
            answer.complete(if (result.answer("purchases") == Answer.DONE) found.map { it.toPurchase() } else null)
        }
        return answer.await()
    }

    override suspend fun open(product: String): Answer {
        // The window cannot wait for the connection. Any other request does, and leaves it ready.
        if (!client.isReady) purchases()
        val chosen = details[product] ?: return Answer.REFUSED
        val token = chosen.cheapest?.offerToken ?: return Answer.REFUSED
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(chosen).setOfferToken(token).build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build()
        return client.launchBillingFlow(activity() ?: return Answer.REFUSED, params).answer("window")
    }

    override suspend fun acknowledge(token: String): Answer {
        if (!connect()) return Answer.LATER
        val answer = CompletableDeferred<Answer>()
        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()) { answer.complete(it.answer("acknowledge")) }
        return answer.await()
    }

    /** If it is no longer owned, an earlier request consumed it and its answer was lost. */
    override suspend fun consume(token: String): Answer {
        if (!connect()) return Answer.LATER
        val answer = CompletableDeferred<Answer>()
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build()) { result, _ ->
            answer.complete(if (result.responseCode == BillingResponseCode.ITEM_NOT_OWNED) Answer.DONE else result.answer("consume"))
        }
        return answer.await()
    }

    private val ProductDetails.cheapest: ProductDetails.OneTimePurchaseOfferDetails?
        get() = oneTimePurchaseOfferDetailsList?.filter { it.offerToken != null }?.minByOrNull { it.priceAmountMicros }

    private fun com.android.billingclient.api.Purchase.toPurchase() = Purchase(
        purchaseToken, productsList.map { it.productId },
        paid = purchaseState == com.android.billingclient.api.Purchase.PurchaseState.PURCHASED, acknowledged = isAcknowledged,
    )

    private fun BillingResult.answer(request: String): Answer {
        val answer = when (responseCode) {
            BillingResponseCode.OK -> Answer.DONE
            BillingResponseCode.USER_CANCELED -> Answer.CANCELLED
            BillingResponseCode.ITEM_ALREADY_OWNED -> Answer.ALREADY_OWNED
            BillingResponseCode.SERVICE_DISCONNECTED, BillingResponseCode.SERVICE_UNAVAILABLE, BillingResponseCode.NETWORK_ERROR, BillingResponseCode.ERROR -> Answer.LATER
            else -> Answer.REFUSED
        }
        if (answer == Answer.LATER || answer == Answer.REFUSED) Log.w("Billing", "$request: $responseCode $debugMessage")
        return answer
    }
}

/** In Google Play they are called «Remove ads (a coffee)», and here only the coffee matters. */
internal fun shortName(name: String) = Regex("\\(([^)]+)\\)").find(name)?.groupValues?.get(1)?.trim() ?: name
