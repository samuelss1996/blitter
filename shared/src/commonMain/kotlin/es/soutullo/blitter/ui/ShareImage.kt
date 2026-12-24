package es.soutullo.blitter.ui

import androidx.compose.runtime.Composable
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
import org.jetbrains.compose.resources.stringResource

private const val WIDTH = 360f
private const val MARGIN = 22f

/** Returns what shares the bill, or only the part of one person. */
@Composable
fun rememberSharing(app: App, platform: Platform): (Int?) -> Unit {
    val measurer = rememberTextMeasurer(0)
    val letters = LocalLetters.current
    val bill = app.state.bill ?: return {}
    val total = stringResource(Res.string.total)
    val tip = app.tipName(bill)
    val title = stringResource(Res.string.share_name, bill.name, "%s")
    return { person ->
        val split = Split(bill)
        val rows = buildList {
            add(Row.Center(bill.name, 18f, true, Light.ink)); add(Row.Center("${platform.shortDate(bill.date)} · ${platform.time(bill.date)}", 12f, false, Light.faded))
            add(Row.Dashes)
            for (p in bill.people) if (person == null || p.id == person) {
                add(Row.Person(p.name, app.money.text(split.pays[p.id] ?: 0)))
                for (own in split.own(p.id)) add(Row.Own(sharesText(own), when (own) {
                    is Own.Product -> own.line.product
                    is Own.Extra -> own.charge.name
                    is Own.TipPart -> tip
                }, app.money.text(own.amount)))
            }
            if (person == null) { add(Row.Dashes); add(Row.Total(total, app.money.text(split.total))) }
            add(Row.Space(8f)); add(Row.Center("Blitter", 12f, false, Light.faded))
        }
        val name = bill.people.firstOrNull { it.id == person }?.name
        platform.share(draw(rows, measurer, letters), if (name == null) bill.name else title.replace("%s", name))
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
    val density = Density(3f, 1f)
    val width = WIDTH * 3
    val margin = MARGIN * 3
    val inner = width - margin * 2

    fun text(text: String, style: TextStyle, max: Float, lines: Int = 3): TextLayoutResult =
        measurer.measure(text, style, TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = max.toInt().coerceAtLeast(1)), density = density, layoutDirection = LayoutDirection.Ltr)

    fun run(scope: DrawScope?): Float {
        var y = 26f * 3
        fun put(t: TextLayoutResult, x: Float, top: Float) { scope?.drawText(t, topLeft = Offset(x, top)) }
        fun pair(name: String, nameStyle: TextStyle, amount: String, amountStyle: TextStyle, left: Float = 0f) {
            val a = text(amount, amountStyle, inner, 1)
            val n = text(name, nameStyle, inner - a.size.width - left - 24)
            put(n, margin + left, y); put(a, width - margin - a.size.width, y + (n.firstBaseline - a.firstBaseline))
            y += maxOf(n.size.height, a.size.height)
        }
        for (row in rows) when (row) {
            is Row.Center -> text(row.text, letters.printed(row.size, row.color, row.bold).copy(textAlign = TextAlign.Center), inner).let { put(it, (width - it.size.width) / 2, y); y += it.size.height + 6 }
            is Row.Person -> { y += 18; pair(row.name, letters.written(28f, Light.pen), row.amount, letters.printed(17f, Light.ink, true)); y += 6 }
            is Row.Own -> {
                val style = letters.printed(12.5f, Light.ink)
                put(text(row.shares, letters.printed(12.5f, Light.faded), inner), margin, y)
                pair(row.name, style, row.amount, style, 30f * 3); y += 4
            }
            is Row.Total -> { y += 21; pair(row.name, letters.printed(18f, Light.ink, true), row.amount, letters.printed(25f, Light.ink, true)) }
            is Row.Space -> y += row.height * 3
            Row.Dashes -> { y += 27; scope?.dashes(Light.ink, y, 4.5f, margin, width - margin); y += 27 }
        }
        return y + 22f * 3
    }

    val height = run(null)
    val image = ImageBitmap(width.toInt(), height.toInt())
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(width, height)) { drawRect(Color.White); run(this) }
    return image
}
