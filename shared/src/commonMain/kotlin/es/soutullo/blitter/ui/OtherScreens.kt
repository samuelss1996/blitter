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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.Theme
import es.soutullo.blitter.model.Money
import es.soutullo.blitter.model.percentText
import es.soutullo.blitter.res.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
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
                        Column { for (t in Theme.entries) ThemeOption(t, seen.state.settings.theme == t) { seen.theme(t) } }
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
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp)) {
            DefaultTip(app)
            Option(stringResource(Res.string.currency), (if (s.settings.currency == null) stringResource(Res.string.currency_system) else currencyName(platform, app.usualMoney)) + " (${app.usualMoney.symbol})") { app.chooseCurrency() }
            Option(stringResource(Res.string.theme), stringResource(nameOf(s.settings.theme))) { app.show(Overlay.Theme) }
            if (platform.canVibrate) Vibration(s.settings.vibration, app::vibration)
            if (shop.adsRemoved) Option(stringResource(Res.string.support), stringResource(Res.string.support_summary)) { app.show(Overlay.RemoveAds) }
            else Option(stringResource(Res.string.remove_ads), stringResource(Res.string.remove_ads_summary)) { app.show(Overlay.RemoveAds) }
            Option(stringResource(Res.string.contact), stringResource(Res.string.contact_help)) { if (!platform.writeToDeveloper()) app.show(Overlay.NoMail) }
            if (platform.hasPrivacyPolicy) Option(stringResource(Res.string.privacy)) { platform.openPrivacyPolicy() }
            Option(stringResource(Res.string.trash), pluralStringResource(Res.plurals.trash_help, App.DAYS_IN_TRASH, App.DAYS_IN_TRASH)) { app.trash() }
            if (app.hasData) Option(stringResource(Res.string.erase), stringResource(Res.string.erase_help)) { app.show(Overlay.EraseAll) }
            Say("Blitter ${platform.version}", Modifier.fillMaxWidth().padding(vertical = 22.dp), 14f, colors.faded, align = TextAlign.Center)
        }
    }
}

@Composable
private fun currencyName(platform: Platform, money: Money) = remember(money.code) { platform.currencies().firstOrNull { it.code == money.code }?.name ?: money.code }

private fun nameOf(theme: Theme) = when (theme) { Theme.SYSTEM -> Res.string.theme_system; Theme.LIGHT -> Res.string.theme_light; Theme.DARK -> Res.string.theme_dark }

@Composable
private fun DefaultTip(app: App) {
    var on by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val tip = app.state.settings.defaultTip
    Row(Modifier.fillMaxWidth().line().heightIn(min = 68.dp).padding(vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Say(stringResource(Res.string.default_tip), size = 16.5f, weight = FontWeight.SemiBold)
            Say(stringResource(Res.string.default_tip_help), size = 14f, color = colors.faded)
        }
        Field(
            app.percent(tip), app::defaultTip, LocalLetters.current.plain(17f, colors.pen, FontWeight.SemiBold).copy(textAlign = TextAlign.End), stringResource(Res.string.default_tip),
            Modifier.width(grown(76.dp)).height(tall(48.dp, 22f)).then(if (on) Modifier.solidLine(colors.pen, 2.dp) else Modifier), editing = { if (tip > 0) percentText(tip, app.money.decimal) else "" },
            action = ImeAction.Done, onAction = { focus.clearFocus() }, onFocus = { on = it },
        )
    }
}

@Composable private fun Modifier.line() = solidLine(colors.hairline, 1.dp)

@Composable
private fun Option(name: String, help: String = "", action: () -> Unit) = Column(
    Modifier.fillMaxWidth().tap(action = action).line().heightIn(min = 68.dp).padding(vertical = 10.dp), Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
) { Say(name, size = 16.5f, weight = FontWeight.SemiBold); if (help.isNotEmpty()) Say(help, size = 14f, color = colors.faded) }

/** It can be felt when turning it on. */
@Composable
private fun Vibration(on: Boolean, change: (Boolean) -> Unit) {
    val feel = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().tap(role = Role.Switch) { change(!on); feel.performHapticFeedback(HapticFeedbackType.ToggleOn) }.semantics { toggleableState = ToggleableState(on) }
            .line().heightIn(min = 68.dp).padding(vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Say(stringResource(Res.string.vibration), size = 16.5f, weight = FontWeight.SemiBold)
            Say(stringResource(Res.string.vibration_help), size = 14f, color = colors.faded)
        }
        Switch(on)
    }
}

@Composable
private fun Switch(on: Boolean) {
    val place by animateDpAsState(if (on) 20.dp else 0.dp, if (LocalStill.current) snap() else tween(140))
    Box(Modifier.size(46.dp, 26.dp).background(if (on) colors.pen else colors.faded, CircleShape).padding(3.dp)) {
        Box(Modifier.offset { IntOffset(place.roundToPx(), 0) }.size(20.dp).background(colors.paper, CircleShape))
    }
}

@Composable
private fun ThemeOption(theme: Theme, on: Boolean, action: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(role = Role.RadioButton, action = action).heightIn(min = 52.dp).semantics { selected = on }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Radio(on)
    Say(stringResource(nameOf(theme)), size = 16.5f)
}
