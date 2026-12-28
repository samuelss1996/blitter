package es.soutullo.blitter.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import es.soutullo.blitter.app.App
import es.soutullo.blitter.app.Platform
import es.soutullo.blitter.model.Own
import es.soutullo.blitter.model.Split
import es.soutullo.blitter.res.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import kotlin.math.sqrt

private const val WIDTH = 360f
private const val MARGIN = 22f
private const val SCALE = 3f
private const val MAX_PIXELS = 12_000_000f
/** With more, the letters would be too small to read. */
private const val MAX_ROWS = 800

/** Returns what shares the bill, or only the part of one person. */
@Composable
fun rememberSharing(app: App, platform: Platform): (Int?) -> Unit {
    val measurer = rememberTextMeasurer(0)
    val letters = LocalLetters.current
    val bill = app.state.bill ?: return {}
    val total = stringResource(Res.string.total)
    val nameOf = app.rowNames(bill)
    val billName = app.nameOf(bill)
    val title = stringResource(Res.string.share_name, billName, "%s")
    val scope = rememberCoroutineScope()
    var drawing by remember { mutableStateOf(false) }
    return { person ->
        val split = Split(bill)
        val own = bill.people.filter { person == null || it.id == person }.associateWith { split.own(it.id) }
        // In a huge bill, only what each one pays. The products of someone can still be shared apart.
        val detailed = person != null || own.values.sumOf { it.size } <= MAX_ROWS
        val rows = buildList {
            add(Row.Center(billName, 18f, true, Light.ink)); add(Row.Center("${platform.shortDate(bill.date)} · ${platform.time(bill.date)}", 12f, false, Light.faded))
            add(Row.Dashes)
            for ((p, products) in own) {
                add(Row.Person(app.nameOf(p), app.money.text(split.pays[p.id] ?: 0)))
                if (detailed) for (o in products) add(Row.Own(sharesText(o), nameOf(o), app.money.text(o.amount)))
            }
            if (person == null) { add(Row.Dashes); add(Row.Total(total, app.money.text(split.total))) }
            add(Row.Space(8f)); add(Row.Center("Blitter", 12f, false, Light.faded))
        }
        val name = bill.people.firstOrNull { it.id == person }?.let { app.nameOf(it) }
        if (!drawing) {
            drawing = true
            scope.launch {
                try { platform.share(withContext(Dispatchers.Default) { draw(rows, measurer, letters) }, if (name == null) billName else title.replace("%s", name)) }
                finally { drawing = false }
            }
        }
    }
}

private sealed interface Row {
    data class Center(val text: String, val size: Float, val bold: Boolean, val color: Color) : Row
    data class Person(val name: String, val amount: String) : Row
    data class Own(val shares: String, val name: String, val amount: String) : Row
    data class Total(val name: String, val amount: String) : Row
    data class Space(val height: Float) : Row
    data object Dashes : Row
}

/** Always black on white, whatever the theme. */
private fun draw(rows: List<Row>, measurer: TextMeasurer, letters: Letters): ImageBitmap {
    val normal = Drawer(rows, measurer, letters, SCALE)
    // Many people with many products would not fit in the memory of some phones.
    val scale = SCALE * sqrt(MAX_PIXELS / (normal.width * normal.height)).coerceAtMost(1f)
    return (if (scale == SCALE) normal else Drawer(rows, measurer, letters, scale)).image()
}

/** Places the rows one under another. Sizes are for a width of [WIDTH] and [scale] makes them bigger. */
private class Drawer(private val rows: List<Row>, private val measurer: TextMeasurer, private val letters: Letters, private val scale: Float) {
    private val density = Density(scale, 1f)
    private val margin = MARGIN * scale
    val width = WIDTH * scale
    private val inner = width - margin * 2
    private val small = letters.printed(12.5f, Light.ink)
    /** Room for the longest "1/12", so that the products are in a column. */
    private val sharesWidth = rows.filterIsInstance<Row.Own>().maxOfOrNull { text(it.shares, small, inner).size.width + 7 * scale }?.coerceAtLeast(30 * scale) ?: 0f
    val height = run(null)

    fun image() = ImageBitmap(width.toInt(), height.toInt()).also { image ->
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(width, height)) { drawRect(Color.White); run(this) }
    }

    private fun text(text: String, style: TextStyle, max: Float, lines: Int = 3): TextLayoutResult =
        measurer.measure(text, style, TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = max.toInt().coerceAtLeast(1)), density = density, layoutDirection = LayoutDirection.Ltr)

    /** Returns the height. Without a [scope] it only measures. */
    private fun run(scope: DrawScope?): Float {
        var y = 26 * scale
        fun put(t: TextLayoutResult, x: Float, top: Float) { scope?.drawText(t, topLeft = Offset(x, top)) }
        fun pair(name: String, nameStyle: TextStyle, amount: String, amountStyle: TextStyle, left: Float = 0f) {
            val a = text(amount, amountStyle, inner, 1)
            val n = text(name, nameStyle, inner - a.size.width - left - 8 * scale)
            put(n, margin + left, y); put(a, width - margin - a.size.width, y + (n.firstBaseline - a.firstBaseline))
            y += maxOf(n.size.height, a.size.height)
        }
        for (row in rows) when (row) {
            is Row.Center -> text(row.text, letters.printed(row.size, row.color, row.bold).copy(textAlign = TextAlign.Center), inner).let { put(it, (width - it.size.width) / 2, y); y += it.size.height + 2 * scale }
            is Row.Person -> { y += 6 * scale; pair(row.name, letters.written(28f, Light.pen), row.amount, letters.printed(17f, Light.ink, true)); y += 2 * scale }
            is Row.Own -> {
                put(text(row.shares, small.copy(color = Light.faded), inner), margin, y)
                pair(row.name, small, row.amount, small, sharesWidth); y += 1.3f * scale
            }
            is Row.Total -> { y += 7 * scale; pair(row.name, letters.printed(18f, Light.ink, true), row.amount, letters.printed(25f, Light.ink, true)) }
            is Row.Space -> y += row.height * scale
            Row.Dashes -> { y += 9 * scale; scope?.dashes(Light.ink, y, 1.5f * scale, margin, width - margin); y += 9 * scale }
        }
        return y + 22 * scale
    }
}
