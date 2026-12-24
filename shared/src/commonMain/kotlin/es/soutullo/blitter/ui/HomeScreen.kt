package es.soutullo.blitter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
        background = colors.desk,
        header = { HomeBar(app, empty) },
        over = {
            if (!empty && s.query == null && s.selected == null) NewBill(app, Modifier.align(Alignment.BottomCenter))
            UndoBar(app, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = if (empty) 20.dp else 96.dp))
        },
    ) {
        val found = app.foundBills
        when {
            empty -> Box(Modifier.fillMaxSize().padding(bottom = 60.dp), Alignment.Center) { FirstTicket { app.newBill() } }
            found.isEmpty() -> Say(stringResource(Res.string.search_none), Modifier.fillMaxWidth().padding(40.dp), color = colors.faded, align = TextAlign.Center)
            else -> LazyVerticalGrid(
                GridCells.Adaptive(140.dp), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) { itemsIndexed(found, key = { _, b -> b.id }) { i, b -> BillTicket(app, platform, b, i, Modifier.animateItem()) } }
        }
    }
}

@Composable
private fun HomeBar(app: App, empty: Boolean) {
    val s = app.state
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 4.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            s.selected != null -> {
                IconButton(Icon.CLOSE, stringResource(Res.string.leave_selection), Modifier.padding(end = 4.dp)) { app.closeTop() }
                Say(pluralStringResource(Res.plurals.chosen, s.selected.size, s.selected.size), Modifier.weight(1f), 16f, weight = FontWeight.SemiBold)
                Link(stringResource(Res.string.delete), Modifier.padding(horizontal = 10.dp), 16f, enabled = s.selected.isNotEmpty()) { app.deleteSelected() }
            }
            s.query != null -> {
                IconButton(Icon.CLOSE, stringResource(Res.string.close), Modifier.padding(end = 4.dp)) { app.closeTop() }
                val letters = LocalLetters.current
                Field(
                    s.query, { app.search(it) }, letters.plain(18f, colors.ink, FontWeight.Medium), stringResource(Res.string.search_hint), Modifier.weight(1f).height(48.dp),
                    hint = stringResource(Res.string.search_hint), hintStyle = letters.plain(18f, colors.hint), action = ImeAction.Search, wanted = true,
                )
            }
            else -> {
                Say("Blitter", Modifier.weight(1f).semantics { heading() }, 25f, weight = FontWeight.Bold)
                if (!empty) IconButton(Icon.SEARCH, stringResource(Res.string.search)) { app.search() }
                IconButton(Icon.SETTINGS, stringResource(Res.string.settings)) { app.settings() }
            }
        }
    }
}

@Composable
private fun NewBill(app: App, modifier: Modifier) {
    val glow = colors.button.copy(alpha = if (colors.dark) 0f else 0.3f)
    Row(
        modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 22.dp)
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
    val rotated = rotate(tilt)
    val cast = if (colors.dark) rotated else rotated
        .dropShadow(TornPaper, Shadow(9.dp, Color.Black.copy(alpha = 0.11f), offset = DpOffset(0.dp, 5.dp)))
        .dropShadow(TornPaper, Shadow(1.dp, Color.Black.copy(alpha = 0.12f), offset = DpOffset(0.dp, 1.dp)))
    return cast.background(colors.ticket, TornPaper)
}

private val tilts = floatArrayOf(-1.2f, 0.9f, 0.7f, -0.8f, 1.1f, -0.6f)

@Composable
private fun BillTicket(app: App, platform: Platform, bill: Bill, place: Int, modifier: Modifier) {
    val choosing = app.state.selected
    val chosen = choosing != null && bill.id in choosing
    val money = remember(bill.currency) { platform.money(bill.currency) }
    val split = remember(bill) { Split(bill) }
    val missing = missing(app, bill, split, money::text)
    Column(
        modifier.then(if (chosen) Modifier.circled(colors.pen, place) else Modifier).paper(tilts[place % tilts.size])
            .combinedClickable(
                role = if (choosing != null) Role.Checkbox else Role.Button,
                onLongClick = { app.select(bill.id) }, onClick = { if (choosing != null) app.select(bill.id) else app.open(bill.id) },
                interactionSource = null, indication = null,
            )
            .semantics(mergeDescendants = true) { if (choosing != null) selected = chosen }
            .heightIn(min = 158.dp).padding(start = 9.dp, end = 9.dp, top = 16.dp, bottom = 20.dp),
        Arrangement.SpaceBetween, Alignment.CenterHorizontally,
    ) {
        Printed(
            if (platform.isToday(bill.date)) stringResource(Res.string.today, platform.time(bill.date)) else platform.dayAndMonth(bill.date),
            size = 12f, color = colors.faded, lines = 1,
        )
        Box(Modifier.padding(top = 6.dp, bottom = 4.dp).heightIn(min = 38.dp), Alignment.Center) { Printed(bill.name, size = 15f, align = TextAlign.Center, lines = 2, color = colors.ink) }
        if (missing != null) Written(missing, size = 19f, align = TextAlign.Center)
        else Printed(pluralStringResource(Res.plurals.people, bill.people.size, bill.people.size), size = 12f, color = colors.faded, lines = 1)
        Printed(
            money.text(if (bill.step == Step.DONE) split.total else bill.total),
            Modifier.padding(top = 10.dp).fillMaxWidth().dashedLine(colors.dash, top = true).padding(top = 9.dp), 17f, bold = true, align = TextAlign.Center, lines = 1,
        )
    }
}

/** What an unfinished bill needs, or null if it is finished. */
@Composable
private fun missing(app: App, bill: Bill, split: Split, text: (Long) -> String): String? {
    when (bill.step) {
        Step.REVIEW -> return stringResource(Res.string.missing_check)
        Step.NAMES -> return stringResource(Res.string.missing_names)
        Step.DONE, Step.REST -> return if (split.pending > 0) stringResource(Res.string.missing_amount, text(split.pending)) else if (bill.step == Step.DONE) null else stringResource(Res.string.missing_check)
        Step.PICK -> {}
    }
    val left = bill.people.drop(bill.turn).map { it.name }
    val first = left.firstOrNull() ?: return stringResource(Res.string.missing_names)
    val more = left.size - 1
    return when {
        app.isMe(first) && more == 0 -> stringResource(Res.string.missing_you)
        app.isMe(first) -> stringResource(Res.string.missing_you_more, more)
        else -> stringResource(Res.string.missing_one, if (more == 0) first else stringResource(Res.string.join_more, first, more))
    }
}

@Composable
private fun FirstTicket(action: () -> Unit) = Column(
    Modifier.paper(-1.5f).tap(action = action).width(216.dp).heightIn(min = 290.dp).padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 34.dp),
    Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Drawing(Icon.CAMERA, size = 46.dp, color = colors.pen)
    Say(stringResource(Res.string.first_title), size = 20f, color = colors.pen, weight = FontWeight.SemiBold, align = TextAlign.Center)
    Say(stringResource(Res.string.first_help), size = 14.5f, color = colors.faded, align = TextAlign.Center)
}
