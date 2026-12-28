package es.soutullo.blitter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Overlay
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.model.Bill
import es.soutullo.blitter.res.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The deleted bills, to get them back. */
@Composable
fun TrashScreen(app: App, platform: Platform) {
    val trash = app.state.trash
    val selected = app.state.selected
    Page(
        stringResource(Res.string.trash),
        background = colors.desk,
        header = {
            Swapping(selected != null) { choosing ->
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (choosing) Selection(app.whileOn(selected != null))
                    else {
                        IconButton(Icon.BACK, stringResource(Res.string.back), Modifier.padding(end = 4.dp)) { app.back() }
                        Say(stringResource(Res.string.trash), Modifier.weight(1f).semantics { heading() }, 22f, weight = FontWeight.Bold, lines = 1)
                        Fading(trash.isNotEmpty()) { Link(stringResource(Res.string.empty_trash), Modifier.padding(horizontal = 10.dp), 16f) { app.show(Overlay.EmptyTrash) } }
                    }
                }
            }
        },
        over = {
            Sinking(!selected.isNullOrEmpty(), Modifier.align(Alignment.BottomCenter)) { WithChosen(app) }
            UndoBar(app, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 22.dp))
            OnTop(app) { seen, overlay ->
                when (overlay) {
                    is Overlay.Deleted -> seen.state.trash.firstOrNull { it.id == overlay.bill }?.let { b ->
                        Sheet(seen.nameOf(b), { seen.show(null) }, ticket = false) {
                            Say(pluralStringResource(Res.plurals.gone_in, seen.daysLeft(b), seen.daysLeft(b)), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                            MainButton(stringResource(Res.string.restore)) { seen.restore(b.id) }
                            Link(stringResource(Res.string.delete_for_ever), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { seen.deleteForEver(b.id) }
                            Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { seen.show(null) }
                        }
                    }
                    Overlay.EmptyTrash -> Sheet(stringResource(Res.string.empty_trash_title), { seen.show(null) }, ticket = false) {
                        Say(stringResource(Res.string.empty_trash_help), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                        MainButton(stringResource(Res.string.empty_trash)) { seen.emptyTrash() }
                        Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { seen.show(null) }
                    }
                    Overlay.DeleteChosen -> seen.state.selected.orEmpty().size.let { count ->
                        Sheet(pluralStringResource(Res.plurals.delete_chosen_title, count, count), { seen.show(null) }, ticket = false) {
                            Say(stringResource(Res.string.no_undo), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
                            MainButton(stringResource(Res.string.delete_for_ever)) { seen.deleteSelectedForEver() }
                            Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { seen.show(null) }
                        }
                    }
                    else -> {}
                }
            }
        },
    ) {
        val grid = rememberLazyGridState()
        val held = rememberHeld(app, grid, SIDE)
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                GridCells.Adaptive(grown(140.dp)), Modifier.fillMaxSize().selecting(held), grid,
                contentPadding = PaddingValues(start = SIDE, end = SIDE, top = 12.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(trash, key = { _, b -> b.id }) { i, b ->
                    BillTicket(app, platform, b, i, Modifier.animateItem(), note = daysLeft(app, b), chosen = selected?.contains(b.id), onHold = { held.hold(b.id) }) {
                        if (selected != null) app.select(b.id) else app.show(Overlay.Deleted(b.id))
                    }
                }
            }
            if (trash.isEmpty()) Say(stringResource(Res.string.trash_is_empty), Modifier.fillMaxWidth().afterTickets(app).padding(40.dp), color = colors.faded, align = TextAlign.Center)
        }
    }
}

/** What can be done with the chosen ones. */
@Composable
private fun WithChosen(app: App) = Box(Modifier.fillMaxWidth().background(colors.desk).dashedLine(colors.lightDash, top = true).windowInsetsPadding(WindowInsets.navigationBars), Alignment.Center) {
    Row(Modifier.widthIn(max = 520.dp).padding(horizontal = SIDE, vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
        BorderButton(stringResource(Res.string.delete), Modifier.weight(1f)) { app.show(Overlay.DeleteChosen) }
        MainButton(stringResource(Res.string.restore), Modifier.weight(1f)) { app.restoreSelected() }
    }
}

@Composable
private fun daysLeft(app: App, bill: Bill) = app.daysLeft(bill).let { pluralStringResource(Res.plurals.days_left, it, it) }
