package es.soutullo.blitter.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.model.Step
import es.soutullo.blitter.res.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun HomeScreen(app: App, platform: Platform) {
    val s = app.state
    val empty = s.bills.isEmpty()
    Page(
        "Blitter",
        background = colors.desk,
        header = { HomeBar(app) },
        over = {
            Sinking(s.query == null && s.selected == null, Modifier.align(Alignment.BottomCenter)) { NewBill(app) }
            UndoBar(app, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 96.dp))
        },
    ) {
        val found = app.foundBills
        val grid = rememberLazyGridState()
        // What is found starts from the top, and so does the list after it.
        var searched by remember { mutableStateOf(s.query) }
        if (searched != s.query) { searched = s.query; grid.requestScrollToItem(0) }
        val held = rememberHeld(app, grid, SIDE)
        Box(Modifier.fillMaxSize()) {
            // Also when there is nothing in it, so the last tickets are seen leaving.
            LazyVerticalGrid(
                // Screen readers go to «New bill» before all the tickets.
                GridCells.Adaptive(grown(140.dp)), Modifier.fillMaxSize().selecting(held).semantics { isTraversalGroup = true; traversalIndex = 1f }, grid,
                contentPadding = PaddingValues(start = SIDE, end = SIDE, top = 12.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) { itemsIndexed(found, key = { _, b -> b.id }) { i, b ->
                BillTicket(app, platform, b, i, Modifier.animateItem(), chosen = s.selected?.contains(b.id), onHold = { held.hold(b.id) }) { if (s.selected != null) app.select(b.id) else app.open(b.id) }
            } }
            if (found.isEmpty()) Box(Modifier.fillMaxSize().afterTickets(app)) {
                if (empty) Box(Modifier.fillMaxSize().padding(bottom = 80.dp), Alignment.Center) { NoTickets() }
                else Say(stringResource(Res.string.search_none), Modifier.fillMaxWidth().padding(40.dp), color = colors.faded, align = TextAlign.Center)
            }
        }
    }
}

val SIDE = 18.dp

/** What takes the place of the tickets appears once they are gone. The first time there were none. */
@Composable
fun Modifier.afterTickets(app: App): Modifier {
    val still = LocalStill.current || app.still
    val shown = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(APPEAR, delayMillis = LEAVE)) }
    return appearing { shown.value }
}

private enum class Bar { USUAL, SEARCH, SELECTION }

@Composable
private fun HomeBar(app: App) {
    val now = app.state.let { if (it.selected != null) Bar.SELECTION else if (it.query != null) Bar.SEARCH else Bar.USUAL }
    Swapping(now) { bar -> HomeBar(app.whileOn(bar == now), bar, leaving = bar != now) }
}

@Composable
private fun HomeBar(app: App, bar: Bar, leaving: Boolean) = Row(
    Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 4.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val s = app.state
    when (bar) {
        Bar.SELECTION -> {
            Selection(app)
            Link(stringResource(Res.string.delete), Modifier.padding(horizontal = 10.dp), 16f, enabled = !s.selected.isNullOrEmpty()) { app.deleteSelected() }
        }
        Bar.SEARCH -> {
            IconButton(Icon.CLOSE, stringResource(Res.string.close), Modifier.padding(end = 4.dp)) { app.closeTop() }
            val letters = LocalLetters.current
            val focus = LocalFocusManager.current
            LaunchedEffect(leaving) { if (leaving) focus.clearFocus() }
            Field(
                s.query.orEmpty(), { app.search(it) }, letters.plain(18f, colors.ink, FontWeight.Medium), stringResource(Res.string.search_hint), Modifier.weight(1f).height(tall(48.dp, 24f)),
                hint = stringResource(Res.string.search_hint), hintStyle = letters.plain(18f, colors.hint), action = ImeAction.Search, wanted = !leaving && s.query.isNullOrEmpty(),
            )
        }
        Bar.USUAL -> {
            Say("Blitter", Modifier.weight(1f).semantics { heading() }, 25f, weight = FontWeight.Bold)
            Fading(s.bills.isNotEmpty()) { IconButton(Icon.SEARCH, stringResource(Res.string.search)) { app.search() } }
            IconButton(Icon.SETTINGS, stringResource(Res.string.settings)) { app.settings() }
        }
    }
}

