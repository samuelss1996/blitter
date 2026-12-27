package es.soutullo.blitter.ui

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Focus
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.Own
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.model.Source
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.model.percentText
import es.soutullo.blitter.res.*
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
    val share = rememberSharing(app, platform)
    Page(
        stringResource(Res.string.bill_title),
        header = {
            val date = "${platform.dayAndMonth(bill.date)} · ${platform.time(bill.date)}"
            val big = bigLetters()
            TopBar(app, if (big) "" else date, side = 100.dp) {
                IconButton(Icon.ADD_PERSON, stringResource(Res.string.add_person), color = colors.pen) { app.addPerson() }
                IconButton(Icon.MORE, stringResource(Res.string.more_options), color = colors.pen) { app.show(Overlay.Menu) }
            }
            BillName(app, bill)
            if (big) Printed(date, Modifier.fillMaxWidth().padding(bottom = 12.dp), 12f, colors.faded, align = TextAlign.Center)
        },
        footer = {
            Footer(app) {
                TotalRow(stringResource(Res.string.total), Modifier.padding(bottom = 4.dp)) { Amount(money.text(whole.total)) }
                if (split.pending > 0) MainButton(stringResource(Res.string.amount_pending, money.text(split.missing))) { app.sharePending() }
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
                    Overlay.Menu -> Menu(seen, bill)
                    else -> {}
                }
            }
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 2.dp).verticalScroll(rememberScrollState())) {
            val tip = app.tipName(bill)
            Rows(bill.people.mapIndexed { i, person -> Part(person, split, i == 0) }, { it.person.id }) { (person, split, first) ->
                Column {
                    if (!first) Cut()
                    PersonPart(app.whileOn(app.state.bill?.people.orEmpty().any { it.id == person.id }), split, person, tip) { share(person.id) }
                }
            }
            Column(Modifier.fillMaxWidth().dashedLine(colors.dash, top = true).padding(horizontal = 8.dp, vertical = 8.dp)) {
                Total(stringResource(Res.string.subtotal), money.text(whole.subtotal))
                for ((charge, amount) in whole.charges) Total(app.label(charge), money.text(amount))
                Row(Modifier.fillMaxWidth().tap { app.show(Overlay.Tip) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    val any = whole.tip > 0
                    Printed(if (any) app.tipName(bill) else stringResource(Res.string.tip), Modifier.weight(1f))
                    if (any) Written(money.text(whole.tip), size = 27f)
                    else { Say(stringResource(Res.string.add), color = colors.pen, weight = FontWeight.SemiBold); Drawing(Icon.DOWN, size = 18.dp, color = colors.pen) }
                }
            }
        }
    }
}

/** The title of the page, which can be changed. A long one has smaller letters. */
@Composable
private fun BillName(app: App, bill: Bill) {
    val focus = LocalFocusManager.current
    var on by remember { mutableStateOf(false) }
    val letters = LocalLetters.current
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp)) {
        // The cursor needs a bit of room too.
        val room = constraints.maxWidth - with(LocalDensity.current) { 6.dp.roundToPx() }
        val color = if (on) colors.pen else colors.ink
        val style = { size: Float -> letters.printed(size, color, bold = true).copy(textAlign = TextAlign.Center) }
        val full = style(TITLE)
        val wide = remember(bill.name, full, measurer) { measurer.measure(bill.name, full, softWrap = false, maxLines = 1).size.width }
        val size = if (wide <= room) TITLE else (TITLE * room / wide).coerceAtLeast(TITLE_MIN)
        Field(
            bill.name, app::renameBill, style(size), stringResource(Res.string.bill_name),
            Modifier.fillMaxWidth().height(tall(38.dp, 34f)).then(if (on) Modifier.solidLine(colors.pen) else Modifier).semantics { heading() },
            action = ImeAction.Done, onAction = { focus.clearFocus() }, wanted = app.state.focus == Focus.BillName, onWanted = app::focused,
            onFocus = { on = it; if (!it) app.tidyReview() },
        )
    }
}

