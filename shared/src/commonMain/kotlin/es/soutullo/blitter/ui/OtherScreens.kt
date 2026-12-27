package es.soutullo.blitter.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.CameraStyle
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Theme
import es.soutullo.blitter.model.Money
import es.soutullo.blitter.model.percentText
import es.soutullo.blitter.res.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

@Composable
fun AdScreen(app: App, platform: Platform) {
    val seconds = (app.state.screen as? Screen.Ad)?.seconds ?: return
    LaunchedEffect(seconds) { if (seconds > 0) { delay(1000); app.adSecond() } }
    LaunchedEffect(platform.shop.adsRemoved) { if (platform.shop.adsRemoved) app.adsGone() }
    Page(
        stringResource(Res.string.ad_help),
        header = { TopBar(app) },
        footer = {
            Footer(app, line = false) {
                Link(stringResource(Res.string.remove_ads_and_wait), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { platform.shop.refresh(); app.show(Overlay.RemoveAds) }
                MainButton(if (seconds > 0) stringResource(Res.string.see_bill_in, seconds) else stringResource(Res.string.see_bill), enabled = seconds == 0) { app.adDone() }
            }
        },
        over = { OnTop(app) { seen, overlay -> if (overlay == Overlay.RemoveAds) ShopSheet(seen, platform) } },
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Say(stringResource(Res.string.ad_help), Modifier.padding(horizontal = 20.dp), color = colors.faded, align = TextAlign.Center)
            platform.Ad(Modifier.size(300.dp, 250.dp))
        }
    }
}

