package es.soutullo.blitter.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import es.soutullo.blitter.model.toSplit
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
    val pending = remember(bill) { !Split(bill).isComplete }
    // Each person starts at the top of the list.
    key(person.id) {
        val title = if (me) stringResource(Res.string.took_title_you) else stringResource(Res.string.took_title, app.nameOf(person))
        // Most things are shared equally, so the buttons for the rest are only seen when asked for.
        var counting by rememberSaveable { mutableStateOf(false) }
        Page(
            title,
            header = {
                if (screen.amending) TopBar(app, stringResource(Res.string.correct))
                else TopBar(app, stringResource(Res.string.turn, screen.index + 1, bill.people.size), stringResource(Res.string.turn_spoken, screen.index + 1, bill.people.size))
                Title(title)
            },
            footer = {
                Footer(app) {
                    Folding(bill.people.size > 1 && bill.lines.any { app.has(it, person.id) }) {
                        Swapping(counting, Modifier.fillMaxWidth()) {
                            Link(stringResource(if (it) Res.string.hide_shares else Res.string.say_shares), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { counting = !it }
                        }
                    }
                    MainButton(
                        when {
                            screen.amending -> stringResource(Res.string.done)
                            next != null -> if (next.isMe) stringResource(Res.string.next_you) else stringResource(Res.string.next_person, app.nameOf(next))
                            pending -> stringResource(Res.string.see_rest)
                            else -> stringResource(Res.string.see_bill)
                        },
                    ) { app.pickDone() }
                }
            },
            over = { OnTop(app) { seen, overlay -> if (overlay == Overlay.SameAs) SameAsSheet(seen, bill) } },
        ) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 2.dp), rememberLazyListState()) {
                item { QuickLine(app, bill, person.id) }
                items(bill.lines, key = { it.id }) { PickLine(app, bill, it, person.id, counting) }
                item {
                    Column(
                        Modifier.padding(top = 8.dp, bottom = 16.dp).padding(horizontal = 8.dp).fillMaxWidth().dashedLine(colors.dash, top = true).padding(top = 10.dp),
                        Arrangement.spacedBy(6.dp),
                    ) {
                        for (c in bill.charges) Row(Modifier.semantics(mergeDescendants = true) { }) { Printed(app.label(c), Modifier.weight(1f), color = colors.faded); Printed(app.money.text(c.amount), color = colors.faded) }
                        Row(Modifier.semantics(mergeDescendants = true) { }) { Printed(stringResource(Res.string.total), Modifier.weight(1f)); Printed(app.money.text(bill.total), bold = true) }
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
        Modifier.tap(role = Role.Checkbox) { app.toggleAll() }.heightIn(min = 48.dp).semantics { toggleableState = ToggleableState(all) }.padding(end = 24.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) { CheckBox(all); Say(stringResource(Res.string.everything), weight = FontWeight.SemiBold) }
    val examples = app.examples
    if (examples.isNotEmpty()) Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
        Link(stringResource(Res.string.same_as, app.called(examples[0])), Modifier.weight(1f, fill = false).padding(bottom = 1.dp), 15.5f, align = Alignment.CenterEnd) { app.copy(examples[0]) }
        if (examples.size > 1) IconButton(Icon.DOWN, stringResource(Res.string.same_as_who), Modifier.width(38.dp), colors.pen, 22.dp) { app.show(Overlay.SameAs) }
    }
}

/** Everyone that can be copied, with what they took. */
@Composable
private fun BoxScope.SameAsSheet(app: App, bill: Bill) = Sheet(stringResource(Res.string.same_as_who), { app.show(null) }, ticket = false) {
    Column {
        for (p in app.examples) {
            val same = app.isSameAs(p)
            Row(
                Modifier.fillMaxWidth().tap { if (same) app.show(null) else app.copy(p) }.semantics(mergeDescendants = true) { selected = same }.solidLine(colors.hairline, 1.dp).heightIn(min = 58.dp).padding(vertical = 6.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Written(app.nameOf(p), Modifier.weight(0.4f), 27f, lines = 1)
                Say(joined(bill.lines.filter { p.id in it.shares }.map(app::nameOf)), Modifier.weight(0.6f), 14f, colors.faded, lines = 2)
            }
        }
    }
    Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { app.show(null) }
}

@Composable
private fun PickLine(app: App, bill: Bill, line: Line, person: Int, counting: Boolean) {
    val shares = bill.sharesOf(line)
    val mine = shares[person] ?: 0
    val on = mine > 0
    val help = app.whoElse(bill, line, person, mine, counting)
    val big = bigLetters()
    Column(Modifier.fillMaxWidth().tap(role = Role.Checkbox) { app.toggle(line.id) }.semantics { toggleableState = ToggleableState(on) }.padding(horizontal = 8.dp, vertical = if (big) 7.dp else 0.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
            CheckBox(on)
            Column(Modifier.padding(start = 9.dp).weight(1f)) {
                // In one line, or it would break in two when the shares appear.
                Printed(app.nameOf(line), bold = on, lines = if (big) 2 else 1)
                if (big) Printed(app.money.text(line.amount), color = colors.faded, lines = 1)
            }
            Beside(on && counting) { Shares(app, line, whileOn(on, mine)) }
            // Always in the same place, whatever there is to its left.
            if (!big) Printed(app.money.text(line.amount), Modifier.widthIn(min = 74.dp), align = TextAlign.End, lines = 1)
        }
        FoldingWhole(help.isNotEmpty()) {
            Say(whileOn(help.isNotEmpty(), help), Modifier.offset(y = if (big) 0.dp else (-9).dp).padding(start = 37.dp), 13.5f, colors.faded, lines = if (big) 2 else 1)
        }
    }
}

/** How many shares, between a minus and a plus. There is always one: to have none, it is unmarked. */
@Composable
private fun Shares(app: App, line: Line, mine: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
    val shares = pluralStringResource(Res.plurals.shares, mine, mine)
    Step(Icon.MINUS, stringResource(Res.string.fewer, app.nameOf(line)), shares, mine > 1) { app.moreShares(line.id, -1) }
    Written("$mine", Modifier.widthIn(min = 20.dp).clearAndSetSemantics { }, 27f, align = TextAlign.Center)
    Step(Icon.PLUS, stringResource(Res.string.more, app.nameOf(line)), shares) { app.moreShares(line.id, 1) }
}

/** When it is not [useful] it can still be tapped, or the tap would unmark the product. */
@Composable
private fun Step(icon: Icon, label: String, shares: String, useful: Boolean = true, action: () -> Unit) = Box(
    Modifier.size(42.dp, 46.dp).tap(label) { if (useful) action() }.semantics { stateDescription = shares; if (!useful) disabled() }, Alignment.Center,
) {
    val color = if (useful) colors.pen else colors.box
    Box(Modifier.size(23.dp).border(1.5.dp, color, CircleShape), Alignment.Center) { Drawing(icon, size = 19.dp, color = color) }
}

/** How much this [person] took, if it is not one share or is already seen by [counting], and who else did. */
@Composable
private fun App.whoElse(bill: Bill, line: Line, person: Int, mine: Int, counting: Boolean): String {
    if (line.everyone) return stringResource(Res.string.among_all)
    val shares = bill.sharesOf(line)
    val others = bill.sharers.filter { it.id != person && it.id in shares }
    val own = if (mine > 1 && !counting) pluralStringResource(Res.plurals.shares, mine, mine) else ""
    if (others.isEmpty()) return own
    val count = shares.values.any { it > 1 }
    val names = joined(others.map { p -> called(p) + if (count) " (${shares[p.id]})" else "" })
    val me = others.any { it.isMe }
    return when {
        mine > 0 -> (if (own.isEmpty()) "" else "$own · ") + stringResource(Res.string.took_also, names)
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
    val split = remember(bill) { Split(bill) }
    val pending = split.pendingLines
    val gone = split.pendingGone
    val title = stringResource(Res.string.rest_title)
    Page(
        title,
        header = {
            val leaving = (app.state.screen as? Screen.Rest)?.leaving?.person
            TopBar(app, if (leaving == null) stringResource(Res.string.last_step) else app.outOfTheBill(leaving))
            Title(title, Modifier.padding(bottom = 0.dp))
            // How much, and nothing else: what each line does is said by the line.
            split.toSplit?.let { Say(stringResource(Res.string.rest_amount, app.money.text(it)), Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp), 17f, weight = FontWeight.SemiBold, align = TextAlign.Center) }
        },
        footer = {
            val chosen = pending.any { !it.rest.isNullOrEmpty() } || gone.any { it.payers.isNotEmpty() }
            Footer(app) { MainButton(stringResource(if (chosen) Res.string.split_anyway else if (pending.isEmpty()) Res.string.share_all_others else Res.string.share_all)) { app.shareRest() } }
        },
        over = {
            OnTop(app) { seen, overlay ->
                val now = seen.state.bill
                when (overlay) {
                    is Overlay.WhoTook -> now?.line(overlay.line)?.let { line ->
                        WhoSheet(seen, now, stringResource(Res.string.whose, app.productOf(line)), stringResource(Res.string.among_all), line.rest.orEmpty()) { seen.giveTo(line.id, it) }
                    }
                    is Overlay.WhoPays -> now?.gone?.firstOrNull { it.person.id == overlay.person }?.let { (person, payers) ->
                        val question = if (person.isMe) stringResource(Res.string.who_pays_you) else stringResource(Res.string.who_pays, app.nameOf(person))
                        WhoSheet(seen, now, question, stringResource(Res.string.among_others), payers) { seen.paysFor(person.id, it) }
                    }
                    else -> {}
                }
            }
        },
    ) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 6.dp)) {
            items(gone, key = { it.person.id }) { g ->
                val products = bill.lines.count { g.person.id in bill.sharesOf(it) }
                val what = stringResource(Res.string.products_and_amount, pluralStringResource(Res.plurals.products, products, products), app.money.text(split.owes(g)))
                LeftRow(app, app.leftBy(g.person), what, bill, g.payers, stringResource(Res.string.among_others)) { app.show(Overlay.WhoPays(g.person.id)) }
            }
            items(pending, key = { it.id }) { line ->
                LeftRow(app, app.nameOf(line), app.money.text(line.amount), bill, line.rest.orEmpty(), stringResource(Res.string.among_all)) { app.show(Overlay.WhoTook(line.id)) }
            }
        }
    }
}

