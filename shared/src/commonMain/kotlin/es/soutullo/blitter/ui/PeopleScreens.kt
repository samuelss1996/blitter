package es.soutullo.blitter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Focus
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.fill
import es.soutullo.blitter.app.plain
import es.soutullo.blitter.data.Known
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.res.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun NamesScreen(app: App, platform: Platform) {
    val s = app.state
    val bill = s.bill ?: return
    val focus = LocalFocusManager.current
    /** The line of the list that has the cursor. */
    var current by remember { mutableStateOf<Int?>(null) }
    /** The line to add has the cursor. */
    var adder by remember { mutableStateOf(false) }
    /** Who is being written in the line to add. Written is already in the bill, but stays there until added or left. */
    var adding by remember { mutableStateOf<Int?>(null) }
    val keyboard = platform.keyboardTakesRoom()
    // Leaving a line removes it if it is empty and tells apart the repeated names.
    val left = current == null && !adder && s.focus == null
    LaunchedEffect(left, app) { if (left) app.tidyPeople() }
    val count = bill.people.count { app.nameOf(it).isNotBlank() }
    val new = adding?.let { id -> bill.people.firstOrNull { it.id == id } }
    val writing = (if (adder) new else bill.people.firstOrNull { it.id == current })?.let { app.nameOf(it).trim() }.orEmpty()
    // The same line goes on: once added, the next one is written there.
    val added = { adding = null }

    Page(
        stringResource(Res.string.who_title),
        header = {
            TopBar(app, "${app.nameOf(bill)} · ${app.money.text(bill.total)}")
            Folding(!keyboard) { Title(stringResource(Res.string.who_title)) }
        },
        footer = {
            Swapping(keyboard) { typing ->
                if (typing) Suggestions(app, writing) { who ->
                    if (adder) { app.completePerson(adding ?: bill.nextId, who); added() }
                    else current.let { if (it != null) app.completePerson(it, who) else app.togglePerson(who) }
                }
                else Footer(app) {
                    MainButton(if (count == 0) stringResource(Res.string.start) else pluralStringResource(Res.plurals.start_with, count, count), enabled = count > 0) { app.startPicking() }
                }
            }
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 2.dp).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)) {
            val listed = bill.people.filter { it.id != new?.id }
            // In two columns, smaller, so that long names are still seen.
            val size = if (listed.size > 5 && !bigLetters()) 25f else 30f
            NameList(listed) { place, person, modifier ->
                NameLine(
                    app, place, person, size, modifier,
                    onFocus = { on -> if (on) current = person.id else if (current == person.id) current = null },
                    onNext = { if (app.nameOf(person).isBlank()) focus.clearFocus() else app.focusOn(listed.getOrNull(place + 1)?.let { Focus.Name(it.id) } ?: Focus.NextPerson) },
                )
            }
            AddLine(
                app, place = listed.size, person = new,
                onText = { text ->
                    val id = adding ?: bill.nextId.also { if (text.isNotBlank()) adding = it }
                    app.typePerson(id, text)
                },
                onAdd = {
                    if (new == null || app.nameOf(new).isBlank()) {
                        // Whoever was writing goes on where they were, or in this line if theirs is gone. Without a cursor, no keyboard comes.
                        val was = current
                        val writing = adder || was != null
                        app.addUnnamed()
                        if (writing) app.focusOn(was?.takeIf { id -> app.state.bill?.people?.any { it.id == id } == true }?.let { Focus.Name(it) } ?: Focus.NextPerson)
                    } else added()
                },
                onNext = { if (new == null || app.nameOf(new).isBlank()) focus.clearFocus() else added() },
                onFocus = { on -> adder = on; if (!on) added() },
            )
            Folding(!keyboard, below = true) { Recent(app) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** One column that grows with each name and, from the sixth on, two, read across. With big letters, always one. */
@Composable
private fun NameList(people: List<Person>, line: @Composable (Int, Person, Modifier) -> Unit) {
    val columns = if (people.size > 5 && !bigLetters()) 2 else 1
    Column(Modifier.growing().semantics { isTraversalGroup = true }) {
        for (row in people.indices.chunked(columns)) key(people[row.first()].id) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
                for (place in row) key(people[place].id) { line(place, people[place], Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Someone already in the list: their name can still be written over, and they can be removed. */
@Composable
private fun NameLine(app: App, place: Int, person: Person, size: Float, modifier: Modifier, onFocus: (Boolean) -> Unit, onNext: () -> Unit) {
    var on by remember { mutableStateOf(false) }
    val name = app.nameOf(person)
    val label = stringResource(Res.string.person_number, place + 1)
    Row(
        modifier.height(tall(46.dp, 34f)).then(if (on) Modifier.solidLine(colors.pen) else Modifier.solidLine(colors.hairline, 1.dp))
            .semantics { isTraversalGroup = true; traversalIndex = place.toFloat() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Printed("${place + 1}", Modifier.width(grown(20.dp)).clearAndSetSemantics { }, 12f, colors.faded, align = TextAlign.End, lines = 1)
        Spacer(Modifier.width(8.dp))
        val letters = LocalLetters.current
        Field(
            name, { app.typePerson(person.id, it) }, letters.written(size, colors.pen, 34f), label, Modifier.weight(1f).height(tall(44.dp, 34f)),
            capital = KeyboardCapitalization.Words, onAction = onNext, wanted = app.state.focus == Focus.Name(person.id), onWanted = app::focused,
            onFocus = { on = it; onFocus(it) },
        )
        val remove = if (person.isMe) stringResource(Res.string.remove_you) else stringResource(Res.string.remove_person, name.trim().ifEmpty { label })
        IconButton(Icon.CLOSE, remove, Modifier.width(38.dp), colors.faded, 18.dp) { app.removePerson(person.id) }
    }
}

/**
 * The only empty line, always below the list, to add someone. What is written already counts, as in the other lines. Its button adds
 * without a name while it is empty, and adds what is written otherwise, and the next name is written in the same line.
 */
@Composable
private fun AddLine(app: App, place: Int, person: Person?, onText: (String) -> Unit, onAdd: () -> Unit, onNext: () -> Unit, onFocus: (Boolean) -> Unit) {
    val text = person?.let { app.nameOf(it) }.orEmpty()
    val empty = text.isBlank()
    val letters = LocalLetters.current
    val big = bigLetters()
    val button = @Composable { Link(stringResource(if (empty) Res.string.unnamed else Res.string.add), Modifier.padding(start = 8.dp).widthIn(max = 170.dp), action = onAdd) }
    Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Row(Modifier.fillMaxWidth().height(tall(48.dp, 34f)).solidLine(colors.pen), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(grown(20.dp)), Alignment.CenterEnd) { Drawing(Icon.PENCIL, size = 18.dp, color = colors.pen) }
            Spacer(Modifier.width(8.dp))
            Field(
                text, onText, letters.written(30f, colors.pen, 34f), stringResource(Res.string.person_number, place + 1), Modifier.weight(1f).height(tall(46.dp, 34f)),
                hint = stringResource(Res.string.name), hintStyle = letters.written(24f, colors.hint), capital = KeyboardCapitalization.Words,
                onAction = onNext, wanted = app.state.focus == Focus.NextPerson, onWanted = app::focused, onFocus = onFocus,
            )
            if (!big) button()
        }
        // With big letters, the field would have no room beside it.
        if (big) Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) { button() }
    }
}

/** Recent names over the keyboard: only the ones that start like what is being written. */
@Composable
private fun Suggestions(app: App, writing: String, pick: (Known) -> Unit) {
    val names = (app.state.recents.last + app.state.recents.all).distinct()
        .filter { who -> app.nameOf(who).let { app.find(it) == null && plain(it).startsWith(plain(writing)) } }.take(20)
    Folding(names.isNotEmpty(), below = true) { Names(app, whileOn(names.isNotEmpty(), names), pick) }
}

@Composable
private fun Names(app: App, names: List<Known>, pick: (Known) -> Unit) {
    Row(
        Modifier.fillMaxWidth().dashedLine(colors.lightDash, top = true).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { for (n in names) Box(Modifier.tap { pick(n) }.heightIn(min = 50.dp).padding(horizontal = 12.dp), Alignment.Center) { Printed(app.nameOf(n), size = 16.5f, lines = 1) } }
}

@Composable
private fun Recent(app: App) = Column(Modifier.growing()) {
    val all = app.state.recents.all
    // The user alone is not a group.
    val last = app.state.recents.last.takeIf { it.any { who -> !who.isMe } }.orEmpty()
    val others = all.filter { it !in last }
    if (last.isNotEmpty()) {
        Heading(stringResource(Res.string.last_time)) {
            Link(stringResource(if (app.allFromLastTime) Res.string.remove_all else Res.string.add_all)) { app.toggleLastTime() }
        }
        Chips(app, last) { app.togglePerson(it) }
    }
    if (others.isNotEmpty()) {
        Heading(stringResource(if (last.isEmpty()) Res.string.recents else Res.string.other_recents)) { Spacer(Modifier.height(48.dp)) }
        Chips(app, others) { app.togglePerson(it) }
    }
}

/** Recent names to put or take away. The ones in the bill are marked and stay in their place. A long press forgets one. */
@Composable
private fun Chips(app: App, names: List<Known>, pick: (Known) -> Unit) {
    val forget = stringResource(Res.string.forget)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        for (n in names) {
            val on = app.find(app.nameOf(n)) != null
            Row(
                Modifier.widthIn(max = 240.dp).tap(role = Role.Checkbox, longLabel = forget, onLong = { app.forget(n) }) { pick(n) }
                    .semantics { toggleableState = ToggleableState(on) }
                    .background(if (on) colors.editing else Color.Transparent, Soft).border(1.5.dp, if (on) colors.pen else colors.lightDash, Soft)
                    .heightIn(min = 44.dp).padding(start = if (on) 8.dp else 12.dp, end = 12.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
            ) {
                if (on) Tick(Modifier.size(18.dp))
                Printed(app.nameOf(n), size = 16.5f, color = if (on) colors.pen else colors.ink, lines = 1)
            }
        }
    }
}

@Composable
private fun Heading(text: String, right: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Say(text, Modifier.weight(1f), 14f, colors.faded); right()
}

/** Columns of names. The ones already in the bill stay in their place, in grey. A long press forgets one. */
@Composable
private fun NameGrid(app: App, names: List<Known>, pick: (Known) -> Unit) {
    val forget = stringResource(Res.string.forget)
    val columns = if (bigLetters()) 2 else 3
    for (row in names.chunked(columns)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        for (n in row) {
            val used = app.find(app.nameOf(n)) != null
            Box(
                Modifier.weight(1f).tap(role = Role.Checkbox, longLabel = forget, onLong = { app.forget(n) }) { pick(n) }
                    .heightIn(min = 44.dp).semantics { toggleableState = ToggleableState(used) },
                Alignment.CenterStart,
            ) { Printed(app.nameOf(n), size = 16.5f, color = if (used) colors.used else colors.ink, lines = 1) }
        }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
fun AddPersonScreen(app: App) {
    val bill = app.state.bill ?: return
    var name by remember { mutableStateOf("") }
    val letters = LocalLetters.current
    var ready by remember { mutableStateOf(true) }
    Page(
        stringResource(Res.string.add_person),
        header = {
            TopBar(app, stringResource(Res.string.add_person))
            Title(stringResource(Res.string.who_else))
        },
        footer = { Footer(app) { MainButton(stringResource(Res.string.next)) { app.addLate(name) } } },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 2.dp).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp)) {
            Field(
                name, { name = it.take(24) }, letters.written(30f, colors.pen, 34f), stringResource(Res.string.name), Modifier.fillMaxWidth().height(tall(54.dp, 34f)).solidLine(colors.pen),
                hint = app.words.person.fill("${bill.people.size + 1}"), hintStyle = letters.written(30f, colors.hint, 34f), capital = KeyboardCapitalization.Words, action = ImeAction.Done,
                onAction = { app.addLate(name) }, wanted = ready, onWanted = { ready = false },
            )
            val recents = app.state.recents.all.filter { who -> app.nameOf(who).let { app.find(it) == null && plain(it).startsWith(plain(name.trim())) } }
            if (recents.isNotEmpty()) {
                Heading(stringResource(Res.string.recents)) { Spacer(Modifier.height(48.dp)) }
                NameGrid(app, recents) { app.addLate(app.nameOf(it)) }
            }
        }
    }
}
