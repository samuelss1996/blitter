package es.soutullo.blitter.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.State
import kotlin.reflect.KClass

private const val MOVE = 320
private const val APPEAR = 220
private val Ease = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** Each different page. Going to one with more [depth] is going forward. */
private data class Place(val type: KClass<out Screen>, val depth: Int)

private val Screen.place get() = Place(this::class, when (this) {
    Screen.Home -> 0
    Screen.Settings, is Screen.Camera -> 1
    is Screen.Review -> if (amending) 1_003 else 2
    Screen.Names -> 3
    is Screen.Pick -> if (amending) 1_004 else 4 + index
    is Screen.Rest -> if (fromBill) 1_003 else 1_000
    is Screen.Ad -> 1_001
    Screen.Summary -> 1_002
    Screen.AddPerson -> 1_003
    is Screen.Currency -> 1_005
})

/** Remembers how something was the last time it could be used. */
private class Last { var state: State? = null }

/** The app while [on]. After that, how it was, so what is leaving does not change or answer. */
@Composable
private fun App.whileOn(on: Boolean): App {
    val last = remember { Last() }
    if (on) { last.state = state; return this }
    return remember(last.state) { stillAt(last.state ?: state) }
}

/** The page of the open screen. A new one comes in over the one before, and leaves the same way. */
@Composable
fun Pages(app: App, page: @Composable (App) -> Unit) {
    val still = LocalStill.current
    val place = app.state.screen.place
    AnimatedContent(place, Modifier.fillMaxSize(), transitionSpec = {
        val forward = targetState.depth >= initialState.depth
        val time = tween<IntOffset>(MOVE, easing = Ease)
        val change = if (still) EnterTransition.None togetherWith ExitTransition.None
        else if (forward) slideIntoContainer(SlideDirection.Start, time) togetherWith slideOutOfContainer(SlideDirection.Start, time) { it / 4 }
        else slideIntoContainer(SlideDirection.End, time) { it / 4 } togetherWith slideOutOfContainer(SlideDirection.End, time)
        change.apply { targetContentZIndex = targetState.depth.toFloat() }.using(null)
    }) { Box(Modifier.shadowBeside()) { page(app.whileOn(it == place)) } }
}

/** Two white pages need something between them. It is out of the screen when nothing moves. */
private fun Modifier.shadowBeside() = drawBehind {
    val width = 14.dp.toPx()
    val dark = Color.Black.copy(alpha = 0.16f)
    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, dark), -width, 0f), Offset(-width, 0f), Size(width, size.height))
    drawRect(Brush.horizontalGradient(listOf(dark, Color.Transparent), size.width, size.width + width), Offset(size.width, 0f), Size(width, size.height))
}

/** From 0 to 1 while what is on top of a page appears. */
val LocalShown = compositionLocalOf<() -> Float> { { 1f } }

/** What is on top of a page. It also leaves little by little. */
@Composable
fun BoxScope.OnTop(app: App, content: @Composable BoxScope.(App, Overlay) -> Unit) {
    val on = app.state.overlay != null
    val still = LocalStill.current
    val shown = remember { Animatable(0f) }
    LaunchedEffect(on) { val end = if (on) 1f else 0f; if (still) shown.snapTo(end) else shown.animateTo(end, tween(APPEAR, easing = Ease)) }
    val visible by remember { derivedStateOf { shown.value > 0f } }
    val seen = app.whileOn(on)
    val overlay = seen.state.overlay
    if (overlay != null && (on || visible)) CompositionLocalProvider(LocalShown provides { shown.value }) { content(seen, overlay) }
}
