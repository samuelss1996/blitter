package es.soutullo.blitter.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Focus
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.Own
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.model.percentText
import es.soutullo.blitter.model.toSplit
import es.soutullo.blitter.res.*
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** "Tip 10%", or only "Tip" if it is a fixed amount. */
@Composable
fun App.tipName(bill: Bill) = if (bill.tip.fixed != null) stringResource(Res.string.tip) else stringResource(Res.string.tip_percent, percent(bill.tip.percent))

@Composable
fun SummaryScreen(app: App, platform: Platform) {
    val s = app.state
    val bill = s.bill ?: return
    val money = app.money
    val split = remember(bill) { Split(bill) }
    // The bill costs the same even if something has no one yet.
    val whole = split.whole
    val sharing = rememberSharing(app, platform)
    // Nothing is shared while something is still to be split: the button takes there instead.
    val share: (Int?) -> Unit = { if (split.toSplit == null) sharing(it) }
    Page(
        stringResource(Res.string.bill_title),
        background = colors.desk,
        header = {
            TopBar(app, stringResource(Res.string.bill_title)) {
                IconButton(Icon.ADD_PERSON, stringResource(Res.string.add_person), color = colors.pen) { app.addPerson() }
                IconButton(Icon.MORE, stringResource(Res.string.more_options), color = colors.pen) { app.show(Overlay.Menu) }
            }
        },
        footer = {
            Footer(app, line = false) {
                val left = split.toSplit
                if (left != null) MainButton(stringResource(Res.string.amount_pending, money.text(left))) { app.sharePending() }
                else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (s.opened) MainButton(stringResource(Res.string.share)) { share(null) }
                    else {
                        BorderButton(stringResource(Res.string.share), Modifier.weight(1f)) { share(null) }
                        MainButton(stringResource(Res.string.finish), Modifier.weight(1f)) { app.finish() }
                    }
                }
            }
        },
        over = {
            OnTop(app) { seen, overlay ->
                when (overlay) {
                    Overlay.Tip -> TipSheet(seen, bill, whole)
                    Overlay.Menu -> Menu(seen)
                    is Overlay.Remove -> seen.state.bill?.people?.firstOrNull { it.id == overlay.person }?.let { RemoveSheet(seen, it) }
                    else -> {}
                }
            }
        },
    ) {
        val sizes = remember { Sizes() }
        val sums = @Composable {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).dashedLine(colors.dash, top = true).padding(top = 8.dp)) {
                Total(stringResource(Res.string.subtotal), money.text(whole.subtotal))
                for ((charge, amount) in whole.charges) Total(app.label(charge), money.text(amount))
                // Written by hand, with a pencil: it is the only amount here that can be changed.
                Row(Modifier.fillMaxWidth().tap { app.show(Overlay.Tip) }.heightIn(min = 44.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    val any = whole.tip > 0
                    Printed(if (any) app.tipName(bill) else stringResource(Res.string.tip), Modifier.weight(1f))
                    if (any) Written(money.text(whole.tip), size = 27f)
                    else Say(stringResource(Res.string.add), color = colors.pen, weight = FontWeight.SemiBold)
                    Drawing(Icon.PENCIL, size = 18.dp, color = colors.pen)
                }
            }
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 6.dp).inTheMiddle(sizes, following(bill.people.size.toFloat())).growingPaper().padding(horizontal = 14.dp).padding(top = 14.dp, bottom = 24.dp)) {
            BillName(app, bill)
            Printed("${platform.dayAndMonth(bill.date)} · ${platform.time(bill.date)}", Modifier.fillMaxWidth().padding(bottom = 10.dp), 12f, colors.faded, align = TextAlign.Center)
            // The total is always seen and, if there is room, what it is made of too.
            val roomy = !isShort() && !bigLetters() && whole.charges.size <= 2
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f, fill = false).fading(scroll, colors.ticket).verticalScroll(scroll)) {
                val nameOf = app.rowNames(bill)
                Column(Modifier.noting { sizes.people = it }) {
                    Rows(bill.people.map { Part(it, split) }, { it.person.id }) { (person, split) ->
                        PersonPart(app.whileOn(app.state.bill?.people.orEmpty().any { it.id == person.id }), split, person, nameOf, sizes) { share(person.id) }
                    }
                }
                if (!roomy) sums()
            }
            if (roomy) sums()
            TotalRow(stringResource(Res.string.total), if (roomy) Modifier else Modifier.dashedLine(colors.dash, top = true).padding(top = 6.dp)) { Amount(money.text(whole.total)) }
        }
    }
}

