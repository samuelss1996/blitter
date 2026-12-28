package es.soutullo.blitter

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import es.soutullo.blitter.android.Blitter

class BlitterApplication : Application() {
    val blitter by lazy { Blitter(this, BuildConfig.VERSION_NAME, BuildConfig.AD_UNIT, BuildConfig.LOG_READINGS) }
}

class MainActivity : ComponentActivity() {
    private val blitter get() = (application as BlitterApplication).blitter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        blitter.show(this, savedInstanceState?.getLong(OPEN_BILL)?.takeIf { it != 0L })
        // When it is created again, the photo was already received.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) receive(intent)
    }

    override fun onStart() {
        super.onStart()
        blitter.comeToFront()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(blitter::receive)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        blitter.openBill?.let { outState.putLong(OPEN_BILL, it) }
    }

    private companion object { const val OPEN_BILL = "bill" }
}
