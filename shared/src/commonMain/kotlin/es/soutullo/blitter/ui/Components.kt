@file:Suppress("DEPRECATION") // Fields with their own state do not fit a text that lives in the bill.

package es.soutullo.blitter.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Message
import es.soutullo.blitter.res.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

val Soft = RoundedCornerShape(4.dp)

@Composable fun keyboardOpen() = WindowInsets.ime.getBottom(LocalDensity.current) > 0

/** A phone on its side: there is no height for everything, one thing over another. */
@Composable
fun isLow() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.let { it.height.toDp() < 480.dp && it.width > it.height } }

/** Tap that dims what is touched. */
@Composable
fun Modifier.tap(label: String? = null, role: Role? = Role.Button, enabled: Boolean = true, action: () -> Unit): Modifier {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    return this.clickable(touches, null, enabled, label, role, action).alpha(if (pressed) 0.55f else 1f)
}

/** A page of the app: what is at the top, what scrolls and what stays at the bottom. */
@Composable
fun Page(
    background: Color = colors.paper,
    header: @Composable ColumnScope.() -> Unit,
    footer: @Composable (ColumnScope.() -> Unit)? = null,
    over: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) = Box(Modifier.fillMaxSize().background(background), Alignment.TopCenter) {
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
fun TopBar(app: App, middle: String = "", right: @Composable RowScope.() -> Unit = {}) =
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 6.dp).heightIn(min = 48.dp)) {
        IconButton(Icon.BACK, stringResource(Res.string.back), Modifier.align(Alignment.CenterStart)) { app.back() }
        if (middle.isNotEmpty()) Say(middle, Modifier.align(Alignment.Center).padding(horizontal = 56.dp), 14.5f, colors.faded, lines = 1)
        Row(Modifier.align(Alignment.CenterEnd), content = right)
    }

@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    Printed(text, modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 12.dp).semantics { heading() }, 22f, align = TextAlign.Center, bold = true)

@Composable
fun IconButton(icon: Icon, label: String, modifier: Modifier = Modifier, color: Color = colors.ink, size: Dp = 24.dp, action: () -> Unit) =
    Box(modifier.size(48.dp).tap(label, action = action).semantics { contentDescription = label }, Alignment.Center) { Drawing(icon, size = size, color = color) }

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: Icon? = null, action: () -> Unit) = Row(
    modifier.fillMaxWidth().tap(enabled = enabled, action = action).background(if (enabled) colors.button else colors.buttonOff, Soft)
        .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
    Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
) {
    if (icon != null) Drawing(icon, color = Color.White)
    Say(text, size = 17f, color = if (enabled) Color.White else colors.buttonOffText, weight = FontWeight.SemiBold, align = TextAlign.Center)
}

@Composable
fun BorderButton(text: String, modifier: Modifier = Modifier, action: () -> Unit) = Box(
    modifier.fillMaxWidth().tap(action = action).border(1.5.dp, colors.pen, Soft).heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp), Alignment.Center,
) { Say(text, size = 17f, color = colors.pen, weight = FontWeight.SemiBold, align = TextAlign.Center) }

/** Text that can be tapped. */
@Composable
fun Link(text: String, modifier: Modifier = Modifier, size: Float = 15f, icon: Icon? = null, align: Alignment = Alignment.CenterStart, enabled: Boolean = true, action: () -> Unit) =
    Box(modifier.tap(enabled = enabled, action = action).heightIn(min = 48.dp), align) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Drawing(icon, size = 20.dp, color = colors.pen)
            Say(text, size = size, color = if (enabled) colors.pen else colors.faded, weight = FontWeight.SemiBold, lines = 2)
        }
    }

/** The bottom of a receipt page, with the undo message over it. */
@Composable
fun Footer(app: App, line: Boolean = true, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxWidth()) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).then(if (line) Modifier.dashedLine(colors.dash, top = true) else Modifier)
            .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), content = content,
    )
    UndoBar(app, Modifier.align(Alignment.TopCenter).above())
}

/** Places it right over the top of its container. */
private fun Modifier.above() = layout { measurable, constraints ->
    val it = measurable.measure(constraints)
    layout(it.width, 0) { it.place(0, -it.height - 8.dp.roundToPx()) }
}

/** Does not take any height, so what is around it does not move. */
fun Modifier.overflowing() = layout { measurable, constraints ->
    val it = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
    layout(it.width, 0) { it.place(0, -it.height / 2) }
}

private fun WindowInsets.onlyBottom() = only(WindowInsetsSides.Bottom)