@Composable
private fun BoxScope.ShopSheet(app: App, platform: Platform) {
    val shop = platform.shop
    val removed = shop.adsRemoved
    Sheet(stringResource(if (removed) Res.string.support else Res.string.remove_ads), { app.show(null) }, ticket = false) {
        Say(stringResource(if (removed) Res.string.support_help else Res.string.remove_ads_help), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
        val offers = shop.offers
        if (offers.isEmpty()) Say(stringResource(Res.string.no_offers), Modifier.fillMaxWidth().padding(vertical = 16.dp), align = TextAlign.Center)
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (offer in offers) Row(
                Modifier.fillMaxWidth().tap { shop.buy(offer) }.border(1.5.dp, colors.lightDash, Soft).heightIn(min = 50.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
            ) { Say(offer.name, Modifier.weight(1f), weight = FontWeight.Medium); Say(offer.price, size = 14.5f, color = colors.faded) }
        }
        Link(stringResource(Res.string.not_now), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { app.show(null) }
    }
}

@Composable
fun SettingsScreen(app: App, platform: Platform) {
    val s = app.state
    val shop = platform.shop
    LaunchedEffect(Unit) { shop.refresh() }
    Page(
        stringResource(Res.string.settings),
        background = colors.desk,
        header = {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 18.dp, top = 8.dp).heightIn(min = 52.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                IconButton(Icon.BACK, stringResource(Res.string.back)) { app.back() }
                Say(stringResource(Res.string.settings), Modifier.semantics { heading() }, 22f, weight = FontWeight.Bold)
            }
        },
        over = {
            OnTop(app) { seen, overlay ->
                when (overlay) {
                    Overlay.RemoveAds -> ShopSheet(seen, platform)
                    Overlay.Theme -> Sheet(stringResource(Res.string.theme), { seen.show(null) }, ticket = false) {
                        Column { for (t in Theme.entries) Choice(stringResource(nameOf(t)), seen.state.settings.theme == t) { seen.theme(t) } }
                        Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { seen.show(null) }
                    }
                    Overlay.CameraStyle -> Sheet(stringResource(Res.string.camera_style), { seen.show(null) }, ticket = false) {
                        Column { for (t in CameraStyle.entries) Choice(stringResource(nameOf(t)), seen.state.settings.cameraStyle == t) { seen.cameraStyle(t) } }
                        Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { seen.show(null) }
                    }
                    Overlay.NoMail -> Sheet(stringResource(Res.string.no_mail_title), { seen.show(null) }, ticket = false) {
                        Say(stringResource(Res.string.no_mail_help, platform.developerMail), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                        MainButton(stringResource(Res.string.copy_address)) { platform.copy(platform.developerMail); seen.show(null) }
                        Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { seen.show(null) }
                    }
                    Overlay.EraseAll -> Sheet(stringResource(Res.string.erase_title), { seen.show(null) }, ticket = false) {
                        Say(stringResource(Res.string.erase_message), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                        MainButton(stringResource(Res.string.erase_all)) { seen.eraseAll() }
                        Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { seen.show(null) }
                    }
                    else -> {}
                }
            }
        },
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp)) {
            if (!shop.adsRemoved) Card { RemoveAds { app.show(Overlay.RemoveAds) } }
            Group(
                stringResource(Res.string.new_bills),
                { DefaultTip(app) },
                { Option(Icon.COIN, stringResource(Res.string.currency), "${currencyName(platform, app.usualMoney)} (${app.usualMoney.symbol})") { app.chooseCurrency() } },
            )
            Group(
                stringResource(Res.string.the_app),
                { Option(Icon.MOON, stringResource(Res.string.theme), stringResource(nameOf(s.settings.theme))) { app.show(Overlay.Theme) } },
                { Option(Icon.CAMERA, stringResource(Res.string.camera_style), stringResource(nameOf(s.settings.cameraStyle))) { app.show(Overlay.CameraStyle) } },
                if (platform.canVibrate) ({ Vibration(s.settings.vibration, app::vibration) }) else null,
            )
            Group(
                stringResource(Res.string.your_data),
                { Option(Icon.BIN, stringResource(Res.string.trash)) { app.trash() } },
                if (app.hasData) ({ Option(Icon.ERASER, stringResource(Res.string.erase)) { app.show(Overlay.EraseAll) } }) else null,
            )
            Group(
                "Blitter",
                if (shop.adsRemoved) ({ Option(Icon.HEART, stringResource(Res.string.support)) { app.show(Overlay.RemoveAds) } }) else null,
                { Option(Icon.MAIL, stringResource(Res.string.contact)) { if (!platform.writeToDeveloper()) app.show(Overlay.NoMail) } },
                if (platform.hasPrivacyPolicy) ({ Option(Icon.SHIELD, stringResource(Res.string.privacy)) { platform.openPrivacyPolicy() } }) else null,
            )
            Say("Blitter ${platform.version}", Modifier.fillMaxWidth().padding(vertical = 20.dp), 14f, colors.faded, align = TextAlign.Center)
        }
    }
}

@Composable
private fun currencyName(platform: Platform, money: Money) = remember(money.code) { platform.currencies().firstOrNull { it.code == money.code }?.name ?: money.code }

private fun nameOf(theme: Theme) = when (theme) { Theme.SYSTEM -> Res.string.theme_system; Theme.LIGHT -> Res.string.theme_light; Theme.DARK -> Res.string.theme_dark }

private fun nameOf(style: CameraStyle) = when (style) {
    CameraStyle.FRAME -> Res.string.camera_frame; CameraStyle.BAR -> Res.string.camera_bar; CameraStyle.MISSING -> Res.string.camera_missing
    CameraStyle.TICKET -> Res.string.camera_ticket; CameraStyle.PEN -> Res.string.camera_pen
}

@Composable
private fun DefaultTip(app: App) {
    var on by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val tip = app.state.settings.defaultTip
    Setting(Icon.TIP, stringResource(Res.string.default_tip), help = stringResource(Res.string.default_tip_help), helping = on) {
        Field(
            app.percent(tip), app::defaultTip, LocalLetters.current.plain(17f, colors.pen, FontWeight.SemiBold).copy(textAlign = TextAlign.End), stringResource(Res.string.default_tip),
            Modifier.width(grown(76.dp)).height(tall(48.dp, 22f)).then(if (on) Modifier.solidLine(colors.pen, 2.dp) else Modifier), editing = { if (tip > 0) percentText(tip, app.money.decimal) else "" },
            action = ImeAction.Done, onAction = { focus.clearFocus() }, onFocus = { on = it },
        )
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().background(colors.ticket, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp), content = content)

/** A card with a title and a line between its rows. The ones that are null are not there. */
@Composable
private fun Group(title: String, vararg rows: (@Composable () -> Unit)?) {
    Say(title, Modifier.padding(start = 4.dp, top = 18.dp, bottom = 7.dp).semantics { heading() }, 14f, colors.faded, FontWeight.SemiBold)
    Card {
        rows.filterNotNull().forEachIndexed { i, row ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
            row()
        }
    }
}

@Composable
private fun RemoveAds(action: () -> Unit) =
    Setting(Icon.NO_ADS, stringResource(Res.string.remove_ads), Modifier.tap(action = action), stringResource(Res.string.remove_ads_summary), colors.pen) { Drawing(Icon.RIGHT, size = 20.dp, color = colors.faded) }

/** The [value] goes on the right or, with big letters, below. */
@Composable
private fun Option(icon: Icon, name: String, value: String = "", action: () -> Unit) {
    val below = bigLetters()
    Row(Modifier.fillMaxWidth().tap(action = action).heightIn(min = 54.dp).padding(vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Drawing(icon, color = colors.faded)
        if (below) Column { Name(name); if (value.isNotEmpty()) Value(value) }
        else { Name(name); if (value.isNotEmpty()) Value(value, Modifier.weight(1f), TextAlign.End) }
    }
}

@Composable private fun Name(text: String) = Say(text, size = 16.5f, weight = FontWeight.SemiBold)
@Composable private fun Value(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Unspecified) = Say(text, modifier, 15.5f, colors.pen, FontWeight.Medium, align = align)

@Composable
private fun Setting(icon: Icon, name: String, modifier: Modifier = Modifier, help: String = "", color: Color = colors.faded, helping: Boolean = help.isNotEmpty(), end: @Composable () -> Unit) {
    val room by turning(helping || bigLetters())
    Row(Modifier.fillMaxWidth().then(modifier).heightIn(min = 54.dp).padding(vertical = 2.dp + 6.dp * room), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Drawing(icon, color = color)
        Column(Modifier.weight(1f)) {
            Name(name)
            FoldingWhole(helping) { Say(help, Modifier.padding(top = 1.dp), 14f, colors.faded) }
        }
        end()
    }
}

/** It can be felt when turning it on. */
@Composable
private fun Vibration(on: Boolean, change: (Boolean) -> Unit) {
    val feel = LocalHapticFeedback.current
    Setting(
        Icon.VIBRATION, stringResource(Res.string.vibration),
        Modifier.tap(role = Role.Switch) { change(!on); feel.performHapticFeedback(HapticFeedbackType.Confirm) }.semantics { toggleableState = ToggleableState(on) },
    ) { Switch(on) }
}

@Composable
private fun Switch(on: Boolean) {
    val place by animateDpAsState(if (on) 20.dp else 0.dp, if (LocalStill.current) snap() else tween(140))
    Box(Modifier.size(46.dp, 26.dp).background(if (on) colors.pen else colors.faded, CircleShape).padding(3.dp)) {
        Box(Modifier.offset { IntOffset(place.roundToPx(), 0) }.size(20.dp).background(colors.paper, CircleShape))
    }
}

@Composable
private fun Choice(text: String, on: Boolean, action: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(role = Role.RadioButton, action = action).heightIn(min = 52.dp).semantics { selected = on }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Radio(on)
    Say(text, size = 16.5f)
}