/** How many are chosen, and all of them or none. */
@Composable
fun RowScope.Selection(app: App) {
    val count = app.state.selected.orEmpty().size
    IconButton(Icon.CLOSE, stringResource(Res.string.leave_selection), Modifier.padding(end = 4.dp)) { app.leaveSelection() }
    val chosen = pluralStringResource(Res.plurals.chosen, count, count)
    Say(if (bigLetters()) "$count" else chosen, Modifier.weight(1f).semantics { contentDescription = chosen; liveRegion = LiveRegionMode.Polite }, 16f, weight = FontWeight.SemiBold)
    if (app.listed.isNotEmpty()) Link(stringResource(if (app.allSelected) Res.string.select_none else Res.string.select_all), Modifier.padding(horizontal = 10.dp), 16f) { app.selectAll() }
}

@Composable
private fun NewBill(app: App) {
    val glow = colors.button.copy(alpha = if (colors.dark) 0f else 0.3f)
    Row(
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 22.dp)
            .dropShadow(CircleShape, Shadow(18.dp, glow, offset = DpOffset(0.dp, 6.dp)))
            .tap { app.newBill() }.background(colors.button, CircleShape).heightIn(min = 58.dp).padding(start = 22.dp, end = 26.dp),
        Arrangement.spacedBy(11.dp), Alignment.CenterVertically,
    ) {
        Drawing(Icon.CAMERA, color = Color.White)
        Say(stringResource(Res.string.new_bill), size = 17f, color = Color.White, weight = FontWeight.SemiBold)
    }
}

/** A loose piece of paper, casting a shadow on the desk. */
@Composable
private fun Modifier.paper(tilt: Float): Modifier {
    // Without a layer of its own: a ticket that leaves the list would lose it before fading out.
    val rotated = drawWithContent { rotate(tilt) { this@drawWithContent.drawContent() } }
    val cast = if (colors.dark) rotated else shadows.fold(rotated) { it, shadow -> it.dropShadow(TornPaper, shadow) }
    return cast.background(colors.ticket, TornPaper)
}

private val shadows = listOf(
    Shadow(9.dp, Color.Black.copy(alpha = 0.11f), offset = DpOffset(0.dp, 5.dp)),
    Shadow(1.dp, Color.Black.copy(alpha = 0.12f), offset = DpOffset(0.dp, 1.dp)),
)

/** The same for a piece that changes its height little by little. Blurring a shadow is slow, so here it is always the one of a short piece, with its middle stretched. */
@Composable
fun Modifier.growingPaper(): Modifier {
    val context = LocalGraphicsContext.current.shadowContext
    val casts = remember(context) { shadows.map { context.createDropShadowPainter(TornPaper, it) } }
    val color = colors.ticket
    val dark = colors.dark
    val piece = remember { Piece() }
    return drawBehind {
        val short = Size(size.width, minOf(size.height, 120.dp.toPx()))
        // Whole pixels, or the joints would be seen.
        val half = (short.height / 2).toInt().toFloat()
        val more = size.height - short.height
        val far = 40.dp.toPx()
        // The upper half, the lower one and, if they are apart, a thin line of the middle between them.
        fun parts(draw: DrawScope.() -> Unit) {
            clipRect(-far, -far, size.width + far, half) { draw() }
            if (more > 0) clipRect(-far, half, size.width + far, half + more) { scale(1f, more * 2, Offset(0f, half)) { draw() } }
            translate(0f, more) { clipRect(-far, half, size.width + far, short.height + far) { draw() } }
        }
        if (!dark) for (cast in casts) parts { with(cast) { draw(short) } }
        if (piece.size != short) { piece.size = short; piece.outline = TornPaper.createOutline(short, layoutDirection, this) }
        drawRect(color, size = Size(size.width, half + more + 1))
        translate(0f, more) { clipRect(top = half) { drawOutline(piece.outline!!, color) } }
    }
}

private class Piece { var size = Size.Unspecified; var outline: Outline? = null }

private val tilts = floatArrayOf(-1.2f, 0.9f, 0.7f, -0.8f, 1.1f, -0.6f)

