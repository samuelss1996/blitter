package es.soutullo.blitter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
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
import es.soutullo.blitter.res.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

@Composable
fun CameraScreen(app: App, platform: Platform) {
    val s = app.state
    val rest = (s.screen as? Screen.Camera)?.rest == true
    var caught by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Int, Photo?>?>(null) }
    var turn by remember { mutableIntStateOf(0) }
    val permission = platform.camera.permission()
    val onPhoto = { photo: Photo? -> result = turn++ to photo }
    val gallery = platform.camera.gallery(onPhoto) { reading = true }

    LaunchedEffect(result) {
        val photo = result ?: return@LaunchedEffect
        // Long enough to read that it worked.
        if (caught) delay(650)
        app.photoTaken(photo.second)
        caught = false; reading = false; result = null
    }

    if (!permission.granted) NoPermission(app, permission.ask, gallery)
    else {
        platform.WhiteStatusBar()
        var torch by remember { mutableStateOf(false) }
        var shots by remember { mutableIntStateOf(0) }
        val low = isLow()
        val preview = @Composable { size: Modifier ->
            Box(size) {
                platform.camera.Preview(
                    Modifier.fillMaxSize(), torch, shots,
                    found = { page -> !reading && !caught && result == null && app.found(page).also { if (it) caught = true } }, onPhoto = onPhoto,
                )
                Box(
                    Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = if (low) 72.dp else 26.dp, vertical = if (low) 14.dp else 66.dp)
                        .framed(if (caught) Color(0xFF6F95FF) else Color.White, if (caught) 5.dp else 3.5.dp),
                )
                Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(8.dp), Arrangement.SpaceBetween) {
                    RoundButton(Icon.CLOSE, stringResource(Res.string.close)) { app.back() }
                    RoundButton(Icon.LIGHT, stringResource(Res.string.light), torch) { torch = !torch }
                }
                val help = when {
                    caught -> Res.string.got_it
                    reading -> Res.string.reading
                    rest -> Res.string.photo_rest_tip
                    else -> Res.string.photo_tip
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp, vertical = 18.dp).background(if (caught) Color.White else Color(0xBB000000), Soft)
                        .padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    if (caught) Written(stringResource(help), size = 25f, color = Color(0xFF1B46C9))
                    else Say(stringResource(help), size = 14f, color = Color.White, weight = FontWeight.Medium, align = TextAlign.Center)
                }
            }
        }
        val pickFromGallery = @Composable { LabelledIcon(Icon.GALLERY, stringResource(Res.string.gallery), gallery) }
        val writeByHand = @Composable { LabelledIcon(Icon.PENCIL, stringResource(Res.string.by_hand)) { app.byHand() } }
        val shutter = @Composable {
            val label = stringResource(Res.string.shoot)
            Box(
                Modifier.tap(label, enabled = !reading && !caught) { reading = true; shots++ }.semantics { contentDescription = label }
                    .size(72.dp).border(3.5.dp, colors.pen, CircleShape).padding(8.dp).background(colors.pen, CircleShape),
            )
        }
        if (low) Row(Modifier.fillMaxSize().background(Color(0xFF111111))) {
            preview(Modifier.weight(1f).fillMaxHeight())
            Column(
                Modifier.fillMaxHeight().background(colors.paper).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)).padding(horizontal = 14.dp, vertical = 18.dp),
                Arrangement.SpaceBetween, Alignment.CenterHorizontally,
            ) { pickFromGallery(); shutter(); writeByHand() }
        }
        else Column(Modifier.fillMaxSize().background(Color(0xFF111111))) {
            preview(Modifier.weight(1f).fillMaxWidth())
            Box(Modifier.fillMaxWidth().background(colors.paper), Alignment.Center) {
                Row(
                    Modifier.windowInsetsPadding(WindowInsets.navigationBars).widthIn(max = 520.dp).fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 14.dp, bottom = 16.dp),
                    Arrangement.SpaceBetween, Alignment.CenterVertically,
                ) { pickFromGallery(); shutter(); writeByHand() }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (s.overlay) {
            Overlay.NoTotal -> Sheet(stringResource(Res.string.no_total_title), { app.back() }) {
                Say(stringResource(Res.string.no_total_help), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                MainButton(stringResource(Res.string.another_photo)) { app.photoOfTheRest() }
                Link(stringResource(Res.string.it_is_complete), Modifier.fillMaxWidth(), align = Alignment.Center) { app.photoIsComplete() }
            }
            Overlay.NoProducts, Overlay.NotRead -> Sheet(stringResource(if (s.overlay == Overlay.NotRead) Res.string.not_read_title else Res.string.no_products_title), { app.back() }) {
                Say(stringResource(if (s.overlay == Overlay.NotRead) Res.string.not_read_help else Res.string.no_products_help), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                MainButton(stringResource(Res.string.repeat_photo)) { app.back() }
                OtherWays(app) { app.back(); gallery() }
            }
            else -> {}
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
        .semantics { contentDescription = label; if (on != null) toggleableState = if (on) ToggleableState.On else ToggleableState.Off },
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
