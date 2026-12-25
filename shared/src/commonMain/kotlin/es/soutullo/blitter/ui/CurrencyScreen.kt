package es.soutullo.blitter.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.app.Screen
import es.soutullo.blitter.app.plain
import es.soutullo.blitter.res.*
import org.jetbrains.compose.resources.stringResource

/** All the currencies, with the likely ones first. */
@Composable
fun CurrencyScreen(app: App, platform: Platform) {
    val forAll = (app.state.screen as? Screen.Currency ?: return).from == Screen.Settings
    val all = remember { platform.currencies() }
    val likely = remember { app.likelyCurrencies.mapNotNull { code -> all.firstOrNull { it.code == code } } }
    var query by remember { mutableStateOf("") }
    val wanted = plain(query.trim())
    val found = if (wanted.isEmpty()) likely + all.filter { it !in likely } else all.filter { wanted in plain(it.name) || plain(it.code).startsWith(wanted) || plain(it.symbol) == wanted }
    val chosen = if (forAll) app.state.settings.currency else app.money.code
    val focus = LocalFocusManager.current
    val letters = LocalLetters.current
    Page(
        stringResource(Res.string.currency),
        header = {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 18.dp, top = 8.dp).heightIn(min = 52.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                IconButton(Icon.BACK, stringResource(Res.string.back)) { app.back() }
                Say(stringResource(Res.string.currency), Modifier.semantics { heading() }, 22f, weight = FontWeight.Bold)
            }
            Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth().solidLine(colors.lightDash), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Drawing(Icon.SEARCH, size = 20.dp, color = colors.faded)
                Field(
                    query, { query = it }, letters.plain(16.5f, colors.ink), stringResource(Res.string.search_currency), Modifier.weight(1f).height(tall(48.dp, 22f)),
                    hint = stringResource(Res.string.search_currency), hintStyle = letters.plain(16.5f, colors.hint), action = ImeAction.Search, onAction = { focus.clearFocus() },
                )
            }
        },
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
            if (forAll && wanted.isEmpty()) item { CurrencyLine(stringResource(Res.string.currency_system), platform.localMoney.symbol, chosen == null) { app.currency(null) } }
            if (found.isEmpty()) item { Say(stringResource(Res.string.search_currency_none), Modifier.fillMaxWidth().padding(vertical = 34.dp), color = colors.faded, align = TextAlign.Center) }
            items(found, key = { it.code }) { c ->
                // The likely ones, apart from the alphabetical list.
                val end = wanted.isEmpty() && c == likely.lastOrNull()
                CurrencyLine(c.name, if (c.symbol == c.code) c.code else "${c.symbol} · ${c.code}", c.code == chosen, if (end) Modifier.solidLine(colors.hairline, 1.dp) else Modifier) { app.currency(c.code) }
            }
        }
    }
}

@Composable
private fun CurrencyLine(name: String, symbol: String, on: Boolean, modifier: Modifier = Modifier, action: () -> Unit) = Row(
    modifier.fillMaxWidth().tap(role = Role.RadioButton, action = action).heightIn(min = 52.dp).semantics { selected = on }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Radio(on)
    Say(name, Modifier.weight(1f), 16.5f, lines = 2)
    Say(symbol, size = 14.5f, color = colors.faded, lines = 1)
}

@Composable
fun Radio(on: Boolean) = Box(Modifier.size(20.dp).border(if (on) 6.dp else 2.dp, if (on) colors.pen else colors.faded, CircleShape))
