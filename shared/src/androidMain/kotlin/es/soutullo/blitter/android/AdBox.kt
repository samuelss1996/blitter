package es.soutullo.blitter.android

import android.util.Log
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds

/** An ad of 300 × 250. If there is none, the space stays empty. */
@Composable
fun AdBox(unit: String, modifier: Modifier) = AndroidView(
    factory = { context ->
        MobileAds.initialize(context)
        AdView(context).apply {
            setAdSize(AdSize.MEDIUM_RECTANGLE)
            adUnitId = unit
            visibility = View.INVISIBLE
            adListener = object : AdListener() {
                override fun onAdLoaded() { visibility = View.VISIBLE }
                override fun onAdFailedToLoad(error: LoadAdError) { Log.w("BlitterAds", "No ad: ${error.message}") }
            }
            loadAd(AdRequest.Builder().build())
        }
    },
    modifier = modifier,
    onRelease = { it.destroy() },
)
