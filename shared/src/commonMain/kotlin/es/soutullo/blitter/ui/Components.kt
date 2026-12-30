package es.soutullo.blitter.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.substring
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Message
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.model.Person
import es.soutullo.blitter.res.*
import kotlin.math.abs
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

val Soft = RoundedCornerShape(4.dp)

/** Whether there is a text with the cursor, in the whole app. */
class Writing {
    private var field by mutableStateOf<Any?>(null)
    val now get() = field != null
    fun start(new: Any) { field = new }
    fun end(old: Any) { if (field === old) field = null }
}

val LocalWriting = staticCompositionLocalOf { Writing() }

/** Closing the keyboard is finishing, at the same time. The system may close it alone, and the cursor would stay there. */
@Composable
fun WritingEndsWithKeyboard(platform: Platform) {
    val writing = LocalWriting.current
    val focus = LocalFocusManager.current
    val window = LocalWindowInfo.current
    val open = platform.keyboardStays()
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        // Not when going to another app, which also closes it.
        if (!open && opened && writing.now && window.isWindowFocused) focus.clearFocus()
        opened = open
    }
}

/** A phone on its side: there is no height for everything, one thing over another. */
@Composable
fun isLow() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.let { it.height.toDp() < 480.dp && it.width > it.height } }

/** A small phone, on its side or half a screen. */
@Composable
fun isShort() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 600.dp }

/** How much bigger than usual the letters are, by the settings of the phone. */
private val growth @Composable get() = with(LocalDensity.current) { 15.sp.toDp() / 15.dp }

/** Names and amounts do not fit in the same line. */
@Composable fun bigLetters() = growth > 1.36f

/** A width that depends on the letters inside. */
@Composable fun grown(size: Dp) = size * growth.coerceAtLeast(1f)

/** A height where a line of [letters] fits, whatever their size in the settings of the phone. */
@Composable fun tall(size: Dp, letters: Float) = with(LocalDensity.current) { maxOf(size, letters.sp.toDp() + 6.dp) }

/** Tap that dims what is touched. A long one vibrates. The [label] is for screen readers, when what is inside has no text. */
@Composable
fun Modifier.tap(label: String? = null, role: Role? = Role.Button, enabled: Boolean = true, longLabel: String? = null, onLong: (() -> Unit)? = null, action: () -> Unit): Modifier {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    return combinedClickable(touches, null, enabled, null, role, longLabel, onLong, onClick = action).alpha(if (pressed) 0.55f else 1f)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
}

/** A page of the app: what is at the top, what scrolls and what stays at the bottom. Screen readers say its [name] when it opens. */
@Composable
fun Page(
    name: String,
    background: Color = colors.paper,
    header: @Composable ColumnScope.() -> Unit,
    footer: @Composable (ColumnScope.() -> Unit)? = null,
    over: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) = Box(Modifier.fillMaxSize().background(background).semantics { paneTitle = name }, Alignment.TopCenter) {
    if (footer != null && isLow()) Row(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = 960.dp).fillMaxSize()) {
        Column(Modifier.weight(0.42f).fillMaxHeight()) {
            header()
            Spacer(Modifier.weight(1f))
            footer()
        }
        Column(Modifier.weight(0.58f), content = content)
    }
    else Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = 520.dp).fillMaxSize()) {
        header()
        Column(Modifier.weight(1f), content = content)
        footer?.invoke(this)
    }
    over()
}

/** Back, a small text in the middle and, if there are any, buttons on the right. */
@Composable
fun TopBar(app: App, middle: String = "", spoken: String = middle, right: @Composable RowScope.() -> Unit = {}) =
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 6.dp).heightIn(min = 48.dp)) {
        IconButton(Icon.BACK, stringResource(Res.string.back), Modifier.align(Alignment.CenterStart)) { app.back() }
        if (middle.isNotEmpty()) BasicText(
            middle, Modifier.align(Alignment.Center).padding(horizontal = 56.dp).semantics { contentDescription = spoken }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = LocalLetters.current.plain(14.5f, colors.faded), autoSize = TextAutoSize.StepBased(10.sp, 14.5.sp, 0.5.sp),
        )
        Row(Modifier.align(Alignment.CenterEnd), content = right)
    }

