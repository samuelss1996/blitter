package es.soutullo.blitter.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

/** About what the keyboard needs, as many things make room for it. */
private const val FOLD = 240
private const val GONE = 90

private fun <T> folding(): FiniteAnimationSpec<T> = tween(FOLD, easing = Ease)
/** Never from zero: screen readers would keep taking it for hidden. */
private val appear = fadeIn(folding(), 0.01f)
private val vanish = fadeOut(folding())

/** It is still seen, but it is not there any more. */
private fun Modifier.leaving(yes: Boolean) = if (!yes) this else clearAndSetSemantics { }.pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/** What [value] was the last time it was [on], so what is leaving does not change. */
@Composable
fun <T> whileOn(on: Boolean, value: T): T {
    val last = remember { arrayOf<Any?>(value) }
    if (on) last[0] = value
    @Suppress("UNCHECKED_CAST") return last[0] as T
}

@Composable
private fun Shown(on: Boolean, modifier: Modifier, enter: EnterTransition, exit: ExitTransition, content: @Composable () -> Unit, whole: Boolean = false) {
    val still = LocalStill.current
    AnimatedVisibility(on, modifier, if (still) EnterTransition.None else enter, if (still) ExitTransition.None else exit) {
        Box((if (whole && !still) seenWhole() else Modifier).leaving(!on)) { content() }
    }
}

/** Fades without being cut to its room. The fade of the system draws it apart first, in a picture of that size. */
@Composable
private fun AnimatedVisibilityScope.seenWhole(): Modifier {
    val shown = transition.animateFloat({ if (targetState == EnterExitState.Visible) tween(FOLD - GONE, GONE) else tween(GONE) }, "shown") { if (it == EnterExitState.Visible) 1f else 0.01f }
    return Modifier.graphicsLayer { alpha = shown.value; compositingStrategy = CompositingStrategy.ModulateAlpha }
}

/** Something that is not always there: its room opens and closes little by little. It hides under what is above or, if [below], under what is below. */
@Composable
fun Folding(on: Boolean, below: Boolean = false, content: @Composable () -> Unit) {
    val edge = if (below) Alignment.Top else Alignment.Bottom
    Shown(on, Modifier, appear + expandVertically(folding(), edge), vanish + shrinkVertically(folding(), edge), content)
}

/** The same for something small, that would look cut: it is seen whole, once there is room for it and until there is not. */
@Composable
fun FoldingWhole(on: Boolean, content: @Composable () -> Unit) =
    Shown(on, Modifier, expandVertically(folding(), Alignment.Top, clip = false), shrinkVertically(folding(), Alignment.Top, clip = false), content, whole = true)

/** Something small in a line. It takes its room at once: little by little, the text beside it would lose its letters one by one. */
@Composable
fun Beside(on: Boolean, content: @Composable () -> Unit) = Shown(on, Modifier, fadeIn(tween(FOLD - GONE), 0.01f), fadeOut(tween(GONE)), content)

/** Something with its own room, or over the rest. */
@Composable
fun Fading(on: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Shown(on, modifier, appear, vanish, content)

/** Something over the bottom of the page, that leaves through it. */
@Composable
fun Sinking(on: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Shown(on, modifier, slideInVertically(folding()) { it }, slideOutVertically(folding()) { it }, content)

/** One thing in the place of another, that may need a different room. */
@Composable
fun <T> Swapping(now: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val still = LocalStill.current
    AnimatedContent(now, modifier, transitionSpec = {
        if (still) EnterTransition.None togetherWith ExitTransition.None using null
        // First one leaves and then the other comes, so their texts are never seen one over another.
        else fadeIn(tween(FOLD - GONE, GONE), 0.01f) togetherWith fadeOut(tween(GONE)) using SizeTransform(clip = false) { _, _ -> folding() }
    }) { Box(Modifier.leaving(it != now)) { content(it) } }
}

/** Its height does not jump. */
@Composable
fun Modifier.growing() = if (LocalStill.current) this else animateContentSize(folding())

/** From 0 to 1 when it is [on]. */
@Composable
fun turning(on: Boolean): State<Float> = following(if (on) 1f else 0f)

/** Goes to [value] at the pace of what folds. */
@Composable
fun following(value: Float): State<Float> = animateFloatAsState(value, if (LocalStill.current) snap() else folding())

/** The rows of a list that is all on the page. The new ones make room for themselves, and the ones that are no longer there leave as they were. */
@Composable
fun <T : Any> Rows(now: List<T>, id: (T) -> Int, row: @Composable (T) -> Unit) {
    val still = LocalStill.current
    /** Whether each one is seen, and the last ones there were, with the ones that are leaving. */
    val seen = remember { now.associateTo(mutableMapOf()) { id(it) to MutableTransitionState(true) } }
    val last = remember { arrayOf(now) }
    val ids = now.mapTo(mutableSetOf(), id)
    val shown = withLeaving(last[0], now, id).filter { id(it) in ids || seen[id(it)]?.let { s -> s.isIdle && !s.currentState } == false }
    last[0] = shown
    seen.keys.retainAll(shown.mapTo(mutableSetOf(), id))
    for (it in shown) key(id(it)) {
        val on = id(it) in ids
        AnimatedVisibility(
            seen.getOrPut(id(it)) { MutableTransitionState(false) }.apply { targetState = on },
            enter = if (still) EnterTransition.None else appear + expandVertically(folding(), Alignment.Top),
            exit = if (still) ExitTransition.None else vanish + shrinkVertically(folding(), Alignment.Top),
        ) { Box(Modifier.leaving(!on)) { row(it) } }
    }
}

/** [now], with the ones of [before] that are gone still behind the one they had before them. */
internal fun <T> withLeaving(before: List<T>, now: List<T>, id: (T) -> Int): List<T> {
    val ids = now.mapTo(mutableSetOf(), id)
    val all = now.toMutableList()
    before.forEachIndexed { i, old ->
        if (id(old) !in ids) all.add(if (i == 0) 0 else all.indexOfFirst { id(it) == id(before[i - 1]) } + 1, old)
    }
    return all
}
