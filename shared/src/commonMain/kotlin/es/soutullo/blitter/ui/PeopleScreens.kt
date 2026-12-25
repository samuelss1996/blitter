package es.soutullo.blitter.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.res.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun NamesScreen(app: App, platform: Platform) {
    val s = app.state
    val bill = s.bill ?: return
    val focus = LocalFocusManager.current
    var current by remember { mutableStateOf<Int?>(null) }
    val keyboard = platform.keyboardTakesRoom()
    // Leaving a line removes it if it is empty and tells apart the repeated names.
    LaunchedEffect(current, app) { if (current == null) { delay(180); app.tidyPeople() } }
    val count = bill.people.count { it.name.isNotBlank() }
    val writing = bill.people.firstOrNull { it.id == current }?.name?.trim().orEmpty()

    Page(
        stringResource(Res.string.who_title),
        header = {
            TopBar(app, "${bill.name} · ${app.money.text(bill.total)}")
            Folding(!keyboard) { Title(stringResource(Res.string.who_title)) }
        },
        footer = {
            Swapping(keyboard) { typing ->
                if (typing) Suggestions(app, writing) { name -> current.let { if (it != null) app.completePerson(it, name) else app.togglePerson(name) } }
                else Footer(app) {
                    MainButton(if (count == 0) stringResource(Res.string.start) else pluralStringResource(Res.plurals.start_with, count, count), enabled = count > 0) { app.startPicking() }
                }
            }
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 2.dp).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)) {
            NameList(bill.people, bill.nextId) { place, id, person, modifier ->
                NameLine(
                    app, place, person, first = place == bill.people.size, id = id, current = id != null && current == id, modifier = modifier,
                    onFocus = { on -> if (on) current = id else if (current == id) current = null },
                    onNext = { if (person?.name.isNullOrBlank()) focus.clearFocus() else app.focusOn(bill.people.getOrNull(place + 1)?.let { Focus.Name(it.id) } ?: Focus.NextPerson) },
                )
            }
            Folding(!keyboard, below = true) { Recent(app) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Two columns of five lines, read downwards. From the eleventh on, below, without moving the others. With big letters, only one column. */
@Composable
private fun NameList(people: List<Person>, nextId: Int, line: @Composable (Int, Int?, Person?, Modifier) -> Unit) {
    val total = maxOf(10, people.size + 1)
    val big = bigLetters()
    val order = if (big) (0..people.size).toList() else (0 until 5).flatMap { listOf(it, it + 5) } + (10 until total)
    Column(Modifier.growing().semantics { isTraversalGroup = true }) {
        for (pair in order.chunked(if (big) 1 else 2)) key(pair.first()) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) {
                for (place in pair) {
                    val person = people.getOrNull(place)
                    val id = person?.id ?: nextId.takeIf { place == people.size }
                    key(id ?: -place) { line(place, id, person, Modifier.weight(1f)) }
                }
                if (pair.size == 1 && !big) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun NameLine(
    app: App, place: Int, person: Person?, first: Boolean, id: Int?, current: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit, onNext: () -> Unit,
) {
    val label = stringResource(Res.string.person_number, place + 1)
    Row(
        modifier.height(tall(46.dp, 34f)).then(if (current) Modifier.solidLine(colors.pen) else Modifier.dashedLine(colors.lightDash))
            // Screen readers go from one person to the next, and not through the empty lines.
            .then(if (id == null) Modifier.clearAndSetSemantics { }.tap { app.focusOn(Focus.NextPerson) } else Modifier.semantics { isTraversalGroup = true; traversalIndex = place.toFloat() }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Printed("${place + 1}", Modifier.width(grown(22.dp)).clearAndSetSemantics { }, 12f, colors.faded, align = TextAlign.End, lines = 1)
        Spacer(Modifier.width(8.dp))
        if (id != null) {
            val letters = LocalLetters.current
            Field(
                person?.name.orEmpty(), { app.typePerson(id, it) }, letters.written(30f, colors.pen, 34f), label, Modifier.weight(1f).height(tall(44.dp, 34f)),
                hint = if (first) stringResource(Res.string.name) else "", hintStyle = letters.written(24f, colors.hint), capital = KeyboardCapitalization.Words,
                onAction = onNext, wanted = app.state.focus.let { it == Focus.Name(id) || first && it == Focus.NextPerson }, onWanted = app::focused, onFocus = onFocus,
            )
            FoldingInLine(current && person != null) { IconButton(Icon.CLOSE, stringResource(Res.string.remove_name), Modifier.width(38.dp), colors.faded, 18.dp) { app.removePerson(id) } }
        }
    }
}

/** Recent names over the keyboard: only the ones that start like what is being written. */
@Composable
private fun Suggestions(app: App, writing: String, pick: (String) -> Unit) {
    val people = app.state.bill?.people.orEmpty()
    val names = (app.state.recents.last + app.state.recents.all).distinct()
        .filter { n -> people.none { it.name.trim().equals(n, ignoreCase = true) } && plain(n).startsWith(plain(writing)) }.take(20)
    Folding(names.isNotEmpty(), below = true) { Names(whileOn(names.isNotEmpty(), names), pick) }
}

@Composable
private fun Names(names: List<String>, pick: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().dashedLine(colors.lightDash, top = true).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { for (n in names) Box(Modifier.tap { pick(n) }.heightIn(min = 50.dp).padding(horizontal = 12.dp), Alignment.Center) { Printed(n, size = 16.5f, lines = 1) } }
}

@Composable
private fun Recent(app: App) = Column(Modifier.growing()) {
    val people = app.state.bill?.people.orEmpty()
    val all = app.state.recents.all
    // The user alone is not a group.
    val last = app.state.recents.last.takeIf { it.any { name -> name != app.words.me } }.orEmpty()
    val others = all.filter { it !in last }
    if (last.isNotEmpty()) {
        Heading(stringResource(Res.string.last_time)) {
            Link(stringResource(if (app.allFromLastTime) Res.string.remove_all else Res.string.add_all)) { app.toggleLastTime() }
        }
        NameGrid(app, last, people) { app.togglePerson(it) }
    }
    Heading(if (others.isEmpty()) "" else stringResource(if (last.isEmpty()) Res.string.recents else Res.string.other_recents)) {
        Link(stringResource(Res.string.unnamed)) { app.addUnnamed() }
    }
    NameGrid(app, others, people) { app.togglePerson(it) }
}

@Composable
private fun Heading(text: String, right: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Say(text, Modifier.weight(1f), 14f, colors.faded); right()
}

/** Columns of names. The ones already in the bill stay in their place, in grey. A long press forgets one. */
@Composable
private fun NameGrid(app: App, names: List<String>, people: List<Person>, pick: (String) -> Unit) {
    val forget = stringResource(Res.string.forget)
    val columns = if (bigLetters()) 2 else 3
    for (row in names.chunked(columns)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        for (n in row) {
            val used = people.any { it.name.trim().equals(n, ignoreCase = true) }
            Box(
                Modifier.weight(1f).tap(role = Role.Checkbox, longLabel = forget, onLong = { app.forget(n) }) { pick(n) }
                    .heightIn(min = 44.dp).semantics { toggleableState = ToggleableState(used) },
                Alignment.CenterStart,
            ) { Printed(n, size = 16.5f, color = if (used) colors.used else colors.ink, lines = 1) }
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
            val recents = app.state.recents.all.filter { n -> bill.people.none { it.name.equals(n, ignoreCase = true) } && plain(n).startsWith(plain(name.trim())) }
            if (recents.isNotEmpty()) {
                Heading(stringResource(Res.string.recents)) { Spacer(Modifier.height(48.dp)) }
                NameGrid(app, recents, emptyList()) { app.addLate(it) }
            }
        }
    }
}