/** Something nobody has yet, and who is going to have it. */
@Composable
private fun LeftRow(app: App, name: String, about: String, bill: Bill, chosen: List<Int>, nobody: String, onTap: () -> Unit) {
    val names = bill.people.filter { it.id in chosen }.map { app.nameOf(it) }
    val who = if (names.isEmpty()) nobody else joined(names)
    val big = bigLetters()
    Row(Modifier.fillMaxWidth().tap(action = onTap).heightIn(min = 54.dp).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Printed(name, lines = 2); Printed(about, size = 12.5f, color = colors.faded); if (big) Say(who, size = 14.5f, color = colors.pen, weight = FontWeight.SemiBold, lines = 2) }
        if (!big) Say(who, Modifier.widthIn(max = 170.dp).padding(start = 10.dp), 14.5f, colors.pen, FontWeight.SemiBold, lines = 1)
        Box(Modifier.width(18.dp)) { Drawing(Icon.DOWN, size = 18.dp, color = colors.pen) }
    }
}

/** Choosing one or several people, or [nobody] in particular. */
@Composable
private fun BoxScope.WhoSheet(app: App, bill: Bill, title: String, nobody: String, chosen: List<Int>, choose: (Int?) -> Unit) = Sheet(title, { app.show(null) }) {
    val columns = if (bigLetters()) 2 else 3
    Choice(nobody, chosen.isEmpty(), Modifier.fillMaxWidth().heightIn(min = 48.dp)) { choose(null) }
    for (row in bill.people.chunked(columns)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for (p in row) Choice(app.nameOf(p), p.id in chosen, Modifier.weight(1f).heightIn(min = 48.dp), several = true) { choose(p.id) }
        repeat(columns - row.size) { Box(Modifier.weight(1f)) }
    }
    MainButton(stringResource(Res.string.done)) { app.show(null) }
}
