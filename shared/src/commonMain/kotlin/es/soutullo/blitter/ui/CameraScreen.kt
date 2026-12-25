package es.soutullo.blitter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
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
        // Long enough to read that it worked.
        if (app.sight == Sight.GOT_IT) delay(650) else if (caught) feel.performHapticFeedback(HapticFeedbackType.Confirm)
        app.photoTaken(app.best(first, photo.second))
        first = null; caught = false; reading = false; result = null
    }

    // The user looks at the receipt, not at the screen.
    LaunchedEffect(app.sight) { if (app.sight == Sight.GOT_IT && opened) feel.performHapticFeedback(HapticFeedbackType.Confirm) }

    if (!permission.granted && !given) NoPermission(app, permission.ask, gallery)
    else {
        if (opened) platform.WhiteStatusBar()
        var torch by remember { mutableStateOf(false) }
        val low = isLow()
        // The camera stays open when the phone turns and the buttons change their place.
        val camera = remember {
            movableContentOf {
                platform.camera.Preview(
                    Modifier.fillMaxSize(), torch, shots,
                    onRead = { page ->
                        if (reading || caught || result != null) Scan.NOTHING else now.read(page).also { if (it == Scan.TAKE || it == Scan.TAKE_KEPT) caught = true }
                    },
                    onPhoto = onPhoto,
                )
            }
        }
        val preview = @Composable { size: Modifier ->
            Box(size) {
                if (opened) camera()
                val got = app.sight == Sight.GOT_IT
                Box(
                    Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = if (low) 72.dp else 26.dp, vertical = if (low) 14.dp else 66.dp)
                        .framed(if (got) Color(0xFF6F95FF) else Color.White, if (got) 5.dp else 3.5.dp),
                )
                Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(8.dp), Arrangement.SpaceBetween) {
                    RoundButton(Icon.CLOSE, stringResource(Res.string.close)) { app.back() }
                    RoundButton(Icon.LIGHT, stringResource(Res.string.light), torch) { torch = !torch }
                }
                val help = when {
                    got -> Res.string.got_it
                    reading || caught || given -> Res.string.reading
                    app.sight == Sight.NO_READER -> Res.string.no_reader
                    app.sight == Sight.RECEIPT -> Res.string.reading_receipt
                    rest -> Res.string.photo_rest_tip
                    else -> Res.string.photo_tip
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp, vertical = 18.dp).background(if (got) Color.White else Color(0xBB000000), Soft)
                        .padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    if (got) Written(stringResource(help), size = 25f, color = Light.pen)
                    else Say(stringResource(help), size = 14f, color = Color.White, weight = FontWeight.Medium, align = TextAlign.Center)
                }
            }
        }
        val pickFromGallery = @Composable { LabelledIcon(Icon.GALLERY, stringResource(Res.string.gallery), gallery) }
        val writeByHand = @Composable { LabelledIcon(Icon.PENCIL, stringResource(Res.string.by_hand)) { app.byHand() } }
        if (low) Row(Modifier.fillMaxSize().background(DarkRoom)) {
            preview(Modifier.weight(1f).fillMaxHeight())
            Column(
                Modifier.fillMaxHeight().background(colors.paper).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)).padding(horizontal = 14.dp, vertical = 18.dp),
                Arrangement.SpaceEvenly, Alignment.CenterHorizontally,
            ) { pickFromGallery(); writeByHand() }
        }
        else Column(Modifier.fillMaxSize().background(DarkRoom)) {
            preview(Modifier.weight(1f).fillMaxWidth())
            Box(Modifier.fillMaxWidth().background(colors.paper), Alignment.Center) {
                Row(
                    Modifier.windowInsetsPadding(WindowInsets.navigationBars).widthIn(max = 520.dp).fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 14.dp, bottom = 16.dp),
                    Arrangement.SpaceEvenly, Alignment.CenterVertically,
                ) { pickFromGallery(); writeByHand() }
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
private fun LabelledIcon(icon: Icon, text: String, action: () -> Unit) = Column(
    Modifier.tap(action = action).widthIn(min = 68.dp).heightIn(min = 60.dp), Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) { Drawing(icon, size = 26.dp, color = colors.pen); Say(text, size = 13f, color = colors.pen, weight = FontWeight.SemiBold) }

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