/** What goes on above or below is seen fading. */
private fun Modifier.fading(scroll: ScrollState, paper: Color) = drawWithContent {
    drawContent()
    val height = 24.dp.toPx()
    fun edge(top: Float, from: Color, to: Color) = drawRect(Brush.verticalGradient(listOf(from, to), top, top + height), Offset(0f, top), Size(size.width, height))
    if (scroll.canScrollBackward) edge(0f, paper, paper.copy(alpha = 0f))
    if (scroll.canScrollForward) edge(size.height - height, paper.copy(alpha = 0f), paper)
}

/** Heights in the paper of the bill: all the [people], and one of them when it is [closed]. */
private class Sizes { var people = 0; var closed = 0 }

private fun Modifier.noting(height: (Int) -> Unit) = layout { it, constraints ->
    val placed = it.measure(constraints)
    height(placed.height)
    layout(placed.width, placed.height) { placed.place(0, 0) }
}

/** In the middle of its room, as if everyone was closed: opening someone does not move them unless there is no room below. */
private fun Modifier.inTheMiddle(sizes: Sizes, people: State<Float>) = layout { it, constraints ->
    val placed = it.measure(constraints.copy(minHeight = 0))
    val room = constraints.maxHeight - placed.height
    val closed = placed.height - sizes.people + sizes.closed * people.value
    val top = ((constraints.maxHeight - closed) / 2).roundToInt().coerceIn(0, room.coerceAtLeast(0))
    layout(placed.width, constraints.maxHeight) { placed.place(0, top) }
}

/** The title of the page, which can be changed. A long one has smaller letters. */
@Composable
private fun BillName(app: App, bill: Bill) {
    val focus = LocalFocusManager.current
    var on by remember { mutableStateOf(false) }
    val letters = LocalLetters.current
    val measurer = rememberTextMeasurer()
    val name = app.nameOf(bill)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The cursor needs a bit of room too.
        val room = constraints.maxWidth - with(LocalDensity.current) { 6.dp.roundToPx() }
        val color = if (on) colors.pen else colors.ink
        val style = { size: Float -> letters.printed(size, color, bold = true).copy(textAlign = TextAlign.Center) }
        val full = style(TITLE)
        val size = remember(name, full, measurer, room) {
            // Big letters do not grow in proportion: with half the size they take more than half the width.
            generateSequence(TITLE) { size ->
                val wide = measurer.measure(name, style(size), softWrap = false, maxLines = 1).size.width
                if (wide <= room || size <= TITLE_MIN) null else (size * room / wide).coerceAtLeast(TITLE_MIN)
            }.take(4).last()
        }
        Field(
            name, app::renameBill, style(size), stringResource(Res.string.bill_name),
            Modifier.fillMaxWidth().height(tall(38.dp, 34f)).then(if (on) Modifier.solidLine(colors.pen) else Modifier).semantics { heading() },
            action = ImeAction.Done, onAction = { focus.clearFocus() }, wanted = app.state.focus == Focus.BillName, onWanted = app::focused,
            onFocus = { on = it; if (!it) app.tidyReview() },
        )
    }
}

private const val TITLE = 22f
private const val TITLE_MIN = 11f

/** A [name] and dots until the price. */
@Composable
private fun Leading(modifier: Modifier, name: @Composable () -> Unit) = Layout({ name(); Box(Modifier.dotted(colors.lightDash)) }, modifier) { (text, dots), constraints ->
    val gap = 8.dp.roundToPx()
    val width = constraints.maxWidth
    val written = text.measure(Constraints(maxWidth = (width - 5 * gap).coerceAtLeast(0)))
    val rest = dots.measure(Constraints.fixed((width - written.width - 2 * gap).coerceAtLeast(0), 2.dp.roundToPx()))
    val base = written[FirstBaseline]
    layout(width, written.height, mapOf(FirstBaseline to base)) { written.place(0, 0); rest.place(written.width + gap, base - rest.height) }
}

private data class Part(val person: Person, val split: Split)

