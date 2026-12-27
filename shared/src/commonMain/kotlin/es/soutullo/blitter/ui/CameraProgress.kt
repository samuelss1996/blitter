package es.soutullo.blitter.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.CameraStyle
import es.soutullo.blitter.app.Seen
import es.soutullo.blitter.app.Sight
import es.soutullo.blitter.receipt.ReadItem
import es.soutullo.blitter.res.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

private val Shade = Color(0xBB000000)
/** The receipt is seen through it. The letters have a shadow of their own, to be read over white paper. */
private val Veil = Color(0x80000000)
/** The same up and down. The usual easing goes fast from the top and stays long at the bottom. */
private val Breath = Easing { (1 - cos(it * PI.toFloat())) / 2 }
private val Lifted = Shadow(Color(0xCC000000), Offset(0f, 1f), 5f)
private val Filled = Color(0xFF6F95FF)

/** What is happening or what to do now, in the middle of the image: that is where the user looks. It breathes while the camera is at work. */
@Composable
fun Advice(style: CameraStyle, text: String, got: Boolean, working: Boolean, part: State<Float>, modifier: Modifier = Modifier) {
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
            BasicText(it, Modifier.widthIn(max = 200.dp), style = LocalLetters.current.plain(14f, Color.White, FontWeight.Medium).copy(shadow = Lifted, textAlign = TextAlign.Center, lineBreak = LineBreak.Heading))
        }
        if (style == CameraStyle.BAR) Bar(part)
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

/** What has been read so far, in the styles that say it below the image. */
@Composable
fun WhatWasRead(app: App, style: CameraStyle, got: Boolean, modifier: Modifier = Modifier) = when (style) {
    CameraStyle.FRAME, CameraStyle.BAR, CameraStyle.PEN -> {}
    CameraStyle.MISSING -> Box(modifier.background(if (got) Light.button else Shade, Soft).padding(horizontal = 18.dp, vertical = 10.dp)) { WhatIsMissing(app, got) }
    CameraStyle.TICKET -> Box(modifier) {
        val shown = app.seen != null && app.sight != Sight.NO_READER
        SmallTicket(app, turning(shown), shown, got)
    }
}

@Composable
private fun Bar(part: State<Float>) = Canvas(Modifier.padding(top = 6.dp, bottom = 3.dp).size(170.dp, 4.dp)) {
    val round = CornerRadius(size.height / 2)
    drawRoundRect(Color(0x44FFFFFF), cornerRadius = round)
    if (part.value > 0) drawRoundRect(Filled, size = Size(maxOf(size.width * part.value, size.height), size.height), cornerRadius = round)
}

@Composable
private fun WhatIsMissing(app: App, got: Boolean) {
    val read = app.seen?.best
    val products = read?.items?.size ?: 0
    val both = @Composable {
        Wanted(products > 0, if (products > 0) pluralStringResource(Res.plurals.products_read, products, products) else stringResource(Res.string.products), got)
        Wanted(read?.total != null, read?.total?.let { app.money.text(it) } ?: stringResource(Res.string.total), got)
    }
    // The text above already says what is missing.
    val place = Modifier.clearAndSetSemantics { }
    if (bigLetters()) Column(place, Arrangement.spacedBy(4.dp)) { both() } else Row(place, Arrangement.spacedBy(24.dp)) { both() }
}

@Composable
private fun Wanted(read: Boolean, text: String, got: Boolean) = Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
    val part by turning(read)
    Canvas(Modifier.size(21.dp)) {
        if (part < 1) drawCircle(Color(0x99FFFFFF), size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.8.dp.toPx()))
        if (part > 0) {
            drawCircle(if (got) Color.White else Color(0xFF3F6BF0), alpha = part)
            val gap = 5.dp.toPx()
            ticked(Rect(gap, gap, size.width - gap, size.height - gap), if (got) Light.button else Color.White, 2.4.dp, part)
        }
    }
    Say(text, size = 15.5f, color = if (read) Color.White else Color(0xBBFFFFFF), weight = FontWeight.SemiBold, lines = 1)
}

