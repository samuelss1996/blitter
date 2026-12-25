package es.soutullo.blitter.ui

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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
    Page(
        stringResource(Res.string.trash),
        background = colors.desk,
        header = {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp).heightIn(min = 52.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                IconButton(Icon.BACK, stringResource(Res.string.back)) { app.back() }
                Say(stringResource(Res.string.trash), Modifier.weight(1f).semantics { heading() }, 22f, weight = FontWeight.Bold, lines = 1)
                Fading(trash.isNotEmpty()) { Link(stringResource(Res.string.empty_trash), Modifier.padding(horizontal = 10.dp), 16f) { app.show(Overlay.EmptyTrash) } }
            }
        },
        over = {
            UndoBar(app, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 22.dp))
            OnTop(app) { seen, overlay ->
                when (overlay) {
                    is Overlay.Deleted -> seen.state.trash.firstOrNull { it.id == overlay.bill }?.let { b ->
                        Sheet(b.name, { seen.show(null) }, ticket = false) {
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
                    else -> {}
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                GridCells.Adaptive(grown(140.dp)), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = SIDE, end = SIDE, top = 12.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(trash, key = { _, b -> b.id }) { i, b ->
                    BillTicket(platform, b, i, Modifier.animateItem(), note = daysLeft(app, b)) { app.show(Overlay.Deleted(b.id)) }
                }
            }
            if (trash.isEmpty()) Say(stringResource(Res.string.trash_is_empty), Modifier.fillMaxWidth().afterTickets(app).padding(40.dp), color = colors.faded, align = TextAlign.Center)
        }
    }
}

@Composable
private fun daysLeft(app: App, bill: Bill) = app.daysLeft(bill).let { pluralStringResource(Res.plurals.days_left, it, it) }
