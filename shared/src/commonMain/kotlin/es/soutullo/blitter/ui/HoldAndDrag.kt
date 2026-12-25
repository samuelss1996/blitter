package es.soutullo.blitter.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import es.soutullo.blitter.app.App

/** The ticket held by the finger, which can then move over others to select them too. [side]: what the grid leaves empty at the left. */
class Held(private val app: App, val grid: LazyGridState, private val side: Float, private val feel: HapticFeedback) {
    private var first: Long? = null
    private var before = emptySet<Long>()
    /** Where the finger is, once it moves away. */
    var finger by mutableStateOf<Offset?>(null)
        private set
    private var start: Offset? = null

    fun hold(bill: Long) {
        before = app.state.selected.orEmpty()
        first = bill
        app.select(bill)
    }

    /** True if a ticket is held, so the movement is not for anyone else. */
    fun moved(to: Offset, slop: Float): Boolean {
        if (first == null) return false
        val from = start ?: to.also { start = it }
        if (finger != null || (to - from).getDistance() > slop) finger = to
        return true
    }

    fun release() { first = null; start = null; finger = null }

    /** Selects until the ticket under the finger, or the closest one. */
    fun reach() {
        val from = first ?: return
        val at = (finger ?: return) - Offset(side, grid.layoutInfo.beforeContentPadding.toFloat())
        val to = grid.layoutInfo.visibleItemsInfo.minByOrNull { Rect(it.offset.toOffset(), it.size.toSize()).distanceTo(at) }?.key as? Long ?: return
        val old = app.state.selected
        app.selectBetween(from, to, before)
        if (app.state.selected != old) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
}

private fun Rect.distanceTo(p: Offset) = Offset(p.x - p.x.coerceIn(left, right), p.y - p.y.coerceIn(top, bottom)).getDistanceSquared()

@Composable
fun rememberHeld(app: App, grid: LazyGridState, side: Dp): Held {
    val feel = LocalHapticFeedback.current
    val left = with(LocalDensity.current) { side.toPx() }
    return remember(app, grid, left, feel) { Held(app, grid, left, feel) }
}

/** After holding a ticket, the finger selects the ones it goes over. Near the top or the bottom, the list moves. */
@Composable
fun Modifier.selecting(held: Held): Modifier {
    val moving = held.finger != null
    LaunchedEffect(held, moving) {
        if (!moving) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = (now - last) / 1e9f
            last = now
            val finger = held.finger ?: break
            val height = held.grid.layoutInfo.viewportSize.height.toFloat()
            val edge = height / 6
            val out = if (finger.y < edge) finger.y - edge else maxOf(0f, finger.y - (height - edge))
            if (out == 0f) continue
            // The further, the faster, up to a screen and a half each second.
            held.grid.scrollBy((out / edge).coerceIn(-1f, 1f) * height * 1.5f * seconds)
            held.reach()
        }
    }
    return pointerInput(held) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            held.release()
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                if (held.moved(change.position, viewConfiguration.touchSlop)) { change.consume(); held.reach() }
            }
            held.release()
        }
    }
}