@Composable
private fun PersonPart(app: App, split: Split, person: Person, nameOf: (Own) -> String, sizes: Sizes, share: () -> Unit) {
    val id = person.id
    val open = app.state.expanded == id
    Column(Modifier.fillMaxWidth()) {
        val big = bigLetters()
        val pays = @Composable { Printed(app.money.text(split.pays[id] ?: 0), size = 21f, bold = true, lines = 1) }
        Row(
            Modifier.fillMaxWidth().tap { app.expand(id) }.semantics { if (open) collapse { app.expand(id); true } else expand { app.expand(id); true } }.noting { sizes.closed = it }.heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (big) Column(Modifier.weight(1f).padding(end = 10.dp, top = 6.dp, bottom = 12.dp)) { Written(app.nameOf(person), size = 33f); pays() }
            else Row(Modifier.weight(1f)) {
                Leading(Modifier.weight(1f).alignByBaseline()) { Written(app.nameOf(person), size = 33f) }
                Box(Modifier.alignByBaseline()) { pays() }
            }
            val turn = turning(open)
            Drawing(Icon.DOWN, Modifier.padding(start = 2.dp).graphicsLayer { rotationX = turn.value * 180 }, 22.dp, colors.pen, width = 2.dp)
        }
        Folding(open, below = true) { Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            val own = remember(split, id) { split.own(id) }
            if (own.isEmpty()) Printed(stringResource(Res.string.nothing), Modifier.padding(start = 38.dp), 13.5f)
            for (row in own) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(8.dp)) {
                Printed(sharesText(row), Modifier.widthIn(min = 36.dp), 13.5f, colors.faded)
                Printed(nameOf(row), Modifier.weight(1f), 13.5f)
                Printed(app.money.text(row.amount), size = 13.5f)
            }
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Link(stringResource(Res.string.correct), Modifier.padding(end = 10.dp)) { app.correct(id) }
                // Like the whole bill: not while something is still to be split, because their part would change.
                if (split.toSplit == null) Link(stringResource(if (person.isMe) Res.string.share_own_you else Res.string.share_own), action = share)
                if (app.state.bill?.people.orEmpty().size > 1) {
                    val whole = if (person.isMe) stringResource(Res.string.remove_you) else stringResource(Res.string.remove_person, app.nameOf(person))
                    // Far from the others, so it is not touched by mistake.
                    Spacer(Modifier.weight(1f))
                    Link(stringResource(Res.string.remove_name), Modifier.semantics { contentDescription = whole }) { app.removeFromBill(id) }
                }
            }
        } }
    }
}

/**
 * What to do with what someone took. It only talks about money: there may be many products, shared with different people. If they shared
 * everything, both answers would show the same amount, so the usual one is a button.
 */
@Composable
private fun BoxScope.RemoveSheet(app: App, person: Person) = Sheet(
    if (person.isMe) stringResource(Res.string.remove_you) else stringResource(Res.string.remove_person, app.nameOf(person)), { app.show(null) }, ticket = false,
) {
    val left = remember(app.state.bill, person.id) { app.leftBy(person.id) }
    val me = person.isMe
    val money = app.money
    val yours = stringResource(Res.string.left_yours_line)
    Say(stringResource(if (me) Res.string.remove_question_you else Res.string.remove_question, money.text(left.all)), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
    if (left.anyAlone) {
        Column {
            Way(
                stringResource(if (me) Res.string.share_shared_you else Res.string.share_shared),
                listOf(money.text(left.shared) to stringResource(Res.string.left_shared_line), money.text(left.alone) to yours),
            ) { app.removeSharing(person.id) }
            Way(stringResource(Res.string.choose_payers), listOf(money.text(left.all) to yours)) { app.removeChoosing(person.id) }
        }
        Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { app.show(null) }
    } else {
        MainButton(stringResource(Res.string.share_among_sharers)) { app.removeSharing(person.id) }
        Column {
            Link(stringResource(Res.string.choose_payers), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { app.removeChoosing(person.id) }
            Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { app.show(null) }
        }
    }
}

/** One of the answers, and where each amount goes, with the amounts in a column. */
@Composable
private fun Way(name: String, amounts: List<Pair<String, String>>, action: () -> Unit) = Column(
    Modifier.fillMaxWidth().tap(action = action).solidLine(colors.hairline, 1.dp).heightIn(min = 58.dp).padding(horizontal = 2.dp, vertical = 11.dp), Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
) {
    Say(name, size = 16.5f, weight = FontWeight.SemiBold)
    Layout({ for ((amount, where) in amounts) { Say(amount, size = 14f, weight = FontWeight.SemiBold, lines = 1); Say(where, size = 14f, color = colors.faded) } }) { measurables, constraints ->
        val gap = 10.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val numbers = measurables.filterIndexed { i, _ -> i % 2 == 0 }.map { it.measure(loose) }
        val column = numbers.maxOf { it.width }
        val texts = measurables.filterIndexed { i, _ -> i % 2 == 1 }.map { it.measure(loose.copy(maxWidth = (constraints.maxWidth - column - gap).coerceAtLeast(0))) }
        val heights = numbers.zip(texts) { a, b -> maxOf(a.height, b.height) }
        layout(constraints.maxWidth, heights.sum()) {
            var y = 0
            for (i in numbers.indices) {
                numbers[i].place(column - numbers[i].width, y)
                texts[i].place(column + gap, y)
                y += heights[i]
            }
        }
    }
}

fun sharesText(row: Own) = when {
    row is Own.Product && row.shares < row.of -> "${row.shares}/${row.of}"
    row is Own.Left && row.of > 1 -> "1/${row.of}"
    else -> ""
}

/** How to call each row of what a person pays. */
@Composable
fun App.rowNames(bill: Bill): (Own) -> String {
    val tip = tipName(bill)
    val left = bill.gone.associate { it.person.id to leftBy(it.person) }
    return remember(this, tip, left) { { row ->
        when (row) {
            is Own.Product -> productOf(row.line)
            is Own.Extra -> label(row.charge)
            is Own.TipPart -> tip
            is Own.Left -> left.getValue(row.person.id)
        }
    } }
}

@Composable
private fun Total(name: String, amount: String) = Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
    Printed(name, Modifier.weight(1f)); Printed(amount)
}

@Composable
private fun BoxScope.Menu(app: App) {
    Box(Modifier.matchParentSize().closing { app.show(null) })
    val shown = LocalShown.current
    Box(Modifier.align(Alignment.TopCenter).appearing(shown).windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = 520.dp).fillMaxWidth(), Alignment.TopEnd) {
        Column(
            Modifier.padding(top = 56.dp, end = 12.dp).shadow(12.dp, RoundedCornerShape(8.dp)).background(if (colors.dark) colors.buttonOff else colors.paper, RoundedCornerShape(8.dp)).padding(vertical = 6.dp).width(IntrinsicSize.Max),
        ) {
            MenuItem(stringResource(Res.string.rename)) { app.rename() }
            MenuItem(stringResource(Res.string.amend_products)) { app.amend() }
            MenuItem(stringResource(Res.string.duplicate)) { app.duplicate() }
            MenuItem(stringResource(Res.string.delete)) { app.delete() }
        }
    }
}