/** [note] takes the place of what is missing. [chosen]: null when not selecting. */
@Composable
fun BillTicket(app: App, platform: Platform, bill: Bill, place: Int, modifier: Modifier, note: String? = null, chosen: Boolean? = null, onHold: (() -> Unit)? = null, action: () -> Unit) {
    val money = remember(bill.currency) { platform.money(bill.currency) }
    val split = remember(bill) { Split(bill) }
    val missing = note ?: app.missing(bill, split, money::text)
    val day = if (platform.isToday(bill.date)) stringResource(Res.string.today, platform.time(bill.date)) else platform.dayAndMonth(bill.date)
    val status = missing ?: pluralStringResource(Res.plurals.people, bill.people.size, bill.people.size)
    val total = money.text(if (bill.step == Step.DONE) split.whole.total else bill.total)
    val circle = animateFloatAsState(if (chosen == true) 1f else 0f, if (LocalStill.current) snap() else tween(if (chosen == true) 260 else 120, easing = LinearEasing))
    Column(
        modifier.circled(colors.pen, place) { circle.value }.paper(tilts[place % tilts.size])
            .tap(role = if (chosen != null) Role.Checkbox else Role.Button, longLabel = stringResource(Res.string.choose).takeIf { onHold != null }, onLong = onHold, action = action)
            // Said whole, even if «New bill» covers part of it.
            .clearAndSetSemantics {
                contentDescription = "$day, ${app.nameOf(bill)}, $status, $total"
                if (chosen != null) toggleableState = ToggleableState(chosen)
            }
            .heightIn(min = 158.dp).padding(start = 9.dp, end = 9.dp, top = 16.dp, bottom = 20.dp),
        Arrangement.SpaceBetween, Alignment.CenterHorizontally,
    ) {
        Printed(day, size = 12f, color = colors.faded, lines = 1)
        Box(Modifier.padding(top = 6.dp, bottom = 4.dp).heightIn(min = 38.dp), Alignment.Center) { Printed(app.nameOf(bill), size = 15f, align = TextAlign.Center, lines = 2, color = colors.ink) }
        if (missing != null) Written(missing, size = 19f, align = TextAlign.Center)
        else Printed(status, size = 12f, color = colors.faded, lines = 1)
        Printed(
            total, Modifier.padding(top = 10.dp).fillMaxWidth().dashedLine(colors.dash, top = true).padding(top = 9.dp), 17f, bold = true, align = TextAlign.Center, lines = 1,
        )
    }
}

/** What an unfinished bill needs, or null if it is finished. */
@Composable
private fun App.missing(bill: Bill, split: Split, text: (Long) -> String): String? {
    when (bill.step) {
        Step.REVIEW -> return stringResource(Res.string.missing_check)
        Step.NAMES -> return stringResource(Res.string.missing_names)
        Step.DONE -> return if (split.pending > 0) stringResource(Res.string.missing_amount, text(split.missing)) else null
        Step.REST -> return if (split.pending > 0) stringResource(Res.string.missing_amount, text(split.pending)) else stringResource(Res.string.missing_check)
        Step.PICK -> {}
    }
    val left = bill.people.drop(bill.turn)
    val first = left.firstOrNull() ?: return stringResource(Res.string.missing_names)
    val more = left.size - 1
    return when {
        first.isMe && more == 0 -> stringResource(Res.string.missing_you)
        first.isMe -> stringResource(Res.string.missing_you_more, more)
        else -> stringResource(Res.string.missing_one, if (more == 0) nameOf(first) else stringResource(Res.string.join_more, nameOf(first), more))
    }
}

/** Only paper: what can be tapped is the button. */
@Composable
private fun NoTickets() = Column(
    Modifier.paper(-1.5f).width(216.dp).padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 38.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
) {
    Printed(stringResource(Res.string.first_title), size = 16f, color = colors.ink, bold = true, align = TextAlign.Center)
    Say(
        stringResource(Res.string.first_help), Modifier.fillMaxWidth().dashedLine(colors.dash, top = true).padding(top = 16.dp), 14.5f, colors.faded, align = TextAlign.Center,
    )
}