@Composable
fun UndoBar(app: App, modifier: Modifier = Modifier) {
    val message = app.state.undo?.message ?: return
    Row(
        modifier.padding(horizontal = 14.dp).fillMaxWidth().background(colors.bar, Soft).padding(start = 16.dp, end = 4.dp).heightIn(min = 48.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Say(textOf(app, message), Modifier.weight(1f).padding(vertical = 8.dp), 15f, Color.White)
        Box(Modifier.tap { app.undo() }.heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.Center) {
            Say(stringResource(Res.string.undo), size = 15f, color = if (colors.dark) colors.pen else Color(0xFFAFC4FF), weight = FontWeight.Bold)
        }
    }
}

@Composable
private fun textOf(app: App, m: Message): String = when (m) {
    is Message.LineGone -> stringResource(Res.string.line_gone, m.name)
    is Message.PersonGone -> if (app.isMe(m.name)) stringResource(Res.string.you_gone) else stringResource(Res.string.person_gone, m.name)
    is Message.Copied -> if (app.isMe(m.from)) stringResource(Res.string.copied_from_you) else stringResource(Res.string.copied_from, m.from)
    Message.CopyRemoved -> stringResource(Res.string.copy_removed)
    Message.AllMarked -> stringResource(Res.string.all_marked)
    Message.AllUnmarked -> stringResource(Res.string.all_unmarked)
    Message.Duplicated -> stringResource(Res.string.duplicated)
    is Message.BillsGone -> pluralStringResource(Res.plurals.bills_gone, m.count, m.count)
    is Message.RecentGone -> stringResource(Res.string.recent_gone, m.name)
}

fun App.isMe(name: String) = name.trim().equals(words.me, ignoreCase = true)

/** "you" for oneself, or the name. */
@Composable
fun App.called(name: String) = if (isMe(name)) stringResource(Res.string.you) else name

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

/** Slides from the bottom. Tapping out of it closes it. */
@Composable
fun BoxScope.Sheet(title: String, onClose: () -> Unit, ticket: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val still = LocalStill.current
    val shown = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f) }
    Box(Modifier.matchParentSize().graphicsLayer { alpha = shown.value }.background(colors.scrim).pointerInput(Unit) { detectTapGestures { onClose() } })
    val shape = if (ticket) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    Box(
        Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp).fillMaxWidth()
            .graphicsLayer { translationY = (1 - shown.value) * size.height }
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

/** Handwritten digits lean out of their width and the field would cut the last one, so it ends with a narrow space. */
private val Slanted = VisualTransformation { text ->
    if (text.isEmpty()) return@VisualTransformation TransformedText(text, OffsetMapping.Identity)
    val end = AnnotatedString("\u00A0", SpanStyle(fontSize = 16.sp))
    TransformedText(text + end, object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = offset
        override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(text.length)
    })
}

/**
 * A text to write over. If [editing] is given, it replaces [text] while it has the cursor and is selected whole, which is
 * how amounts work.
 */
@Composable
fun Field(
    text: String, onText: (String) -> Unit, style: TextStyle, label: String, modifier: Modifier = Modifier,
    editing: (() -> String)? = null, hint: String = "", hintStyle: TextStyle = style, capital: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    action: ImeAction = ImeAction.Next, onAction: () -> Unit = {}, wanted: Boolean = false, onWanted: () -> Unit = {}, onFocus: (Boolean) -> Unit = {},
) {
    var value by remember { mutableStateOf(TextFieldValue(text)) }
    var focused by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    if (!focused || editing == null) if (value.text != text) value = TextFieldValue(text, TextRange(text.length))
    LaunchedEffect(wanted) { if (wanted) { delay(60); requester.requestFocus(); onWanted() } }
    LaunchedEffect(selecting) { if (selecting) { delay(350); selecting = false } }
    BasicTextField(
        value,
        { new ->
            // The tap that focuses it arrives late, with the cursor and maybe the text of before.
            if (selecting && (new.text == value.text || new.text == text)) return@BasicTextField
            selecting = false
            val changed = new.text != value.text
            value = new
            if (changed) onText(new.text)
        },
        modifier.focusRequester(requester).onFocusChanged {
            if (it.isFocused != focused) {
                focused = it.isFocused
                if (editing != null) {
                    val now = if (focused) editing() else text
                    value = TextFieldValue(now, if (focused) TextRange(0, now.length) else TextRange.Zero)
                    selecting = focused && now.isNotEmpty()
                } else value = value.copy(selection = if (focused) TextRange(value.text.length) else TextRange.Zero)
                onFocus(focused)
            }
        }.semantics { contentDescription = label },
        singleLine = true, textStyle = style, visualTransformation = if (style.textAlign == TextAlign.End && style.fontFamily == LocalLetters.current.hand) Slanted else VisualTransformation.None, cursorBrush = SolidColor(colors.pen),
        keyboardOptions = KeyboardOptions(capital, keyboardType = if (editing != null) KeyboardType.Decimal else KeyboardType.Text, imeAction = action),
        keyboardActions = KeyboardActions { onAction() },
        decorationBox = { inner ->
            Box(contentAlignment = when (style.textAlign) { TextAlign.End -> Alignment.CenterEnd; TextAlign.Center -> Alignment.Center; else -> Alignment.CenterStart }) {
                if (value.text.isEmpty() && hint.isNotEmpty()) androidx.compose.foundation.text.BasicText(hint, style = hintStyle, maxLines = 1)
                inner()
            }
        },
    )
}
