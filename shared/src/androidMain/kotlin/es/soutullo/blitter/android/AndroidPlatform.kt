package es.soutullo.blitter.android

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.icu.util.Currency as IcuCurrency
import android.icu.util.ULocale
import android.net.Uri
import android.os.Build
import android.provider.Settings.Global
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.Log
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.content.FileProvider
import com.google.android.play.core.review.ReviewManagerFactory
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.CameraStyle
import es.soutullo.blitter.app.Settings
import es.soutullo.blitter.app.Theme
import es.soutullo.blitter.model.Money
import es.soutullo.blitter.model.foreignSymbol
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.text.Collator
import java.text.DecimalFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Currency
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException

class AndroidPlatform(private val context: Context, override val version: String, private val adUnit: String, logReadings: Boolean) : Platform {
    private var currentActivity = WeakReference<Activity>(null)
    var activity: Activity?
        get() = currentActivity.get()
        set(value) { currentActivity = WeakReference(value) }

    private val preferences = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)

    override val photos = PhotoFiles(context)
    override val camera = AndroidCamera(photos, TextReader(), if (logReadings) ReadingLog(context) else null)
    override val shop = PlayShop(context, preferences) { activity }

    // Money and dates

    override val localMoney get() = moneyOf(null)
    override fun money(code: String) = moneyOf(code)

    private fun moneyOf(code: String?): Money {
        val locale = Locale.getDefault(Locale.Category.FORMAT)
        val format = NumberFormat.getCurrencyInstance(locale) as DecimalFormat
        val currency = code?.let { runCatching { Currency.getInstance(it) }.getOrNull() }
            // A language without a country has no currency.
            ?: runCatching { Currency.getInstance(locale) }.getOrNull() ?: Currency.getInstance("USD")
        val pattern = format.toPattern().substringBefore(';')
        val sign = pattern.indexOf('¤')
        val number = pattern.indexOfFirst { it == '#' || it == '0' }
        val decimal = if (format.decimalFormatSymbols.monetaryDecimalSeparator == ',') ',' else '.'
        val group = format.decimalFormatSymbols.groupingSeparator.takeIf { it != decimal } ?: if (decimal == ',') '.' else ','
        val symbol = symbolOf(currency, locale)
        val first = sign in 0 until number
        // "CHF 12", also where it is "$12".
        val spaced = pattern.any { it.isWhitespace() || it == '\u00a0' } || first && symbol.last().isLetter()
        return Money(currency.currencyCode, symbol, currency.defaultFractionDigits.coerceIn(0, 3), decimal, group, first, spaced)
    }

    /** Its short symbol, unless the one of the phone is written the same. */
    private fun symbolOf(currency: Currency, locale: Locale): String {
        val symbol = currency.getSymbol(locale)
        val local = runCatching { Currency.getInstance(locale) }.getOrNull()
        if (currency == local) return symbol
        return foreignSymbol(currency.currencyCode, symbol, shortSymbol(currency, locale), local?.let { setOf(it.getSymbol(locale), shortSymbol(it, locale)) }.orEmpty())
    }

    /** "$" for all the dollars. */
    private fun shortSymbol(currency: Currency, locale: Locale): String {
        val symbol = currency.getSymbol(locale)
        val code = currency.currencyCode
        val short = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            IcuCurrency.getInstance(code).getName(ULocale.forLocale(locale), IcuCurrency.NARROW_SYMBOL_NAME, null)
        } else {
            // As its own country writes it. The code of a currency starts with the one of the country.
            IcuCurrency.getInstance(code).getSymbol(ULocale.addLikelySubtags(ULocale("und_" + code.take(2))))
                .takeIf { it.any { c -> c.category == CharCategory.CURRENCY_SYMBOL } } ?: symbol
        }
        // Letters that are written from right to left would change the order of the amount.
        return short.takeIf { it.isNotBlank() && it.none { c -> c.directionality in RIGHT_TO_LEFT } } ?: symbol
    }

    override fun currencies(): List<es.soutullo.blitter.app.Currency> {
        val locale = Locale.getDefault(Locale.Category.FORMAT)
        val today = Date()
        val codes = Locale.getISOCountries().flatMapTo(mutableSetOf()) { IcuCurrency.getAvailableCurrencyCodes(ULocale("", it), today).orEmpty().asList() } + localMoney.code
        return codes.mapNotNull { code -> runCatching { Currency.getInstance(code) }.getOrNull() }.map { c ->
            es.soutullo.blitter.app.Currency(c.currencyCode, c.getDisplayName(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }, symbolOf(c, locale))
        }.sortedWith(compareBy(Collator.getInstance()) { it.name })
    }

    override fun now() = System.currentTimeMillis()
    override fun shortDate(date: Long): String = DateFormat.getDateFormat(context).format(Date(date)).let { short ->
        // Some countries write the year with two digits, which looks like a price in the name of a bill.
        runCatching { SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "ddMMyyyy"), Locale.getDefault()).format(Date(date)) }.getOrDefault(short)
    }

    override fun dayAndMonth(date: Long): String {
        val year = { d: Long -> Calendar.getInstance().apply { timeInMillis = d }.get(Calendar.YEAR) }
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), if (year(date) == year(now())) "dMMM" else "dMMMyyyy")
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(date))
    }

    override fun time(date: Long): String = DateFormat.getTimeFormat(context).format(Date(date))
    override fun isToday(date: Long) = DateUtils.isToday(date)

    // Settings

    override fun loadSettings(): Settings {
        val tip = if (preferences.contains(TIP)) preferences.getInt(TIP, 0)
        // Versions 1 and 2 kept a whole percentage.
        else runCatching { preferences.getInt(OLD_TIP, 0) * 100 }.getOrDefault(0)
        return Settings(tip, Theme.entries.firstOrNull { it.name == preferences.getString(THEME, null) } ?: Theme.SYSTEM, preferences.getString(CURRENCY, null), preferences.getInt(FINISHED, 0), preferences.getBoolean(VIBRATION, true),
            CameraStyle.entries.firstOrNull { it.name == preferences.getString(CAMERA, null) } ?: CameraStyle.MISSING)
    }

    override fun saveSettings(settings: Settings) = preferences.edit().putInt(TIP, settings.defaultTip).putString(THEME, settings.theme.name).putString(CURRENCY, settings.currency).putInt(FINISHED, settings.finished)
        .putBoolean(VIBRATION, settings.vibration).putString(CAMERA, settings.cameraStyle.name).apply()

    // Other apps

    override fun share(image: ImageBitmap, title: String) {
        val uri = try { saved(image, title) } catch (e: IOException) { Log.e("Blitter", "Could not save the image", e); return }
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newUri(context.contentResolver, title, uri)
        start(Intent.createChooser(send, null))
    }

    private fun saved(image: ImageBitmap, title: String): Uri {
        val folder = File(context.cacheDir, "images").apply { mkdirs() }
        folder.listFiles()?.filter { it.lastModified() < now() - DateUtils.DAY_IN_MILLIS }?.forEach { it.delete() }
        val name = title.replace(Regex("""[\\/:*?"<>|\s]+"""), " ").trim().take(40).ifEmpty { "Blitter" }
        val file = File(folder, "$name.png")
        file.outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    override val developerMail = DEVELOPER
    override fun writeToDeveloper(): Boolean {
        val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$DEVELOPER?subject=" + Uri.encode("Blitter $version")))
        // Android itself may answer, only to say that there is nothing.
        val someone = context.packageManager.resolveActivity(mail, 0)?.activityInfo?.packageName
        return someone != null && someone != NO_APP && start(mail)
    }

    override fun copy(text: String) = context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(text, text))
    override val hasPrivacyPolicy = PRIVACY.isNotEmpty()
    override fun openPrivacyPolicy() { start(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY))) }

    private fun start(intent: Intent) = try {
        (activity ?: context).startActivity(if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else intent)
        true
    } catch (_: ActivityNotFoundException) { false }

    /** Google Play decides whether to show it. */
    fun askForReview() {
        val now = activity ?: return
        val reviews = ReviewManagerFactory.create(now)
        reviews.requestReviewFlow().addOnSuccessListener { if (!now.isFinishing) reviews.launchReviewFlow(now, it) }
            .addOnFailureListener { Log.w("Blitter", "Could not ask for a review", it) }
    }

    // Compose

    @Composable override fun Ad(modifier: Modifier) = AdBox(adUnit, modifier)
    /** Only Android 14 and later say how the gesture goes. */
    @Composable override fun OnBack(enabled: Boolean, onMove: (Float, Boolean) -> Unit, onCancel: () -> Unit, action: () -> Unit) = PredictiveBackHandler(enabled) { moves ->
        try {
            moves.collect { onMove(it.progress, it.swipeEdge == BackEventCompat.EDGE_RIGHT) }
        } catch (e: CancellationException) {
            onCancel()
            throw e
        }
        action()
    }
    private val vibrations = Vibrations(context)
    override val canVibrate get() = vibrations.possible
    override fun vibrate(type: HapticFeedbackType) = vibrations.play(type)
    var whiteBars by mutableStateOf(false)
        private set
    /** Otherwise the keyboard takes the gesture for itself, and the text would keep the cursor until it is closed. */
    @Composable override fun OnBackWriting(action: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val view = LocalView.current
        val now by rememberUpdatedState(action)
        DisposableEffect(view) {
            val back = OnBackInvokedCallback { now() }
            val system = view.findOnBackInvokedDispatcher()
            system?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back)
            onDispose { system?.unregisterOnBackInvokedCallback(back) }
        }
    }
    @OptIn(ExperimentalLayoutApi::class)
    @Composable override fun keyboardTakesRoom() = WindowInsets.imeAnimationTarget.getBottom(LocalDensity.current) > 0
    // With a real keyboard, the one of the phone may be only a small bar that takes no height.
    @OptIn(ExperimentalLayoutApi::class)
    @Composable override fun keyboardStays() = keyboardTakesRoom() || WindowInsets.ime.getBottom(LocalDensity.current) == 0 && WindowInsets.isImeVisible
    @Composable override fun WhiteBars() = DisposableEffect(Unit) { whiteBars = true; onDispose { whiteBars = false } }
    @Composable override fun reducedMotion(): Boolean {
        val resolver = LocalContext.current.contentResolver
        return remember { Global.getFloat(resolver, Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    }

    private companion object {
        const val TIP = "default_tip"
        const val OLD_TIP = "preference_default_tip_percent"
        const val THEME = "theme"
        const val CURRENCY = "currency"
        const val FINISHED = "finished_bills"
        const val VIBRATION = "vibration"
        const val CAMERA = "camera_style"
        const val NO_APP = "com.android.fallback"
        val RIGHT_TO_LEFT = setOf(CharDirectionality.RIGHT_TO_LEFT, CharDirectionality.RIGHT_TO_LEFT_ARABIC)
        const val DEVELOPER = "samuelsoutullosobral@gmail.com"
        const val PRIVACY = "https://samuelss1996.github.io/assets/html/blitter/privacy-policy-updated.html"
    }
}
