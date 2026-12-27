package es.soutullo.blitter.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlin.math.PI
import kotlin.math.cos

/** The receipt is seen through it. The letters have a shadow of their own, to be read over white paper. */
private val Veil = Color(0x80000000)
/** The same up and down. The usual easing goes fast from the top and stays long at the bottom. */
private val Breath = Easing { (1 - cos(it * PI.toFloat())) / 2 }
private val Lifted = Shadow(Color(0xCC000000), Offset(0f, 1f), 5f)
private val Filled = Color(0xFF6F95FF)

/**
 * What is happening or what to do now, in the middle of the image: that is where the user looks. If [text] has a second line, it is a detail of the first one.
 * It breathes while the camera is at work. [part] is how much was read, or null if it is not known.
 */
@Composable
fun Advice(text: String, got: Boolean, working: Boolean, part: State<Float>?, modifier: Modifier = Modifier) {
    val shown = if (got || LocalStill.current) text else lasting(text)
    val done = turning(got)
    val rested = turning(!working)
    val breath = if (LocalStill.current) null else rememberInfiniteTransition().animateFloat(1f, 0.7f, infiniteRepeatable(tween(900, easing = Breath), RepeatMode.Reverse))
    Column(
        modifier.graphicsLayer { alpha = lerp(breath?.value ?: 1f, 1f, rested.value) }.drawBehind { drawRoundRect(lerp(Veil, Light.button, done.value), cornerRadius = CornerRadius(10.dp.toPx())) }.padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(shown, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, { fadeIn(tween(160, 60)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) }, Alignment.Center) {
            // With two lines, both of about the same length.
            val style = LocalLetters.current.plain(14f, Color.White, FontWeight.Medium).copy(shadow = Lifted, textAlign = TextAlign.Center, lineBreak = LineBreak.Heading)
            val order = it.substringBefore('\n')
            val whole = if (order == it) AnnotatedString(it) else buildAnnotatedString {
                withStyle(SpanStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold)) { append(order) }
                append(it.drop(order.length))
            }
            BasicText(whole, Modifier.widthIn(max = 220.dp), style = style)
        }
        if (part != null) Bar(part)
    }
}

/** Each text stays long enough to be read, even if what the camera sees changes a lot. */
@Composable
private fun lasting(text: String): String {
    val wanted by rememberUpdatedState(text)
    var shown by remember { mutableStateOf(text) }
    LaunchedEffect(Unit) { snapshotFlow { wanted }.conflate().collect { shown = it; delay(900) } }
    return shown
}

@Composable
private fun Bar(part: State<Float>) = Canvas(Modifier.padding(top = 6.dp, bottom = 3.dp).size(170.dp, 4.dp)) {
    val round = CornerRadius(size.height / 2)
    drawRoundRect(Color(0x44FFFFFF), cornerRadius = round)
    if (part.value > 0) drawRoundRect(Filled, size = Size(maxOf(size.width * part.value, size.height), size.height), cornerRadius = round)
}
