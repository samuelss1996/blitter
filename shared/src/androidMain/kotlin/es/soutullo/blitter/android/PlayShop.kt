package es.soutullo.blitter.android

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import es.soutullo.blitter.android.billing.BillingProductKind
import es.soutullo.blitter.android.billing.RemoveAdsBillingError
import es.soutullo.blitter.android.billing.RemoveAdsBillingManager
import es.soutullo.blitter.android.billing.RemoveAdsProductCatalog
import es.soutullo.blitter.android.billing.RemoveAdsProductOption
import es.soutullo.blitter.android.billing.RemoveAdsPurchaseStatus
import es.soutullo.blitter.app.Offer
import es.soutullo.blitter.app.Shop
import es.soutullo.blitter.res.Res
import es.soutullo.blitter.res.purchase_done
import es.soutullo.blitter.res.purchase_failed
import es.soutullo.blitter.res.support_done
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** Google Play purchases. Removing the ads is remembered with the same key as in version 2. */
class PlayShop(private val context: Context, private val preferences: SharedPreferences, private val activity: () -> Activity?) : Shop {
    override var adsRemoved by mutableStateOf(preferences.getBoolean(ADS_REMOVED, false))
        private set
    private var options by mutableStateOf(emptyList<RemoveAdsProductOption>())
    private var buying = false

    override val offers: List<Offer>
        get() = options.filter { it.kind == if (adsRemoved) BillingProductKind.SUPPORT else BillingProductKind.REMOVE_ADS }.map { Offer(it.productId, it.displayName, it.formattedPrice) }

    private val manager = RemoveAdsBillingManager(
        context, RemoveAdsProductCatalog.removeAdsProductIds, RemoveAdsProductCatalog.supportProductIds,
        object : RemoveAdsBillingManager.Listener {
            override fun onBillingReady(options: List<RemoveAdsProductOption>) { this@PlayShop.options = options }
            override fun onBillingUnavailable(error: RemoveAdsBillingError) { options = emptyList() }
            override fun onPurchaseCompleted(kind: BillingProductKind) {
                buying = false
                if (kind == BillingProductKind.REMOVE_ADS) { remember(true); say(Res.string.purchase_done) } else say(Res.string.support_done)
            }
            override fun onPurchaseRestored() { buying = false; remember(true) }
            override fun onPurchaseFailed(error: RemoveAdsBillingError) { if (buying) say(Res.string.purchase_failed); buying = false }
            override fun onPurchaseCancelled() { buying = false }
        },
    )

    /** Also finds out about refunds and purchases made on another phone. */
    override fun refresh() = manager.start { status ->
        when (status) {
            RemoveAdsPurchaseStatus.OWNED -> remember(true)
            RemoveAdsPurchaseStatus.NOT_OWNED -> remember(false)
            RemoveAdsPurchaseStatus.UNAVAILABLE -> {}
        }
    }

    override fun buy(offer: Offer) {
        val activity = activity() ?: return
        buying = true
        manager.launchPurchase(activity, offer.id)
    }

    private fun remember(removed: Boolean) {
        if (preferences.getBoolean(ADS_REMOVED, false) != removed) preferences.edit().putBoolean(ADS_REMOVED, removed).apply()
        adsRemoved = removed
    }

    private fun say(text: StringResource) {
        CoroutineScope(Dispatchers.Main).launch { Toast.makeText(context, getString(text), Toast.LENGTH_LONG).show() }
    }

    private companion object { const val ADS_REMOVED = "preference_ads_removed" }
}
