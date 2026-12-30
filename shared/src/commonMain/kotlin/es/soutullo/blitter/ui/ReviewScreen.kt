package es.soutullo.blitter.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Focus
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.model.Area
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.model.ChargeKind
import es.soutullo.blitter.model.Source
import es.soutullo.blitter.model.percentText
import es.soutullo.blitter.res.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.stringResource

/** The photos of a bill, loaded once. */
@Composable
private fun photosOf(platform: Platform, bill: Bill): SnapshotStateMap<Int, ImageBitmap> {
    val photos = remember(bill.photos) { mutableStateMapOf<Int, ImageBitmap>() }
    LaunchedEffect(bill.photos) { bill.photos.forEachIndexed { i, name -> platform.photos.load(name)?.let { photos[i] = it } } }
    return photos
}

@Composable
fun ReviewScreen(app: App, platform: Platform) {
    val s = app.state
    val screen = s.screen as? Screen.Review ?: return
    val bill = s.bill ?: return
    val money = app.money
    val photos = photosOf(platform, bill)

    val focus = LocalFocusManager.current
    // Row with the cursor. Zero is the total or the name, null is none.
    var current by remember { mutableStateOf<Int?>(null) }
    // Going from one to another, there is one that wants it.
    val left = current == null && s.focus == null
    LaunchedEffect(left, app) { if (left) app.tidyReview() }
    val onFocus = { id: Int -> { on: Boolean -> if (on) current = id else if (current == id) current = null } }
    val keyboard = platform.keyboardTakesRoom()
    val writing = bill.source == Source.HAND
    // Nothing is missing when it adds up to the receipt. What was there when starting to write does not go away until finishing.
    val missing = remember(current == null) { !bill.balanced }
    val canAdd = !bill.balanced || current != null && missing

    // The line whose actions are open. It is only of this page: going back closes it, and so does the line leaving.
    var chosen by remember { mutableStateOf<Int?>(null) }
    val actions = chosen?.let { lineActions(app, bill, it) { chosen = null } }
    LaunchedEffect(chosen, actions == null) { if (chosen != null && actions == null) chosen = null }
    platform.OnBack(chosen != null, { _, _ -> }, { }) { chosen = null }
    val choose = { id: Int -> focus.clearFocus(); chosen = id }

    val title = stringResource(if (writing) Res.string.by_hand_title else Res.string.review_title)
    Page(
        title,
        header = {
            // With big letters the name does not fit between the buttons.
            val under = bigLetters()
            // The name stays in the middle, as far from both sides as the buttons on the right take.
            var right by remember { mutableIntStateOf(0) }
            Box(Modifier.fillMaxWidth()) {
                TopBar(app) {
                    Row(Modifier.onSizeChanged { right = it.width }, verticalAlignment = Alignment.CenterVertically) {
                        val currency = stringResource(Res.string.currency)
                        // Its code and an arrow, so that it is seen that it can be changed.
                        Row(
                            Modifier.tap("$currency: ${money.code}") { focus.clearFocus(); app.chooseCurrency() }.sizeIn(minWidth = 48.dp, minHeight = 48.dp).padding(start = 8.dp, end = 4.dp),
                            Arrangement.spacedBy(1.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
                        ) {
                            Say(money.code, Modifier.clearAndSetSemantics { }, 15.5f, color = colors.pen, weight = FontWeight.SemiBold, lines = 1)
                            Drawing(Icon.DOWN, size = 18.dp, color = colors.pen, width = 2.dp)
                        }
                        if (photos.isNotEmpty()) IconButton(Icon.GALLERY, stringResource(Res.string.see_photo), color = colors.pen) { focus.clearFocus(); app.show(Overlay.Photo()) }
                    }
                }
                val side = with(LocalDensity.current) { maxOf(56.dp, right.toDp() + 12.dp) }
                val letters = LocalLetters.current
                val named = current == NAME
                Field(
                    app.nameOf(bill), app::renameBill, letters.plain(14.5f, if (named) colors.pen else colors.faded, FontWeight.Medium).copy(textAlign = TextAlign.Center),
                    stringResource(Res.string.bill_name), Modifier.align(Alignment.BottomCenter).padding(top = if (under) 54.dp else 0.dp).padding(horizontal = if (under) 20.dp else side).fillMaxWidth().height(tall(46.dp, 19f))
                        .then(if (named) Modifier.solidLine(colors.pen) else Modifier),
                    action = ImeAction.Done, onAction = { focus.clearFocus() }, onFocus = onFocus(NAME),
                )
            }
            Folding(!keyboard) { Title(title) }
        },
        footer = { ReviewFooter(app, screen, bill, keyboard, onFocus(TOTAL)) },
        over = {
            OnTop(app) { seen, overlay ->
                if (overlay is Overlay.Photo && photos.isNotEmpty()) PhotoScreen(seen, platform, bill, photos)
                // Only when going back left nothing to split.
                if (overlay == Overlay.RecoverLastProduct) RecoverSheet(seen)
            }
            val shown = whileOn(actions != null, actions)
            OnTopHere(actions != null) { if (shown != null) LineActionsSheet(shown) { chosen = null } }
        },
    ) {
        val still = LocalStill.current
        val zero = money.text(0)
        // In a very long one, the lines that are not seen yet are made little by little.
        var made by remember { mutableIntStateOf(SEEN) }
        LaunchedEffect(Unit) { while (made < (app.state.bill?.lines?.size ?: 0)) { withFrameNanos { }; made += SEEN / 2 }; made = Int.MAX_VALUE }
        // How much of the list is seen: the keyboard takes part of it.
        var room by remember { mutableIntStateOf(0) }
        Column(
            Modifier.fillMaxSize().onSizeChanged { room = it.height }.padding(horizontal = 12.dp).dashedLine(colors.dash, top = true).padding(top = 2.dp).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            // That everything can be written over. Not when writing it all by hand, nor when there is little room.
            if (!writing) Folding(!keyboard) { Say(stringResource(Res.string.review_hint), Modifier.padding(start = 6.dp, bottom = 6.dp), 13.5f, colors.faded) }
            // The last one is where to write another.
            val rows = bill.lines.map { it.id to it } + (bill.nextId to null)
            Rows(rows, { it.first }) { (id, line) ->
                val i = rows.indexOfFirst { it.first == id }
                // Only the line that changes is drawn again while writing.
                val next = rows.getOrNull(i + 1)?.first ?: (id + 1)
                if (i > made && line != null) Spacer(Modifier.height(tall(44.dp, 28f)))
                else Printing(i, screen.fresh && !still) {
                    EntryRow(
                        app, id, line?.let(app::nameOf).orEmpty(), if (line == null || line.amount == 0L && line.amountByHand) "" else money.text(line.amount),
                        editing = { line?.amount?.takeIf { it != 0L }?.let(money::plain).orEmpty() },
                        amountDoubt = line?.amountDoubt == true && !bill.balanced,
                        ghost = line == null, current = current == id, wanted = s.focus, zero = zero, onFocus = remember(id) { onFocus(id) },
                        onName = { app.nameLine(id, it) }, onAmount = { app.amountLine(id, it) },
                        nextOnName = { if (line?.let(app::nameOf).isNullOrBlank()) focus.clearFocus() else app.focusOn(Focus.Amount(id)) },
                        nextOnAmount = { app.focusOn(Focus.Name(next)) },
                        options = if (line == null) null else remember(id) { { choose(id) } }, room = { room },
                    ) { line?.area?.let { PhotoPiece(photos[it.photo], it, Modifier.weight(1f)) } ?: Spacer(Modifier.weight(1f)) }
                }
            }
            Folding(bill.charges.isNotEmpty(), below = true) { Box(Modifier.padding(vertical = 5.dp).fillMaxWidth().height(2.dp).dashedLine(colors.dash)) }
            Rows(bill.charges, { it.id }) { charge ->
                EntryRow(
                    app, charge.id, if (current == charge.id) app.nameOf(charge) else app.label(charge), if (charge.amount == 0L) "" else money.text(charge.amount),
                    editing = {
                        if (charge.percent != null) charge.percent.takeIf { it > 0 }?.let { percentText(it, money.decimal) }.orEmpty()
                        else charge.amount.takeIf { it != 0L }?.let { money.plain(kotlin.math.abs(it)) }.orEmpty()
                    },
                    current = current == charge.id, wanted = s.focus, zero = zero, onFocus = remember(charge.id) { onFocus(charge.id) }, onName = { app.nameCharge(charge.id, it) },
                    onAmount = { app.amountCharge(charge.id, it) }, nextOnName = { app.focusOn(Focus.Amount(charge.id)) }, nextOnAmount = { focus.clearFocus() },
                    options = remember(charge.id) { { choose(charge.id) } }, room = { room },
                ) {
                    if (charge.area != null) PhotoPiece(photos[charge.area.photo], charge.area, Modifier.weight(1f))
                    else {
                        Choice(money.symbol, charge.percent == null, label = stringResource(Res.string.as_amount)) { app.chargeAsPercent(charge.id, false) }
                        Choice("%", charge.percent != null, label = stringResource(Res.string.as_percent)) { app.chargeAsPercent(charge.id, true) }
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            Folding(canAdd, below = true) { FlowRow(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                Link(stringResource(Res.string.add_discount), size = 14.5f) { app.addCharge(ChargeKind.DISCOUNT) }
                Link(stringResource(Res.string.add_tax), size = 14.5f) { app.addCharge(ChargeKind.TAX) }
                Link(stringResource(Res.string.add_service), size = 14.5f) { app.addCharge(ChargeKind.SERVICE) }
            } }
        }
    }
}

private const val NAME = -1
private const val TOTAL = 0
/** More lines than any phone shows at once. */
private const val SEEN = 24

/** Lines appear one after another, like a printer. */
@Composable
private fun Printing(place: Int, on: Boolean, content: @Composable () -> Unit) {
    val shown = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(Unit) { if (on) { delay(60L + minOf(place, SEEN) * 45L); shown.animateTo(1f, tween(90)) } }
    Box(Modifier.graphicsLayer { alpha = if (shown.value > 0) 1f else 0.01f; translationY = (shown.value - 1) * 6.dp.toPx() }) { content() }
}

@Composable
private fun EntryRow(
    app: App, id: Int, name: String, amount: String, editing: () -> String, amountDoubt: Boolean = false,
    ghost: Boolean = false, current: Boolean, wanted: Focus?, zero: String, onFocus: (Boolean) -> Unit, onName: (String) -> Unit, onAmount: (String) -> Unit,
    nextOnName: () -> Unit, nextOnAmount: () -> Unit, options: (() -> Unit)?, room: () -> Int,
    tools: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val letters = LocalLetters.current
    val printed = letters.printed(15f, colors.ink)
    val hint = letters.printed(15f, colors.hint)
    val measurer = rememberTextMeasurer()
    // The field scrolls into view on its own, but what appears under it does not.
    val view = remember { BringIntoViewRequester() }
    var height by remember { mutableIntStateOf(0) }
    LaunchedEffect(current) { if (current) snapshotFlow { height to room() }.collectLatest { view.bringIntoView() } }
    val box by turning(current)
    Column(
        Modifier.fillMaxWidth().bringIntoViewRequester(view).onSizeChanged { height = it.height }.padding(vertical = 3.dp * box).then(
            if (box > 0f) Modifier.background(colors.editing.copy(alpha = box), Soft).border(1.5.dp, colors.pen.copy(alpha = box), Soft) else Modifier,
        ).padding(horizontal = 6.dp),
    ) {
        val doubt = stringResource(Res.string.doubtful)
        // Holding a line, or a screen reader, reach the same as the dots under it.
        val more = stringResource(Res.string.more_options)
        val reached = if (options == null) Modifier else Modifier.semantics { customActions = listOf(CustomAccessibilityAction(more) { options(); true }) }
        val held = options.takeIf { !current }
        // The empty line at the end says how to add one, until it is being written.
        val add = stringResource(Res.string.review_add_product)
        val nameField = @Composable { modifier: Modifier ->
            Field(
                name, onName, printed, if (ghost) add.removePrefix("+").trim() else stringResource(Res.string.product),
                modifier.height(tall(44.dp, 28f)).then(reached),
                hint = if (!ghost) "" else if (current) stringResource(Res.string.product) else add,
                hintStyle = if (ghost && !current) letters.plain(14.5f, colors.pen, FontWeight.SemiBold) else hint,
                onAction = nextOnName, wanted = wanted == Focus.Name(id), onWanted = app::focused, onFocus = onFocus, onLong = held,
            )
        }
        val amountStyle = printed.copy(textAlign = TextAlign.End)
        val amountField = @Composable {
            val width = with(LocalDensity.current) { measurer.measure(amount, amountStyle, maxLines = 1).size.width.toDp() } + 10.dp
            Field(
                amount, onAmount, amountStyle, if (name.isBlank()) stringResource(Res.string.price) else stringResource(Res.string.price_of, name),
                Modifier.width(width.coerceIn(grown(96.dp), grown(190.dp))).height(tall(44.dp, 28f))
                    .then(if (amountDoubt) Modifier.doubtful(colors.pen, measurer.measure(amount, printed).size.width.toFloat()).semantics { stateDescription = doubt } else Modifier).then(reached),
                editing = editing, hint = if (!ghost || current) zero else "", hintStyle = hint.copy(textAlign = TextAlign.End),
                onAction = nextOnAmount, wanted = wanted == Focus.Amount(id), onWanted = app::focused, onFocus = onFocus, onLong = held,
            )
        }
        if (bigLetters()) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) { nameField(Modifier.fillMaxWidth()); amountField() }
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { nameField(Modifier.weight(1f)); amountField() }
        // Its piece of the photo and, beside it, what else can be done with it.
        Folding(current && !ghost, below = true) {
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                tools()
                if (options != null) IconButton(Icon.MORE, more, color = colors.pen, size = 22.dp, action = options)
            }
        }
    }
}

@Composable
fun Choice(text: String, on: Boolean, modifier: Modifier = Modifier.size(grown(52.dp), tall(44.dp, 21f)), label: String? = null, several: Boolean = false, action: () -> Unit) = Box(
    modifier.tap(label, if (several) Role.Checkbox else Role.RadioButton, action = action).background(if (on) colors.button else Color.Transparent, Soft).border(1.5.dp, if (on) colors.button else colors.lightDash, Soft)
        .semantics { if (several) toggleableState = ToggleableState(on) else selected = on },
    Alignment.Center,
) { Say(text, if (label != null) Modifier.clearAndSetSemantics { } else Modifier, 16f, color = if (on) Color.White else colors.ink, weight = FontWeight.Medium, lines = 1) }

/** The part of the photo where a line was read. */
@Composable
private fun PhotoPiece(photo: ImageBitmap?, area: Area, modifier: Modifier) {
    if (photo == null) return Spacer(modifier)
    val label = stringResource(Res.string.in_photo)
    Canvas(modifier.height(38.dp).clip(Soft).background(Color(0xFFECE8DD)).semantics { contentDescription = label }) {
        val tall = (area.bottom - area.top) * photo.height
        val top = (area.top * photo.height - tall * 0.25f).coerceAtLeast(0f)
        val height = (tall * 1.5f).coerceAtMost(photo.height - top)
        val left = (area.left * photo.width - tall * 0.4f).coerceAtLeast(0f)
        val width = ((area.right - area.left) * photo.width + tall * 0.8f).coerceAtMost(photo.width - left)
        val scale = minOf(size.width / width, size.height / height)
        val drawn = Size(width * scale, height * scale)
        drawImage(
            photo, IntOffset(left.toInt(), top.toInt()), IntSize(width.toInt(), height.toInt()),
            IntOffset(((size.width - drawn.width) / 2).toInt(), ((size.height - drawn.height) / 2).toInt()), IntSize(drawn.width.toInt(), drawn.height.toInt()),
        )
    }
}

@Composable
private fun ReviewFooter(app: App, screen: Screen.Review, bill: Bill, keyboard: Boolean, onTotal: (Boolean) -> Unit) {
    val money = app.money
    val read = bill.readTotal
    val short = (read ?: 0) - bill.total
    val gap = when {
        read == null || bill.balanced -> ""
        short > 0 -> stringResource(Res.string.amount_short, money.text(short))
        else -> stringResource(Res.string.amount_over, money.text(-short))
    }
    val same = stringResource(Res.string.same_as_receipt)
    // Drawn when it starts to add up, and there already if it did.
    val still = LocalStill.current
    val tick = remember { Animatable(if (bill.balanced && !screen.fresh) 1f else 0f) }
    LaunchedEffect(bill.balanced, still) {
        if (!bill.balanced) tick.snapTo(0f)
        else if (still) tick.snapTo(1f)
        else if (tick.value < 1f) { delay(if (screen.fresh) 500 else 150); tick.animateTo(1f, tween(350, easing = EaseOut)) }
    }
    var editingTotal by remember { mutableStateOf(false) }
    val right = read == null || bill.balanced
    val label = stringResource(if (right) Res.string.total else Res.string.sum)
    // Only what was read can say that it adds up. Screen readers hear it when it happens.
    val told = Modifier.semantics { if (bill.balanced) { stateDescription = same; liveRegion = LiveRegionMode.Polite } }
    Footer(app, undoAbove = true) { Column {
        if (read != null) Folding(!bill.balanced || editingTotal, below = true) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Printed(stringResource(Res.string.on_receipt), Modifier.weight(1f))
                val focus = LocalFocusManager.current
                Field(
                    money.text(read), app::readTotal, LocalLetters.current.printed(15f, if (editingTotal) colors.pen else colors.ink).copy(textAlign = TextAlign.End), stringResource(Res.string.on_receipt),
                    Modifier.width(grown(120.dp)).height(tall(if (keyboard) 40.dp else 44.dp, 20f)).then(if (editingTotal) Modifier.solidLine(colors.pen) else Modifier), editing = { money.plain(read) },
                    action = ImeAction.Done, onAction = { focus.clearFocus() },
                    wanted = app.state.focus == Focus.ReadTotal, onWanted = app::focused, onFocus = { editingTotal = it; onTotal(it) },
                )
            }
        }
        Swapping(keyboard) { typing ->
            // With the keyboard there is only room for what changes while writing.
            if (typing) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                if (gap.isEmpty() || !bigLetters()) Row(Modifier.weight(1f).semantics(mergeDescendants = true) { }.then(told), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Printed(label, Modifier.weight(1f, fill = false), 16f, bold = true, lines = 1)
                    if (bill.balanced) MatchTick({ tick.value }, 18.dp)
                    Printed(money.text(bill.total), size = 16f, bold = true, lines = 1)
                }
                if (gap.isNotEmpty()) Difference(gap, wide = bigLetters()) { app.goToDoubt() }
            }
            else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TotalRow(label, told) {
                    // Right before the amount, which keeps its place.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (bill.balanced) MatchTick({ tick.value })
                        Amount(money.text(bill.total))
                    }
                }
                if (gap.isNotEmpty()) Difference(gap) { app.goToDoubt() }
                MainButton(
                    stringResource(if (screen.amending) Res.string.done else if (right) Res.string.split else Res.string.split_anyway), enabled = bill.hasProducts,
                ) { app.reviewDone() }
            }
        }
    } }
}

