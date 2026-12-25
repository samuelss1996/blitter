package es.soutullo.blitter.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Sight
import es.soutullo.blitter.app.State
import kotlinx.coroutines.launch
import kotlin.reflect.KClass

private const val MOVE = 320
const val APPEAR = 220
/** What a ticket needs to disappear. */
const val LEAVE = 260
/** What is left when the finger leaves. */
private const val END = 200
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
    Screen.Trash -> 2
})

/** Remembers how something was the last time it could be used. */
private class Last(var state: State) { var still: App? = null }

/** The app while [on]. If not, how it was, or how it [will] be, so what is leaving or may come does not change or answer. */
@Composable
private fun App.whileOn(on: Boolean, will: State? = null): App {
    val last = remember { Last(state) }
    if (on) return also { last.state = state; last.still = null }
    if (will != null && will !== last.state) {
        last.state = will
        // The camera has not read anything yet.
        last.still = stillAt(will, Sight.NOTHING)
    }
    return last.still ?: stillAt(last.state).also { last.still = it }
}

/** The back gesture, while the finger is on the screen. */
private class Drag(val from: State, val to: State, val fromRight: Boolean) {
    var part by mutableFloatStateOf(0f)
    val page get() = to.screen.place.takeIf { it != from.screen.place }
    /** It only closes what is on top. */
    val closes get() = page == null && from.overlay != null && to.overlay == null
}

private val LocalDrag = compositionLocalOf<Drag?> { null }

/** The page of the open screen. A new one comes in over the one before and leaves the same way, or following the finger. */
@Composable
fun Pages(app: App, platform: Platform, page: @Composable (App) -> Unit) {
    val still = LocalStill.current
    val place = app.state.screen.place
    var drag by remember { mutableStateOf<Drag?>(null) }
    /** The last one, which also says how the page ends its way when the finger leaves. */
    var dragged by remember { mutableStateOf<Drag?>(null) }
    fun Drag.isNow() = app.state.screen.place == from.screen.place && app.state.overlay == from.overlay
    val writing = LocalWriting.current
    val focus = LocalFocusManager.current
    /** The first time it only leaves the text that was being written. */
    var finishing by remember { mutableStateOf(false) }
    platform.OnBack(
        app.canGoBack || writing.now,
        onMove = { part, fromRight ->
            if (writing.now) finishing = true
            if (!still && !finishing) (drag ?: Drag(app.state, app.beforeThis(), fromRight).also { drag = it; dragged = it }).part = part
        },
        onCancel = { drag = null; finishing = false },
    ) {
        if (finishing || writing.now) {
            finishing = false
            focus.clearFocus()
            return@OnBack
        }
        // Something may have changed while the finger was moving: that is not what the user wanted to leave.
        val stays = drag?.isNow() == false
        drag = null
        if (!stays) app.back()
    }

    val now = drag?.takeIf { it.isNow() }
    val pages = remember { SeekableTransitionState(place) }
    LaunchedEffect(place, now) {
        val next = now?.page
        when {
            next != null -> snapshotFlow { now.part }.collect { pages.seekTo(it.coerceIn(0f, 1f), next) }
            pages.currentState != place -> {
                pages.animateTo(place, if (dragged != null) tween(END, easing = Ease) else null)
                dragged = null
            }
            // The finger went back, and the page with it.
            pages.targetState != place -> {
                animate(pages.fraction, 0f, animationSpec = tween(END, easing = Ease)) { part, _ -> launch { if (part > 0f) pages.seekTo(part) } }
                pages.snapTo(place)
                dragged = null
            }
            else -> dragged = null
        }
    }
    CompositionLocalProvider(LocalDrag provides now) {
        rememberTransition(pages).AnimatedContent(Modifier.fillMaxSize(), transitionSpec = {
            val finger = dragged?.takeIf { it.from.screen.place == initialState && it.page == targetState }
            // The finger already has its own rhythm.
            val time = tween<IntOffset>(MOVE, easing = if (finger != null) LinearEasing else Ease)
            val change = when {
                still -> EnterTransition.None togetherWith ExitTransition.None
                finger != null -> (if (finger.fromRight) SlideDirection.Left else SlideDirection.Right).let { slideIntoContainer(it, time) { w -> w / 4 } togetherWith slideOutOfContainer(it, time) }
                targetState.depth >= initialState.depth -> slideIntoContainer(SlideDirection.Start, time) togetherWith slideOutOfContainer(SlideDirection.Start, time) { it / 4 }
                else -> slideIntoContainer(SlideDirection.End, time) { it / 4 } togetherWith slideOutOfContainer(SlideDirection.End, time)
            }
            change.apply { targetContentZIndex = targetState.depth.toFloat() }.using(null)
        }) { Box(Modifier.shadowBeside()) { page(app.whileOn(it == place, now?.to?.takeIf { _ -> it == now.page })) } }
    }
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
    val finger = LocalDrag.current?.takeIf { it.closes && !app.still }
    LaunchedEffect(on, finger) {
        val end = if (on) 1f else 0f
        if (finger != null) snapshotFlow { finger.part }.collect { shown.snapTo(1 - it) } else if (still) shown.snapTo(end) else shown.animateTo(end, tween(APPEAR, easing = Ease))
    }
    val visible by remember { derivedStateOf { shown.value > 0f } }
    val seen = app.whileOn(on)
    val overlay = seen.state.overlay
    if (overlay != null && (on || visible)) CompositionLocalProvider(LocalShown provides { shown.value }) { content(seen, overlay) }
}
