package es.soutullo.blitter.android

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import es.soutullo.blitter.android.billing.GoogleBilling
import es.soutullo.blitter.android.billing.Purchases
import es.soutullo.blitter.android.billing.ShopNews
import es.soutullo.blitter.app.Shop
import es.soutullo.blitter.res.Res
import es.soutullo.blitter.res.purchase_done
import es.soutullo.blitter.res.purchase_failed
import es.soutullo.blitter.res.purchase_pending
import es.soutullo.blitter.res.support_done
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

/** The same key as in version 2. */
private const val ADS_REMOVED = "preference_ads_removed"

/** Google Play purchases. What was bought is remembered, so it also counts without a connection. */
fun playShop(context: Context, preferences: SharedPreferences, activity: () -> Activity?): Shop {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    return Purchases(
        GoogleBilling(context, activity), scope, preferences.getBoolean(ADS_REMOVED, false),
        remember = { preferences.edit().putBoolean(ADS_REMOVED, it).apply() },
        tell = { news ->
            val text = when (news) {
                ShopNews.ADS_REMOVED -> Res.string.purchase_done
                ShopNews.THANKS -> Res.string.support_done
                ShopNews.PENDING -> Res.string.purchase_pending
                ShopNews.FAILED -> Res.string.purchase_failed
            }
            scope.launch { Toast.makeText(context, getString(text), Toast.LENGTH_LONG).show() }
        },
    )
}