/** What was read, as if it was being printed: the last products and the total. It always takes its room. */
@Composable
private fun SmallTicket(app: App, there: State<Float>, shown: Boolean, got: Boolean) {
    val read = whileOn(app.seen != null, app.seen?.best)
    val lines = read?.run { items + charges.map { it.item } }.orEmpty()
    val rows = if (bigLetters()) 1 else 3
    val row = tall(21.dp, 13.5f)
    val printed = following(if (shown) lines.size.toFloat() else 0f)
    val top by remember { derivedStateOf { printed.value.toInt() } }
    val circle = turning(got)
    Column(
        Modifier.width(grown(236.dp)).graphicsLayer { alpha = there.value; translationY = (1 - there.value) * 30.dp.toPx() }.clearAndSetSemantics { }
            .background(colors.ticket, Soft).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(row * rows).clipToBounds()) {
            for (i in maxOf(0, top - rows)..minOf(top, lines.lastIndex)) Row(
                Modifier.fillMaxWidth().height(row).offset { IntOffset(0, ((i - printed.value + rows) * row.toPx()).roundToInt()) }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Printed(lines[i].name.uppercase(), Modifier.weight(1f), 13.5f, lines = 1)
                Printed(app.money.text(lines[i].amount), size = 13.5f, lines = 1)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).dashedLine(colors.dash, top = true).padding(top = 6.dp).height(tall(26.dp, 16f)), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Printed(stringResource(Res.string.total).uppercase(), size = 16f, bold = true)
            val total = read?.total
            if (total == null) Box(Modifier.width(56.dp).height(20.dp).dotted(colors.lightDash))
            else Printed(app.money.text(total), Modifier.padding(end = 6.dp).circled(colors.pen, x = 9.dp, y = 4.dp) { circle.value }, 16f, bold = true, lines = 1)
        }
    }
}

/** A price in the image, in widths of it. It goes from one reading to the next. */
private class Mark(val key: Pair<Long, Int>, val from: Rect, val to: Rect, val drawn: Float, val isTotal: Boolean) {
    fun at(part: Float) = lerp(from, to, part)
    fun drawnAt(part: Float) = drawn + (1 - drawn) * part
}

private fun Seen.areaOf(item: ReadItem) = item.price?.let { Rect(it.left, it.top * ratio, it.right, it.bottom * ratio) }

/** Underlines the prices that are read, over the image of the camera, and circles the total in the end. */
@Composable
fun PenMarks(app: App, got: Boolean) {
    val seen = app.seen
    val still = LocalStill.current
    val move = remember { Animatable(1f) }
    var marks by remember { mutableStateOf(emptyList<Mark>()) }
    var ratio by remember { mutableStateOf(1f) }
    val there = turning(seen?.now != null)
    val circle = turning(got)
    LaunchedEffect(seen) {
        val now = seen?.now ?: return@LaunchedEffect
        val before = if (there.value == 0f) emptyMap() else marks.associateBy { it.key }
        val part = move.value
        val times = mutableMapOf<Long, Int>()
        fun mark(item: ReadItem, isTotal: Boolean): Mark? {
            val area = seen.areaOf(item) ?: return null
            // The same price may be in several lines.
            val key = item.amount to (if (isTotal) -1 else times.getOrElse(item.amount) { 0 }.also { times[item.amount] = it + 1 })
            val old = before[key]
            return Mark(key, old?.at(part) ?: area, area, old?.drawnAt(part) ?: 0f, isTotal)
        }
        marks = (now.items + now.charges.map { it.item }).mapNotNull { mark(it, false) } + listOfNotNull(now.totalAt?.let { mark(it, true) })
        ratio = seen.ratio
        if (still) move.snapTo(1f) else { move.snapTo(0f); move.animateTo(1f, tween(180)) }
    }
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = there.value }) {
        // The image fills the screen, so a part of it is out.
        val width = maxOf(size.width, size.height / ratio)
        val start = Offset((size.width - width) / 2, (size.height - width * ratio) / 2)
        for (mark in marks) {
            val now = mark.at(move.value)
            val area = Rect(start + now.topLeft * width, now.size * width)
            if (mark.isTotal && circle.value > 0) circled(area.inflate(9.dp.toPx()), Light.pen, 3.dp, circle.value)
            else underlined(area, Light.pen, 3.dp, mark.drawnAt(move.value))
        }
    }
}