/** Letters of a name in the title of what can be done with it. */
private const val TITLE_LETTERS = 60

/** What can be done with the line or charge [id], or null if it is not there any more. */
@Composable
private fun lineActions(app: App, bill: Bill, id: Int, close: () -> Unit): LineActions? {
    val money = app.money
    val delete = stringResource(Res.string.delete)
    // A name cleared by hand says what it is. A very long one is cut, so that the price is still seen next to it.
    fun titled(name: String, other: String, amount: Long): String {
        val shown = name.trim().ifEmpty { other }.let { if (it.length > TITLE_LETTERS) it.take(TITLE_LETTERS).trimEnd() + "…" else it }
        return if (amount == 0L) shown else "$shown\u00A0· ${money.text(amount)}"
    }
    bill.line(id)?.let { line ->
        val ways = mutableListOf<LineActions.Way>()
        // Not without a price, nor the only product (N55).
        if (line.amount != 0L && bill.lines.size > 1) ways += LineActions.Way(
            stringResource(Res.string.review_to_charge),
            listOfNotNull(stringResource(Res.string.review_to_charge_means), stringResource(Res.string.review_to_charge_loses).takeIf { line.taken || line.rest != null }),
        ) { close(); app.notAProduct(id) }
        ways += LineActions.Way(delete, listOf(afterDeleting(app, bill, bill.copy(lines = bill.lines - line).recalculated()))) { close(); app.deleteLine(id) }
        return LineActions(titled(app.nameOf(line), app.words.product, line.amount), ways)
    }
    val charge = bill.charges.firstOrNull { it.id == id } ?: return null
    val ways = mutableListOf<LineActions.Way>()
    if (charge.amount != 0L) ways += LineActions.Way(stringResource(Res.string.review_to_product), listOf(stringResource(Res.string.review_to_product_means))) { close(); app.isAProduct(id) }
    ways += LineActions.Way(delete, listOf(afterDeleting(app, bill, bill.copy(charges = bill.charges - charge)))) { close(); app.deleteCharge(id) }
    return LineActions(titled(app.label(charge), app.words.of(charge.kind), charge.amount), ways)
}