@Composable
private fun MenuItem(text: String, action: () -> Unit) =
    Box(Modifier.fillMaxWidth().widthIn(min = 220.dp).tap(action = action).heightIn(min = 48.dp).padding(horizontal = 18.dp), Alignment.CenterStart) { Say(text, size = 16f) }

/** Percentage, amount and total: writing one changes the other two. */
@Composable
private fun BoxScope.TipSheet(app: App, bill: Bill, split: Split) = Sheet(stringResource(Res.string.tip), { app.show(null) }) {
    val focus = LocalFocusManager.current
    val money = app.money
    val fixed = bill.tip.fixed
    @Composable fun RowScope.Option(p: Int) {
        val text = if (p == 0) stringResource(Res.string.no_tip) else app.percent(p)
        Choice(text, fixed == null && bill.tip.percent == p, Modifier.weight(1f).height(tall(48.dp, 21f)), if (p == 0) stringResource(Res.string.without_tip) else null) { focus.clearFocus(); app.tipPercent(p) }
    }
    val percents = listOf(500, 1000, 1500, 2000)
    if (bigLetters()) Row { Option(0) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { if (!bigLetters()) Option(0); for (p in percents) Option(p) }
    val percent = if (fixed == null) bill.tip.percent else if (split.subtotal <= 0) 0 else ((split.tip * 1000 + split.subtotal / 2) / split.subtotal * 10).coerceAtMost(1_000_000).toInt()
    Column {
        TipField(stringResource(Res.string.percentage), app.percent(percent), { if (fixed == null && percent > 0) percentText(percent, money.decimal) else "" }, app::tipPercent)
        TipField(stringResource(Res.string.tip), money.text(split.tip), { if (split.tip > 0) money.plain(split.tip) else "" }, app::tipAmount)
        TipField(stringResource(Res.string.total), money.text(split.total), { money.plain(split.total) }, app::tipTotal, big = true)
    }
    val round = money.roundedUp(split.total)
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), Alignment.CenterEnd) {
        val any = round != split.total
        val to = whileOn(any, round)
        Fading(any) { Link(stringResource(Res.string.round_to, money.text(to))) { focus.clearFocus(); app.tipRoundUp() } }
    }
    if (bill.hasService) Written(stringResource(Res.string.tip_has_service), Modifier.fillMaxWidth(), 22f, align = TextAlign.Center)
    else if (bill.charges.isNotEmpty()) Say(stringResource(Res.string.tip_base, money.text(split.subtotal)), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
    MainButton(stringResource(Res.string.done)) { app.show(null) }
}

@Composable
private fun TipField(name: String, text: String, editing: () -> String, onText: (String) -> Unit, big: Boolean = false) {
    var on by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().height(tall(50.dp, 32f)).then(if (on) Modifier.solidLine(colors.pen) else Modifier.dashedLine(colors.lightDash)), verticalAlignment = Alignment.CenterVertically) {
        Printed(name, Modifier.weight(1f).clearAndSetSemantics { }, if (big) 19f else 15f, bold = big)
        Field(
            text, onText, LocalLetters.current.written(28f, colors.pen, 32f).copy(textAlign = TextAlign.End), name, Modifier.width(grown(180.dp).coerceAtMost(190.dp)).height(tall(48.dp, 32f)),
            editing = editing, action = ImeAction.Done, onAction = { focus.clearFocus() }, onFocus = { on = it },
        )
    }
}