@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    Printed(text, modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 12.dp).semantics { heading() }, 22f, align = TextAlign.Center, bold = true)

@Composable
fun IconButton(icon: Icon, label: String, modifier: Modifier = Modifier, color: Color = colors.ink, size: Dp = 24.dp, action: () -> Unit) =
    Box(modifier.size(48.dp).tap(label, action = action), Alignment.Center) { Drawing(icon, size = size, color = color) }

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) = Box(
    modifier.marksButtonTop().fillMaxWidth().tap(enabled = enabled, action = action).background(if (enabled) colors.button else colors.buttonOff, Soft)
        .heightIn(min = 52.dp).padding(horizontal = 6.dp, vertical = 8.dp),
    Alignment.Center,
) { Say(text, size = 17f, color = if (enabled) Color.White else colors.buttonOffText, weight = FontWeight.SemiBold, align = TextAlign.Center) }

@Composable
fun BorderButton(text: String, modifier: Modifier = Modifier, action: () -> Unit) = Box(
    modifier.marksButtonTop().fillMaxWidth().tap(action = action).border(1.5.dp, colors.pen, Soft).heightIn(min = 52.dp).padding(horizontal = 6.dp, vertical = 8.dp), Alignment.Center,
) { Say(text, size = 17f, color = colors.pen, weight = FontWeight.SemiBold, align = TextAlign.Center) }

/** Text that can be tapped. */
@Composable
fun Link(text: String, modifier: Modifier = Modifier, size: Float = 15f, icon: Icon? = null, align: Alignment = Alignment.CenterStart, enabled: Boolean = true, action: () -> Unit) =
    Box(modifier.tap(enabled = enabled, action = action).heightIn(min = 48.dp), align) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Drawing(icon, size = 20.dp, color = colors.pen)
            Say(text, size = size, color = if (enabled) colors.pen else colors.faded, weight = FontWeight.SemiBold, lines = 2, align = if (align == Alignment.Center) TextAlign.Center else TextAlign.Unspecified)
        }
    }

/** Where the buttons of a [Footer] start. */
private val ButtonTop = HorizontalAlignmentLine { a, b -> minOf(a, b) }

private fun Modifier.marksButtonTop() = layout { measurable, constraints ->
    val it = measurable.measure(constraints)
    layout(it.width, it.height, mapOf(ButtonTop to 0)) { it.place(0, 0) }
}

/**
 * The bottom of a receipt page, with the undo message right over the buttons or, without them, over it all. [undoAbove]: the message
 * has its own room above it all instead, so it covers nothing and what scrolls above is what gets smaller.
 */
@Composable
fun Footer(app: App, line: Boolean = true, undoAbove: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Layout(
    {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).then(if (line) Modifier.dashedLine(colors.dash, top = true) else Modifier)
                .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (undoAbove) UndoBar(app, Modifier.padding(bottom = 4.dp), folds = true)
            content()
        }
        if (!undoAbove) UndoBar(app)
    }, Modifier.fillMaxWidth(),
) { measurables, constraints ->
    val footer = measurables[0].measure(constraints)
    val bar = measurables.getOrNull(1)?.measure(constraints.copy(minHeight = 0))
    layout(footer.width, footer.height) {
        footer.place(0, 0)
        val top = footer[ButtonTop].let { if (it == AlignmentLine.Unspecified) 0 else it }
        bar?.place(0, top - bar.height - 8.dp.roundToPx())
    }
}

private fun WindowInsets.onlyBottom() = only(WindowInsetsSides.Bottom)

/** Long enough to read it and decide. */
private const val UNDO_TIME = 6_000L

/** How much of its width it has to move to be gone. Half of it is enough to let it go. */
private const val GONE_AT = 0.7f

private enum class Dragged { LEFT, NO, RIGHT }

