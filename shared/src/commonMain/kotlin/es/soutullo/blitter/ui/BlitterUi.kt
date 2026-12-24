package es.soutullo.blitter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Density
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Words
import es.soutullo.blitter.res.*
import org.jetbrains.compose.resources.stringResource

/** The whole app. */
@Composable
fun BlitterUi(app: App, platform: Platform) {
    val words = Words(
        stringResource(Res.string.word_me), stringResource(Res.string.word_person), stringResource(Res.string.word_product), stringResource(Res.string.word_discount),
        stringResource(Res.string.word_service), stringResource(Res.string.word_tax), stringResource(Res.string.word_bill_from), stringResource(Res.string.word_copy_of), stringResource(Res.string.word_percent),
    )
    app.words = words
    val density = LocalDensity.current
    BlitterTheme(app.state.settings.theme, platform.reducedMotion()) {
        // Beyond this size amounts and names do not fit in the same line.
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.35f))) {
            // Before Android 9, whatever loses the focus gives it to the first thing that wants it. Without this, a text field.
            Box(Modifier.fillMaxSize().focusTarget().background(colors.paper)) {
                platform.OnBack(app.canGoBack) { app.back() }
                val focus = LocalFocusManager.current
                LaunchedEffect(app.state.screen::class) { if (app.state.focus == null) focus.clearFocus() }
                when (app.state.screen) {
                    Screen.Home -> HomeScreen(app, platform)
                    is Screen.Camera -> CameraScreen(app, platform)
                    is Screen.Review -> ReviewScreen(app, platform)
                    Screen.Names -> NamesScreen(app)
                    is Screen.Pick -> PickScreen(app)
                    is Screen.Rest -> RestScreen(app)
                    is Screen.Ad -> AdScreen(app, platform)
                    Screen.Summary -> SummaryScreen(app, platform)
                    Screen.AddPerson -> AddPersonScreen(app)
                    Screen.Settings -> SettingsScreen(app, platform)
                }
            }
        }
    }
}
