package es.soutullo.blitter.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.Line
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.res.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What one person took. */
@Composable
fun PickScreen(app: App) {
    val screen = app.state.screen as? Screen.Pick ?: return
    val bill = app.state.bill ?: return
    val person = bill.people.getOrNull(screen.index) ?: return
    val me = person.isMe
    val next = bill.people.getOrNull(screen.index + 1)
    val pending = remember(bill) { Split(bill).pendingLines.isNotEmpty() }
    // Each person starts at the top of the list.
    key(person.id) {
        Page(
            header = {
                TopBar(app, if (screen.amending) stringResource(Res.string.correct) else stringResource(Res.string.turn, screen.index + 1, bill.people.size))
                Title(if (me) stringResource(Res.string.took_title_you) else stringResource(Res.string.took_title, person.name))
            },
            footer = {
                Footer(app) {
                    MainButton(
                        when {
                            screen.amending -> stringResource(Res.string.done)
                            next != null -> if (next.isMe) stringResource(Res.string.next_you) else stringResource(Res.string.next_person, next.name)
                            pending -> stringResource(Res.string.see_rest)
                            else -> stringResource(Res.string.see_bill)
                        },
                    ) { app.pickDone() }
                    if (screen.amending && bill.people.size > 1) Link(
                        if (me) stringResource(Res.string.remove_you) else stringResource(Res.string.remove_person, person.name),
                        Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center,
                    ) { app.pickerLeaves() }
                }
            },
        ) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 2.dp), rememberLazyListState()) {
                item { QuickLine(app, bill, person.id) }
                items(bill.lines, key = { it.id }) { PickLine(app, bill, it, person.id) }
                item {
                    Column(
                        Modifier.padding(top = 8.dp, bottom = 16.dp).padding(horizontal = 8.dp).fillMaxWidth().dashedLine(colors.dash, top = true).padding(top = 10.dp),
                        Arrangement.spacedBy(6.dp),
                    ) {
                        for (c in bill.charges) Row { Printed(app.label(c), Modifier.weight(1f), color = colors.faded); Printed(app.money.text(c.amount), color = colors.faded) }
                        Row { Printed(stringResource(Res.string.total), Modifier.weight(1f)); Printed(app.money.text(bill.total), bold = true) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckBox(on: Boolean) = Box(Modifier.size(28.dp, 26.dp), Alignment.Center) {
    if (on) Tick() else Box(Modifier.size(18.dp).border(1.5.dp, colors.box))
}

/** Everything, or the same as someone before. */
@Composable
private fun QuickLine(app: App, bill: Bill, person: Int) = Row(
    Modifier.padding(horizontal = 8.dp).fillMaxWidth().dashedLine(colors.dash), Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    val all = app.hasAll(person)
    Row(
        Modifier.tap(role = Role.Checkbox) { app.toggleAll() }.heightIn(min = 48.dp).semantics { toggleableState = if (all) ToggleableState.On else ToggleableState.Off }.padding(end = 24.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) { CheckBox(all); Say(stringResource(Res.string.everything), weight = FontWeight.SemiBold) }
    val previous = app.previous
    if (previous != null) Link(stringResource(Res.string.same_as, called(previous)), Modifier.weight(1f, fill = false).padding(bottom = 1.dp), 15.5f, align = Alignment.CenterEnd) { app.copyPrevious() }
}

@Composable
private fun PickLine(app: App, bill: Bill, line: Line, person: Int) {
    val shares = bill.sharesOf(line)
    val mine = shares[person] ?: 0
    val on = mine > 0
    val help = whoElse(bill, line, person, mine)
    Column(Modifier.fillMaxWidth().tap(role = Role.Checkbox) { app.toggle(line.id) }.semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off }.padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
            CheckBox(on)
            Printed(line.name, Modifier.padding(start = 9.dp).weight(1f), bold = on, lines = 2)
            if (on) Shares(app, line, mine)
            // Always in the same place, whatever there is to its left.
            Printed(app.money.text(line.amount), Modifier.widthIn(min = 74.dp), align = TextAlign.End, lines = 1)
        }
        if (help.isNotEmpty()) Say(help, Modifier.offset(y = (-9).dp).padding(start = 37.dp), 13.5f, colors.faded, lines = 1)
    }
}

/** A plus. With more than one share, also a minus and the number between them, without moving the plus. */
@Composable
private fun Shares(app: App, line: Line, mine: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (mine > 1) {
        Step(Icon.MINUS, stringResource(Res.string.fewer, line.name)) { app.moreShares(line.id, -1) }
        val label = pluralStringResource(Res.plurals.shares, mine, mine)
        Written("$mine", Modifier.widthIn(min = 20.dp).semantics { contentDescription = label }, 27f, align = TextAlign.Center)
    }
    Step(Icon.PLUS, stringResource(Res.string.more, line.name)) { app.moreShares(line.id, 1) }
}

@Composable
private fun Step(icon: Icon, label: String, action: () -> Unit) = Box(Modifier.size(42.dp, 46.dp).tap(label, action = action).semantics { contentDescription = label }, Alignment.Center) {
    Box(Modifier.size(23.dp).border(1.5.dp, colors.pen, CircleShape), Alignment.Center) { Drawing(icon, size = 19.dp, color = colors.pen) }
}

@Composable
private fun whoElse(bill: Bill, line: Line, person: Int, mine: Int): String {
    if (line.everyone) return stringResource(Res.string.among_all)
    val shares = bill.sharesOf(line)
    val others = bill.people.filter { it.id != person && it.id in shares }
    if (others.isEmpty()) return if (mine > 1) pluralStringResource(Res.plurals.shares, mine, mine) else ""
    val count = shares.values.any { it > 1 }
    val names = joined(others.map { p -> called(p) + if (count) " (${shares[p.id]})" else "" })
    val me = others.any { it.isMe }
    return when {
        mine > 0 -> stringResource(Res.string.took_also, names)
        others.size == 1 && me -> stringResource(Res.string.took_you) + if (count) " (${shares[others[0].id]})" else ""
        others.size == 1 -> stringResource(Res.string.took_one, names)
        me -> stringResource(Res.string.took_many_you, names)
        else -> stringResource(Res.string.took_many, names)
    }
}

/** What nobody took. */
@Composable
fun RestScreen(app: App) {
    val bill = app.state.bill ?: return
    val pending = remember(bill) { Split(bill).pendingLines }
    Page(
        header = {
            TopBar(app, stringResource(Res.string.last_step))
            Title(stringResource(Res.string.rest_title), Modifier.padding(bottom = 0.dp))
            Say(stringResource(Res.string.rest_help), Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp), 14.5f, colors.faded, align = TextAlign.Center)
        },
        footer = {
            Footer(app) { MainButton(stringResource(if (pending.any { !it.rest.isNullOrEmpty() }) Res.string.split_anyway else Res.string.share_all)) { app.shareRest() } }
        },
        over = {
            OnTop(app) { seen, overlay ->
                val line = (overlay as? Overlay.WhoTook)?.let { seen.state.bill?.line(it.line) }
                if (line != null) Sheet(stringResource(Res.string.whose, line.product), { seen.show(null) }) {
                    val chosen = line.rest.orEmpty()
                    Choice(stringResource(Res.string.among_all), chosen.isEmpty(), stringResource(Res.string.among_all), Modifier.fillMaxWidth().heightIn(min = 48.dp)) { seen.giveTo(line.id, null) }
                    for (row in bill.people.chunked(3)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        for (p in row) Choice(p.name, p.id in chosen, p.name, Modifier.weight(1f).heightIn(min = 48.dp)) { seen.giveTo(line.id, p.id) }
                        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                    }
                    MainButton(stringResource(Res.string.done)) { seen.show(null) }
                }
            }
        },
    ) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 6.dp)) {
            items(pending, key = { it.id }) { line ->
                Row(Modifier.fillMaxWidth().tap { app.show(Overlay.WhoTook(line.id)) }.heightIn(min = 54.dp).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Printed(line.name, lines = 2); Printed(app.money.text(line.amount), size = 12.5f, color = colors.faded) }
                    val names = bill.people.filter { it.id in line.rest.orEmpty() }.map { it.name }
                    Say(if (names.isEmpty()) stringResource(Res.string.among_all) else joined(names), Modifier.widthIn(max = 170.dp).padding(start = 10.dp), 14.5f, colors.pen, FontWeight.SemiBold, lines = 1)
                    Box(Modifier.width(18.dp)) { Drawing(Icon.DOWN, size = 18.dp, color = colors.pen) }
                }
            }
        }
    }
}