private const val TITLE = 22f
private const val TITLE_MIN = 11f

/** Where to cut to give each one their part. */
@Composable
private fun Cut() = Box(Modifier.fillMaxWidth().height(2.dp).dashedLine(colors.dash)) {
    Box(Modifier.offset(x = 8.dp).align(Alignment.CenterStart)) {
        Drawing(Icon.SCISSORS, Modifier.overflowing().background(colors.paper), 17.dp, if (colors.dark) colors.faded else colors.ink, width = 1.5.dp)
    }
}

private data class Part(val person: Person, val split: Split, val first: Boolean)

@Composable
private fun PersonPart(app: App, split: Split, person: Person, tip: String, share: () -> Unit) {
    val id = person.id
    val open = app.state.expanded == id
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        val big = bigLetters()
        val pays = @Composable { Printed(app.money.text(split.pays[id] ?: 0), size = 21f, bold = true, lines = 1) }
        Row(
            Modifier.fillMaxWidth().tap { app.expand(id) }.semantics { if (open) collapse { app.expand(id); true } else expand { app.expand(id); true } }.heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp, top = if (big) 6.dp else 0.dp, bottom = if (big) 12.dp else 0.dp)) { Written(person.name, size = 33f); if (big) pays() }
            if (!big) pays()
            val turn = turning(open)
            Drawing(Icon.DOWN, Modifier.padding(start = 2.dp).graphicsLayer { rotationX = turn.value * 180 }, 22.dp, colors.pen, width = 2.dp)
        }
        Folding(open, below = true) { Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            val own = remember(split, id) { split.own(id) }
            if (own.isEmpty()) Printed(stringResource(Res.string.nothing), Modifier.padding(start = 38.dp), 13.5f)
            for (row in own) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(8.dp)) {
                Printed(sharesText(row), Modifier.widthIn(min = 30.dp), 13.5f, colors.faded)
                Printed(app.nameOf(row, tip), Modifier.weight(1f), 13.5f)
                Printed(app.money.text(row.amount), size = 13.5f)
            }
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(26.dp)) {
                Link(stringResource(Res.string.correct)) { app.correct(id) }
                Link(stringResource(if (person.isMe) Res.string.share_own_you else Res.string.share_own), action = share)
                if (app.state.bill?.people.orEmpty().size > 1) {
                    val whole = if (person.isMe) stringResource(Res.string.remove_you) else stringResource(Res.string.remove_person, person.name)
                    // Far from the others, so it is not touched by mistake.
                    Spacer(Modifier.weight(1f))
                    Link(stringResource(Res.string.remove_name), Modifier.semantics { contentDescription = whole }) { app.removeFromBill(id) }
                }
            }
        } }
    }
}

fun sharesText(row: Own) = if (row is Own.Product && row.shares < row.of) "${row.shares}/${row.of}" else ""

fun App.nameOf(row: Own, tip: String) = when (row) {
    is Own.Product -> row.line.product
    is Own.Extra -> label(row.charge)
    is Own.TipPart -> tip
}

@Composable
private fun Total(name: String, amount: String) = Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
    Printed(name, Modifier.weight(1f)); Printed(amount)
}

@Composable
private fun BoxScope.Menu(app: App, bill: Bill) {
    Box(Modifier.matchParentSize().closing { app.show(null) })
    val shown = LocalShown.current
    Box(Modifier.align(Alignment.TopCenter).appearing(shown).windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = 520.dp).fillMaxWidth(), Alignment.TopEnd) {
        Column(
            Modifier.padding(top = 56.dp, end = 12.dp).shadow(12.dp, RoundedCornerShape(8.dp)).background(if (colors.dark) colors.buttonOff else colors.paper, RoundedCornerShape(8.dp)).padding(vertical = 6.dp).width(IntrinsicSize.Max),
        ) {
            MenuItem(stringResource(Res.string.rename)) { app.rename() }
            MenuItem(stringResource(if (bill.source == Source.HAND) Res.string.amend_products else Res.string.amend_receipt)) { app.amend() }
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

