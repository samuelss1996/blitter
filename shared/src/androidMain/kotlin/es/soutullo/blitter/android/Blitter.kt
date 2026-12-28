package es.soutullo.blitter.android

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Theme
import es.soutullo.blitter.data.Known
import es.soutullo.blitter.data.OldDatabase
import es.soutullo.blitter.data.Recents
import es.soutullo.blitter.data.Store
import es.soutullo.blitter.res.Res
import es.soutullo.blitter.res.word_me
import es.soutullo.blitter.res.word_tax
import es.soutullo.blitter.ui.BlitterUi
import es.soutullo.blitter.ui.Dark
import es.soutullo.blitter.ui.Light
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

/** Behind the buttons of the system, only where Android cannot do it by itself. */
private val LIGHT_BUTTONS = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
private val DARK_BUTTONS = Color.argb(0x80, 0x1B, 0x1B, 0x1B)

/** The app and its data. There is one for the whole process, so turning the phone does not lose anything. */
class Blitter(private val context: Context, version: String, adUnit: String, logReadings: Boolean) {
    private val platform = AndroidPlatform(context, version, adUnit, logReadings)
    private val disk = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var store: Store
    private var started = false
    private val loaded = Job()
    private var ready by mutableStateOf(false)
    private var whiteBars = false

    private val app = App(
        clock = platform::now, moneyOf = platform::money, localMoneyOf = { platform.localMoney }, dateText = platform::shortDate, adsRemoved = { platform.shop.adsRemoved },
        saver = { bills, deleted, recents ->
            scope.launch(disk) { runCatching { store.save(bills, deleted, recents) }.onFailure { Log.e(TAG, "Could not save", it) } }
        },
        saveSettings = platform::saveSettings,
        askForReview = platform::askForReview,
        erased = { scope.launch(disk) { context.deleteDatabase(OLD_BILLS); platform.photos.deleteAll() } },
    )

    private fun start(openBill: Long?) {
        if (started) return
        started = true
        scope.launch {
            val me = getString(Res.string.word_me)
            val (bills, recents) = withContext(disk) {
                store = Store(AndroidSQLiteDriver().open(context.getDatabasePath("blitter.db").apply { parentFile?.mkdirs() }.path))
                if (!store.imported) importOld(me)
                store.bills() to store.recents()
            }
            app.load(bills, recents, platform.loadSettings(), openBill)
            ready = true
            loaded.complete()
            withContext(disk) { platform.photos.deleteAllBut(bills.flatMapTo(mutableSetOf()) { it.photos }) }
        }
    }

    /** The old file stays as it was, in case something goes wrong, until everything is erased. */
    private fun importOld(me: String) {
        val file = context.getDatabasePath(OLD_BILLS)
        var old: SQLiteConnection? = null
        try {
            if (file.exists()) old = AndroidSQLiteDriver().open(file.path)
            val data = old?.let { OldDatabase(it, platform.localMoney, me) }
            val recents = data?.recents() ?: Recents()
            store.import(data?.bills().orEmpty(), if (Known.ME in recents.all) recents else recents.copy(all = listOf(Known.ME) + recents.all))
        } catch (e: Exception) {
            Log.e(TAG, "Could not read the old bills", e)
        } finally {
            old?.close()
        }
    }

    fun show(activity: ComponentActivity, openBill: Long?) {
        platform.activity = activity
        start(openBill)
        activity.drawBehindBars()
        activity.setContent {
            val theme = app.state.settings.theme
            val dark = theme == Theme.DARK || theme == Theme.SYSTEM && isSystemInDarkTheme()
            val white = dark || platform.whiteBars
            LaunchedEffect(white) { whiteBars = white; activity.drawBehindBars() }
            if (ready) BlitterUi(app, platform)
            else Box(Modifier.fillMaxSize().background(if (dark) Dark.desk else Light.desk))
        }
    }

    /** The activity keeps the styles of the first call and sets them again when the phone turns, so they have to look at [whiteBars]. */
    private fun ComponentActivity.drawBehindBars() =
        enableEdgeToEdge(SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { whiteBars }, SystemBarStyle.auto(LIGHT_BUTTONS, DARK_BUTTONS) { whiteBars })

    /** Something may have been bought, paid or given back while the app was not in front. */
    fun comeToFront() {
        scope.launch { loaded.join(); platform.shop.refresh() }
    }

    /** Another app shares the photo of a receipt. */
    fun receive(photo: Uri) {
        scope.launch {
            loaded.join()
            app.photoComing()
            app.photoGiven(platform.camera.open(photo))
        }
    }

    val openBill get() = app.state.bill?.id

    private companion object { const val TAG = "Blitter"; const val OLD_BILLS = "Bills.db" }
}