/** What deleting something does to the whole bill, charges included. */
@Composable
private fun afterDeleting(app: App, before: Bill, next: Bill) = when {
    next.total < before.total -> stringResource(Res.string.review_bill_down, app.money.text(next.total))
    next.total > before.total -> stringResource(Res.string.review_bill_up, app.money.text(next.total))
    else -> stringResource(Res.string.review_bill_same)
}

/** The amount goes below when it does not fit. */
@Composable
fun TotalRow(label: String, modifier: Modifier = Modifier, amount: @Composable () -> Unit) =
    FlowRow(modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Printed(label, size = 19f, bold = true, lines = 1)
        Box(Modifier.weight(1f), Alignment.CenterEnd) { amount() }
    }

/** The big amount at the bottom of a receipt. Long ones get smaller. */
@Composable
fun Amount(text: String, modifier: Modifier = Modifier) = Printed(text, modifier, when { text.length <= 10 -> 33f; text.length <= 13 -> 27f; else -> 21f }, bold = true, lines = 1)

@Composable
private fun PhotoScreen(app: App, platform: Platform, bill: Bill, photos: Map<Int, ImageBitmap>) {
    val shown = LocalShown.current
    Box(Modifier.fillMaxSize().appearing(shown).background(Color(0xFF1A1A1A))) {
        platform.WhiteBars()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing).padding(vertical = 60.dp), Arrangement.spacedBy(8.dp)) {
            for ((i, photo) in photos.toList().sortedBy { it.first }) {
                val lines = bill.lines.filter { it.area?.photo == i }
                Image(
                    photo, stringResource(Res.string.see_photo), contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().aspectRatio(photo.width.toFloat() / photo.height).pointerInput(lines) {
                        detectTapGestures { p ->
                            val y = p.y / size.height
                            lines.minByOrNull { kotlin.math.abs((it.area!!.top + it.area.bottom) / 2 - y) }?.takeIf { it.area!!.let { a -> y in a.top - 0.02f..a.bottom + 0.02f } }?.let { app.goToLine(it.id) }
                        }
                    },
                )
            }
        }
        Box(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp).size(48.dp).tap(stringResource(Res.string.close)) { app.back() }
                .background(Color(0xAA000000), androidx.compose.foundation.shape.CircleShape), Alignment.Center,
        ) { Drawing(Icon.CLOSE, color = Color.White) }
        if (bill.lines.any { it.area != null }) Say(
            stringResource(Res.string.photo_tap), Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp)
                .background(Color(0xCC000000), Soft).padding(horizontal = 14.dp, vertical = 8.dp), 14f, Color.White, FontWeight.Medium,
        )
    }
}