/** It leaves after a while, or when it is dragged to a side. If it [folds], it is among other things, and opens and closes its room. */
@Composable
fun UndoBar(app: App, modifier: Modifier = Modifier, folds: Boolean = false) {
    val now = app.state.undo
    val undo = whileOn(now != null, now)
    // A new one for each message, always in its place.
    val drag = remember(undo) { AnchoredDraggableState(Dragged.NO) }
    val touch = remember { MutableInteractionSource() }
    val held by touch.collectIsDraggedAsState()
    // More for whoever asked the phone for more time.
    val time = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(UNDO_TIME, containsIcons = false, containsText = true, containsControls = true) ?: UNDO_TIME
    LaunchedEffect(now, held, time) { if (now != null && !held && !app.still) { delay(time); app.forgetUndo(now) } }
    LaunchedEffect(drag.settledValue) { if (drag.settledValue != Dragged.NO && now != null) app.forgetUndo(now) }
    val bar = @Composable {
        if (undo != null) Row(
            Modifier.onSizeChanged { size ->
                val way = size.width * GONE_AT
                drag.updateAnchors(DraggableAnchors { Dragged.LEFT at -way; Dragged.NO at 0f; Dragged.RIGHT at way })
            }.graphicsLayer {
                translationX = drag.offset.takeIf { !it.isNaN() } ?: 0f
                alpha = 1 - (abs(translationX) / (size.width * GONE_AT)).coerceIn(0f, 1f)
            }.anchoredDraggable(drag, Orientation.Horizontal, interactionSource = touch, flingBehavior = AnchoredDraggableDefaults.flingBehavior(drag, animationSpec = tween(200)))
                .padding(horizontal = if (folds) 0.dp else 14.dp).fillMaxWidth().background(colors.bar, Soft).padding(start = 16.dp, end = 4.dp).heightIn(min = 48.dp)
                .semantics { liveRegion = LiveRegionMode.Polite; dismiss { now?.let(app::forgetUndo); true } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Say(app.textOf(undo.message), Modifier.weight(1f).padding(vertical = 8.dp), 15f, Color.White)
            Box(Modifier.tap { app.undo() }.heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.Center) {
                Say(stringResource(Res.string.undo), size = 15f, color = if (colors.dark) colors.pen else Color(0xFFAFC4FF), weight = FontWeight.Bold)
            }
        }
    }
    if (folds) Folding(now != null) { Box(modifier) { bar() } } else Fading(now != null, modifier) { bar() }
}

@Composable
private fun App.textOf(m: Message): String = when (m) {
    Message.ProductDeleted -> stringResource(Res.string.review_product_deleted)
    Message.ChargeDeleted -> stringResource(Res.string.review_charge_deleted)
    Message.ProductToCharge -> stringResource(Res.string.review_product_to_charge)
    is Message.PersonGone -> outOfTheBill(m.person)
    is Message.Copied -> if (m.from.isMe) stringResource(Res.string.copied_from_you) else stringResource(Res.string.copied_from, nameOf(m.from))
    Message.CopyRemoved -> stringResource(Res.string.copy_removed)
    Message.AllMarked -> stringResource(Res.string.all_marked)
    Message.AllUnmarked -> stringResource(Res.string.all_unmarked)
    Message.Duplicated -> stringResource(Res.string.duplicated)
    is Message.BillsGone -> pluralStringResource(Res.plurals.bills_gone, m.count, m.count)
    is Message.Restored -> pluralStringResource(Res.plurals.restored, m.count, m.count)
    is Message.RecentGone -> stringResource(Res.string.recent_gone, nameOf(m.who))
    Message.Rounded -> stringResource(Res.string.rounded)
}

/** "you" for oneself, or the name. */
@Composable
fun App.called(person: Person) = if (person.isMe) stringResource(Res.string.you) else nameOf(person)

@Composable
fun App.outOfTheBill(person: Person) = if (person.isMe) stringResource(Res.string.you_gone) else stringResource(Res.string.person_gone, nameOf(person))

/** The name of all that someone who is not in the bill any more took. */
@Composable
fun App.leftBy(person: Person) = if (person.isMe) stringResource(Res.string.left_by_me) else stringResource(Res.string.left_by, nameOf(person))

/** "Ana, Brais and 2 more". */
@Composable
fun joined(names: List<String>): String = when {
    names.size < 2 -> names.firstOrNull().orEmpty()
    names.size > 3 -> stringResource(Res.string.join_more, names.take(2).joinToString(", "), names.size - 2)
    else -> {
        val last = names.last()
        val soundsLikeI = es.soutullo.blitter.app.plain(last).let { it.startsWith("i") || it.startsWith("hi") && !it.startsWith("hie") }
        stringResource(if (soundsLikeI) Res.string.join_two_before_i else Res.string.join_two, names.dropLast(1).joinToString(", "), last)
    }
}

/** What is around something that is on top. Screen readers do not reach what is under it. */
@Composable
fun Modifier.closing(onClose: () -> Unit): Modifier {
    val label = stringResource(Res.string.close)
    return pointerInput(Unit) { detectTapGestures { onClose() } }.semantics { contentDescription = label; onClick { onClose(); true } }
}

/** Appears little by little. Never from zero: screen readers would keep taking it for hidden. */
fun Modifier.appearing(shown: () -> Float) = graphicsLayer { alpha = shown().coerceAtLeast(0.01f) }

/** Slides from the bottom, inside [OnTop]. Tapping out of it closes it. */
@Composable
fun BoxScope.Sheet(title: String, onClose: () -> Unit, ticket: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val shown = LocalShown.current
    Box(Modifier.matchParentSize().appearing(shown).background(colors.scrim).closing(onClose))
    val shape = if (ticket) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    Box(
        // A long one leaves something to tap above it.
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 24.dp).widthIn(max = 520.dp).fillMaxWidth()
            .graphicsLayer { translationY = (1 - shown()) * size.height }
            .clip(shape).background(colors.sheet).pointerInput(Unit) { detectTapGestures { } }
            .then(if (ticket) Modifier.dashedLine(colors.dash, top = true) else Modifier).semantics { paneTitle = title },
    ) {
        Column(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.onlyBottom()).verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val m = Modifier.fillMaxWidth().semantics { heading() }
            if (ticket) Printed(title, m, 20f, bold = true, align = TextAlign.Center)
            else Say(title, m, 20f, weight = FontWeight.Bold, align = TextAlign.Center)
            content()
        }
    }
}

