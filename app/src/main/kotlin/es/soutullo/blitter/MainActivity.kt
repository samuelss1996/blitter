package es.soutullo.blitter

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import es.soutullo.blitter.android.Blitter

class BlitterApplication : Application() {
    val blitter by lazy { Blitter(this, BuildConfig.VERSION_NAME, BuildConfig.AD_UNIT, BuildConfig.LOG_READINGS) }
}

class MainActivity : ComponentActivity() {
    private val blitter get() = (application as BlitterApplication).blitter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        blitter.show(this, savedInstanceState?.getLong(OPEN_BILL)?.takeIf { it != 0L })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        blitter.openBill?.let { outState.putLong(OPEN_BILL, it) }
    }

    private companion object { const val OPEN_BILL = "bill" }
}
