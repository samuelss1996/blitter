package es.soutullo.blitter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Words
import es.soutullo.blitter.res.*
import org.jetbrains.compose.resources.stringResource

/** The whole app. */
@Composable
fun BlitterUi(app: App, platform: Platform) {
    app.words = Words(
        stringResource(Res.string.word_me), stringResource(Res.string.word_person), stringResource(Res.string.word_product), stringResource(Res.string.word_discount),
        stringResource(Res.string.word_service), stringResource(Res.string.word_tax), stringResource(Res.string.word_bill_from), stringResource(Res.string.word_copy_of), stringResource(Res.string.word_percent),
    )
    CompositionLocalProvider(LocalHapticFeedback provides rememberFeel(app, platform), LocalWriting provides remember { Writing() }) { Screens(app, platform) }
}

/** The vibrations, unless the user does not want them. */
@Composable
private fun rememberFeel(app: App, platform: Platform): HapticFeedback {
    val usual = LocalHapticFeedback.current
    return remember(app, platform, usual) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (app.state.settings.vibration && !platform.vibrate(hapticFeedbackType)) usual.performHapticFeedback(hapticFeedbackType)
            }
        }
    }
}

@Composable
private fun Screens(app: App, platform: Platform) {
    BlitterTheme(app.state.settings.theme, platform.reducedMotion()) {
        // Before Android 9, whatever loses the focus gives it to the first thing that wants it. Without this, a text field.
        val focus = LocalFocusManager.current
        val writing = LocalWriting.current
        // As a key, back would leave the text by itself and then also the page.
        val back = Modifier.onPreviewKeyEvent { (it.key == Key.Back && writing.now).also { ours -> if (ours && it.type == KeyEventType.KeyUp) focus.clearFocus() } }
        Box(back.fillMaxSize().focusTarget().background(colors.paper)) {
            WritingEndsWithKeyboard(platform)
            if (writing.now) platform.OnBackWriting { focus.clearFocus() }
            LaunchedEffect(app.state.screen::class) { if (app.state.focus == null) focus.clearFocus() }
            Pages(app, platform) { shown ->
                when (shown.state.screen) {
                    Screen.Home -> HomeScreen(shown, platform)
                    is Screen.Camera -> CameraScreen(shown, platform)
                    is Screen.Review -> ReviewScreen(shown, platform)
                    Screen.Names -> NamesScreen(shown, platform)
                    is Screen.Pick -> PickScreen(shown)
                    is Screen.Rest -> RestScreen(shown)
                    is Screen.Ad -> AdScreen(shown, platform)
                    Screen.Summary -> SummaryScreen(shown, platform)
                    Screen.AddPerson -> AddPersonScreen(shown)
                    Screen.Settings -> SettingsScreen(shown, platform)
                    Screen.Trash -> TrashScreen(shown, platform)
                    is Screen.Currency -> CurrencyScreen(shown, platform)
                }
            }
        }
    }
}