/**
 * A text to write over. If [editing] is given, it takes the place of [text] while it has the cursor, and the first thing that is
 * written takes the place of it all, which is how amounts work. [onLong]: holding it without the cursor; with it, the text is
 * selected as usual.
 */
@Composable
fun Field(
    text: String, onText: (String) -> Unit, style: TextStyle, label: String, modifier: Modifier = Modifier,
    editing: (() -> String)? = null, hint: String = "", hintStyle: TextStyle = style, capital: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    action: ImeAction = ImeAction.Next, onAction: () -> Unit = {}, wanted: Boolean = false, onWanted: () -> Unit = {}, onFocus: (Boolean) -> Unit = {},
    onLong: (() -> Unit)? = null,
) {
    val field = remember { TextFieldState(text) }
    /** Marked, to be replaced by what is written. It is not a selection of the system, whose handles would cover what is below. */
    var marked by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    val writing = LocalWriting.current
    val told = remember { Told(text) }.also { it.tell = onText }
    DisposableEffect(Unit) { onDispose { writing.end(requester) } }
    // What changes somewhere else. An amount does not while it is being written.
    val follows = !focused || editing == null
    fun become(new: String) { told.last = new; field.setTextAndPlaceCursorAtEnd(new) }
    SideEffect { if (follows && !field.text.contentEquals(text)) become(text) }
    // What is written is told at once. This is for what does not go through there, like undoing with a real keyboard.
    LaunchedEffect(Unit) { snapshotFlow { field.text.toString() }.collect { told.now(it) } }
    // Without the cursor, a long text is seen from its start.
    val scroll = rememberScrollState()
    LaunchedEffect(focused) { if (!focused) scroll.scrollTo(0) }
    LaunchedEffect(wanted) {
        if (!wanted) return@LaunchedEffect
        // It is refused until it is on the screen.
        while (!requester.requestFocus(FocusDirection.Enter)) withFrameNanos { }
        onWanted()
    }
    val slanted = style.textAlign == TextAlign.End && style.fontFamily == LocalLetters.current.hand
    val mark = LocalTextSelectionColors.current.backgroundColor
    val held by rememberUpdatedState(onLong)
    val feel = LocalHapticFeedback.current
    val laid = remember { arrayOf<(() -> TextLayoutResult?)?>(null) }
    val fromStart = style.textAlign == TextAlign.Start || style.textAlign == TextAlign.Unspecified
    val look = remember(slanted, mark) {
        OutputTransformation {
            if (length == 0) return@OutputTransformation
            if (marked) addStyle(SpanStyle(background = mark), 0, length)
            // Handwritten digits lean out of their width and the field would cut the last one, so it ends with a narrow space.
            if (slanted) { append("\u00A0"); addStyle(SpanStyle(fontSize = 16.sp), length - 1, length) }
        }
    }
    BasicTextField(
        field,
        modifier.focusRequester(requester).onFocusChanged {
            if (it.isFocused != focused) {
                focused = it.isFocused
                if (focused) writing.start(requester) else writing.end(requester)
                told.now(field.text.toString())
                if (focused) become(if (editing != null) editing() else field.text.toString())
                marked = focused && editing != null
                onFocus(focused)
            }
        }.semantics { contentDescription = label },
        inputTransformation = {
            // Moving the cursor also comes here, without changes: then it is only not marked any more.
            if (marked && changes.changeCount > 0) replace(0, length, (0 until changes.changeCount).joinToString("") { asCharSequence().substring(changes.getRange(it)) })
            marked = false
            told.now(asCharSequence().toString())
        },
        textStyle = style, lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(if (marked && field.text.isNotEmpty()) Color.Transparent else colors.pen),
        keyboardOptions = KeyboardOptions(capital, keyboardType = if (editing != null) KeyboardType.Decimal else KeyboardType.Text, imeAction = action),
        onKeyboardAction = { onAction() },
        outputTransformation = look, scrollState = scroll, onTextLayout = { laid[0] = it },
        decorator = { inner ->
            Box(contentAlignment = when (style.textAlign) { TextAlign.End -> Alignment.CenterEnd; TextAlign.Center -> Alignment.Center; else -> Alignment.CenterStart }) {
                if (field.text.isEmpty() && hint.isNotEmpty()) BasicText(hint, Modifier.clearAndSetSemantics { }, hintStyle, maxLines = 1)
                inner()
                // The tap that starts writing an amount does not reach the field: it would put the cursor under the finger, and the amount would not be marked.
                // Neither does holding it when that has its own meaning: the field would select a word. A text gets the cursor under the finger all the same.
                if ((editing != null || onLong != null) && !focused) Box(Modifier.matchParentSize().pointerInput(onLong != null) {
                    detectTapGestures(
                        onLongPress = if (onLong == null) null else { _ -> held?.let { feel.performHapticFeedback(HapticFeedbackType.LongPress); it() } },
                    ) { at ->
                        if (requester.requestFocus(FocusDirection.Enter) && editing == null && fromStart) laid[0]?.invoke()?.let { text ->
                            val place = text.getOffsetForPosition(Offset(at.x, text.size.height / 2f))
                            field.edit { selection = TextRange(place) }
                        }
                    }
                })
            }
        },
    )
}

/** The last text that a field and the bill both know, so that only what the user writes is told. */
private class Told(var last: String) {
    var tell: (String) -> Unit = {}
    fun now(text: String) { if (text != last) { last = text; tell(text) } }
}
