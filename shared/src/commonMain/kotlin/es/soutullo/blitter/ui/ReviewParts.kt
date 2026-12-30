package es.soutullo.blitter.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Ease
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.soutullo.blitter.app.App
import es.soutullo.blitter.res.Res
import es.soutullo.blitter.res.cancel
import es.soutullo.blitter.res.review_check
import es.soutullo.blitter.res.review_recover
import es.soutullo.blitter.res.review_recover_text
import es.soutullo.blitter.res.review_recover_title
import org.jetbrains.compose.resources.stringResource

/** As drawn with a pen, in a square of 27. */
private val tickPath = PathParser().parsePathString("M2 14Q6 16 10 22Q14 13 25 4").toPath()

/** The bill adds up to the receipt. It is drawn in [part] of its way. Screen readers hear it from the row of the total. */
@Composable
fun MatchTick(part: () -> Float, size: Dp = 26.dp) {
    val pen = colors.pen
    Canvas(Modifier.size(size)) { tick(part(), pen) }
}

private fun DrawScope.tick(now: Float, pen: Color) {
    val p = Path().apply { addPath(tickPath); transform(Matrix().apply { scale(size.width / 27f, size.height / 27f) }) }
    if (now <= 0f) return
    val drawn = if (now >= 1f) p else Path().also { out -> PathMeasure().apply { setPath(p, false) }.let { it.getSegment(0f, it.length * now, out) } }
    drawPath(drawn, pen, style = Stroke(size.width * 3.3f / 27f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** How much the bill and the receipt differ, and where to look. [wide]: it takes the whole width; if not, there is only an arrow to say it. */
@Composable
fun Difference(text: String, wide: Boolean = true, action: () -> Unit) = Row(
    (if (wide) Modifier.fillMaxWidth() else Modifier).tap(action = action).background(colors.warnBack, Soft).heightIn(min = if (wide) 48.dp else 40.dp)
        .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Say(text, if (wide) Modifier.weight(1f) else Modifier, 15f, colors.warn, FontWeight.Bold)
    val check = stringResource(Res.string.review_check)
    if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
        Say(check, size = 15f, color = colors.pen, weight = FontWeight.SemiBold, lines = 1)
        Drawing(Icon.RIGHT, size = 18.dp, color = colors.pen, width = 2.dp)
    }
    else Drawing(Icon.RIGHT, size = 18.dp, color = colors.pen, label = check, width = 2.dp)
}

/** What can be done with a line, and what it would mean. */
class LineActions(val title: String, val ways: List<Way>) {
    class Way(val name: String, val means: List<String>, val action: () -> Unit)
}

/** Something on top of a page that belongs only to it, not to the state of the app. It appears and leaves like the others. */
@Composable
fun BoxScope.OnTopHere(on: Boolean, content: @Composable BoxScope.() -> Unit) {
    val still = LocalStill.current
    val shown = remember { Animatable(0f) }
    LaunchedEffect(on, still) { val end = if (on) 1f else 0f; if (still) shown.snapTo(end) else shown.animateTo(end, tween(220, easing = Ease)) }
    val visible by remember { derivedStateOf { shown.value > 0f } }
    if (on || visible) CompositionLocalProvider(LocalShown provides { shown.value }) { content() }
}

/** Like the sheet of removing someone: the answers in rows, what each one means below in grey, without icons. */
@Composable
fun BoxScope.LineActionsSheet(actions: LineActions, onClose: () -> Unit) = Sheet(actions.title, onClose, ticket = false) {
    Column {
        for (way in actions.ways) Column(
            Modifier.fillMaxWidth().tap(action = way.action).solidLine(colors.hairline, 1.dp).heightIn(min = 58.dp).padding(horizontal = 2.dp, vertical = 11.dp),
            Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Say(way.name, size = 16.5f, weight = FontWeight.SemiBold)
            for (line in way.means) Say(line, size = 14f, color = colors.faded)
        }
    }
    Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center, action = onClose)
}

/** Going back from correcting a finished bill without products. It does not say which one: what was read may be long, or wrong. */
@Composable
fun BoxScope.RecoverSheet(app: App) = Sheet(stringResource(Res.string.review_recover_title), { app.show(null) }, ticket = false) {
    Say(stringResource(Res.string.review_recover_text), Modifier.fillMaxWidth(), color = colors.faded, align = TextAlign.Center)
    MainButton(stringResource(Res.string.review_recover)) { app.recoverLastProduct() }
    Link(stringResource(Res.string.cancel), Modifier.fillMaxWidth(), 15.5f, align = Alignment.Center) { app.show(null) }
}
