package es.soutullo.blitter.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.CameraStyle
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Photo
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Sight
import es.soutullo.blitter.receipt.Scan
import es.soutullo.blitter.res.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private val DarkRoom = Color(0xFF111111)
/** From here on, the camera says that it is almost there. */
private const val ALMOST = 0.7f
/** Before this, it is too soon to say what is missing. */
private const val FIRST = 0.2f

@Composable
fun CameraScreen(app: App, platform: Platform) {
    val name = stringResource(Res.string.new_bill)
    Box(Modifier.fillMaxSize().semantics { paneTitle = name }) { Camera(app, platform) }
}

@Composable
private fun Camera(app: App, platform: Platform) {
    val s = app.state
    val given = (s.screen as? Screen.Camera)?.given == true
    /** The camera does not open while it is only seen behind another page that may leave. */
    var opened by remember { mutableStateOf(!app.still && !given) }
    LaunchedEffect(app, given) { if (!app.still && !given) opened = true }
    val now by rememberUpdatedState(app)
    val feel = LocalHapticFeedback.current
    val rest = (s.screen as? Screen.Camera)?.rest == true
    var caught by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Int, Photo?>?>(null) }
    var turn by remember { mutableIntStateOf(0) }
    val permission = platform.camera.permission(opened && s.overlay == null)
    val onPhoto = { photo: Photo? -> result = turn++ to photo }
    val gallery = platform.camera.gallery(onPhoto) { reading = true }

    var shots by remember { mutableIntStateOf(0) }
    /** Taken while pointing, but the products do not add up: a sharper one may be better. */
    var first by remember { mutableStateOf<Photo?>(null) }

    LaunchedEffect(result) {
        val photo = result ?: return@LaunchedEffect
        if (caught && first == null && photo.second != null && !app.addsUp(photo.second)) {
            first = photo.second; result = null; shots++
            return@LaunchedEffect
        }
        // Long enough to see the frame closed.
        if (app.sight == Sight.GOT_IT) delay(420) else if (caught) feel.performHapticFeedback(HapticFeedbackType.Confirm)
        app.photoTaken(app.best(first, photo.second))
        first = null; caught = false; reading = false; result = null
    }

    // The user looks at the receipt, not at the screen.
    LaunchedEffect(app.sight) { if (app.sight == Sight.GOT_IT && opened) feel.performHapticFeedback(HapticFeedbackType.Confirm) }

    if (!permission.granted && !given) NoPermission(app, permission.ask, gallery)
    else {
        if (opened) platform.WhiteBars()
        var torch by remember { mutableStateOf(false) }
        val style = s.settings.cameraStyle
        val got = app.sight == Sight.GOT_IT
        val help = when {
            got -> Res.string.got_it
            reading || caught || given -> Res.string.reading
            app.sight == Sight.NO_READER -> Res.string.no_reader
            app.sight == Sight.RECEIPT -> when {
                app.progress < FIRST -> Res.string.reading_receipt
                app.seen?.best?.total == null -> Res.string.total_missing
                app.progress > ALMOST -> Res.string.almost
                else -> Res.string.checking_sum
            }
            app.sight == Sight.FAR -> Res.string.too_far
            rest -> Res.string.photo_rest_tip
            else -> Res.string.photo_tip
        }
        val part = animateFloatAsState(app.progress, if (LocalStill.current) snap() else tween(220))
        val frame = Modifier.framed(Color.White, 3.5.dp, Color(0xFF6F95FF)) { if (style == CameraStyle.FRAME) part.value else 0f }
        val advice = @Composable { if (s.overlay == null) Advice(style, stringResource(help), got, working = !got && help != Res.string.no_reader, part, Modifier.padding(horizontal = 12.dp)) }
        val light = @Composable { RoundButton(Icon.LIGHT, stringResource(Res.string.light), torch) { torch = !torch } }
        val close = @Composable { RoundButton(Icon.CLOSE, stringResource(Res.string.close)) { app.back() } }
        val pickFromGallery = @Composable { LabelledIcon(Icon.GALLERY, stringResource(Res.string.gallery), gallery) }
        val writeByHand = @Composable { LabelledIcon(Icon.PENCIL, stringResource(Res.string.by_hand)) { app.byHand() } }
        Box(Modifier.fillMaxSize().background(DarkRoom)) {
            // Under everything else, also when the phone turns.
            if (opened) platform.camera.Preview(
                Modifier.fillMaxSize(), torch, shots,
                onRead = { page ->
                    if (reading || caught || result != null) Scan.NOTHING else now.read(page).also { if (it == Scan.TAKE || it == Scan.TAKE_KEPT) caught = true }
                },
                onPhoto = onPhoto,
            )
            if (style == CameraStyle.PEN) PenMarks(app, got)
            val inside = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
            if (isLow()) Row(inside.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp)) {
                Column(Modifier.fillMaxHeight(), Arrangement.SpaceBetween) { close(); pickFromGallery() }
                Box(Modifier.weight(1f).fillMaxHeight().then(frame), Alignment.Center) { WhatWasRead(app, style, got, Modifier.align(Alignment.BottomCenter).padding(14.dp)); advice() }
                Column(Modifier.fillMaxHeight(), Arrangement.SpaceBetween, Alignment.End) { light(); writeByHand() }
            }
            else Column(inside.padding(top = 8.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween) { close(); light() }
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp).then(frame), Alignment.Center) { advice() }
                WhatWasRead(app, style, got)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween) { pickFromGallery(); writeByHand() }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        OnTop(app) { seen, overlay ->
            when (overlay) {
                Overlay.NoTotal -> Sheet(stringResource(Res.string.no_total_title), { seen.back() }) {
                    Say(stringResource(Res.string.no_total_help), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                    MainButton(stringResource(Res.string.another_photo)) { seen.photoOfTheRest() }
                    Link(stringResource(Res.string.it_is_complete), Modifier.fillMaxWidth(), align = Alignment.Center) { seen.photoIsComplete() }
                }
                Overlay.NoProducts, Overlay.NotRead -> Sheet(stringResource(if (overlay == Overlay.NotRead) Res.string.not_read_title else Res.string.no_products_title), { seen.back() }) {
                    Say(stringResource(if (overlay == Overlay.NotRead) Res.string.not_read_help else Res.string.no_products_help), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                    MainButton(stringResource(Res.string.repeat_photo)) { seen.back() }
                    OtherWays(seen) { seen.back(); gallery() }
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun OtherWays(app: App, gallery: () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    Link(stringResource(Res.string.from_gallery), icon = Icon.GALLERY, action = gallery)
    Link(stringResource(Res.string.write_by_hand), icon = Icon.PENCIL) { app.byHand() }
}

@Composable
private fun RoundButton(icon: Icon, label: String, on: Boolean? = null, action: () -> Unit) = Box(
    Modifier.size(48.dp).tap(label, action = action).background(if (on == true) Color.White else Color(0x88000000), CircleShape)
        .semantics { if (on != null) toggleableState = ToggleableState(on) },
    Alignment.Center,
) { Drawing(icon, color = if (on == true) Color.Black else Color.White) }

@Composable
private fun LabelledIcon(icon: Icon, text: String, action: () -> Unit) = Row(
    Modifier.tap(action = action).background(Color(0x88000000), CircleShape).heightIn(min = 52.dp).padding(start = 16.dp, end = 19.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) { Drawing(icon, color = Color.White); Say(text, size = 15f, color = Color.White, weight = FontWeight.SemiBold) }

@Composable
private fun NoPermission(app: App, ask: () -> Unit, gallery: () -> Unit) = Column(
    Modifier.fillMaxSize().background(colors.paper).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    IconButton(Icon.CLOSE, stringResource(Res.string.close), Modifier.align(Alignment.Start).padding(top = 6.dp)) { app.back() }
    Box(Modifier.weight(1f), Alignment.Center) {
        Column(Modifier.widthIn(max = 280.dp).framed(colors.pen).padding(horizontal = 24.dp, vertical = 60.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Printed(stringResource(Res.string.permission_title), size = 21f, bold = true, align = TextAlign.Center)
            Say(stringResource(Res.string.permission_help), color = colors.faded, align = TextAlign.Center)
        }
    }
    Column(Modifier.widthIn(max = 480.dp).padding(bottom = 14.dp), Arrangement.spacedBy(6.dp)) {
        MainButton(stringResource(Res.string.give_permission), action = ask)
        OtherWays(app, gallery)
    }
}
